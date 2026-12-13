package com.noteatoranges.skipad.core

/**
 * 页内广告弹窗识别：**没有文字、只有一个 X** 的那一类。
 *
 * 为什么单独一套判定，不并进 [NodeScanner]：
 * - NodeScanner 认的是「用户告诉过我们长什么样的控件」（文本 / viewId / 结构路径），
 *   页内那些纯图形 X 没有任何可复用的特征，只能靠几何 + 上下文推；
 * - 开屏窗口那套闸（位置 22%、面积 12%）是按开屏页布局调的，页内弹窗的 X 常贴在
 *   卡片角上、卡片可能只有屏幕 1/4 大，同一组阈值套上去会全漏。
 *
 * 判据顺序（全部满足才返回候选）：
 * 1. **容器够大**：存在面积 ≥ 22% 屏幕的容器（弹窗卡片或全屏遮罩）；小气泡不碰；
 * 2. **X 在容器角部**：尺寸落在 2.5%~16% 短边之间、可点、无文字或短关闭词，
 *    且落点位于容器上沿 30% 内的左/右两侧；
 * 3. **有广告迹象**：容器子树里出现广告词、SDK 前缀 viewId，或图片面积 ≥ 35% 容器；
 * 4. **没有危险词**：容器子树里出现权限/支付/实名/登录这类词就整体放弃——
 *    这类弹窗的 X 长得和广告一模一样，宁可漏关一个广告，也不能替用户点掉授权框。
 *
 * 纯函数、只吃快照（[Snap]），不碰 AccessibilityNodeInfo：这样能在 JVM 上直接跑单测，
 * 也能让服务层自己决定「哪些节点要喂进来」。
 */
object PageAdScanner {

    /** 容器最小面积占比：低于这个数的是小气泡 / 浮层提示，不是弹窗 */
    const val MIN_CONTAINER_AREA = 0.22f

    /**
     * 容器最大面积占比：超过这个数的是「整屏根节点」，不是弹窗卡片。
     *
     * 这条是拿真实截图换来的（淘宝 12.12 消费券弹窗，红卡片占屏一半左右，
     * 左下角一个圆圈白 X）。没有上限的话，页面根节点就是「容器」，底部导航栏
     * 那些无文字的小图标全落在角部，会一个个被判成关闭钮点掉。
     */
    const val MAX_CONTAINER_AREA = 0.88f

    /** 全屏容器（整屏一张图 / 极简遮罩）的门槛，只在没有卡片层时兜底用 */
    const val FULL_CONTAINER_AREA = 0.92f

    /** 候选 X 的边长范围（相对屏幕短边） */
    const val MIN_TARGET_SIDE = 0.025f
    const val MAX_TARGET_SIDE = 0.16f

    /** X 在容器内的「角部」范围：上沿/下沿 30%、左右各 30% */
    const val CORNER_TOP = 0.30f
    const val CORNER_BOTTOM = 0.25f
    const val CORNER_SIDE = 0.30f

    /** 图片占容器面积的比例，达到即视为「广告大图」 */
    const val IMAGE_AREA_RATIO = 0.35f

    /** 纯图弹窗：图像占容器比例（真实广告弹窗最常见的形态） */
    const val PURE_IMAGE_AREA_RATIO = 0.40f

    /** 纯图弹窗：容器子树里允许出现的可读文字总长度（超过说明是业务弹窗） */
    const val PURE_IMAGE_MAX_TEXT = 6

    /** 广告词：出现在容器里就算有广告迹象 */
    val AD_WORDS = listOf(
        "广告", "推广", "赞助",
        "下载", "立即下载", "立即安装", "安装",
        "查看详情", "了解更多", "点击查看", "立即查看",
        "打开", "领取", "试玩", "去逛逛",
        // 电商营销弹窗（淘宝消费券这类）：整张卡片没有「广告」二字，
        // 有的是券、红包、金额、去使用。缺了这组，真机上最常见的一类会判不出。
        "消费券", "优惠券", "红包", "领券", "去使用", "立即使用",
        "立即购买", "立即抢购", "抢购", "秒杀", "特惠", "折扣", "补贴", "满减",
    )

