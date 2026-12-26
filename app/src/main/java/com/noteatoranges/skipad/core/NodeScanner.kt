package com.noteatoranges.skipad.core

import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

/**
 * 在节点树中定位规则指定的目标：BFS 遍历 → 规则匹配 → 安全校验 → 返回可点击节点。
 *
 * 0.18.7 口径（codex 审查 P3-25：旧注释说「只剩用户规则」已与实现不符）：
 * 本扫描器执行的规则来自三处 —— 用户从快照点选生成（[com.noteatoranges.skipad.db.RuleStore]
 * 里 kind=node、无结构路径的规则）、开屏窗口内的内置词表（[BuiltinRules]）、用户手输
 * 关键字（`kw:<pkg>`）。页内弹窗（0.18.14 起）无自动通道，只认用户手动快照建的规则
 * （节点规则与像素规则），不走本扫描器之外的几何猜测。
 *
 * 匹配两层：
 * - 文本包含匹配（需过位置闸与相对长度闸，防页面正文误触）；
 * - viewId 包含匹配（快照点选时记下的资源名，免位置闸）。
 *
 * 注：AccessibilityNodeInfo.recycle() 在 API 33+ 已废弃（系统接管回收）；
 * 低版本上不主动回收只造成轻微内存压力，换来规避 recycle 误用型崩溃，有意不回收。
 */
