package com.noteatoranges.skipad.db

import android.content.Context
import android.content.res.Configuration
import android.graphics.RectF
import com.noteatoranges.skipad.core.ActivityScope
import com.noteatoranges.skipad.core.EngineTrace
import com.noteatoranges.skipad.core.MatchTiming
import com.noteatoranges.skipad.core.SkipRule
import com.noteatoranges.skipad.core.VersionGate
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import androidx.core.content.edit

/**
 * 用户自建跳过规则（GKD 式）：App + 可选页面 + 匹配条件，JSON 落盘 filesDir/rules.json。
 * kind=node（按控件 viewId/文本匹配后动作）| point（按坐标或相对某控件偏移动作）。
 * version 单调递增，服务据此感知规则变化重建扫描器。
 *
 * 0.10.0 起规则按包名和页面隔离（此前 node 规则不看 app 字段，一条淘宝规则会在所有
 * App 里生效），并补齐冷却/次数上限/动作类型/相对坐标四组参数。
 */
data class SkipAppRule(
    val id: String,
    val app: String,
    val appLabel: String,
    val kind: String,
    val viewId: String? = null,
    val textContains: String? = null,
    val xRatio: Float? = null,
    val yRatio: Float? = null,
    val delayMs: Long = 900L,
    val enabled: Boolean = true,
    val createdAt: Long,
    /** 限定页面（Activity 类名，允许只写后缀）；null = 该 App 全部页面 */
    val activity: String? = null,
    /**
     * 0.18.26：Activity 前缀作用域（对照 GKD 的 activityIds）。
     *
     * 非空时优先于 [activity]：当前页面的 Activity 类名以其中任一条为前缀（或兼容旧写的
     * 后缀短名）才生效。用来把一条「开屏规则」挂到多个开屏 Activity 上
     * （如 `com.taobao.tao.welcome.` 前缀覆盖 WelcomeActivity / WelcomeV2Activity）。
     * 空列表 = 退回 [activity] 的旧语义。
     */
    val activityPrefixes: List<String> = emptyList(),
    /** 0.18.26：这些前缀命中的 Activity 一律不生效（排除优先，对照 GKD 的 excludeActivityIds） */
    val excludeActivityPrefixes: List<String> = emptyList(),
    /**
     * 规则采集时的阶段（0.18.9 新增；0.18.13 起严格隔离）：true = 抓快照时在开屏窗口内，
     * 只在开屏窗口生效；false = 在页内，只在非开屏生效；null = 旧规则（没记阶段），
     * 统一按页内生效（见 [phaseMatches]）。
     *
     * 只靠 [activity] 分不开开屏与页内：单 Activity App（微博 MainTabActivity 之类）
     * 开屏和主界面同一个类名，页内采的规则会命中开屏、开屏采的规则会命中页内。
     */
    val splashOnly: Boolean? = null,
    /** 命中后的动作：click / back / none */
    val action: String = SkipRule.ACTION_CLICK,
    /** 同一条规则两次动作的最小间隔，0 = 不限 */
    val cooldownMs: Long = 1000L,
    /** 同一页面内累计动作次数上限，0 = 不限 */
    val maxCount: Int = 0,
    /**
     * 0.18.29：时序闸门（对照 GKD 的 matchDelay / matchTime，见 [com.noteatoranges.skipad.core.MatchTiming]）。
     * matchDelayMs：同一规则同一节点从第一次命中起至少等这么久才点（默认 0 = 不等）；
     * matchTimeMs ：从第一次命中算起的有效期，超过则这次匹配作废（默认 0 = 不过期）。
     * 目前只走 JSON（快照建规则不写、默认 0）；规则页不展示。
     */
    val matchDelayMs: Long = 0L,
    val matchTimeMs: Long = 0L,
    /**
     * 0.18.31：限定 App 版本（对照 GKD 的 versionCode / versionName matcher，见 [VersionGate]）。
     * 三个都不填（0/0/null）= 不限版本；填了之后版本一变规则自动停用（宁可漏跳，不可误点）。
     * 目前只走 JSON（快照建规则不写、规则页不展示）。
     */
    val minVersionCode: Long = 0L,
    val maxVersionCode: Long = 0L,
    val versionNamePrefix: String? = null,
    /** 相对坐标：锚点控件 id；命中后以锚点矩形为基准计算落点 */
    val anchorVid: String? = null,
    /** 相对坐标：锚点文字（无 id 时用） */
    val anchorText: String? = null,
    /** 相对锚点中心的水平偏移（dp） */
    val dxDp: Int? = null,
    /** 相对锚点底边的垂直偏移（dp） */
    val dyDp: Int? = null,
    /** 结构路径锚点（如 "0/3/1"）：纯图标按钮没有 vid/文字时的定位手段 */
    val nodePath: String? = null,
    /** 路径锚点所属窗口 id（抓取时记录，对不上就让路） */
    val nodeWinId: Int = 0,
    /** 路径锚点记录时的控件类名：回放时类名不符就不点（防页面变动后路径指向别的控件） */
    val nodeCls: String? = null,
    /**
     * 点选时锁定的父容器类名（短名，如 `FrameLayout`）。
     *
     * 只在用户选了「锁父容器」时才有值。用途是解决单看节点分不出归属的问题：
     * 同一个「关闭」文案、甚至同一个含 close 的资源 id，可能既是淘宝 3D 试穿的业务控件，
     * 又是广告 SDK 的开屏退出按钮（design.md 第 13 条）。加上父容器就能分开。
     *
     * 代价是 App 改版换了容器类名会失配（表现为漏跳，不会乱点），
     * 所以默认不加，由用户在确认框里按需勾选。
     */
    val parentCls: String? = null,
    /**
     * 像素规则（0.18.12）：截图取点的模板签名（[com.noteatoranges.skipad.core.PixelMatcher]
     * 的 Base64，12×12 每格一个亮度字节）。
     *
     * 用在无障碍节点树里根本没有节点的自绘弹窗（淘宝「超级吃货卡」这类）：
     * 引擎运行时重新截图，和这份签名比对，图案还在才点。
     */
    val patch: String? = null,
    /** 模板半边长 / 屏幕宽（截图取点时的比例；回放时按当前屏宽还原） */
    val patchRatio: Float? = null,
    /** 路径锚点记录时的大致尺寸（dp）：偏差超 40% 视为已不是同一个控件 */
    val nodeWDp: Int? = null,
    val nodeHDp: Int? = null,
    /** 屏幕中心偏移（dp）：自由取点的存储方式，换分辨率不偏 */
    val dpX: Float? = null,
    val dpY: Float? = null,
    /**
     * 用户点选时那个控件在屏幕上的位置（四边比例 0..1）。
     *
     * 文字匹配的规则只在这个位置附近才动手：同一个词在页面别处出现时点不动，
     * 而在屏幕中央的真按钮却能点（它取代了「正中一律算正文」的粗闸）。
     */
    val zoneL: Float? = null,
    val zoneT: Float? = null,
    val zoneR: Float? = null,
    val zoneB: Float? = null,
    /**
     * 记录 zone 时屏幕是不是横的。
     *
     * zone 是「四边占屏比例」，比例只在同一方向上可比：竖屏时按钮在右上角
     * （宽 85%–98%、高 40%–53%），转成横屏后同一物理位置换算出来是
     * 宽 39%–46%、高 87%–98%，用竖屏的比例去校验必然失配 —— 规则看起来「已启用」，
     * 实际一次都不会命中。存下方向，回放时方向不一致就不拿它当证据，退回
     * 「只按文字/控件匹配」的旧行为，宁可少一层约束，也不要拿错的约束误杀。
     */
    val zoneLand: Boolean? = null,
    /**
     * 记账三件套：最近命中时间、累计次数、命中时的节点证据。
     *
     * 加这三个字段，是因为规则库最大的问题不是「写得不全」而是「不知道哪条已经死了」——
     * 一条规则可以安静地失效半年，界面上它和刚建的那条长得一模一样。
     * 有 lastHitAt 之后，列表能直接显示「已 92 天未命中」，判死权仍然留给人。
     *
     * lastEvidence 记的是命中节点当时的形态（类名 + 尺寸 + 原文），
     * 用来区分「点对了关闭钮」和「点到了一段含关键字的正文」。
     */
    val lastHitAt: Long = 0L,
    val hitCount: Int = 0,
    val lastEvidence: String? = null,
    /**
     * 像素规则的附加模板（0.18.18 多模板）：主模板沿用上面的 xRatio/yRatio/patch/patchRatio，
     * 这里放同一条规则的第 2、第 3 个图案（同一 X 的另一种形态 / 另一处位置）。
     * 最多 [RuleStore.MAX_PIXEL_TEMPLATES] - 1 个，多出来的解析时丢弃。
     */
    val altTemplates: List<PixelTemplate> = emptyList(),
) {
    val hasAnchor: Boolean get() = !anchorVid.isNullOrBlank() || !anchorText.isNullOrBlank()
    val hasPath: Boolean get() = !nodePath.isNullOrBlank()

    /** 位置区间（四边齐了才算） */
    val zone: RectF?
        get() = if (zoneL != null && zoneT != null && zoneR != null && zoneB != null) {
            RectF(zoneL, zoneT, zoneR, zoneB)
        } else null

    /** 动作的中文名，UI 与日志共用 */
    val actionLabel: String
        get() = when (action) {
            SkipRule.ACTION_BACK -> "按返回键"
            SkipRule.ACTION_NONE -> "只看不动"
            else -> "点一下"
        }
}

