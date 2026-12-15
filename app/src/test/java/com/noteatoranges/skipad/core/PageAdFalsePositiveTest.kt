package com.noteatoranges.skipad.core

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 误杀模拟：把**正常页面**的结构喂给 [PageAdScanner]，一条都不该命中。
 *
 * 这些不是随便编的树，是按真实 App 最容易被误判的结构摆的：
 * 大图区 + 营销词 + 无文字小图标。真实架构里这个组合到处都是
 * （商品详情页顶图带「领券」标 + 右上分享；视频页全屏播放 + 更多按钮）。
 *
 * 每条 assertNull 失败 = 一次误杀。统计通过率就是**结构级误杀率的倒数**：
 * 12 条里挂 3 条 = 这类结构下 25% 的页面会被点。
 *
 * 局限写在明处：JVM 结构模拟不等于真实 App。真实层级更深、有 WebView、
 * 有动态下发，这里只能回答「同样的结构组合会不会被点」。
 */
class PageAdFalsePositiveTest {

    private val screenW = 1080
    private val screenH = 2400

    private val prefixes = listOf("gdt_", "ksad_", "bd_", "csj_", "hiad_", "mimo_", "anythink_", "jad_", "noah_")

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

    /** 屏幕根 */
    private fun root() = n(0, -1, 0, 0, screenW, screenH)

