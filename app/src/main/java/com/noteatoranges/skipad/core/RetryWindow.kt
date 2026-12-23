package com.noteatoranges.skipad.core

import java.util.Locale

/** [RetryWindow.decide] 的判定结果，对应服务里 `maybeReopenAfterHit` 的各个分支与日志 */
enum class RetryDecision {
    /** 这个包既没点过也没续过：完全无事可做（不记日志） */
    NONE,

    /** 一轮里已经续过了，不再续 */
    RETRIED,

    /** 没有点击凭据（理论上的兜底分支） */
    NO_HIT,

    /** 距上次点击超过续窗时限：凭据作废 */
    EXPIRED,

    /** 还是同一个页面（内容刷新不算换页） */
    SAME_PAGE,

    /** 新页面类名不像开屏 / 广告 / 启动页：不给续窗，并作废凭据（0.18.7，S1 误点修复） */
    NOT_SPLASH,

    /** 这次 WSC 没带可用的 Activity 类名（空 / android.widget.* 这类控件类名），凭据保留，等下一次带类名的 WSC 再判（0.18.33） */
    UNKNOWN_PAGE,

    /** 包在黑名单里 */
    BLACKLISTED,

    /** 这个页面被学过「空窗」：连续两次续上来什么都没扫到 */
    PLAIN_PAGE,

    /** 续开一次开屏热窗口 */
    REOPEN,
}

/**
 * 续窗判定（`maybeReopenAfterHit` 的纯逻辑）。
 *
 * 续窗是为「开屏拆两段且都在自己包里」（360 清理大师 SplashActivity →
 * SplashRecommendActivity）准备的：点掉第一段后窗口立刻关闭，同包换页拿不到新窗口，
 * 第二段整个不在射程内。判定本身依赖一串时间与页面状态，真机上很难稳定复现
 * （第二段早 200ms 或晚 200ms 结果就不同），所以从服务里抽出来在 JVM 上钉边界。
 *
 * 各分支的**先后顺序本身是判据**：过期先于同页判断、不像开屏先于黑名单/空窗判断，
 * 与服务里的记账时机一一对应（见 `SkipAccessibilityService.maybeReopenAfterHit`）。
 */
object RetryWindow {

    /** 类名里出现这些片段（小写比较）就认为「像开屏 / 广告 / 启动页」 */
    // 0.18.34：补 loading / interstitial —— 与 SplashExtend 的开屏词根对齐，
    // 插屏 / 加载页的第二段广告也是续窗目标（"start" 已覆盖 startup）
    private val SPLASH_ACT_HINTS = listOf(
        "splash", "advert", "adactivity", "ad_", "_ad", "welcome", "launch",
        "start", "recommend", "promo", "guide", "opening", "loading", "interstitial",
    )

    /**
     * 类名像不像开屏 / 广告 / 启动页（0.18.7，续窗闸）。
     *
     * 主界面类名（MainActivity / MainTabActivity / HomeActivity …）不在表里，不给续窗，
     * 避免点完开屏后又在主界面上点一次（探针 S1 的 `PROBE main skip clicked`）。
     * 判错的方向永远是「少续一次」。
     */
    fun looksLikeSplashAdActivity(act: String): Boolean {
        val n = act.substringAfterLast('.').lowercase(Locale.ROOT)
        if (n.isEmpty()) return false
        return SPLASH_ACT_HINTS.any { n.contains(it) }
    }

    /**
     * @param hitAt 上次点击成功的时间（elapsedRealtime），没点过为 null
     * @param hitAct 点击时所在页面的 Activity 类名，未知为空串
     * @param retried 这一轮是否已经续过窗
     * @param newAct 当前窗口事件带来的 Activity 类名
     * @param maxGapMs 续窗时限（服务里是 RETRY_AFTER_HIT_MS = 6000）
     * @param blacklisted 包是否在黑名单
     * @param plainPage 这个页面是否已被 [PlainActTracker] 学成「空窗」
     */
    fun decide(
        hitAt: Long?,
        hitAct: String,
        retried: Boolean,
        newAct: String,
        now: Long,
        maxGapMs: Long,
        blacklisted: Boolean,
        plainPage: Boolean,
    ): RetryDecision {
        if (hitAt == null && !retried) return RetryDecision.NONE
        // 一轮里只允许续一次：不能只靠删凭据——每次点击成功都会重新写 lastHitAt，
        // 「点第 2 段 → 跳到第 3 段 → 又满足时限且换了类名」会一直续下去。
        if (retried) return RetryDecision.RETRIED
        if (hitAt == null) return RetryDecision.NO_HIT
        if (now - hitAt > maxGapMs) return RetryDecision.EXPIRED
        // 同一个页面里刷新内容不算换页，交给正常的 onPageChanged 处理
        if (newAct.isNotEmpty() && newAct == hitAct) return RetryDecision.SAME_PAGE
        // 0.18.33：没带可用的 Activity 类名（空 / android.widget.FrameLayout 这类控件类名）
        // 不能当成「不像开屏」删凭据——部分 App 的 WSC 只报控件类名，真正类名在下一拍才到
        // （0.17.54 实测坑）。凭据留着，等 6 秒时限内下一次带类名的 WSC 再判。
        if (!usableAct(newAct)) return RetryDecision.UNKNOWN_PAGE
        if (!looksLikeSplashAdActivity(newAct)) return RetryDecision.NOT_SPLASH
        if (blacklisted) return RetryDecision.BLACKLISTED
        if (plainPage) return RetryDecision.PLAIN_PAGE
        return RetryDecision.REOPEN
    }
}