    /** 危险词：命中即放弃。权限 / 支付 / 账号类弹窗绝不能碰 */
    val DANGER_WORDS = listOf(
        "允许", "拒绝", "权限", "授权",
        "支付", "付款", "确认支付", "立即支付", "免密",
        "实名", "身份证", "登录", "注册", "密码", "验证码",
        "隐私", "用户协议", "服务协议", "位置信息", "通讯录",
        "相机", "麦克风", "相册", "通知权限",
    )

    /** 关闭类短词：X 自身带这些文字时不扣分 */
    val CLOSE_WORDS = listOf(
        "关闭", "关闭广告", "跳过", "跳过广告",
        // 圆圈里那个 X 在各种 App 里的实现：全角乘号、数学乘号、重影 X、粗体 X
        "×", "✕", "✖", "╳", "✗", "✘", "⨯",
        "X", "x", "close", "dismiss",
    )

    /** viewId 里出现这些片段就算「关闭钮语义」 */
    val CLOSE_ID_HINTS = listOf("close", "dismiss", "skip", "cancel", "cha_", "_cha", "del_btn")

    /** 一个节点的最小快照 */
    data class Snap(
        val index: Int,
        val parent: Int,          // -1 = 根
        val clickable: Boolean,
        val visible: Boolean,
        val text: String,
        val desc: String,
        val viewId: String,
        val cls: String,
        val l: Int,
        val t: Int,
        val r: Int,
        val b: Int,
    ) {
        val width: Int get() = (r - l).coerceAtLeast(0)
        val height: Int get() = (b - t).coerceAtLeast(0)
        val area: Long get() = width.toLong() * height.toLong()
    }

    /** 命中的结论：要点的节点 + 判定依据（写日志用） */
    data class Hit(
        val index: Int,
        val reason: String,
    )

    /**
     * 在快照里找一个「页内广告弹窗的关闭 X」。
     *
     * @param nodes 整棵树的快照（父节点必须排在子节点前面，服务层按先序遍历收集即可）
     * @return 命中的节点 index；没有可靠的候选就返回 null
     */
    fun findClose(
        nodes: List<Snap>,
        screenW: Int,
        screenH: Int,
        adPrefixes: List<String>,
    ): Hit? {
        if (nodes.isEmpty() || screenW <= 0 || screenH <= 0) return null
        val screenArea = screenW.toLong() * screenH.toLong()
        val shortSide = minOf(screenW, screenH).toFloat()
        if (screenArea <= 0L) return null

        val minContainer = (screenArea * MIN_CONTAINER_AREA).toLong()
        val maxContainer = (screenArea * MAX_CONTAINER_AREA).toLong()
        val fullContainer = (screenArea * FULL_CONTAINER_AREA).toLong()
        val minSide = (shortSide * MIN_TARGET_SIDE).toInt()
        val maxSide = (shortSide * MAX_TARGET_SIDE).toInt()

        // 先按 parent 建子树索引，后面判「容器里有没有广告词 / 危险词 / 大图」要用
        val children = HashMap<Int, MutableList<Snap>>()
        for (n in nodes) {
            if (n.parent >= 0) children.getOrPut(n.parent) { ArrayList() }.add(n)
        }

        // 先收集所有「形态合规 + 有广告证据 + 无危险词」的候选，再决定点哪个。
        //
        // 位置（角部）**不是硬条件**：弹窗可以出现在屏幕任意位置，X 相对弹窗的位置
        // 也不固定——角上、贴某一边、甚至压在中间都有。把位置当硬闸会整类漏掉。
        // 位置只在「同一个弹窗里有多个候选」时用来分辨谁是关闭钮。
        data class Cand(
            val index: Int,
            val area: Long,
            val containerIdx: Int,
            val evidence: String,
            val corner: Boolean,
            val closeSemantic: Boolean,
        )

        val cands = ArrayList<Cand>(8)
        for (n in nodes) {
            if (!n.visible || !n.clickable) continue
            if (n.width < minSide || n.height < minSide) continue
            if (n.width > maxSide || n.height > maxSide) continue
            // 自身文字：空、或者只是「关闭 / X」这类短词才算候选。
            // 「确定 / 取消 / 我知道了」这种是业务按钮，尺寸再小也不碰。
            val own = (n.text.ifBlank { n.desc }).trim()
            if (own.isNotEmpty() && CLOSE_WORDS.none { own.equals(it, ignoreCase = true) }) continue
            if (own.length > 4) continue

            // 容器候选（按可信度排序）：
            // 1) X 的祖先里 22%~88% 屏的卡片层（最常见：X 长在卡片里）；
            // 2) 与 X 几何上紧贴的同级卡片（淘宝消费券弹窗：整个 X 独立浮在卡片
            //    下沿外侧，和卡片是兄弟节点，靠 parent 链永远找不到容器）；
            // 3) 整屏媒体 / 极简遮罩兜底。
            var container: Snap? = null
            var evidence: String? = null
            for (c in containerCandidates(n, nodes, minContainer, maxContainer, fullContainer, children)) {
                if (hasDangerWord(c, children)) continue
                val ev = evidenceOf(c, children, adPrefixes, screenW, screenH) ?: continue
                container = c
                evidence = ev
                break
            }
            val box = container ?: continue
            val why = evidence ?: continue

            cands.add(
                Cand(
                    index = n.index,
                    area = n.area,
                    containerIdx = box.index,
                    evidence = why,
                    corner = inCorner(n, box),
                    closeSemantic = isCloseSemantic(n),
                )
            )
        }
        if (cands.isEmpty()) return null

        // 同一个弹窗里：只有一个候选就是它（CTA 有文字、早被上面的文字闸筛掉了）；
        // 有多个时，先看有没有 close 语义的 id/文字，再看是否贴角，都没有就不点。
        var best: Cand? = null
        for ((_, list) in cands.groupBy { it.containerIdx }) {
            val pick = when {
                list.size == 1 -> list[0]
                else -> list.firstOrNull { it.closeSemantic } ?: list.firstOrNull { it.corner }
            } ?: continue
            val cur = best
            if (cur == null || pick.area < cur.area) best = pick
        }
        return best?.let { Hit(it.index, it.evidence) }
    }

