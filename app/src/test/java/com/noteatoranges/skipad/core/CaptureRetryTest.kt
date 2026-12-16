package com.noteatoranges.skipad.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 抓快照截图限流重试策略（0.18.17） */
class CaptureRetryTest {

    @Test
    fun `限流错误第一次允许自动重试`() {
        assertTrue(CaptureRetry.shouldRetry(CaptureRetry.ERROR_RATE_LIMITED, 0))
    }

    @Test
    fun `限流错误重试过一次就不再试`() {
        assertFalse(CaptureRetry.shouldRetry(CaptureRetry.ERROR_RATE_LIMITED, 1))
        assertFalse(CaptureRetry.shouldRetry(CaptureRetry.ERROR_RATE_LIMITED, 2))
    }

    @Test
    fun `其它截图错误不重试`() {
        // 1 内部错误 / 2 无无障碍权限 / 4 显示器无效 / 5 窗口无效 / 6 安全窗口
        for (code in listOf(0, 1, 2, 4, 5, 6)) {
            assertFalse("code=$code", CaptureRetry.shouldRetry(code, 0))
            assertFalse("code=$code", CaptureRetry.isRateLimited(code))
        }
    }

    @Test
    fun `限流常量与系统值一致 3`() {
        // 实测 android-36/37 的 AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT == 3
        assertTrue(CaptureRetry.isRateLimited(3))
    }
}
