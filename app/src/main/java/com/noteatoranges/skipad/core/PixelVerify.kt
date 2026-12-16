package com.noteatoranges.skipad.core

/**
 * 像素规则点击后的核验时序（0.18.18 复核）。
 *
 * 原实现：点击 1 秒后拍一张核验图，图案还在就记一条 `pixel-verify still` 然后结束——
 * 单次判定。弹窗关闭有动画（或系统截图拿到的是旧帧）时，第一张可能还拍得到图案，
 * 「已经关掉」会被误记为 still。现在改成：
 * - 第一次核验仍在 → 隔 [RETRY_DELAY_MS] 再核验一次，两次都还在才记 `still-final`；
 * - 核验截图撞上系统频控（errorCode=3）→ 隔 [SHOT_RETRY_DELAY_MS] 补拍一次，不算失败；
 * - 核验只落痕、不重试点（第一红线：宁可漏跳不可误点）。
 */
object PixelVerify {

    /** 点击后多久拍第一张核验图 */
    const val FIRST_DELAY_MS = 1000L

    /** 第一次核验「还在」时隔多久再核验一次（容忍关闭动画） */
    const val RETRY_DELAY_MS = 800L

    /** 最多核验几次（含第一次） */
    const val MAX_ATTEMPTS = 2

    /** 核验截图被系统限流时隔多久补拍（与抓快照的 CaptureRetry.RETRY_DELAY_MS 同量级） */
    const val SHOT_RETRY_DELAY_MS = 700L

    /** 第 attempt 次核验（从 0 数）的延迟 */
    fun delayFor(attempt: Int): Long = if (attempt <= 0) FIRST_DELAY_MS else RETRY_DELAY_MS

    /** 一次核验出结果后是否还要再核验：still 且还有次数 → 返回下次延迟，否则 null（结束） */
    fun nextDelayMs(attempt: Int, still: Boolean): Long? =
        if (still && attempt + 1 < MAX_ATTEMPTS) RETRY_DELAY_MS else null
}
