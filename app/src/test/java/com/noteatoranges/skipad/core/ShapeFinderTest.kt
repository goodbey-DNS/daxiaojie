package com.noteatoranges.skipad.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

/** 0.18.64：形状匹配（找圆形 ✕ 关闭钮）——含 2026-12-26 淘宝飞猪礼包弹窗真实截图样本 */
class ShapeFinderTest {

    private fun loadLum(res: String): Triple<IntArray, Int, Int> {
        val img: BufferedImage = ImageIO.read(javaClass.classLoader!!.getResourceAsStream(res)!!)
        val w = img.width; val h = img.height
        // 灰度 PNG 直接取原始采样（getRGB 会经 sRGB 转换，灰度值会偏）
        val lum = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) lum[y * w + x] = img.raster.getSample(x, y, 0) and 0xFF
        return Triple(lum, w, h)
    }

    @Test
    fun `淘宝飞猪礼包弹窗真实截图 —— 找到那个圆形叉，圆心在正中下方`() {
        val (lum, w, h) = loadLum("taobao_overlay_300x652.png")
        val hit = ShapeFinder.findRoundX(lum, w, h)
        assertNotNull("应找到圆形 ✕", hit)
        // 截图里 ✕ 圆心 (599,1988) / (1200,2608) = (0.499, 0.762)
        assertEquals(0.499f, hit!!.cx, 0.03f)
        assertEquals(0.762f, hit.cy, 0.03f)
        assertTrue("分数应达到下限", hit.score >= ShapeFinder.MIN_SCORE)
    }

    @Test
    fun `模拟器遮罩弹窗无圆形叉 —— 文字里的叉字形低分误配被 MIN_SCORE 拦下，返回 null`() {
        // 0.18.64 模拟器 overlay_nox 场景截图（305×678 下采样）：只有「无圆形 ✕」标题里的 ✕ 字形
        // 凑出 21.7 分的弱匹配 → 应返回 null，让服务走返回键兜底
        val (lum, w, h) = loadLum("overlay_nox_305x678.png")
        assertNull(ShapeFinder.findRoundX(lum, w, h))
    }

    @Test
    fun `全白画面找不到圆形叉`() {
        val w = 300; val h = 652
        assertNull(ShapeFinder.findRoundX(IntArray(w * h) { 240 }, w, h))
    }

    @Test
    fun `全黑画面找不到圆形叉`() {
        val w = 300; val h = 652
        assertNull(ShapeFinder.findRoundX(IntArray(w * h) { 30 }, w, h))
    }

    @Test
    fun `小尺寸或空数组直接返回 null`() {
        assertNull(ShapeFinder.findRoundX(IntArray(10), 10, 10))
        assertNull(ShapeFinder.findRoundX(IntArray(0), 300, 652))
    }

    @Test
    fun `合成图上的圆环加叉也能找到`() {
        // 200×400 网格：底 40；圆心 (100, 300)、半径 16；圆环+两条对角线亮 220
        val w = 200; val h = 400
        val a = IntArray(w * h) { 40 }
        val cx = 100; val cy = 300
        for (y in 0 until h) for (x in 0 until w) {
            val dx = x - cx; val dy = y - cy
            val d = kotlin.math.sqrt((dx * dx + dy * dy).toDouble())
            if (d in 14.5..17.5) a[y * w + x] = 220
            if (d <= 11.0 && (kotlin.math.abs(kotlin.math.abs(dx) - kotlin.math.abs(dy)) <= 1.2)) a[y * w + x] = 220
        }
        val hit = ShapeFinder.findRoundX(a, w, h)
        assertNotNull("合成圆 ✕ 应命中", hit)
        assertEquals(0.50f, hit!!.cx, 0.05f)
        assertEquals(0.75f, hit.cy, 0.03f)
    }
}
