package com.noteatoranges.skipad.core

/**
 * 快照预览的画布坐标系（纯函数，JVM 可测）。
 *
 * 0.18.12 真机踩坑：淘宝首页用 ViewPager 预布局相邻页，无障碍树里混着大量
 * 离屏节点——`l` 能到 -1200，`r` 能到 21664。旧代码用
 * `maxOf(meta.screenW, 节点最大 r)` 当画布宽，1200×2608 的竖屏截图被算成
 * 21664×2608，按较短边等比缩放后整张图被压成 130px 高的一条细线。
 * 画布尺寸只能以截图本身为准；节点坐标超界是常态，画框时裁剪即可。
 */
object SnapshotViewport {

    /** 画布坐标系尺寸：截图尺寸优先；只有完全没有截图尺寸时才退回节点最大边界 */
    fun sourceSize(shotW: Int, shotH: Int, nodeMaxR: Int, nodeMaxB: Int): Pair<Int, Int> {
        val w = if (shotW > 0) shotW else maxOf(nodeMaxR, 0)
        val h = if (shotH > 0) shotH else maxOf(nodeMaxB, 0)
        return w to h
    }

    /** 节点是否与屏幕区域有交集：完全离屏的相邻页节点不进节点列表，免得列表被几十个「幽灵节点」占满 */
    fun onScreen(l: Int, t: Int, r: Int, b: Int, viewW: Int, viewH: Int): Boolean =
        r > l && b > t && r > 0 && l < viewW && b > 0 && t < viewH
}
