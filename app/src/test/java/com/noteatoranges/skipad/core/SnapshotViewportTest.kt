package com.noteatoranges.skipad.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 快照预览画布尺寸（`SnapshotViewport`）的 JVM 单测。
 *
 * 回归 0.18.12 真机问题：淘宝首页 ViewPager 把相邻页的离屏节点也放进无障碍树
 * （l 到 -1200、r 到 21664），旧代码用 max(截图宽, 节点最大 r) 当画布宽，
 * 1200×2608 的竖屏截图被算成 21664×2608，预览被压成 130px 高的一条细线。
 */
class SnapshotViewportTest {

    @Test
    fun `画布尺寸只认截图 离屏节点再大也不撑大画布`() {
        val (w, h) = SnapshotViewport.sourceSize(1200, 2608, nodeMaxR = 21664, nodeMaxB = 2608)
        assertEquals(1200, w)
        assertEquals(2608, h)
    }

    @Test
    fun `没有截图尺寸时才退回节点边界`() {
        val (w, h) = SnapshotViewport.sourceSize(0, 0, nodeMaxR = 1200, nodeMaxB = 2608)
        assertEquals(1200, w)
        assertEquals(2608, h)
    }

    @Test
    fun `节点边界为负或为零时退回 0 不乱算`() {
        val (w, h) = SnapshotViewport.sourceSize(0, 0, nodeMaxR = -500, nodeMaxB = 0)
        assertEquals(0, w)
        assertEquals(0, h)
    }

    @Test
    fun `截图宽高有一个缺失时仍以已有截图尺寸为准`() {
        // 宽有、高没有：高只能退回节点边界（不把宽一起拖去用节点值）
        val (w, h) = SnapshotViewport.sourceSize(1200, 0, nodeMaxR = 21664, nodeMaxB = 2608)
        assertEquals(1200, w)
        assertEquals(2608, h)
    }

    @Test
    fun `屏幕内与部分可见节点算 onScreen 完全离屏的不算`() {
        assertTrue(SnapshotViewport.onScreen(100, 200, 300, 400, 1200, 2608))
        // 左边切进屏幕一部分
        assertTrue(SnapshotViewport.onScreen(-100, 200, 50, 400, 1200, 2608))
        // 右边切进屏幕一部分
        assertTrue(SnapshotViewport.onScreen(1150, 200, 1400, 400, 1200, 2608))
        // 完全在左侧 / 右侧 / 上方 / 下方
        assertFalse(SnapshotViewport.onScreen(-1200, 200, -10, 400, 1200, 2608))
        assertFalse(SnapshotViewport.onScreen(1200, 200, 1400, 400, 1200, 2608))
        assertFalse(SnapshotViewport.onScreen(100, -300, 300, 0, 1200, 2608))
        assertFalse(SnapshotViewport.onScreen(100, 2608, 300, 2900, 1200, 2608))
        // 零尺寸节点不算
        assertFalse(SnapshotViewport.onScreen(100, 200, 100, 200, 1200, 2608))
    }
}
