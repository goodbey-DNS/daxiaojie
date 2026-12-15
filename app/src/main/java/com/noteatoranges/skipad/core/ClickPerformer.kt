package com.noteatoranges.skipad.core

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/**
 * 点击执行器：语义点击优先，坐标手势兜底。
 *
 * 1. performAction(ACTION_CLICK)：语义事件，目标 App 的 onClick 逻辑最完整地执行；
 * 2. dispatchGesture 坐标点击（API 24+）：节点不吃 ACTION_CLICK，或 WebView 广告
 *    场景由调用方直接给坐标（design.md §4 L4 层）。
 *
 * 0.18.6（codex 审查 P0-1）：**不再向祖先冒泡 ACTION_CLICK**。以前节点点击失败会
 * 最多向上试 4 层祖先，不看祖先是否可点、面积多大、什么语义——自绘关闭钮或普通
 * 文字节点一旦点击失败，动作可能落到整张商品卡、横幅或整屏容器上。点哪个控件
 * 必须由调用方按各通道的闸门先选好（`NodeScanner.clickableAncestor` 那一层有
 * 面积/按钮级校验）；这里只点给定节点本身，失败就按它自己的中心坐标点一下，
 * 再不行就放弃（宁可漏跳）。
 */
class ClickPerformer(private val service: AccessibilityService) {

    fun click(node: AccessibilityNodeInfo): Boolean {
        if (runCatching { node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)) return true
        val rect = Rect()
        runCatching { node.getBoundsInScreen(rect) }
        if (rect.isEmpty) return false
        return clickPoint(rect.exactCenterX(), rect.exactCenterY())
    }

    fun clickPoint(x: Float, y: Float): Boolean {
        if (x <= 0f || y <= 0f) return false
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, STROKE_DURATION_MS))
            .build()
        return service.dispatchGesture(gesture, null, null)
    }

    private companion object {
        const val STROKE_DURATION_MS = 50L
    }
}
