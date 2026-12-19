package com.noteatoranges.skipad.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 开屏漏跳回执（0.18.25）的判定。
 */
class MissHintTest {

    @Test
    fun `没命中 扫够轮次 有广告迹象 才记回执`() {
        assertTrue(MissHint.shouldRecord(hits = 0, scans = 3, adEvidence = true))
        assertTrue(MissHint.shouldRecord(hits = 0, scans = 15, adEvidence = true))
    }

    @Test
    fun `页面没有广告迹象不记回执`() {
        assertFalse(MissHint.shouldRecord(hits = 0, scans = 15, adEvidence = false))
    }

    @Test
    fun `命中过或者扫得太少都不记回执`() {
        assertFalse(MissHint.shouldRecord(hits = 1, scans = 15, adEvidence = true))
        assertFalse(MissHint.shouldRecord(hits = 0, scans = 2, adEvidence = true))
    }

    @Test
    fun `回执只认有效期内的`() {
        val t = 1_000_000L
        assertTrue(MissHint.isFresh(t, t))
        assertTrue(MissHint.isFresh(t + MissHint.KEEP_MS - 1, t))
        assertFalse(MissHint.isFresh(t + MissHint.KEEP_MS, t))
        assertFalse(MissHint.isFresh(t, 0L))
        assertFalse(MissHint.isFresh(t, t + 1))
    }

    @Test
    fun `证据检查按节拍走`() {
        assertFalse(MissHint.shouldCheckEvidence(0))
        assertFalse(MissHint.shouldCheckEvidence(1))
        assertFalse(MissHint.shouldCheckEvidence(2))
        assertTrue(MissHint.shouldCheckEvidence(3))
        assertFalse(MissHint.shouldCheckEvidence(4))
        assertTrue(MissHint.shouldCheckEvidence(6))
        assertTrue(MissHint.shouldCheckEvidence(30))
    }

    @Test
    fun `常量为正数`() {
        assertTrue(MissHint.KEEP_MS > 0L)
        assertTrue(MissHint.MIN_SCANS > 0)
        assertTrue(MissHint.EVIDENCE_CHECK_EVERY > 0)
    }
}
