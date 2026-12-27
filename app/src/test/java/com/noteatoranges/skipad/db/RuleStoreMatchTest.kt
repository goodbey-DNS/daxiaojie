package com.noteatoranges.skipad.db

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 页面匹配的纯逻辑测试。
 *
 * 这行的后果比看起来重：`nodeRulesAsScannerRules` 先用它筛规则，
 * 一旦判错，用户从快照里点选的规则会在引擎里「静默不存在」——
 * 界面上规则还在、开关也是开的，就是从来不生效。没有任何日志会提示这件事。
 *
 * 不依赖 Context、不依赖节点树，所以直接在 JVM 上跑。
 */
class RuleStoreMatchTest {

    @Test
    fun `规则没写页面就对该应用全部页面生效`() {
        assertTrue(RuleStore.activityMatches(null, "com.x.SplashActivity"))
        assertTrue(RuleStore.activityMatches("", "com.x.MainActivity"))
        // 连当前页面为空也算生效：部分 ROM 的窗口事件拿不到类名，
        // 这时如果判 false，用户规则会整片失效
        assertTrue(RuleStore.activityMatches(null, null))
        assertTrue(RuleStore.activityMatches("  ", null))
    }

    @Test
    fun `规则写了页面 但当前页面未知时不能生效`() {
        // 与上一条相反：规则明确绑定页面，就没有理由在不知道页面时动手
        assertFalse(RuleStore.activityMatches("SplashActivity", null))
        assertFalse(RuleStore.activityMatches("SplashActivity", ""))
    }

    @Test
    fun `完整类名精确相等`() {
        assertTrue(
            RuleStore.activityMatches(
                "com.sina.weibo.SplashActivity",
                "com.sina.weibo.SplashActivity",
            )
        )
    }

    @Test
    fun `简写页面名按后缀匹配`() {
        // 快照里存的是完整类名，手输规则时通常只写后两段
        assertTrue(RuleStore.activityMatches("SplashActivity", "com.sina.weibo.SplashActivity"))
        assertTrue(RuleStore.activityMatches(".SplashActivity", "com.sina.weibo.SplashActivity"))
        assertTrue(RuleStore.activityMatches("weibo.SplashActivity", "com.sina.weibo.SplashActivity"))
    }

    @Test
    fun `不同页面不匹配`() {
        assertFalse(RuleStore.activityMatches("SplashActivity", "com.sina.weibo.MainActivity"))
        assertFalse(
            RuleStore.activityMatches("com.sina.weibo.MainActivity", "com.sina.weibo.SplashActivity")
        )
    }

    @Test
    fun `后缀匹配是宽松的 记录在案`() {
        // 这是实现现状，不是期望：endsWith 不带分隔符约束，
        // 所以写 MainActivity 也会命中 SomeMainActivity。
        // 规则实际由快照生成为完整类名，日常碰不到；这里把它钉住，
        // 将来若收紧成「.分隔」，这条测试会提醒有人误改了行为。
        assertTrue(RuleStore.activityMatches("MainActivity", "com.x.SomeMainActivity"))
    }

    // —— App 隔离（0.18.1 才补：此前只测了 activity 匹配，包名一层没有测试）——

    private fun ruleOf(
        app: String,
        activity: String? = null,
        enabled: Boolean = true,
        id: String = "r1",
    ) = SkipAppRule(
        id = id,
        app = app,
        appLabel = app,
        kind = "node",
        createdAt = 0L,
        activity = activity,
        enabled = enabled,
    )

    @Test
    fun `淘宝规则只在淘宝生效 京东抖音小米都不命中`() {
        val r = ruleOf("com.taobao.taobao")
        assertTrue(RuleStore.ruleBelongsToApp(r, "com.taobao.taobao", "com.taobao.taobao.MainActivity"))
        assertFalse(
            RuleStore.ruleBelongsToApp(r, "com.jingdong.app.mall", "com.jingdong.app.mall.MainFrameActivity"),
        )
        assertFalse(
            RuleStore.ruleBelongsToApp(r, "com.ss.android.ugc.aweme", "com.ss.android.ugc.aweme.MainActivity"),
        )
        assertFalse(RuleStore.ruleBelongsToApp(r, "com.xiaomi.market", null))
    }

    @Test
    fun `包名精确比较 前缀或加后缀都不认`() {
        val r = ruleOf("com.taobao.taobao")
        assertFalse(RuleStore.ruleBelongsToApp(r, "com.taobao.taobao.lite", "x.Y"))
        assertFalse(RuleStore.ruleBelongsToApp(r, "com.taobao", "x.Y"))
        assertFalse(RuleStore.ruleBelongsToApp(r, "com.taobao.taobao2", "x.Y"))
    }

