package com.noteatoranges.skipad.core

import java.util.Base64
import kotlin.math.abs

/**
 * 像素规则（截图取点）的匹配核心：纯 JVM，不碰 Android API，可在单测里逐条钉死。
 *
 * 背景（0.18.12）：淘宝「超级吃货卡」弹窗这类页面由 Surface / WebView 自绘，
 * 无障碍节点树里一个节点都没有——文本、viewId、结构路径、页内几何通道全部看不到它。
 * 用户只能在快照截图上长按那个 X，建一条「像素规则」：把长按点周围一小块
 * 降采样成 [GRID]×[GRID] 的亮度签名存进规则，运行时再截图比对，图案还在才点。
 *
 * 为什么只比亮度（不比 RGB）：弹窗的关闭钮常是半透明圆底上的白色 X，圆底后面透出
 * 页面内容（文字、图标）。内容一变，RGB 就跟着变；亮度签名对这种底色变化不敏感
 * （实测淘宝样本里透出的绿色图标亮度差约 20，而 X 笔画与底色的差约 125）。
 *
 * 安全边界（宁可漏跳不可误点）：
 * - 只对规则里的 app 生效（过滤在 RuleStore.pixelRuleBelongs）；
 * - 只在记录点附近搜（[SEARCH_X_RATIO] / [SEARCH_Y_RATIO]），不整屏乱找；
 * - 逐格亮度差超过 [CELL_TOLERANCE] 就不算命中，命中格占比要达到 [MATCH_THRESHOLD]；
 * - 实测淘宝样本：同图自匹配 1.0，无弹窗的探针页最高只有 0.72，阈值 0.90 留了余量。
 */
object PixelMatcher {

    /** 模板格数（[GRID]×[GRID] 个平均亮度） */
    const val GRID = 12

    /** 模板半边长 / 屏幕宽：1200 宽 → 36px（72×72 方块，包住 45px 的 X 加一圈底） */
    const val PATCH_HALF_RATIO = 0.03f

    /** 以记录点为中心，横向最多搜 ±10% 屏宽、纵向 ±8% 屏高 */
    const val SEARCH_X_RATIO = 0.10f
    const val SEARCH_Y_RATIO = 0.08f

    /** 单格平均亮度允许的最大偏差（0..255） */
    const val CELL_TOLERANCE = 36

    /** 命中格占比达到这个值才算图案还在 */
    const val MATCH_THRESHOLD = 0.90f

    /** 搜索步长（像素）：实测偏移 3px 时得分从 1.0 掉到 0.85，步长 2 不会跨过峰值 */
    const val SEARCH_STEP = 2

    /** 一次搜索的结果：中心点（调用方坐标系，通常是截图裁剪区域内的局部坐标）与得分 */
    data class Hit(val cx: Int, val cy: Int, val score: Float)

