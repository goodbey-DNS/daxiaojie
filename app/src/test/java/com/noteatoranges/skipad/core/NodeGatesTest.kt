package com.noteatoranges.skipad.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `NodeScanner` 的三道负向闸（中央区域 / 面积 / 文本长度）。
 *
 * 边界值都是「差 1 像素」级别：这些闸决定正文里的「跳过」会不会被点，
 * 在真机上构造一个「中心点恰好压在 70% 上」的页面做不到，只能在这里钉。
 */
class NodeGatesTest {

    private val w = 1220
    private val h = 2712

    // —— 中央主体区 ——

    @Test
    fun `屏幕正中央算中央区`() {
        assertTrue(NodeGates.inCenterRegion(w * 0.5f, h * 0.5f, w, h))
    }

    @Test
    fun `横向边界是开区间`() {
        assertFalse("正好压 30% 算外面", NodeGates.inCenterRegion(w * 0.3f, h * 0.5f, w, h))
        assertTrue(NodeGates.inCenterRegion(w * 0.3f + 1f, h * 0.5f, w, h))
        assertTrue(NodeGates.inCenterRegion(w * 0.7f - 1f, h * 0.5f, w, h))
        assertFalse("正好压 70% 算外面", NodeGates.inCenterRegion(w * 0.7f, h * 0.5f, w, h))
    }

    @Test
    fun `纵向边界是开区间`() {
        assertFalse(NodeGates.inCenterRegion(w * 0.5f, h * 0.2f, w, h))
        assertTrue(NodeGates.inCenterRegion(w * 0.5f, h * 0.2f + 1f, w, h))
        assertTrue(NodeGates.inCenterRegion(w * 0.5f, h * 0.8f - 1f, w, h))
        assertFalse(NodeGates.inCenterRegion(w * 0.5f, h * 0.8f, w, h))
    }

    @Test
    fun `右上角的按钮不算中央区`() {
        // 开屏跳过按钮的典型位置：右上角，两个轴都在区外
        assertFalse(NodeGates.inCenterRegion(w * 0.9f, h * 0.08f, w, h))
    }

    @Test
    fun `左上角的按钮不算中央区`() {
        // 左下/右下同理：只要有一个轴在外面就不是中央
        assertFalse(NodeGates.inCenterRegion(w * 0.05f, h * 0.95f, w, h))
    }

    // —— 面积闸 ——

    @Test
    fun `一平方像素是下限`() {
        // 历史遗留的极松下限（design.md 第 17 条），这里只是钉住现状，不代表它是好值
        assertTrue(NodeGates.areaAllowed(1, 1, 100, 100, 0.01f))
        assertFalse(NodeGates.areaAllowed(0, 1, 100, 100, 0.01f))
        assertFalse(NodeGates.areaAllowed(1, 0, 100, 100, 0.01f))
    }

    @Test
    fun `面积上限是含等号的`() {
        // 100×100 的屏、上限 1% = 100 平方像素
        assertTrue(NodeGates.areaAllowed(10, 10, 100, 100, 0.01f))
        assertFalse(NodeGates.areaAllowed(11, 10, 100, 100, 0.01f))
    }

    @Test
    fun `屏幕尺寸非法时一律拒绝`() {
        assertFalse(NodeGates.areaAllowed(10, 10, 0, 100, 0.5f))
        assertFalse(NodeGates.areaAllowed(10, 10, 100, -1, 0.5f))
    }

    @Test
    fun `真实屏幕上的跳过按钮能过闸`() {
        // 360 清理的「跳过」实测 180×84，上限比例按规则默认 0.02
        assertTrue(NodeGates.areaAllowed(180, 84, w, h, 0.02f))
    }

    @Test
    fun `整屏容器过不了闸`() {
        assertFalse(NodeGates.areaAllowed(w, h, w, h, 0.02f))
    }

    // —— 文本长度闸 ——

    @Test
    fun `长度正好等于上限放行`() {
        assertTrue(NodeGates.textLengthAllowed(6, 6))
        assertFalse(NodeGates.textLengthAllowed(7, 6))
    }

    @Test
    fun `空文本不算超长`() {
        assertTrue(NodeGates.textLengthAllowed(0, 0))
    }

    // —— 祖先类名闸（parentNames）——

