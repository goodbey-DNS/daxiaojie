package com.noteatoranges.skipad.core

import android.graphics.RectF

/**
 * 跳过规则模型：一条规则 = 一组匹配条件 + 一个动作。
 *
 * 0.18.7 口径（修正旧注释）：规则来源有用户从快照点选生成（[com.noteatoranges.skipad.db.RuleStore]，
 * 按 App+页面隔离生效）、开屏窗口内的内置词表（[BuiltinRules]）与用户手输关键字（规则 id [BuiltinRules.KEYWORD_RULE_ID]）。
 * 页内弹窗（0.18.14 起）没有自动通道：页内只认用户手动快照建的规则（节点/路径/像素）。
 *
 * 防误触双约束是本模型的底线（任何匹配都必须同时过这两关）：
 * - [maxTextLength]：节点文本超长视为正文里提到关键字，不是按钮；
 * - [maxAreaRatio]：可点击祖先面积占屏比例过大视为大图上印的假按钮；
 *   0.18.6 起可点祖先还须是「按钮级」（见 [NodeGates.buttonAncestorAllowed]）。
 */
data class SkipRule(
    val id: String,
    /** regex=false 时为关键字（忽略大小写包含匹配）；regex=true 时为正则 */
    val patterns: List<String> = emptyList(),
    val regex: Boolean = false,
    /** viewId 资源名包含匹配（忽略大小写，如 "skip" 命中 tt_splash_skip_btn）；命中免文本与位置闸 */
    val viewIds: List<String> = emptyList(),
    /**
     * viewId 命中的附加条件：资源名还必须包含其中一个词（忽略大小写）。
     *
     * 只用 SDK 前缀（gdt_ / topon_ / hiad_ …）匹配是 0.17.29 留下的坑：这些前缀覆盖的
     * 是**整个 SDK 的全部控件**，而 viewId 命中在扫描器里免文本闸、免位置闸，于是开屏
     * 广告主体的「下载」「查看详情」（gdt_btn_download 这类 id）也进了射程——点一下就是
     * 唤起商店或触发下载。
     *
     * 配合 [viewIds] 使用时是「与」关系：前缀命中之后，还必须在同一个资源名里看到关闭
     * 语义才认它是退出按钮。空列表 = 不做这项校验（跳过的 id 本身就是按钮本体）。
     */
    val viewIdNeeds: List<String> = emptyList(),
    val maxTextLength: Int = 24,
    val maxAreaRatio: Float = 0.12f,
    /**
     * 是否允许命中屏幕中央的主体区。
     *
     * 内置通用词（“跳过”）必须保留位置闸：正文里出现“跳过”四个字不该被当成按钮。
     * 但用户手输的词是明确指定——“K50”“放弃福利”这些就是他要点的东西，
     * 而开屏页的按钮又常摆在中央，再卡位置闸就把用户写的话吹了。
     */
    val allowCenter: Boolean = false,
    /**
     * 内置通用词专用：关键字必须落在文本的**开头或结尾**才算命中。
     *
     * 内置词是两三个字的通用词（跳过 / skip），纯包含匹配会把「广告跳过项目」
     * 「怎么跳过这一步」这类会话标题、正文列表项一起点掉——TeleAgent 那次就是
     * 侧边栏会话标题含「跳过」被当成开屏按钮点了。
     *
     * 而真实开屏按钮的文案，关键字几乎总在首尾（「跳过」「跳过广告」
     * 「5 秒后跳过」「跳过广告，进入APP」），首尾约束不误杀任何一种。
     * 用户自己写的词不走这条：他写「放弃福利」就是明确要包含匹配。
     */
    val strictText: Boolean = false,
    /**
     * 用户点选时那个控件在屏幕上的位置（四边比例 0..1）。
     *
     * 有它就只认「这块位置附近」的命中，取代「屏幕正中一律算正文」的粗闸：
     * 中央的按钮能点，而页面上别处出现的同一串字点不动——用位置代替几何猜测。
     */
    val zone: RectF? = null,
    /**
     * 规则记录时的屏幕方向与当前方向不一致（0.18.6，codex 审查 P1-6）。
     *
     * 为 true 时整条规则本轮直接停用（[NodeScanner] 命中即拒）——以前方向不一致会把
     * `zone` 清成 null，被当成「没有位置约束」，页面上别处的同名文字都能命中。
     */
    val zoneMismatch: Boolean = false,
    val enabled: Boolean = true,
    /** 命中后的动作：click（默认）/ back（返回键）/ none（只记录不动手） */
    val action: String = ACTION_CLICK,
    /** 同一条规则两次动作之间的最小间隔，0 = 不限 */
    val cooldownMs: Long = 0L,
    /** 同一条规则累计动作次数上限，0 = 不限（换页面时清零） */
    val maxCount: Int = 0,
    /**
     * 命中节点附近必须出现的文案（自身、父节点或兄弟节点任一命中即可）。
     *
     * 专治「倒计时数字被当成按钮」：开屏页右上角常年挂着一个孤零零的「5」，
     * 单看文本它就是个数字，正则 `^\d+s?$` 一抓一大把——正文里的楼层号、价格、
     * 消息数都能中。真实结构是「数字 + 紧邻的跳过文案」，两个节点互为兄弟或父子。
     * 空列表 = 不做这项校验（用户规则一律为空，不进这条路径）。
     */
    val neighborHints: List<String> = emptyList(),
    /**
     * 命中节点的祖先类名必须包含其中之一（忽略大小写），最多向上看 6 层。
     *
     * 从 GKD 的结构选择器借来的最小子集：只加「爹是谁」这一层，不做完整选择器。
     * 要解决的是**单看节点分不出归属**：同一个「关闭」文案、甚至同一个 close 类 id，
     * 既可能是淘宝 3D 试穿的业务控件，也可能是穿山甲开屏的退出按钮——这正是
     * design.md 第 13 条里 `tt_` 前缀被迫移除的原因（静态分析只能证明 id 名存在，
     * 证明不了它属于哪个 SDK）。看一眼父容器就能分开。
     *
     * 空列表 = 不做这项校验。内置规则和老规则一律为空，行为与 0.17.84 完全一致。
     */
    val parentNames: List<String> = emptyList(),
    /**
     * 0.18.29：命中后的时序闸门（对照 GKD 的 matchDelay / matchTime，见 [MatchTiming]）。
     * - matchDelayMs：同一规则同一节点从第一次命中起至少等这么久才点（默认 0 = 不等）；
     * - matchTimeMs ：从第一次命中算起的有效期，超过则这次匹配作废（默认 0 = 不过期）。
     * 两者都是 0 时引擎直接跳过本闸，行为与旧版一致。
     */
    val matchDelayMs: Long = 0L,
    val matchTimeMs: Long = 0L,
) {
    companion object {
        const val ACTION_CLICK = "click"
        const val ACTION_BACK = "back"
        const val ACTION_NONE = "none"
    }
}

