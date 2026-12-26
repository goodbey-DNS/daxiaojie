package com.noteatoranges.skipad.core

import kotlin.math.cos
import kotlin.math.sin

/**
 * 0.18.64：形状匹配——在截图里找「圆形 ✕ 关闭钮」（灰度亮度网格，整屏搜索）。
 *
 * 大白话：原来的像素规则是「拿 72×72 的小方块印章去比对」，印章里大半是 ✕ 背后的页面
 * 内容，内容一变就对不上；这里改成只认 ✕ 这个形状本身：
 * - 圆环：以候选中心为圆心、半径 r 的一圈亮点（比圈外暗背景亮一大截）；
 * - 叉号：圈内对角线方向是亮的笔画、正上下左右方向是暗的（✕ 的四个角）；
 * - 外面很暗：说明在遮罩上（所以只在「遮罩弹窗刚出现」时调用，见 OverlayGate）。
 *
 * 输入是下采样后的亮度网格（服务里按 4px 步长取，1200 宽 → 300 格），返回归一化中心点
 * （0..1）。判不出来返回 null（宁可漏点，交给「返回键」兜底）。
 *
 * 判据来自 2026-12-26 淘宝飞猪礼包弹窗截图（1200×2608，✕ 圆心在 (0.499, 0.762)，
 * 直径约 7% 屏宽，圈外遮罩亮度 ~30、圆环 ~84、叉号 ~109 / 轴心 ~65）。
 * 纯 JVM，单测钉死（含真实截图样本）。
 */
object ShapeFinder {

    /** 结果：归一化中心（相对宽/高，0..1）+ 匹配分数（越大越像）+ 形状种类（round / plain） */
    data class Hit(val cx: Float, val cy: Float, val score: Float, val kind: String = "round")

    /** 0.18.67：两种形状都找——先圆环 ✕（淘宝样本），找不到再找纯 ✕（无圆环） */
    fun find(lum: IntArray, w: Int, h: Int): Hit? =
        findRoundX(lum, w, h) ?: findPlainX(lum, w, h)

    /** 圈外亮度必须 ≤ 这个值（外面得是被遮罩压暗的背景） */
    const val OUT_DARK_MAX = 70

    /** 圆环比圈外至少亮这么多 */
    const val RING_MIN_DIFF = 50

    /** 圈内对角（✕ 笔画）比轴心方向至少亮这么多 */
    const val CROSS_MIN_DIFF = 25

    /**
     * 分数下限：真圆 ✕ 的分数在 ~68（淘宝飞猪弹窗样本）；普通文字/图标偶尔凑出圈+叉的
     * 形状（0.18.64 模拟器 overlay_nox 实测：「无圆形 ✕」标题里的 ✕ 字形得到 21.7），
     * 这种低分候选不算，交给返回键兜底。
     */
    const val MIN_SCORE = 35f

    /** 搜索范围：半径 r 从 2% 屏宽到 6% 屏宽 */
    const val R_MIN_RATIO = 0.02f
    const val R_MAX_RATIO = 0.06f

    /** 只在屏幕 y 20%~95% 范围找（避开状态栏/顶部导航） */
    const val Y_MIN = 0.20f
    const val Y_MAX = 0.95f

    /**
     * 找圆形 ✕。lum：w×h 灰度亮度网格（0..255），返回最佳命中或 null。
     * w/h 太小时直接返回 null（下采样得太小，形状看不出来）。
     */
    fun findRoundX(lum: IntArray, w: Int, h: Int): Hit? {
        if (w < 60 || h < 60 || lum.size != w * h) return null
        val rMin = maxOf(5, (w * R_MIN_RATIO).toInt())
        val rMax = minOf(w / 4, (w * R_MAX_RATIO).toInt())
        if (rMax < rMin) return null
        val y0 = maxOf(0, (h * Y_MIN).toInt())
        val y1 = minOf(h - 1, (h * Y_MAX).toInt())
        var best: Hit? = null
        var bestScore = 0f
        for (r in rMin..rMax) {
            val ring = offsets(16, 0.0, r.toDouble())
            val out = offsets(8, 0.39, r * 1.55)
            val diag = offsets(4, Math.PI / 4, r * 0.32)
            val axis = offsets(4, 0.0, r * 0.32)
            val cxMin = r * 2
            val cxMax = w - r * 2
            if (cxMax <= cxMin) continue
            var cy = y0
            while (cy < y1) {
                var cx = cxMin
                while (cx < cxMax) {
                    val ringAvg = avg(lum, w, h, cx, cy, ring)
                    if (ringAvg >= 0) {
                        val outAvg = avg(lum, w, h, cx, cy, out)
                        if (outAvg >= 0 && outAvg <= OUT_DARK_MAX && ringAvg - outAvg >= RING_MIN_DIFF) {
                            val diagAvg = avg(lum, w, h, cx, cy, diag)
                            val axisAvg = avg(lum, w, h, cx, cy, axis)
                            if (diagAvg >= 0 && axisAvg >= 0 && diagAvg - axisAvg >= CROSS_MIN_DIFF) {
                                val score = (ringAvg - outAvg).toFloat() * (diagAvg - axisAvg) / (outAvg + 10f)
                                if (score >= MIN_SCORE && score > bestScore) {
                                    bestScore = score
                                    best = Hit((cx + 0.5f) / w, (cy + 0.5f) / h, score)
                                }
                            }
                        }
                    }
                    cx += 2
                }
                cy += 2
            }
        }
        return best
    }

