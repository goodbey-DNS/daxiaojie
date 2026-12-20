package com.noteatoranges.skipad.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.18.28：快照审查「规则 → 命中节点」预演（RulePreview）。
 */
class RulePreviewTest {

    private val sw = 1220
    private val sh = 2712

    private fun n(
        idx: Int,
        text: String = "",
        desc: String = "",
        vid: String = "",
        l: Int, t: Int, r: Int, b: Int,
        cls: String = "android.widget.TextView",
    ) = RulePreview.Snap(idx, cls, text, desc, vid, true, l, t, r, b)

    @Test
    fun `文字规则 右上角小按钮会过闸 并给出预计点击点`() {
        val corner = n(1, text = "跳过", l = 1000, t = 60, r = 1120, b = 140)
        val r = RulePreview.evaluate(listOf(corner), sw, sh, textContains = "跳过")
        assertEquals(1, r.hitCount)
        assertTrue(r.verdicts[0].ok)
        assertEquals(1060 to 100, r.targetCenter)
    }

    @Test
    fun `屏幕中央的同名文字会被中央区闸拒`() {
        val center = n(2, text = "跳过", l = 540, t = 1300, r = 680, b = 1380)
        val r = RulePreview.evaluate(listOf(center), sw, sh, textContains = "跳过")
        assertEquals(0, r.hitCount)
        assertTrue(r.verdicts[0].reason.contains("中央"))
    }

    @Test
    fun `文字超长 面积过大 负向词 都会被拒且有原因`() {
        val long = n(3, text = "跳过" + "啊".repeat(30), l = 1000, t = 60, r = 1120, b = 140)
        val huge = n(4, text = "跳过", l = 0, t = 0, r = 1220, b = 900)
        val tutorial = n(5, text = "跳过新手教程", l = 1000, t = 60, r = 1120, b = 140)
        val r = RulePreview.evaluate(listOf(long, huge, tutorial), sw, sh, textContains = "跳过")
        assertEquals(0, r.hitCount)
        assertEquals(3, r.verdicts.size)
        assertTrue(r.verdicts[0].reason.contains("超长"))
        assertTrue(r.verdicts[1].reason.contains("面积"))
        assertTrue(r.verdicts[2].reason.contains("教程"))
    }

    @Test
    fun `viewId 命中不看中央区 也不吃文字长度闸`() {
        val center = n(6, vid = "com.x:id/iv_skip_btn", l = 560, t = 1300, r = 660, b = 1400)
        val r = RulePreview.evaluate(listOf(center), sw, sh, viewId = "iv_skip")
        assertEquals(1, r.hitCount)
        // viewId 不含文字：长度闸跳过
        assertTrue(r.verdicts[0].ok)
    }

    @Test
    fun `位置闸 zone 与线上同容差 超出位置被拒`() {
        val inside = n(7, text = "关闭", l = 1000, t = 60, r = 1120, b = 140)
        val outside = n(8, text = "关闭", l = 60, t = 2300, r = 180, b = 2380)
        val zone = RulePreview.Zone(0.82f, 0.02f, 0.92f, 0.05f)
        val r = RulePreview.evaluate(listOf(inside, outside), sw, sh, textContains = "关闭", zone = zone)
        assertEquals(1, r.hitCount)
        assertTrue(r.verdicts.first { it.node.idx == 8 }.reason.contains("位置"))
    }

    @Test
    fun `多个命中时不给单一预计点击点`() {
        val a = n(9, text = "跳过", l = 1000, t = 60, r = 1120, b = 140)
        val b = n(10, text = "跳过", l = 40, t = 60, r = 160, b = 140)
        val r = RulePreview.evaluate(listOf(a, b), sw, sh, textContains = "跳过")
        assertEquals(2, r.hitCount)
        assertNull(r.targetCenter)
    }

    @Test
    fun `空条件不产生任何候选`() {
        val a = n(11, text = "跳过", l = 1000, t = 60, r = 1120, b = 140)
        val r = RulePreview.evaluate(listOf(a), sw, sh, viewId = " ", textContains = null)
        assertTrue(r.verdicts.isEmpty())
        assertEquals(0, r.hitCount)
    }

    @Test
    fun `describe 给出通过和拒绝两种行`() {
        val a = n(12, text = "跳过", l = 1000, t = 60, r = 1120, b = 140)
        val okLine = RulePreview.describe(a, true, "")
        assertTrue(okLine.contains("✓"))
        assertTrue(okLine.contains("(1060, 100)"))
        val badLine = RulePreview.describe(a, false, "面积超出")
        assertTrue(badLine.contains("✗"))
        assertTrue(badLine.contains("面积超出"))
    }
}