/**
 * 内置开屏规则：**只允许在开屏窗口期内使用**（见 SkipAccessibilityService.isSplashWindow）。
 *
 * 0.17.0 曾把这一组整块删掉，原因是它没有场景边界，在聊天页、信息流里也会跑。
 * 0.17.1 按「开屏 = App 刚切到前台的头几秒」这个硬边界收回来：窗口之外一条都不用，
 * 于是它的形态约束（位置闸/面积闸/长度闸/负向词）只需要对付开屏页那一种布局。
 *
 * 0.17.29 补了两处实测出来的缺口（依据是 2026-11-01 的对照实验：关掉内置词表后
 * 五个 App 冷启动零命中，说明开屏成败全压在这一组上，漏一类就是整类漏掉）：
 * - 广告 SDK 的关闭按钮大多不带 skip 字样（csj_btn_close / topon_btn_close / ksad_*），
 *   原来只认 "skip"，等于把聚合 SDK 的开屏全放过；
 * - 倒计时数字单看文本没有判别力，必须和旁边的跳过文案成对出现。
 */
object BuiltinRules {

    /** 0.18.34：手输关键字规则 id（词表全局一份，不再按 App 分；规则闸仍按 $pkg|kw 分 App 记账） */
    const val KEYWORD_RULE_ID = "kw"

    /**
     * 内置规则的 id 集合。
     *
     * 核验阶段要用它判断「这条命中该走哪个复核通道」：内置规则不在用户的
     * nodeScanner 里，拿 findUserTargetInAnyWindow 去查永远查不到，等于点完就记账。
     */
    val ids: Set<String> by lazy { defaults().map { it.id }.toSet() }

