package com.noteatoranges.skipad.core

/**
 * 补刀前对「目标还在」的身份核对（0.18.6，P1-4）。
 *
 * 点击后 800ms 核验时，同一个 App 的页面上可能已经换了内容。只按规则名/路径
 * 复核会把「新页面上同路径或同位置的另一个控件」当成原目标，然后用真实手势
 * 补点一下——那就是往新页面正文里点。这里要求 click 时记下的类名、页面、
 * 位置桶与当前节点一致；记下的是空串表示当时没采到，这一项不做要求。
 *
 * 抽成纯函数只为 JVM 可测（原逻辑直接读 `AccessibilityNodeInfo`，只能上真机）。
 */
object PendingIdentity {

    /**
     * 结构路径规则的复核：类名与位置桶都要与点击时一致。
     *
     * @param nodeCls 当前节点的类名（读不到为空串）
     * @param nodeRectKey 当前节点的矩形桶键（读不到为空串）
     * @param clickedCls 点击时的类名（`PendingSkip.nodeCls`）
     * @param clickedRectKey 点击时的矩形桶键（`PendingSkip.rectKey`）
     */
    fun pathOk(
        nodeCls: String,
        nodeRectKey: String,
        clickedCls: String,
        clickedRectKey: String,
    ): Boolean {
        if (clickedCls.isNotEmpty() && nodeCls != clickedCls) return false
        if (clickedRectKey.isNotEmpty() && nodeRectKey != clickedRectKey) return false
        return true
    }

    /**
     * 用户规则 / 关键字规则的复核：页面（两侧都已知时）与位置桶都要与点击时一致。
     *
     * @param nodeRectKey 当前节点的矩形桶键（读不到为空串）
     * @param clickedAct 点击时的页面类名
     * @param curAct 当前页面类名（读不到为空串）
     * @param clickedRectKey 点击时的矩形桶键
     */
    fun userOk(
        nodeRectKey: String,
        clickedAct: String,
        curAct: String,
        clickedRectKey: String,
    ): Boolean {
        if (clickedAct.isNotEmpty() && curAct.isNotEmpty() && curAct != clickedAct) return false
        if (clickedRectKey.isNotEmpty() && nodeRectKey != clickedRectKey) return false
        return true
    }
}