class NodeScanner(
    rules: List<SkipRule>,
    /** 共享的节点属性缓存：同一次事件里多次扫描复用同一份读取结果 */
    private val facts: NodeFactsCache? = null,
    /**
     * 用户排除词：命中即整条拒绝。优先级高于命中词——用户写「跳过新手引导」
     * 就是为了把这类命中挡掉，绝不能先看命中词再考虑排除词
     */
    private val excludes: List<String> = emptyList(),
) {

    private fun factsOf(node: AccessibilityNodeInfo): NodeFacts =
        facts?.of(node) ?: NodeFacts(node)

    private data class Compiled(
        val rule: SkipRule,
        val regexes: List<Regex>,
        val keywords: List<String>,
        val viewIds: List<String>,
    )

    /**
     * 命中详情。
     *
     * hitLen 是命中短语的长度，用来做「相对长度闸」：命中词越短，允许的额外字数越少。
     * viewId / 正则命中没有确定短语，hitLen=0、byText=false，仍用规则的绝对上限。
     */
    private data class Match(val node: Compiled, val hitLen: Int, val byText: Boolean)

    private val compiled: List<Compiled> = rules.filter { it.enabled }.mapNotNull { r ->
        // 正则写错不该让整组规则失效：Regex() 在构造时抛 PatternSyntaxException，
        // 以前这条异常会在每次事件里抛一遍，扫描器永远建不起来，用户只看到「规则不生效」
        val regexes = if (r.regex) {
            r.patterns.mapNotNull { p -> runCatching { Regex(p) }.getOrNull() }
        } else {
            emptyList()
        }
        if (r.regex && regexes.isEmpty()) return@mapNotNull null
        Compiled(
            rule = r,
            regexes = regexes,
            keywords = if (!r.regex) r.patterns.map { it.lowercase(Locale.ROOT) } else emptyList(),
            viewIds = r.viewIds.map { it.lowercase(Locale.ROOT) },
        )
    }

    /** 最近一次扫描的诊断信息（节点数/采样文本与 viewId/匹配与拒绝原因），供真机排查 */
    var lastDebug: String? = null
        private set

    /**
     * 诊断字符串开关。拼接采样文本是每次扫描都要做的，信息流里一秒扫十几次，
     * 不输出日志时这部分是纯浪费，默认关掉
     */
    var verbose = false

    /** 返回 (可点击目标节点, 命中的规则)；找不到返回 null */
    fun findSkipTarget(
        root: AccessibilityNodeInfo,
        screenW: Int,
        screenH: Int,
    ): Pair<AccessibilityNodeInfo, SkipRule>? {
        if (screenW <= 0 || screenH <= 0) return null
        // 用**单调时钟**而不是 System.currentTimeMillis()：后者会被校时/手动改时间改动，
        // 往回跳会让本次扫描提前中止（漏跳），往前跳会让超时永不触发（主线程长时间遍历）
        val deadline = SystemClock.elapsedRealtime() + TRAVERSE_TIMEOUT_MS

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        val samples = LinkedHashSet<String>()
        var reject: String? = null

        while (queue.isNotEmpty()) {
            if (visited++ > MAX_NODES || SystemClock.elapsedRealtime() > deadline) {
                lastDebug = if (verbose) {
                    "ABORT nodes=$visited texts=${samples.joinToString("|").take(180)}"
                } else {
                    "ABORT nodes=$visited"
                }
                return null
            }
            val node = queue.removeFirst()
            val f = factsOf(node)

            val text = runCatching { f.label }.getOrNull()
            if (text != null && samples.size < 20) samples.add(text.take(16))
            val vid = runCatching { f.vid }.getOrNull()?.lowercase(Locale.ROOT)
            if (vid != null && samples.size < 20) samples.add("vid=$vid")

            val matched = firstMatch(node, text, vid)
            if (matched != null) {
                val byViewId = vid != null && matched.node.rule.viewIdHit(vid)
                val limit = allowedLen(matched)
                val tooLong = text != null && !NodeGates.textLengthAllowed(text.length, limit)
                // 排除词命中 = 整屏放弃。界面上写的就是「排除词命中就整屏放弃」，
                // 而以前只拒这一个节点、接着扫下一个，等于承诺没兑现，
                // 用户写了排除词却还是被点了
                if (text != null && excludes.any { text.contains(it, ignoreCase = true) }) {
                    lastDebug = "EXCLUDE「${text.take(12)}」整屏放弃"
                    return null
                }
                // 负向闸：教程 / 引导 / 新手 这类「跳过」不是广告按钮。
                // 0.17.33 起同时查 viewId：新手引导页的按钮文本常写「跳过」，而资源名是
                // skip_intro / skip_guide 这类——只查文本等于只挡了一半，而引导页被点掉
                // 用户看到的是功能全丢，比漏跳一个广告严重得多。
                val negative = listOfNotNull(text, vid).any { negativeHintHit(it) }
                if (negative) {
                    reject = "「${(text ?: vid)?.take(12)}」疑似教程/引导/登录类"
                } else if (tooLong) {
                    // tooLong 的初始化里已经含 `text != null`，K2 会把这条信息带进分支，
                    // 所以这里不必再判一次（再判编译器会报「Condition is always true」）
                    // 文本长度闸对 viewId 命中同样生效：长文本控件（正文里提到关键字）
                    // 不该被点。无文本的 viewId 命中仍放行，那是按钮本体只有 id 的形态
                    reject = "「${text.take(12)}」文本超长(${text.length}>$limit)"
                } else if (!byViewId && text == null) {
                    reject = "「${vid?.take(12)}」无文本且非 viewId 命中"
                } else {
                    // 找不到可点击祖先时退回节点本身：ClickPerformer 会先试 performAction，
                    // 失败再按节点中心坐标点。有些跳过按钮是纯 TextView（clickable=false、
                    // 祖先也不可点），只有这条路能点掉
                    val cand = runCatching { clickableAncestor(node) }.getOrNull() ?: node
                    // 节点可能在遍历中途失效（页面已跳走），属性读取会抛。这里一律当「本节点
                    // 不可用」处理而不是让整次扫描崩掉——0.17.12 在淘宝页就是这个形态
                    val candFacts = runCatching { factsOf(cand) }.getOrNull()
                    val visible = candFacts != null && runCatching { candFacts.visible }.getOrDefault(false)
                    if (candFacts == null || !visible) {
                        reject = "「${(text ?: vid)?.take(12)}」不可见"
                    } else {
                        var target = cand
                        var fellBack = false
                        var rect = runCatching { candFacts.rect }.getOrNull()
                        if (rect == null || rect.width() <= 0 || rect.height() <= 0) {
                            reject = "「${(text ?: vid)?.take(12)}」矩形无效"
                            continue
                        }
                        // 可点祖先是整屏容器时，退回点命中节点自身。
                        //
                        // 不少 App 把根布局设成 clickable，用来实现「点空白关闭弹窗」。
                        // 开屏页里那个「跳过」就挂在这层容器下面，于是可点祖先 = 整屏，
                        // 面积闸把它判掉，连带把里面那个真正的按钮一起放弃——表现为漏跳，
                        // 而且日志只写「超出面积上限」，看起来像规则写错了。
                        //
                        // 换回命中节点本身是更安全的做法：它是几十像素的小控件，
                        // 点它的中心永远落在按钮上；而点整屏容器的中心会落到容器里的随机内容。
                        if (target !== node && !NodeGates.areaAllowed(
                                rect.width(), rect.height(), screenW, screenH,
                                matched.node.rule.maxAreaRatio,
                            )
                        ) {
                            val selfRect = runCatching { f.rect }.getOrNull()
                            val selfVisible = runCatching { f.visible }.getOrDefault(false)
                            // 关键前提：**自身必须可点**才允许退回点自身。
                            //
                            // 真实广告里常见这种布局：整块广告图（或整屏容器）设成 clickable，
                            // 用来做「点任意处跳落地页」；「跳过」只是画在上面的一层
                            // clickable=false 的装饰。此时退回点自身的坐标，触摸命中的
                            // 仍然是那个可点容器——点了等于打开广告。
                            //
                            // 2026-12-13 用探针 R6 复现过：命中「跳过」→ 祖先过大 → 点自身
                            // → 探针收到的是父容器的点击（打开广告）。这类布局是反跳过的，
                            // 唯一安全动作是放弃。
                            if (selfRect != null && selfVisible && f.clickable &&
                                NodeGates.shouldFallbackToSelf(
                                    rect.width(), rect.height(),
                                    selfRect.width(), selfRect.height(),
                                    screenW, screenH, matched.node.rule.maxAreaRatio,
                                )
                            ) {
                                target = node
                                rect = selfRect
                                fellBack = true
                            } else if (!f.clickable) {
                                reject = "「${(text ?: vid)?.take(12)}」祖先过大且自身不可点（点了会打开广告）"
                                continue
                            }
                        }
                        // 0.18.6（codex 审查 P1-3）：祖先面积合规也不代表它像按钮——一条
                        // 1080×180（7.4% 屏）的横幅、整张卡片都在 12% 上限内，点下去落到
                        // 横幅/卡片中心，可能直接触发落地页。按钮级祖先必须不比文字节点
                        // 大出一个量级（宽 ≤4 倍、高 ≤2.2 倍），否则放弃。
                        if (target !== node) {
                            val selfRectForGate = runCatching { f.rect }.getOrNull()
                            if (selfRectForGate == null || !NodeGates.buttonAncestorAllowed(
                                    rect.width(), rect.height(),
                                    selfRectForGate.width(), selfRectForGate.height(),
                                    screenW, screenH, matched.node.rule.maxAreaRatio,
                                )
                            ) {
                                reject = "「${(text ?: vid)?.take(12)}」可点祖先不像按钮" +
                                    "(${rect.width()}x${rect.height()})"
                                continue
                            }
                        }
                        // 日志用像素尺寸，不用占屏百分比。
                        //
                        // 原先打的是 (area / screenArea * 100).toInt()，toInt() 直接截断，
                        // 任何小于 1% 的节点都显示成「面积0%」。1220×2712 的屏上 1% 是三万
                        // 多平方像素，0.99% 也有 180×180——一个完全正常的按钮，在日志里
                        // 和 1 平方像素的碎屑长得一模一样。0.17.51 排查清理大师时就被这个
                        // 误导过：看到「面积0%」先判成「极小节点被误点」，读了代码才知道
                        // 只是打印精度。尺寸一眼能对上一个按钮，百分比还得反算。
                        val sizeText = "${rect.width()}x${rect.height()}"
                        // 位置闸：排除屏幕中央主体区，那里出现关键字基本是正文而不是按钮。
                        // viewId 命中的是按钮本体，免此闸。
                        val cx = rect.exactCenterX()
                        val cy = rect.exactCenterY()
                        val inCenter = NodeGates.inCenterRegion(cx, cy, screenW, screenH)
                        // 位置校验：规则记了用户点选时的位置，就只认那块地方；
                        // 没记（旧规则）才退回「屏幕正中算正文」的粗闸。
                        // 比的是命中节点本身（带文字那个）的矩形，不是可点击祖先——
                        // 旧布局里跳过按钮常是一个全宽横栏里的两个字，用祖先矩形比就会被判在外面
                        val zone = matched.node.rule.zone
                        val zoneMismatch = matched.node.rule.zoneMismatch
                        val hitRect = runCatching { f.rect }.getOrNull()
                        if (hitRect == null) {
                            reject = "「${text?.take(12)}」命中节点已失效"
                            continue
                        }
                        val zoneOk = zone == null || zoneHit(zone, hitRect, screenW, screenH)
                        if (zoneMismatch) {
                            // 0.18.6（codex 审查 P1-6）：规则记录方向与当前方向不一致时，
                            // 以前 zoneFor 返回 null → 被当成「没有位置约束」，页面别处同名
                            // 文字都能命中。现在直接停用这条规则（宁可漏跳），不再扩大范围。
                            reject = "「${text?.take(12)}」屏幕方向与记录不一致，规则停用"
                        } else if (!zoneOk) {
                            reject = "「${text?.take(12)}」不在记录的位置"
                        } else if (!neighborHasHint(node, matched.node.rule.neighborHints)) {
                            // 倒计时数字这类「旁边必须有跳过文案」的规则：孤立数字不点
                            reject = "「${text?.take(12)}」附近没有跳过文案"
                        } else if (matched.node.rule.parentNames.isNotEmpty() &&
                            !NodeGates.ancestorAllowed(ancestorClassesOf(node), matched.node.rule.parentNames)
                        ) {
                            // 规则要求了父容器（从快照点选时锁定的）：祖先里找不到就不动手。
                            // 这条是收紧，不是放宽——失配的代价是漏跳，误判的代价是乱点
                            reject = "「${text?.take(12)}」父容器不符"
                        } else if (zone == null && !byViewId && !matched.node.rule.allowCenter && inCenter) {
                            reject = "「${text?.take(12)}」在中央区域(cx=${cx.toInt()},cy=${cy.toInt()})"
                        } else if (NodeGates.areaAllowed(
                                rect.width(), rect.height(), screenW, screenH,
                                matched.node.rule.maxAreaRatio,
                            )) {
                            lastDebug = buildString {
                                append("HIT「${(text ?: vid)?.take(20)}」")
                                append(sizeText)
                                append(" 规则=${matched.node.rule.id}")
                                if (byViewId) append("(viewId)")
                                if (fellBack) append("(祖先过大→点自身)")
                            }
                            return target to matched.node.rule
                        } else {
                            reject = "「${text?.take(12)}」${sizeText} 超出面积上限"
                        }
                    }
                }
            }

            // 0.18.8（P2-22 轻量优化）：子树边也走共享缓存（NodeFacts.children）——
            // 同一轮扫描里第二次遍历（开屏窗口：用户规则没命中再跑词表扫描器）不再
            // 重复 getChild 的跨进程调用；factsCache 在 scanAndAct 入口清空，单次扫描内有效。
            // children 内部已逐下标 runCatching（childCount / getChild 在节点失效时不一致会抛
            // ArrayIndexOutOfBoundsException，系统内部 LongArray.get 越界直接抛）。
            f.children.forEach(queue::add)
        }
        lastDebug = if (verbose) {
            "no-match nodes=$visited texts=[${samples.joinToString("|").take(180)}]" +
                (reject?.let { " reject=$it" } ?: "")
        } else {
            "no-match nodes=$visited"
        }
        return null
    }

    /**
     * 分隔符归一化再匹配。
     *
     * 按钮文字常写成「跳 过」「[跳过]」「跳·过」「跳\n过」，原样 contains 一个都
     * 命中不了。归一化只去掉分隔符，不改变字序，所以不会把两段不相干文字拼成命中。
     */
    private fun normalizeForMatch(s: String): String = s.replace(SEPARATOR_RE, "")

    /**
     * 文本长度上限（相对闸）。
     *
     * 固定 24 字对「跳过」这种两个字的词等于没闸——正文里提到关键字的一整句都能过。
     * 改成「命中短语长度 + [TEXT_SLACK]」，同时不超过规则的绝对上限。
     */
    private fun allowedLen(m: Match): Int =
        textLenLimit(m.node.rule.maxTextLength, m.byText, m.hitLen, TEXT_SLACK)

    private fun firstMatch(
        node: AccessibilityNodeInfo,
        text: String?,
        vid: String?,
    ): Match? {
        val lower = text?.lowercase(Locale.ROOT)
        val norm = lower?.let { normalizeForMatch(it) }
        for (c in compiled) {
            if (text != null && lower != null) {
                if (c.regexes.any { it.containsMatchIn(text) }) return Match(c, 0, true)
                c.keywords.firstOrNull { kwHit(c, lower, it) }
                    ?.let { return Match(c, it.length, true) }
                // 归一化后再试一次：「跳 过」「[跳过]」「跳·过」
                if (norm != null && norm.isNotEmpty() && norm != lower) {
                    c.keywords.firstOrNull { kwHit(c, norm, it) }
                        ?.let { return Match(c, it.length, true) }
                }
            }
            if (vid != null && c.rule.viewIdHit(vid)) return Match(c, 0, false)
        }
        return null
    }

    /**
     * 关键字是否命中。
     *
     * 用户词：包含匹配即可——他写「放弃福利」就是明确要这一段出现在控件里。
     * 内置通用词：还要求关键字落在首尾（见 [SkipRule.strictText]）。否则「广告跳过项目」
     * 这类会话标题、列表正文只要含「跳过」两个字就会被当成开屏按钮点掉。
     */
    private fun kwHit(c: Compiled, s: String, kw: String): Boolean {
        if (!s.contains(kw)) return false
        if (!c.rule.strictText) return true
        return strictKeywordHit(s, kw)
    }

    /**
     * 命中节点是否落在「用户点选时那个控件」的位置附近。
     *
     * 容差横 8%、纵 12%：纵向偏大是因为规则存的是抓取时的全屏比例，回放时比的是
     * 不含导航栏的可用高度，两者相差约 9%，容差不留余量会把整条规则判死。
     * 判据用「相交面积 ≥ 较小者的 25%」而不是「中心点落在范围内」：全宽横栏里的
     * 两个字中心靠近右侧，用中心点判会误杀，用相交判只看它们是否在同一块地方。
     */
    private fun zoneHit(zone: RectF, hit: Rect, screenW: Int, screenH: Int): Boolean {
        val l = (zone.left - ZONE_TOL_X) * screenW
        val t = (zone.top - ZONE_TOL_Y) * screenH
        val r = (zone.right + ZONE_TOL_X) * screenW
        val b = (zone.bottom + ZONE_TOL_Y) * screenH
        val inter = RectF()
        if (!inter.setIntersect(RectF(l, t, r, b), RectF(hit))) return false
        val hitArea = hit.width().toFloat() * hit.height()
        val zoneArea = (r - l) * (b - t)
        val small = minOf(hitArea, zoneArea)
        return small <= 0f || inter.width() * inter.height() >= small * ZONE_MIN_OVERLAP
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var cur: AccessibilityNodeInfo? = node
        var hops = 0
        while (cur != null && hops < ANCESTOR_HOPS) {
            // 取一次局部引用：cur 是 var，直接用 cur.xxx 在 lambda 里过不了智能转换
            val n: AccessibilityNodeInfo = cur
            if (runCatching { n.isClickable }.getOrDefault(false)) return n
            cur = runCatching { n.parent }.getOrNull()
            hops++
        }
        return null
    }

    /**
     * 命中节点附近是否出现指定文案（自身 / 父节点 / 兄弟节点）。
     *
     * 只向上看两层：开屏页的倒计时与跳过文案通常是同一容器里的两个子节点
     * （父 → 数字 + 文案），或者文案在外层横栏里。再往上就是整张广告图，
     * 那里的文字和这个数字没有判别关系，看得越远误判越多。
     *
     * hints 为空 = 不校验，直接放行（用户规则与普通内置词都走这条，
     * 只有倒计时数字那条规则带了 hints）。
     */
    private fun neighborHasHint(node: AccessibilityNodeInfo, hints: List<String>): Boolean {
        if (hints.isEmpty()) return true
        fun hit(t: String?): Boolean =
            t != null && hints.any { t.contains(it, ignoreCase = true) }

        var cur: AccessibilityNodeInfo = node
        var hops = 0
        while (hops < NEIGHBOR_HOPS) {
            val parent: AccessibilityNodeInfo = runCatching { cur.parent }.getOrNull() ?: return false
            if (hit(runCatching { factsOf(parent).label }.getOrNull())) return true
            // 0.18.8：兄弟节点列表同样复用 NodeFacts.children 缓存
            val kids = runCatching { factsOf(parent).children }.getOrNull().orEmpty()
            for (sib in kids) {
                if (sib == cur) continue
                if (hit(runCatching { factsOf(sib).label }.getOrNull())) return true
            }
            cur = parent
            hops++
        }
        return false
    }

    /**
     * 命中节点向上 [PARENT_HOPS] 层内的祖先类名，供 [SkipRule.parentNames] 校验。
     *
     * 只对声明了 parentNames 的规则调用（调用点已判空），普通规则零开销。
     * 每层都套 runCatching：节点在遍历中途失效会抛，读不到就当这一层没有，
     * 不要把一次扫描整段打断——最终由 NodeGates.ancestorAllowed 判「没证据就不点」。
     */
    private fun ancestorClassesOf(node: AccessibilityNodeInfo): List<String> {
        val out = ArrayList<String>(PARENT_HOPS)
        var cur = runCatching { node.parent }.getOrNull()
        var hops = 0
        while (cur != null && hops < PARENT_HOPS) {
            runCatching { cur?.className?.toString() }.getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?.let { out.add(it) }
            cur = runCatching { cur?.parent }.getOrNull()
            hops++
        }
        return out
    }

    private companion object {
        const val MAX_NODES = 800
        const val TRAVERSE_TIMEOUT_MS = 400L

        /**
         * parentNames 校验向上看几层。
         *
         * 开屏页「按钮 → 横栏 → 广告容器 → 根」一般 3~4 层，6 层足够；
         * 再往上就抓到 Activity 的 DecorView，那对区分 SDK 归属没有意义。
         */
        const val PARENT_HOPS = 6

        const val ANCESTOR_HOPS = 6

        /** 邻近文案校验向上看几层（见 neighborHasHint） */
        const val NEIGHBOR_HOPS = 2

        /**
         * 相对长度闸的余量。命中「跳过」时允许节点文字最多 10 字。
         *
         * 不是照搬参考实现的 6：按钮常见「跳过 5s」「跳过广告，进入APP」（9 字）
         * 这类带倒计时或引导语的写法，6 字会误杀；而 24（原绝对上限）对两字词又等于没闸。
         */
        const val TEXT_SLACK = 8

        /** 位置校验的容差（屏幕比例）：横向 8%、纵向 12% */
        const val ZONE_TOL_X = 0.08f
        const val ZONE_TOL_Y = 0.12f

        /** 命中节点与记录位置的最小相交比例（相对较小的一方） */
        const val ZONE_MIN_OVERLAP = 0.25f

        /**
         * 分隔符正则：空白、零宽字符、全角空格、中点、常见括号与竖线。
         * 按钮文字常写成「跳 过」「[跳过]」「跳·过」，原样 contains 匹配不到。
         */
        val SEPARATOR_RE =
            Regex("[\\s\\u200B-\\u200D\\uFEFF\\p{Z}·\\-_|/•\\[\\]()（）【】]+")
    }
}