/** 像素规则的一个附加模板（0.18.18）：位置/尺寸存屏幕比例，换分辨率不偏 */
data class PixelTemplate(
    val xRatio: Float,
    val yRatio: Float,
    val patch: String,
    val patchRatio: Float? = null,
)

object RuleStore {

    private const val FILE = "rules.json"

    /**
     * 导入侧的字段长度闸（0.18.21 审查 P2-9）：UI 与快照生成的字段天然到不了
     * 这个量级，超长的只能来自外部手改/恶意备份。取 200：控件文本在文本长度闸
     * （默认 24 字）之外本就点不动，200 只挡「拿超长字符串拖垮序列化与匹配」
     * 的注入，不误伤任何正常生成的规则。
     */
    const val MAX_FIELD_LEN = 200

    /** 像素模板签名的长度闸：12×12 亮度 Base64 ≈192 字符，600 是数倍余量 */
    const val MAX_PATCH_LEN = 600

    /** 规则总量闸：超出按坏条目丢弃（见 [parseAll]） */
    const val MAX_RULES = 500

    private fun file(context: Context): File = File(context.filesDir, FILE)

    /**
     * 解析单条规则。返回 null 表示该条目残缺到无法归类。
     *
     * 为什么不用 getString 硬取：以前只要有一条缺 id/app/kind，就会抛异常被外层
     * catch 吞掉，整份文件读成空列表 —— 界面上看起来「规则全没了」，此后用户随手点
     * 一下开关（setEnabled 会 write(read().filter{})）就把空列表写回磁盘，原数据真丢。
     * 现在逐条兜：缺 app 或 kind 的丢（不知道该作用于哪个 App，留着反而会变成全局规则），
     * 缺 id 的现场补一个由位置+创建时间构成的稳定 id（同一份文件反复读结果一致）。
     *
     * 0.18.21（审查 P2-9）：导入侧补字段长度闸。UI/快照生成的字段都有自然上限
     * （控件文本受文本长度闸约束、模板签名是定长 Base64），而 [parseForImport]
     * 收的是**外部文件**：手改/恶意备份可以在 8MB 单条目上限内塞超长
     * textContains / viewId / nodePath——落盘后每次 write 全量序列化变慢、
     * 服务热路径缓存持大对象、超长文本匹配拖扫描。超长一律当坏条目丢弃
     * （不是截断：截断会改变匹配语义，丢弃进 skipped 计数，用户可见）。
     */
    private fun parseOne(j: JSONObject, fallbackId: String): SkipAppRule? {
        val app = j.optString("app").takeIf { it.isNotBlank() } ?: return null
        val kind = j.optString("kind").takeIf { it.isNotBlank() } ?: return null
        // 字段长度闸：超出 [MAX_FIELD_LEN] 的字符串字段判为异常条目
        val strFields = listOf(
            "app", "appLabel", "kind", "viewId", "textContains", "activity",
            "anchorVid", "anchorText", "nodePath", "nodeCls", "parentCls",
            "lastEvidence", "versionNamePrefix",
        )
        for (k in strFields) {
            if (j.optString(k).length > MAX_FIELD_LEN) return null
        }
        // 模板签名是 12×12 亮度字节的 Base64（≈192 字符），600 已是数倍余量
        if (j.optString("patch").length > MAX_PATCH_LEN) return null
        return SkipAppRule(
            id = j.optString("id").takeIf { it.isNotBlank() } ?: fallbackId,
            app = app,
            appLabel = j.optString("appLabel").takeIf { it.isNotBlank() } ?: app,
            kind = kind,
            viewId = j.optString("viewId").takeIf { it.isNotEmpty() },
            textContains = j.optString("textContains").takeIf { it.isNotEmpty() },
            xRatio = if (j.has("xRatio")) j.optDouble("xRatio").toFloat() else null,
            yRatio = if (j.has("yRatio")) j.optDouble("yRatio").toFloat() else null,
            delayMs = j.optLong("delayMs", 900L),
            enabled = j.optBoolean("enabled", true),
            createdAt = j.optLong("createdAt", 0L),
            activity = j.optString("activity").takeIf { it.isNotEmpty() },
            activityPrefixes = parsePrefixes(j.optJSONArray("activityPrefixes")),
            excludeActivityPrefixes = parsePrefixes(j.optJSONArray("excludeActivityPrefixes")),
            splashOnly = if (j.has("splashOnly")) j.optBoolean("splashOnly") else null,
            action = j.optString("action").takeIf { it.isNotEmpty() } ?: SkipRule.ACTION_CLICK,
            cooldownMs = j.optLong("cooldownMs", 1000L),
            maxCount = j.optInt("maxCount", 0),
            // 0.18.29：时序闸门（缺省 0 = 不启用；脏值夹回安全区间）
            matchDelayMs = MatchTiming.clampDelay(j.optLong("matchDelayMs", 0L)),
            matchTimeMs = MatchTiming.clampTime(j.optLong("matchTimeMs", 0L)),
            // 0.18.31：版本限定（缺省 0 = 不限）
            minVersionCode = j.optLong("minVersionCode", 0L).coerceAtLeast(0L),
            maxVersionCode = j.optLong("maxVersionCode", 0L).coerceAtLeast(0L),
            versionNamePrefix = j.optString("versionNamePrefix").takeIf { it.isNotEmpty() },
            anchorVid = j.optString("anchorVid").takeIf { it.isNotEmpty() },
            anchorText = j.optString("anchorText").takeIf { it.isNotEmpty() },
            dxDp = if (j.has("dxDp")) j.optInt("dxDp") else null,
            dyDp = if (j.has("dyDp")) j.optInt("dyDp") else null,
            nodePath = j.optString("nodePath").takeIf { it.isNotEmpty() },
            nodeWinId = j.optInt("nodeWinId", 0),
            nodeCls = j.optString("nodeCls").takeIf { it.isNotEmpty() },
            parentCls = j.optString("parentCls").takeIf { it.isNotEmpty() },
            patch = j.optString("patch").takeIf { it.isNotEmpty() },
            patchRatio = if (j.has("patchRatio")) j.optDouble("patchRatio").toFloat() else null,
            nodeWDp = if (j.has("nodeWDp")) j.optInt("nodeWDp") else null,
            nodeHDp = if (j.has("nodeHDp")) j.optInt("nodeHDp") else null,
            dpX = if (j.has("dpX")) j.optDouble("dpX").toFloat() else null,
            dpY = if (j.has("dpY")) j.optDouble("dpY").toFloat() else null,
            zoneL = if (j.has("zoneL")) j.optDouble("zoneL").toFloat() else null,
            zoneT = if (j.has("zoneT")) j.optDouble("zoneT").toFloat() else null,
            zoneR = if (j.has("zoneR")) j.optDouble("zoneR").toFloat() else null,
            zoneB = if (j.has("zoneB")) j.optDouble("zoneB").toFloat() else null,
            // 旧规则没有这个字段：当作「不知道方向」，回放时按不校验处理（见 zoneFor）
            zoneLand = if (j.has("zoneLand")) j.optBoolean("zoneLand") else null,
            lastHitAt = j.optLong("lastHitAt", 0L),
            hitCount = j.optInt("hitCount", 0),
            lastEvidence = j.optString("lastEvidence").takeIf { it.isNotEmpty() },
            altTemplates = parseAlts(j.optJSONArray("altTemplates")),
        )
    }

