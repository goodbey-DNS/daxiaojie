package com.noteatoranges.skipad.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

/** 0.18.64：形状匹配（找关闭 ✕）——含 2026-12-26 淘宝飞猪礼包弹窗真实截图样本；0.18.68 加「弹窗卡片区 / 右上角小区」约束 */
class ShapeFinderTest {

    private fun loadLum(res: String): Triple<IntArray, Int, Int> {
        val img: BufferedImage = ImageIO.read(javaClass.classLoader!!.getResourceAsStream(res)!!)
        val w = img.width; val h = img.height
        // 灰度 PNG 直接取原始采样（getRGB 会经 sRGB 转换，灰度值会偏）
        val lum = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) lum[y * w + x] = img.raster.getSample(x, y, 0) and 0xFF
        return Triple(lum, w, h)
    }

    /** 铺一块亮卡片（白底 240）：弹窗卡片 */
    private fun fillCard(a: IntArray, w: Int, x0: Int, y0: Int, x1: Int, y1: Int, v: Int = 240) {
        for (y in y0..y1) for (x in x0..x1) a[y * w + x] = v
    }

    /** 在 (cx, cy) 画半径 r 的亮 ✕（细笔画：|dx|≈|dy|，线宽 1 格） */
    private fun drawPlainX(a: IntArray, w: Int, cx: Int, cy: Int, r: Int, v: Int = 220) {
        for (y in cy - r - 2..cy + r + 2) for (x in cx - r - 2..cx + r + 2) {
            val dx = kotlin.math.abs(x - cx)
            val dy = kotlin.math.abs(y - cy)
            if (dx <= r && dy <= r && kotlin.math.abs(dx - dy) <= 1) a[y * w + x] = v
        }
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
        // 凑出 21.7 分的弱匹配 → 应返回 null
        val (lum, w, h) = loadLum("overlay_nox_305x678.png")
        assertNull(ShapeFinder.findRoundX(lum, w, h))
        // 0.18.67：纯 ✕ 检测也不能被这个标题字形骗到
        assertNull(ShapeFinder.findPlainX(lum, w, h))
        assertNull(ShapeFinder.find(lum, w, h))
    }

    /** 造一张「暗底 + 亮卡片 + 卡片下方纯白 ✕」的合成亮度图（w=300, h=400, ✕ 中心 (150,300) r=12） */
    private fun synthCardPlainX(): IntArray {
        val w = 300
        val h = 400
        val a = IntArray(w * h) { 40 }
        fillCard(a, w, 40, 110, 260, 280)
        drawPlainX(a, w, 150, 300, 12)
        return a
    }

    @Test
    fun `合成暗底纯叉（无圆环）—— findPlainX 能找到、find 也能找到`() {
        val lum = synthCardPlainX()
        val hit = ShapeFinder.findPlainX(lum, 300, 400)
        assertNotNull("纯 ✕ 应命中", hit)
        assertEquals("plain", hit!!.kind)
        assertEquals(0.50f, hit.cx, 0.05f)
        assertEquals(0.75f, hit.cy, 0.04f)
        val any = ShapeFinder.find(lum, 300, 400)
        assertNotNull("find() 应命中（先圆环后纯叉）", any)
    }

    @Test
    fun `卡片外的正文叉不认 —— 只有卡片时正文里的 ✕ 不算关闭钮`() {
        val w = 300
        val h = 400
        val a = IntArray(w * h) { 40 }
        fillCard(a, w, 40, 110, 260, 280)
        drawPlainX(a, w, 150, 50, 12) // 卡片上方（y 12.5%H）暗底亮 ✕：正文 / 标题里的 ✕ 字形
        assertNull("卡片外正文里的 ✕ 不算", ShapeFinder.findPlainX(a, w, h))
        assertNull(ShapeFinder.find(a, w, h))
    }

    @Test
    fun `右上角小区纯叉也能认（无卡片）`() {
        val w = 300
        val h = 400
        val a = IntArray(w * h) { 40 }
        drawPlainX(a, w, 240, 60, 12) // (0.80W, 0.15H)，右上角小区内
        val hit = ShapeFinder.find(a, w, h)
        assertNotNull("角标 ✕ 应命中", hit)
        assertTrue("命中种类应是 round 或 plain", hit!!.kind == "round" || hit.kind == "plain")
        assertEquals(0.80f, hit.cx, 0.05f)
        assertEquals(0.15f, hit.cy, 0.05f)
        assertNull("卡片区搜索（findPlainX）不认角标", ShapeFinder.findPlainX(a, w, h))
    }

    @Test
    fun `卡片靠上时 y20 百分号以上的叉也能扫到`() {
        val w = 300
        val h = 400
        val a = IntArray(w * h) { 40 }
        fillCard(a, w, 40, 20, 260, 70) // 卡片 y 5%~17.5%
        drawPlainX(a, w, 150, 79, 6) // ✕ 在 y 19.75%（旧搜索下限 20% 之外）
        val hit = ShapeFinder.findPlainX(a, w, h)
        assertNotNull("靠上卡片的 ✕ 应命中", hit)
        assertEquals(0.1975f, hit!!.cy, 0.02f)
    }

    @Test
    fun `全白或全黑画面纯叉也找不到`() {
        assertNull(ShapeFinder.findPlainX(IntArray(300 * 400) { 240 }, 300, 400))
        assertNull(ShapeFinder.findPlainX(IntArray(300 * 400) { 30 }, 300, 400))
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
        // 200×400 网格：底 40；亮卡片 20..180 × 100..250；圆心 (100, 300)、半径 16；圆环+两条对角线亮 220
        val w = 200; val h = 400
        val a = IntArray(w * h) { 40 }
        fillCard(a, w, 20, 100, 180, 250, 235)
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

    @Test
    fun `0点18点69 圆心是暗的空心圆环不算圆叉（真机直播首页误配形态）`() {
        // 300×400：底 40 + 卡片；圆环 220（半径 12）；对角 4 个亮点 (cx±3, cy±3) 220；圆心保持暗 40
        // 旧判据（圆环亮 220 / 圈外 40 / 对角 220-轴 40=180）能拿到 648 分，0.18.69 加圆心亮条件后不算
        val w = 300; val h = 400
        val a = IntArray(w * h) { 40 }
        fillCard(a, w, 40, 110, 260, 280)
        val cx = 150; val cy = 300; val r = 12
        for (y in 0 until h) for (x in 0 until w) {
            val dx = x - cx; val dy = y - cy
            val d = kotlin.math.sqrt((dx * dx + dy * dy).toDouble())
            if (d in (r - 1.5)..(r + 1.5)) a[y * w + x] = 220
        }
        for (sx in intArrayOf(-3, 3)) for (sy in intArrayOf(-3, 3)) a[(cy + sy) * w + cx + sx] = 220
        assertNull("圆心暗的空心圆环不算圆 ✕", ShapeFinder.findRoundX(a, w, h))
    }

    @Test
    fun `0点18点72 相对亮度——暗底中等亮度彩卡（120）也算弹窗卡片区`() {
        // 窗底 60、卡 120（屏均 ~76 → 阈值 max(115, 76+40)=116）；旧绝对阈值 p90≥230 认不出
        val w = 300; val h = 400
        val a = IntArray(w * h) { 60 }
        for (y in 120..280) for (x in 50..250) a[y * w + x] = 120
        assertNotNull("彩卡 zone 应成立", ShapeFinder.popupZone(a, w, h))
    }

    @Test
    fun `0点18点72 纯叉圆心必须是笔画交点——中心暗的对角笔画不算`() {
        // 暗底 40 + 卡片；对角四段亮笔画（半径 4..12、|dx|=|dy|），中心留暗。
        // 旧 plain 判据（r=10：diag 240 / axis 40 / out 40 → 800 分）能过；加圆心闸后不算
        val w = 300; val h = 400
        val a = IntArray(w * h) { 40 }
        fillCard(a, w, 40, 110, 260, 280)
        val cx = 150; val cy = 300
        for (y in 0 until h) for (x in 0 until w) {
            val dx = x - cx; val dy = y - cy
            val d = kotlin.math.sqrt((dx * dx + dy * dy).toDouble())
            if (d >= 4.0 && d <= 12.0 && kotlin.math.abs(kotlin.math.abs(dx) - kotlin.math.abs(dy)) <= 1) a[y * w + x] = 240
        }
        assertNull("中心暗的对角笔画不算纯 ✕", ShapeFinder.findPlainX(a, w, h))
    }
}