/**
 * 负向关键词：出现即判定不是要点的按钮（宁可少点，不能误点引导页 / 登录浮层）。
 *
 * 0.18.38 从 NodeScanner 伴生对象挪到文件顶层并抽 [negativeHintHit]，为了能在 JVM 单测里
 * 钉死词表。新增的是登录/注册族：2026-12-24 迅雷实测，首页登录浮层 LoginContainerActivity
 * 的关闭按钮 contentDescription 叫「关闭登录」（144x144），被 `splash-close-text` 的前缀
 * 「关闭」命中并点掉，还被记了一次 verified。登录浮层不是广告，这类关闭钮一律不碰。
 */
internal val NEGATIVE_HINTS = listOf(
    "教程", "引导", "新手", "跳过此步", "跳过本",
    "tutorial", "guide", "walkthrough", "intro", "onboard",
    // 登录 / 注册族：关闭按钮的文案或 desc 常写「关闭登录」「关闭登录页」
    "登录", "登陆", "login", "sign in", "signin", "sign up", "signup", "注册", "register",
    // 0.18.59：系统提示弹窗族——58同城首页定位弹窗的关闭按钮 desc 是「关闭定位提示」（66x66），
    // 被 `splash-close-text` 的前缀「关闭」命中并点掉；定位/通知弹窗不是广告，一律不碰。
    // 注意不能拦「关闭提示按钮」——那是头条系开屏广告的关闭钮（NegativeHintTest 钉着）
    "定位",
)