    /**
     * 0.18.26：Activity 前缀列表的解析闸。外部导入的数组可能超长/超多条，逐条丢弃：
     * 空串、超长（> [ActivityScope.MAX_PREFIX_LEN]）、超量（> [ActivityScope.MAX_PREFIXES]）。
     */
    private fun parsePrefixes(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(4)
        for (i in 0 until arr.length()) {
            if (out.size >= ActivityScope.MAX_PREFIXES) break
            val s = arr.optString(i).trim()
            if (s.isEmpty() || s.length > ActivityScope.MAX_PREFIX_LEN) continue
            if (s !in out) out.add(s)
        }
        return out
    }

    /** 附加模板解析（0.18.18）：缺字段/非数字/空签名的条目单条丢弃，不连带整条规则 */
    private fun parseAlts(arr: JSONArray?): List<PixelTemplate> {
        if (arr == null) return emptyList()
        val out = ArrayList<PixelTemplate>(MAX_PIXEL_TEMPLATES - 1)
        for (i in 0 until arr.length()) {
            if (out.size >= MAX_PIXEL_TEMPLATES - 1) break
            val o = runCatching { arr.getJSONObject(i) }.getOrNull() ?: continue
            val patch = o.optString("patch").takeIf { it.isNotBlank() } ?: continue
            if (!o.has("xRatio") || !o.has("yRatio")) continue
            val x = o.optDouble("xRatio", Double.NaN).toFloat()
            val y = o.optDouble("yRatio", Double.NaN).toFloat()
            if (x.isNaN() || y.isNaN()) continue
            val ratio = if (o.has("patchRatio")) o.optDouble("patchRatio").toFloat() else null
            out.add(PixelTemplate(x, y, patch, ratio))
        }
        return out
    }

