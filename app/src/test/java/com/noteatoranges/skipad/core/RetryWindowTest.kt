package com.noteatoranges.skipad.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 续窗判定（`RetryWindow`）：`maybeReopenAfterHit` 抽出来的纯逻辑。
 *
 * 为什么要单独测：这串条件决定「点完开屏之后还要不要再开一次 4 秒窗口」。
 * 判错的方向不对称——多续一次会在主界面上二次点击（探针 S1 的
 * `PROBE main skip clicked`，0.18.3 旧日志真实出现过）；少续一次只是漏掉
 * 拆成两段的开屏广告。真机上第二段早 200ms 或晚 200ms 结果就不同，只能在
 * JVM 上把边界钉死。
 */
class RetryWindowTest {

    private val now = 100_000L
    private val maxGap = 6_000L
    private val splash = "com.qihoo.cleandroid_cn.ui.SplashActivity"
    private val second = "com.qihoo.cleandroid_cn.ui.SplashRecommendActivity"
    private val main = "com.qihoo.cleandroid_cn.ui.MainActivity"

    private fun decide(
        hitAt: Long? = now - 1_000,
        hitAct: String = splash,
        retried: Boolean = false,
        newAct: String = second,
        blacklisted: Boolean = false,
        plainPage: Boolean = false,
    ): RetryDecision = RetryWindow.decide(
        hitAt = hitAt,
        hitAct = hitAct,
        retried = retried,
        newAct = newAct,
        now = now,
        maxGapMs = maxGap,
        blacklisted = blacklisted,
        plainPage = plainPage,
    )

    // —— looksLikeSplashAdActivity ——

    @Test
    fun `类名像开屏广告启动页的放行`() {
        assertTrue(RetryWindow.looksLikeSplashAdActivity("com.a.SplashActivity"))
        assertTrue(RetryWindow.looksLikeSplashAdActivity("com.a.ui.SplashRecommendActivity"))
        assertTrue(RetryWindow.looksLikeSplashAdActivity("com.a.AdvertActivity"))
        assertTrue(RetryWindow.looksLikeSplashAdActivity("com.a.WelcomeActivity"))
        assertTrue(RetryWindow.looksLikeSplashAdActivity("com.a.LaunchActivity"))
        assertTrue(RetryWindow.looksLikeSplashAdActivity("com.a.StartPageActivity"))
        assertTrue(RetryWindow.looksLikeSplashAdActivity("com.a.PromoActivity"))
        assertTrue(RetryWindow.looksLikeSplashAdActivity("com.a.GuideActivity"))
        assertTrue(RetryWindow.looksLikeSplashAdActivity("com.a.OpeningActivity"))
        assertTrue(RetryWindow.looksLikeSplashAdActivity("com.a.ui.AdActivity"))
        assertTrue(RetryWindow.looksLikeSplashAdActivity("com.a.ui.Ad_sdk"))
        assertTrue(RetryWindow.looksLikeSplashAdActivity("com.a.ui.Banner_ad"))
        // 0.18.34：补 loading / interstitial（与 SplashExtend 词根对齐）
        assertTrue(RetryWindow.looksLikeSplashAdActivity("com.a.LoadingActivity"))
        assertTrue(RetryWindow.looksLikeSplashAdActivity("com.a.AdInterstitialActivity"))
    }

    @Test
    fun `主界面类名不放行`() {
        // 0.18.7 的续窗闸：主界面类名不续窗，避免点完开屏后在主界面上二次点击
        assertFalse(RetryWindow.looksLikeSplashAdActivity("com.a.MainActivity"))
        assertFalse(RetryWindow.looksLikeSplashAdActivity("com.a.MainTabActivity"))
        assertFalse(RetryWindow.looksLikeSplashAdActivity("com.a.ui.HomeActivity"))
        assertFalse(RetryWindow.looksLikeSplashAdActivity("com.a.SettingActivity"))
        assertFalse(RetryWindow.looksLikeSplashAdActivity("com.a.MessageActivity"))
    }

    @Test
    fun `类名为空或只有包名不放行`() {
        assertFalse(RetryWindow.looksLikeSplashAdActivity(""))
        assertFalse(RetryWindow.looksLikeSplashAdActivity("com.a."))
    }

