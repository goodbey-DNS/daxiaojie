package com.noteatoranges.skipad.core

/**
 * `NodeScanner` 里三道「负向闸」的纯函数版本。
 *
 * 抽出来的原因：这三道闸决定「命中的这个东西到底能不能点」，判错方向不对称——
 * 面积/位置闸太松，正文里出现「跳过」两个字就会被点；太紧，真按钮又跳不过。
 * 它们原先写成 `findSkipTarget()` 内联表达式，只能靠真机页面才能覆盖，
 * 而构造一个「中心区域恰好 30.1% / 面积恰好等于上限」的页面在设备上做不到。
 *
 * 参数里不出现 `Rect` / `AccessibilityNodeInfo`：单元测试跑在 JVM 上，
 * android.graphics 的桩类一碰就抛。
 */
object NodeGates {

    /** 中央主体区的横向边界（比例，左闭右开不重要，判断本身用严格不等号） */
    const val CENTER_LEFT = 0.3f
    const val CENTER_RIGHT = 0.7f

    /** 中央主体区的纵向边界 */
    const val CENTER_TOP = 0.2f
    const val CENTER_BOTTOM = 0.8f

    /**
     * 命中点是否落在屏幕中央主体区。
     *
     * 那里的「跳过」基本是正文里提到的词，不是按钮。边界用严格不等号：
     * 正好压在 30% / 70% 上算外面——宁可放过一条正文（漏跳），
     * 也不要把紧贴边界的真按钮判成正文（多点一下是不可逆的）。
     */
    fun inCenterRegion(cx: Float, cy: Float, screenW: Int, screenH: Int): Boolean =
        cx > screenW * CENTER_LEFT && cx < screenW * CENTER_RIGHT &&
            cy > screenH * CENTER_TOP && cy < screenH * CENTER_BOTTOM

    /**
     * 面积闸：至少 1 平方像素，且不超过「屏幕面积 × maxAreaRatio」。
     *
     * 下限 1 像素是历史遗留的极松值（见 design.md 第 17 条），保留不动——
     * 收紧需要真实误点的尺寸证据，不能凭一行可疑日志就改。
     */
    fun areaAllowed(
        w: Int,
        h: Int,
        screenW: Int,
        screenH: Int,
        maxAreaRatio: Float,
    ): Boolean {
        if (w <= 0 || h <= 0 || screenW <= 0 || screenH <= 0) return false
        val area = w.toFloat() * h
        val screenArea = screenW.toFloat() * screenH
        return area >= 1f && area <= screenArea * maxAreaRatio
    }

    /**
     * 文本长度闸：命中词越短允许的额外字数越少，超了就当成正文。
     *
     * 相等放行：`limit` 是「最多允许多少字」，不是「必须少于」。
     */
    fun textLengthAllowed(length: Int, limit: Int): Boolean = length <= limit

    /**
     * 可点祖先超出面积上限、而命中节点自身合规时，是否退回点节点自身。
     *
     * 场景：不少 App 把根布局设成 `clickable` 来实现「点空白关闭弹窗」，开屏页的
     * 「跳过」两个字就挂在这层整屏容器下面。面积闸会把整屏容器判掉，连带把里面
     * 真正的按钮一起放弃——表现为漏跳，日志却只写「超出面积上限」，看着像规则写错了。
     *
     * 退回点自身更安全：几十像素的小控件，点它的中心一定落在按钮上；
     * 而点整屏容器的中心会落到容器里的随机内容。两边都不合规时返回 false（放弃），
     * 保持「宁可漏跳不可乱点」。
     */
    fun shouldFallbackToSelf(
        ancW: Int,
        ancH: Int,
        selfW: Int,
        selfH: Int,
        screenW: Int,
        screenH: Int,
        maxAreaRatio: Float,
    ): Boolean =
        !areaAllowed(ancW, ancH, screenW, screenH, maxAreaRatio) &&
            areaAllowed(selfW, selfH, screenW, screenH, maxAreaRatio)

    /**
     * 命中文本节点自身不可点、要改点「可点祖先」时，祖先是否像按钮而不是横幅/卡片。
     *
     * 0.18.6（codex 审查 P1-3）：以前只要祖先面积 ≤ maxAreaRatio（内置 12%、用户规则
     * 曾到 30%）就点它，于是一条 1080×180（7.4% 屏）的整条横幅、整张卡片的中心都成了
     * 落点——点在横幅/卡片上可能直接触发广告落地页或业务跳转。
     *
     * 按钮级祖先除了面积合规，包围盒也不能比文字节点大出一个量级：
     * - 宽 ≤ 文字宽 × [BUTTON_ANCESTOR_MAX_W]（4 倍）
     * - 高 ≤ 文字高 × [BUTTON_ANCESTOR_MAX_H]（2.2 倍）
     * 真实按钮（文字 + 内边距、图标 + 文字横排）都在这个范围里；整条横幅/卡片远大于此。
     */
    fun buttonAncestorAllowed(
        ancW: Int,
        ancH: Int,
        nodeW: Int,
        nodeH: Int,
        screenW: Int,
        screenH: Int,
        maxAreaRatio: Float,
    ): Boolean {
        if (!areaAllowed(ancW, ancH, screenW, screenH, maxAreaRatio)) return false
        if (nodeW <= 0 || nodeH <= 0) return false
        return ancW <= nodeW * BUTTON_ANCESTOR_MAX_W && ancH <= nodeH * BUTTON_ANCESTOR_MAX_H
    }