    /** 逐条解析整份数组，坏条目跳过并计数，绝不因一条坏全盘归零 */
    private fun parseAll(arr: JSONArray): Pair<MutableList<SkipAppRule>, Int> {
        val out = ArrayList<SkipAppRule>(arr.length())
        var skipped = 0
        for (i in 0 until arr.length()) {
            val j = runCatching { arr.getJSONObject(i) }.getOrNull()
            if (j == null) { skipped++; continue }
            val rule = parseOne(j, "legacy-$i-${j.optLong("createdAt", 0L)}")
            if (rule == null) skipped++ else out.add(rule)
        }
        // 0.18.21（审查 P2-9）：总量闸。正常使用几十条到头（快照 prune 只留 30 份，
        // 手输词另在 KeywordStore 管）；外部导入塞几百上千条会把热路径 read 缓存
        // 和全量序列化一起拖死。超出的按坏条目计数（skipped 用户可见），
        // 保留前 500 条——顺序即文件原序，用户自建的排前面（备份导出按 createdAt 降序）。
        if (out.size > MAX_RULES) {
            skipped += out.size - MAX_RULES
            while (out.size > MAX_RULES) out.removeAt(out.size - 1)
        }
        return out to skipped
    }

    /**
     * 内存缓存：版本号 + 解析结果。
     *
     * 规则查询在无障碍回调里是热路径（每个事件都要取一次路径规则、页面规则），
     * 而 read() 是「读盘 + 解析 JSON」。信息流滑动时事件一秒十几个，每次都来一遍
     * 就是在主线程上反复卡顿。每次 write 都会让 version 自增，所以缓存失效是精确的。
     */
    @Volatile
    private var cache: List<SkipAppRule> = emptyList()

    @Volatile
    private var cacheVer: Int = -1

    /**
     * 0.18.7（codex 审查 P2-19）：读缓存与解析也进同一把锁。以前只有 [write]/[flushHits]
     * 是 @Synchronized，add/remove/setEnabled/cycleAction/setScope/importFrom 都是
     * 「read → 改 → write」两步：主线程 UI 操作与 IO 线程备份恢复交错时会基于同一份旧列表
     * 各自写回，后写覆盖先写（刚加的规则被删、命中统计丢失）。现在整个读改写在同一临界区。
     */
    @Synchronized
    private fun read(context: Context): MutableList<SkipAppRule> {
        val v = version(context)
        if (v == cacheVer) return cache.toMutableList()
        val f = file(context)
        val parsed: MutableList<SkipAppRule> = if (!f.exists()) {
            mutableListOf()
        } else try {
            val text = f.readText().trim()
            if (text.isEmpty()) mutableListOf() else parseAll(JSONArray(text)).first
        } catch (e: Exception) {
            // 整份不是合法 JSON 数组：只能当作没有，但不再连带其它逻辑出错
            mutableListOf()
        }
        cache = parsed
        cacheVer = v
        return parsed.toMutableList()
    }