    /**
     * 广告 SDK 的资源名前缀。
     *
     * 0.17.60 起两处共用这一份：`ad-sdk-viewid` 规则用它找关闭钮；核验阶段用它判断
     * 「这一页像不像广告」（见 SkipAccessibilityService.hasAdEvidence）。
     * 拆成两份就会漂移——加了一家 SDK 只改了规则、没改证据判定，统计口径就悄悄变了。
     */
    val SDK_PREFIXES = listOf(
        "gdt_",     // 优量汇
        "topon_",   // TopOn 聚合（旧名，样本中已无关闭语义命中，保留待老版本）
        "hiad_",    // 华为广告
        "ksad_",    // 快手联盟
        "csj_",     // 穿山甲（样本中无关闭语义命中，保留待老版本）
        // 0.17.36 补的三家。来源不是猜的：48 个真实 APK（6.24 GB）逐个 dump 资源表，
        // 再解析开屏布局 XML 核对控件类型与所在布局，取「至少 3 个 App 交叉一致」的：
        // - anythink_ TopOn 新版命名（旧名 topon_ 已不再出现），4 个 App：墨迹、记账、两个天气
        // - jad_      京东广告，3 个 App：迅雷、墨迹、记账
        // - noah_     腾讯广告，3 个 App：UC、两个天气
        // 三家都只加前缀，不放开关闭语义——广告 CTA 依旧进不来（见下方单测）
        "anythink_",
        "jad_",
        "noah_",
        // 0.17.46 复核后补的两家，各跨 2 包且 id 名逐字相同：
        // - bsyad_ 迅雷、我的记账（bsyad_plg_iv_ad_close / bsyad_plg_iv_close）
        // - mimo_  迅雷、美图秀秀（mimo_banner_view_close / mimo_interstitial_close_img）
        "bsyad_",
        "mimo_",
        // 0.17.88 补百度。证据不是猜的：官方 aar 本身在 Maven Central（com.baidu:mobads:9.46.0，
        // 2,558,897 B），包内 R.txt 的 155 条资源里 140 余条以 bd_ 开头——
        // bd_ic_white_cross / bd_ic_gray_cross / bd_bg_splash_noti_bg / bd_ic_splash_guide_arrow，
        // 连开屏引导箭头都在里面，bd_ 就是百度广告 SDK 的资源前缀。
        // 局限也写在明处：9.x 起广告界面改成运行时下发（同一 aar 的 libs 只有一个 506 KB 的
        // __xadsdk__proxy__final.jar，R.txt 的 id 段没有 bd_*_close），所以这条前缀只对
        // 老版本静态资源命名的界面有效；9.x 照旧靠文本命中，加了不损失、也不再增益。
        // 关闭语义双条件不动：bd_ 下面同样有 CTA（bd_btn_more / bd_btn_download），
        // 名字里没有 close/skip 就不是退出按钮。
        "bd_",
    )

    /**
     * 「这一页像广告」的证据前缀，只在核验记账时用，**不参与点击**。
     *
     * 故意比 [SDK_PREFIXES] 宽：判定越宽，越倾向于「这就是广告」，
     * 统计口径越保守（宁可多记广告，也不把真广告当成过渡页撤掉）。
     * `bd_` 0.17.88 起已经在 [SDK_PREFIXES] 里，这里只剩 `mobads`——百度老式资源命名
     * （mobads_cutom_notification_layout 等），证据判定要认，但没人验证过它下面的关闭钮
     * 长什么样，所以不进点击面。
     */
    val AD_EVIDENCE_PREFIXES = SDK_PREFIXES + listOf("mobads")

    /**
     * 0.18.34：广告词证据的文本（从服务里的 AD_WORDS 挪进 core，纯函数可单测）。
     * 只做「这一页像不像广告」的统计口径（见 treeHasAdEvidence），不参与点击。
     */
    val AD_TEXT_WORDS = listOf("广告", "推广", "sponsored", "advertisement")

    /** 单条文本里广告词的允许溢出字数：中文两字词最多 10 字、sponsored 17 字、advertisement 21 字 */
    private const val AD_WORD_SLACK = 8

