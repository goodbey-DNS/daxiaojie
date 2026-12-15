package com.noteatoranges.skipad.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 页内广告弹窗识别（[PageAdScanner]）的纯逻辑测试。
 *
 * 全部用 1080×2400 的假屏幕与假节点树，不依赖 Android 运行时。
 * 重点是**反例**：误关授权框、支付框比漏关一个广告严重得多，所以每条正例都配一条反例。
 */
class PageAdScannerTest {

    private val screenW = 1080
    private val screenH = 2400

    private val prefixes = listOf("gdt_", "ksad_", "bd_", "csj_", "hiad_", "mimo_", "anythink_", "jad_", "noah_")

    /** 造一个节点；index 由调用方给，parent 用 -1 表示根 */
    private fun n(
        index: Int,
        parent: Int,
        l: Int, t: Int, r: Int, b: Int,
        text: String = "",
        desc: String = "",
        viewId: String = "",
        cls: String = "android.widget.FrameLayout",
        clickable: Boolean = false,
        visible: Boolean = true,
    ) = PageAdScanner.Snap(index, parent, clickable, visible, text, desc, viewId, cls, l, t, r, b)

    /** 屏幕根 + 居中卡片（22% 以上） */
    private fun screen(children: MutableList<PageAdScanner.Snap>) {
        children.add(0, n(0, -1, 0, 0, screenW, screenH))
    }