    /**
     * 整份规则落盘。
     *
     * **必须加锁**：调用方来自两个线程——界面（主线程，切开关/换动作/删规则）与服务侧记账
     * （`flushHits`），备份恢复还会从 Io 线程直接进来（`importFrom`）。以前这里没有锁，
     * 加上固定的 `rules.json.tmp` 文件名和「改名失败就 f.delete()」的回退，最坏的交错是：
     * 线程 A 已把 tmp 改名成正式文件，线程 B 的 renameTo 失败 → 删掉刚写好的正式文件，
     * 而它自己的 tmp 也没了 → **rules.json 整个消失**，界面「规则全没了」且不可恢复。
     *
     * 现在：同一把锁（`flushHits` 也是 `@Synchronized`，重入安全）、tmp 名带随机后缀、
     * 回退改成「覆盖写」而不是先删原文件。
     */
    @Synchronized
    fun write(context: Context, rules: List<SkipAppRule>, bump: Boolean = true) {
        val arr = JSONArray()
        rules.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("app", r.app)
                put("appLabel", r.appLabel)
                put("kind", r.kind)
                r.viewId?.let { put("viewId", it) }
                r.textContains?.let { put("textContains", it) }
                r.xRatio?.let { put("xRatio", it.toDouble()) }
                r.yRatio?.let { put("yRatio", it.toDouble()) }
                put("delayMs", r.delayMs)
                put("enabled", r.enabled)
                put("createdAt", r.createdAt)
                r.activity?.let { put("activity", it) }
                if (r.activityPrefixes.isNotEmpty()) {
                    put("activityPrefixes", JSONArray().apply { r.activityPrefixes.forEach { put(it) } })
                }
                if (r.excludeActivityPrefixes.isNotEmpty()) {
                    put("excludeActivityPrefixes", JSONArray().apply { r.excludeActivityPrefixes.forEach { put(it) } })
                }
                r.splashOnly?.let { put("splashOnly", it) }
                put("action", r.action)
                put("cooldownMs", r.cooldownMs)
                put("maxCount", r.maxCount)
                if (r.matchDelayMs > 0L) put("matchDelayMs", r.matchDelayMs)
                if (r.matchTimeMs > 0L) put("matchTimeMs", r.matchTimeMs)
                if (r.minVersionCode > 0L) put("minVersionCode", r.minVersionCode)
                if (r.maxVersionCode > 0L) put("maxVersionCode", r.maxVersionCode)
                r.versionNamePrefix?.let { put("versionNamePrefix", it) }
                r.anchorVid?.let { put("anchorVid", it) }
                r.anchorText?.let { put("anchorText", it) }
                r.dxDp?.let { put("dxDp", it) }
                r.dyDp?.let { put("dyDp", it) }
                r.nodePath?.let { put("nodePath", it) }
                if (r.nodeWinId != 0) put("nodeWinId", r.nodeWinId)
                r.nodeCls?.let { put("nodeCls", it) }
                r.parentCls?.let { put("parentCls", it) }
                r.patch?.let { put("patch", it) }
                r.patchRatio?.let { put("patchRatio", it.toDouble()) }
                r.nodeWDp?.let { put("nodeWDp", it) }
                r.nodeHDp?.let { put("nodeHDp", it) }
                r.dpX?.let { put("dpX", it.toDouble()) }
                r.dpY?.let { put("dpY", it.toDouble()) }
                r.zoneL?.let { put("zoneL", it.toDouble()) }
                r.zoneT?.let { put("zoneT", it.toDouble()) }
                r.zoneR?.let { put("zoneR", it.toDouble()) }
                r.zoneB?.let { put("zoneB", it.toDouble()) }
                r.zoneLand?.let { put("zoneLand", it) }
                if (r.lastHitAt > 0L) put("lastHitAt", r.lastHitAt)
                if (r.hitCount > 0) put("hitCount", r.hitCount)
                r.lastEvidence?.let { put("lastEvidence", it) }
                if (r.altTemplates.isNotEmpty()) {
                    put("altTemplates", JSONArray().apply {
                        r.altTemplates.take(MAX_PIXEL_TEMPLATES - 1).forEach { t ->
                            put(JSONObject().apply {
                                put("xRatio", t.xRatio.toDouble())
                                put("yRatio", t.yRatio.toDouble())
                                put("patch", t.patch)
                                t.patchRatio?.let { put("patchRatio", it.toDouble()) }
                            })
                        }
                    })
                }
            })
        }
        // 原子写：先落临时文件再改名。直接 writeText 若中途被杀，会留下半截 JSON，
        // 那份文件连「合法数组」都不是，等于规则全丢且无从恢复。
        // tmp 名必须唯一：固定名字在两个线程同时写时会被互相截断。
        val f = file(context)
        val tmp = File(f.parentFile, "$FILE.${UUID.randomUUID()}.tmp")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(f)) {
            // 回退绝不先删原文件：删了又没改成名，等于把用户数据清空
            runCatching { tmp.copyTo(f, overwrite = true) }
            tmp.delete()
        }
        if (bump) bumpVersion(context)
    }

    fun all(context: Context): List<SkipAppRule> = read(context).sortedByDescending { it.createdAt }

    // ———————— 命中记账 ————————

    private data class PendingHit(val at: Long, val evidence: String, val count: Int)

    /**
     * 攒着待落盘的命中记录。
     *
     * 不直接写盘：命中发生在无障碍回调里，一次开屏跳转会连着来好几个事件，
     * 每次都 read+write 整个 rules.json 是主线程上的灾难（几百条规则序列化）。
     * 先攒着，由服务延迟几秒合并刷一次。
     *
     * count 要累加而不是覆盖：同一条规则在 5 秒窗口里连中两次（比如两页开屏）
     * 只留最后一次，hitCount 就成了「刷盘次数」而不是「命中次数」。
     */
    private val pendingHits = java.util.concurrent.ConcurrentHashMap<String, PendingHit>()

    /** 记一次命中（只记用户规则，内置规则不进来） */
    fun noteHit(ruleId: String, evidence: String) {
        val hit = PendingHit(System.currentTimeMillis(), evidence.take(80), 1)
        pendingHits.merge(ruleId, hit) { old, new -> PendingHit(new.at, new.evidence, old.count + 1) }
    }

    fun hasPendingHits(): Boolean = pendingHits.isNotEmpty()

    /**
     * 把攒下的命中写回规则文件。
     *
     * bump=false：记账不改匹配条件，没必要让服务重建扫描器——重建要重新编译正则，
     * 还会打断当前窗口的冷却状态。但写完必须同步更新内存缓存，否则下一次 flush
     * 会拿着旧的 hitCount 再写一遍，累加就丢了。
     */
    @Synchronized
    fun flushHits(context: Context) {
        if (pendingHits.isEmpty()) return
        val snap = HashMap<String, PendingHit>()
        for (k in pendingHits.keys.toList()) {
            pendingHits.remove(k)?.let { snap[k] = it }
        }
        if (snap.isEmpty()) return
        val rules = read(context)
        var changed = false
        val out = rules.map { r ->
            val h = snap[r.id] ?: return@map r
            changed = true
            r.copy(hitCount = r.hitCount + h.count, lastHitAt = h.at, lastEvidence = h.evidence)
        }
        if (!changed) return
        write(context, out, bump = false)
        cache = out
    }

    /** 只保留一条：同 App 同匹配条件的重复规则没有意义（整段 read-modify-write 原子，P2-19） */
    @Synchronized
    fun add(context: Context, rule: SkipAppRule) {
        val rules = read(context)
        rules.removeAll { sameMatcher(it, rule) }
        rules.add(rule)
        write(context, rules)
    }

    /** 两条规则是不是「同一个匹配条件」：见顶层 [sameMatcherOf]（0.18.21 抽出为可单测） */
    private fun sameMatcher(a: SkipAppRule, b: SkipAppRule): Boolean = sameMatcherOf(a, b)

    @Synchronized
    fun remove(context: Context, id: String) {
        write(context, read(context).filter { it.id != id })
    }

    /** 导入结果：可用条数 + 被跳过的坏条目数 */
    data class ImportOutcome(val ok: Int, val skipped: Int)

    /**
     * 备份恢复第一步（0.18.7，P2-17/18）：**只解析、不落盘**。JSON 非法直接抛异常，
     * 两条路径都不触碰现有规则 —— 让 Backup 能在任何写盘之前把整份恢复校验完。
     */
    fun parseForImport(bytes: ByteArray): Pair<List<SkipAppRule>, Int> {
        val text = String(bytes, Charsets.UTF_8).trim()
        val arr = JSONArray(text)
        return parseAll(arr)
    }

    /** 备份恢复第二步：把已校验的解析结果原子落盘（P2-17 的事务提交阶段） */
    @Synchronized
    fun applyImport(context: Context, parsed: List<SkipAppRule>) {
        write(context, parsed)
    }

    /**
     * 从备份恢复：解析后按当前格式规范化落盘，返回真实可用条数。
     *
     * 以前是「校验是 JSON 数组就原样写回」，于是残缺条目能骗过校验：提示恢复 5 条，
     * 实际读出来 0 条。现在先解析成对象再 write，坏条目当场丢掉并计数告诉用户，
     * 下一次读到的就是干净数据。
     */
    @Synchronized
    fun importFrom(context: Context, bytes: ByteArray): ImportOutcome {
        val (parsed, skipped) = parseForImport(bytes)
        write(context, parsed)
        return ImportOutcome(parsed.size, skipped)
    }

    @Synchronized
    fun setEnabled(context: Context, id: String, enabled: Boolean) {
        write(context, read(context).map { if (it.id == id) it.copy(enabled = enabled) else it })
    }

    /** 切换动作（点击 → 返回键 → 只匹配 → 点击） */
    @Synchronized
    fun cycleAction(context: Context, id: String): SkipAppRule? {
        var updated: SkipAppRule? = null
        val rules = read(context).map { r ->
            if (r.id != id) r else {
                val next = when (r.action) {
                    SkipRule.ACTION_CLICK -> SkipRule.ACTION_BACK
                    SkipRule.ACTION_BACK -> SkipRule.ACTION_NONE
                    else -> SkipRule.ACTION_CLICK
                }
                r.copy(action = next).also { updated = it }
            }
        }
        if (updated != null) write(context, rules)
        return updated
    }

    /** 切换作用范围：本页面 ↔ 全应用（需要一个 Activity 值才能设成"本页面"） */
    @Synchronized
    fun setScope(context: Context, id: String, activity: String?): SkipAppRule? {
        var updated: SkipAppRule? = null
        val rules = read(context).map { r ->
            if (r.id != id) r else r.copy(activity = activity).also { updated = it }
        }
        if (updated != null) write(context, rules)
        return updated
    }

    /**
     * 页面匹配（单个 activity 值的旧口径）：规则没写页面即全应用生效；写了就按类名后缀比，
     * 这样「.MainActivity」「SplashActivity」这种写法都能对上完整类名。
     * 0.18.26 起实际判定收敛到 [ActivityScope.hit]，这里只是兼容入口。
     */
    fun activityMatches(ruleActivity: String?, currentActivity: String?): Boolean {
        if (ruleActivity.isNullOrBlank()) return true
        if (currentActivity.isNullOrBlank()) return false
        return ActivityScope.hit(currentActivity, ruleActivity)
    }

    /**
     * 0.18.26：按一条规则自己的作用域字段判页面：
     * `activityPrefixes` 非空 → 用它（前缀白名单）；否则退回旧的单个 [SkipAppRule.activity]；
     * `excludeActivityPrefixes` 排除优先。两边都空 = 不限页面。
     */
    fun activityMatches(rule: SkipAppRule, currentActivity: String?): Boolean =
        ActivityScope.matches(
            currentActivity,
            ActivityScope.effectivePrefixes(rule.activity, rule.activityPrefixes),
            rule.excludeActivityPrefixes,
        )

    /**
     * 0.18.31：规则限定 App 版本（[VersionGate]）。三个字段都没填 → 直接 true（快路径，不查包）；
     * 填了但读不到已装版本 → false（不知道版本就不动手，宁可漏）。
     */
    @Suppress("DEPRECATION")
    fun versionAllows(context: Context, rule: SkipAppRule): Boolean {
        if (!VersionGate.constrained(rule.minVersionCode, rule.maxVersionCode, rule.versionNamePrefix)) return true
        val pi = try {
            context.packageManager.getPackageInfo(rule.app, 0)
        } catch (e: Exception) {
            return false
        }
        val code = if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
        return VersionGate.allows(code, pi.versionName, rule.minVersionCode, rule.maxVersionCode, rule.versionNamePrefix)
    }

    /** 某 App（某页面）下生效的规则 */
    fun forApp(context: Context, app: String, activity: String?): List<SkipAppRule> =
        read(context).filter { ruleBelongsToApp(it, app, activity) && versionAllows(context, it) }

    /**
     * 阶段匹配（0.18.13 起严格隔离，不再有「两阶段都生效」的旧规则）：
     * - `splashOnly == true`  → 开屏专属，只在开屏窗口生效；
     * - `splashOnly == false` → 页内专属，只在开屏窗口之外生效；
     * - `splashOnly == null`  → 0.18.9 之前采的旧规则没记阶段，统一按**页内**处理。
     *   开屏侧只认内置词表、关键字和开屏快照生成的规则：开屏只有 4 秒窗口，
     *   旧规则若在开屏里跑，等于把页面上任意同名控件交给一个 4 秒里的盲点。
     *
     * 简化后的模型（0.18.13）：
     * - 开屏：内置「跳过 / 关闭 / X / 倒计时」+ 用户关键字 + 开屏快照规则，全部只看 splash=true；
     * - 页内：只跑页内快照规则（含像素规则），全部只看 splash=false。
     */
    fun phaseMatches(splashOnly: Boolean?, splash: Boolean): Boolean =
        (splashOnly == true) == splash

    /**
     * 0.18.17：规则页迁移提示要列的旧规则——0.18.9 之前建的规则没记阶段（splashOnly == null），
     * 0.18.13 起统一按页内生效，原本为开屏建的那部分等于静默失效，需要提示用户重抓开屏快照。
     *
     * 只挑还会执行的类型（node / pixel）：已停用的坐标规则（point）列出来只会增加噪音。
     */
    fun legacyPhaseRules(rules: List<SkipAppRule>): List<SkipAppRule> =
        rules.filter { it.splashOnly == null && (it.kind == "node" || it.kind == KIND_PIXEL) }

    /**
     * 这条规则是否属于当前 App / 页面（0.18.1 从三处 inline filter 抽出来的纯函数）。
     *
     * 三处调用（forApp / nodeRulesAsScannerRules / pathRules）原来各自写一遍
     * `it.enabled && it.app == app && activityMatches(...)`，改一处漏两处的风险不值。
     * 抽出来也才可能上 JVM 单测——此前「淘宝规则只在淘宝生效」这层**没有测试**，
     * 只测了 activity 匹配；返回 true 而 app 不同就等于把淘宝规则带进了其它 App。
     */
    fun ruleBelongsToApp(rule: SkipAppRule, app: String, activity: String?): Boolean =
        rule.enabled && rule.app == app && activityMatches(rule, activity)

    /**
     * 规则作用域总闸（0.18.16，用户硬要求：开屏↔页内绝不相互影响、采集规则只对采集 App 有效）。
     *
     * 一条规则能否在当前上下文执行，必须同时满足：
     * 1. 启用（[ruleBelongsToApp] 内含）；
     * 2. `rule.app == 当前前台 App`，精确相等，不做前缀/模糊匹配；
     * 3. 页面匹配（规则绑了页面时只认那一页）；
     * 4. `rule.splashOnly == 当前阶段`（开屏规则不进页内、页内规则不进开屏；旧规则 null 归页内）。
     *
     * node / path / pixel 三种规则的查询全部先过这一道闸，避免某条查询漏掉某一项。
     */
    fun ruleScopeAllows(rule: SkipAppRule, app: String, activity: String?, splash: Boolean): Boolean =
        ruleBelongsToApp(rule, app, activity) && phaseMatches(rule.splashOnly, splash)

    /** 节点类规则转内置扫描规则（引擎复用 NodeScanner），已按包名、页面与阶段过滤。
     *  带结构路径的规则由服务单独按路径解析，不交给扫描器
     */
    fun nodeRulesAsScannerRules(context: Context, app: String, activity: String?, splash: Boolean): List<SkipRule> =
        read(context)
            .filter {
                ruleScopeAllows(it, app, activity, splash) &&
                    versionAllows(context, it) &&
                    it.kind == "node" &&
                    it.nodePath.isNullOrBlank()
            }
            .map { r ->
                // 0.18.6（codex 审查 P1-6）：方向不一致不再把 zone 清成 null（那会被当成
                // 「没有位置约束」，同名文字在整页任何位置都能命中），而是整条规则停用。
                val zoneWanted = r.textContains != null
                val z = r.zone
                val land = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                val landMismatch = z != null && r.zoneLand != null && r.zoneLand != land
                if (zoneWanted && landMismatch) {
                    EngineTrace.add(
                        "zone-skip ${r.id} 记录时${if (r.zoneLand == true) "横屏" else "竖屏"}、当前" +
                            "${if (land) "横屏" else "竖屏"}，规则本轮停用（不撤销位置约束）"
                    )
                }
                SkipRule(
                    // 没绑定页面的规则单独打标：这类规则在全应用生效，主界面同位置也可能命中，
                    // 执行前必须看到广告迹象才允许点（见 scanAndAct）
                    id = if (r.activity.isNullOrBlank() && r.activityPrefixes.isEmpty()) "userfree:${r.id}" else "user:${r.id}",
                    patterns = listOfNotNull(r.textContains),
                    viewIds = listOfNotNull(r.viewId?.lowercase(java.util.Locale.ROOT)),
                    // 0.18.6：用户规则面积上限从 0.3 收到 0.12（与内置同值）——30% 屏的
                    // 「可点祖先」等于半张卡片/整条横幅（codex 审查 P1-3）
                    maxAreaRatio = 0.12f,
                    action = r.action,
                    cooldownMs = r.cooldownMs,
                    maxCount = r.maxCount,
                    matchDelayMs = r.matchDelayMs,
                    matchTimeMs = r.matchTimeMs,
                    // 只给文字规则加位置约束：viewId / 结构路径已经精确指向控件本身，
                    // 再加位置反而会在布局微调后把规则判死
                    zone = if (zoneWanted && !landMismatch) z else null,
                    zoneMismatch = zoneWanted && landMismatch,
                    // 父容器锁定只在用户手动选过时生效；空列表 = 不校验，与旧版本行为一致
                    parentNames = listOfNotNull(r.parentCls),
                )
            }

    /**
     * 坐标类规则已停用（0.17.72）。
     *
     * `pointRules()` 原来在这里，全项目没有调用点——引擎不执行坐标规则，
     * 这个查询只是「看着像是还在用」。旧规则数据仍留在库里，是为了让用户在
     * 规则页看得见、删得掉；读取靠 [read]，不需要单独的查询入口。
     * dpX/dpY 字段本身保留在 [SkipAppRule] 里，旧备份照样能反序列化。
     */

    /** 像素规则（0.18.12）：kind=pixel，模板签名与落点比例齐全才算数 */
    const val KIND_PIXEL = "pixel"

    /** 一条像素规则最多挂几个模板：主模板 + 2 个附加（0.18.18 多模板，阈值不变） */
    const val MAX_PIXEL_TEMPLATES = 3

    /**
     * 把一条像素规则展开成模板列表（0.18.18）：主模板在前，附加模板在后，最多 [MAX_PIXEL_TEMPLATES] 个。
     *
     * 纯函数，JVM 单测钉死「主模板缺字段/不是像素规则 → 空；附加模板截到 2 个」。
     */
    fun pixelSlots(rule: SkipAppRule): List<PixelTemplate> {
        if (rule.kind != KIND_PIXEL) return emptyList()
        val x = rule.xRatio ?: return emptyList()
        val y = rule.yRatio ?: return emptyList()
        val p = rule.patch?.takeIf { it.isNotBlank() } ?: return emptyList()
        val out = ArrayList<PixelTemplate>(MAX_PIXEL_TEMPLATES)
        out.add(PixelTemplate(x, y, p, rule.patchRatio))
        for (t in rule.altTemplates) {
            if (out.size >= MAX_PIXEL_TEMPLATES) break
            if (t.patch.isBlank()) continue
            out.add(t)
        }
        return out
    }

    /**
     * 给已有像素规则追加一个附加模板（0.18.18）。
     * 返回 false = 规则不在 / 不是像素规则 / 模板已满 / 同图案同位置已有。
     */
    @Synchronized
    fun appendPixelTemplate(context: Context, ruleId: String, tpl: PixelTemplate): Boolean {
        val rules = read(context)
        val idx = rules.indexOfFirst { it.id == ruleId }
        if (idx < 0) return false
        val r = rules[idx]
        if (r.kind != KIND_PIXEL) return false
        val slots = pixelSlots(r)
        if (slots.size >= MAX_PIXEL_TEMPLATES) return false
        if (slots.any {
                it.patch == tpl.patch &&
                    kotlin.math.abs(it.xRatio - tpl.xRatio) < 0.02f &&
                    kotlin.math.abs(it.yRatio - tpl.yRatio) < 0.02f
            }
        ) return false
        rules[idx] = r.copy(altTemplates = r.altTemplates + tpl)
        write(context, rules)
        return true
    }

    /**
     * 像素规则只对规则里的 app 生效（0.18.12，用户明确要求），并按页面与阶段过滤。
     * 纯函数，JVM 单测直接钉「淘宝的像素规则不会在别的 App 生效」。
     */
    fun pixelRuleBelongs(rule: SkipAppRule, app: String, activity: String?, splash: Boolean): Boolean =
        ruleScopeAllows(rule, app, activity, splash) &&
            rule.kind == KIND_PIXEL &&
            !rule.patch.isNullOrBlank() &&
            rule.xRatio != null && rule.yRatio != null

    /** 当前 App / 页面 / 阶段可用的像素规则 */
    fun pixelRules(context: Context, app: String, activity: String?, splash: Boolean): List<SkipAppRule> =
        read(context).filter { pixelRuleBelongs(it, app, activity, splash) && versionAllows(context, it) }

    /** 带结构路径的节点规则：服务按「窗口根 → 子索引」直接定位，不靠文字/ID */
    fun pathRules(context: Context, app: String, activity: String?, splash: Boolean): List<SkipAppRule> =
        read(context).filter {
            ruleScopeAllows(it, app, activity, splash) &&
                versionAllows(context, it) &&
                it.kind == "node" &&
                !it.nodePath.isNullOrBlank()
        }

    @Volatile
    private var ver: Int = 0

    private fun bumpVersion(context: Context) {
        ver = context.getSharedPreferences("rulever", Context.MODE_PRIVATE)
            .getInt("v", 0) + 1
        context.getSharedPreferences("rulever", Context.MODE_PRIVATE)
            .edit { putInt("v", ver) }
    }

    /**
     * 规则版本号。每个界面事件都会问一次，所以先走内存。
     *
     * 以前直接读 SharedPreferences：虽然它本身有内存缓存不落盘，但每次都要过一次
     * 同步锁，而这里 @Volatile 的 ver 字段明明已经维护着同一个值却没被用上。
     * ver 初值 0 = 「还没读过盘」，读一次填上之后就一直走内存。
     */
    fun version(context: Context): Int {
        if (ver != 0) return ver
        ver = context.getSharedPreferences("rulever", Context.MODE_PRIVATE).getInt("v", 0)
        return ver
    }
}

