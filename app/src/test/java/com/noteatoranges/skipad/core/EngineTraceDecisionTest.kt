package com.noteatoranges.skipad.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 结论日志（decision.log）的收录口径（0.18.20）。
 *
 * 没电脑时用户只能看 App 内诊断页 / 导出日志：哪些行进得了结论日志就决定了
 * 「出了问题查不查得到」。这里把关键前缀钉死，防止以后改动把像素规则/规则生成/
 * 自动抓取这些链路重新漏掉。
 */
class EngineTraceDecisionTest {

    @Test
    fun `像素规则链路的关键行进结论日志`() {
        assertTrue(EngineTrace.isDecisionLine("pixel-hit com.taobao.taobao id=r1 score=1.00 at=(949,1677) tpl=2"))
        assertTrue(EngineTrace.isDecisionLine("pixel-miss com.taobao.taobao id=r1 best=0.76 tpl=0/2"))
        assertTrue(EngineTrace.isDecisionLine("pixel-verify ok com.taobao.taobao id=r1 tries=2"))
        assertTrue(EngineTrace.isDecisionLine("pixel-verify still-final com.taobao.taobao id=r1 score=1.0 tries=2"))
        // 中间过程行不进：still 只是第一次核验，最终结论由 still-final / ok 给
        assertFalse(EngineTrace.isDecisionLine("pixel-verify still com.taobao.taobao id=r1 score=1.0 retry=1"))
    }

    @Test
    fun `开屏命中与拒绝理由进结论日志`() {
        assertTrue(EngineTrace.isDecisionLine("hot-open com.sina.weibo act=SplashActivity"))
        assertTrue(EngineTrace.isDecisionLine("hot-hit com.sina.weibo 1903ms 规则=splash-close-symbol"))
        assertTrue(EngineTrace.isDecisionLine("no-ad-evidence com.x 「关闭按钮」 规则=splash-close-text"))
        assertTrue(EngineTrace.isDecisionLine("splash-text-in-app com.x 规则=splash-common-text 页面像主界面，不点"))
    }

    @Test
    fun `开屏 Activity 作用域与漏跳回执行进结论日志`() {
        // 0.18.26：以前这几行只走 logcat（traceV 还抽签），App 诊断页/导出日志里看不到
        assertTrue(EngineTrace.isDecisionLine("splash-act-allow com.test.splashprobe act=SplashGateActivity 规则=splash-close-text 开屏类 Activity，主界面闸放行"))
        assertTrue(EngineTrace.isDecisionLine("splash-evidence com.taobao.taobao scan=3"))
        assertTrue(EngineTrace.isDecisionLine("splash-miss com.taobao.taobao scans=31"))
        assertTrue(EngineTrace.isDecisionLine("splash-extend com.xunlei.downloadprovider cls=LaunchActivity +786ms"))
        assertTrue(EngineTrace.isDecisionLine("splash-window com.taobao.taobao open"))
        assertTrue(EngineTrace.isDecisionLine("miss-auto-capture com.taobao.taobao"))
    }

    @Test
    fun `兜底开窗与自证闸压掉的行进结论日志`() {
        // 0.18.21：画中画/分屏把 lastShownPkg 带偏时，兜底被自证闸压掉——
        // 「开屏为什么没跳」的第一现场就是这一行，不进结论日志就查不到
        assertTrue(EngineTrace.isDecisionLine("wcc-switch com.sina.weibo prev=com.video.pip"))
        assertTrue(EngineTrace.isDecisionLine("wcc-switch com.sina.weibo self=820ms 自证在场，判为滞后不切窗"))
    }

    @Test
    fun `规则生成与抓快照关键行进结论日志`() {
        assertTrue(EngineTrace.isDecisionLine("rule-gen app=com.sina.weibo id=r9 vid=- text=跳过"))
        assertTrue(EngineTrace.isDecisionLine("pixel-rule-gen app=com.taobao.taobao id=r1 at=(499,2000)"))
        assertTrue(EngineTrace.isDecisionLine("pixel-tpl-add app=com.taobao.taobao id=r1 n=2 at=(949,1678)"))
        assertTrue(EngineTrace.isDecisionLine("auto-capture com.taobao.taobao"))
        assertTrue(EngineTrace.isDecisionLine("capture attempt=0 candidates=1 pkg=com.x otherPkg=com.x"))
        assertTrue(EngineTrace.isDecisionLine("capture-shot-ratelimit retry=1"))
    }

    @Test
    fun `高频噪音行不进结论日志`() {
        assertFalse(EngineTrace.isDecisionLine("scan com.sina.weibo 8ms: no-match nodes=3"))
        assertFalse(EngineTrace.isDecisionLine("wsc com.sina.weibo prev=com.miui.home fresh=true cls=x"))
        assertFalse(EngineTrace.isDecisionLine("match com.sina.weibo 5ms: HIT「跳过」 规则=splash-common-text"))
    }

    @Test
    fun `0_18_35 未开窗 被闸拦 续窗 用户切走进结论日志`() {
        assertTrue(EngineTrace.isDecisionLine("switch-blocked com.sina.weibo reason=warmup prev=com.miui.home"))
        assertTrue(EngineTrace.isDecisionLine("gate-cd com.sina.weibo|splash-common-text 300ms/1200ms"))
        assertTrue(EngineTrace.isDecisionLine("gate-max com.sina.weibo|user:12 1/1"))
        assertTrue(EngineTrace.isDecisionLine("cooldown com.sina.weibo 367ms"))
        assertTrue(EngineTrace.isDecisionLine("match-dup com.sina.weibo 规则=splash-common-text"))
        assertTrue(EngineTrace.isDecisionLine("click-dup 121|10|151|19"))
        assertTrue(EngineTrace.isDecisionLine("hot-budget com.sina.weibo 40"))
        assertTrue(EngineTrace.isDecisionLine("delay-wait com.sina.weibo 规则=user:1 30ms/150ms"))
        assertTrue(EngineTrace.isDecisionLine("delay-timeout com.sina.weibo 规则=user:1 9000ms>5000ms"))
        assertTrue(EngineTrace.isDecisionLine("retry-check com.sina.weibo new=Second lastHit=First age=500 retried=null"))
        assertTrue(EngineTrace.isDecisionLine("retry-window com.sina.weibo act=Second after=493ms"))
        assertTrue(EngineTrace.isDecisionLine("retry-hold-unknown com.sina.weibo cls= 等下一次带类名的 WSC"))
        assertTrue(EngineTrace.isDecisionLine("retry-skip-not-splash com.sina.weibo act=MainActivity"))
        assertTrue(EngineTrace.isDecisionLine("retry-skip-plain com.sina.weibo act=MainActivity"))
        assertTrue(EngineTrace.isDecisionLine("user-left com.sina.weibo → com.miui.home（用户切走），不拉黑不记账"))
    }
}