    @Test
    fun `只比较类名部分_包名里的单词不算`() {
        // 包名里带 splash 字样不代表类名像开屏
        assertFalse(RetryWindow.looksLikeSplashAdActivity("com.splash.app.MainActivity"))
        assertTrue(RetryWindow.looksLikeSplashAdActivity("com.x.splash.SplashActivity"))
    }

    // —— decide：提前返回 ——

    @Test
    fun `没点过也没续过_直接无动作`() {
        assertEquals(RetryDecision.NONE, decide(hitAt = null, retried = false))
    }

    @Test
    fun `已经续过_不再续`() {
        assertEquals(RetryDecision.RETRIED, decide(hitAt = now - 1_000, retried = true))
        // 凭据已删、只剩 retried 标记：同样不再续
        assertEquals(RetryDecision.RETRIED, decide(hitAt = null, retried = true))
    }

    // —— decide：时限 ——

    @Test
    fun `超过续窗时限_凭据作废`() {
        assertEquals(RetryDecision.EXPIRED, decide(hitAt = now - maxGap - 1))
    }

    @Test
    fun `恰好到时限边界_仍可续`() {
        assertEquals(RetryDecision.REOPEN, decide(hitAt = now - maxGap))
    }

    @Test
    fun `超时先于同页判断`() {
        assertEquals(RetryDecision.EXPIRED, decide(hitAt = now - maxGap - 1, newAct = splash))
    }

    // —— decide：页面变化 ——

    @Test
    fun `同一个页面刷新内容不算换页`() {
        assertEquals(RetryDecision.SAME_PAGE, decide(newAct = splash))
        assertEquals(RetryDecision.SAME_PAGE, decide(hitAct = second, newAct = second))
    }

    @Test
    fun `新页面没有可用类名_保留凭据等下一个`() {
        // 0.18.33：空类名 / 控件类名不当成「不像开屏」删凭据（部分 App 的 WSC 只报控件类名）
        assertEquals(RetryDecision.UNKNOWN_PAGE, decide(newAct = ""))
        assertEquals(RetryDecision.UNKNOWN_PAGE, decide(newAct = "android.widget.FrameLayout"))
        assertEquals(RetryDecision.UNKNOWN_PAGE, decide(newAct = "androidx.recyclerview.widget.RecyclerView"))
    }

    @Test
    fun `控件类名之后真正的开屏类名到了_照样续窗`() {
        // 凭据没被 UNKNOWN_PAGE 删掉：同一轮下一次带类名的 WSC 仍可续窗
        assertEquals(RetryDecision.REOPEN, decide(newAct = second))
    }

    @Test
    fun `进入主界面_不给续窗`() {
        assertEquals(RetryDecision.NOT_SPLASH, decide(newAct = main))
    }

    @Test
    fun `不像开屏先于黑名单和空窗判定`() {
        assertEquals(
            RetryDecision.NOT_SPLASH,
            decide(newAct = main, blacklisted = true, plainPage = true),
        )
    }

    // —— decide：黑名单与空窗页 ——

    @Test
    fun `黑名单里的包不给续窗`() {
        assertEquals(RetryDecision.BLACKLISTED, decide(blacklisted = true))
    }

    @Test
    fun `黑名单先于空窗页判定`() {
        assertEquals(
            RetryDecision.BLACKLISTED,
            decide(blacklisted = true, plainPage = true),
        )
    }

    @Test
    fun `学成空窗的页面不给续窗`() {
        assertEquals(RetryDecision.PLAIN_PAGE, decide(plainPage = true))
    }

    // —— decide：正常续窗 ——

    @Test
    fun `同包换到类名像开屏的页面_续开窗口`() {
        assertEquals(RetryDecision.REOPEN, decide())
    }

    @Test
    fun `点击时页面类名未知_只要新页面像开屏照样续窗`() {
        // 部分 App 的 WSC 事件不带类名（hitAct 为空）
        assertEquals(RetryDecision.REOPEN, decide(hitAct = "", newAct = second))
    }
}