    /**
     * 给一个候选 X 排出可能的容器，按可信度从高到低。
     *
     * 三档的来源各不相同，都是真机/截图撞出来的：
     * 1. **祖先卡片**：X 长在弹窗里（绝大多数）；
     * 2. **紧贴的同级卡片**：淘宝那张消费券弹窗——红色卡片和灰圆 X 是兄弟节点，
     *    X 浮在卡片下沿外侧 20% 卡高的位置。靠 parent 链永远找不到卡片，
     *    只能按几何关系认；
     * 3. **整屏层**：整屏一张图 / 极简遮罩。
     */
    private fun containerCandidates(
        n: Snap,
        nodes: List<Snap>,
        minArea: Long,
        maxArea: Long,
        fullArea: Long,
        children: Map<Int, MutableList<Snap>>,
    ): List<Snap> {
        val out = ArrayList<Snap>(4)
        nearestContainer(n, nodes, minArea, maxArea)?.let { out.add(it) }
        if (out.isEmpty()) {
            // 同级紧贴：面积大的优先（一张卡片比一个角标更可能是弹窗本体）
            nodes.asSequence()
                .filter { it.index != n.index && it.visible && it.area in minArea..maxArea }
                .filter { isAdjacent(n, it) }
                .sortedByDescending { it.area }
                .take(2)
                .forEach { out.add(it) }
        }
        if (out.isEmpty()) fullScreenContainer(n, nodes, fullArea, children)?.let { out.add(it) }
        return out
    }

    /**
     * X 是否紧贴在卡片外侧。
     *
     * 判据：与卡片相交，或者「横向压在卡片宽度范围内、纵向间隙 ≤ 25% 卡高」，
     * 或者反过来。25% 是照截图量的——淘宝那个 X 中心离卡片下沿约 20% 卡高。
     */
    private fun isAdjacent(x: Snap, c: Snap): Boolean {
        val cw = c.width
        val ch = c.height
        if (cw <= 0 || ch <= 0) return false
        // 相交（浮在卡片边缘）
        val ix = minOf(x.r, c.r) - maxOf(x.l, c.l)
        val iy = minOf(x.b, c.b) - maxOf(x.t, c.t)
        if (ix > 0 && iy > 0) return true
        // 横向在卡片范围内（允许两侧各溢出 15% 卡宽）
        val hOverlap = x.l < c.r + cw * 0.15f && x.r > c.l - cw * 0.15f
        // 纵向在卡片范围内（允许上下各溢出 15% 卡高）
        val vOverlap = x.t < c.b + ch * 0.15f && x.b > c.t - ch * 0.15f
        val gapX = maxOf(0, maxOf(c.l - x.r, x.l - c.r))
        val gapY = maxOf(0, maxOf(c.t - x.b, x.t - c.b))
        return (hOverlap && gapY <= ch * 0.25f) || (vOverlap && gapX <= cw * 0.25f)
    }

