package com.noteatoranges.skipad.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 像素规则高级参数的区间夹取（0.18.18）：默认保守，只允许在安全区间内调 */
class PixelTuningTest {

    @Test
    fun `默认值来自 PixelMatcher 常量`() {
        assertEquals(PixelMatcher.SEARCH_X_RATIO, PixelTuning.DEFAULT_SEARCH_X)
        assertEquals(PixelMatcher.SEARCH_Y_RATIO, PixelTuning.DEFAULT_SEARCH_Y)
        assertEquals(PixelMatcher.MATCH_THRESHOLD, PixelTuning.DEFAULT_THRESHOLD)
        assertTrue(PixelTuning.isDefault(PixelTuning.DEFAULT))
    }

    @Test
    fun `阈值低于下限夹回 0_85 高于上限夹回 1_0`() {
        val low = PixelTuning.clamp(0.10f, 0.08f, 0.50f)
        assertEquals(PixelTuning.MIN_THRESHOLD, low.threshold, 1e-6f)
        val high = PixelTuning.clamp(0.10f, 0.08f, 1.20f)
        assertEquals(PixelTuning.MAX_THRESHOLD, high.threshold, 1e-6f)
        // 不放松：夹回后仍不低于 0.85
        assertTrue(low.threshold >= 0.85f)
    }

    @Test
    fun `搜索范围夹在保守区间内`() {
        val t = PixelTuning.clamp(0.90f, 0.90f, 0.90f)
        assertEquals(PixelTuning.MAX_SEARCH_X, t.searchX, 1e-6f)
        assertEquals(PixelTuning.MAX_SEARCH_Y, t.searchY, 1e-6f)
        val small = PixelTuning.clamp(0.001f, 0.001f, 0.90f)
        assertEquals(PixelTuning.MIN_SEARCH_X, small.searchX, 1e-6f)
        assertEquals(PixelTuning.MIN_SEARCH_Y, small.searchY, 1e-6f)
    }

    @Test
    fun `区间内的值原样保留 非正数或 NaN 回默认`() {
        val t = PixelTuning.clamp(0.12f, 0.06f, 0.93f)
        assertEquals(0.12f, t.searchX, 1e-6f)
        assertEquals(0.06f, t.searchY, 1e-6f)
        assertEquals(0.93f, t.threshold, 1e-6f)
        assertFalse(PixelTuning.isDefault(t))
        val bad = PixelTuning.clamp(Float.NaN, 0f, -1f)
        assertEquals(PixelTuning.DEFAULT_SEARCH_X, bad.searchX, 1e-6f)
        assertEquals(PixelTuning.DEFAULT_SEARCH_Y, bad.searchY, 1e-6f)
        assertEquals(PixelTuning.DEFAULT_THRESHOLD, bad.threshold, 1e-6f)
    }
}