    @Test
    fun `居中卡片 右上无文字X 卡内有下载按钮 命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            // 卡片：900x1000 = 900,000 ≥ 1080*2400*0.22 = 570,240
            n(1, 0, 90, 700, 990, 1700, cls = "android.widget.LinearLayout"),
            // 广告图：占卡片 90%
            n(2, 1, 100, 710, 980, 1600, cls = "android.widget.ImageView", clickable = true),
            // CTA
            n(3, 1, 200, 1620, 880, 1680, text = "立即下载", clickable = true),
            // 右上 X：60x60，落在卡片上沿 30%（700~1000）与右侧 30%
            n(4, 1, 900, 730, 960, 790, cls = "android.widget.ImageView", clickable = true, viewId = "com.x:id/iv_close"),
        )
        val hit = PageAdScanner.findClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(4, hit!!.index)
    }

    @Test
    fun `卡片只有一个X 没有任何广告迹象 不命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1700),
            n(2, 1, 200, 900, 880, 1000, text = "今天也要加油", cls = "android.widget.TextView"),
            n(3, 1, 900, 730, 960, 790, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `权限弹窗的X 即使有下载字样 也因危险词放弃`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1700),
            n(2, 1, 150, 760, 930, 1500, text = "允许访问你的位置信息\n以便为你推荐附近内容", cls = "android.widget.TextView"),
            n(3, 1, 200, 1560, 880, 1640, text = "立即下载", clickable = true),
            n(4, 1, 900, 730, 960, 790, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `支付弹窗的X 不命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1700),
            n(2, 1, 150, 780, 930, 1400, text = "确认支付 ¥ 128.00", cls = "android.widget.TextView"),
            n(3, 1, 900, 730, 960, 790, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `全屏遮罩 左上X 带SDK前缀 命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            // 全屏遮罩
            n(1, 0, 0, 0, screenW, screenH, cls = "android.widget.FrameLayout"),
            n(2, 1, 0, 0, screenW, 2000, cls = "android.widget.ImageView", clickable = true, viewId = "com.x:id/ksad_splash_ad"),
            // 左上 X
            n(3, 1, 40, 120, 100, 180, cls = "android.widget.ImageView", clickable = true, viewId = "com.x:id/ksad_skip_view"),
        )
        val hit = PageAdScanner.findClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(3, hit!!.index)
    }

    @Test
    fun `纯图弹窗 一个字都没有 也要命中`() {
        // 真实广告弹窗最常见的形态：整块图 + 右上 X，容器里没有任何文本。
        // 0.17.89 第一版只会打出「容器含广告词」，这条路从没被验证过。
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1700),
            // 图片占卡片 90%，无文字
            n(2, 1, 100, 710, 980, 1600, cls = "android.widget.ImageView", clickable = true),
            n(3, 1, 900, 730, 960, 790, cls = "android.widget.ImageView", clickable = true, viewId = "com.x:id/iv_close"),
        )
        val hit = PageAdScanner.findClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(3, hit!!.index)
    }

    @Test
    fun `纯图全屏遮罩 左上X 命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 0, 0, screenW, screenH),
            n(2, 1, 0, 0, screenW, screenH, cls = "android.widget.ImageView", clickable = true),
            n(3, 1, 40, 120, 100, 180, cls = "android.widget.ImageView", clickable = true, viewId = "com.x:id/iv_close"),
        )
        val hit = PageAdScanner.findClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(3, hit!!.index)
    }

    @Test
    fun `WebView 渲染的广告也算像素内容`() {
        // 穿山甲/优量汇的插屏大量用 WebView，无障碍树里只有它一个节点
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 600, 990, 1800),
            n(2, 1, 100, 610, 980, 1700, cls = "android.webkit.WebView"),
            n(3, 1, 900, 630, 960, 690, cls = "android.widget.ImageView", clickable = true, viewId = "com.x:id/iv_close"),
        )
        val hit = PageAdScanner.findClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(3, hit!!.index)
    }

    @Test
    fun `图小文字多的业务卡片不命中`() {
        // 活动页/帮助页：一张小插图 + 一大段说明，不该被当成广告
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 600, 990, 1800),
            n(2, 1, 120, 620, 480, 900, cls = "android.widget.ImageView"),
            n(
                3, 1, 120, 920, 960, 1500,
                text = "本次更新优化了加载速度，修复了若干已知问题，感谢你的使用。如有疑问请联系客服。",
                cls = "android.widget.TextView",
            ),
            n(4, 1, 900, 630, 960, 690, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `圆圈白X 贴在卡片左下角 命中`() {
        // 真实截图形态：淘宝 12.12 消费券弹窗——红卡片占屏一半，左下角一个圆圈内白 X。
        // 只认上沿的老判定会整套漏掉这一类。
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            // 卡片：1080x1300（约 54% 屏），贴在下半屏
            n(1, 0, 0, 900, screenW, 2200, cls = "android.widget.FrameLayout"),
            n(2, 1, 0, 900, screenW, 1700, text = "消费券待领取", cls = "android.widget.TextView"),
            n(3, 1, 100, 1750, 980, 1850, text = "点击立即领取", clickable = true),
            // 左下角圆圈 X：52x52，无文字
            n(4, 1, 40, 2080, 148, 2188, cls = "android.widget.ImageView", clickable = true, viewId = "com.x:id/iv_close"),
        )
        val hit = PageAdScanner.findClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(4, hit!!.index)
    }

    @Test
    fun `圆圈X 用乘号字符也算关闭钮`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1700),
            n(2, 1, 100, 710, 980, 1600, cls = "android.widget.ImageView"),
            n(3, 1, 900, 730, 960, 790, text = "×", clickable = true),
            n(4, 1, 900, 1610, 960, 1670, text = "✕", clickable = true),
        )
        val hit = PageAdScanner.findClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        // 右下那个「✕」也是合法候选；取面积最小的（两个一样大，先命中的胜出）
        assertTrue(hit!!.index == 3 || hit.index == 4)
    }

    @Test
    fun `底部导航图标 全屏页面 不命中`() {
        // 没有卡片层的普通页面：根节点是全屏 FrameLayout，底部一排无文字小图标。
        // 容器上限（88% 屏）与「全屏兜底要求媒体内容」两条共同挡住它。
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 0, 0, screenW, 2000, text = "首页内容", cls = "android.widget.TextView"),
            n(2, 0, 0, 2200, screenW, 2400, cls = "android.widget.LinearLayout"),
            n(3, 2, 60, 2250, 180, 2370, cls = "android.widget.ImageView", clickable = true),
            n(4, 2, 460, 2250, 580, 2370, cls = "android.widget.ImageView", clickable = true),
            n(5, 2, 860, 2250, 980, 2370, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `X 压在弹窗中间 也是唯一候选 命中`() {
        // 位置不固定：这张卡片里的 X 既不在角上、也不贴边，就压在图片中间偏上。
        // 弹窗里只有它一个符合条件的候选（别的都在图片里，没有可点节点），就该点它。
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 60, 640, 1020, 1760),
            n(2, 1, 70, 650, 1010, 1750, cls = "android.widget.ImageView", clickable = true),
            n(3, 1, 470, 900, 610, 1040, cls = "android.widget.ImageView", clickable = true, viewId = "com.x:id/iv_close"),
        )
        val hit = PageAdScanner.findClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(3, hit!!.index)
    }

    @Test
    fun `多个候选时 优先 close 语义的 id 而不是位置最角上的`() {
        // 弹窗里有个「分享」小图标贴着右上角，X 在中间但 id 带 close。
        // 位置只做加分，id 语义优先。
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 60, 640, 1020, 1760),
            n(2, 1, 70, 650, 1010, 1750, cls = "android.widget.ImageView", clickable = true),
            n(3, 1, 940, 660, 1010, 730, cls = "android.widget.ImageView", clickable = true),
            n(4, 1, 470, 1400, 610, 1540, cls = "android.widget.ImageView",
                clickable = true, viewId = "com.x:id/dialog_close"),
        )
        val hit = PageAdScanner.findClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(4, hit!!.index)
    }

    @Test
    fun `圆圈内一个X 44x44 命中`() {
        // 截图里的主流形态：圆圈底 + 一个 ✕，包围盒近似正方形
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 0, 900, screenW, 2200),
            n(2, 1, 0, 900, screenW, 1700, text = "消费券待使用", cls = "android.widget.TextView"),
            n(3, 1, 100, 1750, 980, 1850, text = "去使用", clickable = true),
            n(4, 1, 40, 2080, 148, 2188, cls = "android.widget.ImageView", clickable = true, viewId = "com.x:id/iv_close"),
        )
        val hit = PageAdScanner.findClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(4, hit!!.index)
    }

    @Test
    fun `长条关闭按钮 一眼不是圆圈 不命中`() {
        // 150x50（ratio 3.0）：尺寸都在区间内，但形状是横条，不是圆圈 ✕
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 0, 900, screenW, 2200),
            n(2, 1, 0, 900, screenW, 1700, text = "消费券待使用", cls = "android.widget.TextView"),
            n(3, 1, 460, 1900, 610, 1950, text = "关闭", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `竖排图标 30x100 不命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 0, 900, screenW, 2200),
            n(2, 1, 0, 900, screenW, 1700, text = "消费券待使用", cls = "android.widget.TextView"),
            n(3, 1, 1000, 1500, 1030, 1600, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `圆角方形 46x40 也算圆圈X`() {
        // 真实实现里 44x48、48x42 这类误差很常见
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 0, 900, screenW, 2200),
            n(2, 1, 0, 900, screenW, 1700, text = "消费券待使用", cls = "android.widget.TextView"),
            n(3, 1, 40, 2080, 86, 2120, cls = "android.widget.ImageView", clickable = true, viewId = "com.x:id/iv_close"),
        )
        val hit = PageAdScanner.findClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(3, hit!!.index)
    }

    @Test
    fun `emoji 与 CJK 乘号也算关闭钮`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 0, 900, screenW, 2200),
            n(2, 1, 0, 900, screenW, 1700, text = "消费券待使用", cls = "android.widget.TextView"),
            n(3, 1, 40, 2080, 88, 2128, text = "❌", clickable = true),
            n(4, 1, 900, 2080, 948, 2128, text = "㐅", clickable = true),
        )
        val hit = PageAdScanner.findClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertTrue(hit!!.index == 3 || hit.index == 4)
    }

    @Test
    fun `多候选时 圆形优先于更贴角的竖条`() {
        // 竖条贴角（旧逻辑会选它），圆形在中间偏下（真 X）
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 0, 900, screenW, 2200),
            n(2, 1, 0, 900, screenW, 1700, text = "消费券待使用", cls = "android.widget.TextView"),
            // 贴角的竖条 30x100
            n(3, 1, 1020, 950, 1050, 1050, cls = "android.widget.ImageView", clickable = true),
            // 圆形 44x44，在中间偏下
            n(4, 1, 500, 2000, 544, 2044, cls = "android.widget.ImageView", clickable = true, viewId = "com.x:id/iv_close"),
        )
        val hit = PageAdScanner.findClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(4, hit!!.index)
    }

    @Test
    fun `淘宝底部消费券横幅 右侧X 命中`() {
        // 真机结构（0.17.96 实测，1220x2712 设备）：满宽 117 高横幅，
        // 「3张共186元消费券待使用」+ 去使用(172x78) + ✕(91x91, 宽高比 1.0)
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            // 横幅容器：满宽 117 高，贴底
            n(1, 0, 0, 2300, screenW, 2417, cls = "android.widget.FrameLayout", clickable = true),
            n(2, 1, 26, 2300, 855, 2417, cls = "android.widget.LinearLayout"),
            n(3, 2, 149, 2330, 600, 2386, text = "3张共186元消费券待使用", cls = "android.view.View"),
            // CTA：长条，宽高比 2.2
            n(4, 1, 954, 2320, 1126, 2398, text = "去使用", clickable = true),
            // ✕：近似方形
            n(5, 1, 1026, 2322, 1117, 2413, cls = "android.widget.FrameLayout", clickable = true, viewId = "com.x:id/iv_close"),
        )
        val hit = PageAdScanner.findBannerClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(5, hit!!.index)
    }

    @Test
    fun `顶部网络异常提示条 没有营销词 不命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 0, 60, screenW, 200, cls = "android.widget.FrameLayout", clickable = true),
            n(2, 1, 30, 90, 800, 170, text = "网络异常，请检查网络设置", cls = "android.widget.TextView"),
            n(3, 1, 960, 90, 1050, 180, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findBannerClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `登录引导横幅 危险词否决`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 0, 2300, screenW, 2417, cls = "android.widget.FrameLayout", clickable = true),
            n(2, 1, 30, 2330, 700, 2390, text = "登录后查看更多精彩", cls = "android.widget.TextView"),
            n(3, 1, 1026, 2322, 1117, 2413, cls = "android.widget.FrameLayout", clickable = true),
        )
        assertNull(PageAdScanner.findBannerClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `横幅里有两个方形按钮 没close语义就不动`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 0, 2300, screenW, 2417, cls = "android.widget.FrameLayout", clickable = true),
            n(2, 1, 30, 2330, 700, 2390, text = "消费券待使用", cls = "android.widget.TextView"),
            // 两个近似方形、无文字、无 id 的可点节点
            n(3, 1, 900, 2320, 990, 2410, cls = "android.widget.ImageView", clickable = true),
            n(4, 1, 1000, 2320, 1090, 2410, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findBannerClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `小气泡 面积不足22pct 即使有广告词也不碰`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            // 400x300 = 120,000 < 570,240
            n(1, 0, 600, 1800, 1000, 2100),
            n(2, 1, 620, 1820, 980, 2000, text = "立即下载", clickable = true),
            n(3, 1, 940, 1810, 990, 1860, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `X 独立浮在卡片下沿外 与卡片同级 命中`() {
        // 淘宝消费券弹窗的真实结构：红色卡片和灰圆白 X 是兄弟节点，
        // X 在卡片下沿外侧约 20% 卡高处，没有被任何卡片包住。
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            // 卡片：760x1090
            n(1, 0, 140, 640, 900, 1730, cls = "android.widget.FrameLayout"),
            n(2, 1, 200, 700, 840, 1200, text = "您还有消费券没使用哦", cls = "android.widget.TextView"),
            n(3, 1, 200, 1250, 840, 1400, text = "消费券待使用", cls = "android.widget.TextView"),
            n(4, 1, 200, 1560, 840, 1680, text = "去使用", clickable = true),
            // 独立 X：与卡片同级，贴在卡片下沿外侧约 20% 卡高
            n(5, 0, 500, 1950, 620, 2070, cls = "android.widget.ImageView", clickable = true, viewId = "com.x:id/iv_close"),
        )
        val hit = PageAdScanner.findClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(5, hit!!.index)
    }

    @Test
    fun `离卡片太远的小图标 不命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 140, 640, 900, 1200),
            n(2, 1, 200, 700, 840, 1100, text = "消费券待领取", cls = "android.widget.TextView"),
            // 卡片下沿 1200，这个图标在屏幕最上方，相距远超 25% 卡高
            n(3, 0, 900, 100, 1010, 210, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `尺寸过大的按钮不当成X`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1700),
            n(2, 1, 150, 760, 930, 1600, text = "立即下载", clickable = true),
            // 300x300 > maxSide(172)
            n(3, 1, 620, 730, 920, 1030, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `业务按钮 确定 尺寸小 但不认`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1700),
            n(2, 1, 150, 760, 930, 1600, text = "立即下载", clickable = true),
            n(3, 1, 880, 750, 960, 810, text = "确定", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `多个无语义候选 不按贴角选中而是放弃`() {
        // 0.18.6（codex 审查 P0-2）：候选有没有 close 语义（id / 文字）是硬闸。
        // 弹窗里多个候选全都无语义时，就算有一个贴角也不点——分享/收藏/更多与 ✕ 同形，
        // 位置只用于「同语义候选之间」挑，不能拿来给未知方形图标背书（宁可漏跳）。
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1700),
            n(2, 1, 150, 760, 930, 1600, text = "立即下载", clickable = true),
            // 垂直居中（不算角部）
            n(3, 1, 500, 1150, 560, 1210, cls = "android.widget.ImageView", clickable = true),
            // 右上（角部）
            n(4, 1, 900, 730, 960, 790, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `单候选无语义图标 不命中`() {
        // 商品详情/首页卡片里唯一一个无文字、无 desc、无 close 类 id 的方形小图标
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1700),
            n(2, 1, 150, 760, 930, 1600, text = "立即领取", clickable = true),
            n(3, 1, 900, 730, 960, 790, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `横幅单候选无语义图标 不命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 0, 2300, screenW, 2417, cls = "android.widget.FrameLayout", clickable = true),
            n(2, 1, 30, 2330, 700, 2390, text = "消费券待使用", cls = "android.widget.TextView"),
            n(3, 1, 900, 2320, 990, 2410, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findBannerClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `无文字X 靠容器内图片面积命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1700),
            // 大图占卡片 88%
            n(2, 1, 100, 710, 980, 1590, cls = "android.widget.ImageView"),
            n(3, 1, 900, 730, 960, 790, cls = "android.widget.ImageView", clickable = true, viewId = "com.x:id/iv_close"),
        )
        val hit = PageAdScanner.findClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(3, hit!!.index)
    }

    @Test
    fun `关闭文字按钮 尺寸合规 也算候选`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1700),
            n(2, 1, 150, 760, 930, 1600, text = "立即下载", clickable = true),
            n(3, 1, 860, 720, 970, 800, text = "关闭", clickable = true),
        )
        val hit = PageAdScanner.findClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(3, hit!!.index)
    }

    @Test
    fun `空树与非法尺寸返回空`() {
        assertNull(PageAdScanner.findClose(emptyList(), screenW, screenH, prefixes))
        assertNull(PageAdScanner.findClose(listOf(n(0, -1, 0, 0, 0, 0)), 0, 0, prefixes))
        assertNull(PageAdScanner.bannerProbe(emptyList(), screenW, screenH))
        assertNull(PageAdScanner.bannerProbe(listOf(n(0, -1, 0, 0, 0, 0)), 0, 0))
    }

    /**
     * 中屏满宽红包条（京东首页真实形态的等比缩小）：探针必须报出
     * 「cands=1 但 atEdge=false」——这条横幅不进位置闸，是已知的不关。
     */
    @Test
    fun `中屏满宽红包条 探针报出候选数与位置`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            // 满宽矮条：1080x137 ≈ 5.7% 屏高，中心在 24% 高处
            n(1, 0, 0, 500, screenW, 637, cls = "android.widget.LinearLayout"),
            n(2, 1, 20, 520, 420, 617, text = "惊喜无门槛红包"),
            n(3, 1, 760, 530, 1040, 610, text = "去使用", clickable = true),
            // 右端 60x60 的 ✕，近似方形、可点、无文字
            n(4, 1, 990, 540, 1050, 600, cls = "android.widget.FrameLayout", clickable = true),
        )
        val probe = PageAdScanner.bannerProbe(nodes, screenW, screenH)
        assertNotNull(probe)
        assertTrue(probe!!.contains("cands=1"))
        assertTrue(probe.contains("atEdge=false"))
        // 位置闸不放行：这条横幅现状是「不关」
        assertNull(PageAdScanner.findBannerClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `没有满宽矮条的干净页面 探针返回空`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 40, 300, 1040, 1200, cls = "android.widget.RecyclerView"),
            n(2, 1, 60, 320, 1020, 700, text = "商品标题", clickable = true),
            n(3, 1, 60, 720, 1020, 1100, text = "商品标题二", clickable = true),
        )
        assertNull(PageAdScanner.bannerProbe(nodes, screenW, screenH))
    }

    /**
     * 开屏广告 ≠ 页内弹窗（用户 2026-12-14 明确要求区分）。
     *
     * 开屏的跳过按钮**带文字**，归内置词表那条通道；页内圆圈 ✕ **不带文字**，才归这里。
     * 这条反例：整屏大图 + 方形「跳过」按钮，形态上完全满足页内判据（大容器 + 大图 +
     * 小按钮），一旦漏判就会绕开开屏的热窗口预算、还可能和开屏通道抢着点同一颗。
     * 所以看到跳过语义就整页让出。
     */
    @Test
    fun `开屏页有跳过文字 整页让给开屏通道 不命中`() {
        val splash = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            // 整屏一张广告图
            n(1, 0, 0, 0, screenW, screenH, cls = "android.widget.ImageView"),
            // 右上「跳过」按钮：120x100，近似方形，可点，无 id 无 desc
            n(2, 0, 900, 120, 1020, 220, text = "跳过", clickable = true),
        )
        assertNull(PageAdScanner.findClose(splash, screenW, screenH, prefixes))

        // 对照：同样的几何（大图 + 方形小按钮），页面里没有「跳过」时照常命中，
        // 说明挡住的不是形状，而是「这是开屏页」这个语义
        val popup = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1700, cls = "android.widget.LinearLayout"),
            n(2, 1, 100, 710, 980, 1600, cls = "android.widget.ImageView", clickable = true),
            n(3, 1, 200, 1620, 880, 1680, text = "立即下载", clickable = true),
            n(4, 1, 900, 730, 960, 790, cls = "android.widget.ImageView", clickable = true, viewId = "com.x:id/iv_close"),
        )
        assertNotNull(PageAdScanner.findClose(popup, screenW, screenH, prefixes))
    }

    @Test
    fun `跳过 3 这种带计数的跳过也算开屏 不命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 0, 0, screenW, screenH, cls = "android.widget.ImageView"),
            n(2, 0, 880, 100, 1000, 200, text = "跳过 3", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `向导页文案里含跳过二字 不整页让出 弹窗照常命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 40, 200, 1040, 500, text = "跳过此步骤可稍后在设置中完成", clickable = false),
            n(2, 0, 90, 700, 990, 1700, cls = "android.widget.LinearLayout"),
            n(3, 2, 100, 710, 980, 1600, cls = "android.widget.ImageView", clickable = true),
            n(4, 2, 200, 1620, 880, 1680, text = "立即下载", clickable = true),
            n(5, 2, 900, 730, 960, 790, cls = "android.widget.ImageView", clickable = true, viewId = "com.x:id/iv_close"),
        )
        val hit = PageAdScanner.findClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(5, hit!!.index)
    }

    // —— findCloseProbe（0.18.2：页内通道「为什么没关」现场行） ——

    @Test
    fun `普通页面 无候选无广告词 探针返回空`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 60, 320, 1020, 700, text = "商品标题", clickable = true),
            n(2, 0, 60, 720, 1020, 1100, text = "商品标题二", clickable = true),
        )
        assertNull(PageAdScanner.findCloseProbe(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `有广告词但没有方形小控件 探针报 shapes零 并带出广告词`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1700, cls = "android.widget.LinearLayout"),
            n(2, 1, 100, 710, 980, 1600, cls = "android.widget.ImageView", clickable = true),
            n(3, 1, 200, 1620, 880, 1680, text = "立即下载", clickable = true),
        )
        val p = PageAdScanner.findCloseProbe(nodes, screenW, screenH, prefixes)
        assertNotNull(p)
        assertTrue("实际: $p", p!!.contains("shapes=0"))
        assertTrue("实际: $p", p.contains("words=下载"))
        assertTrue("实际: $p", p.contains("pick=0"))
    }

    @Test
    fun `能命中的弹窗 探针报 pick一 且 findClose 同树命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1700, cls = "android.widget.LinearLayout"),
            n(2, 1, 100, 710, 980, 1600, cls = "android.widget.ImageView", clickable = true),
            n(3, 1, 200, 1620, 880, 1680, text = "立即下载", clickable = true),
            n(4, 1, 900, 730, 960, 790, cls = "android.widget.ImageView", clickable = true, viewId = "com.x:id/iv_close"),
        )
        val p = PageAdScanner.findCloseProbe(nodes, screenW, screenH, prefixes)
        assertNotNull(p)
        assertTrue("实际: $p", p!!.contains("pick=1"))
        assertNotNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `小方块找不到合规容器 探针报 noBox`() {
        // 根容器 1000x2300 ≈ 88.6% 屏：超 88% 上限、又不到 92% 整屏兜底 → 无容器
        val nodes = mutableListOf(
            n(0, -1, 0, 0, 1000, 2300),
            n(1, 0, 20, 20, 80, 80, cls = "android.widget.ImageView", clickable = true, viewId = "com.x:id/iv_close"),
        )
        val p = PageAdScanner.findCloseProbe(nodes, screenW, screenH, prefixes)
        assertNotNull(p)
        assertTrue("实际: $p", p!!.contains("shapes=1"))
        assertTrue("实际: $p", p.contains("noBox=1"))
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    // —— findSelfDrawnClose（0.18.3：抖音商城「狂欢季消费券」自绘整图弹窗，按 1220×2712 等比缩到 1080×2400） ——

    /** 抖音商城弹窗的等比缩小版：desc="弹窗" 容器、12 节点全不可点、✕=104×79 无字 ImageView、无文字证据 */
    private fun douyinMallPopup(): MutableList<PageAdScanner.Snap> = mutableListOf(
        n(0, -1, 0, 0, screenW, screenH),
        n(1, 0, 0, 0, screenW, 2143, desc = "弹窗", cls = "android.view.ViewGroup"),
        n(2, 1, 0, 1057, screenW, 2103, cls = "android.view.ViewGroup"),
        n(3, 2, 941, 1057, 1034, 1127, cls = "android.widget.ImageView"),
        n(4, 2, 292, 1803, 788, 1941, cls = "android.view.ViewGroup"),
        n(5, 2, 333, 1976, 747, 2011, desc = "收下后将放入「券红包」中", cls = "android.view.ViewGroup"),
    )

    @Test
    fun `抖音商城自绘弹窗 弹窗容器加无字方形小图 走自绘通道命中`() {
        val nodes = douyinMallPopup()
        // 现有通道不认它（✕ 不可点）
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
        val hit = PageAdScanner.findSelfDrawnClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(3, hit!!.index)
    }

    @Test
    fun `自绘弹窗内出现可点节点 交回普通通道 不走自绘`() {
        val nodes = douyinMallPopup()
        nodes[4] = n(4, 2, 292, 1803, 788, 1941, cls = "android.view.ViewGroup", clickable = true)
        assertNull(PageAdScanner.findSelfDrawnClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `自绘弹窗容器有危险词 不点`() {
        val nodes = douyinMallPopup()
        nodes.add(n(6, 2, 100, 1200, 900, 1300, text = "开启权限", cls = "android.view.ViewGroup"))
        assertNull(PageAdScanner.findSelfDrawnClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `没有弹窗描述的容器 不走自绘通道`() {
        val nodes = douyinMallPopup()
        nodes[1] = n(1, 0, 0, 0, screenW, 2143, desc = "页面", cls = "android.view.ViewGroup")
        assertNull(PageAdScanner.findSelfDrawnClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `无字方形小图在容器中央而非角部 不点`() {
        val nodes = douyinMallPopup()
        nodes[3] = n(3, 2, 500, 1500, 593, 1570, cls = "android.widget.ImageView")
        assertNull(PageAdScanner.findSelfDrawnClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `带文字的方形图不当关闭钮`() {
        val nodes = douyinMallPopup()
        nodes[3] = n(3, 2, 941, 1057, 1034, 1127, text = "去逛逛", cls = "android.widget.ImageView")
        assertNull(PageAdScanner.findSelfDrawnClose(nodes, screenW, screenH, prefixes))
    }

    // —— findBannerClose 无广告词路径（0.18.4：小米商店「种果树，领水果」自营横幅） ——

    /** 截图真机（1220×2712）等比缩到 1080×2400：卡片 1016×191 贴顶 15.8%，✕=85×58（1.47）id=orchard_banner_close */
    private fun xiaomiOrchardBanner(): MutableList<PageAdScanner.Snap> {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 32, 284, 1048, 475, cls = "android.widget.RelativeLayout", clickable = true),
            n(2, 1, 74, 327, 181, 433, viewId = "com.xiaomi.market:id/orchard_banner_icon", cls = "android.widget.ImageView"),
            n(3, 1, 202, 328, 820, 430, cls = "android.widget.LinearLayout"),
            n(4, 3, 202, 328, 481, 381, text = "种果树，领水果", viewId = "com.xiaomi.market:id/orchard_banner_title", cls = "android.widget.TextView"),
            n(5, 3, 202, 387, 712, 430, text = "多种好礼任你选，最快七天可种成！", viewId = "com.xiaomi.market:id/orchard_banner_subtitle", cls = "android.widget.TextView"),
            n(6, 1, 963, 342, 1048, 400, viewId = "com.xiaomi.market:id/orchard_banner_close", cls = "android.widget.ImageView", clickable = true),
            n(7, 1, 851, 342, 1006, 417, text = "去果园", viewId = "com.xiaomi.market:id/orchard_banner_btn", cls = "android.widget.TextView", clickable = true),
        )
        return nodes
    }

    @Test
    fun `小米果园横幅 无广告词 靠banner与close语义命中`() {
        val nodes = xiaomiOrchardBanner()
        // 现有 findClose 不认它（容器 7.5% 屏）
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
        val hit = PageAdScanner.findBannerClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(6, hit!!.index)
        assertTrue("实际: ${hit.reason}", hit.reason.contains("横幅关闭钮"))
    }

    @Test
    fun `果园横幅探针报出 banner 与候选数`() {
        val probe = PageAdScanner.bannerProbe(xiaomiOrchardBanner(), screenW, screenH)
        assertNotNull(probe)
        assertTrue("实际: $probe", probe!!.contains("word=-"))
        assertTrue("实际: $probe", probe.contains("banner=com.xiaomi.market:id/orchard_banner"))
        assertTrue("实际: $probe", probe.contains("cands=1"))
        assertTrue("实际: $probe", probe.contains("closeSem=1"))
        assertTrue("实际: $probe", probe.contains("atEdge=true"))
    }

    @Test
    fun `横幅无广告词 也没有banner语义 不点`() {
        val nodes = xiaomiOrchardBanner()
        nodes[4] = n(4, 3, 202, 328, 481, 381, text = "种果树，领水果", viewId = "com.xiaomi.market:id/promo_title", cls = "android.widget.TextView")
        nodes[5] = n(5, 3, 202, 387, 712, 430, text = "多种好礼任你选，最快七天可种成！", viewId = "com.xiaomi.market:id/promo_subtitle", cls = "android.widget.TextView")
        nodes[6] = n(6, 1, 963, 342, 1048, 400, viewId = "com.xiaomi.market:id/close_btn", cls = "android.widget.ImageView", clickable = true)
        nodes[7] = n(7, 1, 851, 342, 1006, 417, text = "去看看", viewId = "com.xiaomi.market:id/go_btn", cls = "android.widget.TextView", clickable = true)
        nodes[2] = n(2, 1, 74, 327, 181, 433, viewId = "com.xiaomi.market:id/icon", cls = "android.widget.ImageView")
        assertNull(PageAdScanner.findBannerClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `果园横幅内有危险词 不点`() {
        val nodes = xiaomiOrchardBanner()
        nodes.add(n(8, 3, 202, 430, 712, 474, text = "登录后领取", cls = "android.widget.TextView"))
        assertNull(PageAdScanner.findBannerClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `横幅无广告词 close语义候选不唯一 不点`() {
        val nodes = xiaomiOrchardBanner()
        // 再加一个 close 语义的方形小按钮
        nodes.add(n(8, 1, 870, 345, 940, 415, viewId = "com.xiaomi.market:id/orchard_banner_close2", cls = "android.widget.ImageView", clickable = true))
        assertNull(PageAdScanner.findBannerClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `横幅无广告词 方形按钮没有close语义 不点`() {
        val nodes = xiaomiOrchardBanner()
        nodes[6] = n(6, 1, 963, 342, 1048, 400, viewId = "com.xiaomi.market:id/orchard_banner_more", cls = "android.widget.ImageView", clickable = true)
        assertNull(PageAdScanner.findBannerClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `横幅无广告词 close语义候选宽高比超1_6 不放宽 不点`() {
        val nodes = xiaomiOrchardBanner()
        // 120×66 → aspect 1.82
        nodes[6] = n(6, 1, 928, 342, 1048, 408, viewId = "com.xiaomi.market:id/orchard_banner_close", cls = "android.widget.ImageView", clickable = true)
        assertNull(PageAdScanner.findBannerClose(nodes, screenW, screenH, prefixes))
    }

    // —— findUpdateCancel（0.18.5：应用升级弹窗 → 点「取消」）——

    /** 迅雷 XUpgradeActivity 形态：标题「发现新版本」+ 说明 + 「取消」「安装」 */
    private fun xunleiUpgradeDialog(): MutableList<PageAdScanner.Snap> = mutableListOf(
        n(0, -1, 0, 0, screenW, screenH),
        n(1, 0, 90, 700, 990, 1500, cls = "android.widget.FrameLayout"),
        n(2, 1, 150, 760, 930, 840, text = "发现新版本", cls = "android.widget.TextView"),
        n(3, 1, 150, 900, 700, 960, text = "修复一些问题", cls = "android.widget.TextView"),
        n(4, 1, 150, 1380, 540, 1460, text = "取消", cls = "android.widget.TextView", clickable = true),
        n(5, 1, 540, 1380, 930, 1460, text = "安装", cls = "android.widget.TextView", clickable = true),
    )

    @Test
    fun `升级弹窗 发现新版本与取消 命中取消钮不点安装`() {
        val hit = PageAdScanner.findUpdateCancel(xunleiUpgradeDialog(), screenW, screenH)
        assertNotNull(hit)
        assertEquals(4, hit!!.index)
        assertTrue("实际: ${hit.reason}", hit.reason.contains("升级弹窗"))
    }

    @Test
    fun `普通确认弹窗 取消与确定 没有升级标题 不命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1500),
            n(2, 1, 150, 760, 930, 840, text = "确认删除该文件？", cls = "android.widget.TextView"),
            n(3, 1, 150, 1380, 540, 1460, text = "取消", cls = "android.widget.TextView", clickable = true),
            n(4, 1, 540, 1380, 930, 1460, text = "确定", cls = "android.widget.TextView", clickable = true),
        )
        assertNull(PageAdScanner.findUpdateCancel(nodes, screenW, screenH))
    }

    @Test
    fun `有升级标题与取消 但没有升级CTA 不命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1500),
            n(2, 1, 150, 760, 930, 840, text = "发现新版本", cls = "android.widget.TextView"),
            n(3, 1, 150, 1380, 540, 1460, text = "取消", cls = "android.widget.TextView", clickable = true),
        )
        assertNull(PageAdScanner.findUpdateCancel(nodes, screenW, screenH))
    }

    @Test
    fun `有升级标题与CTA 但没有取消钮 不命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1500),
            n(2, 1, 150, 760, 930, 840, text = "发现新版本", cls = "android.widget.TextView"),
            n(3, 1, 540, 1380, 930, 1460, text = "立即升级", cls = "android.widget.TextView", clickable = true),
        )
        assertNull(PageAdScanner.findUpdateCancel(nodes, screenW, screenH))
    }

    @Test
    fun `升级弹窗内含危险词 不命中`() {
        val nodes = xunleiUpgradeDialog()
        nodes.add(n(6, 1, 150, 1000, 930, 1060, text = "需登录后升级", cls = "android.widget.TextView"))
        assertNull(PageAdScanner.findUpdateCancel(nodes, screenW, screenH))
    }

    @Test
    fun `升级弹窗容器含列表控件 不命中`() {
        val nodes = xunleiUpgradeDialog()
        nodes.add(n(6, 1, 150, 1000, 930, 1300, cls = "android.widget.RecyclerView"))
        assertNull(PageAdScanner.findUpdateCancel(nodes, screenW, screenH))
    }

    @Test
    fun `升级页在WebView里 不命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 0, 0, screenW, screenH, cls = "android.webkit.WebView"),
            n(2, 1, 150, 760, 930, 840, text = "发现新版本", cls = "android.widget.TextView"),
            n(3, 1, 150, 1380, 540, 1460, text = "取消", cls = "android.widget.TextView", clickable = true),
            n(4, 1, 540, 1380, 930, 1460, text = "立即升级", cls = "android.widget.TextView", clickable = true),
        )
        assertNull(PageAdScanner.findUpdateCancel(nodes, screenW, screenH))
    }

    @Test
    fun `两个取消类按钮 没有精确取消 不命中`() {
        val nodes = xunleiUpgradeDialog()
        nodes[4] = n(4, 1, 150, 1380, 400, 1460, text = "暂不更新", cls = "android.widget.TextView", clickable = true)
        nodes.add(n(6, 1, 420, 1380, 620, 1460, text = "以后再说", cls = "android.widget.TextView", clickable = true))
        assertNull(PageAdScanner.findUpdateCancel(nodes, screenW, screenH))
    }

    @Test
    fun `精确取消与稍后同时存在 优先点取消`() {
        val nodes = xunleiUpgradeDialog()
        nodes.add(n(6, 1, 420, 1380, 600, 1460, text = "稍后", cls = "android.widget.TextView", clickable = true))
        val hit = PageAdScanner.findUpdateCancel(nodes, screenW, screenH)
        assertNotNull(hit)
        assertEquals(4, hit!!.index)
    }

    @Test
    fun `暂不更新含更新二字 仍算取消钮`() {
        val nodes = xunleiUpgradeDialog()
        nodes[4] = n(4, 1, 150, 1380, 400, 1460, text = "暂不更新", cls = "android.widget.TextView", clickable = true)
        nodes[5] = n(5, 1, 540, 1380, 930, 1460, text = "立即更新", cls = "android.widget.TextView", clickable = true)
        val hit = PageAdScanner.findUpdateCancel(nodes, screenW, screenH)
        assertNotNull(hit)
        assertEquals(4, hit!!.index)
    }

    @Test
    fun `应用商店应用升级列表页 升级与忽略 无新版本标题 不命中`() {
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 0, 0, screenW, 300, text = "应用升级", cls = "android.widget.TextView"),
            n(2, 0, 60, 400, 1020, 700, text = "系统桌面", cls = "android.widget.TextView"),
            n(3, 0, 800, 420, 1020, 520, text = "升级", cls = "android.widget.TextView", clickable = true),
            n(4, 0, 200, 720, 500, 780, text = "忽略本次", cls = "android.widget.TextView", clickable = true),
            n(5, 0, 520, 720, 800, 780, text = "永久忽略", cls = "android.widget.TextView", clickable = true),
        )
        assertNull(PageAdScanner.findUpdateCancel(nodes, screenW, screenH))
    }

    @Test
    fun `空树与非法尺寸 升级弹窗返回空`() {
        assertNull(PageAdScanner.findUpdateCancel(emptyList(), screenW, screenH))
        assertNull(PageAdScanner.findUpdateCancel(listOf(n(0, -1, 0, 0, 0, 0)), 0, 0))
    }

    @Test
    fun `自绘弹窗 无广告词也无SDK前缀 不命中`() {
        // 0.18.6（codex 审查 P1-11）：光凭「弹窗」描述 + 面积 + 无字小图不再放行
        val nodes = douyinMallPopup()
        nodes[5] = n(5, 2, 333, 1976, 747, 2011, desc = "确认是否继续", cls = "android.view.ViewGroup")
        assertNull(PageAdScanner.findSelfDrawnClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `自绘弹窗 无广告词但有SDK资源名前缀 仍命中`() {
        val nodes = douyinMallPopup()
        nodes[5] = n(5, 2, 333, 1976, 747, 2011, desc = "确认是否继续", cls = "android.view.ViewGroup")
        nodes[1] = n(1, 0, 0, 0, screenW, 2143, desc = "弹窗", cls = "android.view.ViewGroup",
            viewId = "com.x:id/gdt_popup_root")
        val hit = PageAdScanner.findSelfDrawnClose(nodes, screenW, screenH, prefixes)
        assertNotNull(hit)
        assertEquals(3, hit!!.index)
    }

    // —— 升级弹窗：精确短语 + 整页不算弹窗（0.18.7，codex 审查 P2-14）——

    @Test
    fun `升级弹窗 取消订单这种业务按钮不算取消钮`() {
        // 0.18.7：取消类按钮改为精确短语匹配；「取消订单」含「取消」但不在表里
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1500),
            n(2, 1, 150, 760, 930, 840, text = "发现新版本", cls = "android.widget.TextView"),
            n(3, 1, 150, 1380, 540, 1460, text = "取消订单", cls = "android.widget.TextView", clickable = true),
            n(4, 1, 540, 1380, 930, 1460, text = "立即更新", cls = "android.widget.TextView", clickable = true),
        )
        assertNull(PageAdScanner.findUpdateCancel(nodes, screenW, screenH))
    }

    @Test
    fun `升级弹窗 正文里的更新半截词不算CTA`() {
        // 0.18.7：CTA 也改为精确匹配；「检查更新内容」这种正文不算升级 CTA
        val nodes = mutableListOf(
            n(0, -1, 0, 0, screenW, screenH),
            n(1, 0, 90, 700, 990, 1500),
            n(2, 1, 150, 760, 930, 840, text = "发现新版本", cls = "android.widget.TextView"),
            n(3, 1, 150, 900, 700, 960, text = "检查更新内容", cls = "android.widget.TextView", clickable = true),
            n(4, 1, 150, 1380, 540, 1460, text = "取消", cls = "android.widget.TextView", clickable = true),
        )
        assertNull(PageAdScanner.findUpdateCancel(nodes, screenW, screenH))
    }

    @Test
    fun `升级弹窗 容器铺满整屏 不算弹窗不命中`() {
        // 整页「检查更新」设置页不是弹窗（不能点全屏容器里的「取消」）
        val nodes = mutableListOf(
            n(0, 0, 0, 0, screenW, screenH),
            n(1, 0, 0, 0, screenW, screenH, cls = "android.widget.FrameLayout"),
            n(2, 1, 150, 300, 930, 360, text = "发现新版本", cls = "android.widget.TextView"),
            n(3, 1, 150, 1200, 540, 1300, text = "取消", cls = "android.widget.TextView", clickable = true),
            n(4, 1, 540, 1200, 930, 1300, text = "立即升级", cls = "android.widget.TextView", clickable = true),
        )
        assertNull(PageAdScanner.findUpdateCancel(nodes, screenW, screenH))
    }

    @Test
    fun `升级弹窗内含删除卸载字样 属于危险词不命中`() {
        val nodes = listOf(
            "卸载后将清除全部应用数据",
            "删除本地缓存后不可恢复",
        ).map { txt ->
            val ns = xunleiUpgradeDialog()
            ns.add(n(6, 1, 150, 1000, 930, 1060, text = txt, cls = "android.widget.TextView"))
            ns
        }
        nodes.forEach { assertNull(PageAdScanner.findUpdateCancel(it, screenW, screenH)) }
    }
}
