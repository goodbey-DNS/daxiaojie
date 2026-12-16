package com.noteatoranges.skipad.core

import com.noteatoranges.skipad.db.SkipAppRule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 规则健康度（0.18.17）：记账行文案与「长期未命中」阈值 */
class RuleHealthTest {

    private val day = 86_400_000L
    private val now = 1_800_000_000_000L

    private fun rule(
        createdAt: Long = now,
        lastHitAt: Long = 0L,
        hitCount: Int = 0,
        lastEvidence: String? = null,
    ) = SkipAppRule(
        id = "r1", app = "com.x", appLabel = "X", kind = "node",
        createdAt = createdAt, lastHitAt = lastHitAt, hitCount = hitCount, lastEvidence = lastEvidence,
    )

    @Test
    fun `刚建不到7天的规则不显示记账行`() {
        val s = RuleHealth.of(rule(createdAt = now - 3 * day), now)
        assertNull(s.line)
        assertFalse(s.stale)
    }

    @Test
    fun `从未命中满7天显示灰字 不算长期`() {
        val s = RuleHealth.of(rule(createdAt = now - 8 * day), now)
        val line = s.line ?: ""
        assertTrue(line.contains("从未命中（建了 8 天）"))
        assertFalse(line.contains("长期未命中"))
        assertFalse(s.stale)
    }

    @Test
    fun `从未命中满30天标为长期未命中并提示重抓`() {
        val s = RuleHealth.of(rule(createdAt = now - 31 * day), now)
        val line = s.line ?: ""
        assertTrue(s.stale)
        assertTrue(line.contains("从未命中（建了 31 天）"))
        assertTrue(line.contains("长期未命中"))
        assertTrue(line.contains("重抓快照"))
    }

    @Test
    fun `今天命中过 显示证据 不标长期`() {
        val s = RuleHealth.of(
            rule(lastHitAt = now - 1_000L, hitCount = 1, lastEvidence = "Button 60x60 「关闭」"),
            now,
        )
        val line = s.line ?: ""
        assertFalse(s.stale)
        assertTrue(line.startsWith("今天命中过"))
        assertTrue(line.contains("上次点的是 Button 60x60 「关闭」"))
        assertFalse(line.contains("共 "))
    }

    @Test
    fun `昨天命中过 且多次 显示总次数`() {
        val s = RuleHealth.of(rule(lastHitAt = now - day - 1_000L, hitCount = 3), now)
        val line = s.line ?: ""
        assertFalse(s.stale)
        assertTrue(line.startsWith("昨天命中过"))
        assertTrue(line.contains("共 3 次"))
    }

    @Test
    fun `超过30天没命中标长期 并提示重抓`() {
        val s = RuleHealth.of(
            rule(lastHitAt = now - 31 * day, hitCount = 5, lastEvidence = "Button 60x60 「关闭」"),
            now,
        )
        val line = s.line ?: ""
        assertTrue(s.stale)
        assertTrue(line.startsWith("31 天前命中过"))
        assertTrue(line.contains("共 5 次"))
        assertTrue(line.contains("长期未命中"))
        assertTrue(line.contains("重抓快照"))
        // 长期未命中时不再挤「上次点的是什么」
        assertFalse(line.contains("上次点的是"))
    }

    @Test
    fun `命中时间在未来 不标长期`() {
        val s = RuleHealth.of(rule(lastHitAt = now + day, hitCount = 1), now)
        val line = s.line ?: ""
        assertFalse(s.stale)
        assertTrue(line.startsWith("今天命中过"))
    }

    @Test
    fun `isStale 与 of 的 stale 一致`() {
        val stale = rule(createdAt = now - 40 * day)
        val fresh = rule(createdAt = now - day)
        assertNotNull(RuleHealth.of(stale, now).line)
        assertTrue(RuleHealth.isStale(stale, now))
        assertFalse(RuleHealth.isStale(fresh, now))
    }
}
