package com.noteatoranges.skipad.core

/**
 * 0.18.30：开屏漏跳现场自动快照的限频（0.18.26 待办 P2）。
 *
 * 同一个 App 24 小时内最多自动抓 1 张：开屏页有广告迹象却没命中时抓一张，给建规则用；
 * 不能变成「每次冷启动都截一张图」。时钟倒挂（往回拨）按允许处理。
 */
object MissCapture {

    /** 同一 App 两次自动抓的最小间隔：24 小时 */
    const val MIN_GAP_MS = 24 * 60 * 60 * 1000L

    fun allow(lastAt: Long, now: Long): Boolean {
        if (lastAt <= 0L) return true
        if (now < lastAt) return true
        return now - lastAt >= MIN_GAP_MS
    }
}