    @Test
    fun `停用的淘宝规则在淘宝也不命中`() {
        val r = ruleOf("com.taobao.taobao", enabled = false)
        assertFalse(RuleStore.ruleBelongsToApp(r, "com.taobao.taobao", "com.taobao.taobao.MainActivity"))
    }

    @Test
    fun `绑定了页面的淘宝规则只在淘宝那一页生效`() {
        val r = ruleOf("com.taobao.taobao", activity = "TaobaoActivity")
        assertTrue(RuleStore.ruleBelongsToApp(r, "com.taobao.taobao", "com.taobao.taobao.TaobaoActivity"))
        assertFalse(RuleStore.ruleBelongsToApp(r, "com.taobao.taobao", "com.taobao.taobao.DetailActivity"))
        assertFalse(
            RuleStore.ruleBelongsToApp(r, "com.jingdong.app.mall", "com.jingdong.app.mall.TaobaoActivity"),
        )
    }

    // —— 阶段匹配（0.18.9：开屏 / 页内隔离）——

    // —— 像素规则（0.18.12：截图取点，只对指定 App 生效）——

    private fun pixelRule(
        app: String,
        activity: String? = null,
        splashOnly: Boolean? = false,
        patch: String? = "AAAA",
        xRatio: Float? = 0.5f,
        yRatio: Float? = 0.78f,
        kind: String = RuleStore.KIND_PIXEL,
        enabled: Boolean = true,
    ) = SkipAppRule(
        id = "p1",
        app = app,
        appLabel = app,
        kind = kind,
        xRatio = xRatio,
        yRatio = yRatio,
        patch = patch,
        createdAt = 0L,
        activity = activity,
        splashOnly = splashOnly,
        enabled = enabled,
    )

    @Test
    fun `淘宝像素规则只在淘宝生效 别的 App 一律不命中`() {
        val r = pixelRule("com.taobao.taobao", splashOnly = true)
        assertTrue(RuleStore.pixelRuleBelongs(r, "com.taobao.taobao", "com.taobao.tao.welcome.Welcome", true))
        assertFalse(RuleStore.pixelRuleBelongs(r, "com.jingdong.app.mall", "com.jd.MainFrameActivity", true))
        assertFalse(RuleStore.pixelRuleBelongs(r, "com.xiaomi.market", null, true))
    }

    @Test
    fun `像素规则按阶段过滤 开屏抓的只在开屏生效`() {
        val r = pixelRule("com.taobao.taobao", splashOnly = true)
        assertTrue(RuleStore.pixelRuleBelongs(r, "com.taobao.taobao", "x.Welcome", true))
        assertFalse(RuleStore.pixelRuleBelongs(r, "com.taobao.taobao", "x.Welcome", false))
    }

    @Test
    fun `像素规则按页面过滤 绑定的页面之外不命中`() {
        val r = pixelRule("com.taobao.taobao", activity = "com.taobao.tao.welcome.Welcome", splashOnly = true)
        assertTrue(RuleStore.pixelRuleBelongs(r, "com.taobao.taobao", "com.taobao.tao.welcome.Welcome", true))
        assertFalse(RuleStore.pixelRuleBelongs(r, "com.taobao.taobao", "com.taobao.MainFrameActivity", true))
        assertFalse(RuleStore.pixelRuleBelongs(r, "com.taobao.taobao", null, true))
    }

    @Test
    fun `缺模板 缺坐标 停用 或不是像素类型都不算像素规则`() {
        val base = pixelRule("com.taobao.taobao", splashOnly = true)
        assertFalse(RuleStore.pixelRuleBelongs(base.copy(patch = null), "com.taobao.taobao", "x", true))
        assertFalse(RuleStore.pixelRuleBelongs(base.copy(patch = " "), "com.taobao.taobao", "x", true))
        assertFalse(RuleStore.pixelRuleBelongs(base.copy(xRatio = null), "com.taobao.taobao", "x", true))
        assertFalse(RuleStore.pixelRuleBelongs(base.copy(yRatio = null), "com.taobao.taobao", "x", true))
        assertFalse(RuleStore.pixelRuleBelongs(base.copy(enabled = false), "com.taobao.taobao", "x", true))
        assertFalse(
            RuleStore.pixelRuleBelongs(base.copy(kind = "node"), "com.taobao.taobao", "x", true),
        )
    }

