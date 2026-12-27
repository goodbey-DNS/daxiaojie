package com.noteatoranges.skipad.core

import kotlin.math.cos
import kotlin.math.sin

/**
 * 0.18.64：形状匹配——在截图里找「关闭 ✕」（灰度亮度网格，整屏搜索）。
 *
 * 大白话：原来的像素规则是「拿 72×72 的小方块印章去比对」，印章里大半是 ✕ 背后的页面
 * 内容，内容一变就对不上；这里改成只认 ✕ 这个形状本身：
 * - 圆环：以候选中心为圆心、半径 r 的一圈亮点（比圈外暗背景亮一大截）；
 * - 叉号：圈内对角线方向是亮的笔画、正上下左右方向是暗的（✕ 的四个角）；
 * - 外面很暗：说明在遮罩上（所以只在「遮罩弹窗刚出现」时调用，见 OverlayGate）。
 *
 * 0.18.67：形状泛化——加了「纯 ✕」（无圆环）[findPlainX]。
 *
 * 0.18.68：只认「弹窗区」+ 右上角小区：
 * - 先找亮卡片 [popupZone]（连续亮行 + 列跨度 ≥25%W、取离屏幕中心最近的那块亮块），
 *   搜索范围 = 卡片外扩 4%W 左右、上下，再向下延伸 22%H（弹窗 ✕ 常在卡片正下方）；
 *   卡片之外的正文 / 图片里的 ✕ 字形不再认（1600+ 张真机截图里普通深色页面的亮 ✕
 *   图标/字形能凑出上下分，但不在卡片区就被挡掉）。
 * - 右上角小区（x ≥70%W，y 2%~20%H）单独当「角标 ✕」找（卡片外、贴屏幕右上角的关闭钮）。
 * - 扫描 y 不再写死 20% 起——卡片靠上时（y 10% 起）它的 ✕ 也能扫到；状态栏 / 顶部 10%
 *   以外的亮带由弹窗区规则排除。
 *
 * 输入是下采样后的亮度网格（服务里按 4px 步长取，1220 宽 → 305 格），返回归一化中心点
 * （0..1）。判不出来返回 null（宁可漏点）。
 *
 * 判据来自 2026-12-26 淘宝飞猪礼包弹窗截图（1200×2608，✕ 圆心在 (0.499, 0.762)，
 * 直径约 7% 屏宽，圈外遮罩亮度 ~30、圆环 ~84、叉号 ~109 / 轴心 ~65）。
 * 纯 JVM，单测钉死（含真实截图样本）。
 */
object ShapeFinder {

    /** 结果：归一化中心（相对宽/高，0..1）+ 匹配分数（越大越像）+ 形状种类（round / plain） */
    data class Hit(val cx: Float, val cy: Float, val score: Float, val kind: String = "round")

    /** 搜索矩形（网格像素，含边界） */
    data class Box(val x0: Int, val y0: Int, val x1: Int, val y1: Int)

    /**
     * 0.18.68：两种形状都找——先看弹窗卡片区（圆环 ✕ → 纯 ✕），再看右上角小区（圆环 → 纯 ✕）。
     * 没有卡片、右上角也没有 x 形就算没找到（不再把正文/图片里的 ✕ 字形当关闭钮）。
     */
    fun find(lum: IntArray, w: Int, h: Int): Hit? {
        if (w < 60 || h < 60 || lum.size != w * h) return null
        val card = popupZone(lum, w, h)
        if (card != null) {
            findRoundXIn(lum, w, h, card)?.let { return it }
            findPlainXIn(lum, w, h, card)?.let { return it }
        }
        val corner = cornerZone(w, h)
        findRoundXIn(lum, w, h, corner)?.let { return it }
        return findPlainXIn(lum, w, h, corner)
    }

    // ———— 0.18.68：弹窗区（亮卡片）与右上角小区 ————

    /** 卡片检测的带宽：只看屏幕 y 10%~92%、x 6%~94%（避开状态栏与底部导航） */
    const val CARD_BAND_Y0 = 0.10f
    const val CARD_BAND_Y1 = 0.92f
    const val CARD_BAND_X0 = 0.06f
    const val CARD_BAND_X1 = 0.94f