    @Test
    fun `没要求父容器就一律放行`() {
        assertTrue(NodeGates.ancestorAllowed(emptyList(), emptyList()))
        assertTrue(NodeGates.ancestorAllowed(listOf("android.widget.FrameLayout"), emptyList()))
    }

    @Test
    fun `要求了父容器但读不到祖先就不放行`() {
        // 读不到证据时按不通过处理：宁可漏跳，也不要在没证据的情况下动手
        assertFalse(NodeGates.ancestorAllowed(emptyList(), listOf("FrameLayout")))
    }

    @Test
    fun `短名包含匹配`() {
        assertTrue(
            NodeGates.ancestorAllowed(
                listOf("android.widget.LinearLayout", "android.widget.FrameLayout"),
                listOf("FrameLayout"),
            ),
        )
    }

    @Test
    fun `大小写不敏感`() {
        assertTrue(NodeGates.ancestorAllowed(listOf("android.widget.FrameLayout"), listOf("framelayout")))
        assertTrue(NodeGates.ancestorAllowed(listOf("android.widget.FRAMELAYOUT"), listOf("FrameLayout")))
    }

    @Test
    fun `都不匹配就不放行`() {
        assertFalse(
            NodeGates.ancestorAllowed(
                listOf("android.widget.FrameLayout", "android.widget.RelativeLayout"),
                listOf("RecyclerView"),
            ),
        )
    }

    @Test
    fun `任意一层祖先命中即可`() {
        // 按钮在外层横栏里、横栏在广告容器里，只要容器类名对上就算数
        assertTrue(
            NodeGates.ancestorAllowed(
                listOf("android.widget.LinearLayout", "com.bytedance.sdk.SplashAdView"),
                listOf("SplashAdView"),
            ),
        )
    }

    @Test
    fun `要求的名字是空串等于没要求`() {
        assertTrue(NodeGates.ancestorAllowed(listOf("android.widget.FrameLayout"), listOf("")))
    }

    // —— 可点祖先过大时退回点自身 ——

    @Test
    fun `整屏祖先配小按钮时退回点自身`() {
        // 1220×2712 的屏、上限 12%：整屏容器必然超限，144×65 的「跳过」两个字必然合规
        assertTrue(
            NodeGates.shouldFallbackToSelf(
                ancW = w, ancH = h,
                selfW = 144, selfH = 65,
                screenW = w, screenH = h,
                maxAreaRatio = 0.12f,
            ),
        )
    }

    @Test
    fun `祖先本身就合规时不需要退回`() {
        assertFalse(
            NodeGates.shouldFallbackToSelf(
                ancW = 320, ancH = 120,
                selfW = 144, selfH = 65,
                screenW = w, screenH = h,
                maxAreaRatio = 0.12f,
            ),
        )
    }

    @Test
    fun `两边都超限就放弃`() {
        // 祖先整屏、自身也是半屏：点哪儿都不安全，保持「宁可漏跳」
        assertFalse(
            NodeGates.shouldFallbackToSelf(
                ancW = w, ancH = h,
                selfW = w, selfH = h / 2,
                screenW = w, screenH = h,
                maxAreaRatio = 0.12f,
            ),
        )
    }

    @Test
    fun `自身尺寸无效时放弃`() {
        assertFalse(
            NodeGates.shouldFallbackToSelf(
                ancW = w, ancH = h,
                selfW = 0, selfH = 0,
                screenW = w, screenH = h,
                maxAreaRatio = 0.12f,
            ),
        )
    }

    // —— 主界面 / 业务页判定（0.18.0，内置「跳过」文本规则的负向闸） ——

    @Test
    fun `开屏页 个位数节点 只有图与按钮 不算主界面`() {
        assertFalse(
            NodeGates.looksLikeMainPage(
                5,
                listOf("android.widget.FrameLayout", "android.widget.ImageView", "android.widget.Button"),
            ),
        )
    }

    @Test
    fun `节点数超过阈值 算主界面`() {
        assertTrue(NodeGates.looksLikeMainPage(NodeGates.MAIN_PAGE_NODES + 1, listOf("android.widget.FrameLayout")))
    }

    @Test
    fun `节点数正好等于阈值 不因数量判主界面`() {
        assertFalse(NodeGates.looksLikeMainPage(NodeGates.MAIN_PAGE_NODES, listOf("android.widget.FrameLayout")))
    }

