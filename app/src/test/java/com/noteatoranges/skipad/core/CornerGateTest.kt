package com.noteatoranges.skipad.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 主界面闸的贴角例外（0.18.24 放宽：关闭词/X 贴角 + 广告证据才放行） */
class CornerGateTest {

    @Test
    fun `跳过与倒计时贴角无条件放行`() {
        assertTrue(CornerGate.cornerAllowed("splash-common-text", hasAdEvidence = false))
        assertTrue(CornerGate.cornerAllowed("splash-countdown-regex", hasAdEvidence = false))
        assertTrue(CornerGate.cornerAllowed("splash-countdown-num", hasAdEvidence = false))
        assertTrue(CornerGate.alwaysAllowed("splash-common-text"))
        assertFalse(CornerGate.closeNeedsEvidence("splash-common-text"))
    }

    @Test
    fun `关闭词与 X 符号贴角 没广告证据仍拒`() {
        // 0.18.13 防线：首页角落「关闭 / ×」没有广告证据 → 不放行
        assertFalse(CornerGate.cornerAllowed("splash-close-text", hasAdEvidence = false))
        assertFalse(CornerGate.cornerAllowed("splash-close-symbol", hasAdEvidence = false))
        assertFalse(CornerGate.cornerAllowed("splash-close-letter-x", hasAdEvidence = false))
    }

    @Test
    fun `关闭词与 X 符号贴角 带广告证据放行`() {
        assertTrue(CornerGate.cornerAllowed("splash-close-text", hasAdEvidence = true))
        assertTrue(CornerGate.cornerAllowed("splash-close-symbol", hasAdEvidence = true))
        assertTrue(CornerGate.cornerAllowed("splash-close-letter-x", hasAdEvidence = true))
    }

    @Test
    fun `未知规则 id 永远不放行`() {
        assertFalse(CornerGate.cornerAllowed("userrule:abc", hasAdEvidence = true))
        assertFalse(CornerGate.isSplashTextRuleId("userrule:abc"))
    }

    @Test
    fun `六种开屏文本规则都过主界面闸 viewId 规则不过这道闸`() {
        assertTrue(CornerGate.isSplashTextRuleId("splash-common-text"))
        assertTrue(CornerGate.isSplashTextRuleId("splash-countdown-regex"))
        assertTrue(CornerGate.isSplashTextRuleId("splash-countdown-num"))
        assertTrue(CornerGate.isSplashTextRuleId("splash-close-text"))
        assertTrue(CornerGate.isSplashTextRuleId("splash-close-symbol"))
        assertTrue(CornerGate.isSplashTextRuleId("splash-close-letter-x"))
        // viewId 规则（名字本身是强证据）不走主界面闸
        assertFalse(CornerGate.isSplashTextRuleId("ad-skip-viewid"))
        assertFalse(CornerGate.isSplashTextRuleId("splash-close-viewid"))
    }
}