    /** 有没有「这就是关闭钮」的语义：id 含 close/dismiss/skip/cancel，或自身写着 × / 关闭 */
    private fun isCloseSemantic(n: Snap): Boolean {
        val vid = n.viewId.lowercase()
        if (vid.isNotEmpty() && CLOSE_ID_HINTS.any { vid.contains(it) }) return true
        return (n.text.ifBlank { n.desc }).trim().isNotEmpty()
    }

    /** 沿 parent 链找第一个落在「卡片层」面积区间里的祖先（不含自身） */
    private fun nearestContainer(
        n: Snap,
        nodes: List<Snap>,
        minArea: Long,
        maxArea: Long,
    ): Snap? {
        var cur = n.parent
        var guard = 0
        while (cur >= 0 && guard < 24) {
            val p = nodes.getOrNull(cur) ?: return null
            if (p.visible && p.area in minArea..maxArea) return p
            // 已经比卡片层还大，再往上只有整屏根，直接放弃这条链
            if (p.area > maxArea) return null
            cur = p.parent
            guard++
        }
        return null
    }

    /**
     * 没有卡片层时的兜底：整屏一张图 / 极简遮罩。
     *
     * 只认「本身就是媒体节点」或「子树里有 ≥ 40% 面积的媒体节点」的全屏容器。
     * 普通页面根节点（FrameLayout + 几十个控件）不算——那是底部导航误点的来源；
     * 贴底的小气泡也不算，它子树里根本没有图片。
     */
    private fun fullScreenContainer(
        n: Snap,
        nodes: List<Snap>,
        fullArea: Long,
        children: Map<Int, MutableList<Snap>>,
    ): Snap? {
        var cur = n.parent
        var guard = 0
        while (cur >= 0 && guard < 24) {
            val p = nodes.getOrNull(cur) ?: return null
            if (p.visible && p.area >= fullArea) {
                if (isMediaClass(p.cls)) return p
                if (mediaAreaOf(p, children) >= (p.area * PURE_IMAGE_AREA_RATIO).toLong()) return p
                return null
            }
            cur = p.parent
            guard++
        }
        return null
    }

    /** 子树里媒体类节点的面积合计（同一张图可能被多层镜像，调用方按容器面积封顶使用） */
    private fun mediaAreaOf(root: Snap, children: Map<Int, MutableList<Snap>>): Long {
        var area = 0L
        forEachInSubtree(root, children) { s -> if (isMediaClass(s.cls)) area += s.area }
        return area
    }

    /**
     * X 是否靠近容器的某个角（只作**加分项**，不是硬闸）。
     *
     * 弹窗可能出现在屏幕任意位置，X 相对弹窗的位置同样不固定：角上、贴某一边、
     * 甚至压在中间都有。所以这里只回答「它像不像贴在角上」，用来在同一个弹窗
     * 有多个候选时分辨谁是关闭钮，不参与「能不能点」的判定。
     */
    private fun inCorner(n: Snap, container: Snap): Boolean {
        if (container.width <= 0 || container.height <= 0) return false
        val cx = (n.l + n.r) / 2f
        val cy = (n.t + n.b) / 2f
        val relY = (cy - container.t) / container.height.toFloat()
        val inTop = relY >= 0f && relY <= CORNER_TOP
        val inBottom = relY >= 1f - CORNER_BOTTOM && relY <= 1f
        if (!inTop && !inBottom) return false
        val relX = (cx - container.l) / container.width.toFloat()
        return relX <= CORNER_SIDE || relX >= 1f - CORNER_SIDE
    }

