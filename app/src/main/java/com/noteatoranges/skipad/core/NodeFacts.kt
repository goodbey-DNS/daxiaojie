package com.noteatoranges.skipad.core

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import java.util.LinkedHashMap

/**
 * 单个节点的属性快照。
 *
 * 无障碍节点属性都是跨进程（Binder）读取：`node.text`、`node.className`、
 * `getBoundsInScreen()` 每一次都是一趟 IPC。一次扫描里开屏通道和弹窗通道
 * 各走一遍树，同一个节点的同一属性会被读两遍——这层把读取结果记下来，
 * 第二次直接命中内存。
 *
 * 每个属性按需读取（lazy），因为不同算法要的字段不一样：开屏通道只读
 * text/desc/viewId，角落兜底才读 clickable/visible/bounds，不该为它们付钱。
 */
class NodeFacts(val node: AccessibilityNodeInfo) {

    private var rectValue: Rect? = null
    private var clsValue: String? = null
    private var vidValue: String? = null
    private var vidRead = false
    private var textValue: String? = null
    private var textRead = false
    private var descValue: String? = null
    private var descRead = false
    private var clickableValue: Boolean? = null
    private var visibleValue: Boolean? = null
    private var childrenValue: List<AccessibilityNodeInfo>? = null

    val rect: Rect
        get() = rectValue ?: Rect().also { node.getBoundsInScreen(it) }.also { rectValue = it }

    val cls: String
        get() = clsValue ?: (node.className?.toString() ?: "").also { clsValue = it }

    /** 空白文本按"没有文本"处理，避免拿空格去匹配 */
    val text: String?
        get() {
            if (!textRead) {
                textValue = node.text?.toString()?.takeIf { it.isNotBlank() }
                textRead = true
            }
            return textValue
        }

    val desc: String?
        get() {
            if (!descRead) {
                descValue = node.contentDescription?.toString()?.takeIf { it.isNotBlank() }
                descRead = true
            }
            return descValue
        }

    val vid: String?
        get() {
            if (!vidRead) {
                vidValue = node.viewIdResourceName
                vidRead = true
            }
            return vidValue
        }

    val clickable: Boolean
        get() = clickableValue ?: node.isClickable.also { clickableValue = it }

    val visible: Boolean
        get() = visibleValue ?: node.isVisibleToUser.also { visibleValue = it }

    /**
     * 子节点列表（0.18.8）：`getChild(i)` 同样是跨进程调用，而且 `childCount` / `getChild`
     * 在节点失效时还会抛越界异常。同一轮扫描里第一次遍历把子节点列表读出来记下，
     * 第二次遍历（开屏窗口里用户规则扫描后再跑词表扫描器）直接复用，不再重复走 Binder。
     * 读取失败一律当空列表（与原来逐次 runCatching 的语义一致）。
     */
    val children: List<AccessibilityNodeInfo>
        get() = childrenValue ?: runCatching {
            val count = node.childCount
            val out = ArrayList<AccessibilityNodeInfo>(count.coerceIn(0, 64))
            for (i in 0 until minOf(count, 64)) {
                runCatching { node.getChild(i) }.getOrNull()?.let { out.add(it) }
            }
            out
        }.getOrDefault(emptyList()).also { childrenValue = it }

    /** text 优先，无 text 用 contentDescription（图片型按钮常只有 desc） */
    val label: String?
        get() = text ?: desc
}

/**
 * 一次界面事件内的节点属性缓存（主线程使用，不加锁）。
 *
 * 生命周期由服务控制：每次 `scanAndAct` / `verifySkipOnce` 入口都会 `clear()`——
 * 0.18.6（codex 审查 P1-10）起缓存只在**单次扫描调用内**复用，不再跨事件存活：
 * 以前只在换 Activity 时清、TTL 1.2 秒，单 Activity App（Fragment/Compose/列表刷新）
 * 里同一个节点对象被复用，会读到旧文本、旧 bounds。换 App、换页面、验证结束也会清。
 * 宁可多读一次跨进程属性，也不能拿旧数据点错位置。
 */
class NodeFactsCache(
    private val maxEntries: Int = MAX_ENTRIES,
    /** 缓存有效期兜底：即使漏清，也不让属性在跨事件后长期有效（0.18.6 从 1200 收到 400） */
    private val ttlMs: Long = 400L,
) {

    private val map = object : LinkedHashMap<AccessibilityNodeInfo, NodeFacts>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<AccessibilityNodeInfo, NodeFacts>) =
            size > maxEntries
    }

    private var bornAt = SystemClock.elapsedRealtime()

    var hits = 0
        private set
    var misses = 0
        private set

    fun of(node: AccessibilityNodeInfo): NodeFacts {
        if (SystemClock.elapsedRealtime() - bornAt > ttlMs) clear()
        map[node]?.let {
            hits++
            return it
        }
        misses++
        return NodeFacts(node).also { map[node] = it }
    }

    fun clear() {
        map.clear()
        bornAt = SystemClock.elapsedRealtime()
        hits = 0
        misses = 0
    }

    val size: Int get() = map.size

    companion object {
        /** 一台 1080p 手机的界面通常 300~900 个节点，留一倍余量够两个通道共用 */
        const val MAX_ENTRIES = 1500
    }
}
