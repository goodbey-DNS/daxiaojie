package com.noteatoranges.skipad.util

import android.content.Context
import com.noteatoranges.skipad.db.KeywordStore
import com.noteatoranges.skipad.db.RuleStore
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 备份导出：把「规则 + 关键字 + 快照节点树」打成一个 zip。
 *
 * 为什么不含截图：一份全屏图动辄几 MB，30 份快照就是几百 MB，
 * 备份的本意是保住「重建规则所需的最小数据」——节点树 + meta 足够，
 * 截图丢了可以重抓，规则丢了要重新点一遍。
 */
object Backup {

    /**
     * 备份包标识：manifest.json 里的 app 字段必须等于它，否则不认。
     *
     * 这是**文件格式标识**，不是应用显示名。0.17.59 随应用更名改为 `daxiaojie`，
     * 同时用 [LEGACY_APP_NAMES] 兼容旧备份——改名之前导出的包仍然能恢复，
     * 但新导出的包写新标识。
     */
    private const val APP_NAME = "daxiaojie"

    /** 改名前的备份标识。只用于读取，新备份一律写 [APP_NAME]。 */
    private val LEGACY_APP_NAMES = setOf("SkipAd")

    /**
     * 恢复时的四道上限。
     *
     * zip 不是可信输入：用户可能从任何地方拿到一个包里带 `rules.json` 的文件。
     * `readBytes()` 没有上限，一个声明 4GB 解压体积的条目就能直接 OOM；
     * 几万个小文件也能把内部存储塞满。正常备份单条都在几十 KB 量级。
     */
    private const val MAX_ENTRY_BYTES = 8 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 64L * 1024 * 1024
    private const val MAX_ENTRIES = 5000
    private const val MAX_SNAPSHOT_DIRS = 200

