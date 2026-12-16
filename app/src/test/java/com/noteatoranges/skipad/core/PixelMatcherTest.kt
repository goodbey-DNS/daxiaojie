package com.noteatoranges.skipad.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 像素规则匹配核心（`PixelMatcher`）的 JVM 单测。
 *
 * 这段判定决定「截图里的图案还在不在」——误判为在就是往屏幕上乱点一下，
 * 所以阈值、搜索范围、编码容错都要钉死。用合成图（纯色底 + 亮块）测，
 * 不依赖真机截图，也不碰 Android API。
 */
class PixelMatcherTest {

    /** 造一张纯色亮度图 */
    private fun flat(w: Int, h: Int, v: Int) = IntArray(w * h) { v }

    /** 在亮度图上画一个实心亮块（左闭右开） */
    private fun fill(lum: IntArray, w: Int, x0: Int, y0: Int, x1: Int, y1: Int, v: Int) {
        for (y in y0 until y1) for (x in x0 until x1) lum[y * w + x] = v
    }

    // —— 亮度换算 ——

    @Test
    fun `亮度换算 黑白与三原色`() {
        val out = PixelMatcher.luminanceOf(
            intArrayOf(
                0xFF000000.toInt(), // 黑
                0xFFFFFFFF.toInt(), // 白
                0xFFFF0000.toInt(), // 红
                0xFF00FF00.toInt(), // 绿
                0xFF0000FF.toInt(), // 蓝
            )
        )
        assertEquals(0, out[0])
        assertEquals(255, out[1])
        assertEquals(76, out[2])
        assertEquals(150, out[3])
        assertEquals(29, out[4])
    }

    @Test
    fun `亮度换算忽略 alpha`() {
        val a = PixelMatcher.luminanceOf(intArrayOf(0x00FFFFFF))
        val b = PixelMatcher.luminanceOf(intArrayOf(0xFFFFFFFF.toInt()))
        assertEquals(b[0], a[0])
    }

    // —— 签名 ——

    @Test
    fun `签名取每格平均亮度 亮块内部为亮 外部为底色`() {
        val w = 120
        val h = 120
        val lum = flat(w, h, 50)
        fill(lum, w, 40, 40, 80, 80, 240)
        // half=30 → 60×60 方块（30..90），12 格 → 每格 5px
        // 亮块 40..80 覆盖第 2..9 格，第 0 格仍是底色
        val sig = PixelMatcher.signature(lum, w, h, 60, 60, 30)
        assertEquals(144, sig.size)
        assertEquals(50, sig[0])
        assertEquals(240, sig[2 * 12 + 2])
        assertEquals(240, sig[6 * 12 + 6])
        assertEquals(240, sig[9 * 12 + 9])
        assertEquals(50, sig[1 * 12 + 1])
    }

    @Test
    fun `签名越界部分按图内像素平均 不抛异常`() {
        val lum = flat(40, 40, 100)
        val sig = PixelMatcher.signature(lum, 40, 40, 5, 5, 20)
        assertEquals(144, sig.size)
        // 覆盖到图内的格子都是 100；完全在图外的格子取不到像素，记 0
        assertTrue(sig.any { it == 100 })
        assertTrue(sig.all { it == 100 || it == 0 })
    }

    // —— 编解码 ——

    @Test
    fun `签名编解码往返一致`() {
        val sig = IntArray(144) { (it * 7) % 256 }
        val s = PixelMatcher.encode(sig)
        val back = PixelMatcher.decode(s)
        assertNotNull(back)
        assertTrue(sig.contentEquals(back!!))
    }

    @Test
    fun `解码坏串一律返回 null 不猜`() {
        assertNull(PixelMatcher.decode(null))
        assertNull(PixelMatcher.decode(""))
        assertNull(PixelMatcher.decode("   "))
        assertNull(PixelMatcher.decode("这不是base64"))
        // 长度不对（只编了 10 个字节）也拒绝：规则跳过，不会拿半截模板去比
        val short = PixelMatcher.encode(IntArray(10) { 1 })
        assertNull(PixelMatcher.decode(short))
    }

    // —— 搜索 ——

