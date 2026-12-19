package com.noteatoranges.skipad.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 开屏窗口自适应（0.18.23）。
 *
 * 迅雷冷启动：品牌页 → 广告，hot-hit 落在 3.18s / 3.66s（4 秒窗口只剩 0.3–0.8s）。
 * 同包再来一个像开屏页的 WSC 就把窗口顺延，总上限 8 秒；Welcome 主界面 Activity 不算。
 */
class SplashExtendTest {

    @Test
    fun `像开屏的类名才算`() {
        assertTrue(SplashExtend.looksSplashLike("com.xunlei.downloadprovider.launch.LaunchActivity"))
        assertTrue(SplashExtend.looksSplashLike("com.ss.android.ugc.aweme.splash.SplashActivity"))
        assertTrue(SplashExtend.looksSplashLike("com.x.LoadingActivity"))
        assertTrue(SplashExtend.looksSplashLike("com.x.StartupActivity"))
        // 淘宝的 Welcome 就是主界面 Activity，不能算
        assertFalse(SplashExtend.looksSplashLike("com.taobao.tao.welcome.WelcomeActivity"))
        assertFalse(SplashExtend.looksSplashLike("com.jingdong.app.mall.MainFrameActivity"))
        assertFalse(SplashExtend.looksSplashLike("android.widget.FrameLayout"))
        assertFalse(SplashExtend.looksSplashLike(null))
        assertFalse(SplashExtend.looksSplashLike(""))
    }

    @Test
    fun `窗口还开着且总时长未超才顺延`() {
        val orig = 100_000L
        val start = orig // 刚切进 App 时窗口起点=orig
        // 1.3 秒时同包来 LaunchActivity → 顺延
        assertTrue(
            SplashExtend.shouldExtend(
                "com.xunlei.downloadprovider.launch.LaunchActivity",
                now = orig + 1_300,
                windowStart = start,
                originalSwitchAt = orig,
                windowMs = 4_000,
            )
        )
        // 顺延后起点变为 now；之后 3.9 秒内再来一个 splash-like WSC 还可以再延（只要不超 8 秒）
        val start2 = orig + 1_300
        assertTrue(
            SplashExtend.shouldExtend(
                "com.x.SplashActivity",
                now = start2 + 3_900,
                windowStart = start2,
                originalSwitchAt = orig,
                windowMs = 4_000,
            )
        )
    }

    @Test
    fun `已过当前窗口就不顺延`() {
        val orig = 100_000L
        // 当前窗口起点 + 4001ms 已过期
        assertFalse(
            SplashExtend.shouldExtend(
                "com.x.SplashActivity",
                now = orig + 4_001,
                windowStart = orig,
                originalSwitchAt = orig,
                windowMs = 4_000,
            )
        )
        // 恰好 4000 仍算在窗口内
        assertTrue(
            SplashExtend.shouldExtend(
                "com.x.SplashActivity",
                now = orig + 4_000,
                windowStart = orig,
                originalSwitchAt = orig,
                windowMs = 4_000,
            )
        )
    }

    @Test
    fun `总时长封顶 8 秒`() {
        val orig = 100_000L
        // 7.9 秒时窗口仍开着（start 是 6.0 秒处顺延的）→ 还可以（now-orig=7900<=8000）
        assertTrue(
            SplashExtend.shouldExtend(
                "com.x.SplashActivity",
                now = orig + 7_900,
                windowStart = orig + 6_000,
                originalSwitchAt = orig,
                windowMs = 4_000,
            )
        )
        // 8.001 秒 → 超过总上限，不再延
        assertFalse(
            SplashExtend.shouldExtend(
                "com.x.SplashActivity",
                now = orig + 8_001,
                windowStart = orig + 6_000,
                originalSwitchAt = orig,
                windowMs = 4_000,
            )
        )
    }

    @Test
    fun `不是像开屏的类名 或时间非法都不顺延`() {
        val orig = 100_000L
        assertFalse(
            SplashExtend.shouldExtend(
                "com.taobao.tao.welcome.WelcomeActivity",
                now = orig + 1_000, windowStart = orig, originalSwitchAt = orig, windowMs = 4_000,
            )
        )
        assertFalse(
            SplashExtend.shouldExtend(
                "com.x.SplashActivity",
                now = orig + 1_000, windowStart = 0L, originalSwitchAt = orig, windowMs = 4_000,
            )
        )
        assertFalse(
            SplashExtend.shouldExtend(
                "com.x.SplashActivity",
                now = orig + 1_000, windowStart = orig, originalSwitchAt = 0L, windowMs = 4_000,
            )
        )
        assertFalse(
            SplashExtend.shouldExtend(
                "com.x.SplashActivity",
                now = orig - 10, windowStart = orig, originalSwitchAt = orig, windowMs = 4_000,
            )
        )
    }
}
