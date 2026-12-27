package com.noteatoranges.skipad.ui

import android.content.Intent
import androidx.core.content.edit
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.noteatoranges.skipad.R
import com.noteatoranges.skipad.core.EngineTrace
import com.noteatoranges.skipad.core.PixelMatcher
import com.noteatoranges.skipad.core.RulePreview
import com.noteatoranges.skipad.core.SnapshotViewport
import com.noteatoranges.skipad.db.PixelTemplate
import com.noteatoranges.skipad.db.RuleStore
import com.noteatoranges.skipad.db.SkipAppRule
import com.noteatoranges.skipad.db.SnapshotStore
import com.noteatoranges.skipad.util.AppLabels
import com.noteatoranges.skipad.util.Io
import com.noteatoranges.skipad.util.Ui
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

/**
 * 快照详情（GKD 式可视化点选）：广告截图上叠加控件框，
 * 点图上任意元素（或下方列表行）选中 → 底部信息条确认 → 生成跳过规则。
 */
class SnapshotDetailActivity : AppCompatActivity() {

    private lateinit var dir: File
    private lateinit var meta: SnapshotStore.Meta
    private lateinit var overlay: ScreenshotOverlayView
    private lateinit var infoText: TextView
    private lateinit var genButton: Button
    private lateinit var nodeContainer: LinearLayout
    private lateinit var scroll: android.widget.ScrollView
    private lateinit var infoCard: View
    private var nodes: List<SnapshotStore.Node> = emptyList()
    private var selected: SnapshotStore.Node? = null
    private var selectedRow: View? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_snapshot_detail)
        Ui.edgeToEdge(this, findViewById(R.id.inset_top), findViewById(R.id.inset_bottom))

        // 路径必须落在自己的 snapshots 目录内：这个 Activity 现在是 exported=false，
        // 但这里直接接受绝对路径且原样使用，一旦将来加 deep link / 改导出就是任意文件读。
        val snapRoot = runCatching { File(filesDir, "snapshots").canonicalFile }.getOrNull()
        val incoming = runCatching {
            File(intent.getStringExtra("dir") ?: "").canonicalFile
        }.getOrNull()
        if (snapRoot == null || incoming == null || !incoming.exists() ||
            !incoming.path.startsWith(snapRoot.path + File.separator)
        ) {
            finish()
            return
        }
        dir = incoming
        meta = SnapshotStore.loadMeta(dir) ?: run { finish(); return }
        overlay = findViewById(R.id.overlay)
        infoText = findViewById(R.id.node_info_text)
        genButton = findViewById(R.id.gen_button)
        nodeContainer = findViewById(R.id.node_container)
        scroll = findViewById(R.id.scroll)
        infoCard = findViewById(R.id.node_info_card)

        findViewById<TextView>(R.id.back_button).setOnClickListener { finish() }
        findViewById<TextView>(R.id.detail_title).text = AppLabels.get(this, meta.pkg).label

        // 0.18.21（审查 P2-2）：底图解码（inSampleSize=2，全屏图仍 MB 级堆分配）
        // 与 tree.json 全量解析（大快照上千节点）下沉后台，回主线程填充。
        // 以前都在 onCreate 里同步做，低端机打开详情页可感知卡顿。
        Io.run("snapshot-load") {
            val screen = SnapshotStore.loadScreen(dir)
            // 0.18.12：画布尺寸以截图的真实像素为准（inJustDecodeBounds 读全尺寸）。
            // 不能拿节点最大边界去撑：淘宝首页 ViewPager 把相邻页放进无障碍树，
            // 离屏节点 r 能到 21664 → 预览图被压成一条细线（真机实测）
            var fullW = meta.screenW
            var fullH = meta.screenH
            val bmp = screen?.let { f ->
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.absolutePath, bounds)
                if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                    fullW = bounds.outWidth
                    fullH = bounds.outHeight
                }
                BitmapFactory.decodeFile(
                    f.absolutePath,
                    BitmapFactory.Options().apply { inSampleSize = 2 },
                )
            }
            val nodesLoaded = SnapshotStore.loadNodes(dir)
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    // 没交出去的位图自己收，免得白压 native 堆
                    bmp?.recycle()
                    return@runOnUiThread
                }
                nodes = nodesLoaded
                overlay.setContent(bmp, nodes, fullW, fullH)
                overlay.onNodeTapped = { node -> selectNode(node) }
                // 0.18.12：长按截图任意位置建像素规则（自绘弹窗的 X 不在节点树里，只能按像素找）
                overlay.onLongTapped = { x, y -> onLongPressPixel(x, y) }
                genButton.setOnClickListener {
                    selected?.let { showGenerateDialog(it) }
                }

                renderNodes()

                // 降级快照（读不到控件树，节点为空）抓取时认不出包名，让用户手动指定，
                // 否则生成的坐标规则 app 字段是错的，永远不会生效
                val appRow = findViewById<TextView>(R.id.app_row)
                if (nodes.isEmpty()) {
                    appRow.visibility = View.VISIBLE
                    refreshAppRow(appRow)
                    appRow.setOnClickListener { pickTargetApp(appRow) }
                } else {
                    appRow.visibility = View.GONE
                }
            }
        }
    }

    private fun refreshAppRow(row: TextView) {
        row.text = getString(R.string.snapshot_target_app, AppLabels.get(this, meta.pkg).label)
    }

    /** 从有桌面图标的已安装应用里选一个当目标 */
    private fun pickTargetApp(row: TextView) {
        val seen = LinkedHashSet<String>()
        val apps = packageManager
            .queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0,
            )
            .map { it.activityInfo.packageName }
            .filter { seen.add(it) }
            .map { AppLabels.get(this, it).label to it }
            .sortedBy { it.first.lowercase() }
        if (apps.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(R.string.snapshot_pick_app_title)
            .setItems(apps.map { it.first }.toTypedArray()) { _, which ->
                val pkg = apps[which].second
                meta = meta.copy(pkg = pkg)
                SnapshotStore.setPkg(dir, pkg)
                refreshAppRow(row)
                findViewById<TextView>(R.id.detail_title).text = AppLabels.get(this, pkg).label
                Toast.makeText(
                    this,
                    getString(R.string.snapshot_pick_app_done, apps[which].first),
                    Toast.LENGTH_SHORT,
                ).show()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun selectNode(node: SnapshotStore.Node?) {
        selected = node
        overlay.select(node)
        if (node == null) {
            infoText.text = getString(R.string.snapshot_pick_hint)
            genButton.isEnabled = false
            return
        }
        infoText.text = buildString {
            append("#${node.idx} ${node.cls.substringAfterLast('.')}")
            if (node.clickable) append(" · 能点")
            append("\n")
            if (node.text.isNotEmpty()) append("文字「${node.text.take(30)}」 ")
            if (node.desc.isNotEmpty()) append("说明「${node.desc.take(30)}」")
            if (node.vid.isNotEmpty()) append("\n编号 ${node.vid.substringAfterLast('/')}")
            append("\n位置 (${node.l},${node.t}) ${node.w}×${node.h}")
        }
        genButton.isEnabled = true
        // 列表行高亮同步
        for (i in 0 until nodeContainer.childCount) {
            val row = nodeContainer.getChildAt(i)
            row.setBackgroundColor(
                if (row.tag == node) getColor(R.color.status_on) else Color.TRANSPARENT
            )
        }
        // 滚到信息卡片：选完节点就要能直接看到「生成跳过规则」按钮。
        // 之前是滚回顶部，截图占满屏时按钮又被推到视野外，等于白选
        scroll.post { scroll.smoothScrollTo(0, (infoCard.top - dp(80)).coerceAtLeast(0)) }
    }

    private fun renderNodes() {
        nodeContainer.removeAllViews()
        if (nodes.isEmpty()) {
            findViewById<TextView>(R.id.empty_text).visibility = View.VISIBLE
            return
        }
        findViewById<TextView>(R.id.empty_text).visibility = View.GONE
        // 排序：文案像「跳过/关闭」的排最前，其次可点击，最后按面积从小到大。
        // 以前只按「可点击 + 面积」，整页容器和关闭钮会挤在一起，用户还得自己找
        fun looksLikeSkip(n: SnapshotStore.Node): Boolean {
            val t = (n.text + " " + n.desc).lowercase()
            return listOf("跳过", "跳過", "skip", "关闭", "關閉", "close", "×", "✕")
                .any { t.contains(it) }
        }
        // 离屏节点（ViewPager 相邻页）不进列表：淘宝首页 310 个节点里大半在屏幕外，
        // 列表被「幽灵节点」占满，真正能点的反而被埋到下面
        val visible = nodes.filter {
            SnapshotViewport.onScreen(it.l, it.t, it.r, it.b, overlay.contentW, overlay.contentH)
        }
        val sorted = visible.sortedWith(
            compareByDescending<SnapshotStore.Node> { looksLikeSkip(it) }
                .thenByDescending { it.clickable }
                .thenBy { it.w * it.h }
        )
        sorted.forEach { n ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(6), dp(8), dp(6), dp(8))
                setBackgroundResource(R.drawable.bg_card)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
                tag = n
                setOnClickListener { selectNode(n) }
            }
            row.addView(TextView(this).apply {
                text = buildString {
                    append("#${n.idx} ${n.cls.substringAfterLast('.')}")
                    if (n.clickable) append(" ⬅能点")
                }
                textSize = 13f
                setTextColor(getColor(R.color.text_primary))
                paint.isFakeBoldText = n.clickable
            })
            row.addView(TextView(this).apply {
                text = buildString {
                    if (n.text.isNotEmpty()) append("文字「${n.text.take(24)}」 ")
                    if (n.desc.isNotEmpty()) append("说明「${n.desc.take(24)}」")
                    if (n.vid.isNotEmpty()) append("编号 ${n.vid.substringAfterLast('/')}")
                    if (isEmpty()) append("(没有文字)")
                }
                textSize = 12f
                setTextColor(getColor(R.color.text_secondary))
            })
            row.addView(TextView(this).apply {
                text = getString(R.string.snapshot_node_pos, n.l, n.t, n.w, n.h)
                textSize = 11f
                setTextColor(getColor(R.color.text_secondary))
            })
            nodeContainer.addView(row)
        }
    }

    /**
     * 点完一个节点之后怎么记它。
     *
     * 只保留「按文字」「按控件编号」「按结构路径」三种——都是看得见、可复核的特征。
     * 按屏幕坐标的记法（自由取点、节点中心位置、锚点相对偏移）已经移除：
     * 广告位置一变就点到别处，识别不到的时候用户自己点一下更快。
     */
    private fun showGenerateDialog(n: SnapshotStore.Node) {
        // 分支按“识别特征的稳定度”排：
        // 1) 真有文字的按钮，问一句匹配词（倒计时文案会变，问他最准）；
        // 2) 没有文字但有编号（viewId）——包括关闭广告的那个 X，直接按编号，
        //    不再让他“给无字控件起个名字”，那一步既没用又容易起出泛词；
        // 3) 没有编号但有说明（contentDescription）——用整句，不缩短：
        //    “关闭按钮”缩成“关闭”会把同页所有带“关闭”的控件全收进来；
        // 4) 只剩层级路径，按结构路径记。
        when {
            n.text.isNotEmpty() -> askText(n)
            n.vid.isNotEmpty() -> confirm(
                "node",
                viewId = n.vid,
                zone = zoneOf(n),
                parentCls = parentClsOf(n),
            )
            n.desc.isNotEmpty() -> confirm(
                "node",
                textContains = n.desc,
                zone = zoneOf(n),
                parentCls = parentClsOf(n),
            )
            n.path.isNotEmpty() -> confirm(
                "node",
                nodePath = n.path,
                nodeWinId = n.winId,
                nodeCls = n.cls,
                nodeWDp = (n.w / resources.displayMetrics.density).toInt(),
                nodeHDp = (n.h / resources.displayMetrics.density).toInt(),
            )
            else -> Toast.makeText(
                this,
                "这个元素没有文字、编号和层级信息，点它的外框试试",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    /**
     * 文字规则先让用户确认匹配词：开屏按钮常写成"3 秒后跳过"，
     * 原样保存明天变"5 秒后跳过"就失效，所以默认抽出核心词再让用户改。
     */
    private fun askText(n: SnapshotStore.Node) {
        // 只有真有文字的节点才会走到这里；说明（desc）走“按说明”分支，不缩短
        val raw = n.text
        val input = EditText(this).apply {
            setText(shortenText(raw))
            setSelection(text.length)
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        AlertDialog.Builder(this)
            .setTitle("它上面写的哪几个字")
            .setMessage("只要按钮文字里包含这几个字就算命中。倒计时数字已经帮你去掉，也可以自己改短。")
            .setView(input)
            .setPositiveButton("下一步") { _, _ ->
                val t = input.text.toString().trim()
                if (t.isEmpty()) {
                    Toast.makeText(this, "文字不能为空", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                // 同时带编号：文字和编号在引擎里是「或」的关系（NodeScanner.firstMatch），
                // 广告改版换了文案但编号没变时，这一条还能命中；编号变了文字也还在兜着
                confirm(
                    "node",
                    viewId = n.vid.takeIf { it.isNotEmpty() },
                    textContains = t,
                    zone = zoneOf(n),
                    parentCls = parentClsOf(n),
                )
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /**
     * 0.18.15 分层方案（用户：有节点用节点规则、自绘无节点才用像素规则、都没有就漏掉）：
     * 长按点先看控件树里有没有「可用节点」落在这——有就优先引导用节点规则。
     *
     * 可用节点 = 包含该点、有文字/说明/编号之一或是可点击控件，且不是整屏大容器
     * （面积 < 88% 屏；整屏根布局谁点都命中它，没有区分度）。取面积最小的那个。
     * 没有可用节点（淘宝那种自绘 X，点里完全没有节点）才走像素规则。
     */
    private fun nodeAtPointForRule(x: Int, y: Int): SnapshotStore.Node? {
        val sw = if (meta.screenW > 0) meta.screenW else overlay.contentW
        val sh = if (meta.screenH > 0) meta.screenH else overlay.contentH
        val screenArea = sw.toLong() * sh.toLong()
        return nodes.asSequence()
            .filter { it.w > 0 && it.h > 0 && x >= it.l && x <= it.r && y >= it.t && y <= it.b }
            .filter { screenArea <= 0L || it.w.toLong() * it.h * 100L < screenArea * 88L }
            .filter { it.text.isNotBlank() || it.desc.isNotBlank() || it.vid.isNotBlank() || it.clickable }
            .minByOrNull { it.w.toLong() * it.h }
    }

    /**
     * 长按截图建像素规则（0.18.12）。
     *
     * 淘宝「超级吃货卡」这类弹窗画在 Surface / WebView 里，无障碍节点树一个节点都没有，
     * 点选节点选不到那个 X；长按直接取屏幕像素，用图案本身当识别特征。
     * 作用域：app 固定为快照抓取的那个 App（只对它生效，不限页面），阶段沿用快照的\n     * meta.splash（开屏抓的只在开屏窗口比对，页内抓的只在页内比对）。
     *
     * 0.18.15：长按点落在可用节点里时先提示「这里有节点，节点规则更准」，
     * 用户可改用节点规则，也可坚持建像素规则。
     */
    private fun onLongPressPixel(x: Int, y: Int) {
        val hit = nodeAtPointForRule(x, y)
        if (hit != null) {
            AlertDialog.Builder(this)
                .setTitle("这里读得到控件节点，优先用节点规则")
                .setMessage(
                    "长按位置落在 #${hit.idx} ${hit.cls.substringAfterLast('.')}" +
                        (if (hit.text.isNotBlank()) "「${hit.text.take(16)}」" else "") +
                        " 上。\n\n节点规则按文字 / 编号 / 层级路径匹配，比像素图案更准，" +
                        "App 改版也不容易失效。\n只有控件树里没有节点的 X（自绘弹窗）才建议用像素规则。"
                )
                .setPositiveButton("改用节点规则") { _, _ ->
                    selectNode(hit)
                    showGenerateDialog(hit)
                }
                .setNeutralButton("仍然建像素规则") { _, _ -> confirmPixelAt(x, y) }
                .setNegativeButton("取消", null)
                .show()
            return
        }
        confirmPixelAt(x, y)
    }

    private fun confirmPixelAt(x: Int, y: Int) {
        val (rw, rh) = realScreenPx()
        val sw = if (meta.screenW > 0) meta.screenW else rw
        val sh = if (meta.screenH > 0) meta.screenH else rh
        val half = (PixelMatcher.PATCH_HALF_RATIO * sw).roundToInt().coerceAtLeast(8)
        val cx = x.coerceIn(half, (sw - half).coerceAtLeast(half))
        val cy = y.coerceIn(half, (sh - half).coerceAtLeast(half))
        val appLabel = AppLabels.get(this, meta.pkg).label
        AlertDialog.Builder(this)
            .setTitle("在这里建像素规则？")
            .setMessage(
                "位置：($cx, $cy) · 屏幕的 ${(cx * 100f / sw).toInt()}%、${(cy * 100f / sh).toInt()}%\n" +
                    "只在「$appLabel」里生效（这个 App 的任意页面），换到别的 App 不会动。\n" +
                    phaseNote() +
                    "运行时对这块截图比对图案，图案还在才点。"
            )
            .setPositiveButton("保存") { _, _ -> savePixelRule(cx, cy, half, sw, sh) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun savePixelRule(cx: Int, cy: Int, half: Int, sw: Int, sh: Int) {
        val screen = SnapshotStore.loadScreen(dir)
        if (screen == null) {
            Toast.makeText(this, "这份快照没有截图，建不了像素规则", Toast.LENGTH_SHORT).show()
            return
        }
        val path = screen.absolutePath
        // 0.18.21（审查 P2-2）：全尺寸解码（页面展示用的是 inSampleSize=2，取模板
        // 必须解原图，否则签名对不上）是 1220×2712 量级的十几 MB 堆分配，低端机
        // 主线程几百 ms——原来在对话框按钮回调里同步做。下沉后台，解完回来
        // 再走追加/另建的确认流程。
        Io.run("pixel-rule-decode") {
            // 返回 (模板, 错误文案)：错误为 null 表示成功
            var err: String? = null
            var alt: PixelTemplate? = null
            val bmp = BitmapFactory.decodeFile(path)
            if (bmp == null) {
                err = "截图读不出来"
            } else {
                try {
                    val bw = bmp.width
                    val bh = bmp.height
                    // 坐标统一到实际截图的像素空间（meta 与截图尺寸不一致时按比例缩放）
                    val bx = (cx.toFloat() * bw / sw).roundToInt()
                    val by = (cy.toFloat() * bh / sh).roundToInt()
                    val bhalf = (half.toFloat() * bw / sw).roundToInt().coerceAtLeast(8)
                    val side = bhalf * 2
                    if (bw < side || bh < side) {
                        err = "截图太小，建不了像素规则"
                    } else {
                        val x0 = (bx - bhalf).coerceIn(0, bw - side)
                        val y0 = (by - bhalf).coerceIn(0, bh - side)
                        val pixels = IntArray(side * side)
                        bmp.getPixels(pixels, 0, side, x0, y0, side, side)
                        val lum = PixelMatcher.luminanceOf(pixels)
                        val sig = PixelMatcher.signature(lum, side, side, bhalf, bhalf, bhalf)
                        alt = PixelTemplate(
                            cx.toFloat() / sw, cy.toFloat() / sh, PixelMatcher.encode(sig),
                            half.toFloat() / sw,
                        )
                    }
                } finally {
                    bmp.recycle()
                }
            }
            val tpl = alt
            val errText = err
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (tpl == null) {
                    Toast.makeText(this, errText ?: "建不了像素规则", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                withPixelTemplateDecoded(tpl, cx, cy, half)
            }
        }
    }

    /** 模板签名到手后的追加/另建流程（[savePixelRule] 的后半段，回到主线程跑） */
    private fun withPixelTemplateDecoded(alt: PixelTemplate, cx: Int, cy: Int, half: Int) {
        // 0.18.18 多模板：同 App 同阶段已有一条未满 3 个模板的像素规则 → 问一句「追加还是另建」
        val cand = findAppendCandidate(alt)
        if (cand == null) {
            createPixelRule(cx, cy, half, alt)
            return
        }
        val label = AppLabels.get(this, meta.pkg).label
        val n = RuleStore.pixelSlots(cand).size + 1
        AlertDialog.Builder(this)
            .setTitle("追加到已有的像素规则？")
            .setMessage(
                "「$label」已经有一条像素规则（${RuleStore.pixelSlots(cand).size} 个模板）。\n\n" +
                    "把这次的图案加为它的第 $n 个模板：同一弹窗的另一种样子也能认，" +
                    "共用这条规则的冷却与次数上限，匹配阈值不变。\n" +
                    "如果这是另一个弹窗的关闭钮，选「另建一条」。"
            )
            .setPositiveButton("追加为模板") { _, _ ->
                val ok = RuleStore.appendPixelTemplate(this, cand.id, alt)
                Toast.makeText(
                    this,
                    if (ok) "已追加为第 $n 个模板" else "追加失败：规则已满或刚被删除",
                    Toast.LENGTH_SHORT,
                ).show()
                if (ok) {
                    traceRule(
                        "pixel-tpl-add app=${cand.app} id=${cand.id} n=$n at=($cx,$cy) ratio=${alt.xRatio},${alt.yRatio}",
                    )
                    getSharedPreferences("rules_ui", MODE_PRIVATE)
                        .edit { putString(RulesActivity.PREF_EXPAND_PKG, meta.pkg) }
                }
            }
            .setNeutralButton("另建一条") { _, _ -> createPixelRule(cx, cy, half, alt) }
            .setNegativeButton("取消", null)
            .show()
    }

    /**
     * 能追加模板的已有规则（0.18.18）：同 App、同阶段、启用中、不限页面、还没满 3 个模板，
     * 且不是同一个图案（同一图案重复追加没意义）。
     */
    private fun findAppendCandidate(alt: PixelTemplate): SkipAppRule? =
        RuleStore.all(this).firstOrNull { r ->
            r.kind == RuleStore.KIND_PIXEL && r.enabled && r.app == meta.pkg &&
                r.splashOnly == true && r.activity == null &&
                RuleStore.pixelSlots(r).size < RuleStore.MAX_PIXEL_TEMPLATES &&
                RuleStore.pixelSlots(r).none { it.patch == alt.patch }
        }

    /** 用算好的模板建一条新的像素规则（原 0.18.12 逻辑） */
    private fun createPixelRule(cx: Int, cy: Int, half: Int, alt: PixelTemplate) {
        if (meta.splash != true) {
            Toast.makeText(this, "这份快照不是开屏时抓的（页内已下线），不能建规则", Toast.LENGTH_LONG).show()
            return
        }
        val built = SkipAppRule(
            id = UUID.randomUUID().toString(),
            app = meta.pkg,
            appLabel = AppLabels.get(this, meta.pkg).label,
            kind = RuleStore.KIND_PIXEL,
            xRatio = alt.xRatio,
            yRatio = alt.yRatio,
            patch = alt.patch,
            patchRatio = alt.patchRatio,
            delayMs = 900L,
            createdAt = System.currentTimeMillis(),
            // 像素规则按 App 生效（用户 2026-12-16 明确要求）：不限页面，
            // 靠「只记记录点附近搜索 + 图案阈值 0.90」把误点面控住；阶段仍沿用快照的 splash
            activity = null,
            splashOnly = true,
            cooldownMs = 2500L,
            maxCount = 2,
        )
        RuleStore.add(this, built)
        traceRule(
            "pixel-rule-gen app=${built.app} id=${built.id} at=($cx,$cy) " +
                "ratio=${built.xRatio},${built.yRatio} half=$half activity=${built.activity ?: "-"}",
        )
        Toast.makeText(this, R.string.rule_saved, Toast.LENGTH_SHORT).show()
        getSharedPreferences("rules_ui", MODE_PRIVATE)
            .edit { putString(RulesActivity.PREF_EXPAND_PKG, meta.pkg) }
    }

    /** '3 秒后跳过' → '跳过'；'跳过广告 5' → '跳过广告'；不含核心词才退化成去数字 */
    private fun shortenText(raw: String): String {
        val t = raw.trim()
        CORE_WORDS.firstOrNull { t.contains(it, ignoreCase = true) }?.let { return it }
        val s = t.replace(Regex("[\\d\\s]+"), "").trim()
        return s.ifEmpty { t }
    }

    /** 保存前先拿快照的节点树跑一遍，告诉用户这条规则在本帧会点到什么 */
    private fun confirm(
        kind: String,
        viewId: String? = null,
        textContains: String? = null,
        xRatio: Float? = null,
        yRatio: Float? = null,
        anchorVid: String? = null,
        anchorText: String? = null,
        dxDp: Int? = null,
        dyDp: Int? = null,
        nodePath: String? = null,
        nodeWinId: Int = 0,
        nodeCls: String? = null,
        nodeWDp: Int? = null,
        nodeHDp: Int? = null,
        dpX: Float? = null,
        dpY: Float? = null,
        zone: android.graphics.RectF? = null,
        parentCls: String? = null,
    ) {
        // 0.18.75：页内已下线——不是开屏时抓的快照不能建规则（否则会落成一条开屏规则、下轮开屏可能误点）
        if (meta.splash != true) {
            Toast.makeText(this, "这份快照不是开屏时抓的（页内已下线），不能建规则", Toast.LENGTH_LONG).show()
            return
        }
        val save: (String?) -> Unit = { lockedParent ->
            val built = rule(
                kind,
                viewId = viewId,
                textContains = textContains,
                xRatio = xRatio,
                yRatio = yRatio,
                anchorVid = anchorVid,
                anchorText = anchorText,
                dxDp = dxDp,
                dyDp = dyDp,
                nodePath = nodePath,
                nodeWinId = nodeWinId,
                nodeCls = nodeCls,
                nodeWDp = nodeWDp,
                nodeHDp = nodeHDp,
                dpX = dpX,
                dpY = dpY,
                zone = zone,
                parentCls = lockedParent,
            )
            RuleStore.add(this, built)
            // 一行 D 级日志：正式包也能从 logcat 看到「到底建成了什么规则」。
            // 排查「规则保存了却不生效」时先看这一行：字段是空的还是写错了，一眼能分。
            // 0.18.20：同时写进 EngineTrace（落盘），没电脑时也能在 App 诊断/导出里看到。
            traceRule(
                "rule-gen app=${built.app} id=${built.id} vid=${built.viewId ?: "-"} " +
                    "text=${built.textContains ?: "-"} path=${built.nodePath ?: "-"} " +
                    "zone=${built.zoneL ?: "-"},${built.zoneT ?: "-"}," +
                    "${built.zoneR ?: "-"},${built.zoneB ?: "-"} " +
                    "parent=${built.parentCls ?: "-"} action=${built.action}",
            )
            Toast.makeText(this, R.string.rule_saved, Toast.LENGTH_SHORT).show()
            // 规则列表是按 App 分组的、默认收起。不告诉它该展开哪个组，
            // 用户回列表只能看到一行「某App · N 条」，找不到自己刚加的东西
            getSharedPreferences("rules_ui", MODE_PRIVATE)
                .edit { putString(RulesActivity.PREF_EXPAND_PKG, meta.pkg) }
        }
        val builder = AlertDialog.Builder(this)
            .setTitle("确认生成")
            .setMessage(
                preview(
                    viewId, textContains, xRatio, yRatio, anchorVid, anchorText, dxDp, dyDp,
                    nodePath, dpX, dpY, zone,
                ) +
                    "\n\n" + scopeNote() +
                    "动作默认点击，可在规则页改成返回键。" +
                    (if (parentCls == null) "" else
                        "\n\n如果同一个词在别的页面也出现过、经常被误点，" +
                            "可以选「锁父容器」：要求按钮的上一层是 " +
                            parentCls.substringAfterLast('.') +
                            "。App 改版换了布局，这条会失配（漏跳，不会乱点）。")
            )
            .setPositiveButton("保存") { _, _ -> save(null) }
            .setNegativeButton("取消", null)
        if (parentCls != null) {
            builder.setNeutralButton("锁父容器") { _, _ -> save(parentCls) }
        }
        builder.show()
    }

    private fun preview(
        viewId: String?,
        textContains: String?,
        xRatio: Float?,
        yRatio: Float?,
        anchorVid: String? = null,
        anchorText: String? = null,
        dxDp: Int? = null,
        dyDp: Int? = null,
        nodePath: String? = null,
        dpX: Float? = null,
        dpY: Float? = null,
        zone: android.graphics.RectF? = null,
    ): String {
        val sb = StringBuilder()
        when {
            nodePath != null -> {
                sb.append("方式：按层级找（App 改版会失效）\n$nodePath\n\n")
                val hit = nodes.firstOrNull { it.path == nodePath }
                if (hit == null) {
                    sb.append("⚠ 这一帧里没找到这个层级，规则可能不生效")
                } else {
                    sb.append("这一帧命中：#${hit.idx} ${hit.cls.substringAfterLast('.')}")
                    if (hit.text.isNotEmpty() || hit.desc.isNotEmpty()) {
                        sb.append("「${hit.text.ifEmpty { hit.desc }.take(16)}」")
                    }
                    sb.append("\n位置 (${hit.l},${hit.t}) ${hit.w}×${hit.h}")
                    if (hit.vid.isEmpty() && hit.text.isEmpty() && hit.desc.isEmpty()) {
                        sb.append("\n这个按钮没字也没 id，只能按层级找")
                    }
                    sb.append("\n按页面结构记的，App 改版就会失效；失效了就重新抓一张快照")
                }
            }
            dpX != null && dpY != null -> {
                sb.append("方式：按屏幕位置，从中心往右 ${dpX.toInt()}、往下 ${dpY.toInt()}\n\n")
                val (rw, rh) = realScreenPx()
                val d = resources.displayMetrics.density
                val ax = rw / 2f + dpX * d
                val ay = rh / 2f + dpY * d
                sb.append("换算到当前屏幕：(${ax.toInt()}, ${ay.toInt()})\n")
                val under = nodes.filter {
                    it.w > 0 && it.h > 0 && ax >= it.l && ax <= it.r && ay >= it.t && ay <= it.b
                }.minByOrNull { it.w.toLong() * it.h }
                sb.append("落点：")
                if (under != null) {
                    sb.append("#${under.idx} ${under.cls.substringAfterLast('.')}")
                    if (under.text.isNotEmpty()) sb.append("「${under.text.take(16)}」")
                } else {
                    sb.append("没有落在任何节点上（可能落在图片内部，仍可点）")
                }
            }
            anchorVid != null || anchorText != null -> {
                // 偏移是 dp，节点矩形是像素：不换算会把「往右 130」显示成 130px
                val d = resources.displayMetrics.density
                sb.append("方式：挨着一个参照物点，往右/往下偏移\n")
                sb.append(if (anchorVid != null) "参照物编号 $anchorVid" else "参照物文字「${anchorText?.take(16)}」")
                sb.append("，偏移 ${dxDp ?: 0}, ${dyDp ?: 0}\n\n")
                val hits = nodes.filter {
                    if (anchorVid != null) it.vid.contains(anchorVid, ignoreCase = true)
                    else it.text.contains(anchorText ?: "", ignoreCase = true) ||
                        it.desc.contains(anchorText ?: "", ignoreCase = true)
                }.sortedBy { it.w.toLong() * it.h }
                if (hits.isEmpty()) {
                    sb.append("⚠ 这一帧里没找到这个参照物，规则可能不生效")
                } else {
                    val a = hits.first()
                    sb.append("这一帧找到 ${hits.size} 个，取面积最小：#${a.idx} ${a.cls.substringAfterLast('.')}")
                    sb.append("\n落点约 (${(a.l + a.w / 2 + (dxDp ?: 0) * d).toInt()}, ${(a.b + (dyDp ?: 0) * d).toInt()})")
                }
            }
            viewId != null -> {
                val hits = nodes.filter { it.vid.contains(viewId, ignoreCase = true) }
                sb.append("方式：认这个编号\n$viewId\n\n")
                if (hits.isEmpty()) {
                    sb.append("⚠ 这一帧里没有节点用这个编号，规则可能不生效")
                } else {
                    sb.append("这一帧命中 ${hits.size} 个节点")
                    hits.take(3).forEach {
                        sb.append("\n#${it.idx} ${it.cls.substringAfterLast('.')} ${it.w}×${it.h}")
                    }
                    if (hits.size > 1) {
                        sb.append("\n\n⚠ 多个节点共用这个 ID，在别的页面可能点到别的东西")
                    }
                }
                sb.append(previewVerdicts(viewId, textContains, zone))
            }
            textContains != null -> {
                val hits = nodes.filter {
                    it.text.contains(textContains, ignoreCase = true) ||
                        it.desc.contains(textContains, ignoreCase = true)
                }
                sb.append("方式：文字或说明里包含「$textContains」\n\n")
                if (hits.isEmpty()) {
                    sb.append("⚠ 这一帧里没有匹配的文字，规则可能不生效")
                } else {
                    sb.append("这一帧命中 ${hits.size} 个节点")
                    hits.take(3).forEach {
                        sb.append("\n#${it.idx} ${it.cls.substringAfterLast('.')} ")
                        sb.append("「${it.text.ifEmpty { it.desc }.take(16)}」")
                    }
                    // 位置约束：文字匹配是宽泛匹配，所以只认用户点选时那块地方。
                    // 不再用「屏幕正中算正文」的粗闸——那个会让中央的真按钮永远点不到
                    if (zone != null) {
                        sb.append("\n\n只在原位置附近才点：宽 ")
                        sb.append("${(zone.left * 100).toInt()}%–${(zone.right * 100).toInt()}%")
                        sb.append("、高 ${(zone.top * 100).toInt()}%–${(zone.bottom * 100).toInt()}%")
                        sb.append(" 那一块（含一点容差）")
                    }
                }
                sb.append(previewVerdicts(null, textContains, zone))
            }
            else -> {
                val (rw, rh) = realScreenPx()
                val xr = xRatio ?: 0f
                val yr = yRatio ?: 0f
                val x = rw * xr
                val y = rh * yr
                sb.append("方式：屏幕的 ${(100 * xr).toInt()}%，${(100 * yr).toInt()}%\n\n")
                // 取面积最小的包含节点：根节点覆盖全屏，取第一个永远命中根节点
                val under = nodes.filter {
                    it.w > 0 && it.h > 0 && x >= it.l && x <= it.r && y >= it.t && y <= it.b
                }.minByOrNull { it.w.toLong() * it.h }
                if (under != null) {
                    sb.append("落点：#${under.idx} ${under.cls.substringAfterLast('.')}")
                    if (under.text.isNotEmpty()) sb.append("「${under.text.take(16)}」")
                } else {
                    sb.append("落点：没有落在任何节点上")
                }
                sb.append("\n\n屏幕位置规则只在打开 App 时自动点一次。")
                sb.append("应用内的广告，请长按悬浮钮手动执行。")
            }
        }
        return sb.toString()
    }

    /**
     * 0.18.28：快照审查预演——用线上同一套闸门（textLenLimit / NodeGates.areaAllowed /
     * inCenterRegion / zone 容差 / 负向词）算「这条规则在这一帧会点谁、谁会被拒、为什么」。
     * 只是提示：不拦保存。
     */
    private fun previewVerdicts(
        viewId: String?,
        textContains: String?,
        zone: android.graphics.RectF?,
    ): String {
        val snaps = nodes.map {
            RulePreview.Snap(it.idx, it.cls, it.text, it.desc, it.vid, it.clickable, it.l, it.t, it.r, it.b)
        }
        val (rw0, rh0) = realScreenPx()
        val sw = if (meta.screenW > 0) meta.screenW else rw0
        val sh = if (meta.screenH > 0) meta.screenH else rh0
        val z = zone?.let { RulePreview.Zone(it.left, it.top, it.right, it.bottom) }
        val res = RulePreview.evaluate(snaps, sw, sh, viewId = viewId, textContains = textContains, zone = z)
        if (res.verdicts.isEmpty()) return ""
        val sb = StringBuilder()
        val rejected = res.verdicts.count { !it.ok }
        sb.append("\n\n预演：能过闸 ${res.hitCount} 个")
        if (rejected > 0) sb.append("，会被拒 $rejected 个")
        res.verdicts.take(5).forEach { v ->
            sb.append("\n").append(RulePreview.describe(v.node, v.ok, v.reason))
        }
        if (res.verdicts.size > 5) sb.append("\n……共 ${res.verdicts.size} 个匹配")
        res.targetCenter?.let { (x, y) -> sb.append("\n预计点击点：($x, $y)") }
        return sb.toString()
    }

    private fun rule(
        kind: String,
        viewId: String? = null,
        textContains: String? = null,
        xRatio: Float? = null,
        yRatio: Float? = null,
        anchorVid: String? = null,
        anchorText: String? = null,
        dxDp: Int? = null,
        dyDp: Int? = null,
        nodePath: String? = null,
        nodeWinId: Int = 0,
        nodeCls: String? = null,
        nodeWDp: Int? = null,
        nodeHDp: Int? = null,
        dpX: Float? = null,
        dpY: Float? = null,
        zone: android.graphics.RectF? = null,
        parentCls: String? = null,
    ) = SkipAppRule(
        id = UUID.randomUUID().toString(),
        app = meta.pkg,
        appLabel = AppLabels.get(this, meta.pkg).label,
        kind = kind,
        viewId = viewId,
        textContains = textContains,
        xRatio = xRatio,
        yRatio = yRatio,
        delayMs = 900L,
        createdAt = System.currentTimeMillis(),
        // 快照是在哪个页面抓的，规则就先只在那个页面生效；换页不生效，误触面最小
        activity = meta.activity.takeIf { it.isNotBlank() },
        // 0.18.26：同时写成「前缀」作用域（快照 activity 全名作唯一前缀），与 activity 同值；
        // 以后要扩到同前缀的多个开屏页（WelcomeActivity/WelcomeV2Activity）只需在 JSON 里加前缀
        activityPrefixes = listOfNotNull(meta.activity.trim().takeIf { it.isNotBlank() }),
        // 0.18.74：页内已删，规则统一只在开屏窗口生效
        splashOnly = true,
        anchorVid = anchorVid,
        anchorText = anchorText,
        dxDp = dxDp,
        dyDp = dyDp,
        nodePath = nodePath,
        nodeWinId = nodeWinId,
        nodeCls = nodeCls,
        parentCls = parentCls,
        nodeWDp = nodeWDp,
        nodeHDp = nodeHDp,
        dpX = dpX,
        dpY = dpY,
        zoneL = zone?.left,
        zoneT = zone?.top,
        zoneR = zone?.right,
        zoneB = zone?.bottom,
        // 记下这颗按钮是在什么方向下量的：比例只在同一方向下可比，
        // 横竖屏互转会整条失配（见 RuleStore.zoneFor）
        zoneLand = zone?.let {
            val (rw, rh) = realScreenPx()
            val w = if (meta.screenW > 0) meta.screenW else rw
            val h = if (meta.screenH > 0) meta.screenH else rh
            w > h
        },
    )

    /**
     * 规则的生效范围说明。
     *
     * 快照没记到 Activity 类名时（服务在该 App 上还没收到带真实类名的窗口事件），
     * activity 存空 → 规则变成「全 App 生效」。这对用户是风险扩大，必须当面说清，
     * 不能像以前那样写一句「只在「本页面」生效」却实际放开到整个应用。
     */
    /** 0.18.74：页内已删，像素规则统一只在开屏窗口比对 */
    private fun phaseNote(): String = "只在开屏窗口内比对。\n"

    private fun scopeNote(): String {
        // 0.18.75：页内已下线——非开屏快照不能建规则
        if (meta.splash != true) {
            return "⚠ 这份快照不是在开屏时抓的（页内已下线），不能建规则。请重新在开屏时抓一张快照。\n\n"
        }
        val act = meta.activity.trim()
        val phase = "只在「开屏」生效。\n"
        return phase + if (act.isEmpty()) {
            "⚠ 这份快照没记到页面名：规则会对整个 App 生效，误点风险比只限一页大。\n建议重抓一次快照再生成。\n\n"
        } else {
            "只在这一页生效（${act.substringAfterLast('.')}），换到别的页面就不动手。\n\n"
        }
    }

    /**
     * 节点矩形 → 屏幕比例。
     *
     * 用抓取时的屏幕尺寸做分母（meta 记了就用 meta），回放时再按当前屏幕还原，
     * 这样跨分辨率也不会偏；meta 缺失才退回当前屏幕尺寸。
     */
    private fun zoneOf(n: SnapshotStore.Node): android.graphics.RectF {
        val (rw, rh) = realScreenPx()
        val w = if (meta.screenW > 0) meta.screenW.toFloat() else rw.toFloat()
        val h = if (meta.screenH > 0) meta.screenH.toFloat() else rh.toFloat()
        return android.graphics.RectF(n.l / w, n.t / h, n.r / w, n.b / h)
    }

    /**
     * 父容器类名（短名），用于「锁父容器」选项。
     *
     * 快照用 [SnapshotStore.Node.path] 表示层级（`0/3/1`），父节点就是去掉最后一段。
     * 取不到（根节点、路径为空）返回 null —— 这种情况下不提供这个选项，
     * 而不是拿一个猜出来的类名把规则写死。
     */
    private fun parentClsOf(n: SnapshotStore.Node): String? {
        if (n.path.isEmpty()) return null
        val parentPath = n.path.substringBeforeLast('/', "")
        if (parentPath.isEmpty()) return null
        val cls = nodes.firstOrNull { it.path == parentPath }?.cls ?: return null
        return cls.substringAfterLast('.').takeIf { it.isNotBlank() }
    }

    /**
     * 真实屏幕像素（含状态栏 / 导航栏）。
     *
     * 规则里的坐标（屏幕比例 / 相对中心 dp）都在这一套空间里生成与回放；
     * displayMetrics 给的是不含导航栏的应用可用高度，两边混用会把落点整体抬高。
     */
    private fun realScreenPx(): Pair<Int, Int> = try {
        val wm = getSystemService(android.content.Context.WINDOW_SERVICE) as android.view.WindowManager
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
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

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    /**
     * 节点列表是动态生成的（一个大快照能到 1600 个 View），
     * 页面退掉后主动断开引用，别等 GC 慢慢收
     */
    override fun onDestroy() {
        super.onDestroy()
        if (::nodeContainer.isInitialized) nodeContainer.removeAllViews()
    }

    /**
     * 规则生成痕迹（0.18.20）：既打 logcat，也写进 EngineTrace 落盘。
     * 没连电脑时用户只在 App 里，落盘了才能在诊断页 / 导出日志里看到「什么时候存了什么规则」。
     */
    private fun traceRule(msg: String) {
        Log.i("DaxiaojieEngine", msg)
        EngineTrace.add(msg)
    }

    private companion object {
        /** 抽核心词用的词表，长词在前（firstOrNull 取第一个命中） */
        val CORE_WORDS = listOf("跳过广告", "关闭", "跳过", "close", "skip", "×", "✕")
    }
}