    /** 卡片亮度：格亮度 ≥ 这个值算亮（遮罩压暗后的页面 ≤~128，亮卡片 ~240+） */
    const val CARD_BRIGHT = 200

    /**
     * 0.18.72：相对亮度——彩色卡片（淘宝红包签到绿卡亮度 ~120 < 200/230）按绝对阈值认不出；
     * 阈值取 min(绝对阈值, max(115, 屏均 + 40))：屏暗时（均值 76 → 116）卡色 120 也算亮。
     */
    const val REL_BRIGHT_FLOOR = 115
    const val REL_BRIGHT_DIFF = 40

    /** 一行算「亮行」：该行（band 内）p90 亮度 ≥ 这个值 */
    const val CARD_ROW_P90 = 230

    /** 卡片最小高度（占屏高）/ 最小宽度（占屏宽） */
    const val CARD_MIN_H = 0.06f
    const val CARD_MIN_W = 0.25f

    /** 亮行断档 ≤ 这么多行仍算同一张卡片（卡片里的暗图/券行会断开 1~3 行） */
    const val CARD_GAP = 3

    /** 搜索区在卡片左右外扩 / 向下延伸的比例 */
    const val ZONE_MARGIN_X = 0.04f
    const val ZONE_BELOW = 0.22f

    /** 右上角小区（角标 ✕ 用）：x 70%~100%，y 4.5%~20%（4.5% 起：避开状态栏图标，overlay_nox 实测
     *  状态栏电池/wifi 图标 y≈2.3% 曾凑出圆环 ✕ 1100 分） */
    const val CORNER_X0 = 0.70f
    const val CORNER_Y0 = 0.045f
    const val CORNER_Y1 = 0.20f

    /**
     * 0.18.68：找「弹窗卡片」并把搜索区算出来。
     *
     * 做法：在屏幕中部逐行看 p90 亮度（亮卡片的白底行 p90 ≥230，被压暗的页面 ≤~150），
     * 连续亮行（断档 ≤3 行合并）里取高 ≥6%H、列跨度 ≥25%W 的亮块，再挑离屏幕中心最近的那块
     * （弹窗卡片在屏幕中部；顶部搜索栏那种贴顶亮带离中心远）。找不到就返回 null——没有卡片
     * 就不碰 ✕ 形状（宁可漏跳）。
     *
     * 返回的是已外扩的搜索矩形：左右各扩 4%W+2 格，上扩同样量，下扩 22%H。
     */
    fun popupZone(lum: IntArray, w: Int, h: Int): Box? {
        if (w < 60 || h < 60 || lum.size != w * h) return null
        val yLo = maxOf(1, (h * CARD_BAND_Y0).toInt())
        val yHi = minOf(h - 2, (h * CARD_BAND_Y1).toInt())
        val xa = maxOf(0, (w * CARD_BAND_X0).toInt())
        val xb = minOf(w - 1, (w * CARD_BAND_X1).toInt())
        val n = xb - xa + 1
        if (n <= 0 || yHi <= yLo) return null

        // 0.18.72：相对阈值——暗屏上的彩色卡片（亮度 ~120）也要认
        val relThr = maxOf(REL_BRIGHT_FLOOR, lum.sum() / lum.size + REL_BRIGHT_DIFF)
        val rowThr = minOf(CARD_ROW_P90, relThr)
        val cellThr = minOf(CARD_BRIGHT, relThr)

        val row = IntArray(n)
        val runs = ArrayList<IntArray>()
        var start = -1
        var lastBright = -1
        for (y in yLo..yHi) {
            val off = y * w
            for (i in 0 until n) row[i] = lum[off + xa + i]
            java.util.Arrays.sort(row)
            val p90 = row[((n - 1) * 9) / 10]
            if (p90 >= rowThr) {
                if (start < 0) start = y
                lastBright = y
            } else if (start >= 0 && y - lastBright > CARD_GAP) {
                runs.add(intArrayOf(start, lastBright))
                start = -1
            }
        }
        if (start >= 0) runs.add(intArrayOf(start, lastBright))
        if (runs.isEmpty()) return null

        val minH = maxOf(6, (h * CARD_MIN_H).toInt())
        val minW = (w * CARD_MIN_W).toInt()
        var bestX0 = -1
        var bestX1 = -1
        var bestY0 = -1
        var bestY1 = -1
        var bestCenterDist = Int.MAX_VALUE
        for (r in runs) {
            val ya = r[0]
            val yb = r[1]
            val rows = yb - ya + 1
            if (rows < minH) continue
            val colCnt = IntArray(w)
            for (y in ya..yb) {
                val off = y * w
                for (x in 0 until w) {
                    if (lum[off + x] >= cellThr) colCnt[x]++
                }
            }
            var c0 = -1
            var c1 = -1
            for (x in 0 until w) {
                if (colCnt[x] * 100 / rows >= 8) {
                    if (c0 < 0) c0 = x
                    c1 = x
                }
            }
            if (c0 < 0 || c1 - c0 + 1 < minW) continue
            val dist = kotlin.math.abs((ya + yb) / 2 - h / 2)
            if (dist < bestCenterDist) {
                bestCenterDist = dist
                bestX0 = c0
                bestX1 = c1
                bestY0 = ya
                bestY1 = yb
            }
        }
        if (bestX0 < 0) return null
        val mx = (w * ZONE_MARGIN_X).toInt() + 2
        val below = (h * ZONE_BELOW).toInt()
        return Box(
            maxOf(0, bestX0 - mx),
            maxOf(0, bestY0 - mx),
            minOf(w - 1, bestX1 + mx),
            minOf(h - 1, bestY1 + below),
        )
    }

