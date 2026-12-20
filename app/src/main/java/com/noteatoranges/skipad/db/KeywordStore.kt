package com.noteatoranges.skipad.db

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import androidx.core.content.edit

/**
 * 关键字表（用户自建）：命中词提高识别，排除词降低误点。
 *
 * 为什么需要：内置词表只有「关闭 / 跳过 / × / 我知道了 / 以后再说」这些通用说法，
 * App 自己的措辞（「放弃福利」「暂不需要」之类）覆盖不到，只能靠几何证据硬猜，
 * 那正是误点最集中的地方。用户知道某个 App 的按钮叫什么，直接告诉他引擎最省事。
 *
 * 约束（写死，不做成配置）：
 * - 单条 ≤10 字；
 * - 每个作用对象命中词 / 排除词各 ≤20 条；
 * - 命中词只是「文本证据」，仍要求控件尺寸像按钮，不允许纯文本命中就点；
 * - 排除词优先级高于命中词，命中就整窗放弃。
 */
data class KeywordRule(
    val id: String,
    val app: String,
    val appLabel: String,
    val hits: List<String>,
    val excludes: List<String>,
    val enabled: Boolean = true,
    val createdAt: Long = 0L,
) {
    val isGlobal: Boolean get() = app == GLOBAL_APP
    val desc: String
        get() = buildString {
            if (hits.isNotEmpty()) append("命中：").append(hits.joinToString("、"))
            if (hits.isNotEmpty() && excludes.isNotEmpty()) append("　")
            if (excludes.isNotEmpty()) append("排除：").append(excludes.joinToString("、"))
        }.ifEmpty { "（空）" }

    companion object {
        const val GLOBAL_APP = "*"
        const val MAX_WORDS = 20
        const val MAX_LEN = 10
    }
}

object KeywordStore {

    private const val FILE = "keywords.json"
    private const val PREFS = "kwver"

    private fun file(context: Context) = File(context.filesDir, FILE)

    private fun splitWords(raw: String): List<String> = raw
        .split(',', '，', '、', ';', '；', ' ')
        .let { normalizeWords(it) }

    /**
     * 0.18.7（codex 审查 P2-20）：导入 / 解析统一走这里规范化——裁剪长度、去空、去重、
     * 截到 [KeywordRule.MAX_WORDS]。以前 parseOne 直接收下数组里的原样字符串，
     * 手改或恶意备份能注入上万条词、超长字符串和重复词，绕过 UI 的 20 条 / 10 字限制。
     */
    private fun normalizeWords(raw: List<String>): List<String> = raw
        .map { it.trim().take(KeywordRule.MAX_LEN) }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(KeywordRule.MAX_WORDS)

    fun parseWords(raw: String): List<String> = splitWords(raw)

    /** 导入结果：可用条数 + 被跳过的坏条目数 */
    data class ImportOutcome(val ok: Int, val skipped: Int)

    /**
     * 解析单条。返回 null 表示该条无任何词可生效。
     * 同 RuleStore：以前 getString("id") 硬取，一条残缺就把整份读成空列表。
     */
    private fun parseOne(j: JSONObject, fallbackId: String): KeywordRule? {
        val hits = j.optJSONArray("hits")?.let { a ->
            normalizeWords((0 until a.length()).map { a.optString(it) })
        } ?: emptyList()
        val excludes = j.optJSONArray("excludes")?.let { a ->
            normalizeWords((0 until a.length()).map { a.optString(it) })
        } ?: emptyList()
        // 两边都为空的条目起不了任何作用，留着只会在界面上占一行
        if (hits.isEmpty() && excludes.isEmpty()) return null
        return KeywordRule(
            id = j.optString("id").takeIf { it.isNotBlank() } ?: fallbackId,
            app = j.optString("app").takeIf { it.isNotBlank() } ?: KeywordRule.GLOBAL_APP,
            appLabel = j.optString("appLabel", ""),
            hits = hits,
            excludes = excludes,
            enabled = j.optBoolean("enabled", true),
            createdAt = j.optLong("createdAt", 0),
        )
    }

