package com.noteatoranges.skipad.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.18.29：时序闸门（matchDelay / matchTime）的判定，对照 GKD 同名参数。
 */
class MatchTimingTest {

    @Test
    fun `两个都是 0 不启用 行为不变`() {
        assertFalse(MatchTiming.enabled(0L, 0L))
        assertTrue(MatchTiming.enabled(120L, 0L))
        assertTrue(MatchTiming.enabled(0L, 800L))
    }

    @Test
    fun `没等够 delay 先等 够了才点`() {
        assertEquals(MatchTiming.Decision.Wait, MatchTiming.decide(0L, 120L, 0L))
        assertEquals(MatchTiming.Decision.Wait, MatchTiming.decide(119L, 120L, 0L))
        assertEquals(MatchTiming.Decision.Click, MatchTiming.decide(120L, 120L, 0L))
        assertEquals(MatchTiming.Decision.Click, MatchTiming.decide(500L, 120L, 0L))
    }

    @Test
    fun `超过 matchTime 这次匹配作废`() {
        assertEquals(MatchTiming.Decision.Click, MatchTiming.decide(100L, 50L, 300L))
        assertEquals(MatchTiming.Decision.Timeout, MatchTiming.decide(301L, 50L, 300L))
        // 只有 matchTime、没有 delay：第一拍立刻可点，之后超期才作废
        assertEquals(MatchTiming.Decision.Click, MatchTiming.decide(0L, 0L, 300L))
        assertEquals(MatchTiming.Decision.Timeout, MatchTiming.decide(301L, 0L, 300L))
    }

    @Test
    fun `时钟倒挂按超时处理 不误点`() {
        assertEquals(MatchTiming.Decision.Timeout, MatchTiming.decide(-50L, 120L, 0L))
        assertEquals(MatchTiming.Decision.Timeout, MatchTiming.decide(-1L, 0L, 0L))
    }

    @Test
    fun `delay 为 0 时立刻可点`() {
        assertEquals(MatchTiming.Decision.Click, MatchTiming.decide(0L, 0L, 0L))
    }

    @Test
    fun `脏值夹回安全区间`() {
        assertEquals(0L, MatchTiming.clampDelay(-5L))
        assertEquals(3000L, MatchTiming.clampDelay(99999L))
        assertEquals(120L, MatchTiming.clampDelay(120L))
        assertEquals(0L, MatchTiming.clampTime(-1L))
        assertEquals(10000L, MatchTiming.clampTime(1_000_000L))
        assertEquals(800L, MatchTiming.clampTime(800L))
    }
}
