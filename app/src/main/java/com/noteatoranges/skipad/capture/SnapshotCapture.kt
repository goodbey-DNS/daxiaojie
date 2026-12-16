package com.noteatoranges.skipad.capture

import android.accessibilityservice.AccessibilityService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.RemoteViews
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.noteatoranges.skipad.R
import com.noteatoranges.skipad.SkipAccessibilityService
import com.noteatoranges.skipad.SkipAccessibilityService.Companion.ACTION_TAKE_SNAPSHOT
import com.noteatoranges.skipad.SkipAccessibilityService.Companion.CAPTURE_MAX_RETRY
import com.noteatoranges.skipad.SkipAccessibilityService.Companion.CAPTURE_RETRY_DELAY_MS
import com.noteatoranges.skipad.SkipAccessibilityService.Companion.SNAP_CHANNEL
import com.noteatoranges.skipad.SkipAccessibilityService.Companion.SNAP_NOTIF_ID
import com.noteatoranges.skipad.SkipAccessibilityService.Companion.SNAPSHOT_MAX_NODES
import com.noteatoranges.skipad.SkipAccessibilityService.Companion.SNAPSHOT_MAX_PER_WINDOW
import com.noteatoranges.skipad.SkipAccessibilityService.Companion.SNAPSHOT_MAX_WINDOWS
import com.noteatoranges.skipad.SkipAccessibilityService.Companion.SYSTEM_UI_PKG
import com.noteatoranges.skipad.SkipAccessibilityService.Companion.UNKNOWN_PKG
import com.noteatoranges.skipad.core.CaptureRetry
import com.noteatoranges.skipad.db.SnapshotStore
import com.noteatoranges.skipad.store.StatsStore
import com.noteatoranges.skipad.util.CaptureBubble
import com.noteatoranges.skipad.util.Io
import java.io.File
import java.util.UUID

/**
 * 快照采集子系统（0.18.19 从 SkipAccessibilityService 拆出：**纯搬家，行为不变**）。
 *
 * 原来「抓快照」这一套（悬浮钮广播 / 通知栏入口 / 候选窗口收集 / 控件树拍平 / 截图 +
 * 限流重试 / SnapshotStore 落盘 / 常驻抓取通知）和扫描、点击、核验全挤在一个 3000 行的
 * 服务类里，改一处要通读全文。现在整块搬到这个类，服务只保留三个调用点：
 * onServiceConnected → [register] + [postNotification]，onDestroy → [unregister]，
 * 自动抓取 / 悬浮钮 → [takeSnapshot]。
 *
 * 状态与调度仍归服务所有（mainHandler、lastFgPkg、lastActivityClass、isSplashNow、
 * trace*），这里通过 `svc.` 直接用 internal 成员——没有复制第二份状态，所以行为与拆分前一致。
 */
class SnapshotCapture(private val svc: SkipAccessibilityService) {

    /**
     * 抓快照的广播 action：**每次服务启动随机生成**。
     *
     * 这个接收器必须是 EXPORTED（通知栏的 PendingIntent 由系统代发，发送方不是本应用 uid，
     * NOT_EXPORTED 会被直接丢弃），而动态注册的接收器没有 `android:permission` 可挂。
     * 固定 action 的后果是：任何第三方 App 只要 sendBroadcast 这个字符串，就能让本应用
     * 反复截屏 + 抓控件树 + 落盘（0.17.86 及以前就是这个状态）。
     *
     * 换成运行时随机后缀后，外部既猜不到、也重放不了上一次的值（服务重启即换新）。
     * 代价：旧通知里的按钮在服务重启后失效——所以 onDestroy 里要撤掉那条常驻通知。
     */
    val action: String = "$ACTION_TAKE_SNAPSHOT.${UUID.randomUUID()}"