    @Test
    fun `旧规则没有阶段字段 一律不生效`() {
        // 0.18.73：页内相关已全部删除，规则只认开屏阶段（splashOnly == true）
        assertFalse(RuleStore.phaseMatches(null, true))
        assertFalse(RuleStore.phaseMatches(null, false))
    }

    @Test
    fun `开屏专属规则只在开屏生效`() {
        assertTrue(RuleStore.phaseMatches(true, true))
        assertFalse(RuleStore.phaseMatches(true, false))
    }

    @Test
    fun `页内专属规则已下线 任何阶段都不生效`() {
        assertFalse(RuleStore.phaseMatches(false, false))
        assertFalse(RuleStore.phaseMatches(false, true))
    }

    @Test
    fun `作用域总闸 跨App 跨阶段 一律不放行`() {
        // 0.18.73：页内相关已删除——只认开屏规则（splashOnly == true）
        val splashRule = ruleOf("com.taobao.taobao").copy(splashOnly = true)
        val pageRule = ruleOf("com.taobao.taobao").copy(splashOnly = false)
        val legacy = ruleOf("com.taobao.taobao") // 没阶段字段的旧规则（原按页内）
        assertTrue(RuleStore.ruleScopeAllows(splashRule, "com.taobao.taobao", "x.Any", true))
        assertFalse(RuleStore.ruleScopeAllows(splashRule, "com.taobao.taobao", "x.Any", false))
        // 页内规则 / 旧规则 一律不生效
        assertFalse(RuleStore.ruleScopeAllows(pageRule, "com.taobao.taobao", "x.Any", false))
        assertFalse(RuleStore.ruleScopeAllows(pageRule, "com.taobao.taobao", "x.Any", true))
        assertFalse(RuleStore.ruleScopeAllows(legacy, "com.taobao.taobao", "x.Any", true))
        assertFalse(RuleStore.ruleScopeAllows(legacy, "com.taobao.taobao", "x.Any", false))
        // 别的 App 任何阶段都不行（含前缀/后缀相似包名）
        for (other in listOf("com.jingdong.app.mall", "com.taobao.taobao.lite", "com.taobao")) {
            assertFalse(RuleStore.ruleScopeAllows(splashRule, other, "x.Any", true))
        }
        // 停用的规则自己在采集 App 也不放行
        val off = splashRule.copy(enabled = false)
        assertFalse(RuleStore.ruleScopeAllows(off, "com.taobao.taobao", "x.Any", true))
    }

    @Test
    fun `旧规则迁移提示只挑没记阶段的节点和像素规则`() {
        // 0.18.17：规则页一次性提示要列的旧规则（splashOnly == null 且还会执行）
        val legacyNode = ruleOf("com.taobao.taobao", id = "a")
        val legacyPixel = pixelRule("com.taobao.taobao").copy(splashOnly = null, id = "b")
        val splash = ruleOf("com.taobao.taobao", id = "c").copy(splashOnly = true)
        val page = ruleOf("com.taobao.taobao", id = "d").copy(splashOnly = false)
        val point = ruleOf("com.taobao.taobao", id = "e").copy(kind = "point")
        val out = RuleStore.legacyPhaseRules(listOf(legacyNode, legacyPixel, splash, page, point))
        org.junit.Assert.assertEquals(listOf("a", "b"), out.map { it.id })
    }

    @Test
    fun `像素规则模板列表 主模板在前 附加模板截到 2 个`() {
        val base = pixelRule("com.taobao.taobao").copy(patch = "P0")
        // 没附加模板：只有主模板
        org.junit.Assert.assertEquals(listOf("P0"), RuleStore.pixelSlots(base).map { it.patch })
        // 追加 4 个：最多保留 主 + 2 个
        val withAlts = base.copy(
            altTemplates = listOf(
                PixelTemplate(0.5f, 0.78f, "P1", 0.03f),
                PixelTemplate(0.5f, 0.78f, "P2", 0.03f),
                PixelTemplate(0.5f, 0.78f, "P3", 0.03f),
                PixelTemplate(0.5f, 0.78f, "P4", 0.03f),
            ),
        )
        val slots = RuleStore.pixelSlots(withAlts)
        org.junit.Assert.assertEquals(listOf("P0", "P1", "P2"), slots.map { it.patch })
        org.junit.Assert.assertEquals(RuleStore.MAX_PIXEL_TEMPLATES, slots.size)
        // 空签名的附加模板被跳过
        val hole = base.copy(
            altTemplates = listOf(
                PixelTemplate(0.5f, 0.78f, " ", 0.03f),
                PixelTemplate(0.5f, 0.78f, "P2", 0.03f),
            ),
        )
        org.junit.Assert.assertEquals(listOf("P0", "P2"), RuleStore.pixelSlots(hole).map { it.patch })
        // 不是像素规则 / 主模板缺字段 → 空
        org.junit.Assert.assertTrue(RuleStore.pixelSlots(base.copy(kind = "node")).isEmpty())
        org.junit.Assert.assertTrue(RuleStore.pixelSlots(base.copy(patch = null)).isEmpty())
        org.junit.Assert.assertTrue(RuleStore.pixelSlots(base.copy(xRatio = null)).isEmpty())
    }

