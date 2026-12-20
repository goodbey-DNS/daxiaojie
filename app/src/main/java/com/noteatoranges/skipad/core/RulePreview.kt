package com.noteatoranges.skipad.core

/**
 * 0.18.28：快照审查「规则 → 命中节点」预演（0.18.26 待办 P1）。
 *
 * 纯函数、JVM 可测。给一张快照的节点列表 + 一条用户规则的匹配条件，算出：
 * - 哪些节点能过全部闸（会点它）
 * - 哪些节点匹配上了但会被哪道闸拒（原因）
 * - 预计点击点（命中节点矩形中心）
 *
 * 闸门口径照抄线上（NodeScanner / NodeGates / textLenLimit）：文本长度闸、负向词、
 * 面积闸（用户规则 12% 屏）、位置闸（zone 容差 8%W/12%H、相交 ≥25%）、中央区闸。
 * **只做展示，不参与线上决策**；节点矩形用快照里该节点自己的框（快照没存祖先关系，
 * 线上找可点祖先那一步这里近似不了，预演只回答"这条规则在这一帧会点向哪个控件"）。
 */
object RulePreview {

    /** 预演用节点（由 SnapshotStore.Node 映射，不带 Android 类型） */
    data class Snap(
        val idx: Int,
        val cls: String,
        val text: String,
        val desc: String,
        val vid: String,
        val clickable: Boolean,
        val l: Int,
        val t: Int,
        val r: Int,
        val b: Int,
    ) {
        val w: Int get() = r - l
        val h: Int get() = b - t
    }

    /** 规则记的位置（四边比例 0..1），与 android.graphics.RectF 的 left/top/right/bottom 同义 */
    data class Zone(val left: Float, val top: Float, val right: Float, val bottom: Float)

    /** 一个匹配上的节点：ok=true 会点它；ok=false 时 reason 是拒绝原因（人话） */
    data class Verdict(val node: Snap, val ok: Boolean, val reason: String)

    data class Result(val verdicts: List<Verdict>) {
        val ok: List<Snap> get() = verdicts.filter { it.ok }.map { it.node }
        val hitCount: Int get() = ok.size
        /** 只有一个命中节点时给出预计点击点（中心），否则 null（不确定点哪个） */
        val targetCenter: Pair<Int, Int>?
            get() = ok.singleOrNull()?.let { (it.l + it.r) / 2 to (it.t + it.b) / 2 }
    }

    // —— 与线上一致的阈值（见 RuleStore.nodeRulesAsScannerRules / NodeScanner / NodeGates）——
    private const val MAX_AREA_RATIO = 0.12f
    private const val MAX_TEXT_LEN = 24
    private const val TEXT_SLACK = 8
    private const val ZONE_TOL_X = 0.08f
    private const val ZONE_TOL_Y = 0.12f
    private const val ZONE_MIN_OVERLAP = 0.25f

    /** NodeScanner 的负向词（教程 / 引导 / 新手 这类「跳过」不是广告按钮） */
    private val NEGATIVE_HINTS = listOf(
        "教程", "引导", "新手", "跳过此步", "跳过本",
        "tutorial", "guide", "walkthrough", "intro", "onboard",
    )

    /**
     * 预演。
     *
     * @param viewId       规则记的控件编号（包含匹配，忽略大小写；null/空表示不用这一条）
     * @param textContains 规则记的文字（text 或 desc 包含，忽略大小写；null/空表示不用这一条）
     * @param zone         规则记的位置；null = 没有位置约束
     */
    fun evaluate(
        nodes: List<Snap>,
        screenW: Int,
        screenH: Int,
        viewId: String? = null,
        textContains: String? = null,
        zone: Zone? = null,
    ): Result {
        val vid = viewId?.trim().orEmpty()
        val txt = textContains?.trim().orEmpty()
        if (vid.isEmpty() && txt.isEmpty()) return Result(emptyList())
        val out = ArrayList<Verdict>()
        for (n in nodes) {
            val byVid = vid.isNotEmpty() && n.vid.contains(vid, ignoreCase = true)
            val byText = txt.isNotEmpty() && (
                n.text.contains(txt, ignoreCase = true) || n.desc.contains(txt, ignoreCase = true)
                )
            if (!byVid && !byText) continue
            out.add(judge(n, byText, txt.length, screenW, screenH, zone, byVid))
        }
        return Result(out)
    }

    private fun judge(
        n: Snap,
        byText: Boolean,
        hitLen: Int,
        screenW: Int,
        screenH: Int,
        zone: Zone?,
        byVid: Boolean,
    ): Verdict {
        val label = n.text.ifEmpty { n.desc }
        val negative = listOf(label, n.vid).any { src ->
            NEGATIVE_HINTS.any { src.contains(it, ignoreCase = true) }
        }
        if (negative) return Verdict(n, false, "疑似教程/引导（线上会拒）")

        val limit = textLenLimit(MAX_TEXT_LEN, byText, hitLen, TEXT_SLACK)
        if (label.isNotEmpty() && !NodeGates.textLengthAllowed(label.length, limit)) {
            return Verdict(n, false, "文字超长（${label.length}>$limit，像正文）")
        }

        if (!NodeGates.areaAllowed(n.w, n.h, screenW, screenH, MAX_AREA_RATIO)) {
            return Verdict(n, false, "面积 ${n.w}×${n.h} 超出上限或无效")
        }

        if (zone != null) {
            if (!zoneHit(zone, n, screenW, screenH)) return Verdict(n, false, "不在记录的位置附近")
        } else if (!byVid) {
            val cx = (n.l + n.r) / 2f
            val cy = (n.t + n.b) / 2f
            if (NodeGates.inCenterRegion(cx, cy, screenW, screenH)) {
                return Verdict(n, false, "在屏幕中央，像正文不是按钮")
            }
        }
        return Verdict(n, true, "")
    }

    /**
     * 位置闸：与 NodeScanner.zoneHit 同参数（容差横 8%、纵 12%，相交 ≥ 较小者的 25%）。
     * 线上用可点祖先的矩形；预演只有节点自己的矩形，所以是近似，但口径一致。
     */
    private fun zoneHit(z: Zone, n: Snap, screenW: Int, screenH: Int): Boolean {
        val l = (z.left - ZONE_TOL_X) * screenW
        val t = (z.top - ZONE_TOL_Y) * screenH
        val r = (z.right + ZONE_TOL_X) * screenW
        val b = (z.bottom + ZONE_TOL_Y) * screenH
        val il = maxOf(l, n.l.toFloat())
        val it = maxOf(t, n.t.toFloat())
        val ir = minOf(r, n.r.toFloat())
        val ib = minOf(b, n.b.toFloat())
        if (ir <= il || ib <= it) return false
        val inter = (ir - il) * (ib - it)
        val hitArea = n.w.toFloat() * n.h
        val zoneArea = (r - l) * (b - t)
        val small = minOf(hitArea, zoneArea)
        return small <= 0f || inter >= small * ZONE_MIN_OVERLAP
    }

    /** 一行给界面用的摘要（中括号不转义；节点编号 + 通过/拒绝原因） */
    fun describe(n: Snap, ok: Boolean, reason: String): String {
        val word = n.text.ifEmpty { n.desc }.take(16)
        val cls = n.cls.substringAfterLast('.')
        return if (ok) {
            "#${n.idx} $cls「$word」 ✓ 会点它（预计点 (${(n.l + n.r) / 2}, ${(n.t + n.b) / 2})）"
        } else {
            "#${n.idx} $cls「$word」 ✗ $reason"
        }
    }
}