    private fun parseAll(arr: JSONArray): Pair<List<KeywordRule>, Int> {
        val out = ArrayList<KeywordRule>(arr.length())
        var skipped = 0
        for (i in 0 until arr.length()) {
            val j = runCatching { arr.getJSONObject(i) }.getOrNull()
            if (j == null) { skipped++; continue }
            val rule = parseOne(j, "legacy-$i-${j.optLong("createdAt", 0L)}")
            if (rule == null) skipped++ else out.add(rule)
        }
        return out to skipped
    }

    @Synchronized
    private fun read(context: Context): List<KeywordRule> {
        val f = file(context)
        if (!f.exists()) return emptyList()
        val parsed = try {
            val text = f.readText().trim()
            if (text.isEmpty()) return emptyList()
            parseAll(JSONArray(text)).first
        } catch (e: Exception) {
            emptyList()
        }
        // 0.18.32：关键字一律全局（对所有 App 的开屏生效）。旧数据里按 App 存的一并归一成全局并写回。
        val normalized = parsed.map {
            if (it.isGlobal) it else it.copy(app = KeywordRule.GLOBAL_APP, appLabel = ALL_APPS_LABEL)
        }
        if (normalized != parsed) write(context, normalized)
        return normalized
    }

    /** 全局词表在界面上的名字（0.18.32：不再有「某 App 的词表」） */
    const val ALL_APPS_LABEL = "所有 App 的开屏"

