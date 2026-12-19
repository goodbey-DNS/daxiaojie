package com.noteatoranges.skipad.core

/**
 * 开屏漏跳回执（0.18.25）。
 *
 * 只做判定、不摸存储：服务（exitHotWindow）与首页（MainActivity）用同一套条件，
 * 单测也能直接跑。
 *
 * 目的：开屏窗口里页面上有广告迹象、却一次都没命中时留下一条回执，
 * 首页据此提示用户「上次 XX 开屏没跳过 → 安排下次开屏自动抓一张快照」，
 * 把「漏跳 → 抓不到 → 建不了规则」这一段断掉的链路接上。
 */
object MissHint {

    /** 回执有效期：超过就不在首页提旧账 */
    const val KEEP_MS = 24 * 60 * 60 * 1000L

    /** 至少扫过这么多轮才算「真看过」；刚开窗就被切走的轮次不记 */
    const val MIN_SCANS = 3

    /** 证据检查的节拍：这轮扫描序号能被它整除时，才在没命中的页面上看一次广告迹象 */
    const val EVIDENCE_CHECK_EVERY = 3

    /**
     * 记回执的条件（三条同时成立）：
     * - 这个开屏窗口一次都没命中（hits == 0）；
     * - 确实扫过几轮（scans >= [MIN_SCANS]）；
     * - 页面带广告迹象（adEvidence，见服务里的页面级证据判定）。
     *
     * 「只开窗没扫」和「正常冷启动没有广告」都不会留回执——宁可少提示。
     */
    fun shouldRecord(hits: Int, scans: Int, adEvidence: Boolean): Boolean =
        hits == 0 && scans >= MIN_SCANS && adEvidence

    /** 回执是否还在有效期：时间戳为 0、倒挂、超时都不显示 */
    fun isFresh(now: Long, at: Long): Boolean =
        at > 0L && now >= at && now - at < KEEP_MS

    /**
     * 这轮扫描要不要做证据检查。
     *
     * 开屏窗口里可能扫 10~40 次，每轮都全树找一遍证据纯属浪费；
     * 每 [EVIDENCE_CHECK_EVERY] 轮看一次足够覆盖广告动画晚出现的场景，
     * 且命中一次（adEvidence 置真）之后就不再查。
     */
    fun shouldCheckEvidence(scanIndex: Int): Boolean =
        scanIndex >= EVIDENCE_CHECK_EVERY && scanIndex % EVIDENCE_CHECK_EVERY == 0
}