    // ———— 0.18.67：形状泛化——纯 ✕（无圆环） ————

    /** 纯 ✕ 判据：对角笔画比圈外暗底至少亮这么多 */
    const val PLAIN_DIAG_OUT_MIN = 80

    /** 纯 ✕ 判据：对角（笔画）比正上下左右（空白）至少亮这么多 */
    const val PLAIN_DIAG_AXIS_MIN = 40

    /** 纯 ✕ 的分数下限（比圆环 ✕ 的 MIN_SCORE 严：模拟器 overlay_nox 的卡片文字最高才 57 分，真 ✕ 209） */
    const val PLAIN_MIN_SCORE = 100f

    /** 纯 ✕ 周围亮格占比上限：真 ✕ 是细笔画（~0.15），整块白卡片里瞎凑的（>0.55）不算 */
    const val PLAIN_BRIGHT_FRAC_MAX = 0.55f

    /**
     * 0.18.67：找「纯 ✕」——两条斜笔画亮、正上下左右是暗的空白、周围也是暗遮罩。
     *
     * 阈值比圆环 ✕ 更严（对角比周围亮 ≥80、对角比轴向 ≥40）：被压暗的页面上文字里也
     * 可能有「✕」字形（0.18.64 那个 21.7 分的误配就是这么来的），阈值低了就会误点。
     */
    fun findPlainX(lum: IntArray, w: Int, h: Int): Hit? {
        if (w < 60 || h < 60 || lum.size != w * h) return null
        val rMin = maxOf(5, (w * R_MIN_RATIO).toInt())
        val rMax = minOf(w / 4, (w * R_MAX_RATIO).toInt())
        if (rMax < rMin) return null
        val y0 = maxOf(0, (h * Y_MIN).toInt())
        val y1 = minOf(h - 1, (h * Y_MAX).toInt())
        var best: Hit? = null
        var bestScore = 0f
        for (r in rMin..rMax) {
            // 对角：两条笔画在 0.45r 与 0.85r 各采 4 个点；轴向：正上下左右同半径；外面：1.4r 八方向
            val diag = offsets(4, Math.PI / 4, r * 0.45) + offsets(4, Math.PI / 4, r * 0.85)
            val axis = offsets(4, 0.0, r * 0.45) + offsets(4, 0.0, r * 0.85)
            val out = offsets(8, Math.PI / 4, r * 1.4)
            val cxMin = r * 2
            val cxMax = w - r * 2
            if (cxMax <= cxMin) continue
            var cy = y0
            while (cy < y1) {
                var cx = cxMin
                while (cx < cxMax) {
                    val outAvg = avg(lum, w, h, cx, cy, out)
                    if (outAvg >= 0) {
                        val diagAvg = avg(lum, w, h, cx, cy, diag)
                        if (diagAvg >= 0 && diagAvg - outAvg >= PLAIN_DIAG_OUT_MIN) {
                            val axisAvg = avg(lum, w, h, cx, cy, axis)
                            if (axisAvg >= 0 && diagAvg - axisAvg >= PLAIN_DIAG_AXIS_MIN) {
                                val score = (diagAvg - outAvg).toFloat() * (diagAvg - axisAvg) / (outAvg + 10f)
                                if (score >= PLAIN_MIN_SCORE && score > bestScore) {
                                    // 亮格占比：细笔画的 ✕ 亮格少；整块白卡片/文字行会很高
                                    val lim = (outAvg + diagAvg) / 2
                                    val hw = maxOf(2, (r * 1.2f).toInt())
                                    var cnt = 0
                                    var tot = 0
                                    for (yy in maxOf(0, cy - hw)..minOf(h - 1, cy + hw)) {
                                        val row = yy * w
                                        for (xx in maxOf(0, cx - hw)..minOf(w - 1, cx + hw)) {
                                            tot++
                                            if (lum[row + xx] >= lim) cnt++
                                        }
                                    }
                                    if (tot > 0 && cnt.toFloat() / tot <= PLAIN_BRIGHT_FRAC_MAX) {
                                        bestScore = score
                                        best = Hit((cx + 0.5f) / w, (cy + 0.5f) / h, score, "plain")
                                    }
                                }
                            }
                        }
                    }
                    cx += 2
                }
                cy += 2
            }
        }
        return best
    }

    /** 按角度均匀分布的采样点偏移（四舍五入成整数格） */
    private fun offsets(n: Int, angle0: Double, radius: Double): Array<IntArray> =
        Array(n) { i ->
            val a = angle0 + 2 * Math.PI * i / n
            intArrayOf(
                Math.round(cos(a) * radius).toInt(),
                Math.round(sin(a) * radius).toInt(),
            )
        }

    /** 采样点平均亮度；任一点出界返回 -1（该候选作废） */
    private fun avg(lum: IntArray, w: Int, h: Int, cx: Int, cy: Int, off: Array<IntArray>): Int {
        var s = 0
        for (p in off) {
            val x = cx + p[0]
            val y = cy + p[1]
            if (x < 0 || y < 0 || x >= w || y >= h) return -1
            s += lum[y * w + x]
        }
        return s / off.size
    }
}
