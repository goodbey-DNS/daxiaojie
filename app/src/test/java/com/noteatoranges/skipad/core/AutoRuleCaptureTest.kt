package com.noteatoranges.skipad.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

/** 0.18.39：无文字开屏页的自动采集（两帧差定位右上角倒计时数字块）。 */
class AutoRuleCaptureTest {

    private fun blank(w: Int, h: Int, v: Int = 200): IntArray = IntArray(w * h) { v }

    @Test
    fun `右上角变化的小块给出归一化中心`() {
        val w = 200; val h = 400
        val a = blank(w, h)
        val b = blank(w, h)
        // 在 (150..158, 40..48) 改亮度：右上区域里的小块
        for (y in 40 until 48) for (x in 150 until 158) b[y * w + x] = 20
        val pt = AutoRuleCapture.locate(a, b, w, h)
        assertNotNull(pt)
        assertEquals(154f / w, pt!!.cx, 0.03f)
        assertEquals(44f / h, pt.cy, 0.03f)
    }

    @Test
    fun `没有变化或变化在左下角都不认`() {
        val w = 200; val h = 400
        val a = blank(w, h)
        assertNull(AutoRuleCapture.locate(a, a.copyOf(), w, h))
        val b = a.copyOf()
        for (y in 300 until 308) for (x in 10 until 18) b[y * w + x] = 20
        assertNull(AutoRuleCapture.locate(a, b, w, h))
    }

    @Test
    fun `变化块过大不算按钮（整屏换图）`() {
        val w = 200; val h = 400
        val a = blank(w, h)
        val b = blank(w, h, 30)
        assertNull(AutoRuleCapture.locate(a, b, w, h))
    }
}
