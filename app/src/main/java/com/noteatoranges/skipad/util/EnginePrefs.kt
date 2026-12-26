package com.noteatoranges.skipad.util

import android.content.Context
import androidx.core.content.edit
import com.noteatoranges.skipad.core.PixelTuning

/**
 * 引擎开关。
 *
 * 目前只有一个：内置默认词（跳过 / Skip / 倒计时 / skip viewId）。用户嫌它「死板」时
 * 可以整组关掉，只留自己手输的词与快照规则；关掉之后开屏窗口里若没有可用词表，
 * 引擎就完全不跑内置那一套。
 *
 * 除开关本身，这里还记两件事，专门服务于首页那条「内置词表已关闭」的提醒
 * （判定在 core/BuiltinWordsNudge）：
 * - [KEY_OFF_SINCE]：关掉那一刻的时间戳。重复写 false 不刷新起点，否则每次冷启动
 *   重写一遍，计时永远回零，提示永远不出来；
 * - [KEY_OFF_SCANNED]：关闭期间是否真的扫过一次页面。只写一次，用来区分
 *   「关了但还在用」和「关了也没用」，后者不该被打扰。
 */
object EnginePrefs {

    private const val PREF = "engine"
    private const val KEY_BUILTIN_WORDS = "builtin_words"
    private const val KEY_OFF_SINCE = "builtin_off_since"
    private const val KEY_OFF_SCANNED = "builtin_off_scanned"

    /** 指定「下次开屏自动抓一张」的包名集合（一次性，抓完即清） */
    private const val KEY_PENDING_CAPTURE = "pending_capture"

    /**
     * 内存缓存。null = 还没读过。
     *
     * 这个开关在热窗口里被问得很密（keywordScannerFor 每 80ms 一次，右上角判定再一次），
     * 每次都走 SharedPreferences 等于每 40ms 过一道同步锁。开关只有本进程会改，
     * 写的时候同步内存即可；跨进程变化由下次冷启动兜底。
     */
    @Volatile
    private var cached: Boolean? = null

    @Volatile
    private var offScannedCached: Boolean? = null

    /** 内置默认词是否参与开屏窗口匹配，默认开 */
    fun builtinWordsEnabled(context: Context): Boolean {
        cached?.let { return it }
        val v = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getBoolean(KEY_BUILTIN_WORDS, true)
        cached = v
        return v
    }