    @Test
    fun `商品详情页 顶图60pct带领券标 右上分享图标`() {
        val nodes = mutableListOf(
            root(),
            // 商品主图区：1080x1450 ≈ 60% 屏
            n(1, 0, 0, 200, screenW, 1650, cls = "android.widget.ImageView", clickable = true),
            // 图上「领券」标签
            n(2, 1, 60, 1500, 320, 1580, text = "领券 ¥20", cls = "android.widget.TextView"),
            // 右上分享图标：无文字、可点、小，长在图区里
            n(3, 1, 950, 260, 1040, 350, cls = "android.widget.ImageView",
                desc = "分享", clickable = true),
            // 底部购买栏
            n(4, 0, 0, 2250, screenW, 2400, cls = "android.widget.LinearLayout"),
            n(5, 4, 700, 2280, 1050, 2370, text = "立即购买", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `商品详情页 分享图标没有无障碍描述`() {
        // 很多 App 分享图标既无 text 也无 contentDescription，只有 id 和类名
        val nodes = mutableListOf(
            root(),
            n(1, 0, 0, 200, screenW, 1650, cls = "android.widget.ImageView", clickable = true),
            n(2, 1, 60, 1500, 320, 1580, text = "满300减50", cls = "android.widget.TextView"),
            n(3, 1, 950, 260, 1040, 350, cls = "android.widget.ImageView",
                viewId = "com.taobao:id/tb_share", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `搜索列表页 商品卡带领券 右上更多图标`() {
        val nodes = mutableListOf(
            root(),
            n(1, 0, 0, 300, screenW, 1200, cls = "android.widget.FrameLayout"),
            n(2, 1, 0, 300, 500, 1000, cls = "android.widget.ImageView", clickable = true),
            n(3, 1, 520, 320, 1000, 400, text = "限量领券", cls = "android.widget.TextView"),
            n(4, 1, 520, 420, 1000, 500, text = "¥ 89.00", cls = "android.widget.TextView"),
            n(5, 1, 980, 310, 1060, 390, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `视频播放页 全屏画面 右上更多按钮`() {
        val nodes = mutableListOf(
            root(),
            n(1, 0, 0, 0, screenW, screenH, cls = "android.widget.FrameLayout"),
            n(2, 1, 0, 0, screenW, 1600, cls = "android.widget.SurfaceView", clickable = true),
            // 右侧「更多」：无文字、可点、小
            n(3, 1, 950, 700, 1040, 790, cls = "android.widget.ImageView", clickable = true),
            // 底部进度条与会话控件
            n(4, 1, 0, 2200, screenW, 2300, cls = "android.widget.SeekBar"),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `直播页 全屏画面 右侧一列互动图标`() {
        val nodes = mutableListOf(
            root(),
            n(1, 0, 0, 0, screenW, screenH, cls = "android.widget.FrameLayout"),
            n(2, 1, 0, 0, screenW, screenH, cls = "android.widget.TextureView", clickable = true),
            n(3, 1, 940, 1200, 1030, 1290, cls = "android.widget.ImageView", clickable = true),
            n(4, 1, 940, 1400, 1030, 1490, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `活动落地页 banner带满减 右上更多`() {
        val nodes = mutableListOf(
            root(),
            n(1, 0, 0, 150, screenW, 1500, cls = "android.widget.ImageView", clickable = true),
            n(2, 1, 100, 1300, 600, 1380, text = "跨店满减", cls = "android.widget.TextView"),
            n(3, 1, 960, 170, 1050, 260, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `信息流正文 图片加收藏图标`() {
        val nodes = mutableListOf(
            root(),
            n(1, 0, 0, 400, screenW, 1600, cls = "android.widget.FrameLayout"),
            n(2, 1, 0, 400, screenW, 1400, cls = "android.widget.ImageView", clickable = true),
            n(3, 1, 900, 400, 990, 490, cls = "android.widget.ImageView", clickable = true),
            n(4, 1, 60, 1450, 1020, 1580,
                text = "秋天的第一杯奶茶，你喝了吗？评论区聊聊", cls = "android.widget.TextView"),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `订单列表 查看详情按钮`() {
        val nodes = mutableListOf(
            root(),
            n(1, 0, 0, 300, screenW, 900, cls = "android.widget.FrameLayout"),
            n(2, 1, 40, 340, 200, 500, cls = "android.widget.ImageView", clickable = true),
            n(3, 1, 240, 360, 900, 440, text = "订单号 202612130001", cls = "android.widget.TextView"),
            n(4, 1, 700, 780, 1000, 860, text = "查看详情", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `设置页 右侧箭头图标`() {
        val nodes = mutableListOf(
            root(),
            n(1, 0, 0, 300, screenW, 900, cls = "android.widget.LinearLayout"),
            n(2, 1, 60, 320, 600, 400, text = "账号与安全", cls = "android.widget.TextView"),
            n(3, 1, 1000, 330, 1050, 380, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `浏览器网页 全屏WebView加工具栏`() {
        val nodes = mutableListOf(
            root(),
            n(1, 0, 0, 0, screenW, 2150, cls = "android.webkit.WebView"),
            n(2, 0, 0, 2150, screenW, 2300, cls = "android.widget.LinearLayout"),
            n(3, 2, 960, 2170, 1040, 2250, cls = "android.widget.ImageView", clickable = true),
            n(4, 2, 60, 2170, 140, 2250, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `钱包页 余额卡片加小图标`() {
        val nodes = mutableListOf(
            root(),
            n(1, 0, 60, 300, 1020, 1100, cls = "android.widget.FrameLayout"),
            n(2, 1, 100, 340, 500, 420, text = "我的账户", cls = "android.widget.TextView"),
            n(3, 1, 100, 460, 700, 560, text = "余额 ¥ 12,800.00", cls = "android.widget.TextView"),
            n(4, 1, 940, 330, 1010, 400, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    // ———————— 无语义小图标：0.18.6 起不再误点（原「已知误杀」两条改判） ————————
    //
    // 0.18.6（codex 审查 P0-2）：广告 X 与「分享 / 收藏 / 更多」的区别只有语义。
    // 既无文字、无 desc、也无 close 类 id 的小图标，不再被当成关闭钮——即使
    // 所在容器含「立即购买 / 立即领取」等广告词。原来这两条断言 assertNotNull、
    // 把已知误点写成预期；现在改为 assertNull（宁可漏跳，不可误点）。
    // 带语义的同一结构见上面 12 条，全部通过。

    @Test
    fun `商店首页列表 卡片文案带广告二字 点不动`() {
        // 真机实测（2026-12-14 20:16，ac250e7d）：小米商店首页「红果免费短剧」卡片写着
        // 「免费无广告看热门短剧」，整个列表区域被判成广告容器，点开了落地页
        // （com.xiaomi.market/.ui.FloatWebActivity）。列表类容器必须放弃。
        val nodes = mutableListOf(
            root(),
            // 列表区域：1080x1900，挂着多张卡片
            n(1, 0, 0, 300, screenW, 2200, cls = "android.widget.LinearLayout"),
            n(2, 1, 0, 320, screenW, 700, cls = "android.widget.FrameLayout"),
            n(3, 2, 40, 340, 260, 680, cls = "android.widget.ImageView"),
            n(4, 2, 300, 360, 900, 430, text = "红果免费短剧", cls = "android.widget.TextView"),
            n(5, 2, 300, 450, 1000, 520, text = "免费无广告看热门短剧", cls = "android.widget.TextView"),
            n(6, 2, 960, 480, 1060, 560, cls = "android.widget.ImageView", clickable = true),
            // 第二张卡
            n(7, 1, 0, 720, screenW, 1100, cls = "android.widget.FrameLayout"),
            n(8, 7, 40, 740, 260, 1080, cls = "android.widget.ImageView"),
            n(9, 7, 300, 780, 1000, 900, text = "快手极速版", cls = "android.widget.TextView"),
            // 第三张卡
            n(10, 1, 0, 1120, screenW, 1500, cls = "android.widget.FrameLayout"),
            n(11, 10, 40, 1140, 260, 1480, cls = "android.widget.ImageView"),
            n(12, 10, 300, 1180, 1000, 1300, text = "小红书", cls = "android.widget.TextView"),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `淘宝首页 顶部搜索框加红包签到图标行 点不动`() {
        // 真机实测（2026-12-14 20:35，ac250e7d / 0.17.95）：淘宝首页顶部区域含「红包签到」
        // （AD_WORDS 命中「红包」），整块被判成广告容器，点了无文字小图标，弹出商品浮层。
        // 修法：容器里有 EditText/SearchView/RecyclerView 或业务词（搜索/签到/购物车…）→ 放弃。
        val nodes = mutableListOf(
            root(),
            // 首页顶部：1220x1100，含搜索框与图标行
            n(1, 0, 0, 0, screenW, 1600, cls = "android.widget.LinearLayout"),
            n(2, 1, 30, 180, 1100, 320, cls = "android.widget.EditText", clickable = true),
            n(3, 1, 1120, 200, 1200, 300, cls = "android.widget.ImageView", clickable = true),
            // 功能图标行：淘宝闪购 / 淘宝秒杀 / 红包签到 …
            n(4, 1, 60, 400, 260, 620, text = "淘宝闪购", clickable = true),
            n(5, 1, 380, 400, 580, 620, text = "红包签到", clickable = true),
            // 一个无文字的小图标（相机/拍立淘）
            n(6, 1, 900, 380, 990, 470, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `商品详情 立即购买加图区 右上无语义小图标 不再误点`() {
        val nodes = mutableListOf(
            root(),
            n(1, 0, 0, 200, screenW, 1650, cls = "android.widget.ImageView", clickable = true),
            n(2, 1, 60, 1500, 320, 1580, text = "立即购买", cls = "android.widget.TextView"),
            n(3, 1, 950, 260, 1040, 350, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `首页 banner 立即领取 右上无语义图标 不再误点`() {
        val nodes = mutableListOf(
            root(),
            n(1, 0, 0, 300, screenW, 1500, cls = "android.widget.ImageView", clickable = true),
            n(2, 1, 100, 1350, 600, 1430, text = "立即领取", cls = "android.widget.TextView"),
            n(3, 1, 950, 330, 1040, 420, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `同结构但小图标带close类id 仍会命中`() {
        // 有语义的同一结构必须照常命中——收紧只针对「无语义图标」
        val nodes = mutableListOf(
            root(),
            n(1, 0, 0, 200, screenW, 1650, cls = "android.widget.ImageView", clickable = true),
            n(2, 1, 60, 1500, 320, 1580, text = "立即购买", cls = "android.widget.TextView"),
            n(3, 1, 950, 260, 1040, 350, cls = "android.widget.ImageView", clickable = true,
                viewId = "com.x:id/iv_close"),
        )
        assertNotNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }

    @Test
    fun `聊天页 对方发来广告图 图内一个X`() {
        // 真实聊天场景：别人发来的图片（含营销字）+ 图上叠了一个关闭按钮
        val nodes = mutableListOf(
            root(),
            n(1, 0, 60, 400, 700, 1100, cls = "android.widget.FrameLayout"),
            n(2, 1, 60, 400, 700, 1100, cls = "android.widget.ImageView", clickable = true),
            n(3, 1, 620, 420, 690, 490, cls = "android.widget.ImageView", clickable = true),
        )
        assertNull(PageAdScanner.findClose(nodes, screenW, screenH, prefixes))
    }
}