    /** 0.18.68：右上角小区（屏幕右上角、避状态栏） */
    fun cornerZone(w: Int, h: Int): Box = Box(
        maxOf(0, (w * CORNER_X0).toInt()),
        maxOf(0, (h * CORNER_Y0).toInt()),
        w - 1,
        minOf(h - 1, (h * CORNER_Y1).toInt()),
    )

    // ———— 圆形 ✕ ————

    /** 圈外亮度必须 ≤ 这个值（外面得是被遮罩压暗的背景） */
    const val OUT_DARK_MAX = 70

    /** 圆环比圈外至少亮这么多 */
    const val RING_MIN_DIFF = 50

    /** 0.18.69：圆心（✕ 两笔画的交点）比轴心空白至少亮这么多——空心「0」/圆环图标中心暗，不算 */
    const val CENTER_MIN_DIFF = 25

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

    /**
     * 找圆形 ✕（只在弹窗卡片区找：先 [popupZone]，含卡片外扩 + 卡片下方延伸）。
     * lum：w×h 灰度亮度网格（0..255），返回最佳命中或 null。
     */
    fun findRoundX(lum: IntArray, w: Int, h: Int): Hit? {
        if (w < 60 || h < 60 || lum.size != w * h) return null
        val zone = popupZone(lum, w, h) ?: return null
        return findRoundXIn(lum, w, h, zone)
    }