/**
 * 两条规则是不是「同一个匹配条件」（[RuleStore.add] 去重用）。
 *
 * 以前只比 app/kind/viewId/textContains/activity，而坐标规则和层级规则这几个字段
 * 都是空的，于是在同一页建第二条时会被当成重复，把前一条覆盖掉——用户在同一页
 * 给两个按钮建规则，最后只剩后建的那一个。锚点、偏移、路径、落点都要参与比较。
 *
 * 0.18.21（审查 P0）：补齐 [SkipAppRule.splashOnly] / [nodeCls] / [nodeWinId]——
 * 阶段是现行模型里匹配条件的一部分（[RuleStore.ruleScopeAllows] 把
 * [RuleStore.phaseMatches] 当执行闸门）：开屏采的「跳过」和页内采的「跳过」
 * 是两条不同规则、分别服务两个阶段，漏比会把另一阶段那条静默删掉
 * （开屏从此漏跳，规则页无提示）。路径规则的窗口号与记录类名同理：
 * App 改版后重抓重建，不该把旧变体的校验特征抹掉。
 * 判错方向与红线一致：多比一个字段 = 宁可不合并（漏跳），绝不因少比而误删。
 *
 * 抽成顶层函数与 NodeScanner.textLenLimit 同理：能脱离 Android 运行时做单测——
 * 「跨阶段重建不删另一阶段」这层此前**没有测试**，而 add() 需要 Context。
 */