    @Test
    fun `页面里有滚动容器 即使节点少也算主界面`() {
        assertTrue(
            NodeGates.looksLikeMainPage(
                8,
                listOf("android.widget.FrameLayout", "androidx.recyclerview.widget.RecyclerView"),
            ),
        )
        assertTrue(
            NodeGates.looksLikeMainPage(
                6,
                listOf("android.widget.ScrollView", "android.widget.LinearLayout"),
            ),
        )
    }

    @Test
    fun `页面里有输入框 算主界面`() {
        assertTrue(
            NodeGates.looksLikeMainPage(
                10,
                listOf("android.widget.FrameLayout", "android.widget.EditText"),
            ),
        )
    }

    @Test
    fun `类名大小写与包前缀不影响判定`() {
        assertTrue(
            NodeGates.looksLikeMainPage(
                12,
                listOf("android.widget.FrameLayout", "androidx.viewpager.widget.ViewPager"),
            ),
        )
    }

    // —— 可点祖先是按钮还是横幅/卡片（0.18.6，codex 审查 P1-3） ——

    @Test
    fun `文字外一圈按钮级祖先 放行`() {
        // 文字 100x40 的「跳过」，按钮 200x80（宽 2 倍、高 2 倍）
        assertTrue(NodeGates.buttonAncestorAllowed(200, 80, 100, 40, 1080, 2400, 0.12f))
    }

    @Test
    fun `整条横幅当可点祖先 即使面积在12pct内也拒绝`() {
        // 文字 100x40，横幅 1080x180 = 7.4% 屏（旧判据会把横幅中心当落点）
        assertFalse(NodeGates.buttonAncestorAllowed(1080, 180, 100, 40, 1080, 2400, 0.12f))
    }

    @Test
    fun `祖先面积超上限或尺寸非法 拒绝`() {
        assertFalse(NodeGates.buttonAncestorAllowed(900, 900, 100, 40, 1080, 2400, 0.12f))
        assertFalse(NodeGates.buttonAncestorAllowed(200, 80, 0, 40, 1080, 2400, 0.12f))
        assertFalse(NodeGates.buttonAncestorAllowed(0, 0, 100, 40, 1080, 2400, 0.12f))
    }

    // —— 主界面闸的贴角例外（0.18.11，京东开屏广告浮层实测） ——

    private val sw = 1200
    private val sh = 2608

    @Test
    fun `京东开屏浮层的跳过钮 贴顶贴右 放行`() {
        // 快照实测：desc「跳过」，bounds (937,0)-(1200,285)，263×285
        assertTrue(NodeGates.cornerSkipButton(937, 0, 1200, 285, sw, sh))
    }

    @Test
    fun `右上跳过带内边距 不放行（探针 N5：top 40dp 右 24dp）`() {
        // 264×144，right=1200-72=1128，top=120
        assertFalse(NodeGates.cornerSkipButton(864, 120, 1128, 264, sw, sh))
    }

    @Test
    fun `不贴右缘或顶缘 不放行`() {
        // 右缘差 1px 出容差（容差 24px：right 必须 >= 1176）
        assertFalse(NodeGates.cornerSkipButton(913, 0, 1175, 285, sw, sh))
        // 顶缘 157px > 156px（6% 屏高，含状态栏区域）
        assertFalse(NodeGates.cornerSkipButton(937, 157, 1200, 285, sw, sh))
    }

    @Test
    fun `贴边容差边界值放行`() {
        assertTrue(NodeGates.cornerSkipButton(937, 0, 1176, 285, sw, sh))
        assertTrue(NodeGates.cornerSkipButton(937, 156, 1200, 285, sw, sh))
    }

    @Test
    fun `内容区从状态栏下 144px 起的贴右按钮 放行（探针 J1）`() {
        // 探针 J1：内容区 top=144、右侧贴边、264×285
        assertTrue(NodeGates.cornerSkipButton(936, 144, 1200, 429, sw, sh))
    }

    @Test
    fun `贴角但尺寸过大 不放行`() {
        // 宽 481 > 480（40% 屏宽）
        assertFalse(NodeGates.cornerSkipButton(719, 0, 1200, 285, sw, sh))
        // 高 418 > 417（16% 屏高）
        assertFalse(NodeGates.cornerSkipButton(937, 0, 1200, 418, sw, sh))
    }

