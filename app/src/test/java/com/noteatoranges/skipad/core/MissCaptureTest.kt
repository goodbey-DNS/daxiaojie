package com.noteatoranges.skipad.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 0.18.30：开屏漏跳现场自动快照的限频（每 App 24h 最多 1 次）。 */
class MissCaptureTest {

    private val h = 60 * 60 * 1000L

    @Test
    fun `没抓过就允许`() {
        assertTrue(MissCapture.allow(0L, 1_000_000L))
    }

    @Test
    fun `24 小时内不再抓`() {
        val last = 1_000_000_000L
        assertFalse(MissCapture.allow(last, last + h))
        assertFalse(MissCapture.allow(last, last + 23 * h))
        assertFalse(MissCapture.allow(last, last + MissCapture.MIN_GAP_MS - 1))
    }

    @Test
    fun `满 24 小时重新允许`() {
        val last = 1_000_000_000L
        assertTrue(MissCapture.allow(last, last + MissCapture.MIN_GAP_MS))
        assertTrue(MissCapture.allow(last, last + 48 * h))
    }

    @Test
    fun `时钟倒挂按允许处理`() {
        assertTrue(MissCapture.allow(2_000_000_000L, 1_000_000_000L))
    }
}
