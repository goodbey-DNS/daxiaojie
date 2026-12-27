package com.noteatoranges.skipad

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import androidx.annotation.RequiresApi
import com.noteatoranges.skipad.capture.SnapshotCapture
import com.noteatoranges.skipad.core.ActivityScope
import com.noteatoranges.skipad.core.AutoRuleCapture
import com.noteatoranges.skipad.core.BuiltinRules
import com.noteatoranges.skipad.core.CaptureRetry
import com.noteatoranges.skipad.core.ClickPerformer
import com.noteatoranges.skipad.core.CornerGate
import com.noteatoranges.skipad.core.CornerSkipFinder
import com.noteatoranges.skipad.core.EngineTrace
import com.noteatoranges.skipad.core.GateVerdict
import com.noteatoranges.skipad.core.MatchTiming
import com.noteatoranges.skipad.core.MissHint
import com.noteatoranges.skipad.core.NodeFactsCache
import com.noteatoranges.skipad.core.NodeGates
import com.noteatoranges.skipad.core.NodeScanner
import com.noteatoranges.skipad.core.OverlayGate
import com.noteatoranges.skipad.core.PendingIdentity
import com.noteatoranges.skipad.core.PixelMatcher
import com.noteatoranges.skipad.core.PixelTuning
import com.noteatoranges.skipad.core.PixelVerify
import com.noteatoranges.skipad.core.PlainActTracker
import com.noteatoranges.skipad.core.RetryDecision
import com.noteatoranges.skipad.core.RetryWindow
import com.noteatoranges.skipad.core.RuleGate
import com.noteatoranges.skipad.core.ShapeFinder
import com.noteatoranges.skipad.core.SkipRule
import com.noteatoranges.skipad.core.SplashExtend
import com.noteatoranges.skipad.core.SwitchFreshness
import com.noteatoranges.skipad.core.TransitionDemoter
import com.noteatoranges.skipad.core.VerifyJudge
import com.noteatoranges.skipad.core.VerifyOutcome
import com.noteatoranges.skipad.db.KeywordStore
import com.noteatoranges.skipad.db.RuleStore
import com.noteatoranges.skipad.db.SkipAppRule
import com.noteatoranges.skipad.db.StatsDb
import com.noteatoranges.skipad.keepalive.KeepAlive
import com.noteatoranges.skipad.store.StatsStore
import com.noteatoranges.skipad.util.EnginePrefs
import com.noteatoranges.skipad.util.Io
import java.io.File
import java.util.concurrent.Executor
import kotlin.math.roundToInt

/**
 * 核心无障碍服务：窗口事件 → **只按用户规则**匹配 → 模拟点击。
 *
 * 0.17.0 起引擎只认从快照点选生成的规则（节点 / 结构路径 / 坐标）。内置关键字扫描
 * 与应用内弹窗关闭这两条启发式通道整体停用：它们会在聊天页、输入法窗口这类正常
 * 界面命中短文本和小控件，误点的代价远大于多跳过几个广告。
 *
 * - 点击后验证制：点击 800ms 后在**同一个 App 的**窗口里重扫，目标还在就用真实手势
 *   补刀（最多 2 次），目标消失才记一次跳过；
 * - 规则按 App 隔离：规则的 app 字段决定它只在哪一个应用里生效，跨应用一条都不用；
 * - 快照：悬浮钮 / 通知栏「抓取快照」按钮，截图+控件树落盘，点选生成规则；
 * - 诊断：TAG=DaxiaojieEngine；控件树落盘 filesDir/diag/。
 */
class SkipAccessibilityService : AccessibilityService() {

    private var userScanner: NodeScanner? = null

    /** 开屏窗口用的词表扫描器：内置默认词（可开关）+ 该 App 的命中词，带排除词 */
    private var kwScanner: NodeScanner? = null
    private var kwKey: String? = null
    private var clicker: ClickPerformer? = null
    private var lastHandleAt = 0L

    /**
     * 服务已销毁（0.18.21 审查 P1-4）。
     *
     * onDestroy 只清得掉 mainHandler 上**已排**的任务；飞行中的 takeScreenshot 回调
     * 由系统持有，销毁后照样回来——onShot → handlePixelShot → clickPoint 那条链
     * 没人拦。快照采集的重试也一样：回调里 postDelayed 新任务，销毁时清不到。
     * 所有系统回调入口先看这个标志，销毁后一律不再点击、不再排任务、不再弹 UI。
     */
    @Volatile
    internal var destroyed = false

    /** 节点属性缓存：同一次事件里多次扫描复用同一份跨进程读取结果 */
    private val factsCache = NodeFactsCache()

    /** 扫描器重建的键（规则版本 + 包名 + 页面）：换 App / 换页面都要重建，否则规则会跨页生效 */
    private var userScannerKey: String? = null

    /**
     * userScanner 是按哪个包构建的。
     *
     * 规则是 per-App 的，而 [findUserTargetInAnyWindow] 会遍历多个窗口。
     * 不看包名就拿同一份扫描器过一遍，等于把 A 应用的规则套到 B 应用的控件上——
     * 命中就点，是实打实的跨应用误点。
     */
    private var userScannerPkg: String? = null

    /**
     * 每条规则的运行态：上次动作时间与累计次数（换页面次数清零、冷却保留）。
     * 状态机本体在 [RuleGate]，服务只负责查结果与打日志。
     */
    private val ruleGate = RuleGate()

    /** 每个 App 上次执行规则时的页面，用于判断“换页” */
    private val stateActivity = HashMap<String, String>()

    /** 每个 App 上次记「未命中原因」的时间，同包 [MISS_TRACE_GAP_MS] 内不重复记 */
    private val lastMissAt = HashMap<String, Long>()

    /** 上次执行动作的窗口键（日志用）与包名（冷却判据）：同一 App 冷却期内不重复匹配 */
    private var lastSkipWindow: String? = null
    private var lastSkipPkg: String? = null
    private var lastSkipAt = 0L
    internal var lastFgPkg: String? = null

    // —— 像素规则（截图取点，0.18.12）的排程与预算 ——

    /** 上次排像素检查的时间：同 App [PIXEL_CHECK_GAP_MS] 内最多排一次 */
    private val pixelCheckAt = HashMap<String, Long>()

    /** 0.18.39：自动规则采集 / 点击的时刻（同 App 30 分钟采一次、2.5 秒点一次） */
    private val autoRuleTryAt = HashMap<String, Long>()
    private val autoRuleClickAt = HashMap<String, Long>()

    /** 0.18.51：页内自动命中时刻（同 App 60s 冷却） */
    private val pageHitAt = HashMap<String, Long>()

    /** 0.18.52：页内自动扫描节流（同 App 400ms 一次） */
    private val pageAutoScanAt = HashMap<String, Long>()

    /** 0.18.54：页内定时补扫的排程时刻（同 App 15s 一次） */
    private val pageRescanSchedAt = HashMap<String, Long>()
    /** 0.18.40：自动采集的截止时刻（不跟开屏窗口一起关，采集只截图不点击） */
    private val autoRuleUntil = HashMap<String, Long>()

    /** 截图预算窗口起点与次数：每 App 每 [PIXEL_BUDGET_WINDOW_MS] 最多 [PIXEL_BUDGET_MAX] 张 */
    private val pixelBudgetStart = HashMap<String, Long>()
    private val pixelBudgetCount = HashMap<String, Int>()

    /** 正在等截图回调；同时只允许一张（旧回调按 token 丢弃） */
    private var pixelShotInFlight = false
    private var pixelShotSeq = 0

    // —— 0.18.64：页内「遮罩弹窗」图像治理（遮罩检测 → 形状匹配点 ✕ / 返回键 → 截图核验） ——

    /** 遮罩监控的截图是否在飞行中（同一时间只允许一张） */
    private var overlayShotInFlight = false
    private var overlayShotSeq = 0

    /** 0.18.66：遮罩监控的自驱动循环——已排下一拍定时器的 App（同 App 只排一个） */
    private val overlayTickScheduled = HashSet<String>()

    /** 每个 App 上一张截图的亮度画像（遮罩判据要和「上一张还亮」比） */
    private val overlayPrev = HashMap<String, OverlayGate.Profile>()
    private val overlayPrevAt = HashMap<String, Long>()

    /** 0.18.69：上一张遮罩截图时的 Activity（换页面前后两帧差不算遮罩：转场压暗会误判） */
    private val overlayPrevAct = HashMap<String, String>()

    /** 遮罩监控上次截图时刻 / 预算（每 App [OVERLAY_BUDGET_WINDOW_MS] 最多 [OVERLAY_BUDGET_MAX] 张） */
    private val overlayShotAt = HashMap<String, Long>()
    private val overlayBudgetStart = HashMap<String, Long>()
    private val overlayBudgetCount = HashMap<String, Int>()

    /** 动作后核验失败 → 这个时刻之前不再对这个 App 动手（防循环按返回） */
    private val overlayFailUntil = HashMap<String, Long>()

    /** 已发出动作（点 ✕ / 返回键），等核验截图回来 */
    private var overlayPending: OverlayPending? = null

    private class OverlayPending(
        val pkg: String,
        val before: OverlayGate.Profile,
        val action: String,
        val at: Long,
    )

    /** 0.18.68：上次因输入法弹出跳过遮罩处理的 App（只用于日志去重） */
    private var imeSkipPkg: String? = null

    /** 像素规则未命中诊断的节流时间戳（同包 [PIXEL_MISS_TRACE_GAP_MS] 一条） */
    private val lastPixelMissAt = HashMap<String, Long>()

    /**
     * 事件路径最近一次真正扫过整树的时间（0.18.8，P2-22 轻量优化）。
     *
     * 开屏窗口里事件路径（80ms 节流）和主动扫描（每 120ms 一次）会同时驱动 scanAndAct：
     * 页面有事件时两条路把同一棵树各遍历一遍。主动扫描看到 120ms 内事件刚扫过就跳过，
     * 页面完全没有事件时主动扫描照常兜底（那是它存在的理由）。
     */
    private val lastEventScanAt = HashMap<String, Long>()

    /**
     * 上一次出现在屏幕上的包名，**包含桌面与系统界面**。
     *
     * 判断「是不是刚切到这个 App」只能用这个值：桌面在黑名单里，若用 lastFgPkg 比，
     * 从桌面点图标进来时它会仍然是旧 App，开屏窗口永远算不出来。
     */
    private var lastShownPkg: String? = null

    internal val mainHandler = Handler(Looper.getMainLooper())
    private var pending: PendingSkip? = null

    /** 内容变化事件的独立节流时间戳 */
    private var lastContentAt = 0L

    /**
     * 开屏热窗口：App 刚切到前台的头 [SPLASH_WINDOW_MS]。
     *
     * 这段时间里做两件平时不做的事：
     * - 把系统的 notificationTimeout 临时压到 50ms（平时 300ms 省电），让跳过按钮一出现
     *   就被投递过来，而不是等系统把事件合并完；
     * - 起一个主动扫描定时器，不等事件自己来。广告 SDK 的按钮出现时不一定发内容变化事件，
     *   纯事件驱动会整段漏掉——这是"按钮明明在却没有跳过"的主要来源。
     *
     * 窗口一结束就全部还原，常驻开销不变。
     */
    private var hotPkg: String? = null
    private var hotUntil = 0L
    private var hotOpenedAt = 0L
    private var hotScanCount = 0
    private var hotScanTask: Runnable? = null

    /** 热窗口扫描预算：默认 [HOT_MAX_SCANS]，窗口顺延（0.18.23）时按次补 [SplashExtend.EXTRA_SCAN_BUDGET] */
    private var hotScanBudget = HOT_MAX_SCANS

    /** 系统默认的事件合并窗口（xml 里的 300），热窗口结束后恢复成它 */
    private var baseNotifTimeout = 300L

    /**
     * 服务连接的时刻。
     *
     * 刚连上的头 [SERVICE_WARMUP_MS] 里不开热窗口：此时还不知道屏幕上停的是哪一页，
     * 把它当成"刚切进来的开屏"就是纯赌博——实测服务重启后 5 秒，微博「我的」页
     * 被当成开屏页，右上角的编辑按钮被点了。
     */
    private var connectedAt = 0L

    /**
     * 本次服务绑定是不是发生在开机 3 分钟内（重启后系统自动拉起的那一次，0.18.22）。
     *
     * 只用于 WSC 的 `prevShown == null` 情形：重启后服务在桌面/锁屏时就被绑定，lastShownPkg 一直是 null，
     * 旧规把它一律当作「不知道上家 → 不算切 App」→ 重启后首次开 App 不开热窗口、开屏不跳过（实测 4/4）。
     * 开机窗口内的绑定才把 prev==null 当作「刚从桌面切来」；平时重绑（关开无障碍/崩溃重连）仍不认。
     */
    private var boundNearBoot = false

    /**
     * 疑似误点过的页面（包名/Activity），在一段时间内不再自动动手。
     *
     * 判据见 [verifySkipOnce]：点击后目标消失了、但前台换了 App，说明点进的是广告
     * 落地页或应用商店，不是「跳过」。这种页面再试一次大概率还是点错，所以直接静默
     * 一段时间——比调参数可靠，因为它是用真实结果记账的，不是靠猜。
     */
    private val badPageUntil = HashMap<String, Long>()

    /** bad-page 日志的节流时间戳：静默期内事件密集，同一条日志一秒一次足够 */
    private val lastBadPageTrace = HashMap<String, Long>()

    /** 0.18.35：命中被闸门拦下的结论行节流（key → 上次时间） */
    private val lastBlockTrace = HashMap<String, Long>()

    /** 「事件没有包名」诊断日志的节流时间戳 */
    private var lastNoPkgTrace = 0L

    private data class PendingSkip(
        val windowKey: String,
        val pkg: String,
        val detail: String,
        var attempts: Int,
        /** 补刀上限：目标没消失才补，弹窗/路径类只补一次 */
        val maxRetry: Int = MAX_RETRY,
        /**
         * 结构路径规则的路径。
         *
         * 路径规则不在扫描器的规则集里（[RuleStore.nodeRulesAsScannerRules] 把它们排除了），
         * 核验若走 findUserTargetInAnyWindow 会永远拿不到节点，于是每次都当成「已点掉」，
         * 补刀永远不会发生。带上路径就能按路径本身复核。
         */
        val path: String? = null,
        /** 触发这次动作的规则 id：核验只看同一条规则，别把新页面上另一条规则当成「还在」 */
        val ruleId: String = "",
        /**
         * 点击发生时的页面（Activity 类名）。
         *
         * 内置规则的复核是「再扫一遍看同一个词还在不在」，而点完之后页面往往已经换掉，
         * 新页面上出现同样的字（列表项、正文）就会被误判成「目标还在」并触发补刀。
         * 记下页面，换页即视为点掉了。
         */
        val act: String = "",
        /**
         * 点击时那个控件的矩形桶键（见 [rectKeyOf]）。
         *
         * 复核内置规则时要求「同一个位置」还在，而不是「页面上还有这个词」。
         * 微博这类单 Activity 应用开屏页和主界面同名，只看 Activity 判不出换页：
         * 主界面上恰好有个「跳过」的话，会被当成按钮没点掉然后补刀——那是往正文里点。
         */
        val rectKey: String = "",
        /**
         * 点击那一刻页面上有没有广告迹象（SDK 资源名前缀 / 「广告」字样 / 倒计时数字）。
         *
         * 默认 `true` 是故意的：拿不到证据时一律按「这是广告」处理，只在**明确没有任何
         * 广告迹象**时才允许回撤这条记录。判错的方向永远是「多记一次」，不是「少记一次」。
         */
        val adEvidence: Boolean = true,
        /** 触发这次动作的规则动作：补刀必须重复原动作，返回键绝不退化成坐标点击（0.18.6，P1-5） */
        val action: String = SkipRule.ACTION_CLICK,
        /** 结构路径规则记录时的窗口 id：核验只在同一窗口里按路径复核（0.18.6，P1-4） */
        val winId: Int = 0,
        /** 点击时目标节点类名：路径核验时类名变了 = 同路径已指向别的控件 */
        val nodeCls: String = "",
    )

    /** 每个 App 最近一次"新窗口出现"的时间与前台 Activity 类名 */
    private val lastStateChangeAt = HashMap<String, Long>()

    /** 每个 App 本轮最初切进来的时刻（0.18.23 窗口顺延的封顶基准）；与 lastStateChangeAt 同步写 */
    private val splashSwitchAt = HashMap<String, Long>()

    /**
     * 桌面包名集合。
     *
     * 桌面也算「一次真正的切 App」：从桌面点图标进来时，只有前一个出现的是桌面，
     * 才能判成「刚切到这个 App」，开屏窗口才打得开。
     */
    private var homePkgs: Set<String> = emptySet()

    /**
     * 能被当成「用户切到了这个 App」的包名缓存。
     *
     * 输入法、系统权限弹窗、某些系统浮层都会发 WINDOW_STATE_CHANGED，且包名是它自己的。
     * 不筛掉的话：在聊天页弹出键盘 → lastShownPkg 变成输入法 → 键盘收起后 App 的下一
     * 个事件又被当成「刚切进来」→ 开屏窗口（词表扫描）在聊天页重开 4 秒，那正是误点的来源。
     * 判据用「有没有启动图标」：输入法和弹窗都没有，真 App 都有。
     */
    private val realAppCache = HashMap<String, Boolean>()