    @Test
    fun `在记录点附近找到同位置的图案`() {
        val w = 200
        val h = 200
        val lum = flat(w, h, 50)
        // 画一个不对称图案（亮块 + 暗条），避免碰巧对称导致多个同分位置
        fill(lum, w, 100, 100, 120, 120, 240)
        fill(lum, w, 104, 104, 110, 116, 20)
        val tpl = PixelMatcher.signature(lum, w, h, 110, 110, 18)
        val hit = PixelMatcher.findBest(lum, w, h, tpl, 110, 110, 18, 30, 30)
        assertNotNull(hit)
        assertEquals(110, hit!!.cx)
        assertEquals(110, hit.cy)
        assertEquals(1.0f, hit.score, 0.0001f)
        assertTrue(hit.score >= PixelMatcher.MATCH_THRESHOLD)
    }

    @Test
    fun `图案在附近平移后仍能找到 返回平移后的坐标`() {
        val w = 200
        val h = 200
        val lum = flat(w, h, 50)
        fill(lum, w, 130, 100, 150, 120, 240)
        fill(lum, w, 134, 104, 140, 116, 20)
        // 用同一图案在 (110,110) 处取模板
        val base = flat(w, h, 50)
        fill(base, w, 110, 110, 130, 130, 240)
        fill(base, w, 114, 114, 120, 126, 20)
        val tpl = PixelMatcher.signature(base, w, h, 120, 120, 18)
        val hit = PixelMatcher.findBest(lum, w, h, tpl, 120, 120, 18, 30, 30)
        assertNotNull(hit)
        assertEquals(140, hit!!.cx)
        assertEquals(110, hit.cy)
        assertEquals(1.0f, hit.score, 0.0001f)
    }

    @Test
    fun `图案不在时得分低于阈值 不会误判命中`() {
        val w = 200
        val h = 200
        val base = flat(w, h, 50)
        fill(base, w, 80, 80, 120, 120, 240)
        val tpl = PixelMatcher.signature(base, w, h, 100, 100, 18)
        // 当前屏幕是纯色：亮块不在，只有原本就是底色的格子能对上
        val screen = flat(w, h, 50)
        val hit = PixelMatcher.findBest(screen, w, h, tpl, 100, 100, 18, 30, 30)
        assertNotNull(hit)
        assertTrue(hit!!.score < PixelMatcher.MATCH_THRESHOLD)
    }

    @Test
    fun `整体亮度偏移在容差内仍命中 超出容差就不算`() {
        val w = 120
        val h = 120
        val base = flat(w, h, 50)
        fill(base, w, 40, 40, 80, 80, 200)
        val tpl = PixelMatcher.signature(base, w, h, 60, 60, 24)
        // 偏 20：每格差 20 <= 36
        val near = flat(w, h, 70)
        fill(near, w, 40, 40, 80, 80, 220)
        val hitNear = PixelMatcher.findBest(near, w, h, tpl, 60, 60, 24, 10, 10)
        assertEquals(1.0f, hitNear!!.score, 0.0001f)
        // 偏 80：超出容差，只剩本来就接近的格子可能对上
        val far = flat(w, h, 130)
        fill(far, w, 40, 40, 80, 80, 280.coerceAtMost(255))
        val hitFar = PixelMatcher.findBest(far, w, h, tpl, 60, 60, 24, 10, 10)
        assertTrue(hitFar!!.score < PixelMatcher.MATCH_THRESHOLD)
    }

    @Test
    fun `搜索范围完全在屏幕外时返回 null`() {
        val lum = flat(120, 120, 50)
        val tpl = PixelMatcher.signature(lum, 120, 120, 60, 60, 18)
        assertNull(PixelMatcher.findBest(lum, 120, 120, tpl, -500, -500, 18, 5, 5))
        assertNull(PixelMatcher.findBest(lum, 120, 120, tpl, 60, 60, 18, 10, 10, step = 0))
    }

    @Test
    fun `模板长度不对或图太小都返回 null`() {
        val lum = flat(120, 120, 50)
        assertNull(PixelMatcher.findBest(lum, 120, 120, IntArray(10), 60, 60, 18, 10, 10))
        assertNull(PixelMatcher.findBest(flat(20, 20, 50), 20, 20, IntArray(144), 10, 10, 18, 2, 2))
    }

    @Test
    fun `单点得分越界返回 0`() {
        val lum = flat(100, 100, 50)
        val tpl = IntArray(144) { 50 }
        assertEquals(0f, PixelMatcher.scoreAt(lum, 100, 100, tpl, 5, 5, 18), 0.0001f)
        assertEquals(1f, PixelMatcher.scoreAt(lum, 100, 100, tpl, 50, 50, 18), 0.0001f)
    }
}
