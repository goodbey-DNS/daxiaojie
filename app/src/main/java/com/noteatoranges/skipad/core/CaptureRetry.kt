package com.noteatoranges.skipad.core

/**
 * 抓快照截图失败的重试策略（0.18.17）。
 *
 * 系统对无障碍截图有最小间隔限制（约 333ms）：抓快照和像素规则核验 / 开屏自动抓取
 * 挨得近时会收到 ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT（值 3，实测 android-36/37
 * 的 AccessibilityService 常量）。这种失败是瞬时的，等一会儿再截就能成；以前只弹一句
 * 「系统没让截屏」，用户再点一次往往就好——现在替用户点这一次。
 *
 * 其它错误（无无障碍权限 2、显示器无效 4、窗口无效 5、安全窗口 6 等）重试也不会好，不重试。
 */
object CaptureRetry {

    /** 与 AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT 等值 */
    const val ERROR_RATE_LIMITED = 3

    /** 限流后最多自动再试几次 */
    const val MAX_RETRY = 1

    /** 重试前等多久：系统间隔约 333ms，留一倍余量 */
    const val RETRY_DELAY_MS = 700L

    fun isRateLimited(errorCode: Int): Boolean = errorCode == ERROR_RATE_LIMITED

    /** retryDone = 已经自动重试过的次数 */
    fun shouldRetry(errorCode: Int, retryDone: Int): Boolean =
        isRateLimited(errorCode) && retryDone < MAX_RETRY
}