    /** 容器子树里的广告迹象；返回一句人能看懂的依据，没有就 null */
    private fun evidenceOf(
        container: Snap,
        children: Map<Int, MutableList<Snap>>,
        adPrefixes: List<String>,
        screenW: Int,
        screenH: Int,
    ): String? {
        var imageArea = 0L
        var textLen = 0
        var word: String? = null
        var vid: String? = null
        forEachInSubtree(container, children) { s ->
            val t = s.text.ifBlank { s.desc }.trim()
            if (t.isNotEmpty()) {
                textLen += t.length
                if (word == null && t.length <= 12) {
                    val w = AD_WORDS.firstOrNull { t.contains(it, ignoreCase = true) }
                    if (w != null) word = t
                }
            }
            if (vid == null && s.viewId.isNotEmpty()) {
                val lower = s.viewId.lowercase()
                adPrefixes.firstOrNull { lower.contains(it) }?.let { vid = s.viewId }
            }
            if (isMediaClass(s.cls)) imageArea += s.area
        }
        if (word != null) return "容器含广告词「${word.take(10)}」"
        if (vid != null) return "容器内 SDK 控件「${vid.take(40)}」"
        val containerArea = container.area.coerceAtLeast(1L)
        // 纯图弹窗（真实广告最常见的那一类）：一整块图 + 一个 X，一个字都没有。
        // 0.17.89 第一版只认「图片占 35% 容器」且还要先有文字证据才走到这里，
        // 真机 P1/P2 打出来的全是「容器含广告词」，等于纯图路径从没被验证过。
        // 这里把「几乎无文字 + 大块图像」接成一条独立通道。
        val imagePct = imageArea * 100 / containerArea
        if (imageArea >= (containerArea * PURE_IMAGE_AREA_RATIO).toLong() &&
            textLen <= PURE_IMAGE_MAX_TEXT
        ) {
            return "纯图弹窗(图占 $imagePct%，文字 $textLen 字)"
        }
        // 有文字但图文混排的广告卡片（「立即下载」这类 CTA 常在图片下方）
        if (imageArea >= (containerArea * IMAGE_AREA_RATIO).toLong()) {
            return "容器内图片占 $imagePct%"
        }
        // 最后一条：容器几乎铺满屏幕、且结构极简（≤ 6 个节点），通常是全屏广告遮罩
        val count = countInSubtree(container, children)
        if (container.area >= screenW.toLong() * screenH.toLong() * 0.92 && count <= 6) {
            return "全屏遮罩($count 个节点)"
        }
        return null
    }

    /**
     * 是不是「像素内容」类节点。
     *
     * WebView 必须算进来：穿山甲 / 优量汇的插屏大量用 WebView 渲染，无障碍树里
     * 只有它一个节点，没有子节点、没有文字——不算它就等于这类广告永远认不出。
     * 反过来，WebView 里的 X 也读不到（网页内容对无障碍不透明），所以这类只能
     * 处理「原生 View 画的广告」，WebView 里点不了，见 CHANGELOG 的局限。
     */
    private fun isMediaClass(cls: String): Boolean {
        if (cls.isEmpty()) return false
        return cls.contains("Image", ignoreCase = true) ||
            cls.contains("Video", ignoreCase = true) ||
            cls.contains("WebView", ignoreCase = true) ||
            cls.contains("SurfaceView", ignoreCase = true) ||
            cls.contains("TextureView", ignoreCase = true) ||
            cls.contains("Canvas", ignoreCase = true)
    }

    private fun hasDangerWord(container: Snap, children: Map<Int, MutableList<Snap>>): Boolean {
        var hit = false
        forEachInSubtree(container, children) { s ->
            if (!hit) {
                val t = s.text.ifBlank { s.desc }
                if (t.isNotEmpty() && DANGER_WORDS.any { t.contains(it, ignoreCase = true) }) hit = true
            }
        }
        return hit
    }

    private fun forEachInSubtree(
        root: Snap,
        children: Map<Int, MutableList<Snap>>,
        visit: (Snap) -> Unit,
    ) {
        val stack = ArrayDeque<Snap>()
        stack.add(root)
        var guard = 0
        while (stack.isNotEmpty() && guard < 400) {
            val cur = stack.removeLast()
            guard++
            visit(cur)
            children[cur.index]?.let { for (c in it) stack.add(c) }
        }
    }

    private fun countInSubtree(root: Snap, children: Map<Int, MutableList<Snap>>): Int {
        var n = 0
        forEachInSubtree(root, children) { n++ }
        return n
    }
}
