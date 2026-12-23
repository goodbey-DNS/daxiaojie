package com.noteatoranges.skipad.core

/**
 * 主界面闸的「贴角例外」判据（0.18.24 抽成纯函数，便于 JVM 单测）。
 *
 * 背景：
 * - 0.18.0：内置文本规则（跳过 / 倒计时 / 关闭词 / X 符号）在「页面像主界面」时一律不点；
 * - 0.18.11：京东开屏是首页上的全屏浮层——首页的 RecyclerView 把页面判成主界面，
 *   但广告的「跳过」钮贴顶贴右，于是给**贴右上角的小按钮**开了例外（几何判据在
 *   [NodeGates.cornerSkipButton]，不在本对象里）；
 * - 0.18.13：例外收窄到只有「跳过 / 倒计时」两族——首页角落的「关闭」/「×」比「跳过」常见得多
 *   （WebView 关闭、活动条关闭），关闭词与 X 符号不享贴角例外。
 *
 * 0.18.24 放宽（有证据才放）：
 * - 「跳过 / 倒计时」照旧无条件享贴角例外（[alwaysAllowed]）；
 * - 「关闭词 / X 符号」在贴角的同时**页面带广告证据**（[hasAdEvidence]：SDK 资源名前缀 /
 *   「广告」「推广」等短文案 / 倒计时数字配跳过类文案）才放行（[closeNeedsEvidence] +
 *   [cornerAllowed]）；
 * - 没有广告证据的首页角落「关闭 / ×」仍被拒——0.18.13 的防线保留。
 */
object CornerGate {

    const val RULE_COMMON_TEXT = "splash-common-text"
    const val RULE_COUNTDOWN_PREFIX = "splash-countdown"
    const val RULE_CLOSE_TEXT = "splash-close-text"
    const val RULE_CLOSE_SYMBOL = "splash-close-symbol"
    /** 0.18.34：ASCII 单字母 X 关闭钮（整串匹配），与关闭 / X 族同一约束 */
    const val RULE_CLOSE_LETTER_X = "splash-close-letter-x"

    /** 「跳过 / 倒计时」：贴角时无条件享主界面闸例外 */
    fun alwaysAllowed(id: String): Boolean =
        id == RULE_COMMON_TEXT || id.startsWith(RULE_COUNTDOWN_PREFIX)

    /** 「关闭词 / X 符号」：贴角时还要页面带广告证据才放行（0.18.24） */
    fun closeNeedsEvidence(id: String): Boolean =
        id == RULE_CLOSE_TEXT || id == RULE_CLOSE_SYMBOL || id == RULE_CLOSE_LETTER_X

    /** 这些内置 id 属于「开屏文本规则」，要过主界面闸（[NodeGates.looksLikeMainPage]） */
    fun isSplashTextRuleId(id: String): Boolean = alwaysAllowed(id) || closeNeedsEvidence(id)

    /**
     * 贴角小按钮能不能绕过主界面闸。
     *
     * @param id           命中的内置规则 id
     * @param hasAdEvidence 页面是否带广告证据（只在「关闭词 / X 符号」时才需要调用方去算）
     */
    fun cornerAllowed(id: String, hasAdEvidence: Boolean): Boolean =
        alwaysAllowed(id) || (closeNeedsEvidence(id) && hasAdEvidence)
}
