package com.noteatoranges.skipad.core

import com.noteatoranges.skipad.db.SkipAppRule

/**
 * 规则健康度（0.18.17）：这条规则还活着吗。
 *
 * 规则库最大的问题不是写得全不全，是没法判断哪条已经死了——一条规则可以安静失效半年，
 * 界面上它和刚建的那条长得一模一样。记账字段（lastHitAt / hitCount / lastEvidence）
 * 0.18.7 就有了，这里把「怎么读这本账」抽成纯函数，规则页只负责显示，JVM 单测直接钉文案与阈值。
 *
 * 判定口径：
 * - 建了不到 7 天：不显示（新规则没命中很正常，别一进来满屏「从未命中」）；
 * - 7–29 天没命中的规则：灰字提示「从未命中 / N 天前命中过」；
 * - 满 30 天没命中：警示色 + 明说「长期未命中，App 可能改版了，可重抓快照」。
 * 只提示，不自动删也不自动停用——判死权留给用户。
 */
object RuleHealth {

    /** 超过这个天数没命中才开始显示记账行，避免刚建的规则被误标 */
    const val QUIET_DAYS = 7

    /** 超过这个天数没命中算「长期未命中」，用警示色 */
    const val STALE_DAYS = 30

    private const val DAY_MS = 86_400_000L
    private const val STALE_HINT = " · 长期未命中，App 可能改版了，可重抓快照"

    /** line = 规则行下面那行记账文字（null = 不显示）；stale = 是否该用警示色 */
    data class Status(val line: String?, val stale: Boolean)

    fun of(rule: SkipAppRule, now: Long): Status {
        if (rule.lastHitAt > 0L) {
            val days = ((now - rule.lastHitAt).coerceAtLeast(0L) / DAY_MS).toInt()
            val whenText = when {
                days <= 0 -> "今天命中过"
                days == 1 -> "昨天命中过"
                else -> "$days 天前命中过"
            }
            val total = if (rule.hitCount > 1) " · 共 ${rule.hitCount} 次" else ""
            if (days >= STALE_DAYS) {
                // 长期未命中时不再挤「上次点的是什么」，把位置让给重抓提示
                return Status(whenText + total + STALE_HINT, true)
            }
            val ev = rule.lastEvidence?.takeIf { it.isNotBlank() }
                ?.let { " · 上次点的是 ${it.take(22)}" } ?: ""
            return Status(whenText + total + ev, false)
        }
        val age = ((now - rule.createdAt).coerceAtLeast(0L) / DAY_MS).toInt()
        if (age < QUIET_DAYS) return Status(null, false)
        if (age >= STALE_DAYS) {
            return Status("从未命中（建了 $age 天）$STALE_HINT", true)
        }
        return Status("从未命中（建了 $age 天）", false)
    }

    fun isStale(rule: SkipAppRule, now: Long): Boolean = of(rule, now).stale
}
