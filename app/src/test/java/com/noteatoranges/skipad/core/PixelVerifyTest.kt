package com.noteatoranges.skipad.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 像素点击后的核验时序（0.18.18）：still 再核验一次，ok 立即结束 */
class PixelVerifyTest {

    @Test
    fun `第一次核验仍在 还有次数 就再核验一次`() {
        assertEquals(PixelVerify.RETRY_DELAY_MS, PixelVerify.nextDelayMs(0, true))
    }

    @Test
    fun `最后一次核验仍在 不再续`() {
        // attempt 从 0 数，MAX_ATTEMPTS=2 → attempt=1 已是最后一次
        assertNull(PixelVerify.nextDelayMs(1, true))
        assertNull(PixelVerify.nextDelayMs(2, true))
    }

    @Test
    fun `图案已消失 直接结束`() {
        assertNull(PixelVerify.nextDelayMs(0, false))
        assertNull(PixelVerify.nextDelayMs(1, false))
    }

    @Test
    fun `延迟：第一次 1s 以后每次 0_8s`() {
        assertEquals(PixelVerify.FIRST_DELAY_MS, PixelVerify.delayFor(0))
        assertEquals(PixelVerify.RETRY_DELAY_MS, PixelVerify.delayFor(1))
        assertEquals(PixelVerify.RETRY_DELAY_MS, PixelVerify.delayFor(2))
        assertEquals(1000L, PixelVerify.FIRST_DELAY_MS)
        assertEquals(2, PixelVerify.MAX_ATTEMPTS)
    }
}