    const val BUTTON_ANCESTOR_MAX_W = 4f
    const val BUTTON_ANCESTOR_MAX_H = 2.2f

    /**
     * 祖先类名闸（[SkipRule.parentNames]）：names 为空一律放行。
     * 匹配用「包含」而不是全等，且忽略大小写：同一个控件在不同 ROM、不同 appcompat
     * 版本里的类名前缀会变（`android.widget.FrameLayout` / `androidx.appcompat.widget.FrameLayout`），
     * 全等会把规则判死。名字取短（`FrameLayout`），包含匹配就够。
     *
     * 取不到任何祖先类名时按不通过处理：规则明确要求了父容器，读不到证据就不该动手，
     * 方向与全局一致——宁可漏跳。
     */
    fun ancestorAllowed(ancestorClasses: List<String>, names: List<String>): Boolean {
        if (names.isEmpty()) return true
        if (ancestorClasses.isEmpty()) return false
        val wanted = names.map { it.lowercase(java.util.Locale.ROOT) }.filter { it.isNotEmpty() }
        if (wanted.isEmpty()) return true
        return ancestorClasses.any { cls ->
            val c = cls.lowercase(java.util.Locale.ROOT)
            wanted.any { c.contains(it) }
        }
    }

    /**
     * 「这一页是不是 App 主界面 / 业务页」——内置「跳过」文本规则只在开屏页生效（0.18.0）。
     *
     * 起因（用户 2026-12-15）：「开屏跳过的规则不能误碰页内跳过的关键字」。
     * 开屏窗口是**按时间算的**（切到 App 起 4 秒），这 4 秒里 App 可能已经进到首页/引导页，
     * 首页里恰好有「跳过」两个字的入口就会被内置词表当成开屏按钮点掉。
     * 节点数 40 是这里用过的老阈值（USERFREE_MAINSCREEN_NODES）：开屏页只有几个节点，
     * 主界面动辄上百。滚动容器 / 输入框是第二重证据——开屏是整屏一张图，没有列表，
     * 也不会让你打字。
     *
     * 命中任意一条即判「像主界面」，此时**放弃文本规则**（viewId 规则不受此闸——
     * `tt_splash_skip_btn` 这种名字本身就是强证据）。
     */
    fun looksLikeMainPage(nodeCount: Int, classNames: List<String>): Boolean {
        if (nodeCount > MAIN_PAGE_NODES) return true
        return classNames.any { cls ->
            val c = cls.lowercase(java.util.Locale.ROOT)
            MAIN_PAGE_CLASS_HINTS.any { c.contains(it) }
        }
    }

    /** 与 [USERFREE_MAINSCREEN_NODES] 同值：开屏页个位数节点，主界面几十上百 */
    const val MAIN_PAGE_NODES = 40

    /** 主界面/业务页的标志性控件类名片段（小写比较） */
    val MAIN_PAGE_CLASS_HINTS = listOf(
        "recyclerview", "listview", "scrollview", "viewpager",
        "edittext", "searchview", "autocompletetextview",
    )

    /**
     * 「贴在右上角的小按钮」——主界面闸的例外（0.18.11，京东开屏广告实测）。
     *
     * 京东的开屏广告是**在 MainFrameActivity 里用全屏浮层盖在首页上**的形态：
     * 控件树里同时有首页的 RecyclerView / ViewPager 等节点（114 个节点）和广告的
     * 「跳过」按钮（`说明「跳过」`，bounds `(937,0) 263×285`，贴顶贴右）。于是
     * [looksLikeMainPage] 判成「像主界面」，内置文本规则被 `splash-text-in-app` 拒掉，
     * 开屏广告一次次都没跳过。
     *
     * 例外只认这种**贴右上角的小控件**：
     * - 右边贴屏幕右缘（容差 [CORNER_EDGE_RIGHT_RATIO] 屏宽，2% = 24px）；
     * - 顶边在屏幕顶部 [CORNER_EDGE_TOP_RATIO] 屏高以内（6% = 156px，含状态栏区）；
     * - 宽 ≤ 屏宽 40%、高 ≤ 屏高 16%（主界面的整行「跳过」文案或列表项远大于此）；
     * - 宽高必须为正。
     *
     * 页内跳过关键字（探针 N5：右上「跳过」带 right 24dp = 72px 边距）不贴右缘，不放行；
     * 引导页/列表/视频页里的「跳过」正文也都不满足，闸门原样生效。
     */
    fun cornerSkipButton(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        screenW: Int,
        screenH: Int,
    ): Boolean {
        if (screenW <= 0 || screenH <= 0) return false
        val bw = right - left
        val bh = bottom - top
        if (bw <= 0 || bh <= 0) return false
        if (bw > screenW * CORNER_MAX_WIDTH_RATIO) return false
        if (bh > screenH * CORNER_MAX_HEIGHT_RATIO) return false
        if (right < screenW - screenW * CORNER_EDGE_RIGHT_RATIO) return false
        if (top > screenH * CORNER_EDGE_TOP_RATIO) return false
        return true
    }