    /**
     * 文本里有没有广告词。0.18.34：按词长放宽——旧实现用全词统一的 `t.length <= 6`，
     * 把 sponsored(9) / advertisement(13) 两条英文词永远卡死。只放宽到「词长 + 8」，
     * 22 字以上的正文（含广告词）仍不算证据。
     */
    fun adTextHint(text: String?): Boolean {
        if (text.isNullOrEmpty()) return false
        return AD_TEXT_WORDS.any { w ->
            text.contains(w, ignoreCase = true) && text.length <= w.length + AD_WORD_SLACK
        }
    }

    /**
     * 0.18.34：内置词表开关关掉后，核验还查不查词表扫描器。
     *
     * 内置规则族（ad-* / splash-*）在开关关掉后扫描器里没有它们，无从复核；
     * 手输关键字（KEYWORD_RULE_ID / 旧 kw:<pkg>）与开关无关、仍在同一个扫描器里，
     * 照常复核——旧实现一看开关关了就整条跳过，用户关键字点没点掉都记成功。
     */
    fun scannerVerifyAllowed(ruleId: String, builtinEnabled: Boolean): Boolean =
        builtinEnabled || ruleId == KEYWORD_RULE_ID || ruleId.startsWith("kw:")

    fun defaults(): List<SkipRule> = listOf(
        // viewId 带 skip 的基本就是广告 SDK 的跳过按钮本体（穿山甲 tt_splash_skip_btn 等）；
        // 冷却/次数上限：没有闸时一个窗口内会把页面上所有像跳过的控件都点一遍，
        // 第二下落在已经跳走的页面上就是一次没有意义的点击
        SkipRule(
            id = "ad-skip-viewid",
            viewIds = listOf("skip"),
            cooldownMs = BUILTIN_COOLDOWN_MS,
            maxCount = BUILTIN_MAX_COUNT,
        ),
        // 主流广告 SDK 的关闭钮。0.17.33 收窄成「前缀 + 关闭语义」双条件：
        // 原来直接列 gdt_ / topon_ / hiad_ 这些全前缀，而 viewId 命中免文本与位置闸，
        // 等于把开屏广告上所有可点的 SDK 控件都纳入射程——「下载」「查看详情」正是
        // gdt_btn_download / topon_btn_cta 这类 id，点下去就是唤起商店或触发下载。
        // csj_ad_logo 同时删掉：它是穿山甲的广告角标，点击是打开落地页，不是关闭。
        //
        // 0.17.46 的依据换成 49 个真实 APK 的 ARSC id 全表（487402 个 id），
        // 不再依赖「布局名含 splash」的旧扫描——那个方式在微博上 6156 个布局只看了 1 个。
        // 复核结论：
        // - tt_ 移除。31 个包里只有多看阅读一个是真穿山甲，另外 30 个包的 tt_ 全是业务控件：
        //   tt_detail_3d_tryon_close（淘宝 3D 试穿）、tt_cj_pay_common_dialog_cancel_btn_view
        //   （支付弹窗取消，3 包）、tt_time_list_close_btn、tt_comment_close、tt_titlebar_close。
        //   这些名字含 close，配上 tt_ 前缀就会被当成跳过按钮点掉。而真穿山甲的
        //   tt_splash_skip_btn / tt_top_skip 都含 skip，由 ad-skip-viewid 负责，不损失覆盖。
        // - bsyad_ 与 mimo_ 各跨 2 个包且 id 名逐字相同（迅雷 + 我的记账 / 迅雷 + 美图秀秀），
        //   两者都有不含 skip 的关闭钮（bsyad_plg_iv_ad_close、mimo_banner_view_close），
        //   是 ad-skip-viewid 覆盖不到的真实增量。
        // - csj_ / topon_ / gdt_ 在 49 个样本里含关闭语义的 id 分别为 0 / 0 / 2（且那 2 个
        //   都含 skip），增量为零；保留是因为老版本 SDK 仍可能出这些名字，删了只减不增。

        SkipRule(
            id = "ad-sdk-viewid",
            viewIds = SDK_PREFIXES,
            // 资源名里必须同时出现关闭语义，才认它是退出按钮而不是广告 CTA
            viewIdNeeds = listOf("close", "dismiss", "skip", "cancel", "关闭", "跳过"),
            cooldownMs = BUILTIN_COOLDOWN_MS,
            maxCount = BUILTIN_MAX_COUNT,
        ),
        // 0.18.24：非 SDK 前缀的开屏关闭钮 viewId（App 自己的命名，如 splash_close / splashAdSkip）。
        // 与 ad-sdk-viewid 同样的双条件：id 里要有 splash，还要有关闭语义——两条同时满足的名字
        // 只可能是开屏页的关闭/跳过按钮，不会是首页业务控件（首页不会有 splash_*_close）。
        // viewId 规则不走主界面闸（名字本身就是强证据），与文本规则互补：
        // 按钮是纯图、无文字无 desc 时，文本规则够不着，只能靠这一条。
        //
        // 0.18.38：关闭语义加 hide。迅雷实测（2026-12-24 pass2）开屏会员推广页的关闭控件叫
        // com.xunlei.downloadprovider:id/splash_member_ad_hide_view（无文字、无 desc），
        // 旧词表（close/dismiss/skip/cancel/关闭/跳过）一条都不沾，30 次扫描零命中。
        // 加 hide 后仍然要求 id 同时含 splash——首页没有 splash_*_hide 这种名字。
        SkipRule(
            id = "splash-close-viewid",
            viewIds = listOf("splash"),
            viewIdNeeds = listOf("close", "dismiss", "skip", "cancel", "hide", "关闭", "跳过"),
            cooldownMs = BUILTIN_COOLDOWN_MS,
            maxCount = BUILTIN_MAX_COUNT,
        ),
        SkipRule(
            id = "splash-common-text",
            // zh-CN/zh-TW/ja/ko/en 常见"跳过"文案；contains 匹配天然覆盖"跳过 3""Skip 5s"
            // 韩语是 건너뛰기（ttwi-），此前误写成 건너떄기，韩语界面永远匹配不到
            patterns = listOf("跳过", "跳過", "スキップ", "건너뛰기", "skip"),
            // 但这些是两三个字的通用词，包含匹配会把会话标题、列表正文一起点掉
            // （实测：「广告跳过项目」被当成开屏按钮）。要求关键字落在首尾，
            // 真实按钮文案都满足，误伤面收窄到零
            strictText = true,
            cooldownMs = BUILTIN_COOLDOWN_MS,
            maxCount = BUILTIN_MAX_COUNT,
        ),
        // 0.18.13：开屏关闭钮的文字形态（「关闭 / 關閉 / close」）。有些开屏广告的关闭钮
        // 不是 SDK 资源名，只有 contentDescription 写着「关闭」，原先只能等用户手输关键字。
        // 与「跳过」同受主界面闸约束，但**不享贴角例外**（首页角落的关闭钮比跳过常见）。
        SkipRule(
            id = "splash-close-text",
            patterns = listOf("关闭", "關閉", "close"),
            strictText = true,
            maxTextLength = 12,
            cooldownMs = BUILTIN_COOLDOWN_MS,
            maxCount = BUILTIN_MAX_COUNT,
        ),
        // 0.18.13：开屏 X 图标的符号形态。单独一条是因为 strictText 会剥掉首尾符号
        // （「×」剥完是空串，永远命中不了）；这里不剥首尾，改用 2 字长度上限
        // 保证只认单纯的「×」「✕」「×2」这类，不认长文本里夹带的乘号。
        SkipRule(
            id = "splash-close-symbol",
            patterns = listOf("×", "✕", "✖", "╳", "✗", "✘"),
            maxTextLength = 2,
            cooldownMs = BUILTIN_COOLDOWN_MS,
            maxCount = BUILTIN_MAX_COUNT,
        ),
        // 0.18.34：ASCII 单字母 X 关闭钮。单独的规则而不是把 "x" 塞进符号表——
        // 符号表用 contains 匹配，ASCII x 会命中任意含 x 的短文本（1x / x2 / xy）；
        // 这条用整串正则，只认「X」「x」「Ｘ」「ｘ」（可带空白），仍受主界面闸与
        // 「关闭 / X 贴角例外须广告证据」约束。
        SkipRule(
            id = "splash-close-letter-x",
            regex = true,
            patterns = listOf("^\\s*[xXｘＸ]\\s*$"),
            maxTextLength = 4,
            cooldownMs = BUILTIN_COOLDOWN_MS,
            maxCount = BUILTIN_MAX_COUNT,
        ),
        // 0.17.33 收紧：原来还带一条 `(?i)skip[\s\d]*(s|sec|秒)?`，后半段全可空，
        // 实际等于「文本含 skip 就命中」——正文里一句「怎么 skip 这个广告」也会被点；
        // 而且正则命中不走 strictText 的首尾约束，等于把 0.17.28 的修复绕过去了。
        // 「Skip 5s」这类写法由 splash-common-text 以 skip 开头的首尾判定覆盖，
        // 这条只留必须带「跳过」收尾的倒计时句式。
        SkipRule(
            id = "splash-countdown-regex",
            regex = true,
            patterns = listOf(
                "[0-9０-９]+\\s*(s|S|秒)\\s*(之|后|後)?\\s*跳过\\s*$",
            ),
            cooldownMs = BUILTIN_COOLDOWN_MS,
            maxCount = BUILTIN_MAX_COUNT,
        ),
        // 纯倒计时数字单独成一条，不能并进上面那条：上面那两条正则能匹配任意位置的
        // 「skip 5s」，一旦共用一个 zone，按钮挪到屏幕下方就全废了。这条只管数字，
        // 才敢上位置 + 邻近文案两道约束
        SkipRule(
            id = "splash-countdown-num",
            regex = true,
            patterns = listOf("^\\s*[0-9０-９]{1,2}\\s*(s|S|秒)?\\s*$"),
            // 倒计时按钮多在顶部两角：0.18.34 从「右 40% 起」放宽到整幅顶部 45%
            // （旁必须有跳过 / 关闭文案 + 主界面闸兜底，单放数字仍不点）
            zone = RectF(0f, 0f, 1f, 0.45f),
            // 数字本身不是按钮，旁边必须有跳过/关闭字样才算
            neighborHints = listOf("跳过", "跳過", "关闭", "關閉", "close", "skip", "スキップ", "건너뛰기"),
            cooldownMs = BUILTIN_COOLDOWN_MS,
            maxCount = BUILTIN_MAX_COUNT,
        ),
    )