    /** 导出的 zip 落在外部私有目录 backup/ 下，返回 null 表示失败 */
    fun export(context: Context): File? = try {
        val root = context.getExternalFilesDir(null) ?: context.filesDir
        val dir = File(root, "backup").apply { mkdirs() }
        val ts = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(Date())
        val out = File(dir, "大小姐-backup-$ts.zip")
        var count = 0

        ZipOutputStream(BufferedOutputStream(FileOutputStream(out))).use { zos ->
            fun put(name: String, bytes: ByteArray) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
                count++
            }

            File(context.filesDir, "rules.json").takeIf { it.exists() }?.let {
                put("rules.json", it.readBytes())
            }
            File(context.filesDir, "keywords.json").takeIf { it.exists() }?.let {
                put("keywords.json", it.readBytes())
            }
            // 引擎开关：换机恢复后行为不该惄惄变回去
            put(
                "engine.json",
                JSONObject().apply {
                    put("builtinWords", EnginePrefs.builtinWordsEnabled(context))
                    put("pageAdAutoClose", EnginePrefs.pageAdAutoClose(context))
                    put("bubble", CaptureBubble.isEnabled(context))
                }.toString().toByteArray(Charsets.UTF_8),
            )
            // 快照只带 meta + 节点树，不带截图
            File(context.filesDir, "snapshots").listFiles()
                ?.filter { it.isDirectory }
                ?.sortedBy { it.name }
                ?.forEach { d ->
                    listOf("meta.json", "tree.json").forEach { n ->
                        File(d, n).takeIf { it.exists() }?.let { put("snapshots/${d.name}/$n", it.readBytes()) }
                    }
                }

            val ver = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull() ?: ""
            val manifest = JSONObject().apply {
                put("app", APP_NAME)
                put("version", ver)
                put("createdAt", System.currentTimeMillis())
                put("fileCount", count)
                put("note", "不含 screen.png；tree.json + meta.json 足以在恢复后重建规则")
            }
            put("manifest.json", manifest.toString().toByteArray(Charsets.UTF_8))
        }
        out
    } catch (e: Exception) {
        null
    }

    /** 恢复结果：各恢复了几条 + 跳过的坏条目数 + 备份来源版本 */
    data class Restored(
        val rules: Int,
        val keywords: Int,
        val snapshots: Int,
        val rulesSkipped: Int = 0,
        val keywordsSkipped: Int = 0,
        val rulesInvalid: Boolean = false,
        val keywordsInvalid: Boolean = false,
        val fromVersion: String = "",
        /** 恢复的引擎开关项数（内置词开关 / 悬浮窗） */
        val settings: Int = 0,
    )

    /** backup 目录里最新的一份 zip（按修改时间） */
    fun latestBackup(context: Context): File? {
        val root = context.getExternalFilesDir(null) ?: context.filesDir
        return File(root, "backup").listFiles()
            ?.filter { it.isFile && it.name.endsWith(".zip", ignoreCase = true) }
            ?.maxByOrNull { it.lastModified() }
    }

    /** 恢复结果（0.18.7，P2-17）：失败要能区分「不是备份 / 超限 / 读盘 / 写盘」，不再一律说格式错 */
    sealed class RestoreResult {
        data class Ok(val restored: Restored) : RestoreResult()
        data class Failed(val reason: String) : RestoreResult()
    }

    /**
     * 从备份 zip 恢复（0.18.7，codex 审查 P2-17 / P2-18）。
     *
     * 覆盖策略不变：rules.json / keywords.json 存在才覆盖（备份里没有就不动现有数据），
     * 快照按目录名合并（不删已有），因为目录名带时间戳，重名即同一份。
     * 调用方负责先做一次自保备份。
     *
     * 两步走（P2-17，事务性）：**先整份解压 + 校验 + 解析（不写盘），全部通过才提交**；
     * 以前先 importFrom 规则、关键字，再检查快照目录数超限并抛错 → 用户看到「不是可识别
     * 的备份」，规则和关键字其实已经被覆盖。现在快照先写临时目录再换入，规则/关键字
     * 写失败会回滚旧文件。
     *
     * P2-18：manifest.json 必须存在且可解析、app 字段必须是新标识或登记过的旧标识。
     * 以前「无 manifest 但带 rules.json / keywords.json / snapshots/」的 zip 也能过。
     */
    fun restore(context: Context, input: InputStream): RestoreResult {
        // —— 第一步：整份解压到内存（带上限；不碰磁盘上的现有数据）——
        val rules = ArrayList<ByteArray>()
        val keywords = ArrayList<ByteArray>()
        var engine: ByteArray? = null
        val snaps = HashMap<String, ByteArray>() // "snapshots/<dir>/<file>" -> bytes
        var hasManifest = false
        var manifestOk = false
        var manifestApp = ""
        var manifestVersion = ""
        var entryCount = 0
        var totalBytes = 0L

        try {
            ZipInputStream(input.buffered()).use { zis ->
                var e: ZipEntry? = zis.nextEntry
                while (e != null) {
                    if (++entryCount > MAX_ENTRIES) {
                        return RestoreResult.Failed("备份条目过多（>$MAX_ENTRIES）")
                    }
                    val name = e.name
                    if (!e.isDirectory) {
                        val bytes = zis.readCapped(MAX_ENTRY_BYTES)
                        totalBytes += bytes.size
                        if (totalBytes > MAX_TOTAL_BYTES) {
                            return RestoreResult.Failed("备份解压后过大（>${MAX_TOTAL_BYTES / 1024 / 1024}MB）")
                        }
                        when {
                            name == "manifest.json" -> {
                                hasManifest = true
                                runCatching {
                                    val j = JSONObject(String(bytes, Charsets.UTF_8))
                                    manifestApp = j.optString("app")
                                    manifestVersion = j.optString("version")
                                    manifestOk = true
                                }
                            }
                            name == "rules.json" -> rules.add(bytes)
                            name == "keywords.json" -> keywords.add(bytes)
                            name == "engine.json" -> engine = bytes
                            name.startsWith("snapshots/") &&
                                (name.endsWith("/meta.json") || name.endsWith("/tree.json")) ->
                                snaps[name] = bytes
                        }
                    }
                    zis.closeEntry()
                    e = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            return RestoreResult.Failed("读取备份失败：${e.message ?: e.javaClass.simpleName}")
        }

        // —— 第二步：纯校验（任何一项不通过都不写盘）——
        if (!hasManifest || !manifestOk) {
            return RestoreResult.Failed("不是可识别的「大小姐」备份（缺 manifest.json 或无法解析）")
        }
        if (manifestApp != APP_NAME && manifestApp !in LEGACY_APP_NAMES) {
            return RestoreResult.Failed("不是可识别的「大小姐」备份（标识不符）")
        }
        val dirs = snaps.keys.map { it.substringBeforeLast('/') }.distinct()
        if (dirs.size > MAX_SNAPSHOT_DIRS) {
            return RestoreResult.Failed("备份里的快照过多（>$MAX_SNAPSHOT_DIRS）")
        }
        // 目录名只能是「时间戳_包名」：带分隔符或 .. 的一律丢弃
        val dirNames = ArrayList<String>(dirs.size)
        for (dir in dirs) {
            val name = dir.substringAfter("snapshots/")
            if (name.isEmpty() || name.contains('/') || name.contains('\\') || name.contains("..")) continue
            dirNames.add(name)
        }
        // 规则 / 关键字：只解析不落盘（JSON 非法只让那一块标 invalid，别的块不受影响）
        val rulesParse = rules.firstOrNull()?.let { runCatching { RuleStore.parseForImport(it) } }
        val kwParse = keywords.firstOrNull()?.let { runCatching { KeywordStore.parseForImport(it) } }
        val rulesInvalid = rulesParse?.isFailure == true
        val kwInvalid = kwParse?.isFailure == true

        // —— 第三步：提交 ——
        try {
            // 3a 快照：先写临时目录再换入正式目录（合并，不删旧文件）
            val snapRoot = File(context.filesDir, "snapshots").apply { mkdirs() }
            val stageRoot = File(snapRoot, ".staging-${java.util.UUID.randomUUID()}")
            var snapCount = 0
            if (dirNames.isNotEmpty()) {
                for (name in dirNames) {
                    val staged = File(stageRoot, name).apply { mkdirs() }
                    var wrote = false
                    listOf("meta.json", "tree.json").forEach { n ->
                        snaps["snapshots/$name/$n"]?.let {
                            File(staged, n).writeBytes(it)
                            wrote = true
                        }
                    }
                    if (wrote) snapCount++
                }
                for (name in dirNames) {
                    val src = File(stageRoot, name)
                    if (!src.isDirectory) continue
                    val dst = File(snapRoot, name).apply { mkdirs() }
                    src.listFiles()?.forEach { f ->
                        f.copyTo(File(dst, f.name), overwrite = true)
                    }
                }
            }
            runCatching { stageRoot.deleteRecursively() }

            // 3b 规则 / 关键字：留旧文件字节，写失败回滚
            val rulesFile = File(context.filesDir, "rules.json")
            val kwFile = File(context.filesDir, "keywords.json")
            val rulesOld = if (rulesFile.exists()) rulesFile.readBytes() else null
            val kwOld = if (kwFile.exists()) kwFile.readBytes() else null
            var rulesCount = 0
            var rulesSkipped = 0
            var kwCount = 0
            var kwSkipped = 0
            try {
                rulesParse?.getOrNull()?.let { parsed ->
                    RuleStore.applyImport(context, parsed.first)
                    rulesCount = parsed.first.size
                    rulesSkipped = parsed.second
                }
                kwParse?.getOrNull()?.let { parsed ->
                    KeywordStore.applyImport(context, parsed.first)
                    kwCount = parsed.first.size
                    kwSkipped = parsed.second
                }
            } catch (e: Exception) {
                runCatching { if (rulesOld != null) rulesFile.writeBytes(rulesOld) else rulesFile.delete() }
                runCatching { if (kwOld != null) kwFile.writeBytes(kwOld) else kwFile.delete() }
                return RestoreResult.Failed("写入失败：${e.message ?: e.javaClass.simpleName}")
            }

            // 3c 引擎开关
            var settings = 0
            engine?.let { bytes ->
                runCatching {
                    val j = JSONObject(String(bytes, Charsets.UTF_8))
                    if (j.has("builtinWords")) {
                        EnginePrefs.setBuiltinWordsEnabled(context, j.optBoolean("builtinWords", true))
                        settings++
                    }
                    if (j.has("bubble")) {
                        // 缺字段按默认开处理：抓取入口已移到悬浮球，恢复成关闭等于没有入口
                        CaptureBubble.setEnabled(context, j.optBoolean("bubble", true))
                        settings++
                    }
                    if (j.has("pageAdAutoClose")) {
                        EnginePrefs.setPageAdAutoClose(context, j.optBoolean("pageAdAutoClose", true))
                        settings++
                    }
                }
            }
            return RestoreResult.Ok(
                Restored(
                    rulesCount, kwCount, snapCount, rulesSkipped, kwSkipped,
                    rulesInvalid, kwInvalid, manifestVersion, settings,
                )
            )
        } catch (e: Exception) {
            return RestoreResult.Failed("写入失败：${e.message ?: e.javaClass.simpleName}")
        }
    }

    /**
     * 带上限读一个 zip 条目。
     *
     * `readBytes()` 没有上限，而 zip 是我们不能控制的外部输入：声明 4GB 解压体积的条目
     * （zip 炸弹）会让 OOM 直接把进程带走。这里读到超过上限就抛，由调用方的 catch 变成
     * 「恢复失败」，代价是拒掉一个异常备份，而不是让应用崩掉。
     */
    private fun ZipInputStream.readCapped(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        while (true) {
            val n = read(buf)
            if (n < 0) break
            if (out.size() + n > limit) throw IllegalStateException("zip 条目过大（>$limit B）")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
