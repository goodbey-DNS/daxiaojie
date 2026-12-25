package com.noteatoranges.skipad.core

import kotlin.math.abs

/**
 * 0.18.39：漏跳的无文字开屏页「下次自动采集」——两帧差定位倒计时数字块，给出可点击的中心点。
 *
 * 背景：UC 浏览器的开屏广告页无障碍树只有 2 个节点、没有文字（文本 / 倒计时 / viewId 三条
 * 通道都够不着）。页面上唯一每秒都会变的东西是「跳过 4」里的倒计时数字——广告素材本身
 * 是静态的。同一次开屏内隔 ~0.8s 连截两帧做差，变化块就是那个数字；点它 = 点「跳过」按钮。
 *
 * 安全边界（判错的方向必须是「采不到」而不是「采错」）：
 * - 只认屏幕右上区域（右 55% × 上 25%）里的变化块：跳过按钮都在右上，视频广告的
 *   大面积动画不在这里；
 * - 变化块必须小（宽 ≤ 30% 屏宽、高 ≤ 10% 屏高）——整屏换图（广告切走）不算；
 * - 至少有一个变化块才返回；两帧一致（静态无关页）返回 null；
 * - 只返回归一化坐标，点击与核验在服务里做；核验失败一次即由服务自动停用。
 *
 * 纯 JVM 逻辑，亮度数组直接传入（[lumOf] 把 ARGB 转亮度），方便单测钉死边界。
 */
object AutoRuleCapture {

    /** 判定用的块边长（下采样后的像素） */
    const val BLOCK = 8

    /** 块均亮度差达到这个值算「变了」（0..255） */
    const val DIFF_MIN = 40

    /** 只看右上区域：x ≥ W × LEFT、y ≤ H × TOP */
    /** 0.18.43：ROI 顶边避开状态栏（顶部 5% 屏高：时间/电量/信号图标会变，作业帮误采就是这里） */
    const val REGION_TOP_START = 0.05f

    /** 0.18.43：区域内变化块上限——整页换图（白→黑）在区域内也会大片变化，超过就是页面切换不是倒计时数字 */
    const val MAX_REGION_HITS = 80

    const val REGION_LEFT = 0.45f
    const val REGION_TOP = 0.25f

    /** 变化块包围盒上限（超出说明不是小按钮，是页面/视频在动） */
    const val MAX_BBOX_W = 0.30f
    const val MAX_BBOX_H = 0.10f

    /** 结果：归一化中心点（0..1，相对屏宽 / 屏高） */
    data class Point(val cx: Float, val cy: Float)

    /** ARGB → 亮度（BT.601），与 [PixelMatcher.luminanceOf] 同一套口径 */
    fun lumOf(argb: IntArray): IntArray {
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
     * 两帧亮度图（同尺寸 w×h）→ 变化块中心（归一化）；找不到返回 null。
     */
    fun locate(a: IntArray, b: IntArray, w: Int, h: Int): Point? {
        if (w <= 0 || h <= 0 || a.size != w * h || b.size != w * h) return null
        val x0 = (w * REGION_LEFT).toInt()
        val y1 = (h * REGION_TOP).toInt()
        if (x0 >= w || y1 <= 0) return null
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = -1
        var maxY = -1
        var by = (h * REGION_TOP_START).toInt()
        var hits = 0
        while (by + BLOCK <= y1) {
            var bx = x0
            while (bx + BLOCK <= w) {
                if (blockDiff(a, b, w, bx, by) >= DIFF_MIN) {
                    hits++
                    if (bx < minX) minX = bx
                    if (by < minY) minY = by
                    if (bx + BLOCK > maxX) maxX = bx + BLOCK
                    if (by + BLOCK > maxY) maxY = by + BLOCK
                }
                bx += BLOCK
            }
            by += BLOCK
        }
        if (maxX < 0) return null
        if (hits > MAX_REGION_HITS) return null
        val bw = maxX - minX
        val bh = maxY - minY
        if (bw > w * MAX_BBOX_W || bh > h * MAX_BBOX_H) return null
        // 0.18.48：按钮级最小尺寸——宽高都要 ≥2 块（360 实测首页顶部 18%x2% 的细条被采）
        if (bw < BLOCK * 2 || bh < BLOCK * 2) return null
        return Point(((minX + maxX) / 2f) / w, ((minY + maxY) / 2f) / h)
    }

    /** 块均亮度差的绝对值 */
    private fun blockDiff(a: IntArray, b: IntArray, w: Int, bx: Int, by: Int): Int {
        var sa = 0
        var sb = 0
        var n = 0
        for (y in by until by + BLOCK) {
            val row = y * w
            for (x in bx until bx + BLOCK) {
                sa += a[row + x]
                sb += b[row + x]
                n++
            }
        }
        if (n == 0) return 0
        return abs(sa - sb) / n
    }

    /**
     * 0.18.40 诊断：一帧的平均亮度 + 两帧全屏差统计（变化块数 / 最大块差 / 变化区包围盒占屏比）。
     * 用来分辨「帧全白（没画面）」还是「有变化但被区域/包围盒闸拒了」。
     */
    fun statLine(prev: IntArray?, cur: IntArray, w: Int, h: Int): String {
        if (cur.isEmpty() || w <= 0 || h <= 0) return "empty"
        var sum = 0L
        for (v in cur) sum += v
        val mean = sum / cur.size
        if (prev == null || prev.size != cur.size) return "mean=$mean"
        var cnt = 0
        var maxd = 0
        var minX = Int.MAX_VALUE; var minY = Int.MAX_VALUE; var maxX = -1; var maxY = -1
        var by = 0
        while (by + BLOCK <= h) {
            var bx = 0
            while (bx + BLOCK <= w) {
                val d = blockDiff(prev, cur, w, bx, by)
                if (d > maxd) maxd = d
                if (d >= DIFF_MIN) {
                    cnt++
                    if (bx < minX) minX = bx; if (by < minY) minY = by
                    if (bx + BLOCK > maxX) maxX = bx + BLOCK; if (by + BLOCK > maxY) maxY = by + BLOCK
                }
                bx += BLOCK
            }
            by += BLOCK
        }
        if (cnt == 0) return "mean=$mean blk=0 maxd=$maxd"
        val bw = (maxX - minX) * 100 / w
        val bh = (maxY - minY) * 100 / h
        val bx0 = minX * 100 / w; val by0 = minY * 100 / h
        return "mean=$mean blk=$cnt maxd=$maxd bbox=${bw}%x${bh}% at ${bx0}%,${by0}%"
    }

}