    /** 在给定矩形内找圆形 ✕ */
    private fun findRoundXIn(lum: IntArray, w: Int, h: Int, zone: Box): Hit? {
        val rMin = maxOf(5, (w * R_MIN_RATIO).toInt())
        val rMax = minOf(w / 4, (w * R_MAX_RATIO).toInt())
        if (rMax < rMin) return null
        val y0 = maxOf(0, zone.y0)
        val y1 = minOf(h - 1, zone.y1)
        if (y1 < y0) return null
        var best: Hit? = null
        var bestScore = 0f
        for (r in rMin..rMax) {
            val ring = offsets(16, 0.0, r.toDouble())
            val out = offsets(8, 0.39, r * 1.55)
            val diag = offsets(4, Math.PI / 4, r * 0.32)
            val axis = offsets(4, 0.0, r * 0.32)
            val cxMin = maxOf(zone.x0, r * 2)
            val cxMax = minOf(zone.x1, w - r * 2)
            if (cxMax <= cxMin) continue
            var cy = y0
            while (cy <= y1) {
                var cx = cxMin
                while (cx <= cxMax) {
                    val ringAvg = avg(lum, w, h, cx, cy, ring)
                    if (ringAvg >= 0) {
                        val outAvg = avg(lum, w, h, cx, cy, out)
                        if (outAvg >= 0 && outAvg <= OUT_DARK_MAX && ringAvg - outAvg >= RING_MIN_DIFF) {
                            val diagAvg = avg(lum, w, h, cx, cy, diag)
                            val axisAvg = avg(lum, w, h, cx, cy, axis)
                            if (diagAvg >= 0 && axisAvg >= 0 && diagAvg - axisAvg >= CROSS_MIN_DIFF) {
                                // 0.18.69：圆心必须是两条笔画的交点（亮）——空心的「0」字形 / 圆环图标中心是暗的，
                                // 真机 0.18.68 淘宝直播首页过渡帧上圆环图标曾以 79.9/168 分误配（点了进直播间）
                                val centerAvg = lum[cy * w + cx]
                                if (centerAvg - axisAvg >= CENTER_MIN_DIFF) {
                                    val score = (ringAvg - outAvg).toFloat() * (diagAvg - axisAvg) / (outAvg + 10f)
                                    if (score >= MIN_SCORE && score > bestScore) {
                                        bestScore = score
                                        best = Hit((cx + 0.5f) / w, (cy + 0.5f) / h, score)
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
     * 0.18.68：只在弹窗卡片区找（[popupZone]），正文/标题里的 ✕ 字形不再认。
     *
     * 阈值比圆环 ✕ 更严（对角比周围亮 ≥80、对角比轴向 ≥40）：被压暗的页面上文字里也
     * 可能有「✕」字形（0.18.64 那个 21.7 分的误配就是这么来的），阈值低了就会误点。
     */
    fun findPlainX(lum: IntArray, w: Int, h: Int): Hit? {
        if (w < 60 || h < 60 || lum.size != w * h) return null
        val zone = popupZone(lum, w, h) ?: return null
        return findPlainXIn(lum, w, h, zone)
    }

    /** 在给定矩形内找纯 ✕ */
    private fun findPlainXIn(lum: IntArray, w: Int, h: Int, zone: Box): Hit? {
        val rMin = maxOf(5, (w * R_MIN_RATIO).toInt())
        val rMax = minOf(w / 4, (w * R_MAX_RATIO).toInt())
        if (rMax < rMin) return null
        val y0 = maxOf(0, zone.y0)
        val y1 = minOf(h - 1, zone.y1)
        if (y1 < y0) return null
        var best: Hit? = null
        var bestScore = 0f
        for (r in rMin..rMax) {
            // 对角：两条笔画在 0.45r 与 0.85r 各采 4 个点；轴向：正上下左右同半径；外面：1.4r 八方向
            val diag = offsets(4, Math.PI / 4, r * 0.45) + offsets(4, Math.PI / 4, r * 0.85)
            val axis = offsets(4, 0.0, r * 0.45) + offsets(4, 0.0, r * 0.85)
            val out = offsets(8, Math.PI / 4, r * 1.4)
            val cxMin = maxOf(zone.x0, r * 2)
            val cxMax = minOf(zone.x1, w - r * 2)
            if (cxMax <= cxMin) continue
            var cy = y0
            while (cy <= y1) {
                var cx = cxMin
                while (cx <= cxMax) {
                    val outAvg = avg(lum, w, h, cx, cy, out)
                    if (outAvg >= 0) {
                        val diagAvg = avg(lum, w, h, cx, cy, diag)
                        if (diagAvg >= 0 && diagAvg - outAvg >= PLAIN_DIAG_OUT_MIN) {
                            val axisAvg = avg(lum, w, h, cx, cy, axis)
                            if (axisAvg >= 0 && diagAvg - axisAvg >= PLAIN_DIAG_AXIS_MIN) {
                                // 0.18.72：圆心也必须是笔画交点（亮）——真机淘宝「你的购物红包」白卡上「¥3.05」
                                // 的数字笔画以 130.5 分骗过 plain（圆心 83 暗）；纯 ✕ 笔画在中心相交（mock 圆心 255）
                                val centerOk = lum[cy * w + cx] - axisAvg >= CENTER_MIN_DIFF
                                if (centerOk) {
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