    @Test
    fun `页内像素规则已下线 旧像素规则一律不生效`() {
        // 0.18.73：页内删除后，只有开屏像素规则（splashOnly == true）生效
        val r = pixelRule("com.taobao.taobao", splashOnly = false)
        assertFalse(RuleStore.pixelRuleBelongs(r, "com.taobao.taobao", "x.Welcome", true))
        assertFalse(RuleStore.pixelRuleBelongs(r, "com.taobao.taobao", "x.Main", false))
        val legacy = pixelRule("com.taobao.taobao", splashOnly = null)
        assertFalse(RuleStore.pixelRuleBelongs(legacy, "com.taobao.taobao", "x.Splash", true))
        assertFalse(RuleStore.pixelRuleBelongs(legacy, "com.taobao.taobao", "x.Main", false))
        val splashR = pixelRule("com.taobao.taobao", splashOnly = true)
        assertTrue(RuleStore.pixelRuleBelongs(splashR, "com.taobao.taobao", "x.Splash", true))
    }

    // —— 去重比较（0.18.21 审查 P0：sameMatcher 漏比 splashOnly 会静默删另一阶段规则）——

    @Test
    fun `只差阶段的两条规则不是重复 开屏规则不被页内重建删掉`() {
        // 同 App 同页同词：唯一差异是阶段（开屏采 vs 页内采）
        val splash = ruleOf("com.taobao.taobao", activity = "MainTabActivity")
            .copy(splashOnly = true, textContains = "跳过", id = "splash-rule")
        val page = ruleOf("com.taobao.taobao", activity = "MainTabActivity")
            .copy(splashOnly = false, textContains = "跳过", id = "page-rule")
        // add() 的 removeAll { sameMatcher(it, rule) } 不该把另一条判成重复
        assertFalse(sameMatcherOf(splash, page))
        assertFalse(sameMatcherOf(page, splash))
        // 旧规则（没记阶段）与任一显式阶段规则也不同：合并会把旧规则或新规则静默覆盖
        val legacy = ruleOf("com.taobao.taobao", activity = "MainTabActivity")
            .copy(splashOnly = null, textContains = "跳过", id = "legacy-rule")
        assertFalse(sameMatcherOf(splash, legacy))
        assertFalse(sameMatcherOf(legacy, page))
    }

    @Test
    fun `路径规则的窗口号与记录类名参与去重比较`() {
        val base = ruleOf("com.taobao.taobao", activity = "MainTabActivity").copy(
            nodePath = "0/3/1", splashOnly = false, id = "path-a",
        )
        // 同路径但记录的窗口不同（App 改版后浮层窗口换了）→ 两条规则
        val otherWin = base.copy(nodeWinId = 4711, id = "path-b")
        assertFalse(sameMatcherOf(base, otherWin))
        // 同路径同窗但记录类名不同 → 两条规则（校验特征不被抹掉）
        val otherCls = base.copy(nodeCls = "android.widget.Button", id = "path-c")
        assertFalse(sameMatcherOf(base, otherCls))
        // 完全同特征（含阶段/窗口/类名）才算同一条
        assertTrue(sameMatcherOf(base, base.copy(id = "same-matcher")))
    }

    @Test
    fun `同阶段同条件的重复仍会被合并`() {
        // 修复收紧的只是缺的字段，原有行为不变：同 App/页面/阶段/词/位置 → 判重复
        val a = ruleOf("com.taobao.taobao", activity = "MainTabActivity")
            .copy(splashOnly = false, textContains = "跳过", zoneL = 0.8f, zoneT = 0.04f, zoneR = 0.98f, zoneB = 0.09f)
        val b = a.copy(id = "rebuilt")
        assertTrue(sameMatcherOf(a, b))
    }
}
