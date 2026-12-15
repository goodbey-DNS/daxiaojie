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

    /**
     * 带 close 语义 viewId 的横幅关闭钮，宽高比上限放宽到 1.60（0.18.4）。
     *
     * 小米应用商店「种果树，领水果」横幅 ✕（`orchard_banner_close`）是 96×66、宽高比 1.455，
     * 比圆圈 ✕ 更扁，按通用 1.43 上限会卡掉。只对「viewId 含 close 语义」的候选放宽，
     * 其余候选仍按 [MIN_ASPECT]..[MAX_ASPECT]。
     */
    const val BANNER_CLOSE_MAX_ASPECT = 1.60f

    /**
     * 宽高比区间：**圆圈 ✕ 的核心特征**。
     *
     * 0.17.94 之前只限「宽、高各自 ≤ 16% 短边」，等于把「150×50 的关闭长条按钮」
     * 「30×100 的竖排图标」也算成 X——它们和圆圈 ✕ 在尺寸上完全一样合规。
     * 真实圆圈 ✕ 是无障碍树里唯一能测的形状特征：包围盒近似正方形。
     * 0.70~1.43 容纳内切圆、圆角方形与轻微像素误差；明显长条的排除。
     */
    const val MIN_ASPECT = 0.70f
    const val MAX_ASPECT = 1.43f

    /** X 在容器内的「角部」范围：上沿/下沿 30%、左右各 30% */
    const val CORNER_TOP = 0.30f
    const val CORNER_BOTTOM = 0.25f
    const val CORNER_SIDE = 0.30f

    /** 图片占容器面积的比例，达到即视为「广告大图」 */
    const val IMAGE_AREA_RATIO = 0.35f

    /** 纯图弹窗：图像占容器比例（真实广告弹窗最常见的形态） */
    const val PURE_IMAGE_AREA_RATIO = 0.40f

    /**
     * 纯图弹窗：容器内**除候选 X 自身外**允许出现的可读文字长度。
     *
     * 0 表示严格「一个字都没有」。0.17.93 从 6 收紧到 0 并排除 X 自身：
     * 活动页 banner 是「大图 + 4 个字跨店满减」，按 6 个字算就成了纯图广告。
     * 真实纯图广告弹窗里，X 之外确实没有可读文字。
     */
    const val PURE_IMAGE_MAX_TEXT = 0

    /**
     * 广告词：出现在容器里才算有广告迹象（0.17.93 精简）。
     *
     * 删掉的全是「正常页面到处都是」的词：查看详情 / 点击查看 / 打开 / 安装 /
     * 满减 / 折扣 / 补贴 / 抢购 / 秒杀 / 特惠 / 领券。结构级误杀模拟（12 个正常
     * 页面）里，订单页、搜索列表页、活动页正是被这几个词判成广告的。
     * 留下的都是「正常页面不会整块出现」的强营销词。
     */
    val AD_WORDS = listOf(
        "广告", "推广", "赞助",
        "下载", "立即下载", "立即安装",
        "立即购买", "立即领取", "立即使用", "点击领取", "领取",
        "消费券", "优惠券", "红包", "去使用",
        "了解更多", "试玩", "去逛逛",
    )

    /**
     * 这些语义的小图标不是关闭钮：分享、收藏、更多、评论、点赞、购物车、菜单、设置。
     *
     * 它们与广告的 X 在结构上无法区分（都小、都可点、常常没有文字），只能靠
     * text/desc/viewId 里的语义排除；命中的直接跳过，宁可漏一个真 X。
     */
    val NOT_CLOSE_HINTS = listOf(
        "share", "favorite", "collect", "more", "menu", "comment",
        "like", "cart", "setting", "search", "back", "forward", "refresh",
        "分享", "收藏", "更多", "评论", "点赞", "购物车", "菜单", "设置", "搜索",
    )

    /** 危险词：命中即放弃。权限 / 支付 / 账号 / 删数据类弹窗绝不能碰 */
    val DANGER_WORDS = listOf(
        "允许", "拒绝", "权限", "授权",
        "支付", "付款", "确认支付", "立即支付", "免密",
        "实名", "身份证", "登录", "注册", "密码", "验证码",
        "隐私", "用户协议", "服务协议", "位置信息", "通讯录",
        "相机", "麦克风", "相册", "通知权限",
        // 0.18.7（codex 审查 P2-14）：注释一直说危险词含删除/卸载，实际表里没有；
        // 卸载确认、删除数据、恢复出厂这类弹窗的「确认/取消」绝不能被当成广告 ✕。
        "删除", "卸载", "移除", "清空", "格式化", "恢复出厂", "重置",
        // 业务页面特征（0.17.96，真机实测换来的）：淘宝首页顶部区域含「红包签到」
        // （AD_WORDS 的「红包」命中），把整个首页顶部判成广告容器，点出了商品浮层。
        // 这些词只出现在「页面」，不会出现在广告弹窗里。
        "搜索", "购物车", "我的淘宝", "签到", "拍立淘", "领淘券",
        "淘宝秒杀", "淘宝闪购", "直播",
    )

    /** 关闭类短词：X 自身带这些文字时不扣分 */
    val CLOSE_WORDS = listOf(
        "关闭", "关闭广告", "跳过", "跳过广告",
        // 圆圈里那个 X 在各种 App 里的实现：全角乘号、数学乘号、重影 X、粗体 X、
        // emoji ✖️ / ❌、CJK 表意字 㐅、N 元乘号 ⨉、全角 Ｘ
        "×", "✕", "✖", "╳", "✗", "✘", "⨯", "⨉", "㐅", "Ｘ",
        "✖️", "❌", "❎",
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

        // 开屏广告和页内弹窗是两种东西，必须分开：
        // - 开屏的跳过按钮**带文字**（跳过 / 跳过 3 / 跳过广告），由内置词表那条通道处理，
        //   它有独立的窗口判定、4 秒热窗口、点击后收手逻辑；
        // - 程序内的圆圈 ✕ **没有文字**，才归这条几何通道。
        // 「跳过」也在 CLOSE_WORDS 里（有些 App 的 ✕ 就写着跳过），所以开屏页一旦
        // 漏判成页内，整屏大图 + 跳过按钮会同时满足「容器 + 大图 + 小按钮」三样，
        // 被这条通道点掉——结果虽也是关掉，但记错通道、绕开热窗口预算，
        // 还可能和开屏通道抢同一个按钮点两次。看到跳过语义就整页放弃。
        if (looksLikeSplashSkip(nodes)) return null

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
            val aspect: Float,
        )

        val cands = ArrayList<Cand>(8)
        // 第一遍只挑「形态上像 X」的节点：可点、尺寸合规、自身无文字或只有关闭词。
        // 这批节点的文字**不算页面内容**——「×」这种符号出现在容器里，不该把
        // 「纯图弹窗」判成「有文字的页面」。所以后面算证据时整批排除。
        val shapeOk = shapeOkOf(nodes, minSide, maxSide)
        val shapeSet = shapeOk.mapTo(HashSet()) { it.index }
        for (n in shapeOk) {
            // 分享 / 收藏 / 更多 / 菜单这类业务图标：结构上和 X 完全同形，只能按语义排
            if (isNotCloseTarget(n)) continue

            // 容器候选（按可信度排序）：
            // 1) X 的祖先里 22%~88% 屏的卡片层（最常见：X 长在卡片里）；
            // 2) 与 X 几何上紧贴的同级卡片（淘宝消费券弹窗：整个 X 独立浮在卡片
            //    下沿外侧，和卡片是兄弟节点，靠 parent 链永远找不到容器）；
            // 3) 整屏媒体 / 极简遮罩兜底。
            var container: Snap? = null
            var evidence: String? = null
            for (c in containerCandidates(n, nodes, minContainer, maxContainer, fullContainer, children)) {
                if (hasDangerWord(c, children)) continue
                if (hasPageControl(c, children)) continue
                // 列表类容器直接放弃（0.17.95，真机实测换来的）：
                // 小米商店首页「红果免费短剧」卡片文案里有「免费无广告看热门短剧」，
                // 「广告」二字让整个列表区域成了「广告容器」，点开的是它的落地页
                // （FloatWebActivity）。卡片列表不是弹窗，这一条挡的就是它。
                if (isListLike(c, children)) continue
                val ev = evidenceOf(c, children, adPrefixes, screenW, screenH, shapeSet) ?: continue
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
                    aspect = n.width.toFloat() / n.height,
                )
            )
        }
        if (cands.isEmpty()) return null

        // 同一个弹窗里有多个候选时，按可信度挑：
        // 1. close 语义（id 含 close/dismiss/skip，或自身写着 ×/关闭）——最强；
        // 2. 包围盒最接近 1:1——圆圈 ✕ 的形状特征，比位置更可靠（位置不固定）；
        // 3. 贴角——最后的参考。
        //
        // 0.18.6（codex 审查 P0-2）：**单候选也必须带关闭语义**。以前单候选直接认，
        // 一个既无文字、无 desc、也无 close 类 id 的未知方形图标，只要所在容器有
        // 广告词就会被当成 ✕ 点掉——商品详情「立即购买」、首页卡片「立即领取」里
        // 的分享/收藏小图标和广告 ✕ 结构完全相同，是实打实的误点面（旧测试还写了
        // 两条「已知误杀」当预期）。现在没有语义的候选一律不认，宁可漏跳。
        var best: Cand? = null
        for ((_, list) in cands.groupBy { it.containerIdx }) {
            val semantic = list.filter { it.closeSemantic }
            if (semantic.isEmpty()) continue
            val pick = when {
                semantic.size == 1 -> semantic[0]
                else -> {
                    // 先按「离 1:1 多远」排序，形状接近的算一组（0.05 容差），
                    // 组内再按贴角挑——形状是硬特征，位置只是同形状时的小参考。
                    val sorted = semantic.sortedBy { kotlin.math.abs(1f - it.aspect) }
                    val bestDev = kotlin.math.abs(1f - sorted.first().aspect)
                    val tie = sorted.filter { kotlin.math.abs(kotlin.math.abs(1f - it.aspect) - bestDev) < 0.05f }
                    tie.firstOrNull { it.corner } ?: sorted.first()
                }
            }
            val cur = best
            if (cur == null || pick.area < cur.area) best = pick
        }
        return best?.let { Hit(it.index, it.evidence) }
    }

    /**
     * 「形态像 X 的节点」过滤（findClose 与 findCloseProbe 共用，0.18.2 抽出）。
     *
     * 可点、可见、短边 2.5%~16%、宽高比 0.70~1.43（近似方形）、
     * 自身文字 ≤4 字且为空或属于 CLOSE_WORDS。
     */
    private fun shapeOkOf(nodes: List<Snap>, minSide: Int, maxSide: Int): List<Snap> =
        nodes.filter { n ->
            n.visible && n.clickable &&
                n.width >= minSide && n.height >= minSide &&
                n.width <= maxSide && n.height <= maxSide &&
                run {
                    // 圆圈 ✕ 的包围盒近似正方形；长条按钮、竖排图标在这里被排除
                    val aspect = n.width.toFloat() / n.height
                    aspect in MIN_ASPECT..MAX_ASPECT
                } &&
                run {
                    val own = (n.text.ifBlank { n.desc }).trim()
                    own.length <= 4 && (own.isEmpty() || CLOSE_WORDS.any { own.equals(it, ignoreCase = true) })
                }
        }

    /**
     * 诊断用：页内弹窗通道没命中时，给出一行现场（0.18.2）。
     *
     * 起因：从 0.17.89 到 0.18.1，这条通道在**真实 App 上一次都没有命中过**
     * （成功案例全是合成探针 P1/P3），而 `findClose` 没命中时不打任何日志——
     * 「是页面上没有方形小控件」还是「有候选、被哪道闸拦了」只能重新抓快照反推。
     *
     * 输出字段：
     * - `shapes`：几何像 X 的节点数（含被语义闸驳回的）；0 = 页面没有可点小方块
     *   （多半是图片/自绘，如京东券卡）；
     * - `words`：页面上命中的第一个广告词（只在 shapes=0 时找，用来决定要不要落这行；
     *   shapes=0 且没广告词 → 普通页面，返回 null 不落日志）；
     * - `pick`：通过全部闸的候选数（>0 说明 findClose 本该命中而没命中 → 选优阶段的 bug）；
     * - `rej`：shapes 各被哪道闸拦下——notClose 语义（分享/收藏图标）/ noSem 无关闭语义
     *   （0.18.6 起单候选也要求 close 类 id 或关闭字样）/ noBox 找不到容器 /
     *   danger 危险词 / pageCtl 页面控件（输入框、列表）/ list 列表卡片 / noEv 无广告证据。
     */
    fun findCloseProbe(
        nodes: List<Snap>,
        screenW: Int,
        screenH: Int,
        adPrefixes: List<String>,
    ): String? {
        if (nodes.isEmpty() || screenW <= 0 || screenH <= 0) return null
        if (looksLikeSplashSkip(nodes)) return "splash-skip"
        val screenArea = screenW.toLong() * screenH.toLong()
        if (screenArea <= 0L) return null
        val shortSide = minOf(screenW, screenH).toFloat()
        val minContainer = (screenArea * MIN_CONTAINER_AREA).toLong()
        val maxContainer = (screenArea * MAX_CONTAINER_AREA).toLong()
        val fullContainer = (screenArea * FULL_CONTAINER_AREA).toLong()
        val minSide = (shortSide * MIN_TARGET_SIDE).toInt()
        val maxSide = (shortSide * MAX_TARGET_SIDE).toInt()
        val children = HashMap<Int, MutableList<Snap>>()
        for (n in nodes) if (n.parent >= 0) children.getOrPut(n.parent) { ArrayList() }.add(n)
        val shapes = shapeOkOf(nodes, minSide, maxSide)
        var word = ""
        if (shapes.isEmpty()) {
            for (n in nodes) {
                if (!n.visible || n.text.isBlank()) continue
                val w = AD_WORDS.firstOrNull { n.text.contains(it, ignoreCase = true) } ?: continue
                word = w
                break
            }
            // 没有候选也没有广告词：普通页面，不值得占一行日志
            if (word.isEmpty()) return null
        }
        val shapeSet = shapes.mapTo(HashSet()) { it.index }
        var notClose = 0; var noSem = 0; var noBox = 0; var danger = 0; var pageCtl = 0
        var list = 0; var noEv = 0; var pick = 0
        for (n in shapes) {
            if (isNotCloseTarget(n)) { notClose++; continue }
            // 0.18.6：无关闭语义的候选（无 close 类 id、自身也无关闭字样）不再会被 findClose 认
            if (!isCloseSemantic(n)) { noSem++; continue }
            val cands = containerCandidates(n, nodes, minContainer, maxContainer, fullContainer, children)
            if (cands.isEmpty()) { noBox++; continue }
            var stage = "noEv"
            for (c in cands) {
                if (hasDangerWord(c, children)) { stage = "danger"; continue }
                if (hasPageControl(c, children)) { stage = "pageCtl"; continue }
                if (isListLike(c, children)) { stage = "list"; continue }
                if (evidenceOf(c, children, adPrefixes, screenW, screenH, shapeSet) == null) { stage = "noEv"; continue }
                stage = "ok"
                break
            }
            when (stage) {
                "danger" -> danger++
                "pageCtl" -> pageCtl++
                "list" -> list++
                "ok" -> pick++
                else -> noEv++
            }
        }
        return "shapes=${shapes.size} words=$word pick=$pick rej(notClose=$notClose noSem=$noSem noBox=$noBox " +
            "danger=$danger pageCtl=$pageCtl list=$list noEv=$noEv)"
    }

    /**
     * 自绘整图弹窗：容器 desc 含「弹窗」且面积 ≥ 该比例屏（0.18.3，抖音商城「狂欢季消费券」实测）。
     */
    const val SELF_DRAWN_MIN_AREA = 0.20f

    /**
     * 「自绘整图弹窗」的关闭钮（0.18.3）——独立于 [findClose] 的一条窄通道。
     *
     * 实测对象（抖音 → 商城 → 年终狂欢季消费券弹窗）：整个弹窗是 ViewGroup desc="弹窗"
     * [0,0][1220,2423]（≈89.3% 屏），子树 12 个节点**全部 clickable=false**：
     * ✕ 是 ImageView [1064,1195][1168,1274]（104×79，无文字/无 desc），
     * 「领取并使用」是 ViewGroup，文字全是图/自绘，树里读不到任何广告词。
     * findClose 的入口 `shapeOk` 要求可点 → 0 候选，永远关不了这类弹窗。
     *
     * 判据（全部满足；任何一条不满足就退出，交给别的通道或漏掉）：
     * 1. 有 visible 节点，text/desc 含「弹窗」，面积 ≥ [SELF_DRAWN_MIN_AREA]（20% 屏）；
     * 2. 该容器子树**没有任何可点节点**（有的话说明是普通弹窗，走 findClose）；
     * 3. 容器无危险词（权限/支付/登录/隐私…读得到的部分）；
     * 3.5 **有广告证据（0.18.6，codex 审查 P1-11）**：容器子树内出现广告词
     *    （抖音原弹窗唯一文字「收下后将放入『券红包』中」含「红包」）或广告 SDK 资源名前缀。
     *    光凭「弹窗」描述 + 面积 + 无字小图不够——隐私/青少年/支付弹窗若文字读不到，
     *    危险词闸拦不住，所以无证据一律不点（宁可漏跳）；
     * 4. 容器内找到无文字/无 desc 的 ImageView，尺寸 2.5%–16% 短边、宽高比 0.70–1.43，
     *    且落在它某个 22–88% 祖先容器的角部（`inCorner`）；
     * 5. 候选去重后非空，取最接近 1:1 的那个。
     *
     * 动作：调用方用 ClickPerformer.click(node) —— 不可点节点直接落到 `dispatchGesture`
     * 点节点中心（0.18.6 起不再向祖先冒泡 ACTION_CLICK，实测 input tap 1116 1234 能关掉它）。
     *
     * 残余风险（已知、接受）：desc="弹窗" 的其它弹窗（隐私协议/青少年/支付类）若文字也读不到，
     * 危险词闸拦不住，只能靠「弹窗 + 面积 + 无字小图 + 角部 + 有广告词/前缀」这一组条件。
     */
    fun findSelfDrawnClose(
        nodes: List<Snap>,
        screenW: Int,
        screenH: Int,
        adPrefixes: List<String>,
    ): Hit? {
        if (nodes.isEmpty() || screenW <= 0 || screenH <= 0) return null
        val screenArea = screenW.toLong() * screenH.toLong()
        if (screenArea <= 0L) return null
        val shortSide = minOf(screenW, screenH).toFloat()
        val minContainer = (screenArea * MIN_CONTAINER_AREA).toLong()
        val maxContainer = (screenArea * MAX_CONTAINER_AREA).toLong()
        val minSide = (shortSide * MIN_TARGET_SIDE).toInt()
        val maxSide = (shortSide * MAX_TARGET_SIDE).toInt()
        val children = HashMap<Int, MutableList<Snap>>()
        for (n in nodes) if (n.parent >= 0) children.getOrPut(n.parent) { ArrayList() }.add(n)
        val minBoxArea = (screenArea * SELF_DRAWN_MIN_AREA).toLong()
        for (box in nodes) {
            if (!box.visible) continue
            if (!(box.text + " " + box.desc).contains("弹窗")) continue
            if (box.area < minBoxArea) continue
            if (hasDangerWord(box, children)) continue
            // 0.18.6（P1-11）：无广告词、无 SDK 资源名前缀就放弃——纯几何 + 「弹窗」描述太弱
            if (adWordIn(box, children) == null && adPrefixIdIn(box, children, adPrefixes) == null) continue
            var clickableInside = 0
            forEachInSubtree(box, children) { s -> if (s.clickable) clickableInside++ }
            if (clickableInside > 0) continue
            val cands = ArrayList<Snap>(4)
            forEachInSubtree(box, children) { s ->
                if (s.index == box.index) return@forEachInSubtree
                if (!s.visible) return@forEachInSubtree
                if (s.text.isNotBlank() || s.desc.isNotBlank()) return@forEachInSubtree
                if (!isImageClass(s.cls)) return@forEachInSubtree
                if (s.width < minSide || s.height < minSide) return@forEachInSubtree
                if (s.width > maxSide || s.height > maxSide) return@forEachInSubtree
                val aspect = s.width.toFloat() / s.height
                if (aspect !in MIN_ASPECT..MAX_ASPECT) return@forEachInSubtree
                val anc = nearestContainer(s, nodes, minContainer, maxContainer) ?: return@forEachInSubtree
                if (!inCorner(s, anc)) return@forEachInSubtree
                // 同一 bounds 的重复节点只算一个
                if (cands.any { it.l == s.l && it.t == s.t && it.r == s.r && it.b == s.b }) {
                    return@forEachInSubtree
                }
                cands.add(s)
            }
            if (cands.isEmpty()) continue
            val best = cands.minByOrNull { kotlin.math.abs(1f - it.width.toFloat() / it.height) } ?: continue
            return Hit(best.index, "自绘弹窗(「弹窗」容器内无文字方形小图)")
        }
        return null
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

    /**
     * 页面上有没有「开屏跳过」语义：跳过 / 跳过 3 / 跳过广告 / 5s 跳过 / skip。
     *
     * 只认**整串就是跳过**的节点，不认含「跳过」的长文案（「跳过此步骤」这种
     * 向导页文案不该把整页让出去，那种页面的 X 仍归页内通道）。
     */
    private val SPLASH_SKIP_TEXT = Regex(
        "^(跳过|跳过广告|skip)(\\s*\\d+\\s*[sS]?)?$|^\\d+\\s*[sS]?\\s*(跳过|skip)$",
        RegexOption.IGNORE_CASE,
    )

    private fun looksLikeSplashSkip(nodes: List<Snap>): Boolean = nodes.any {
        it.visible && SPLASH_SKIP_TEXT.matches((it.text.ifBlank { it.desc }).trim())
    }

    /** 有没有「这就是关闭钮」的语义：id 含 close/dismiss/skip/cancel，或自身写着 × / 关闭 */
    private fun isCloseSemantic(n: Snap): Boolean {
        val vid = n.viewId.lowercase()
        if (vid.isNotEmpty() && CLOSE_ID_HINTS.any { vid.contains(it) }) return true
        return (n.text.ifBlank { n.desc }).trim().isNotEmpty()
    }

    /**
     * 横幅广告的关闭钮（0.17.97）。
     *
     * 与弹窗通道分开的原因：横幅是「满宽 + 矮条」，面积只有屏幕 3%~8%，
     * 永远进不了弹窗的 22% 容器门槛。真机实测（淘宝首页「3张共186元消费券待使用」
     * 横幅，1220x117 = 4.3% 屏）里，它的 ✕ 是一个 91x91、可点、宽高比 1.0 的
     * FrameLayout，**节点完全可读**，只是被容器门槛挡住。
     *
     * 判据（全部满足）：
     * 1. 容器宽 ≥ 85% 屏、高 2.2%~12% 屏，且贴屏幕底/顶 20%；
     * 2. 容器内有营销词（消费券 / 红包 / 去使用 …），**或**容器子树里有 viewId 含 `banner`
     *    的节点（0.18.4，App 自营运营横幅如小米商店果园卡片没有广告词，只有 `orchard_banner_close`）；
     * 3. 没有危险词（登录/权限/支付…）；
     * 4. 容器内「近似方形、可点、3%~10% 短边、无文字或关闭词」的候选只有一个。
     *    多个时必须有 close 语义，否则不动——横幅里常同时有 CTA 和 ✕。
     *    无广告词（靠 banner 语义）时，候选必须带 close 语义 viewId（`close` 前缀词），
     *    且宽高比放宽到 [BANNER_CLOSE_MAX_ASPECT]。
     */
    fun findBannerClose(
        nodes: List<Snap>,
        screenW: Int,
        screenH: Int,
        adPrefixes: List<String>,
    ): Hit? {
        if (nodes.isEmpty() || screenW <= 0 || screenH <= 0) return null
        val children = HashMap<Int, MutableList<Snap>>()
        for (n in nodes) {
            if (n.parent >= 0) children.getOrPut(n.parent) { ArrayList() }.add(n)
        }
        val minW = screenW * 0.85f
        val minH = screenH * 0.022f
        val maxH = screenH * 0.12f
        val shortSide = minOf(screenW, screenH).toFloat()
        val minSide = (shortSide * 0.03f).toInt()
        val maxSide = (shortSide * 0.10f).toInt()

        for (c in nodes) {
            if (!c.visible) continue
            if (c.width < minW) continue
            if (c.height < minH || c.height > maxH) continue
            val cy = (c.t + c.b) / 2f
            val atEdge = cy >= screenH * 0.80f || cy <= screenH * 0.20f
            if (!atEdge) continue
            if (hasDangerWord(c, children)) continue
            if (hasPageControl(c, children)) continue
            val word = adWordIn(c, children)
            val bannerId = if (word == null) bannerIdIn(c, children) else null
            if (word == null && bannerId == null) continue

            // 候选：近似方形的小可点节点（CTA 是长条，形状上过不来）
            val cands = ArrayList<Snap>(4)
            forEachInSubtree(c, children) { s ->
                if (!s.clickable || !s.visible) return@forEachInSubtree
                if (s.width < minSide || s.height < minSide) return@forEachInSubtree
                if (s.width > maxSide || s.height > maxSide) return@forEachInSubtree
                val aspect = s.width.toFloat() / s.height
                val closeId = s.viewId.isNotEmpty() &&
                    CLOSE_ID_HINTS.any { s.viewId.lowercase().contains(it) }
                val aspectOk = aspect in MIN_ASPECT..MAX_ASPECT ||
                    (closeId && aspect in MIN_ASPECT..BANNER_CLOSE_MAX_ASPECT)
                if (!aspectOk) return@forEachInSubtree
                if (isNotCloseTarget(s)) return@forEachInSubtree
                val own = (s.text.ifBlank { s.desc }).trim()
                val okOwn = own.length <= 4 &&
                    (own.isEmpty() || CLOSE_WORDS.any { own.equals(it, ignoreCase = true) })
                // 图标字体的「✕」在无障碍里常是私用区乱码（实测淘宝是「뉜」）：
                // 无 id、无 desc 时也允许，前提是同屏只有一个这种方形小按钮。
                if (!okOwn && s.viewId.isEmpty() && s.desc.isEmpty()) {
                    cands.add(s)
                    return@forEachInSubtree
                }
                if (okOwn) cands.add(s)
            }
            val semantic = cands.filter { isCloseSemantic(it) }
            val pick = if (word == null) {
                // 没有广告词时只认 close 语义 viewId，且必须唯一——宁可漏跳不可误点
                cands.filter { s ->
                    s.viewId.isNotEmpty() && CLOSE_ID_HINTS.any { s.viewId.lowercase().contains(it) }
                }.singleOrNull()
            } else {
                // 0.18.6（codex 审查 P0-2）：有广告词时单候选也必须有 close 语义（id/文字），
                // 无语义的未知方形图标不再认；多个语义候选时只认 id 明确的唯一那个
                when {
                    semantic.isEmpty() -> null
                    semantic.size == 1 -> semantic[0]
                    else -> semantic.filter { s ->
                        s.viewId.isNotEmpty() && CLOSE_ID_HINTS.any { s.viewId.lowercase().contains(it) }
                    }.singleOrNull()
                }
            } ?: continue
            val why = if (word != null) "横幅含广告词「${word.take(10)}」"
            else "横幅关闭钮「${bannerId!!.take(40)}」"
            return Hit(pick.index, why)
        }
        return null
    }

    /** 横幅容器子树里第一个 viewId 带 `banner` 的节点（App 自营推广横幅的结构特征） */
    private fun bannerIdIn(root: Snap, children: Map<Int, MutableList<Snap>>): String? {
        var found: String? = null
        forEachInSubtree(root, children) { s ->
            if (found == null && s.viewId.isNotEmpty() &&
                s.viewId.contains("banner", ignoreCase = true)
            ) {
                found = s.viewId
            }
        }
        return found
    }

    /**
     * 诊断用：满宽矮条被位置闸挡掉时，给出一行现场描述（只读，不判定）。
     *
     * 起因（0.17.98）：京东首页「¥9.36 惊喜无门槛红包 去使用」红色横幅，
     * 满宽 1220×137，中心在屏幕 28% 高处——不进 `findBannerClose` 的
     * 「贴顶/贴底 20%」闸，而那条路静默返回 null，日志里一个字都没有，
     * 只能靠人肉猜「是没扫到还是判掉了」。现在每次扫完把这条横幅的几何、
     * 命中的广告词、以及条内「近似方形可点小控件」的个数写一行。
     *
     * `cands` 是关键信息：0 说明 ✕ 根本不在无障碍树里（图片渲染），
     * ≥1 才谈得上要不要放宽位置闸。
     */
    fun bannerProbe(nodes: List<Snap>, screenW: Int, screenH: Int): String? {
        if (nodes.isEmpty() || screenW <= 0 || screenH <= 0) return null
        val children = HashMap<Int, MutableList<Snap>>()
        for (n in nodes) {
            if (n.parent >= 0) children.getOrPut(n.parent) { ArrayList() }.add(n)
        }
        val minW = screenW * 0.85f
        val minH = screenH * 0.022f
        val maxH = screenH * 0.12f
        val shortSide = minOf(screenW, screenH).toFloat()
        val minSide = (shortSide * 0.03f).toInt()
        val maxSide = (shortSide * 0.10f).toInt()
        for (c in nodes) {
            if (!c.visible) continue
            if (c.width < minW) continue
            if (c.height < minH || c.height > maxH) continue
            val word = adWordIn(c, children)
            val banner = bannerIdIn(c, children)
            // 0.18.4：没有广告词但带 banner 语义的推广条（小米商店果园卡片）也要留现场
            if (word == null && banner == null) continue
            var cands = 0
            var closeSem = 0
            var withText = 0
            forEachInSubtree(c, children) { s ->
                if (!s.clickable || !s.visible) return@forEachInSubtree
                if (s.width < minSide || s.height < minSide) return@forEachInSubtree
                if (s.width > maxSide || s.height > maxSide) return@forEachInSubtree
                val aspect = s.width.toFloat() / s.height
                val closeId = s.viewId.isNotEmpty() &&
                    CLOSE_ID_HINTS.any { s.viewId.lowercase().contains(it) }
                val aspectOk = aspect in MIN_ASPECT..MAX_ASPECT ||
                    (closeId && aspect in MIN_ASPECT..BANNER_CLOSE_MAX_ASPECT)
                if (!aspectOk) return@forEachInSubtree
                if (isNotCloseTarget(s)) return@forEachInSubtree
                cands++
                if (isCloseSemantic(s)) closeSem++
                if ((s.text.ifBlank { s.desc }).trim().isNotEmpty()) withText++
            }
            val cy = (c.t + c.b) / 2f / screenH * 100f
            val atEdge = cy >= 80f || cy <= 20f
            return "strip w=${c.width} h=${c.height} cy=${cy.toInt()}% word=${word ?: "-"} " +
                "banner=${banner?.take(40) ?: "-"} " +
                "cands=$cands closeSem=$closeSem withText=$withText atEdge=$atEdge"
        }
        return null
    }

    /** 容器子树里第一个 viewId 带广告 SDK 前缀的节点 */
    private fun adPrefixIdIn(
        root: Snap,
        children: Map<Int, MutableList<Snap>>,
        adPrefixes: List<String>,
    ): String? {
        var found: String? = null
        forEachInSubtree(root, children) { s ->
            if (found == null && s.viewId.isNotEmpty()) {
                val lower = s.viewId.lowercase()
                if (adPrefixes.any { lower.contains(it) }) found = s.viewId
            }
        }
        return found
    }

    /** 容器子树里第一个命中的广告词 */
    private fun adWordIn(root: Snap, children: Map<Int, MutableList<Snap>>): String? {
        var found: String? = null
        forEachInSubtree(root, children) { s ->
            if (found == null) {
                val t = s.text.ifBlank { s.desc }.trim()
                if (t.isNotEmpty()) {
                    AD_WORDS.firstOrNull { t.contains(it, ignoreCase = true) }?.let { found = it }
                }
            }
        }
        return found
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
     * 没有卡片层时的兜底：整屏一张图。
     *
     * 只认 `Image` 类的全屏容器，或子树里 Image 面积 ≥ 40% 的全屏容器。
     * WebView（浏览器）、SurfaceView/TextureView（视频、直播）都不算——
     * 那是「页面本体 + 一排工具栏图标」，正是误杀模拟里挂掉的三个场景。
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
                if (isImageClass(p.cls)) return p
                if (imageAreaOf(p, children) >= (p.area * PURE_IMAGE_AREA_RATIO).toLong()) return p
                return null
            }
            cur = p.parent
            guard++
        }
        return null
    }

    /** 子树里 Image 类节点的面积合计 */
    private fun imageAreaOf(root: Snap, children: Map<Int, MutableList<Snap>>): Long {
        var area = 0L
        forEachInSubtree(root, children) { s -> if (isImageClass(s.cls)) area += s.area }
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

    /** 容器子树里的广告迹象；返回一句人能看懂的依据，没有就 null。{@code exclude} 里的节点不计文字量。 */
    private fun evidenceOf(
        container: Snap,
        children: Map<Int, MutableList<Snap>>,
        adPrefixes: List<String>,
        screenW: Int,
        screenH: Int,
        exclude: Set<Int>,
    ): String? {
        var imageArea = 0L
        var webArea = 0L
        var textLen = 0
        var word: String? = null
        var vid: String? = null
        forEachInSubtree(container, children) { s ->
            if (s.index in exclude) return@forEachInSubtree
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
            if (isImageClass(s.cls)) imageArea += s.area
            else if (s.cls.contains("WebView", ignoreCase = true)) webArea += s.area
        }
        if (word != null) return "容器含广告词「${word.take(10)}」"
        if (vid != null) return "容器内 SDK 控件「${vid.take(40)}」"
        val containerArea = container.area.coerceAtLeast(1L)
        // 纯图弹窗（真实广告最常见的那一类）：一整块图 + 一个 X，一个字都没有。
        // 注意 0.17.93 起「图片面积大」**不再单独算证据**——结构级误杀模拟里，
        // 商品详情、信息流、视频页全是「大图 + 小图标」被判成广告的。
        // 现在只认「图 + 几乎无文字」这一种组合。
        if (imageArea >= (containerArea * PURE_IMAGE_AREA_RATIO).toLong() &&
            textLen <= PURE_IMAGE_MAX_TEXT
        ) {
            return "纯图弹窗(图占 ${imageArea * 100 / containerArea}%，文字 $textLen 字)"
        }
        // 卡片层里的 WebView（穿山甲/优量汇插屏常这么渲染）。整屏 WebView 不认：
        // 那是浏览器页面，里面必然还有工具栏。
        val isFullScreen = container.area >= screenW.toLong() * screenH.toLong() * FULL_CONTAINER_AREA
        if (!isFullScreen && webArea >= (containerArea * PURE_IMAGE_AREA_RATIO).toLong() &&
            textLen <= PURE_IMAGE_MAX_TEXT
        ) {
            return "WebView 弹窗(占 ${webArea * 100 / containerArea}%，文字 $textLen 字)"
        }
        // 最后一条：容器几乎铺满屏幕、且结构极简（≤ 6 个节点），通常是全屏广告遮罩
        val count = countInSubtree(container, children)
        if (isFullScreen && count <= 6) {
            return "全屏遮罩($count 个节点)"
        }
        return null
    }

    /**
     * 图片类节点。
     *
     * 0.17.93 起只认 `Image`：`Video` / `SurfaceView` / `TextureView` 是视频播放页与
     * 直播页的本体，`WebView` 是浏览器本体，把它们算成「广告大图」等于见谁点谁。
     * 视频广告 / WebView 广告请走卡片层那条路（容器 22%~88% 屏）。
     */
    private fun isImageClass(cls: String): Boolean =
        cls.isNotEmpty() && cls.contains("Image", ignoreCase = true)

    /** 候选是不是「分享 / 收藏 / 更多」这类业务图标——结构上和 X 分不出来，只能按语义排 */
    private fun isNotCloseTarget(n: Snap): Boolean {
        val hay = "${n.viewId} ${n.text} ${n.desc}".lowercase()
        return NOT_CLOSE_HINTS.any { hay.contains(it) }
    }

    /**
     * 容器是不是列表页：直接子节点里有 ≥ 3 个占容器 12% 以上的卡片。
     *
     * 弹窗只有一层卡片（图、文字、按钮各一个，达到 12% 的通常只有图），
     * 列表页的容器会挂着一排商品卡。0.17.95 实测：小米商店首页列表里
     * 「免费无广告看热门短剧」的「广告」二字把整个列表判成广告容器，
     * 点开的是第三方落地页。
     */
    private fun isListLike(container: Snap, children: Map<Int, MutableList<Snap>>): Boolean {
        val kids = children[container.index] ?: return false
        val big = kids.count { it.visible && it.area >= (container.area * 0.12).toLong() }
        return big >= 3
    }

    /**
     * 容器里有没有「页面级」控件：输入框、搜索框。
     *
     * 广告弹窗里不会有 EditText / SearchView；有这两个的容器一定是页面区域
     * （淘宝首页顶部就是「搜索框 + 功能图标」）。0.17.96 加这刀，比词表更硬。
     */
    private fun hasPageControl(container: Snap, children: Map<Int, MutableList<Snap>>): Boolean {
        var hit = false
        forEachInSubtree(container, children) { s ->
            if (!hit) {
                val c = s.cls
                if (c.contains("EditText", ignoreCase = true) ||
                    c.contains("SearchView", ignoreCase = true) ||
                    c.contains("RecyclerView", ignoreCase = true)
                ) {
                    hit = true
                }
            }
        }
        return hit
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

    // ———— 应用升级弹窗：识别「取消」并点击（0.18.5） ————

    /** 升级弹窗的标题词：容器里某节点文本含这些词，才可能是升级弹窗 */
    val UPDATE_TITLE_WORDS = listOf(
        "发现新版本", "新版本", "版本更新", "版本升级", "升级到最新",
        "升级新版本", "更新提示", "应用更新", "软件更新", "发现更新",
    )

    /**
     * 升级弹窗的「升级」主按钮（不能点的那个）：容器里必须有它才算升级弹窗。
     * 0.18.7（codex 审查 P2-14）：改为**精确短语**匹配（以前是 contains，「更新内容」这类
     * 正文里的半截词也能算 CTA）。
     */
    val UPDATE_ACTION_WORDS = listOf(
        "立即升级", "立即更新", "马上升级", "马上更新", "去升级", "去更新",
        "升级到最新", "升级到最新版本", "升级新版本", "升级体验", "立即升级体验",
        "立即体验", "立即安装", "立即下载", "升级", "更新", "安装",
    )

    /** 升级弹窗的「取消」类按钮短语（0.18.7：精确匹配，以前 contains 会把「取消订单」等也算进来） */
    val UPDATE_CANCEL_WORDS = listOf(
        "取消", "暂不升级", "暂不更新", "暂不升级体验", "暂不", "暂不需要",
        "以后再说", "下次再说", "稍后再说", "稍后再升级", "稍后升级", "稍后",
        "暂缓", "不了", "忽略", "忽略此版本", "关闭", "以后升级", "下次提醒", "稍后提醒",
    )

    /**
     * 应用升级弹窗 → 找到「取消」按钮（0.18.5）。
     *
     * 起因（用户 2026-12-15）：各种 App 弹「发现新版本 / 立即升级」也是广告，
     * 要识别并点取消而不是点安装（迅雷 25.3.50.336 的 `XUpgradeActivity`：
     * 「升级！发现新版本 / 修复一些问题 / 取消 / 安装」）。
     *
     * 判定（都在同一祖先容器内，全部满足才返回）：
     * 1. 有节点文本含升级词（发现新版本 / 新版本 / 版本更新 …）；
     * 2. 有一个可点的升级 CTA（立即升级 / 升级 / 更新 / 安装 …）——这就是不能点的那个；
     * 3. 有一个可点的取消类按钮（取消 / 暂不更新 / 以后再说 / 稍后 / 关闭 …）；
     *    取消候选须唯一（有唯一精确「取消」时优先）；
     * 4. 容器无危险词（登录/支付/隐私/权限/删除/卸载…）、无页面控件（EditText/SearchView/
     *    RecyclerView）、不含 WebView。
     * 从标题节点往上逐层找祖先，取最小满足条件的容器。
     */
    fun findUpdateCancel(nodes: List<Snap>, screenW: Int, screenH: Int): Hit? {
        if (nodes.isEmpty() || screenW <= 0 || screenH <= 0) return null
        val children = HashMap<Int, MutableList<Snap>>()
        for (n in nodes) if (n.parent >= 0) children.getOrPut(n.parent) { ArrayList() }.add(n)
        for (n in nodes) {
            if (!n.visible) continue
            val t = n.text.ifBlank { n.desc }.trim()
            if (t.isEmpty() || t.length > 16) continue
            if (UPDATE_TITLE_WORDS.none { t.contains(it) }) continue
            var cur = n.parent
            var guard = 0
            while (cur >= 0 && guard < 14) {
                val c = nodes.getOrNull(cur) ?: break
                guard++
                if (c.visible) {
                    updateContainerHit(c, t, children, screenW, screenH)?.let { return it }
                }
                cur = c.parent
            }
        }
        return null
    }

    private fun updateContainerHit(
        c: Snap,
        title: String,
        children: Map<Int, MutableList<Snap>>,
        screenW: Int,
        screenH: Int,
    ): Hit? {
        // 0.18.7（P2-14）：整页的「检查更新 / 软件更新」设置页不是弹窗——容器铺满屏就不认
        if (c.area >= screenW.toLong() * screenH * 0.9) return null
        if (hasDangerWord(c, children)) return null
        if (hasPageControl(c, children)) return null
        if (hasWebView(c, children)) return null
        var cta = false
        val cancelCands = ArrayList<Snap>(2)
        forEachInSubtree(c, children) { s ->
            if (!s.visible || !s.clickable) return@forEachInSubtree
            val t = s.text.ifBlank { s.desc }.trim()
            if (t.isEmpty() || t.length > 8) return@forEachInSubtree
            // 0.18.7（P2-14）：CTA 与取消钮都必须精确等于短语，不再 contains
            if (t in UPDATE_CANCEL_WORDS) {
                cancelCands.add(s)
            } else if (t in UPDATE_ACTION_WORDS) {
                cta = true
            }
        }
        if (!cta || cancelCands.isEmpty()) return null
        val exact = cancelCands.filter { it.text.ifBlank { it.desc }.trim() == "取消" }
        val pick = if (exact.size == 1) exact[0] else cancelCands.singleOrNull() ?: return null
        val pts = pick.text.ifBlank { pick.desc }.trim()
        return Hit(pick.index, "升级弹窗(标题「${title.take(10)}」→ 点「${pts.take(6)}」)")
    }

    private fun hasWebView(container: Snap, children: Map<Int, MutableList<Snap>>): Boolean {
        var hit = false
        forEachInSubtree(container, children) { s ->
            if (!hit && s.cls.contains("WebView", ignoreCase = true)) hit = true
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