    /** ARGB 像素 → 亮度（0..255，BT.601） */
    fun luminanceOf(argb: IntArray): IntArray {
        val out = IntArray(argb.size)
        for (i in argb.indices) {
            val c = argb[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            out[i] = (299 * r + 587 * g + 114 * b + 500) / 1000
        }
        return out
    }

    /**
     * 取模板签名：以 (cx, cy) 为中心、半边长 [half] 的方块，切成 grid×grid 格，
     * 每格求平均亮度（0..255）。
     *
     * 格子边界用整数除法算偏移（`i * side / grid`），建模板与回放两边共用同一套
     * 取整方式——一边四舍五入一边整除，边缘格平均亮度会差出十几个单位。
     */
    fun signature(
        lum: IntArray,
        w: Int,
        h: Int,
        cx: Int,
        cy: Int,
        half: Int,
        grid: Int = GRID,
    ): IntArray {
        val out = IntArray(grid * grid)
        val side = half * 2
        val left = cx - half
        val top = cy - half
        for (j in 0 until grid) {
            val y0 = (top + j * side / grid).coerceIn(0, h)
            val y1 = (top + (j + 1) * side / grid).coerceIn(0, h)
            for (i in 0 until grid) {
                val x0 = (left + i * side / grid).coerceIn(0, w)
                val x1 = (left + (i + 1) * side / grid).coerceIn(0, w)
                var sum = 0
                var n = 0
                for (y in y0 until y1) {
                    val row = y * w
                    for (x in x0 until x1) {
                        sum += lum[row + x]
                        n++
                    }
                }
                out[j * grid + i] = if (n > 0) (sum + n / 2) / n else 0
            }
        }
        return out
    }

    /** 模板签名 → Base64（每格一个字节，0..255），存进规则 JSON */
    fun encode(tpl: IntArray): String {
        val bytes = ByteArray(tpl.size) { tpl[it].coerceIn(0, 255).toByte() }
        return Base64.getEncoder().encodeToString(bytes)
    }

    /** Base64 → 模板签名；空串、坏串、长度不对一律返回 null（规则跳过，不猜） */
    fun decode(s: String?): IntArray? {
        if (s.isNullOrBlank()) return null
        return try {
            val bytes = Base64.getDecoder().decode(s)
            if (bytes.size != GRID * GRID) return null
            IntArray(bytes.size) { bytes[it].toInt() and 0xFF }
        } catch (e: Exception) {
            null
        }
    }

    /** 单点得分：在 (cx, cy) 处逐格比亮度，返回命中格占比 0..1 */
    fun scoreAt(
        lum: IntArray,
        w: Int,
        h: Int,
        tpl: IntArray,
        cx: Int,
        cy: Int,
        half: Int,
        grid: Int = GRID,
        tol: Int = CELL_TOLERANCE,
    ): Float {
        if (half <= 0 || cx - half < 0 || cy - half < 0 || cx + half > w || cy + half > h) return 0f
        val side = half * 2
        val left = cx - half
        val top = cy - half
        var matched = 0
        for (j in 0 until grid) {
            val y0 = top + j * side / grid
            val y1 = top + (j + 1) * side / grid
            for (i in 0 until grid) {
                val x0 = left + i * side / grid
                val x1 = left + (i + 1) * side / grid
                val area = (x1 - x0) * (y1 - y0)
                if (area <= 0) continue
                var sum = 0
                for (y in y0 until y1) {
                    val row = y * w
                    for (x in x0 until x1) sum += lum[row + x]
                }
                val v = (sum + area / 2) / area
                if (abs(v - tpl[j * grid + i]) <= tol) matched++
            }
        }
        return matched.toFloat() / (grid * grid)
    }

    /**
     * 在 [expCx]±[rx]、[expCy]±[ry] 的矩形范围内找模板的最佳匹配（不整屏乱找）。
     *
     * 用积分图求每格平均亮度：候选点上万个，逐像素累加会卡主线程。
     * 返回最佳候选（即使低于阈值，调用方自己拿 [MATCH_THRESHOLD] 判）；
     * 搜索窗口完全落在图外时返回 null。
     */
    fun findBest(
        lum: IntArray,
        w: Int,
        h: Int,
        tpl: IntArray,
        expCx: Int,
        expCy: Int,
        half: Int,
        rx: Int,
        ry: Int,
        step: Int = SEARCH_STEP,
        tol: Int = CELL_TOLERANCE,
        grid: Int = GRID,
    ): Hit? {
        if (half <= 0 || w <= half * 2 || h <= half * 2) return null
        if (step <= 0 || tpl.size != grid * grid) return null
        val iw = w + 1
        val integral = IntArray(iw * (h + 1))
        for (y in 0 until h) {
            var rowSum = 0
            val base = (y + 1) * iw
            val prev = y * iw
            val lrow = y * w
            for (x in 0 until w) {
                rowSum += lum[lrow + x]
                integral[base + x + 1] = integral[prev + x + 1] + rowSum
            }
        }
        val x0 = maxOf(half, expCx - rx)
        val x1 = minOf(w - half, expCx + rx)
        val y0 = maxOf(half, expCy - ry)
        val y1 = minOf(h - half, expCy + ry)
        if (x0 > x1 || y0 > y1) return null
        val side = half * 2
        val cells = grid * grid
        var best: Hit? = null
        var cy = y0
        while (cy <= y1) {
            var cx = x0
            while (cx <= x1) {
                val left = cx - half
                val top = cy - half
                var matched = 0
                for (j in 0 until grid) {
                    val cy0 = top + j * side / grid
                    val cy1 = top + (j + 1) * side / grid
                    for (i in 0 until grid) {
                        val cx0 = left + i * side / grid
                        val cx1 = left + (i + 1) * side / grid
                        val area = (cx1 - cx0) * (cy1 - cy0)
                        if (area <= 0) continue
                        val sum = integral[cy1 * iw + cx1] - integral[cy0 * iw + cx1] -
                            integral[cy1 * iw + cx0] + integral[cy0 * iw + cx0]
                        val v = (sum + area / 2) / area
                        if (abs(v - tpl[j * grid + i]) <= tol) matched++
                    }
                }
                val score = matched.toFloat() / cells
                if (best == null || score > best.score) best = Hit(cx, cy, score)
                cx += step
            }
            cy += step
        }
        return best
    }
}