    /**
     * 整份词表落盘。
     *
     * 和 RuleStore.write 同一类问题：备份恢复从 Io 线程进来，界面改动在主线程，
     * 固定 tmp 名 + 「改名失败先删原文件」的交错会把 keywords.json 清空。这里同样加锁、
     * 随机 tmp、回退改为覆盖写。
     */
    @Synchronized
    private fun write(context: Context, rules: List<KeywordRule>) {
        val arr = JSONArray()
        rules.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("app", r.app)
                put("appLabel", r.appLabel)
                put("hits", JSONArray(r.hits))
                put("excludes", JSONArray(r.excludes))
                put("enabled", r.enabled)
                put("createdAt", r.createdAt)
            })
        }
        // 原子写：同 RuleStore.write，避免半截文件把整份词表读废
        val f = file(context)
        val tmp = File(f.parentFile, "$FILE.${java.util.UUID.randomUUID()}.tmp")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(f)) {
            runCatching { tmp.copyTo(f, overwrite = true) }
            tmp.delete()
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val v = prefs.getInt("v", 0) + 1
        prefs.edit { putInt("v", v) }
        // 写的时候同步内存：服务在热窗口里每 80ms 问一次版本，不更新就会拿旧版本号，
        // 用户刚改完词表却要等下一次冷启动才生效
        cachedVer = v
    }

    fun all(context: Context): List<KeywordRule> = read(context).sortedByDescending { it.createdAt }

    /**
     * 保存一份词表。
     *
     * 数据模型是「一个 App 一份」，所以同一 App 再次保存时**合并**而不是替换：
     * 以前是 `removeAll { it.app == rule.app }`，用户分两次给同一个 App 加词，
     * 第一次的词会静默消失，界面上却只提示「已保存」。
     *
     * 合并规则：命中词 / 排除词各自取并集（去重、按 [KeywordRule.MAX_WORDS] 截断），
     * 启用状态保留用户原来的选择——用户关掉这份词表是明确表态，加几个词不该把它重新打开。
     *
     * 0.18.21（审查 P2-10）：截断不再是静默的——返回 [MergeOutcome] 告诉调用方
     * 没存进去的条数。旧词表已满 20 条时，本次新增会**全部**被截掉，界面继续报
     * 「已合并、旧词不丢」是在骗用户：他以为新词会生效，下次开屏一条都不认。
     */
    @Synchronized
    fun add(context: Context, rule: KeywordRule): MergeOutcome {
        val rules = read(context).toMutableList()
        val at = rules.indexOfFirst { it.app == rule.app }
        var hitsDropped = 0
        var excludesDropped = 0
        if (at >= 0) {
            val old = rules[at]
            val mergedHits = (old.hits + rule.hits).distinct()
            val mergedExcludes = (old.excludes + rule.excludes).distinct()
            hitsDropped = (mergedHits.size - KeywordRule.MAX_WORDS).coerceAtLeast(0)
            excludesDropped = (mergedExcludes.size - KeywordRule.MAX_WORDS).coerceAtLeast(0)
            rules[at] = old.copy(
                appLabel = rule.appLabel.ifEmpty { old.appLabel },
                hits = mergedHits.take(KeywordRule.MAX_WORDS),
                excludes = mergedExcludes.take(KeywordRule.MAX_WORDS),
            )
        } else {
            rules.add(rule)
        }
        write(context, rules)
        return MergeOutcome(hitsDropped, excludesDropped)
    }

    /** 合并后被数量上限截掉的词数（0.18.21）：> 0 就必须在界面上说清楚 */
    data class MergeOutcome(val hitsDropped: Int, val excludesDropped: Int) {
        val totalDropped: Int get() = hitsDropped + excludesDropped
    }

    @Synchronized
    fun remove(context: Context, id: String) {
        write(context, read(context).filter { it.id != id })
    }

    /**
     * 备份恢复第一步（0.18.7，P2-17/20）：只解析不落盘；JSON 非法抛异常，词表不动。
     * 解析时统一走 [normalizeWords]（长度/去重/数量上限与 UI 输入一致）。
     */
    fun parseForImport(bytes: ByteArray): Pair<List<KeywordRule>, Int> {
        val text = String(bytes, Charsets.UTF_8).trim()
        val arr = JSONArray(text)
        return parseAll(arr)
    }

    /** 备份恢复第二步：把已校验的解析结果落盘 */
    @Synchronized
    fun applyImport(context: Context, parsed: List<KeywordRule>) {
        write(context, parsed)
    }

    /** 从备份恢复：解析后规范化落盘（坏条目丢弃并计数），并让服务重新取词 */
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

    /**
     * 开屏关键字对所有 App 生效（0.18.32，用户 2026-12-20 明确要求）：
     * 内置词与用户手输的关键字都是「开屏那几秒」的通用词表，不再按 App 分；
     * 只有页内规则（快照建的节点/路径/像素规则）才按 App 区分。
     *
     * 旧数据里按 App 存的词表一并纳入（读取时已归一成全局）。
     * 排除词先于命中词生效（调用方负责顺序）。
     */
    fun activeWords(context: Context): Pair<List<String>, List<String>> {
        val rules = read(context).filter { it.enabled }
        val hits = LinkedHashSet<String>()
        val excludes = LinkedHashSet<String>()
        rules.forEach { r ->
            hits.addAll(r.hits)
            excludes.addAll(r.excludes)
        }
        return hits.toList() to excludes.toList()
    }

    /** 遗留入口（0.18.32 起与 App 无关，等价于 [activeWords]） */
    fun forApp(context: Context, pkg: String): Pair<List<String>, List<String>> = activeWords(context)

    /**
     * 词表版本号。
     *
     * 同 RuleStore.version：内存里存一份，读过一次就不再碰 SharedPreferences。
     * 开屏热窗口里这个函数每 80ms 被调一次，而它原来每次都过一次同步锁。
     * null = 还没读过（用 null 而不是 0，因为 0 是合法的初始版本号）。
     */
    @Volatile
    private var cachedVer: Int? = null

    fun version(context: Context): Int {
        cachedVer?.let { return it }
        val v = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("v", 0)
        cachedVer = v
        return v
    }
}