    private fun isRealApp(pkg: String): Boolean = realAppCache.getOrPut(pkg) {
        runCatching { packageManager.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
    }

    /**
     * 系统级开屏广告容器：没有启动图标、不属于桌面，但确实承载真实开屏广告。
     *
     * 0.17.48 实测：猎豹清理大师冷启动后，前台根节点的包名不是它自己，而是
     * `com.miui.systemAdSolution`——小米 HyperOS 把开屏交给了系统广告方案渲染。
     * dump 出来的树里是快手极速版的推广位，带 `view_skip_button`（文本「跳过 | 3」）
     * 和 `view_skip_button_nearby_top_right`，都是可点击的。
     *
     * 这个包名两条原有判据都不满足（没有 LAUNCHER，也不在 homePkgs），于是 WSC 分支
     * 整段被跳过：`lastStateChangeAt` 从不写入 → `isSplashNow` 恒为 false →
     * `scanAndAct` 在「两个扫描器都空且不在开屏窗口」处静默 return。
     * 表现为 `hot-close ... scans=0`：不是跳错，是根本没看见。
     *
     * 只收有实机节点的包名，不按厂商猜。加了之后仍然走同一套判据——热窗口只有 4 秒、
     * 要求真的从别的包切过来、命中后照样核验，不会因为这个豁免放宽任何一道闸。
     */
    private val SYSTEM_AD_GATEWAYS = setOf(
        "com.miui.systemAdSolution",
    )

    /** 这个包名能不能代表「用户此刻在前台一个真正的应用里」 */
    private fun countsAsForeground(pkg: String): Boolean =
        pkg in homePkgs || pkg in SYSTEM_AD_GATEWAYS || isRealApp(pkg)

    /**
     * 预热期内仍允许开窗的对象：只有系统广告容器。
     *
     * 预热期防的是「服务刚连上，屏幕上停着一张正常页面，词表把正文里的『跳过』当成按钮点掉」
     * （0.17.33 实测：关开无障碍后停在微博「我的」页，3 秒后词表命中一次并点了下去）。
     * 容器包（[SYSTEM_AD_GATEWAYS]）页面上只有开屏广告本身，可点的只有
     * `view_skip_button_nearby_top_right` 这类具名控件，不存在正文误伤面。
     *
     * 2026-11-03 实测：服务重连后 20 秒内冷启动猎豹，容器广告一定漏跳
     * （`wsc ... fresh=false`，全程零扫描）。所以只对这类包破例，其余一律照旧。
     */
    private fun warmupExempt(pkg: String): Boolean = pkg in SYSTEM_AD_GATEWAYS

    /**
     * 本轮开屏已经点掉的时间点。
     *
     * 开屏都是立刻出现，点掉就该立即收手：不等满 [SPLASH_WINDOW_MS]，主界面零暴露。
     * 下一次真的切到这个 App 时 `lastStateChangeAt` 会刷新成更大的值，窗口自动重开，
     * 所以这里不需要清理。
     */
    private val splashClosedAt = HashMap<String, Long>()

    /**
     * 上一次点击成功的时间与当时所在的 Activity，用于「同包续窗」。
     *
     * 0.17.53 实测：360 清理大师是两段开屏——`SplashActivity` 之后紧跟
     * `SplashRecommendActivity`，同一个包里。第一段点掉后 `splashClosedAt` 立刻生效，
     * 第二段出现时窗口已经关了，而 `freshSwitch` 要求「上一个包里不是自己」，
     * 同包换页拿不到新窗口，于是整段不被处理。用户看到的就是「跳过之后马上又是广告」。
     *
     * 这两个值只用来回答一个问题：**这次换页是不是发生在刚点完 6 秒之内、且换了 Activity**。
     * 是就续窗一次，然后立刻作废，不会变成连续点击。
     */
    private val lastHitAt = HashMap<String, Long>()
    private val lastHitAct = HashMap<String, String>()

    /** 本轮已经续过窗的包。真切换到这个 App 时清掉，见 [onAppSwitched]。 */
    private val retriedAfterHit = HashMap<String, Boolean>()

    /**
     * 「上一条是不是过渡页记录」（design.md 第 18 条）。
     *
     * **只在 [Io] 单线程里读写**，主线程不碰——主线程只把 `adEvidence` 随 PendingSkip 传下来。
     * 判定逻辑本身在 [TransitionDemoter]，这里只负责按包名持久化。
     */
    private val demoter = TransitionDemoter(TRANSITION_DEMOTE_MS)

    /**
     * 续窗落到了哪个页面（design.md 第 21 条）。
     *
     * 主线程读写；判定与计数在 [PlainActTracker]。命中时 [PlainActTracker.forget] 作废。
     */
    private val retryAct = HashMap<String, String>()
    private val plainTracker = PlainActTracker(PLAIN_ACT_HITS)

    /** 本轮热窗口里点掉了几次（续窗轮结束时用来区分「扫了没命中」和「点完收手」） */
    private var hotHitCount = 0

    /**
     * 本轮热窗口里扫到过页面级广告迹象（0.18.25，见 [treeHasAdEvidence]）：
     * 窗口关闭时一次没命中且它为真 → 记一条「漏跳回执」供首页提示（[MissHint]）。
     */
    private var hotAdEvidence = false

    /**
     * 0.18.62：回执/自动快照只认的「强证据」。
     *
     * 豆包输入法实测：冷启进的是设置页（inAppPage=true），页里一个「已关闭」+ 数字让
     * treeHasAdEvidence 判 ad=true → 记 splash-miss 并占快照额度。现在 adEv 只有在
     * 「页面不像主界面」（!inAppPage）时才记回执/快照；hotAdEvidence 本身不变（evAllow 仍用）。
     */
    private var hotMissEvidence = false

    /**
     * 0.18.63：本轮热窗口内是否扫到过带文字的页面（App 自己的业务页）。
     *
     * sweep62 实测残留：小米社区 / 去哪儿 / 大众点评 冷启后已进到自己的首页或登录页
     * （扫到「消息」「登录/注册」等文字），随后 1~4 个节点的登录加载页过 bare → 截图
     * mean 21..244 → 被当证据记 splash-miss（5 次全是这种误判，页面里没有开屏广告）。
     * 裸页截图证据只对「整轮热窗都没见过文字」的无文字开屏页成立；见过文字后不再当漏跳证据。
     */
    private var hotSawText = false

    /** 0.18.61：本轮热窗口里 bare 证据是否已经截过一帧确认（每窗口最多一次，防反复截图） */
    private var bareShotPkg: String? = null

    /** 每个 App 上一次记录的开屏窗口状态：只在翻转时打日志，避免每个事件刷屏 */
    private val splashState = HashMap<String, Boolean>()

    /**
     * 每个 App 上次由「内容变化兜底」打开开屏窗的时刻。
     *
     * 兜底路径靠「事件包名 != 上一次出现在屏幕上的包」判切 App，而内容变化事件比
     * 窗口切换事件来得早、来得密：只要 lastShownPkg 因为任何原因滞后一拍，App 内
     * 换页（点搜索框、弹面板）就会被当成「又切进来了」，开屏窗重开 4 秒——词表就在
     * 非开屏页面上跑了一遍。这里加一个分钟级闹钟，同样的漏只补一次。
     */
    private val splashFallbackAt = HashMap<String, Long>()
    internal val lastActivityClass = HashMap<String, String>()

    /** 本页面已点过的控件矩形（分桶后的键），换页面清空。见 [clickNodeOnce] */
    private val clickedRects = HashSet<String>()

    /**
     * 0.18.29：时序闸门的「第一次看到」时刻（key = 规则闸键|矩形键，见 [MatchTiming]）。
     * 只在规则的 matchDelayMs / matchTimeMs 非 0 时写入；换 App 清空。
     */
    private val matchFirstSeen = HashMap<String, Long>()

    internal val mainExecutor = Executor { mainHandler.post(it) }

    /** 快照采集子系统（0.18.19 拆出，见 capture/SnapshotCapture.kt；行为与拆分前一致） */
    private val snapshotCapture = SnapshotCapture(this)

    override fun onServiceConnected() {
        super.onServiceConnected()
        // 落盘日志要在任何 trace 之前就绪，否则服务起来头几条记录只进内存，
        // 而内存记录恰恰是最容易被 dump 踢掉的那一份
        EngineTrace.init(this)
        // 连接留痕：装了新包之后服务是否真的起来了，只能靠这一行判断
        val ver = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull()
        // 连接记录单独留档：常规滚动日志容纳不下，而「什么时候重连过」是排查预热期漏跳的唯一线索
        EngineTrace.addConnect("service-connected $ver")
        // 0.18.47：一次性清掉旧的自动点（0.18.47 之前采的可能是白屏误采）
        runCatching { EnginePrefs.clearLegacyAutoPointsOnce(this) }
        clicker = ClickPerformer(this)
        connectedAt = SystemClock.elapsedRealtime()
        boundNearBoot = SwitchFreshness.boundNearBoot(connectedAt)
        // 记住 xml 里的合并窗口，热窗口结束后按这个值还原。读不到就按 300 算
        runCatching { serviceInfo?.notificationTimeout }.getOrNull()
            ?.takeIf { it > 0 }
            ?.let { baseNotifTimeout = it }
        homePkgs = findHomePackages()
        blacklist = PACKAGE_BLACKLIST + homePkgs
        KeepAlive.scheduleJob(this)
        StatsStore.logEvent(this, getString(R.string.ka_log_connected))
        KeepAlive.markConnected(this)
        // 能连上就说明用户此刻是「开着」的：清掉手动关闭标记，之后的崩溃仍可自动复活
        KeepAlive.clearManualOff(this)
        snapshotCapture.postNotification()
        inst = this
        // 服务重启后（换包、重新绑定）先补一次前台包名，不然要等到下一次切页事件才有值。
        // 目标 App 禁了无障碍读不到窗口时，降级抓取就靠这个值认 App。
        // lastShownPkg 也必须一起补：它决定下一个 WSC 算不算「刚切进来」。
        // 桌面不能拿来当"上一个 App"：服务重绑那一瞬 rootInActiveWindow 读到的常是
        // 桌面窗口，补成桌面之后，微博的下一个 WSC 就成了"从桌面切过来"，
        // 开屏窗口直接在用户正在看的「我的」页上打开（0.17.33 实测踩到，见 CHANGELOG）。
        runCatching { rootInActiveWindow?.packageName?.toString() }
            .getOrNull()
            ?.takeIf { it != packageName && it != SYSTEM_UI_PKG && it !in homePkgs }
            ?.let {
                lastFgPkg = it
                if (lastShownPkg == null) lastShownPkg = it
            }
        if (com.noteatoranges.skipad.util.CaptureBubble.isEnabled(this)) {
            com.noteatoranges.skipad.util.CaptureBubble.apply(this)
            com.noteatoranges.skipad.util.CaptureBubble.onClick = { bubbleClicked() }
        }
        snapshotCapture.register()
    }

    /**
     * 桌面包名：**只取默认桌面**，不能取所有声明 CATEGORY_HOME 的应用。
     *
     * AOSP 的 `com.android.settings.FallbackHome` 也声明了 CATEGORY_HOME（系统无桌面时的
     * 兜底桌面），用 queryIntentActivities 会把整个「设置」拉进黑名单——设置里所有规则
     * 从此一条都不生效，而且完全静默。0.17.x 排查链路断点就是踩在这里。
     */
    private fun findHomePackages(): Set<String> = try {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val def = packageManager.resolveActivity(home, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        val p = def?.activityInfo?.packageName
        if (p.isNullOrBlank()) emptySet() else setOf(p)
    } catch (e: Exception) {
        emptySet()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        traceI("service-unbind")
        val appContext = applicationContext
        Thread {
            SystemClock.sleep(UNBIND_RECOVER_DELAY_MS)
            // 延迟之后再看一次设置，区分三种「解绑」：
            //   包刚更新过 → 覆盖安装也会清掉设置，那不是用户的意愿，交给原逻辑恢复；
            //   设置里已经没有本服务 → 用户刚在系统设置里关掉的，按他的意愿不再复活；
            //   设置里还开着 → 系统把我们摘了（崩溃 / 重绑），按原逻辑尝试恢复。
            // 必须在延迟后读：解绑瞬间设置可能还没写完，早读会把「用户手动关」误判成「系统摘了」。
            val justUpdated = runCatching {
                val pi = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
                System.currentTimeMillis() - pi.lastUpdateTime < UPDATE_GRACE_MS
            }.getOrDefault(false)
            if (!justUpdated && !KeepAlive.isEnabledInSettings(appContext)) {
                KeepAlive.markManualOff(appContext)
                StatsStore.logEvent(appContext, appContext.getString(R.string.ka_log_manual_off))
            } else {
                KeepAlive.checkAndRecover(appContext)
            }
        }.start()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        // 0.18.21（审查 P1-4）：先立销毁标志——飞行中的系统回调（截图/重试）回来
        // 时靠它不再执行任何动作；再摘静态回调与已排任务。
        destroyed = true
        // 0.18.7（codex 审查 P2-21）：先摘掉所有延迟回调与静态回调，服务销毁后不再执行
        // 任何动作（bubbleClicked 恢复 / verifySkip 重试 / 像素核验等都挂在 mainHandler）
        runCatching { mainHandler.removeCallbacksAndMessages(null) }
        com.noteatoranges.skipad.util.CaptureBubble.onClick = null
        // 点击执行器一并置空：handlePixelShot 里 clicker?.clickPoint 的调用点
        // 在标志检查之外再加一层实空（双保险）
        clicker = null
        // 热窗口没走完就被销毁（换包、手动关开关）：把合并窗口还原，别把 50ms 留给下一次
        runCatching { exitHotWindow(SystemClock.elapsedRealtime()) }
        // 记账攒在内存里，服务被杀就丢了：退出前补一次落盘
        runCatching { RuleStore.flushHits(this) }
        com.noteatoranges.skipad.util.CaptureBubble.hide(this)
        inst = null
        // 注销抓取广播 + 撤掉常驻通知（0.18.19 挪进 SnapshotCapture）
        snapshotCapture.unregister()
    }

    /** 悬浮钮点击：隐藏圆钮 → 广播抓取（服务同应用接收）→ 弹回 */
    fun bubbleClicked() {
        // 点击这一刻前台还是目标 App，先把包名抓下来：
        // 有些应用（货拉拉企业版）禁了无障碍遍历——窗口树读不到、连事件也不发，
        // 但 rootInActiveWindow 的包名往往还在，这是降级截图唯一的包名来源
        runCatching { rootInActiveWindow?.packageName?.toString() }
            .getOrNull()
            ?.takeIf { it != packageName && it != SYSTEM_UI_PKG }
            ?.let { lastFgPkg = it }
        com.noteatoranges.skipad.util.CaptureBubble.hide(this)
        // 250ms 在部分 ROM 上不够：圆钮移除后焦点/窗口列表还在变，取到的树是空的
        mainHandler.postDelayed({
            if (inst == null) return@postDelayed
            try {
                sendBroadcast(Intent(snapshotCapture.action).setPackage(packageName))
            } catch (t: Throwable) {
                traceW("snapshot-broadcast-fail", t)
            }
        }, BUBBLE_HIDE_DELAY_MS)
        mainHandler.postDelayed({
            if (inst == null) return@postDelayed
            // 悬浮窗可能被系统拒绝（权限被收回、窗口数超限），抛出来会带走进程
            try {
                if (com.noteatoranges.skipad.util.CaptureBubble.isEnabled(this)) {
                    com.noteatoranges.skipad.util.CaptureBubble.apply(this)
                    com.noteatoranges.skipad.util.CaptureBubble.onClick = { bubbleClicked() }
                }
            } catch (t: Throwable) {
                traceW("bubble-restore-fail", t)
            }
            // 3000ms 而不是 1500ms：takeScreenshot 是异步的，系统真正抓帧的时刻
            // 可能晚于调用几百毫秒。2026-11-03 实测，1500ms 恢复时截图还没抓完，
            // 抓到的帧里带着刚弹回来的绿色圆钮，用户只能对着带球的原图点选
        }, 3000)
    }

    // ———————— 日志：logcat + 进程内痕迹 ————————
    //
    // 每个决策点都要留两处痕：logcat 给连着电脑的时候看，EngineTrace 给
    // 「手机上出问题、没电脑」的时候看。少了后者，日志缓冲被 ROM 关掉的机型
    // （adb logcat 读出 0 字节）上就完全无法回答「刚才为什么不跳」。

    private fun traceV(msg: String) {
        EngineTrace.add(msg)
        Log.v(TAG, msg)
    }

    internal fun traceD(msg: String) {
        EngineTrace.add(msg)
        Log.d(TAG, msg)
    }

    /**
     * 0.18.35：命中被闸门拦下的结论行（同一键 [BLOCK_TRACE_GAP_MS] 内只记一条）。
     *
     * 热窗口里事件 + 主动扫描会把同一条 gate-cd / cooldown 刷几十遍，不节流会把
     * 400 行的结论日志冲掉；诊断页只需要知道「为什么没点」。
     */
    private fun blockedTrace(key: String, now: Long, msg: String, gapMs: Long = BLOCK_TRACE_GAP_MS) {
        val last = lastBlockTrace[key] ?: 0L
        if (last > 0L && now - last < gapMs) return
        if (lastBlockTrace.size > 200) lastBlockTrace.clear()
        lastBlockTrace[key] = now
        traceD(msg)
    }

    // ———————— 规则记账 ————————

    /** 记账已排队，避免一次跳转连开多个延迟任务 */
    private var hitFlushScheduled = false

    /**
     * 记一次「这条规则真的点掉了东西」。
     *
     * 只记用户规则：内置规则是引擎自己的一部分，用户无法也不需要去维护它，
     * 给它记账只会把「已 90 天未命中」的噪音堆进列表。
     *
     * 证据记的是命中节点当时的形态（类名 + 尺寸 + 原文），用来事后区分
     * 「点对了关闭钮」和「点到了一段含关键字的正文」——后者在记账里长一个样，
     * 只有看形状才分得出来。
     */
    private fun recordRuleHit(rule: SkipRule, node: AccessibilityNodeInfo) {
        if (!rule.id.startsWith("user")) return
        // 复用本轮的节点属性缓存：这里读 text/class/bounds 是一次跨进程往返，
        // 扫描时已经读过一遍，再读一遍纯属浪费
        val f = runCatching { factsCache.of(node) }.getOrNull() ?: return
        val label = f.label ?: ""
        val cls = f.cls.substringAfterLast('.')
        val evidence = "$cls ${f.rect.width()}x${f.rect.height()} 「${label.take(24)}」"
        RuleStore.noteHit(rule.id.substringAfter(':'), evidence)
        scheduleHitFlush()
    }

    /** 记账已排队，避免一次跳转连开多个延迟任务 */
    private fun scheduleHitFlush() {
        if (hitFlushScheduled) return
        hitFlushScheduled = true
        // 延迟合并：一次跳转会连来好几个事件，每条都写盘等于每次开屏都序列化一遍规则表
        mainHandler.postDelayed({
            hitFlushScheduled = false
            runCatching { RuleStore.flushHits(this@SkipAccessibilityService) }
        }, HIT_FLUSH_DELAY_MS)
    }

    /**
     * 未命中原因落痕。
     *
     * 以前只在 verbose 下记 `scan ... reject=...`，而 verbose 默认关着——
     * 于是「规则为什么没生效」这个问题在真机上永远没有答案。
     * 现在只要有明确拒绝理由就记一条，同包 3 秒最多一条，防止信息流里刷屏。
     */
    private fun traceMiss(pkg: String, dbg: String?) {
        if (dbg == null) return
        if (!dbg.contains("reject=") && !dbg.contains("EXCLUDE")) return
        val now = SystemClock.elapsedRealtime()
        if (now - (lastMissAt[pkg] ?: 0L) < MISS_TRACE_GAP_MS) return
        lastMissAt[pkg] = now
        traceD("miss $pkg $dbg")
    }

    internal fun traceI(msg: String) {
        EngineTrace.add(msg)
        Log.i(TAG, msg)
    }

    internal fun traceW(msg: String, t: Throwable? = null) {
        EngineTrace.add(if (t == null) msg else "$msg :: ${t.javaClass.simpleName}: ${t.message}")
        Log.w(TAG, msg, t)
    }

    /** 1dp 对应的像素，锚点偏移用 */
    private fun dp(v: Int): Float = v * resources.displayMetrics.density

    private fun dpF(v: Float): Float = v * resources.displayMetrics.density

    /**
     * 真实屏幕像素（含状态栏 / 导航栏）。
     *
     * dispatchGesture 的坐标和全屏截图用的都是这套空间；`displayMetrics` 给的是
     * 应用可用区域（1220x2453，少一条导航栏）。dp 点是按「屏幕中心」存的，
     * 用 displayMetrics 算中心会让所有坐标规则系统性上飘 129px（≈47dp）。
     */
    internal fun realScreenPx(): Pair<Int, Int> = try {
        val wm = getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.currentWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val dm = android.util.DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels to dm.heightPixels
        }
    } catch (e: Exception) {
        resources.displayMetrics.widthPixels to resources.displayMetrics.heightPixels
    }

    /**
     * 规则闸门：冷却与次数上限的「检查」部分（0.18.6 拆成检查 / 记账两步）。
     *
     * 以前检查通过就立刻记账（lastAt / count++）：广告证据检查、ACTION_NONE、重复点击
     * 判断、实际点击失败（节点失效 / 手势失败）都会白白消耗次数与冷却；页内规则
     * maxCount=1，一次失败就把当前页面永久拦住（codex 审查 P1-8）。
     * 现在只有动作真的成功后才调用 [commitGate] 记账。
     *
     * 误点的代价远大于漏跳，所以检查必须在动作之前。
     */
    private fun gate(key: String, cooldownMs: Long, maxCount: Int, now: Long): Boolean =
        when (ruleGate.check(key, cooldownMs, maxCount, now)) {
            GateVerdict.OK -> true
            GateVerdict.MAXED -> {
                blockedTrace("gate-max|$key", now, "gate-max $key ${ruleGate.countOf(key)}/$maxCount")
                false
            }
            GateVerdict.COOLDOWN -> {
                blockedTrace("gate-cd|$key", now, "gate-cd $key ${now - ruleGate.lastAtOf(key)}ms/${cooldownMs}ms")
                false
            }
            GateVerdict.COOLDOWN -> {
                blockedTrace("gate-cd|$key", now, "gate-cd $key ${now - ruleGate.lastAtOf(key)}ms/${cooldownMs}ms")
                false
            }
        }

    /** 动作成功后记账：更新冷却时间并累计次数（与 [gate] 配对） */
    private fun commitGate(key: String, now: Long) {
        ruleGate.commit(key, now)
    }

    /** 节点的去重键：按矩形分 8px 桶。坐标抖动 1~2px 不会产生新键 */
    private fun rectKeyOf(node: AccessibilityNodeInfo): String {
        val r = Rect()
        node.getBoundsInScreen(r)
        return "${r.left / RECT_BUCKET_PX}|${r.top / RECT_BUCKET_PX}|" +
            "${r.right / RECT_BUCKET_PX}|${r.bottom / RECT_BUCKET_PX}"
    }

    /**
     * 同一个控件位置在本页面里只点一次。
     *
     * [gate] 的冷却按「规则」记账，可两条不同规则（内置 + 用户自建、开屏通道 + 弹窗通道）
     * 命中同一个控件时会各点一次；第二下落在已经跳转后的页面上，就是实打实的误点。
     * 这里按实际矩形再兜一层。矩形分桶是因为无障碍的 bounds 在相邻两帧间会有 1~2px 抖动，
     * 精确相等去不掉重复。
     *
     * 只管按节点点击；坐标规则的重试是故意连点，不走这里。
     */
    private fun clickNodeOnce(node: AccessibilityNodeInfo): Boolean {
        val key = rectKeyOf(node)
        if (key in clickedRects) {
            blockedTrace("click-dup|$key", SystemClock.elapsedRealtime(), "click-dup $key")
            return false
        }
        val ok = clicker?.click(node) == true
        // 只在真正点出去之后才记：点失败（节点失效等）还应该允许下次再试
        if (ok) clickedRects.add(key)
        return ok
    }

    /**
     * 真的切到某个 App：新的一轮开始。
     *
     * [onPageChanged] 按 Activity 判换页，单 Activity 应用（开屏和主界面同一个类名）
     * 第二次冷启动时判不出来，点击记录会一直留着。这里按「切 App」再清一次。
     * 只归零次数、不动冷却时间——切出去看一眼通知栏再回来，不该立刻又获得一次点击机会。
     */
    private fun onAppSwitched(pkg: String) {
        clickedRects.clear()
        matchFirstSeen.clear()
        resetRetryState(pkg)
        ruleGate.resetCounts("$pkg|")
        // 0.18.64：换 App 后上一张截图的亮度画像不能再当基线（遮罩判据要同 App 的「上一张」）
        overlayPrev.remove(pkg)
        overlayPrevAt.remove(pkg)
        overlayPending = null
        // 0.18.34：跨轮清掉上一轮的页面名。首条 WSC 不带真实类名时（MIUI 首窗常报 FrameLayout）
        // 之前会沿用上一轮 Activity：actSplashLike 翻案、页面限定规则、快照 act 归属都可能取错。
        // 清掉后此时页面名未知：页面限定规则按源码口径「不知道在哪个页面就不动」。
        lastActivityClass.remove(pkg)
        stateActivity.remove(pkg)
    }

    /**
     * 新的一轮开始：续窗凭据与「已续过」标记全部作废。
     *
     * **两个入口都要调**。0.17.53 只在 [onAppSwitched]（WSC 的 freshSwitch 分支）里清，
     * 而 360 清理大师冷启动走的是 [handleEvent] 里的 `wcc-switch` 兜底路径，不经过那里。
     * 实测后果：上一轮的 `retried=true` 残留到下一轮，日志里是
     * `retry-check new=SplashActivity lastHit= age=-1 retried=true`，
     * 这一轮即使出现第二段广告也永远不会续窗。
     */
    private fun resetRetryState(pkg: String) {
        retriedAfterHit.remove(pkg)
        lastHitAt.remove(pkg)
        lastHitAct.remove(pkg)
        retryAct.remove(pkg)
    }

    /**
     * 点击成功后，若同一个包里换了 Activity 且发生在 [RETRY_AFTER_HIT_MS] 内，续开一次开屏窗口。
     *
     * 0.17.53 实测的形态：360 清理大师 `SplashActivity` 点掉之后紧跟
     * `SplashRecommendActivity`，同一个包。第一段点击时 `splashClosedAt` 立刻生效，
     * 第二段出现时窗口已关；而 `freshSwitch` 要求「上一屏不是自己」，同包换页拿不到新窗口，
     * 于是第二段整个不在射程内——用户看到的正是「跳过之后马上又是广告」。
     *
     * 只续一次：续完立刻把凭据删掉。广告页之间来回跳不会变成连点。
     * 续窗后照常走面积/位置/文本长度/核验全部闸门，主界面上没有「跳过」字样时
     * 扫满四秒也只是 no-match。
     */
    private fun maybeReopenAfterHit(pkg: String, newAct: String) {
        // 0.17.57 诊断：0.17.56 在真实 360 上点击成功、第二段也出现了，却没有续窗，
        // 日志里一条都没有。三个提前 return 的条件必须能看见是哪一个挡的。
        // 只在这个包确实点过（有 lastHitAt 或已续过）时才打，否则每次 WSC 都会刷一行。
        val hitAt = lastHitAt[pkg]
        val retried = retriedAfterHit[pkg] == true
        if (hitAt == null && !retried) return
        val now = SystemClock.elapsedRealtime()
        val hitAct = lastHitAct[pkg].orEmpty()
        traceV(
            "retry-check $pkg new=${newAct.substringAfterLast('.')}" +
                " lastHit=${hitAct.substringAfterLast('.')}" +
                " age=${hitAt?.let { now - it } ?: -1} retried=${retriedAfterHit[pkg]}"
        )
        // 判定表在 [RetryWindow.decide]（0.18.10 抽出，JVM 单测覆盖）：
        // 一轮只续一次；续窗只给类名像开屏/广告/启动页的新 Activity（0.18.7，S1 误点修复）。
        val decision = RetryWindow.decide(
            hitAt = hitAt,
            hitAct = hitAct,
            retried = retried,
            newAct = newAct,
            now = now,
            maxGapMs = RETRY_AFTER_HIT_MS,
            blacklisted = pkg in blacklist,
            plainPage = plainTracker.isPlain(pkg, newAct),
        )
        when (decision) {
            RetryDecision.NONE, RetryDecision.NO_HIT,
            RetryDecision.RETRIED, RetryDecision.SAME_PAGE -> return
            RetryDecision.EXPIRED -> {
                lastHitAt.remove(pkg)
                lastHitAct.remove(pkg)
                return
            }
            RetryDecision.UNKNOWN_PAGE -> {
                // 0.18.33：WSC 没带可用 Activity 类名（空 / 控件类名）时凭据留着，
                // 等下一次带类名的 WSC 再判（不删 lastHitAt/lastHitAct）
                traceV("retry-hold-unknown $pkg cls=${newAct.take(40)} 等下一次带类名的 WSC")
                return
            }
            RetryDecision.NOT_SPLASH -> {
                traceV("retry-skip-not-splash $pkg act=${newAct.substringAfterLast('.')}")
                lastHitAt.remove(pkg)
                lastHitAct.remove(pkg)
                return
            }
            RetryDecision.BLACKLISTED -> {
                lastHitAt.remove(pkg)
                lastHitAct.remove(pkg)
                return
            }
            // design.md 第 21 条：主界面白扫。某个页面连着两次续上来都一次没命中，就不再为它
            // 开续窗。门槛取「连续两次」而不是一次，是因为第二段广告实测 493–1400ms 才出现，
            // 偶发一次没填充不该被判成空窗；命中过就立刻作废（见 scanAndAct 命中分支）
            RetryDecision.PLAIN_PAGE -> {
                traceV("retry-skip-plain $pkg act=${newAct.substringAfterLast('.')}")
                lastHitAt.remove(pkg)
                lastHitAct.remove(pkg)
                return
            }
            RetryDecision.REOPEN -> {
                lastHitAt.remove(pkg)
                lastHitAct.remove(pkg)
                retriedAfterHit[pkg] = true
                retryAct[pkg] = newAct
                splashClosedAt.remove(pkg)
                lastStateChangeAt[pkg] = now
                splashSwitchAt[pkg] = now
                splashState[pkg] = false          // 让下面的状态翻转日志能打出 open
                // 清掉本包所有规则的冷却与计数。
                //
                // `onPageChanged` 是故意保留冷却的（同页连点会重复打同一个按钮），
                // 但续窗面对的是**另一个页面**，冷却留着等于续了个空窗：
                // 受控 App 实测第 1 段点击后 `splash-common-text` 还在冷却，第 2 段整个
                // 停在 `cooldown ... 502ms` 里一次都没命中，直到冷却结束才点到第 3 段。
                ruleGate.resetAll("$pkg|")
                // 还有一层冷却不在这张表里：scanAndAct 开头的「同 App 冷却」用的是
                // lastSkipPkg + lastSkipAt（COOLDOWN_MS = 4000ms）。只清规则冷却的话，
                // 续窗一开就立刻撞上它，日志里是 `cooldown <pkg> 501ms`，整个第二段照样点不动。
                //
                // 只解绑包名、不动 lastSkipAt：后者还被 [landedOnAdPage] 用来判断
                // 「点击后 3 秒内有没有出现下载类 CTA」，清成 0 会让那段判据直接失效。
                lastSkipPkg = null
                enterHotWindow(pkg)
                traceV(
                    "retry-window $pkg act=${newAct.substringAfterLast('.')}" +
                        " after=${hitAt?.let { now - it } ?: 0}ms"
                )
            }
        }
    }

    /** 换 App / 换页面：清节点属性缓存与规则计数，并强制重建扫描器 */
    private fun onPageChanged(pkg: String, activity: String) {
        if (stateActivity[pkg] == activity) return
        stateActivity[pkg] = activity
        factsCache.clear()
        val prefix = "$pkg|"
        // 换页面只把次数上限归零，**冷却时间必须留着**：点击后页面往往会跳到下一屏，
        // 那里若还有同一个词（App 名、标题），清掉冷却就会紧接着点第二下
        ruleGate.resetCounts(prefix)
        userScannerKey = null
        // 同页面重复 WSC 会在上面 early return，这里清空只在真的换页面时发生
        clickedRects.clear()
        // 0.18.29：换了页面，时序闸门的「第一次看到」也从这一页重新起算
        matchFirstSeen.clear()
    }

    internal fun bubbleToast(msg: String) {
        mainHandler.post { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
    }

    override fun onInterrupt() {}

    /**
     * 单次事件里的任何异常都不许把服务打死。
     *
     * 服务一崩，系统就把它记进 `crashed services` 并不再重新绑定，除非用户手动关开无障碍
     * 开关；期间通知还挂在栏里，点它毫无反应（0.17.12 在淘宝页就是这个现象）。漏跳一个
     * 广告无所谓，服务死掉是整条链路停摆。
     */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        try {
            // 排障用：部分 ROM / 应用会发出 packageName 为空的无障碍事件。这类事件在
            // handleEvent 里两个分支都进不去（都要求 ep != null），表现是「这个 App
            // 完全不跳」，而且日志里一条都没有——分不清是事件没来，还是来了没包名。
            // 只在 pkg 为空时记一行，一秒最多一次。
            if (event.packageName == null) {
                val nowNoPkg = SystemClock.elapsedRealtime()
                if (nowNoPkg - lastNoPkgTrace > 1000) {
                    lastNoPkgTrace = nowNoPkg
                    traceV("ev-nopkg type=${event.eventType} cls=${event.className}")
                }
            }
            handleEvent(event)
        } catch (t: Throwable) {
            traceW("event-fail type=${event.eventType} pkg=${event.packageName}", t)
        }
    }

    private fun handleEvent(event: AccessibilityEvent) {
        val type = event.eventType

        // —— 坐标点按调度（必须最先做）：冷启动切换瞬间 rootInActiveWindow 往往还是
        //    旧窗口/桌面，root 包名判定会误入黑名单分支；这里用 event.packageName（准）。
        //    此路径只写 map，零开销，不做时间节流（切换事件常在 4ms 内连发）——
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val ep = event.packageName?.toString()
            // countsAsForeground：输入法 / 系统权限弹窗的窗口事件不算「切到某个 App」
            if (ep != null && ep != packageName && countsAsForeground(ep)) {
                if (lastStateChangeAt.size > 50) lastStateChangeAt.clear()
                val prevShown = lastShownPkg
                // 预热期内不认任何「切 App」。
                //
                // 只拦 enterHotWindow 是不够的：这条路径会先写 lastStateChangeAt，
                // 而 isSplashNow 只看那个时间戳。热窗口被挡下了，开屏窗口（词表扫描）
                // 照常开着 4 秒。0.17.33 实测：关开无障碍后停在微博「我的」页，
                // 服务重连 3 秒后词表在这张正常页面上命中了一次「跳过」并点了下去。
                // 预热期内只更新 lastShownPkg、不开任何窗口，20 秒后判据才可信。
                val warmingUp = SystemClock.elapsedRealtime() - connectedAt < SERVICE_WARMUP_MS
                // 0.18.37：上一个窗口是桌面 = 从桌面冷启动这个 App，预热期内也放行
                val prevIsHome = prevShown != null && prevShown in homePkgs
                // 「切到这个 App」：前一个出现在屏幕上的是**已知的**别的包（含桌面）才算。
                // 0.18.22：重启后服务在桌面/锁屏时绑定，prev 一直是 null → 开机窗口内这次绑定把 prev==null
                // 当作「刚从桌面切来」；平时重绑不放开（见 [SwitchFreshness]）。
                val freshSwitch = SwitchFreshness.isFreshSwitch(
                    prevShown = prevShown,
                    ep = ep,
                    boundNearBoot = boundNearBoot,
                    warmingUp = warmingUp,
                    warmupExempt = warmupExempt(ep),
                    prevIsHome = prevIsHome,
                )
                lastShownPkg = ep
                traceV("wsc $ep prev=$prevShown fresh=$freshSwitch cls=${event.className}")
                // 开屏窗口只从「真的切到这个 App 的那一刻」起算：开屏页跳主界面会再来一个
                // WSC，若每次都刷新，主界面前 6 秒也会被当成开屏——那正是误点的来源
                if (freshSwitch) {
                    val switchAt = SystemClock.elapsedRealtime()
                    lastStateChangeAt[ep] = switchAt
                    splashSwitchAt[ep] = switchAt
                    // 真的切到这个 App = 新的一轮：清掉「本页已点过」的矩形记录。
                    // 不清的话，微博、淘宝这类单 Activity 应用第二次冷启动时开屏页
                    // 还是同一个 Activity，onPageChanged 会提前返回，记录一直留着，
                    // 那个跳过按钮会被当成重复点击直接放过——服务不重启就永远点不动
                    onAppSwitched(ep)
                    // 桌面/系统界面不进热窗口：它们没有开屏广告，但右上角全是图标，
                    // 进了热窗口就会被主动扫描当"跳过按钮"点掉——实测点中了桌面上的大小姐图标
                    if (ep !in blacklist) enterHotWindow(ep, fromHome = prevIsHome)
                } else if (prevShown != ep) {
                    // 0.18.35：切 App 被拦住也留一条结论行（以前只有 traceV 的 wsc 行，
                    // 诊断页看不到「为什么这次没开窗」）。同一 App 同原因 2 秒一条。
                    val why = when {
                        warmingUp && !warmupExempt(ep) -> "warmup"
                        prevShown == null -> "prev-unknown"
                        else -> null
                    }
                    if (why != null) {
                        blockedTrace(
                            "switch-blocked|$ep|$why",
                            SystemClock.elapsedRealtime(),
                            "switch-blocked $ep reason=$why prev=${prevShown ?: "null"}",
                        )
                    }
                } else if (prevShown != ep) {
                    // 0.18.35：切 App 被拦住也留一条结论行（以前只有 traceV 的 wsc 行，
                    // 诊断页看不到「为什么这次没开窗」）。同一 App 同原因 2 秒一条。
                    val why = when {
                        warmingUp && !warmupExempt(ep) -> "warmup"
                        prevShown == null -> "prev-unknown"
                        else -> null
                    }
                    if (why != null) {
                        blockedTrace(
                            "switch-blocked|$ep|$why",
                            SystemClock.elapsedRealtime(),
                            "switch-blocked $ep reason=$why prev=${prevShown ?: "null"}",
                        )
                    }
                }
                // className 不一定就是 Activity：弹浮层 / 列表刷新时 WSC 事件报的是
                // android.widget.PopupWindow、androidx...RecyclerView 这类系统控件类名。
                // 直接记下来会让「页面限定」的规则永远失配（activityMatches 按类名后缀比）
                val cn = event.className?.toString()
                val realCn = cn?.takeIf { it.isNotBlank() && !isSystemUiClass(it) }
                // 0.17.54：换页判断用**原始** className，不用过滤后的 realCn。
                // 受控 App 实测：第二个 Activity 的 WSC 只报 android.widget.FrameLayout，
                // 被 isSystemUiClass 当成系统控件滤掉，续窗整整晚了一段，落在第三段才触发。
                // 真实 360 报的是真类名，两条路都要能走通。
                if (!freshSwitch) {
                    maybeReopenAfterHit(ep, cn.orEmpty())
                    // 0.18.23：同包又报来「像开屏/启动页」的 WSC → 把还开着的开屏窗口顺延（总上限 8 秒）
                    maybeExtendSplashWindow(ep, realCn)
                }
                val act = realCn ?: lastActivityClass[ep].orEmpty()
                realCn?.let { lastActivityClass[ep] = it }
                // 换页：清属性缓存、清规则计数、下次事件重建扫描器
                onPageChanged(ep, act)
                lastFgPkg = ep
            }
        }

        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return

        // 非切页事件也顺手记住前台包名：目标 App 禁了无障碍时，窗口 root 全为 null，
        // 抓取只能靠这个值判断"用户在哪个 App 里"，光靠 WSC 在服务重启后会丢。
        // 顺带补一个「切 App」兜底：部分应用（计算器这类轻量页）启动时不发 WSC，
        // 只看 WSC 的话它的开屏窗口永远打不开
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val ep = event.packageName?.toString()
            if (ep != null && ep != packageName && ep != SYSTEM_UI_PKG && countsAsForeground(ep)) {
                lastFgPkg = ep
                // prev 必须是已知的：服务刚连接时 lastShownPkg 还是 null，这时屏幕上
                // 可能已经停在某个 App 的任意页面（实测是微博「我的」页）。若把这种情况
                // 当成"刚切进来"，热窗口会在一张正常页面上打开，右上角启发式就点错了东西
                val hadPrev = lastShownPkg != null
                if (hadPrev && ep != lastShownPkg && ep !in blacklist) {
                    val now = SystemClock.elapsedRealtime()
                    // 预热期内同样不认。这条路径会写 lastStateChangeAt，即使
                    // enterHotWindow 因为预热返回了，开屏窗口（词表扫描）还是会开
                    val warmingUp = now - connectedAt < SERVICE_WARMUP_MS
                    // 自证在场（0.18.21 审查 P0-3）：ep 自己最近几秒内被扫过 =
                    // 用户本来就在这个 App 里，lastShownPkg 是被画中画/分屏带偏的
                    // 滞后值，不是真的切 App。这时开屏窗开的是一张普通页面，
                    // 词表（手输词还免位置闸）会在页内跑 4 秒——宁可不开（漏跳方向）。
                    // 见 FALLBACK_SELF_EVIDENCE_MS 注释：冷启动的 App 没有新鲜自证，
                    // 兜底功能（计算器这类不发 WSC 的应用）不受影响。
                    val selfScan = lastEventScanAt[ep]
                    // 同一 App 一分钟内只补一次：内容变化事件比窗口事件密集得多，
                    // 不卡额度就会把「App 内换页」当成「刚切进来」，开屏窗反复重开
                    val last = splashFallbackAt[ep] ?: 0L
                    // 0.18.37：兜底路径同样放行「从桌面冷启动」
                    val prevIsHome = lastShownPkg != null && lastShownPkg in homePkgs
                    val gatesPass = (!warmingUp || warmupExempt(ep) || prevIsHome) && now - last > SPLASH_FALLBACK_GAP_MS
                    if (!gatesPass) {
                        // 0.18.35：预热 / 60s 限流挡住兜底开窗也留结论行；内容事件很密，
                        // 同一 App 同原因 15 秒最多一条（不消耗额度、不改变行为）
                        val why = if (warmingUp && !warmupExempt(ep) && !prevIsHome) "warmup" else "fallback-gap"
                        blockedTrace(
                            "switch-blocked|wcc|$ep|$why",
                            now,
                            "switch-blocked $ep reason=$why prev=${lastShownPkg ?: "null"}",
                            WCC_BLOCK_TRACE_GAP_MS,
                        )
                    } else if (selfScan != null && now - selfScan < FALLBACK_SELF_EVIDENCE_MS) {
                        // 判为「自证在场」也消耗这一次额度：画中画/分屏持续在场时
                        // 内容事件每秒都来，不消耗额度的话这行 trace 每秒都会刷一遍
                        if (splashFallbackAt.size > 50) splashFallbackAt.clear()
                        splashFallbackAt[ep] = now
                        traceV("wcc-switch $ep self=${now - selfScan}ms 自证在场，判为滞后不切窗")
                    } else {
                        if (splashFallbackAt.size > 50) splashFallbackAt.clear()
                        splashFallbackAt[ep] = now
                        traceV("wcc-switch $ep prev=$lastShownPkg")
                        lastShownPkg = ep
                        lastStateChangeAt[ep] = now
                        splashSwitchAt[ep] = now
                        // 这条兜底路径同样代表「新的一轮」，必须和 WSC 的 freshSwitch
                        // 分支清一样的东西。0.17.58 只补了续窗三个状态，漏了规则计数——
                        // 后果是 0.17.60 跑批发现的：小米广告容器第一次成功点掉用掉
                        // maxCount=2 之后，count 永远停在 2，此后每一次容器广告都在
                        // gate-max 被挡在点击之前，日志里是「命中十几次、一次没点」。
                        // 换成 onAppSwitched 而不是只加一行，是为了让两个入口永远同步：
                        // 以后往「新一轮」里加状态，改这一处就够了
                        onAppSwitched(ep)
                        enterHotWindow(ep, fromHome = prevIsHome)
                    }
                }
            }
        }