    /** 内置词两次动作的最小间隔：同一窗口内不再连点 */
    private const val BUILTIN_COOLDOWN_MS = 1200L

    /** 内置词单页面动作次数上限：一个开屏窗口最多点两下，多出来的定位不准 */
    private const val BUILTIN_MAX_COUNT = 2
}

/**
 * viewId 是否命中：前缀（[SkipRule.viewIds]）与关闭语义（[SkipRule.viewIdNeeds]）都满足才算。
 *
 * 抽成扩展函数是因为扫描（决定要不要点）和核验（决定要不要补刀）必须用同一套判定，
 * 两边各写一遍迟早会分叉——分叉的后果是一边认为已经跳过、另一边认为还在，然后补刀点错。
 *
 * 大小写在这里统一处理，不依赖调用方：原来约定「传进来的必须是小写」，结果调用方漏了
 * 一次就变成 `GDT_BTN_CLOSE` 匹配不上，而测试里正好用大写把它照出来了。资源名本身
 * 就带大小写，这层转换不该由每个调用点各自记得。
 *
 * @param vid viewIdResourceName，大小写不限
 */
internal fun SkipRule.viewIdHit(vid: String): Boolean {
    if (viewIds.isEmpty() || vid.isEmpty()) return false
    // 0.18.36：只认资源名本体（`id/` 之后那段），不含包名与资源类型。
    // 完整资源名是 `包名:id/条目名`，包名里带 splash / gdt_ 等片段时会把普通控件误当证据
    // （探针 com.test.splashprobe2:id/iv_close 被 splash-close-viewid 点掉，D2 回归翻红）。
    val v = vid.substringAfterLast('/').lowercase(java.util.Locale.ROOT)
    if (viewIds.none { v.contains(it.lowercase(java.util.Locale.ROOT)) }) return false
    if (viewIdNeeds.isEmpty()) return true
    return viewIdNeeds.any { v.contains(it.lowercase(java.util.Locale.ROOT)) }
}