    /** 右边贴屏幕右缘的容差：屏宽 2%（1200 宽上 24px；页内右上按钮普遍 ≥16dp=48px 边距） */
    const val CORNER_EDGE_RIGHT_RATIO = 0.02f

    /** 顶边容差：屏高 6%（2608 高上 156px）——含状态栏区域；京东实测 top=0，内容区从状态栏下 144px 起也算 */
    const val CORNER_EDGE_TOP_RATIO = 0.06f

    /** 贴角按钮的尺寸上限：宽 ≤ 屏宽 40%、高 ≤ 屏高 16%（京东实测 21.9% × 10.9%） */
    const val CORNER_MAX_WIDTH_RATIO = 0.40f
    const val CORNER_MAX_HEIGHT_RATIO = 0.16f

    /**
     * 0.18.34：整屏图 / 视频节点证据——纯图开屏没有文字、没有数字、没有 SDK 前缀
     * viewId，只剩 ≥ 50% 屏面积的图片/视频节点。只用于「漏跳回执 / 自动快照」取证
     * （见服务里的 treeHasImageSplashEvidence），不参与点击。
     */
    fun fullScreenMedia(className: String?, w: Int, h: Int, screenW: Int, screenH: Int): Boolean {
        if (className.isNullOrEmpty() || w <= 0 || h <= 0 || screenW <= 0 || screenH <= 0) return false
        val c = className.lowercase(java.util.Locale.ROOT)
        if (MEDIA_CLASS_HINTS.none { c.contains(it) }) return false
        return w.toDouble() * h >= screenW.toDouble() * screenH * IMAGE_SPLASH_MIN_RATIO
    }

    /** 0.18.34：整屏媒体节点的类名片段（含自定义 *Splash*View 命名） */
    val MEDIA_CLASS_HINTS = listOf(
        "imageview", "imagebutton", "surfaceview", "textureview", "videoview", "splash",
    )

    /** 整屏媒体节点最小占比：50% 屏面积（半屏以上才当开屏主图，小图标不算） */
    const val IMAGE_SPLASH_MIN_RATIO = 0.5

    /**
     * 0.18.37：无文字开屏页的证据（UC 浏览器实测，2026-12-24）。
     *
     * 实测：UC 开屏广告页「SHOPPING DAYS 爆品大热卖」（右上角「跳过 4」）在无障碍树里只有
     * 2 个节点、没有任何文字。文本/倒计时证据没有、SDK 前缀 viewId 没有、也不是
     * ImageView/SurfaceView 这类整屏媒体节点，于是「有广告迹象」的三条判据全部落空：
     * 漏跳回执不记、自动快照也不抓，用户连建像素规则的机会都没有。
     *
     * 判据（只做漏跳回执 / 自动快照取证，不参与点击）：
     * - 不是主界面；
     * - 节点数 1..[BARE_MAX_NODES]，且所有节点都没有文字；
     * - 根节点铺满 ≥ [BARE_MIN_SCREEN_RATIO] 屏面积。
     */
    fun bareFullscreenSplash(
        nodeCount: Int,
        hasText: Boolean,
        rootW: Int,
        rootH: Int,
        screenW: Int,
        screenH: Int,
        looksLikeMainPage: Boolean,
    ): Boolean {
        if (looksLikeMainPage) return false
        if (hasText) return false
        if (nodeCount < 1 || nodeCount > BARE_MAX_NODES) return false
        if (rootW <= 0 || rootH <= 0 || screenW <= 0 || screenH <= 0) return false
        return rootW.toDouble() * rootH >= screenW.toDouble() * screenH * BARE_MIN_SCREEN_RATIO
    }

    /** 无文字开屏页允许的最大节点数（UC 实测 2；多一两个容器节点也留余量） */
    const val BARE_MAX_NODES = 4

    /** 无文字开屏页根节点最小铺屏占比：90% */
    const val BARE_MIN_SCREEN_RATIO = 0.9
}