/** 0.18.38：负向词命中判定（文本或 viewId 任一处出现即算）。空串不算。 */
internal fun negativeHintHit(text: String?): Boolean {
    if (text.isNullOrEmpty()) return false
    return NEGATIVE_HINTS.any { text.contains(it, ignoreCase = true) }
}

/**
 * 文本长度上限：命中短语 + 富余，且不超过规则的绝对上限。
 *
 * 抽成顶层函数只有一个目的——能脱离 Android 运行时做单测。这条闸决定「正文里提到
 * 关键字」会不会被点，改错一次就是一片误点；而它原来的位置被包在扫描器的私有方法里，
 * 只有一个 fake 不掉 AccessibilityNodeInfo 的测试框架能碰到。
 *
 * @param maxTextLength 规则的绝对上限（默认 24）
 * @param byText 是否是文本命中（正则/viewId 命中没有确定短语）
 * @param hitLen 命中短语长度，0 表示无短语
 * @param slack 允许的额外字数
 */
internal fun textLenLimit(maxTextLength: Int, byText: Boolean, hitLen: Int, slack: Int): Int {
    if (!byText || hitLen <= 0) return maxTextLength
    return minOf(maxTextLength, hitLen + slack)
}

/**
 * 首尾标点/符号裁剪，只给内置词的「关键字在首尾」判定用。
 * 不动中间内容，所以不会把「广告跳过项目」误裁成以「跳过」结尾。
 */
