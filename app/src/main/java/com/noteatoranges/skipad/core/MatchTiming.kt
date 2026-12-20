package com.noteatoranges.skipad.core

/**
 * 0.18.29：命中后的时序闸门（对照 GKD 的 matchDelay / matchTime）。
 *
 * 纯函数，JVM 可测。只回答「这一拍该不该点」：
 * - matchDelay：同一规则同一节点从第一次被命中算起，至少等 [delayMs] 毫秒（等界面稳定，
 *   防转场动画里闪过的文字/数字被瞬时命中）；
 * - matchTime ：从第一次命中算起的有效期，超过 [matchTimeMs] 仍未点 → Timeout（状态作废，
 *   下次还得重新从第一拍开始等）；
 * - 两者都是 0 → 不启用（引擎直接跳过本闸，行为与旧版一致）。
 *
 * 调用方（服务）负责记录「第一次看到的时刻」并按 [Decision] 做动作。
 */
object MatchTiming {

    sealed interface Decision {
        /** 可以点（delay 满足，且没超过有效期） */
        data object Click : Decision

        /** 还没等够 delay：这一拍先不动，下一拍再看 */
        data object Wait : Decision

        /** 超过有效期（matchTime）：这次匹配作废，清掉状态 */
        data object Timeout : Decision
    }

    /**
     * @param elapsed     now - 第一次看到的时刻（毫秒）；< 0 说明时钟异常（作废重来）
     * @param delayMs     需要等待的稳定时长（0 = 不等）
     * @param matchTimeMs 匹配有效期（0 = 不过期）
     */
    fun decide(elapsed: Long, delayMs: Long, matchTimeMs: Long): Decision = when {
        elapsed < 0 -> Decision.Timeout
        delayMs > 0 && elapsed < delayMs -> Decision.Wait
        matchTimeMs > 0 && elapsed > matchTimeMs -> Decision.Timeout
        else -> Decision.Click
    }

    /** 这条规则是否需要时序闸（两个参数都为 0 就不必记状态） */
    fun enabled(delayMs: Long, matchTimeMs: Long): Boolean = delayMs > 0 || matchTimeMs > 0

    /** 字段脏值的夹取范围（外部导入/手改 JSON 时用）：delay 0..3000ms，time 0..10000ms */
    fun clampDelay(ms: Long): Long = ms.coerceIn(0L, 3000L)

    fun clampTime(ms: Long): Long = ms.coerceIn(0L, 10000L)
}
