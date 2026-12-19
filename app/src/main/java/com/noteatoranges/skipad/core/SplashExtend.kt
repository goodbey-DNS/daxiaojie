package com.noteatoranges.skipad.core

import java.util.Locale

/**
 * 开屏热窗口自适应（0.18.23）。
 *
 * 起因（2026-12-19 基线，报告 §47）：迅雷冷启动先品牌页再出广告，`hot-hit` 落在
 * 3.18s / 3.66s——窗口从「切进 App」起算只有 4 秒，只剩 0.3–0.8s 余量，广告/加载
 * 慢一点就漏。
 *
 * 规则：切进 App 后，在窗口还开着（未超 4 秒、未点掉、热窗口还在）的前提下，若同一个 App
 * 又报来一个「像开屏/启动页」的 WSC（Splash / Launch / Loading / Startup），把窗口起点
 * 顺延到这一刻——**总时长不超过 [MAX_TOTAL_MS]**（从最初切换起算）。
 *
 * 为什么只认这几个词：淘宝的 `WelcomeActivity` 就是主界面 Activity，若把 `Welcome`
 * 也算进来，进主页/回主页都会把窗口重新拉长 4 秒，等于放开主界面扫描（误点面变大）。
 * 闸门本身一个都没松：主界面闸、危险词一票否决、贴角例外、冷却全都照旧，只是给
 * 「真正晚到的开屏页」多留几秒扫描时间。
 */
object SplashExtend {

    /** 窗口总上限：从最初切进 App 起算最多 8 秒（原 4 秒 + 最多再顺延一次 4 秒） */
    const val MAX_TOTAL_MS = 8000L

    /** 每次顺延给热窗口补的扫描次数预算（约 40×120ms ≈ 4.8 秒的主动扫描） */
    const val EXTRA_SCAN_BUDGET = 40

    /** 简单类名（小写）包含其中之一 → 像开屏/启动页。故意不含 welcome。 */
    private val SPLASH_LIKE = listOf("splash", "launch", "loading", "startup")

    fun looksSplashLike(cls: String?): Boolean {
        if (cls.isNullOrBlank()) return false
        val simple = cls.substringAfterLast('.').lowercase(Locale.ROOT)
        return SPLASH_LIKE.any { simple.contains(it) }
    }

    /**
     * 这次同包 WSC 要不要顺延开屏窗口。
     *
     * @param cls            本次 WSC 的 className（原始，可能是 FrameLayout 之类的控件类名）
     * @param now            当前 elapsedRealtime
     * @param windowStart    当前窗口起点（lastStateChangeAt）
     * @param originalSwitchAt 本轮最初切进 App 的时刻（splashSwitchAt）
     * @param windowMs       基础窗口长度（SPLASH_WINDOW_MS = 4000）
     */
    fun shouldExtend(
        cls: String?,
        now: Long,
        windowStart: Long,
        originalSwitchAt: Long,
        windowMs: Long,
    ): Boolean {
        if (!looksSplashLike(cls)) return false
        if (windowStart <= 0L || originalSwitchAt <= 0L) return false
        if (now < windowStart) return false
        // 只在窗口还开着时顺延：已经过了 4 秒的旧窗口不重新打开
        if (now - windowStart > windowMs) return false
        // 总时长封顶：从最初切换起算
        return now - originalSwitchAt <= MAX_TOTAL_MS
    }
}