private val STRICT_EDGE_TRIM = Regex("^[\\p{P}\\p{S}\\s]+|[\\p{P}\\p{S}\\s]+\$")

/**
 * 前置倒计时：`5s ` / `3 秒 ` / `3秒后` / `5s之后，`。
 *
 * 数字只收 1~2 位（含全角），且后面只允许计时单位、后/之後 和一个分隔符——
 * 「3步」「2026」这类普通文本不会被当成倒计时前缀。
 */
private val COUNTDOWN_LEAD = Regex(
    "^\\s*[0-9０-９]{1,2}\\s*(?:s|S|秒)?\\s*(?:之?[后後])?\\s*[|｜/,，:：·\\-—]?\\s*"
)

/**
 * 内置通用词（strictText）的首尾判定（0.18.33 从 NodeScanner 抽出，纯函数可单测）。
 *
 * 关键字要落在文本首或尾（去掉首尾标点/符号后），否则「广告跳过项目」「怎么跳过这一步」
 * 这类正文会被当成按钮。额外放行「前置倒计时」写法：`5s 跳过广告`、`3秒后跳过广告`——
 * 剥掉倒计时前缀后关键字在开头；倒计时本身就是开屏语境，其余闸（长度/面积/位置/主界面）
 * 一个不少。
 *
 * 调用方约定：`text` 与 `kw` 都是小写（与 [NodeScanner] 的匹配口径一致）。
 */
internal fun strictKeywordHit(text: String, kw: String): Boolean {
    if (!text.contains(kw)) return false
    val t = text.replace(STRICT_EDGE_TRIM, "")
    if (t.startsWith(kw) || t.endsWith(kw)) return true
    val lead = COUNTDOWN_LEAD.find(t) ?: return false
    return t.substring(lead.range.last + 1).startsWith(kw)
}
