package com.noteatoranges.skipad.core

import com.noteatoranges.skipad.db.RuleStore
import com.noteatoranges.skipad.db.SkipAppRule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.18.26：Activity 前缀作用域（对照 GKD activityIds / excludeActivityIds）的判定。
 */
class ActivityScopeTest {

    // —— 前缀 + 排除 ——

    @Test
    fun `两边都空表示不限页面`() {
        assertTrue(ActivityScope.matches("com.x.AnyActivity", emptyList(), emptyList()))
        assertTrue(ActivityScope.matches(null, emptyList(), emptyList()))
    }

    @Test
    fun `完整前缀按开头匹配`() {
        val prefixes = listOf("com.taobao.tao.welcome.")
        assertTrue(ActivityScope.matches("com.taobao.tao.welcome.Welcome", prefixes, emptyList()))
        assertTrue(ActivityScope.matches("com.taobao.tao.welcome.WelcomeV2", prefixes, emptyList()))
        assertFalse(ActivityScope.matches("com.taobao.tao.TBMainActivity", prefixes, emptyList()))
        // 有前缀约束而当前 activity 未知 → 不动手
        assertFalse(ActivityScope.matches(null, prefixes, emptyList()))
        assertFalse(ActivityScope.matches("", prefixes, emptyList()))
    }

    @Test
    fun `排除优先 前缀命中也会被排除掉`() {
        val prefixes = listOf("com.x.")
        val excludes = listOf("com.x.MainActivity")
        assertTrue(ActivityScope.matches("com.x.SplashActivity", prefixes, excludes))
        assertFalse(ActivityScope.matches("com.x.MainActivity", prefixes, excludes))
    }

    @Test
    fun `只写排除时不限其他页面`() {
        val excludes = listOf("com.x.MainActivity")
        assertTrue(ActivityScope.matches("com.x.SplashActivity", emptyList(), excludes))
        assertFalse(ActivityScope.matches("com.x.MainActivity", emptyList(), excludes))
        // 只有排除项时，activity 未知同样不动手
        assertFalse(ActivityScope.matches(null, emptyList(), excludes))
    }

    // —— 兼容旧写法 ——

    @Test
    fun `旧短名后缀语义保持不变`() {
        assertTrue(ActivityScope.hit("com.sina.weibo.SplashActivity", "SplashActivity"))
        assertTrue(ActivityScope.hit("com.sina.weibo.SplashActivity", ".SplashActivity"))
        assertTrue(ActivityScope.hit("com.sina.weibo.SplashActivity", "weibo.SplashActivity"))
        // 0.18.26 之前就记录在案的宽松后缀：SomeMainActivity 命中 MainActivity
        assertTrue(ActivityScope.hit("com.x.SomeMainActivity", "MainActivity"))
        assertFalse(ActivityScope.hit("com.x.MainActivity", "com.x.SplashActivity"))
        assertFalse(ActivityScope.hit("com.x.MainActivity", "  "))
    }

    @Test
    fun `前缀列表为空时退回旧的单个 activity 值`() {
        assertTrue(
            ActivityScope.effectivePrefixes("com.x.SplashActivity", emptyList()) ==
                listOf("com.x.SplashActivity")
        )
        assertTrue(
            ActivityScope.effectivePrefixes("com.x.SplashActivity", listOf("com.x.splash.")) ==
                listOf("com.x.splash.")
        )
        assertTrue(ActivityScope.effectivePrefixes(null, emptyList()).isEmpty())
        assertTrue(ActivityScope.effectivePrefixes("  ", emptyList()).isEmpty())
    }

    // —— 开屏类 Activity ——

    @Test
    fun `开屏类 Activity 词根与 SplashExtend 一致 不含 welcome`() {
        assertTrue(ActivityScope.isSplashLike("com.x.SplashActivity"))
        assertTrue(ActivityScope.isSplashLike("com.x.LaunchActivity"))
        assertTrue(ActivityScope.isSplashLike("com.x.LoadingActivity"))
        assertTrue(ActivityScope.isSplashLike("com.x.StartupActivity"))
        // 淘宝 WelcomeActivity 就是主界面（0.18.23 教训）→ 不算开屏类
        assertFalse(ActivityScope.isSplashLike("com.taobao.tao.welcome.Welcome"))
        assertFalse(ActivityScope.isSplashLike("com.x.MainFrameActivity"))
        assertFalse(ActivityScope.isSplashLike(null))
        assertFalse(ActivityScope.isSplashLike(""))
    }

    // —— 接到规则上：RuleStore.activityMatches(rule, current) ——

    private fun rule(
        activity: String? = null,
        prefixes: List<String> = emptyList(),
        excludes: List<String> = emptyList(),
    ) = SkipAppRule(
        id = "t",
        app = "com.x",
        appLabel = "X",
        kind = "node",
        createdAt = 0L,
        activity = activity,
        activityPrefixes = prefixes,
        excludeActivityPrefixes = excludes,
    )

    @Test
    fun `规则级前缀可以覆盖多个开屏 Activity`() {
        val r = rule(prefixes = listOf("com.x.welcome.", "com.x.splash."))
        assertTrue(RuleStore.activityMatches(r, "com.x.welcome.WelcomeActivity"))
        assertTrue(RuleStore.activityMatches(r, "com.x.splash.SplashActivity"))
        assertFalse(RuleStore.activityMatches(r, "com.x.MainActivity"))
    }

    @Test
    fun `规则级排除优先 旧单值规则行为不变`() {
        val r = rule(activity = "com.x.SplashActivity", excludes = listOf("com.x.MainActivity"))
        assertTrue(RuleStore.activityMatches(r, "com.x.SplashActivity"))
        assertFalse(RuleStore.activityMatches(r, "com.x.MainActivity"))
        // 旧规则：只写 activity 全名，换页不生效；没写则全 App 生效
        assertTrue(RuleStore.activityMatches(rule(activity = "com.x.SplashActivity"), "com.x.SplashActivity"))
        assertFalse(RuleStore.activityMatches(rule(activity = "com.x.SplashActivity"), "com.x.OtherActivity"))
        assertTrue(RuleStore.activityMatches(rule(), "com.x.Whatever"))
        assertTrue(RuleStore.activityMatches(rule(), null))
    }
}
