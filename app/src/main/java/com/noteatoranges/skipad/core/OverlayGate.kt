package com.noteatoranges.skipad.core

/**
 * 0.18.64：页内「遮罩弹窗」检测（纯 JVM 逻辑，亮度数组进、判定出）。
 *
 * 背景（2026-12-26 淘宝飞猪礼包弹窗实测）：淘宝这类弹窗由 Surface / WebView 自绘，无障碍树
 * 里一个节点都没有，节点规则够不着；用户用快照建的像素规则也常对不上（模板里大半是
 * 会变的背景）。换一条路：**只看画面结构**——
 * - 遮罩弹窗弹出时，App 会把整屏压暗（半透明黑罩）+ 中间一块亮卡片；
 * - 所以「上一张还亮 → 这张整体明显变暗，且中心仍有一块亮区」= 有弹窗出现。
 *
 * 只做判定不做动作：要不要按返回 / 找 ✕ 点击 / 点完核验，都在服务里做（见
 * SkipAccessibilityService 的 overlay- 系列日志）。
 *
 * 安全边界（宁可漏跳不可误点）：拿不到上一帧（prev=null）不算；变化不够大不算；整屏
 * 还很亮（比如普通白页）不算；中心没有亮卡片（纯暗页面）不算。
 */
object OverlayGate {

    /** 中心区判定里「亮格」的亮度阈值（0..255） */
    const val BRIGHT = 200

    /** 中心区取样范围：x 10%~90%，y 25%~80% */
    const val CENTER_X0 = 0.10f
    const val CENTER_X1 = 0.90f
    const val CENTER_Y0 = 0.25f
    const val CENTER_Y1 = 0.80f

    /** 遮罩判定：整屏平均亮度至少掉这么多 */
    const val MIN_DROP = 20

    /** 遮罩判定：当前整屏平均亮度最高不能超过这个（太亮就不像被压暗了） */
    const val MAX_DIM_MEAN = 190

    /** 遮罩判定：中心亮格占比至少这么多（有弹窗卡片） */
    const val MIN_CENTER_BRIGHT = 0.18f

    /**
     * 0.18.72：中心「均匀亮块」（彩色卡片）——淘宝红包签到绿卡实测：整屏均值 76、卡色亮度 ~120
     * （< BRIGHT 200，centerBright 只有 0.07）；按「16 级亮度箱里占比最大的一箱」认：卡色占中心 0.42。
     * 视频/图片页的亮区颜色杂（同口径最高 0.26），箱起点 ≥90 排除纯黑暗块。
     */
    const val PLATEAU_BIN = 16
    const val PLATEAU_MIN_START = 90
    const val PLATEAU_MIN_FRAC = 0.35f

    /** 动作后核验：屏幕平均亮度至少回升这么多才算弹窗消失 */
    const val CLEAR_GAIN = 15

    /** 一帧的低成本画像：整屏平均亮度 + 中心亮区 */
    data class Profile(
        val mean: Int,
        val centerBright: Float,
        val centerMean: Int,
        val centerPlateau: Float = 0f,
    )

    /** 从下采样亮度网格算画像；尺寸不对返回全 0 的空画像 */
    fun profile(lum: IntArray, w: Int, h: Int): Profile {
        if (w <= 0 || h <= 0 || lum.size != w * h) return Profile(0, 0f, 0)
        var sum = 0L
        for (v in lum) sum += v
        val mean = (sum / lum.size).toInt()
        val x0 = (w * CENTER_X0).toInt()
        val x1 = (w * CENTER_X1).toInt()
        val y0 = (h * CENTER_Y0).toInt()
        val y1 = (h * CENTER_Y1).toInt()
        if (x1 <= x0 || y1 <= y0) return Profile(mean, 0f, 0)
        var cs = 0L
        var cb = 0
        var n = 0
        val hist = IntArray(256)
        for (y in y0 until y1) {
            val row = y * w
            for (x in x0 until x1) {
                val v = lum[row + x]
                cs += v
                n++
                if (v >= BRIGHT) cb++
                if (v in 0..255) hist[v]++
            }
        }
        if (n == 0) return Profile(mean, 0f, 0)
        var rolling = 0
        var best = 0
        for (t in 0 until 256) {
            rolling += hist[t]
            if (t >= PLATEAU_BIN) rolling -= hist[t - PLATEAU_BIN]
            if (t - PLATEAU_BIN + 1 >= PLATEAU_MIN_START && rolling > best) best = rolling
        }
        return Profile(mean, cb.toFloat() / n, (cs / n).toInt(), best.toFloat() / n)
    }

    /**
     * 是不是「遮罩弹窗出现」：上一张还亮 → 这一张整体明显变暗，且中心仍有一块亮区。
     *
     * prev 为 null（刚进 App 还没有基线）不算；宁可漏。
     */
    fun looksOverlay(prev: Profile?, cur: Profile): Boolean {
        if (prev == null) return false
        if (prev.mean - cur.mean < MIN_DROP) return false
        if (cur.mean > MAX_DIM_MEAN) return false
        if (cur.centerBright < MIN_CENTER_BRIGHT && cur.centerPlateau < PLATEAU_MIN_FRAC) return false
        return true
    }

    /** 动作后核验：屏幕比弹窗时亮回来了 = 弹窗关了 */
    fun cleared(before: Profile, after: Profile): Boolean =
        after.mean - before.mean >= CLEAR_GAIN

    /** 0.18.67：登录 / 账号类 Activity 的类名词根（命中就不做遮罩弹窗治理——「登录领券」不是广告） */
    private val LOGIN_TOKENS = listOf("login", "signin", "signup", "passport", "oauth", "account", "register")

    /**
     * 0.18.67：这个 Activity 像不像「登录 / 账号页」。
     *
     * sweep66 实测：大众点评进 `LoginLiteActivity`（「登录领最高108元券包」弹窗）被遮罩治理
     * 判成弹窗 → 按返回 → 把登录弹窗关了。这类弹窗不是广告，直接不做（少管闲事）。
     */
    fun isLoginLikeActivity(cls: String?): Boolean {
        if (cls.isNullOrBlank()) return false
        val c = cls.lowercase(java.util.Locale.ROOT)
        return LOGIN_TOKENS.any { c.contains(it) }
    }
}