    /** 快照广播只注册一次：onServiceConnected 可能被系统重复回调，重复注册会导致一次点击抓多张 */
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != action) return
            // 广播接收器里抛出的异常没有上层接盘，直接带走整个进程 ——
            // 而进程一死，无障碍服务跟着掉线，用户看到的就是「跳着跳着不跳了」。
            // 抓快照要读截图、要跨进程遍历节点，都是可能抛的地方，必须兜住
            try {
                takeSnapshot()
            } catch (t: Throwable) {
                svc.traceW("snapshot-fail", t)
                svc.bubbleToast("抓取失败：${t.javaClass.simpleName}")
            }
        }
    }

    /** onServiceConnected 调用：注册抓取广播（只注册一次） */
    fun register() {
        if (registered) return
        // 必须 EXPORTED：通知里的按钮走 PendingIntent，由系统代发广播，
        // 发送方不是本应用 uid，NOT_EXPORTED 会被直接丢弃（点了没反应）。
        //
        // 走 ContextCompat 而不是直接调 Context.registerReceiver(filter, int flags)：
        // 后者在 Android 13 以下不认 RECEIVER_EXPORTED，虽然会被忽略、功能不受影响，
        // 但 Lint 会按 API 33 的常量表校验，判成 WrongConstant。
        ContextCompat.registerReceiver(
            svc, receiver, IntentFilter(action),
            ContextCompat.RECEIVER_EXPORTED,
        )
        registered = true
    }

    /** onDestroy 调用：注销广播 + 撤掉常驻通知（通知里的 action 本来就已失效） */
    fun unregister() {
        if (registered) {
            runCatching { svc.unregisterReceiver(receiver) }
            registered = false
        }
        runCatching {
            NotificationManagerCompat.from(svc).cancel(SNAP_NOTIF_ID)
        }
    }

    @android.annotation.SuppressLint("LaunchActivityFromNotification")
    fun postNotification() {
        // 开屏只停 3–5 秒，下拉再展开 action 根本来不及，所以抓取按钮直接画进
        // 折叠视图（RemoteViews），下拉即可见、可点，不需要展开或长按。
        // 系统不允许应用强制展开 action，这是唯一能做到「收起状态可点」的路径。
        val capture = PendingIntent.getBroadcast(
            svc, 0,
            Intent(action).setPackage(svc.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val open = PendingIntent.getActivity(
            svc, 1,
            Intent(svc, com.noteatoranges.skipad.ui.MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val rv = RemoteViews(svc.packageName, R.layout.notification_capture)
        rv.setTextViewText(R.id.notif_title, svc.getString(R.string.snap_notif_title))
        // 根布局和按钮都绑：MIUI 上实测按钮子控件偶尔收不到点击，
        // 整块视图绑定后至少点哪都能抓
        rv.setOnClickPendingIntent(R.id.notif_root, capture)
        rv.setOnClickPendingIntent(R.id.notif_action, capture)
        val n = NotificationCompat.Builder(svc, SNAP_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_keepalive)
            .setCustomContentView(rv)
            .setCustomBigContentView(rv)
            // 整条通知也直接抓取：广告就那几秒，少一步是一步
            .setContentIntent(capture)
            .setOngoing(true)
            // 不要 setSilent(true)：实测它会让通知被系统打上 groupKey=silent，
            // 整条折进「静默通知」，下拉后连条目都看不到。无声靠渠道 sound=null 实现
            .setGroup("daxiaojie_capture")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setShowWhen(false)
            .build()
        try {
            val nm = NotificationManagerCompat.from(svc)
            // minSdk 26 = O：通知渠道必然可用，不再判版本
            val nmSys = svc.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nmSys.createNotificationChannel(
                NotificationChannel(
                    SNAP_CHANNEL, svc.getString(R.string.snap_channel),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    setShowBadge(false)
                    setSound(null, null)
                    enableVibration(false)
                }
            )
            // 渠道重要性创建后不能改，只能换新 id：
            // snapshot / snapshot_v2 是带 action 的老版本，snapshot_v3 是 MIN，
            // snapshot_v4 是 LOW（会被归进静默通知）
            listOf("snapshot", "snapshot_v2", "snapshot_v3", "snapshot_v4").forEach {
                runCatching { nmSys.deleteNotificationChannel(it) }
            }
            nm.notify(SNAP_NOTIF_ID, n)
        } catch (e: SecurityException) {
            // POST_NOTIFICATIONS 被拒/被撤时 notify 会抛。这里只能降级：没有通知就等于没有
            // 通知栏抓取入口，得留一行痕，否则用户只会看到「设置里开着但没有按钮」
            svc.traceW("notif-fail", e)
        }
    }

    /** 抓快照：截图 + 控件树 JSON 落盘（GKD 同款），供点选生成规则。从通知栏触发时前台是通知栏自身——先收起通知栏再截屏抓树 */
    fun takeSnapshot() {
        val shadeUp = svc.rootInActiveWindow?.packageName?.toString() == "com.android.systemui"
        if (shadeUp) {
            svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            svc.mainHandler.postDelayed({ captureNow() }, 600)
        } else {
            captureNow()
        }
    }

    /**
     * 候选窗口，按「别的 App 优先 → 面积大的优先」排序。
     *
     * 只挑一个活动窗口会踩坑：货拉拉首页上有个空白 tooltip 弹窗，
     * `rootInActiveWindow` 正好指向它，抓下来不到 3 个节点就报「没抓到内容」。
     * 主窗口面积大、节点多，就算排在后面也会被合并进来。
     */
    private fun captureCandidates(): List<Pair<Int, AccessibilityNodeInfo>> {
        class Cand(val id: Int, val node: AccessibilityNodeInfo, val area: Int, val self: Boolean)

        val cands = ArrayList<Cand>(8)
        val seen = HashSet<Int>()

        fun add(id: Int, node: AccessibilityNodeInfo?, area: Int) {
            if (node == null) return
            val p = node.packageName?.toString()
            if (p == SYSTEM_UI_PKG) return
            if (!seen.add(id)) return
            // 包名读不到（PopupWindow 常见）也收，交给调用方用 lastFgPkg 补
            cands.add(Cand(id, node, area, p == svc.packageName))
        }

        val wins = runCatching { svc.windows?.toList() }.getOrNull() ?: emptyList()
        for (win in wins) {
            val r = runCatching { win.root }.getOrNull() ?: continue
            val rect = Rect()
            runCatching { win.getBoundsInScreen(rect) }
            add(win.id, r, rect.width() * rect.height())
        }
        if (cands.isEmpty()) {
            add(0, runCatching { svc.rootInActiveWindow }.getOrNull(), 0)
        }

        return cands
            .sortedWith(compareBy<Cand> { it.self }.thenByDescending { it.area })
            .map { it.id to it.node }
    }

    /**
     * 抓不到窗口时把现场写进外部目录。
     * release 包读不到 logcat（部分 ROM 直接关掉），这里是唯一能事后查的证据。
     */
    private fun dumpSnapFailure(attempt: Int) {
        runCatching {
            val base = svc.getExternalFilesDir(null) ?: svc.filesDir
            val dir = File(base, "diag")
            dir.mkdirs()
            val sb = StringBuilder()
            sb.append("time=").append(System.currentTimeMillis()).append('\n')
            sb.append("attempt=").append(attempt).append('\n')
            val act = runCatching { svc.rootInActiveWindow }.getOrNull()
            sb.append("activeRoot pkg=").append(act?.packageName)
                .append(" cls=").append(act?.className).append('\n')
            val wins: List<AccessibilityWindowInfo> =
                runCatching { svc.windows?.toList() }.getOrNull() ?: emptyList()
            sb.append("windowCount=").append(wins.size).append('\n')
            for ((i, w) in wins.withIndex()) {
                val wr = runCatching { w.root }.getOrNull()
                // AccessibilityWindowInfo 只有 getBoundsInScreen(Rect)，没有 getBounds()
                val rect = Rect()
                runCatching { w.getBoundsInScreen(rect) }
                sb.append("win#").append(i)
                    .append(" id=").append(w.id)
                    .append(" type=").append(w.type)
                    .append(" active=").append(w.isActive)
                    .append(" pkg=").append(wr?.packageName)
                    .append(" rootNull=").append(wr == null)
                    .append(" bounds=").append(rect)
                    .append('\n')
            }
            File(dir, "snapfail_${System.currentTimeMillis()}.txt").writeText(sb.toString())
        }
    }

    /**
     * 只存截图的降级路径。
     *
     * 有些应用（货拉拉企业版）在主界面把无障碍遍历整个关掉了，节点树根本读不到；
     * 但截图仍可截，用户长按截图取点就能建坐标规则——坐标规则不依赖控件树。
     */
    private fun captureScreenshotOnly(attempt: Int, pkg: String, shotRetry: Int = 0) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            dumpSnapFailure(attempt)
            Toast.makeText(svc, R.string.snap_too_few, Toast.LENGTH_SHORT).show()
            return
        }
        // pkg 必须用调用方算好的那个：这里如果重新读 lastFgPkg，命不中就会存成 unknown，
        // 而规则里的 app 字段就是它——unknown 的规则永远不会生效
        val splash = svc.isSplashNow(pkg, SystemClock.elapsedRealtime())
        val act = svc.lastActivityClass[pkg] ?: ""
        val appCtx = svc.applicationContext
        svc.takeScreenshot(android.view.Display.DEFAULT_DISPLAY, svc.mainExecutor,
            object : TakeScreenshotCallback() {
                override fun onFail(errorCode: Int) {
                    // 限流（刚截过一张）不打扰用户：自动等一会儿重抓一次（0.18.17）
                    if (retryShotIfRateLimited(errorCode, shotRetry, attempt)) return
                    CaptureBubble.apply(svc)
                    Toast.makeText(appCtx, shotFailText(errorCode), Toast.LENGTH_SHORT).show()
                }

                override fun onResult(bitmap: Bitmap?, srcW: Int, srcH: Int) {
                    if (bitmap == null) {
                        Toast.makeText(appCtx, R.string.snap_shot_failed, Toast.LENGTH_SHORT).show()
                        return
                    }
                    val shotW = if (srcW > 0) srcW else svc.resources.displayMetrics.widthPixels
                    val shotH = if (srcH > 0) srcH else svc.resources.displayMetrics.heightPixels
                    Io.run("snapshot-save") {
                        try {
                            SnapshotStore.save(appCtx, pkg, act, emptyList(), bitmap, shotW, shotH, splash)
                        } finally {
                            // 全屏位图十几 MB：存盘抛异常也必须回收，不能指望 GC 及时接盘
                            bitmap.recycle()
                        }
                        StatsStore.logEvent(appCtx, "快照（仅截图）：$pkg")
                    }
                    Toast.makeText(appCtx, R.string.snap_shot_only, Toast.LENGTH_LONG).show()
                }
            })
    }

    private fun captureNow(attempt: Int = 0, shotRetry: Int = 0) {
        // 抓快照会在多处被 postDelayed 调度（收起通知栏后、重试等待后），
        // 那些回调里抛异常同样会带走进程。统一在这里兜住
        try {
            captureNowUnsafe(attempt, shotRetry)
        } catch (t: Throwable) {
            svc.traceW("capture-fail attempt=$attempt", t)
            svc.bubbleToast("抓取失败：${t.javaClass.simpleName}")
        }
    }

    /**
     * 截图被系统限流（ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT）时自动重试一次（0.18.17）。
     * 前提：CaptureRetry.shouldRetry（限流错误且重试次数未用完）。
     * 返回 true 表示已排重试，调用方不要再弹失败提示、不要把悬浮钮立刻弹回——
     * 悬浮钮弹回会被截进重试的那一帧里。
     */
    private fun retryShotIfRateLimited(errorCode: Int, shotRetry: Int, attempt: Int): Boolean {
        if (!CaptureRetry.shouldRetry(errorCode, shotRetry)) return false
        svc.traceI("capture-shot-ratelimit retry=${shotRetry + 1}")
        svc.mainHandler.postDelayed({ captureNow(attempt, shotRetry + 1) }, CaptureRetry.RETRY_DELAY_MS)
        return true
    }

    /** 抓快照最终失败时给用户看的话：限流说限流，其它错误说没让截屏 */
    private fun shotFailText(errorCode: Int): Int =
        if (CaptureRetry.isRateLimited(errorCode)) R.string.snap_shot_rate_limited else R.string.snap_shot_failed

    private fun captureNowUnsafe(attempt: Int = 0, shotRetry: Int = 0) {
        // 再试一次拿前台包名：hide 之后活动窗口就是目标 App
        runCatching { svc.rootInActiveWindow?.packageName?.toString() }
            .getOrNull()
            ?.takeIf { it != svc.packageName && it != SYSTEM_UI_PKG }
            ?.let { svc.lastFgPkg = it }
        val candidates = captureCandidates()
        if (candidates.isEmpty()) {
            // 点悬浮钮会先把圆钮藏起来，这一瞬间窗口在重排，
            // rootInActiveWindow 与 window.getRoot() 都可能返回 null。
            // 以前这里直接报错，HyperOS + Android 17 上这就是「抓不到」的主因。
            if (attempt < CAPTURE_MAX_RETRY) {
                svc.mainHandler.postDelayed({ captureNow(attempt + 1, shotRetry) }, CAPTURE_RETRY_DELAY_MS)
                return
            }
            // 一个窗口都拿不到（应用禁了无障碍，连自己的悬浮钮也刚被移除）：
            // 只要知道前台是哪个 App，就还能只存截图
            val fg = svc.lastFgPkg
            svc.traceI("capture-empty attempts=$attempt fg=$fg")
            captureScreenshotOnly(attempt, fg ?: UNKNOWN_PKG, shotRetry)
            return
        }
        // 包名优先取「不是自己」的窗口；取不到再用最后记录的前台包；
        // 两者都没有（应用把无障碍整个屏蔽了，连事件都不发）时存成 unknown，
        // 让用户在快照详情页手动指定目标应用——不能在这里直接报错把路堵死
        val otherPkg = candidates.firstOrNull {
            it.second.packageName?.toString() != svc.packageName
        }?.second?.packageName?.toString()
        val pkg = otherPkg ?: svc.lastFgPkg ?: UNKNOWN_PKG
        svc.traceI("capture attempt=$attempt candidates=${candidates.size} pkg=$pkg otherPkg=$otherPkg")
        // 页面名优先用窗口事件记下来的那个；没有就用窗口根节点的类名补。
        // 补不上时规则会变成「整个 App 生效」，主界面同位置也可能被点到，
        // 所以这里宁可多找一次，也不要把空值直接写进规则
        val act = svc.lastActivityClass[pkg]?.takeIf { it.isNotBlank() }
            ?: candidates.firstOrNull()?.second?.className?.toString()
                ?.takeIf { it.endsWith("Activity") }
            ?: ""
        // 0.18.9：记下抓取时刻在不在开屏窗口，规则据此限定阶段
        val captureSplash = svc.isSplashNow(pkg, SystemClock.elapsedRealtime())
        val w = svc.resources.displayMetrics.widthPixels
        val h = svc.resources.displayMetrics.heightPixels

        // 同一个 App 可能有多个窗口（主窗口 + 浮层 / 对话框），全都抓：
        // 应用内弹窗的关闭钮经常就在独立浮层窗口里，只抓活动窗口会漏掉它。
        // 只收本 App 的窗口（包名读不到的也算），避免把输入法、别的 App 的悬浮窗混进来。
        val windowRoots = ArrayList<Pair<Int, AccessibilityNodeInfo>>(4)
        for ((id, r) in candidates) {
            val p = r.packageName?.toString()
            if (p != null && p != pkg) continue
            windowRoots.add(id to r)
            if (windowRoots.size > SNAPSHOT_MAX_WINDOWS) break
        }
        if (windowRoots.isEmpty()) {
            // 目标 App 的窗口一个都拿不到（它自己把无障碍遍历禁了）：只存截图，
            // 不能拿自己的悬浮钮根充数——那会把大小姐的界面当成目标 App 存进去
            captureScreenshotOnly(attempt, pkg, shotRetry)
            return
        }

        val nodes = ArrayList<SnapshotStore.Node>(SNAPSHOT_MAX_NODES)
        var idx = 0
        for ((winId, wroot) in windowRoots) {
            if (nodes.size >= SNAPSHOT_MAX_NODES) break
            val queue = ArrayDeque<Pair<AccessibilityNodeInfo, String>>()
            queue.add(wroot to "")
            var perWin = 0
            while (queue.isNotEmpty() && nodes.size < SNAPSHOT_MAX_NODES && perWin < SNAPSHOT_MAX_PER_WINDOW) {
                val (node, path) = queue.removeFirst()
                perWin++
                idx++
                val r = Rect()
                node.getBoundsInScreen(r)
                // 负宽高（滚动/动画中间态、WebView 未布局）在快照里没有意义，
                // 还会让用户选中一个点不到的节点，直接不收
                if (r.width() <= 0 || r.height() <= 0) {
                    for (i in 0 until node.childCount) {
                        val child = node.getChild(i) ?: continue
                        queue.add(child to if (path.isEmpty()) "$i" else "$path/$i")
                    }
                    continue
                }
                nodes.add(
                    SnapshotStore.Node(
                        idx, node.className?.toString() ?: "",
                        node.text?.toString() ?: "", node.contentDescription?.toString() ?: "",
                        node.viewIdResourceName ?: "", node.isClickable,
                        r.left, r.top, r.right, r.bottom,
                        path, winId,
                    )
                )
                for (i in 0 until node.childCount) {
                    val child = node.getChild(i) ?: continue
                    queue.add(child to if (path.isEmpty()) "$i" else "$path/$i")
                }
            }
        }
        // 系统界面、加载中的空白页只能抓到一两个节点，存下来是垃圾。
        // 也可能是这一帧只有个空壳弹窗——给重试机会，主窗口的树稍后才就绪
        svc.traceI("capture nodes=${nodes.size} pkg=$pkg windows=${windowRoots.size}")
        if (nodes.size < 3) {
            if (attempt < CAPTURE_MAX_RETRY) {
                svc.mainHandler.postDelayed({ captureNow(attempt + 1, shotRetry) }, CAPTURE_RETRY_DELAY_MS)
                return
            }
            // 还拿不到就是应用自己禁了无障碍遍历（货拉拉企业版主界面就是，
            // 系统级 uiautomator 一样读不到）。降级：只存截图，用户仍能长按取点建坐标规则
            captureScreenshotOnly(attempt, pkg, shotRetry)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val appCtx = svc.applicationContext
            svc.takeScreenshot(android.view.Display.DEFAULT_DISPLAY, svc.mainExecutor,
                object : TakeScreenshotCallback() {
                    override fun onFail(errorCode: Int) {
                        // 限流：自动等一会儿重抓一次；最终失败才弹钮 + 提示
                        if (retryShotIfRateLimited(errorCode, shotRetry, attempt)) return
                        CaptureBubble.apply(svc)
                        Toast.makeText(appCtx, shotFailText(errorCode), Toast.LENGTH_SHORT).show()
                    }

                    override fun onResult(bitmap: Bitmap?, srcW: Int, srcH: Int) {
                        val nodeCount = nodes.size
                        // 宽高用截图自己的尺寸，不是 displayMetrics：
                        // displayMetrics 给的是「应用可用高度」(1220x2453)，不含导航栏；
                        // 截图是整屏 (1220x2712)。拿 2453 当纵向基准，越靠下的控件
                        // 偏差越大（旧快照的框「越往下越偏下」就是这么来的）。
                        val shotW = if (srcW > 0) srcW else w
                        val shotH = if (srcH > 0) srcH else h
                        Io.run("snapshot-save") {
                            try {
                                val dir = SnapshotStore.save(appCtx, pkg, act, nodes, bitmap, shotW, shotH, captureSplash)
                                svc.traceD("snapshot saved ${dir.path} nodes=$nodeCount ${shotW}x$shotH")
                            } finally {
                                // 全屏图 1220×2712 一张 13MB，compress 完就没人用了，
                                // 不主动回收会一直压在 native heap；存盘抛异常时更要收
                                bitmap?.recycle()
                            }
                            StatsStore.logEvent(appCtx, "快照已保存：$pkg（$nodeCount 节点）")
                        }
                        Toast.makeText(appCtx, R.string.snap_saved, Toast.LENGTH_SHORT).show()
                    }
                })
        } else {
            val appCtx = svc.applicationContext
            val nodeCount = nodes.size
            val (realW, realH) = svc.realScreenPx()
            Io.run("snapshot-save") {
                SnapshotStore.save(appCtx, pkg, act, nodes, null, realW, realH, captureSplash)
                StatsStore.logEvent(appCtx, "快照已保存：$pkg（$nodeCount 节点，无截图）")
            }
            Toast.makeText(appCtx, R.string.snap_saved, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * takeScreenshot 回调适配（API 30+），HardwareBuffer 转 Bitmap。
     *
     * 必须标 [RequiresApi]：类声明直接继承 API 30 的接口，minSdk 是 26。
     * 调用点都有 `SDK_INT >= R` 判断，但类本身没有标注时 Lint 会把整片调用判成 NewApi error。
     */
    @RequiresApi(Build.VERSION_CODES.R)
    private inner abstract class TakeScreenshotCallback :
        AccessibilityService.TakeScreenshotCallback {
        override fun onFailure(errorCode: Int) {
            svc.traceW("takeScreenshot failed: $errorCode")
            // 0.18.17：失败怎么处理交给调用方——限流会先自动重试一次，最终失败才弹钮 + 提示
            onFail(errorCode)
        }

        abstract fun onFail(errorCode: Int)

        override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
            var shotW = 0
            var shotH = 0
            var bitmap: Bitmap? = null
            try {
                // 尺寸要在 close() 之前读：HardwareBuffer 关了之后再取宽高就不保证有效
                shotW = screenshot.hardwareBuffer.width
                shotH = screenshot.hardwareBuffer.height
                val hw = Bitmap.wrapHardwareBuffer(screenshot.hardwareBuffer, screenshot.colorSpace)
                bitmap = hw?.copy(Bitmap.Config.ARGB_8888, false)
                // 硬件位图占的是图形内存，copy 完就没用了
                hw?.recycle()
            } catch (t: Throwable) {
                svc.traceW("screenshot-decode-fail", t)
            } finally {
                // 无论解码成不成功都必须关：一张全屏 HardwareBuffer 是十几 MB 的 native 内存，
                // 上面任何一步抛异常时不关就是实打实的泄漏
                runCatching { screenshot.hardwareBuffer.close() }
            }
            try {
                onResult(bitmap, shotW, shotH)
            } catch (t: Throwable) {
                // 回调里还有存盘、转码、Toast 一整套流程，各自都可能抛
                svc.traceW("screenshot-result-fail", t)
            }
        }

        abstract fun onResult(bitmap: Bitmap?, srcW: Int, srcH: Int)
    }
}
