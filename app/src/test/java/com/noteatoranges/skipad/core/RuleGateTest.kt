package com.noteatoranges.skipad.core

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 规则闸门（`RuleGate`）：0.18.6 P1-8 拆成的「检查 / 记账」两步状态机。
 *
 * 为什么要单独测：这段逻辑原来埋在 `SkipAccessibilityService` 里，要覆盖只能上真机
 * 碰广告。它决定「一条规则还能不能再动第二次」——检查不消耗、只有动作成功才记账、
 * 换页保留冷却、续窗清空冷却，每一条都对应一个曾经踩过的坑。
 */
class RuleGateTest {

    private val gate = RuleGate()
    private val key = "com.demo|rule-a|"
    private val pkgPrefix = "com.demo|"

    // —— 检查不记账 ——

    @Test
    fun `首次检查放行`() {
        assertEquals(GateVerdict.OK, gate.check(key, 1000, 2, 10_000))
    }

    @Test
    fun `检查不消耗次数也不起冷却（连续检查都放行）`() {
        // 广告证据检查、重复点击判断、实际点击失败都会在动作之前调用 check。
        // 检查一旦记账，用户规则 maxCount 很小时一次失败就永久拦住（P1-8 修的就是这个）。
        repeat(5) { assertEquals(GateVerdict.OK, gate.check(key, 1000, 1, 10_000)) }
        assertEquals(0, gate.countOf(key))
        assertEquals(0L, gate.lastAtOf(key))
    }

    // —— 记账与冷却 ——

    @Test
    fun `commit 累计次数并记录时间`() {
        gate.commit(key, 10_000)
        gate.commit(key, 12_000)
        assertEquals(2, gate.countOf(key))
        assertEquals(12_000L, gate.lastAtOf(key))
    }

    @Test
    fun `commit 后冷却期内不放行`() {
        gate.commit(key, 10_000)
        assertEquals(GateVerdict.COOLDOWN, gate.check(key, 1000, 5, 10_001))
        assertEquals(GateVerdict.COOLDOWN, gate.check(key, 1000, 5, 10_999))
    }

    @Test
    fun `冷却边界时刻放行`() {
        gate.commit(key, 10_000)
        // 判据是 now - lastAt < cooldownMs，等于冷却时长就该放行
        assertEquals(GateVerdict.OK, gate.check(key, 1000, 5, 11_000))
    }

    @Test
    fun `cooldownMs 为 0 表示不设冷却`() {
        gate.commit(key, 10_000)
        assertEquals(GateVerdict.OK, gate.check(key, 0, 5, 10_001))
    }

    // —— 次数上限 ——

    @Test
    fun `次数用满后判 MAXED 冷却过了也一样`() {
        gate.commit(key, 10_000)
        gate.commit(key, 20_000)
        assertEquals(GateVerdict.MAXED, gate.check(key, 1000, 2, 300_000))
    }

    @Test
    fun `maxCount 为 0 表示不限次数`() {
        repeat(10) { gate.commit(key, 10_000L + it * 100_000) }
        assertEquals(GateVerdict.OK, gate.check(key, 0, 0, 10_000_000))
    }

    @Test
    fun `次数用满优先于冷却报出（两个条件都成立时）`() {
        gate.commit(key, 10_000)
        assertEquals(GateVerdict.MAXED, gate.check(key, 1000, 1, 10_500))
    }

    @Test
    fun `不同键互不影响`() {
        gate.commit("com.demo|a|", 10_000)
        assertEquals(GateVerdict.OK, gate.check("com.demo|b|", 1000, 1, 10_500))
    }

    // —— 换页 / 换 App / 续窗的复位 ——

    @Test
    fun `resetCounts 归零次数但保留冷却`() {
        gate.commit(key, 10_000)
        gate.resetCounts(pkgPrefix)
        assertEquals(0, gate.countOf(key))
        assertEquals(10_000L, gate.lastAtOf(key))
        // 切出去看一眼通知栏再回来，不该立刻又获得一次点击机会
        assertEquals(GateVerdict.COOLDOWN, gate.check(key, 5000, 1, 12_000))
    }

    @Test
    fun `resetAll 次数与冷却都清零（续窗另一页可立刻命中）`() {
        gate.commit(key, 10_000)
        gate.resetAll(pkgPrefix)
        assertEquals(0, gate.countOf(key))
        assertEquals(0L, gate.lastAtOf(key))
        assertEquals(GateVerdict.OK, gate.check(key, 5000, 1, 10_001))
    }

    @Test
    fun `reset 只动本包前缀_不串到包名前缀相近的别的包`() {
        val other = "com.demo2|rule-a|"
        gate.commit(key, 10_000)
        gate.commit(other, 10_000)
        gate.resetCounts(pkgPrefix)
        assertEquals(0, gate.countOf(key))
        assertEquals(1, gate.countOf(other))
        gate.resetAll(pkgPrefix)
        assertEquals(10_000L, gate.lastAtOf(other))
    }

    // —— 裁剪（P2-16） ——

    @Test
    fun `prune 超过上限才删_同前缀保留 keep 个_不碰其它键`() {
        val prefix = "com.demo|page-ad|"
        repeat(40) { gate.commit("$prefix$it", 10_000L + it) }
        gate.commit("com.demo|other|", 10_000)
        gate.prune(prefix, 32, 24)
        val left = (0 until 40).count { gate.countOf("$prefix$it") > 0 }
        assertEquals(24, left)
        assertEquals(1, gate.countOf("com.demo|other|"))
    }

    @Test
    fun `prune 不超过上限不动`() {
        val prefix = "com.demo|page-ad|"
        repeat(32) { gate.commit("$prefix$it", 10_000L + it) }
        gate.prune(prefix, 32, 24)
        assertEquals(32, (0 until 32).count { gate.countOf("$prefix$it") > 0 })
    }
}