    @Test
    fun `贴左上角或整行 不放行`() {
        assertFalse(NodeGates.cornerSkipButton(0, 0, 263, 285, sw, sh))
        // 整行横幅（1200×120 贴顶）
        assertFalse(NodeGates.cornerSkipButton(0, 0, 1200, 120, sw, sh))
    }

    @Test
    fun `零尺寸或非法屏幕 不放行`() {
        assertFalse(NodeGates.cornerSkipButton(937, 0, 937, 285, sw, sh))
        assertFalse(NodeGates.cornerSkipButton(937, 0, 1200, 0, sw, sh))
        assertFalse(NodeGates.cornerSkipButton(937, 0, 1200, 285, 0, sh))
        assertFalse(NodeGates.cornerSkipButton(937, 0, 1200, 285, sw, 0))
    }

    // —— 0.18.34：纯图开屏的整屏媒体证据（只用于漏跳回执 / 自动快照，不参与点击） ——

    @Test
    fun `整屏图片或视频节点算媒体证据`() {
        assertTrue(NodeGates.fullScreenMedia("android.widget.ImageView", sw, sh, sw, sh))
        assertTrue(NodeGates.fullScreenMedia("com.x.SplashImageView", sw * 3 / 4, sh * 3 / 4, sw, sh))
        assertTrue(NodeGates.fullScreenMedia("android.view.SurfaceView", sw, sh, sw, sh))
        // 半屏是边界：正好 50% 算，少 1 像素不算
        assertTrue(NodeGates.fullScreenMedia("android.widget.VideoView", sw, sh / 2, sw, sh))
    }

    @Test
    fun `半屏以下或非媒体节点不算媒体证据`() {
        assertFalse(NodeGates.fullScreenMedia("android.widget.ImageView", sw, sh / 2 - 1, sw, sh))
        // 宽高各一半只有 25%，不算
        assertFalse(NodeGates.fullScreenMedia("android.widget.ImageView", sw / 2, sh / 2, sw, sh))
        assertFalse(NodeGates.fullScreenMedia("android.widget.TextView", sw, sh, sw, sh))
        assertFalse(NodeGates.fullScreenMedia("", sw, sh, sw, sh))
        assertFalse(NodeGates.fullScreenMedia("android.widget.ImageView", 0, sh, sw, sh))
        assertFalse(NodeGates.fullScreenMedia("android.widget.ImageView", sw, sh, 0, sh))
    }

    // —— 0.18.37：无文字开屏页证据（UC 实测 nodes=2 texts=[]） ——

    @Test
    fun `节点极少无文字铺满屏幕算无文字开屏证据`() {
        // UC 实测形态：2 个节点、无文字、根节点铺满
        assertTrue(NodeGates.bareFullscreenSplash(2, false, sw, sh, sw, sh, false))
        // 边界：4 个节点算，5 个不算
        assertTrue(NodeGates.bareFullscreenSplash(4, false, sw, sh, sw, sh, false))
        assertFalse(NodeGates.bareFullscreenSplash(5, false, sw, sh, sw, sh, false))
        // 铺屏 90% 算，89% 不算（+1 向上取整避免 2712*0.9 的小数截断）
        assertTrue(NodeGates.bareFullscreenSplash(2, false, sw, (sh * 0.9 + 1).toInt(), sw, sh, false))
        assertFalse(NodeGates.bareFullscreenSplash(2, false, sw, (sh * 0.89).toInt(), sw, sh, false))
    }

    @Test
    fun `有文字 像主界面 或零尺寸不算无文字开屏证据`() {
        // 任何节点有文字（哪怕只是「关闭」）就不走这条证据
        assertFalse(NodeGates.bareFullscreenSplash(2, true, sw, sh, sw, sh, false))
        // 像主界面一律不算
        assertFalse(NodeGates.bareFullscreenSplash(2, false, sw, sh, sw, sh, true))
        assertFalse(NodeGates.bareFullscreenSplash(0, false, sw, sh, sw, sh, false))
        assertFalse(NodeGates.bareFullscreenSplash(2, false, 0, sh, sw, sh, false))
        assertFalse(NodeGates.bareFullscreenSplash(2, false, sw, 0, sw, sh, false))
    }
}