    fun setBuiltinWordsEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val hadSince = prefs.getLong(KEY_OFF_SINCE, 0L) > 0L
        prefs.edit {
            putBoolean(KEY_BUILTIN_WORDS, enabled)
            if (enabled) {
                // 重新打开就跟提醒彻底无关了，把痕迹一起清掉
                putLong(KEY_OFF_SINCE, 0L)
                putBoolean(KEY_OFF_SCANNED, false)
            } else if (!hadSince) {
                putLong(KEY_OFF_SINCE, System.currentTimeMillis())
            }
        }
        cached = enabled
        offScannedCached = false
    }

    /** 关掉的那一刻（毫秒）；0 = 没关过或已清 */
    fun builtinOffSince(context: Context): Long =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getLong(KEY_OFF_SINCE, 0L)

    /** 关闭期间是否扫过一次页面（只增不减，重新开启时清） */
    fun builtinOffScanned(context: Context): Boolean {
        offScannedCached?.let { return it }
        val v = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getBoolean(KEY_OFF_SCANNED, false)
        offScannedCached = v
        return v
    }

    /**
     * 关闭状态下扫描未命中时调用，只留一次痕。
     *
     * 热路径：先看 volatile 缓存，标记过就一个布尔判断返回，不碰 SharedPreferences。
     */
    fun noteScanWhileOff(context: Context) {
        if (offScannedCached == true) return
        if (builtinWordsEnabled(context)) return
        offScannedCached = true
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit { putBoolean(KEY_OFF_SCANNED, true) }
    }

    /**
     * 给「升级前就已经关着」的存量用户补一个起点。
     *
     * 这类用户没有 [KEY_OFF_SINCE]，如果不补，提醒永远不会出现。补的是「现在」，
     * 意味着升级后还要再等满 24 小时才会提示——不立刻弹，符合「长期关闭才提醒」的口径。
     * 只在 UI 侧调，不放进热路径。
     */
    fun ensureOffSince(context: Context) {
        if (builtinWordsEnabled(context)) return
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        if (prefs.getLong(KEY_OFF_SINCE, 0L) > 0L) return
        prefs.edit { putLong(KEY_OFF_SINCE, System.currentTimeMillis()) }
    }

    // ———————— 指定 App「下次开屏自动抓一张」 ————————

    private fun pendingSet(context: Context): MutableSet<String> =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getStringSet(KEY_PENDING_CAPTURE, emptySet())!!
            .toMutableSet()

    /** 是否已经指定了这个 App（只读，热路径用） */
    fun hasPendingCapture(context: Context, pkg: String): Boolean =
        pendingSet(context).contains(pkg)

    /** 指定「下次打开这个 App 时，开屏页自动抓一张快照」 */
    fun armCapture(context: Context, pkg: String) {
        val s = pendingSet(context)
        s.add(pkg)
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit { putStringSet(KEY_PENDING_CAPTURE, s) }
    }

    fun disarmCapture(context: Context, pkg: String) {
        val s = pendingSet(context)
        if (s.remove(pkg)) {
            context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit { putStringSet(KEY_PENDING_CAPTURE, s) }
        }
    }

    /**
     * 一次性消费：返回 true 表示这次该抓，并且顺手把标记清掉。
     * 用「消费」而不是「查询 + 清除」两步，避免两次冷启动同时判断时重复抓取。
     */
    fun takePendingCapture(context: Context, pkg: String): Boolean {
        val s = pendingSet(context)
        if (!s.remove(pkg)) return false
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit { putStringSet(KEY_PENDING_CAPTURE, s) }
        return true
    }

    // ———————— 开屏漏跳回执（0.18.25，只留最近一次） ————————

    private const val KEY_MISS_PKG = "miss_pkg"
    private const val KEY_MISS_AT = "miss_at"

    /** 服务侧调用：记一次「开屏窗口扫过、页面有广告迹象、却一次没命中」的回执 */
    fun recordSplashMiss(context: Context, pkg: String) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit {
                putString(KEY_MISS_PKG, pkg)
                putLong(KEY_MISS_AT, System.currentTimeMillis())
            }
    }

    /** 首页读取：最近一次漏跳回执（包名 + 时间戳）；没有则 null。有效期由 [com.noteatoranges.skipad.core.MissHint.isFresh] 判 */
    fun splashMiss(context: Context): Pair<String, Long>? {
        val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val pkg = p.getString(KEY_MISS_PKG, null).orEmpty()
        val at = p.getLong(KEY_MISS_AT, 0L)
        if (pkg.isEmpty() || at <= 0L) return null
        return pkg to at
    }

    /** 清掉回执（用户点过「下次开屏自动抓快照」，或已过期） */
    fun clearSplashMiss(context: Context) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit {
                remove(KEY_MISS_PKG)
                putLong(KEY_MISS_AT, 0L)
            }
    }

    // ———————— 开屏漏跳现场自动快照（0.18.30，每 App 24h 最多 1 次） ————————

    private const val KEY_MISS_AUTO_PREFIX = "miss_auto_at_"
    private const val KEY_MISS_AUTO_PKG = "miss_auto_pkg"
    private const val KEY_MISS_AUTO_AT = "miss_auto_last"

    /** 该 App 此刻能否自动抓（阈值见 [com.noteatoranges.skipad.core.MissCapture]） */
    fun missCaptureAllowed(context: Context, pkg: String, now: Long): Boolean {
        val last = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getLong(KEY_MISS_AUTO_PREFIX + pkg, 0L)
        return com.noteatoranges.skipad.core.MissCapture.allow(last, now)
    }

    /** 服务侧在真正触发自动抓取时调用：记下该 App 的时间 + 最近一次（给首页判断用） */
    fun markMissCapture(context: Context, pkg: String, now: Long) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit {
                putLong(KEY_MISS_AUTO_PREFIX + pkg, now)
                putString(KEY_MISS_AUTO_PKG, pkg)
                putLong(KEY_MISS_AUTO_AT, now)
            }
    }

    /**
     * 首页判断：最近一次漏跳回执（pkg + missAt）对应那次，是否已经自动抓过快照。
     * 自动抓发生在开屏窗口内（回执写入前 ≤ 10 秒），所以要求 0 ≤ missAt - autoAt ≤ 10s。
     */
    fun missAutoCaptured(context: Context, pkg: String, missAt: Long): Boolean {
        val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        if (p.getString(KEY_MISS_AUTO_PKG, null) != pkg) return false
        val at = p.getLong(KEY_MISS_AUTO_AT, 0L)
        return at > 0L && at <= missAt && missAt - at <= 10_000L
    }

    // ———————— 像素规则高级设置（0.18.18，默认保守） ————————

    private const val KEY_PIXEL_SEARCH_X = "pixel_search_x"
    private const val KEY_PIXEL_SEARCH_Y = "pixel_search_y"
    private const val KEY_PIXEL_THRESHOLD = "pixel_threshold"

    /** 当前像素规则参数；读出来也过一遍 [PixelTuning.clamp]，存了脏值也不会突破安全区间 */
    fun pixelTuning(context: Context): PixelTuning.Tuning {
        val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        return PixelTuning.clamp(
            p.getFloat(KEY_PIXEL_SEARCH_X, PixelTuning.DEFAULT_SEARCH_X),
            p.getFloat(KEY_PIXEL_SEARCH_Y, PixelTuning.DEFAULT_SEARCH_Y),
            p.getFloat(KEY_PIXEL_THRESHOLD, PixelTuning.DEFAULT_THRESHOLD),
        )
    }

    fun setPixelTuning(context: Context, searchX: Float, searchY: Float, threshold: Float) {
        val t = PixelTuning.clamp(searchX, searchY, threshold)
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit {
            putFloat(KEY_PIXEL_SEARCH_X, t.searchX)
            putFloat(KEY_PIXEL_SEARCH_Y, t.searchY)
            putFloat(KEY_PIXEL_THRESHOLD, t.threshold)
        }
    }

    // ———————— 0.18.64：页内「遮罩弹窗」图像治理（遮罩检测 → 形状匹配点 ✕ / 返回 → 核验） ————————

    private const val KEY_OVERLAY_WATCH = "overlay_watch"

    @Volatile
    private var overlayWatchCached: Boolean? = null

    /** 页内遮罩弹窗监控是否开启（默认开） */
    fun overlayWatchEnabled(context: Context): Boolean {
        overlayWatchCached?.let { return it }
        val v = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getBoolean(KEY_OVERLAY_WATCH, true)
        overlayWatchCached = v
        return v
    }

    fun setOverlayWatchEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit { putBoolean(KEY_OVERLAY_WATCH, enabled) }
        overlayWatchCached = enabled
    }

    // ———————— 0.18.39：漏跳无文字开屏页的「自动采集点」（每 App 一个归一化坐标） ————————

    private const val KEY_AUTO_PT = "auto_pt_"
    private const val KEY_AUTO_PT_VER = "auto_pt_ver"

    /** 该 App 有没有自动采集到的点击点；没有返回 null */
    fun autoClickPoint(context: Context, pkg: String): Pair<Float, Float>? {
        val v = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_AUTO_PT + pkg, null) ?: return null
        val i = v.indexOf(',')
        if (i <= 0) return null
        val cx = v.substring(0, i).toFloatOrNull() ?: return null
        val cy = v.substring(i + 1).toFloatOrNull() ?: return null
        if (cx !in 0f..1f || cy !in 0f..1f) return null
        return cx to cy
    }

    fun setAutoClickPoint(context: Context, pkg: String, cx: Float, cy: Float) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit {
            putString(KEY_AUTO_PT + pkg, "$cx,$cy")
        }
    }

    fun clearAutoClickPoint(context: Context, pkg: String) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit { remove(KEY_AUTO_PT + pkg) }
    }

    /** 0.18.47：一次性清掉 0.18.47 之前采下的自动点（UC (1108,228) 是白屏帧误采，留着只会每次开屏乱点） */
    fun clearLegacyAutoPointsOnce(context: Context) {
        val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        if (p.getInt(KEY_AUTO_PT_VER, 0) >= 3) return
        p.edit {
            for (k in p.all.keys) if (k.startsWith(KEY_AUTO_PT)) remove(k)
            putInt(KEY_AUTO_PT_VER, 3).apply()
        }
    }
}