internal fun sameMatcherOf(a: SkipAppRule, b: SkipAppRule): Boolean =
    a.app == b.app && a.kind == b.kind && a.activity == b.activity &&
        // 0.18.26：作用域前缀列表也是匹配条件的一部分（同 activity 字段同理）
        a.activityPrefixes == b.activityPrefixes &&
        a.excludeActivityPrefixes == b.excludeActivityPrefixes &&
        a.matchDelayMs == b.matchDelayMs && a.matchTimeMs == b.matchTimeMs &&
        a.minVersionCode == b.minVersionCode && a.maxVersionCode == b.maxVersionCode &&
        a.versionNamePrefix == b.versionNamePrefix &&
        a.splashOnly == b.splashOnly &&
        a.viewId == b.viewId && a.textContains == b.textContains &&
        a.nodePath == b.nodePath &&
        a.nodeCls == b.nodeCls && a.nodeWinId == b.nodeWinId &&
        // 父容器也是匹配条件的一部分：同词同页但锁的容器不同，是两条规则
        a.parentCls == b.parentCls &&
        a.patch == b.patch &&
        a.anchorVid == b.anchorVid && a.anchorText == b.anchorText &&
        a.dxDp == b.dxDp && a.dyDp == b.dyDp &&
        a.dpX == b.dpX && a.dpY == b.dpY &&
        a.zoneL == b.zoneL && a.zoneT == b.zoneT &&
        a.zoneR == b.zoneR && a.zoneB == b.zoneB &&
        a.xRatio == b.xRatio && a.yRatio == b.yRatio