        val now = SystemClock.elapsedRealtime()
        // 热窗口内把节流压到 80/120ms：开屏只有 4 秒，300ms 的合并窗口等于白等三次
        val hot = isHot(now)
        if (now - lastHandleAt < (if (hot) HOT_THROTTLE_MS else THROTTLE_MS)) return
        lastHandleAt = now

        // 内容变化事件在信息流里一秒能来几十个，每次都要全树走一遍无障碍节点，
        // 是耗电主因。命中只取决于控件是否还在，下一次切页/内容变化都会补上
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            if (now - lastContentAt < (if (hot) HOT_CONTENT_THROTTLE_MS else CONTENT_THROTTLE_MS)) return
            lastContentAt = now
        }

        // rootInActiveWindow 在部分 ROM 上会是 null（窗口列表却可读），抓快照走的就是
        // windows 那条路。这里补一个同源的兜底，否则整条规则链路会静默不工作
        val rootRaw = rootInActiveWindow
        val root = rootRaw ?: activeWindowRoot(event.packageName?.toString())
        if (root == null) {
            // 0.17.50：这条原本是 `?: return`，一声不响地走掉。排查「某个 App 完全不跳」
            // 时它是第一个嫌疑人，但日志里一个字都没有——只能靠手动 uiautomator dump 反推。
            // 只在热窗口期内记，正常页面拿不到 root 是常态，不该刷屏
            val ep = event.packageName?.toString()
            if (ep != null && isHot(now)) traceMiss(ep, "reject=no-root")
            return
        }
        val pkg = root.packageName?.toString() ?: event.packageName?.toString() ?: return
        if (pkg in blacklist || pkg == packageName) return

        // 开屏窗口：只从「真的切到这个 App 的那一刻」起算 SPLASH_WINDOW_MS；
        // 本轮已经点掉过一次就立即收手（splashClosedAt），不等满窗口
        val splash = isSplashNow(pkg, now)
        // 开屏窗口的开合各记一次（只在翻转时打）：排查「为什么没触发」时，
        // 第一件事就是看这一刻窗口到底是开的还是关的
        if (splashState[pkg] != splash) {
            if (splashState.size > 50) splashState.clear()
            splashState[pkg] = splash
            traceV("splash-window $pkg ${if (splash) "open" else "closed"}")
        }

        scanAndAct(pkg, root, now, splash, windowKeyFor(pkg, event, root))
        // 0.18.54：页内静态页补扫——静态横幅没有内容事件，靠切 App 后 2.5s / 5s 各补扫一次
        if (!splash && now - (pageRescanSchedAt[pkg] ?: 0L) >= PAGE_RESCAN_GAP_MS) {
            pageRescanSchedAt[pkg] = now
            mainHandler.postDelayed({ pageInAutoScan(pkg) }, PAGE_RESCAN_DELAY_MS)
            mainHandler.postDelayed({ pageInAutoScan(pkg) }, PAGE_RESCAN_DELAY2_MS)
        }
        if (lastEventScanAt.size > 100) lastEventScanAt.clear()
        lastEventScanAt[pkg] = now
    }

    /** 此刻是否处在「刚切到这个 App」的开屏窗口里 */
    internal fun isSplashNow(pkg: String, now: Long): Boolean {
        val sinceSwitch = lastStateChangeAt[pkg] ?: return false
        return now - sinceSwitch <= SPLASH_WINDOW_MS && sinceSwitch > (splashClosedAt[pkg] ?: 0L)
    }

    /**
     * 扫描并动作：事件路径与主动扫描路径共用这一段。
     *
     * 抽出来是为了让「主动扫描」不必伪造 AccessibilityEvent —— 开屏按钮出现时
     * 常常一个内容变化事件都没有，纯事件驱动的链路整段是瞎的。
     *
     * @return 是否真的点出去了
     */
    private fun scanAndAct(
        pkg: String,
        root: AccessibilityNodeInfo,
        now: Long,
        splash: Boolean,
        winKey: String,
    ): Boolean {
        // 双保险：事件路径在 handleEvent 里已挡过一次，主动扫描路径也必须挡。
        // 桌面、系统界面、自己都不该被任何规则碰
        if (pkg in blacklist || pkg == packageName) return false
        // 0.18.6（codex 审查 P1-10）：节点属性缓存改成「一次扫描调用内复用」——
        // 以前只在换 Activity 时清、TTL 1.2 秒：单 Activity App（Fragment/Compose/列表刷新）
        // 里节点对象会被复用，缓存会返回旧文本、旧 bounds，拿旧位置去判定/点击。
        factsCache.clear()
        // 扫描总预算：事件路径与主动路径共用同一个计数。开屏 4 秒里两条路径叠起来
        // 最多扫 40 次全树（每次 15~25ms），再多就是拿主线程换那点运气
        if (splash && isHot(now)) {
            if (hotScanCount >= hotScanBudget) return false
            hotScanCount++
        }

        // —— 两道「别再动手」的闸，必须排在**所有**通道之前 ——
        // 以前它们排在结构路径规则之后，路径规则等于绕过了这两道闸：
        // 刚点错一次的页面上，路径规则下一帧还能再点；4 秒冷却对它也不生效。
        // 顺序错了不会报错，只会在日志里表现为「静默/冷却期间仍有 path-rule」。

        // 同 App 冷却：刚点过的包在冷却期内不再重复匹配。
        // 原来比的是 winKey（含 event.className），而内容变化事件的 className 常是
        // 具体控件类，跳到新页面后键必然变化，冷却等于没设。改成按包名记——
        // 「刚点掉一个广告，4 秒内不在同一个 App 里再动手」才是这条闸的本意。
        if (lastSkipPkg == pkg && now - lastSkipAt < COOLDOWN_MS) {
            blockedTrace("cooldown|$pkg", now, "cooldown $pkg ${now - lastSkipAt}ms")
            return false
        }

        // 这个页面刚被判过「疑似点进广告」：静默一段时间。
        // 比调参数可靠——它不是猜出来的风险，是上一次真点错了的结果。
        // 静默期内每个事件都会走到这里，日志按包名一秒一次封顶：0.17.43 修好静默之后
        // 实测 9 秒打了 31 行同样的记录，EngineTrace 每条都 flush，纯属写放大。
        if (isBadPage(pkg, now)) {
            val lastTrace = lastBadPageTrace[pkg] ?: 0L
            if (now - lastTrace > 1000) {
                lastBadPageTrace[pkg] = now
                traceV("bad-page $pkg 静默中")
            }
            return false
        }

        // 刷新用户规则扫描器（规则版本 / 包名 / 页面任一变化就重建）
        val ver = RuleStore.version(this)
        val act = lastActivityClass[pkg].orEmpty()
        // 0.18.9：阶段（开屏/页内）也进缓存键——单 Activity App 开屏与主界面同 act，
        // 只按 act 建扫描器会复用错的阶段规则
        val key = "$ver|$pkg|$act|$splash"
        if (key != userScannerKey) {
            userScannerKey = key
            val nodeRules = RuleStore.nodeRulesAsScannerRules(this, pkg, act, splash)
            userScanner = if (nodeRules.isEmpty()) null else NodeScanner(nodeRules, factsCache).also {
                // 正式包也打开详细诊断：NodeScanner 的 samples 本来就在每次扫描时收集
                // （不受这个开关控制），关掉只省一次字符串拼接，却让「为什么没跳」
                // 在引擎诊断页里只剩一个节点数。EngineTrace 是环形缓冲，刷屏的代价
                // 是历史更快被挤掉，比看不到拒绝原因可接受。
                it.verbose = true
            }
            userScannerPkg = pkg
        }

        // 结构路径规则最精确（用户从快照里点选的那个控件本身），先试一次；
        // 命中就不必再全树扫描。全局的两道闸（同 App 冷却、误点页静默）已在上面过完，
        // 这里只判规则自己的冷却与次数上限（在 tryPathRule 内部）
        if (tryPathRule(root, pkg, act, splash, now)) return true

        // 开屏窗口内：用户规则优先，没命中再走词表（内置默认词 + 手输命中/排除词）；
        // 窗口外：只认用户快照规则（节点/路径/像素规则，0.18.14 起页内无自动通道）
        val userSc = userScanner?.takeIf { userScannerPkg == pkg }
        val kwSc = if (splash) keywordScannerFor() else null
        // 像素规则（0.18.12）：只对规则里的 App 生效，节点树里根本没节点的自绘弹窗走这条
        val pixelRules = RuleStore.pixelRules(this, pkg, act, splash)
        // 开屏窗口内即使两个扫描器都为空也要往下走：还要扫同包的其它窗口
        if (userSc == null && kwSc == null && !splash && pixelRules.isEmpty()) {
            // 0.18.52 / 0.18.60：页内自动通道（只认 viewId 结构：ad/banner 容器 + 唯一 close；不认文字）不受「无规则就早退」限制
            // （0.18.51 把它写在早退之后，页内没有用户规则的 App 永远跑不到 → 1 个 page-hit 都没有）
            val nowP = SystemClock.elapsedRealtime()
            if (nowP - (pageAutoScanAt[pkg] ?: 0L) >= PAGE_SCAN_GAP_MS) {
                pageAutoScanAt[pkg] = nowP
                val (w0, h0) = realScreenPx()
                val pageHit = runCatching { findPageInAutoTarget(root, w0, h0) }.getOrNull()
                traceV("page-scan $pkg hit=${pageHit?.second}")
                if (pageHit != null) {
                    val (pNode, pRule) = pageHit
                    val gateKey = "page|$pkg|$pRule"
                    val lastP = pageHitAt[pkg] ?: 0L
                    if (!(lastP > 0L && nowP - lastP < PAGE_HIT_COOLDOWN_MS) && gate(gateKey, 1200L, 2, nowP)) {
                        commitGate(gateKey, nowP)
                        pageHitAt[pkg] = nowP
                        val detail = runCatching { pNode.text?.toString() ?: pNode.contentDescription?.toString() ?: pNode.viewIdResourceName }.getOrNull() ?: pRule
                        traceD("page-hit $pkg 「$detail」 规则=$pRule")
                        dumpTree(root, pkg, "page-hit")
                        clickNodeOnce(pNode)
                    }
                }
            }
            // 0.17.50：热窗口开着、却因为「这个包没有规则、也不在开屏窗口」而放过时留一行。
            if (isHot(now)) traceMiss(pkg, "reject=no-rule-in-hot")
            // 0.18.64：没规则也要能看「遮罩弹窗」——图像监控与规则有无无关
            if (!splash) maybeOverlayWatch(pkg, now)
            return false
        }

        // 屏宽高必须用整屏尺寸（含状态栏/导航栏），不能用 displayMetrics：
        // 节点 rect 是屏幕坐标，而 displayMetrics 给的是应用可用区（少一条导航栏，
        // 1220×2453 vs 整屏 1220×2712）。基准混着用会把「中央区」的下边界抬高 10%，
        // 右上角判定的 22% 也同步缩紧；用户规则的 zone 又是按整屏比例存的（见 zoneOf）。
        val (w, h) = realScreenPx()

        val t0 = SystemClock.elapsedRealtime()
        // 命中可能来自主窗口，也可能来自同包的另一个窗口（广告 SDK 独立窗口）。
        // 「这一页像不像广告」必须在命中的那棵树上算，否则独立窗口里的按钮
        // 会被拿主窗口（往往只有 1 个节点）去判证据，永远判成「没有广告迹象」
        var hitRoot = root
        var hit = userSc?.findSkipTarget(root, w, h)
        var dbg = userSc?.lastDebug
        if (hit == null && kwSc != null) {
            val kwHit = kwSc.findSkipTarget(root, w, h)
            dbg = kwSc.lastDebug
            // 0.18.0：内置「跳过」文本规则只在开屏页生效。开屏窗口是 4 秒的时间窗，
            // 这 4 秒里 App 可能已经进到首页/引导页——页面上照样有「跳过」两个字，
            // 那不是开屏按钮（用户 2026-12-15 明确要求不能碰页内跳过关键字）。
            // 判「像主界面」用节点数 + 滚动/输入控件，命中即放弃文本规则；
            // viewId 规则（tt_splash_skip_btn 这类）是强证据，不走这道闸。
            // 0.18.11（京东实测）：首页上用全屏浮层盖开屏广告的形态——首页的
            // RecyclerView/节点数把页面判成「像主界面」，但广告的「跳过」钮贴顶贴右
            // （bounds 937,0 263×285），这种贴角小按钮例外放行。
            val kwIsText = kwHit != null && isSplashTextRule(kwHit.second.id)
            val mainLike = kwIsText && inAppPage(root)
            // 0.18.13：只有「跳过 / 倒计时」享贴角例外；「关闭 / ×」不享——首页角落的
            // 关闭钮（WebView 关闭、活动条关闭）比「跳过」常见得多，宁漏不误点
            val cornerOk = kwHit != null && isCornerSkipHit(kwHit.first, w, h) &&
                cornerExceptionAllowed(kwHit.second.id, root, kwHit.first)
            // 0.18.26：Activity 前缀作用域（开屏）。页面像主界面、又不是贴角例外时，
            // 当前 Activity 名是 splash/launch/loading/startup 类（开屏/启动页）→ 用 Activity 级
            // 证据翻案（日志 splash-act-allow）。只对「原本就会被 inAppPage 拒」的文本命中生效；
            // 后面的长度/面积/中央区/排除词闸一个不少。非开屏类 Activity 维持原拒绝。
            val actSplashLike = ActivityScope.isSplashLike(lastActivityClass[pkg])
            // 0.18.42：本开屏窗口已有广告证据（hotAdEvidence，任一来源）时，「关闭」词族也放行主界面闸
            // ——爱奇艺实测：开屏「关闭」240x108 在 MainActivity（首页容器）里，被 splash-text-in-app 拒了 2/3 轮
            val evAllow = splash && hotAdEvidence && kwHit != null && CornerGate.closeNeedsEvidence(kwHit.second.id)
            if (mainLike && kwHit != null && !cornerOk && !actSplashLike && !evAllow) {
                traceD("splash-text-in-app $pkg 规则=${kwHit.second.id} 页面像主界面，不点")
                dbg = "reject=splash-text-in-app 规则=${kwHit.second.id}"
            } else {
                if (mainLike && kwHit != null) {
                    if (evAllow) {
                        traceD("splash-evidence-allow $pkg 规则=${kwHit.second.id} 开屏窗口有广告证据，主界面闸放行")
                    } else if (cornerOk) {
                        traceD("splash-text-corner $pkg 规则=${kwHit.second.id} 贴角跳过钮，主界面闸放行")
                    } else {
                        traceD(
                            "splash-act-allow $pkg act=${lastActivityClass[pkg].orEmpty().substringAfterLast('.')} " +
                                "规则=${kwHit.second.id} 开屏类 Activity，主界面闸放行"
                        )
                    }
                }
                hit = kwHit
            }
        }

        // 0.18.60：页内自动通道只认 viewId 结构（ad/banner 容器 + 唯一 close），不识别文字（升级弹窗走用户快照规则）
        if (hit == null && !splash) {
            val pageHit = findPageInAutoTarget(root, w, h)
            if (pageHit != null) {
                val (pNode, pRule) = pageHit
                val gateKey = "page|$pkg|${pRule}"
                val nowP = SystemClock.elapsedRealtime()
                val lastP = pageHitAt[pkg] ?: 0L
                if (lastP > 0L && nowP - lastP < PAGE_HIT_COOLDOWN_MS) {
                    traceV("page-cd $pkg 规则=$pRule")
                } else if (gate(gateKey, 1200L, 2, nowP)) {
                    commitGate(gateKey, nowP)
                    pageHitAt[pkg] = nowP
                    val detail = runCatching { pNode.text?.toString() ?: pNode.contentDescription?.toString() ?: pNode.viewIdResourceName }.getOrNull() ?: pRule
                    traceD("page-hit $pkg 「$detail」 规则=$pRule")
                    dumpTree(root, pkg, "page-hit")
                    clickNodeOnce(pNode)
                }
            }
        }

        // 同包的其它窗口（0.17.37）：广告 SDK 把关闭钮放进独立窗口 / Dialog / 悬浮窗时，
        // 主窗口那棵树里根本没有这个控件，扫多少次都是 no-match。核验阶段早就遍历 windows
        // 了（findUserTargetInAnyWindow），扫描阶段此前没有——这是明确的漏跳路径。
        //
        // 三条限制，都为了「宁可少跳不可乱点」：
        // 1. 只在开屏窗口内做。窗口外只认用户规则，扩大扫描面等于扩大误点面；
        // 2. 只认同一个包名的窗口。跨包扫描就是 0.17.30 那次跨应用误点的来源；
        // 3. 次数计入热窗口总预算（HOT_MAX_SCANS），且额外窗口最多 2 个。
        // 右上角启发式不在这里跑：它是几何猜测，浮层窗口的尺寸不代表开屏页的布局。
        if (hit == null && splash) {
            var extra = 0
            val wins = runCatching { windows?.toList() ?: emptyList() }.getOrDefault(emptyList())
            for (w0 in wins) {
                if (extra >= MAX_EXTRA_WINDOWS) break
                val r0 = runCatching { w0.root }.getOrNull() ?: continue
                if (sameRoot(r0, root)) continue
                if (runCatching { r0.packageName?.toString() }.getOrNull() != pkg) continue
                if (isHot(now)) {
                    if (hotScanCount >= hotScanBudget) {
                        traceV("hot-budget $pkg 额外窗口未扫")
                        break
                    }
                    hotScanCount++
                }
                extra++
                traceV("win-scan $pkg #${w0.id}")
                val h1 = userSc?.findSkipTarget(r0, w, h)
                if (h1 != null) {
                    hit = h1
                    hitRoot = r0
                    dbg = userSc?.lastDebug
                } else {
                    val h2 = kwSc?.findSkipTarget(r0, w, h)
                    // 0.18.6：主界面闸对同包其它窗口同样生效。以前只对主窗口 root 判
                    // inAppPage，其它窗口（含启动 Splash Screen 窗口）照扫，N5 探针
                    // （可滚动列表 + 右上「跳过」）会被这条支路点掉（WRONG-APP-SKIP）。
                    val h2Main = h2 != null && isSplashTextRule(h2.second.id) && inAppPage(r0)
                    val h2CornerOk = h2 != null && isCornerSkipHit(h2.first, w, h) &&
                        cornerExceptionAllowed(h2.second.id, r0, h2.first)
                    // 0.18.26：同主窗口一样，开屏类 Activity 可给「像主界面」的其它窗口文本命中翻案
                    val h2ActOk = ActivityScope.isSplashLike(lastActivityClass[pkg])
                    val h2EvOk = splash && hotAdEvidence && h2 != null && CornerGate.closeNeedsEvidence(h2.second.id)
                    if (h2Main && h2 != null && !h2CornerOk && !h2ActOk && !h2EvOk) {
                        traceD("splash-text-in-app $pkg 规则=${h2.second.id} 页面像主界面，不点(win#${w0.id})")
                        dbg = "reject=splash-text-in-app 规则=${h2.second.id}"
                    } else if (h2 != null) {
                        if (h2Main) {
                            if (h2EvOk) {
                                traceD("splash-evidence-allow $pkg 规则=${h2.second.id} 开屏窗口有广告证据，主界面闸放行(win#${w0.id})")
                            } else if (h2CornerOk) {
                                traceD("splash-text-corner $pkg 规则=${h2.second.id} 贴角跳过钮，主界面闸放行(win#${w0.id})")
                            } else {
                                traceD(
                                    "splash-act-allow $pkg act=${lastActivityClass[pkg].orEmpty().substringAfterLast('.')} " +
                                        "规则=${h2.second.id} 开屏类 Activity，主界面闸放行(win#${w0.id})"
                                )
                            }
                        }
                        hit = h2
                        hitRoot = r0
                        dbg = kwSc?.lastDebug
                    }
                }
                if (hit != null) {
                    traceD("win-hit $pkg #${w0.id}")
                    break
                }
            }
        }

        // 右上角启发式：0.17.62 停用，代码保留（CornerSkipFinder 与 CORNER_RULE 都没删）。
        //
        // 停用依据不是一次误点，是全量账：
        // - 0.17.60/0.17.61 两次跑批共 24 次真实冷启动，它只触发过 2 次，都是高德地图
        //   的「图层入口」（1072,288-1204,408，高德右上角的真实功能按钮），成功跳过真广告 0 次；
        // - 更早的 CHANGELOG 里它是常客：微博「我的」页编辑按钮、通知直落功能页、桌面网格图标，
        //   每一次都是出事之后补一道闸（2.5 秒时间闸、可滚动整页放弃、不补刀）。
        //
        // 它的定位本来是「广告有跳过按钮但既没文字也没 skip 类 id」的唯一出路，
        // 但这类开屏在 24 次样本里一次都没出现过。按「宁可少跳不可乱点」，
        // 零收益、持续误点的功能不该默认开着。要恢复就取消下面的注释，并先拿到
        // 「几何命中且确实跳掉了广告」的真机证据。
        //
        // if (hit == null && splash && inCornerWindow(now) && EnginePrefs.builtinWordsEnabled(this)) {
        //     val corner = runCatching { CornerSkipFinder.find(root, w, h, factsCache) }.getOrNull()
        //     if (corner != null) {
        //         hit = corner to CORNER_RULE
        //         dbg = "corner-hit「${runCatching {
        //             (corner.text ?: corner.contentDescription ?: corner.className)?.toString()
        //         }.getOrNull()?.take(12)}」"
        //     }
        // }
        // 扫描耗时：决定要不要给「每 App 事件次数」加预算时必须看这个数，
        // 不能凭感觉（上限是 TRAVERSE_TIMEOUT_MS=400ms）
        val cost = SystemClock.elapsedRealtime() - t0
        // 页内（0.18.14 起）不再跑任何自动通道：页内弹窗只靠用户手动快照建的规则
        if (hit == null && pixelRules.isNotEmpty()) schedulePixelCheck(pkg, splash)
        if (hit == null) {
            // 0.18.64：页内遮罩弹窗图像监控（遮罩检测 → 形状匹配点 ✕ / 返回键 → 核验）
            if (!splash) maybeOverlayWatch(pkg, now)
            // 0.18.63：本轮扫到过带文字的页面 → 已经进了业务页，后面的裸页截图不再当开屏证据
            if (splash && isHot(now) && !hotSawText && runCatching { treeHasAnyText(root) }.getOrDefault(false)) {
                hotSawText = true
            }
            // 0.18.25 漏跳回执的取证：开屏窗口内没命中时，隔几轮看一眼这页有没有广告迹象。
            // 只读不点；命中一次就不再查（hotAdEvidence 已是 true）。
            // 0.18.33：同包其它窗口也一起看（百度 mobads 把跳过钮放独立窗口、主窗口只有 1 个节点，
            // 只看主窗口会把「有广告没命中」当成「没广告」，漏跳回执与自动快照都不触发）。
            if (splash && isHot(now) && !hotAdEvidence && MissHint.shouldCheckEvidence(hotScanCount)) {
                    val bareLike = runCatching { anyWindowBareSplash(pkg, root, w, h) }.getOrDefault(false)
                    val imgLike = runCatching { anyWindowHasImageSplashEvidence(pkg, root, w, h) }.getOrDefault(false)
                    val adEv = runCatching { anyWindowHasAdEvidence(pkg, root) }.getOrDefault(false)
                    // 0.18.61：白屏(bare) 单独不算广告证据——没开屏广告的 App 冷启动也会白屏 1~3 秒
                    // （sweep58/59：作业帮/知乎/去哪儿/西瓜/大众点评 5 个无广告 App 因 bare=true 被
                    // miss-auto-capture 抓了快照）。只有强证据（imgLike / adEv）直接成立；bare 走截图确认：
                    // 截一帧不是空白页才算（UC 无文字开屏页走这条）。
                    val strong = imgLike || adEv
                if (strong) {
                    hotAdEvidence = true
                    traceV("splash-evidence $pkg scan=$hotScanCount bare=$bareLike img=$imgLike ad=$adEv")
                    // 0.18.62：回执/快照只认强证据——imgLike，或 adEv 且页面不像主界面
                    val missStrong = imgLike || (adEv && !inAppPage(root))
                    if (missStrong) {
                        hotMissEvidence = true
                        // 0.18.30：有广告迹象、还没命中 → 窗口内自动抓一张快照给建规则用（每 App 24h 最多 1 次）
                        maybeMissAutoCapture(pkg)
                    } else {
                        traceV("splash-evidence-weak-main $pkg ad=true 像主界面，不记回执/不抓快照")
                    }
                    // 0.18.40：任一证据成立就进入自动采集待命（0.18.39 只挂 bareLike；UC 白页阶段的
                    // splash-evidence 常来自整屏媒体证据，那时根本不进采集）
                    // 0.18.48：只对不像主界面的页面采集（360 实测：首页被采到顶部细条）
                    if (!inAppPage(root)) maybeArmAutoRule(pkg) else traceV("auto-rule-skip-mainpage $pkg")
                } else if (bareLike) {
                    traceV("splash-evidence-weak $pkg scan=$hotScanCount bare=true")
                    maybeBareEvidenceByShot(pkg)
                }
            }
            // 0.18.39：已采集到自动点 → 无文字开屏页上直接点它（1.2 秒后核验，失败自动停用）
            maybeAutoRuleClick(pkg, root, w, h, splash, now)
            traceV("scan $pkg ${cost}ms: $dbg")
            traceMiss(pkg, dbg)
            // 内置词表关着的时候扫过页面却没命中，正是「关了还在用」的证据，
            // 首页据此才会提示（只写一次盘，之后是一个布尔判断直接返回）
            EnginePrefs.noteScanWhileOff(this)
            return false
        }
        // 命中节点的文本可能在定位之后、动作之前失效（页面正在跳）。读失败退回规则 id，
        // 不因为一行记账把整次动作丢掉
        val detail = runCatching {
            hit.first.text?.toString()
                ?: hit.first.contentDescription?.toString()
                ?: hit.first.viewIdResourceName
        }.getOrNull() ?: hit.second.id
        traceD("match $pkg ${cost}ms: $dbg")

        val rule = hit.second
        val gateKey = "$pkg|${rule.id}"
        // 冷却 / 次数上限：拦在这里，误点的代价远大于漏跳（0.18.6：动作成功后才记账）
        if (!gate(gateKey, rule.cooldownMs, rule.maxCount, now)) return false
        // 0.18.29：时序闸门（对照 GKD matchDelay / matchTime）——默认 0 不走这里，行为不变。
        // 同一规则同一节点第一次命中记时刻；没等够 delay → 这一拍先不动；超过 matchTime → 作废。
        if (MatchTiming.enabled(rule.matchDelayMs, rule.matchTimeMs)) {
            val tk = "$gateKey|${rectKeyOf(hit.first)}"
            val first = matchFirstSeen[tk]
            if (first == null) {
                if (matchFirstSeen.size > 64) matchFirstSeen.clear()
                matchFirstSeen[tk] = now
                blockedTrace("delay|$gateKey", now, "delay-wait $pkg 规则=${rule.id} delay=${rule.matchDelayMs}ms")
                return false
            }
            when (MatchTiming.decide(now - first, rule.matchDelayMs, rule.matchTimeMs)) {
                MatchTiming.Decision.Wait -> {
                    blockedTrace("delay|$gateKey", now, "delay-wait $pkg 规则=${rule.id} ${now - first}ms/${rule.matchDelayMs}ms")
                    return false
                }
                MatchTiming.Decision.Timeout -> {
                    matchFirstSeen.remove(tk)
                    blockedTrace("delay|$gateKey", now, "delay-timeout $pkg 规则=${rule.id} ${now - first}ms>${rule.matchTimeMs}ms")
                    return false
                }
                MatchTiming.Decision.Click -> matchFirstSeen.remove(tk)
            }
        }
        // 广告证据必须在这一刻采：点完页面就换了。
        // 0.18.33：用命中所在的那棵树（同包其它窗口命中时 root 是主窗口，证据会算错）
        val adEv = hasAdEvidence(hitRoot, hit.first)
        // 没绑定页面的用户规则（userfree:）在整个 App 生效，主界面同一位置也可能命中。
        // 但只凭「没有广告字样」就把点击拦掉会误伤：大量真实开屏页只有「跳过」二字，
        // 页面上根本没有「广告 / 推广」这类词。所以再要求「这一页明显不像开屏」——
        // 用节点规模做代理：开屏页通常只有几十个节点，主界面动辄上百。
        if (rule.id.startsWith("userfree:") && !adEv && nodeCountOf(hitRoot) > USERFREE_MAINSCREEN_NODES) {
            traceV("userfree-skip $pkg 「$detail」 无广告迹象且页面像主界面，不点")
            return false
        }
        if (rule.action == SkipRule.ACTION_NONE) {
            traceD("match-only $pkg 「$detail」 规则=${rule.id}")
            return false
        }
        // 这个位置本轮已经点过了：直接放过。放在 dumpTree 之前——否则每个后续事件
        // 都会重写一份诊断树，并且走到 action-fail 把自己的日志污染成「点击失败」
        val hitRectKey = rectKeyOf(hit.first)
        if (hitRectKey in clickedRects) {
            blockedTrace("match-dup|$pkg|${rule.id}", now, "match-dup $pkg 规则=${rule.id}")
            return false
        }
        dumpTree(hitRoot, pkg, "match")
        val fired = when (rule.action) {
            SkipRule.ACTION_BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
            else -> clickNodeOnce(hit.first)
        }
        if (!fired) {
            traceD("action-fail $pkg ${rule.action} 规则=${rule.id}")
            return false
        }
        commitGate(gateKey, now)
        // 点了就收手：开屏窗口立刻关，不等 800ms 核验回来。
        // 广告点掉后通常 300~600ms 就露出主界面，这期间若还开着窗，主界面的内容变化
        // 事件会继续走词表扫描。关窗是唯一不依赖任何推断的收手方式；
        // 核验（verifySkip）不看这个时间戳，补刀照常进行。
        splashClosedAt[pkg] = now
        // 这个页面确实点得到东西：之前若被学成「空窗页」，立刻作废。
        // 学习判据只允许「连续两次空手而归」才算数，命中一次就推翻它
        // 计数必须赶在下面的 exitHotWindow 之前：那里要靠它区分
        // 「续窗扫满没命中」和「续窗点着了才退出」
        hotHitCount++
        plainTracker.forget(pkg, act)
        // 0.17.53：记下「刚点过」的凭据，供 [maybeReopenAfterHit] 判断同包换页。
        // 只有点击成功才写——没点出去就不该有续窗资格
        lastHitAt[pkg] = now
        lastHitAct[pkg] = lastActivityClass[pkg].orEmpty()
        // 热窗口的主动扫描也立刻停，不再往主界面上扫
        if (hotPkg == pkg) {
            val elapsed: Long = if (hotOpenedAt > 0) now - hotOpenedAt else -1L
            if (elapsed >= 0) traceD("hot-hit $pkg ${elapsed}ms 规则=${rule.id}")
            exitHotWindow(now)
        }
        lastSkipWindow = winKey
        lastSkipPkg = pkg
        lastSkipAt = now
        recordRuleHit(rule, hit.first)
        // 右上角启发式是几何猜的：没文本、没 id，核验时能复用的只有同一套几何判据。
        // 第一下没点掉时，「还在」既可能是广告没响应，也可能是页面已换、右上角另有
        // 别的小按钮——这时再补一次裸坐标点击，风险大于收益。所以 corner 一律不补刀。
        val retry = if (rule.id == CORNER_RULE.id) 0 else MAX_RETRY
        if (adEv) traceV("ad-evidence $pkg 「$detail」 规则=${rule.id}")
        else traceV("no-ad-evidence $pkg 「$detail」 规则=${rule.id}")
        pending = PendingSkip(
            winKey, pkg, detail, 0, retry,
            ruleId = rule.id, act = act, rectKey = hitRectKey, adEvidence = adEv,
            action = rule.action,
        )
        val token = pending
        mainHandler.postDelayed({ if (pending === token) verifySkip() }, VERIFY_DELAY_MS)
        return true
    }

    // —— 热窗口 ——

    /** 现在是否在热窗口内 */
    private fun isHot(now: Long): Boolean = hotPkg != null && now <= hotUntil

    /** 是否还在「允许右上角启发式」的那 2.5 秒里（比整个热窗口更短、更保守） */
    private fun inCornerWindow(now: Long): Boolean =
        hotOpenedAt > 0 && now - hotOpenedAt <= HOT_CORNER_WINDOW_MS

    /**
     * 0.18.30：开屏页有广告迹象、却还没命中 → 窗口内直接自动抓一张快照（0.18.26 待办 P2）。
     *
     * 把 0.18.25 的闭环从「回执 → 首页提示 → 用户点按钮 → 下次开屏自动抓」缩成 0 步：
     * 这次漏跳当场就抓，首页提示随之变成「已自动抓一张快照」；配合 0.18.28 的规则预演，
     * 形成「漏跳 → 自动快照 → 点选建规则 → 预演 → 保存」的闭环。
     * 限频：同一 App 24 小时最多 1 次（见 [com.noteatoranges.skipad.core.MissCapture]），
     * 不会变成每次冷启动都截图。
     */
    private fun maybeMissAutoCapture(pkg: String) {
        if (hotPkg != pkg || hotHitCount > 0) return
        val nowMs = System.currentTimeMillis()
        if (!EnginePrefs.missCaptureAllowed(this, pkg, nowMs)) return
        EnginePrefs.markMissCapture(this, pkg, nowMs)
        lastFgPkg = pkg
        traceI("miss-auto-capture $pkg")
        snapshotCapture.takeSnapshot()
        bubbleToast(getString(R.string.snap_miss_auto_taken))
    }

    /**
     * 0.18.61：白屏(bare) 证据要截一帧确认不是空白页才成立。
     *
     * 没开屏广告的 App 冷启动也会白屏 1~3 秒（sweep58/59 实测：作业帮 / 知乎 / 去哪儿 / 西瓜 /
     * 大众点评 5 个无广告 App 因 bare=true 被 miss-auto-capture 抓了快照）。现在 bare 只当候选：
     * 截一帧看亮度，近白/近黑（空白页）不算证据；有画面才算（UC 无文字开屏页走这条）。
     * 每轮热窗口最多截一次（bareShotPkg，进窗口时重置）。
     */
    private fun maybeBareEvidenceByShot(pkg: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        if (hotPkg != pkg || hotHitCount > 0 || hotAdEvidence) return
        if (bareShotPkg == pkg) return
        bareShotPkg = pkg
        try {
            takeScreenshot(
                android.view.Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : QuietScreenshotCallback() {
                    override fun onFail(errorCode: Int) {
                        traceV("bare-shot-fail $pkg code=$errorCode")
                    }

                    override fun onShot(bitmap: Bitmap?) {
                        if (bitmap == null) return
                        try {
                            if (hotPkg != pkg || hotHitCount > 0 || hotAdEvidence) return
                            val lum = autoRuleLum(bitmap) ?: return
                            val mean = lum.sum().toLong() / lum.size
                            if (mean in 21..244) {
                                if (hotSawText) {
                                    traceV("bare-shot-text-skip $pkg mean=$mean 本轮已见文字页，不算开屏证据")
                                } else {
                                    hotAdEvidence = true
                                    hotMissEvidence = true
                                    traceV("splash-evidence $pkg scan=$hotScanCount bare=true shot=1 mean=$mean")
                                    maybeMissAutoCapture(pkg)
                                }
                            } else {
                                traceV("bare-blank-skip $pkg mean=$mean")
                            }
                        } catch (t: Throwable) {
                            traceW("bare-shot-fail $pkg", t)
                        } finally {
                            bitmap.recycle()
                        }
                    }
                },
            )
        } catch (t: Throwable) {
            traceW("bare-shot-fail $pkg request", t)
        }
    }

    /** 0.18.39：用户登记的「下次开屏自动抓一张」——等有开屏迹象再抓，别抓白屏帧 */
    private fun armPendingCapture(pkg: String, tries: Int) {
        mainHandler.postDelayed({
            if (hotPkg != pkg || hotHitCount > 0) return@postDelayed
            if (hotAdEvidence || tries >= AUTO_CAPTURE_POLL_MAX) {
                if (EnginePrefs.takePendingCapture(this, pkg)) {
                    lastFgPkg = pkg
                    traceI("auto-capture $pkg tries=$tries")
                    snapshotCapture.takeSnapshot()
                    bubbleToast(getString(R.string.snap_auto_taken))
                }
                return@postDelayed
            }
            armPendingCapture(pkg, tries + 1)
        }, AUTO_CAPTURE_DELAY_MS)
    }

    /** 0.18.40：证据成立后进入「自动采集」待命（同 App 30 分钟只试一次，且还没有存下的点） */
    private fun maybeArmAutoRule(pkg: String) {
        // 0.18.50：无文字开屏页自动采集验不到正例（两次都是误采）→ 默认关闭，只保留漏跳回执 + 自动快照 + 用户建规则闭环
        if (!AUTO_RULE_ENABLED) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        // 0.18.43：ROI 外的旧自动点（如作业帮误采的状态栏 (932,64) cy=2.4%）读到就清掉
        val oldPt = EnginePrefs.autoClickPoint(this, pkg)
        if (oldPt != null) {
            if (oldPt.second < AutoRuleCapture.REGION_TOP_START || oldPt.first < AutoRuleCapture.REGION_LEFT) {
                EnginePrefs.clearAutoClickPoint(this, pkg)
                traceV("auto-rule-stale-clear $pkg ${oldPt.first},${oldPt.second}")
            } else return
        }
        val now = SystemClock.elapsedRealtime()
        val last = autoRuleTryAt[pkg] ?: 0L
        // 0.18.40：last=0 是「本进程还没试过」——不能拿 elapsedRealtime 去减（开机 30 分钟内必被拦）
        if (last > 0L && now - last < AUTO_RULE_TRY_GAP_MS) return
        autoRuleTryAt[pkg] = now
        // 0.18.40：采集截止时间——证据常在热窗口末段才成立（UC +3.6s），窗口只剩 0.4s，连两帧都来不及
        autoRuleUntil[pkg] = now + AUTO_RULE_CAPTURE_WINDOW_MS
        traceV("auto-rule-try $pkg")
        autoRuleShot(pkg, null, 0)
    }

    /**
     * 0.18.40：连拍找变化——每 ~400ms 拍一帧，和上一帧比。
     *
     * 0.18.39 只拍两帧就收（证据刚成立时页面还是白屏，两帧差为 0，永远采不到）；UC 实测广告
     * 在热窗口末段才渲染出来（hot-open 后约 3.7 秒）。现在只要 [isSplashNow] 窗口还开着就继续拍：
     * 哪次帧间在右上角出现小变化块（倒计时数字）立刻存点；窗口关了还没等到就记 auto-rule-nopoint。
     * 帧间整屏换页（白页 → 广告）会因包围盒过大被 [AutoRuleCapture.locate] 拒掉，只认小按钮。
     */
    private fun autoRuleShot(pkg: String, prev: IntArray?, shots: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        if (shots >= AUTO_RULE_MAX_SHOTS) {
            traceV("auto-rule-nopoint $pkg shots=$shots")
            return
        }
        try {
            takeScreenshot(
                android.view.Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : QuietScreenshotCallback() {
                    override fun onFail(errorCode: Int) {
                        traceV("auto-rule-shot-fail $pkg code=$errorCode")
                        // 0.18.41：截图被系统限流（code=3 间隔太短）或瞬时失败 → 退避重试，不白丢这次采集
                        if (hotHitCount == 0 && SystemClock.elapsedRealtime() < (autoRuleUntil[pkg] ?: 0L)) {
                            mainHandler.postDelayed({ autoRuleShot(pkg, prev, shots) }, AUTO_RULE_FAIL_BACKOFF_MS)
                        }
                    }

                    override fun onShot(bitmap: Bitmap?) {
                        if (bitmap == null) return
                        try {
                            // 0.18.41：已经命中/点掉了就停采（不再白拍，也不跟核验抢截图配额）
                            if (hotHitCount > 0) {
                                traceV("auto-rule-stop $pkg hit")
                                return
                            }
                            val lum = autoRuleLum(bitmap) ?: return
                            val dims = autoRuleDims(bitmap)
                            traceV("auto-rule-shot $pkg n=${shots + 1} " + AutoRuleCapture.statLine(prev, lum, dims.first, dims.second))
                            if (prev != null && prev.size == lum.size) {
                                val pt = AutoRuleCapture.locate(prev, lum, dims.first, dims.second)
                                // 0.18.47：白屏/黑屏帧上的小变化不算（UC 白屏页采到的 (1108,228) 就是这样来的）
                                val meanLum = (lum.sum().toLong() / lum.size).toInt()
                                if (pt != null && (meanLum >= 245 || meanLum <= 20)) {
                                    traceV("auto-rule-blank-skip $pkg mean=$meanLum")
                                } else if (pt != null) {
                                    EnginePrefs.setAutoClickPoint(this@SkipAccessibilityService, pkg, pt.cx, pt.cy)
                                    // 0.18.45：采到点那一刻把当前帧存到手机可读目录（真凭实据：确认「跳过」按钮在不在那里）
                                    val evid = runCatching {
                                        val dir = File(getExternalFilesDir(null), "auto-rule")
                                        dir.mkdirs()
                                        val f = File(dir, "cap_${System.currentTimeMillis()}_$pkg.jpg")
                                        f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) }
                                        f.absolutePath
                                    }.getOrNull()
                                    traceD("auto-rule-captured $pkg cx=${pt.cx} cy=${pt.cy} shots=${shots + 1} evid=$evid")
                                    return
                                }
                            }
                            if (SystemClock.elapsedRealtime() < (autoRuleUntil[pkg] ?: 0L)) {
                                mainHandler.postDelayed({ autoRuleShot(pkg, lum, shots + 1) }, AUTO_RULE_SHOT_GAP_MS)
                            } else {
                                traceV("auto-rule-nopoint $pkg shots=${shots + 1}")
                            }
                        } catch (t: Throwable) {
                            traceW("auto-rule-shot-fail $pkg", t)
                        } finally {
                            bitmap.recycle()
                        }
                    }
                },
            )
        } catch (t: Throwable) {
            traceW("auto-rule-shot-fail $pkg request-threw", t)
        }
    }

    /** 下采样后的亮度图尺寸（与 [autoRuleLum] 同一步长） */
    private fun autoRuleDims(bitmap: Bitmap): Pair<Int, Int> =
        (bitmap.width / AUTO_RULE_DOWNSCALE) to (bitmap.height / AUTO_RULE_DOWNSCALE)

    /** 整屏 getPixels → 按步长抽样 → 亮度数组 */
    private fun autoRuleLum(bitmap: Bitmap): IntArray? {
        val step = AUTO_RULE_DOWNSCALE
        val w2 = bitmap.width / step
        val h2 = bitmap.height / step
        if (w2 <= 0 || h2 <= 0) return null
        val sw = bitmap.width
        val full = IntArray(sw * bitmap.height)
        bitmap.getPixels(full, 0, sw, 0, 0, sw, bitmap.height)
        val px = IntArray(w2 * h2)
        for (y in 0 until h2) {
            val row = (y * step) * sw
            for (x in 0 until w2) px[y * w2 + x] = full[row + x * step]
        }
        return AutoRuleCapture.lumOf(px)
    }

    /** 0.18.39：有自动点且当前是无文字开屏页 → 点它；1.2 秒后 [verifyAutoRule] 核验 */
    private fun maybeAutoRuleClick(pkg: String, root: AccessibilityNodeInfo, w: Int, h: Int, splash: Boolean, now: Long) {
        if (!splash || !isHot(now)) return
        var pt = EnginePrefs.autoClickPoint(this, pkg) ?: return
        if (pt.second < AutoRuleCapture.REGION_TOP_START || pt.first < AutoRuleCapture.REGION_LEFT) {
            EnginePrefs.clearAutoClickPoint(this, pkg)
            traceV("auto-rule-stale-clear $pkg ${pt.first},${pt.second}")
            return
        }
        val bare = runCatching { anyWindowBareSplash(pkg, root, w, h) }.getOrDefault(false)
        // 0.18.44：点击不再只认 bare——UC 广告页证据走 ad=true（bare=false），采集到了也不点
        if (!bare && !hotAdEvidence) return
        val last = autoRuleClickAt[pkg] ?: 0L
        if (now - last < AUTO_RULE_CLICK_GAP_MS) return
        val x = pt.first * w
        val y = pt.second * h
        if (clicker?.clickPoint(x, y) != true) return
        autoRuleClickAt[pkg] = now
        traceI("auto-rule-click $pkg ${x.toInt()},${y.toInt()}")
        val at = now
        mainHandler.postDelayed({ verifyAutoRule(pkg, at) }, AUTO_RULE_VERIFY_DELAY_MS)
    }

    /** 0.18.39：自动规则核验——已经不在原页 = 成功；仍在无文字开屏页 = 停用这条自动点（不重试） */
    private fun verifyAutoRule(pkg: String, clickedAt: Long) {
        if (autoRuleClickAt[pkg] != clickedAt) return
        // 0.18.46：点了之后前台换成别的 App（=跳进了广告落地页/别的应用）→ 这不是跳过，停用这个点
        if (foregroundPackage() != pkg) {
            EnginePrefs.clearAutoClickPoint(this, pkg)
            autoRuleClickAt.remove(pkg)
            traceD("auto-rule-failed $pkg 已离开（点了跳走），已停用")
            return
        }
        val root = currentRootOf(pkg)
        val (w, h) = realScreenPx()
        val bare = root != null && runCatching { anyWindowBareSplash(pkg, root, w, h) }.getOrDefault(false)
        if (bare) {
            EnginePrefs.clearAutoClickPoint(this, pkg)
            autoRuleClickAt.remove(pkg)
            traceD("auto-rule-failed $pkg 仍在原页，已停用")
        } else {
            traceD("auto-rule-verified $pkg")
        }
    }

    /**
     * 开屏窗口自适应（0.18.23）：见 [SplashExtend]。
     *
     * 切进 App 后 4 秒内，同包又报来一个像开屏/启动页（Splash / Launch / Loading / Startup）的 WSC，
     * 就把窗口起点顺延到这一刻（总上限 8 秒），并给热窗口补扫描预算。
     * 起因：迅雷冷启动先品牌页再出广告，hot-hit 落在 3.18s / 3.66s，4 秒窗口只剩 0.3–0.8s 余量。
     * 只延还开着的窗口（hotPkg==pkg、未点掉），不重开旧窗口；主界面闸、危险词、贴角例外、
     * 冷却等闸门全部不变，只是扫描多几秒。
     */
    private fun maybeExtendSplashWindow(pkg: String, cls: String?) {
        if (hotPkg != pkg) return
        val now = SystemClock.elapsedRealtime()
        val start = lastStateChangeAt[pkg] ?: return
        val orig = splashSwitchAt[pkg] ?: return
        if (start <= (splashClosedAt[pkg] ?: 0L)) return
        if (!SplashExtend.shouldExtend(cls, now, start, orig, SPLASH_WINDOW_MS)) return
        lastStateChangeAt[pkg] = now
        hotUntil = now + SPLASH_WINDOW_MS
        hotScanBudget = maxOf(hotScanBudget, hotScanCount + SplashExtend.EXTRA_SCAN_BUDGET)
        traceV("splash-extend $pkg cls=${cls?.substringAfterLast('.')} +${now - orig}ms")
    }

    /**
     * 进入热窗口：把系统事件合并窗口压到 50ms，并起主动扫描。
     *
     * 只在「真的切到某个 App」时调用。重复切同一个 App 会重开窗口，
     * 但主动扫描任务每次都先停旧的，不会叠出两条链。
     */
    private fun enterHotWindow(pkg: String, fromHome: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        // 服务刚连上时屏幕上停的可能是一张正常页面，不是开屏页：这段预热期一律不开热窗口。
        // 系统广告容器（见 [warmupExempt]）与「从桌面冷启动」（fromHome，0.18.37）是例外
        if (now - connectedAt < SERVICE_WARMUP_MS && !warmupExempt(pkg) && !fromHome) {
            traceV("hot-skip $pkg warmup=${now - connectedAt}ms")
            // 没开成窗就不该留下「续窗落点」，否则下一轮正常退出时会拿这个陈旧值去学习
            retryAct.remove(pkg)
            return
        }
        // 先停旧链：重复切 App 时若不停，旧任务还会在下一拍醒来，和新链叠成两条
        hotScanTask?.let { mainHandler.removeCallbacks(it) }
        hotScanTask = null
        hotPkg = pkg
        hotUntil = now + SPLASH_WINDOW_MS
        hotOpenedAt = now
        hotScanCount = 0
        hotScanBudget = HOT_MAX_SCANS
        hotHitCount = 0
        hotAdEvidence = false
        hotMissEvidence = false
        hotSawText = false
        bareShotPkg = null
        setNotifTimeout(HOT_NOTIF_TIMEOUT)
        scheduleActiveScan()
        // 记下开窗时的 Activity：这是判断「开屏页 vs 主界面」最直接的信号，
        // 但现在还不够证据做过硬闸（微博冷启动和主页同为 MainTabActivity，一刀切会误杀），
        // 所以先只记录，等真机日志攒够再定阈值
        traceV("hot-open $pkg act=${lastActivityClass[pkg].orEmpty().substringAfterLast('.')}")

        // 「指定 App 下次开屏自动抓一张」（0.17.87 真机结论：开屏只有 3~5 秒，
        // 下拉通知栏 → 更多通知 → 抓取 三步来不及）。所以把抓取时机提前到开屏窗口打开后
        // 650ms：这时广告已经渲染出来，而用户不需要做任何操作。
        //
        // 只在「这一轮没命中」时抓：命中了说明引擎已经处理掉，用户不需要快照；
        // 标记留到下一次冷启动（takePendingCapture 才消费），不会白白用掉一次机会。
        if (EnginePrefs.hasPendingCapture(this, pkg)) {
            // 0.18.39：等开屏迹象（splash-evidence）出现再抓——UC 实测 hot-open 后 650ms 还是白屏过渡帧，
            // 抓下来的快照整张全白、没法取点。现在每 650ms 看一眼，证据没出现就再等（最多 4 次）
            armPendingCapture(pkg, 0)
        }
    }

    /** 退出热窗口：还原事件合并窗口，停掉主动扫描 */
    private fun exitHotWindow(now: Long) {
        val pkg = hotPkg ?: return
        hotPkg = null
        hotUntil = 0L
        hotOpenedAt = 0L
        hotScanTask?.let { mainHandler.removeCallbacks(it) }
        hotScanTask = null
        setNotifTimeout(baseNotifTimeout)
        // 只对「续窗轮」记账：正常冷启动的开屏窗口扫满没命中很正常（广告没填充），
        // 学到它头上就会把整类 App 的续窗能力废掉。
        // 还要求这个落点看起来像 Activity：部分 App 的窗口事件只给控件类名，
        // `lastActivityClass` 会是 `android.widget.FrameLayout`——拿它当键，
        // 等于把该 App 的所有页面共用一个「空窗」标记，一次误学就全废
        val actName = retryAct.remove(pkg).orEmpty()
        if (actName.isNotEmpty() && hotHitCount == 0) {
            val learned = plainTracker.learn(pkg, actName)
            val n = plainTracker.countOf(pkg, actName)
            if (learned) {
                traceV("plain-act learn $pkg act=${actName.substringAfterLast('.')} hits=$n")
            } else if (n > 0) {
                traceV("plain-act count $pkg act=${actName.substringAfterLast('.')} hits=$n")
            }
        }
        traceV("hot-close $pkg scans=$hotScanCount hits=$hotHitCount")
        // 0.18.25：扫过、有广告迹象、却一次没命中 → 留回执给首页提示（不参与任何点击判定）
        if (MissHint.shouldRecord(hotHitCount, hotScanCount, hotMissEvidence)) {
            EnginePrefs.recordSplashMiss(this, pkg)
            traceV("splash-miss $pkg scans=$hotScanCount")
        }
        // 0.18.66：热窗口关掉后起「页内遮罩监控」的自驱动循环（页面静止没有事件也要能看）
        scheduleOverlayTick(pkg, 800L)
    }
    // —— 0.18.64：页内「遮罩弹窗」图像治理（遮罩检测 → 形状匹配点 ✕ / 返回键 → 截图核验） ——

    /**
     * 页内遮罩弹窗监控的入口（页内 = 非开屏阶段）。
     *
     * 淘宝这类弹窗无障碍树里没节点，用户建的像素规则也常对不上；换一条只看画面的路：
     * 每 [OVERLAY_GAP_MS] 截一张屏，看画面是不是突然被压暗（遮罩）+ 中间亮卡片（弹窗）。
     * 命中后在 [handleOverlayShot] 里：[ShapeFinder] 在弹窗卡片区 / 右上角小区找 ✕（圆环或纯 ✕）
     * 点击，找不到就只记 `overlay-nox` 不动手（0.18.67 起不再按返回键）；1 秒后截图核验，
     * 失败记 [OVERLAY_FAIL_COOLDOWN_MS] 冷却，不再反复点。
     */
    private fun maybeOverlayWatch(pkg: String, now: Long) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        if (pkg in blacklist || pkg == packageName) return
        if (!EnginePrefs.overlayWatchEnabled(this)) return
        if (isHot(now) || isSplashNow(pkg, now)) {
            scheduleOverlayTick(pkg, 1500L)
            return
        }
        if (pending != null || overlayPending != null) {
            scheduleOverlayTick(pkg, 1200L)
            return
        }
        if (overlayShotInFlight || pixelShotInFlight) {
            scheduleOverlayTick(pkg, 900L)
            return
        }
        if (isBadPage(pkg, now)) return
        if (lastSkipPkg == pkg && now - lastSkipAt < COOLDOWN_MS) {
            scheduleOverlayTick(pkg, 1200L)
            return
        }
        if (foregroundPackage() != pkg) return
        // 0.18.67：登录 / 账号页不做遮罩弹窗治理（大众点评 LoginLiteActivity「登录领券」不是广告）
        if (OverlayGate.isLoginLikeActivity(lastActivityClass[pkg])) return
        // 0.18.68：输入法弹出时不处理——输入 / 搜索 / 登录页的键盘会改变画面亮度画像，别在输字时乱点
        if (isImeVisible()) {
            if (imeSkipPkg != pkg) {
                imeSkipPkg = pkg
                traceV("overlay-ime $pkg 输入法已弹出，跳过")
            }
            scheduleOverlayTick(pkg, 1500L)
            return
        }
        imeSkipPkg = null
        val pm = getSystemService(PowerManager::class.java)
        if (pm != null && !pm.isInteractive) {
            // 0.18.66：熄屏不拍（省电；也不拿黑屏当画面），等它亮屏后再续
            scheduleOverlayTick(pkg, 10_000L)
            return
        }
        val gap = overlayGapFor(pkg, now)
        val last = overlayShotAt[pkg] ?: 0L
        if (last > 0L && now - last < gap) {
            scheduleOverlayTick(pkg, gap - (now - last))
            return
        }
        val ws = overlayBudgetStart[pkg] ?: 0L
        if (ws == 0L || now - ws > OVERLAY_BUDGET_WINDOW_MS) {
            if (overlayBudgetStart.size > 50) {
                overlayBudgetStart.clear()
                overlayBudgetCount.clear()
            }
            overlayBudgetStart[pkg] = now
            overlayBudgetCount[pkg] = 0
            traceV("overlay-budget-reset $pkg")
        }
        if ((overlayBudgetCount[pkg] ?: 0) >= OVERLAY_BUDGET_MAX) {
            traceV("overlay-budget $pkg count=${overlayBudgetCount[pkg]} wsAge=${now - ws}")
            scheduleOverlayTick(pkg, (ws + OVERLAY_BUDGET_WINDOW_MS - now).coerceAtLeast(500L) + 200L)
            return
        }
        overlayBudgetCount[pkg] = (overlayBudgetCount[pkg] ?: 0) + 1
        overlayShotAt[pkg] = now
        overlayShot(pkg)
        // 0.18.66：拍完自己排下一拍——页面静止、没有无障碍事件时也能继续看
        scheduleOverlayTick(pkg, gap)
    }

    /** 0.18.68：输入法窗口是否在屏（有 INPUT_METHOD 窗口就算；拿不到窗口列表当没有） */
    private fun isImeVisible(): Boolean {
        val ws = runCatching { windows?.toList() ?: emptyList() }.getOrDefault(emptyList())
        return ws.any { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }
    }

    /** 0.18.66：刚切进 App 的前 [OVERLAY_FAST_WINDOW_MS] 快节拍（2.2s）；之后放慢（6s）省电 */
    private fun overlayGapFor(pkg: String, now: Long): Long {
        val sw = lastStateChangeAt[pkg] ?: 0L
        return if (sw > 0L && now - sw <= OVERLAY_FAST_WINDOW_MS) OVERLAY_GAP_MS else OVERLAY_SLOW_GAP_MS
    }

    /**
     * 0.18.66：遮罩监控的自驱动定时器。页面完全静止时不会有无障碍事件，事件驱动的
     * [maybeOverlayWatch] 就再也不会被调用——自绘弹窗（不发送事件）就永远看不到。
     * 同 App 只排一个；到点复核前台还是它才继续。
     */
    private fun scheduleOverlayTick(pkg: String, delayMs: Long) {
        if (overlayTickScheduled.contains(pkg)) return
        overlayTickScheduled.add(pkg)
        mainHandler.postDelayed({
            overlayTickScheduled.remove(pkg)
            if (destroyed) return@postDelayed
            val now = SystemClock.elapsedRealtime()
            if (foregroundPackage() == pkg) maybeOverlayWatch(pkg, now)
        }, delayMs.coerceAtLeast(200L))
    }

    /** 发一次遮罩监控截图（普通帧与核验帧共用）：回调里交给 [handleOverlayShot] */
    private fun overlayShot(pkg: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        overlayShotInFlight = true
        val token = ++overlayShotSeq
        try {
            takeScreenshot(
                android.view.Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : QuietScreenshotCallback() {
                    override fun onFail(errorCode: Int) {
                        if (token == overlayShotSeq) overlayShotInFlight = false
                        traceV("overlay-shot-fail $pkg code=$errorCode")
                    }

                    override fun onShot(bitmap: Bitmap?) {
                        if (token != overlayShotSeq) {
                            bitmap?.recycle()
                            return
                        }
                        overlayShotInFlight = false
                        if (bitmap == null) return
                        try {
                            handleOverlayShot(pkg, bitmap)
                        } catch (t: Throwable) {
                            traceW("overlay-shot-fail $pkg", t)
                        } finally {
                            bitmap.recycle()
                        }
                    }
                },
            )
        } catch (t: Throwable) {
            if (token == overlayShotSeq) overlayShotInFlight = false
            traceW("overlay-shot-fail $pkg request-threw", t)
        }
    }

    /**
     * 遮罩监控截图到手：算亮度画像 → 有 pending 先核验 → 否则和上一张比看有没有遮罩弹窗。
     */
    private fun handleOverlayShot(pkg: String, bitmap: Bitmap) {
        if (destroyed) return
        val now = SystemClock.elapsedRealtime()
        if (foregroundPackage() != pkg) {
            traceV("overlay-skip $pkg 前台已换")
            if (overlayPending?.pkg == pkg) overlayPending = null
            return
        }
        if (isSplashNow(pkg, now)) return
        val shot = overlayLum(bitmap) ?: return
        val lum = shot.first
        val w = shot.second
        val h = shot.third
        val cur = OverlayGate.profile(lum, w, h)

        val pend = overlayPending
        if (pend != null) {
            if (now - pend.at > 5000L) {
                overlayPending = null
                return
            }
            if (pend.pkg != pkg) return
            overlayPending = null
            overlayPrev[pkg] = cur
            overlayPrevAt[pkg] = now
            if (OverlayGate.cleared(pend.before, cur)) {
                traceD("overlay-ok $pkg action=${pend.action} before=${pend.before.mean} after=${cur.mean}")
            } else {
                overlayFailUntil[pkg] = now + OVERLAY_FAIL_COOLDOWN_MS
                traceD("overlay-fail $pkg action=${pend.action} before=${pend.before.mean} after=${cur.mean}")
            }
            return
        }

        val prevAt = overlayPrevAt[pkg] ?: 0L
        val prev = if (prevAt > 0L && now - prevAt <= OVERLAY_PREV_MAX_AGE_MS) overlayPrev[pkg] else null
        val prevAct = overlayPrevAct[pkg]
        val curAct = lastActivityClass[pkg].orEmpty()
        overlayPrev[pkg] = cur
        overlayPrevAt[pkg] = now
        overlayPrevAct[pkg] = curAct
        traceV(
            "overlay-shot $pkg mean=${cur.mean} cb=${"%.2f".format(cur.centerBright)} " +
                "prev=${prev?.mean ?: -1}"
        )

        if (!OverlayGate.looksOverlay(prev, cur)) {
            if (prev != null && prev.mean - cur.mean >= 10) {
                traceV("overlay-dim $pkg prev=${prev.mean} cur=${cur.mean} cb=${"%.2f".format(cur.centerBright)}")
            }
            return
        }
        // 0.18.69：换页面前后两帧的亮度差不算遮罩——转场动画整体压暗，曾被 looksOverlay 当成遮罩；
        // 真机 0.18.68 淘宝直播首页过渡帧（204→176/179）上圆环 ✕ 误配 79.9/168 分，点了进直播间
        if (prevAct != null && prevAct != curAct) {
            traceV("overlay-act-skip $pkg prevAct=${prevAct.substringAfterLast('.')} curAct=${curAct.substringAfterLast('.')}")
            return
        }
        if (now < (overlayFailUntil[pkg] ?: 0L)) {
            traceV("overlay-cd $pkg 失败冷却中 cur=${cur.mean}")
            return
        }
        // 0.18.67：形状匹配找 ✕（圆环 ✕ / 纯 ✕）；找不到就只记一笔不动手——
        // 不再按返回键：登录弹窗等非广告遮罩也会被返回键关掉（sweep66 大众点评实测）
        val hit = ShapeFinder.find(lum, w, h)
        if (hit == null) {
            traceV("overlay-nox $pkg 无 ✕ 形状，不动手 cur=${cur.mean} cb=${"%.2f".format(cur.centerBright)}")
            saveOverlayDiag(pkg, bitmap, "nox")
            return
        }
        val px = hit.cx * bitmap.width
        val py = hit.cy * bitmap.height
        saveOverlayDiag(pkg, bitmap, "trigger")
        if (clicker?.clickPoint(px, py) == true) {
            overlayPending = OverlayPending(pkg, cur, "shape", now)
            traceD(
                "overlay-trigger $pkg action=shape kind=${hit.kind} score=${"%.1f".format(hit.score)} " +
                    "at=(${px.toInt()},${py.toInt()}) prev=${prev!!.mean} cur=${cur.mean} cb=${"%.2f".format(cur.centerBright)}"
            )
            mainHandler.postDelayed({ overlayShot(pkg) }, OVERLAY_VERIFY_DELAY_MS)
        }
    }

    /**
     * 0.18.69：把遮罩判定的那一帧存到 app 外部目录 `Android/data/<pkg>/files/diag`
     * （`getExternalFilesDir(null)/diag`，`overlay_*` 最多留 12 张，自动淘汰）——
     * 真机校准 / 复盘用（`overlay-trigger` / `overlay-nox` 都留一张）。
     * 0.18.71：改存外部目录——内置 filesDir 没 root / run-as 取不出来，外部目录 `adb pull` 可读。
     */
    private fun saveOverlayDiag(pkg: String, bitmap: Bitmap, tag: String) {
        try {
            val base = getExternalFilesDir(null) ?: filesDir
            val dir = File(base, "diag")
            val ts = System.currentTimeMillis()
            val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return
            Io.run("overlay-diag") {
                try {
                    dir.mkdirs()
                    dir.listFiles { f -> f.name.startsWith("overlay_") }
                        ?.sortedBy { it.lastModified() }?.dropLast(11)?.forEach { it.delete() }
                    val f = File(dir, "overlay_${tag}_${ts}_$pkg.png")
                    f.outputStream().use { out ->
                        copy.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                    traceV("overlay-diag-saved $pkg tag=$tag bytes=${f.length()}")
                } catch (_: Throwable) {
                } finally {
                    copy.recycle()
                }
            }
        } catch (_: Throwable) {
        }
    }

    /** 整屏按 [OVERLAY_DOWNSCALE] 步长下采样 → 亮度网格（1200 宽 → 300×652） */
    private fun overlayLum(bitmap: Bitmap): Triple<IntArray, Int, Int>? {
        val step = OVERLAY_DOWNSCALE
        val w2 = bitmap.width / step
        val h2 = bitmap.height / step
        if (w2 <= 0 || h2 <= 0) return null
        val sw = bitmap.width
        val full = IntArray(sw * bitmap.height)
        if (runCatching { bitmap.getPixels(full, 0, sw, 0, 0, sw, bitmap.height) }.isFailure) return null
        val px = IntArray(w2 * h2)
        for (y in 0 until h2) {
            val row = (y * step) * sw
            for (x in 0 until w2) px[y * w2 + x] = full[row + x * step]
        }
        return Triple(AutoRuleCapture.lumOf(px), w2, h2)
    }

    // —— 像素规则（截图取点，0.18.12） ——

    /**
     * 排一次像素规则检查：延迟 [PIXEL_CHECK_DELAY_MS] 后截一张图，和规则里的模板比对。
     *
     * 只在「当前 App / 页面 / 阶段有像素规则」时被调用（scanAndAct 的 no-hit 分支）。
     * 同一 App [PIXEL_CHECK_GAP_MS] 内只排一次，每 [PIXEL_BUDGET_WINDOW_MS] 最多
     * [PIXEL_BUDGET_MAX] 张截图——信息流页面事件很密，不设预算就是不停地截全屏图。
     */
    private fun schedulePixelCheck(pkg: String, splash: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        if (pkg in blacklist || pkg == packageName) return
        if (pixelShotInFlight) return
        val now0 = SystemClock.elapsedRealtime()
        if (now0 - (pixelCheckAt[pkg] ?: 0L) < PIXEL_CHECK_GAP_MS) return
        val winStart = pixelBudgetStart[pkg] ?: 0L
        if (winStart == 0L || now0 - winStart > PIXEL_BUDGET_WINDOW_MS) {
            if (pixelBudgetStart.size > 50) {
                pixelBudgetStart.clear()
                pixelBudgetCount.clear()
            }
            pixelBudgetStart[pkg] = now0
            pixelBudgetCount[pkg] = 0
        }
        if ((pixelBudgetCount[pkg] ?: 0) >= PIXEL_BUDGET_MAX) return
        if (pixelCheckAt.size > 50) pixelCheckAt.clear()
        pixelCheckAt[pkg] = now0
        mainHandler.postDelayed({
            val now = SystemClock.elapsedRealtime()
            // 延迟期间可能切了 App / 开始核验 / 刚被别的通道点过 / 进入误点页静默
            if (foregroundPackage() != pkg) return@postDelayed
            if (pending != null) return@postDelayed
            if (lastSkipPkg == pkg && now - lastSkipAt < COOLDOWN_MS) return@postDelayed
            if (isBadPage(pkg, now)) return@postDelayed
            val curSplash = isSplashNow(pkg, now)
            if (curSplash != splash) return@postDelayed
            val act = lastActivityClass[pkg].orEmpty()
            val rules = RuleStore.pixelRules(this, pkg, act, curSplash)
            if (rules.isEmpty()) return@postDelayed
            pixelBudgetCount[pkg] = (pixelBudgetCount[pkg] ?: 0) + 1
            startPixelShot(pkg, curSplash)
        }, PIXEL_CHECK_DELAY_MS)
    }

    /** 发一次截图请求，回调里跑模板比对 */
    private fun startPixelShot(pkg: String, splash: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        pixelShotInFlight = true
        val token = ++pixelShotSeq
        // takeScreenshot 本身可能抛（参数非法/服务状态异常，0.18.21 审查 P2-7）：
        // 不包的话 pixelShotInFlight 无人复位，之后所有像素检查被永久拦截
        try {
            takeScreenshot(
                android.view.Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : QuietScreenshotCallback() {
                    override fun onFail(errorCode: Int) {
                        if (token == pixelShotSeq) pixelShotInFlight = false
                        traceV("pixel-shot-fail $pkg code=$errorCode")
                    }

                    override fun onShot(bitmap: Bitmap?) {
                        if (token != pixelShotSeq) {
                            bitmap?.recycle()
                            return
                        }
                        pixelShotInFlight = false
                        if (bitmap == null) {
                            traceV("pixel-shot-decode-fail $pkg")
                            return
                        }
                        try {
                            handlePixelShot(pkg, splash, bitmap)
                        } catch (t: Throwable) {
                            traceW("pixel-shot-fail $pkg", t)
                        } finally {
                            bitmap.recycle()
                        }
                    }
                },
            )
        } catch (t: Throwable) {
            if (token == pixelShotSeq) pixelShotInFlight = false
            traceW("pixel-shot-fail $pkg request-threw", t)
        }
    }

    /**
     * 截图到手：逐条规则在记录点附近找模板，图案在才点。
     *
     * 只在规则自己的 App 里跑（rules 已按 app / 页面 / 阶段过滤）。
     * 动作成功才记账；图案不在时把这条规则的次数清零（冷却保留）——
     * 弹窗关掉后图案自然消失，下次再弹出来还能点，而同一个一直没关掉的弹窗
     * 超过 maxCount 次后自动停手。
     */
    private fun handlePixelShot(pkg: String, splash: Boolean, bitmap: Bitmap) {
        // 0.18.21（审查 P1-4）：销毁后的飞行回调不再往下走（点击链的终点闸）
        if (destroyed) return
        val now = SystemClock.elapsedRealtime()
        if (foregroundPackage() != pkg) {
            traceV("pixel-shot-skip $pkg 前台已换")
            return
        }
        if (isSplashNow(pkg, now) != splash) {
            traceV("pixel-shot-skip $pkg 阶段已变")
            return
        }
        if (isBadPage(pkg, now)) return
        // 0.18.21（审查 P1-6）：截图是几百毫秒前的旧帧，回调时刻与排程时刻之间
        // 世界可能已经变了。排程闭包检查过的三样东西，这里照样复查一遍——
        // 否则节点规则刚点完、核验窗里排下的像素检查会在回调里命中第二次点击
        // （同一个通用 × 图标在两个弹窗上都有时会真点出去）。
        if (pending != null) {
            traceV("pixel-shot-skip $pkg 核验窗内，不叠加像素点击")
            return
        }
        if (lastSkipPkg == pkg && now - lastSkipAt < COOLDOWN_MS) {
            traceV("pixel-shot-skip $pkg 冷却中")
            return
        }
        // 规则在排队到截图回调之间可能被改过（开关 / 删除 / 换页），重新取一次
        val rules = RuleStore.pixelRules(this, pkg, lastActivityClass[pkg].orEmpty(), splash)
        if (rules.isEmpty()) return
        // 0.18.18：搜索窗与阈值走高级设置（默认仍是 ±10%/±8%、阈值 0.90）
        val tuning = EnginePrefs.pixelTuning(this)
        val threshold = tuning.threshold
        for (rule in rules) {
            // 多模板（0.18.18）：主模板在前、附加模板依次比对，任一模板达到阈值即算命中
            val slots = RuleStore.pixelSlots(rule)
            var hitProbe: PixelProbe? = null
            var hitSlot = -1
            var bestScore = -1f
            for ((i, slot) in slots.withIndex()) {
                val tpl = PixelMatcher.decode(slot.patch) ?: continue
                val p = probePixelAt(bitmap, slot.xRatio, slot.yRatio, slot.patchRatio, tpl, tuning)
                val s = p?.score ?: -1f
                if (s > bestScore) bestScore = s
                if (p != null && s >= threshold) {
                    hitProbe = p
                    hitSlot = i
                    break
                }
            }
            val probe = hitProbe
            val gk = "$pkg|pixel:${rule.id}"
            if (probe == null) {
                ruleGate.resetCounts(gk)
                if (now - (lastPixelMissAt[pkg] ?: 0L) >= PIXEL_MISS_TRACE_GAP_MS) {
                    lastPixelMissAt[pkg] = now
                    traceV("pixel-miss $pkg id=${rule.id} best=$bestScore tpl=0/${slots.size}")
                }
                continue
            }
            val scoreText = "%.2f".format(probe.score)
            val tplTag = if (hitSlot > 0) " tpl=${hitSlot + 1}" else ""
            if (!gate(gk, rule.cooldownMs, rule.maxCount, now)) {
                traceV("pixel-gate $pkg id=${rule.id} score=$scoreText$tplTag")
                continue
            }
            if (rule.action == SkipRule.ACTION_NONE) {
                traceD("pixel-match-only $pkg id=${rule.id} score=$scoreText at=(${probe.x},${probe.y})$tplTag")
                continue
            }
            val fired = if (rule.action == SkipRule.ACTION_BACK) {
                performGlobalAction(GLOBAL_ACTION_BACK)
            } else {
                clicker?.clickPoint(probe.x.toFloat(), probe.y.toFloat()) == true
            }
            if (!fired) {
                traceD("pixel-action-fail $pkg id=${rule.id} action=${rule.action}")
                continue
            }
            commitGate(gk, now)
            lastSkipPkg = pkg
            lastSkipAt = now
            val evidence = "像素 score=$scoreText @(${probe.x},${probe.y})" +
                if (hitSlot > 0) " 模板${hitSlot + 1}" else ""
            RuleStore.noteHit(rule.id, evidence)
            scheduleHitFlush()
            runCatching { StatsStore.logEvent(this, "像素规则已点 $pkg（$evidence）") }
            traceD("pixel-hit $pkg id=${rule.id} score=$scoreText at=(${probe.x},${probe.y})$tplTag")
            if (splash) {
                // 开屏阶段命中：和节点规则一样立即关窗、记续窗凭据
                splashClosedAt[pkg] = now
                hotHitCount++
                plainTracker.forget(pkg, lastActivityClass[pkg].orEmpty())
                lastHitAt[pkg] = now
                lastHitAct[pkg] = lastActivityClass[pkg].orEmpty()
                if (hotPkg == pkg) exitHotWindow(now)
            }
            schedulePixelVerify(pkg, rule.id, hitSlot)
            return
        }
    }

    private class PixelProbe(val score: Float, val x: Int, val y: Int)

    /**
     * 在截图上找一条像素规则的模板：只在记录点附近搜（不整屏乱找）。
     *
     * 只取搜索窗口那一小块像素（Bitmap.getPixels 带区域参数），不拷整屏 12MB。
     * 返回的是屏幕像素坐标（截图与屏幕同尺寸）。
     */
    private fun probePixelAt(
        bitmap: Bitmap,
        xr: Float,
        yr: Float,
        patchRatio: Float?,
        tpl: IntArray,
        tuning: PixelTuning.Tuning,
    ): PixelProbe? {
        val w = bitmap.width
        val h = bitmap.height
        val half = ((patchRatio ?: PixelMatcher.PATCH_HALF_RATIO) * w).roundToInt().coerceAtLeast(6)
        val expCx = (xr * w).roundToInt()
        val expCy = (yr * h).roundToInt()
        val rx = (tuning.searchX * w).roundToInt()
        val ry = (tuning.searchY * h).roundToInt()
        val pad = 2
        val x0 = (expCx - rx - half - pad).coerceAtLeast(0)
        val y0 = (expCy - ry - half - pad).coerceAtLeast(0)
        val x1 = (expCx + rx + half + pad).coerceAtMost(w)
        val y1 = (expCy + ry + half + pad).coerceAtMost(h)
        val rw = x1 - x0
        val rh = y1 - y0
        if (rw < half * 2 + 1 || rh < half * 2 + 1) return null
        val pixels = IntArray(rw * rh)
        if (!runCatching { bitmap.getPixels(pixels, 0, rw, x0, y0, rw, rh) }.isSuccess) return null
        val lum = PixelMatcher.luminanceOf(pixels)
        val hit = PixelMatcher.findBest(lum, rw, rh, tpl, expCx - x0, expCy - y0, half, rx, ry) ?: return null
        return PixelProbe(hit.score, x0 + hit.cx, y0 + hit.cy)
    }

    /**
     * 点击后核验：默认 1s 后拍第一张；图案还在时隔 0.8s 再核验一次（0.18.18，
     * 页面关闭动画慢时第一张可能是旧帧）。核验只落痕、不重试点。
     */
    private fun schedulePixelVerify(pkg: String, ruleId: String, slot: Int, attempt: Int = 0) {
        mainHandler.postDelayed(
            { runPixelVerify(pkg, ruleId, slot, attempt, 0) },
            PixelVerify.delayFor(attempt),
        )
    }

    private fun runPixelVerify(pkg: String, ruleId: String, slot: Int, attempt: Int, shotRetry: Int) {
        // 0.18.21（审查 P1-4）：销毁后不再核验也不再重排——重试链的每一环都先过这道闸
        if (destroyed) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        if (pixelShotInFlight) {
            traceD("pixel-verify skip $pkg id=$ruleId 截图占用中")
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (foregroundPackage() != pkg) {
            traceD("pixel-verify ok $pkg id=$ruleId 已切走")
            return
        }
        val act = lastActivityClass[pkg].orEmpty()
        val rule = RuleStore.pixelRules(this, pkg, act, isSplashNow(pkg, now)).firstOrNull { it.id == ruleId }
        // 核验的是命中的那个模板（多模板下不能拿主模板去核验）
        val slotT = rule?.let { RuleStore.pixelSlots(it).getOrNull(slot) }
        val tpl = PixelMatcher.decode(slotT?.patch)
        if (slotT == null || tpl == null) {
            traceD("pixel-verify ok $pkg id=$ruleId 目标已消失")
            return
        }
        val tuning = EnginePrefs.pixelTuning(this)
        pixelShotInFlight = true
        val token = ++pixelShotSeq
        // 同 startPixelShot：请求本身抛异常时把占用标志复位，否则整条像素链永久卡死
        try {
            takeScreenshot(
                android.view.Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : QuietScreenshotCallback() {
                    override fun onFail(errorCode: Int) {
                        if (token == pixelShotSeq) pixelShotInFlight = false
                        // 频控等一会儿补拍一次；其它失败记无法核验（不影响记账）
                        if (CaptureRetry.shouldRetry(errorCode, shotRetry)) {
                            mainHandler.postDelayed(
                                { runPixelVerify(pkg, ruleId, slot, attempt, shotRetry + 1) },
                                PixelVerify.SHOT_RETRY_DELAY_MS,
                            )
                        } else {
                            traceD("pixel-verify inconclusive $pkg id=$ruleId code=$errorCode")
                        }
                    }

                    override fun onShot(bitmap: Bitmap?) {
                        if (token != pixelShotSeq) {
                            bitmap?.recycle()
                            return
                        }
                        pixelShotInFlight = false
                        if (bitmap == null) return
                        try {
                            val probe = probePixelAt(
                                bitmap, slotT.xRatio, slotT.yRatio, slotT.patchRatio, tpl, tuning,
                            )
                            if (probe != null && probe.score >= tuning.threshold) {
                                val next = PixelVerify.nextDelayMs(attempt, true)
                                if (next != null) {
                                    traceD("pixel-verify still $pkg id=$ruleId score=${probe.score} retry=${attempt + 1}")
                                    mainHandler.postDelayed(
                                        { runPixelVerify(pkg, ruleId, slot, attempt + 1, 0) },
                                        next,
                                    )
                                } else {
                                    traceD("pixel-verify still-final $pkg id=$ruleId score=${probe.score} tries=${attempt + 1}")
                                }
                            } else {
                                traceD("pixel-verify ok $pkg id=$ruleId tries=${attempt + 1}")
                            }
                        } catch (t: Throwable) {
                            traceW("pixel-verify-fail $pkg", t)
                        } finally {
                            bitmap.recycle()
                        }
                    }
                },
            )
        } catch (t: Throwable) {
            if (token == pixelShotSeq) pixelShotInFlight = false
            traceW("pixel-verify-fail $pkg request-threw", t)
        }
    }

    /** 改系统事件合并窗口；服务未连接或系统拒绝时静默跳过 */
    private fun setNotifTimeout(ms: Long) {
        try {
            val info = serviceInfo ?: return
            if (info.notificationTimeout == ms) return
            info.notificationTimeout = ms
            setServiceInfo(info)
        } catch (t: Throwable) {
            traceW("notif-timeout-fail $ms", t)
        }
    }

    /** 排下一次主动扫描；窗口过期、次数用完、或已经切走就停 */
    private fun scheduleActiveScan() {
        if (hotPkg == null) return
        val task = Runnable {
            hotScanTask = null
            val now = SystemClock.elapsedRealtime()
            val pkg = hotPkg ?: return@Runnable
            if (now > hotUntil) {
                exitHotWindow(now)
                return@Runnable
            }
            if (hotScanCount >= hotScanBudget) {
                traceV("hot-budget $pkg ${hotScanCount}")
                exitHotWindow(now)
                return@Runnable
            }
            // 计数统一在 scanAndAct 里做：事件路径也在消耗同一份预算
            try {
                activeScan(pkg, now)
            } catch (t: Throwable) {
                traceW("hot-scan-fail", t)
            }
            scheduleActiveScan()
        }
        hotScanTask = task
        mainHandler.postDelayed(task, HOT_SCAN_INTERVAL_MS)
    }

    /**
     * 主动扫描一次：不等事件，自己取当前窗口的 root。
     *
     * 只有三条前置条件同时成立才扫：还在热窗口、前台仍是这个包、窗口 root 读得到。
     * 任何一条不成立就安静返回——这里每秒跑八次，不能有副作用。
     */
    private fun activeScan(pkg: String, now: Long) {
        // 桌面/系统界面一律不扫：它们的窗口里全是图标，任何启发式都会误判
        if (pkg in blacklist || pkg == packageName) return
        if (!isHot(now)) return
        if (lastFgPkg != null && lastFgPkg != pkg) return
        if (!isSplashNow(pkg, now)) return
        // 0.18.8（P2-22 轻量优化）：事件路径刚扫过（ACTIVE_SCAN_GAP_MS 内），这次主动扫描跳过——
        // 有事件驱动的页面不再被两条路径各遍历一遍整树；静态开屏页没有事件，主动扫描照常兜底。
        if (now - (lastEventScanAt[pkg] ?: 0L) < ACTIVE_SCAN_GAP_MS) return
        val root = currentRootOf(pkg) ?: return
        if (root.packageName?.toString() != pkg) return
        scanAndAct(pkg, root, now, true, "$pkg/${root.className ?: ""}")
    }

    private fun windowKeyFor(pkg: String, event: AccessibilityEvent, root: AccessibilityNodeInfo): String =
        "$pkg/${event.className ?: root.className ?: ""}"

    /**
     * 核验：在**同一个 App 的**窗口里再找一遍，目标消失才算跳过成功，否则手势补刀。
     *
     * 以前这里遍历所有窗口（含浮层、输入法），同一份规则套到别的窗口上，命中就补刀，
     * 那是实打实的跨应用误点。规则按 App 建，核验也只认那个 App。
     */
    private fun verifySkip() {
        // 这个方法由 postDelayed 反复调度：异常没人接盘就是整个进程倒下，
        // 而进程一死无障碍服务跟着掉线。补刀手势、跨窗口读节点都在这条路上
        try {
            verifySkipOnce()
        } catch (t: Throwable) {
            traceW("verify-fail", t)
            pending = null
        }
    }

    private fun verifySkipOnce() {
        val p = pending ?: return
        // 0.18.6（P1-10）：核验重新读节点属性前先清上一轮缓存——同一 Activity 内
        // 内容变化（Fragment/Compose/列表刷新）时节点对象可能被复用，缓存里是旧文本/旧坐标
        factsCache.clear()

        val found = when {
            // 0.18.6（P1-4）：按记录时的窗口 + 位置桶 + 类名做完整复核，任一不符
            // 都视为原目标已消失，不在已经变了样的页面上补点
            p.path != null -> findByPathAnyWindow(p.pkg, p.path, p.winId)
                ?.takeIf { pathIdentityOk(it, p) }
                ?.let { Triple(it, p.pkg, "path") }
            // 右上角启发式的节点不在任何扫描器的规则集里（CORNER_RULE 是虚拟规则），
            // 走 findUserTargetInAnyWindow 永远返回 null，等于「点完就记账」——
            // 点错了也照记成功。这里用同一个启发式复核：还在就补刀
            p.ruleId == CORNER_RULE.id -> currentRootOf(p.pkg)?.let { r ->
                val (cw, ch) = realScreenPx()
                CornerSkipFinder.find(r, cw, ch, factsCache)?.let { Triple(it, p.pkg, "corner") }
            }
            // 内置规则与手输关键字（下表外的两族）都不在 userScanner 里：拿
            // findUserTargetInAnyWindow 去查必然返回 null，于是「点完就记账」——
            // 点没点掉都算成功。0.17.37 之前统计里那条「设置 1 次」就是这么来的：
            // 设置页里出现「跳过」被当成开屏按钮，点了一下页面没变，照样记了一次。
            // 这里改用同一个内置扫描器复核，还在就不记账、走补刀。
            isBuiltinRuleId(p.ruleId) -> {
                // 页面已经换掉 = 点击生效了。新页面上同样的字不是「目标还在」，
                // 拿它去补刀就是往正文里点一下
                //
                // 0.18.7：页面身份必须两侧都已知且一致才复核。以前 p.act 为空（部分 App 的
                // WSC 不带类名）时这条检查直接放过 → 新页面同位置出现同样的字（探针 S1：
                // MainActivity 的「跳过」和开屏页同一矩形）被判「目标还在」，补刀 retry 用
                // clickPoint 点中主界面按钮。读不到页面身份就不补点（宁可漏跳）。
                val cur = lastActivityClass[p.pkg].orEmpty()
                if (p.act.isEmpty() || cur.isEmpty() || cur != p.act) null
                else findBuiltinTarget(p.pkg, p.ruleId, p.rectKey)
            }
            else -> findUserTargetInAnyWindow(p.pkg, p.ruleId)
                ?.takeIf { userIdentityOk(it.first, p) }
        }
        if (found == null) {
            val appCtx = applicationContext
            val now = SystemClock.elapsedRealtime()
            // 目标不在了，但「不在了」有两种：真的跳过成功，或者点进了广告落地页/应用商店。
            // 后者以前同样记成「已跳过」，统计因此虚高——0.17.33 那次「我的」页误点就是
            // 这样进的榜单。判据只看包名：跳到商店/浏览器时前台已经换成别人的包。
            val fg = foregroundPackage()
            // 系统广告容器（0.17.48）：开屏渲染在容器自己的包名里，点掉之后前台回到宿主 App。
            // 这里的「跨包」正是成功的样子，不是点进广告——真按 off-app 处理的话，
            // 统计会记成「疑似点进广告」，容器页还会被拉黑 10 分钟，下一次开屏直接不动作。
            val outcome = VerifyJudge.classify(p.pkg, fg, SYSTEM_AD_GATEWAYS, homePkgs)
            if (outcome == VerifyOutcome.USER_LEFT) {
                // 0.18.21（审查 P1-5）：核验窗内用户自己回了桌面——点进广告落地页
                // 去的是别的 App/浏览器/商店，回桌面的只能是用户动作。不拉黑
                // （否则读不到 Activity 的 App 整包静默 10 分钟）、不记误报统计、
                // 也不计 verified（跳没跳成无从判断，宁可漏记）
                traceD("user-left ${p.pkg} → $fg（用户切走），不拉黑不记账")
                splashClosedAt[p.pkg] = now
                pending = null
                return
            }
            if (outcome == VerifyOutcome.OFF_APP) {
                traceD("off-app ${p.pkg} → $fg，不计入跳过")
                markBadPage(p.pkg, now)
                Io.run("stats-insert") {
                    StatsStore.logEvent(appCtx, "疑似点进广告：${p.pkg} → $fg")
                }
                // 早退：下面那行 verified 是给「真的跳过了」准备的，这里不能也打一遍
                splashClosedAt[p.pkg] = now
                pending = null
                return
            }
            if (landedOnAdPage(p, now)) {
                // 同包落地页（0.17.40）：目标没了、包名也没变，但新页面上是「立即下载」
                // 这类 CTA —— 那不是跳过了广告，是被带进了广告。以前这里会直接记账，
                // 统计虚高、落地页也不进黑名单。
                // 不能靠 Activity 名判断换页：实测部分 App 的 WSC 事件不带类名，
                // `lastActivityClass` 一直是空的（受控 App 的日志就是 `act=` 空）。
                traceD("landing ${p.pkg} 新页面出现下载类 CTA，疑似点进广告，不记账")
                markBadPage(p.pkg, now)
                Io.run("stats-insert") {
                    StatsStore.logEvent(appCtx, "疑似点进广告：${p.pkg}（同包落地页）")
                }
                splashClosedAt[p.pkg] = now
                pending = null
                return
            }
            // 容器命中时记到宿主名下：否则统计里会出现 com.miui.systemAdSolution
            // 这个用户完全看不懂的名字，而真正被跳过的是宿主 App 的开屏
            val statsPkg = VerifyJudge.statsPackage(p.pkg, fg, outcome)
            // 过渡页回撤（0.17.60，design.md 第 18 条）：
            // 清理大师冷启动时，`splash-common-text` 先点掉启动页自带的「跳过」并记了一次
            // `verified`，86ms 后真正的 `SplashAdActivity` 才出现、又被点掉一次。前一次点的
            // 不是广告，统计里却算了一次「已跳过广告」。
            //
            // 判据：同一 App 两秒内连着 verified 两次，且**前一次点的时候页面上没有任何
            // 广告迹象**（无 SDK 资源名前缀、无「广告」字样、无倒计时数字）。
            // 不靠 Activity 名——很多 App 的窗口事件不带类名，这条判据对它们直接失效。
            // 有一点广告迹象就不撤：宁可多记一次，也不把真广告从统计里抹掉。
            val detail = p.detail
            val adEv = p.adEvidence
            Io.run("stats-insert") {
                val db = StatsDb.get(appCtx)
                val prevId = demoter.demoteTarget(p.pkg, now)
                if (prevId > 0L) {
                    val removed = runCatching { db.deleteById(prevId) }.getOrDefault(false)
                    traceD("demote-page-skip ${p.pkg} 上一条无广告迹象 removed=$removed")
                    StatsStore.logEvent(appCtx, "过渡页跳过：${p.pkg}")
                }
                val id = db.insert(statsPkg, detail)
                // 写失败时 insert() 只返回 -1，不抛异常；不回读就完全不知道这条丢了。
                // 0.17.62 那轮「verified 照打、库里不涨」缺的就是这一行。
                if (id <= 0L) traceW("stats-insert-fail ${statsPkg} 「$detail」 两次写入都被拒")
                demoter.record(p.pkg, id, now, !adEv)
            }
            splashClosedAt[p.pkg] = now
            traceD("verified ${p.pkg} 「$detail」 (attempts=${p.attempts})")
            pending = null
            return
        }
        if (p.attempts >= p.maxRetry) {
            // 带上节点形态：下次再出现「点了不生效」，这几项决定该往哪儿查——
            // clickable=false 说明只剩坐标点击可用，bounds 出屏说明中心点本来就没打中，
            // cls 是自定义 View 说明点的是容器而不是按钮本体
            val shape = runCatching {
                val r = Rect()
                found.first.getBoundsInScreen(r)
                "cls=${found.first.className} clickable=${found.first.isClickable} " +
                    "bounds=(${r.left},${r.top},${r.right},${r.bottom})"
            }.getOrNull() ?: "cls=?"
            traceD("giveup ${p.pkg} 「${p.detail}」目标仍在(${found.second}, $shape), 已补刀${p.attempts}次不记账")
            dumpTree(rootInActiveWindow, p.pkg, "giveup")
            pending = null
            return
        }
        // 0.18.6（P1-5）：返回键规则不补刀——补刀只能按坐标点击，页面已变就是误点。
        // 直接放弃、不记账（宁可漏跳）。
        if (p.action == SkipRule.ACTION_BACK) {
            traceD("giveup ${p.pkg} 「${p.detail}」返回键规则不补刀")
            pending = null
            return
        }
        p.attempts++
        val rect = Rect()
        found.first.getBoundsInScreen(rect)
        if (!rect.isEmpty) {
            val ok = clicker?.clickPoint(rect.exactCenterX(), rect.exactCenterY()) ?: false
            traceD("retry#${p.attempts} ${p.pkg} gesture ok=$ok win=${found.second}")
        }
        mainHandler.postDelayed({ if (pending === p) verifySkip() }, VERIFY_DELAY_MS)
    }

    /** 路径规则复核的身份校验：类名与位置桶都要与点击时一致（0.18.6，P1-4；判据在 [PendingIdentity.pathOk]） */
    private fun pathIdentityOk(node: AccessibilityNodeInfo, p: PendingSkip): Boolean {
        val cls = runCatching { node.className?.toString() }.getOrNull().orEmpty()
        val rk = runCatching { rectKeyOf(node) }.getOrNull().orEmpty()
        return PendingIdentity.pathOk(cls, rk, p.nodeCls, p.rectKey)
    }

    /** 用户规则复核的身份校验：页面（已知时）与位置桶都要与点击时一致（判据在 [PendingIdentity.userOk]） */
    private fun userIdentityOk(node: AccessibilityNodeInfo, p: PendingSkip): Boolean {
        val curAct = lastActivityClass[p.pkg].orEmpty()
        val rk = runCatching { rectKeyOf(node) }.getOrNull().orEmpty()
        return PendingIdentity.userOk(rk, p.act, curAct, p.rectKey)
    }

    /**
     * 当前前台包名：活动窗口优先，读不到退回最近一次窗口事件记下的包。
     *
     * 核验时用它区分「真跳过」和「点进广告落地页」——跳到应用商店/浏览器时，
     * 活动窗口已经换成了别人的包，而 lastFgPkg 在 WSC 里同步更新，两条路都能取到。
     */
    private fun foregroundPackage(): String? {
        val r = runCatching { rootInActiveWindow }.getOrNull()
        val p = r?.packageName?.toString()
        if (p != null && p != SYSTEM_UI_PKG) return p
        return lastFgPkg?.takeIf { it != SYSTEM_UI_PKG }
    }

    /**
     * 误点页静默的 key。
     *
     * 首选 `包名/Activity`——同一个 App 里别的页面不该被连坐。但部分 App 的窗口事件
     * 不带类名（`lastActivityClass` 为空，受控 App 里 `hot-open ... act=` 后面就是空），
     * 以前这种情形直接 return，等于「静默 10 分钟」对这些 App 从来没生效过。
     * 拿不到页面名时退到包名级 key：代价是十分钟内整个 App 不再自动跳，
     * 换来的是「点错一次之后不会接着在该页面上点」。
     */
    private fun badPageKey(pkg: String): String {
        val act = lastActivityClass[pkg].orEmpty()
        return if (act.isEmpty()) "$pkg/*" else "$pkg/$act"
    }

    /**
     * 当前页面（或这个 App）是否处在「刚疑似点错、暂时别动」的静默期。
     *
     * 两个 key 都查：包名级覆盖「读不到 Activity」时打下的标记，页面级覆盖正常标记。
     * 只查其一的话，标记时与查询时的 key 可能对不上，静默就漏了。
     */
    private fun isBadPage(pkg: String, now: Long): Boolean {
        var hit = false
        val act = lastActivityClass[pkg].orEmpty()
        val keys = if (act.isEmpty()) listOf("$pkg/*") else listOf("$pkg/*", "$pkg/$act")
        for (k in keys) {
            val until = badPageUntil[k] ?: continue
            if (until <= now) badPageUntil.remove(k) else hit = true
        }
        return hit
    }

    private fun markBadPage(pkg: String, now: Long) {
        // 0.18.21（审查 P2-10）：超限不再 clear() 一刀切——那一刀会把仍生效的
        // 误点页静默标记整个清掉，保护失效后恢复动手，方向正好与
        // 「宁可漏跳不可误点」相反。改为：先清**已过期**的；还超限才裁
        // 「到期最早」的条目（保护期最短的先走），保住保护期最长的那些。
        if (badPageUntil.size >= BAD_PAGE_MAX) {
            badPageUntil.entries.removeAll { it.value <= now }
            while (badPageUntil.size >= BAD_PAGE_MAX) {
                val victim = badPageUntil.entries.minByOrNull { it.value } ?: break
                badPageUntil.remove(victim.key)
            }
        }
        badPageUntil[badPageKey(pkg)] = now + BAD_PAGE_MS
    }

    /** 某个包名的可用窗口根：活动窗口优先，取不到再走窗口列表兜底 */
    private fun currentRootOf(pkg: String): AccessibilityNodeInfo? {
        val r = runCatching { rootInActiveWindow }.getOrNull()
        if (r != null && r.packageName?.toString() == pkg) return r
        return activeWindowRoot(pkg)
    }

    /**
     * 判断两次取到的是不是同一个窗口的根。
     *
     * 为什么不用 [AccessibilityNodeInfo.equals]：跨版本语义不完全一致（有的比
     * connectionId + windowId，有的还要比 sourceNodeId），拿不准就不依赖。
     * 几何 + 类名 + 子节点数三者相同，在实践中已经足够——误判成同一个只是少扫一次，
     * 误判成不同也只是多扫一次树，两种代价都可接受，不像重复点击那样不可逆。
     */
    private fun sameRoot(a: AccessibilityNodeInfo, b: AccessibilityNodeInfo): Boolean {
        if (a === b) return true
        val ra = Rect()
        val rb = Rect()
        runCatching { a.getBoundsInScreen(ra) }
        runCatching { b.getBoundsInScreen(rb) }
        return ra == rb && a.className == b.className && a.childCount == b.childCount
    }

    /**
     * 活动窗口的 root，作为 [rootInActiveWindow] 的兜底。
     *
     * 部分 ROM 上 rootInActiveWindow 返回 null，但 getWindows() 里的窗口 root 是可读的
     * （抓快照走的就是这条路）。没有这个兜底，整条规则链路会安静地不工作。
     */
    private fun activeWindowRoot(preferredPkg: String?): AccessibilityNodeInfo? {
        val wins = runCatching { windows?.toList() ?: emptyList() }.getOrDefault(emptyList())
        if (wins.isEmpty()) return null
        val ordered = wins.sortedByDescending { it.isActive }
        // 先按事件里的包名精确匹配，再退为「任意不是自己的窗口」：窗口 root 的
        // packageName 在部分 ROM 上读不出来，硬要用它判包名会把唯一可用的窗口丢掉
        for (w in ordered) {
            val r = runCatching { w.root }.getOrNull() ?: continue
            val p = runCatching { r.packageName?.toString() }.getOrNull()
            if (p == null) continue
            if (p == packageName || p in blacklist) continue
            if (preferredPkg == null || p == preferredPkg) return r
        }
        for (w in ordered) {
            val r = runCatching { w.root }.getOrNull() ?: continue
            val p = runCatching { r.packageName?.toString() }.getOrNull()
            if (p == packageName || (p != null && p in blacklist)) continue
            return r
        }
        return null
    }

    /**
     * 开屏窗口用的词表扫描器：内置默认词（可开关）+ 手输命中词，带排除词。
     *
     * 缓存键只含词表版本与内置开关（0.18.34：0.18.32 关键字全局后去掉包名，
     * 切 App 不再重建同一份扫描器）；改词或拨开关下一次事件就生效。
     * **只在开屏窗口内调用**——这是它不会在聊天页、信息流里动手的唯一保证。
     */
    private fun keywordScannerFor(): NodeScanner? {
        val kwVer = KeywordStore.version(this)
        val builtinOn = EnginePrefs.builtinWordsEnabled(this)
        val key = "$kwVer|$builtinOn"
        if (key != kwKey) {
            kwKey = key
            // 0.18.32：开屏关键字对所有 App 生效（activeWords）；只有页内规则才按 App 分
            val (hits, excludes) = KeywordStore.activeWords(this)
            val rules = ArrayList<SkipRule>()
            if (builtinOn) rules.addAll(BuiltinRules.defaults())
            // 只有命中词才有意义；只写了排除词时没有可命中的东西，整组不建。
            // allowCenter：用户手输的词免位置闸——他要点的就是这个，开屏按钮也常在中央。
            // cooldownMs：点掉开屏后往往会进到下一个页面，那里若也有同一个词（如 App 名），
            // 不设冷却就会连着点第二下，所以给 3 秒
            if (hits.isNotEmpty()) {
                rules.add(
                    // 0.18.34：规则 id 用常量 kw（不再带包名）；不同 App 的计数/冷却由真实 gateKey "$pkg|kw" 分开
                    SkipRule(id = BuiltinRules.KEYWORD_RULE_ID, patterns = hits, allowCenter = true, cooldownMs = 3000L),
                )
            }
            kwScanner = if (rules.isEmpty()) null else NodeScanner(rules, factsCache, excludes).also {
                it.verbose = true
            }
        }
        return kwScanner
    }

    /**
     * 只在属于 [pkg] 的窗口里找规则目标。
     *
     * 没有该 App 的节点规则（点击来自结构路径或坐标规则）时直接返回 null，
     * 不拿别的规则去凑——凑出来的那个控件没人要，补刀点下去就是误点。
     */
    private fun findUserTargetInAnyWindow(pkg: String, ruleId: String? = null): Triple<AccessibilityNodeInfo, String, String>? {
        val scanner = userScanner?.takeIf { userScannerPkg == pkg } ?: return null
        val (w, h) = realScreenPx()
        // getWindows() 是平台类型，服务刚起来时可能为 null
        val wins = runCatching { windows?.toList() ?: emptyList() }.getOrDefault(emptyList())
        for (window in wins) {
            val root = window.root ?: continue
            if (root.packageName?.toString() != pkg) continue
            val hit = scanner.findSkipTarget(root, w, h) ?: continue
            // 只认触发本次动作的那条规则：点完跳到新页面后，扫描器已换成新页面的规则，
            // 拿新规则去「核验」会命中一个新目标然后补刀——那是实打实的跨页误点
            if (ruleId != null && hit.second.id != ruleId) continue
            return Triple(hit.first, pkg, "win#${window.id}")
        }
        return null
    }

    /**
     * 是不是内置词表 / 手输关键字这一类规则。
     *
     * 这两族都不在 [userScanner] 里（内置词表在 [kwScanner]，手输词也在同一个扫描器里，
     * 规则 id 是 [BuiltinRules.KEYWORD_RULE_ID]），所以核验时不能用 findUserTargetInAnyWindow。
     */
    private fun isBuiltinRuleId(ruleId: String): Boolean =
        ruleId == BuiltinRules.KEYWORD_RULE_ID || ruleId.startsWith("kw:") || ruleId in BuiltinRules.ids

    /**
     * 核验内置规则 / 手输关键字命中：用同一个扫描器在同一批窗口里再找一遍。
     *
     * 返回非 null 表示「目标还在」，调用方会补刀或放弃；返回 null 才算真的跳掉了。
     * 注意这里必须按 [ruleId] 过滤：点完页面可能已经换掉，扫描器会按新页面重建规则，
     * 拿新规则的结果去判「还在」会命中一个不相干的新目标，然后补刀——跨页误点。
     */
    private fun findBuiltinTarget(
        pkg: String,
        ruleId: String,
        rectKey: String,
    ): Triple<AccessibilityNodeInfo, String, String>? {
        // 0.18.34：内置词表开关关掉后，内置规则族无从复核（退回按已跳过）；
        // 手输关键字仍在扫描器里，照常复核（旧实现一关开关把用户词也跳过了）
        if (!BuiltinRules.scannerVerifyAllowed(ruleId, EnginePrefs.builtinWordsEnabled(this))) return null
        val scanner = keywordScannerFor() ?: return null
        val (w, h) = realScreenPx()
        val roots = ArrayList<AccessibilityNodeInfo>(3)
        currentRootOf(pkg)?.let { roots.add(it) }
        val wins = runCatching { windows?.toList() ?: emptyList() }.getOrDefault(emptyList())
        for (window in wins) {
            val r = runCatching { window.root }.getOrNull() ?: continue
            if (runCatching { r.packageName?.toString() }.getOrNull() != pkg) continue
            if (roots.any { sameRoot(it, r) }) continue
            roots.add(r)
        }
        for (r in roots) {
            val hit = runCatching { scanner.findSkipTarget(r, w, h) }.getOrNull() ?: continue
            if (hit.second.id != ruleId) continue
            // 同一条规则命中了另一个位置：那不是「按钮没点掉」，是页面上别处出现了同样的字
            if (rectKey.isNotEmpty() && rectKeyOf(hit.first) != rectKey) {
                traceV("verify-other $pkg 规则=$ruleId 位置不同")
                continue
            }
            return Triple(hit.first, pkg, "builtin")
        }
        return null
    }

    /**
     * 点完之后是不是被带进了同包的广告落地页。
     *
     * 判据三件事同时成立：
     * 1. 目标已经消失（调用方已在 `found == null` 分支里，这里不再重复判）；
     * 2. 前台仍是同一个包——跨包由 `off-app` 那条判据负责，这里只管它管不到的情形；
     * 3. 点击后 3 秒内，且页面上出现下载/安装类 CTA。
     *
     * 为什么不用 Activity 名判「换页」：实测部分 App 的 WSC 事件不带类名，
     * `lastActivityClass` 一直是空的（受控 App 的 `hot-open` 日志里 `act=` 就是空），
     * 靠它判断换页等于这条判据永不生效。
     *
     * 只认「立即下载」这类广告落地页专属说法，不收「打开」「查看」「购买」——
     * 那些在正常首页上到处都是，收进来会让真跳过也不记账。
     */
    private fun landedOnAdPage(p: PendingSkip, now: Long): Boolean {
        // 只在点击后 3 秒内看：再往后用户可能自己点了别的地方，
        // 那时页面上的东西不该算在这次点击头上
        val since = if (lastSkipAt > 0) now - lastSkipAt else Long.MAX_VALUE
        if (since > LANDING_CHECK_MS) return false
        if (foregroundPackage() != p.pkg) return false
        val root = currentRootOf(p.pkg) ?: return false
        return containsAdCta(root, 0)
    }

    /**
     * 这一页有没有广告迹象——**只服务统计口径，不参与点击**。
     *
     * 三条任一成立就算「像广告」，判定故意偏宽：判宽了顶多多记一次，
     * 判窄了会把真广告当成过渡页从统计里撤掉。
     *
     * 1. 命中节点本身或往上三层的资源名带广告 SDK 前缀；
     * 2. 树里出现「广告 / 推广 / Sponsored」这类字样；
     * 3. 树里出现 1–3 位纯数字（倒计时）。
     *
     * 实测依据（0.17.52 那次清理大师）：点在启动页自带的「跳过」上，页面里既没有
     * SDK 资源名，也没有广告字样，几毫秒后真正的 `SplashAdActivity` 才出现。
     */
    /**
     * 粗略统计页面节点数，只用来区分「开屏页」和「主界面」。
     *
     * 数到上限就停，不追求精确值——开屏页一般几十个节点，主界面成百上千，
     * 阈值取 [USERFREE_MAINSCREEN_NODES] 足够把两类分开。
     */
    private fun nodeCountOf(root: AccessibilityNodeInfo?): Int {
        root ?: return 0
        var n = 0
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty() && n <= USERFREE_MAINSCREEN_NODES) {
            val cur = queue.removeFirst()
            n++
            val c = runCatching { cur.childCount }.getOrDefault(0)
            for (i in 0 until minOf(c, 20)) {
                runCatching { cur.getChild(i) }.getOrNull()?.let { queue.add(it) }
            }
        }
        return n
    }

    /**
     * 「跳过类」开屏文本规则：内置跳过词 + 倒计时两族 + 关闭词/X 两族（0.18.13）。
     * 这几族都要过「页面像主界面就不点」的闸（[inAppPage]）。
     */
    private fun isSplashTextRule(id: String): Boolean = CornerGate.isSplashTextRuleId(id)

    /**
     * 贴角小按钮能否破主界面闸（0.18.24）：
     * - 「跳过 / 倒计时」无条件享贴角例外（0.18.11 京东实测）；
     * - 「关闭词 / X 符号」还要页面带广告证据（[hasAdEvidence]）才放行——没证据的首页角落关闭钮仍被拒（0.18.13 防线保留）。
     */
    private fun cornerExceptionAllowed(
        id: String,
        root: AccessibilityNodeInfo?,
        hit: AccessibilityNodeInfo?,
    ): Boolean {
        if (CornerGate.alwaysAllowed(id)) return true
        if (!CornerGate.closeNeedsEvidence(id) || root == null || hit == null) return false
        return hasAdEvidence(root, hit)
    }

    /**
     * 这一页像不像 App 主界面/业务页（0.18.0）。
     *
     * 只数前 60 个节点：开屏页个位数，主界面第一批子节点就几十个，
     * 数到 60 还没有定论时就按「像主界面」处理（宁可漏跳）。
     * 判据本身在 [NodeGates.looksLikeMainPage]，这里只负责采类名。
     */
    private fun inAppPage(root: AccessibilityNodeInfo?): Boolean {
        root ?: return false
        var n = 0
        val classes = ArrayList<String>(48)
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty() && n <= PAGE_SHAPE_MAX_NODES) {
            val cur = queue.removeFirst()
            n++
            runCatching { cur.className?.toString() }.getOrNull()?.let { if (it.isNotEmpty()) classes.add(it) }
            val c = runCatching { cur.childCount }.getOrDefault(0)
            for (i in 0 until minOf(c, 20)) {
                runCatching { cur.getChild(i) }.getOrNull()?.let { queue.add(it) }
            }
        }
        return NodeGates.looksLikeMainPage(n, classes)
    }

    /**
     * 0.18.63：这棵树里有没有文字（text 或 contentDescription）。
     *
     * 只看前 [PAGE_SHAPE_MAX_NODES] 个节点就够——业务页第一批子节点里就全是文字；
     * 用来给裸页截图证据把关：本轮扫到过文字 → 已经进了业务页，不是开屏广告阶段。
     */
    private fun treeHasAnyText(root: AccessibilityNodeInfo?): Boolean {
        root ?: return false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var n = 0
        while (queue.isNotEmpty() && n <= PAGE_SHAPE_MAX_NODES) {
            val cur = queue.removeFirst()
            n++
            val t = runCatching { cur.text?.toString() }.getOrNull()
            val d = runCatching { cur.contentDescription?.toString() }.getOrNull()
            if (!t.isNullOrBlank() || !d.isNullOrBlank()) return true
            val c = runCatching { cur.childCount }.getOrDefault(0)
            for (i in 0 until minOf(c, 20)) {
                runCatching { cur.getChild(i) }.getOrNull()?.let { queue.add(it) }
            }
        }
        return false
    }

    /**
     * 命中节点是不是「贴右上角的小按钮」（0.18.11，主界面闸的例外）。
     *
     * 判据本体是 [NodeGates.cornerSkipButton]：右缘贴屏右、顶缘贴屏顶，宽 ≤ 屏宽 40%、
     * 高 ≤ 屏高 16%。页内右上「跳过」带边距（探针 N5：top 40dp / right 24dp）不满足。
     */
    private fun isCornerSkipHit(node: AccessibilityNodeInfo?, w: Int, h: Int): Boolean {
        node ?: return false
        val r = Rect()
        val ok = runCatching { node.getBoundsInScreen(r) }.isSuccess
        if (!ok) return false
        return NodeGates.cornerSkipButton(r.left, r.top, r.right, r.bottom, w, h)
    }

    private fun hasAdEvidence(root: AccessibilityNodeInfo?, hit: AccessibilityNodeInfo): Boolean {

        var cur: AccessibilityNodeInfo? = hit
        var depth = 0
        while (cur != null && depth < 4) {
            val vid = runCatching { cur?.viewIdResourceName }.getOrNull()
            if (vid != null && hasAdPrefix(vid)) return true
            cur = runCatching { cur?.parent }.getOrNull()
            depth++
        }
        return treeHasAdEvidence(root)
    }

    /**
     * 页面级广告迹象：整棵树里有没有广告字样 / 广告 SDK 前缀的 viewId / 倒计时数字 + 跳过文案。
     *
     * 0.18.25 从 [hasAdEvidence] 抽出：命中后的核验口径不变（第一条走命中节点祖先，再看整树），
     * 开屏窗口「没命中但有广告迹象」的漏跳回执取证（[MissHint]）也复用这一份，不另写一套判据。
     */
    private fun treeHasAdEvidence(root: AccessibilityNodeInfo?): Boolean {
        if (root == null) return false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        var digit = false
        var skipLike = false
        while (queue.isNotEmpty() && visited < AD_EVIDENCE_MAX_NODES) {
            val n = queue.removeFirst()
            visited++
            val t = runCatching { n.text?.toString() }.getOrNull()?.trim()
            if (t != null && (t.contains("跳过") || t.contains("关闭"))) skipLike = true
            // 0.18.34：广告词按词长放宽（原来统一 t.length<=6，把 sponsored / advertisement 卡死）
            if (BuiltinRules.adTextHint(t)) return true
            if (t != null && t.length <= 3) {
                // 0.18.6（codex 审查 P1-7）：1~3 位纯数字单独不算广告证据——页码、未读数、
                // 价格、评分、时间都会命中，userfree 规则的主界面保护（!adEv）因此失效。
                // 数字只有配合「跳过 / 关闭」类文案（倒计时语境）才算。
                if (t.all { it.isDigit() }) digit = true
            }
            val vid = runCatching { n.viewIdResourceName }.getOrNull()
            if (vid != null && hasAdPrefix(vid)) return true
            val c = runCatching { n.childCount }.getOrDefault(0)
            for (i in 0 until minOf(c, 64)) {
                runCatching { n.getChild(i) }.getOrNull()?.let { queue.add(it) }
            }
        }
        return digit && skipLike
    }

    /**
     * 页面级广告迹象（0.18.33）：主窗口没看到时，再看同包其它窗口。
     *
     * 只读，只服务漏跳回执与自动快照取证（不参与点击）。最多看 [MAX_EXTRA_WINDOWS] 个同包窗口。
     */
    private fun anyWindowHasAdEvidence(pkg: String, root: AccessibilityNodeInfo): Boolean {
        if (treeHasAdEvidence(root)) return true
        var extra = 0
        val wins = runCatching { windows?.toList() ?: emptyList() }.getOrDefault(emptyList())
        for (w in wins) {
            if (extra >= MAX_EXTRA_WINDOWS) break
            val r = runCatching { w.root }.getOrNull() ?: continue
            if (sameRoot(r, root)) continue
            if (runCatching { r.packageName?.toString() }.getOrNull() != pkg) continue
            extra++
            if (treeHasAdEvidence(r)) return true
        }
        return false
    }

    /**
     * 0.18.34：纯图开屏的取证（只读，不参与点击）。
     *
     * 纯图片开屏的树里没有广告词、没有倒计时数字、没有 SDK 前缀 viewId，旧证据三条全空 →
     * 漏跳回执与自动快照都不触发。这里补一条「非主界面 + 有 ≥50% 屏面积的图片/视频节点」
     * 的证据，让图片型开屏也能进「漏跳 → 自动快照 → 长按建像素规则」闭环。
     * 代价：品牌页全屏图也算证据，每 App 24h 最多一次自动快照（限频沿用 MissCapture）。
     */
    private fun anyWindowHasImageSplashEvidence(
        pkg: String,
        root: AccessibilityNodeInfo,
        w: Int,
        h: Int,
    ): Boolean {
        fun check(r: AccessibilityNodeInfo): Boolean =
            !inAppPage(r) && treeHasFullScreenMedia(r, w, h)
        if (runCatching { check(root) }.getOrDefault(false)) return true
        var extra = 0
        val wins = runCatching { windows?.toList() ?: emptyList() }.getOrDefault(emptyList())
        for (win in wins) {
            if (extra >= MAX_EXTRA_WINDOWS) break
            val r = runCatching { win.root }.getOrNull() ?: continue
            if (sameRoot(r, root)) continue
            if (runCatching { r.packageName?.toString() }.getOrNull() != pkg) continue
            extra++
            if (runCatching { check(r) }.getOrDefault(false)) return true
        }
        return false
    }

    /** 树里有没有 ≥50% 屏面积的图片 / 视频节点（判据在 NodeGates.fullScreenMedia） */
    private fun treeHasFullScreenMedia(root: AccessibilityNodeInfo?, w: Int, h: Int): Boolean {
        root ?: return false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < IMAGE_SPLASH_MAX_NODES) {
            val n = queue.removeFirst()
            visited++
            val cls = runCatching { n.className?.toString() }.getOrNull()
            if (cls != null) {
                val r = Rect()
                if (runCatching { n.getBoundsInScreen(r) }.isSuccess &&
                    NodeGates.fullScreenMedia(cls, r.width(), r.height(), w, h)
                ) return true
            }
            val c = runCatching { n.childCount }.getOrDefault(0)
            for (i in 0 until minOf(c, 64)) {
                runCatching { n.getChild(i) }.getOrNull()?.let { queue.add(it) }
            }
        }
        return false
    }

    /**
     * 0.18.37：无文字开屏页的取证（只读，不参与点击）。
     *
     * UC 浏览器实测（2026-12-24）：开屏广告页只有 2 个节点、没有任何文字，「跳过 4」是自绘的。
     * 文本/viewId/整屏媒体三条证据都不成立 → 漏跳回执与自动快照都不触发。这里给「节点极少 +
     * 无文字 + 根节点铺满屏幕」的页补一条证据，让这类广告也能进「漏跳 → 自动快照 → 建像素规则」闭环。
     * 代价同整屏图证据：空白的过渡页也可能算证据，每 App 24h 最多一次自动快照（限频沿用 MissCapture）。
     */
    private fun anyWindowBareSplash(
        pkg: String,
        root: AccessibilityNodeInfo,
        w: Int,
        h: Int,
    ): Boolean {
        if (runCatching { treeIsBareFullscreen(root, w, h) }.getOrDefault(false)) return true
        var extra = 0
        val wins = runCatching { windows?.toList() ?: emptyList() }.getOrDefault(emptyList())
        for (win in wins) {
            if (extra >= MAX_EXTRA_WINDOWS) break
            val r = runCatching { win.root }.getOrNull() ?: continue
            if (sameRoot(r, root)) continue
            if (runCatching { r.packageName?.toString() }.getOrNull() != pkg) continue
            extra++
            if (runCatching { treeIsBareFullscreen(r, w, h) }.getOrDefault(false)) return true
        }
        return false
    }

    /** 节点极少、没有任何文字、根节点铺满屏幕（判据在 NodeGates.bareFullscreenSplash） */
    private fun treeIsBareFullscreen(root: AccessibilityNodeInfo?, w: Int, h: Int): Boolean {
        root ?: return false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var count = 0
        var hasText = false
        var rootW = 0
        var rootH = 0
        while (queue.isNotEmpty() && count <= NodeGates.BARE_MAX_NODES) {
            val n = queue.removeFirst()
            if (count == 0) {
                val r = Rect()
                if (runCatching { n.getBoundsInScreen(r) }.isSuccess) {
                    rootW = r.width()
                    rootH = r.height()
                }
            }
            count++
            val t = runCatching { n.text?.toString() }.getOrNull()?.trim()
            val d = runCatching { n.contentDescription?.toString() }.getOrNull()?.trim()
            if (!t.isNullOrEmpty() || !d.isNullOrEmpty()) hasText = true
            val c = runCatching { n.childCount }.getOrDefault(0)
            for (i in 0 until minOf(c, 64)) {
                runCatching { n.getChild(i) }.getOrNull()?.let { queue.add(it) }
            }
        }
        return NodeGates.bareFullscreenSplash(
            nodeCount = count,
            hasText = hasText,
            rootW = rootW,
            rootH = rootH,
            screenW = w,
            screenH = h,
            looksLikeMainPage = inAppPage(root),
        )
    }

    private fun hasAdPrefix(vid: String): Boolean {
        val v = vid.lowercase(java.util.Locale.ROOT)
        return BuiltinRules.AD_EVIDENCE_PREFIXES.any { v.contains(it) }
    }

    private fun containsAdCta(node: AccessibilityNodeInfo, depth: Int): Boolean {
        if (depth > 30) return false
        val t = runCatching { node.text?.toString() }.getOrNull()
        if (!t.isNullOrEmpty() && AD_LANDING_CTA.any { t.contains(it) }) return true
        val n = runCatching { node.childCount }.getOrDefault(0)
        for (i in 0 until n) {
            val c = runCatching { node.getChild(i) }.getOrNull() ?: continue
            if (containsAdCta(c, depth + 1)) return true
        }
        return false
    }

    /**
     * 系统控件类名不是 Activity。
     *
     * WSC 事件的 className 在弹浮层 / 列表刷新时会报 android.widget.PopupWindow、
     * androidx.recyclerview.widget.RecyclerView 这类类名。把它当成当前页面记下来，
     * 页面限定的规则就再也匹配不上了。用前缀判断而不是反射 Class.forName——
     * 跨进程加载不到对方的类，反射只会抛异常还慢。
     */
    private fun isSystemUiClass(cn: String): Boolean =
        cn.startsWith("android.") || cn.startsWith("androidx.") ||
            cn.startsWith("com.android.internal.")

    // ———————— 快照 ————————

    // 通知里确实用了 getActivity（点「掉线」提示要能跳到无障碍设置页）。
    // lint 的 LaunchActivityFromNotification 建议只发广播，但这里的目的就是
    // 「让用户去系统设置里操作」，跳 Activity 是唯一合理的落点。
    /**
     * 像素规则用的静默截图回调（0.18.12）：失败只落痕，不弹 Toast、不弹悬浮钮——
     * 这条通道是后台自动跑的，弹窗只会打扰用户。
     *
     * 0.18.21（审查 P1-4）：回调由系统持有，服务销毁后仍会到达——基类先看
     * [destroyed]，销毁后直接回收位图返回，onShot / onFail 一律不再执行。
     */
    @RequiresApi(Build.VERSION_CODES.R)
    private inner abstract class QuietScreenshotCallback : AccessibilityService.TakeScreenshotCallback {
        override fun onFailure(errorCode: Int) {
            if (destroyed) return
            onFail(errorCode)
        }

        override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
            if (destroyed) {
                // 只需关掉 native buffer 就够——onShot 不跑，没有位图要收
                runCatching { screenshot.hardwareBuffer.close() }
                return
            }
            var bitmap: Bitmap? = null
            try {
                val hw = Bitmap.wrapHardwareBuffer(screenshot.hardwareBuffer, screenshot.colorSpace)
                bitmap = hw?.copy(Bitmap.Config.ARGB_8888, false)
                hw?.recycle()
            } catch (t: Throwable) {
                traceW("pixel-decode-fail", t)
            } finally {
                runCatching { screenshot.hardwareBuffer.close() }
            }
            try {
                onShot(bitmap)
            } catch (t: Throwable) {
                traceW("pixel-shot-fail", t)
                bitmap?.recycle()
            }
        }

        abstract fun onFail(errorCode: Int)
        abstract fun onShot(bitmap: Bitmap?)
    }

    // ———————— ————————


    /** 0.18.60：页内自动目标只认 viewId 结构——横幅容器（token ad / 含 banner）+ 子树唯一 close viewId；不识别文字（升级弹窗走用户快照规则） */
    /** 0.18.56 诊断：树里含 ad/banner 字样的 viewId（最多 8 个） */
    private fun collectAdIds(root: AccessibilityNodeInfo): String {
        val ids = ArrayList<String>(8)
        val q = ArrayDeque<AccessibilityNodeInfo>(); q.add(root); var v = 0
        while (q.isNotEmpty() && v++ < 300) {
            val n = q.removeFirst()
            val vid = runCatching { n.viewIdResourceName }.getOrNull()?.substringAfterLast('/') ?: ""
            if (vid.isNotEmpty() && (vid.contains("ad", ignoreCase = true) || vid.contains("banner", ignoreCase = true)) && ids.size < 8) ids.add(vid)
            for (i in 0 until minOf(runCatching { n.childCount }.getOrDefault(0), 32)) runCatching { n.getChild(i) }.getOrNull()?.let { q.add(it) }
        }
        return ids.joinToString(",")
    }

    /** 0.18.54：页内自动扫描（供事件路径与切 App 后的定时补扫共用） */
    private fun pageInAutoScan(pkg: String) {
        if (foregroundPackage() != pkg) return
        val nowP = SystemClock.elapsedRealtime()
        if (nowP - (pageAutoScanAt[pkg] ?: 0L) < PAGE_SCAN_GAP_MS) return
        pageAutoScanAt[pkg] = nowP
        val rootP = currentRootOf(pkg) ?: return
        val (w0, h0) = realScreenPx()
        // 0.18.55：主窗口树找不到再看同包其它窗口（微博 banner 不在 rootInActiveWindow 树里）
        var scanRoot = rootP
        var pageHit = runCatching { findPageInAutoTarget(rootP, w0, h0) }.getOrNull()
        if (pageHit == null) {
            var extra = 0
            val wins = runCatching { windows?.toList() ?: emptyList() }.getOrDefault(emptyList())
            for (win in wins) {
                if (extra >= 2) break
                val r = runCatching { win.root }.getOrNull() ?: continue
                if (sameRoot(r, rootP)) continue
                if (runCatching { r.packageName?.toString() }.getOrNull() != pkg) continue
                extra++
                val h2 = runCatching { findPageInAutoTarget(r, w0, h0) }.getOrNull()
                if (h2 != null) { pageHit = h2; scanRoot = r; break }
            }
        }
        traceV("page-scan $pkg hit=${pageHit?.second}")
        // 0.18.58：页内漏跳回执 + 自动快照（只认树里可见的广告证据；24h/App 一次，同开屏 missCapture 限频）
        if (pageHit == null && runCatching { treeHasAdEvidence(scanRoot) }.getOrDefault(false)) {
            val nowM = System.currentTimeMillis()
            if (EnginePrefs.missCaptureAllowed(this, pkg, nowM)) {
                EnginePrefs.markMissCapture(this, pkg, nowM)
                traceI("page-miss-capture $pkg")
                snapshotCapture.takeSnapshot()
            } else {
                traceV("page-miss $pkg")
            }
        }
        if (pageHit == null) {
            // 0.18.57：全部同包窗口各打一行（主树 ids 空时看其它窗口里有没有 ad/banner）
            val winsP = runCatching { windows?.toList() }.getOrNull().orEmpty()
            val sbP = StringBuilder("page-ids $pkg win=${winsP.size}")
            for (wi in winsP) {
                val r = runCatching { wi.root }.getOrNull() ?: continue
                val pk = runCatching { r.packageName?.toString() }.getOrNull() ?: "?"
                if (pk != pkg) continue
                sbP.append(" | ").append(collectAdIds(r))
            }
            traceV(sbP.toString())
        }
        if (pageHit != null) {
            val (pNode, pRule) = pageHit
            val gateKey = "page|$pkg|$pRule"
            val lastP = pageHitAt[pkg] ?: 0L
            if (!(lastP > 0L && nowP - lastP < PAGE_HIT_COOLDOWN_MS) && gate(gateKey, 1200L, 2, nowP)) {
                commitGate(gateKey, nowP)
                pageHitAt[pkg] = nowP
                val detail = runCatching { pNode.text?.toString() ?: pNode.contentDescription?.toString() ?: pNode.viewIdResourceName }.getOrNull() ?: pRule
                traceD("page-hit $pkg 「$detail」 规则=$pRule")
                dumpTree(scanRoot, pkg, "page-hit")
                clickNodeOnce(pNode)
            }
        }
    }

    /**
     * 0.18.60：页内自动通道只认 viewId 结构（广告容器 + 它子树里唯一的关闭钮），不做任何文字识别。
     * 原「升级弹窗」分支靠标题词「有新版本/发现新版本」判定，已删——广告会伪装成升级弹窗，
     * 页内文字判据不可靠；升级弹窗改走用户快照规则（节点/路径/像素）。
     */
    private fun findPageInAutoTarget(root: AccessibilityNodeInfo, w: Int, h: Int): Pair<AccessibilityNodeInfo, String>? {
        val bq = ArrayDeque<AccessibilityNodeInfo>(); bq.add(root); var bv = 0
        while (bq.isNotEmpty() && bv++ < 400) {
            val n = bq.removeFirst()
            val vid = runCatching { n.viewIdResourceName }.getOrNull()?.substringAfterLast('/')?.lowercase(java.util.Locale.ROOT) ?: ""
            val tokens = vid.split('_')
            val isAdContainer = tokens.any { it == "ad" || it.contains("banner") }
            if (isAdContainer) {
                val closes = collectClosesIn(n)
                traceV("page-adc ${vid} closes=${closes.size}")
                if (closes.size == 1) {
                    val c = closes[0]
                    val r = Rect(); runCatching { c.getBoundsInScreen(r) }.isSuccess
                    if (r.width() > 0 && r.height() > 0 && NodeGates.areaAllowed(r.width(), r.height(), w, h, 0.15f)) {
                        return c to "page-banner-close"
                    }
                }
            }
            for (i in 0 until minOf(runCatching { n.childCount }.getOrDefault(0), 32)) runCatching { n.getChild(i) }.getOrNull()?.let { bq.add(it) }
        }
        return null
    }

    /** 0.18.60：容器子树里的关闭钮——只认 viewId（close/dismiss/skip），不认「关闭/×/✕」文案 */
    private fun collectClosesIn(container: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        val q = ArrayDeque<AccessibilityNodeInfo>(); q.add(container); var v = 0
        while (q.isNotEmpty() && v++ < 120) {
            val n = q.removeFirst()
            val vid = runCatching { n.viewIdResourceName }.getOrNull()?.substringAfterLast('/')?.lowercase(java.util.Locale.ROOT) ?: ""
            if (vid.split('_').any { it == "close" || it == "dismiss" || it == "skip" }) {
                out.add(n)
            }
            for (i in 0 until minOf(runCatching { n.childCount }.getOrDefault(0), 32)) runCatching { n.getChild(i) }.getOrNull()?.let { q.add(it) }
        }
        return out
    }

    private fun dumpTree(root: AccessibilityNodeInfo?, pkg: String, tag: String) {
        root ?: return
        try {
            val dir = File(filesDir, "diag")
            val sb = StringBuilder()
            sb.append("== $tag $pkg ${System.currentTimeMillis()} ==\n")
            for ((i, win) in windows.withIndex()) {
                sb.append("win#$i id=${win.id} type=${win.type} pkg=${win.root?.packageName} active=${win.isActive} focused=${win.isFocused}\n")
            }
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            var n = 0
            while (queue.isNotEmpty() && n < 300) {
                val node = queue.removeFirst()
                n++
                val r = Rect()
                node.getBoundsInScreen(r)
                sb.append("[$n] ${node.className} txt=${node.text?.toString()?.take(30)} desc=${node.contentDescription?.toString()?.take(30)} " +
                    "id=${node.viewIdResourceName} click=${node.isClickable} bounds=$r\n")
                for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
            }
            val text = sb.toString()
            val ts = System.currentTimeMillis()
            // 落盘下沉到单线程 IO：构建控件树仍在主线程（要读 AccessibilityNodeInfo），
            // 但写文件不再阻塞无障碍回调
            Io.run("diag-dump") {
                dir.mkdirs()
                // 按修改时间留最新 20 份：文件名前缀有 match_/popup_/giveup_ 三种，
                // 按名字排序会把三类混在一起，可能整类被删而另一类全留着
                dir.listFiles()?.sortedBy { it.lastModified() }?.dropLast(20)?.forEach { it.delete() }
                File(dir, "${tag}_$ts.txt").writeText(text)
            }
        } catch (e: Exception) {
            traceW("dumpTree failed", e)
        }
    }

    // ———————— 结构路径规则（纯图标按钮的精确落点）————————

    /** 按结构路径在「本 App 的任一窗口」里找节点：纯图标按钮没有文字/ID 时的主路径 */
    private fun findByPathAnyWindow(pkg: String, path: String, winId: Int = 0): AccessibilityNodeInfo? {
        class Root(val winId: Int, val node: AccessibilityNodeInfo, val active: Boolean)

        val roots = ArrayList<Root>(4)
        runCatching {
            windows?.forEach { w ->
                val r = w.root ?: return@forEach
                if (r.packageName?.toString() == pkg) {
                    roots.add(Root(w.id, r, runCatching { w.isActive }.getOrDefault(false)))
                }
            }
        }
        runCatching { rootInActiveWindow }
            .getOrNull()
            ?.let { if (it.packageName?.toString() == pkg) roots.add(Root(-1, it, true)) }
        // 排序（0.18.21 审查 P1-7 重写）：
        // 1. 抓取时那个窗口最优先——主窗口与浮层窗口路径前缀往往一样，在错的窗口上
        //    解出来会点到另一个控件；
        // 2. 其次是**活动窗口**（正在接收输入的那一个 = 用户眼前的画面）。
        //    nodeWinId == 0 有歧义：它既是「没记」的默认值，也可能是系统给窗口分配的
        //    真实 id。以前这时按 windows 列表顺序盲试第一个同包窗口——列表顺序与
        //    「用户在哪个窗口」没有必然关系，配合节点校验 ±40% 尺寸容差，网格布局
        //    的同规格按钮能被误认成目标。改按活动窗口优先：判错方向是漏跳
        //    （选错窗口→校验不过→放弃），不新增误点面。
        val ordered = roots.sortedWith(
            compareByDescending<Root> { it.winId != 0 && it.winId == winId }
                .thenByDescending { it.active },
        )
        for (r in ordered) findByPath(r.node, path)?.let { return it }
        return null
    }

    /**
     * 沿子索引路径下钻，末端节点要有有效矩形才算命中。
     *
     * **必须先判 childCount**：AccessibilityNodeInfo.getChild(i) 在 i 越界时不会返回 null，
     * 而是在系统内部 `LongArray.get` 抛 ArrayIndexOutOfBoundsException，直接把整个无障碍
     * 服务打死（系统随后把它记进 crashed services，不再重新绑定）。0.17.12 在淘宝页反复
     * 崩溃、通知点不动就是这个越界，堆栈在 ArrayUtils.checkBounds。
     */
    private fun findByPath(root: AccessibilityNodeInfo, path: String): AccessibilityNodeInfo? {
        var cur: AccessibilityNodeInfo = root
        for (seg in path.split('/')) {
            val i = seg.toIntOrNull() ?: return null
            val count = runCatching { cur.childCount }.getOrDefault(0)
            if (i < 0 || i >= count) return null
            cur = runCatching { cur.getChild(i) }.getOrNull() ?: return null
        }
        val r = Rect()
        cur.getBoundsInScreen(r)
        return if (r.width() > 0 && r.height() > 0) cur else null
    }

    /**
     * 结构路径规则：先于文字/ID 规则尝试。
     * 纯图标关闭钮（ImageButton，无 text/desc/viewId）关键字和扫描器都拿它没办法，
     * 但快照里记下的「窗口根 → 子索引」路径能精确落回同一个控件。
     */
    private fun tryPathRule(root: AccessibilityNodeInfo, pkg: String, act: String, splash: Boolean, now: Long): Boolean {
        val rules = RuleStore.pathRules(this, pkg, act, splash)
        if (rules.isEmpty()) return false
        for (r in rules) {
            val node = findByPathAnyWindow(pkg, r.nodePath ?: continue, r.nodeWinId) ?: continue
            // 类名/尺寸校验：页面改版后同一条路径可能指向别的控件，宁可不错
            if (!nodeMatches(r, node)) {
                traceV("path-skip ${r.id} 控件已变（${node.className}）")
                continue
            }
            if (!gate("$pkg|${r.id}", r.cooldownMs, r.maxCount, now)) continue
            if (r.action == SkipRule.ACTION_NONE) {
                traceD("path-match-only ${r.id} path=${r.nodePath} $pkg")
                continue
            }
            val fired = when (r.action) {
                SkipRule.ACTION_BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
                else -> clickNodeOnce(node)
            }
            traceD("path-rule ${r.id} path=${r.nodePath} $pkg ok=$fired")
            if (!fired) continue
            commitGate("$pkg|${r.id}", now)
            val key = "$pkg#path/${r.nodePath}"
            lastSkipWindow = key
            lastSkipPkg = pkg
            lastSkipAt = now
            pending = PendingSkip(
                key, pkg, "路径·${r.nodePath}", 0, 1,
                path = r.nodePath, ruleId = r.id,
                act = act, rectKey = rectKeyOf(node),
                action = r.action, winId = r.nodeWinId,
                nodeCls = runCatching { node.className?.toString() }.getOrNull().orEmpty(),
            )
            val token = pending
            mainHandler.postDelayed({ if (pending === token) verifySkip() }, VERIFY_DELAY_MS)
            return true
        }
        return false
    }

    /** 路径解析出来的节点是不是当初记录的那个：类名一致 + 尺寸偏差 ≤40% */
    private fun nodeMatches(r: com.noteatoranges.skipad.db.SkipAppRule, node: AccessibilityNodeInfo): Boolean {
        val want = r.nodeCls
        if (!want.isNullOrBlank()) {
            val got = node.className?.toString() ?: ""
            if (got != want) return false
        }
        val wDp = r.nodeWDp
        val hDp = r.nodeHDp
        if (wDp != null && hDp != null && wDp > 0 && hDp > 0) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val d = resources.displayMetrics.density
            val cw = rect.width() / d
            val ch = rect.height() / d
            if (Math.abs(cw - wDp) > wDp * 0.4f || Math.abs(ch - hDp) > hDp * 0.4f) return false
        }
        return true
    }

    companion object {
        const val TAG = "DaxiaojieEngine"

        /** 供悬浮窗开关等外部调用拿到运行中的服务实例（服务存活期非空） */
        val instance: SkipAccessibilityService?
            get() = inst

        @Volatile
        private var inst: SkipAccessibilityService? = null
        /** 事件节流：信息流一次滑动会发几十个内容变化事件，150ms 太密 */
        const val THROTTLE_MS = 300L
        const val COOLDOWN_MS = 4000L

        /** 内容变化事件的最小间隔：开屏既然立刻出现，600ms 能更早命中；单次扫描实测 4–41ms */
        const val CONTENT_THROTTLE_MS = 600L

        /** 找锚点控件的遍历上限：锚点通常就在弹窗里，不用扫全树 */
        const val ANCHOR_SCAN_NODES = 600

        /** 快照总节点上限（改多窗口后从 400 提到 1500，避免大页面被截断） */
        const val SNAPSHOT_MAX_NODES = 1500

        /** 单个窗口的节点上限：防止一个超大窗口把额度吃光，浮层窗口就没机会了 */
        const val SNAPSHOT_MAX_PER_WINDOW = 800

        /** 一次快照最多合并几个窗口（同一 App 的主窗口 + 浮层） */
        const val SNAPSHOT_MAX_WINDOWS = 3

        const val UNBIND_RECOVER_DELAY_MS = 1500L

        /**
         * 「指定 App 自动抓一张」的触发延迟。
         * 开屏窗口打开后 650ms：再早广告还没渲染出来，再晚引擎可能已经点掉了。
         */
        const val AUTO_CAPTURE_DELAY_MS = 650L

    /** 0.18.39：登记抓快照时等开屏迹象的最大轮询次数（650ms × 5 ≈ 3.2s） */
    const val AUTO_CAPTURE_POLL_MAX = 4

    /** 0.18.39：自动规则采集——两帧间隔 / 下采样步长 / 同 App 重试间隔（30 分钟） / 点后核验延迟 / 点击冷却 */
    const val AUTO_RULE_SHOT_GAP_MS = 400L

    /** 0.18.41：截图失败（code=3 限流/瞬时）后的退避间隔 */
    const val AUTO_RULE_FAIL_BACKOFF_MS = 900L
    const val AUTO_RULE_DOWNSCALE = 4
    const val AUTO_RULE_TRY_GAP_MS = 30 * 60 * 1000L
    const val AUTO_RULE_VERIFY_DELAY_MS = 1200L
    const val AUTO_RULE_CLICK_GAP_MS = 2500L

    /** 0.18.40：一次采集最多连拍几帧（400ms × 14 ≈ 5.6s，覆盖开屏窗口） */
    const val AUTO_RULE_MAX_SHOTS = 10

    /** 0.18.50：自动采集默认关闭（无正例、有两次误采）；改 true 才启用 */
    const val AUTO_RULE_ENABLED = false

    /** 0.18.51：页内自动命中的冷却（同 App 60s 一次） */
    const val PAGE_HIT_COOLDOWN_MS = 60_000L

    /** 0.18.52：页内自动扫描节流间隔 */
    const val PAGE_SCAN_GAP_MS = 400L

    /** 0.18.54：页内定时补扫（切 App 后 2.5s / 5s 各补一次，同 App 15s 最多排一次） */
    const val PAGE_RESCAN_DELAY_MS = 2500L
    const val PAGE_RESCAN_DELAY2_MS = 5000L
    const val PAGE_RESCAN_GAP_MS = 15000L

    /** 0.18.40：自动采集从「证据成立」起的截止时长（takeScreenshot 一帧约 450ms，3 秒够 3~4 帧） */
    const val AUTO_RULE_CAPTURE_WINDOW_MS = 4000L

        /**
         * 「刚更新过」的判定窗口。
         *
         * 覆盖安装会让系统清掉无障碍设置并解绑服务，形态与「用户手动关闭」一模一样。
         * 靠 lastUpdateTime 排除：2 分钟内更新过就按升级处理，不记手动关闭，
         * 否则每次升级都会把自动复活永久关掉。反过来，用户装完 2 分钟内就手动关掉，
         * 会被当成升级放过一次（最多复活一次，再关就记住了），这个代价可以接受。
         */
        const val UPDATE_GRACE_MS = 120_000L

        const val VERIFY_DELAY_MS = 800L
        const val MAX_RETRY = 2

        /**
         * 落地页判定的时间窗：只在点击后 3 秒内看新页面像不像广告落地页。
         *
         * 再往后用户可能自己点了别的地方，那时页面上的东西不该算在这次点击头上。
         */
        const val LANDING_CHECK_MS = 3000L

        /**
         * 广告落地页的 CTA 说法。
         *
         * 只收「落地页专属」的表达。故意不含「打开」「查看」「购买」「领取」——
         * 这几个在正常首页、商品页、消息页上遍地都是，收进来会让真跳过也不记账。
         */
        val AD_LANDING_CTA = listOf(
            "立即下载", "马上下载", "一键安装", "立即安装", "下载安装", "安装应用", "免费下载",
        )

        /** 记账落盘延迟：一次跳转的多个事件合并成一次写盘 */
        const val HIT_FLUSH_DELAY_MS = 5000L

        /** 未命中原因的最小记录间隔：信息流里一秒能扫十几次，不节流会把日志刷满 */
        const val MISS_TRACE_GAP_MS = 3000L

        /** 0.18.35：命中被闸拦下的结论行，同一键最小间隔（热窗口 120ms 扫描不刷屏） */
        const val BLOCK_TRACE_GAP_MS = 2000L

        /** 0.18.35：WCC 兜底被预热 / 限流挡住时的结论行间隔（内容事件密集） */
        const val WCC_BLOCK_TRACE_GAP_MS = 15_000L

        /**
         * 开屏窗口：App 从别的 App 切到前台后的这段时间，只在这段时间里允许词表（内置 + 手输）。
         *
         * 用户实测开屏都是"立刻出现"，所以收到 4 秒：冷启动首帧通常 0.5–2 秒，留够余量；
         * 再长就会覆盖到开屏页跳过去之后的主界面，那正是误点开始的地方。
         */
        const val SPLASH_WINDOW_MS = 4000L

    /** 像素规则（0.18.12）：排程延迟 / 同 App 最小间隔 / 截图预算 / 核验延迟 */
    const val PIXEL_CHECK_DELAY_MS = 700L
    const val PIXEL_CHECK_GAP_MS = 1200L
    const val PIXEL_BUDGET_WINDOW_MS = 30_000L
        const val PIXEL_BUDGET_MAX = 8
        const val PIXEL_MISS_TRACE_GAP_MS = 10_000L

    /** 0.18.64：页内遮罩弹窗监控——截图间隔 / 预算 / 核验延迟 / 失败冷却 / 下采样步长 */
    const val OVERLAY_GAP_MS = 2200L
    const val OVERLAY_BUDGET_WINDOW_MS = 30_000L
    const val OVERLAY_BUDGET_MAX = 10
    const val OVERLAY_VERIFY_DELAY_MS = 1000L
    const val OVERLAY_FAIL_COOLDOWN_MS = 60_000L
    const val OVERLAY_DOWNSCALE = 4
    const val OVERLAY_PREV_MAX_AGE_MS = 60_000L
    /** 0.18.66：刚切进 App 的前 30 秒用快节拍（OVERLAY_GAP_MS），之后放慢到 6 秒省电 */
    const val OVERLAY_FAST_WINDOW_MS = 30_000L
    const val OVERLAY_SLOW_GAP_MS = 6000L

        /**
         * 同包续窗的有效期：点击成功后多久之内，还能因为「同包换页」再开一次窗。
         *
         * 360 清理大师实测 `SplashActivity` → `SplashRecommendActivity` 间隔约 490ms。
         * 取 6 秒是给慢速冷启动留余量，不是窗口长度——续窗之后仍然只有
         * [SPLASH_WINDOW_MS] 的扫描时间，而且整个过程只允许发生一次。
         */
        const val RETRY_AFTER_HIT_MS = 6000L

        /**
         * 过渡页回撤的判定窗：两条 verified 之间不超过这个时长，才认为后一条说明
         * 「前一条点的是过渡页」。
         *
         * 依据是实测间隔——清理大师启动页 → `SplashAdActivity` 86ms，360 两段之间
         * 493–1400ms。取 2 秒，比最长实测再留 0.6 秒余量；再长就会把「用户真看了
         * 两个广告」也串起来，把真广告撤掉。
         */
        const val TRANSITION_DEMOTE_MS = 2000L

        /**
         * 「空窗页」学习门槛：某个 Activity 连续这么多次作为续窗落点、整轮零命中，
         * 才不再为它开续窗（design.md 第 21 条）。
         *
         * 一次不够：第二段广告可能因为没填充而暂时扫不到，一次就学等于把偶发当规律。
         */
        const val PLAIN_ACT_HITS = 2

        /**
         * 广告证据遍历的节点上限（0.18.34：400 → 800，与 NodeScanner.MAX_NODES 对齐，
         * 400 在大页面上可能半途截断，漏证据）。开屏页再大也就几百个节点，这里是防呆。
         */
        const val AD_EVIDENCE_MAX_NODES = 800

        /** 0.18.34：纯图开屏证据的遍历上限（只找整屏媒体节点，无需扫全树） */
        const val IMAGE_SPLASH_MAX_NODES = 200

        // 0.18.34：AD_WORDS 挪进 BuiltinRules.adTextHint（advertisement 长词不再被 6 字上限卡死）

        // —— 开屏热窗口（与 SPLASH_WINDOW_MS 完全对齐，不引入新的时间边界）——
        // 系统事件合并窗口：平时 300ms 省电，热窗口内压到 50ms 抢时间。
        // 50 不是 0：0 会让信息流类应用把每个内容变化都立刻投递，热窗口内只有几秒，
        // 但仍有应用会在开屏页里刷进度条，留 50ms 已经足够快又不至于打满主线程
        const val HOT_NOTIF_TIMEOUT = 50L

        /** 热窗口内的事件节流：平时 300ms，这里 80ms */
        const val HOT_THROTTLE_MS = 80L

        /** 热窗口内的内容变化节流：平时 600ms，这里 120ms */
        const val HOT_CONTENT_THROTTLE_MS = 120L

        /** 主动扫描节拍：不依赖事件，每 120ms 自己取一次 root 扫 */
        /** 事件扫描后多久内跳过主动扫描（0.18.8）：约等于 HOT_THROTTLE_MS(80) + 余量 */
        const val ACTIVE_SCAN_GAP_MS = 120L

        const val HOT_SCAN_INTERVAL_MS = 120L

        /**
         * 热窗口内的主动扫描次数上限。
         *
         * 4 秒 / 120ms ≈ 33 次，留点余量取 40。有上限是因为极少数 App 在开屏页
         * 狂发事件，事件路径 + 主动路径叠起来会把主线程占满——而漏几个广告
         * 远好过让用户觉得手机卡了。
         */
        const val HOT_MAX_SCANS = 40

        /**
         * 主窗口没命中时，最多再看几个同包的其它窗口（0.17.37）。
         *
         * 取 2 是因为真实开屏最多「主窗口 + 一个关闭钮浮层」两层；再多说明这不是开屏页，
         * 继续扫只会拿主线程换运气。每个窗口都是一次全树遍历（15~400ms），
         * 且和主扫描共用 [HOT_MAX_SCANS] 预算。
         */
        const val MAX_EXTRA_WINDOWS = 2

        /**
         * 右上角启发式的时间闸：只在切前台后 2.5 秒内启用。
         *
         * 广告的跳过按钮在这之前就该出现；而主界面的右上角按钮（发布、保存、分享）
         * 通常在广告倒计时结束之后才出现。实测过一次反例：桌面被当成开屏页，
         * 右上角的大小姐图标被点中——桌面已经在黑名单外被挡，这道时间闸是第二层。
         */
        const val HOT_CORNER_WINDOW_MS = 2500L

        /**
         * 服务连接后的预热期：这段时间内不开热窗口。
         *
         * 服务重启（换包、手动关开、系统回收后复活）时，屏幕上停的往往是用户正在看的
         * 某个页面，而不是开屏页。这段时间还不清楚"用户是从哪切过来的"，
         * 一上来就按开屏处理等于纯赌博。
         */
        const val SERVICE_WARMUP_MS = 20_000L

        /**
         * 疑似误点后的页面静默期。
         *
         * 核验发现点击后前台换了 App（跳进商店/浏览器）就判为疑似误点，该页面
         * 在这段时间内不再自动动手。十分钟是拍的值：够跨过一次冷启动，又不至于
         * 因为一次偶发判定就把这个 App 永久禁掉。
         */
        const val BAD_PAGE_MS = 10 * 60_000L

        /**
         * 误点页标记的容量上限（0.18.21 审查 P2-10）：超限走「过期清理 + 裁最早
         * 到期」，不再 clear() 一刀切（见 [markBadPage]）。100 个不同的页面标记
         * 本身已经是极罕见的量级，容量上限只是防内存无界增长。
         */
        const val BAD_PAGE_MAX = 100

        // v5 起用 IMPORTANCE_DEFAULT + 自定义折叠视图：LOW/MIN 会被归进静默通知，
        // 下拉里看不到；DEFAULT 才能保证折叠状态直接显示「抓取」按钮
        const val SNAP_CHANNEL = "snapshot_v5"
        const val SNAP_NOTIF_ID = 2001
        /**
         * 抓快照广播 action 的**前缀**。实际注册用的是实例字段 [snapshotAction]（前缀 + 随机后缀），
         * 固定值只作为命名空间，不再用于收发。
         */
        const val ACTION_TAKE_SNAPSHOT = "com.noteatoranges.skipad.TAKE_SNAPSHOT"

        /** 系统界面窗口：抓快照时要跳过 */
        const val SYSTEM_UI_PKG = "com.android.systemui"

        /** 抓取时认不出目标应用（应用屏蔽了无障碍）时占位，用户可在这之后手动指定 */
        const val UNKNOWN_PKG = "unknown"

        /**
         * 点悬浮钮后等多久再抓。
         *
         * 350ms 时圆钮已经 removeViewImmediate，但 2026-11-03 实测截出来的图里
         * 仍然带着那颗绿色圆钮——截图走的是系统合成后的整屏帧，窗口移除到帧更新
         * 之间还有延迟。800ms 是贴着「广告还在屏上」这条线的上限，宁可慢一点，
         * 也不能让用户对着带圆钮的截图去点选。
         */
        const val BUBBLE_HIDE_DELAY_MS = 800L

        /** 抓不到窗口时的重试次数与间隔（总等待 ≈ 3×320ms，用户基本感觉不到） */
        const val CAPTURE_MAX_RETRY = 3
        const val CAPTURE_RETRY_DELAY_MS = 320L

        /**
         * 节点数超过这个值就按「主界面」处理：没绑定页面的用户规则在这种页面上
         * 即使命中也不点。开屏页通常只有几十个节点。
         */
        const val USERFREE_MAINSCREEN_NODES = 40

        /** 判「像主界面」时最多数多少个节点（0.18.0，数到即止，宁可当主界面） */
        const val PAGE_SHAPE_MAX_NODES = 60

        /**
         * 「内容变化兜底」打开开屏窗的最小间隔。
         *
         * 这条路径只用来接住「启动时不发窗口切换事件」的应用（计算器这类）。
         * 一分钟一次足够覆盖冷启动，又能挡住 App 内换页把开屏窗反复重开。
         */
        const val SPLASH_FALLBACK_GAP_MS = 60_000L

        /**
         * 「内容变化兜底」的自证在场窗口（0.18.21，审查 P0-3）。
         *
         * 事件包名 ep 自己在最近这几秒内就被扫描过（[lastEventScanAt] 有新鲜记录），
         * 说明用户**本来就**在这个 App 里操作——不是刚切进来，是 lastShownPkg 滞后了
         * 一拍（画中画/分屏把前台记录带偏的典型形态）。这时开屏窗会开在一张普通页
         * 面上，词表在里面跑 4 秒，页内控件就可能被当成开屏按钮点掉。
         *
         * 反向校验不误伤兜底功能：兜底要接住的是「冷启动不发 WSC」的应用（计算器），
         * 冷启动前这个包不可能在最近几秒内发过事件；最近用过的应用（返回桌面再进）
         * 大概率有 splash 重现，但那是 WSC 的活，轮不到兜底路径。3 秒取的是
         * 「A→B→A 快速往返」的上界：这么快的往返不会重新出开屏，压掉是对的。
         */
        const val FALLBACK_SELF_EVIDENCE_MS = 3_000L

        /** 节点矩形去重的分桶宽度（px）：相邻两帧的 bounds 会抖 1~2px，精确相等去不掉重复 */
        const val RECT_BUCKET_PX = 8

        /**
         * 右上角启发式命中的"虚拟规则"。
         *
         * 它不是一条用户规则，只用来借 [gate] 的冷却与次数上限：每个 App 每次切前台
         * 最多点一次右上角小控件。maxCount=1 配合 [onAppSwitched] 的清零，
         * 保证同一次开屏里不会连点两下。
         */
        val CORNER_RULE = SkipRule(id = "corner-skip", cooldownMs = 3000L, maxCount = 1)

        /** 系统包与噪声大户：直接跳过节点遍历（李跳跳同款"先粗筛再遍历"思路） */
        val PACKAGE_BLACKLIST = setOf(
            "com.android.systemui",
            "com.android.launcher3",
            "com.miui.home",
            "com.huawei.android.launcher",
            "com.sec.android.app.launcher",
            "com.google.android.apps.nexuslauncher",
            // 系统设置与权限安装器（0.17.38）：统计里出现过一条「设置 1 次」，说明
            // com.android.settings 在开屏窗口内出现过「跳过」字样并被点了。系统页
            // 没有广告，被当开销毁的是用户自己的设置项；权限弹窗更危险——那里点错
            // 就是替用户点了「允许」。整族拉黑，宁可不认这些窗口。
            "com.android.settings",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.lbe.security.miui",           // MIUI 权限弹窗宿主
        )
    }

    @Volatile
    private var blacklist: Set<String> = PACKAGE_BLACKLIST
}
