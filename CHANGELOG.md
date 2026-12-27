# CHANGELOG

> 规矩：每轮修改必须记录（改了什么/为什么/影响面/踩坑），换电脑先读本文件再动手。

## 0.18.77 - 2026-12-27 · 删除「自动采集」（auto-rule）整条代码

- 依据：0.18.50 起 `AUTO_RULE_ENABLED=false` 只停用没删；0.18.75 专项测试（离线回放 15 sweep 6975 对帧 + 93 轮真机探针）证实现行门控下 0 触发 0 误采；且 `maybeBareEvidenceByShot` 不调 `maybeArmAutoRule`，UC 类无文字开屏永远走不到；留着只剩死代码，外加 `maybeAutoRuleClick` 不判开关（prefs 残留 auto 点仍会点）的隐患。晨哥决定删除。
- 删除：
  - `core/AutoRuleCapture.kt`、`core/AutoRuleCaptureTest.kt`（3 条单测）。
  - 服务：`maybeArmAutoRule` / `autoRuleShot` / `autoRuleDims` / `autoRuleLum` / `maybeAutoRuleClick` / `verifyAutoRule`；字段 `autoRuleTryAt` / `autoRuleClickAt` / `autoRuleUntil`；常量 `AUTO_RULE_*`（9 个）；`scanAndAct` 里 arm / click 两个调用点；相关注释。
  - `EnginePrefs`：`autoClickPoint` / `setAutoClickPoint` / `clearAutoClickPoint`。
- 保留：`EnginePrefs.clearLegacyAutoPointsOnce`（一次性清旧 `auto_pt_*` 键，阈值 3→4，任何升级过的设备都会清一次）；`maybeBareEvidenceByShot` 的白屏均值判据改用新 `meanLumOf(bitmap)`（同口径：4px 步长抽样 + `PixelMatcher.luminanceOf`）。
- 单测 334→331（删 AutoRuleCaptureTest 3 条）；lint 无 issue；真机 360清理 冷启 HIT「跳过」→ verified（attempts=0）。
- **0.18.77 全量回归 31 App × 3 轮**（20:52–21:16，`sweep77`）：verified 19 轮 / 7 App（墨迹3 360清理3 爱奇艺2 头条极速3 腾讯新闻3 迅雷3 知乎2），hit 24；`splash-miss` 0、`miss-auto-capture` 0、`page-*` 0、`overlay-*` 0、`auto-rule-*` 0；无新误点。CI run 314 success（tag v0.18.77），`dist/daxiaojie-0.18.77-release.apk` 3,236,944 B。
- versionCode 249。

## 0.18.76 - 2026-12-27 · 页内残留清理（注释 / 日志名 / 编译告警）+ design.md 版式修复

- 清理（纯清理，无行为变化）：
  - 代码与单测里「页内」字样 55 处 → 0（SkipAccessibilityService 14 / RuleStore 12 / SnapshotDetailActivity 8 / NodeGates 3 / NodeScanner / PixelMatcher / RuleGate / SkipRule / KeywordStore / SnapshotStore / RulesActivity / 两个单测）。
  - UI Toast / scopeNote 去掉「（页内已下线）」，改说「这份快照不是在开屏时抓的，不能建规则」。
  - 删 0.18.51/52/54/64 留下的孤立空注释（页内常量早已删除）。
  - 日志 `demote-page-skip` → `demote-skip`（`EngineTrace.DECISION_PREFIXES`、`Diagnosis.DEMOTE` 同步）。
  - 编译告警：`gate()` 重复的 `GateVerdict.COOLDOWN` 分支、WSC 分支重复的 `else if (prevShown != ep)` 死块、恒真条件（`kwHit != null` / `h2 != null`）、多余 `?.`（userSc / kwSc / cur）。
  - 单测名/注释去掉页内措辞（非开屏阶段规则已下线 / 非开屏像素规则已下线 …）。
- 文档：design.md 被早前脚本写坏的 18 处字面 `\n` 还原为换行，0.18.49 / 0.18.50 两行从页首挪回版本表；补 0.18.76 行。
- 验证：单测 334 0 失败；lint 无 issue；模拟器开屏 18 场景复测 18/18 与预期一致（16 正例 hit+verified，download/plain 两负例无命中）；真机 360清理 冷启 HIT「跳过」→ verified（attempts=0）。
- **0.18.76 全量回归 31 App × 3 轮**（20:16–20:41，`sweep76`）：verified 19 轮 / 8 App（墨迹3 360清理3 爱奇艺2 去哪儿1 头条极速3 腾讯新闻3 迅雷3 知乎1），hit 24；`splash-miss` 0、`miss-auto-capture` 0、`page-*` 0、`overlay-*` 0、`auto-rule-*` 0；无新误点。CI run 313 success（tag v0.18.76），`dist/daxiaojie-0.18.76-release.apk` 3,243,672 B。
- versionCode 248。

## 0.18.75 - 2026-12-27 · 检查完善：快照规则只认开屏快照（页内快照不能再建规则）

- 检查发现（页内下线后的边界）：`SnapshotDetailActivity` 仍允许从「页内抓的快照」（meta.splash=false/null）生成规则；而 0.18.74 起新建规则一律 `splashOnly=true` → 页内快照建的规则会变成「开屏规则」，下轮开屏可能误点。
- 修：`confirm()`（节点/路径规则）与 `createPixelRule()`（像素规则）在 `meta.splash != true` 时拒绝并 Toast「这份快照不是开屏时抓的（页内已下线），不能建规则」；`scopeNote()` 同提示。
- 验证：单测 334 0 失败；lint 无 issue；0.18.74 真机冷启墨迹 `HIT ad-skip-viewid → verified（attempts=0）`，开屏通道正常。
- versionCode 247。

## 0.18.74 - 2026-12-27 · 页内清理彻底（UI 文案 / 阶段字段 / 旧规则 / README）

- UI：规则页去掉「旧规则阶段迁移提示」弹窗（`legacyPhaseRules` + 相关文案）、规则摘要不再显示「开屏时生效 / 页内生效」（只留作用范围）；删 strings `legacy_phase_*` / `rule_phase_*`，`rules_keywords_desc` 去掉「页内规则才按 App 区分」。
- 规则模型：`RuleStore.read` 只保留 `splashOnly == true`（旧页内规则、`splashOnly=null` 旧规则直接丢弃，不再显示也不再生效）；删 `RuleStore.legacyPhaseRules`；快照生成的节点/像素规则一律 `splashOnly = true`；像素规则追加候选只看开屏规则；快照页「只在页内生效」等说明改成「只在开屏生效」。
- README 重写：只描述开屏；「已停用」补 0.18.73–0.18.74 页内全删；已知边界改为「只看开屏窗口」。
- 单测 334（删 legacyPhaseRules 测试）；versionCode 246；lint 无 issue。

## 0.18.73 - 2026-12-27 · 页内相关全部删除，只保留开屏跳过

- 决定（晨哥）：页内（遮罩弹窗图像治理 + 页内自动通道）维护量大，放弃；只保留开屏跳过。
- 删除：
  - `core/OverlayGate.kt`、`core/ShapeFinder.kt` 及单测 `OverlayGateTest` / `ShapeFinderTest` + 测试截图资源 `taobao_overlay_300x652.png` / `overlay_nox_305x678.png`；服务里 overlay 监控全家（`maybeOverlayWatch` / `overlayShot` / `handleOverlayShot` / `saveOverlayDiag` / `overlayLum` / `scheduleOverlayTick` / `overlayGapFor` / `isImeVisible` 等 + 全部 overlay 字段/常量/日志）；`EnginePrefs.overlayWatchEnabled`；规则页「页内遮罩弹窗治理（图像）」开关（RulesActivity + activity_rules.xml + strings）。
  - 页内自动通道：`pageInAutoScan` / `findPageInAutoTarget` / `collectClosesIn`（page-banner-close）/ `collectAdIds`、`page-hit`/`page-miss`/`page-miss-capture` 分支、切 App 后的页内定时补扫（`PAGE_*` 常量与对应字段）。
  - 页内阶段规则：`RuleStore.phaseMatches` 改为只认开屏（`splash && splashOnly == true`）——`splashOnly=false` 的页内规则与 `splashOnly=null` 的旧规则一律不再生效；`scanAndAct` 开头 `if (!splash) return false`（开屏窗口之外不做任何扫描/动作）。
- 保留：开屏内置词表、手输关键字、开屏快照/节点/像素规则（splashOnly=true）、开屏漏跳回执与自动采集、续窗、开屏闸/证据门槛。
- 单测 335（删 overlay/shape 25 条；phase 相关 6 条改为「页内规则一律不生效」口径）；versionCode 245；lint 无 issue。
- **0.18.73 全量回归 31 App × 3 轮**（16:57–17:22，`sweep73`）：verified 23 轮 / 9 App（头条极速3 360清理3 墨迹3 爱奇艺3 腾讯新闻3 迅雷3 百度2 知乎2 微博1），hit 27 轮；`splash-miss` 0、`miss-auto-capture` 0、`page-*` 0、`overlay-*` 0（已删）；无新误点。（注：首次 sweep 时无障碍服务被系统关掉 + 屏幕熄灭 → 全 0，重新启用无障碍+亮屏后重跑得上述数据。）CI run 310 success（tag v0.18.73），`dist/daxiaojie-0.18.73-release.apk` 3,246,456 B。
- 遗留：部分 UI 文案/选项还留着「页内」字样（规则阶段选择、遗留规则提示等）与快照阶段标识，README 仍写页内功能，下轮清理。

## 0.18.72 - 2026-12-27 · 彩色卡片遮罩（中心均匀亮块）+ 弹窗区相对亮度 + 纯 ✕ 圆心亮点闸

- 起因：淘宝「红包签到」弹窗（绿卡亮度 ~120、屏均 76）过不了绝对亮格 ≥200：`looksOverlay` centerBright 0.07 <0.18 → 只记 `overlay-dim`；`popupZone` p90≥230 也认不出彩色卡片。
- `OverlayGate`：`profile` 新增 `centerPlateau`（中心区 16 级亮度箱的最大占比，箱起点 ≥90）；`looksOverlay` 中心有亮卡 = `centerBright ≥0.18 || centerPlateau ≥0.35`（真机绿卡 0.42；sweep69 噪声最高 0.26）。
- `ShapeFinder.popupZone`：行 p90 / 列亮格阈值改 `min(绝对, max(115, 屏均+40))`（真机均值 76 → 116；绿卡 120 进区）。离线 sweep69 465 对相邻帧回放：旧闸过 11 对；加「朴素相对亮格」会多 7 对（都能凑出 plain 命中 → 不可接受），改「中心均匀亮块」只多 1 对（58同城 mean 88，find 无命中 → 仅 nox）。
- 真机首次实测暴露并同版修掉的新误点：红包签到「你的购物红包 ¥3.05」白卡（mean 103 cb 0.30）→ `overlay-trigger kind=plain score=132.6 at=(714,814)` 点在「¥3.05」数字上（overlay-fail 103→103）。修：`findPlainXIn` 加圆心亮点闸 `CENTER_MIN_DIFF=25`（该候选圆心 83 / 轴 146 → 拒；mock 纯 ✕ 圆心 255 → 仍过）。
- 真机复测（红包签到绿/蓝「送你XX元提现机会」弹窗，mean 72~76）：`overlay-shot 197→76` → `overlay-trigger kind=round score=188.9 at=(1126,202)` → `overlay-ok before=72 after=188`（2/3 轮；点的是页面右上角小程序胶囊「◎」关闭 → 回到淘宝首页，弹窗随页面关闭）。popup 自带灰 ✕ 仍 86.7 分 <100 未命中。
- 单测 360（+3：彩色卡片 plateau、彩卡 zone、纯 ✕ 圆心暗）；versionCode 244；lint 无 issue。
- **0.18.72 全量回归 31 App × 3 轮**（15:02–15:27，`sweep72`）：verified 25 轮 / 9 App（头条极速3 360清理3 百度3 墨迹3 微博3 腾讯新闻3 迅雷3 爱奇艺2 知乎2），hit 29 轮；`splash-miss` 0、`miss-auto-capture` 0、`page-miss-capture` 2、`page-hit` 0；`overlay-shot` 331、`overlay-trigger` 0、`overlay-ok/fail` 0、`overlay-dim` 6、`overlay-nox` 0、`overlay-ime` 0；无新误点。CI run 309 success（tag v0.18.72），`dist/daxiaojie-0.18.72-release.apk` 3,262,972 B。

## 0.18.71 - 2026-12-27 · 遮罩判定留帧改存 app 外部目录（adb pull 可取）+ 验证

- `saveOverlayDiag` 目录 `filesDir/diag` → `getExternalFilesDir(null)/diag`（`/sdcard/Android/data/com.noteatoranges.skipad/files/diag`）：设备无 root、release 包非 debuggable（`run-as` 不可用），内部目录取不出；外部目录 `adb shell ls` / `adb pull` 可读。
- 验证（0.18.71 装机）：mock `overlay_plainx_corner` → `overlay-trigger kind=plain 256.5 at=(1086,354)` → `overlay-diag-saved tag=trigger bytes=74596` → 外部目录出现 `overlay_trigger_1798346842218_com.mock.adsdk.png`，`adb pull` 成功（1220×2712 RGBA PNG 可解码）；mock `overlay_nox` → `overlay-diag-saved tag=nox bytes=119080` → 外部目录 `overlay_nox_1798346899080_com.mock.adsdk.png` ✓，`overlay-nox` 不动手正常。
- 观察到一次 `overlay-act-skip`（prevAct="" curAct=AdActivity）：mock 重跑时 WSC 晚到，把遮罩帧当新基线 → 该次没出 `overlay-nox`（重跑正常）。act-skip 对「弹窗恰好同帧换 Activity」会漏一次；真机常态（页面稳定后弹窗）不受影响，留观察。
- versionCode 243；单测 357；lint 无 issue；只改 diag 目录，未复跑 sweep。
- 真机继续采样（12:52，淘宝首页「红包签到」→「红包签到·领现金」页）：弹出「送你30元提现机会」绿色卡片（白圆「開」），**卡片下方有灰色圆形 ✕ 关闭钮**（全屏约 (612,1930) → 归一 (0.503, 0.712)）。但被两重闸拒、未处理：① `looksOverlay` 中心亮格 0.07 <0.18（绿色卡亮度 ~136 < `BRIGHT` 200）→ 只记 `overlay-dim`；② 离线按 plain 判据在该 ✕ 上最高 86.7 分（r=8：diag−out 79.9 <80、diag−axis 70.2、frac 0.19）< `PLAIN_MIN_SCORE=100`。阈值未改（宁可不点）——记作「彩色卡片 + 低对比灰 ✕」真机样本，留作后续是否放宽亮度的依据。

## 0.18.70 - 2026-12-27 · saveOverlayDiag 落盘日志 + 真机补验（输入法跳过、右上角小区模拟器场景）

- `saveOverlayDiag` 写盘后补一行 `overlay-diag-saved <pkg> tag=… bytes=…`（0.18.69 留帧无可见性；release 包 run-as 不可用）。mock `overlay_nox` 实测：`overlay-nox` → `overlay-diag-saved com.mock.adsdk tag=nox bytes=120769` ✓。
- 真机补验输入法跳过（0.18.68 加、本轮首次真机）：高德首页搜索框 → 键盘弹出 → `overlay-ime com.autonavi.minimap 输入法已弹出，跳过` ✓（截图确认键盘在屏）。
- 右上角小区（0.18.68 加、本轮模拟器场景）：模拟器新增 `overlay_plainx_corner`（卡片在、无卡片内/下方 ✕，右上角纯 ✕ 36dp、top 60dp / right 30dp）→ `overlay-trigger action=shape kind=plain score=256.5 at=(1086,354)` → `overlay-ok before=124 after=242` ✓；`overlay-diag-saved tag=trigger bytes=75091` ✓。
- 继续真机找纯 ✕（未命中）：抖音极速版「点击领54」→「登录领取宝箱奖励」登录底部卡（mean 243→211 >190 未过 `looksOverlay`，无 trigger）；快手极速版红包 → 登录秒提现页；拼多多「跳过」登录页 → 首页（新人红包卡，无遮罩）；淘宝 (101,563) 落「百亿补贴」页。均无纯 ✕ 正例，阈值未动。
- 模拟器新增 `overlay_plainx_corner` 场景（`app-debug.apk` 重装、dist 同步）；`测试报告.md` 场景 25→26。
- 只加一行 traceV，行为与 0.18.69 相同；未复跑全量 sweep。versionCode 242；单测 357；lint 无 issue。

## 0.18.69 - 2026-12-27 · 修真机新发现误点：淘宝直播首页过渡帧被当遮罩 + 圆环 ✕ 误配（空心环也认）——圆心亮点闸 + 换 Activity 帧差不判遮罩 + 留判定帧（diag）

- 真机发现（0.18.68，ac250e7d）：淘宝首页点图标（596,570）实际进「淘宝直播」`TaoLiveHomepageActivity` → 过渡帧亮度 204→176（掉 28）撞上 `looksOverlay`，`findRoundX` 误配 `score=79.9 at=(306,1046)` → 点击 → 打开直播间（`overlay-fail before=176 after=140`）；复现一次 `score=168.0 at=(754,1206)` → 同样进直播间。真机 2/2 复现。
- 排查：离线扫直播首页帧（`repro_tlive_02.png`，mean 173）round 候选 ≥35 共 370 个；(754,1206)→网格 (188,301) 172.4 分，圆心亮度 33 / 轴心 68（圆心暗 = 空心环 / 数字 0 类）→ `findRoundXIn` 加 `CENTER_MIN_DIFF=25`（圆心 − 轴心 ≥25）；但同帧仍有 (230,484) 174.8 分（center−axis 78）等候选，单靠圆心闸不够。
- 再加闸：`overlayPrevAct` + `overlay-act-skip`——上一张遮罩截图和这张不在同一个 Activity（换页 / 转场）时，两帧亮度差不判遮罩（转场本身会整体压暗），且该帧记为下一拍基线。
- 验证（0.18.69 装机）：同路径复测 `overlay-shot 214→180` → `overlay-act-skip prevAct=Welcome curAct=TaoLiveHomepageActivity` → 之后 180 稳定 → **无 overlay-trigger**（不再进直播间）。mock 复测：`overlay_nox` → `overlay-nox` 不动手；`overlay_plainx` → `kind=plain score=209.0 at=(610,2062)` → `overlay-ok before=124 after=242`。单测 357（+1 空心圆环：旧判据 648 分、加圆心闸后 null）。
- 校准采集（未命中纯 ✕ 正例）：11 App 冷启 21s 无弹窗；交互触发得到 2 个真实遮罩弹窗——美团「登录体验完整功能」底部登录卡（无亮 ✕ → `overlay-nox` ✓）、番茄「新人7天见面礼」（无 ✕ → `overlay-nox` ✓）。
- 新增 `saveOverlayDiag`：`overlay-trigger` / `overlay-nox` 那一帧存 `filesDir/diag/overlay_<tag>_<ts>_<pkg>.png`（`overlay_*` 留最近 12 张）。
- versionCode 241；lint 无 issue。
- **0.18.69 全量回归 31 App × 3 轮**（10:19–10:44，`sweep69`）：verified 22 轮 / 8 App（墨迹3 360清理3 爱奇艺2 微博3 头条极速3 腾讯新闻3 迅雷3 知乎2），hit 27 轮；`splash-miss` 1（去哪儿，同轮 `miss-auto-capture` 1）、`page-miss` 13、`page-miss-capture` 1（爱奇艺）、`page-hit` 0；`overlay-shot` 302、`overlay-trigger` 0、`overlay-ok/fail` 0、`overlay-dim` 10（cb<0.18 被拦）、`overlay-nox` 0、`overlay-ime` 0；无新误点。CI run 306 success（tag v0.18.69），`dist/daxiaojie-0.18.69-release.apk` 3,262,644 B。

## 0.18.68 - 2026-12-27 · 形状匹配只认「弹窗区」（亮卡片外扩 + 下方 22%H）+ 右上角小区 + 输入法弹出不处理；不接 GKD，继续自研选择器

- 问题（0.18.67 遗留）：`findPlainX` 全屏扫（y 20%~95%），被压暗页面正文/标题里的「✕」字形、深色页面上的白色 ✕ 图标都能凑出高分（sweep64/66/67 共 1700 张真机截图离线回放：抖音 4876 分、墨迹 3657 分等极高分的候选都是普通页面图标，不是关闭钮）；且 y 起 20% 会漏掉靠上卡片（✕ 在 y<20% 时扫不到）。
- 改（`core/ShapeFinder.kt`）：
  - 新增 `popupZone`：在 y 10%~92%、x 6%~94% 行带逐行取 p90 亮度，`p90 ≥ 230` 算亮行，连续亮行（断档 ≤3 行合并）里挑高 ≥6%H、列跨度 ≥25%W 的亮块，取离屏幕中心最近的那块 = 弹窗卡片；搜索矩形 = 卡片左右外扩 4%W+2 格、上扩同量、向下延伸 22%H（弹窗 ✕ 常在卡片正下方；淘宝飞猪样本 zone y 0.304~0.877 覆盖 ✕ 0.762）。
  - `findRoundX` / `findPlainX` 只在 `popupZone` 里找：卡片外的正文 / 图片 ✕ 不再认；扫描 y 不再写死 20%（靠上卡片 y 10% 起）。
  - `find()` = 弹窗区（圆环 → 纯 ✕）→ 右上角小区 `cornerZone`（x ≥70%W，y 4.5%~20%H；避开状态栏：overlay_nox 实测状态栏图标 y≈2.3% 曾凑出 1100 分圆环 ✕）→ 圆环 → 纯 ✕。
  - 服务：`maybeOverlayWatch` 加 `isImeVisible()`（`windows.any { it.type == TYPE_INPUT_METHOD }`）→ 输入法弹出时不处理、1.5s 后续看（日志 `overlay-ime` 一次）。
- 单测 356（+3：卡片外正文 ✕ 不认、右上角小区纯 ✕、靠上卡片 y 20% 以下的 ✕；原有 8 条补卡片后全过）；versionCode 240；lint 无 issue。
- GKD 结论（晨哥定）：**不接 GKD，继续自研选择器**。
- 真机复测（ac250e7d，0.18.68）：mock `overlay_nox` → `overlay-nox … 无 ✕ 形状，不动手`（不误点标题/状态栏）✓；mock `overlay_plainx` → `overlay-trigger action=shape kind=plain score=209.0 at=(610,2062)` → `overlay-ok before=124 after=242` ✓。
- 真机找纯 ✕ 正例（淘宝/京东/拼多多/美团/快手/抖音极速版 + 抖音/快手极速版/小红书/番茄畅听/得物 冷启各 21s、14 张截图）：**未遇到纯 ✕ 弹窗**（overlay-trigger 0；快手/快手极速版共 8 次 overlay-dim 但中心亮格 <0.18 被拦）。纯 ✕ 阈值仍只有模拟器 + 合成样本校准，真机正例待采。
- 离线回放 sweep67 的 558 张真机截图：旧全屏 plain 候选（≥100）288 张 → 新弹窗区 + 右上角小区 193 张（再加 out≤70 为 161 张；抖音 4876 / 墨迹 3657 这两个最高误配已被弹窗区挡掉）。新规则下普通页面亮卡片区仍有候选，真正触发闸仍是 `looksOverlay`（遮罩变暗）。
- **0.18.68 全量回归 31 App × 3 轮**（07:48–08:13，`sweep68`，读日志前多等 9s 以覆盖页内遮罩轮询）：verified 20 轮 / 8 App（墨迹3 360清理3 爱奇艺2 微博3 头条极速3 腾讯新闻1 迅雷3 知乎2），hit 24 轮；`splash-miss` 0、`miss-auto-capture` 0、`page-miss-capture` 0、`page-hit` 0、`page-miss` 15、`overlay-shot` 297、`overlay-trigger` 0、`overlay-ok` 0、`overlay-fail` 0、`overlay-dim` 8（cb<0.18 被拦）、`overlay-nox` 0、`overlay-ime` 0（输入法弹出跳过未在真机复现，仅代码级防护）、无新误点。与 sweep67（verified 25 轮 / 9 App）差异来自广告填充随机（去哪儿 3/3→0/3 等），无回归迹象。CI run 305 success（tag v0.18.68），`dist/daxiaojie-0.18.68-release.apk` 3,261,380 B。

## 0.18.67 - 2026-12-26 · 收窄遮罩治理副作用（登录/账号页跳过、找不到 ✕ 不再按返回）+ 形状泛化（纯 ✕）

- 问题（sweep66 实测）：大众点评 r3 进 `LoginLiteActivity`（「登录领最高108元券包」登录弹窗）→ 遮罩判定 → 按返回键把它关了。登录弹窗不是广告，属于遮罩治理的副作用。
- 改：
  - `OverlayGate.isLoginLikeActivity(cls)`：Activity 类名含 login/signin/signup/passport/oauth/account/register（大小写不敏感）→ `maybeOverlayWatch` 直接不处理（不截图、不动作）。
  - `handleOverlayShot`：形状匹配改用 `ShapeFinder.find`（先圆环 ✕ 后纯 ✕）；找不到 ✕ → 只记 `overlay-nox … 不动手`，**不再按返回键**（返回键兜底删掉）。
  - `ShapeFinder` 泛化：新增 `findPlainX`（无圆环的纯 ✕）——对角笔画亮、轴向暗；判据：对角比周围亮 ≥80、对角比轴向 ≥40、分数 ≥100（`PLAIN_MIN_SCORE`）、周围亮格占比 ≤55%（滤掉白卡片/文字行）；`Hit` 加 `kind`（round/plain）；`find()` 先 round 后 plain。
  - 设置页副标题更新：「只找 ✕（圆环或纯 ✕）点它，找不到不动手；登录/账号页不处理」。
- 真机（ac250e7d，0.18.67）：
  - 模拟器 `overlay_nox`：`overlay-shot mean=124 cb=0.26 prev=240` → `overlay-nox com.mock.adsdk 无 ✕ 形状，不动手`（无 trigger）✓
  - 模拟器 `overlay_plainx`（新场景：遮罩+白卡+卡片下方纯 ✕ 无圆环）：`overlay-trigger action=shape kind=plain score=209.0 at=(610,2062)` → `overlay-ok before=124 after=242` ✓
- **0.18.67 全量回归 31 App × 3 轮**（12-27 06:51–07:07，`sweep67`）：verified 25 轮 / 9 App（墨迹3 360清理3 爱奇艺2 去哪儿3 微博2 头条极速3 腾讯新闻3 迅雷3 知乎3），hit 30；`splash-miss` 1（爱奇艺 r3「跳过 5」被倒计时数字闸 `reject=「5」` 拦下）、`miss-auto-capture` 2（腾讯新闻 r3 / 迅雷 r1：证据先成立先抓快照，随后 HIT verified）、`page-miss-capture` 2（豆包 r1 / 360清理 r1）、`overlay-trigger` 0、`overlay-dim` 1（快手极速版 r2 cb 0.06）；无新误点、登录弹窗被关 0 例。
- 单测 353（+3：isLoginLikeActivity、合成纯叉、全黑全白）；versionCode 239；lint 无 issue；assembleRelease。

## 0.18.66 - 2026-12-26 · 遮罩监控自驱动循环（静态页也看）+ 前 30 秒快 / 之后 6 秒慢（省电）

- 问题：0.18.64/65 的页内遮罩监控只挂在 `scanAndAct` 的无障碍事件上——页面完全静止就没有事件，截图再也不会排，自绘弹窗不发事件时永远看不到；30s 预算用尽后若没有新事件也不会恢复。
- 改（`SkipAccessibilityService`）：
  - 新增 `scheduleOverlayTick`（同 App 只排一个定时器，到点复核前台仍是它才继续；`overlayTickScheduled` 去重）+ `overlayGapFor`：切进 App 的前 30 秒（`OVERLAY_FAST_WINDOW_MS`）仍 2.2s 快节拍，之后放慢到 6s（`OVERLAY_SLOW_GAP_MS`）。
  - 各「暂时看不了」的岔路都改成续拍，循环不断：热窗/开屏→1.5s；pending/核验→1.2s；截图在飞→0.9s；冷却→1.2s；预算用尽→排到窗口重置；每次截图后自身排下一拍。`exitHotWindow` 结束时起循环（热窗一关就进页内监控）。
  - 熄屏（`PowerManager.isInteractive=false`）不拍，10 秒后再看。新增 `overlay-budget` / `overlay-budget-reset` 日志。
- 真机（ac250e7d，mock 静态页 MainActivity，无事件）：hot-close 后自动开拍（21:08:41 首张）→ 2.2s 一拍到 30 秒快窗（21:09:05）→ 之后 6s 一拍（21:09:11 起间隔 6.06s）；预算 `overlay-budget count=10 wsAge=27481` 拦下 → `overlay-budget-reset` 后继续；`overlay_nox` 复测 `overlay-trigger action=back` → `overlay-ok before=124 after=240` 不变。
- **0.18.66 全量回归 31 App × 3 轮**（21:25–21:42，`sweep66`）：verified 20 轮 / 8 App（墨迹3 360清理3 爱奇艺3 腾讯新闻3 迅雷3 头条极速2 知乎2 去哪儿1），hit 21 轮；`splash-miss` 0、`weak-main` 6、`bare-blank-skip` 10、`miss-auto-capture` 0、`page-miss-capture` 0；`overlay-shot` 136 次（0.18.64 的 60 次↑，自驱动循环生效）；`overlay-trigger` 1 次：大众点评 r3 进 LoginLiteActivity 登录弹窗 → 遮罩判定 → `action=back` → `overlay-ok before=175 after=203`（回 NovaMainActivity）——不是广告误点，是「遮罩弹窗治理」对登录弹窗同样生效的已知副作用（下一步收窄）；`overlay-fail` 0、`overlay-dim` 3（快手极速版2、西瓜1，cb≤0.15 被拦）、`overlay-budget`/`reset` 各 1；无新误点。
- versionCode 238；单测 350；lint 无 issue；assembleRelease。

## 0.18.65 - 2026-12-26 · 返回键兜底实测 + 形状匹配 MIN_SCORE 阈值 + 规则页「页内遮罩弹窗治理」开关

- 0.18.64 返回键兜底实测（广告SDK模拟器新场景 `overlay_nox`：亮内容页 3.5s 后弹「遮罩 + 白卡片、无圆形 ✕」，按返回键遮罩收起）：
  - 首测：`ShapeFinder` 把页面标题里的「✕」字形误配成圆 ✕（score=21.7 @ (426,550)）→ 点了没反应 → `overlay-fail action=shape before=124 after=124` → 60s 冷却。暴露低分误配。
  - 改：`ShapeFinder.MIN_SCORE = 35f`（淘宝真 ✕ 实测 68；误配 21.7）——低于下限不算命中 → 走返回键兜底。
  - 复测（0.18.65，ac250e7d）：`overlay-shot mean=124 cb=0.26 prev=240` → `overlay-trigger com.mock.adsdk action=back prev=240 cur=124 cb=0.26` → `overlay-ok action=back before=124 after=240`。
- 设置页：规则页（`activity_rules.xml`）新增「页内遮罩弹窗治理（图像）」卡片 + `overlay_watch_switch`（`RulesActivity` 读写 `EnginePrefs.overlayWatchEnabled`），默认开、可手动关。实测：开关关掉后重进页面仍为关（持久化）→ 跑 overlay_nox 场景 0 条 overlay 日志、不触发；再打开恢复 true。
- 单测 350（+1：`overlay_nox_305x678.png` 真实截图样本断言 `findRoundX` 返回 null；淘宝样本断言 score ≥ MIN_SCORE）；versionCode 237；lint 无 issue。

## 0.18.64 - 2026-12-26 · 页内「遮罩弹窗」图像治理：遮罩检测 → 形状匹配点 ✕ / 返回键 → 截图核验

- 问题（晨哥实拍：淘宝飞猪礼包弹窗）：这类弹窗无障碍树没节点（0.18.12 已记录），用户快照建的像素规则也对不上（模板 72×72 里大半是会变的页面背景 + 弹窗位置/大小/背景每次都变）。换一条只看画面的路。
- 改：
  - `core/OverlayGate.kt`（新，纯 JVM）：亮度画像 `profile`（整屏平均亮度 / 中心亮格占比 / 中心均值）+ `looksOverlay(prev, cur)`（上一张还亮 → 这张整体明显变暗 ≥20、整屏 ≤190、中心亮格 ≥0.18）+ `cleared(before, after)`（动作后平均亮度回升 ≥15）。
  - `core/ShapeFinder.kt`（新，纯 JVM）：整屏搜「圆形 ✕」——半径 2%~6% 屏宽的圆环（圈外亮度 ≤70、圆环比圈外亮 ≥50）+ 圈内对角亮/轴心暗（差 ≥25），返回归一化圆心 + 分数。
  - `SkipAccessibilityService`：页内（非开屏）阶段每 2.2s（预算 10 张/30s）截屏算画像 → 命中遮罩 → 先 `ShapeFinder` 找圆形 ✕ 点击，找不到 → 返回键（`GLOBAL_ACTION_BACK`）→ 1s 后截屏核验（亮度回升 → `overlay-ok`，没回升 → `overlay-fail` + 60s 冷却，不反复按）。换 App 清画像（`onAppSwitched`）。开关 `EnginePrefs.overlayWatchEnabled`（默认开）。
  - 日志键：`overlay-shot` / `overlay-dim` / `overlay-trigger` / `overlay-ok` / `overlay-fail` / `overlay-cd`。
- 真机实测（ac250e7d，淘宝 → 飞猪 tab）：弹窗弹出 → `overlay-shot mean=158 cb=0.44 prev=249` → `overlay-trigger com.taobao.taobao action=shape score=68.0 at=(610,2118)` → `overlay-ok action=shape before=158 after=199` → 截图确认弹窗已关（飞猪页面正常）。
- **0.18.64 全量回归 31 App × 3 轮**（19:45–20:02，`sweep64`）：verified 21 轮 / 9 App（墨迹3 360清理3 爱奇艺3 腾讯新闻3 迅雷3 知乎2 微博2 百度1 头条极速1），hit 21 轮，无新误点；`splash-miss` 0、`weak-main` 5、`bare-blank-skip` 12、`miss-auto-capture` 0、`page-miss-capture` 0；`overlay-shot` 60 次、`overlay-trigger` 0（快手极速版 3 次 `overlay-dim` 中心亮格 0.01~0.07 被 0.18 门槛拦下）→ 全量跑批期间无一次误触发。
- versionCode 236；单测 349（335→349：+OverlayGate 9、+ShapeFinder 5，含淘宝飞猪弹窗真实截图样本）；lint 无 issue；assembleRelease。

## 0.18.63 - 2026-12-26 · bare 截图证据加「本轮已见文字页」门槛：sweep62 的 5 次 splash-miss 误报消掉

- 问题（sweep62 实测）：0.18.62 后豆包 3 次 splash-miss 已消（weak-main），但还剩 5 次：小米社区 3（mean 224/244/233）、去哪儿 1（230）、大众点评 1（112）——截图都是 App 自己的启动图→首页/登录弹窗，没有开屏广告，却 `splash-evidence … bare=true shot=1` → `hotMissEvidence=true` → `splash-miss`。
- 根因：`maybeBareEvidenceByShot()` 截图 `mean in 21..244` 直接置 `hotMissEvidence=true`；这几轮热窗里早已扫到过 App 业务页文字（小米社区/大众点评首页 100~146 节点，去哪儿「登录/注册」），不是开屏页阶段。
- 改：新增 `hotSawText`（`enterHotWindow` 复位）——`scanAndAct` 没命中时若 `treeHasAnyText(root)`（前 60 节点有 text/desc）置 true；`maybeBareEvidenceByShot` 截图通过但 `hotSawText=true` → `bare-shot-text-skip … 本轮已见文字页，不算开屏证据`，不置 `hotAdEvidence` / `hotMissEvidence`、不抓快照。强证据（imgLike / adEv）与 `splash-evidence-weak-main` 门槛不变。
- 影响：见过文字的业务页之后，裸页截图不再当漏跳证据（无文字开屏页整轮无文字，仍成立）；`hotAdEvidence` 语义不变（evAllow 仍用）。
- versionCode 235；单测 335；lint 无 issue；assembleRelease。
- **0.18.63 全量回归 31 App × 3 轮**（15:04–15:21，`sweep63`）：开屏 verified 20 轮 / 8 App（墨迹3 360清理2 爱奇艺2 去哪儿1 头条极速3 腾讯新闻3 迅雷3 知乎3），hit 21 轮，无新误点；**`splash-miss` 0**（sweep62 的 5 次误报全消）、`splash-evidence-weak-main` 6（豆包3 / 大众点评1 / 爱奇艺1 / UC1）、`bare-shot-text-skip` 3（小米社区 3 轮 235/232/222）、`bare-blank-skip` 6、`miss-auto-capture` 0、`page-miss-capture` 0。
- verified 比 sweep62 少 1 轮：爱奇艺 r3 广告创意是「跳过」倒计时（`reject=「5」祖先过大且自身不可点`）、360清理 r3 命中后跳 SpokespersonSplashActivity 未 verified（0.18.59 已知个例），均与本次改动无关。

## 0.18.62 - 2026-12-26 · 回执/自动快照的证据门槛：像主界面的页（inAppPage）不再因 adEv 记回执

- 问题（sweep61 残留）：豆包输入法冷启进设置页（inAppPage=true，88 节点），页里「已关闭」文本 + 数字让 `treeHasAdEvidence` 判 `ad=true` → 记 `splash-miss`（3/3 轮）并占快照额度。
- 改：新增 `hotMissEvidence`（只给漏跳回执/自动快照用）——`imgLike` 直接算；`adEv` 须 `!inAppPage(root)` 才算；否则打 `splash-evidence-weak-main … 像主界面，不记回执/不抓快照`。`hotAdEvidence` 语义不变（evAllow 仍用，爱奇艺「关闭」放行不受影响）。`hotMissEvidence` 在 `enterHotWindow` 复位；`exitHotWindow` 的 `MissHint.shouldRecord` 改用它；`maybeBareEvidenceByShot` 通过处同时置 `hotMissEvidence`。
- versionCode 234；单测 335；lint 无 issue；assembleRelease。
- 0.18.62 实测：豆包输入法冷启 → `splash-evidence … ad=true` → `splash-evidence-weak-main … 像主界面，不记回执/不抓快照` → `hot-close` 无 `splash-miss`；爱奇艺 r1 `HIT「关闭」240x108` + verified 正常。

## 0.18.61 - 2026-12-26 · 白屏不再当广告证据：无开屏广告的 App 不再被自动抓快照

- 问题（晨哥反馈）：部分没有开屏广告的 App 也会被抓快照。sweep58/59 实证：作业帮 / 知乎 / 去哪儿 / 西瓜 / 大众点评 5 个无广告 App 因 `splash-evidence … bare=true img=false ad=false`（冷启动白屏）→ `hotAdEvidence=true` → `miss-auto-capture` 抓快照。
- 改：`SkipAccessibilityService` 证据判定分强弱——强证据（`imgLike` 全屏媒体 / `adEv` 广告词或 SDK 前缀 viewId）直接成立；`bare`（白屏）只当候选，走 `maybeBareEvidenceByShot`：截一帧看亮度，`mean in 21..244`（非空白页）才算证据，否则 `bare-blank-skip` 不置 `hotAdEvidence`（不抓快照、不记 splash-miss 回执）。每轮热窗口最多截一次（`bareShotPkg`，进窗口重置）。
- 影响：无广告 App 的白屏不再触发自动快照/漏跳回执；UC 类无文字开屏页（有画面）仍成立。`hotAdEvidence` 语义不变（evAllow / 回执 / 自动快照都走它）。
- versionCode 233；单测 335；lint 无 issue；assembleRelease。
- **0.18.61 全量回归 31 App × 3 轮**（13:20–13:37，`sweep61`）：开屏 verified 22 轮 / 8 App（墨迹3 360清理3 爱奇艺3 去哪儿3 头条极速3 腾讯新闻3 迅雷3 知乎1），hit 24 轮，无新误点；本轮 `miss-auto-capture` 0、`page-miss-capture` 0（无新快照）。`splash-evidence-weak` 40 次 → `bare-blank-skip` 12 次：作业帮3（254）、UC3（254）、腾讯新闻1（253）、迅雷3（252）、知乎2（252）；shot 通过 3 次：去哪儿 238、小米社区 232/237（非空白 → 证据成立，小米社区仍记 splash-miss×2）。豆包输入法仍是 `ad=true`（设置页「广告」字样）→ splash-miss×3（未改）。
- **模拟器验证 bare 非空白**（`bare_color` 场景，纯色渐变无文字）：`splash-evidence-weak bare=true` → `splash-evidence … bare=true shot=1 mean=125` → 证据成立；mock 包当日 24h 快照额度早前已用（page-miss-capture），故无 `miss-auto-capture` 行。

## 0.18.60 - 2026-12-26 · 页内自动通道去掉文字判据（只认 viewId 结构）

- 原则确认（晨哥）：页内不依靠任何文字识别——广告会伪装成升级弹窗；升级弹窗也走规则采集（用户快照规则）。
- 改 `SkipAccessibilityService.fun findPageInAutoTarget`：删「升级弹窗」分支（标题词 `有新版本`/`发现新版本` + `findCloseNear`）；`collectClosesIn` 只认 viewId token `close`/`dismiss`/`skip`，不再认 `关闭`/`×`/`✕` 文案或 desc；`findCloseNear` 一并删除。页内自动只剩「ad/banner 容器 + 子树唯一 close viewId」。
- 影响：百度升级弹窗的 `page-hit … 规则=page-upgrade-close` 不再出现（按设计，改走用户快照规则）；`treeHasAdEvidence` 的文字证据仍只用于漏跳回执/自动快照取证（不参与点击），未动。
- versionCode 232；单测 335；lint 无 issue；assembleRelease。
- **模拟器全面测试**（`广告SDK模拟器` com.mock.adsdk v1.0，23 场景，2026-12-26）：开屏 16/16 正例 HIT + verified（ad-skip-viewid 11、ad-sdk-viewid 2、splash-common-text 1、splash-close-text 1、splash-close-symbol 1），负例 2（「立即下载」`gd_btn_download`、无文字纯图）0 命中；页内 `banner` → `page-adc ad_close closes=1` → `page-hit「×」规则=page-banner-close` → 跳 ContentActivity；`upgrade`/`fake_upgrade`/`coupon`/`page_skip` 全部无 page-hit（符合 0.18.60 去文字判据）。报告：`广告SDK模拟器\测试报告.md`。

## 0.18.59 - 2026-12-26 · 负向词补「定位」：58同城首页定位弹窗关闭钮不再误点

- 0.18.58 页内回归 31 App × 3 轮（09:53–10:08，`sweep58`）：58 同城 r1 命中「关闭定位提示」66x66 规则=splash-close-text → 首页定位弹窗的关闭钮被当开屏关闭点掉（no-ad-evidence），属误点。
- 改：`core/NodeScanner.kt` `NEGATIVE_HINTS` 补「定位」；NegativeHintTest 加 `关闭定位提示` 断言（「关闭提示按钮」反向断言仍在，头条系开屏关闭钮不受影响）。versionCode 231。
- 单测 335 条不变；lint 无 issue；assembleRelease 成功。
- 真机 0.18.59 复测（10:09–10:11）：58同城 3 轮 → r2 `reject=「关闭定位提示」疑似教程/引导/登录类`（负向词拦住，不再点），r1/r3 无该弹窗；头条极速 r1 仍 `HIT「跳过广告」verified`。

## 0.18.59 补充实测 · 页内「快照 → 像素规则 → 命中」闭环（2026-12-26 10:33–10:40）

- 步骤：appops 授 `SYSTEM_ALERT_WINDOW` + 打开「抓取悬浮窗」→ 微博冷启到首页（右下「点击领红包」挂件，`com.sina.weibo:id/close` 1064,2126–1190,2198 clickable=true）→ 点悬浮钮 → `snapshot saved …/snapshots/1798252587100_com.sina.weibo nodes=50 1220x2712` → 跳过规则 → 快照 → 微博 12-26 10:36（50 节点）→ 长按截图 ✕ 位置（弹窗「这里读得到控件节点，优先用节点规则」→「仍然建像素规则」）→ `pixel-rule-gen app=com.sina.weibo id=9e783dad-db58-409d-ab0a-748ddbc91be5 at=(1164,2175) ratio=0.954,0.802 half=37` → 保存。
- 冷启微博（等 25s 预热后）：开屏「跳过」verified → 首页 `pixel-hit com.sina.weibo id=9e783dad… score=1.00 at=(1164,2174)`（MIUIInput 同一毫秒在 VisitorMainTabActivity 窗口记到 ACTION_DOWN/UP，点击已投递）→ 1s 后 `pixel-verify still … score=1.0 retry=1` → 0.8s 后 `pixel-verify still-final … score=1.0 tries=2`。
- 手动 `input tap 1127 2162`（close 节点中心）、`1166 2181`、长按 120ms 都不消失（uiautomator 树里 close 节点仍在）→ 该「点击领红包」挂件的 ✕ 点了不关，属坏样本。
- 结论：像素通道「匹配 → 点击」真机通过（score 1.00 + 事件到窗口）；「点后目标消失」这一环在该样本上为负，核验环节待换可关掉的页内广告样本（得物/抖音 tvCouponTwoPack、京东新人券、360 pw、知乎 img_close_focus）。测试用像素规则 9e783dad… 仍留在微博规则里（待定删留）。
- **更正（10:39）**：`page-ids` 的 `collectAdIds` 只收含 ad/banner 字样的 viewId，之前据「page-ids 空」推断「微博横幅 close 不在无障碍树」不成立——本轮 `scan … ABORT nodes=802 texts=…vid=com.sina.weibo:id/close|vid=com.sina.weibo:id/rp_container_rl…` 显示 close 节点在无障碍树里（uiautomator：clickable=true，bounds 1064,2126–1190,2198）；`page-scan hit=null` 是因容器 id `rp_container_rl` 不含 ad/banner token（`findPageInAutoTarget` 的 `isAdContainer` 判据筛掉了），不是「树里看不见」。
- **0.18.59 全量回归 31 App × 3 轮**（10:40–10:57，`sweep59`）：开屏 verified 20 轮 / 7 App（墨迹3 爱奇艺3 头条极速3 腾讯新闻3 迅雷3 知乎3 360清理2），hit 22 轮，无新误点；360清理 r2 HIT「跳过」后跳到 SpokespersonSplashActivity 未出 verified（1 例）；去哪儿/微博/抖音/抖音极速 本轮未出现开屏广告（样本随机），58同城 未再出定位弹窗。页内 page-hit 0、page-miss 10（360清理4 爱奇艺6）、无 page-miss-capture（当日额度已用）；微博像素规则 3 轮均 pixel-miss（best 0.81/0.85/0.82 < 0.90，挂件未出现）。
- 11:00–11:05 换样本找可关掉的页内弹窗：知乎首页只有信息流（无顶部横幅 `img_close_focus`）、得物首页无券包弹窗（`tvCouponTwoPack`）、抖音首页无券包弹窗、京东跳登录页（`NewLoginActivity`）→ 本轮未拿到可关掉的页内弹窗样本，像素核验环仍待验。
- **11:06–11:08 像素核验环验通（普通弹窗样本）**：知乎「未登录」→ 登录页（SocialOauthActivity → DealLoginActivity，`com.zhihu.android:id/close` 60,153–120,213）→ 悬浮钮抓快照 `1798254373305_com.zhihu.android nodes=10` → 长按 ✕ → 仍然建像素规则 → `pixel-rule-gen app=com.zhihu.android id=bc652476-4eda-44ec-8839-e80480e54344 at=(83,184) ratio=0.068,0.0678 half=37`。
- 冷启知乎：开屏 `HIT「跳过3」191x90` verified → 点「未登录」→ 登录页 → `scan com.zhihu.android 2ms: null` → `pixel-hit … score=1.00 at=(83,183)` → `cooldown 570ms` → `wsc … MainActivity`（登录页关掉回首页）→ **`pixel-verify ok … tries=1`** → 之后 `pixel-miss best=0.896`（目标已消失）。
- 11:09 清理：删知乎像素规则 bc652476 与微博像素规则 9e783dad（规则列表回到「还没有自建规则」）；关「抓取悬浮窗」开关（`bubble_switch` checked=false，`bubble-hide ok`）；`appops set … SYSTEM_ALERT_WINDOW ignore` 还原。11:12 删测试快照：微博 10:36（50 节点）、微博 10:35（0 节点，本轮冷启自动抓的）、知乎 11:06（10 节点）→ 微博回 1 份（12-25 07:45）、知乎回 2 份（09:56 + 12-25），到测试前状态。

## 0.18.49 - 2026-12-25 · 清旧自动点版本号 2→3

- 21:34 复测：360清理大师 `auto-rule-click 612,196` 仍在（0.18.47 的 `auto_pt_ver=2` 一次性清理没清掉它，因为它是在 0.18.47 之后采的）→ `clearLegacyAutoPointsOnce` 版本号 2→3，服务启动再清一次。versionCode 221。

## 0.18.53 ~ 0.18.58 - 2026-12-26 · 页内自动通道打通与诊断（百度升级弹窗命中；微博横幅树里不可见）

- 0.18.53：页内自动通道加诊断日志 `page-scan hit=?` / `page-adc <vid> closes=N` / `page-upg close=?`。
- 0.18.54：页内静态页定时补扫——切 App 后 2.5s / 5s 各补扫一次（`pageInAutoScan`），不再只靠内容事件触发。
- 0.18.55：`pageInAutoScan` 主树找不到时再扫同包其它窗口（`windows` 里同 pkg 的 root，最多 2 个）。
- 0.18.56：诊断 `page-ids $pkg win=N ids=…`（主树含 ad/banner 的 viewId）。
- 0.18.57：`page-ids` 改遍历全部同包窗口，各打 ids。
- 0.18.58：页内漏跳回执 + 自动快照——`pageHit==null && treeHasAdEvidence(scanRoot)` → 24h/App 一次 `page-miss-capture` + `takeSnapshot()`，否则 `page-miss`。
- 真机实测：**百度升级弹窗是页内唯一真实命中**（09:59:27 `page-upg close=true` → `page-hit 「关闭」规则=page-upgrade-close`；再启动首页无该弹窗）。
- 微博横幅：`page-scan hit=null` 多次，`page-ids win=1/3` 各同包窗口 ids 全空 → `ad_bg_container`/`close` **不在无障碍树里**（uiautomator dump 能看到 ≠ 服务能读到）→ 页内自动通道对其无解，只能手动像素规则。
- 美团外卖 `banner_placeholder closes=0`（容器无关闭钮，样本不成立）。
- 未写测试新增（335 条不变）；lint 无 issue；各版 `assembleRelease` 成功并装机。
- **0.18.58 页内回归 31 App × 3 轮**（09:53–10:08，`sweep58`）：开屏 verified 30 轮 / 12 App（墨迹3 360清理3 爱奇艺3 去哪儿3 微博3 头条极速3 腾讯新闻3 迅雷3 抖音2 抖音极速1 知乎2 58同城1），其中 58同城 r1 是误点（已由 0.18.59 修），其余 29 轮正常 → 0.18.52 早退分支改动**未影响开屏**（路径 diff 只有页内）；
- 页内：`page-hit` 0 次；`page-miss` 7 次（360清理 3、爱奇艺 4）；**`page-miss-capture` 首次跑出**——爱奇艺 r2 `page-scan hit=null` → `page-miss-capture` → `snapshot saved …/snapshots/1798250277148_com.qiyi.video nodes=83 1220x2712`（页面 `tv_dsp_badge` 广告证据）；同 App r3 只打 `page-miss`（24h 额度已用，符合预期）。

## 0.18.52 - 2026-12-25 · 页内自动通道修「死代码」：不再被无规则早退挡掉

- 0.18.51 的 `findPageInAutoTarget` 写在 `scanAndAct` 的「无用户规则/像素规则就早退」之后 → 页内没用户规则的 App 永远跑不到（22:38 复测 page-hit=0 的原因）。
- 改：把页内自动检查挪进早退分支里（`pageAutoScanAt` 400ms 节流、60s 命中冷却、gate 1200ms/2 次）；ad 容器判定收紧为 token == "ad" 或含 "banner"（去掉 startsWith("ad")，防 adapter/address）。
- 版本 0.18.52 / versionCode 224。真机复测 微博/百度/美团外卖/得物/豆包 各 1 轮：**仍 0 条 page-hit**（豆包 1 条 `auto-rule-skip-mainpage` 属自动采集门控日志，正常）→ 待查页内事件是否流到 scanAndAct / 目标是否找到。

## 0.18.51 - 2026-12-25 · 页内自动通道（升级弹窗 + 横幅关闭；只认证据，文字规则不进页内）

### 需求

- 31 App 页内摸底（启动后 4.5s 抓节点树）：微博 `ad_bg_container`+`close`（横幅）、百度「有新版本可升级」+desc「关闭」（升级弹窗）、美团外卖 `banner_placeholder`、得物/抖音券包弹窗、京东新人券、360弹窗广告清理——页内广告形态归纳完成。

### 改法

- `findPageInAutoTarget`（页内自动，只在 `!splash` 且开屏未命中时跑）：
  - 升级弹窗：标题词「有新版本/发现新版本」+ 页面里 close/dismiss viewId 或「关闭」文案（面积≤15%）；
  - 横幅广告：容器 viewId 含 ad/banner 语义 + 子树唯一 close/dismiss/skip 或「关闭/×/✕」文案（面积≤15%）；
  - 冷却 60s/App，gate 复用内置冷却。
- 文字规则一律不进页内（0.18.14 起页内只认用户快照规则）；D 类（豆包引导横幅、58定位提示、UC/拼多多开屏残留、墨迹引导）不碰。
- 版本 0.18.51 / versionCode 223；单测 335。

### 验证

- 单测 335 0 失败；lint 无 issue；APK `dist/daxiaojie-0.18.51-release.apk`，已装 ac250e7d。
- 22:38–22:39 微博/百度/得物/京东各 1 轮：日志里**没有 `page-hit`**（这些轮没出现升级弹窗/横幅广告样本，或样本没渲染）→ **页内自动通道未在真机验证到正例**，只完成代码与摸底归类。

## 0.18.50 - 2026-12-25 · 无文字开屏页自动采集默认关闭

### 需求

- 自动采集至今没有正例：作业帮（状态栏）、360清理（首页顶部细条）两次都是误采，evid 截图坐实 360 采到的是首页；UC 多次白屏没画面。

### 改法

- `AUTO_RULE_ENABLED = false`（默认关闭）：`maybeArmAutoRule` 直接返回，不再采集/点击/存自动点。无文字开屏页只走「漏跳回执 + 自动快照 + 用户建像素规则」闭环。改 true 可重新启用。
- versionCode 222；单测 335。

### 验证

- 0.18.50 全量回归 31 App × 3 轮：19 轮 verified / 10 App（迅雷3、墨迹2、360清理2、爱奇艺2、美团外卖2、微博2、头条极速2、腾讯新闻2、小米社区1、知乎1），无回归；auto=0（已关闭）。

## 0.18.48 - 2026-12-25 · 自动采集收紧：主界面不采 + 细条块不采

### 需求

- 18:45 0.18.47 全量回归里 360清理大师 `auto-rule-captured cx=0.5016 cy=0.0723`，evid 截图（cap_1798195501766_com.qihoo.cleandroid_cn.jpg，已拉到 .temp\splashtest\evid360\cap360.jpg）是 **360清理大师首页**（垃圾扫描/图标 + 底部「大师邀你挑战《出师表》」横幅），变化块是顶部标题栏 18%x2% 细条，非跳过按钮 → 第二次坐实自动采集会误采。

### 改法

- `scanAndAct` 证据点：`if (!inAppPage(root)) maybeArmAutoRule(pkg) else traceV("auto-rule-skip-mainpage $pkg")` —— 像主界面就不采（360 首页有滚动容器/图标）。
- `AutoRuleCapture.locate`：包围盒宽、高都须 ≥ 2 个块（`bw < BLOCK*2 || bh < BLOCK*2 → null`），细条/单块抖动不采。
- 版本 0.18.48 / versionCode 220；单测 335。

### 验证

- 单测 335 0 失败、assembleRelease 成功（提交 80ae4f7），APK `dist/daxiaojie-0.18.48-release.apk`，已装 ac250e7d。
- 21:23 复测 360清理 3 轮 + UC 3 轮：只有 2 条 `hot-open`（360 r1、UC r1），无 `splash-evidence` / `auto-rule-*` / HIT；其中 4 轮没有任何引擎日志（窗口没开起来）→ 本轮**样本无效**，未复现误采但也未验证新门控。

## 0.18.47 - 2026-12-25 · 白屏/黑屏帧不采自动点 + 服务启动清旧自动点

### 需求

- 0.18.46 下 UC 3 轮高频截图（0.25s × 14 帧，`.temp\splashtest\uc46`）：唯一有内容的帧是 UC 首页，全程无广告页；`auto-rule-click 1108,228` 每次都在白屏帧上点 → `auto-rule-verified`，属「白屏页自己跳首页」造成的假成功。
- 根因：0.18.44 的 (1108,228) 是 0.18.42 时期在 `mean=254` 白屏帧上采到的（n5 `blk=16` 噪声），一直被沿用；采集时没检查帧亮度。

### 改法

- `autoRuleShot.onShot`：`locate` 出点后再看整帧平均亮度 `meanLum`，`≥245`（白屏）或 `≤20`（黑屏）→ 不存点，记 `auto-rule-blank-skip $pkg mean=…`。
- `EnginePrefs.clearLegacyAutoPointsOnce`：服务 `onServiceConnected` 调用一次；`auto_pt_ver < 2` 时清掉所有 `auto_pt_*` 并写 `auto_pt_ver=2`（一次性清旧点，清掉 UC 误采点）。
- 版本 0.18.47 / versionCode 219；单测仍 335。

### 验证

- `:app:testDebugUnitTest` 335 0 失败、`:app:assembleRelease` 成功（提交 af47336），已装 ac250e7d。
- UC 2 轮（17:40）：r2 `bare=true` → `auto-rule-try` → 9 帧 `mean=252~254 blk=0~24` → `auto-rule-nopoint shots=9`，**无 auto-rule-click**（旧点已清、白屏不采点）；r1 无日志。
- 重装后 UC 8 轮（17:43）：r3 try → 7 帧全白 → nopoint；其余轮无证据/白窗；无 captured/evid。UC 仍缺截图实证。

## 0.18.44 / 0.18.45 / 0.18.46 - 2026-12-25 · UC 自动点点击放行 + 证据帧落盘 + 点走即停用

### 需求

- 10:46 UC 10 轮：r1 `bare=true` → `auto-rule-try` → n5 `blk=16 maxd=115 bbox=89%x46% at 5%,7%` → `auto-rule-captured cx=0.9082 cy=0.0841`（≈ (1108,228)，右上「跳过」区）；后续 r7/r9 只 `ad=true`（bare=false），`maybeAutoRuleClick` 只认 bare → 不点。
- 11:38（0.18.44）UC r3：`ad=true` → `auto-rule-click 1108,228` → `auto-rule-verified`；但 0.5s 截图未拍到广告页，无视觉证据。12:21（0.18.45 装后）r1 旧点被点两次 → `auto-rule-verified 已离开`（前台换成别的 App，点了跳走）。

### 改法

- 0.18.44：`maybeAutoRuleClick` 放行条件 `bare` → `bare || hotAdEvidence`（UC 广告页证据 ad=true 也能点）。
- 0.18.45：`auto-rule-captured` 时把当前帧存 `getExternalFilesDir/auto-rule/cap_<ts>_<pkg>.jpg`，日志带 `evid=<path>`。
- 0.18.46：`verifyAutoRule` 里点击后前台已离开（=跳进广告落地页）→ 不再记 verified，`EnginePrefs.clearAutoClickPoint` + `auto-rule-failed … 已离开（点了跳走），已停用`。
- 版本 0.18.44/45/46 → versionCode 216/217/218；单测仍 335。

### 验证

- 各次 `:app:testDebugUnitTest` 335 0 失败、`:app:assembleRelease` 成功；0.18.46 APK 3,245,188 B（`dist/daxiaojie-0.18.46-release.apk`），已装 ac250e7d。
- 17:24 UC 3 轮（0.18.46）：r2 `splash-evidence ad=true` → `auto-rule-click 1108,228` → `auto-rule-verified`（前台仍 UC、页面已非开屏页）；r1/r3 无日志。
- 证据帧：`files/auto-rule/` 目录尚不存在（0.18.45 之后没有新的 auto-rule-captured）→ **UC 的 (1108,228) 是否真「跳过」钮仍无截图实证**。

## 0.18.43 - 2026-12-25 · 自动采集 ROI 去状态栏 + 整页变化拒判 + 清旧误采点（作业帮误采）

### 需求

- 08:40–08:57 31 App × 3 轮全量扫描：作业帮 r2 `bare=true` → 自动采集把「白屏→黑屏整页切换」时状态栏角上的变化当成倒计时块 → `auto-rule-captured cx=0.764 cy=0.0236`（屏幕 (932,64) 状态栏高度），r3 `auto-rule-click 932,64` → `auto-rule-verified` —— 误采。

### 改法

- `AutoRuleCapture.locate`：ROI 顶边从屏高 5%（`REGION_TOP_START=0.05`）往下起，避开状态栏；区域内变化块总数 > `MAX_REGION_HITS=80` 直接 null（整页换图在区域内也会大片变化）。
- 服务 `maybeArmAutoRule` / `maybeAutoRuleClick`：读到的旧 `autoClickPoint` 若在 ROI 外（cy<0.05 或 cx<0.45）→ `EnginePrefs.clearAutoClickPoint` + 日志 `auto-rule-stale-clear`。
- 版本 0.18.43 / versionCode 215；单测仍 335。

### 验证

- 单测 335 0 失败；lint 无 issue；APK 3,244,984 B（`dist/daxiaojie-0.18.43-release.apk`），已装 ac250e7d（09:51:20）。
- 作业帮 2 轮：r2 `auto-rule-stale-clear com.baidu.homework 0.7639,0.0236`（旧误采点被清），之后无 click / 无 captured；误采复现被止。
- UC 4 轮（09:49）：r1 `bare=true` → try → n2/n3/n4 `blk=396~2073 bbox=99%x80~99%`（整页切换，全被拒）→ nopoint；其余轮无证据/无广告。仍没等到广告画面。

## 0.18.42 - 2026-12-25 · 爱奇艺「关闭」被主界面闸拒的放行条件

### 需求

- 2026-12-25 08:07 爱奇艺 3 轮：round2/3 开屏「关闭」240x108 命中后被 `splash-text-in-app` 主界面闸拒（同屏 splash-evidence ad=true）→ 漏跳。原因是开屏广告在 MainActivity（首页容器树，像主界面）里，只有贴角例外 / 开屏类 Activity / 贴角+广告证据能翻案，都没成立。

### 改法

- `scanAndAct` 主窗口与同包其它窗口两处：`evAllow = splash && hotAdEvidence && CornerGate.closeNeedsEvidence(ruleId)`，`mainLike && !cornerOk && !actSplashLike && !evAllow` 才拒；命中放行时记 `splash-evidence-allow`。只对「关闭」词族（closeNeedsEvidence）生效，跳过/倒计时词不受影响。
- 版本 0.18.42 / versionCode 214；单测 335 不变（新判据是服务内联条件，未抽单测函数）。

### 验证

- testDebugUnitTest 335 0 失败；lintRelease 无 issue；assembleRelease 成功（APK 3,244,956 B，`dist/daxiaojie-0.18.42-release.apk`，versionCode 214），已装 ac250e7d。
- 爱奇艺复测 4 轮（08:26）：r2 HIT「关闭」240x108 → verified；r3 无命中（`auto-rule-try` 连拍 7 帧 mean=139，变化块在 44%,74% / 39%,74% 被区域拒）；r4 `hot-close scans=37 hits=0`；r1 无广告。**没有复现主界面闸拒的场景**，`splash-evidence-allow` 尚未在真机出现。

## 0.18.41 - 2026-12-25 · 自动采集：命中停采 + 截图限流退避重试

### 需求

- 2026-12-25 07:44–07:47 六个新装 App（微博 / 墨迹天气 / 爱奇艺 / 知乎 / 得物 / 去哪儿）各 3 个有效轮：微博 3/3、墨迹天气 3/3、知乎 3/3、去哪儿 2/3、爱奇艺 2/3 命中并 verified；得物 3 轮无广告；爱奇艺第 3 轮开屏「关闭」240x108 被 `splash-text-in-app` 主界面闸拒 → 漏跳。
- 同批首次看到 0.18.40 自动采集真实日志：`auto-rule-shot-fail code=3`（takeScreenshot 间隔太短被系统限流）出现在知乎 / 微博 / 爱奇艺；去哪儿命中后采集还多拍 5 帧（n2–n6）。

### 改法

- `autoRuleShot.onFail`：记 `auto-rule-shot-fail $pkg code=…` 后，没命中且在 `autoRuleUntil` 内 → 按 `AUTO_RULE_FAIL_BACKOFF_MS=900ms` 退避重试（`shots` 不涨）。
- `onShot` 开头：`hotHitCount > 0` → `auto-rule-stop $pkg hit` 直接停采。
- `AUTO_RULE_MAX_SHOTS 8→10`；版本 0.18.41 / versionCode 213；单测仍 335。

### 验证

- `testDebugUnitTest` 335 0 失败；lintRelease 无 issue；assembleRelease 成功（APK 3,244,764 B，`dist/daxiaojie-0.18.41-release.apk`，versionCode 213 / 0.18.41），已装 ac250e7d。
- UC 6 轮（08:06–08:07）：round3 `splash-evidence ad=true` → `auto-rule-try` → 8 帧 `auto-rule-shot … mean=202 blk=0`（全白，该轮无广告画面）→ 未采到；其余轮无证据或无广告。
- 爱奇艺 3 轮：round1 命中「关闭」240x108 verified；round2/3 同一位置被 `splash-text-in-app` 主界面闸拒（复现前一轮的漏跳）。
- **未验证成功**：`auto-rule-captured` 真机仍未出现（各轮 UC 都没出现广告画面）；`code=3` 退避与命中停采已改，本轮 UC round3 没再报 code=3。

## 0.18.40 - 2026-12-25 · 自动采集修正：证据来源放开 + 首试闸 + 窗口外续拍

### 查到的原因（2026-12-25 07:07–07:08 实测）

- UC 冷启 4 秒白屏后才渲染广告（`adtemplatewebview` / `ptgadvertlayout` 节点在 hot-open 后 ~3.7s，hot-close 在同一秒），`auto-rule` 0.18.39 在 evidence 一刻（+1.2s）拍两帧皆白 → nopoint。
- `splash-evidence` 来源实测是 `ad=true`（广告前缀 viewId），`bare=false`：0.18.39 只挂 `bareLike` 的采集根本不进。
- `autoRuleTryAt` 首试判定用 `now - 0 < 30min`（elapsedRealtime 减 0）→ 开机 30 分钟内永远被拦（07:07/07:08 两次没有 auto-rule-try 的原因）。

### 改法

- 证据日志：`splash-evidence $pkg scan=$hotScanCount bare=$bareLike img=$imgLike ad=$adEv` 三个来源分别算。
- 采集入口：`maybeArmAutoRule(pkg)`（原 maybeAutoRuleCapture）在任一证据成立时进入，不再要求 bareLike。
- 首试闸修正：`if (last > 0L && now - last < AUTO_RULE_TRY_GAP_MS) return`。
- 采集时长：`autoRuleUntil[pkg] = now + AUTO_RULE_CAPTURE_WINDOW_MS (4000ms)`，采集循环以它为准（不再用 `isSplashNow`，只截图不点击）；`AUTO_RULE_SHOT_GAP_MS 800→400`、`AUTO_RULE_MAX_SHOTS=8`；逐帧与上一帧比（0.18.39 只比两帧）。
- 版本 0.18.40 / versionCode 212；单测仍 335（判据未动）；README 不变。

### 验证

- `:app:testDebugUnitTest` 335 0 失败；lint 无 issue；assembleRelease 成功（APK 3,243,104 B，`dist/daxiaojie-0.18.40-release.apk`，versionCode 212 / 0.18.40）。装 ac250e7d 成功。
- 真机 UC 5 轮（07:16–07:17）：round3 `hot-open 11.267` → `splash-evidence 13.486 bare=false img=false ad=true` → `auto-rule-try` → `hot-close 15.435` → `auto-rule-nopoint 17.588 shots=7`（4 秒拍了 7 帧仍没找到右上角变化块）；其余轮无证据或无广告。
- **仍未采到点**：`auto-rule-captured` 未出现。下一步需查这 7 帧：是全白（截图 API 与 screencap 差异）还是帧间变化块被包围盒/区域闸拒。

## 0.18.39 - 2026-12-24 · 无文字开屏页「下次自动采集点」+ 抓快照等开屏迹象

### 需求

- 2026-12-24 21:35 真机实测：UC 浏览器登记「下次开屏自动抓快照」后冷启动，`auto-capture com.UCMobile` 成功落盘（快照 21:35 · 0 节点），但截图整张白屏（抓在 hot-open 后 650ms 的白屏过渡帧）→ 没法在快照上长按建像素规则。
- 用户要求：没有跳过的（无文字开屏页）下次自动采集规则，不再靠人工。

### 改法

- `core/AutoRuleCapture`（新增，纯 JVM）：两帧亮度差，8px 块、块均差 ≥40 算变化；只看右上区域（右 55% × 上 25%）；变化块包围盒 ≤ 30% 屏宽 × 10% 屏高（整屏换图不算）；返回归一化中心点。`lumOf` 与 `PixelMatcher.luminanceOf` 同口径。
- 服务：`splash-evidence` 且 bare 成立 → `maybeAutoRuleCapture(pkg)`（同 App 30 分钟一次）→ 连截两帧（间隔 800ms、4px 下采样；`getPixels` 取整屏后按步长抽样）→ `AutoRuleCapture.locate` → 命中 `auto-rule-captured $pkg cx=… cy=…`，点存 `EnginePrefs.autoClickPoint`（`auto_pt_<pkg>`）。
- 使用：开屏窗口内 bare 页 + 已有点 → `auto-rule-click $pkg x,y`（2.5s 冷却）→ 1.2s 后 `verifyAutoRule`：已离开该 App → `auto-rule-verified`；仍在 bare 页 → `auto-rule-failed`，清掉该点（不重试）。
- 抓帧时机：`enterHotWindow` 里登记的「下次开屏自动抓一张」从固定 650ms 改为 `armPendingCapture` 轮询 `hotAdEvidence`（650ms × 最多 5 次 ≈ 3.2s）再拍，避免抓白屏帧。
- 单测 332→335：`AutoRuleCaptureTest` 3 条（右上角小块给出中心 / 无变化或左下角不认 / 变化块过大不算）。
- 版本 0.18.39 / versionCode 211；README 单测 332→335。

### 验证

- `:app:testDebugUnitTest` 335 条 0 失败；`:app:lintRelease` 无 issue（中途 `UseKtx` 拦截 `bitmap.getPixel` 一次，已改 `getPixels` 整屏数组抽样）；`:app:assembleRelease` 成功（APK 3,242,420 B，`dist/daxiaojie-0.18.39-release.apk`，versionCode 211 / 0.18.39）。安装 ac250e7d 成功（`versionName=0.18.39`）。
- 真机 UC 冷启动 3 轮（安装后等 25s 预热）：round1 `splash-evidence com.UCMobile scan=3` → `auto-rule-try com.UCMobile` → `auto-rule-nopoint com.UCMobile` → `hot-close scans=18 hits=0`；round2/3 只有 `splash-evidence` + `hot-close`（30 分钟间隔内不再 try）。
- **未验证成功**：自动采集成点没采到（两帧差无变化——那几帧截图仍白屏/未变）；`auto-rule-captured` / `auto-rule-click` / `auto-rule-verified` 在真机上还没出现过，待续。

## 0.18.38 - 2026-12-24 · 迅雷开屏会员推广页跳过 + 登录浮层「关闭登录」误点拦截

### 需求

- 2026-12-24 补充测试新装 6 个 App（360清理大师、迅雷、抖音、淘宝、小米社区、拼多多），迅雷（`com.xunlei.downloadprovider`）两条：
  - **开屏会员推广页漏跳**：蓝鸟启动页 + 右上「会员去广告 >」，控件树 5 个节点，viewId `com.xunlei.downloadprovider:id/splash_member_ad_hide_view`，文字只有「图片描述」「会员去广告 >」；pass2 `hot-close scans=30 hits=0`，全轮无 HIT。
  - **登录浮层误点**：pass1 20:44:13.943 `match HIT「关闭登录」144x144 规则=splash-close-text` → `no-ad-evidence` → `wsc cls=…member.login.ui.LoginContainerActivity` → `retry-skip-not-splash act=LoginContainerActivity` → 20:44:14.795 `verified「关闭登录」`。点的是首页登录浮层的关闭钮，不是广告，却记了一次已跳过。

### 改法

- `BuiltinRules` 的 `splash-close-viewid`：`viewIdNeeds` 加 `hide`（仍要求资源名同时含 `splash`）→ `splash_member_ad_hide_view` 命中。`ad-sdk-viewid` 的 `viewIdNeeds` 不动（SDK 前缀下 `gdt_btn_hide` 之类仍不进点击面）。首页没有 `splash_*_hide` 这种名字，误点面不扩。
- `NodeScanner` 的负向词 `NEGATIVE_HINTS` 从伴生对象挪到文件顶层、抽纯函数 `negativeHintHit(text)`：新增登录/注册族「登录 / 登陆 / login / sign in / signin / sign up / signup / 注册 / register」。文本或 viewId 任一处出现即整屏放弃。拒绝日志文案改「疑似教程/引导/登录类」。头条系开屏关闭钮「关闭提示按钮」、去哪儿「关闭 3」不在词表内，照旧命中。
- 单测 329→332：新增 `NegativeHintTest` 2 条（登录浮层关闭钮被拦 / 真正的关闭词与跳过词不被误拦）；`BuiltinRuleLogicTest` +1（迅雷 `splash_member_ad_hide_view` 命中，`ad-sdk-viewid` 不跟着放宽）。
- 版本 0.18.38 / versionCode 210；README 单测 329→332。

### 验证

- `:app:testDebugUnitTest` **332 条 0 失败**；`:app:lintRelease` 无 issue；`:app:assembleRelease` 成功（APK 3,238,412 B，`dist/daxiaojie-0.18.38-release.apk`，aapt2 核对 versionCode 210 / versionName 0.18.38）。
- 真机 ac250e7d 覆盖安装 0.18.37 → 0.18.38，迅雷冷启动 3 轮（20:57–20:58）：
  - round3：20:58:08.938 `hot-open` → 20:58:10.627 `match HIT「com.xunlei.downloadp」314x72 规则=splash-close-viewid(viewId)` → `ad-evidence「…splash_member_ad_hide_view」` → `hot-hit 1632ms` → `retry-check new=MainTabActivity lastHit=LaunchActivity age=457` → 20:58:11.538 `verified「…splash_member_ad_hide_view」(attempts=0)`；截图第 7 帧已是迅雷首页。
  - round2：窗口内只有蓝鸟启动页（`splash-evidence scan=3`，未出现 hide_view 节点），未命中 —— 该轮本就没有会员推广页。
  - round1：`switch-blocked reason=prev-unknown prev=null`（安装后首启 prev 未知，既有口径）。
  - 3 轮均未再出现「关闭登录」命中（0.18.37 pass1 同场景记了一条 verified）。

## 0.18.37 - 2026-12-24 · 无文字开屏页取证（UC 实测）+ 预热期放行「从桌面冷启动」

### 需求

- 2026-12-24 真机实测 22 个可桌面启动的第三方 App（每 App 2–3 轮冷启动）：7 个出现开屏广告，6 个命中并 `verified`（百度 / 去哪儿 / 美团外卖 / 今日头条极速版 / 今日头条 / 腾讯新闻）。
- **UC 浏览器**（包 `com.UCMobile`）开屏广告「SHOPPING DAYS 爆品大热卖」右上角有「跳过 4」，但无障碍树只有 **2 个节点且没有任何文字**：3 次 scan 全部 `no-match nodes=2 texts=[]`，`splash-evidence` / `miss-auto-capture` 都没出现，4 秒后广告自动跳到第三方（红果免费短剧 / 小米应用商店）。文本 / viewId / ≥50% 整屏媒体三条旧证据都不成立。
- 同批测试里另有 **4 次** 热窗口整轮没开：服务重连（`service-unbind` 后重绑）20 秒预热期内启动的 App 被判 `switch-blocked <pkg> reason=warmup`，零扫描——高德 2 次、作业帮 1 次、大众点评 1 次；日志里 `prev=com.miui.home`（从桌面冷启动）也照样被挡。

### 改法

- `NodeGates.bareFullscreenSplash(nodeCount, hasText, rootW, rootH, screenW, screenH, looksLikeMainPage)`（新增，纯函数）：非主界面 + 节点数 1..4（`BARE_MAX_NODES`）+ 所有节点无 text/desc + 根节点铺满 ≥90%（`BARE_MIN_SCREEN_RATIO`）屏面积 → 无文字开屏页证据。只用于漏跳回执与自动快照取证，**不参与点击**（宁可漏跳不误点）。
- 服务端 `treeIsBareFullscreen` / `anyWindowBareSplash`（同包多窗口一并看）接入 scanAndAct 的 no-hit 取证点：`anyWindowHasAdEvidence || anyWindowHasImageSplashEvidence || anyWindowBareSplash` → 命中即 `splash-evidence` + `maybeMissAutoCapture` → 退出时 `splash-miss` 记回执。
- `SwitchFreshness.isFreshSwitch` 新增 `prevIsHome: Boolean = false`：预热期 `warmOk = !warmingUp || warmupExempt || prevIsHome`。`handleEvent` 的 WSC 分支计算 `prevIsHome = prevShown in homePkgs` 后传入，`enterHotWindow(pkg, fromHome = false)` 预热闸加 `!fromHome`；WCC 兜底路径按同一口径放行（`prevIsHome = lastShownPkg in homePkgs`）。预热期防的是「重绑后停在某个正常页、prev 未知或别的 App」，从桌面切进 App 是真实冷启动。
- 单测 327→329：`NodeGatesTest` +2（无文字证据的节点数 / 无文字 / 铺屏 90% 边界，以及有文字 / 像主界面 / 零尺寸不算）；`SwitchFreshnessTest` 改 1 条 + 增断言（预热期 prev=桌面放行、prev=别的 App 仍拒、同包仍拒）。
- 版本 0.18.37 / versionCode 209；README 单测 327→329。

### 验证

- `:app:testDebugUnitTest` **329 条 0 失败**；`:app:lintRelease` 无 issue；`:app:assembleRelease` 成功（APK 3,238,480 B，`dist/daxiaojie-0.18.37-release.apk`，aapt2 核对 versionCode 209 / versionName 0.18.37）。
- 真机 ac250e7d 覆盖安装 0.18.36 → 0.18.37：
  - **预热放行**：重新启用无障碍后（服务重连、预热期内）按 Home 再冷启动去哪儿：`wsc com.miui.home ... switch-blocked com.miui.home reason=warmup` → `wcc-switch com.Qunar prev=com.miui.home` → `hot-open com.Qunar` → `hot-close scans=29 hits=0`（0.18.36 同样场景会是 `switch-blocked com.Qunar reason=warmup`，整轮零扫描）。
  - **UC 无文字页取证**：20:31:06 `wcc-switch com.UCMobile prev=com.miui.home` → 多次 `scan ... no-match nodes=2 texts=[]` → `splash-evidence com.UCMobile scan=3` → `hot-close scans=10 hits=0` → `splash-miss com.UCMobile scans=10`（0.18.36 的 run5 同页没有 splash-evidence / splash-miss）。
  - 自动快照 `miss-auto-capture` 本轮未再出现：UC 当天 19:52 已自动抓过一次（24h/App 限频，MissCapture 生效），不是证据没命中。

## 0.18.36 - 2026-12-23 · viewId 匹配只认资源名本体（真机探针 D2 回归修复）

### 需求

- 0.18.35 真机回归（ac250e7d）：开屏探针 16 场景 15 PASS / 1 FAIL——D2（页内卡片右上 `iv_close`，期望 STAY）被点；日志 `HIT「…com.test.splashprobe」120x120 规则=splash-close-viewid(viewId)`。

### 根因

- `SkipRule.viewIdHit` 拿完整 `viewIdResourceName`（`包名:id/条目名`）做 contains。探针包名 `com.test.splashprobe2` 自带 `splash`、`iv_close` 带 `close` → 同时满足 `splash-close-viewid` 的双条件。凡包名含 `splash` / SDK 前缀片段（如 `gdt_`）的 App 都会中招；0.18.24 起潜伏。

### 改法

- `SkipRule.viewIdHit`：先 `vid.substringAfterLast('/')` 只保留条目名，再小写并按原规则匹配 `viewIds` / `viewIdNeeds`（无 `/` 的输入原样）。`ad-skip-viewid` / `ad-sdk-viewid` / `splash-close-viewid` 三条 viewId 规则同时受益。
- `BuiltinRuleLogicTest` +1：`com.test.splashprobe2:id/iv_close` 不中、`…:id/splash_close` 中；`com.gdt.e:id/btn_close` 不中、`…:id/gdt_btn_close` 中；`com.skip.e:id/btn_close` 不中、`…:id/skip_btn` 中。
- 版本 0.18.36 / versionCode 208；README 单测 326→327。

### 验证

- `:app:testDebugUnitTest` **327 条 0 失败**；`:app:lintRelease` No issues found；`:app:assembleRelease` 成功，APK **3,237,672 B**（`dist/daxiaojie-0.18.36-release.apk`），aapt2 核对 versionCode 208 / versionName 0.18.36，apksigner 验签通过。
- 真机 `ac250e7d`（Android 15，干净设备，0.18.35 全新安装 → 覆盖 0.18.36）：
  - 旧探针 `probe2`（`com.test.splashprobe2`，无 SG1）手动按脚本场景口径跑：0.18.35 首次 **15/16**（D2 FAIL）；0.18.36 修复后 **开屏 16/16 PASS**（S1/S2/S3/S4/S6/C1/C2/D1/D3/D4/P7/J1 CLICKED，S5/D2/N3/N5 STAY）、**页内 14/14 STAY**（D1–D4/P1/P3/P5/P7/SD1/U1/B1/N1–N3）。
  - 0.18.35 新日志真机实测出现：`retry-check`、`retry-hold-unknown`、`cooldown`、`retry-skip-not-splash`、`wcc-switch` 兜底开窗、`switch-blocked … reason=prev-unknown`。
  - 另观察到：在桌面刚开无障碍（非开机 180s 内）直接起 App，首条 WSC `prev=null` → `switch-blocked reason=prev-unknown`、不开窗；按一次 Home 后恢复——属 0.18.22「平时重绑不认 prev==null」的已知口径，新日志首次让它可见，未改判据。
  - 未测到真机广告样本（F2 纯图自动快照 / F6 放宽倒计时 / F8 整串 X 需带广告的 App 冷启动再验）。

## 0.18.35 - 2026-12-23 · 日志可维护性补齐：没开窗 / 被闸拦 / 续窗 / user-left 进结论日志 + 诊断翻译 + 原始日志全量

### 需求

- 2026-12-23 晨哥问「没跳过能否通过日志检查维护」；按 0.18.34 检查里列出的盲区补日志与诊断（**不改任何点击 / 匹配判据**）。

### 改法

- 结论日志（`DECISION_PREFIXES`）新增：`switch-blocked `（切 App 被预热 / 上下文未知 / WCC 兜底 60s 限流挡住）、`gate-max `、`gate-cd `、`cooldown `、`match-dup `、`click-dup `、`hot-budget `、`delay-wait `、`delay-timeout `、`retry-check `、`retry-window `、`retry-hold-unknown `、`retry-skip-not-splash `、`retry-skip-plain `、`user-left `。
- 服务侧：
  - `handleEvent` 的 WSC 分支：`freshSwitch=false` 且是「真切 App 被拦」（`warmingUp` 或 `prev=null` 且不在开机窗口）时写结论行 `switch-blocked <pkg> reason=warmup|prev-unknown prev=…`（以前只有 traceV 的 `wsc` 行）。
  - WCC 兜底的 `!gatesPass` 分支不再静默：写 `switch-blocked … reason=warmup|fallback-gap`，同 App 同原因 15 秒最多一条（内容事件密集，`WCC_BLOCK_TRACE_GAP_MS`）。
  - 新增 `blockedTrace(key, now, msg, gapMs=2000)`：`gate-max` / `gate-cd` / `cooldown` / `match-dup` / `click-dup` / `delay-wait` / `delay-timeout` 同键 2 秒最多一条，防热窗口 120ms 扫描刷爆 400 行结论日志。
- `Diagnosis` 新增翻译：`switch-blocked`（3 种 reason）、`wcc-switch`（兜底开窗 / 自证在场判为滞后）、`gate-cd`、`gate-max`、`cooldown`、`match-dup`、`click-dup`、`hot-budget`、`delay-wait`、`delay-timeout`、`retry-check`、`retry-window`、`retry-hold-unknown`、`retry-skip-not-splash`、`retry-skip-plain`、`user-left`、`action-fail`、`match-only`、`ad-evidence`、`no-ad-evidence`、`splash-text-in-app`；`reasonOf` 补 父容器不符 / 可点祖先不像按钮 / 祖先过大且自身不可点 / 屏幕方向与记录不一致 / splash-text-in-app。诊断时间线现在能直接看到「为什么没开窗」「命中后为什么没点」「为什么没续窗」。
- `DiagnosisActivity.showRawLog` 改走 `EngineTrace.exportText()`（滚动 + connect + decision + 内存），在后台线程拼好再弹框；与 README「可复制全部」一致（以前只读内存 400 条 / 最新滚动文件尾 200）。
- 版本 0.18.35 / versionCode 207；README 日志与诊断段同步。

### 新增单测（320 → 326 条）

- `DiagnosisTest` +5：`switch-blocked` 三种原因 + `wcc-switch` 两行；命中被闸 8 类（gate-cd / gate-max / cooldown / match-dup / click-dup / hot-budget / delay-wait / delay-timeout）；续窗 5 行；`user-left` / `action-fail` / `match-only` / `ad-evidence` / `no-ad-evidence` / `splash-text-in-app`；`miss` 的父容器 / 按钮级 / 主界面闸 / 方向翻译。原「噪声行」删掉 `gate-max`（现在算结论）。
- `EngineTraceDecisionTest` +1：15 个新前缀全部进结论日志；`cooldown` / `gate-cd` 从「高频噪音」移入结论口径。

### 验证

- `:app:testDebugUnitTest` **326 条 0 失败**；`:app:lintRelease` No issues found；`:app:assembleRelease` 成功，APK **3,237,648 B**（`dist/daxiaojie-0.18.35-release.apk`），aapt2 核对 versionCode 207 / versionName 0.18.35，apksigner 验签通过。
- 未上真机：本轮只改日志与诊断文案，未动匹配 / 点击判据；真机回归与 0.18.34 清单合并跑。

## 0.18.34 - 2026-12-23 · 开屏覆盖检查修复（F1–F11）：跨轮清页面名 / 纯图开屏进漏跳闭环 / 关键字复核与缓存 / 文档同步

### 需求

- 2026-12-23 晨哥要求修复 0.18.33 覆盖检查发现的 11 项问题（报告见 `G:\teleagent工作区\大小姐开屏识别检查_2026-12-23\`）。

### 改法

- **F1（P1）lastActivityClass 跨轮残留**：`onAppSwitched` 增加清 `lastActivityClass` / `stateActivity`（WSC freshSwitch 与 WCC 兜底共用；WSC 随后照常按 `realCn` 写回）。首条 WSC 无真实类名时不再沿用上一轮 Activity，页面限定规则按「不知道在哪个页面就不动」。
- **F2（P1）纯图开屏不触发漏跳自动快照**：`NodeGates.fullScreenMedia`（图片 / 视频 / `*Splash*` 类名 + ≥50% 屏面积）；服务新增 `anyWindowHasImageSplashEvidence` / `treeHasFullScreenMedia`（≤`IMAGE_SPLASH_MAX_NODES`=200，要求窗口非主界面、同包最多 2 个其它窗口）；`scanAndAct` 的 `splash-evidence` 改为「广告证据 or 纯图开屏证据」。只用于回执 / 自动快照取证，不参与点击。代价：品牌页全屏图也算证据 → 每 App 24h 最多 1 次自动快照（沿用 MissCapture 限频）。
- **F3（P2）内置开关关掉把手输关键字也免复核**：新增 `BuiltinRules.scannerVerifyAllowed(ruleId, builtinEnabled)`，`findBuiltinTarget` 改用它——开关关闭时只短路内置规则族，`kw` / 旧 `kw:` 照常复核。
- **F4（P2）AD_WORDS 英文长词永不命中**：广告词表挪进 `BuiltinRules.AD_TEXT_WORDS` + `BuiltinRules.adTextHint`（按词长 +8 放宽；旧统一 `t.length<=6` 把 sponsored 9 字、advertisement 13 字卡死）；`treeHasAdEvidence` 改调用，删服务里的 `AD_WORDS`。
- **F5（P2）文档漂移**：README 手输关键字行改「全局」、作用域句改为「快照规则按 App；手输关键字全 App 开屏」、X 符号行补「整串 X」、单测数 314→320；design.md §2 手输关键字注 0.18.32 全局；docs/TODO-0.18.26.md 词表变体项标部分完成。
- **F6（P2）倒计时数字规则窄**：countdown-regex / countdown-num 认全角数字；countdown-num `zone` 从右 40% 起放宽到顶部整幅 45%（仍要求邻近跳过 / 关闭文案 + 主界面闸）；neighborHints 补 `close`、`건너뛰기`。
- **F7（P2）主界面闸误伤面**：不放松；按「宁可漏跳」维持判定（F1 修复后真实开屏类 Activity 仍可翻案）。
- **F8（P3）ASCII X 与关闭词**：新内置规则 `splash-close-letter-x`（regex `^\s*[xXｘＸ]\s*$`，maxTextLength 4）；`CornerGate.RULE_CLOSE_LETTER_X` 归入 `closeNeedsEvidence`（贴角须广告证据）；`BuiltinRules.ids` 8→9。复核 `Tap to close` 已被 `close` 的 endsWith 覆盖，未另加。
- **F9（P3）续窗类名词表**：`RetryWindow.SPLASH_ACT_HINTS` 补 `loading`、`interstitial`（`start` 已含 startup）。
- **F10（P3）词表扫描器按 pkg 重建**：`keywordScannerFor()` 去 pkg 参数与缓存键里的 pkg、删 `kwPkg`；手输关键字规则 id 改常量 `kw`（`BuiltinRules.KEYWORD_RULE_ID`，兼容旧 `kw:` 判断），规则闸仍按 `$pkg|kw` 分 App 记账 / 冷却。
- **F11（P3）证据遍历上限**：`AD_EVIDENCE_MAX_NODES` 400→800，证据遍历子节点 20→64（与 NodeScanner 对齐）。
- 版本 0.18.34 / versionCode 206。

### 新增单测（314 → 320 条）

- `BuiltinRuleLogicTest` +4：ASCII 单字母 X 整串正则；倒计时全角数字 + 邻词 + zone 非空（RectF 在 JVM 单测是空实现，不钉字段值）；`adTextHint` 词长放宽；`scannerVerifyAllowed`。内置规则 id 集合 8→9。
- `NodeGatesTest` +2：`fullScreenMedia` 正例（整屏 ImageView / 3/4 屏 SplashImageView / SurfaceView / 正好 50% VideoView）与负例（少 1 像素、25% 面积、TextView、非法类名 / 尺寸）。
- `CornerGateTest`：`splash-close-letter-x` 的贴角断言并入关闭 / X 两测试；`isSplashTextRuleId` 补第六种。
- `RetryWindowTest`：`LoadingActivity` / `InterstitialAdActivity` 放行。

### 验证

- `:app:testDebugUnitTest` **320 条 0 失败**；`:app:lintRelease` No issues found；`:app:assembleRelease` 成功，APK **3,234,644 B**（`dist/daxiaojie-0.18.34-release.apk`），aapt2 核对 versionCode 206 / versionName 0.18.34，apksigner 验签通过。
- 未上真机：F1 跨轮类名清理、F2 纯图开屏证据、F6 放宽倒计时 zone、F8 整串 X 四条需设备回归。

## 0.18.33 - 2026-12-23 · 开屏识别完善（审视后第一批：命中树取证 / 前置倒计时 / 续窗凭据 / 其它窗口证据）

### 需求

- 2026-12-23 晨哥要求重新审视项目，先把开屏识别自动跳过做完善。

### 改法

- `SkipAccessibilityService.scanAndAct`：
  - 广告证据改在命中所在的树 `hitRoot` 上算（原 `hitRoot` 只赋值未使用，同包其它窗口命中时 `hasAdEvidence(root, …)` 仍用主窗口树 → 贴角例外 / `userfree:` 闸 / 弱证据记号算错）；`userfree:` 节点数闸与 `dumpTree` 同步改用 `hitRoot`。
  - no-hit 的页面级广告迹象改调新 `anyWindowHasAdEvidence(pkg, root)`：主窗口没看到时再看 ≤`MAX_EXTRA_WINDOWS` 个同包窗口（百度 mobads 这类跳过钮在独立窗口、主窗口只有 1 个节点的开屏，原先永远判「没广告」，漏跳回执与自动快照都不触发）。
- `core/NodeScanner.kt`：内置通用词（strictText）的首尾判定抽成顶层纯函数 `strictKeywordHit(text, kw)`；额外放行「前置倒计时」写法——`5s 跳过广告`、`3秒后跳过广告`、`3秒后关闭广告`、`5s skip ad`（前缀只认 1~2 位数字（含全角）+ 可选 秒/s + 可选 后/之後 + 可选分隔符；`3步教你跳过广告`、`2026跳过广告`、`100s 跳过广告` 仍拒）。关键字首尾约束、长度 / 面积 / 位置 / 主界面闸一个未动。
- `core/RetryWindow.kt`：新增 `RetryDecision.UNKNOWN_PAGE`——WSC 没带可用 Activity 类名（空 / `android.widget.FrameLayout` / `androidx.*` / `com.android.internal.*`）时不再按 `NOT_SPLASH` 删掉续窗凭据（`lastHitAt/lastHitAct`），凭据保留到下一次带类名的 WSC 再判；服务侧记 `retry-hold-unknown`。
- `core/SplashAccounting.usableAct`：补 `androidx.*` 与 `com.android.internal.*` 不算可用页面名（原先只排 `android.` / `java.`，`androidx.recyclerview.widget.RecyclerView` 会被当成 Activity 名）。
- 版本 0.18.33 / versionCode 205。

### 新增单测（308 → 314 条）

- 新 `core/StrictKeywordHitTest`（5）：首尾命中照旧 / 前置倒计时放行 / 放行仍要求关键字命中 / 正文夹带仍拒 / 非计时数字不放行。
- `core/RetryWindowTest`（原 1 条改为 2 条，共 +1）：无可用类名 → `UNKNOWN_PAGE`（空 / FrameLayout / RecyclerView）；控件类名之后真正的开屏类名到了照样 `REOPEN`。
- `core/SplashAccountingTest`：`usableAct` 补 `androidx.*` / `com.android.internal.*` 断言。

### 验证

- 单测 **314 条 0 失败**（`gradlew :app:testDebugUnitTest`）；`lintRelease` No issues found；`assembleRelease` 成功，APK **3,233,420 B**（`dist\daxiaojie-0.18.33-release.apk`）。
- 未上真机：本轮为代码审视 + 纯逻辑单测 + 构建；开屏链路真机验收（多窗口 Ad / 前置倒计时文案 / 控件类名 WSC 续窗）待设备可用时用探针复跑。

## 0.18.32 - 2026-12-20 · 开屏关键字一律全局（所有 App 生效），不再按 App 分

### 需求

- 用户 2026-12-20 明确：开屏内置词 / 用户添加的关键词应该对**所有 App** 生效，而不是单独设置；
  只有页内规则（快照建的节点/路径/像素规则）才是单独针对 App。

### 改法

- `db/KeywordStore.kt`：
  - 新 `activeWords(context)`：返回**全部启用**条目合并后的命中词/排除词（不再按 `app` 过滤）；
    `forApp(context, pkg)` 保留为兼容入口，内部转调 `activeWords`（与 App 无关）。
  - `read(context)`：旧数据里按 App 存的词表在读取时归一成全局（`app="*"`、`appLabel="所有 App 的开屏"`）并写回；
    之后 `add()` 的合并自然落在同一份全局词表上。
  - 新常量 `ALL_APPS_LABEL = "所有 App 的开屏"`。
- `ui/RulesActivity.kt`：
  - 「+ 添加」不再先选「关键字作用对象」（删除 `showPickAppForKeyword()`），直接弹填词框
    （标题「开屏关键字（所有 App 生效）」），保存时 `app=GLOBAL_APP`；
  - 关键字列表标题行统一显示 `KeywordStore.ALL_APPS_LABEL`；删除确认文案改「删除这份开屏关键字词表？」。
- `SkipAccessibilityService.keywordScannerFor`：取词改调 `KeywordStore.activeWords(this)`。
- strings：`rules_keywords_desc` 改为「对所有 App 的开屏生效……（页内规则才按 App 区分）」。
- 版本 0.18.32 / versionCode 204。

### 新增单测（306 → 308 条）

- `db/KeywordRuleTest`（2）：全局词表 `isGlobal`（`app == "*"`）、`desc` 命中/排除拼接。

### 验证

- 单测 **308 条 0 失败**；`lintRelease` No issues found；APK **3,233,340 B**（`dist\daxiaojie-0.18.32-release.apk`；0.18.31 已入回收站）。
- 真机 `ac250e7d`：0.18.32/204 覆盖安装成功；安装后无障碍被系统清掉（acc=0），已用
  `settings put secure enabled_accessibility_services …` 重新打开并确认绑定（bound=1），竖屏锁定 0/0；
  MainActivity 正常打开。规则页新文案的真机 dump 未走完（点击脚本没点到 tab），以单测 + 编译为准。

## 0.18.31 - 2026-12-20 · 规则限定 App 版本（0.18.26 待办 P2 最后一项，对照 GKD versionCode/versionName matcher）

### 需求

- 0.18.26 待办 P2 其它：App 改版换了控件后，旧规则可能在新版失配甚至点错；给它限定版本区间，
  版本一变规则自动停用（宁可漏跳，不可误点）。GKD 用 versionCode / versionName matcher 做这件事。

### 改法

- 新 `core/VersionGate.kt`（纯函数，JVM 可测）：`allows(versionCode, versionName, minVersionCode, maxVersionCode, versionNamePrefix)`
  （区间含端点；前缀空 = 不限；versionName 为 null 且设了前缀 → 不放行）；`constrained(...)` 快路径（三个都没填 → 不查包）。
- `SkipAppRule` 新增 `minVersionCode` / `maxVersionCode` / `versionNamePrefix`（默认 0 / 0 / null = 不限版本；
  JSON 读写、`versionNamePrefix` 进导入字段长度闸、`sameMatcherOf` 比较）。
- `RuleStore.versionAllows(context, rule)`：三个都没填 → true（不查包）；填了但读不到已装版本 → false；
  在 `forApp` / `nodeRulesAsScannerRules` / `pixelRules` / `pathRules` 四处过滤里都加上。
- 版本 0.18.31 / versionCode 203。

### 新增单测（302 → 306 条）

- `core/VersionGateTest`（4）：都不填对所有版本生效；versionCode 区间含端点；只填下限/上限；versionName 前缀与空值。

### 验证

- 单测 **306 条 0 失败**；`lintRelease` No issues found；APK **3,233,536 B**（`dist\daxiaojie-0.18.31-release.apk`；0.18.30 已入回收站）。
- 真机 `ac250e7d`：0.18.31/203 覆盖安装成功（无障碍保持开启，竖屏锁定 0/0）；默认不填字段 → 不改变任何现有规则行为（单测覆盖）。
- 未做：版本限定没有 UI，只走规则 JSON；`词表扩充`仍待真实漏跳样本。

## 0.18.30 - 2026-12-20 · 开屏漏跳现场自动快照（0.18.26 待办 P2，闭环缩成 0 步）

### 需求

- 0.18.26 待办 P2：0.18.25 的闭环是「漏跳回执 → 首页提示 → 用户点按钮 → 下次开屏自动抓一张」；
  现在 `splash-evidence`（有广告迹象、0 命中）成立时，窗口内直接自动抓一张（每 App 24h 最多 1 次），
  首页提示随之变成「已自动抓一张快照」。配合 0.18.28 规则预演：漏跳 → 自动快照 → 点选建规则 → 预演 → 保存。

### 改法

- 新 `core/MissCapture.kt`（纯函数）：`allow(lastAt, now)` 同一 App 24h 内最多 1 次；时钟倒挂按允许。
- `EnginePrefs`：`missCaptureAllowed` / `markMissCapture`（按包名记时间 + 记最近一次包/时间）/
  `missAutoCaptured(pkg, missAt)`（自动抓发生在回执前 ≤10 秒才算同一次）。
- `SkipAccessibilityService.scanAndAct`：`treeHasAdEvidence` 首次成立（写 `splash-evidence`）后调
  `maybeMissAutoCapture(pkg)` → 记 `miss-auto-capture`、`snapshotCapture.takeSnapshot()`、Toast；
  有 24h 限频、`hotHitCount>0` 不抓。
- `MainActivity.refreshSplashMiss`：那一次漏跳已自动抓过 → 标题用「上次「XX」开屏没跳过，已自动抓一张快照」。
- `EngineTrace.DECISION_PREFIXES` + `Diagnosis`：`miss-auto-capture` 进结论日志并翻译。
- 版本 0.18.30 / versionCode 202。

### 新增单测（298 → 302 条）

- `core/MissCaptureTest`（4）：没抓过允许；24h 内不再抓；满 24h 重新允许；时钟倒挂按允许。
- `EngineTraceDecisionTest` / `DiagnosisTest` 各补一条 `miss-auto-capture` 断言。

### 验证

- 单测 **302 条 0 失败**；`lintRelease` No issues found；APK **3,232,680 B**（`dist\daxiaojie-0.18.30-release.apk`；0.18.29 已入回收站）。
- 真机 `ac250e7d`（0.18.30/202 覆盖安装，无障碍保持开启，竖屏锁定 0/0），探针 `E1`（只有「广告」字样、无跳过钮）：
  - 第一次：`hot-open com.test.splashprobe act=SceneActivity` → `splash-evidence … scan=3` →
    `miss-auto-capture com.test.splashprobe` → `snapshot saved …/snapshots/1797750332654_com.test.splashprobe nodes=3 1220x2712`
    → `hot-close … scans=29 hits=0` → `splash-miss … scans=29`；
  - 第二次（同一 App 24h 内）：`splash-evidence` 仍记，`miss-auto-capture` 计数 0（限频生效）。
  - 首页提示条实机 dump 显示「上次「SplashProbe」开屏没跳过」+「下次开屏自动抓快照」——因为第二次跑把回执刷成了
    「未自动抓」的那次；「已自动抓一张快照」变体未在真机目视（代码路径与 10 秒判定为单测/走查覆盖）。

## 0.18.29 - 2026-12-20 · 时序闸门 matchDelay / matchTime（0.18.26 待办 P1，默认 0 不改现状）

### 需求

- 0.18.26 待办 P1（对照 GKD 的 matchDelay / matchTime）：现在命中即点，页面转场动画里闪过的
  文字/数字也可能被瞬时命中。GKD 用 matchDelay 等界面稳定、matchTime 给匹配状态设有效期。

### 改法

- 新 `core/MatchTiming.kt`（纯函数，JVM 可测）：
  - `enabled(delayMs, matchTimeMs)`：两者都 0 不启用（引擎直接跳过本闸，行为与旧版一致）；
  - `decide(elapsed, delayMs, matchTimeMs)` → `Click` / `Wait`（没等够 delay）/ `Timeout`（超 matchTime 或时钟倒挂）；
  - `clampDelay` 0..3000ms、`clampTime` 0..10000ms（外部 JSON 脏值夹取）。
- `SkipRule` / `SkipAppRule` 各加 `matchDelayMs` / `matchTimeMs`（默认 0；
  用户规则 JSON 读写 + `sameMatcherOf` 比较；`nodeRulesAsScannerRules` 透传；快照建规则不写）。
- `SkipAccessibilityService.scanAndAct`：过 `gate(...)` 之后，若规则启用了时序闸 →
  以 `规则闸键|矩形键` 记「第一次看到的时刻」；`Wait` → 记 `delay-wait` 不点，
  `Timeout` → 清状态记 `delay-timeout`，`Click` → 清状态照常点；
  `onAppSwitched` / `onPageChanged` 清空 `matchFirstSeen`。
- 版本 0.18.29 / versionCode 201。

### 新增单测（292 → 298 条）

- `core/MatchTimingTest`（6）：两个 0 不启用；没等够 delay 先等、够了才点；超 matchTime 作废
  （含只有 matchTime 的情形）；时钟倒挂按超时；delay 0 立刻可点；脏值夹取。

### 验证

- 单测 **298 条 0 失败**；`lintRelease` No issues found；APK **3,230,364 B**（`dist\daxiaojie-0.18.29-release.apk`；0.18.28 已入回收站）。
- 真机 `ac250e7d`（0.18.29/201 覆盖安装，无障碍保持开启，竖屏锁定 0/0）：
  - `probe-regression -Mode splash -Scenes S1,S5` 全过（默认 0 不改变行为）；
  - `SG1` 首跑 STAY、复跑 PASS（`splash-act-allow … SplashGateActivity → hot-hit → verified「关闭」`）——
    SG1 依赖的「Activity 类名取证」在 MIUI 上仍偶发缺失（0.18.26 已知限制），回归有波动，记在案。

## 0.18.28 - 2026-12-20 · 快照审查「规则 → 命中节点」预演（0.18.26 待办 P1）

### 需求

- 0.18.26 待办 P1（对照 GKD inspect 的「选择器 → 实时高亮命中节点」）：现在快照建规则只有
  「这一帧命中 N 个节点」的粗计数，看不到这条规则在快照树上**谁能过闸、会被哪道闸拒、预计点哪**。

### 改法

- 新 `core/RulePreview.kt`（纯函数，JVM 可测；**只做展示，不参与线上决策**）：
  - 输入快照节点列表（Snap：idx/cls/text/desc/vid/clickable/矩形）+ 规则条件（viewId / textContains / zone）；
  - 与线上同一份闸门：`textLenLimit(24, byText, hitLen, 8)`、负向词（教程/引导/新手/tutorial/guide/…）、
    `NodeGates.areaAllowed(…, 0.12f)`、`NodeGates.inCenterRegion`（zone 为空且非 viewId 命中时）、
    zone 容差 8%W/12%H 且相交 ≥ 较小者 25%（与 NodeScanner.zoneHit 同参数）；
  - 输出 `Verdict(node, ok, reason)` 列表 + `hitCount` + 单一命中时的 `targetCenter`（预计点击点）；
  - 局限写明：快照没有祖先关系，「找可点祖先」那一步近似不了，用节点自己的框算。
- `ui/SnapshotDetailActivity.preview()`：viewId 分支与 textContains 分支末尾追加预演结果——
  「预演：能过闸 N 个，会被拒 M 个」+ 逐节点 `#idx 类名「文字」✓ 会点它（预计点 (x, y)）」/
  `✗ 原因`（最多列 5 个）；只提示不拦保存。
- 版本 0.18.28 / versionCode 200。

### 新增单测（284 → 292 条）

- `core/RulePreviewTest`（8）：右上角小按钮过闸并给出预计点击点；屏幕中央同名文字被中央区闸拒；
  超长文本 / 面积过大 / 负向词分别被拒且有原因；viewId 命中不吃中央区闸；zone 容差边界；
  多命中不给单一预计点；空条件无候选；describe ✓/✗ 两种行。

### 验证

- 单测 **292 条 0 失败**；`lintRelease` No issues found；APK **3,227,604 B**（`dist\daxiaojie-0.18.28-release.apk`；0.18.27 已入回收站）。
- 真机 `ac250e7d`（0.18.28/200 覆盖安装成功、无障碍保持开启、MainActivity 正常打开）；预演 UI 文本只在单测覆盖，未做真机点选走查。

## 0.18.27 - 2026-12-20 · 开屏作用域/漏跳回执补进结论日志 + 诊断翻译（0.18.26 待办 P1 低成本项）

### 需求

- 0.18.26 待办 P1（低成本）：`splash-evidence`（0.18.25）、`splash-miss`（0.18.25）、`splash-act-allow`（0.18.26）、
  `splash-extend` / `splash-window`（0.18.23）此前只走 logcat（`traceV` 还抽签），没进
  `EngineTrace.DECISION_PREFIXES`，`Diagnosis` 也没翻译——手机没电脑时在诊断页看不到。
- 顺带修探针回归 SG1 的随机 STAY（见下「已知限制」）。

### 改法

- `EngineTrace.DECISION_PREFIXES` 增补：`splash-act-allow ` / `splash-evidence ` / `splash-miss ` / `splash-extend ` / `splash-window `。
- `Diagnosis.kt` 新增 4 条正则与翻译：
  - `splash-evidence <pkg> scan=N` → 「XX 开屏页像有广告」（INFO）
  - `splash-miss <pkg> scans=N` → 「XX 开屏没跳过」（WARN）
  - `splash-extend <pkg> cls=C +Nms` → 「XX 开屏页晚到，多留了一会儿」（INFO）
  - `splash-act-allow <pkg> act=A 规则=R …` → 「XX 开屏类页面放行了文本规则」（INFO）
  - `splash-window` 只进原始日志、不进时间线（太频繁）。
- `tools/regression/probe-regression.ps1` SG1：先 `SceneActivity`（scene=S5），300ms 后再起 `SplashGateActivity`
  ——MIUI 冷启动第一个窗口的 WSC className 常是 `android.widget.FrameLayout`，同 App 内切 Activity 才带
  Activity 类名（activity 前缀作用域的取证来源）→ SG1 稳定 PASS。
- 版本 0.18.27 / versionCode 199。

### 新增单测（282 → 284 条）

- `EngineTraceDecisionTest`「开屏 Activity 作用域与漏跳回执行进结论日志」；`DiagnosisTest`「开屏漏跳回执与作用域行能翻译」。

### 验证

- 单测 **284 条 0 失败**；`lintRelease` No issues found；APK **3,223,116 B**（`dist\daxiaojie-0.18.27-release.apk`；0.18.26 已入回收站）。
- 真机 `ac250e7d`（0.18.27/199 覆盖安装，无障碍保持开启）：
  - `probe-regression.ps1 -Mode splash -Scenes SG1,N5` → **SG1 PASS(CLICKED)、N5 PASS(STAY)**；
  - 诊断页实机 dump 出现：「SplashProbe 开屏类页面放行了文本规则 / 当前 Activity「SplashGateActivity」像开屏页…」
    「SplashProbe 开屏页晚到，多留了一会儿」「SplashProbe 看了一圈，没找到跳过按钮」。
- **已知限制（0.18.26 遗留，记录在案）**：开屏类 Activity 的取证依赖 `lastActivityClass`（WSC 的 className 且不是系统控件类）；
  MIUI 冷启动第一个窗口常报 `android.widget.FrameLayout`，这时 activity 前缀作用域不生效、回落到原拒绝（不会误点）；
  真实 App 在 splash → welcome 之类 Activity 切换后会带类名。

## 0.18.26 - 2026-12-20 · 开屏 Activity 前缀作用域（activityIds / excludeActivityIds，对照 GKD）

### 需求

- 0.18.26 待办 P0（`docs/TODO-0.18.26.md`，对照 `gkd-kit/gkd` 的 `AppRule.matchActivity`）。
- 现状：开屏判定靠「4s 热窗口 + `inAppPage` 主界面启发式 + 贴角例外」；页面像主界面时，
  开屏类 Activity（Splash / Launch / Loading / Startup）里的「关闭 / 跳过」文本命中被
  `splash-text-in-app` 一律拒掉 → 开屏漏跳。
- 用户规则只记了快照那一个 activity 全名，换一个同前缀的开屏 Activity 就不生效。

### 改法

- 新 `core/ActivityScope.kt`（纯函数，JVM 可测）：
  - `matches(activity, prefixes, excludes)`：排除优先；两边都空 = 不限页面；有约束而 activity 未知 → 不匹配；
  - `hit(activity, prefix)`：完整前缀 `startsWith`（GKD 口径）+ 兼容旧的后缀短名写法（`SplashActivity` / `.SplashActivity`）；
  - `effectivePrefixes(activity, activityPrefixes)`：前缀列表为空时退回旧单个 `activity` 值；
  - `isSplashLike(activity)` = `SplashExtend.looksSplashLike`（splash/launch/loading/startup，故意不含 welcome）。
- `SkipAccessibilityService.scanAndAct`：主窗口与同包其它窗口两条分支，
  原本会被 `inAppPage` 拒的文本命中，若当前 `lastActivityClass[pkg]` 是开屏类 Activity
  → 用 Activity 级证据翻案并记 `splash-act-allow`；非开屏类 Activity 维持原拒绝。
  只对「原本就会被 inAppPage 拒」的命中生效，长度/面积/中央区/排除词/贴角例外规则不动。
- 用户规则 `SkipAppRule` 新增 `activityPrefixes` + `excludeActivityPrefixes`（JSON 读写；
  导入侧逐条闸：空串/超长 >200/超量 >8 丢弃）；`RuleStore.activityMatches(rule, current)` 新判定，
  旧 `activityMatches(String?, String?)` 保留并收敛到 `ActivityScope.hit`；
  `nodeRulesAsScannerRules` 的 `userfree:` 标记同时看两个新字段；`sameMatcherOf` 并把新字段列入比较；
  快照建节点规则时 `activityPrefixes = [meta.activity]`（与 activity 同值）；`RulesActivity` 的「本页面 / 整个 App」判定同步。
- 探针 `SplashProbe` 新增 `SplashGateActivity`（类名含 Splash + ScrollView 45 项列表 + 右上「关闭」，无广告证据）
  与回归场景 `SG1`（期望 CLICKED）；`N5` 登记为期望 STAY（主界面闸负样本）。
- 版本 0.18.26 / versionCode 198。

### 新增单测（273 → 282 条）

- `core/ActivityScopeTest`（9）：双空不限；完整前缀 startsWith；排除优先；只写排除；旧短名后缀语义；
  前缀空退回旧 activity；开屏类词根（含 welcome 不算）；规则级多前缀；规则级排除与旧单值规则兼容。

### 验证

- 单测 **282 条 0 失败**；`lintRelease` No issues found；APK **3,222,156 B**（`dist\daxiaojie-0.18.26-release.apk`；0.18.25 已入回收站）。
- 真机 `ac250e7d`（0.18.26/198 覆盖安装，无障碍保持开启，竖屏锁定 0/0）：
  - `probe-regression.ps1 -Mode splash -Scenes SG1,N5,S1,S5` → **SG1 PASS(CLICKED)**、N5 PASS(STAY)、S1 PASS、S5 PASS；
    `-Mode all -Scenes D1` → splash D1 PASS / page D1 PASS；`-Scenes N5` 单独 PASS；
  - SG1 日志：`splash-act-allow com.test.splashprobe act=SplashGateActivity 规则=splash-close-text 开屏类 Activity，主界面闸放行`
    → `hot-hit … 225ms 规则=splash-close-text` → `verified com.test.splashprobe 「关闭」 (attempts=0)`；
  - N5 日志：`splash-text-in-app … 规则=splash-common-text 页面像主界面，不点` → STAY（Activity 非开屏类，仍拒）。

## 0.18.25 - 2026-12-19 · 开屏漏跳回执：没跳过 → 首页提示 → 一键安排下次自动抓快照

### 需求

- 继续开屏识别精度路线：0.18.24 之后补「首次没跳成 → App 内提示建规则」的半自动闭环。
- 现状缺口：开屏窗口里有广告迹象却没命中时，日志里只有 `hot-close ... hits=0`；用户完全不知道刚才漏了一次，
  更不会想到去抓快照建规则——「没跳成 → 抓不到 → 建不了规则」这一段是断的。

### 改法

- 新 `core/MissHint.kt`（纯函数，JVM 可测）：
  - `shouldRecord(hits, scans, adEvidence)`：一次没命中 + 扫够 `MIN_SCANS=3` 轮 + 页面有广告迹象，三条同时成立才记回执；
  - `isFresh(now, at)`：回执有效期 `KEEP_MS=24h`（时间戳为 0 / 倒挂 / 超时都不显示）；
  - `shouldCheckEvidence(scanIndex)`：每 `EVIDENCE_CHECK_EVERY=3` 轮扫描查一次证据，不每轮全树扫。
- `SkipAccessibilityService`：
  - `hasAdEvidence(root, hit)` 拆出 `treeHasAdEvidence(root)`（整树判据单一来源，命中核验与漏跳取证共用）；
  - 开屏窗口内 `hit == null` 分支：`splash && isHot && !hotAdEvidence && MissHint.shouldCheckEvidence(hotScanCount)` 时查一次
    `treeHasAdEvidence(root)`，有则 `hotAdEvidence = true` 并记 `splash-evidence`；
  - `enterHotWindow` 重置 `hotAdEvidence`；`exitHotWindow` 里 `MissHint.shouldRecord(...)` 成立 →
    `EnginePrefs.recordSplashMiss(this, pkg)` + 日志 `splash-miss <pkg> scans=N`。
  - 只读不改判定：证据检查不参与任何点击，原有命中 / 点击 / 核验路径零改动。
- `util/EnginePrefs.kt`：`recordSplashMiss` / `splashMiss` / `clearSplashMiss`（只留最近一次）。
- `ui/MainActivity.kt` + `activity_main.xml` + `strings.xml`：首页新增提示条（`splash_miss_banner`）：
  「上次「XX」开屏没跳过」+ 一键「下次开屏自动抓快照」→ `EnginePrefs.armCapture(pkg)`（复用已有 pending-capture 链路）并清回执。
- 探针 `SplashProbe` 新增场景 `E1`（只有「广告」字样、没有任何可点的跳过/关闭按钮）。
- 版本 0.18.25 / versionCode 197。

### 新增单测（267 → 273 条）

- `core/MissHintTest`（6）：三条记录条件分别缺一不可；有效期边界（0 / 刚好到期 / 倒挂）；证据检查节拍；常量 > 0。

### 验证

- 单测 **273 条 0 失败**；`lintRelease` No issues found；APK **3,221,052 B**（`dist\daxiaojie-0.18.25-release.apk`；0.18.24 已入回收站）。
- 真机 `ac250e7d`（0.18.25/197 覆盖安装；安装后无障碍保持开启）端到端：
  - `am start com.test.splashprobe/.SceneActivity --es scene E1` → `hot-open` → `splash-evidence … scan=3`
    → `hot-close … scans=31 hits=0` → `splash-miss … scans=31`；
  - 打开大小姐（uiautomator dump）：首页出现「上次「SplashProbe」开屏没跳过」+「下次开屏自动抓快照」按钮；
  - 真机点按钮 → 再 dump 提示条消失；随后重开探针 E1：`hot-open` → `auto-capture com.test.splashprobe`
    → `snapshot saved …/snapshots/1797653034553_com.test.splashprobe nodes=3 1220x2712`；
  - 端到端链路「漏跳 → 提示 → 点按钮 → 下次开屏自动抓 → 快照落盘」全部走通。

## 0.18.24 - 2026-12-19 · 贴角例外放宽（要有广告证据）+ 内置开屏关闭钮 viewId

### 需求

- 继续 0.18.24：「贴角例外放宽 / 内置 viewId」（路线图第 3 步）。

### 改法

- **贴角例外放宽（有证据才放）**：新 `core/CornerGate.kt`（纯函数，JVM 可测）：
  - `alwaysAllowed(id)` = `splash-common-text` / `splash-countdown*`（贴角无条件享主界面闸例外，0.18.11 京东实测）；
  - `closeNeedsEvidence(id)` = `splash-close-text` / `splash-close-symbol`；
  - `isSplashTextRuleId(id)` = 两者并集（四族开屏文本规则仍要过主界面闸）；
  - `cornerAllowed(id, hasAdEvidence)` = `alwaysAllowed(id) || (closeNeedsEvidence(id) && hasAdEvidence)`。
  - `SkipAccessibilityService`：`isSplashTextRule` 改调 `CornerGate.isSplashTextRuleId`；
    `cornerExceptionAllowed(id, root, hit)` 改为：关闭词/X 符号贴角时还要 `hasAdEvidence(root, hit)`
    （SDK 前缀 viewId / 「广告」「推广」等短文案 / 倒计时数字配跳过类文案）才放行；
    没广告证据的首页角落「关闭 / ×」仍被拒（0.18.13 防线保留）。
- **内置开屏关闭钮 viewId**（`core/SkipRule.kt` 新内置规则 `splash-close-viewid`）：
  - `viewIds = ["splash"]` + `viewIdNeeds = ["close","dismiss","skip","cancel","关闭","跳过"]` 双条件（id 同时含 splash 与关闭语义）；
  - 覆盖 App 自己命名的开屏关闭钮（`splash_close` / `splashAdClose` / `splash_skip_btn`）——按钮是纯图、无文字无 desc 时文本规则够不着；
  - viewId 规则不走主界面闸（名字本身是强证据），与 `ad-skip-viewid` / `ad-sdk-viewid` 互补；
  - `BuiltinRules.ids` 增补新 id（核验依赖这份集合）。
- 版本 0.18.24 / versionCode 196。

### 新增单测（261 → 267 条）

- `core/CornerGateTest`（5）：跳过/倒计时贴角无条件放行；关闭词/X 无证据仍拒；有证据放行；未知 id 不放行；
  五族文本规则过闸、viewId 规则不过闸。
- `core/BuiltinRuleLogicTest`：`splash-close-viewid` 命中 `splash_close` / `splashAdClose` / `splash_skip_btn` /
  `splash_dialog_dismiss`，不命中 `splash_ad_download` / `splash_loading` / `close_btn` / `main_splash_banner`；`ids` 集合加入新 id。

### 验证

- 单测 **267 条 0 失败**；`lintRelease` No issues found；APK **3,217,568 B**（`dist\daxiaojie-0.18.24-release.apk`；0.18.23 已入回收站）。
- 真机 `ac250e7d`（0.18.24/196 覆盖安装）：
  - 探针回归 `-Mode splash -Scenes S1,S5,D1,P7,C1` → **5/5 PASS**（S1/D1/P7/C1 CLICKED，S5 STAY）；
  - 迅雷冷启动：`splash-extend … LaunchActivity +786ms` → `hot-hit … 3230ms 规则=splash-common-text` → `verified 「跳过 5」(attempts=1)`（窗口自适应 + 原有文本命中未受影响）；
  - 新 viewId 规则与贴角证据闸本轮没有真机广告样本，由单测 + 代码走查覆盖。

## 0.18.23 - 2026-12-19 · 开屏窗口自适应：品牌页先出、广告晚到也能等到（4s → 最长 8s）

### 需求

- 2026-12-19 基线（报告 §47）：42 轮冷启动里迅雷 3/3 命中，但 `hot-hit` 落在 3.18s / 3.66s——
  4 秒窗口只剩 0.3–0.8s 余量；广告/加载慢一点就漏。

### 改法

- 新 `core/SplashExtend.kt`（纯函数，可 JVM 单测）：
  - `looksSplashLike(cls)`：简单类名小写包含 `splash` / `launch` / `loading` / `startup` 之一
    （**不含 `welcome`**——淘宝 `WelcomeActivity` 就是主界面 Activity）；
  - `shouldExtend(cls, now, windowStart, originalSwitchAt, windowMs)`：必须在当前窗口内
    （`now - windowStart <= windowMs`）、总时长 `now - originalSwitchAt <= MAX_TOTAL_MS(8000)`；
  - `EXTRA_SCAN_BUDGET = 40`。
- `SkipAccessibilityService`：
  - 新 `splashSwitchAt`（本轮最初切入时刻；freshSwitch / wcc-switch / 续窗 REOPEN 三处与 `lastStateChangeAt` 同步写）；
  - 新 `hotScanBudget`（默认 `HOT_MAX_SCANS=40`；顺延时 `maxOf(hotScanBudget, hotScanCount + 40)`）；
    `scanAndAct` / 同包额外窗口 / `scheduleActiveScan` 三处预算检查改读它；
  - 同包 WSC（非 freshSwitch）在 `maybeReopenAfterHit` 之后调 `maybeExtendSplashWindow(ep, realCn)`：
    热窗口还开着（`hotPkg==pkg`、未被点掉）且 `SplashExtend.shouldExtend` 通过 →
    `lastStateChangeAt[ep]=now`、`hotUntil=now+4000`、补扫描预算，日志 `splash-extend $pkg cls=… +Nms`；
  - 闸门一个没松：主界面闸、危险词一票否决、贴角例外、冷却、核验全部照旧。
- 版本 0.18.23 / versionCode 195。

### 新增单测（256 → 261 条）

- `core/SplashExtendTest`（5）：像开屏类名才认（Welcome / FrameLayout 不算）；窗口内总时长未超才延；
  过期窗口不延（4000 边界）；8 秒封顶；非法时间/非开屏类名不延。

### 验证

- 单测 **261 条 0 失败**；`lintRelease` No issues found；APK **3,216,824 B**（`dist\daxiaojie-0.18.23-release.apk`）。
- 真机 `ac250e7d`（0.18.23/195 覆盖安装；覆盖安装后 MIUI 把无障碍设置清成 null，`settings put` 打开后等 20 秒预热）：
  - 迅雷冷启动：`wsc …launch.LaunchActivity` → `splash-extend com.xunlei.downloadprovider cls=LaunchActivity +688ms`
    （再来一次 `+711ms`）→ `hot-hit com.xunlei.downloadprovider 3193ms 规则=splash-common-text` →
    `verified com.xunlei.downloadprovider 「跳过 5」 (attempts=1)` ✓；
  - 抖音：WSC 是 `…main.MainActivity` → **无** splash-extend，`hot-close … scans=28 hits=0`（无广告，不延窗）✓；
  - 淘宝：WSC 是 `com.taobao.tao.welcome.Welcome` → **无** splash-extend（Welcome 不算）→ `hot-close … scans=21 hits=0` ✓。

### 踩坑

- `adb install -r` 覆盖安装后 MIUI 会把 `enabled_accessibility_services` 清成 null、`accessibility_enabled=0`；
  `settings put` 重新打开后等 20 秒预热再测（旧记录已见）。

## 0.18.22 - 2026-12-19 · 修复：重启手机后第一次打开 App 不开热窗口（开屏/弹窗不跳过）

### 需求

- 用户「在其他手机上发现弹窗不能跳过」→ `ac250e7d` 多轮测试（每 10 分钟重启一次手机）4/4 复现：
  重启后**第一次**冷启动 App，引擎日志 `wsc <pkg> prev=null fresh=false` → 热窗口不开 → 零扫描
  → 开屏广告「跳过 / 关闭 / X」不点；按一次 Home（桌面 WSC）之后恢复正常（测试报告 §44）。

### 改法

- 新 `core/SwitchFreshness.kt`（纯函数，JVM 可测）：
  - `boundNearBoot(elapsedRealtimeAtConnect)`：服务绑定发生在开机 `BOOT_BIND_WINDOW_MS = 180_000` 内 = 重启后系统拉起的那次绑定；
  - `isFreshSwitch(prevShown, ep, boundNearBoot, warmingUp, warmupExempt)` =
    `(prevShown != null && prevShown != ep) || (prevShown == null && boundNearBoot)` 且 `(!warmingUp || warmupExempt)`。
- `SkipAccessibilityService`：
  - 新字段 `boundNearBoot`，`onServiceConnected` 里 `connectedAt = elapsedRealtime()` 之后记 `SwitchFreshness.boundNearBoot(connectedAt)`；
  - WSC 的 `freshSwitch` 改调 `SwitchFreshness.isFreshSwitch(...)`。
  - 效果：重启后服务在桌面/锁屏被绑定 → `lastShownPkg` 仍为 null（桌面被兜底排除的原逻辑不变）→
    第一次开 App 的 WSC `prev=null` 但 `boundNearBoot=true` → fresh=true → 热窗口开、扫描恢复。
  - 平时重绑（关开无障碍 / 崩溃重连，开机已久）`boundNearBoot=false` → `prev==null` 仍不认，保住 0.17.33 防线；
    20 秒预热窗照旧，只有系统广告容器豁免。
- 版本 0.18.22 / versionCode 194。

### 新增单测（250 → 256 条）

- `core/SwitchFreshnessTest`（6）：重启后 prev=null 算 fresh；平时重绑 prev=null 不算；已知别家上家照旧算；同包再来不算；
  预热窗内不认（豁免包例外）；`boundNearBoot` 180s 窗口边界。

### 验证

- 单测 **256 条 0 失败**；`lintRelease` No issues found；APK **3,215,912 B**（`dist\daxiaojie-0.18.22-release.apk`；0.18.21 已入回收站）。
- 真机 `ac250e7d`（0.18.22/194 覆盖安装）：
  - 重启 1：`boot_completed` → `bound`（uptime 17.1s）→ 等 22s 预热 → 开淘宝 →
    `wsc com.taobao.taobao prev=null fresh=true cls=Welcome` → `hot-open` → `splash-window open` ✓；
  - 重启 2：`bound`（uptime 17.5s）→ 同上 `prev=null fresh=true` → `hot-open` →
    扫描 `miss com.taobao.taobao no-match … reject=「3」可点祖先不像按钮(1220x117)`（首页消费券条被闸门拒，属预期）；
  - 两轮淘宝都是品牌页→首页，没出现带「跳过」的开屏广告，但热窗口/扫描已恢复（修前 3 轮重启均 0 次 scan）。
- 未在真机复测负向（平时重绑 prev=null 不算 fresh）——由 `SwitchFreshnessTest` + 代码走查覆盖。

## 0.18.21 - 2026-12-17 · 全量审查修复：3 条 P0（规则静默删 / 快照挂错 App / 词表进页内）+ 4 条 P1 + P2 批

### 需求

- 用户「检查后告诉我有什么问题」→ 全量审查（两个子代理 + 人工复核）出 3 P0 / 4 P1 / 一批 P2 → 用户「依次修复完善」。

### 改法（P0）

- **P0-1 去重比较补齐阶段与路径校验特征**（`db/RuleStore.kt` `sameMatcher` → 抽出顶层
  `sameMatcherOf` 供 JVM 单测）：比较清单漏了 `splashOnly` / `nodeCls` / `nodeWinId`——
  同一按钮先建开屏规则、再从页内快照重建时 `add()` 的 `removeAll` 会把**另一阶段**那条
  静默删掉，开屏从此漏跳且无任何提示。补上后多比一个字段 = 宁可不合并（漏跳方向）。
- **P0-2 快照包名归属重写判定顺序**（`capture/SnapshotCapture.kt`）：
  `captureCandidates()` 候选带 `isActive`；归属判定从「第一个非自身窗口树包名 ?: 前台记录」
  改为 **焦点窗口证据 → 前台记录（须在候选里有窗口佐证）→ 旧兜底 → UNKNOWN**。
  分屏/画中画下旧顺序会把快照记到错误 App 名下（树是那个 App 的、截图是当前画面），
  用户对着截图建的像素/坐标规则挂错 App = 跨 App 误点源头；归属判不清时存
  UNKNOWN 让用户在详情页手动指定（漏跳方向）。
- **P0-3 内容变化兜底加「自证在场」闸**（`SkipAccessibilityService.kt`）：兜底开窗前查
  `lastEventScanAt[ep]`——ep 自己最近 3 秒内被扫过 = 用户本来就在这个 App 里，
  lastShownPkg 是被画中画/分屏带偏的滞后值，不是真的切 App，开屏窗不开（词表
  不进页内跑 4 秒）。冷启动的 App 没有新鲜自证，计算器这类不发 WSC 的兜底功能不受影响。
  `wcc-switch` 前缀进结论日志（0.18.20 踩坑教训：窗口没开的原因要在 App 里查得到）。

### 改法（P1）

- **P1-4 销毁后回调保护**：服务加 `@Volatile destroyed` 标志，onDestroy 先立标志、
  `clicker` 置 null；`QuietScreenshotCallback` / `TakeScreenshotCallback` 基类先看标志
  （销毁后回收位图直接返回）；`handlePixelShot` / `runPixelVerify` / `captureNow` /
  `retryShotIfRateLimited` 入口闸。飞行中的截图回调销毁后不再点击、不再排新重试。
- **P1-5 USER_LEFT 判定**（`core/VerifyJudge.kt`）：核验时前台是桌面包 = 用户自己按
  Home 切走（点进广告落地页去的是别的 App/浏览器/商店，回桌面的只能是用户动作）→
  不拉黑、不记「疑似点进广告」、不计 verified。旧逻辑整 App 拉黑 10 分钟 + 统计误报。
- **P1-6 像素回调复查 pending/冷却**（`handlePixelShot`）：截图是几百毫秒前的旧帧，
  排程闭包查过的 `pending != null`（核验窗内不叠加点击）与同包冷却，回调时刻照样复查。
- **P1-7 路径规则窗口排序**（`findByPathAnyWindow`）：`winId==0` 有歧义（既是「没记」
  默认值也可能是真实窗口 id），旧代码按 windows 列表顺序盲试第一个同包窗口；改为
  **记录窗口优先 → 活动窗口优先**（用户眼前画面 > 列表顺序，判错方向是漏跳）。

### 改法（P2 批）

- 主线程 IO 下沉：快照详情页底图解码 + tree 解析（`SnapshotDetailActivity` onCreate）、
  建像素规则的全尺寸解码（`savePixelRule` 拆出 `withPixelTemplateDecoded`）、引擎日志导出
  `exportText()`（内含最长 800ms 自旋）、`StatsDb.clear()` 两处、`dumpSnapFailure` 全段；
  规则页快照列表 `loadMeta` 双读合一（30 份快照 60 次盘读 → 30 次）。
- 生命周期防护：恢复完成弹窗 / 导出分享回调加 `isFinishing/isDestroyed`，销毁后改用
  appContext Toast（BadTokenException 闪退闭环）。
- 词表满额不再静默丢：`KeywordStore.add` 返回 `MergeOutcome`（丢弃计数），满 20 条时
  Toast 明示「本次新增 N 条没存进去」。
- `badPageUntil` 超限从 `clear()` 一刀切改为「过期清理 + 裁最早到期」（`BAD_PAGE_MAX=100`）：
  一刀切会把仍生效的误点页静默保护整个清掉，方向与红线相反。
- `pixelShotInFlight` 异常复位：`startPixelShot` / `runPixelVerify` 的 `takeScreenshot` 调用
  包 runCatching，抛异常时复位占用标志（否则像素链永久卡死）。
- `SnapshotStore` meta.json 原子写（`writeMeta`：tmp + 随机后缀 + rename），save/rename/
  setPkg 三处统一——半截 meta 不再产生「列表在、点开闪退」的死条目。
- 保活复活冷却持久化：`lastResurrectAt` 内存字段改从已落盘的复活时间戳数组取最新值
  （跨进程/重启后仍 30s 冷却，开机多重触发不再反复踢系统刚绑的服务）。
- `BootReceiver` `exported=true → false`：两个 action 都是系统广播，收掉导出面零功能损失。
- `RuleStore` 导入规范化：字段长度闸（`MAX_FIELD_LEN=200` / `MAX_PATCH_LEN=600`，超长
  条目丢弃计 skipped）+ 总量闸（`MAX_RULES=500`），防手改备份注入超长字段拖死热路径。
- 顺手核实两处不修：`EngineTrace.add` 本就有 `@Synchronized`（Io 线程调用安全）；
  `nodeMatches` ±40% 尺寸容差是校准值不动（P1-7 的窗口排序才是根因）。

### 新增单测（242 → 250 条）

- `RuleStoreMatchTest` +3：只差阶段的两条规则不判重（开屏不被页内重建删掉）/
  路径规则窗口号与类名参与比较 / 同阶段同条件仍合并。
- `VerifyJudgeTest` +4：回桌面判 USER_LEFT 不判误点 / 桌面精确匹配 / 未传桌面集合保持
  旧行为 / USER_LEFT 记账包名不换。
- `EngineTraceDecisionTest` +1：`wcc-switch`（含自证闸压掉的行）进结论日志。

### 验证

- 单测 **250 条 0 失败**（18 个测试类，XML 汇总）；`lintRelease` No issues found
  （warningsAsErrors 下 BUILD SUCCESSFUL）；APK **3,215,400 B**
  （`dist\daxiaojie-0.18.21-release.apk`；0.18.20 已移回收站）；versionCode 193。
- **真机验证（ac250e7d，0.18.21/193 覆盖安装，报告 §42）**：探针回归 S1/S5/D1 **3/3 PASS**
  （S1 首跑 FAIL 定位为服务重启后预热期误报，非回归）；**P1-5 USER_LEFT 实测 PASS**
  （点击后核验窗内按 Home → `user-left … 不拉黑不记账`，无 off-app/无误报）；
  **P0-2 证据链日志实测**（`capture attempt=… activePkg=… otherPkg=… fg=…` 单窗三证一致归属正确）；
  **P0-3 反向验证**（wcc 兜底三次正常开窗，探针自证过期时不受自证闸影响）；快照抓取
  闭环正常；运行期 crash buffer 0 条（含服务重启 1 次 + dump 抢绑销毁重连 6 次）。
- 留观察项：分屏多窗正向用例、PiP 自证闸正向用例、词表满额 Toast（见报告 §42）。

### 踩坑

- `Io.run("tag") { ... return@Io.run }` 的 lambda 标签编译不过（Unresolved label），
  非局部返回一律改 if/else 结构。
- 给函数加 guard 时留了一个多余 `}` 没当场发现，靠编译错误定位——**大括号平衡要
  在编辑时逐段核对**，不能只看 edit 成功提示。

## 0.18.20 - 2026-12-16 · 日志完善：没电脑也能在 App 里查到关键结论

### 需求

- 用户：日志在 app 要完善好，出现问题有迹可循，电脑不能随时能抓到日志。

### 改法

- **结论日志收录前缀扩充**（`core/EngineTrace.kt`）——决定「没电脑时在 App 诊断页 / 导出日志里看不看得到」：
  - 开屏：补 `hot-open` / `hot-hit`（原来只有 hot-close / hot-skip）；
  - 命中但没点 / 被闸拦的原因：`match-only` / `no-ad-evidence` / `ad-evidence` / `action-fail` /
    `splash-text-corner` / `splash-text-in-app`；
  - 像素规则链路：`pixel-hit` / `pixel-miss` / `pixel-gate` / `pixel-action-fail` / `pixel-match-only` /
    `pixel-verify ok` / `pixel-verify still-final` / `pixel-verify inconclusive` / `pixel-shot-fail` / `pixel-shot-skip`；
  - 采集与规则：`auto-capture` / `capture attempt=` / `capture-shot-ratelimit` / `snapshot-fail` / `notif-fail` /
    `takeScreenshot failed` / `rule-gen` / `pixel-rule-gen` / `pixel-tpl-add`；
  - 中间过程（`pixel-verify still` 带 retry 的那条、`scan`、`wsc`、`cooldown`、`gate-cd` 等）仍不进结论日志；
  - `DECISION_KEEP` 240 → 400、`DECISION_MAX_BYTES` 64KB → 96KB；新增 `EngineTrace.isDecisionLine(msg)` 供单测。
- **规则生成日志落盘**（`ui/SnapshotDetailActivity.kt`）：`rule-gen` / `pixel-rule-gen` / `pixel-tpl-add` 原来只
  `Log.i` 到 logcat，现在经 `traceRule()` 同时写 `EngineTrace`（进滚动日志 + 结论日志）。
- **诊断页翻译补齐**（`core/Diagnosis.kt`）：像素规则命中（含「第 N 个模板」）、像素规则生效、像素规则点了没关掉
  （still-final）、没截到核验图（inconclusive）、像素规则没匹配到图案、自动抓快照、截图被限流重试、
  像素规则加模板、保存像素规则、保存规则。`pixel-verify ok` 用 INFO（避免概览「顺利跳过」与 pixel-hit 双重计数）。
- 版本 0.18.20 / versionCode 192。

### 新增单测（234 → 242 条）

- `core/EngineTraceDecisionTest`（4）：像素链路 / 开屏命中与拒绝理由 / 规则生成与采集关键行进结论日志；高频噪音行不进。
- `core/DiagnosisTest` +4：pixel-hit（含 tpl）、pixel-verify 三态、pixel-miss / auto-capture / 限流重试、规则生成三行。

### 验证

- 单测 **242 条 0 失败**；`lintRelease` No issues found；APK **3,210,292 B**（`dist\daxiaojie-0.18.20-release.apk`；0.18.19 已入回收站）。
- 真机 `ac250e7d`（0.18.20/192 覆盖安装）：
  - 探针 `-Mode splash -Scenes S1,S5` → 2/2 PASS；
  - 在 App 内打开「为什么没跳过」诊断页（不连电脑）看到翻译后的条目：概览「最近一次跳过：SplashProbe 像素规则命中（19:08:43）」；
    时间线「SplashProbe 像素规则命中 · 相似度 1.00，点 (949, 1677)」「SplashProbe 像素规则生效 · 点完之后再核验，图案已经消失」
    「SplashProbe 像素规则没匹配到图案 · 最高相似度 0.0」「SplashProbe 保存了一条像素规则」——这些 pixel-* 行以前只进滚动日志，
    很快被 scan 刷掉，现在进结论日志；
  - 测后删除测试用像素规则，规则回到 2 条。

### 踩坑

- 结论日志的 `matchEntire` 正则必须把整行写全，否则带尾巴的行（`pixel-verify ok … tries=2`、`pixel-rule-gen … half=37`）
  会匹配不上、诊断页静默丢掉——本轮新增翻译里有 6 条改成 `find`。

## 0.18.19 - 2026-12-16 · 第三梯队：服务拆分（采集子系统）/ 探针回归脚本进仓库 / 日志落盘核对 / 文档清尾

### 需求

- 用户「第三梯队 执行」：⑧ `SkipAccessibilityService` 拆分（纯重构、行为不变）；⑨ 探针套件脚本化进测试；
  ⑩ 引擎日志环形缓冲落盘 + 诊断页导出（核对补缺）；⑪ design.md 里 PageAdScanner 历史段落标注「已删除」。

### 改法

- **服务拆分（拆出快照采集子系统）**：新 `capture/SnapshotCapture.kt`（538 行，`class SnapshotCapture(private val svc: SkipAccessibilityService)`）：
  收走原 `snapshotAction`（随机 action）/`snapshotReceiver`/`snapshotRegistered`、`postWorkNotification()`→`postNotification()`、
  `takeSnapshot()`、`captureCandidates()`、`dumpSnapFailure()`、`captureScreenshotOnly()`、`captureNow()`/`captureNowUnsafe()`、
  `retryShotIfRateLimited()`、`shotFailText()`、`TakeScreenshotCallback`；
  对外入口：`register()`（onServiceConnected）、`postNotification()`（onServiceConnected）、`unregister()`（onDestroy）、
  `takeSnapshot()`（悬浮钮广播 / 开屏自动抓取）、`action`（bubbleClicked 发广播用）。
  `SkipAccessibilityService.kt` 3235 → 2754 行；为让兄弟包能用，`lastFgPkg`、`lastActivityClass`、`mainHandler`、`mainExecutor`、
  `isSplashNow()`、`traceD/I/W()`、`bubbleToast()`、`realScreenPx()` 由 private 改 internal（无第二份状态，行为不变）；
  顺手清掉 8 个搬迁后不再使用的 import。扫描 / 点击 / 核验 / 像素仍在服务里，后续可继续拆。
- **探针回归脚本进仓库**：新 `tools/regression/probe-regression.ps1`（前身 `.temp\x1816probe.ps1`）：
  `-Mode splash|page|all`、`-Scenes`、`-Serial`、`-ProbePkg`；内置期望矩阵（splash：S1/S2/S3/S4/S6/C1/C2/D1/D3/D4/P7/J1=CLICKED，
  S5/D2/N3=STAY；page：D1–D4/P1/P3/P5/P7/SD1/U1/B1/N1/N2/N3 全 STAY）；逐场景 force-stop 探针 → 起场景 → 7s 后看焦点
  → 打印 `[PASS]/[FAIL]` 并汇总 `pass/fail/other`，有 FAIL 退出码 1。脚本注释写明「装包/服务重连后 20 秒预热窗内不发热窗口，会误报 STAY」。
- **日志落盘（核对，无代码改动）**：`core/EngineTrace` 0.17.29 起已是落盘环形日志（`files/engine/` 3×300 行滚动 + `decision.log` 240 行 +
  `connect.log` 60 行，`exportText()`），`MaintenanceActivity` 有「导出日志」；本轮核对后写进交接文档，不重复造。
- **文档清尾**：`docs/design.md` 第 36 条（PageAdScanner 几何通道）标题加粗注明「【已删除，仅作历史记录】`core/PageAdScanner`
  已在 0.18.14 整体删除；当前页内只认手动快照规则，下面与 0.17.90–0.18.5 演进表描述的行为在当前版本不存在」。
- 版本 0.18.19 / versionCode 191。

### 验证

- 单测 **234 条 0 失败**（无新增单测：本轮是搬家 + 脚本 + 文档）；`lintRelease` No issues found；APK **3,208,792 B**
  （`dist\daxiaojie-0.18.19-release.apk`；0.18.18 包已入回收站）。
- 真机 `ac250e7d`（0.18.19/191 覆盖安装）：
  - 探针脚本实跑：`probe-regression.ps1 -Mode splash -Scenes S1,S5,D1,P7` → S1 STAY（装包后 20 秒预热窗内，日志无 hot-open、wsc fresh=false），
    S5/D1/P7 PASS；预热后重跑 `S1,D1` → 两场景 CLICKED，脚本汇总 `pass=2 fail=0`。
  - 采集子系统（拆分后）真机闭环：规则页「选择 APP」选 SplashProbe 布置自动抓取 → HOME → 冷启动探针 S5（必不命中场景）→
    logcat：`auto-capture com.test.splashprobe` → `capture attempt=0 candidates=1 pkg=com.test.splashprobe` →
    `capture nodes=3 pkg=com.test.splashprobe windows=1` → `snapshot saved … nodes=3 1220x2712` ✓。

### 踩坑

- 覆盖安装后引擎约 20 秒预热窗（`SERVICE_WARMUP_MS`）里 `freshSwitch=false`，不热窗口：这期间跑探针第一个场景会误报 STAY，不是回归。
- 探针脚本自己 `svc power stayon false` 收尾，下一次跑先 `KEYCODE_WAKEUP`。

## 0.18.18 - 2026-12-16 · 第二梯队：像素规则多模板 / 核验时序复核 / 搜索窗与阈值高级设置

### 需求

- 用户选定「继续第二梯队」：① 一条像素规则可挂 2–3 个模板（阈值保持 0.90）；
  ② pixel-verify 时序复核；③ 搜索窗 / 阈值高级可调（默认保守）。

### 改法

- **多模板**（`db/RuleStore.kt` / `SkipAccessibilityService.kt` / `ui/SnapshotDetailActivity.kt`）：
  - 新增 `data class PixelTemplate(xRatio, yRatio, patch, patchRatio)`；`SkipAppRule.altTemplates: List<PixelTemplate> = emptyList()`，
    JSON 字段 `altTemplates`（`parseAlts` 单条坏条目丢弃、最多 2 个；`write` 同样截断）；
    `RuleStore.MAX_PIXEL_TEMPLATES = 3`。
  - 纯函数 `RuleStore.pixelSlots(rule)`：主模板在前 + 附加模板，最多 3 个；主模板缺字段 / 非像素规则 → 空。
  - `RuleStore.appendPixelTemplate(context, ruleId, tpl)`：只对已有像素规则生效；模板已满 / 同图案同位置重复 → false。
  - `handlePixelShot`：每条规则按 `pixelSlots` 逐个模板比对，任一模板 ≥ 阈值即命中；`pixel-hit` 日志第 2 个起带 `tpl=N`，
    命中记账证据带「模板 N」；miss 日志 `best=… tpl=0/<slots>`。
  - `SnapshotDetailActivity.savePixelRule`：同 App 同阶段已有未满 3 模板的像素规则时弹「追加到已有的像素规则？」
    （追加为模板 / 另建一条 / 取消）；原建规则逻辑抽成 `createPixelRule`。规则页像素规则行显示「共 N 个模板」。
- **核验时序**（新 `core/PixelVerify.kt`）：
  - `FIRST_DELAY_MS=1000`、`RETRY_DELAY_MS=800`、`MAX_ATTEMPTS=2`、`SHOT_RETRY_DELAY_MS=700`；
    `nextDelayMs(attempt, still)`：图案还在（still）且还有次数 → 再隔 0.8s 核验一次，否则结束。
  - 服务层 `schedulePixelVerify` 拆成 `schedulePixelVerify` + `runPixelVerify`；核验的是命中的那个模板（`slot` 下标），
    不是主模板；核验截图撞频控用 `CaptureRetry.shouldRetry` 补拍一次；日志 `pixel-verify still`（带 retry）/
    `pixel-verify still-final` / `pixel-verify ok … tries=N` / `pixel-verify inconclusive`。只落痕、不重试点。
- **高级设置**（新 `core/PixelTuning.kt` + `EnginePrefs.pixelTuning/setPixelTuning`）：
  - 默认值直接引用 `PixelMatcher` 常量（±10%/±8%、0.90）；区间：搜索 X 0.04–0.18、Y 0.04–0.14、阈值 0.85–1.00；
    `clamp` 夹回，NaN / ≤0 回默认。
  - `handlePixelShot` 与核验都读 `EnginePrefs.pixelTuning`；规则页新增可点行「像素规则高级设置：搜索 ±X% 宽 / ±Y% 高 · 阈值 Z%」，
    对话框可改三项 / 恢复默认，超范围夹回并提示。
- 版本 0.18.18 / versionCode 190。

### 新增单测（225 → 234 条）

- `core/PixelTuningTest`（4）：默认值来源、阈值/搜索窗夹取、区间内保留、脏值回默认。
- `core/PixelVerifyTest`（4）：still 再核验、最后一次不续、消失即结束、延迟常量。
- `db/RuleStoreMatchTest` +1：`pixelSlots` 主模板在前 / 截到 3 个 / 空签名跳过 / 非像素规则与缺字段为空。

### 验证

- 单测 **234 条 0 失败**；`lintRelease` No issues found；APK **3,207,700 B**
  （`dist\daxiaojie-0.18.18-release.apk`；0.18.17 包已入回收站）。
- 真机 `ac250e7d`（0.18.18/190 覆盖安装）：
  - 规则页出现「像素规则高级设置：搜索 ±10% 宽 / ±8% 高 · 阈值 90%（默认）」；
  - 点开对话框，把阈值改 50 → 保存 → 行文案变「阈值 85%」（夹回下限）；再点「恢复默认」→ 回「阈值 90%（默认）」；
  - 备份注入一条带 2 个附加模板的像素规则恢复 → 规则行显示「屏幕 77%、61% 处的图案 / 共 3 个模板 / 动作：点一下」→
    再恢复原备份回到 2 条规则；设备 backup 目录已清空（测前为空）。
- 未在真机验证：多模板命中（tpl=2）与核验二次 still / 频控补拍路径（需页内自绘弹窗快照 + 长按建规则全流程，本轮未重跑；靠单测 + 代码走查）。

### 踩坑

- 对话框按钮位置会随文案行数变（「恢复完成」本次多了「这份备份来自 0.18.17」一行，按钮下移）→ 点击坐标以当次 uiautomator dump 为准。
- 对话框里有 EditText 时键盘会顶起对话框，点按钮前先 BACK 收键盘。

## 0.18.17 - 2026-12-16 · 旁观者视角四件：规则健康 / 截图限流重试 / 旧规则迁移提示 / 空态引导

### 需求

- 用户从旁观者视角提问「还需要完善哪些地方」，选定第一梯队四件开工：
  ① 规则失效没人知道（记账有了，但缺「长期未命中」的醒目提示与重抓指引）；
  ② 旧规则在 0.18.13 被静默归页内，为开屏建的那部分静默失效；
  ③ 页内自动通道删除后，新装用户不知道要手动抓快照；
  ④ 抓快照撞上系统截图限流（errorCode=3）时只弹一句「系统没让截屏」，点了没反应。

### 改法

- **规则健康**（新 `core/RuleHealth.kt`，纯函数）：
  - `RuleHealth.of(rule, now)` → `Status(line, stale)`：把规则页原来内联的 `hitLineOf` 抽出来；
    建了 <7 天不显示；7–29 天灰字；满 30 天警示色 + 追加「· 长期未命中，App 可能改版了，可重抓快照」
    （长期未命中时不再显示「上次点的是什么」）。
  - `RulesActivity`：记账行改调 `RuleHealth.of`；展开组头加「N 条长期未命中」警示色徽标
    （默认全收起，不点开也能看见哪组有死规则）；新增字符串 `rule_stale_badge`。
- **截图限流重试**（新 `core/CaptureRetry.kt`，纯函数）：
  - `ERROR_RATE_LIMITED = 3`（已用 android-36/37 android.jar 的 javap 核对
    `AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT = 3`）、`MAX_RETRY = 1`、
    `RETRY_DELAY_MS = 700`；`shouldRetry(errorCode, retryDone)` 只对限流错误重试一次。
  - `SkipAccessibilityService`：`captureNow` / `captureNowUnsafe` / `captureScreenshotOnly` 增加
    `shotRetry` 参数；`TakeScreenshotCallback.onFailure` 改为调用抽象 `onFail(errorCode)`；
    两个调用点的 `onFail` 先 `retryShotIfRateLimited`（落痕 `capture-shot-ratelimit retry=N` 并
    `postDelayed` 700ms 重走 `captureNow(attempt, shotRetry+1)`，不弹钮不弹提示），最终失败才
    `CaptureBubble.apply` + 提示；限流最终失败文案为新字符串 `snap_shot_rate_limited`，其它错误仍是
    `snap_shot_failed`。
- **旧规则迁移提示**：
  - `RuleStore.legacyPhaseRules(rules)`：`splashOnly == null` 且 kind 为 node/pixel 的规则
    （已停用的 point 规则不算）。
  - `RulesActivity.maybeShowLegacyPhaseNotice()`：`onResume` 时若未弹过且存在旧规则 → 弹一次性对话框
    （标题 `legacy_phase_title` 列条数、正文 `legacy_phase_body` 列前 8 条「App：条件」+ 重抓开屏快照指引），
    `rules_ui` 里记 `legacy_phase_notice_done=true`；没有旧规则不记账（以后从旧备份恢复旧规则还能再提示）。
- **空态引导**：`strings.xml` 的 `rules_empty` 改为三步（开抓取悬浮窗 → 点小圆钮抓快照 → 点开快照
  点选建规则 / 自绘 X 长按建像素规则）；`snapshots_empty` 补上「点悬浮小圆钮」入口；
  `activity_rules.xml` 的 `rules_empty` 加 `lineSpacingExtra=3dp`。
- 版本 0.18.17 / versionCode 189。

### 新增单测（212 → 225 条）

- `core/RuleHealthTest`（8 条）：7 天阈值、30 天长期未命中文案、命中证据/总次数、未来时间、isStale 一致。
- `core/CaptureRetryTest`（4 条）：限流重试一次、重试后不再试、其它错误码不重试、常量 3。
- `db/RuleStoreMatchTest` 增 1 条：`legacyPhaseRules` 只挑 splashOnly==null 的 node/pixel。

### 验证

- 单测 **225 条 0 失败**；`lintRelease` No issues found；APK **3,196,644 B**
  （`dist\daxiaojie-0.18.17-release.apk`，旧 0.18.16 包已入回收站）。
- 真机（`ac250e7d`，0.18.17/189 覆盖安装）：版本号显示 v0.18.17；用备份恢复注入测试规则后
  ① 迁移对话框出现「有 1 条旧规则现在只在页内生效 · SplashProbe：文字『旧规则测试』」；
  ② 组头出现「4 条 · 1 条长期未命中」，展开后该规则行显示「从未命中（建了 40 天）· 长期未命中，App 可能改版了，可重抓快照」；
  ③ 规则清空后空态显示三步引导；随后恢复原备份，回到 2 条规则、无徽标、不再弹迁移框。
- 未在真机验证：限流 700ms 重试路径（无法精确制造 333ms 内两次截图，靠单测 + 代码走查）；
  正常抓快照路径本轮未重测（`input tap` 注入的点击落在下层 Activity，没点中悬浮钮，属 Android 15 注入触摸穿透，不是本次改动引入）。

### 踩坑

- `adb push` 保留本地文件的 mtime，`Backup.latestBackup` 按 mtime 取最新 → 推上去的测试备份要
  `adb shell touch -m -t 202612161800.00` 改时间（toybox 要 `YYYYMMDDhhmm.ss` 格式，`YYMMDDhhmm.ss` 报 bad date）。
- `uiautomator dump` 会抢无障碍导致服务短暂 unbind（日志 `service-unbind`），服务随后自动重绑；
  悬浮钮开启时尽量别 dump。
- 恢复测试结束后，测试期间 `导出/恢复` 在设备 backup 目录留下的自动自备份（162204/162511/162645/162749）
  未删，只是本机 App 私有目录里的规则/快照文本，不含外传。

## 0.18.16 - 2026-12-16 · 作用域总闸收口：规则只对采集 App 生效 + 开屏/页内绝不互通

### 需求（用户强调的硬约束）

- 开屏和页内的规则绝对不能相互有影响；采集的规则必须只在采集的那个 App 内有效。

### 改法（`db/RuleStore.kt`）

- 新增 `RuleStore.ruleScopeAllows(rule, app, activity, splash)`：启用 + `rule.app == app`
  精确相等 + 页面匹配 + `phaseMatches(splashOnly, splash)`，四条件同时成立才放行。
- `nodeRulesAsScannerRules`（节点规则）、`pathRules`（结构路径规则）、
  `pixelRuleBelongs`（像素规则）三处过滤统一改走 `ruleScopeAllows`，消除三条查询
  各自写过滤、漏一项的风险；行为不变（此前三者已分别带 app + 阶段条件）。
- 规则创建侧复核：`SnapshotDetailActivity.rule()` 与像素规则 `savePixelRule` 都固定
  `app = meta.pkg`、`splashOnly = meta.splash`（旧快照 meta.splash 为 null → 按页内）。
- 新增单测「作用域总闸 跨App 跨阶段 一律不放行」：覆盖开屏/页内互斥、旧规则归页内、
  相似包名（前缀/后缀）不命中、停用规则不命中。

### 验证

- 单测 211 → **212 条 0 失败**；lintRelease「No issues found」；APK 3,191,628 B
  （`dist\daxiaojie-0.18.16-release.apk`）；设备未连接，未装机。

## 0.18.15 - 2026-12-16 · 分层建规则：有节点优先节点规则，无节点才像素规则

### 需求

- 用户：执行「最佳用法是分层」——①控件树里有节点 → 快照点选节点规则；
  ②自绘、树里没节点 → 长按快照建像素规则；③两者都没有 → 漏掉。

### 改法（`ui/SnapshotDetailActivity.kt`）

- 新增 `nodeAtPointForRule(x,y)`：长按点命中「可用节点」判定——包含该点、
  有文字/说明/编号之一或可点击、面积 < 88% 屏（排除整屏容器），取面积最小。
- `onLongPressPixel`：命中可用节点时先弹「这里读得到控件节点，优先用节点规则」，
  正按钮「改用节点规则」（选中该节点并走原生成流程）、中按钮「仍然建像素规则」、
  负按钮取消；没有可用节点才直接进原「在这里建像素规则？」确认框（`confirmPixelAt`）。
- 引擎侧分层原本就是：路径规则 → 节点规则（开屏另有内置词表/关键字）→ 全没命中
  才排像素规则截图比对；两者都没有就什么都不做。
- `snapshot_hint` 文案改为「先点选节点建规则；节点树里没有的 X 再长按建像素规则」。

### 验证

- 单测 211 条 0 失败；lintRelease「No issues found」；APK 3,191,280 B
  （`dist\daxiaojie-0.18.15-release.apk`）；装机时设备已断开（`adb` 找不到 70e1e783），未装。

## 0.18.14 - 2026-12-16 · 删除页内自动通道（PageAdScanner），页内只认手动快照规则

### 需求

- 用户：自动通道删除，依赖手动获取快照执行，安全可靠。
- 指页内几何自动识别那套（0.17.89 起的页内弹窗/banner/升级弹窗/自绘弹窗通道）；开屏内置词表+关键字保留。

### 改法

- 删除 `core/PageAdScanner.kt`（`findClose`/`findBannerClose`/`findUpdateCancel`/
  `findSelfDrawnClose`/探针）及两个单测文件（`PageAdScannerTest`、`PageAdFalsePositiveTest`）。
- `SkipAccessibilityService`：移除 `tryPageAdClose`、`schedulePageAdSweep`、`firePageAd`、
  `flattenForPageAd`、`probeBannerMiss`、`probePageAdMiss`、`prunePageAdGateKeys` 以及
  `pageAdSweepAt`/`pageAdSweepRetries`/`lastPageAdMissAt`/`lastStripProbeAt` 字段与
  `PAGE_AD_*`、`STRIP_PROBE_GAP_MS` 常量、import；`scanAndAct` 的 `pageAd` 分支与
  `exitHotWindow` 末尾的补扫调用一并去掉；`hit == null` 只剩像素规则排程。
- `BuiltinRules.PAGE_AD_RULE`（page-ad-close）及常量删除；`EnginePrefs.pageAdAutoClose`/
  `setPageAdAutoClose`/`KEY_PAGE_AD` 删除；规则页「关闭页内广告弹窗」开关及字符串
  `rules_page_ad_title/desc`、`activity_rules.xml` 对应块删除；备份写/读的
  `pageAdAutoClose` 字段删除（旧备份里该字段被忽略，不影响恢复其它数据）。
- 页内现在只跑：用户从快照点选的节点/路径规则 + 像素规则（都须 `splash=false` 阶段）。
- `RuleGate.prune` 方法保留（暂未被生产调用，单测仍覆盖）。

### 兼容 / 影响面

- 页内不再自动关任何弹窗（含 upgrade-cancel、banner、selfdrawn、几何 X）。要关页内弹窗，
  必须手动抓快照建规则（节点点选或长按截图建像素规则）。
- 开屏通道不变（内置跳过/关闭/X + 关键字 + 开屏快照规则）。

### 验证

- 单测 303 → **211 条 0 失败**（移除 PageAdScannerTest 75 条 + PageAdFalsePositiveTest 17 条）；`lintRelease`「No issues found」；
  APK 3,189,976 B（`dist\daxiaojie-0.18.14-release.apk`）；未装机（设备未连接）。

## 0.18.13 - 2026-12-16 · 简化作用域：开屏与页内两套规则严格互斥 + 开屏补关闭词/X 识别

### 需求（用户原话整理）

- 开屏跳过规则独立，屏蔽页内：能识别「跳过」文字和 X 关闭钮，也能加关键字；
- 页内规则独立，屏蔽开屏：依赖手动抓取快照建规则；
- 目标是用严格两阶段替换掉 `splashOnly=null`（两阶段都生效）的旧逻辑。

### 改法

1. **阶段严格二选一**（`db/RuleStore.kt`）：`phaseMatches` 改为
   `(splashOnly == true) == splash` —— 开屏规则只在开屏窗口生效、页内规则只在页内生效；
   0.18.9 之前没有阶段字段的旧规则（`null`）统一按**页内**处理，开屏阶段不跑
   （宁可漏跳不可误点；旧规则本来多为页内快照采集）。
   - 受影响查询全部走这条：`nodeRulesAsScannerRules` / `pathRules` / `pixelRuleBelongs`。
2. **开屏内置补「关闭 / X」两条**（`core/SkipRule.kt`）：
   - `splash-close-text`：`关闭 / 關閉 / close`，`strictText=true`（首尾判定）、`maxTextLength=12`；
   - `splash-close-symbol`：`× ✕ ✖ ╳ ✗ ✘`，**不开 strictText**（`stripEdge` 会把符号剥成空串，
     永远命中不了），改用 `maxTextLength=2` 保证只认单纯符号或「×2」这类短文本；
   - 两条都走开屏窗口内的 `keywordScannerFor`，与「跳过」共用冷却 1.2s / 上限 2 次。
3. **主界面闸区分例外**（`SkipAccessibilityService`）：`isSplashTextRule` 纳入两条新规则
   （页面像主界面时不点）；新增 `cornerExceptionAllowed`，**贴角例外只留给「跳过 / 倒计时」**，
   关闭词与 X 不享——首页角落的关闭钮（WebView 关闭、活动条关闭）远比「跳过」常见，
   宁可漏跳。主窗口与同包其它窗口两处分支同步改。
4. **规则列表显示阶段**（`ui/RulesActivity.kt` + `strings.xml`）：每条规则的说明行前加
   「开屏时生效」/「页内生效」（旧规则 null 显示页内），`rule_phase_splash` / `rule_phase_page`。
5. 关键字本来就只在开屏窗口内参与（`kwSc = if (splash) … else null`），这次没动逻辑，
   只在规则页沿用原有说明「只在开屏那几秒内参与匹配」。

### 兼容 / 影响面

- 旧规则（无 `splashOnly`）不再在开屏窗口生效：若用户有靠旧规则跳开屏的 App，会改为漏跳，
  需重抓开屏快照（或靠内置「跳过 / 关闭 / X」与关键字覆盖）。这是本次「严格互斥」的既定代价。
- 页内几何通道（PageAdScanner：页内弹窗/横幅/升级/自绘整图）本就在 `!splash` 才跑，未改。
- 数据格式不变，不用迁移；`splashOnly=null` 在界面上显示为「页内生效」。

### 验证

- 单测 301 → **303 条 0 失败**（`RuleStoreMatchTest`：旧规则改判为仅页内 + 新增页内像素规则阶段用例；
  `BuiltinRuleLogicTest`：内置 id 集合加两条 + 关闭词/X 配置约束）；
  `lintRelease`「No issues found」；APK 3,213,408 B（`dist\daxiaojie-0.18.13-release.apk`）。
- 设备未连接（`adb devices` 为空），未装机、未跑真机探针。

## 0.18.12 - 2026-12-16 · 像素规则（截图取点）：节点树里没有的自绘弹窗，按截图图案点

### 现象（用户：淘宝弹窗添加规则选不中那个 X）

- 淘宝闪购首页弹出「超级吃货卡可使用」卡片，卡片下方一个白色 X（1200×2608，中心约 (600,2042)，45×45px）。
- `uiautomator dump` 126 个节点全是首页内容：搜「去使用 / 吃货 / 超级 / 爆红包 / 无门槛 / 加购」全部 0 命中，
  X 所在区域没有任何节点；窗口列表里淘宝只有一个窗口——弹窗画在 Surface/WebView 里，没暴露给无障碍。
- Skip 的「添加规则」靠快照 `tree.json` 点选节点（`ScreenshotOverlayView` 取覆盖点击点的最小节点）→
  点 X 只能选到全屏容器，选不中 X；引擎运行时同样看不到它，文本 / viewId / 路径 / 页内几何通道全部无效。

### 改法：新增「像素规则」通道（kind=pixel，只对指定 App 生效）

- **`core/PixelMatcher.kt`**（纯 JVM）：模板 = 以长按点为中心、半边长 = 3% 屏宽（1200→36px，72×72）的方块，
  切成 12×12 格取**平均亮度**签名（Base64 存规则）；回放时在记录点 ±10% 屏宽 / ±8% 屏高内以 2px 步长、
  用积分图求每格均值比对；单格亮度容差 36、命中格占比 ≥ 0.90 才算命中。只比亮度不比 RGB——
  半透明圆底透出的页面内容变色不影响判定（实测绿色图标亮度差约 20，X 笔画与底色差约 125）。
- **`db/RuleStore.kt`**：`SkipAppRule` 新增 `patch`（签名 Base64）、`patchRatio`（半边长/屏宽）；
  `KIND_PIXEL = "pixel"`；`pixelRuleBelongs`（enabled + app 精确相等 + 阶段匹配 + kind=pixel + 字段齐全）、
  `pixelRules`。JSON 读写、`sameMatcher`、备份（rules.json 原样打包）都已带上。
- **快照详情页 `SnapshotDetailActivity`**：长按截图任意位置 → 确认框（显示位置百分比；
  **只对快照抓取的那个 App 生效，不限页面**；阶段沿用快照 `meta.splash`）→ 从全尺寸截图裁模板 →
  保存像素规则（cooldown 2500ms、maxCount 2）。规则页显示「像素规则（截图取点）」。
- **引擎 `SkipAccessibilityService`**：`scanAndAct` 无命中且当前 App/阶段有像素规则时 →
  `schedulePixelCheck`（延迟 700ms；同 App 间隔 1.2s；每 App 每 30s 最多 8 张截图）→
  `takeScreenshot`（API 30+，静默回调不弹 Toast）→ `handlePixelShot` 逐条在记录点附近比对 →
  命中且过 gate → `dispatchGesture` 点最佳匹配坐标（或返回键 / 只看不动）→ 记账 `pixel-hit`；
  图案不在时 `resetCounts`（冷却保留）；1 秒后 `schedulePixelVerify` 再截一张确认 `pixel-verify ok/still`。
  开屏阶段命中与节点规则一样关窗、记续窗凭据。
- **参数依据**：真实截图 `tb-popup-now2.png` 自匹配 1.0（偏移 3px 0.85）；无弹窗探针截图（P1/SD1/B1/U1 等）
  在记录点附近最高只有 0.72，阈值 0.90 留了余量。

### 追加修复（12:40–12:45 真机）：淘宝快照预览被离屏节点压成一条细线

- 现象：用户 12:36 新抓的淘宝快照（310 节点）打开后截图只显示 130px 高的一条细线。
- 根因：淘宝首页用 ViewPager 预布局相邻页（推荐 / 飞猪 / 穿搭…），无障碍树里混着大量离屏节点：
  `l` 到 -1200、`r` 到 21664。`ScreenshotOverlayView.setContent` 旧逻辑
  `srcW = maxOf(meta.screenW, nodeMaxR)` → 1200×2608 被算成 21664×2608，
  `onMeasure` 按比例算出高度 1080×2608/21664 = 130px → 整张图被压扁。
- 修复：`core/SnapshotViewport.sourceSize/onScreen`（纯函数 + 5 条单测）；
  快照详情页用 `inJustDecodeBounds` 取截图真实像素传给 `setContent`，画布尺寸只认截图；
  节点框 `withClip(图像显示区域)` 裁剪（图外的幽灵绿框一并消失）；「全部节点」列表过滤掉完全离屏的节点。
- 真机验证：70e1e783 装 0.18.12 后打开 12:36 快照，预览 1080×1277 正常显示整屏（飞猪消费券弹窗 + 底部白色 X），
  图外无幽灵框。

### 验证

- 单测 279 → **301 条 0 失败**（PixelMatcherTest 13 + SnapshotViewportTest 5 + RuleStoreMatchTest 像素作用域 4）；
  `lintRelease`「No issues found」；APK **3,212,428 B**（`dist\daxiaojie-0.18.12-release.apk`）
- 已装机 0.18.12 / 184（70e1e783，Android 17），快捷预览修复已真机确认
- 像素规则真机命中待淘宝弹窗再现（长按快照上的 X 建规则后等弹窗出现）

## 0.18.11 - 2026-12-16 · 京东开屏广告浮层「跳过」被主界面闸拒 → 贴角例外

### 现象（用户：京东连续启动几次，开屏广告都没有跳过）

- 诊断页：`splash-text-in-app com.jingdong.app.mall 规则=splash-common-text 页面像主界面，不点`
  （09:01:50–53 连续 29 次扫描全被这道闸拒掉）。用户抓的快照显示屏幕上是京东开屏广告
  「小猿AI学习机X7」+ 右上「3 跳过」。
- 快照节点（114 节点）：「跳过」= `RelativeLayout`，说明「跳过」，bounds `(937,0) 263×285`（贴顶贴右）；
  同一棵树里还有首页的 `RecyclerView #8`、`ViewPager #41`、`StaggeredGridLayoutManager #61`、
  `HorizontalScrollView #13`——京东开屏广告是**在 MainFrameActivity 里用全屏浮层盖在首页上**，
  控件树 = 首页 + 浮层。
- 0.18.0 的主界面闸 `inAppPage(root)`：节点数 >40 或含 RecyclerView/ViewPager/… → 判「像主界面」
  → 内置文本规则一律不点。京东这个形态必中 → 开屏广告永远不跳。

### 改法：主界面闸的「贴右上角小按钮」例外

- `NodeGates.cornerSkipButton(left, top, right, bottom, w, h)`（纯函数）：
  右边贴屏右（≤2% 屏宽 = 24px）、顶边 ≤6% 屏高（156px，含状态栏区）、宽 ≤40% 屏宽、高 ≤16% 屏高。
- 服务 `scanAndAct` 主窗口 + 同包其它窗口两处 `inAppPage` 分支：命中 + 贴角例外 → 放行，
  日志 `splash-text-corner … 贴角跳过钮，主界面闸放行`。
- 页内右上「跳过」带边距（探针 N5：right 24dp=72px、top 40dp）不满足 → 仍 `splash-text-in-app`。
- 探针新增 J1 场景：首页滚容器垫底 + 全屏浮层 + 右上贴边「跳过」264×285（内容区 top=144px），期望 OK-SKIP。

### 验证

- 单测 271 → **279 条 0 失败**（NodeGatesTest 新增 8 条：京东贴角放行 / N5 带边距拒 / 容差边界 /
  尺寸过大拒 / 左上与整行拒 / 零尺寸拒 / 内容区 144px 贴右放行）；lintRelease「No issues found」；
  APK 3,201,300 B（`dist\daxiaojie-0.18.11-release.apk`）
- 装机 0.18.11 / 183（70e1e783，Android 17）
- 探针 9 场景全过（J1 OK-SKIP、N5 零点击、S1/C1/P1/SD1/U1/B1 命中、P3 danger=1 零点击）
- 真实京东：装 0.18.11 后 4 次冷启动未再出现广告（诊断只有「没找到跳过按钮」），待再现确认
- 踩坑：70e1e783 的 logcat 读不到（`logcat -g` 全 0 B readable），判定改用 `mCurrentFocus`
  （clicked → 探针 MainActivity / stay → SceneActivity）；`WindowsInsetsController` 在
  setContentView 前调用会 NPE；`setDecorFitsSystemWindows(false)`/隐藏状态栏在 MIUI 上没把内容顶到 0。

## 0.18.10 - 2026-12-16 · 服务层状态机抽成纯逻辑 + JVM 单测（行为零变化）

服务类里三段「只能上真机碰」的状态机抽到 `core/`，判据原样搬运、不改行为：

- **`RuleGate`**（`core/RuleGate.kt`）：`gate`/`commitGate` 的「检查不记账、动作成功才 commit」、
  冷却边界、次数上限、`resetCounts`（换页保留冷却）/`resetAll`（续窗清空冷却）/`prune`（P2-16 裁剪）
- **`RetryWindow`**（`core/RetryWindow.kt`）：`maybeReopenAfterHit` 的续窗判定表（NONE / RETRIED /
  EXPIRED / SAME_PAGE / NOT_SPLASH / BLACKLISTED / PLAIN_PAGE / REOPEN）与 `looksLikeSplashAdActivity`
- **`PendingIdentity`**（`core/PendingIdentity.kt`）：`pathIdentityOk` / `userIdentityOk` 的补刀身份核对

服务里对应函数只保留采集 + 日志 + 状态变更，调用新类；日志文案与时机不变。

### 新增单测（223 → 271 条）

- `RuleGateTest` 15 条：检查不消耗、commit 后冷却、边界时刻放行、MAXED 优先、maxCount/cooldownMs=0、
  resetCounts 保留冷却、resetAll 清空、前缀不串包、prune 阈值
- `RetryWindowTest` 18 条：开屏类名表（正例 / 主界面反例 / 空类名 / 包名不算）、
  续窗判定表各分支与先后顺序（超时先于同页、不像开屏先于黑名单/空窗）
- `PendingIdentityTest` 15 条：类名/页面/位置桶一致与变化、点击时为空串不要求、当前读不到不放行

### 验证

- 单测 **271 条 0 失败**；lintRelease「No issues found」；APK 3,201,000 B（`dist\daxiaojie-0.18.10-release.apk`）
- 装机 **0.18.10 / 182**（ac250e7d），无障碍服务在线
- 探针 8 场景回归：N5 零点击、S1 只点一次（`PROBE main skip clicked` 0 次、`retry#` 0 次）、C1 OK-SKIP、
  P1 OK-CLOSE、P3 danger=1 零点击、SD1 selfdrawn-hit OK-CLOSE、U1 update-cancel-hit OK-CANCEL；
  B1 首轮被 SD1 的 10 秒规则冷却挡住（`gate-cd com.test.splashprobe|page-ad-close 8776ms/10000ms`，
  脚本场景间隔不够），单独重跑 B1：`banner-hit … orchard_banner_b` + OK-CLOSE
- dist 清理：删除 0.18.0–0.18.9 共 10 个旧包（回收站），只留 0.18.10

## 0.18.9 - 2026-12-15 · 三条规则作用域闭环（开屏↔页内隔离）

用户要求逐条检查三个作用域不变量：①开屏的自定义规则和内置规则绝不碰页内；②页内采集的规则
不影响开屏；③自定义规则只针对采集的 App。

- **③（已闭环，0.18.1 实现）**：`RuleStore.ruleBelongsToApp = enabled && app==app && activityMatches`，
  包名精确比较；0.18.1 已补 4 条单测 + 真机跨 App 反证（淘宝规则京东/抖音/小米商店零触发）。本轮不动。
- **①/②（原只靠 Activity 区分，有缺口）**：自定义规则只有 `activity` 维度——单 Activity App
  （微博 `MainTabActivity`、迅雷 `MainTabActivity` 等）开屏和主界面同一个类名，开屏采的规则会命中页内、
  页内采的规则会命中开屏；`activity` 为空（App 全局规则）时两个阶段都放行。
- **修复（新增「阶段」标记）**：
  - `SnapshotStore.Meta` / `save()` 记 `splash`（抓快照时是否在开屏窗口，`isSplashNow`）；
  - `SkipAppRule` 加 `splashOnly: Boolean?`（true=开屏专属、false=页内专属、null=旧规则不限制），
    写盘/解析/备份恢复全部带上；
  - `RuleStore.phaseMatches(splashOnly, splash)` + `nodeRulesAsScannerRules`/`pathRules` 加 `splash` 参数
    按阶段过滤；`SnapshotDetailActivity` 生成规则时带上 `meta.splash`，`scopeNote()` 提示阶段；
  - `scanAndAct` 把 `splash` 纳入 `userScannerKey`（单 Activity 同 act 也重建），`tryPathRule` 传 `splash`。
- 内置规则本就在开屏窗口内（`kwSc = if (splash) … else null`）+ `looksLikeMainPage` 文本闸，页内不生效；
  页内几何/横幅/升级/自绘通道本就在 `!splash` 才跑——这两条侧此前已闭环，本轮不改。

### 验证

- 单测 220 → **223 条 0 失败**（`RuleStoreMatchTest` 新增 3 条 `phaseMatches` 用例：旧规则两阶段生效、
  开屏专属只在开屏、页内专属只在页内）；lintRelease「No issues found」；APK 3,198,232 B；
  装机 **0.18.9 / 181**（ac250e7d）
- 探针 8 场景回归全过（N5 零点击、S1 只点一次且 PROBE main skip 0 次、C1/P1/P3/SD1/B1/U1 符合预期）——
  阶段过滤只影响用户自建规则，内置与页内通道零回归

## 0.18.8 - 2026-12-15 · P2-22 轻量优化：事件/主动扫描去重 + NodeFacts.children 缓存子树边

### 做了什么（不动 NodeScanner 判定逻辑，只少读 IPC）

1. **主动扫描 vs 事件扫描去重**（`SkipAccessibilityService`）：`handleEvent` 每次走完 `scanAndAct`
   记 `lastEventScanAt[pkg]`；`activeScan` 在其后 `ACTIVE_SCAN_GAP_MS = 120ms` 内直接跳过。
   开屏 4 秒窗口里事件频繁时，原先主动扫描（每 120ms）与事件扫描（80ms 节流）会把同一棵树
   各遍历一遍；现在事件驱动的页面只走事件那条，完全没事件的静态开屏页仍由主动扫描兜底。
2. **子树边缓存**（`NodeFacts.children` + `NodeScanner`）：`getChild(i)` 也是跨进程调用，
   `NodeFacts` 新增惰性 `children` 列表（逐下标 runCatching，最多 64 个），`NodeScanner` 主 BFS
   与 `neighborHasHint` 的兄弟枚举改用它。`factsCache` 在 `scanAndAct` / `verifySkipOnce` 入口
   清空，因此「开屏窗口里用户规则扫一遍、没命中再跑词表扫描器」的第二次遍历不再重复
   Binder 读子树边与属性——等价于在单次扫描内共享整树快照，但不需要改 `NodeScanner` 的
   判据与点击目标逻辑（判定仍拿真实 `AccessibilityNodeInfo`，零行为变化）。

未做：把 `NodeScanner` 整体改成吃 `Snap` 快照列表的大重构（需 index→节点映射 + 全属性预读，
早退场景反而更慢，风险收益不划算）。

### 验证

- 单测 220 条 0 失败；lintRelease「No issues found」；APK 3,197,284 B；装机 **0.18.8 / 180**（ac250e7d）
- 探针 8 场景真机回归（20:52–20:55，脚本 x186probe3 含唤醒+常亮）：
  N5 零点击（`page-ad-miss splash-skip`）；S1 `SCENE S1 CLICK skip-text-button` 且
  `PROBE main skip clicked` 0 次 / `retry#` 0 次；C1 `OK-SKIP`；P1 `OK-CLOSE`；
  P3 `page-ad-miss danger=1` 零点击；SD1 `selfdrawn-hit → OK-CLOSE`；
  B1 `banner-hit …orchard_banner_close → OK-CLOSE`；U1 `update-cancel-hit → OK-CANCEL`
- 踩坑：首次回归全场景 0 命中，排查是设备息屏（`mWakefulness=Asleep`）→ `rootInActiveWindow`
  全 null、`reject=no-root`。`input keyevent KEYCODE_WAKEUP` + `wm dismiss-keyguard` +
  `svc power stayon true` 后重跑全过；脚本已加唤醒。

## 0.18.7 - 2026-12-15 · codex 审查剩余 P2×11 + P3 文档 + S1 补刀误点（有问题有收益的都处理）

### P2（11 条）

- **P2-12 诊断日志异步化**（`EngineTrace.kt`）：`add()` 不再在调用线程（多在主线程无障碍回调）
  直接 append+flush，改为入有界队列（2000，满则丢最旧）交后台单线程 `engine-trace-io`
  成批写；`exportText()` / `decisionLines()` 先 `flushPending()` 等队列写空；`clearFiles()` 先清队列。
- **P2-13 诊断导出加隐私提示**（`MaintenanceActivity.exportEngineLog`）：导出前弹确认框，说明日志含
  命中时的控件文字 / contentDescription / 资源 id（抓过聊天、账单、验证码页面会一起走）；
  确认后才生成文件并分享（`doExportEngineLog`）。
- **P2-14 升级弹窗精确词 + 危险词补齐**（`PageAdScanner.kt`）：`UPDATE_CANCEL_WORDS` /
  `UPDATE_ACTION_WORDS` 改为**精确短语**匹配（`t in list`，不再 contains：「取消订单」「检查更新内容」
  不算）；容器面积 ≥90% 屏（整页检查更新设置页）不算弹窗；`DANGER_WORDS` 补「删除/卸载/移除/
  清空/格式化/恢复出厂/重置」（注释里写着但表里一直没有）。新增 4 条单测。
- **P2-15 删掉被丢弃的事件声明**（`accessibility_service_config.xml`）：去掉 `typeWindowsChanged`
  （handleEvent 入口本来就丢弃它，配置与行为不符还白收事件）。
- **P2-16 页内弹窗计数按命中位置**（`SkipAccessibilityService.firePageAd`）：冷却键仍 `pkg|page-ad-close`
  按 App 10 秒；次数上限键改为 `pkg|page-ad-close|<命中控件矩形桶>` 各 1 次——单 Activity App 关掉
  一个弹窗后不再整 App 永久 gate-max。`prunePageAdGateKeys` 每包保留最近 24 个。
- **P2-17/18 备份恢复事务化 + manifest 必填**（`Backup.kt`、`RuleStore/KeywordStore.parseForImport/applyImport`、
  `MaintenanceActivity`）：先整份解压+校验+解析（不落盘），都通过才提交；规则/关键字写失败回滚旧文件；
  快照先写 `.staging-<uuid>` 再换入正式目录；manifest.json 必须存在且可解析、app 必须是新标识或旧标识；
  失败返回 `RestoreResult.Failed(reason)`，UI 显示具体原因（不再是「不是可识别的备份」一招通吃）。
- **P2-19 存储读改写同锁**（`RuleStore` / `KeywordStore`）：`read` 及 add/remove/setEnabled/cycleAction/
  setScope/importFrom 全部 `@Synchronized`（与 write 同一把锁，可重入），UI 与服务/备份并发不再丢更新。
- **P2-20 关键字导入规范化**（`KeywordStore`）：新增 `normalizeWords`（trim + 裁 10 字 + 去空 + 去重 +
  截 20 条），`parseOne`（读盘与导入共用）走它，手改/恶意备份不再绕过 UI 限制。
- **P2-21 服务销毁清理**（`SkipAccessibilityService.onDestroy` / `bubbleClicked`）：`mainHandler.removeCallbacksAndMessages(null)`
  + `CaptureBubble.onClick = null`，两处延迟回调入口加 `if (inst == null) return`。
- **P2-22 高频路径**：本轮做了 EngineTrace 异步化（见 P2-12）与 0.18.6 的 factsCache 单次扫描复用；
  整树快照跨扫描器共享属较大重构，暂未做（如实记录）。

### P3 与遗留

- **P3-23**：审查副本漏拷 `gradlew/gradlew.bat/app/proguard-rules.pro` 造成的误报（仓库实际都有），不改。
- **P3-24**：0.18.6 已把两条「已知误杀」改 `assertNull` 并补负向/正例；本轮补 4 条升级弹窗用例（220 条）。
  服务层状态机（PendingSkip / gate / 续窗）仍无 JVM 单测（依赖 Android 运行时），如实记录。
- **P3-25 文档口径修正**：`docs/design.md` 把「当前真正生效的只有两条」改成 0.18.7 的 7 条通道清单；
  `NodeScanner` / `SkipRule` 头部注释同步（规则来源三处 + PageAdScanner 通道）。
- **S1 补刀误点（本轮回归抓到并修）**：点掉开屏后核验时 `p.act` 为空（部分 App WSC 不带类名），
  Activity 变化检查被绕过 → `findBuiltinTarget` 在新页面同一矩形（探针 MainActivity 的「跳过」）判成
  「目标还在」→ 补刀 `retry#2` 用 clickPoint 点中主界面。现在内置规则核验要求**两侧 Activity 都已知且一致**
  才复核（读不到身份就不补点，宁可漏跳）；同时 `maybeReopenAfterHit` 续窗只给类名像开屏/广告/启动页的
  新 Activity（splash/advert/welcome/launch/start/recommend/promo/guide/opening，主界面类名不再续窗）。

### 验证

- 单测 216 → **220 条 0 失败**；lintRelease「No issues found」；APK 3,196,760 B；装机 0.18.7 / 179（ac250e7d）
- 探针 8 场景真机回归全过：N5 零点击（其它窗口闸 `win#335`）；S1 `SCENE S1 CLICK skip-text-button`
  且 **`PROBE main skip clicked` 0 次、`retry#` 0 次**（修复前 0.18.6 两次回归都命中该陷阱）；
  C1 `OK-SKIP`；P1 `page-ad-hit 容器含广告词「立即下载」→ OK-CLOSE`；P3 `page-ad-miss danger=1` 零点击；
  SD1 `selfdrawn-hit → OK-CLOSE`；B1 `banner-hit 横幅关闭钮「…orchard_banner_close」→ OK-CLOSE`；
  U1 `update-cancel-hit → OK-CANCEL`
- 踩坑：`looksLikeSplashAdActivity` 用了块体函数却漏 `return`；Backup 新代码忘记 import；改完即被编译抓出。

## 0.18.6 - 2026-12-15 · codex 全量审查后修 P0×2 + P1×10（误点红线收紧）

### 起因

codex 对源码副本做只读审查（`G:\teleagent工作区\Skip-代码审查报告-codex-20261215.md`，25 条：
P0×2 / P1×10 / P2×11 / P3×3）。用户指示「执行」——按 P0 → P1 顺序修，P2/P3 未动。
全部修复遵循同一方向：**宁可漏跳，不可误点**。真机探针回归时还暴露并修掉一个
0.18.0 遗留的闸门漏洞（见「回归暴露」）。

### P0（阻塞）

1. **`ClickPerformer` 去掉无条件祖先冒泡**（`ClickPerformer.kt`）：以前节点点击失败会
   最多向上试 4 层祖先的 ACTION_CLICK（不看可点/面积/语义）。现在只点给定节点本身，
   失败直接按它自己的中心坐标 `dispatchGesture`，再不行就放弃。点哪个控件由调用方通道闸门决定。
2. **`findClose` / `findBannerClose` 单候选也必须有 close 语义**（`PageAdScanner.kt`）：
   候选必须 viewId 含 close 类片段或自身有文字/desc（`isCloseSemantic`）；无文字、无 desc、
   无 close 类 id 的未知方形图标一律不认（即使容器有广告词）。多条候选全部无语义 → 放弃
   （不再按贴角选）。`findCloseProbe` 新增 `noSem=` 计数。
   - 两条「已知误杀」测试（商品详情「立即购买」+ 无语义图标、首页 banner「立即领取」+ 无语义图标）
     由 `assertNotNull` 改为 `assertNull`；新增「同结构带 close id 仍命中」正例。
   - 旧 PageAdScannerTest 里依赖无语义 X 的 16 条正例给 X 补了 `viewId="com.x:id/iv_close"`
     （仍验几何/证据/位置闸），新增「单候选无语义图标 不命中」「横幅单候选无语义 不命中」。

### P1（10 条）

3. **可点祖先得像按钮**（`NodeGates.buttonAncestorAllowed` + `NodeScanner`）：面积合规之外，
   祖先包围盒不能比命中文字大出一个量级（宽 ≤4 倍、高 ≤2.2 倍）；一条 1080×180（7.4% 屏）
   的横幅/整张卡片不再是落点。用户规则 `maxAreaRatio` 0.3 → 0.12（与内置同值）。
4. **`PendingSkip` 完整身份校验**：路径规则记 `winId` + 节点类名 + 矩形桶，核验按记录窗口
   查路径并比对类名+矩形桶；用户规则核验比对 Activity（已知时）+ 矩形桶。任一不符 = 目标已消失，不补点。
5. **`ACTION_BACK` 不再退化成坐标补点**：`PendingSkip.action` 记录动作；核验发现目标还在时
   返回键规则直接 giveup，不走 `clickPoint`。
6. **方向不一致直接停用规则**（`SkipRule.zoneMismatch` + `RuleStore` + `NodeScanner`）：
   以前横竖屏不一致时 `zone` 被清成 null 当成「无位置约束」，同名文字全页可命中；
   现在整条规则本轮拒绝（宁可漏跳）。
7. **`hasAdEvidence` 短数字不再单独算广告证据**（`SkipAccessibilityService`）：1~3 位纯数字
   只有同页出现「跳过/关闭」类文案（倒计时语境）才算；页码/价格/未读数不再绕过 `userfree` 主界面保护。
8. **`gate` 拆成检查/记账**（`gate` + `commitGate`）：只有动作成功后才 `lastAt/count++`；
   证据检查失败、`ACTION_NONE`、重复点击、点击失败都不再消耗次数/冷却（页内规则 maxCount=1
   以前失败一次就永久挡住当前页面）。三处调用点（用户/内置、页内/横幅/升级/自绘、路径规则）同步改。
9. **页内延迟扫描服从全局冷却与 `pending`**（`schedulePageAdSweep`）：排队时记 Activity 与
   根窗口指纹；回调时若「核验中 / 全局同 App 4 秒冷却内 / Activity 变 / 根窗口变」→ 放弃；
   页面变化时给新页面重新排一次（每包最多 2 次，避免启动窗口→内容窗口瞬态切换把页内检测永久错过）。
10. **`NodeFactsCache` 只在单次扫描内复用**（`NodeFacts.kt` + `SkipAccessibilityService`）：
    `scanAndAct` / `verifySkipOnce` 入口清缓存，TTL 1200 → 400ms；不再跨事件复用单 Activity
    页面里的旧文本/旧坐标。
11. **`findSelfDrawnClose` 必须有广告证据**：容器子树内出现广告词（抖音原弹窗「…『券红包』中」
    含「红包」）或广告 SDK 资源名前缀才走；无证据一律不点。探针 SD1 增加 desc「收下后将放入「券红包」中」
    复刻真实证据；新增两条单测（无证据不命中 / SDK 前缀仍命中）。

### 回归暴露（不在 codex 清单）

- **同包「其它窗口」路径没有主界面闸**：N5 探针（可滚动列表 + 右上「跳过」）在 0.18.6 首轮回归
  被 `win-scan #175 → win-hit → match HIT「跳过」→ SCENE N5 CLICK WRONG-APP-SKIP`。
  `scanAndAct` 里同包其它窗口的 `kwSc` 分支没判 `isSplashTextRule + inAppPage(r0)`，
  只用主窗口 root 判。已给其它窗口补同一道闸；复测 N5 只出 `splash-text-in-app …（win#259）`、零点击。
- 已知遗留（0.17.53 续窗的既有行为，非本次引入，未改）：点掉开屏后同包 6 秒内换 Activity
  会再开一轮热窗口；探针 MainActivity 的「跳过」陷阱在 S1 场景会被第二次点中
  （`PROBE main skip clicked`，0.18.3 的旧日志同样出现）。是否收紧续窗待定。

### 影响面与验证

- 单测 208 → **216 条 0 失败**（含改判 2 条、新增 10 余条负向/正例）；lintRelease 零 issue；
  APK 3,191,916 B；装机 **0.18.6 / 178**（ac250e7d）
- 探针（重新构建，SD1 带广告词）真机 8 场景回归全过：
  N5 `splash-text-in-app(win#259)` 零点击；S1 `SCENE S1 CLICK skip-text-button`；
  C1 `OK-SKIP`；P1 `OK-CLOSE`（`page-ad-hit 容器含广告词「立即下载」`）；
  P3 `page-ad-miss … danger=1` 零点击；SD1 `selfdrawn-hit → OK-CLOSE`；
  B1 `banner-hit 横幅关闭钮「…orchard_banner_close」→ OK-CLOSE`；U1 `update-cancel-hit → OK-CANCEL`
- 踩坑：B1 首轮回归被 `page-ad-defer … 根窗口已换` 拦（探针 B1 无延迟弹窗，第一次排程的根
  是启动窗口，随后换成内容窗口又没有新事件）；改成「页面已换 → 重排最多 2 次」后通过。
  P1/SD1/B1/U1 连续跑时注意页内规则 10 秒冷却，场景间隔要 ≥13 秒。

## 0.18.5 - 2026-12-15 · 应用升级弹窗识别「取消」并点击（迅雷 XUpgradeActivity 那类）

### 起因

用户：各种 App 里弹「升级 App」的弹窗也是广告，要识别「取消」按钮而不是点「安装」。
18:38 迅雷冷启动出现过 `com.xunlei.upgrade.XUpgradeActivity`（截图：「UPGRADE / 新升级！/ 发现新版本 /
修复一些问题 / 取消 | 安装」，卡片约 75%×31% 屏），0.18.4 没有这条通道 → 无动作（也没误点安装）。

### 改了什么

`PageAdScanner.findUpdateCancel(nodes, w, h)`（新函数，纯文本结构判定，不碰几何阈值）：
1. 找一个可见节点文本（≤16 字）含 `UPDATE_TITLE_WORDS`（发现新版本 / 新版本 / 版本更新 / 版本升级 /
   升级到最新 / 升级新版本 / 更新提示 / 应用更新 / 软件更新 / 发现更新）；
2. 从它沿 parent 往上逐层找祖先容器，取最小满足的：
   - 子树里有一个**可点**升级 CTA（`UPDATE_ACTION_WORDS`：立即升级 / 立即更新 / 去升级 / 立即安装 /
     升级 / 更新 / 安装 …）——这是不能点的那个；
   - 子树里有**可点**取消类按钮（`UPDATE_CANCEL_WORDS`：取消 / 暂不升级 / 暂不更新 / 暂不 / 以后再说 /
     下次再说 / 稍后再说 / 稍后升级 / 稍后 / 暂缓 / 不了 / 忽略 / 关闭）；取消候选须唯一，
     存在唯一精确「取消」时优先；「暂不更新」含「更新」二字仍先判为取消；
   - 容器无危险词（复用 `hasDangerWord`：登录/支付/隐私/权限/删除/卸载…）、无页面控件
     （EditText/SearchView/RecyclerView，排除列表/表单）、不含 WebView（排除网页版升级页）。

服务层 `tryPageAdClose`：banner → **findUpdateCancel** → findClose → findSelfDrawnClose；
命中后 `firePageAd(..., tag="update-cancel")`，`update-cancel-hit <pkg> 升级弹窗(标题「…」→ 点「取消」)`。

### 影响面

- 只在「升级标题 + 升级 CTA + 唯一取消钮」三者同时存在且无危险词时点取消；普通确认弹窗
  （取消/确定，无升级标题）、应用商店「应用升级」列表页（升级/忽略本次，无升级标题）都不命中
- 单测 196 → **208 条 0 失败**（12 条新用例：迅雷形态正例 / 普通确认弹窗 / 无 CTA / 无取消 /
  危险词 / RecyclerView / WebView / 两个取消候选无精确取消 / 精确取消优先 / 暂不更新仍算取消 /
  应用商店升级页 / 空树）；lintRelease 零 issue；APK 3,188,788 B；装机 0.18.5 / 177（ac250e7d）

### 真机验证（18:47–18:49，0.18.5 / 177，探针新增 U1 场景）

U1 = 迅雷 XUpgradeActivity 形态复刻（卡片：「新升级！」「发现新版本」「修复一些问题」+ 左下「取消」+
右下「安装」；分别打 OK-CANCEL / WRONG-INSTALL / WRONG-CARD）：

```
SCENE U1 CLICK OK-CANCEL
update-cancel-hit com.test.splashprobe 升级弹窗(标题「发现新版本」→ 点「取消」)
page-ad-hit com.test.splashprobe
```

无 WRONG-INSTALL / WRONG-CARD → 点中的是「取消」。

真机迅雷：0.18.5 装机后 6 次冷启动未再现 XUpgradeActivity（18:38 那次是 0.18.4），线上命中待再现确认。
踩坑：18:49 迅雷自行调起小米安装器（`START … content://com.xunlei.downloadprovider.XUpgradeFileProvider/...
cmp=com.miui.packageinstaller/.InstallStart`，callingPackage 迅雷）弹出「已升级防护能力 / 知道了」；
引擎未点（`page-ad-miss com.miui.packageinstaller shapes=0 words=了解更多`），未误触。

## 0.18.4 - 2026-12-15 · 横幅通道支持「无广告词的自营推广条」（小米商店果园横幅）

### 起因

用户截图 18:16 小米应用商店「应用升级」页顶部「种果树，领水果」横幅（截图 + `cur_ui.xml` 实测）：
✕ = `com.xiaomi.market:id/orchard_banner_close`，ImageView 可点、无文字/desc，**96×66（宽高比 1.455）**；
所在卡片 `RelativeLayout [36,321][1184,537]` = 1148×216、**7.5% 屏**、贴顶 15.8%，可点（整卡进活动）。
0.18.3 没关的原因：容器 7.5% < 弹窗 22% 门槛；横幅通道要看 AD_WORDS，但卡片文字
（种果树，领水果 / 多种好礼任你选… / 去果园）**一个词都不在表里**；✕ 的宽高比 1.455 也超 1.43 上限。
用户明确：这种自营推广弹窗也属于广告，要自动识别并自动关闭。

### 改了什么（`PageAdScanner`）

1. `findBannerClose` 增**无广告词路径**：容器子树有 viewId 含 `banner` 的节点（`bannerIdIn`）
   即视为横幅证据；此路径下候选 ✕ 必须 **viewId 含 close 类语义（CLOSE_ID_HINTS）且唯一**
   （有多个 close 语义候选就不动），置信度不够的候选（无 id、只有文字）一律不认。
2. 带 close 语义 viewId 的候选宽高比上限放宽到 `BANNER_CLOSE_MAX_ASPECT = 1.60`
   （只对这类候选；其余仍 0.70–1.43）。横幅原有 4 道闸（满宽 85% / 高 2.2–12% / 贴顶底 20% /
   无危险词 / 无页面控件）不变。
3. `bannerProbe` 增 `banner=<viewId>` 字段；无广告词但带 banner 语义的条也出 `strip-miss` 行（此前直接静默）。

### 影响面

- 有广告词的横幅路径逻辑不变（淘宝消费券横幅等原有用例全部照旧通过）
- 无词路径最坏情况是关掉一条带 close 关闭钮的自营推广横幅——点的是明确的关闭控件，不跳转不误点按钮
- 单测 189 → **196 条 0 失败**（7 条新用例：正例命中 / 探针输出 / 无 banner 语义拒绝 / 危险词拒绝 /
  close 候选不唯一拒绝 / 无 close 语义拒绝 / 宽高比 1.82 拒绝）；lintRelease 零 issue；
  APK 3,187,208 B；已装机 0.18.4 / 176（ac250e7d）

### 真机验证（18:28，0.18.4 / 176，探针新增 B1 场景）

B1 = 小米果园横幅等比复刻（卡片 1148×216 贴顶 14.7% + 图标 + 两行文案 + 去果园 + ✕ 96×66
id=`orchard_banner_close`），冷启动：

```
hot-close com.test.splashprobe scans=31 hits=0
SCENE B1 CLICK OK-CLOSE
banner-hit com.test.splashprobe 横幅关闭钮「com.test.splashprobe:id/orchard_banner_b」
page-ad-hit com.test.splashprobe
```

无 `WRONG-CARD` / `WRONG-BTN` → 无词路径在真机命中并点中 96×66 的 ✕。

### 踩坑

- 单测反例里 CTA 文案写成「去逛逛」会命中 AD_WORDS（`去逛逛` 在表里），反例变正例 → 用「去看看」
- `bannerProbe` 的 `banner=` 取子树遍历到的第一个含 banner 的 viewId（可能是 icon 不是 close），只作诊断
- 小米商店 0.18.4 装机后重进「应用升级」时 18:25:18 出了 `banner-hit com.xiaomi.market 横幅含广告词「下载」`，
  随后页面不再见果园横幅；该次走的是旧有词路径（横幅内容轮换/未核实是哪个节点），无词分支的线上命中
  待横幅再现时确认

### 边界确认（迅雷实测后，用户 18:40 拍板）

- 迅雷 25.3.50.336 冷启动：开屏「跳过 5」/「5 | 跳过」5 次全部 `splash-common-text` 命中并跳过；
  隐私协议弹窗、升级弹窗（取消/安装）均未误点。
- 出现过一次旺脉 SDK 开屏广告（`WMPortraitActivity`）：`page-ad-miss … shapes=1 … danger=1`，
  因披露条「应用权限｜隐私政策｜功能介绍」命中 DANGER_WORDS（隐私/权限）未关。
  **用户决定：这类带 隐私政策/应用权限 披露条的开屏广告不放行**（危险词闸对开屏/页内一律生效，不开口子）。
  本次无代码改动。

## 0.18.3 - 2026-12-15 · 新增「自绘整图弹窗」通道：抖音商城狂欢季消费券弹窗

### 起因

用户给了抖音商城打开后的弹窗截图；真机复现并 dump 成功：容器 `desc="弹窗"` [0,0][1220,2423]
（89.3% 屏），子树 12 节点**全部 clickable=false**，✕ 是 `ImageView [1064,1195][1168,1274]`
（104×79，无文字/desc），文字全是图，树里读不到任何广告词。现有 findClose 要求可点 → 永远关不了。

### 改了什么

`PageAdScanner.findSelfDrawnClose(nodes, w, h, adPrefixes)`（新通道，不改 findClose 一行）：

1. 找 visible、text/desc 含「弹窗」、面积 ≥ `SELF_DRAWN_MIN_AREA = 0.20` 屏的容器
2. 容器**无危险词**、且子树**没有任何可点节点**（有 → 普通弹窗，交回 findClose）
3. 容器内找无文字/desc 的 ImageView：尺寸 2.5%–16% 短边、宽高比 0.70–1.43、
   落在某 22–88% 祖先容器的角部（`inCorner`），同 bounds 去重
4. 取最接近 1:1 的那个 → `Hit`

服务层 `tryPageAdClose`：banner → findClose → **findSelfDrawnClose**（tag=`selfdrawn`）。
动作复用 `firePageAd` → `ClickPerformer.click(node)`：不可点节点会自然落到
`dispatchGesture` 点中心（实测 `input tap 1116 1234` 能关掉这个弹窗）。

### 影响面

- 现有通道零改动（只加分支）；仅当「弹窗」容器子树全无 clickable 才走这条
- 已知残余风险：desc="弹窗" 的其它弹窗（隐私/青少年/支付）若文字也读不到，危险词闸拦不住
- 单测 183 → **189 条 0 失败**（6 条新用例：正例命中 / 有可点节点不走 / 危险词拒绝 /
  无弹窗描述拒绝 / 中央小图拒绝 / 带文字 ImageView 拒绝）；lintRelease 零 issue；
  APK 3,186,532 B；已装机 0.18.3 / 175
- 用真实 dump（380 节点）核对：弹窗子树 12 节点、clickable=0、无危险词、合格无字 ImageView
  只有 ✕（104×79，aspect 1.32，其余是 1220×1286 / 1220×222 被尺寸/宽高比排除）

### 真机验证（16:37，0.18.3 / 175，探针 SD1）

抖音商城弹窗关掉后当天不再出现（重进商城无弹窗），改用探针新增场景 **SD1** 复刻同一形态：
容器 `contentDescription="弹窗"` 全屏、内层 FrameLayout `desc="活动卡片"`（66% 屏，作为中间容器）、
右上 102×78 无文字 ImageView 仅用 `OnTouchListener`（不设 clickable → 无障碍 clickable=false）。
冷启动 SD1（先回桌面再起，避免抖音残留在前台干扰）日志：

```
hot-close com.test.splashprobe scans=30 hits=0
selfdrawn-hit com.test.splashprobe 自绘弹窗(「弹窗」容器内无文字方形小图)
page-ad-hit com.test.splashprobe
SCENE SD1 CLICK OK-CLOSE
```

→ 新通道在真机上命中、dispatchGesture 点中不可点 ImageView 中心并关掉弹窗。

踩坑：SD1 初版没给内层 FrameLayout 加 desc → 引擎树里只剩 3 个节点（内层容器被无障碍折叠），
`nearestContainer` 找不到 22–88% 祖先 → 不命中；加 `desc="活动卡片"` 后树里可见才通过。
另：跑探针前若抖音在前台，切到探针后引擎会误把抖音当热窗口（`hot-open com.ss.android.ugc.aweme`），
P1 那次因此没过——先 `KEYCODE_HOME` 再起场景即可。


## 0.18.2 - 2026-12-15 · 页内弹窗通道加「为什么没关」诊断行 page-ad-miss

### 起因

0.17.89–0.18.1，页内几何通道（`findClose`）**在真实 App 上一次都没命中过**（成功案例只有合成探针
P1/P3/P4），而它没命中时不打任何日志——「是页面没有可点的小方块」还是「有候选、被哪道闸拦了」
只能靠重新抓 dump 反推，和 0.17.98 之前的横幅通道一模一样的盲区。

### 改了什么（判定逻辑零改动）

1. `PageAdScanner.shapeOkOf(nodes, minSide, maxSide)`：把 `findClose` 里那坨「可见+可点+尺寸+方形+文字≤4
   且为关闭词」的内联 filter 抽出，`findClose` 与探针共用，防止两边漂移。
2. `PageAdScanner.findCloseProbe(nodes, w, h, adPrefixes)`：一行现场
   `shapes=N words=W pick=P rej(notClose=… noBox=… danger=… pageCtl=… list=… noEv=…)`
   - `shapes`：几何像 ✕ 的节点数（含被语义闸驳回的）；0 = 页面没有可点小方块（图片/自绘）
   - `words`：shapes=0 时页面上命中的第一个广告词；shapes=0 且无广告词 → 返回 null（普通页面不落日志）
   - `pick`：过了全部闸的候选数（>0 说明 findClose 本该命中 → 选优阶段 bug）
   - `rej`：各被哪道闸拦下（notClose 语义 / noBox 找不到容器 / danger 危险词 / pageCtl 页面控件 /
     list 列表卡 / noEv 无广告证据）
3. 服务层 `probePageAdMiss`：只在 `findClose` 返回 null 的路径调用，同包 **10 秒一条**
   （`STRIP_PROBE_GAP_MS`），日志 `page-ad-miss <pkg> …`。

### 影响面

- 只是新增日志 + 等价的 filter 抽取；命中/误点行为不变
- 单测 179 → **183 条 0 失败**（4 条新用例：普通页返回空 / 有词无候选 shapes=0 / 能命中时 pick=1 /
  小方块无容器 noBox=1）；lintRelease 零 issue；APK 3,185,484 B
- 已装机 0.18.2 / 174（ac250e7d）

### 真实采样（0.18.2 / 174，11:44–11:47，4 个 App × 3 次冷启动 = 12 次）

| App | page-ad-miss（每次一致） | 形态/被哪道闸拦 |
|---|---|---|
| 淘宝 ×3 | `shapes=3 words= pick=0 rej(danger=3)` | 3 个可点小方块所在容器含「搜索」等危险词 → danger 全拦 |
| 京东 ×3 | `shapes=3~4 … rej(noBox=3~4)` + `strip-miss`（红包条，cands=0） | 小方块找不到 22–88% 屏的容器 |
| 抖音 ×3 | `shapes=2~3 … rej(noBox=2~3)` | 同上 |
| 小米商店 ×3 | `shapes=6 … rej(pageCtl=6)` | 容器含 RecyclerView → pageCtl 闸全拦 |

- **12 次冷启动 0 次出现可被页内通道关闭的弹窗**：`page-ad-hit` 0、`pick=0` 恒成立
  （说明没有「本该命中却没命中」的选优 bug）
- 结论：**判定逻辑不需要调整**；每条候选都是被现有闸正确拦下的
- 另：淘宝的消费券横幅本轮 3 次冷启动都没再出现（昨天连点 3 次后已消失），故无 banner-hit

### 定向采样第 2 轮（12:35–12:45）：抓到真实页内弹窗，但没关掉，也未 0→1

淘宝首页点「红包签到」→ 约 8~10 秒后弹出绿色大卡片「送你30元提现机会 · 開 · 本次提现不消耗元宝」，
卡片**下方正中一个灰色圆圈 ✕**（屏幕坐标约 (603,1918)）。当时日志与其几何：

- `page-ad-miss com.taobao.taobao shapes=2 words= pick=0 rej(noBox=1 noEv=1)`
  → 两条形态合格的小方控件：一条找不到 22~88% 容器（noBox），一条容器无广告证据（noEv）
- 截图量：绿卡约 692×996 px ≈ **20.8% 屏面积**（差一点没进 22% 门槛）；卡片内文字较多
  （「送你30元提现机会 / 支持支付宝提现 / 本次提现不消耗元宝」）→ 既非纯图、也没命中 AD_WORDS
  → **即便把门槛放到 20% 也过不了证据闸**，所以判定不改
- 想拿节点树时 `uiautomator dump` 连续 3 次 `could not get idle state`（页面有动画），没抓到 XML；
  随后 force-stop 重进页面弹窗不再出现（疑似每日一次），无法复现
- 再试：淘金币页（点签到后只出「送你补签卡2张 … 关闭 | 4s」横条，不是圆圈 ✕）；
  京东「我的」→「权益中心」（签到开盲盒 一键领取）无圆圈 ✕ 弹窗；`strip-miss` 红包条照旧 cands=0

**结论：页内通道真实命中仍为 0；判据不改（依据不足）。下次碰到带 ✕ 的真实弹窗，第一时间开悬浮球
「抓」存快照（appops allow + 规则页开关）拿节点树，再谈是否调门槛。**

### 定向采样第 3 轮（15:54–15:58）：抖音商城「狂欢季消费券」弹窗 —— 自绘整图，当前判据关不了

用户截图 + 真机复现：抖音 → 顶部「商城」→ 弹出「年终狂欢季 / 恭喜获得狂欢季消费券」（420元 3张 / 450元 /
领取并使用），右上角一个灰色圆圈 ✕。`uiautomator dump` 成功拿到树（130 KB / 380 节点），结构：

- 弹窗容器：`ViewGroup desc="弹窗"` `[0,0][1220,2423]`（≈89.3% 屏），子树 12 个节点
- **12 个节点全部 `clickable=false`**；✕ 是 `ImageView [1064,1195][1168,1274]` 104×79，无 text/desc；
  「领取并使用」是 `ViewGroup [330,2038][890,2194]`，也不可点
- 树里没有任何「狂欢季 / 消费券 / 420」文本（都是图/自绘），只有一句 `desc="收下后将放入『券红包』中"`
- 手动 `input tap 1116 1234`（✕ 中心）→ 弹窗关闭，说明**坐标点击有效**（`ClickPerformer` 有 `dispatchGesture` 兜底）

**为什么现在不会关**（三道都挡）：
1. `shapeOk` 要求 `clickable==true` → 整个弹窗没有可点节点，0 候选；
2. 容器 89.3% 屏 → 超 `MAX_CONTAINER_AREA 88%`，又不到 92% 全屏兜底；
3. 无广告证据（文字读不到，`AD_WORDS` 全不命中）。

要支持这一类「自绘整图弹窗」需新开一条通道（不改现有 findClose）：容器 desc 含「弹窗」+ 无危险词 +
容器内无文字 ImageView 方形小图（2.5–10% 短边、aspect≈1）取右上角 → 用 dispatchGesture 点中心。
风险：desc="弹窗" 的其它弹窗（隐私/青少年/支付）文字读不到时危险词拦不住。**待用户定是否做。**

### 快照点选主流程自测（11:48–11:53，0.18.2）

| 步 | 操作 | 结果 |
|---|---|---|
| 1 | appops 授权 `SYSTEM_ALERT_WINDOW allow`（默认 ignore）+ 规则页开「抓取悬浮窗」 | 屏幕右侧出现绿色「抓」 |
| 2 | 淘宝首页停留 6s → 点悬浮球 (1111,1089) | `snapshot saved …1797306653667_com.taobao.taobao nodes=104 1220x2712` |
| 3 | 规则页 → 快照区「淘宝 1 份」→ 点开 SnapshotDetailActivity | 显示节点列表（排序：跳过/关闭类 → 可点 → 面积） |
| 4 | 选 #90 FrameLayout 说明「搜索」(位置 961,256 218×98) → 生成跳过规则 | 确认框：命中 2 个节点（#88/#90）、位置 宽78–96% 高9–13%、只在这一页生效（Welcome） |
| 5 | 保存 | `rule-gen app=com.taobao.taobao id=2fdaf749… text=搜索 zone=0.7877,0.0944,0.9664,0.1305 action=click` |
| 6 | 冷启动淘宝 | `match com.taobao.taobao 235ms: HIT「搜索」218x98 规则=user:2fdaf749…` → 前台变 `SearchActivity` |
| 7 | 清理：删规则 → 删快照 → 关悬浮窗 → appops 还原 ignore | 规则页回到「还没有自建规则 / 还没有快照」 |

踩坑：
- 悬浮球中心 = (屏宽−球宽−2×pad+球宽/2, 300dp + 球高/2) ≈ (1111,1089)。按缩略图目测的
  (1118,1001) 偏上 88px，落在球外 → 点到了背后的淘宝 banner，跳去活动页。
- 悬浮窗开关需要 `appops set com.noteatoranges.skipad SYSTEM_ALERT_WINDOW allow`，测完记得还原。

## 0.18.1 - 2026-12-15 · 补「用户规则 App 隔离」单测：淘宝规则只在淘宝生效

### 用户问：「淘宝自定义的规则就只在淘宝生效，这个测试过没有」

**答：此前没有。** 代码确实按 `it.app == app` 过滤（0.10.0 起，`forApp` /
`nodeRulesAsScannerRules` / `pathRules` 三处各写一遍），但单测只覆盖
`RuleStore.activityMatches`（页面/Activity 这一维），**包名这一维没有测试**；
真机上也没做过跨 App 反证。

### 改了什么

把三处 inline 过滤抽成一个纯函数：

```kotlin
fun ruleBelongsToApp(rule: SkipAppRule, app: String, activity: String?): Boolean =
    rule.enabled && rule.app == app && activityMatches(rule.activity, activity)
```

`forApp` / `nodeRulesAsScannerRules` / `pathRules` 全部改调它（行为等价，只是不再三份拷贝）。

### 新增 4 条单测（RuleStoreMatchTest）

| 用例 | 断言 |
|---|---|
| 淘宝规则只在淘宝生效 京东抖音小米都不命中 | 同包 ✓；`com.jingdong.app.mall` / `com.ss.android.ugc.aweme` / `com.xiaomi.market` 全 ✗ |
| 包名精确比较 前缀或加后缀都不认 | `com.taobao.taobao.lite`、`com.taobao`、`com.taobao.taobao2` 全 ✗ |
| 停用的淘宝规则在淘宝也不命中 | enabled=false → ✗ |
| 绑定了页面的淘宝规则只在淘宝那一页生效 | 同包同 Activity ✓；同包别页 ✗；别包同名 Activity ✗ |

单测 175 → **179 条 0 失败**；lintRelease 零 issue；APK 3,184,132 B；提交后已装机（0.18.1 / 173）。

### 真机跨 App 反证（2026-12-15 11:00，0.18.1 / 173，已完成）

路由：release 包不可 `run-as`、Activity 均未导出 → 走 App 自己的备份恢复入口：
`adb push` 一个自造备份 zip 到 `/sdcard/Android/data/com.noteatoranges.skipad/files/backup/`
→ App「设置 → 数据与维护 → 恢复最近一次备份 → 恢复」。

**规则 1**：`app=com.taobao.taobao`、`activity=com.taobao.tao.welcome.Welcome`（淘宝首页实际 Activity）、
`textContains=搜索`、action=click。

| 冷启动 | 日志 | 结果 |
|---|---|---|
| 淘宝 | `match com.taobao.taobao 313ms: HIT「搜索栏」646x104 规则=user:tb-search-isolation-test` → `hot-hit … 1375ms` | ✅ 命中并点击，前台变成 `com.taobao.search.uniform.SearchActivity` |
| 京东（首页右上同样有「搜索」） | 用户规则相关行 **0** | ✅ 未触发，前台仍是 `.MainFrameActivity` |
| 抖音 | 用户规则相关行 **0** | ✅ 未触发 |
| 小米商店 | 用户规则相关行 **0** | ✅ 未触发 |

**规则 2（排除混淆的负向对照）**：`app=com.taobao.taobao`、`activity=MainFrameActivity`（京东首页 Activity 后缀对得上）、
`textContains=搜索` → 京东冷启动 **0 行**触发。即 activity 和文字都对得上时，因 `app != app` 仍不生效；
在淘宝它也不命中（activity 是 Welcome）。两次冷启动淘宝都是规则 1 命中、规则 2 不动。

**清理**：恢复空 `rules.json` 备份 → 「已恢复：规则 0 条」；删掉 backup 目录下本次产生的 6 个 zip；
设备回到 0 条用户规则、0 关键字、0 快照。

### 踩坑（手改备份这条路）

1. 在 `/sdcard/Android/data/<pkg>/files` 下用 `adb shell mkdir` 建 `backup/`，目录属主是
   `shell:ext_data_rw` → App 的 `listFiles()` 返回 null，点「恢复最近一次备份」toast
   「backup 目录里还没有备份文件」。**必须先让 App 自己「导出备份」一次**把目录建出来
   （owner `u0_a280`），再 push 的 zip 才看得到。
2. `adb push` 保留源文件 mtime（10:55）→ `latestBackup()` 按 mtime 选到了 App 自己 10:57
   那份旧备份。`adb shell touch` 更新 mtime 后才是最新。
3. 「恢复最近一次备份」与「从备份恢复（SAF）」是两个入口，前者只读 backup 目录里 mtime 最新的 zip。
4. 点完 tab 立刻 `uiautomator dump` 可能还是旧页（截图已是新页）；以截图为准再决定下一步。

## 0.18.0 - 2026-12-15 · 内置「跳过」文本规则加主界面闸：页内跳过关键字不点

### 用户要求（2026-12-15）

> 开屏跳过的规则不能误碰页内跳过的关键字。

### 破口在哪

开屏窗口是**按时间**算的：切到 App 起 4 秒（`SPLASH_WINDOW_MS`），只有真的点掉过一次
才提前关。这 4 秒里 App 完全可能已经进到首页 / 引导页 / 列表页——那些页面上照样有
「跳过」两个字（引导页的「跳过」、视频页的「跳过片头」、列表标题里的「跳过」）。
`kwSc` 在 `splash == true` 时无条件跑，命中就点。

0.17.99 加的「页内通道见跳过就让位」只管页内通道（`PageAdScanner`），
**管不到**开屏这条内置词表通道——用户这句话正好点在剩下的半个口子上。

### 改了什么

`NodeGates.looksLikeMainPage(nodeCount, classNames)`（纯函数，可单测）+ 服务层
`inAppPage(root)` 采样，命中内置文本规则时先过这道闸：

```kotlin
if (kwHit != null && isSplashTextRule(kwHit.second.id) && inAppPage(root)) {
    traceD("splash-text-in-app $pkg 规则=${kwHit.second.id} 页面像主界面，不点")
    dbg = "reject=splash-text-in-app 规则=${kwHit.second.id}"
} else {
    hit = kwHit
}
```

判据（任一即判「像主界面」）：

| 闸 | 条件 | 依据 |
|---|---|---|
| 节点数 | 前 60 个节点内数到 > 40 | 与 USERFREE_MAINSCREEN_NODES 同阈值；开屏页个位数，主界面几十上百 |
| 滚动容器 | RecyclerView / ListView / ScrollView / ViewPager | 开屏是整屏一张图，没有列表 |
| 输入框 | EditText / SearchView / AutoCompleteTextView | 开屏不会让你打字 |

只管两族规则：`splash-common-text`、`splash-countdown-*`。
`ad-skip-viewid` / `ad-sdk-viewid` 这类 **viewId 规则不放这道闸**——`tt_splash_skip_btn`
这种名字本身就是强证据，不靠猜。

### 影响面

- 开屏页（S1/C1 等：3~10 个节点、无滚动容器）判定不变，照常命中
- 主界面/列表页/引导页上的「跳过」文字：4 秒窗口内不再被点
- 漏跳代价：如果某 SDK 的开屏页带滚动容器或节点 > 40，它的文本规则会被挡住（viewId 规则仍生效）
- 单测 169 → **175 条 0 失败**（NodeGatesTest 新增 6 条：开屏页不判主界面 / 超阈值 /
  正好等于阈值 / 滚动容器 / 输入框 / 类名大小写与包前缀）
- lintRelease 零 issue；APK 3,184,240 B

### 真机验证（2026-12-15 07:45，0.18.0 / 172 已装机）

装了 Skip 0.18.0 + 新探针（含 N5），按场景跑：

| 场景 | 日志 | 结论 |
|---|---|---|
| **N5** 可滚动列表 + 右上「跳过」可点文字 | 反复 `splash-text-in-app … 规则=splash-common-text 页面像主界面，不点`，`hot-close scans=30 hits=0`，**无 `WRONG-APP-SKIP`** | ✅ 页内跳过文字不再被开屏规则点 |
| S1 纯文字「跳过」（无滚动容器、个位数节点） | `HIT「跳过」264x132 规则=splash-common-text` → `SCENE S1 CLICK skip-text-button` | ✅ 开屏文字跳过照常 |
| C1 穿山甲开屏（tt_splash_skip_btn） | `规则=ad-skip-viewid` → `SCENE C1 CLICK OK-SKIP` | ✅ viewId 规则不受闸影响 |
| P1 页内广告卡片 | `page-ad-hit 容器含广告词「立即下载」` → `OK-CLOSE` | ✅ 页内照常关 |
| P3 权限框 | 只 `page-ad-defer`，无 hit、无点击 | ✅ 不碰 |

探针 N5 场景源码：`SplashProbe/SceneActivity.java`（`buildN5`），可点「跳过」点了会打
`WRONG-APP-SKIP`——本轮该标记一次都没出现。

## 0.17.99 - 2026-12-14 · 开屏「跳过」与页内「圆圈 ✕」显式分开

### 用户提的规则（原话意思）

> 正常 App 的开屏广告可能有「跳过」文字；程序内的圆圈里一个叉是没有跳过文字的，这一点要区分。

这句在代码里原来只是**隐式**成立的：开屏那条通道靠词表（跳过/跳过广告/跳过 3），
页内通道靠几何（大容器 + 小方形 X + 广告迹象），两条互不引用。但有一个破口——
`CLOSE_WORDS` 里本来就含「跳过」「跳过广告」，因为有些 App 的 ✕ 就是写着跳过。
于是「整屏大图 + 方形跳过按钮」在形态上**同时**满足页内判据（大容器 + 大图 + 小按钮），
一旦开屏窗口漏判（WSC 迟到、SDK 换窗口），页内通道会把它点掉：结果虽然也是关掉，
但记错通道、绕开热窗口预算，还可能和开屏通道抢同一颗按钮。

### 改了什么

`PageAdScanner.findClose` 开头加一道语义闸：

```kotlin
private val SPLASH_SKIP_TEXT = Regex(
    "^(跳过|跳过广告|skip)(\\s*\\d+\\s*[sS]?)?$|^\\d+\\s*[sS]?\\s*(跳过|skip)$",
    RegexOption.IGNORE_CASE,
)
if (looksLikeSplashSkip(nodes)) return null
```

只认**整串就是跳过**的节点（跳过 / 跳过 3 / 跳过广告 / 5s 跳过 / skip）。
含「跳过」的长文案（「跳过此步骤」「如何跳过开屏广告的 5 种方法」）不触发，
向导页、教程页的 X 仍归页内通道。

### 影响面

- 页内通道在「页面上有跳过语义」时整页让给开屏通道，判定更保守（宁可漏跳）
- 横幅通道不受影响
- 单测 166 → **169 条 0 失败**，新增三条：
  `开屏页有跳过文字 整页让给开屏通道 不命中`（含对照组：同样几何、页面无跳过时照常命中）、
  `跳过 3 这种带计数的跳过也算开屏 不命中`、`向导页文案里含跳过二字 不整页让出 弹窗照常命中`
- **做过变异验证**：把这道闸注释掉重跑，`PageAdScannerTest` 38 条里 1 条失败
  （正是那条开屏反例），说明测试不是空转；恢复后全绿
- lintRelease 零 issue；APK 3,183,100 B

### 真机回归（0.17.99 / 171，ac250e7d）

| 场景 | 日志 | 结论 |
|---|---|---|
| P1 居中卡片 + 立即下载 + 右上 ✕ | `page-ad-hit 容器含广告词「立即下载」` → `SCENE P1 CLICK OK-CLOSE` | ✅ 页内照常关 |
| P3 权限框 / P4 设置已保存 | 只有 `page-ad-defer 开屏窗口内`，无 hit、无点击 | ✅ 不碰 |
| C1 穿山甲开屏（tt_splash_skip_btn） | `规则=ad-skip-viewid` → `SCENE C1 CLICK OK-SKIP`，**无 page-ad-hit** | ✅ 走开屏通道 |
| S1 纯文字「跳过」250×126（无 skip id） | `规则=splash-common-text` → `SCENE S1 CLICK skip-text-button`，**无 page-ad-hit** | ✅ 文字跳过归开屏 |

### 踩坑

`adb logcat -d` 全量落盘后按 `-match` 过滤时**别用 SCENE 这种词**：`isTpIdleScene`
里也有 Scene，大小写不敏感会匹配上，一屏日志全被系统日志冲掉。用 `-cmatch` + 精确模式。

## 0.17.98 - 2026-12-14 · 京东采样：横幅「为什么不关」第一次有日志

### 这轮只加诊断，不改判定

京东首页 4 次冷启动，出现三种东西：

| 现象 | 结构实测 | 引擎行为 |
|---|---|---|
| 「¥9.36 惊喜无门槛红包 去使用」满宽红条，右侧一个 ✕ | 条 1220×228（8.4% 屏高），中心 **22%** 屏高 | 不关（位置闸挡） |
| 「恭喜获得限时优惠券 ¥20 开心收下」红卡片 | 卡片 `[128,539][1092,1878]` 39% 屏，**整卡一张 ImageView**，无文字/无 ✕/只有一个大 CTA | 不动（正确） |
| 「优先体验新版本 取消/立即体验」更新框 | 两个大按钮，无 ✕ | 不动（正确，点「立即体验」会下 APK） |

`findBannerClose` 之前对第一条**静默返回 null**，日志里一个字都没有，只能猜。
新增 `PageAdScanner.bannerProbe` + `probeBannerMiss`：两条通道都没命中时，把
「满宽矮条」的几何、命中的广告词、条内近似方形可点小控件个数写一行（同包 10 秒一条）。

真机日志（0.17.98，两次冷启动一致）：

```
strip-miss com.jingdong.app.mall strip w=1220 h=228 cy=22% word=领取 \
  cands=0 closeSem=0 withText=0 atEdge=false
```

**这就是结论**：`cands=0` —— 条内没有任何可点小控件，✕ 不在无障碍树里（自绘/图片）。
所以放宽位置闸不会带来任何收益，只会把中屏促销条当弹窗点。按「宁可漏跳不可误点」，
**位置闸不动**，京东这条横幅继续不关。

### 影响面

- 判定逻辑零改动：`findBannerClose` / `findClose` 一个字节没动，失败路径只多一行日志
- 新增节流 `STRIP_PROBE_GAP_MS = 10s`，信息流页不会刷屏
- 单测 164 → **166 条 0 失败**（新增 `中屏满宽红包条 探针报出候选数与位置`
  `没有满宽矮条的干净页面 探针返回空`，并扩了空树/非法尺寸那条）
- lintRelease 零 issue；APK 3,182,976 B

### 踩坑

1. **京东首页 uiautomator 永远 dump 不出来**：`could not get idle state`，连续重试、
   关三个动画比例都无效（信息流里一直有动画）。`jd-popup.xml` 是弹窗挡住首页时
   才 dump 成功的。以后 JD 的现场只能靠 dumpTree（命中时落盘）+ 截图。
2. **`-s SkipAd:*` 是错的 tag**，本项目 tag 是 `DaxiaojieEngine`，用错就得到
   「0 行日志」这种假阴性，白跑两轮。
3. JD 首页会自己弹「优先体验新版本」安装框——**看到「立即体验」一律不动**，
   这类不是广告，点了会走系统安装。

## 0.17.97 - 2026-12-14 · 横幅通道：淘宝消费券横幅第一次被真正关掉

> 更正 0.17.96 里的一句错判：我当时说淘宝横幅「对无障碍不可见」。重跑后 dump 里
> **有**「消费券/待使用」文字，是我的定位过滤条件写错了。横幅节点完全可读。

### 真实结构（dump 实测）

```
1220x117 @0,2309  clk=true   id=homepage_pop_view    ← 横幅容器（满宽，4.3% 屏高）
172x78  @954,2328 clk=true   「去使用」              ← CTA，宽高比 2.2
91x91   @1126,2322 clk=true  （内部 59x59 图标字）    ← ✕，宽高比 1.0
```

✕ 有节点、可点、近似正方形，只是容器只有 **4.3% 屏高**，被弹窗通道的 22% 门槛挡住。

### 改了什么

新增 `PageAdScanner.findBannerClose`，独立横幅通道：

| 闸 | 条件 |
|---|---|
| 容器 | 宽 ≥ 85% 屏、高 2.2%~12% 屏、贴屏幕底/顶 20% |
| 证据 | 容器内有营销词（消费券/红包/领取/去使用…） |
| 否决 | 危险词（登录/权限/支付…）、容器内有 EditText/SearchView/RecyclerView |
| 候选 | 近似方形、可点、3%~10% 短边；**只有一个**才认，多个必须有 close 语义 |

CTA「去使用」是 172×78（宽高比 2.2），形状上直接排除，不会点到。

### 验证

| 项 | 结果 |
|---|---|
| 单测 | 164 条 0 失败，新增 4 条（淘宝横幅命中 / 网络异常条不中 / 登录引导否决 / 双方形按钮不动） |
| lintRelease | 零 issue |
| 真机第 1 次（ac250e7d / 淘宝 10.70.10 登录态） | `21:18:32 banner-hit com.taobao.taobao 横幅含广告词「领取」`，截图确认横幅消失、商品流直接接到导航栏 |
| 真机后续 3 次 | `banner-hit=0`，截图确认**横幅不再出现**（淘宝记住关闭状态） |

这是本项目第一次在真实 App 上关掉真实广告，且没有误点。

## 0.17.96 - 2026-12-14 · 淘宝首页第二次误点 + 业务页面一票否决

> 淘宝、京东已在设备上装好（淘宝 10.70.10 / 京东 16.2.50，均未登录）。
> 第一次跑淘宝冷启动，页内通道又误点了一次。

### 实测证据（ac250e7d，0.17.95）

```
20:35:54.010 hot-close com.taobao.taobao scans=28 hits=0      ← 开屏 28 次扫描，0 命中
20:35:55.656 page-ad-hit com.taobao.taobao 容器含广告词「红包签到」
20:35:55.895 splash-window closed
```

截图对比：点完后首页多了一个商品推荐浮层（「高弹力 不挑身材」+ 返回箭头）。
容器是**淘宝首页顶部**（搜索框 + 功能图标行 + 直播区），「红包签到」的「红包」
命中 AD_WORDS，候选是搜索框右侧那个无文字的相机图标 → 点出了浮层。

### 改了什么

| 项 | 内容 |
|---|---|
| `DANGER_WORDS` 补业务词 | 搜索 / 购物车 / 我的淘宝 / 签到 / 拍立淘 / 领淘券 / 淘宝秒杀 / 淘宝闪购 / 直播 |
| 新增 `hasPageControl` | 容器子树里有 `EditText` / `SearchView` / `RecyclerView` → 放弃。广告弹窗里不会出现输入框和列表，比词表更硬 |

### 验证

| 项 | 结果 |
|---|---|
| 单测 | 160 条 0 失败，新增「淘宝首页 顶部搜索框加红包签到图标行 点不动」 |
| lintRelease | 零 issue |
| 淘宝 0.17.96 冷启动 2 次 | `page-ad-hit` **0**，停在 Welcome（未再点出浮层） |
| 京东 0.17.96 冷启动 2 次 | `page-ad-hit` **0**，进 `MainFrameActivity` |

### 真实采样汇总（累计 14 次冷启动）

| App | 次数 | page-ad 触发 | 结果 |
|---|---|---|---|
| 小米商店 | 1 | 1 | **误点**（打开第三方落地页）→ 0.17.95 修 |
| 小米商店 | 1 | 0 | 修复验证通过 |
| 抖音 | 5 | 0 | 无可用广告样本 |
| 淘宝 | 3 | 1 | **误点**（点出商品浮层）→ 0.17.96 修 |
| 淘宝 | 2 | 0 | 修复验证通过 |
| 京东 | 2 | 0 | 无可用广告样本 |

两条结论，都不好听但必须写下来：

1. **页内通道在真实 App 上至今 0 次成功关掉广告**，只成功误点 2 次（都已修）。原因不是判据不够积极，而是真实广告位要么没下发、要么在 WebView/自绘里读不到节点。
2. **开屏规则同样 0 命中**（淘宝 28 次扫描、抖音 5 次、京东 2 次）——这台设备上三家都没给出可识别的开屏广告。

### 淘宝专项（同日续测，0.17.96）

| 采样 | 结果 |
|---|---|
| 冷启动累计 7 次（3 + 2 + 2） | 无开屏广告：2.6 秒时已是首页（315 节点，含「极有家/淘宝秒杀/领淘金币/立即登录」） |
| 启动后连续 60 秒、每 3 秒采样 | 节点数稳定在 345–352，方形小图标恒 8 个，**无任何活动浮层弹出** |
| `page-ad-hit` | 0（未误点） |
| 开屏规则命中 | 0（没有可识别的跳过按钮） |

首页里「近似方形小可点」的 8 个节点全部是功能图标：扫一扫 88×88（desc）、拍立淘 78×78（desc）、156×156 与 4 个 136×117 的极简单色 FrameLayout/LinearLayout（无 desc 无 id）。
`hasPageControl` 已经把整块首页否决（含 EditText/RecyclerView）。

**结论：未登录的淘宝在这台设备上没有广告位**，页内通道既测不到命中，也测不到误杀。要继续必须有登录态。

### 追加：严格冷启动（force-stop + am kill-all）后，淘宝广告确实有，但读不到

按「每次必须杀进程再测」重跑 3 轮，启动后前 8 秒每秒截图。抓到的东西：

```
截图 tbs-1-1.png（启动后 0.9s，首页底部）：
  ¥ 3张共186元消费券待使用,剩 02:57:07   [去使用]  ✕
截图 tbs-1-3.png（2.7s）：同一条横幅，倒计时 02:57:04
```

| 检查 | 结果 |
|---|---|
| `page-ad-hit` | 0 |
| 开屏规则命中 | 0 |
| `uiautomator dump` 底部宽节点 | 连续 7 次 dump **全为 0**（345 节点里没有它） |
| `dumpsys window windows` | 淘宝只有一个窗口 `com.taobao.taobao/com.taobao.tao.TBMainActivity`（BASE_APPLICATION），**不是独立悬浮窗口** |

**结论：这条横幅对无障碍不可见**（WebView 渲染 / 自绘 Canvas / `importantForAccessibility=no` 之一）。
引擎没有节点可点，`page-ad-hit=0` 是正确行为，不是漏跳判据的问题。

这类广告只能盲点坐标——按横幅位置估算 x≈1160、y≈2320 去点。风险是位置漂移、误触「去使用」，
按「宁可漏跳不可误点」不做。

这同时说明：**「启动后肯定有弹窗广告」是真的，但其中相当比例在无障碍层拿不到**。
这是本项目的硬边界，不是参数问题。

## 0.17.95 - 2026-12-14 · 真实环境第一次命中就是误点：列表页闸

> 在小米商店装淘宝时，商店自己弹了广告。引擎在真实 App 上第一次触发，结果**点错**。

### 实测证据（ac250e7d，0.17.94）

```
20:16:22.358 page-ad-hit com.xiaomi.market 容器含广告词「免费无广告看热门短剧」
20:16:22.748 wsc ... cls=com.xiaomi.market.ui.DownloadListActivity
topResumedActivity = com.xiaomi.market/.ui.FloatWebActivity   ← 打开了第三方落地页
```

容器不是弹窗，是**首页列表区域**；卡片文案「免费**无广告**看热门短剧」里的「广告」
二字让整个列表成了「广告容器」，点了某个无文字小图标 → 打开落地页。

这正是用户问的「如果屏幕出现相关文字」的真实后果。

### 改了什么

新增 `isListLike`：容器直接子节点里 **≥ 3 个面积 ≥ 12% 容器** 的卡片 → 判为列表页，放弃。

| 容器 | 子节点 | 判定 |
|---|---|---|
| 弹窗卡片 | 图（84%）+ 文字 + 按钮 + X | 只有 1 个大子节点 → 继续 |
| 商店首页列表 | 红果卡 / 快手卡 / 小红书卡 / 抖音卡… | ≥ 3 → 放弃 |

### 验证

| 项 | 结果 |
|---|---|
| 单测 | 159 条 0 失败，新增「商店首页列表 卡片文案带广告二字 点不动」 |
| lintRelease | 零 issue |
| 真机复现（0.17.95） | 商店首页打开 18 秒：`page-ad-hit` 次数 **0**，前台仍是 `MarketTabActivity`，未跳落地页 |
| 抖音冷启动 5 次 | `page-ad-hit` 0 次，`page-ad-defer` 1 次；开屏规则命中 0（这 5 次没有可识别广告） |

### 淘宝安装受阻（同一轮，记录原因）

| 尝试 | 结果 |
|---|---|
| 小米商店 `market://details?id=com.taobao.taobao` | 「旧版应用详情页已停止使用」，只剩推荐列表 |
| 商店里搜「淘宝」 | 搜索框抢不到焦点，`input text` 落空；`mimarket://search?keyword=…` 跳到下载队列 |
| `https://d.apkpure.com/...` | 代理 7897 拒连、直连超时 |
| `m.taobao.com` 网页 | 只给登录页，无 APK 入口 |

结论：这台设备 + 当前网络装不上淘宝，真实采样改用已装的小米商店与抖音。

## 0.17.94 - 2026-12-14 · 重新审视圆圈 ✕：补上「形状」这个缺失的判据

> 用户要求专门审「圆圈内一个 ✕」。审完发现这条通道从建立起就没判断过「圆」——
> 只限了宽、高各自的尺寸区间。

### 审出来的问题

| # | 问题 | 影响 |
|---|---|---|
| 1 | **没有宽高比**：150×50 的「关闭」长条按钮、30×100 的竖排图标，尺寸全合规，和 44×44 的圆圈 ✕ 同等对待 | 误点长条按钮 |
| 2 | 叉号字符不全：缺 `㐅` `⨉` `Ｘ` `✖️` `❌` `❎` | 用 emoji 或 CJK 乘号画的 X 判不出 |
| 3 | 多候选排序只看「贴角」，不看「谁更像圆」 | 弹窗里有竖条/长条时选错 |

### 改了什么

| 项 | 内容 |
|---|---|
| 新增 `MIN_ASPECT=0.70` / `MAX_ASPECT=1.43` | 圆圈/圆角方形的包围盒近似 1:1；长条与竖条在这一步排除 |
| `CLOSE_WORDS` 补齐 | `⨉` `㐅` `Ｘ` `✖️` `❌` `❎` |
| 多候选排序改为「形状优先」 | close 语义 > 离 1:1 最近（0.05 容差算同形）> 同形时看贴角 |

无障碍只能拿到包围盒，**圆 / 方 / 圆角方在数据上不可分**，所以这是能做的极限：
排除长条，保留近似正方形。

### 验证

单测 158 条 0 失败，`PageAdScannerTest` 29 条，新增 6 条：

- 「圆圈内一个X 44x44 命中」
- 「长条关闭按钮 150x50 不命中」（ratio 3.0）
- 「竖排图标 30x100 不命中」（ratio 0.3）
- 「圆角方形 46x40 也算圆圈X」（ratio 1.15）
- 「emoji 与 CJK 乘号也算关闭钮」
- 「多候选时 圆形优先于更贴角的竖条」

真机（ac250e7d / 0.17.94）：P7 左下圆圈白 X、P12 卡外圆圈 X、P5 纯图、P1 图文卡片
全部命中，日志与 0.17.93 一致。

### 审出来但**没解决**的三条硬边界（写清楚，不假装能解）

1. **形状只能靠包围盒**：圆、方、圆角方在无障碍树里都是 width×height，无法区分。
   0.70~1.43 只排除长条，不能证明「是圆的」。
2. **WebView 里的 X 读不到**：淘宝不少弹窗是网页渲染，整棵树只有一个 WebView 节点，
   里面的圆圈 ✕ 拿不到坐标，只能盲点——那等于赌，不做。
3. **X 画在图片里**：整张弹窗是一张 PNG，X 是像素，没有可点节点。

另外**真实采样仍然为零**：所有圆圈 ✕ 都是探针画的（`circleX` = TextView + oval 背景）。
真实淘宝上到底能不能碰到那个节点、命中率多少，没有数据。

## 0.17.93 - 2026-12-14 · 误杀率实测：结构级模拟 14 个正常页面

> 用户问「误杀率多少」。之前没有任何数据。做法：把真实 App 的典型页面结构
> （不是广告）喂给 `PageAdScanner`，一条都不该命中；挂几条就是误杀几条。

### 首轮结果：12 个页面挂 7 个（58%）

挂掉的是：商品详情、搜索列表、活动 banner、视频页、信息流、订单页、浏览器。根因四条：

1. **「图片面积大」被当成证据** → 任何大图 + 小图标都中；
2. **全屏兜底太宽** → 视频页（SurfaceView）、直播（TextureView）、浏览器（WebView）全被当成全屏广告；
3. **广告词太宽** → 查看详情 / 满减 / 折扣 / 抢购 / 秒杀 / 特惠 / 领券 在正常页面到处都是；
4. **候选图标不分语义** → 分享、收藏、更多与 X 同形。

### 改了什么

| 项 | 变更 |
|---|---|
| 图片证据 | 删掉「图 ≥ 35% 容器即算证据」，只保留「纯图 = 图 ≥ 40% 且**除 X 外 0 文字**」 |
| 媒体类收窄 | 纯图只认 `Image`；全屏兜底只认 `Image` 或子树 Image ≥ 40%。`WebView` 仅限卡片层，`Video/SurfaceView/TextureView` 一律不算 |
| 广告词精简 | 删 查看详情 / 点击查看 / 打开 / 安装 / 满减 / 折扣 / 补贴 / 抢购 / 秒杀 / 特惠 / 领券 |
| 新增 `NOT_CLOSE_HINTS` | 分享 / 收藏 / 更多 / 评论 / 点赞 / 购物车 / 菜单 / 设置 / 搜索 等语义的图标直接跳过 |
| 文字量口径 | 形态上像 X 的节点（形状闸通过的一整批）其文字不再计入容器文字量——「×」不该把纯图判成有字页面 |

### 结果

| 集合 | 结果 |
|---|---|
| 12 个典型正常页面 | **0 误杀** |
| 2 个「无文字 + 无 desc + 无可识别 id 的小图标 + 容器含广告词」 | **2/2 误杀**（写成「已知误杀」测试，不是当正确行为） |
| `PageAdScannerTest` 正样本 23 条 | 全过 |
| 全项目单测 | 152 条 0 失败，lintRelease 零 issue |

### 结论（写给下一次判断用）

误杀是否发生，不取决于「屏幕上有没有广告文字」，而取决于**容器里那个小图标带不带语义**：

- 图标有 `desc` / `id` / 文字（分享、收藏、更多…）→ 能被排除，这类 0 误杀；
- 图标三样全无 → 与广告 X 在结构上无法区分，必误杀。

所以真实误杀率 = 目标 App 里「无字无语义小图标」占多大比例。这个比例没有真实采样，
给不出数字。可行的兜底是**点击后验证**：点完 1.5 秒内若出现分享面板 / 商店唤起 /
下载任务，判为误点并拉黑该 App。这条还没做。

### 真机状态（本条记录时）

0.17.93 已装（ac250e7d / 19:47:01）。**回归全绿**——收紧误杀没有打死正样本：

| 场景 | 日志 | 结论 |
|---|---|---|
| P1 | `容器含广告词「立即下载」` | ✅ |
| P5 / P6 / P8 / P10 / P11 | `纯图弹窗(图占 84%~100%，文字 0 字)` | ✅ 5 个都命中 |
| P7 | `容器含广告词「点击立即领取」` | ✅ |
| P12 | `容器含广告词「去使用」` | ✅ |
| P3 权限框 / P4 业务框 / P9 底部导航 | 零点击 | ✅ |
| C9 开屏 / R6 父容器陷阱 | 内置规则命中 / 零点击 | ✅ |

安装踩坑（下次必看）：**这台设备的 `adb_install_need_confirm` 会被重置为 1**，
`adb install` 会弹「继续安装」确认框，没人点就返回
`INSTALL_FAILED_USER_RESTRICTED: Install canceled by user`，而且**卸载旧包后装不上新包**，
表现是「App 凭空消失」。解法：先 `input keyevent KEYCODE_WAKEUP` + `wm dismiss-keyguard`，
后台跑 install，同时循环 `uiautomator dump` 找 `text="安装|继续安装|允许"` 的 bounds
并 `input tap` 点掉。本次点的是 `351,2380`。

## 0.17.92 - 2026-12-13 · X 不在卡片里：淘宝消费券那种「浮在卡片下方」的

> 用户又给了一张淘宝实拍：红卡片居中偏上，**灰圆白 X 浮在卡片下沿外侧**，和卡片是兄弟节点。
> 0.17.91 要求 X 的某个祖先是容器，这种结构里 X 的祖先只有全屏根，永远找不到卡片——整类漏掉。

### 改了什么

| 项 | 变更 |
|---|---|
| 容器候选改为三档 | ① 祖先里的 22%~88% 卡片 → ② **与 X 几何紧贴的同级卡片** → ③ 整屏媒体/极简遮罩 |
| 新增 `isAdjacent` | 与卡片相交，或横向压在卡宽范围内且纵向间隙 ≤ 25% 卡高（照截图量的：X 中心离卡片下沿约 20% 卡高），或反过来 |
| `AD_WORDS` 补电商词 | 消费券 / 优惠券 / 红包 / 领券 / 去使用 / 立即使用 / 立即购买 / 抢购 / 秒杀 / 特惠 / 折扣 / 补贴 / 满减 —— 淘宝这张弹窗通篇没有「广告」二字 |

### 验证

单测 138 条 0 失败。`PageAdScannerTest` 24 条，新增两条：

- 「X 独立浮在卡片下沿外 与卡片同级 命中」——按截图结构一比一摆；
- 「离卡片太远的小图标 不命中」——同页面的图标相距远超 25% 卡高时不动。

探针新增 P12（红卡片 + 卡外独立灰圆 X + 「¥535 消费券待使用 去使用」）。

**真机已验证**（ac250e7d / Android 15 / 0.17.92）：

| 场景 | 日志 | 结论 |
|---|---|---|
| P12 | `page-ad-hit 容器含广告词「去使用」` → `OK-CLOSE` | ✅ 卡外独立 X 命中 |
| P7 | `容器含广告词「点击立即领取」` → `OK-CLOSE` | ✅ 回归 |
| P9 | 零点击 | ✅ 底部图标未动 |
| P10 / P11 | `纯图弹窗(图占 100%，文字 1 字)` | ✅ 位置随机仍命中 |
| P5 / P6 | `纯图弹窗(85%/95%，0 字)` | ✅ 回归 |
| P3 / P4 | 零点击 | ✅ 未被误伤 |
| C9 | `ad-sdk-viewid` | ✅ 开屏仍走内置规则 |
| R6 | 零点击 | ✅ 父容器陷阱仍放弃 |

## 0.17.91 - 2026-12-13 · 位置不设限：X 在弹窗哪个位置都认

> 0.17.90 里我写了一句「圆圈 X 贴在左下/右下才是常态」，用户当场纠正：**弹窗可以出现在
> 屏幕任意位置，X 相对弹窗的位置也不固定**。位置当硬闸是错的判据，改掉。

### 改了什么

| 项 | 0.17.90 | 0.17.91 |
|---|---|---|
| 位置 | 必须在容器上沿 30% 或下沿 25% 的左/右角 | **不再作为硬条件**，只作加分项 |
| 多候选时 | 取面积最小 | 先看 close 语义（id 含 close/dismiss/skip/cancel，或自身写 ×/关闭），再看是否贴角，都没有就不点 |
| 单候选时 | 仍需角部 | **直接认**——同一个弹窗里只有它符合形态（CTA 有文字，早被文字闸筛掉） |

保留的硬条件：可点、边长 2.5%~16% 短边、自身无文字或只有关闭类短词、容器面积 22%~88% 屏
（或整屏媒体）、容器里有广告证据、无危险词。

### 验证

单测 136 条 0 失败。`PageAdScannerTest` 21 条，新增两条：

- 「X 压在弹窗中间 也是唯一候选 命中」——位置既不在角也不贴边；
- 「多个无语义候选时 选贴角的那个」——位置降级为加分项后的排序行为。

探针新增两个位置随机的场景，真机（ac250e7d / 0.17.91）：

| 场景 | 形态 | 日志 | 结论 |
|---|---|---|---|
| P10 | 卡片居中，X 贴在**中线上方**（不靠角） | `page-ad-hit 纯图弹窗(图占 100%，文字 1 字)` → `OK-CLOSE` | ✅ |
| P11 | 卡片**贴屏幕顶部**，X 在**右侧垂直中间** | 同上 → `OK-CLOSE` | ✅ |
| P7 | 左下圆圈白 X（回归） | `容器含广告词「点击立即领取」` → `OK-CLOSE` | ✅ |
| P9 | 底部导航 4 个图标，无弹窗 | 零点击 | ✅ |

## 0.17.90 - 2026-12-13 · 圆圈内一个 X：四角判定 + 容器上限

> 用户贴了真实截图（淘宝 12.12 消费券弹窗）并指出：**圆圈内一个 X 这种最多**，而我上一版
> 只在测「容器里有文字」的场景。截图里那个 X 在**左下角**——0.17.89 的 `inCorner` 只认上沿
> 30%，这一类整个漏掉。

### 改了什么

| 改动 | 原因 |
|---|---|
| `inCorner` 增加**下沿**（25% 高） | 真实弹窗的圆 X 常在左下/右下，截图就是左下 |
| 容器面积加**上限 88% 屏** | 没有上限时「页面根节点」就是容器，底部导航那些无文字小图标全在角部，会被一个个点掉 |
| 无卡片层时的全屏兜底收紧 | 只认「本身是媒体节点」或「子树媒体面积 ≥ 40%」的全屏容器；普通页面根节点与贴底小气泡都不算 |
| `CLOSE_WORDS` 补叉号变体 | `×` `✕` `✖` `╳` `✗` `✘` `⨯` —— 各家 App 用哪个字符的都有 |

### 验证

单测 `PageAdScannerTest` 19 条、全项目 134 条，0 失败。新增 3 条：
「圆圈白 X 贴在卡片左下角」（照截图一比一摆）、「圆圈 X 用乘号字符」、「底部导航图标不命中」。

探针新增 3 个场景，真机（ac250e7d / 0.17.90）：

| 场景 | 形态 | 日志 | 结论 |
|---|---|---|---|
| P7 | 大红卡片 + 左下角圆圈白 X（复现截图） | `page-ad-hit 容器含广告词「点击立即领取」` → `OK-CLOSE` | ✅ |
| P8 | 纯图卡片 + 右下角圆圈 X，无文字 | `page-ad-hit 纯图弹窗(图占 100%，文字 1 字)` → `OK-CLOSE` | ✅ |
| P9 | 普通页面 + 底部 4 个可点图标，无弹窗 | 无 `SCENE P9 CLICK` | ✅ 一个都没动 |

回归：P3 权限框 / P4 业务框零点击；P5/P6 纯图仍命中；C9 走内置规则；R6 父容器陷阱零点击。

### 仍未覆盖

- **X 在 WebView 里**：网页渲染的广告，无障碍树只有一个 WebView 节点，里面的 X 读不到；
- **X 画在图片里**：整张弹窗就是一张 PNG，X 是像素，没有可点节点。
- 这两类不是判定问题，是无障碍可见性边界。

## 0.17.89 - 2026-12-13 · 页内广告弹窗：没有文字、只有一个 X 的那一类

> 用户原话：「app 内的广告弹窗多数是没有文字显示的，就只是一个 X 元素，做 APP 的目的是
> 关闭所有广告」。0.17.88 之前内置能力只覆盖开屏那 4 秒，页内弹窗必须手工建规则——
> 那条路对「纯图形 X」基本走不通（没法起名字、没有 viewId）。

### 改了什么

| 文件 | 变更 |
|---|---|
| `core/PageAdScanner.kt`（新） | 页内弹窗判定：纯函数，吃节点快照，不碰 AccessibilityNodeInfo |
| `SkipAccessibilityService.kt` | `tryPageAdClose` + `flattenForPageAd`；只在开屏窗口外、用户规则未命中时跑 |
| `core/SkipRule.kt` | `BuiltinRules.PAGE_AD_RULE`（冷却 10s / 每页 1 次）；**不进 `defaults()`** |
| `util/EnginePrefs.kt` | 开关 `pageAdAutoClose`，默认**开** |
| `ui/RulesActivity.kt` + 布局 + strings | 规则页新增开关「关闭页内广告弹窗」 |
| `util/Backup.kt` | 备份/恢复带上这个开关 |

### 判据（四道闸同时成立才点）

1. **容器够大**：存在面积 ≥ 22% 屏幕的容器（弹窗卡片或全屏遮罩）；小气泡不碰；
2. **X 在角部**：可点、边长在 2.5%~16% 短边之间、自身无文字或只有「关闭/X」，
   且中心落在容器上沿 30% 内的左/右两侧；
3. **有广告迹象**：容器子树里出现广告词（下载/立即安装/查看详情/了解更多…）、
   SDK 前缀 viewId，或图片面积 ≥ 35% 容器；
4. **没有危险词**：容器子树出现权限/允许/拒绝/支付/付款/实名/登录/密码/验证码/隐私
   → 整体放弃。授权框与支付框的 X 和广告的 X 完全同形，这一条是硬否决。

另有：冷却 10 秒、每页 1 次、点失败不记账；用户规则命中时根本不会走到这条通道。

### 验证

| 项 | 结果 |
|---|---|
| `:app:testDebugUnitTest` | ✅ 127 用例 0 失败（新增 12：6 正例 + 6 反例） |
| `:app:lintRelease` | ✅ 零 issue |
| `:app:assembleRelease` | ✅ 3,175,812 B，versionCode 161 / 0.17.89 |
| 探针新增 P1–P4 | P1 居中卡片+CTA+X、P2 全屏遮罩+左上 X、P3 权限框、P4 业务提示框；**2.5 秒后才弹**，避开开屏窗口才能测到这条通道 |
| 真机（ac250e7d / Android 15 / 0.17.89） | ✅ P1 `page-ad-hit 容器含广告词「立即下载」`→`OK-CLOSE`；P2 `「全屏广告」`→`OK-CLOSE`；P3 权限框、P4 业务框零点击；回归 C9/C1/C8 仍走内置规则、R6 与 N3 零点击 |
| 真机（70e1e783 / HyperOS 4） | ❌ 未装：`persist.security.adbinstall=1` 让 `adb install` 报 `INSTALL_FAILED_USER_RESTRICTED` |

### 纯图弹窗：第一版验证漏掉的主流形态（同日修正）

第一版 P1/P2 的日志是 `容器含广告词「立即下载」`、`「全屏广告」`——**判定靠文字**。
但真实广告弹窗绝大多数是「一整块图 + 一个 X」，容器里一个字都没有，等于最主流的那一类
在真机上一次都没被验证过。修正内容：

1. **新增纯图通道**：容器子树里可读文字总长 ≤ 6 且图像面积 ≥ 40% 容器 → 命中，
   日志写 `纯图弹窗(图占 85%，文字 0 字)`；
2. **媒体类节点扩围**：`Image`/`Video`/`WebView`/`SurfaceView`/`TextureView`/`Canvas`
   都算像素内容。WebView 必须算——穿山甲/优量汇插屏大量用它渲染，无障碍树里只有它一个节点；
3. **单测 +4**：纯图卡片、纯图全屏、WebView 广告、图小字多的业务卡片（反例）；
4. **探针 +2**：P5 纯图卡片（图占 85%、0 字）、P6 纯图全屏（图占 95%、0 字）。

真机结果（ac250e7d / 0.17.89）：

| 场景 | 日志 | 结论 |
|---|---|---|
| P5 纯图卡片 + 右上 X，无文字 | `page-ad-hit 纯图弹窗(图占 85%，文字 0 字)` → `OK-CLOSE` | ✅ |
| P6 纯图全屏 + 右上 X，无文字 | `page-ad-hit 纯图弹窗(图占 95%，文字 0 字)` → `OK-CLOSE` | ✅ |
| P3 权限框 / P4 业务框 | 零点击 | ✅ 未被纯图通道误伤 |
| C9 开屏 / R6 / N3 | 仍走内置规则 / 零点击 | ✅ |

### 真机踩到的两个时序坑（都改了代码，记下来）
1. **页内检测会抢在开屏规则前面动手**。冷启动的第一个事件常常是 `CONTENT_CHANGED`，
   那一刻「刚切到这个 App」的 `WSC` 还没到，`isSplashNow` 仍是 false，当场判定就把
   开屏广告的 X 当页内弹窗点掉，还顺手占掉 4 秒的同 App 冷却，让内置规则整段失效。
   实测：C9 场景 `54.097 shown → 54.320` 被 `page-ad-hit` 点掉、`54.500` 才 `hot-open`。
   改法：**页内检测一律不当场点，排 1.5 秒后执行**；到点时若还在开屏窗口内就
   `page-ad-defer` 让位。页内弹窗晚 1.5 秒没人察觉，开屏晚 1.5 秒就是整段广告。
2. **开屏窗口内出现的弹窗，窗口关上后没有事件再触发扫描**。P1 第一次跑完全没反应：
   弹窗 2.5 秒出现（窗口内，被让位），4 秒窗口关闭后页面静止，一个事件都不来。
   改法：`exitHotWindow` 末尾补排一次页内检测（同一个 1.5 秒延迟、同样让位）。

### 已知局限

- **误关业务弹窗会发生**：活动页、会员页、更新提示的 X 与广告 X 同形，判据是概率式的。
  所以默认开但每次点击写日志（`page-ad-hit`），规则页可一键关掉。
- **激励视频会被关**：用户明确不要奖励。若哪天想保留，把「领取奖励 / 5s 后获得」
  加进危险词即可，代码里留了位置。
- **网页内广告、系统级悬浮广告**（其他 App 的 SYSTEM_ALERT_WINDOW 窗口）不在射程：
  前者在无障碍树里是 WebView，后者跨包且被 blacklist 挡住。
- 判定里 O(n²) 的容器查找有上限（200 节点 / 400 次访问），页内大列表页会截断。

## 0.17.88 - 2026-12-13 · 百度 `bd_` 进入点击前缀表

> 上一轮把测试矩阵铺到 30 个场景后留下的两个待决定项之一：`bd_` 只进证据前缀
> （`AD_EVIDENCE_PREFIXES`），没进点击前缀（`SDK_PREFIXES`），所以 C4 百度开屏、I4 百度插屏
> 都不命中。本轮把它补进点击表，并把「加了之后会不会点错」用单测 + 真机双证据钉住。

### 改了什么

`core/SkipRule.kt`

- `SDK_PREFIXES` 增加 `"bd_"`。**证据不是猜的**：官方 aar 在 Maven Central
  （`com.baidu:mobads:9.46.0`，2,558,897 B），包内 `R.txt` 共 155 条资源，其中 140 余条以
  `bd_` 开头——`bd_ic_white_cross` / `bd_ic_gray_cross` / `bd_bg_splash_noti_bg` /
  `bd_ic_splash_guide_arrow`，连开屏引导箭头都在里面，`bd_` 就是百度广告 SDK 的资源前缀。
- `AD_EVIDENCE_PREFIXES` 相应改成 `SDK_PREFIXES + listOf("mobads")`：`bd_` 已在点击表里，
  这里只剩 `mobads`（百度老式命名 `mobads_cutom_notification_layout`，只作证据、不进点击面）。
- **关闭语义双条件不动**：`ad-sdk-viewid` 仍要求 id 同时含 `close/skip/dismiss/cancel/关闭/跳过`。
  `bd_` 下面同样有 CTA（`bd_btn_more` / `bd_btn_download` / `bd_ad_logo`），没有 close 语义就进不来。

`app/src/test/.../BuiltinRuleLogicTest.kt` 新增 3 个用例：

- `bd_*_close` / `bd_splash_close` / `bd_ad_close_img` / `bd_splash_skip` / `bd_btn_dismiss` 命中；
- `bd_btn_more` / `bd_btn_download` / `bd_btn_install` / `bd_ad_logo` / `bd_ic_white_cross` /
  `bd_progressbar` / `bd_btn_video_play` 全部拒绝；
- `mobads_splash_close` 在证据前缀里、但**不在点击面**（把设计意图钉死，防后来人顺手一起加）。

版本号 `159/0.17.87` → **`160/0.17.88`**：这次是覆盖面的实质变更，与已发布 0.17.87 资产内容不同，
沿用同名会让「哪个包测出什么」失去可比性。

### 局限（写在明处）

百度 9.x 起广告界面改成运行时下发：同一个 aar 的 `libs/` 只有一个 506 KB 的
`__xadsdk__proxy__final.jar`，`R.txt` 的 id 段没有任何 `bd_*_close`。所以这条前缀**只对老版本
静态资源命名的界面有效**；9.x 的界面照旧靠文本命中（design.md 第 21 条：360 清理的百度开屏
按钮在独立窗口里、靠 `win-scan` 文本命中）。加了不损失，也不会让 9.x 多出覆盖。

### 验证

| 项 | 结果 |
|---|---|
| `:app:testDebugUnitTest` | ✅ 115 用例 0 失败（新增 3 条） |
| `:app:lintRelease` | ✅ 零 issue |
| `:app:assembleRelease` | ✅ 3,166,340 B 自签包 |
| 真机 C4 百度开屏（`bd_btn_close`） | ✅ `HIT ... 规则=ad-sdk-viewid(viewId)` → `SCENE C4 CLICK OK-CLOSE` |
| 真机 C9 新增场景（关闭 + CTA + 角标同屏） | ✅ 只点 `OK-CLOSE`，`bd_btn_more` / `bd_ad_logo` 零触发 |
| 真机 I4 百度插屏（`bd_btn_close`） | ✅ `SCENE I4 CLICK OK-CLOSE` |
| 回归 C1/C2/C3/C5/C6/C7/C8 | ✅ 全部命中正确目标（C2 走 `ad-sdk-viewid`、C8 走 `splash-common-text`） |
| 回归 R6 父容器陷阱 / N1–N4 误点陷阱 | ✅ 全部零点击 |
| 回归 D3 页内弹窗（desc=关闭，无用户规则） | ✅ 零点击（内置规则不跑页内，设计如此） |

### 踩坑（下次跑矩阵必看）

1. **服务重启后 20 秒预热期内不开窗**。`SERVICE_WARMUP_MS` 内 `freshSwitch` 恒为 false，
   日志只会打 `splash-window ... closed` + `no-match`，看起来像「规则失效」。
   装完包先等满 20 秒，或看 `wsc ... fresh=false` 判断。
2. **探针自身会污染日志**：点击关闭后 SceneActivity 跳 `MainActivity`，而那里面有个「跳过」
   按钮，续窗会再点它两次（`PROBE main skip clicked` ×2，最后 `giveup ... 已补刀2次不记账`）。
   判定只看 `SCENE <X> CLICK` 那行，`PROBE main ...` 不算结果。
3. **I4 之前被判「插屏不命中是窗口闸」是错的**：根因是 `bd_` 不在前缀表。同一套冷启动路径下
   I1–I3（无前缀/通用 id）仍不命中，I4 加前缀后立刻命中——归因从此有据。
4. 真机矩阵跑批间隔仍要 ≥5 秒（同 App 4 秒冷却），批跑脚本落在 `.temp\bdscan\run-scenes.ps1`。

## 未发布 - 2026-12-10 · 工具链升级：AGP 9.5.3 / Kotlin 2.5.0 / compileSdk 37

> 只动构建链，不改业务代码。本轮当时把版本号留在 **0.17.87 / 159**（产物与 Release 资产功能一致）；
> 随后的 0.17.88 已把 versionCode 提到 **160**，这一条保留原记录、不再单独 bump。

| 项 | 升级前 | 升级后 | 依据 |
|---|---|---|---|
| AGP | 9.5.0 | **9.5.3** | Google Maven `maven-metadata.xml`：9.5.3 是 9.x 最新稳定，9.6.0 仅 alpha08 |
| Kotlin (KGP) | 2.2.10（AGP 9.5 内置默认/最低） | **2.5.0** | Kotlin Maven metadata：2.5.0 最新稳定。按官方 *Migrate to built-in Kotlin*：内置模式下用顶层 `buildscript { classpath 'org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0' }` 指定，依赖解析取高版本，内置机制不变 |
| compileSdk | 36 | **37** | AGP 9.5 release notes：maximum API level = 37 |
| Gradle wrapper | 9.8.2 | **9.8.2（不动）** | AGP 9.5 最低/默认 9.6.0，9.8.2 已满足；9.9.4 于 2026-12-10 当天发布，腾讯镜像 `gradle-9.9.4-bin.zip` 仍返回 404（未同步），且 AGP 9.5.3 未针对它测试 |

### 本机 SDK 的两个坑（下次换机必踩）

1. **API 37 的包名不是 `platforms;android-37`**。SDK 已进入 minor release 命名：正式包是
   `platforms;android-37.0`（`AndroidVersion.ApiLevel=37.0`、`ExtensionLevel=22`、`Platform.Version=17`），
   目录名同为 `android-37.0`。主仓库里没有 plain `android-37`。
2. **sdkmanager CLI 在本机会卡死**：拉 `repo-index` 时留下 0 字节 `.part`，java 进程 CPU 不再增长、
   无出站连接，等 10 分钟也不动。改为手动安装：
   - 从 `repository2-3.xml` 取到 `platform-37.0_r02.zip`（67,281,901 B，SHA-1 `ed8ebf7f8822a4de5686d427f237d2fa30ff7410`）；
   - `Invoke-WebRequest` 直下 13 秒完成，校验 SHA-1 一致；
   - 解压到 `G:\android-sdk\platforms\android-37.0`；
   - **必须补 `package.xml`**（从 `android-36/package.xml` 复制，替换 path / api-level / extension-level），
     否则 AGP 认为平台未安装，转而远程拉 manifest，构建卡在
     `Still waiting for package manifests to be fetched remotely` 无限循环。

### 验证

| 命令 | 结果 |
|---|---|
| `:app:testDebugUnitTest` | ✅ 112 用例 0 失败 |
| `:app:lintRelease` | ✅ 零 issue（`warningsAsErrors = true` 仍生效） |
| `:app:assembleDebug` | ✅ 4.02 MB |
| `:app:assembleRelease` | ✅ 3.02 MB（`app-release.apk`，本地自签，见下） |
| `aapt2 dump badging` | ✅ `compileSdkVersion='37' platformBuildVersionCode='37'`，`minSdk 26 / targetSdk 34 / versionCode 159` |
| 真机装机（ac250e7d / Android 15） | ✅ `install -r -d` 成功，`MainActivity` 启动，pid 存活，crash buffer 无记录，无障碍服务处于 Bound |

### 未做（都是刻意划出的边界）

- **targetSdk 仍 34**：本轮范围只到 compileSdk；targetSdk 会引入前台服务类型/后台调度限制，必须真机验过再动。
- **依赖未升**：core-ktx 1.18.0、appcompat 1.8.0 保持不动（core-ktx 最新稳定是 1.19.1，属下一轮）。
- **Kotlin 2.5.0 新增 38 条编译器警告** `Unused return value of 'runCatching'`（服务/EngineTrace/Store 等处）。
  不影响产物与 lint 闸门（那是 Kotlin 编译器诊断，不是 lint），但会把构建日志刷脏，记为下一轮工程债。
- **Gradle 9.9.4**：等腾讯镜像同步、且 AGP 侧有兼容结论后再升。

### 本地正式签名（个人使用）

本机没有 CI 的 keystore，正式包一直只能走 GitHub Actions。现在加了一条本地路径：

- 密钥：主用 `G:\teleagent工作区\Skip\skip-release.jks`，仓库外 `.keys\skip-release.jks` 留一份同内容备份
  （RSA 4096 / 10000 天 / alias `skipad` /
  DN `CN=SkipAd Xiaojiejie, OU=Personal, O=SkipAd, L=Beijing, ST=Beijing, C=CN` /
  证书 SHA-256 `94:7A:9A:36:7E:BC:E9:7A:8E:0A:7B:FC:C1:39:FA:08:B2:62:2D:FA:CD:6E:9C:1B:A4:2B:AA:9F:C7:CE:41:9A`）。
  两处都被 `.gitignore` 的 `*.jks` 挡住，不会进仓库；`keystore.properties` 指向仓库内那份。
  两份文件 SHA-256 必须一致（当前 `82e7fad6a975d6ec1a222cd9e88bae64e9a3e51febea3cf6ef740420adbd2d9e`），改一份就要同步另一份。
- `app/build.gradle` 的签名优先级：**CI Secrets > 本地 `keystore.properties` > 不签**。
  `hasLocalKey` 会断言密钥文件真实存在，路径写错时退回 unsigned，而不是产出一个签不上的坏包。
- 签名与 CI 不同，**本地包与 CI 包不能互相覆盖**。个人使用以本地包为准；若想让两边一致，
  把 `.jks` 的 base64 写成 `KEYSTORE_B64`、口令写成 `KEYSTORE_PASSWORD` 更新到仓库 Secrets。
- 换钥匙会让已装用户无法覆盖升级（Android 只认签名一致），这把 4096 位钥匙要长期保留。

产出：`dist/daxiaojie-0.17.87-release.apk`，3.02 MB，v2 签名有效、非 debuggable，
APK SHA-256 `ae4b14958bb418723d4991a10c32000bc04f49b108787336c0626b581e9d4b5d`。

### 权限复核（2026-12-11）

按「声明是否必要、能力是否与告知一致」复核了 5 项权限与全部导出组件。结论：**没有多余权限，
但有 1 处告知失准 + 1 处可收紧**。

- **README 表述修正**：原文写「没有一项能读到你的内容」，这句不成立。无障碍服务按 Android 的设计
  可以读所有应用的控件树与文字（含输入框里已输入的内容）、可以截屏、可以模拟点击——这是跳过功能的
  前提，不是副作用。改成如实描述，并补一句「识别全在本机完成，不联网、不上传、不把界面文本写进日志或统计」。
  5 项 `uses-permission` 里本来就没有无障碍（它是 service 的 `BIND_ACCESSIBILITY_SERVICE`），
  原表格结构上就漏了最重的这条，现在单独列一段讲清楚。
- **`KeepAliveJobService` `exported` true → false**：JobScheduler 按组件名直接绑定，不需要导出；
  原来只有 `BIND_JOB_SERVICE`（signature 级）兜底，收紧后连「尝试绑定」这一步都走不到。
- **没动的两处，理由记在这里**：
  - `SYSTEM_ALERT_WINDOW` 保留。悬浮球在 HyperOS 上受限，但在其他 ROM 是有效的备用抓取入口，
    规则页有开关，属于"可选功能占一个 AppOps 权限"，不是错误。
  - `WRITE_SECURE_SETTINGS` 保留。静默复活必需；权限本身是全量写 secure settings（不是只能写无障碍开关），
    代码里只写 `ENABLED_ACCESSIBILITY_SERVICES` 与 `ACCESSIBILITY_ENABLED` 两个 key。Android 没有
    子权限可收窄，这是已知边界，接受它是因为它必须由 adb 手动授予、且只在这条链路上用到。
- 其余复核结论：`RECEIVE_BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` 都是 protected broadcast，
  `BootReceiver` 的 `exported=true` 无伪造面；`<queries>` 只声明 LAUNCHER / HOME，没有
  `QUERY_ALL_PACKAGES`；`FileProvider` 是 `exported=false` + `grantUriPermissions`；6 个 Activity 只有
  `MainActivity` 导出（launcher 必需）。

### 快照建规则：无文字元素不再要求「起名字」（2026-12-13）

真机上从快照点关闭广告的 X（`ImageView`，没有 text，只有 `contentDescription="关闭按钮"`）时，
界面弹出「它上面写的哪几个字」并预填「关闭」——用户没字可写，而「关闭」这两个字在淘宝页面上
一抓一大把，这条规则建出来必然误点。

根因在 `SnapshotDetailActivity.showGenerateDialog`：`hasText` 把 `desc` 也算成了文字，
于是「有说明、没文字」的节点被推进 `askText()`，再被 `shortenText()` 按 `CORE_WORDS` 缩短——
「关闭按钮」变「关闭」。后面那条 `viewId` 分支永远轮不到。

改成按「识别特征的稳定度」直接分流：

| 节点有什么 | 现在的流程 |
|---|---|
| 真有 `text` | 问匹配词（可缩短），与以前一致 |
| 有 `viewId`（X 大多属于这类） | 直接按编号建规则，同时带点选位置 zone + 父容器选项 |
| 只有 `contentDescription` | 用整句匹配（「关闭按钮」，不缩短），带 zone + 父容器选项 |
| 只有层级路径 | 按结构路径 |
| 三无 | 提示「点它的外框试试」 |

两个附带效果：

- 「按编号」的规则现在也带 `zone`。`NodeScanner` 第 212 行对 viewId 命中也校验 zone，
  所以同名编号在页面别处出现时不会被点（代价是弹窗位置变了会漏跳，符合「宁可漏不可错」）。
- 确认页的预览写「文字或说明里包含」，因为匹配本来就是 `text.contains || desc.contains`。

验证：`testDebugUnitTest` 112 用例通过；`assembleDebug` / `assembleRelease` 编译通过。

### 诊断增强：规则生成日志 + 正式包保留详细扫描（2026-12-13）

起因：这轮弹窗测试里「规则保存了却不生效」无法定位——release 包在 logcat 里只看到命中，
看不到拒绝原因；规则到底建成什么样也查不到。

- **`SnapshotDetailActivity` 保存规则时打一行 D 级日志**：
  `rule-gen app=… id=… vid=… text=… path=… zone=… parent=… action=…`。
  字段是空的还是写错，一眼能分；正式包也能看。
- **`NodeScanner.verbose` 固定 true**。原来跟随 `Log.isLoggable(TAG, VERBOSE)`，
  release 恒为 false。`samples` 本来每次扫描都在收集（不受这个开关控制），
  打开只多一次字符串拼接，换来的是「引擎诊断」里能看到
  `scan … texts=[…] reject=…`——知道是哪个闸拦的，而不是只有一个节点数。

实测（release 0.17.87 重装后）：

```
I DaxiaojieEngine: rule-gen app=com.test.splashprobe id=f6f1f351-… vid=- text=关闭按钮 path=- zone=0.7508,0.2828,0.8492,0.3271 parent=- action=click
V DaxiaojieEngine: scan com.test.splashprobe 9ms: no-match nodes=7 texts=[如何跳过开屏广告的 5 种方法|…] reject=「【跳过】这个广告居然还能」文本超长(14>10)
D DaxiaojieEngine: match com.test.splashprobe 1ms: HIT「关闭按钮」120x120 规则=userfree:f6f1f351-…
```

最后一条是建完规则重开 D1 的结果——探针侧 `SCENE D1 CLICK desc-close-button` 同时出现，
说明真实 UI 建规则的完整闭环在 release 包上也是通的（之前那次没命中是点错了列表行，
不是规则或引擎的问题）。

### 真实广告形态测试：修复「点跳过反而打开广告」（2026-12-13）

按国内主流 SDK（穿山甲 / 优量汇 / 快手 / 百度 / 华为 / 小米 / TopOn / 自绘）的命名与布局，
在探针里加了 12 个开屏与插屏场景（C1–C8、I1–I4）。其中 R6 复现了一个真实存在的严重问题：

> 整块广告图（或整屏容器）设成 clickable，用来「点任意处跳落地页」；
> 「跳过」只是画在上面的一层 clickable=false 的装饰。

旧逻辑在「可点祖先面积超限」时会退回点命中节点自身。但自身不可点，坐标点击会穿透到父容器
——**用户点跳过，结果是打开广告**。探针实测：`HIT「跳过」规则=splash-common-text(祖先过大→点自身)`
→ `SCENE R6 CLICK WRONG-PARENT`。

修复：退回点自身的前提加上「自身必须可点」；自身不可点且祖先过大时直接放弃。

```
scan … reject=「跳过」祖先过大且自身不可点（点了会打开广告）
```

同一轮 SDK 覆盖实测：

| 场景 | viewId | 结果 |
|---|---|---|
| C1 穿山甲 | `tt_splash_skip_btn` | ✅ `ad-skip-viewid` |
| C2 优量汇 | `gdt_btn_close` | ✅ `ad-sdk-viewid` |
| C3 快手 | `ksad_skip_view` | ✅ `ad-skip-viewid` |
| C4 百度 | `bd_btn_close` | ❌ 未命中（`bd_` 不在 `SDK_PREFIXES`） |
| C5 华为 | `hiad_skip_btn` | ✅ |
| C6 小米 | `mimo_skip` | ✅ |
| C7 TopOn | `anythink_close` | ✅ |
| C8 自绘 | 无 id，只有「跳过」 | ✅ 靠文字 |
| I1 通用插屏 | `dialog_close` | ❌ 未命中（无 SDK 前缀） |
| I2 优量汇插屏 | 文字「关闭」 | ❌ 未命中（内置词不含「关闭」） |
| I3 快手插屏 | `desc=关闭` | ❌ 未命中 |
| I4 百度插屏 | `bd_btn_close` | ❌ 未命中 |

两个覆盖缺口待决定：百度 `bd_` 前缀、插屏类的「关闭」语义。

### CI

`.github/workflows/build.yml` 的平台准备步骤从 `platforms;android-36` 改为 `platforms;android-37.0`
（目录判断同步改为 `android-37.0`），build-tools 仍用 36.0.0（AGP 9.5 默认）。

---

## 0.17.87 - 2026-12-10 · 审查修复：构建门禁、数据安全、文档对齐（B1–B6 + M 系列）（已发布，versionCode 159）

### 背景

对 0.17.86 做了一次从 0 的静态审查（本机无 JDK/SDK，未编译、未跑单测）。以下六条是必须先修的，逐条记录。

### B1 `build.gradle` 编码损坏：三条配置静默失效（最重要）

0.17.82 那次提交（`96c2875`）把整份文件用 GBK 转了一遍：中文注释变乱码，**换行被吞**——
`minifyEnabled false`、`disable += [...]`、`warningsAsErrors = true` 三行并进了上一行注释，
`implementation 'androidx.core:core-ktx:1.18.0'` 同样被吞。后果：

- `warningsAsErrors = true` 不生效 → CI 的 lintRelease 只拦 error，warning 全放过。本 CHANGELOG 里 0.17.82 写的「warning 也算失败」与实际不符；
- `lint.disable` 不生效 → OldTargetApi / GradleDependency / ObsoleteSdkInt 照常报（只是没被当错）；
- `minifyEnabled false` 落到 AGP 默认值（同为 false），当前行为不变，但显式声明没了；
- core-ktx 直接依赖丢失，靠 appcompat 的传递依赖编译通过，版本不受控。

处理：按损坏前的原文（`HEAD~5`）恢复整份文件，只保留 versionCode 158 / versionName 0.17.86 这两处后续改动；注释里写错的 `core 1.12.0→1.19.1` 按实际依赖改成 `→1.18.0`。CI 新增 `Guard build.gradle encoding and key flags`：python3 校验 UTF-8 合法、无乱码字符、四条关键配置独立成行，下次再被编辑器转码直接红叉。

### B2 导出引擎日志后分享必失败

`MaintenanceActivity.exportEngineLog` 把日志写到 `filesDir/engine-export/`，而 `file_paths.xml` 只声明了 `backup/`，`FileProvider.getUriForFile` 抛 `Failed to find configured root`，用户只看到「分享失败」。

处理：`file_paths.xml` 增加 `<files-path name="engine_export" path="engine-export/" />`。

### B3 快照保存泄漏 FileOutputStream

`SnapshotStore.save` 里 `compress(fmt, 90, FileOutputStream(...))` 没有关流，每抓一份快照漏一个 fd，只能等 finalizer 回收。

处理：改成 `FileOutputStream(...).use { }`；服务里两处 `bitmap.recycle()` 移进 `finally`，存盘抛异常也回收。

### B4 规则/词表文件并发写可能整体丢失

`RuleStore.write` 无锁、tmp 名固定、改名失败先 `f.delete()`。备份恢复（Io 线程）与界面改动/记账（主线程）交错时，最坏会把 `rules.json` 删掉且无处回填。

处理：`write` 加 `@Synchronized`（与 `flushHits` 同一把锁，重入安全）、tmp 名带 UUID、回退改为「覆盖写」不删原文件；`KeywordStore.write` 同样处理。

### B5 无障碍声明与实际动作范围不符

`accessibility_service_description` 写的是「只在应用冷启动的头几秒内动作」，实际用户规则与结构路径规则在匹配的应用/页面上随时会点。

处理：description / summary 改成真实边界——内置词限开屏窗口，自建规则限它记录的那个应用与页面。

### B6 SimpleDateFormat 跨线程 + 保活日志丢行

`StatsStore` 是 object，`timeFmt` 被主线程与 Io 线程共用；`pushLog` 是「读-改-写」复合操作，两线程交错会丢行。

处理：换 `DateTimeFormatter` + `LocalDateTime.now()`，`logEvent` 加 `@Synchronized`。

### 第二批：中优先级（M 系列）

同一轮审查里剩下的问题，按「会不会咬人」排：

- **M5 快照广播可被任意 App 触发**：接收器必须 `EXPORTED`（通知栏 PendingIntent 由系统代发），又没有权限可挂，固定 action 等于把「截屏 + 抓控件树 + 落盘」开放给全设备。现在 action 改成服务启动时生成的随机串（`TAKE_SNAPSHOT.<uuid>`），外部猜不到也重放不了；服务退出时同时撤掉常驻通知（M9），旧按钮不会变成死键。**副作用**：早期记在 CHANGELOG 里的 `am broadcast -a …TAKE_SNAPSHOT` 调试命令不再生效，验证接收器改用通知栏按钮或悬浮球。
- **M6 路径规则绕过两道闸**：`tryPathRule` 原来排在「同 App 4 秒冷却」和「误点页 10 分钟静默」之前，等于刚点错的页面上路径规则下一帧还能再点。两闸前移到 `scanAndAct` 开头，三条通道一视同仁。
- **M7 词表静默覆盖**：同一 App 再存一份词表会 `removeAll` 掉旧的，界面只提示「已保存」。改成并集合并（命中/排除各自去重、按 20 条截断），保留用户原来的启用状态；对话框与 Toast 都写清楚是「合并」。
- **M8 词表删除无确认**：与规则、快照的删除交互不一致，补确认框。
- **M10 遍历超时用墙钟**：`NodeScanner` 原来用 `System.currentTimeMillis()`，校时会让它提前中止或永不触发；改 `SystemClock.elapsedRealtime()`。
- **M11 备份恢复无上限**：`readBytes()` 对 zip 条目没有上限，构造过的包能让恢复 OOM 或塞满存储。加四道限制：单条目 8MB、解压总量 64MB、条目数 5000、快照目录 200，超限整份拒绝。
- **M12 CI 改的是仓库外的配置**：原来 CI 用 `sed` 删 `settings.gradle` 的镜像行再构建。现在 `settings.gradle` 用 `CI` 环境变量关镜像，CI 删掉那条 sed，构建配置与仓库一致（Gradle 发行包的下载源仍单独 sed，那是纯下载）。
- **M13 手动关闭后不再复活**：以前用户关掉无障碍，15 分钟周期任务会把它写回去（授权即视为接受），本质上是在与用户对抗。现在服务 `onUnbind` 延迟 1.5s 再读一次设置，确认里面已经没有本服务，就记 `manual_off_at`；`checkAndRecover` 看到它只返回一句提示——不写回设置、也不发提醒。覆盖安装同样会清设置，靠 `lastUpdateTime` 2 分钟窗口排除，否则每次升级都会把自动复活永久关掉；用户重新打开（服务连上）即清标记，之后的崩溃仍照常复活。
- **M3/M4 文档与许可**：README 补权限表（5 项，逐项写用途），把「零权限」改成「不申请 INTERNET/存储/位置」；许可表述改成「以 MIT 为准」，不再写与 MIT 冲突的「禁止商业用途」。
- **M1/M2 文档漂移**：README 与 `design.md` 第 2 节原来仍在讲坐标规则、右上角启发式；改成与代码一致（L4 标「已停用 0.17.72」，补一节说明用户规则不受 4 秒窗口限制）。
- **L 级**：`.gitignore` 补 `*.apk` / `dist/`；修三处「代码与左花括号同一行」的格式；`!!` 清理到 0；通知失败的 `catch (SecurityException)` 改成留痕；新增 `.editorconfig`（`charset=utf-8`），从编辑器层面断掉 B1 那类转码事故；**删掉 `util/GlassBar.kt`**——里面的 `GlassTabBar` 全仓库 0 引用（只出现在 0.6.x 的历史条目里），是那版被子窗口模糊实测否定的实现，后来换成 `GlassBarView` 之后原文件一直留在仓库里。

### 验证

静态层（改完当场跑的）：

- python3 校验脚本本地实跑：修好的文件 exit 0；对 0.17.86 的损坏文件 exit 1（乱码 + 三行缺失）；
- `file_paths.xml` / `strings.xml` / `AndroidManifest.xml` 通过 XML 解析；
- `build.yml` 通过 PyYAML 解析（15 个 step），并把新增 step 的 `run` 抽出来用 Git bash 实跑通过；
- 改动过的 `.kt` 括号计数配平；`settings.gradle` 的两处 `def` 都在各自 block 内（Gradle 要求 `pluginManagement` 是首个语句）。

构建层（2026-12-10 本机补跑，JDK 21.0.13 + AGP 9.5.0 + compileSdk 36）：

| 命令 | 结果 |
|---|---|
| `:app:testDebugUnitTest` | ✅ 112 个用例，0 失败 0 跳过（真正编译通过） |
| `:app:lintRelease` | ✅ 零 issue（`warningsAsErrors = true` 真生效） |
| `:app:assembleDebug` | ✅ `app-debug.apk` 3.94 MB |
| `:app:assembleRelease` | ✅ `app-release-unsigned.apk` 2.95 MB（本地无密钥，未签名） |

两条环境侧记录：

- **工程路径含中文**（`G:\teleagent工作区\Skip`）会让 AGP 直接拒绝构建，已在 `gradle.properties` 加 `android.overridePathCheck=true` 并注明原因；CI 在 ASCII 路径下构建不受影响，代价是每次构建会多一行 experimental 警告。
- `local.properties` 的 `sdk.dir` 必须写成 `G\:/android-sdk`（冒号要转义），否则 lint 的 `PropertyEscape` 会以 error 级杠下。

### 真机验证（2026-12-10，Xiaomi 22081212C / Android 15 / HyperOS 3）

用自建探针 App（`SplashProbe`：全屏黑底 + 右上角可点「跳过」+ 5s 倒计时，主页上故意再放一个「跳过」）把链路变成确定性用例：

| 场景 | 结果 | 证据 |
|---|---|---|
| 开屏命中 → 点击 → 核验 | ✅ | 探针 18:02:54.382 显示开屏，54.539 被点（157ms），54.572 进主页；引擎 `HIT「跳过」264x132 规则=splash-common-text`(2ms) → `hot-hit` → `verified (attempts=0)` |
| 同 App 冷却 | ✅ | `cooldown com.test.splashprobe 402ms` / `3998ms`，冷却期内事件被拦 |
| 续窗落点 | ⚠️ 符合设计 | 点击后 56ms 开续窗，把主页上的第二个「跳过」也点了；这是 design 第 8 节第 19/21 条的行为，靠 `plain-act learn` 收敛 |
| 高德地图（0.17.60 曾误点） | ✅ 无误点 | 28 次扫描 / `nodes=86` / `hits=0` |
| 抖音（图片型开屏） | ✅ 不崩不乱点 | 22 次扫描 / `nodes=65` / `hits=0` |
| 手动关闭不复活（M13） | ✅ | 清空设置 → 4s 内写 `manual_off_at`；强跑 Job 后设置仍为空；保活流水有「检测到你在系统设置里手动关闭」；重新打开后标记被清 |
| 抓快照（原入口） | ❌ 不可用 | HyperOS 把常驻通知折进「更多通知」，悬浮球受 MIUI 悬浮窗策略限制；三步操作在 3~5 秒开屏里根本来不及 |
| 导出引擎日志 → 分享（B2） | ✅ | 生成 55,069 B 的日志，系统分享面板 `ChooserActivity` 打开 |
| 备份导出 → 恢复 | ✅ | 导出 2,155 B 的 zip 并弹分享面板；「恢复最近一次」对话框列出文件名，恢复后提示「规则 0 / 关键字 0 / 快照 2 份 / 设置 2 项」，恢复前自动存了后悔药 `…-215051.zip` |
| **指定 App 自动抓（新增）** | ✅ | 探针 21:33:10.716 开窗 → 11.374 `auto-capture`（650ms）→ 11.621 `snapshot saved nodes=3 1220x2712`；它的 `tree.json` 里是 `跳过` + `5s 后进入`，证明确实抓到了开屏页 |

附带确认一条已知行为：`uiautomator dump` 会解绑并重建无障碍服务（第 8 节第 26 条），保活流水里 18:04–18:11 那一串「已连接」是 dump 造成的，不是 App 在重启。

### 抓取入口改造：指定 App 自动抓一张

真机测试把原来的抓取入口判了死刑：开屏只有 3~5 秒，「下拉 → 更多通知 → 抓取」三步来不及，悬浮球又受 MIUI 悬浮窗限制。于是新增一条**不依赖手速**的路径：

- 规则页新增「抓不到的开屏，让它下次自动抓一张」+「选择 APP」→ 写 `pending_capture` 集合；
- `enterHotWindow` 时若该包在集合里，**开屏窗口打开后 650ms** 抓一次（更早广告没渲染，更晚可能已被引擎点掉）；
- **只在「本轮 0 命中」时抓**并消费标记（`takePendingCapture`）：命中了说明引擎已处理，标记留到下次，不白白用掉机会；
- 不无条件抓：每次冷启动都截图会把正常页面一起存下来，隐私与存储都不接受；
- 验证：抖音、探针两次自动落盘，探针那张的节点文本里正好有「跳过」「5s 后进入」。

遗留：真实广告跳过仍待有人值守时补测（今晚高德/抖音都没下发广告）。

### 真机又抓到一个：分享面板读不到文件

导出备份时系统日志里有：`Permission Denial: opening provider ... FileProvider ... not exported`。
原因：只给 `EXTRA_STREAM` + `FLAG_GRANT_READ_URI_PERMISSION` 不够——Android 11+ 的分享面板会在
**独立进程**里读文件做预览，只有通过 `clipData` 声明的 URI 才会被一起授权过去。

处理：`share()` 里补 `clipData = ClipData.newRawUri(file.name, uri)`。重测后同样的操作再无 Permission Denial。
这条不影响“能不能分享成功”（选中目标 App 拿得到授权），但预览缺失、且部分只读 clipData 的接收方会失败。

### 还没动

- 发布包不混淆（`minifyEnabled false`）。源码本来就公开，混淆只影响体积与逆向门槛，不影响任何「藏起来的东西」；代价是崩溃栈要看 mapping，与现在靠 logcat 排查的工作流冲突，所以保持关闭。真要开，见当轮讨论的结论。
- `SkipAccessibilityService` 仍是 2500+ 行单类：拆分要牵动服务生命周期，单独评估。

## 0.17.86 - 2026-11-15 · 祖先过大时退回点自身；补 Android 13 受限设置引导

### 为什么

读了 `pxlwjp0425/autoskip`（快跳）的 README。它不是同类里最强的，但有两处正好戳中我们的空白：

1. 它把「面积闸」同时用在**向上找可点祖先**这一步上——「祖先太大就不点它，退回点节点自身中心」。
   我们只把面积闸用在最终候选上，祖先超限就整次放弃。
   现实场景是：不少 App 把根布局设成 `clickable` 实现「点空白关闭弹窗」，开屏页的「跳过」
   挂在这层整屏容器下面，于是可点祖先 = 整屏 → 面积闸判掉 → 连带把真按钮一起放弃。
   日志只写「超出面积上限」，看着像规则写错了。
2. 它的 README 用整整一段讲 Android 13+ 侧载应用拿不到无障碍权限（「受限制的设置」），
   四步解法写得很细。我们的用户全是自己装 APK，这一关大概率会遇到，而界面上只有一句
   「查看无障碍设置」——进去看到灰色开关就卡死了。

### 改了什么

- `NodeGates.shouldFallbackToSelf`：纯函数，祖先超限而命中节点自身合规时返回 true。
- `NodeScanner`：候选目标改为可变（`target`），祖先面积超限且自身合规时退回点命中节点，
  命中日志加后缀 `(祖先过大→点自身)`，便于在诊断里认出这类命中。
- 首页状态卡底部新增「受限制的设置」引导（`restricted_hint` + `open_detail_button`），
  只在**设置里没开**无障碍时出现，开了完全不占空间；按钮直达本应用详情页。
- 自检时发现并修：`RuleStore.sameMatcher` 没把 `parentCls` 算进「同一个匹配条件」，
  于是同词同页、只差锁父容器的两条规则，后建的会把前一条覆盖掉。加一行比较修掉。

### 验证

- 单测 **112 条全过**，`NodeGatesTest` 新增 4 条：整屏祖先配小按钮退回 / 祖先合规不退回 /
  两边都超限放弃 / 自身尺寸无效放弃。
- `lintRelease` 通过（0 条 error，仅剩 3 条既有 info：targetSdk 版本提示、compileSdk 有新版、
  mipmap-anydpi-v26 冗余）。
- 真机 ac250e7d 覆盖安装到 0.17.86：首页无障碍已开时，引导文字与按钮均不显示，布局无异常
  （与 0.17.85 截图逐块对比一致）。
- 真机实跳回归（覆盖同一份 0.17.86 产物）：
  - 第 1 轮 17:25 冷启动 360 清理大师，**没跳**（15 次未变）。原因是覆盖安装后服务刚重连，
    落在 20 秒预热期里（design.md 第 25 条的已知机制），不是引擎问题；
  - 第 2 轮 17:26 再冷启动一次，**跳过成功**，累计 15 → 16，360 清理大师 14 → 15。
  - 诊断页日志完整：`hot-hit 2758ms 规则=splash-common-text` → `verified (attempts=0)`，
    两段式开屏靠 `retry-window` 补了第二段命中。
  - 本轮**没有**出现 `(祖先过大→点自身)` 后缀，说明新加的退回逻辑没有干扰正常命中路径。
- 「受限制的设置」引导分支补测通过（此前只验证了「已开启时不显示」，未验证显示侧）：
  关掉无障碍后首页状态卡变「✗ 未开启，点下方按钮去系统设置开启」+「去开启无障碍服务」，
  下方出现引导文案与「打开应用详情页」，文案四步完整、布局无空白、排行榜未受挤压；
  点按钮跳到 MIUI 自家「大小姐 · 0.17.86」应用信息页
  （`com.miui.securitycenter/.appmanager.ApplicationsDetailsActivity`，taskDescription=「应用详情」），
  右上角 ⋮ 就在文案所指的位置，说明 `ACTION_APPLICATION_DETAILS_SETTINGS + package: URI` 走通。
  复现这道分支有两个坑：
  1. 只删 `enabled_accessibility_services` 没用——15 分钟周期的 `KeepAliveJobService`
     会在包被拉起瞬间补跑 `checkAndRecover → tryReEnable`，2 秒内把服务登记写回去，
     界面只闪一下「已开启但没连上」的中间态。必须先 `pm revoke WRITE_SECURE_SETTINGS`
     （真实侧载用户本来也没有这个 adb 权限，所以这反而更接近现场）。
  2. `pm disable` 改不动发布版应用的组件状态，报
     `SecurityException: Shell cannot change component state`，想停 Job 走这条路行不通。
  测试完成后已 `pm grant` 回权限并确认 `Bound services` 重新出现。

### 影响面

退回点自身只在**祖先是整屏容器**时触发，此时原本是直接放弃，所以只会增加命中、不会新增
误点方向——点几十像素的小控件比点整屏容器安全。引导文案只在未开启无障碍时出现，
已开启用户（含 adb 强开的）看不到任何变化。

### 没做的（看得到但这次不抄）

- `excludes` 反向词：它能治「用户写『关闭』结果点到『关闭个性化推荐』」，但要动规则 schema
  和规则页编辑入口，属于新功能，等攒到真实误点样本再说。
- 规则组（应用-组-规则三级）：它需要是因为有几百条订阅规则要归类；用户自己点选出来的规则
  通常个位数，分组的价值不如「按应用排除」。
- 订阅分发：它的核心卖点，必须联网；我们的红线是不申请 INTERNET 权限。
- root 守护（KernelSU 模块 + `oom_score_adj=-1000` + 15 秒复活）：确实能做到，代价是
  解锁 Bootloader。我们实测两天进程没死，暂不需要。

## 0.17.85 - 2026-11-15 · 规则支持锁定父容器（parentNames）（与 0.17.86 合并发布，未单独打 tag）

### 为什么

读 GKD 的文档后确认了两件事：它和大小姐用的是同一棵无障碍树，**图片型开屏它同样跳不了**
（`node` 类型只有 id/vid/name/text/desc/几何/父子关系，没有任何图像属性）；真正的差距在
**规则能描述什么**——它的选择器能写 `A > B`（祖先）、`B + C`（兄弟），我们只能描述节点自己。

这正好卡在 design.md 第 13 条上：`tt_` 前缀被迫移除，因为静态分析只能证明「这个 id 名在包里
存在」，证明不了「它属于穿山甲还是淘宝 3D 试穿」。看一眼父容器就能分开。

按「只取最小子集」的原则，不做完整选择器，只加一层「爹是谁」。

### 改了什么

- `SkipRule.parentNames`：命中节点的祖先类名包含其中之一才放行，向上看 6 层。
- `NodeGates.ancestorAllowed`：纯函数，短名包含匹配、忽略大小写；祖先读不到时按**不通过**处理
  （方向与全局一致——宁可漏跳）。
- `NodeScanner`：`neighborHints` 校验之后加这道闸，只对声明了 `parentNames` 的规则执行，
  普通规则零开销；新增 `ancestorClassesOf()` 逐层 `runCatching`，读失败只丢该层。
- `SkipAppRule.parentCls`：持久化字段（json 键 `parentCls`），默认 null。
- 快照点选生成的确认框新增第三个按钮「锁父容器」：选了才写入 `parentCls`，
  且只在能取到父节点类名时出现（根节点、路径为空则不提供，不猜）。
- 规则列表把锁定条件显示出来（`/ 锁定父容器 LinearLayout`）。不显示的话，
  用户看到一个「收窄过」的规则和普通规则长得一样，漏跳时会以为规则坏了。
- 顺带修：删除单条规则 / 单条快照的确认按钮原来借用「确认清空」，删一条却说清空，
  现在改用新增的 `action_delete`「删除」（`action_confirm_clear` 只留给真正的清空操作）。

### 验证

- 单测 **108 条全过**，`NodeGatesTest` 新增 7 条：没要求就放行 / 读不到祖先不放行 /
  短名包含 / 大小写不敏感 / 都不匹配 / 任意一层命中 / 空串等于没要求。
- `lintRelease` 通过（0 条 error；3 条既有的版本提示属于 info 级，不在闸门内）。
- 真机 ac250e7d 完整走通（0.17.84 → 0.17.85 覆盖安装，数据延续）：
  1. 设置 → 跳过规则 → 快照「设置 11-09 07:43」→ 选 `#28 TextView`（文字「已关闭」）→
     生成跳过规则 → 输入框预填「关闭」→ 下一步；
  2. 确认框出现三个按钮「锁父容器 / 取消 / 保存」，正文说明「要求按钮的上一层是 LinearLayout」，
     说明 `parentClsOf()` 从快照 path 正确取到了父节点；
  3. 点「锁父容器」→ 规则页出现「设置 1 条」，描述为
     `按编号 com.android.settings:id/text_right / 文字里包含「关闭」 / 锁定父容器 LinearLayout / 动作：点一下`
     —— 这一行同时证明 `parentCls` 写进了 json、重新读回来、并且 UI 能展示；
  4. 删除该测试规则 → 列表回到「迅雷 1 条」，与测试前一致；
  5. 迅雷那条旧规则显示为 `按编号 … / 文字里包含「跳过」 / 动作：点一下`，没有锁定提示，
     向后兼容没问题；
  6. 删除确认框按钮已变为「删除」。

### 影响面

旧规则、内置规则 `parentNames` 全为空，行为与 0.17.84 完全一致。只有用户在确认框里主动选了
「锁父容器」的新规则才多一层约束，失配表现为漏跳，不会乱点。

### 没做的

不做完整的 CSS 式选择器（兄弟、后代、深度先序、正则组合）。理由：规则 schema、点选 UI、
诊断翻译、单测全要跟着改，属于结构性重构；而当前观察期还没有「某 App 反复漏跳、节点树里明明
有按钮」的真实样本，改完无法验收。等有样本再说。

## 0.17.84 - 2026-11-15 · 内置词表长期关闭时首页给出提示

### 为什么

内置默认词是文字型开屏广告的总闸（design.md 第 29 条）。关掉之后，页面上明明写着
「跳过」也一律 `no-match`，日志表现和「引擎坏了」完全一样。真机上已经发生过一次：
用户自己在规则页关的开关，几天后回来问是不是失效了。

这不是新问题，是第 29 条的另一半——那条只把「排查顺序」写进了文档，靠人自己想起来去翻
开关；这一条把话说在用户看得见的地方。

### 改了什么

- `core/BuiltinWordsNudge`：判定抽成纯函数，四条同时成立才提示——开关关着、起点时间有效、
  关闭期间扫过一次页面、已满 24 小时。缺任何一条都不打扰。
- `EnginePrefs`：新增 `builtin_off_since` / `builtin_off_scanned` 两个键。
  重复写 false **不刷新起点**（否则每次冷启动重写一遍，计时永远回零，提示永远出不来）；
  重新打开时两个键一起清。`ensureOffSince()` 给升级前就关着的存量用户补一个起点，
  从补的那一刻起算，不会升级完立刻弹。
- `SkipAccessibilityService`：扫描未命中分支调 `noteScanWhileOff()`。热路径只多一个
  volatile 布尔判断，首次写盘一次，之后直接返回。
- 首页新增横幅 `builtin_off_banner`（默认 `gone`，压在一级标题与服务状态卡之间），
  按钮直达规则页那个开关，不让用户自己找。

### 验证

- 单测 **101 条全过**，新增 `BuiltinWordsNudgeTest` 9 条：开关开着 / 无起点 / 没扫过页面 /
  差一分钟满一天 / 正好满一天 / 四条齐全 / 时长向上取整 / 未来时间戳不倒挂 / 文案小时与天换算。
- `lintRelease` **0 条**（`warningsAsErrors` 生效下通过）。
- 真机 M098FE（Android 17 / 0.17.83 → 0.17.84 覆盖安装，数据延续）：首页横幅不显示，
  开关为开时布局与升级前一致，没有多出空白。

### 影响面

只在「关着 + 满一天 + 还在用」三种条件同时成立时多一张卡片。其余情况零变化：
开关打开时 `refreshBuiltinOff()` 直接走 `GONE` 分支，不读额外数据；热路径不新增 IO。

### 踩坑

`app/build.gradle` 里的中文注释是历史遗留的双重编码乱码（UTF-8 与 GBK 混写，注释行还丢了
换行），git 里存的就是这个样子。改版本号只能用**字节级替换**（Latin1 一一映射读写），
用文本编辑器或 `Set-Content` 写回会把乱码固化，甚至吃掉换行破坏语法。

## 0.17.83 - 2026-11-09 · 备份恢复补一处文件名显示

### 为什么

`备份与导出` 这条路径从 0.17.79 起就没在真机上完整跑过（导出 → 恢复），
而它牵涉规则、关键字、快照三类数据，写坏了比漏跳一个广告严重得多。补测时撞到一个显示问题。

### 改了什么

从「文件选择器」选备份包时，标题显示成 `来自：image:1000002645`——那是
`uri.lastPathSegment`，媒体入口给的是一串文档 ID，不是文件名。用户看不出自己选的是哪个包。
现在先按 `OpenableColumns.DISPLAY_NAME` 取真实文件名，取不到才退回 lastPathSegment。

「恢复最近一次备份」那条入口本来就把文件名拼对了（`来自：最近备份 大小姐-backup-….zip`），不受影响。

### 真机实测（导出 → 恢复，Redmi 22081212C / Android 15）

- 导出：隐私提示准确报出「备份包含 6 份快照的页面文字（不含截图）」；zip 10215 字节，
  内含 `rules.json`、`engine.json`、6 组 `meta.json + tree.json`、`manifest.json`
  （`app=daxiaojie`、`version=0.17.82`、`fileCount=14`、注明不含截图）。
  没有关键字时 `keywords.json` 缺席，符合「有才打」的实现。
- 恢复走了两条入口：文件选择器选的包、以及「恢复最近一次备份」。两次都先生成一份
  「后悔药」zip（`backup/大小姐-backup-<时间>.zip`），再执行恢复。
- 恢复后核对：迅雷规则 1 条、快照 设置 5 份 + 迅雷 1 份（共 6）、关键字仍为空——
  与恢复前完全一致，快照按目录合并、没有产生重复。

### 统计写入压测（30 轮）

`tools/soak-stats.py --rounds 30`：verified 2 次、写被拒 0 次、排队超 3 秒 0 次、
执行超 5 秒 0 次。两轮命中都正常入库，首页计数从 6 涨到 12（含期间人工测试的几次）。
第 24 条的失效这轮没撞到，IO 埋点也一次都没告警——说明当前阈值不会误报，可以继续挂着观察。

### 踩坑

用 PowerShell 的 `Set-Content -Encoding UTF8` 改 `app/build.gradle` 会写入 BOM，
Groovy 解析直接报 `Unexpected character: '﻿' @ line 1`，构建起不来。
改构建脚本一律用 `UTF8Encoding($false)`（并顺手确认首字节不是 239,187,191）。

### 后续（同日）· 压测脚本改掉一个会「自己坑自己」的动作

30 轮压测里出现过三行 `疑似点进广告：com.qihoo.cleandroid_cn → com.android.settings`，
一度以为是引擎误判。查下来是脚本自己造的：每轮开头要切到「设置」制造换包，
如果上一轮的点击落在 sleep 窗口末尾，800ms 核验正好撞上切换动作，
前台已经是设置 → 判 `off-app` → 目标 App 还被拉黑 10 分钟，后面几轮自然全 0 命中。

改法：本轮收完日志后先静 4 秒（新增 `--settle`，默认 4.0）再进下一轮；
同时把 `off-app` 计数单独列一列，脚本自己造的误判能一眼看出来。

改完复跑 3 轮：verified 2 次、off-app 误判 0 次——同一目标、同一台机器，
之前是 0 次命中加三行误判。这套脚本以后要跑长压测，`--settle` 不要调小。

## 0.17.82 - 2026-11-09 · 统计写入加固、几何判据补测、lint 归零（未发布）

三件事一起做：design.md §8 第 24 条那笔只有怀疑没有证据的悬案、第 3 条列着的两块无测试判定、
以及一直挂着的 109 条 lint warning。

### A. 统计写入：把「静默失败」变成「有痕迹」

第 24 条的形态是：`verified` 一直在打，`skipad.db` 不涨，`DaxiaojieIo` 一条失败都没有，
force-stop 之后自愈。这轮没能在真机上复现，所以做的是**加可观测性**，不是猜着改逻辑：

- `StatsDb.insert()` 现在检查返回值。`SQLiteDatabase.insert()` 写失败时**不抛异常、只返回 -1**
  （SQLException 被它自己吞了，日志打在 `SQLiteDatabase` 这个 tag 上）——这正好解释了
  「为什么一条失败都没留下」。现在返回 -1 会先隔 50ms 重试一次，仍失败就由调用方记账。
- 统计入库那里补一行：`stats-insert-fail <pkg> 「<detail>」 两次写入都被拒`，同时进
  `decision.log`，手机上也能看到。
- `Io` 加了排队与执行耗时埋点：任务从提交到开始超过 3 秒记 `排队 Nms 才轮到（前一个任务在堵）`，
  单个任务超过 5 秒记 `执行 Nms`。单线程队列的盲点就是「排队的任务连一行日志都不会留」，
  这两条正好补上。只观测，不改行为。

### B. 几何判据抽成纯函数并补 30 条单测

`NodeScanner` 的中央区/面积/文本长度三道闸抽到 `core/NodeGates`；`CornerSkipFinder` 的
面积、宽高比、右上角位置、文案语义、打分抽到 `core/CornerGates`。判定逻辑逐条对齐，阈值原样搬。

- `NodeGatesTest` 12 条：30%/70%、20%/80% 四条边界都是开区间（压线算外面，宁可漏跳也不误点）、
  1 平方像素下限、面积上限含等号、真实 180×84 按钮能过、整屏容器过不了。
- `CornerGatesTest` 18 条：0.15%/3.5% 面积边界、宽高比 0.5/4.5 边界、72%/22%/2% 位置边界、
  8 字上限、非跳过语义（更多/菜单/search…）、四级打分与叠义。
- 测试总数 62 → **92 条，全过**。

踩到两个坑并写进注释：① 「8 个字」用 `跳过跳过跳过跳` 数出来是 7 个，用例一开始就写错了；
② 面积「小于上限 30%」不能用正好 30000 做边界，`0.3f` 在 Float 上是 0.30000001，
100000×0.3f = 30000.001，边界值会误判成「偏小」。

### C. lint 109 → 0

| 类别 | 条数 | 处理 |
|---|---|---|
| RtlHardcoded / RtlSymmetry | 28 | `paddingLeft/Right`、`marginLeft/Right` 全部改 `Start/End`，补对称 paddingEnd |
| HardcodedText | 32 | 抽到 `strings.xml`（26 个资源，←/› 各复用一个） |
| UseKtx | 16 | `edit {}`、`toUri()`、`createBitmap`、`withClip` |
| SetTextI18n | 8 | 改 `getString(R.string.x, args)`，新增 10 个带占位符的资源 |
| Switch / ClickableViewAccessibility 等 | 12 | `SwitchCompat`；`performClick`；`withClip`；`@SuppressLint` 附理由 |
| GradleDependency / OldTargetApi / ObsoleteSdkInt | 4 | 项目级 disable，注释写明原因（targetSdk 压 34、compileSdk 37 前提未验证、`-v26` 后缀删了 AAPT 报错） |
| UselessParent | 2 | `tools:ignore` + 注释：外层 padding 是刻意的「卡片外留白」，挪上去视觉会变 |

一次性把 `Switch` 换成 `SwitchCompat` 时踩到：XML 标签名换掉之后，Kotlin 侧
`findViewById<Switch>` 也要跟着换，否则运行期类型转换崩；另外 PowerShell 单引号里的
`` `n `` 不会转义，写文件时会留下字面量反斜杠 n，两次把 XML 写坏又修回来。

### 验证

- `testDebugUnitTest` 92 条全过；`assembleDebug`、`compileReleaseKotlin`、`lintRelease` 通过，
  **lint 0 条 warning**。
- 真机（Redmi 22081212C / Android 15）：装机 0.17.82，无障碍绑定未被更新打断；
  首页、设置、跳过规则（开关已是 SwitchCompat，绿色滑块在右）、数据与维护、诊断页逐页截图核对，
  没有 `@string` 残留、没有错位或截断；统计从 6 次继续累加，无崩溃、无 `DaxiaojieIo` 告警。
- 统计写入这次**只加了观测**，第 24 条的根因仍未复现；下次出现时抓
  `stats-insert-fail` 或 `排队 Nms` 这两行就能定性。

### 后续（同日晚）

**1. 0.17.82 真机实跳**：冷启动 360 清理，`hot-open` → `match「跳过」180x84` 耗时 3ms →
点击 → 1.1 秒后 `verified (attempts=0)`。几何判据换调用方式后主路径没有退化。

**2. lint 进 CI 当闸门**：`app/build.gradle` 加 `warningsAsErrors = true`，
`.github/workflows/build.yml` 在出包前加 `lintRelease` 步骤（失败时把最后 60 行贴进
Step Summary）。这一版刚把 109 条清到 0，不设闸门过两个月就会长回来。
刻意保留的四条在 `lint { disable }` 里逐条写了理由，不用 baseline 整体压掉。

**3. 压测脚本 `tools/soak-stats.py`**：循环「切到设置 → 冷启动目标 App → 收日志」，
逐轮统计 `verified` / `stats-insert-fail` / `排队 >3s` / `执行 >5s` 四列。
写脚本时踩到两个坑：① Python 的 PATH 与 PowerShell 不是同一份，`adb` 要三步兜底
（显式参数 → PATH → `%LOCALAPPDATA%\Android\Sdk`）；② `subprocess` 用 `text=True`
会在 logcat 的 0xa0 字节上抛 `UnicodeDecodeError`，整轮日志被吞成 0 条，必须自己
`decode("utf-8", "replace")`。

**顺带观察（不是本版引入）**：360 清理今天多次在广告关闭时崩进自己的
`crashhandler.UploadActivity`，就是 design.md 第 22 条那个百度 SDK `cancelVibrate`
缺 `VIBRATE` 权限的老问题；同一批里「运满满」素材的「跳过」也出现过扫 16 次
`hits=0`（无障碍树读不到，与第 21、30 条同源）。两件都不影响结论，但压测时会被误当成
「引擎失效」，写在这里免得下次重新查一遍。

## 0.17.81 - 2026-11-08 · 核验包名判定抽成纯函数 + 15 条单测（已发布，versionCode 153）

### 为什么

design.md §8 第 3 条列着三块没有测试的判定：`NodeScanner` 的面积/位置、`CornerSkipFinder`
的几何闸、核验的包名判定。核验这段最该先补——它判错的方向不对称：

- 把真跳过判成「点进广告」：这个 App 被拉黑十分钟，下一次开屏直接不动作；
- 把点进广告判成跳过：统计虚高、落地页不进黑名单（0.17.33「我的」页那次误点就是这么进的榜单）。

这段逻辑原来整段内联在 `verifySkipOnce()` 里（服务类约 2500 行），要覆盖只能上真机、
还得靠广告整好在 800ms 核验时刻换页面才能撞到。

### 改了什么

- 新增 `core/VerifyJudge.kt`：
  - `classify(skipPkg, foregroundPkg, gateways)` → `SAME_APP / GATEWAY / OFF_APP`；
  - `statsPackage(skipPkg, foregroundPkg, outcome)` → 统计记到哪个包名下。
  判据与原内联代码逐条对应，容器放行、前台读不到、跨包三种情形语义不变。
- `verifySkipOnce()` 改为调用这两个函数，删掉内联的 `gatewaySucceeded` 变量。
- 一处加固：前台包名读成空串 / 全空白时按「读不到」处理。原逻辑会落到 `OFF_APP`，
  把真跳过记成误点并静默十分钟；`packageName?.toString()` 返回空串的机型没有实测
  样本，这里按保守方向处理。

### 验证

- `testDebugUnitTest`：**62 条全过**（新增 `VerifyJudgeTest` 15 条：同包、读不到、空串、
  跳商店、跳浏览器、空门禁集合、包名精确匹配、容器回宿主、容器未换包、容器读不到、
  以及 `statsPackage` 的四种记账口径与一条完整链路）。
- `compileReleaseKotlin` 通过。
- 真机未重跑：本次是等价抽取 + 一处保守加固，没有出新包。

### 注意

本次是等价抽取 + 一处保守加固，正常路径的跳过行为不变。0.17.81 与 0.17.80 的差异只在
代码组织和核验判定的测试覆盖上，装机回归以「服务能挂上、开屏能跳、快照能抓」为准。

## 0.17.80 - 2026-11-07 · 快照预览可读性（已发布，versionCode 152）

### 为什么

用户反馈快照页「图片显示这样不能设计规则」。拿到两张图对比后定位到两件事：

1. 淘宝那一页节点有 111 个以上，`ScreenshotOverlayView.onDraw` 对**每一个节点**都画框
   （可点击绿框、其余半透明灰框），一百多个框叠在预览图上就是一层黑网格，页面内容全被盖住；
2. 整屏比例（1220×2712）的截图铺满宽度后高度是两三屏，节点列表被顶到最下面，
   要滚很久才够得到「生成跳过规则」。

另外确认了一件事：另一张图里淘宝红包弹窗的关闭 X 落在弹窗外侧、压着商品标题，
**是淘宝自己的布局**，不是截图截错。

### 改了什么

- `onDraw` 只画「可点击节点 + 当前选中节点」。不可点击的节点不再画框。
  点选逻辑完全不变：点在空白处仍会选中「包含该点且面积最小」的节点，
  用它生成结构路径规则的能力也还在，只是不再把一百多个框糊在图上。
- `onMeasure` 把预览高度上限压到屏幕高度的 55%，`onDraw` 按较短边等比缩放并居中；
  以前是直接铺满宽高，高度受限后会被压扁。
- 触摸与长按的坐标换算同步减去居中偏移（`drawLeft/drawTop`），否则缩小后会点偏。
- 删掉已无调用点的 `scaleToView()`。

### 验证

- `assembleRelease` 通过；`lintRelease` error 0 / warning 108；单测 47 条通过。
- **2026-11-08 真机验收**（Redmi 22081212C、Android 15、versionCode 152）

  抓一张小米无障碍设置页快照（22 节点、1220×2712）后进点选页逐项量：

  | 检查项 | 实测 |
  |---|---|
  | 预览限高 | 视图区 1349px，占可用高度 2453 的 55%，占整屏 2712 的 49.7% |
  | 只画可点节点 | 22 个节点画出 8 个绿框，落在返回箭头、三个选项卡、四个列表行上 |
  | 点选精度 | 在返回箭头位置点一下，选中 `#5 Button 说明「返回」位置 (62,142) 148×124`，与真实 bounds 一致 |
  | 内容可读 | 状态栏到底部导航完整显示、居中、无裁切，文字全部可辨认 |

  `drawScale / drawLeft / drawTop` 的换算正确，没有出现「缩小后点偏」。

### 同轮回归

- **通知栏抓取**：从通知栏触发（系统代发 PendingIntent，与 adb 广播不是同一条路径），
  `ContextCompat.registerReceiver` 正常收到：`capture nodes=31` → `snapshot saved ... 1220×2712`。
  「先收起通知栏再截屏」的判定也生效——抓到的是宿主 App，不是 SystemUI。
- **appcompat 1.6.1 → 1.8.0**：首页状态栏留白正常、标题与状态栏无重叠；应用窗口止于 2453px，
  内容没有钻到导航栏下；底部 Tab 纯色可辨。深色模式下应用整体仍是浅色——项目没有 `values-night`、
  颜色硬编码，属**未适配而非回退**，文字对比正常、无黑底黑字。
- **内置默认词开关**：真机上该开关处于关闭，导致引擎对所有文字型广告 `scan ... no-match`，
  表面现象与「引擎失效」完全一致。打开后 360 清理三轮：1 轮主窗口 `nodes=1` 读不到树、
  2 轮命中（首点 3702ms / 3363ms，均 `verified attempts=0`）。开关是热重建的
  （扫描器缓存键含开关状态），改完下一个事件即生效，不需要重启服务。

### 踩坑（本轮新增）

- **`force-stop` 会摘掉无障碍且不自动恢复**：改深色模式时图省事停了一次进程，`stopped=true`、
  `enabled_accessibility_services` 直接变 null，服务不再绑定。恢复靠
  `settings put secure enabled_accessibility_services <pkg>/<cls>` 再 `am start` 一次清 `stopped`。
  **做界面回归不要用 force-stop 换配置。**
- **这台机器 adb 注入触摸会被随机丢弃**（约三到五成）：日志只留
  `MIUIInput: Input event injection from package: null action ACTION_DOWN/UP`，成功失败都打；
  判据是后面有没有跟 `[MotionEvent] publisher ..., channel '<window> (server)'`。
  批量点击必须「点完回读状态」，本轮就因一次丢弃误判过「抓取按钮失效」。

## 0.17.79 - 2026-11-07 · 无设备静态检查后的五项处理（已发布）

0.17.78 之后又做了一轮静态检查（A 坐标残留、B 落盘隐私、C 依赖、D 死代码、E 数据完整性），
这一版处理检查出来的问题。

### A. 坐标规则死代码

- 删除 `RuleStore.pointRules()`：全项目没有调用点，留着只会让人以为引擎还在执行坐标规则。
- 删除 `SkipAppRule.hasDpPoint`：无任何使用。
- 保留 `dpX/dpY` 的序列化/反序列化与规则详情页的展示分支——旧备份要能读、旧规则要看得见删得掉。

### B. 备份导出的隐私提示

`Backup` 只打 `meta.json` + `tree.json`，不含截图；但 `tree.json` 存的是整页节点的
`text` / `desc`。用户在聊天、账单、验证码页面抓过快照时，这些文字会跟着 zip 走，
而原来 `exportBackup()` 直接打包、直接弹分享面板，一个字都没提示。

现在有快照时先弹确认框：「备份包含 N 份快照的页面文字（不含截图）……发给别人或
传到网盘前，请确认没有你不想外传的内容。」没有快照时不打扰。

### C. 依赖升级

| 依赖 | 之前 | 现在 |
|---|---|---|
| androidx.core:core-ktx | 1.12.0 | **1.18.0** |
| androidx.appcompat:appcompat | 1.6.1 | **1.8.0** |

core 1.19.1 要求 compileSdk 37，本项目是 36，退到 1.18.0。
appcompat 1.8.0 对主题与 edge-to-edge 有行为变化，本项目是手写 `Ui.edgeToEdge`，
**升级后必须真机看一遍界面**（无设备时只能保证编译、lint、单测通过）。

### D. 资源与死代码清理

- 删除 13 个未使用字符串 + `bg_tabbar.xml`（删坐标规则后的遗留）
- 删除 3 处 `SDK_INT >= O` 死判断（`CaptureBubble` 2 处、`KeepAlive` 1 处、通知渠道 1 处），
  顺手清掉 `CaptureBubble` 与 `KeepAlive` 里的 `Build` 导入
- `docs/design.md` 缺口标注从 0.17.62 更新到 0.17.78，补第 27、28 条
  （图片型开屏实测、备份含页面文字）

### E. 数据库迁移提醒

`StatsDb.onUpgrade` 原来只有一句「暂无迁移」。补上说明：以后加字段必须同时写
`ALTER TABLE` 并升 `DB_VERSION`，只升版本号会让老用户查询时报「列不存在」，
统计整块失效且界面无提示（0.17.62 那次排查过两回）。

### 验证

- `assembleRelease` 成功
- `lintRelease`：error 0，warning 126 → **108**
- `testDebugUnitTest`：47 条全过

### 踩坑

- 把 `mipmap-anydpi-v26` 改成 `mipmap-anydpi`（lint 的 ObsoleteSdkInt 建议）后，
  AAPT 直接报 `resource mipmap/ic_launcher not found`——自适应图标必须待在带 API 限定的
  目录里。已回退，这条建议不适用。
- 依赖升级第一次选 core 1.19.1，被 `checkReleaseAarMetadata` 拦下：它要求 compileSdk 37。

## 0.17.78 - 2026-11-06 · 代码检查后修三项（已发布）

无测试机，只做静态检查：`gradlew lintRelease` 报了 8 个 error、130 个 warning。
逐条核过之后，7 个 NewApi 属于 Lint 无法跨方法推断版本判断，1 个 WrongConstant 是常量来源问题。

### 改了什么

1. **`TakeScreenshotCallback` 加 `@RequiresApi(R)`**（`SkipAccessibilityService.kt`）
   内部类直接继承 API 30 的接口，minSdk 是 26。调用点都有 `SDK_INT >= R` 判断，
   运行时安全，但类本身没有标注会让 lint 把整片判成 NewApi error、`gradlew lint` 直接失败。
2. **广播注册改用 `ContextCompat.registerReceiver`**（同文件，`onServiceConnected`）
   原来直接调 `registerReceiver(receiver, filter, int flags)`。该方法 API 26 就有，
   flags 传 `ContextCompat.RECEIVER_EXPORTED`（值 2）在 Android 13 以下会被系统忽略，
   功能不受影响（老系统动态注册默认导出）；但 Lint 按 API 33 常量表校验，判成 WrongConstant。
   换成 ContextCompat 后版本差异由 androidx 处理。
3. **`onDraw` 预分配对象**（`GlassBarView`、`ScreenshotOverlayView`）
   每帧 new 两个 `IntArray(2)` 和一个 `RectF` 改成字段复用。剩一处 `Bitmap.createBitmap`
   是有尺寸缓存的（只在尺寸变化时创建），Lint 识别不了条件，保留。

### 验证（本机，无设备）

- `gradlew lintRelease`：**BUILD SUCCESSFUL，error 8 → 0**，warning 130 → 126
- `gradlew testDebugUnitTest`：47 条全过
  （BuiltinRuleLogic 14 / Diagnosis 15 / SplashAccounting 12 / RuleStoreMatch 6）
- 新增 `RuleStoreMatchTest` 6 条：页面匹配判错的后果是「用户规则静默不生效」，
  界面上开关还在、就是永远不跳。把无页面规则全局生效、有页面但页面未知时不生效、
  简写后缀匹配、`MainActivity` 命中 `SomeMainActivity` 的宽松行为都钉住。

### 未做

- 真机验证：三项改动都不涉及行为，但 `ContextCompat.registerReceiver` 换了注册路径，
  通知栏「抓取」按钮要等有设备时确认一次。
- 未使用的 14 个资源、32 处硬编码中文、5 处 ObsoleteSdkInt：纯清理项，没动。

## 2026-11-06 广告投放实测（0.17.77，ac250e7d，无代码改动）

6 个 App 各冷启动 3 轮，启动一律 `am start`，每轮抓 `DaxiaojieEngine` 日志。
脚本：`.temp\run-adtest.py`，原始日志：`.temp\adtest-20261106-203605\`。

| App | 本轮是否有开屏 | 结果 |
|---|---|---|
| 微博 | 有（肯德基，纯图片） | 3 轮 0 命中；扫描树只有 31 个节点，无「跳过」文本 |
| 360 清理 | 有（文字「跳过」） | 3 轮 2 次成功：一次 7ms 首点命中，一次 3248ms（按钮 3 秒后才出现，引擎持续扫 12 次等到） |
| 高德 | 无（直接进首页） | 扫 21 次无目标 |
| 淘宝 | 无（直接进首页，截图确认） | 无事件 |
| 京东 | 无 | 无事件 |
| 抖音 | 无 | 无事件 |

结论：

1. **文字型「跳过」可靠**：360 两轮都点中，且 `verified` 核验通过（`attempts=0`）。
2. **3.2 秒那次不是引擎慢**：`scan` 从头连扫 12 次，按钮出现当帧命中（31ms 匹配、3ms 点击），
   慢的是广告页本身。说明热窗口内的持续扫描是有效的，不依赖首帧。
3. **图片型开屏仍然无解**：微博这版肯德基广告的「跳过」是图片，无障碍树里 31 个节点没有该文本，
   与 design.md 第 8、14 条一致，属平台能力边界，不是可修缺陷。
4. 淘宝/京东/抖音/高德本轮没有真实投放，样本无效——不能据此判断「跳不过」。

## 0.17.77 - 2026-11-04 · 首页直达诊断

### 为什么

0.17.75 把诊断做成了一页人话，但要看到它得走 设置 → 数据与维护 → 查看诊断 三层。
刚遇到「明明有开屏没跳」的人，第一反应是打开 App 看一眼——入口在最深的角落等于没有。

### 改了什么

- 首页「广告排行榜」卡片底部从一行入口改成两个：「查看最近记录 ›」「为什么没跳过 ›」，
  点后者直接进 `DiagnosisActivity`。
- 服务连接/断开不再进诊断时间线（原来只过滤了「连接成功」）。
  原因是实测装包后服务重连会连打两三条「被系统断开」，把真正的跳过记录挤到下面，
  而概览里那行「无障碍服务：运行中/已断开」已经说清了当前状态。

### 验证（ac250e7d，0.17.77 本地包）

- 首页底部两个入口依次可见，点「为什么没跳过 ›」直接进诊断页，
  概览与时间线正常，不再出现「服务被系统断开」的条目。
- **入口位置随排行榜条目数变化**：3 个应用时 y≈1847，4 个应用时 y≈2128。
  测试必须先 `uiautomator dump` 取 bounds，不能写死坐标——写死会导致「怎么点都没反应」，
  一度误判成「冷启动后几秒内点不动」，实际是点在了排行榜的行上。

## 0.17.76 - 2026-11-04 · 修诊断页偶发空白（0.17.75 发布后当日补）

### 为什么

0.17.75 发出去后，用 Release 包复验：受控页冷启动触发 `verified`，紧接着打开诊断页，
页面却是「还没有可读的记录」。当场 `run-as` 看 `decision.log`，`verified` 那行明明在文件里。

原因是读取路径只挑一处来源：结论日志非空就用它，不再看别处。
结论日志由服务进程写，UI 进程打开诊断页的那一刻文件还没读到最新几行时，页面就是空的。
单看代码看不出来，只有「装完包立刻触发跳过、立刻打开诊断页」这个时序能撞上。

### 改了什么

- `DiagnosisActivity.collectLines()`：结论日志 + 滚动日志 + 内存记录三处合并，
  内存行补当天 `MM-dd` 后统一成落盘格式，`distinct()` 去掉三处重复，再按时间排序。
- `fromDisk` 提示改为「内存为空且合并结果非空」时才出现。

### 验证（ac250e7d，0.17.76 本地包）

- 装包 → 等 20 秒预热 → 受控页 `HideActivity` 冷启动 → 立刻打开诊断页：
  显示「最近一次跳过：SkipTest（07:06:50）」+ 两条记录（含 06:58:34 的历史），计数 2 次。
- 修复前同一时序为空白页。

### 踩坑

- 三来源合并会带来重复行：内存 `HH:mm:ss.SSS` 与落盘 `MM-dd HH:mm:ss.SSS` 不是同一个字符串，
  `distinct()` 去不掉。必须先补日期再比较。
- 合并后最多约 900 行，`explain` 里逐行查应用名，靠 `AppLabels` 的 30 条缓存兜住；
  不缓存列表的话这里会变成几百次 PackageManager 跨进程调用。

### 测试环境（与本 App 无关，但会误导排查）

- **`adb shell monkey` 会打开系统自动旋转**：方向锁定从开（0）变成关（1）。
  实测 monkey 启动 skipad 或 skiptest 都会改；而 `adb install -r` 连续 3 次、
  `uiautomator dump`、`am start` 均不改。以后启动 App 一律用
  `adb shell am start -n com.noteatoranges.skipad/.ui.MainActivity`，不要用 monkey。
  2026-11-04 这次「谁把方向锁定关了」查了一上午，元凶就是它。

## 0.17.75 - 2026-11-04 · 诊断可见化：把引擎痕迹翻成人话（已发布）

### 为什么

维护页的「引擎诊断」原来把 `verified` / `no-ad-evidence` / `reject=「跳过」在中央区域`
这类英文短码直接弹出来。写它的人一眼能懂，用的人只看到一屏代号——
「刚才那个 App 为什么没跳过」这个问题仍然没有答案。诊断的价值不在记录多全，
在于**用户能不能读懂**。

### 做了什么

- 新增 `core/Diagnosis.kt`：把痕迹行翻译成中文结论，带 `Tone`（成功/警告/提示）
  与 `Kind`（跳过结果 / 未动手原因 / 抓取 / 服务状态）。**只在读的时候翻译**，
  埋点一行没改，`logcat | grep verified` 仍然可用。
- 新增 `ui/DiagnosisActivity.kt`：「引擎诊断 → 查看诊断」进入。顶部概览
  （最近一次跳过、服务是否在线、顺利跳过/没跳成次数），下面是时间线（时间 + 一句话 +
  一句原因），右上角「原始日志」保留完整原文。
- 新增**结论日志** `files/engine/decision.log`：`EngineTrace.add()` 里按前缀识别
  `verified / giveup / landing / off-app / userfree-skip / demote-page-skip / miss /
  hot-close / hot-skip / capture* / snapshot saved / service-*`，额外追加一份，
  超 64KB 裁到最近 240 行。原因：滚动日志只有 3×300 行，一次冷启动的 scan
  就能写掉一百多行，上午跳过成功那条下午就没了。
- 时间线过滤：
  - 服务「连接成功」不进时间线（只在概览占一行），否则每次重连刷一屏；
  - 相邻同文案且时间差 ≤3 秒才折叠（同一次操作打出的多条）；
  - 同一 App **30 秒内已经出过跳过结果**，其后的 `miss` / `hot-close` 不再显示——
    否则「跳过成功」下面紧跟着「看了一圈没找到」，自相矛盾。
- 扫描拒绝理由翻成人话（`reasonOf`）：疑似教程 / 文本超长 / 中央区域 / 面积上限 /
  no-root 等 13 条。
- 维护页文案同步：「查看」→「查看诊断」；清空弹窗说明三份记录的区别，
  「只清内存」不会清掉诊断页看到的历史。

### 验证

- 单元测试 `DiagnosisTest` 15 条全过（各事件类型的标题/原因、噪声行、
  落盘时间戳、服务事件不计入跳过、30 秒抑制窗口）。
- 真机 ac250e7d：受控工程 `HideActivity` 冷启动 → `verified ... (attempts=0)`
  → 诊断页显示「SkipTest 跳过成功 / 点的是「跳过」，第一次点击就生效」；
  概览「最近一次跳过：SkipTest（06:34:17）」「顺利跳过 4 次 · 没跳成 0 次」。
- 跨重启保留：装包重装后，06:24 的微博跳过记录仍在（读的是 decision.log）。
- 「原始日志」仍是完整内存日志（`ev-nopkg` 一类过程行都在），不是筛过的那份。
- 清空后空态：概览卡隐藏，提示「让一个 App 冷启动一次再回来看」。

### 踩坑

- **`matchEntire` 必须整串匹配**：`USERFREE` / `CAPTURE_EMPTY` 两条正则没写到行尾，
  用 `matchEntire` 永远不命中（两者都改成了 `find`）。单测一次就暴露了。
- **时间戳长度判断**：内存 `HH:mm:ss.SSS` 是 12 字符、落盘是 18 字符，
  最早写成 `> 8` 直接 substring 越界，13 条用例全崩。
- `tally` 最初把所有 `Tone.OK` 算成「顺利跳过」，结果服务连接也被算进去，
  出现「顺利跳过 4 次」但列表全是「无障碍服务已连接」。加 `Kind` 后才分开。
- **本机跑不了 Gradle 测试**：用户名 `wang'chen` 含单引号，
  Gradle 生成的 `@...gradle-worker-classpath...txt` 参数文件路径被破坏，
  worker 报 `ClassNotFoundException: GradleWorkerMain`。把 JDK 与 Gradle 主目录
  挪到无引号路径（`H:\jdk21`、`H:\gradle-home`）后正常：
  `$env:GRADLE_USER_HOME='H:\gradle-home'; $env:JAVA_HOME='H:\jdk21'`。
  `tools\build-local.ps1` 本身不受影响（不 fork test worker）。

## 0.17.72–0.17.73 - 2026-11-04 · 删除坐标规则，聚焦快照识别（未发布）

### 为什么删

用户判断：**识别不出来的广告，点坐标本来就没意义——用户自己点关闭按钮更快，
而且坐标规则位置一变就点到别处**。整条「按屏幕坐标」的链路全部移除：

- 悬浮球长按菜单（「抓快照 / 点坐标」两项）整体删掉，长按 = 单击 = 抓取，
  少一层等待；`CaptureBubble.onLongClick` 与 `bubbleLongClicked` 一并移除。
- 快照详情页的「长按截图取点」删除（`askLongPressPoint`）。
- 纯图标节点的「按现在的位置记」「挨着某个字记」两个选项删除
  （`askFallback` / `askAnchor` / `useAnchor`）。
- 冷启动自动执行坐标规则的 `schedulePointTaps` 删除，
  `resolvePoint` / `findAnchorRect` / `POINT_RETRY_OFFSETS` / `POINT_MAX_WINDOW_AGE_MS` 一并清理。
- 旧坐标规则数据保留在库里但不再执行，规则列表显示「坐标规则（已停用），建议删除」。
- `SkipAppRule` 的 `dpX/dpY` 字段保留（兼容旧备份与旧规则反序列化），只是不再写新值。

### 顺带的三项优化

- **节点列表排序**：文案像「跳过/关闭/skip/close/×」的排最前，其次可点击，
  最后按面积从小到大。以前整页容器和关闭钮挤在一起，用户得自己找。
- **补全页面名**：抓快照时 `lastActivityClass` 为空就退到窗口根节点的类名，
  避免规则落成「整个 App 生效」。
- **无页面规则的误点防护**：`nodeRulesAsScannerRules` 对没绑定页面的规则打 `userfree:`
  前缀；`scanAndAct` 命中后先算广告证据，`userfree:` 且无任何广告迹象时**不点**，
  只记 `userfree-skip`。有页面绑定的规则行为不变。
  **0.17.74 调整**：只凭「无广告字样」拦截会误伤——大量真实开屏页只有「跳过」二字。
  改为同时要求「页面节点数 > 40」（`USERFREE_MAINSCREEN_NODES`）才拦，
  用节点规模区分开屏页与主界面。

### 验证（ac250e7d，0.17.73 本地包）

- 长按悬浮球 1200ms 直接抓取：`bubble-hide ok` → `capture nodes=3` → `snapshot saved`，
  不再弹菜单。
- 快照详情长按截图无任何反应（取点已删）。
- 节点列表首项是 `#2 TextView ⬆能点 文字「跳过」`，排序符合预期。
- 规则生成对话框只剩「文字里包含「跳过」」，无坐标相关选项。
- 新规则在冷启动时正常命中：`HIT「跳过」168x84 规则=userfree:6271f...`，
  `StuckActivity` 点了不消失 → `giveup`「目标仍在，已补刀2次不记账」，链路完整。
- 0.17.73 的「无广告迹象就拦」会把只有「跳过」二字的开屏页也拦掉，
  0.17.74 加上节点数条件后恢复正常；主界面拦截需要「主界面也有跳过字样」的真实场景，暂未构造。

## 0.17.67–0.17.71 - 2026-11-04 · 通知栏折叠状态直接抓取（仅本地验证，未发布）

### 目标

开屏只停 3–5 秒，下拉通知栏后还要展开 action 才点，根本来不及。要求：
**下拉就能看到「抓取」按钮，不用展开、不用长按。**

### 做法

系统不允许应用强制展开 action，唯一能控制收起状态外观的是**自定义视图**：

- 新增 `res/layout/notification_capture.xml`：一行文字 + 绿色「抓取」按钮，高度 48dp
  （Android 12+ 对折叠视图有高度限制）。
- `postWorkNotification` 改用 `RemoteViews`，分别设 `setCustomContentView` 与
  `setCustomBigContentView`；根布局 `notif_root` 和按钮 `notif_action` 都绑
  `PendingIntent`（MIUI 上子控件偶尔收不到点击）。
- 整条通知的 `contentIntent` 也指向抓取，少一步是一步。
- 渠道换到 `snapshot_v5`，`IMPORTANCE_DEFAULT`；旧渠道 v3（MIN）、v4（LOW）
  在 `createNotificationChannel` 时一并删除。

### 四个坑，按踩到的顺序

1. **`IMPORTANCE_MIN` 下通知整条被折叠，下拉连条目都看不到**，按钮自然也没有。
   MIN → LOW 也不行，LOW 会被归进「静默通知」分组。
2. **`setSilent(true)` 会给通知打上 `groupKey=silent`**，同样进静默分组。
   无声改用渠道 `sound=null`，不再调 `setSilent`。
3. **广播接收器注册成 `RECEIVER_NOT_EXPORTED` 时，通知按钮完全没反应**：
   按钮走 `PendingIntent`，由系统代发，发送方不是本应用 uid，直接被丢弃。
   改成 `ContextCompat.RECEIVER_EXPORTED` 后正常。
4. `groupKey` 改成自定义的 `daxiaojie_capture`，避免被系统按「静默」聚合。

### 验证（ac250e7d，0.17.71 本地包）

- 下拉通知栏，大小姐那条**收起状态**就显示「大小姐 运行中」+ 绿色「抓取」，
  右侧仍有系统的展开箭头，但不需要点它。
- 点「抓取」：`capture attempt=0 candidates=2` → `nodes=3` →
  `snapshot saved 1220x2712`，通知栏自动收起，前台回到目标 App。
- 用 `am broadcast -a com.noteatoranges.skipad.TAKE_SNAPSHOT -p com.noteatoranges.skipad`
  单独验证接收器本身可用，排除广播注册的问题。
  （**2026-12-10 起这条命令失效**：action 改成带随机后缀了，见「未发布」里的 M5；
  要单独验证接收器，改用通知栏的「抓取」按钮或抓取悬浮球。）

### 未发布

用户明确要求个人项目不要每次小改都提交/发版，这几版只出了本地包，仓库里
尚未提交（`0.17.67`–`0.17.71` 的改动都在工作区）。

## 0.17.66 - 2026-11-04 · 修悬浮球「幽灵窗口」

### 改了什么

`CaptureBubble.hide` 只有在 `removeViewImmediate` 真正成功后才把 `view` 置空。
以前失败也置空，窗口就变成既不可见、又没有任何引用能再移除的幽灵窗口，
之后每次都只打 `bubble-hide skipped view=null`，开关也关不掉，只能杀进程。

### 为什么会踩到

悬浮球全功能测试时，安装新包后出现一个 `NOT_VISIBLE` 的 skipad overlay：
`dumpsys input` 里窗口在、但点什么都没反应，切换开关只打 `view=null`。
`removeViewImmediate` 在部分时序下会抛异常，旧代码 catch 完照样把引用清空，
于是这个窗口永远留在 WindowManager 里。

### 悬浮球功能测试（ac250e7d，0.17.65 正式包）

| 功能 | 结果 |
|---|---|
| 默认关闭（`pm clear` 后） | 不显示圆钮 |
| 手动开启（需悬浮窗权限） | `bubble-show enter exists=false canDraw=true`，出现在右上角 |
| 拖动 + 位置持久化 | 拖到 `[208,1684]`，断开重写无障碍触发重连，位置不变 |
| 长按 1200ms | 窗口扩到 `[208,1684][496,1942]`，弹出「抓快照 / 点坐标」 |
| 单击抓取 | `bubble-hide ok` → `capture nodes=3` → `snapshot saved 1220x2712` |
| 菜单「抓快照」 | 同上，正常 |
| 菜单「点坐标」 | 先建一条坐标规则，再长按选它：`manual-point ... (90%,6%) ok=true` |

### 另一个发现

覆盖安装后 `SYSTEM_ALERT_WINDOW` 被系统重置成 `ignore`（`appops get` 确认），
表现是点开关直接跳系统设置页、开了也不显示。这不是程序问题，但升级后要重新允许一次；
App 已有的授权引导是对的，只是用户会以为开关坏了。

## 0.17.65 - 2026-11-04 · 悬浮球与通知都改为默认关闭

### 改了什么

- `CaptureBubble.isEnabled` 默认值定为 **false**：圆钮常驻会挡内容，由用户在
  「跳过规则与快照」里自己打开。**注意 0.17.64 里那次「默认 true」的编辑实际没有落盘**
  （提交 diff 只有日志改动），所以 0.17.64 的行为一直是默认关闭，这里补上正确实现。
- 常驻通知渠道换到 `snapshot_v3`，重要性 `IMPORTANCE_MIN`，`PRIORITY_MIN` +
  `setSilent` + `setShowWhen(false)`；同时删除旧渠道 `snapshot` 与 `snapshot_v2`。
  渠道重要性创建后不可改，只能换 id。
- 悬浮球位置持久化：拖动后把 `lp.x/lp.y` 存进 `capture_bubble` 偏好，
  重连时读回并 `clamp()` 到屏幕内。以前服务每次重连都弹回默认位置。

### 测试（ac250e7d，0.17.65 本地包）

- `pm clear` 模拟新用户：悬浮球不出现（`dumpsys input` 无 skipad overlay），
  符合默认关闭。
- 通知渠道 `snapshot_v3` 的 `mImportance=1`（MIN）。此时 `POST_NOTIFICATIONS`
  未授予（`pm clear` 重置），通知完全不显示——比 MIN 更不显眼，但保活优先级也最低。
- 授权悬浮窗后手动开启：`bubble-show enter exists=false canDraw=true`，圆钮出现在
  `[1040,1017][1220,1197]`。
- 拖动到 `[208,1684][388,1864]` → 断开再写回 `enabled_accessibility_services`
  触发服务重连 → 位置仍是 `[208,1684][388,1864]`，持久化生效。
- 长按 1200ms：窗口扩展到 `[208,1684][496,1942]`，截图可见「抓快照 / 点坐标」两项。
- 单击与菜单项「抓快照」都正常：`bubble-hide ok` → `capture nodes=20` →
  `snapshot saved 1220x2712`。

### 操作坑

- `input tap` 对重连后/拖动后的悬浮球不一定生效，`input touchscreen tap` 才行；
  长按要用 `input touchscreen swipe x y x y 1200`（原地），`input swipe` 与
  `input motionevent DOWN/UP` 都弹不出菜单。
- `pm clear` 会重置 `POST_NOTIFICATIONS` 与 `SYSTEM_ALERT_WINDOW`，测默认行为后
  要重新授权，否则点开关只会跳系统设置页。

## 0.17.64 - 2026-11-03 · 抓取入口改为悬浮球

### 改了什么

- `CaptureBubble.isEnabled` 默认改为 `true`：通知栏不再提供「抓取快照」，不开悬浮球就没有入口。
- `postWorkNotification` 去掉抓取 action 与广播 PendingIntent，整条通知只负责
  「运行中」和点进来；文案改为「正在跳过开屏广告 · 点此查看设置」。
- `Backup` 恢复时 `bubble` 缺字段按开处理（否则旧备份会把新默认值覆盖回关闭）。
- `BUBBLE_HIDE_DELAY_MS` 350 → 800，悬浮球恢复时间 1500 → 3000ms。
- `ScreenshotOverlayView.onTouchEvent`：竖向滑动超过 touchSlop 时把事件交还父 `ScrollView`。
- `CaptureBubble.show/hide` 增加日志（`bubble-show enter exists=` / `bubble-hide ok`）。

### 为什么要改

0.17.63 的抓取入口在通知栏，下拉通知栏对 3–5 秒的开屏太慢。悬浮球点一下就能抓，
且测试机实测抓取结果完整。

### 验证（ac250e7d，0.17.64 本地包）

- 悬浮球显示正常；点击坐标以 `dumpsys input` 的 `touchableRegion` 为准
  （`[1040,1017][1220,1197]`，圆心约 `1112,1089`；`mAttrs` 里的 900 是布局坐标，
  直接按它点会落空）。
- 抓取：`capture nodes=3 windows=1`（受控页）、`nodes=49`（微博主页），
  截图 `1220x2712` 全屏，与 uiautomator dump 的坐标系一致。
- **截图里没有悬浮球**：`bubble-hide ok` 之后才抓帧。此前在详情页看到的绿色圆钮
  是悬浮球浮在 App 界面上的叠加层，不是快照图片内容——关掉悬浮球再打开快照即可证实。
- 端到端：抓取 → 详情页滚动到节点列表 → 点选「跳过」→ 生成规则（自检「这一帧命中 1」）
  → 保存 → 规则列表出现「文字里包含「跳过」 / 动作：点一下」。

### 修掉的真实 bug：详情页滚不动

截图是整屏比例（1220×2712），`ScreenshotOverlayView` 高度约 2445px，
节点列表和「生成跳过规则」按钮全在它下方。原来 `onTouchEvent` 无条件 `return true`，
`ScrollView` 收不到任何滑动事件，用户永远滚不到列表——抓完快照却没法建规则。
现在竖向滑动超过阈值就 `requestDisallowInterceptTouchEvent(false)` 交还父容器，
点击仍然照旧选中节点。

### 待查

- 覆盖安装后无障碍服务被系统清空（`enabled_accessibility_services=null`），
  即使已授予 `WRITE_SECURE_SETTINGS` 也没有自动恢复，需要手动写回。
  `onUnbind` 里已有 `KeepAlive.checkAndRecover`，这次没生效，原因未确认。

  **2026-11-03 21:45 复测：连续覆盖安装 5 次，5/5 自动恢复**，
  耗时 1.4–6.7 秒（首次 6.7s，其余 1.4–1.5s），每次都伴随
  `enabled_accessibility_services` 保持有值。授予 `WRITE_SECURE_SETTINGS` 之后
  恢复是稳定的；21:09 那次失败只能按偶发处理，未再复现。若以后再次遇到，
  先确认权限仍在（`dumpsys package | grep WRITE_SECURE_SETTINGS`），
  再看 `connect.log` 里安装时刻有没有 `service-connected`。

## 验证 - 2026-11-03 · 遗留三件（无代码改动）

### 1. 受控工程编译问题解决，但回撤仍然覆盖不到

`H:\skiptest` 里没有 gradle wrapper、系统 PATH 里也没有 gradle。可用的在
`%USERPROFILE%\.gradle\wrapper\dists\gradle-9.8.2-bin\...\gradle-9.8.2\bin\gradle.bat`，
配上 `JAVA_HOME=G:\teleagent工作区\.temp\jdk\jdk-21.0.13+9` 能正常 `assembleDebug`。

新增 `DelayedStageSplashActivity`（第 1 段点完后延迟 N 毫秒再进第 2 段），用来给
「过渡页回撤」造时序。900ms 与 1500ms 两版都试过，**都不行**：

- 900ms 版：第二段在 496ms 就出现 `retry-check new=FrameLayout`，续窗先开，
  点击落在第一段残留按钮上，第一段的 `pending` 被覆盖；
- 1500ms 版：同样在 506ms 出现 `retry-check new=FrameLayout lastHit=SecondAdAltActivity`，
  说明 `lastActivityClass` 已经提前变成第二段，续窗照样提前开。

根因是 Activity 切换本身会产生 `FrameLayout` 的 `wcc-switch` 事件，引擎在 500ms 左右
就会开续窗。**受控工程构造不出「第一段先核验记账、第二段再触发回撤」的时序**，
这条只能靠真实 App（猎豹 `SplashAdActivity`、360 的百度 mobads）验证。

### 2. 统计写入：10 次连续跳过，10/10 对上

不读数的前提下连跑 10 次 `HideActivity`，累计 69 → 79，与 10 次 `verified` 完全一致。
中途没有任何 `stats-insert` 失败。design.md 第 24 条那个整段失效**无法复现**，
暂按「旧进程的一次性状态 / 测试期间 dump 重建服务」处理，不再投入。

### 3. 淘宝、抖音：仍然没有开屏广告

- 淘宝：`scan 23 次`、`nodes=155`、全程 `no-match`，6 秒后前台上是 `TBMainActivity`，
  也就是没有开屏，直接进主界面；
- 抖音：`scan 27 次`、`nodes=34`，8 秒后**仍停在 `splash.SplashActivity`**，
  树里没有「跳过」文本。节点只有 34 个，说明开屏大概率是图片/视频自绘，
  属于 0.17.62 停掉几何猜测之后覆盖不到的那一类。样本量仍不足以下结论。

## 验证 - 2026-11-03 · 受控工程全量回归 + 保活（无代码改动）

真实广告样本太薄（18 轮只碰到 6 次），把 `H:\skiptest` 里构造好的形态全部跑一遍，
再补上保活/掉线恢复。跑之前确认源码与设备上的 APK 一致（源码 11:22:08、APK 11:22:34）。

### 受控工程结果

| 用例 | 结果 | 判定 |
|---|---|---|
| HideActivity | HIT 1、记账 1 | 通过 |
| StuckActivity | HIT 2、补刀后 `giveup`、记账 0 | 通过 |
| DialogActivity | HIT 1、`win-hit` 1、记账 1 | 通过（多窗口那条路通） |
| LandingActivity | HIT 1、`landing` 1、记账 0 | 通过（识别成同包落地页，不记账） |
| WebViewActivity | HIT 1、记账 1 | 通过（H5 的「跳过」进了无障碍树） |
| TwoStageSplashActivity | HIT 2、记账 1，第 3 段未被点 | 通过 |
| AdTagSplashActivity | HIT 2、记账 1 | 与源码旧注释不符，见下 |
| PlainStageSplashActivity | HIT 2、记账 1、`demote` 0 | 与源码旧注释不符，见下 |
| ToMainActivity ×3 | 续窗 1/1/0，`plain-act learn` 0 | 覆盖不到，见下 |

**两段开屏只记 1 次是设计行为**：`pending` 是单例，第二段在 800ms 核验延迟内出现并点掉时，
第一段那条根本不会记账（0.17.60 已记录）。所以 AdTag / PlainStage 的「前一条被回撤」
在受控工程里永远走不到——两段间隔 <800ms，走的是覆盖而不是回撤。
**过渡页回撤与空窗页学习这两条，受控工程覆盖不到**，只能靠真实 App（360、微博、猎豹的日志）。
要让它们可测，得构造「第二段稳定晚于 800ms」的变体，但之前试过 1.2 秒延迟会先触发假续窗。

### 保活 / 掉线恢复

| 场景 | 结果 |
|---|---|
| `adb reboot` 后 | 无障碍自动恢复（系统按 `enabled_accessibility_services` 重新绑定），进程 7144，`KeepAliveJobService` 已调度 |
| 省电模式（`low_power=1`） | 进程保留、服务保持绑定，冷启动 HideActivity 正常 `HIT「跳过」168x84` + `verified` |
| `am kill` | 杀不掉——前台通知把 adj 抬住了（符合设计） |
| `am force-stop` | 无障碍被停且**不会自愈**，`enabled_accessibility_services` 变 `null`，必须手动写回 |

### 关键发现：`uiautomator dump` 会让服务重建

第一次跑 11 个用例时**全部零命中**，日志统一是 `wsc ... prev=com.miui.home fresh=false`。
单独验证：只执行一次 `uiautomator dump`，立刻出现 `service-unbind`；紧接着冷启动 App，
`prev=null fresh=false`，整轮零扫描。原因就是服务重建后重新计 20 秒预热期。

这条推翻了 0.17.62 回归里「猎豹 r1 漏跳是未知服务重连」的归因——那次是脚本每轮读统计
（`dump`）自己触发的。**以后批量验证里读数与启动必须隔开 20 秒以上**，否则测到的全是预热期。

## 0.17.63 - 2026-11-03 · 预热期放行系统广告容器

### 为什么改

0.17.62 回归里，猎豹 r1 出了容器广告但一次没跳。日志是
`wsc com.cleanmaster.mguard_cn prev=com.miui.home fresh=false`，全程零扫描。
`fresh=false` 只可能来自 `warmingUp`——服务在那轮之前重连过，`connectedAt` 被重置，
广告落在 20 秒 `SERVICE_WARMUP_MS` 之内。

预热期本身不能删：它防的是「服务刚连上、屏幕上停着一张正常页面，词表把正文里的‘跳过’
当成按钮点掉」（0.17.33 实测点过微博「我的」页）。但系统容器页面上只有开屏广告本身，
可点的只有 `view_skip_button_nearby_top_right` 这类具名控件，不存在正文误伤面。

### 改了什么

- 新增 `warmupExempt(pkg)`：只有 `SYSTEM_AD_GATEWAYS` 里的包（当前仅
  `com.miui.systemAdSolution`）在预热期放行，其余一律照旧。
- 三个判断点同步放行：WSC 分支的 `freshSwitch`、`wcc-switch` 兜底路径的 `!warmingUp`、
  `enterHotWindow` 的预热拦截。
- `EngineTrace.addConnect()`：服务连接事件单独写 `files/engine/connect.log`
  （保留 60 行）。常规落盘只有 3×300 行，`scan` 一秒几条，一次冷启动就把
  `service-connected` 顶掉了——这次排查就卡在这上面。`trimLocked`、`files()`、
  `exportText()` 都已排除该文件，避免它被当成序号 0 的老日志删掉。

### 验证（真机）

- 制造预热期的方式：`am force-stop` 大小姐 → 立刻重开无障碍 → 4 秒内冷启动。
  6 轮里 3 轮出现容器广告，**3/3 命中并 `verified`**，走的是 `wcc-switch` 兜底路径
  （容器事件里 `prev=null`，WSC 分支本来就不进），`hot-hit` 6–8ms。
- 反向验证：预热期内冷启动微博，日志只有 `wsc ... fresh=false`，没有 `hot-open`、
  没有 `HIT`，广告页（`com.sina.weibo.mobileads.view.b`）没被点——普通 App 仍被拦住。
- 预热期结束后再启动微博：`HIT「跳过」174x96`、`hot-hit 433ms`、`verified`，恢复正常。
- 未跑 CI 单测：本次改的都是服务内分支判断，没有可下沉的纯逻辑。

### 操作坑

- **`am force-stop com.noteatoranges.skipad` 之后 MIUI 不会自动恢复无障碍**，
  `enabled_accessibility_services` 会变成 `null`，必须手动 `settings put` 写回去。
  这次有一批微博测试就是这样空跑的（服务根本没起来，日志一片空白），
  所以脚本里必须每轮检查 `a11y_ok()`。

## 验证 - 2026-11-03 · 0.17.62 六款 App 回归（无代码改动）

0.17.61 动的是公共路径（`wcc-switch` 清状态），0.17.62 又停了右上角猜测。
微博、360、高德那批结论都是改之前测的，必须在新版本上重跑。18 轮冷启动
（六款 ×3），每轮额外读一次「累计已跳过」当统计写入的探针。

### 结果：6 次真广告全跳，0 误点

| App | 轮次 | 出广告 | 命中 | 记账 |
|---|---|---|---|---|
| 360 清理大师 | r2/r3 | 百度 mobads | 「跳过」120x120 | 1 / 1 |
| 微博 | r2/r3 | 开屏 | 「跳过」174x96 | 1 / 1 |
| 猎豹清理大师 | r3 | 小米容器 300x189 | 1 | 1 |
| 高德地图 | r2 | 开屏倒计时 | 「5」269x96（`splash-countdown-num`） | 1 |

- `gate-max` 0 次、`giveup` 0 次、`off-app` 0 次、落地页 0 次、`corner-hit` 0 次；
- 统计 40→46，与 6 次 `verified` 一一对应，**design.md 第 24 条的写入失效没有复现**；
- 淘宝、抖音各 3 轮全无广告，样本仍不足，不能据此说这两款没问题。

### 1 次真实漏跳：服务重连落在预热期

猎豹 r1 出了容器广告，日志是 `wsc com.cleanmaster.mguard_cn prev=com.miui.home
fresh=false`，全程零扫描。`fresh=false` 只可能来自 `warmingUp`——
服务在这轮之前重连过，`connectedAt` 被重置，20 秒 `SERVICE_WARMUP_MS` 之内
不认任何「切 App」。诱因没查到：r1 的 `logcat -c` 把 `service-connected` 那行清掉了。

这属于保护期带来的必然代价，不是判定错误。**改进方向（未实施）**：预热期目前一刀切，
而系统容器广告走的是具名 viewId（`view_skip_button_nearby_top_right`），
误点风险远低于词表扫描；可以考虑让「容器 + 具名 viewId」在预热期也放行。
改之前必须先在 `H:\skiptest` 上验证，不能直接发版。

> 2026-11-03 补记：这次的诱因后来查清了——是本脚本每轮读统计时的 `uiautomator dump`
> 解绑并重建了无障碍服务，见文末「受控工程全量回归」一条。0.17.63 的容器放行仍然有效
> （重启、系统重绑、覆盖安装都会重连），但**它不是这次漏跳的原因**。

## 验证 - 2026-11-03 · 猎豹容器广告（0.17.62，无代码改动）

0.17.61 改的是「`wcc-switch` 兜底路径也要清规则计数」，当时只验证到「装完不报错」，
真机一次广告都没等到。这次等到投放，补上验证。

### 结论：修复有效

连续 8 次容器广告（`com.miui.systemAdSolution`，跳转按钮 300x189）：

- 8 次全部首点即中，`hot-hit` 121ms 内，随后 `verified (attempts=1)`；
- **`gate-max` 一次都没出现**（0.17.60 时第二轮起每轮 12 行 `2/2`，一次点不下去）；
- `giveup` 0 次、`action-fail` 0 次；
- 第二轮起重复命中走的是 `match-dup` 与 `gate-cd 1200ms`，属于规则内冷却，不是次数上限。

日志：`.temp/hunt-container/container-1-1439.log`、`container-2-1441.log`、
`verify-r1..r6.log`（后六轮）。

### 顺带发现

- 清掉猎豹数据后，它除了系统容器还多了一条**自有开屏** `SplashAdActivity`，
  按钮是文字「跳过」（`id/aoc`），也被正常点掉。这条路径的 `hasAdEvidence` 为 false
  （无 SDK 前缀、无「广告」字样、无倒计时），只影响「过渡页回撤」是否可撤，不影响记账。
- **统计写入曾整段失效**：12:26–14:52 之间 10 次 `verified` 没有进 `skipad.db`
  （「最近记录」最新一条停在 12:05，累计次数一直是 37）。14:53 进程重启后恢复，
  之后每跳一次必 +1（实测 39→40、40→41）。原因未定位，`DaxiaojieIo` 无失败日志，
  怀疑是旧进程的 IO 单线程被某个任务卡住、队列积压；**列为待查**，
  复现方式：持续运行进程、连续触发跳过、每轮读「累计已跳过」。见 design.md 第 24 条。

### 操作坑（这次踩到的）

- **`am force-stop com.noteatoranges.skipad` 会连带停用无障碍服务**，MIUI 不会自动恢复。
  重开要 `settings put secure enabled_accessibility_services` + `accessibility_enabled 1`。
- 服务重连后 **20 秒预热期**（`SERVICE_WARMUP_MS`）内不认任何「切 App」，
  日志是 `wsc ... fresh=false` 且不扫描。这期间冷启动出来的广告**一定不会跳**，
  不是判定失败。实测 14:53:45 的容器广告就是这样漏掉的。
- `pm clear` 猎豹后先弹隐私协议页，`input touchscreen tap` 和原地 `swipe` 都点不动
  「同意」，要先 `input keyevent 61` 把焦点移到按钮、再 `keyevent 66`（回车）才生效。

## 验证 - 2026-11-03 · 备份恢复实测（无代码改动）

0.17.59 把备份标识从 `SkipAd` 改成 `daxiaojie`，同时加了 `LEGACY_APP_NAMES` 兼容。
这套兼容此前只存在于代码里，没在真机跑过。这次补上端到端验证。

### 结论：正常

- **导出**：`大小姐-backup-<时间戳>.zip` 落在 `Android/data/com.noteatoranges.skipad/files/backup/`，
  内容为 manifest.json + rules.json + keywords.json + engine.json + 快照节点树。
- **旧标识兼容**：造了一份 manifest 里 `app` 写 `SkipAd`、带一条规则和两份引擎开关的包，
  恢复提示「已恢复：规则 1 条、关键字 0 条、快照 0 份、设置 2 项」、「这份备份来自 0.17.58」，
  进规则页能看到那条规则。**改名没有让旧备份失效。**
- **新标识**：同样的包改成 `app` 写 `daxiaojie`，恢复结果为规则 0 条，规则页回到
  「还没有自建规则」——`RuleStore.importFrom` 是覆盖式写入，空数组会清空旧规则。
- **后悔药**：每次恢复前自动导出一份当前数据，文件名带时间戳，实测生成。
- **备份不含统计**：统计在 `StatsDb`，不在 zip 里。恢复不会改动「已跳过 N 次」。

验证用的测试规则与测试 zip 已全部删除，设备上规则页回到空状态。

### 操作坑（换电脑做同类验证时会重新踩）

- `input tap` 在这台设备上对部分 View 无效（点 tab、点按钮都没反应）。
  能用的是 `input touchscreen tap x y`，以及 `input swipe x y x y 120`（原地短按）。
- 系统对话框（AlertDialog）用坐标点最稳，但按钮位置要先 dump 确认；
  键盘 TAB（`input keyevent 61`）能在页面间移动焦点，dump 里看 `focused="true"` 确认，
  但对话框内的按钮用 ENTER 不触发，仍要坐标点。
- **`adb push` 到 `Android/data/<包名>/files/backup/` 会把文件名截断**：
  `clean.zip` 变成 `clea`、`legacy-SkipAd.zip` 变成 `legacy-SkipA`。
  推完必须 `mv` 改回带扩展名的全名，否则 App 的 `latestBackup` 会选错或读不到。
- 备份文件名带中文（`大小姐-backup-...`），跨设备传输时也可能遇到命名问题；
  目前不影响本机使用，暂不改。

## 0.17.62 - 2026-11-03 · 停用右上角几何猜测

### 为什么停

不是一次误点，是全量账：24 次真实冷启动（0.17.60 三轮 + 0.17.61 一轮 + 容器取证六轮），
它只触发过 2 次，都是高德地图右上角的「图层入口」（`1072,288-1204,408`，真实功能按钮），
**成功跳过真广告 0 次**。

更早的记录也一致：微博「我的」页编辑按钮、通知直连落进功能页、桌面网格小图标——
每次都是出事之后补一道闸（2.5 秒时间闸、可滚动整页放弃、不补刀）。

它的定位本来是「广告有跳过按钮、但既没文字也没 skip 类 id」的唯一出路。
这类开屏在 24 次样本里一次都没出现。零收益、持续误点，按「宁可少跳不可乱点」不该默认开。

### 改了什么

- `scanAndAct` 里那段主动调用整段注释掉，`CornerSkipFinder` 与 `CORNER_RULE` 都保留，
  恢复只需取消注释（但要先拿到「几何命中且确实跳掉了广告」的真机证据）。
- 辅助功能说明文案删掉「必要时按右上角位置猜一次」——那句话现在已经不成立，
  留着等于给用户一个错误的安全预期。

### 影响面

- 收益：高德这类「冷启动直接进主界面」的场景不再被点。
- 代价：真遇到「无文字、无 id、只能靠位置猜」的开屏会漏跳。24 次样本里暂无此形态。
- 核验路径里 corner 那段（`p.ruleId == CORNER_RULE.id`）不会被走到，代码保留。

### 验证

同条件重跑高德冷启动 3 次，日志里不应再出现 `corner-hit` 或 `hot-hit 规则=corner-skip`。

## 0.17.61 - 2026-11-03 · 兜底路径也必须清规则计数（小米广告容器漏跳）

### 怎么发现的

0.17.60 跑批 18 次冷启动，猎豹清理大师三轮都有广告，只跳掉一轮。日志里是：

```
hot-open com.miui.systemAdSolution
match ... HIT「com.miui.systemadsol」300x189 规则=ad-skip-viewid(viewId)
gate-max com.miui.systemAdSolution|ad-skip-viewid 2/2
（同样一行重复 12 次）
```

第一眼像「按钮点不动」。翻第一轮的时间线才发现不是：0.17.60 第一轮猎豹是**成功跳掉**的，
那次把 `ad-skip-viewid` 的 `maxCount=2` 用满了；之后每一轮容器广告一来，`count` 还停在 2，
`gate` 在点击**之前**就把动作拦下了——是根本没点，不是点了没用。

### 根因

`ruleState` 的计数只在 `onAppSwitched` 里清零，而 `onAppSwitched` 只挂在 WSC 的
`freshSwitch` 分支上。小米广告容器走的是 `wcc-switch` 兜底路径，那条路 0.17.58 只补了
`resetRetryState`（续窗三件套），**漏了规则计数**。

同一个坑 0.17.58 已经踩过一次（续窗状态），当时的结论写在 design.md 第 23 条：
「两个入口都要清」。这次漏的是另一类状态，说明逐个补是不行的。

### 改法

`wcc-switch` 分支不再单独调 `resetRetryState`，改成调 `onAppSwitched(ep)`——
它内部就是「清矩形桶 + 清续窗 + 清规则计数」这一整套。以后往「新的一轮」里加状态，
只改 `onAppSwitched` 一处，两个入口自动同步。

### 影响面

只影响「同一个包再次进入新一轮」时的计数重置。`wcc-switch` 有 1 分钟节流，
同一 App 不会因此反复清零；实际效果是容器广告第一次之后，第二次仍然有两次点击额度。

### 验证

- 回归：360 清理大师、微博各 1 轮冷启动，跳过与记账都正常，无误点。
- 猎豹容器广告：修复后连跑 6 次，广告一次都没填充（跑批消耗触发了频控），
  **这条修复的真实效果还没在设备上看到**，等广告恢复后看 `gate-max` 是否消失。

### 顺带记下：高德误点已稳定复现（未修）

同一轮跑批里，高德地图冷启动两次被右上角启发式点中「图层入口」
（`bounds=(1072,288,1204,408)`，高德地图的真实功能按钮），补刀判据把它拦下没有记账，
但点击已经发出去了。已补进 design.md 第 1 条，单独评估，不在本版处理。

## 工程 - 2026-11-03 · 本地出包脚本 + CI 只在 tag 构建（不动版本号）

这一条不含任何应用行为改动，0.17.60 仍然是当前发布版本。

### 起因

实测两个数字：本地改完代码增量构建 **15 秒**，CI 从 push 到 Release 上线端到端约 **4 分钟**。
更要紧的是 `push branches: [main]` 和 `push tags: [v*]` 都会触发构建——每次发版跑两遍，
main 那遍只上传 artifact、从来不下载，等于白等一倍时间。

### 改了什么

- `.github/workflows/build.yml`：去掉 `branches: [main]`，只在打 tag 时构建；
  `workflow_dispatch` 保留，需要单独验证 CI 时手动触发。
- 新增 `tools/build-local.ps1`：从 `H:\SkipAd-signing` 取 keystore 与密码，
  构建 `assembleRelease`，产物按 `daxiaojie-v<版本>-local.apk` 落到 `.temp\local-build`。

### 为什么本地包不能当发布包

签名相同（同一 keystore，能互相覆盖安装），但本地绕过了 CI 的两道闸：
`testDebugUnitTest` 和 apksigner/aapt2 校验（验签、查 debuggable）。
本地 JDK 在含中文的路径下，Gradle 起测试 worker 会 classpath 断裂，单测只能在 CI 跑。
所以分工是：本地负责快（改代码、装机看日志），CI 负责对（单测、验签、发布）。

### 踩坑

`gradlew.bat` 按**当前工作目录**找 `settings.gradle`。脚本第一次从 `G:\teleagent工作区`
直接调用，报 `Directory 'G:\teleagent工作区' does not contain a Gradle build`。
现在构建前 `Push-Location $repo`，无论从哪里调用脚本都能跑。

keystore 临时复制到仓库根（`build.gradle` 固定读 `rootDir/ci-keystore.jks`），
`finally` 里无论成败都删除；跑完实测 `ci-keystore.jks` 与其 `.bak` 都不存在。

### 实测

脚本一次跑通：14.6 秒出包，产物 2,835,874 字节——与 CI 发布包**字节数完全相同**，
说明两边 build-tools 一致，本地验证结论可以直接迁移到发布包上。

## 0.17.60 - 2026-11-03 · 过渡页不计数 + 空窗页不再续窗

两条都是 design.md「已知缺口」里的遗留项，共同点是**表面改法都会引入新问题**，
所以都改了判据本身，没有动点击行为。

### 第 18 条：启动页自带的「跳过」被记成跳过广告

清理大师冷启动时，`splash-common-text` 会先点掉启动页自己的「跳过」（126x64），
86ms 后真正的 `SplashAdActivity` 才出现、又被点掉一次。前一次不是广告，
统计里却算了一次「已跳过广告」。

**改法**：命中那一刻采集「广告迹象」（SDK 资源名前缀 / 「广告」「推广」「Sponsored」
字样 / 1–3 位纯数字倒计时），随 PendingSkip 传到核验阶段。若同一 App **两秒内**
又 verified 一次，且前一次是「无广告迹象」的弱证据，就把前一条从统计里删掉，
另记一条 `StatsStore` 事件（`过渡页跳过：包名`）。

**为什么不用 Activity 名判**：很多 App 的窗口事件不带类名（受控 App 的 `hot-open`
里 `act=` 就是空），这条判据对它们直接失效。

**为什么方向是「宁可多记」**：只有「明确没有任何广告迹象」才允许撤；有一点迹象就留下。
判错时是少撤一次（多记），不是把真广告算掉。

**代价**：需要一次额外的树遍历（上限 400 节点）。命中本来就少，可忽略。
`StatsDb.insert` 改成返回行 id，新增 `deleteById`，只服务这一处回撤。

### 第 21 条：续窗落在主界面上白扫四秒

0.17.58 日志里的 `retry-window MainActivity@831ms`：点完直接进主界面，续上的
四秒窗口一直在主界面空扫。

**没做的改法**：缩短续窗窗口、或第一次扫不到就收窗。实测第二段广告在点击后
**493–1400ms** 才出现（design.md 第 19 条还记过「4 秒窗口只剩 65ms」的情形），
任何早退都会把真广告一起漏掉——白扫四秒无风险，漏跳一段是能力回退。

**改法**：事后学习。某个 Activity 连续 **两次**作为续窗落点、整轮零命中，才记进
`plainActs`，下次不再为它开窗（`retry-skip-plain`）；该页面命中一次就立刻作废记录。
状态只在内存里，服务重启清空。

### 踩坑

**一、`hotHitCount++` 必须赶在 `exitHotWindow()` 之前。** 第一版写在 PendingSkip 构造前，
而 `exitHotWindow` 在记录点击凭据时就调用了——续窗轮点中后计数仍是 0，会被学成
「空窗页」，等于自己把续窗能力关掉。编译和单测都发现不了这种顺序错误。

**二、受控工程推翻了一个前提：第二段点击会覆盖第一段的 pending。** 引擎同一时刻只有一个
pending，第二段在 800ms 核验延迟内出现并被点掉时，第一段根本不记账。也就是说 0.17.53
加了续窗之后，「启动页记一次 + 广告页再记一次」在大多数情况下已经不会发生——
第 18 条缺口大半是被续窗顺带修掉的。

回撤逻辑只在**窄场景**生效：第二段比 800ms 核验更晚出现（实测 360 的两段间隔
493–1400ms，确实会跨过这条线）。保留它是兜底，不是主修。

**三、类名不可用时空窗学习会退化成 `FrameLayout`。** 受控工程第一轮日志是
`plain-act count act=FrameLayout hits=1`——部分 App 的窗口事件只给控件类名，
拿它当键等于把该 App 所有页面共用一个「空窗」标记，误学一次续窗能力全废。
`PlainActTracker.learn` 现在直接拒收不可用的类名（`android.*` / `java.*` / 不含点）。

**四、受控场景的坑要记下来**：两段按钮放在同一位置会被 `match-dup` 挡掉（按矩形桶判重），
第二段只能靠补刀完成、不产生第二条 verified；而给第一段加 1.2 秒延迟又会在等待期间
触发一次**假续窗**，把唯一的续窗名额用掉。两个坑都会让「两段各记一次」永远测不到。

### 验证

两块判定都抽成了纯逻辑（`core/SplashAccounting.kt`：`TransitionDemoter` / `PlainActTracker`），
`SplashAccountingTest` 用 15 个用例钉死边界——时间窗内/外、强证据不撤、时钟回拨不撤、
一次不学两次才学、命中即忘、不可用类名拒收、不同包隔离。跑在 CI 的 `testDebugUnitTest`。

抽出来的理由很直接：这两条判据都是时间序问题，真机上要广告正好在同一秒里演两段才撞得到，
受控 App 的窗口事件时序又会让结论飘。放 JVM 上才是能重复的验证。

受控工程（`H:\skiptest`）负责证明接线：`no-ad-evidence` / `ad-evidence` 按页面内容区分，
`plain-act count act=MainOnlyActivity hits=1` 只在续窗落点是真 Activity 时出现，
`act=FrameLayout` 一律不记。新增变体：`AdTagSplashActivity`（带「广告」角标）、
`PlainStageSplashActivity`（无角标）、`ToMainActivity` → `MainOnlyActivity`（点完进空主界面）。

## 0.17.59 - 2026-11-03 · 名称全面统一为「大小姐 / daxiaojie」

SkipAd 是几年前的项目，现在重新启用。0.17.50 只改了显示名，当时特意保留了一批
「用户看不到的内部标识」。这次按「所有相关的一律改」重做一遍。

### 改了什么

| 位置 | 原来 | 现在 |
|---|---|---|
| `settings.gradle` | `rootProject.name = "SkipAd"` | `"daxiaojie"` |
| `themes.xml` / `AndroidManifest.xml` | `Theme.SkipAd` | `Theme.Daxiaojie` |
| 引擎日志 TAG | `SkipAdEngine` | `DaxiaojieEngine` |
| IO 线程日志 TAG | `SkipAdIo` | `DaxiaojieIo` |
| `Backup.APP_NAME` | `"SkipAd"` | `"daxiaojie"` |
| 备份恢复失败提示 | 「不是可识别的 SkipAd 备份」 | 「不是可识别的「大小姐」备份」 |
| 代码注释里的自指 | 「SkipAd 图标」「SkipAd 的界面」 | 「大小姐图标」「大小姐的界面」 |
| 文档标题 | `# SkipAd 设计文档` | `# 大小姐 设计文档` |
| APK 文件名 | `SkipAd-vX-N.apk` | `daxiaojie-vX-N.apk` |
| Actions 产物名 | `SkipAd-apk-N` | `daxiaojie-apk-N` |
| Release 标题 | `SkipAd vX` | `大小姐 vX` |

### 老备份仍然能恢复

`Backup.APP_NAME` 从 `"SkipAd"` 改成 `"daxiaojie"`，但读取时加了
`LEGACY_APP_NAMES = setOf("SkipAd")`：manifest 里写旧标识的 zip 照样通过校验。
**新导出写新标识，旧导出仍可读**——这是改这个字段唯一稳妥的做法，直接改会把
改名之前导出的备份全部作废。

### 特意没改的（这次是硬约束，不是偷懒）

- **`applicationId` 仍是 `com.noteatoranges.skipad`**。改包名等于换一个应用：
  已装版本无法覆盖升级、两个图标并排、无障碍要重新授权、规则/统计/快照全部留在旧应用里。
  显示名改了不影响任何已有数据。
- **类名与包路径**（`SkipAccessibilityService`、`com.noteatoranges.skipad.*`）：
  改它们要同步 Manifest、几十处 import 和资源引用，收益为零、风险不小。
- **`CHANGELOG.md` 里的历史记录**：那是当时的真实状态，改了会让历史失真。
  本文件从这一版起，新条目一律用新名称。

### 排查影响

日志 TAG 变了，**所有 `adb logcat -s SkipAdEngine` 的用法都要改成 `-s DaxiaojieEngine`**，
包括排查脚本与文档里写死的命令。本仓库内已同步；仓库外的临时脚本如果还有旧的，会抓不到日志。

## 0.17.58 - 2026-11-03 · 连跑 10 次 360：统计口径错了，但抓到一个真 bug

### 先说统计口径

第一次连跑 5 次，按「HIT 出现几次」判定，得出「3 次两段都跳、2 次只跳第一段，成功率 60%」。
**这个判定是错的。** `HIT=2` 只能说明「这一轮出现了第二段广告并且两段都跳了」，
`HIT=1` 既可能是「只有一段广告」，也可能是「第二段漏跳」。

改成看 `SplashRecommendActivity` 到底出没出现，重跑 5 次并保存完整日志：

| 批次 | 第二段出现 | 结果 |
|---|---|---|
| 第 1 批 5 次 | 3 次出现 | 出现的都跳了；另外 2 次只有一段，也跳了 |
| 第 2 批 5 次 | 0 次出现 | 全部只有一段，全部跳掉 |

**所以两天加起来 10 次冷启动，没有一次漏跳。** 360 的广告投放本身在变（有时一段有时两段），
拿 HIT 次数当成功率会得到假数据。

### 抓到的真 bug：续窗状态跨轮残留

```
run2: retry-check new=FrameLayout   lastHit= age=-1 retried=true
      retry-check new=SplashActivity lastHit= age=-1 retried=true
```

`retried=true` 但 `lastHit` 是空的——这是**上一轮的状态**。

`onAppSwitched`（清续窗凭据）只在 WSC 的 `freshSwitch` 分支调用，而 360 冷启动走的是
`handleEvent` 里的 **`wcc-switch` 兜底路径**，不经过那里。于是上一轮的 `retried=true`
一路残留到下一轮：**只要那一轮出现第二段广告，就永远不会续窗**。

**改**：抽出 `resetRetryState(pkg)`，`onAppSwitched` 与 `wcc-switch` 两处都调。
这是 0.17.53 引入续窗时就该一起处理的——当时只想到「真切换」是新一轮，
漏了「内容变化兜底」也算。

### 顺带观察（未改）

续窗有时会落在 `MainActivity` 上（`retry-window MainActivity@1113ms`），
等于白开一次窗扫主界面四秒。没有误点风险（主界面没有「跳过」字样时全是 no-match），
但浪费一次预算。要不要按 Activity 名排除主界面，得先看更多形态——名字匹配太脆弱，
360 的主界面叫 `MainActivity`，别的 App 未必。

## 0.17.57 - 2026-11-03 · 真实 360 点击成功了，但续窗没触发（加诊断）

终于撞上一次有广告的 360 开屏。这一轮信息量很大：

### 广告形态（截图确认）

百度 mobads 的短剧推广，「跳过」在**左下角**，灰色圆形按钮、**没有倒计时数字**。
而且它不在主窗口里——主窗口 `nodes=1` 一直是空的，是 **0.17.37 的多窗口扫描**
在另一个窗口里找到的：

```
16.330  win-scan com.qihoo.cleandroid_cn #732
16.787  win-hit  com.qihoo.cleandroid_cn #732
16.788  match ... HIT「跳过」120x120 规则=splash-common-text
16.846  hot-hit ... 3113ms
17.673  verified
```

### 360 自己会崩（不是我们的问题）

用户手动点跳过时 360 崩了，日志：

```
Process: com.qihoo.cleandroid_cn
java.lang.SecurityException: cancelVibrate: ... has android.permission.VIBRATE
  at com.baidu.mobads.sdk.api.SplashAd.destroy
  at adsdk.rj$a$a.onAdDismissed
```

广告关闭后百度 SDK 调 `cancelVibration`，360 没申请 `VIBRATE` 权限 → 自己崩。
这是 360 集成百度 SDK 的缺陷。**我们自动点的那次没有崩**（360 进程存活）。

### 问题：续窗没触发

第二段按预期出现了：

```
17.350  wsc com.qihoo.cleandroid_cn prev=同包 fresh=false cls=...SplashRecommendActivity
```

距离点击（16.846）只有 **504ms**，`newAct` 与点击时的 `SplashActivity` 不同，
`lastHitAt` 也确实在 `performHit` 里写过（`hot-hit` 那行能证明执行到了 1144 行）。
三个条件看起来全部满足，**但 `retry-window` 没有出现，`hot-open` 也没有**。

代码位置、写入时机、判据条件都逐行核对过，找不到差异。所以先加诊断，
不猜、不盲改：在 `maybeReopenAfterHit` 开头打一行 `retry-check`，
把 `newAct` / `lastHit` / `age` / `retried` 四个值全打出来。
只在该包确实点过时才打（`lastHitAt` 存在或已续过），不会刷屏。

**装上 0.17.57 后立刻验证通过，真实 360 两段开屏全部跳掉：**

```
44.877  HIT「跳过」120x120            ← 第 1 段（多窗口里找到的）
44.927  hot-hit
45.405  wsc ... SplashRecommendActivity
45.406  retry-check new=SplashRecommendActivity lastHit=SplashActivity age=884 retried=null
45.410  retry-window act=SplashRecommendActivity after=884ms
45.536  HIT「跳过」180x84              ← 第 2 段，点掉
45.564  hot-hit
46.328  retry-check new=MainActivity lastHit=SplashRecommendActivity age=798 retried=true
```

主界面那次 `retried=true`，续窗没有再次发生——「只续一次」在真实环境也成立。
360 进程存活、无 FATAL，自动点击没有触发那个百度 SDK 的 VIBRATE 崩溃。

**这说明 0.17.56 的代码本来就是对的。** 09:55 那次没触发，三个条件看起来全部满足
却什么都没发生；这次同样的条件、同样的包、同样的路径，一次就过。中间唯一的差别是
装了一次新包（服务重启）。合理解释是那一刻服务内部某个状态没有初始化到位，
但**没有证据、不复现，就不写结论**——`retry-check` 这行保留着，下次再出现能直接看是哪个值不对。

`retry-check` 只在「这个包确实点过」时打印，每次开屏最多两行，保留成本可以接受。

### 顺带确认

- 360 的 SplashActivity 在无广告时节点树长期只有 1–4 个节点（自绘或图片渲染），
  这类情况文本规则无从下手，只能靠多窗口或坐标规则。
- 用户手动点跳过会触发 360 崩溃，自动点不会——两者走的回调路径不同。

## 0.17.56 - 2026-11-03 · 冷却有两层，0.17.55 只清了一层

0.17.55 清掉了 `ruleState` 里的规则冷却，重跑受控 App 依然是 `cooldown 501ms`。
原因：`scanAndAct` 开头还有一层**完全独立**的同 App 冷却——

```kotlin
if (lastSkipPkg == pkg && now - lastSkipAt < COOLDOWN_MS) {   // COOLDOWN_MS = 4000
    traceV("cooldown $pkg ...")
    return false
}
```

它不走 `ruleState`，所以清表对它没用。

**改**：续窗时 `lastSkipPkg = null`。只解绑包名、**不动 `lastSkipAt`**——
后者还被 `landedOnAdPage` 用来判断「点击后 3 秒内有没有出现下载类 CTA」，
清成 0 会让那条判据直接失效，等于把 0.17.40 的落地页保护一起关掉。

### 为什么连着三版都没修对

每一版修的都是「真实存在的一层」，但不是全部：

- 0.17.53：以为「点完关窗」是唯一障碍 → 补了续窗；
- 0.17.54：以为「类名过滤」和「凭据重设」是障碍 → 补了原始类名和 `retriedAfterHit`；
- 0.17.55：以为「规则冷却」是障碍 → 清了 `ruleState`；
- 0.17.56：还有 `lastSkipPkg`。

这三层冷却/闸门分布在三个不同的地方，任何一处留着，续窗都是空转。
**教训：改「能再次触发某条判定」这类逻辑时，先把这条判定前面所有的 return 和节流列一遍**，
而不是修一个跑一次。

### 待验证

重跑受控 App，预期第 2 段被点掉、第 3 段不动。

## 0.17.55 - 2026-11-03 · 续窗后规则冷却没清，白续了一个空窗

0.17.54 改完重跑受控 App，续窗这次落在第 2 段了（`retry-window ... after=495ms`），
但第 2 段仍然没被点，点掉的是第 3 段。日志里原因一目了然：

```
38.158  retry-window com.noteatoranges.skiptest act=FrameLayout after=495ms
38.161  splash-window com.noteatoranges.skiptest open
38.162  cooldown com.noteatoranges.skiptest 502ms
38.281  cooldown ... 621ms
38.411  cooldown ... 746ms
38.541  retry#1 ...
```

**续窗开了，但 `splash-common-text` 还在第 1 段点击后的冷却里**，整个第 2 段
（38.15–38.71，只有 550ms）都在 `cooldown` 中度过，一次都没命中。等到冷却结束，
第 3 段已经出现，于是点到了第 3 段。

### 根因

`onPageChanged` 是**故意**保留冷却的——注释写着「点击后页面往往会跳到下一屏，
那里若还有同一个词（App 名、标题），清掉冷却就会紧接着点第二下」。
这条对「同页面刷新」是对的，但续窗面对的是**另一个页面**，规则还带着上一页的冷却，
等于续了个空窗。

### 改动

在 `maybeReopenAfterHit` 里清掉本包所有规则的 `lastAt` 与 `count`。
和 `onPageChanged` 的保留策略不冲突：那个函数管的是同页刷新，这里管的是确认换页后的续窗。

### 连续三个错，说明什么

0.17.53 写的时候，每一个判断看起来都对：类名变了算换页、删凭据就只续一次、
续窗后能扫到。**三个都是错的**，而且都不报错、不崩、编译通过、单测通过。
只有把三段串起来真跑一遍，才依次暴露「晚一段」「无限续」「冷却挡住」。

这和 0.17.40 第一版落地页判据是同一类问题。以后凡是「状态机 + 时间窗」的改动，
必须用受控 App 串起来跑一遍再发，不能只看代码。

### 待验证

改完重跑受控 App，预期：第 1 段点掉 → `retry-window` → 第 2 段点掉 → 第 3 段不再被点。

## 0.17.54 - 2026-11-03 · 受控 App 复现出 0.17.53 的两个错

0.17.53 的续窗逻辑没有实机验证（360 的广告位空了），改用受控 App 复现。
在 `H:\skiptest` 加了三个 Activity：`TwoStageSplashActivity` → `SecondAdActivity` →
`ThirdAdActivity`，三段都带「跳过」，第 3 段用来验证「只续一次」。

**跑出来两个错，都是照 360 的形态写的代码，但机制上错了。**

### 错一：续窗晚了一整段

```
26.309  HIT「跳过」168x84 规则=splash-common-text   ← 第 1 段
26.798  wsc ... cls=android.widget.FrameLayout      ← 第 2 段的窗口事件
27.588  wsc ... cls=ThirdAdActivity
27.590  retry-window act=ThirdAdActivity            ← 续窗落在第 3 段
```

第 2 段的 WSC 只报了 `android.widget.FrameLayout`（Activity 的根视图被包了一层），
`isSystemUiClass` 按 `android.` 前缀把它当成系统控件滤掉，`realCn` 为 null，
续窗判据根本没被调用。等到第 3 段报出真类名，才触发。

**改**：换页判断改用**原始** `event.className`，不用过滤后的 `realCn`。
真实 360 报的是真类名，受控 App 报的是 FrameLayout，两条路都要走通。

### 错二：防重入实际失效

原设计是「续完就删凭据」，但 `performHit` 每次点击成功都会重新写 `lastHitAt`。
于是「点第 2 段 → 跳第 3 段 → 仍满足 6 秒内且换了类名」会继续续下去，
每多一段广告就多续一次，等于没有任何上限。

**改**：新增 `retriedAfterHit`，一轮里只允许续一次；`onAppSwitched`（真的切到这个
App = 新的一轮）时清掉。删凭据保留，两层一起挡。

### 这轮验证的意义

这两个错都不会在编译、单测、CI 里暴露，静态看代码甚至觉得逻辑是对的。
只有把三段串起来真跑一遍才会露出「续窗晚一段」和「无限续」。
上次 0.17.40 第一版落地页判据也是同一类问题（依赖一个永远是空的字段，功能为零）。

**待验证**：改完需要重跑受控 App，确认续窗落在第 2 段、且第 3 段不再被点。

## 0.17.53 - 2026-11-03 · 同包两段开屏：点击后允许续窗一次

用户反馈：360 清理大师「开屏跳过后马上又是广告」。抓日志确认是真的，不是应用内弹窗。

### 证据

```
31.095  match HIT「跳过」120x120 规则=splash-common-text
31.145  hot-hit                          ← 点了第一段
31.179  splash-window closed             ← 立即关窗
31.635  wsc ... SplashRecommendActivity  ← 第二段广告，窗口已关
```

前台采样时间线：`SplashActivity`（2–3.2s）→ `SplashRecommendActivity`（4.5–6.3s）→
`MainActivity`（7.5s 起）。两段广告都在 `com.qihoo.cleandroid_cn` 自己包里。

### 根因

点掉第一段时 `splashClosedAt[pkg] = now`，窗口立即关闭；而第二段是同包换页，
`freshSwitch` 要求「上一屏不是自己」，所以拿不到新窗口。
时间上也对不上：窗口从切到 App 起算 4 秒（27.7→31.7），第二段 31.635 出现时只剩 65ms。

### 改动

新增 [maybeReopenAfterHit]：点击成功时记下时刻与当时的 Activity；若 **6 秒内**、
**同一个包**、**Activity 确实变了**，则清掉 `splashClosedAt`、重置 `lastStateChangeAt`、
续开一次热窗口，然后立刻销毁凭据——**只续一次**。

**没有延长 `SPLASH_WINDOW_MS`。** 延长窗口会让所有 App 的主界面都多扫两秒，
而真正需要续扫的只有「刚点完又同包换页」这一种形态。为特例放宽全局闸门不划算。

续窗后仍走面积 / 位置 / 文本长度 / 核验全部闸门，主界面没有「跳过」字样时扫满四秒也只是 no-match。

### 取舍

残留风险：点击后主界面若恰好换了 Activity，也会触发这一次续窗，代价是多扫四秒。
只有当主界面上确实存在「跳过」两个字（新手引导之类）才会点下去——这与正常开屏窗口内的行为一致，
没有新增攻击面。不续窗的代价则是每次多段开屏都漏跳第二段，用户直接看得见。

### 待验证

装 0.17.53 后冷启动 360 清理大师，确认日志出现 `retry-window ... act=SplashRecommendActivity`
并且第二段也被点掉。广告位在连续冷启动后会空，可能要多试几次。

## 0.17.52 - 2026-11-03 · 面积日志改成像素尺寸

0.17.51 装好后跑清理大师验证诊断日志，日志里出现

```
match com.cleanmaster.mguard_cn 1ms: HIT「跳过」面积0% 规则=splash-common-text
```

「面积0%」第一眼读成「1 平方像素的碎屑被点」，差点去收紧面积闸。
读代码才发现 `val pct = (area / screenArea * 100).toInt()` 是整数截断：
**所有小于 1% 的节点都打印成 0%**。1220×2712 的屏上 1% 是三万三千平方像素，
0.99% 也有 180×180——一个完全正常的按钮，日志里和碎屑长得一模一样。

**改动**（`NodeScanner.kt`）：`pct` 换成 `sizeText = "${rect.width()}x${rect.height()}"`，
命中与超限两条日志都改打尺寸。判断逻辑一点没动，`area in 1f..screenArea * maxAreaRatio`
原样保留——这次只改看得见的字。

**为什么不顺手收紧面积闸**：下限 `1f` 确实很松，理论上能点到 1 平方像素的节点。
但这次那一下不是这种情况——它发生在 `SplashAdActivity` 出现前 86ms，
点的是清理大师启动页自己的「跳过」，节点是正常尺寸，点完也没挡住后面那次真正的跳过。
收紧闸门要真实误点的尺寸证据，现在没有；凭「下限太松」就改，等于把猜测当依据。
先把尺寸打出来，攒到证据再动。

**顺带记下那次点击的性质**：`splash-common-text` 在启动过渡层上命中并点击了一次，
发生在广告出现之前，不是广告按钮。没有造成损害，但确实是「在非广告页动了一下手」。
这类启动页自带的「跳过」以后可能还会命中，是否要拦需要更多样本。

## 0.17.51 - 2026-11-02 · 把两处静默 return 改成留痕

0.17.48 排查系统广告容器时，引擎给出的唯一线索是一行 `hot-close ... scans=0`。
`scanAndAct` 里有两个地方会一声不响地走掉，两处都不打日志：

1. `rootInActiveWindow` 与 `activeWindowRoot` 都拿不到，`?: return`；
2. 两个扫描器都为空、又不在开屏窗口，`return false`。

第 2 条正是当时的情形：`hot-open` 打的是宿主包名，而真正承载广告的是
`com.miui.systemAdSolution`——它没有规则、也不在开屏窗口，于是被静默放过。
最后是靠手动 `uiautomator dump` 看到根节点包名才发现的。

**改动**：两处都改成「只在热窗口期内」记一条 `miss`：

- `reject=no-root`：Event 包名已知且 `isHot(now)` 为真时才记；
- `reject=no-rule-in-hot`：同上条件。

加 `isHot` 这个前提是为了不刷屏——正常页面拿不到 root、或没有规则，是绝大多数情况，
无条件记会把引擎日志变成噪音。热窗口只有 4 秒，最多几条。

**为什么值得单独发版**：这条日志不改变任何行为，但它把「下次遇到同类问题要花两小时」
压成「看一眼日志」。而且它记录的包名直接就是线索：看到
`miss com.miui.systemAdSolution reject=no-rule-in-hot`，结论就摆在眼前。

**未验证**：装 0.17.51 后没有再遇到系统广告容器填充（广告位已被今晚的反复冷启动消耗完），
这两行日志只在代码层面成立，没有实机跑到。下次广告填充时确认能打出来。

## 0.17.50 - 2026-11-02 · 应用显示名改为「大小姐」

**只改显示名，`applicationId` 保持 `com.noteatoranges.skipad` 不动。**
理由：改包名等于换一个应用——已装的旧版不会被覆盖、两个图标并排、
无障碍要重新授权、规则统计快照全部留在旧应用里。而这个项目没有服务器、
没有推送、没有第三方 SDK，包名换了不带任何实际收益，代价却全由用户承担。

### 改了什么

- `app_name`：SkipAd → 大小姐（桌面图标、最近任务、应用信息页）
- `accessibility_service_label`：SkipAd 开屏跳过 → 大小姐 开屏跳过（系统设置里的无障碍列表）
- `accessibility_service_description` 开头自称、`snap_notif_title`、`ka_notify_title`、
  `ka_mode_explain`、`autostart_hint` 里所有提到 SkipAd 的地方
- 引擎诊断导出文件名 `SkipAd-engine-*.log` → `大小姐-engine-*.log`，剪贴板标签同步
- 备份 zip 文件名 `SkipAd-backup-*.zip` → `大小姐-backup-*.zip`

### 特意没改的

- **`Backup.APP_NAME` 仍是 `"SkipAd"`**。它是 manifest.json 里的格式标识，不是显示名。
  改了就读不出老备份——用户改名前导出的包会全部作废。已在代码里加注释说明，
  避免以后有人「顺手统一一下」。
- **`applicationId`**：见上。
- **logcat TAG（`SkipAdEngine` / `SkipAdIo`）**：内部排查用的过滤标签，改了要同步所有
  文档里的 `logcat -s` 命令，收益为零。
- `keepalive_cmd` 里那条 `adb shell pm grant com.noteatoranges.skipad ...`：包名没变，命令不变。
- `Theme.SkipAd` 样式名：内部资源标识，用户看不到。

### 顺带

`status_on` 原来写「已开启，只按你从快照里建的规则动手」，又是那句与实现相反的话
（0.17.47 修同类文案时漏了这条），改成「自建规则与内置跳过词都在工作」。

## 0.17.49 - 2026-11-02 · 修 0.17.48 的记账：容器跳掉了却被判成「点进广告」

0.17.48 实测里，广告确实点掉了、前台 0.4 秒就回到主界面，但核验那条链路判成了

```
retry#1 com.miui.systemAdSolution gesture ok=true
off-app com.miui.systemAdSolution → com.cleanmaster.mguard_cn，不计入跳过
```

**后果不只是统计少一次**：`off-app` 分支会调 `markBadPage`，把容器页拉黑 10 分钟。
也就是说连跳两次之后，第三、四次开屏会直接不动作——用户看到的是「时灵时不灵」。

### 根因

`off-app` 判据（0.17.42 加的）是「点完之后前台换成了别的包」，用来识别
「点进广告落地页/应用商店」。对普通 App 成立，对系统广告容器正好反过来：
容器的包名和宿主本来就是两个，点掉之后从容器回到宿主，**跨包恰恰是成功的样子**。

### 改动

`p.pkg in SYSTEM_AD_GATEWAYS && fg != null && fg != p.pkg` 时不算 off-app，
走正常记账分支；记账的包名用宿主（`fg`）而不是容器，否则统计里会出现
`com.miui.systemAdSolution` 这个用户完全看不懂的名字。

拉黑与 `landedOnAdPage` 的判据都没动——容器命中后窗口已经消失，
同包落地页那条本来就不会成立。

### 待验证

清理大师的广告位在连着两次冷启动后不再填充，0.17.49 的记账修正
**只有代码与 0.17.48 的日志作依据，没有实机跑到 `verified` 那一刻**。
下次广告填充时确认统计能 +1、且 `off-app` 不再出现。

## 0.17.48 - 2026-11-02 · 认出系统级开屏广告容器（小米）

**这是本轮真实广告回归挖出来的，也是第一次命中真广告。**

### 现象

冷启动猎豹清理大师，引擎只有一行 `hot-close com.cleanmaster.mguard_cn scans=0`——
一次扫描都没发生，而且不是「无广告填充」：`uiautomator dump` 拿到的是完整开屏广告，
快手极速版的推广位，带 `view_skip_button`（文本「跳过 | 3」）和
`view_skip_button_nearby_top_right`，两个都可点击。

### 根因

前台根节点的包名不是清理大师，是 **`com.miui.systemAdSolution`**——小米 HyperOS
把开屏交给系统广告方案渲染，日志里那句 `splash-window com.miui.systemAdSolution closed`
就是它。

`countsAsForeground(pkg)` 原来只认两种包：有启动图标的（`getLaunchIntentForPackage`），
或属于桌面（`homePkgs`）。系统广告容器两样都不是 → WSC 分支整段被跳过 →
`lastStateChangeAt` 从不写入 → `isSplashNow` 恒为 false → `scanAndAct` 在
「两个扫描器都空且不在开屏窗口」处静默 return。

所以这类广告引擎**不是跳错，是根本没看见**。小米上所有被系统广告方案接管的 App
都是这个样子，而且日志里只有 `scans=0`，从现象完全看不出来。

### 改动

新增 `SYSTEM_AD_GATEWAYS`（当前只有 `com.miui.systemAdSolution`），
`countsAsForeground` 把它也算作「用户此刻在前台」。只收有实机节点证据的包名，不按厂商猜。

豁免不放宽任何一道闸：热窗口仍是 4 秒、仍要求真的从别的包切过来、命中后照样核验、
桌面与系统界面照样在黑名单里。区别只是引擎终于能看见这个窗口。

### 验证

**真机跳掉了。** 装 0.17.48 后冷启动猎豹清理大师，日志从原来的 `scans=0` 变成：

```
wcc-switch com.miui.systemAdSolution prev=com.cleanmaster.mguard_cn
hot-open com.miui.systemAdSolution act=
splash-window com.miui.systemAdSolution open
scan com.miui.systemAdSolution 11ms: no-match nodes=1
match com.miui.systemAdSolution 198ms: HIT 规则=ad-skip-viewid(viewId)
hot-hit com.miui.systemAdSolution 86ms 规则=ad-skip-viewid
```

广告倒计时本来是「跳过 | 3」，点击后 **0.4 秒**就切到 `com.keniu.security.main.MainActivity`。
不是广告自己播完（那要 3 秒），是点掉的。这是本项目第一次在真机上跳过**系统容器类**开屏广告。

第一次扫描 `nodes=1` 说明容器窗口刚起来时树还是空的，第二次 198ms 才建好——
时序上和 0.17.44 的 WebView 结论一致，不用额外处理。

**但记账判错了**，见 0.17.49。

### 顺带记一个排查陷阱

前面测京东时连续三次「引擎零日志」，一度怀疑是 Android 11 包可见性让
`getLaunchIntentForPackage` 返回 null。**实际是 logcat 环形缓冲区被京东冷启动的
36 万字符日志冲掉了**，SkipAd 的 VERBOSE 日志全被挤出缓冲区。
`adb shell logcat -G 16M` 加大后，同样的操作立刻正常。
以后排查「某 App 完全不跳」第一步先看缓冲区，不要先怀疑代码。

## 0.17.47 - 2026-11-02 · 修三处与实现相反的文案

补 README 时顺带发现：界面和系统设置里有几处说明还停在 0.17.28 之前的状态，内容与实现相反。
用户最先看到的就是这些字，比 README 更容易误导。

**改的是什么**

1. `accessibility_service_description`（系统设置 → 无障碍里显示的说明）原来写
   「只在你从快照里点选生成的规则命中的控件上动手，不套用通用词表、不猜位置」。
   现在三层识别都在跑，其中两层正是「通用词表」和「猜位置」，这句话完全反了。
   改成如实描述：只在冷启动头几秒动作；识别包括自建规则、内置跳过词与广告控件命名、
   必要时按右上角位置猜一次；内置部分可在规则页关闭。
2. `accessibility_service_summary` 从「按你自建的规则点击要跳过的按钮」改为
   「按自建规则与内置跳过词点击开屏按钮」。
3. `footer_note`（规则页底部）原写「只执行你从快照里点选生成的规则；没有规则的应用一律不动手」，
   同样与事实相反。改成「内置默认词负责没建过规则的 App，自建规则优先」，操作引导部分保留。
4. 规则页「启用内置默认词」的副标题原写「跳过 / Skip / 倒计时 / skip 控件 ID」，
   漏了 0.17.36 与 0.17.46 补的七家 SDK 前缀，补成「以及常见广告平台的跳过按钮」。

**为什么值得单独发一版**：无障碍服务的描述是系统设置里用户第一次开这个权限时读到的文字。
它写着「不猜位置」，而引擎实际上会按右上角几何猜一次——这两句并存时，用户对误点没有任何预期。

**影响面**：纯文案，不改任何判定逻辑。装入后系统设置里的说明会更新；
已授权过无障碍的机器不需要重新授权，但系统缓存了旧描述时可能要开关一次服务才刷新。

**顺带**：README 已在 0.17.46 之后单独更新（三层识别、内置词开关的后果、已知边界补三条）。

## 0.17.46 - 2026-11-02 · 复核 49 个样本的 SDK 前缀，移除 tt_、补两家

起因是「第二批候选前缀证据不足」这条待办。真去复核时先发现**上一轮的扫描方法本身有问题**。

**旧方法的缺陷**：`scan_layouts.py` 先按「布局名含 `splash|skip`」筛布局，再只解析这些布局。
微博 6156 个 layout 只看了 1 个，淘宝 1468 个看了 0 个。所以 `layout-scan.json` 里只有
12 个包有记录，另外 37 个包「没有数据」不是没有广告 SDK，是压根没被扫到。

**改用 ARSC id 全表**：`aapt2 dump resources` 直接取全部 id 名（不依赖布局，能覆盖代码里
动态 `new` 出来、没有 XML 引用的控件）。49 个包共 487402 个 id。同时写了 AXML 直读解析器，
与 `aapt2 dump xmltree` 随机抽 40 个布局比对，id 集合 **40/40 完全一致**，微博 6156 个布局
全量解析 2.4 秒（旧方法逐个调 aapt2 要几十分钟）。

**复核出来的三条结论**

1. **`tt_` 必须移除。** 它覆盖 31 个包，但含 close 语义的 24 个 id 里，只有多看阅读的
   4 个是真穿山甲（`tt_splash_card_close`、`tt_splash_eye_close_btn`、`tt_splash_icon_close`、
   `tt_splash_skip_btn`）。另外 30 个包全是业务控件：`tt_detail_3d_tryon_close`（淘宝 3D 试穿）、
   `tt_cj_pay_common_dialog_cancel_btn_view`（支付弹窗取消，3 个包）、`tt_time_list_close_btn`、
   `tt_comment_close`、`tt_titlebar_close`、`tt_bu_close`。这些名字含 close，配上 `tt_` 前缀
   就进了射程——点掉淘宝 3D 试穿的关闭会直接打断用户正在做的事。而真穿山甲的
   `tt_splash_skip_btn` / `tt_top_skip` 都含 skip，由 `ad-skip-viewid` 负责，**移除不损失覆盖**。

2. **`bsyad_` 与 `mimo_` 够格收录。** 各跨 2 个包，且 id 名在各自包里逐字相同：
   `bsyad_plg_iv_ad_close` / `bsyad_plg_iv_patch_close`（迅雷、我的记账）、
   `mimo_banner_view_close` / `mimo_interstitial_close_img`（迅雷、美图秀秀）。
   两家都有**不含 skip** 的关闭钮，是 `ad-skip-viewid` 覆盖不到的真实增量。
   （此前记的 `mimo_` 单包证据，实际是 2 包。）

3. **`csj_` / `topon_` / `gdt_` 增量为零但不删。** 49 个样本里含关闭语义的 id 分别是
   0 / 0 / 2，且 `gdt_` 那 2 个（`rl_gdt_skip`、`tv_gdt_skip`）都含 skip，已被
   `ad-skip-viewid` 覆盖。保留是因为老版本 SDK 仍可能出这些名字，删了只减不增。

**根因提醒**：`ad-skip-viewid` 的规则是 `viewIds = ["skip"]` 且不要求关闭语义，所以
**所有名字含 skip 的 id 早已被它覆盖**。SDK 前缀的真实增量只剩「没有 skip、只有
close/cancel」的按钮。判断任何前缀要不要加，先问它在 skip 规则之外还剩什么。

**样本质量问题（影响结论可信度）**：49 个 APK 里 7 个资源严重残缺，占 14%。京东只有
774 个 id（正常应上万）、快手极速版 763、WPS lite 823、小米录音机 612、护眼仪 0 个。
所以「京东不含 jad_」这条旧结论**不可信**，它是被裁剪过的包。

**单测**：新增 4 组用例（`tt_` 业务关闭钮必须拒绝、`bsyad_`/`mimo_` 关闭钮命中、
两家 CTA 仍在射程外），原「`tt_splash_skip_btn` 命中 ad-sdk-viewid」改为 `assertFalse`。
`tt_splash_skip_btn` 由 `ad-skip-viewid` 命中的断言保留在 skip 规则那组。

**未做**：没上真机。这次改的是前缀集合，行为变化只在「原本会误点的业务关闭钮不再被点」，
以及两个新增前缀带来的关闭钮。真实广告回归仍欠着（广告位被今天的冷启动消耗完）。

## 0.17.45 - 2026-11-02 · 加一条「事件没有包名」的诊断

跑真实广告回归时发现微博**完全不产生任何引擎日志**：同一时刻京东正常（34 行），
`uiautomator dump` 也能读到微博的 137 个节点，说明界面本身对无障碍可见。

两种可能，现有日志分不出来：

1. 系统根本没把事件送给服务；
2. 事件送来了，但 `event.packageName` 是 null —— `handleEvent` 里两个分支都要求
   `ep != null`，会静默丢弃，一条日志都不留。

第 2 种是真实存在的形态（部分 ROM / 重要页面不发包名），而且是最难排查的那种：
「这个 App 不跳」但日志里什么都看不到。

**改动**：`onAccessibilityEvent` 里判断 `packageName == null` 时记一行
`ev-nopkg type=... cls=...`，一秒最多一次。纯诊断，不改任何行为。

**下一步**：装上后开一次微博，看有没有这行——有就是第 2 种，再决定用
`rootInActiveWindow` 的包名兜底；没有就是第 1 种，得从服务绑定的角度查。

**实测结果：上一条结论是错的，问题在测试方法。**

先说当时的判断：装上 0.17.45 后开微博 0 行、滑动也 0 行、关开无障碍总开关无效、
重启手机无效，而京东/淘宝/微信同一时刻都正常——于是写成「微博侧抑制了无障碍事件」。

**这个结论站不住。** 按「先 `am force-stop`、确认 `pidof com.sina.weibo` 为空、
再从 `com.sina.weibo/.SplashActivity` 启动」重测，事件立刻正常：

```
wsc com.sina.weibo prev=com.miui.home fresh=true cls=com.sina.weibo.SplashActivity
hot-open com.sina.weibo act=MainTabActivity
```

之前那些「0 行」的轮次里，App 只是从后台被唤回（`monkey -p` 在进程还活着时相当于
恢复前台），没有产生新的窗口状态事件。所谓「对比组正常」也没有可比性——对照组都是
真正被结束过进程的。

**教训**：验证「冷启动」之前必须先证明进程已死（`pidof` 为空），否则测的是热启动。
这条和 0.17.40 的「判据没生效」是同一类错误——对自己的实验条件想当然。

顺带确认了另一个真实约束：`freshSwitch` 要求 `prev != 当前包`。杀进程后如果桌面切换
事件没被观察到，`prev` 仍是同一个包，开屏窗口不会打开，表现同样是「不跳」。用桌面或
另一个 App 过一手即可；日常从桌面点图标本来就是这个顺序。

京东、清理大师各跑两轮，**均无广告填充**，真实广告回归仍未完成。

## 0.17.44 之后 · WebView 验证结论（无代码改动）

一直把「WebView 开屏跳不了」当成需要 OCR 才能解决的大工程，依据是「节点树里只有一层
WebView 壳」。这个依据没有实测过，用受控 App 验了一次，结论相反。

**实验**：`WebViewActivity` 用 `loadDataWithBaseURL` 载入一段 HTML，右上角画一个
「跳过」，元素 id 特意取成 `btn1`（无意义），排除靠 id 命中的可能。

**结果**：

| 时刻 | 日志 |
|---|---|
| 44ms | `scan ... no-match nodes=2 texts=[]` —— DOM 还没挂到无障碍树 |
| 174ms | `match ... HIT「跳过」规则=splash-common-text` → `verified` |

纯文本规则命中，与 id 无关。**标准 WebView 的 DOM 是暴露的**，只存在「晚到一百多
毫秒」的时序问题；热窗口 120ms 的主动扫描节拍本来就盖得住这个延迟。

**结论**：L5 OCR 对这类 H5 开屏不必要，这条从待办里划掉。仍然扫不到的只剩真正没有
DOM 的形态——视频开屏用 SurfaceView/TextureView 渲染，或 SDK 主动把 WebView 标成
`importantForAccessibility=no`。

教训与 0.17.40 那次一样：**没验证过的「做不到」和没验证过的「做到了」一样不可信**。

## 0.17.44 - 2026-11-02 · bad-page 日志节流

0.17.43 修好静默之后立刻暴露一个副作用：静默期内每个窗口事件都会走进
`isBadPage` 分支，每次打一行 `bad-page ... 静默中`。实测第二次启动受控 App，
9 秒里打了 31 行完全相同的记录。

`EngineTrace` 每条都 flush，这属于纯写放大，而且会把真正有用的上下文挤出 300 行
的环形缓冲——本该用来排障的文件被同一句话占满。

**改动**：按包名一秒一次封顶（`lastBadPageTrace`）。行为不变，只是不再刷屏。

**真机验证**：同一受控 App 连跑两次——第一次 `match` → `landing`（记账被拦），
第二次只剩 `bad-page 静默中`，且日志从 31 行降到 4 行。

## 0.17.43 - 2026-11-02 · 误点页静默对「读不到 Activity」的 App 也生效了

0.17.34 加的「误点过的页面静默 10 分钟」，判据是 `包名/Activity`。`markBadPage` 里
`lastActivityClass[pkg] ?: return` —— 拿不到类名就直接返回，标记根本没落下；
`isBadPage` 同样直接 false。于是**对不报类名的 App，这套防护从来没启动过**。

这不是新问题，是 0.17.42 排障时顺带发现的：受控 App 的日志里 `hot-open ... act=` 后面
是空的，而「落地页 → 静默 → 再启动仍能匹配」的实测现象正好印证了它没生效。

**改动**：新增 `badPageKey(pkg)`——有 Activity 用 `包名/Activity`，没有就用 `包名/*`。
`isBadPage` 两个 key 都查，`markBadPage` 按能拿到的粒度落 key。

- 正常 App：行为不变，仍然只静默出问题的那一页；
- 读不到类名的 App：退化为整个包静默 10 分钟。

代价是后者范围内「十分钟不跳」，换来的是「点错一次不会接着点」。按一贯的取舍
（宁可少跳不可乱点），这个交换是划算的，但影响面要说清楚。

**为什么现在能修**：受控 App 能稳定复现——第一次 `landing` 后立刻再启动，
过去仍然 `match`，修复后应当只剩 `bad-page ... 静默中`。

## 0.17.42 - 2026-11-02 · 疑似点进广告的两条分支早退，不再打 verified

0.17.41 回测时日志出现 `landing ... 不记账` 紧接着又一行 `verified`。核对统计确认没有
写入（4 条停住不动），功能是对的，**日志在说谎**：`verified` 那行在 if/else 之外无条件
执行，`off-app` 和 `landing` 两条分支走完都会落到它上面。

日志是这套东西唯一的排障入口（真机不带电脑、用户反馈「没跳」时全靠它），一行假的
verified 足以让人把「点进广告」当成「跳过成功」排查半天。

**改动**：两条分支各自早退，`verified` 只留给真的写入统计的那条路径。

**另一个发现（未改）**：`markBadPage` / `isBadPage` 依赖 `lastActivityClass`，
而这个值在部分 App 上是空的（本次受控 App 就是），于是「静默 10 分钟」对这些 App
从来没生效过。改动它会牵动误点防护的整体行为，单独评估，不塞进这次。

**真机验证（0.17.42，受控 App）**

| 变体 | 日志 | 统计 |
|---|---|---|
| `LandingActivity`（点跳过 → 同包落地页） | `match` → `landing ... 疑似点进广告，不记账`，**无 verified** | 不变 |
| `HideActivity`（点跳过 → 按钮消失） | `match` → `verified (attempts=0)` | +1 |

两次连跑后统计从 4 变 5，只有 `HideActivity` 那次加了一，落地页那次一条没涨。
受控工程四个变体（Stuck / Hide / Dialog 多窗口 / Landing 落地页）现在都在 `H:\skiptest`。

## 0.17.41 - 2026-11-02 · 修 0.17.40：落地页判据靠 Activity 名等于没生效

0.17.40 上线后立刻用受控 App 回测，日志仍是 `verified`，判据没触发。

**原因**：判据要求「当前 Activity 与点击时不同」，而 `PendingSkip.act` 取自
`lastActivityClass[pkg]`。实测这个 App 的 WSC 事件**不带类名**，`act` 一直是空字符串
（同一次测试里 `hot-open ... act=` 后面就是空的），判据第一行 `p.act.isEmpty()` 直接
返回 false，后面全部走不到。

这是设计时就该想到的：`isSystemUiClass` 会把 `android.widget.FrameLayout` 这类类名
过滤掉，而广告页的窗口根节点经常就是这类名字。靠它判断「换页」本来就是不可靠信号。

**改动**：判据改成不依赖 Activity 名，只用三件事——目标已消失（调用方已在
`found == null` 分支）、前台仍是同一个包、点击后 3 秒内页面上出现下载/安装类 CTA。
判别位置也从函数开头挪进 `found == null` 分支内部，语义更直白：**只有「看起来跳成功了」
的那条路径才需要怀疑**。

**踩坑记录**：0.17.40 是一个「编译通过、单测通过、CI 全绿、但功能等于没写」的例子。
要不是用受控 App 回测，它会带着一个从没生效的判据一直躺着。

## 0.17.40 - 2026-11-02 · 同包落地页不再算「跳过成功」

0.17.35 加的 `off-app` 判据只看前台包名：点完之后包名换了，说明被带到商店/浏览器，
判为「疑似点进广告」。这条挡住了一半，另一半一直没挡——**广告落地页如果是这个 App
自己用新 Activity 或 WebView 打开的，包名不变**，于是「目标消失 + 包名未变」两条判据
全部满足，被记成一次成功跳过。

后果有两层：统计虚高；落地页不进拉黑名单，下一轮还会在上面点。

**复现**：受控 App 加 `LandingActivity` —— 点「跳过」跳进同包的 `AdLandingActivity`，
页面底部一个「立即下载」。旧版本日志是 `verified 「跳过」(attempts=0)`，统计 +1。

**改动**：核验开始时先判一次「是不是被带进了落地页」，三条同时成立才算：

- 页面变了（Activity 与点击时不同）——没换页是 giveup 的事，不走这条；
- 还在同一个包里——跨包由 `off-app` 负责；
- 点击后 3 秒内，且新页面上出现下载/安装类 CTA。

判成立就日志 `landing`、记一条「疑似点进广告：<pkg>（同包落地页）」、给该页
`markBadPage` 静默 10 分钟，**不记账**。

**CTA 词表**只收落地页专属说法：立即下载 / 马上下载 / 一键安装 / 立即安装 / 下载安装 /
安装应用 / 免费下载。故意不含「打开」「查看」「购买」「领取」——这几个在正常首页、
商品页、消息页上到处都是，收进来会让真跳过也不记账。宁可少记，不可记错。

**影响面**：只影响点击后有页面跳转的情形。原地没动的（giveup）和点击后按钮消失的
（verified）都不受这条影响，受控 App 三种变体已覆盖。

## 0.17.39 - 2026-11-02 · 核验再收一道：只认同一个位置

0.17.38 把内置规则接进了核验，但漏了一种情况：**微博这类单 Activity 应用，开屏页和主界面
是同一个 Activity 名**。`onPageChanged` 判不出换页，`lastActivityClass` 也不变，
于是「换 Activity 就当作点掉了」这条闸对它们完全失效。

失效的后果不是漏跳，是**反向误点**：点完跳过按钮后页面进了主界面，800ms 后复核，
若主界面上恰好有一处「跳过」两个字且过得了所有闸，就会被判成「按钮还在」然后补刀——
那一下点是往正文里点的。

**改动**：`PendingSkip` 记下点击时控件的矩形桶键（`rectKeyOf`），复核时只认**同一位置**
的命中。位置不同就当页面上另有其字，不是按钮没点掉，直接算成功。日志里打
`verify-other`，便于区分「真的没点掉」和「换了页面」。

三道闸合起来才成立：同一条规则 id + 同一个 Activity + 同一个位置。少任何一道都会
在单 Activity 应用上给出错误结论。

**真机验证（2026-11-02，受控 App，不依赖广告填充）**

当天冷启动三十多次后所有测试 App 的广告位都被消耗光，等不到真实开屏，于是造了一个
最小对照 App：右上角一个「跳过」小按钮，两个变体只差点击行为。项目在 `H:\skiptest`，
APK 在 `G:\teleagent工作区\.temp\skiptest-debug.apk`，可复用。

| 变体 | 点击行为 | 期望 | 实测 |
|---|---|---|---|
| `StuckActivity` | 什么都不做 | 判「还在」→ 补刀 → 不记账 | `retry#1` `retry#2` `giveup ... 目标仍在(TextView clickable=true bounds=(1010,297,1178,381))`，统计不变 |
| `HideActivity` | 把自己隐藏 | 判「已跳过」→ 记账 | `verified 「跳过」(attempts=0)`，统计 +1 |

统计从 0 变成 1，且唯一那条记录的 App 是 SkipTest——说明「点了没反应」那次确实没记账。
0.17.37 及以前，这两支都会被记成成功跳过。

## 0.17.38 - 2026-11-02 · 内置规则也会被核验了

0.17.37 之后查统计时发现两件事：清理大师命中了「跳过」却没进记录，而记录里多了一条
「设置 1 次」。查下来是同一个根因。

**根因：内置规则从来没有被真正核验过。**

`verifySkipOnce` 的 else 分支调 `findUserTargetInAnyWindow`，而那个函数只查 `userScanner`
（用户从快照点选出来的规则）。内置词表在 `kwScanner` 里、手输关键字也在 `kwScanner` 里
（规则 id 形如 `kw:<pkg>`），两者都查不到 —— 于是**必然返回 null，必然判为「已跳过」**。
换句话说，内置规则命中后，不管点击有没有生效、不管页面有没有变化，都会记一次成功。
统计里的「设置 1 次」就是这么来的：设置页出现「跳过」被当成开屏按钮，点了一下页面没变，
照样记账。

**改动一：核验走对通道**

`isBuiltinRuleId()` 认出这两族，改用 `findBuiltinTarget()` —— 用同一个内置扫描器、
在同一批同包窗口里再找一遍，且只认**同一条规则 id**。目标还在就补刀，补满两次仍在就不记账。

**改动二：换页即视为点掉了**

内置规则的复核是「再扫一遍看同一个词还在不在」，而点完之后页面往往已经换掉。
新页面上出现同样的字（列表项、正文）会被误判成「目标还在」然后补刀——那是往正文里点。
`PendingSkip` 因此记下点击时的 Activity，核验时 Activity 变了就直接判成功，不再扫。

**改动三：giveup 日志带上节点形态**

`cls` / `clickable` / `bounds` 三项决定下次该往哪儿查：`clickable=false` 说明只剩坐标
点击可用，`bounds` 出屏说明中心点本来就没打中，`cls` 是自定义 View 说明点的是容器。
清理大师那次的具体原因还没坐实——广告没填充、复现不出来，等下次出现再看这行。

**改动四：系统设置与权限安装器进黑名单**

`com.android.settings`、`com.android.packageinstaller`、`com.google.android.packageinstaller`、
`com.lbe.security.miui`（MIUI 权限弹窗宿主）。系统页没有广告，被当开销毁的是用户自己的
设置项；权限弹窗更危险，那里点错就是替用户点了「允许」。

**影响面**：统计会变少但不虚高。之前「命中即记账」的那些内置命中，现在点不掉就不记。
微博冷启动实测仍是 `verified`。

## 0.17.37 - 2026-11-02 · 扫描阶段补多窗口

0.17.33 那一轮收紧的是「不许点错」，这一轮补的是「该点却没点到」。

**问题**：扫描只从 `rootInActiveWindow` 拿一个根节点。广告 SDK 把关闭钮放进独立窗口、
Dialog 或悬浮窗时，主窗口那棵树里根本没有这个控件，扫四十次也全是 no-match。
而核验阶段（`findUserTargetInAnyWindow`）早就在遍历 `windows` 了——**扫描阶段没有**，
这是结构性的漏跳路径，不是参数没调好。

**改动**：主窗口扫完没命中，且处在开屏窗口内时，再遍历 `windows` 里同包的其它根节点，
每个跑一遍用户规则和内置词表。命中即停。

四道限制，全部服从「宁可少跳不可乱点」：

- 只在开屏窗口内做。窗口外只认用户规则，扩大扫描面等于扩大误点面；
- 只认同包名的窗口。跨包扫描就是 0.17.30 那次跨应用误点的来源；
- 额外窗口最多 2 个（`MAX_EXTRA_WINDOWS`），每次遍历都计入 `HOT_MAX_SCANS` 总预算；
- 右上角启发式**不**在额外窗口上跑——它是几何猜测，浮层窗口的尺寸不代表开屏页布局。

顺带调整了顺序：多窗口排在右上角启发式之前，真实命中优先于几何猜测。

**去重**：`sameRoot` 用「外接矩形 + 类名 + 子节点数」判断是否同一个窗口，不用
`AccessibilityNodeInfo.equals`——后者跨版本语义不一致，拿不准就不依赖。误判成同一个
只是少扫一次，误判成不同也只是多扫一次，都不是不可逆的代价。

**影响面**：只影响开屏窗口内、且主窗口没命中的情况。原先能跳的路径一条没变。
**未覆盖**：WebView 内部控件仍然看不到（L5 OCR 未做）；同包内落地页仍判不出来。

**真机验证（2026-11-02 补记）**：当天测过的真实 App 开屏都是单窗口，`win-scan`
一次都没出现过，这条路等于没验证。后来用受控 App 补上：`DialogActivity` 的主窗口
不放按钮，按钮放在一个 `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL` 的独立窗口里，
主窗口保持活动窗口身份。日志依次出现 `hot-open` → `win-scan #4843` → `win-hit #4843`
→ `match` → `verified`，统计 +1。说明主窗口扫空后确实会去扫同包的其它窗口。

## 0.17.36 - 2026-11-02 · 内置 SDK 前缀按真实 APK 扩充（第一批）

0.17.35 之后开屏链路的判定逻辑不再改动，剩下的是**覆盖面**：内置 viewId 只认 6 个前缀，
实际在用的广告 SDK 远不止这些。

这次依据不是推测，是 48 个真实 APK（6.24 GB，全部取自测试机）逐个 `aapt2 dump resources`
导出资源表，再解析开屏布局 XML，把「id 名 → 控件类型 → 所在布局」三者对上。取样条件是
「该 id 至少在 3 个不同 App 里一致出现」，因为单个 App 可能只是它自己写的控件。

**一、新增三个前缀**

- `anythink_`：TopOn 的新版命名。旧前缀 `topon_` 在样本里已经一条都不出现，4 个 App
  同时在用新命名（墨迹天气、记账、两个天气类）；
- `jad_`：京东广告，3 个 App（迅雷、墨迹、鲨鱼记账）；
- `noah_`：腾讯广告，3 个 App（UC、两个天气类）。

只加前缀，判定仍是「前缀 + 关闭语义」两个条件同时满足。因此同为这些前缀的
`anythink_myoffer_splash_ad_install_btn`（安装）、`jad_splash_click_area_container`（点击区）、
`noah_splash_lp_top`（落地页）依旧进不来——名字里没有 close/skip/cancel。

**二、补五条单测**

`BuiltinRuleLogicTest` 增加真实资源名正例与广告 CTA 反例，把「加前缀不等于提高误点率」
这件事钉进 CI。

**影响面**：所有 App 的开屏窗口内。窗口外内置规则一条都不跑，主界面、信息流不受影响。

**第二批未做**：`bsyad_`、`sdm_`、`adprof_`、`mimo_`、`msplash_`、`ptgSkip`、`xadsdk_`
都是单样本证据，等这一批在真机跑几天再加。

## 0.17.35 - 2026-11-02 · 让「跳过成功」不再包含「点进广告」

0.17.34 之后剩下的问题是：引擎会认错页面，但更麻烦的是**它不知道自己认错了**。
核验只看「目标还在不在」，点进广告落地页时目标也消失了，于是照样记一次「已跳过」。
0.17.33 那次「我的」页误点就是这样进到排行榜里的。

**一、核验分两种结果**

点击后目标消失时，再看一眼前台包名：
- 还是这个 App → 真的跳过，计入统计；
- 换成了别的包（应用商店、浏览器、别的 App）→ 判为「疑似点进广告」，不计入跳过，
  诊断里记 `off-app`，统计里记一条「疑似点进广告：A → B」。

读不到包名（部分 ROM 在切换瞬间返回 null）时按「跳过」处理——无法判定就不冤枉它。

**二、误点过的页面短期静默**

被判「疑似点进广告」的页面（包名 + Activity）在 10 分钟内不再自动动手。
这条闸用的是**上一次真实结果**，不是猜出来的风险：同一张页面上试第二次，
大概率还是点同一个位置。

**三、开屏信号开始采集**

`hot-open` 日志现在带上开窗时的 Activity 名。这是判断「开屏页 vs 主界面」最直接的
信号，但现在还不够证据做硬闸——微博冷启动和它的主页同为 `MainTabActivity`，
一刀切会把唯一验证成功的样本误杀。先记录，等真机日志攒够再定阈值。

**四、补上第一批单元测试**

`app/src/test` 从不存在到有 8 个用例，覆盖：
- `ad-sdk-viewid` 必须「前缀 + 关闭语义」双命中（`gdt_btn_download` 必须拒绝）；
- `csj_ad_logo` 不再被当成关闭钮；
- 文本长度闸：两字词只放宽 8 字、长短语不超过绝对上限、非文本命中走绝对上限。

只测不依赖 Android 运行时的纯逻辑。测试跑在 CI（`testDebugUnitTest`），
出包前先跑——跑不过就不发 Release。

**踩坑**

本机 JDK 装在 `G:\teleagent工作区\.temp\jdk\...`（含中文）。编译没问题，
但 Gradle 起测试 worker 时 classpath 里的中文会让它 `ClassNotFoundException:
GradleWorkerMain`。复制一份到 `G:\jdk21` 能跑通，但这不该是常态——测试统一交给 CI，
本地只做编译自检。

**验证**

- 本地 `compileReleaseKotlin` 通过；CI 跑 `testDebugUnitTest` + `assembleRelease`。
- 真机（Redmi 22081212C，0.17.35 / 107）：
  - 冷启动微博命中「跳过」并核验通过（17:02:23 match → 17:02:24 verified）；
  - 微博停在「我的」页后关开无障碍两次，日志只有 `service-unbind` / `service-connected`
    与窗口到期，**没有任何 match**——0.17.34 的预热修复在 0.17.35 上仍然成立；
  - 未验证：`off-app` 分支需要一次真实的「点进广告」才能触发，本机没能构造出来。
- 测试方法上的一个坑：先用 `monkey` 冷启动微博再测「我的」页，那次冷启动本身会
  正常跳过并 +1，看起来像「重连又误点」。判断误点要看日志里有没有 match，不能只看计数。

## 0.17.34 - 2026-11-02 · 真机复现出最后一个洞：预热只挡了热窗口，没挡开屏窗口

0.17.33 装到测试机（Redmi 22081212C）后，真实开屏跳过成功 4 次（微博），
随后按 0.17.31 的原始场景复现：

1. 微博停在「我的」页（右上角有添加好友 / 扫一扫 / 设置三个小图标）；
2. 关闭无障碍服务，3 秒后重新开启（模拟服务重连）；
3. 服务连上后 3 秒，**「我的」页上新增了一条「命中『跳过』」记录**——第 5 次。

**根因：预热期只拦住了 `enterHotWindow`，没拦住 `isSplashNow` 依赖的时间戳。**

`enterHotWindow` 在预热期直接 return，但 WSC 分支在调用它之前已经写了
`lastStateChangeAt[ep] = now`。而 `isSplashNow()` 只看这个时间戳、不看热窗口状态，
于是热窗口没开、开屏窗口（词表扫描）照常开了 4 秒。

**触发链**：服务重绑那一瞬 `rootInActiveWindow` 读到的是**桌面**窗口 →
`onServiceConnected` 把 `lastShownPkg` 补成 `com.miui.home` → 下一条微博 WSC 的
`prevShown` 是桌面，`freshSwitch` 成立 → 开屏窗口在「我的」页上打开 → 内置词命中。
上一次（0.17.32）是 `lastShownPkg == null` 走兜底路径，这次是「补错值」，同一个洞的第二种入口。

**修复（两处，都在源头）**

- 预热期内不认任何「切 App」：WSC 主路径和 wcc 兜底路径都加 `warmingUp` 判断，
  只更新 `lastShownPkg`，不写 `lastStateChangeAt`、不开任何窗口。20 秒后判据才可信。
- `onServiceConnected` 补 `lastShownPkg` 时排除桌面包名（`homePkgs`）：
  桌面不能代表「上一个 App」，否则服务重连后任何 App 的 WSC 都会被判成「从桌面切过来」。

**影响面**：服务重启后 20 秒内用户的真实冷启动会漏跳一次。这是有意的取舍，
和预热期的本意一致——宁可漏，不在用户正看着的页面上动手。

**验证**
- 本地 `compileReleaseKotlin` 通过。
- 0.17.33 真机已验：热窗口 300→50 正常；微博开屏真实跳过 4 次；桌面/京东停留无记录。
- 0.17.34 待验：重跑「服务重连 + 停在『我的』页」，确认不再新增记录。

## 0.17.33 - 2026-11-02 · 全链路复查：把闸门从「入口」挪到「点下去的那一下」

0.17.32 之后通读复查了全部开屏链路（Service 约 1900 行 + 扫描器 + 规则表 + 三个 Store），
发现的问题有同一个共性：**四道闸都加在「怎么进来」上，而真正点下去的那一下有两条路
绕开了全部闸门**。这一版按「完善」处理，不是逐条打补丁。

**一、viewId 通道把广告 CTA 也纳入了射程（最严重）**

`ad-sdk-viewid` 原来直接列 `gdt_` / `topon_` / `hiad_` 这些 SDK **全前缀**，而 viewId
命中在扫描器里免文本闸、免位置闸。优量汇/华为/TopOn 的「下载」「查看详情」按钮 id
就是 `gdt_btn_download` / `topon_btn_cta` 这类，含前缀即命中，`maxCount=2` 还允许点两下
——点下去就是唤起应用商店或触发下载。
- `SkipRule` 新增 `viewIdNeeds`：「SDK 前缀」与「关闭语义」是与关系。前缀必须同时出现
  close / dismiss / skip / cancel 才认它是退出按钮。
- 删除 `csj_ad_logo`：穿山甲的广告角标，点击是打开落地页，不是关闭。
- 判定抽成 `SkipRule.viewIdHit()`，扫描与核验共用一份，避免两边分叉。

**二、核验补刀是裸坐标点击，没有任何闸**

corner 命中后 800ms 复核，只要同包里右上角还有一个小方块就 `clickPoint` 补刀，最多两次，
不看时间闸、不看页面形态。补刀时页面往往已经是主界面。
- corner 的 `PendingSkip.maxRetry` 固定 0：只判一次，不补刀。漏一个广告远好过在主界面上点一口。

**三、WSC 主路径没判 prevShown（0.17.32 只修了一半）**

`wcc-switch` 加了 `hadPrev`，主路径 `freshSwitch = prevShown != ep` 没加。服务刚连上时
`lastShownPkg` 是 null，系统补发的第一个 WSC 就被当成「刚切进来」。
- `freshSwitch` 要求 `prevShown != null`。
- `onServiceConnected` 里用 `rootInActiveWindow` 把 `lastShownPkg` 一起补上（原来只补
  `lastFgPkg`），这样下一个 WSC 能正确判成「同一个 App」。

**四、点完不立即收手**

点击成功后要等 800ms 核验通过才写 `splashClosedAt`，这 800ms 里开屏窗口还开着，跳到的
新页面会被词表继续扫；同窗口冷却又因为 `windowKeyFor` 用了 `event.className`（内容变化
事件报的是具体控件类），跳转后键一变就失效。
- 点击成功即写 `splashClosedAt`，不等核验。
- 冷却从「窗口键」改成「包名」：刚点掉一个广告，4 秒内不在同一个 App 里再动手。

**五、启发式只拦三种列表**

`LIST_CLASSES` 只有 RecyclerView / ListView / ScrollView。GridView（九宫格）、
NestedScrollView（详情页）、ViewPager2（新手引导页）都不拦，而引导页右上角的「跳过」
恰恰是纯图标按钮——文字排除表碰不到，点掉就是用户跳过新手引导。
- 任意节点 `isScrollable` 即整页放弃。
- 负向词（教程/引导/新手/tutorial/guide/intro/onboard）扩展到 viewId，`skip_intro` /
  `skip_guide` 这类 id 一并挡掉。

**六、遍历没有防护**

`NodeScanner` 与 `CornerSkipFinder` 里 `childCount` / `getChild` / `parent` 直接调，节点
失效时系统内部 `LongArray.get` 抛 `ArrayIndexOutOfBoundsException`——0.17.12 在淘宝页
崩掉整个服务就是这个。外层 catch 只救得回进程，救不回这次扫描。
- 全部包 `runCatching`，单节点失败跳过，其余继续。

**七、热窗口里的高频读盘**

`KeywordStore.version()` 与 `EnginePrefs.builtinWordsEnabled()` 每次读 SharedPreferences，
而 `keywordScannerFor` 在热窗口里每 80ms 问一次版本、一次开关。
- 两个都改成 `@Volatile` 内存缓存（用 `null` 表示未读，因为 0 是合法版本号），写入时同步。

**八、屏宽高基准不一致**

节点 `rect` 是整屏坐标（1220×2712），扫描却用 `displayMetrics`（1220×2453，少导航栏）。
中央区下边界被抬高 10%，右上角 22% 同步缩紧，而用户规则的 zone 是按整屏比例存的。
- `scanAndAct` / 核验 / 多窗口查找统一走 `realScreenPx()`。

**九、倒计时正则绕过首尾约束**

`(?i)skip[\s\d]*(s|sec|秒)?` 后半段全可空，等于「含 skip 就命中」，而正则不走 `strictText`，
把 0.17.28 的修复绕过去了。「Skip 5s」由 `splash-common-text` 以 skip 开头的首尾判定
覆盖，这条只留必须以「跳过」收尾的句式。

**踩坑**

- `matched.node` 是 `Compiled` 不是 `SkipRule`，`viewIdHit` 要写 `matched.node.rule.viewIdHit()`。
- 负向闸改成同时看文本和 viewId 之后，命中可能是 `text == null` 的纯 viewId 路径，
  日志里 `text.take(12)` 会编译不过，改成 `(text ?: vid)`。
- 批量替换屏宽高时同一段代码在多处出现，第一次只改到其中两处，`scanAndAct` 里那处
  是第二轮才发现漏的——改完必须 grep 全文件确认。

**验证**

- 本地 `compileReleaseKotlin` 通过。
- 无设备，真机行为待验。

## 0.17.32 - 2026-11-02 · 再堵三个「非开屏页被当成开屏」的口子

0.17.31 装机后复测，又抓到一次误点，比第一版更值得记：服务重启 5 秒后，微博「我的」页
被当成开屏页，右上角的编辑按钮被点了，补刀两次后跳进个人资料页。

引擎诊断原文（13:01:37）：
```
13:01:37.046 wcc-switch com.sina.weibo prev=null
13:01:37.054 hot-open com.sina.weibo
13:01:37.661 match com.sina.weibo 581ms: corner-hit「android.widg」
13:01:37.749 hot-hit com.sina.weibo 7ms 规则=corner-skip
13:01:40.307 verified com.sina.weibo 「com.sina.weibo:id/mine_edit_button」
```

**三个独立漏洞叠在一起**

1. **服务重启后 lastShownPkg 是 null**，内容变化兜底路径把「屏幕上本来就停着的页面」
   当成「刚切进来」，直接开了热窗口。修：这条路径要求 `lastShownPkg != null`。
2. **没有预热期**：服务刚连上时根本不知道用户从哪来。修：连接后 20 秒内一律不开热窗口
   （`SERVICE_WARMUP_MS`）。
3. **启发式不区分「开屏页」和「App 的正常页面」**。修：页面里存在可滚动的
   RecyclerView/ListView/ScrollView 就整体放弃——开屏广告是一整块静态画面，
   而微博「我的」、商城首页这类正常页面几乎都有列表。
   注意判序：列表类本身在 EXCLUDED_CLASSES 里，必须先判列表再 `continue`，否则查不到。

**另加一个用户开关**：启发式现在跟随「内置词表」开关。用户关掉内置词表，
就不再有任何「靠位置猜」的动作，只剩用户自建规则和 viewId。

**已知仍未消除的风险**（如实记）
从通知或 deep link 直接落到一个「没有可滚动列表、右上角有真按钮」的页面时，
热窗口内 2.5 秒仍可能误判一次。这一条靠位置猜的路径本质上不可能是零风险，
所以它：① 有时间闸（2.5s）② 有列表闸 ③ 有黑名单 ④ 可被用户开关关掉。

**验证**
- 本地 `compileReleaseKotlin` 通过；
- 待验证：装 0.17.32 后在微博「我的」页切出再切回，确认不再产生新记录。

## 0.17.31 - 2026-11-02 · 修 0.17.30 的桌面误点：黑名单要覆盖主动扫描

0.17.30 装到测试机后第一次验证就抓到一个真误点：回桌面时统计里多了一条
「系统桌面 · 命中「SkipAd」」——桌面上的 SkipAd 图标被点了。

**根因**：`enterHotWindow` 在「切到某个 App」时无条件调用，没看黑名单；主动扫描
`activeScan` 又是新路径，`handleEvent` 里那句 `if (pkg in blacklist) return` 挡不到它。
于是按 Home 回桌面也算「切到桌面」→ 开热窗口 → 主动扫描桌面 → 内置词和用户规则都为空
→ 落到右上角启发式 → 桌面网格里的小图标满足「小、可点击、在右上角」，被当成跳过按钮。

**修法（三层）**
1. `enterHotWindow` 只在 `ep !in blacklist` 时调用——桌面/系统界面根本不进热窗口；
2. `activeScan` 入口加黑名单与自身包名检查；
3. `scanAndAct` 入口再挡一次，覆盖将来新增的调用方。

**另外给启发式加了时间闸 `HOT_CORNER_WINDOW_MS=2500`**
原先是整个 4 秒热窗口都允许右上角启发式。问题是：从通知或 deep link 直接落到某个
功能页时，那页右上角常有发布/保存/分享这类真按钮，4 秒足够误点一次。
现在只有切前台后 2.5 秒内才启用——广告的跳过按钮在这之前早该出现，
主界面则通常在广告倒计时结束后才出现。

**验证**
- 本地 `compileReleaseKotlin` 通过；
- 真机：切到设置后 `notificationTimeout` 由 300 降到 50，6 秒后恢复 300；
- 待验证项：回桌面不再产生新记录（本版装机后复测）。

**踩坑记录**
桌面统计里那条 12:19:57 的记录确认是本次改动引入的，不是历史数据；
另一条 10:32:48「抖音 · 红果广告自动跳过」是 0.17.30 之前留下的，与本次无关。

## 0.17.30 - 2026-11-01 · 开屏链路提速：热窗口 + 主动扫描 + 右上角启发式

只做开屏这一个场景，于是「窗口外零开销」可以换成「窗口内算力拉满」。这一版把开屏
那 4 秒里的三件事一起改了，应用内行为一条没动。

**1. 热窗口：把系统的事件合并窗口临时压到 50ms**
`notificationTimeout` 原来写死在 xml 里 300ms（省电），代价是跳过按钮出现后最多晚
300ms 才被投递。现在 App 真的切到前台时 `setServiceInfo` 临时压到 50ms，4 秒后还原成
xml 里的原值（`onServiceConnected` 读出来存 `baseNotifTimeout`，读不到按 300 算）。
只在切换点调两次，常驻开销不变。服务被销毁时 `onDestroy` 也会还原，不会把 50ms 留给下一次。

**2. 主动扫描：不再等事件自己来**
新增每 120ms 一次的自取 root 扫描，跑满 4 秒或点中即停。这一条治的是「按钮明明在屏幕上
却没有跳过」——广告 SDK 的跳过按钮出现时不一定发内容变化事件，纯事件驱动整段是瞎的。
为此把 `handleEvent` 里从「刷新扫描器」到「点击 + 记 pending」整段抽成 `scanAndAct`，
事件路径和主动路径共用，主动路径不必伪造 AccessibilityEvent。

**3. 扫描总预算 40 次**
事件路径（80ms 节流）和主动路径（120ms 节拍）叠起来会互相挤占主线程，统一在
`scanAndAct` 入口计数：`HOT_MAX_SCANS=40` 用完就退窗。单次扫描实测 15~25ms，
40 次约 1 秒 CPU，摊在 4 秒里可接受；没有这个闸，狂发事件的 App 会让人明显觉得卡。

**4. 热窗口内放宽节流**
`THROTTLE_MS` 300→80、`CONTENT_THROTTLE_MS` 600→120，仅在热窗口内生效，
窗口外仍是 300/600，省电指标不变。

**5. 右上角启发式（新的 `core/CornerSkipFinder.kt`）**
有些开屏的跳过按钮既没文字也没有 skip 类 id（SDK 自绘图标、或只有倒计时数字）。
加了一条「靠位置猜」的规则，判据收得很紧：必须在开屏窗口内、真的可点击、
面积占屏 0.15%~3.5%、宽高比 0.5~4.5、中心在宽 72% 右侧且高 22% 上方、
不压状态栏、文案 ≤8 字、排除「更多/菜单/搜索/分享/设置/登录」等语义。
命中用虚拟规则 `CORNER_RULE`（冷却 3 秒、每 App 每次切前台最多 1 次）。
核验阶段单独用同一个启发式复核——否则它不在任何扫描器规则集里，
`findUserTargetInAnyWindow` 永远返回 null，等于「点完就记账」，点错了也照记成功。

**顺带修的两处**
- 重复切 App 时旧主动扫描任务没被移除，会和新链叠成两条 —— `enterHotWindow` 先 removeCallbacks。
- `exitHotWindow` 没清 `hotOpenedAt`，窗口外点中时会打印一个假的耗时。

**踩坑记录**
- 主动扫描与事件路径共用同一份 `hotScanCount`，一开始在 `scheduleActiveScan` 和
  `scanAndAct` 各加了一次，等于预算砍半；统一收到 `scanAndAct` 入口。

## 0.17.29 - 2026-11-01 · 诊断落盘 + 规则记账 + 开屏判定补两处硬缺口

### 背景：一次对照实验

拿李跳跳 2023 年的 AllRules.json（214 包 521 条）做了一轮实测：转成 SkipAd 规则格式导入
（38 条，覆盖本机已装的 14 个包），冷启动微博/京东/淘宝/高德/哔哩哔哩各一次。

- 内置词开启 + 38 条导入规则：命中 2 次（微博、哔哩哔哩）
- 关掉内置词、只留 38 条导入规则：**0 次命中**

同时用 `aapt2 dump resources` 静态比对：这批规则引用的 19 个 viewId 里 16 个仍在当前
APK 资源表中（84%）。**id 还在，运行时一次都不生效** —— 名字留着不等于那个弹窗还会出现，
更不等于它出现在你以为的位置。

两个结论直接写进了这一版：开屏成败全压在内置规则上，所以内置规则漏一类就是整类漏掉；
而规则库最大的问题不是「写得不全」，是「不知道哪条已经死了」。

### 1. 引擎诊断落盘（EngineTrace）

**根因**：诊断记录只在内存（400 条），进程结束即清。而上一次实测就死在这：
读它必须先 dump 界面，dump 必然抢走无障碍通道、让服务重建实例，内存记录在看见之前
就没了 —— 工具链自己把自己锁死。

**改法**：`EngineTrace.init(context)` 建 `filesDir/engine/`，每条记录同时 append 到
`N.log`（单文件 300 行，轮转，保留 3 份）。`exportText()` 拼上「落盘三份 + 内存尾巴」，
维护页新增「导出日志」按 text/plain 分享；「清空」拆成「只清内存 / 连文件一起清」。

**为什么每条 flush 而不缓冲**：一条几十字节、只追加，代价是一次 write 系统调用。
无障碍回调里本来就有统计库的磁盘写入，多这一笔不改变量级；而缓冲攒着，进程被杀就丢了
最后几十行 —— 恰恰是最需要的那几十行。写失败一律吞掉并退回纯内存模式。

### 2. 规则记账（lastHitAt / hitCount / lastEvidence）

`SkipAppRule` 加三个字段，落在 rules.json 里。命中时 `recordRuleHit` 记一次，
证据形如 `ImageView 240x96 「跳过」` —— 用来事后区分「点对了关闭钮」和
「点到了一段含关键字的正文」，后者在记账里长得一模一样，只有看形状分得出来。

规则列表每条下面多一行：`3 天前命中过 · 共 7 次 · 上次点的是 ImageView 240x96 「跳过」`；
从未命中的显示 `从未命中（建了 92 天）`，超过 30 天转警示色。**不自动删**，判死权留给人。
新建不满 7 天的不显示，否则新用户一进列表满屏可疑。

**为什么延迟 5 秒合并写盘**：一次跳转会连来好几个事件，每条都 read+write 整个 rules.json
等于每次开屏都序列化一遍几百条规则。攒在 `ConcurrentHashMap`，5 秒后一次 flush，
服务 `onDestroy` 再补一次。flush 用 `bump=false` —— 记账不改匹配条件，不该让服务重建扫描器
（重建要重编正则，还会打断当前窗口的冷却）；但写完必须同步更新内存缓存，否则下一次
flush 会拿着旧 hitCount 再写一遍，累加就丢了。

### 3. 未命中原因进日志

以前只在 `verbose` 下记 `scan ... reject=...`，而 verbose 默认关着，于是
「规则为什么没生效」在真机上永远没有答案。现在只要 `lastDebug` 里有明确拒绝理由
（`reject=` / `EXCLUDE`）就记一条 `miss <pkg> ...`，同包 3 秒最多一条防刷屏。

### 4. SDK 关闭钮白名单（新规则 ad-sdk-viewid）

**依据**：原来只认 viewId 含 `skip`。拿 382 个去重的真实控件名测，`skip` 只覆盖 2 个
（1%），而 `csj_btn_close` / `topon_btn_close` / `gdt_btn_close` / `csj_ad_logo`
这类聚合 SDK 的关闭钮一个都不中 —— 等于把 TopOn、优量汇、穿山甲非 splash 的开屏全放过。

新增前缀组：`tt_splash_skip` / `csj_btn_close` / `csj_ad_logo` / `topon_` / `ksad_skip` /
`gdt_` / `hiad_`。命中走 viewId 通道，免文本与位置闸。

**误伤面**：`btn_close`、`close_button`、`iv_close` 这类通用命名**不**在白名单里，
实测不命中，只有带 SDK 前缀的才放行。

### 5. 倒计时数字独立成条（新规则 splash-countdown-num）

纯数字 `^\s*\d{1,2}\s*(s|S|秒)?\s*$` 单看没有判别力：楼层号、价格、消息数都能中。
但也不能并进 `splash-countdown-regex` —— 那条能匹配任意位置的「skip 5s」，共用 zone
会让按钮挪到屏幕下方就全废。

所以单独一条，两道约束：**zone 限制在右上带**（横 40%~100%、纵 0~45%），
**neighborHints 要求自身/父/兄弟节点里有「跳过/关闭/skip」**（向上最多看两层，
再往上就是整张广告图，那里的文字和这个数字没有判别关系）。

### 6. 验证与已知边界

- 括号/符号/布局三组静态自检通过（7 个文件、28 项符号、3 个控件 ID）
- viewId 白名单 11 条用例：4 条新增覆盖，无误伤
- 首尾闸 8 条用例与 0.17.28 行为一致
- 倒计时 5 个场景：右上+邻居命中，无邻居/中央不命中
- **已知边界**：楼层号「3」若既在右上带、旁边又恰好有「跳过」二字，仍会命中。
  位置闸 + 面积闸 + 4 秒开屏窗口是仅剩的三道防线，但都不是硬保证。
- **未能验证**：本机无 JDK（只有 JRE），改动未编译、未装机、未跑真机回归。
  构建与真机验证待办。

**影响面**：内置规则从 3 条变 5 条，只在开屏窗口内生效；用户规则、快照、统计、
备份格式全部不变（新增字段有默认值，旧 rules.json 照常读）。

## 0.17.28 - 2026-11-01 · 内置词不再点掉「含跳过二字的正文/标题」

用户报「TeleAgent 没有广告，为什么统计里有一条跳过记录」。查实证：TeleAgent 侧边栏
有一条会话标题叫「广告跳过项目」（就是做本项目的那个对话），被内置词表当开屏按钮点了。

**根因**：splash-common-text 的关键词「跳过」是包含匹配，命中后长度闸是
「命中词长度 + TEXT_SLACK(8)」= 10 字，6 字的「广告跳过项目」顺利过关；负向词只有
教程/引导/新手，拦不住；位置闸又只拒屏幕中央（cy 20%~80%），条目被滚到上方就放行。
点击后侧边栏收起、目标文字消失，erifySkipOnce 判定成功，于是记账。
复现留证：同界面两次扫描都是 
o-match nodes=37，因为该条目在 y=531~663
（占屏 22.9%）正好落进中央区被拦 —— 说明位置闸是唯一防线，且只有 20% 这个硬边界。

**改法**：给 SkipRule 加 strictText，内置通用词置 true：关键词必须落在文本
**开头或结尾**（首尾标点先裁掉）。用户自己写的词不受影响，仍是包含匹配 —— 他写
「放弃福利」就是要那一段出现在控件里。正则规则与 viewId 规则不动。

**为什么没收紧长度闸**：TEXT_SLACK=8 是当初为「跳过广告，进入APP」（10 字）这类
带引导语的真实按钮留的余量，降到 4 会让上限变 6 字、误杀这种按钮。首尾约束已经
把「关键字夹在中间」的长句全部排除，长度闸不用动。

**验证**：12 条用例全过 —— 广告跳过项目 / 广告跳过项目,运行中 / 怎么跳过这一步 拒；
跳过 / 跳过广告 / 跳过 5s / 5 秒后跳过 / 跳过广告，进入APP / 跳过。/ [跳过] / Skip 5s 过；
同一条文字在 strictText=false 时仍命中（用户词行为不变）。

**影响面**：只影响内置三条规则里的文本那条。已建的用户规则、viewId 规则、
倒计时正则规则行为不变。

## 0.17.27 - 2026-11-01 · 内存/省电专项：堵泄漏、砍存储、少唤醒

一次「内存占用 + 常驻省电」的整体检查，量了真机数据（后台纯服务 PSS 57MB、前台 88MB，
抓完快照内存回落无泄漏），改的是查出来的七处加一个顺带。

**1. 截图回调没有异常兜底，失败时 HardwareBuffer 不关（真泄漏）**
`TakeScreenshotCallback.onSuccess` 里 `wrapHardwareBuffer` / `copy` 任何一步抛异常，
后面的 `hardwareBuffer.close()` 就执行不到 —— 一张全屏 buffer 是十几 MB native 内存。
0.17.25 补崩溃兜底时补了广播、延迟任务、核验、抓取，唯独漏了这个系统回调。
现在解码包 `try`、关闭放 `finally`、`onResult` 单独包一层（它内部还有存盘转码整套流程）。
失败会退化成 `onResult(null)`，走"只存节点树不存截图"的既有分支。

**2. CaptureBubble 持有已销毁的 Activity**
`CaptureBubble` 是进程级单例，`RulesActivity` 在 onResume 里把 `onClick` 赋成捕获 this 的
lambda，退出页面没有清 —— 单例会一直攥着那个 Activity 直到下次被覆盖。
现在 `onDestroy` 把回调改指回服务实例：既释放 Activity，又不会让还挂在屏幕上的悬浮钮变哑巴。

**3. 快照从 PNG 改存 WebP**
`compress(CompressFormat.PNG, 90, …)` 里的 quality 对 PNG 完全无效，等于每张全尺寸无损图
（1220×2712 约 1.5~4MB），30 份上限下最坏能吃到上百 MB。改成 WebP 质量 90
（API 30+ 用 `WEBP_LOSSY`，26~29 用已废弃的 `WEBP`），体积约为原来的 1/5。
文件名 `screen.webp`；`loadScreen` 两种后缀都认，旧快照不迁移、照常能看。

**4. 统计表只在打开 App 时才清理**
`StatsDb.prune(KEEP_EVENTS=1000)` 原来只有 `MainActivity` 调，用户装完不再打开 App
的话表就只增不减，"保留最近 1000 条"的设计没落地。改成每写入 200 条顺手 prune 一次
（调用方本来就是后台 IO 线程，不需要额外加锁）。

**5. 「数据与维护」看不到快照占用**
原来只显示内存和数据库大小，而快照恰恰是唯一可能吃掉几十上百 MB 的项。
新增 `SnapshotStore.totalSizeBytes`，那行改成「内存 X MB · 数据库 Y KB · 快照 Z MB」。

**6. 内容变化事件的系统合并窗口从 100ms 放宽到 300ms**
`notificationTimeout` 决定系统把同类型事件合并多久再投递。100ms 时信息流类应用
每秒几十个内容变化几乎全量投递，是常驻耗电的大头；300ms 把回调压到约 1/3，
代价是开屏按钮最多晚 300ms 开始处理（开屏倒计时通常 3~5 秒，不影响点中）。
服务内部 600ms 的内容变化节流照旧。

**7. `RuleStore.version()` 每次事件都过一次 SharedPreferences 锁**
类里 `@Volatile ver` 明明维护着同一个值，`version()` 却没用它。改成先读内存，
`ver==0`（还没读过盘）才回落到 SharedPreferences。

**8. 顺带修一个静默失效**：`isRunningNow` 在服务实例为空时查
`getEnabledAccessibilityServiceList`，而那个列表是**配置态**——服务崩溃后被系统标记为
不可用、不再自动绑定时，配置里仍写着启用，于是永远判成"运行中"，永不复活。
改成看「最近真的连上过没有」：`lastConnectedAt` 在 10 秒宽限期内算运行中（覆盖重绑过渡期），
超期即认定掉线交给复活逻辑。

**版本** 0.17.27 / versionCode 99。

## 0.17.26 - 2026-11-01 · 规则按 App 分组收起；点选不再让人在五种定位方式里选

两条都是"界面在替用户做判断"的收尾，没动引擎匹配逻辑。

**1. 规则列表和快照列表按 App 分组，默认收起**
以前是扁平列表，一条规则占三行（标题、匹配条件、页面范围）+ 一行操作，
十几条规则要滚好几屏，想找某个 App 的只能翻。现在按包名分组，组头一行
（图标 + App 名 + 「N 条」 + 折叠箭头），默认全部收起 —— 8 个 App 只占 8 行。

展开/收起用「组内容容器切 visibility」，不是「重建整个列表」：重建会把 ScrollView
的滚动位置顶回顶部，点一下跳一下，没法用。

新建规则后要能看见自己刚加的东西，所以生成成功时往 `rules_ui` 写一个
`expand_pkg`，规则页读到就展开那一组并清掉标记。这个状态是纯界面偏好，
丢了不影响任何功能。

快照列表用同一套分组（同样的问题：5 份就要滚），单位显示「份」，
分组 key 加了 `snap:` 前缀，免得和同名 App 的规则组互相顶掉。

**2. 生成规则不再让用户选「用哪种方式找这个按钮」**
以前点完节点弹五个选项：按文字 / 按编号 / 按层级 / 按屏幕位置 / 挨着某元素。
这等于让人判断"这个按钮有没有 id、结构路径可不可用"——这些信息在界面上
根本看不见，用户只能猜，"最稳 / 易失效 / 最盲"这种标注只会增加焦虑。

改的依据是引擎的实际行为：`NodeScanner.firstMatch` 里文字和编号是 **或** 的关系
（先比文字再比编号，任一命中即算）。既然能同时存，就不必二选一。现在的规则：

- **有文字或描述** → 直接问关键词，同时把 `viewId` 一起存上。广告改版换了文案
  但编号没变能救回来，编号变了文字还兜着
- **没文字有编号** → 直接存，不问
- **纯图标（都没有）** → 才问一次「旁边有没有字」：
  - 有 → 从这一页的文字里挑一个作锚点，偏移自动算（`useAnchor`）
  - 没有 → 按当前屏幕比例记一个点
  - 「按结构位置记」保留但降到第三项，标注「进阶，改版就失效」，不进主流程

**3. 删掉 `askRelative`：手填 dp 偏移等于让用户抄提示**
原来选「挨着某个元素点」会让人填「往右多少, 往下多少」，单位是 dp，
示例写着 0, 0 —— 没人知道那是什么，于是大家都填 0,0。
现在改成选一个锚点元素，两端矩形一减就是偏移，与
`SkipAccessibilityService.resolvePoint` 的算法对齐（落点 = 锚点中心X + dx、锚点底边Y + dy）。

**坑**：`edit` 工具改 `RulesActivity.kt` 时把整个文件写成了 CRLF，git 立刻报警
（working copy of ... CRLF will be replaced by LF）。`.kt` 一律 LF，改完要复核。

**未验证**：分组渲染和新的点选流程只过了括号自检，真正的界面效果和命中行为
要装到机器上点一遍才算数。

**版本** 0.17.26 / versionCode 98。

## 0.17.25 - 2026-11-01 · 补崩溃兜底、把引擎痕迹搬进 App、位置证据认方向

这一轮是「整体审视」的产物，不是修用户报的 bug。逐项都有代码依据，不是猜的。

**1. 异常兜底只做了一个入口，另外几条异步路径全裸奔**
`onAccessibilityEvent` 外面一直有 `try/catch Throwable`，但同一进程里还有几条异步路径没人接：
广播 `onReceive` 直接调 `takeSnapshot()`、`schedulePointTaps` 的 `postDelayed` 四拍、
`captureNow` 的三处延迟调度、`bubbleClicked` 里恢复悬浮窗的延迟任务。
`Handler.postDelayed` 的 runnable 和 `BroadcastReceiver.onReceive` 抛出的异常都会直接带走整个进程，
而进程一死无障碍服务跟着掉线 —— 用户看到的就是「跳着跳着不跳了」。
现在这几处全部包住并记 `traceW`：`snapshot-fail` / `point-fail` / `capture-fail` /
`verify-fail` / `bubble-restore-fail`。`verifySkip` 和 `captureNow` 用「外层包一层 + 内部加 Unsafe 后缀」
的写法，避免给几十行函数整段重排缩进。

**2. 引擎诊断搬进 App：`EngineTrace`**
`takeSnapshot` 之外的引擎诊断原本只写 logcat。实测一台 Android 17 设备上
`adb logcat -g` 显示每个缓冲区都是 `0 B readable` —— 日志系统整个被关掉，
那种机器上一旦「该跳没跳」，外部完全无法取证。
新增 `core/EngineTrace.kt`：进程内环形缓冲 400 条，带毫秒时间戳，线程安全。
服务的日志统一走 `traceV/traceD/traceI/traceW`（先写 EngineTrace 再写 logcat），
覆盖窗口切换、开屏窗口开合、扫描结果、命中、冷却拒绝、点击、核验、抓快照全过程。
界面在「设置 → 数据与维护 → 引擎诊断」：查看（时间倒序）、复制全部、清空。
只在内存里，进程结束即消失 —— 要回答的是「刚才那一下为什么没跳」，不是跨重启审计。

**3. zone 记录屏幕方向（`zoneLand`）**
0.17.24 的 zone 是四边占屏比例，而比例只在同一屏幕方向下可比：竖屏记的按钮在右上
（宽 85%–98%、高 40%–53%），横屏回放换算出来是宽 39%–46%、高 87%–98%，
拿旧比例去校验会让整条规则静默失配 —— 界面仍显示「已启用」，实际一次都不命中。
`SkipAppRule` 新增 `zoneLand`，保存时按快照的 `screenW > screenH` 决定；
`RuleStore.zoneFor` 在回放时比对当前方向，不一致就**放弃这一层约束**（文字匹配照常生效），
并在 EngineTrace 留一条 `zone-skip` 说明原因。
旧规则没有这个字段，按「没有证据说它错」处理，沿用原行为，避免升级本身变成行为回归。

**4. 韩语关键词拼错**
`건너떄기` → `건너뛰기`。第三个字符是 `떄`(U+B584) 而不是 `뛰`(U+B6B0)，
韩语界面永远匹配不到；`docs/design.md` 里写的本来是对的，代码里错了。

**5. 文档补齐**
`docs/design.md` 里程碑表停在 M1.8，M2/M3 实际早就做完却空着；新增「§8 当前已知缺口」，
按会不会咬人排序记下规则记账、测试、诊断覆盖、zone 分辨率适应、大类拆分五条。
README 之前只有致谢，补齐「它做什么 / 怎么用（含 Android 14+ 受限设置那条）/ 已知边界」。

**6. `app/build.gradle` 的注释被写成问号**
文件本身是 UTF-8 无 BOM，但 7 处中文注释已经变成 `?`（早前某次写入用了错误编码，
内容不可恢复）。按代码实际语义重写了这 7 条注释。

**坑**：`.kt` 文件用裸 LF，`Get-Content` 按 CRLF 分行会把行数算少（主服务 1286 vs 实际 1455）。
统计行数要在 Python 里 `splitlines()`。

**版本** 0.17.25 / versionCode 97。

## 0.17.24 - 2026-11-01 · 把「闸」换成「证据」：文字规则按位置校验、长按不再直接点

这一版不是加闸，是把一个错误的抽象换掉。前三天的做法是「发现一次误点加一道闸」，
而闸本身会误杀——0.17.22 里文字规则踩位置闸就是被自己的闸弄死的。

**1. 文字规则改成「按用户点选的位置校验」，取代「屏幕正中一律算正文」**
`SkipAppRule` 新增 `zoneL/T/R/B`（四边占屏幕比例，取该节点在快照里的矩形）。
`SkipRule.zone` 一路传到 `NodeScanner`：命中节点与记录位置的相交面积 ≥ 较小者的 25% 才动手。
效果是两头都变好——屏幕中央的真按钮能点了（以前被当成正文直接拒），页面别处出现同一串字点不动了。
容差横向 8%、纵向 12%：纵向大是因为规则存的是抓取时的全屏比例，回放比的是不含导航栏的可用高度，
两者差约 9%，容差不够会把整条规则判死。比较对象是**命中节点自己**的矩形，不是可点击祖先：
跳过按钮常是「全宽横栏里靠右的两个字」，用祖先矩形比会被判在外面。
只给文字规则加位置约束——viewId 和结构路径已经精确指向控件，再加位置反而会在布局微调后把规则判死。

**2. 长按悬浮钮不再直接执行坐标点击，改成两项菜单**
以前按住 600ms 就在别人界面上按坐标点一下，手慢一点的点按也算长按，点错了不可撤销。
现在长按只弹菜单：「抓快照 / 点坐标」，点哪个才执行哪个，5 秒不选自动收起，展开时不能拖动。
这一条把「靠时长猜意图」换成了「明确选择」。

**3. 内置词表加冷却与次数上限**
`ad-skip-viewid` / `splash-common-text` / `splash-countdown-regex` 之前 `cooldownMs=0`、`maxCount=0`，
一个 4 秒窗口里能把页面上所有像跳过的控件挨个点一遍，第二下落在已经跳走的页面上。
现在间隔 1.2 秒、单页面最多两次。

**4. 备份补上引擎开关**
之前只备份规则/关键字/快照，换机恢复后「内置默认词」开关悄悄变回默认开。现在多一个 `engine.json`
（内置词开关 + 悬浮窗开关），恢复时一并应用并计入「设置 N 项」。

**5. 快照通知渠道提到 DEFAULT**
旧渠道建成了 `IMPORTANCE_LOW`，折叠时连 action 按钮都不显示，抓快照这条唯一不装悬浮窗的入口
等于被藏起来。渠道重要性创建后改不了，只能换新 id（`snapshot_v2`）并删掉旧渠道；声音显式关掉。

**坑**：`CaptureBubble` 里被覆盖的那次编辑留下了 `{ {` 双大括号，`check_kt.py` 当场报 unclosed，
没进 CI。

**版本** 0.17.24 / versionCode 96。

## 0.17.23 - 2026-11-01 · 最近记录页主线程查 200 次包名、快照列表会留半截目录

**1. 「最近记录」最多 200 行，每行的应用名和图标都在主线程查**
`AppLabels.get` 是 `PackageManager` 跨进程查询，而且内部缓存只留 30 个 —— 行数一多就边淘汰边查，等于每行都查一次，进页面会卡住好几秒。改成在已有的后台线程里先把 200 行的名称/图标取好，再切主线程铺 View。

**2. 快照保存到一半被杀，列表里会留一行打不开的空快照**
目录存在、`meta.json` 不存在，`loadMeta` 返回 null → 标题空、0 节点，点进去 Activity 直接 finish，看着像坏了。`snapshotList` 现在只列带 `meta.json` 的目录；`prune` 改用原始目录列表，半截目录照样会被清理，不会一直占着。

**版本** 0.17.23 / versionCode 95。

## 0.17.22 - 2026-11-01 · 第二轮走查：坐标规则在兜底路径上不执行、文字规则踩位置闸不自知

接着 0.17.21 又过了一遍剩下的文件（统计库、最近记录、保活三件套、悬浮钮、玻璃栏、备份、资源格式串）。

**1. 坐标规则只挂在窗口切换事件上，不走窗口事件的应用一次都不执行**
`schedulePointTaps` 只在 `WINDOW_STATE_CHANGED` 分支里调用，而「内容变化兜底」这条路径（计算器这类启动不发 WSC 的应用）只开窗、不排点按。现在兜底开窗时一并排。
已知仍有限：不走 WSC 的应用，`lastActivityClass` 拿不到页面名，所以**限定页面的**坐标规则在它们身上匹配不上，只有「整个 App」范围的规则能生效。

**2. 文字规则选中页面正中的按钮会静默失效**
`nodeRulesAsScannerRules` 生成的规则没开 `allowCenter`，而位置闸会跳过屏幕中央 30%–70% × 20%–80% 区域（那里多半是正文）。用户从快照里点的按钮若正好在中央，规则保存成功、运行时一条都不触发，日志里只有一行 reject，用户只会觉得「坏了」。
这次**不改行为**（session 级规则放开位置闸，误点风险比关键词大得多，关键词只在 4 秒开屏窗里跑），改成**保存前当面说清**：预览里检测命中节点是否落在中央区，命中就提示「会被当成正文跳过，请改用按编号或按层级找」。

**3. `viewId` 转小写用了默认 Locale**
`r.viewId?.lowercase()` 在土耳其语等区域会把 `I` 变成 `ı`，规则里的 `SKIP` 与运行时按 `Locale.ROOT` 归一化的 `skip` 对不上，规则静默失效。改成 `Locale.ROOT`。

**本轮复核过、确认没问题的**：所有带占位符的字符串与调用参数一一对应（不会 `MissingFormatArgumentException`）；`FileProvider` 路径覆盖 `external-files` 与内部 `backup/`；备份恢复的 zip 路径遍历有拦截；`minSdk 26` 与 `getPendingJob` / `TYPE_APPLICATION_OVERLAY` / `takeScreenshot`（30+ 已判版本）都对得上；统计入库、快照落盘、诊断树写文件全在单线程 IO 上，主线程只做节点读取。

**版本** 0.17.22 / versionCode 94。

## 0.17.21 - 2026-11-01 · 「内容变化兜底」把 App 内换页当成切 App，开屏窗反复重开

真机复现（0.17.20 的 `wsc` / `wcc-switch` 日志）：

```
14:27:14.250 wcc-switch com.android.settings prev=com.miui.home
14:27:14.251 splash-window com.android.settings open
14:27:14.313 wsc com.android.settings prev=com.android.settings fresh=false
```

`WINDOW_CONTENT_CHANGED` 比 `WINDOW_STATE_CHANGED` **早到 60ms**。兜底分支判「切 App」用的是
`事件包名 != lastShownPkg`，此刻 `lastShownPkg` 还是桌面 → 直接开了 4 秒开屏窗。同一个机制在
App 内部换页（点搜索框、弹面板）也会触发，因为只要 `lastShownPkg` 滞后一拍，下一次内容变化就是
一次「切换」。开屏窗一开，词表就在非开屏页面上跑一遍——正是 0.17.0 要消灭的那类风险。

**修法**：兜底路径加一分钟额度（`SPLASH_FALLBACK_GAP_MS = 60s`），同一 App 只补一次。
这条路径本来只用来接住「启动不发窗口切换事件」的应用（计算器这类），冷启动一次就够；
真正的切 App 由 `WINDOW_STATE_CHANGED` 走精确路径，不受影响。代价是：不发窗口事件的应用
在一分钟内二次启动拿不到开屏窗（漏跳，不误点）。

**顺带留下两条 V 级诊断**：`wsc <pkg> prev= fresh= cls=` 与 `wcc-switch <pkg> prev=`，
排查「开屏窗为什么开了/没开」时直接看这两行。

**版本** 0.17.21 / versionCode 93。

## 0.17.19 - 2026-11-01 · 静态走查 9 处，含「开屏只生效第一次」和「输入法让开屏窗重开」

用户要求「检查完善是否还有 bug」，这一版只修代码，不加功能。按「会让功能失效 / 会产生误点」筛，其余没动。

**1. 单 Activity 应用第二次冷启动，跳过按钮再也点不动（最严重）**
`clickedRects`（本页已点过的控件矩形）只在 `onPageChanged` 里清，而它按 Activity 类名判换页。微博、淘宝这类「开屏页和主界面同一个 Activity」的应用，第二次冷启动时类名没变 → 提前 return → 记录一直留着 → 同一个按钮被当成 `match-dup` 直接放过。服务不重启就永远点不动。
修法：真的切到某个 App 时（`freshSwitch`）调 `onAppSwitched()` 清空；只归零次数上限，**不动冷却时间**（切出去看一眼通知栏再回来，不该立刻又获得一次点击机会）。

**2. 输入法窗口污染「切到了哪个 App」→ 开屏窗在聊天页重开**
`WINDOW_STATE_CHANGED` 里输入法、系统权限弹窗都会发自己的包名，被当成「用户切到了这个包」。于是：聊天页弹键盘 → `lastShownPkg` 变成输入法 → 键盘收起后 App 的下一个事件又被算成「刚切进来」→ 开屏 4 秒窗口重开 → 词表在聊天页跑一遍。这正是 0.17.0 删掉启发式通道要避免的。
修法：`countsAsForeground()`，只有桌面和「有启动图标的应用」才算切 App 目标（输入法、权限弹窗都没有启动图标）。结果按包名缓存。

**3. 同一页只能有一条坐标/层级规则**
`RuleStore.add` 的去重键只有 app/kind/viewId/textContains/activity，而坐标规则和层级规则这几个字段全是空的 → 在同一页建第二条时被当成重复，把前一条覆盖掉。
修法：`sameMatcher()` 补上 nodePath、锚点、偏移、dp 落点、比例落点。

**4. 坐标规则与长按悬浮钮在 root 为 null 的机器上完全不触发**
主扫描链路 0.17.4 就有了 `activeWindowRoot` 兜底，但 `schedulePointTaps` 和 `bubbleLongClicked` 仍只用 `rootInActiveWindow`。
修法：新增 `currentRootOf(pkg)`，两处统一走它。

**5. 排除词只拒了一个节点，没「整屏放弃」**
界面上写的是「排除词命中就整屏放弃」，代码里只是把这个节点 `continue` 掉，接着扫下一个。
修法：命中排除词立即 `return null`（`EXCLUDE ... 整屏放弃`）。方向是「宁可少跳」。

**6. 路径规则的核验永远算成功**
`findUserTargetInAnyWindow` 的扫描器不含路径规则（`nodeRulesAsScannerRules` 把它们排除了），所以路径规则点完去核验，永远拿不到节点 → 每次都记「已点掉」，`maxRetry=1` 的补刀从来没发生过。
修法：`PendingSkip` 带上 `path`，核验时按路径本身复核；同时 `findByPathAnyWindow` 优先用抓取时记录的 `nodeWinId` 那个窗口（主窗口和浮层窗口路径前缀常常一样）。

**7. 核验时可能拿新页面的规则去补刀**
点完跳到新页面后，`userScanner` 已换成新页面的规则，拿它去核验会命中一个新目标然后手势补刀——跨页误点。
修法：`PendingSkip` 带 `ruleId`，核验只认触发这次动作的那条规则。

**8. 规则文件每个事件都读一次盘**
`pathRules` / `nodeRulesAsScannerRules` 在无障碍回调里每个事件都调 `RuleStore.read()`（读盘 + 解析 JSON），信息流一滑就是主线程反复卡顿。
修法：按 `version` 失效的内存缓存；每次 `write` 都会自增版本，失效是精确的。

**9. 另外两处**
- `NodeScanner` 的正则改成 `runCatching` 编译：写错一条不会让整组规则失效（以前 `Regex()` 在构造时抛异常，扫描器永远建不起来）。
- 快照预览里锚点落点把 dp 当 px 加（`往右 130` 显示成 130px）；参照物 `0, 0` 的说明与实际落点（锚点下边缘正中间）不符。

**新增一行诊断**：`splash-window <pkg> open/closed`，只在翻转时打（V 级）。排查「为什么没触发」第一件事就是看这一刻窗口是开的还是关的。

**没动的（已知边界）**
- 用户自建的文字规则仍受位置闸约束（中央区域不点）。这是「宁可少跳」的取舍，不放开。
- 内置词表里 `skip` viewId 那条 `maxCount=0`，只靠 `clickedRects` 去重；开屏 4 秒内最多点到不同的 skip 控件。
- 长按悬浮钮 600ms 即触发坐标规则，慢一点的点按会被判成长按。

**版本** 0.17.19 / versionCode 91。

## 0.17.18 - 2026-11-01 · 快照点选与规则列表全部改成白话说

**起因**：用户反馈「文字描述功能不易懂」——界面上是控件 ID / 结构路径 / 锚点 / dp 这类词，跳过广告的人不需要懂这些。

**五个选项（快照点选 → 生成跳过规则）改成按“你看到的样子”选**
| 原来 | 现在 |
|---|---|
| 按文字 | 按文字：按钮上写着「跳过」这类字 |
| 按控件 ID | 按编号：没字，但有一串 id（最稳） |
| 按结构路径（图标按钮推荐） | 按层级找：叉号没字没 id（易失效） |
| 按坐标（屏幕比例） | 按屏幕位置：整页读不到控件（最盲） |
| 相对此控件（推荐无文字按钮） | 挨着某个元素点：叉号旁边有文字 |

顺序也调了：按文字 → 按编号 → 挨着某元素点 → 按层级 → 按屏幕位置（稳定度递减）。

**修掉一个真 bug（0.17.16）**：`AlertDialog` 里 `setMessage` 和 `setItems` 同时用会互斥，实测选项列表被说明文字顶掉，对话框里只剩一段话、**根本没法选**——也就是说改文案之前，这个对话框本身就已经坏了。去掉 setMessage，把提示并进选项文字。

**其余文案**
- 节点行：`文本「」/描述「」/id=xxx/(无文本)/⬅可点击` → `文字「」/说明「」/编号 close/(没有文字)/⬅能点`。
- 规则类型：`节点点击 / 坐标点击` → `找按钮 / 点位置`。
- 规则摘要：`id=xxx / 文本=xxx / 路径=1/2 / 动作=点击 / 冷却1000ms` → `按编号 xxx / 文字里包含「xxx」/ 按层级 1/2 / 动作：点一下 / 间隔 1.0 秒`。
- 动作名：`点击 / 返回键 / 只匹配` → `点一下 / 按返回键 / 只看不动`。
- 范围：`范围：VisitorMainTabActivity` → `只在那一页动手`（类名对用户没意义，多规则靠匹配条件区分）。
- 对话框：`匹配文字` → `它上面写的哪几个字`；`相对此控件` → `选一个参照物，再填往哪边偏`（"锚点"→"参照物"，"dx, dy（dp）"→"往右 X、往下 Y，单位约一根手指宽"）。

**实测（Redmi / 0.17.18）**
- 对话框正常列出选项：`按编号：没字，但有一串 id（最稳）` / `挨着某个元素点：叉号旁边有文字` / `按层级找：叉号没字没 id（易失效）` / `按屏幕位置：整页读不到控件（最盲）`。
- 规则列表：`微博 · 点位置` / `挨着「close」点，偏移 0, 0 · 动作：点一下，等 900ms` / `只在那一页动手 · 间隔 1.0 秒`。

**版本** 0.17.18 / versionCode 90。

## 0.17.13 - 2026-11-01 · 修服务崩溃循环（用户报「淘宝抓不到快照」）

**现象**：在淘宝页点通知抓快照毫无反应，日志里只有 `PendingIntentRecordImpl: notifyGreeze ... systemui -> skipad`；`dumpsys accessibility` 显示 `Bound services:{}`、`Crashed services:{SkipAccessibilityService}`，`pidof` 为空——进程早就死了，通知是挂在栏里的残留。

**根因**（dropbox `data_app_crash`，0.17.12 连续 6 次）
```
java.lang.ArrayIndexOutOfBoundsException: length=3; index=3
  at android.internal.util.ArrayUtils.checkBounds(ArrayUtils.java:846)
  at android.util.LongArray.get(...)
  at AccessibilityNodeInfo.getChild(...)
  at SkipAccessibilityService.findByPath(...)
  at ...tryPathRule -> onAccessibilityEvent
```
`AccessibilityNodeInfo.getChild(i)` 在 `i >= childCount` 时**不返回 null**，而是在系统内部直接抛越界。用户给淘宝建的路径规则是 `2/2/1/0/8/0`，淘宝页面结构一变，某一层取 `getChild(8)` 就越界。

崩溃后果最麻烦：系统把服务记进 `crashed services` 并不再自动绑定，期间通知还挂着、点了没反应——看起来就像"这个 App 抓不到快照"。恢复后事件一来又崩（13:09:36→37、13:12:51→52，每次都换 PID），进入崩溃循环。

**修了什么**
1. `findByPath` 先读 `childCount` 再取子节点，`runCatching` 兜住跨进程读取。
2. `onAccessibilityEvent` 整体 try/catch（`handleEvent`）：**单次事件里的任何异常都不许把服务打死**。漏跳一个广告无所谓，服务死掉是整条链路停摆。

**实测**
- 装 0.17.13 后进程 29839 一直存活，`Bound services` 正常、`Crashed services` 空，dropbox 最后一条崩溃停在 13:16:47（旧版本）。
- 淘宝页点通知抓取：`capture attempt=0 candidates=1 pkg=com.taobao.taobao` → `snapshot saved nodes=102`。
- 同一页面扫描 `scan com.taobao.taobao 130ms: no-match nodes=157`，路径规则在跑且不再崩。

**版本** 0.17.13 / versionCode 85。

## 0.17.12 - 2026-11-01 · 删掉三处盲点；通知整条可点

**删除冷启动右上角盲点**
- 删 `CORNER_TAP_PKGS`（酷安 / 网易邮箱 / e 海）、`CORNER_TAP_DELAYS`、`scheduleCornerTaps()`、`adSignature()` 及 `AD_VIEWID_HINTS` / `AD_TEXT_HINTS` / `AD_SIGNATURE_SCAN_NODES` / `CORNER_X_RATIO` / `CORNER_Y_RATIO`。
- 这是最后一条「不来自快照/规则、按写死坐标点」的自动路径。删完之后引擎的动作只有三类来源：开屏窗口内的词表、快照生成的规则、用户点按手动执行。

**通知栏**
- 起因：用户反馈「文字太长，无法直接点击抓取快照」。实测 HyperOS 上该通知折叠时**不显示 action 按钮**（只有右侧展开箭头），所以只有按钮能点等于点不到。
- 改为 `setContentIntent(pi)`：整条通知点一下就抓快照；action 仍保留，并补上图标（原来 icon=0）。
- 正文 `snap_notif_text` 缩短为「点一下抓取当前页面」。
- 实测：点通知本体 → `capture attempt=0 candidates=1 pkg=com.android.settings` → `snapshot saved nodes=22`。

**版本** 0.17.12 / versionCode 84。

## 0.17.11 - 2026-11-01 · 开屏窗口收到 4 秒、内容节流 600ms、点掉即关窗

**背景**：用户反馈「接触到的开屏都是马上出现」，不需要为延迟出现的广告留 6 秒余量，反而该收紧，减少主界面暴露。

**改了什么**
1. `SPLASH_WINDOW_MS` 6000 → 4000（冷启动首帧常用 0.5–2 秒，4 秒有余量）。
2. `CONTENT_THROTTLE_MS` 900 → 600（单次扫描实测 4–77ms，600ms 一次撑得住）。
3. 新增 `splashClosedAt`：`verifySkip` 成功（目标消失、记一次跳过）时立刻关掉该 App 的开屏窗口，不等满 4 秒。判定条件加 `sinceSwitch > splashClosedAt[pkg]`，下次真的切到该 App 时 `lastStateChangeAt` 刷新，窗口自动重开。

**实测（Redmi / Android 15）**
| 场景 | 日志 |
|---|---|
| 设置冷启动、窗口内密集滑动 | `12:41:16.681 → 20.222` 连续 6 条 `scan`，间隔 0.68–0.9 秒（600ms 节流生效） |
| 同一页面，4 秒后滑动 | 零日志（窗口已关） |
| 冷启动命中搜索框 | `12:48:19.149 match HIT「搜索系统设置项」面积7%` → `12:48:20.028 verified` |
| 命中之后 | 剩余约 3 秒窗口内**零扫描**（点掉即关窗生效） |
| 微信 | `scan ... nodes=1`，零命中 |

**版本** 0.17.11 / versionCode 83。

## 0.17.10 - 2026-11-01 · 换页只重置次数上限，保留冷却

- `onPageChanged` 原来把该 App 的 `ruleState` 整条删掉，冷却随之失效。关键字点掉开屏后往往立刻跳到下一屏，那一屏若还有同一个词（App 名、标题），就会紧接着点第二下——实测 `com.xiaomi.account` 在 1 秒内被点两次。
- 改为只把 `count` 归零、保留 `lastAt`。实测第二次命中被推迟到 3.7 秒后（冷却 3 秒生效）。

## 0.17.9 - 2026-11-01 · 关键字规则 3 秒冷却

- 关键字规则（`kw:<pkg>`）设 `cooldownMs = 3000`：开屏点掉后进入的新页面上若还有同一个词，不设冷却会连点。

## 0.17.8 - 2026-11-01 · 用户手输关键字免位置闸

- 实测加点：命中词「K50」被位置闸拒掉（`「K50」在中央区域(cx=610,cy=767)`）。位置闸本来是防正文里提到关键字，但**用户手输的词就是他明确要点的东西**，而开屏按钮常在屏幕中央。
- `SkipRule` 加 `allowCenter`，用户词那条设 true；内置通用词保持 false，位置闸照旧。

## 0.17.7 - 2026-11-01 · 关键字入口接回开屏窗口通道 + 内置默认词开关

**恢复**
- 规则页「关键字」卡片回来了：按应用（或所有应用）填命中词 / 排除词，单条 ≤10 字、每类 ≤20 条。
- 新增「启用内置默认词」开关（`EnginePrefs`，默认开）。关掉之后开屏窗口只认用户手输的词；两侧都空则完全不扫。

**接入**
- `keywordScannerFor(pkg)`：内置默认词（开关控制）+ 该 App 的命中词合成一组扫描规则，排除词走 `NodeScanner` 新增的 `excludes` 参数（命中即拒，优先于命中词）。
- **只在开屏窗口内调用**——这是它不会在聊天页、信息流里动手的唯一保证。
- 缓存键 = 词表版本 | 内置开关 | 包名，改词或拨开关后下一次事件就重建，不用重启服务。

**实测**
| 场景 | 结果 |
|---|---|
| 加命中词「K50」+ 内置词开，从桌面进设置 | `HIT「K50」` → 点击 → `verified`（记一次跳过） |
| 关掉内置词，同一页面 | 完全没有扫描日志（无词可用 → 不建扫描器） |
| 重新打开 | 恢复 `scan ... no-match nodes=46` |
| 微信 | `nodes=1` 空树，零命中 |

**版本** 0.17.10 / versionCode 82。

## 0.17.6 - 2026-11-01 · 分层落地：开屏 6 秒窗 + 运行期只认快照规则（实测通过）

**链路为什么一直不通（本轮查清的三处真因，全部实测确认）**
1. **设置被误当桌面拉黑**：`findHomePackages()` 用 `queryIntentActivities(CATEGORY_HOME)`，而 AOSP 的 `com.android.settings.FallbackHome` 也声明了 CATEGORY_HOME，于是整个「设置」进了黑名单，规则在设置里一条都不生效且完全静默。改为 `resolveActivity(MATCH_DEFAULT_ONLY)` 只取默认桌面。
2. **`rootInActiveWindow` 在部分页面为 null**：窗口列表可读（抓快照走的就是这条路），主路径却直接 return。加 `activeWindowRoot(preferredPkg)` 兜底，按事件包名优先匹配。
3. **轻量页不发 WSC**：计算器这类应用启动只发内容变化事件，`lastStateChangeAt` 永远为空 → 开屏窗口打不开。改为非 WSC 事件里也做「切 App」判定（和 `lastShownPkg` 比，桌面/系统界面也算切换）。
4. 另修：从桌面点图标进入时 `freshSwitch` 曾用 `lastFgPkg` 比较，桌面在黑名单里不更新它，导致「切回同一 App」永远判不成，开屏窗口算不出来。改用独立的 `lastShownPkg`（含桌面）。

**分层规则（实测数据）**
- 开屏窗口 = App 真的切到前台那一刻起 6000ms。窗口内：用户规则优先，没命中再跑内置关键字。
- 窗口外：只跑快照生成的用户规则，没有规则一次节点遍历都不做。

| 场景 | 实测日志 |
|---|---|
| 计算器启动 0–3s | `chain ... splash=true` → `scan-none nodes=67`（内置在扫，无命中） |
| 计算器 9s 后点按 | `splash=false` → 无扫描，直接停 |
| 设置 8s 后滑动 | `splash=false` → `HIT「系统个性化」面积6%` → `match-only`（用户规则照常生效） |
| 设置启动 0–3s | 同一份规则在窗口内同样命中 |

**清理**：0.17.1–0.17.5 期间的 DEBUG-TEMP 日志（`ev`/`no-root`/`skip-pkg`/`chain`/`idle`/`scan-none`）全部删除，`scan` 恢复 V 级。

**版本** 0.17.6 / versionCode 78。

## 0.17.5 - 2026-11-01 · 无 WSC 时也判定切 App；窗口 root 兜底按事件包名匹配

- 见 0.17.6 条目第 3、2 条。

## 0.17.4 - 2026-11-01 · 修设置被误当桌面拉黑导致规则静默失效

- 见 0.17.6 条目第 1 条。

## 0.17.3 / 0.17.2 / 0.17.1 - 2026-11-01 · 链路定位的中间版本

- 0.17.1：按「开屏 6 秒窗」分层，恢复 `BuiltinRules`，加 `rootInActiveWindow` 兜底。
- 0.17.2：加链路诊断日志，修「从桌面切回 App 时开屏窗口算不出来」。
- 0.17.3：加 `no-root` / `skip-pkg` / `chain` 卡点日志，据此定位到设置被拉黑。

## 0.17.1 - 2026-11-01 · 开屏 6 秒窗 + 事件诊断（待实测）

**背景**：0.17.0 出厂后在真机上发现规则不触发——设置页有一条「蓝牙·全应用·只匹配」规则，界面显示正常，但引擎既没打 `scan` 也没打 `match`，整条链路安静失效。

**分层（按用户提出的思路）**
- 开屏窗口 = App **从别的 App 切到前台**的那一刻起 `SPLASH_WINDOW_MS = 6000`。用户实测开屏广告 2–5 秒，6 秒留余量；再多会盖住开屏页跳过去之后的主界面。
- 窗口内：用户规则优先，没命中再用内置关键字（`BuiltinRules` 恢复，三条：skip viewId / 多语言「跳过」/ 倒计时正则）。
- 窗口外：只认快照生成的用户规则，没有规则就一条都不扫。
- `lastStateChangeAt[pkg]` 改为**只在真的切到这个 App 时**打点：开屏页跳主界面会再来一个 WSC，若每次都刷新，主界面前 6 秒也会被当成开屏窗口，那正是误点来源。

**修链路（待日志确认）**
- `rootInActiveWindow ?: activeWindowRoot()`：部分 ROM 上 `rootInActiveWindow` 返回 null，而 `getWindows()` 里的窗口 root 可读（抓快照走的正是这条路）。没有这个兜底，规则链路会静默不工作。
- 加 DEBUG-TEMP 日志 `ev type=.. pkg=.. act=.. splash=..`（1 秒一条），定位事件投递与 root 可读性，**定位完成后删除**。

**版本** 0.17.1 / versionCode 73。

## 0.17.0 - 2026-11-01 · 撤掉两条启发式通道，改为只执行自建规则

**起因**：微信聊天窗口里出现误操作。查代码确认两条通道在聊天页都能命中：内置关键字扫描（`跳过/skip` 文本、`skip` viewId、倒计时正则）对任何 App 的任何页面生效，唯一约束是「排除屏幕中央区 + 面积 ≤12% 屏 + 文本长度闸」；弹窗通道 `tryPopupClose` 在任何内容变化后都跑，E3「文本以『关闭』开头且 ≤6 字、横向居中偏下」、E1「贴营销卡片边缘的小控件（含头像）」、E6「居中大图下一个控件」都能落在聊天内容上；`popupWindowCandidates()` 只排除自己和桌面，**输入法窗口也在扫描范围内**。

**改了什么**
1. 删除 `BuiltinRules`（`SkipRule.kt`），`builtinScanner` 与所有调用点一并移除。
2. 删除弹窗通道整块：`tryPopupClose` / `popupWindowCandidates` / `gatePopup` / 弱证据两次确认 / `findPopupCloseTarget` + E1–E7 全部证据与常量。
3. `NodeScanner` 只保留 `findSkipTarget`（用户 node 规则的匹配 + 位置/面积/长度闸），删掉 `findCornerButton`、`popupHit`、`lastPopupDebug` 等死代码；`hasAdHint` 参数一并去掉（没有内置命中，免位置闸的入口不存在了）。
4. 事件入口只收 `WINDOW_STATE_CHANGED` / `WINDOW_CONTENT_CHANGED`；去掉「启动窗口 12 秒内才扫描」的开屏闸——规则是自己建的，任何时候都该生效；没有节点规则就直接返回，一次节点遍历都不做。
5. 核验改成 `findUserTargetInAnyWindow(pkg)`：只扫**属于该 App** 的窗口，且必须拿到按该包名构建的扫描器；没有对应规则时返回 null（不拿别的规则凑数补刀）。
6. 规则页删掉「关键字」整卡（`KeywordStore` 只喂弹窗通道，通道没了就是死配置）；`keywords.json` 与备份/恢复逻辑保留不动，老备份照样能读。
7. 文案：无障碍服务说明、首页状态、页脚改为「只执行你从快照里点选的规则，规则按应用隔离」。

**影响面**
- 没有自建规则的应用（含微信等聊天类）：**不再有任何自动动作**。
- 开屏广告不再被自动识别，只在「该 App 已有规则且命中」时才点。
- 规则仍按 `app` + 可选 `activity` 过滤（`RuleStore.nodeRulesAsScannerRules` / `pathRules` / `pointRules`），跨应用一条都不套用。

**没动的**：`CORNER_TAP_PKGS`（酷安 / 网易邮箱 / e海）冷启动右上角盲点仍在，属用户未要求改动的范围，待确认后再决定是否关闭。

**版本** 0.17.0 / versionCode 72。

## 0.16.24 - 2026-11-01 · 包名彻底拿不到也存截图（unknown + 手动指定）

- 0.16.23 只加了「指定应用」的界面，但抓取侧在 `pkg == null` 时仍然 `snap_no_pkg` 直接返回，等于路还是堵着。
- 改为 `val pkg = otherPkg ?: lastFgPkg ?: UNKNOWN_PKG`，`UNKNOWN_PKG = "unknown"`；候选窗口为空的分支也直接走 `captureScreenshotOnly(attempt, fg ?: UNKNOWN_PKG)`。
- 于是货拉拉这种「屏蔽无障碍 + 不发事件」的应用：抓 → 存截图（pkg=unknown）→ 详情页点「目标应用」选货拉拉 → 长按截图取点 → 坐标规则落到正确 App。
- 版本 0.16.24 / versionCode 71。

## 0.16.23 - 2026-11-01 · 降级快照让用户指定目标应用

**日志确认**（0.16.22，Redmi / Android 15）
```
capture attempt=3 candidates=1 pkg=null otherPkg=null
```
- 货拉拉前台时 `captureCandidates()` 只有 1 个窗口（能拿到 root 的只剩我们自己的），`rootInActiveWindow`、`event.packageName`、`lastFgPkg` **全是 null**。
- 结论：这个 App 不光是裁掉节点树，连无障碍事件和活动窗口都不给。任何无障碍 API 都拿不到它的包名。

**改了什么**
1. `SnapshotStore.setPkg(dir, pkg)`：把用户指定的包名写回 `meta.json`。
2. 快照详情页在「节点数为 0」时显示一行「目标应用：xxx（点这里改）」，点击列出有桌面图标的已安装应用，选完立即写回并刷新标题。
3. 规则生成用的 `meta.pkg` 随之更新，坐标规则能落到正确的 App 上。
- 版本 0.16.23 / versionCode 70。

**为什么这样**
- 坐标规则本来就不依赖控件树（长按截图取点 → dpX/dpY），唯一缺的是「这条规则属于哪个 App」。让用户点一次比自己猜可靠。

## 0.16.22 - 2026-11-01 · 点击与抓取时补前台包名

- `bubbleClicked()` 与 `captureNow()` 开头各补一次 `rootInActiveWindow?.packageName` 写进 `lastFgPkg`。
- 实测对货拉拉无效（root 也是 null），但路径保留——对「事件不发、窗口还在」的应用有用。
- 版本 0.16.22 / versionCode 69。

## 0.16.21 - 2026-11-01 · 一个窗口都拿不到时也要能存截图

- 0.16.20 在货拉拉上仍然存不下快照：`captureCandidates()` 为空（货拉拉禁无障碍、自己的悬浮钮又被 hide 掉了），代码直接跳到 `snap_failed`。
- 改为：候选为空且 `lastFgPkg` 有值 → 走 `captureScreenshotOnly(attempt, lastFgPkg)`。只要知道前台是谁，纯截图就能存。
- 抓取链路加三行 `Log.i`（candidates 数 / pkg / 节点数），Redmi 上 logcat 可读，以后不用靠 Toast 猜。
- 版本 0.16.21 / versionCode 68。

## 0.16.20 - 2026-11-01 · 降级快照的包名改为「非自己 + 前台包」

**现象**（0.16.19 实测）
- 货拉拉前台点抓，快照显示 `com.noteatoranges.skipad · 0 节点`——把自己当成了目标 App。

**原因**
- 货拉拉禁了无障碍遍历，它的窗口 root 全是 null，`captureCandidates()` 里只剩我们自己的悬浮钮窗口。
- 旧逻辑 `val pkg = candidates.first()...` 直接取了这个自己——因为按 `self` 排序后它确实排第一（只有它一个）。
- 另一条：`windowRoots` 为空时会把 `candidates.first()`（自己的根）塞进去当兜底，等于把 SkipAd 界面当成目标应用存下来。

**改了什么**
1. 包名改为「候选里第一个不属于自己的包」→ 其次 `lastFgPkg`；两者都为空才提示 `snap_no_pkg`。
2. `windowRoots` 为空时不再塞自己的根，直接走 `captureScreenshotOnly(attempt, pkg)`。
3. `lastFgPkg` 补两条来源：非 WSC 事件也记录 `event.packageName`；`onServiceConnected` 时用 `rootInActiveWindow` 初始化一次（服务重启后不用等下次切页）。
- 版本 0.16.20 / versionCode 67。

## 0.16.19 - 2026-11-01 · 修降级快照存成 unknown

- 0.16.18 真机验证：Toast 正确、快照确实生成，但列表里显示 `unknown · 0 节点`。
- 原因：`captureScreenshotOnly` 里自己又读了一次 `lastFgPkg`（null），把调用方已经算好的包名扔了。`SnapshotStore` 的 meta.pkg 就是规则的 `app` 字段——存成 unknown 的规则不会在任何应用生效，等于白抓。
- 改为把 `pkg` 作为参数传进去，`captureScreenshotOnly(attempt, pkg)`。
- 版本 0.16.19 / versionCode 66。

## 0.16.18 - 2026-11-01 · 找到真正的限制：货拉拉自己禁用了无障碍遍历

**证据链（Redmi / Android 15）**
- 0.16.17 装上后在货拉拉首页点悬浮钮，Toast「这个页面几乎读不到控件」。
- 关键对照：**关掉 SkipAd 的无障碍服务后，`uiautomator dump` 照样报 `null root node returned by UiTestAutomationBridge`**。系统级的无障碍自动化都读不到，说明是货拉拉企业版在主界面禁用了无障碍遍历（`importantForAccessibility` / 无障碍节点被裁掉），不是 SkipAd 取错窗口。
- 也就是说：这个 App 的主界面，任何无障碍工具（TalkBack、uiautomator、GKD、李跳跳）都读不到控件。用户截图的弹窗是独立 PopupWindow，能不能读要看它自己的设置。

**改了什么**
- `captureNow` 在重试仍拿不到树时，不再直接报错，走 `captureScreenshotOnly()`：**只存截图**（结构照旧，节点列表为空），Toast 说明「这个应用禁止读取控件，已只保存截图——点开快照长按取点可建坐标规则」。
- 坐标规则本来就不依赖控件树：`ScreenshotOverlayView` 在节点为空时仍可长按取点，`askLongPressPoint` 按截图尺寸换算 dp，生成 `dpX/dpY` 规则；执行侧 `resolvePoint` 用真实屏幕尺寸还原。
- 版本 0.16.18 / versionCode 65。

**影响面**
- 无障碍被禁的应用，现在也能通过「抓图 → 长按取点 → 坐标规则」这条路过；不需要树。
- 正常应用仍走原路径（截图 + 完整节点树）。

**结论（给用户的）**
- 货拉拉主界面抓不到控件是 App 侧限制，任何无障碍工具都一样；弹窗广告场景会单独验证。

## 0.16.17 - 2026-11-01 · 抓取失败的真正原因：活动窗口是个空壳弹窗

**怎么查到的（Redmi 测试机，货拉拉首页）**
- 0.16.16 装上后照旧点悬浮钮，连拍两张截图：第 2 张捕到 Toast「这个页面没抓到内容，换个页面再试」。
- 即 `nodes.size < 3`。窗口不是没有，是**选错了窗口**。

**根因**
- `rootInActiveWindow` 在货拉拉首页指向一个空白 tooltip 弹窗（PopupWindow），它的 root 有效但几乎没有子节点。
- 旧逻辑只认这一个根：`windowRoots` 只收 `root.packageName == pkg` 的窗口，主窗口的 root 在这一帧拿不到，于是一棵空树都凑不满 3 个节点。
- 0.16.16 那句「包名为空静默返回」是另一条并存的死路（已修），但不是这一例的主因。

**改了什么**
1. `pickCaptureRoot` 换成 `captureCandidates()`：返回**候选窗口列表**，按「别的 App 优先 → 面积大的优先」排序。窗口面积用 `getBoundsInScreen` 算，主窗口面积远大于 tooltip。
2. `captureNow` 按候选顺序收集同包窗口（含 `packageName` 为 null 的），最多 4 个，节点合并；空壳弹窗排在后面，主窗口一定能进来。
3. `nodes.size < 3` 也纳入重试：第一次可能只抓到空壳，320ms 后主窗口的树就绪。
4. 「几乎读不到控件」单独给文案 `snap_too_few`，不再复用硬编码字符串。
- 版本 0.16.17 / versionCode 64。

**踩坑记录**
- 光看 Toast 文案会误判：`snap_failed`（没有窗口）和 `too_few`（有窗口没节点）是两回事，必须在代码里分开。
- Android 17 那台读不到 logcat，只能靠 Toast 截图定位——所以每条失败分支都必须有自己的文案。

## 0.16.16 - 2026-11-01 · 抓取失败的真凶：包名为空时静默返回

**真机复现（M098FE / Android 17）**
- 货拉拉弹出 PopupWindow 广告时点悬浮钮：圆钮正常隐藏（说明点击到位），但既没有快照、也没有提示，外部 diag 目录也没生成。
- 没有提示 = 没走到 `snap_failed`；没生成 diag = 没走到重试失败分支。那就只剩一条路：`val pkg = root.packageName?.toString() ?: return` —— 包名读不到，直接静默退出。

**根因**
- PopupWindow 的 `AccessibilityNodeInfo` 经常没有 `packageName`。0.16.15 的 `pickCaptureRoot` 还会把这类节点当"不可用"过滤掉，于是要么落到 `snap_failed`（0.16.12 用户看到的那句），要么拿到 root 后又被 `?: return` 吞掉。

**改了什么**
1. `pickCaptureRoot` 不再丢弃 `packageName` 为 null 的窗口，先收进候选，由调用方用「最后记录的前台包」补。
2. `captureNow` 的包名改为 `root.packageName ?: lastFgPkg`，两个都拿不到才提示 `snap_no_pkg`，不再静默返回。
3. 截图失败（`takeScreenshot` 的 onFailure）补上提示 `snap_shot_failed` 并恢复悬浮钮——原来只写日志，用户以为点了没反应。
4. `TakeScreenshotCallback` 改成 inner class 以便弹 Toast。
- 版本 0.16.16 / versionCode 63。

**教训**
- 抓取链路上任何 `?: return` 都必须带提示。静默返回在无 logcat 的 ROM 上等于黑盒。

## 0.16.15 - 2026-11-01 · 修「手动抓取失败：没找到可抓取的应用窗口」

**现场**
- 新设备（M098FE / Android 17 / HyperOS）在货拉拉弹窗广告上点悬浮钮，Toast「快照失败：没找到可抓取的应用窗口」。当时版本 0.16.12。
- 那台设备上 `dumpsys accessibility` 里能看到 1 个 TYPE_APPLICATION 窗口，说明系统侧窗口正常；release 包读不到 logcat（ROM 关了），只能靠推理 + 事后落盘。

**根因**
- 旧逻辑是「一次性判断」：`rootInActiveWindow` 为 null 或 systemui 时，去 `windows` 里找带 root 的非系统窗口，找不到就立刻报错。
- 而点悬浮钮会先 `CaptureBubble.hide()`：圆钮移除后窗口在重排，这一瞬间 `rootInActiveWindow` 和 `window.getRoot()` 都可能是 null。250ms 的等待在部分 ROM 上不够，于是"明明有窗口却报没有"。

**改了什么**
1. `captureNow` 拆出 `pickCaptureRoot()`，失败后每 320ms 重试一次，最多 3 次（总等待不到 1 秒），全部失败才提示。
2. `pickCaptureRoot` 统一取窗口：先活动窗口，再按 `isActive` 排序遍历 `windows`；优先别的 App，只剩自己时才抓自己（原来会抓到 SkipAd 自己的界面）。
3. 点悬浮钮到发广播的等待 250ms → 350ms。
4. 彻底失败时把现场写进 `Android/data/…/files/diag/snapfail_<ts>.txt`（窗口数、每个窗口的 type/包名/root 是否为空/边界）。release 包读不到 logcat 时，这是唯一能事后查的证据，adb 可直接拉。
5. 失败文案改为「读不到当前页面的控件，稍等一秒再点一次」——原文案把瞬时问题说成了"没有窗口"，误导排查方向。

**影响面**
- 抓取链路改动，不影响自动跳过。规则、快照、统计数据不受影响。

## 0.16.13 - 2026-11-01 · 换应用图标

**改了什么**
- 前景换成用户提供的插画（`G:\logo.png`，432×432，透明底）。裁掉原图四周空白（内容位于 104,158–330,430），按自适应图标规范放到 108dp 画布的中间，人物高度占 68/108、水平居中，输出 mdpi/hdpi/xhdpi/xxhdpi/xxxhdpi 五套 `mipmap-*/ic_launcher_foreground.png`。
- 底色由品牌绿 `#16A34A` 改为雾蓝 `#DCE8F3`（`colors.xml` 的 `launcher_bg`）。三色对比过：白底会让插画的白色上衣消失，深藏青底会让深色头发糊掉，雾蓝底两条轮廓都在。
- `mipmap-anydpi-v26/ic_launcher.xml` 与 `ic_launcher_round.xml` 的前景从 `@drawable/ic_launcher_foreground` 改指向 `@mipmap/ic_launcher_foreground`；旧的双三角矢量前景文件删除。

**验证**
- 圆角方形与圆形两种遮罩各出一张预览：面部、发型、白上衣、蓝背带裤全部完整，只有身体下沿轻微被裁，不影响辨识。
- 真机覆盖安装后桌面图标、应用信息页、最近任务三处显示正常。

**影响面**
- 只动资源，无代码逻辑改动；规则、关键字、快照、统计均不受影响，覆盖安装即可。

## 0.16.12 - 2026-11-01 · 收尾清理

- 快照详情切换时清掉上一次的长按十字标记（原来换一份快照，旧落点会留在新图上）。
- 规则页点悬浮钮时，若无障碍服务没连上，明确提示「无障碍服务未连接，抓不到快照」，不再静默无反应。
- 主界面加载统计时不再顺带算 PSS 与数据库体积（这两个值只给维护页用，算完也没展示）。
- 版本 0.16.12 / versionCode 59。

## 0.16.11 - 2026-11-01 · 快照尺寸与坐标空间对齐（真机实测出来的一串偏位）

**怎么发现的**
- 0.16.10 修完缩放后真机抓快照验证，框仍然「顶部基本吻合、越往下越偏下」。导出备份解开看数据，一眼就明白：`meta.json` 记的是 `screenW=1220, screenH=2453`，而节点根节点 `b=2712`、截图也是 1220×2712。
- 2453 是 `resources.displayMetrics.heightPixels`（不含导航栏的应用可用高度），截图是整屏。拿它当纵向基准，比例差 2712/2453 = 1.106，越靠下的控件偏得越多。

**改了什么**
1. `captureNow` 的截图回调改为读 `ScreenshotResult.hardwareBuffer` 的宽高（必须在 `close()` 之前读），`SnapshotStore.save` 记这套尺寸。无截图分支（API < 30）改用 `realScreenPx()`。
2. 新增 `realScreenPx()`（`currentWindowMetrics.bounds`，低版本 `getRealMetrics`），服务与快照页各一份。
3. `ScreenshotOverlayView.setContent` 取 `max(meta, 节点包围盒)`：旧快照的 meta 是错的，靠节点坐标兜住，不用重抓也能对齐。
4. **坐标规则的落点也一起修了**：`resolvePoint` 的 dp 点与屏幕比例原本用 `displayMetrics` 算，而生成侧按截图/真实屏幕算，两边差 259px（≈94dp）。现在生成与回放统一走 `realScreenPx()`。这条影响所有已存的坐标规则——旧规则在 y 方向会相对过去上移约 9% 屏高，是真机重新标一遍更稳。
5. 长按取点改用 `overlay.contentW/H`（已校准的截图尺寸），不再读 meta。

**踩坑记录**
- `HardwareBuffer.close()` 后再读宽高不保证有效，必须在 close 前取。
- `displayMetrics` ≠ 屏幕像素。凡是与 `dispatchGesture` 坐标、全屏截图相关的换算都必须用 `currentWindowMetrics`。
- 备份 zip 里不含 `screen.png`，靠 `tree.json` + `meta.json` 复现问题足够——这次就是靠导出的备份定位的。

## 0.16.10 - 2026-11-01 · 去掉关于页 + 全项目复查修一批缺陷

**改了什么（用户要求）**
- 删掉「关于」Tab 整页，底栏从三格变两格（首页 / 设置）。关于页里的隐私红线、开发路线、开源信息一并删除，`tab_about` / `section_about*` / `about_*` 八条文案从 `strings.xml` 清掉。
- 设置页「通用」卡片里新增一行「版本」，右侧显示 `v0.16.10`。这是关于页里唯一长期有用的信息，其余属于一次性说明。

**改了什么（复查发现的缺陷）**
1. **快照叠层的控件框整体偏 2 倍**（真 bug，0.8.0 起就有）。`screen.png` 按 `inSampleSize = 2` 解码，位图只有屏幕的一半大，而节点矩形是全屏像素；缩放基准取 `width / bmp.width` 等于放大 2 倍。后果：截图上的绿框位置与真实控件错位，点框选中错控件，长按取点算出的 dp 也偏一倍——这正是「dp 取点没验证过」的根因。改为按 `meta.screenW/H`（抓取时屏幕像素）算缩放，`ScreenshotOverlayView.setContent` 增加两个参数，`scaleToView()` 不再依赖绘制顺序。
2. **清空统计会把保活日志一起清掉**。`MaintenanceActivity` 里调了 `StatsStore.clear()`，而它清的是保活流水；界面上却写着「保活日志不受影响」。删掉这行调用。
3. **备份恢复的路径穿越**。zip 条目名 `snapshots/../../x/meta.json` 会被 `File(snapRoot, "../../x")` 写到 filesDir 之外。现在目录名含 `/`、`\`、`..` 一律丢弃。
4. **用户规则跨应用生效**。`findTargetInAnyWindow` 遍历所有窗口却只用当前前台包构建的 `userScanner`，A 应用的规则会被套到 B 应用窗口的控件上。新增 `userScannerPkg`，包名不符时只用内置规则。
5. **快照没记到页面名时规则静默变成全 App 生效**。生成规则的确认框原来写「只在「本页面」生效」，但 `activity` 为空时实际是全应用。现在改成明确警示并建议重抓快照。
6. `findTargetInAnyWindow` 的 `windows` 加空值保护（平台类型，服务刚起来可能为 null）。
7. 诊断树 `dumpTree` 的保留策略从按文件名改成按修改时间——文件名有三种前缀，按名字排序会让某一类被整批删掉。
8. 换页面时清 `adHintCache`（按窗口 id 记的广告标识缓存，换页后无意义）。
- 版本 0.16.10 / versionCode 57。

**影响面**
- 快照点选、长按取点两条路径的坐标从此与屏幕一致；已有快照不需要重抓（meta 里本来就存了 screenW/H），旧快照若 `screenW=0` 会退回位图尺寸（仍然偏，但不会崩）。
- 升级不需要卸载：签名不变。规则、关键字、快照、统计全部保留。

## 0.16.9 - 2026-11-01 · 运行态判断改用服务实例

**根因（0.16.6 的修复没修干净）**
- 0.16.6 把标识格式统一了，但 `isRunningNow` 仍然只查 `AccessibilityManager.getEnabledAccessibilityServiceList(FEEDBACK_ALL_MASK)`。HyperOS 上实测：`dumpsys accessibility` 显示服务已绑定，主界面却仍显示「⚠ 设置里已开启，但服务没连上（上次连上 1 分钟前）」——那份列表里查不到本服务。
- 后果是主界面状态长期显示错误，回前台自动恢复也会每 30 秒触发一次无谓的 `checkAndRecover`。

**改了什么**
- `isRunningNow` 先看同进程的 `SkipAccessibilityService.instance`（`@Volatile`，服务连上时赋值、onDestroy 清空）。这是最直接的证据，不依赖任何系统列表。列表查询保留为兜底，只覆盖「服务刚起来、实例还没赋值」那一瞬间。
- 版本 0.16.9 / versionCode 56。

## 0.16.8 - 2026-11-01 · 自启动说明去掉写死的「荣耀」

**改了什么**
- `autostart_hint` 原文写死「自启动（荣耀）：系统不提供开关直达，下面按钮进手机管家……」，在小米/OPPO/vivo 上都是误导。改成通用描述并点名各家叫法：小米叫自启动、OPPO 叫自动启动、vivo 叫后台启动。
- 版本 0.16.8 / versionCode 55。

**实测补充（0.16.7，Redmi / HyperOS）**
- 「去自启动管理」直达 `com.miui.securitycenter/com.miui.permcenter.autostart.AutoStartManagementActivity`，页面标题「自启动管理」，SkipAd 出现在「允许自启动」列表里——小米 Intent 命中。
- `am force-stop` 后 HyperOS 会把 `enabled_accessibility_services` 清成 null（不是「配置在但没连上」），所以强停场景下主界面显示「未开启」是对的，走的也是「打开一次 App 恢复」这条既定路径。

## 0.16.7 - 2026-11-01 · 维护页功能小字 + 自启动覆盖小米/OPPO/vivo + 断线感知

**改了什么**
- 设置页「数据与维护」的副标题从「内存占用 · 清理缓存 · 清空统计」改成「内存占用 · 清理缓存 · 清空统计 · 备份规则」——这一行是用户唯一能一眼看到该页有什么的地方，原来漏了备份。
- **自启动跳转补齐厂商**（`openAutostartSettings`）。原来只有荣耀/华为的两三个 Intent，小米、OPPO、vivo 全都退化成跳应用详情页。现在按「本机最可能先命中」的顺序排：小米 `com.miui.securitycenter/com.miui.permcenter.autostart.AutoStartManagementActivity` + `miui.intent.action.OP_AUTO_START`；OPPO/一加 `com.coloros.safecenter`（两个 Activity）、`com.oppo.safe`、`com.oneplus.security`；vivo/iQOO `com.vivo.permissionmanager`、`com.iqoo.secure`（两个 Activity）；荣耀/华为保持原样；三星 `com.samsung.android.lool`。全部失败时给一句提示再退应用详情。
- **断线感知**：
  - `KeepAlive.markConnected` 在服务连上时记时间戳（进程被杀时没有任何回调可写，只能反过来记「最后活着的时刻」）。
  - 主界面三态的第二态带上分钟数：「⚠ 设置里已开启，但服务没连上（上次连上 %1$d 分钟前）」。
  - 回前台自动尝试恢复（`autoRecoverIfDropped`）：配置态开着但运行态没连上就立刻跑一次 `checkAndRecover`，30 秒内不重复触发。原来只能等 15 分钟的周期 Job 或手动点自检。
- 版本 0.16.7 / versionCode 54。

**为什么**
- 用户要求：维护页小字加上备份；保活补 OPPO、vivo；断线感知继续完善。

## 0.16.6 - 2026-11-01 · 修「设置里开着但自检说掉线」+ 状态三态

**根因**
- `KeepAlive.isRunningNow` 拿 `AccessibilityServiceInfo.id` 和 `ComponentName.flattenToString()` 直接比字符串。前者用的是 `flattenToShortString()`，同包名的类会被缩写成 `com.noteatoranges.skipad/.SkipAccessibilityService`；后者给的是完整类名 `com.noteatoranges.skipad/com.noteatoranges.skipad.SkipAccessibilityService`。两者永远不相等 → `isRunningNow` 恒为 false。
- 后果链：主界面用 `isEnabledInSettings`（配置态）显示「✓ 已开启」，自检用运行态判断 → 必然走「掉线」分支 → 没授权静默复活就提示「未授权静默复活」。用户去系统设置一看，无障碍明明是开的，于是对不上。
- 更隐性的代价：静默复活模式（有 adb 授权）下，每次自检都会判定「掉线」并走两段式写入，等于把服务重启一遍。

**改了什么**
- 新增 `sameService(raw, ComponentName)`：把标识反解析成 `ComponentName` 再比包名与类名，短名/全名都能对上。`isEnabledInSettings` / `isRunningNow` / `tryReEnable` / 异常补偿四处统一改用它。
- `checkAndRecover` 的失败分支分两种文案：配置态还开着 → `ka_result_not_bound`「系统设置里显示已开启，但服务实例没绑上——把无障碍开关关开一次，或稍等几秒再自检」；配置态也关了 → 原来的 `ka_result_notified`。
- 主界面状态改三态：运行中 → `status_on`；设置里开着但没连上 → 新增 `status_not_bound`；未开启 → `status_off`。
- 版本 0.16.6 / versionCode 53。

**为什么**
- 用户报告「点立即自检提示未授权静默复活，但系统设置里无障碍是开启状态」。

## 0.16.5 - 2026-11-01 · 去重提前到 dumpTree 之前 + 扫描耗时实测

**改了什么**
- 把「这个位置本轮已点过」的判断从 `clickNodeOnce` 内部提前到主流程与弹窗通道里、`dumpTree` 之前（新增 `rectKeyOf`）。0.16.4 的去重虽然行为正确，但每来一个后续事件都会重写一份 300 节点的诊断树，并且走进 `action-fail` 分支把日志写成「点击失败」——实际只是重复位置被拦下。
- 版本 0.16.5 / versionCode 52。

**为什么**
- 0.16.4 真机验证时观察到连续 `click-dup` + `action-fail` 成对出现，日志语义错了，而且 `dumpTree` 会写 `files/diag` 文件，每个事件一份。

**实测数据（0.16.4，微博首页）**
- 97 节点：277ms（首次，属性缓存冷）
- 802 节点 ABORT：28ms
- 264 节点：72ms
- 稳态 28–72ms，远低于 `TRAVERSE_TIMEOUT_MS = 400ms` 上限；`CONTENT_THROTTLE_MS = 900ms` 下占用 3%–8%。**结论：不做「每 App 事件次数预算」**，数据不支持这个优化。
- 去重实测：`match「发现」→ click-dup 61|303|91|320 → action-fail`，确认键值生成与拦截生效。

## 0.16.4 - 2026-11-01 · Activity 类名过滤 + 节点点击去重 + 扫描耗时日志

**改了什么**
- **Activity 类名过滤系统控件**（`isSystemUiClass`）。WSC 事件的 `className` 不一定是 Activity：弹浮层、列表刷新时可能是 `android.widget.PopupWindow`、`androidx.recyclerview.widget.RecyclerView`。以前直接记进 `lastActivityClass`，`activityMatches` 按类名后缀比对，导致「页面限定」的规则一直失配（漏跳）。现在只接受非 `android.*` / `androidx.*` / `com.android.internal.*` 的类名，且空串不覆盖已有值。用前缀判断而不是 `Class.forName` 反射：跨进程加载不到对方的类，反射只会抛异常还慢。参考 GuoXiCheng/SKIP 的 `getActivityName`。
- **节点点击按矩形去重**（`clickNodeOnce`）。`gate` 的冷却是按「规则」记账，两条不同规则（内置 + 用户自建、开屏通道 + 弹窗通道）命中同一控件时会各点一次，第二下落在已跳转的页面上就是误点。现在按节点实际矩形分 8px 桶做键，同页面内已点过就不再点；只在点击真正成功后才记账（失败允许重试）；换页面时清空。参考 SKIP 的 `clickedRect`。坐标规则的重试是故意连点，不走这条路。
- **扫描耗时写进日志**：`scan $pkg 37ms: ...`。用来决定要不要给「每 App 事件次数」加预算——上限是 `TRAVERSE_TIMEOUT_MS=400ms`，不看实测数字就是拍脑袋。
- 版本 0.16.4 / versionCode 51。

**为什么**
- 用户要求检查 GuoXiCheng/SKIP 是否有可借鉴处。核对后确认两处是真实缺陷（Activity 类名未过滤、节点矩形未去重），一处需要先测再定（事件次数预算）。

**影响面/备注**
- 未采纳：云端规则下发、MediaProjection 录屏采集、精确矩形 ±1px 规则（跨机型不可迁移）、音量键触发采集（已有悬浮窗抓取）。
- 节点树用 `parentId`/`nodeId` 而非路径字符串更健壮（中间节点取不到时路径会错位），但要改 `tree.json` 格式并影响已有快照，未在本轮做。

## 0.16.3 - 2026-11-01 · 关键字的相对长度闸 + 分隔符归一化 + 坐标重试

**改了什么**
- **文本长度闸从绝对值改成相对值**（`NodeScanner.allowedLen`）。原来是 `maxTextLength = 24` 的绝对上限，对「跳过」这种两字词等于放进一整句广告语——正文里提到"跳过"的句子也能过闸。现在改成 `min(24, 命中短语长度 + 8)`：命中「跳过」只允许 10 字，「跳过广告，进入APP」（9 字）通过，「跳过广告可以领取新人红包」（12 字）拦下。viewId 与正则命中没有确定短语，仍走绝对上限。
- **分隔符归一化**（`NodeScanner.normalizeForMatch`）。匹配前去掉空白、零宽字符、全角空格、中点、常见括号与竖线：「跳 过」「[跳过]」「跳·过」「跳\n过」现在都能命中，之前一个都匹配不上，是纯漏跳。弹窗通道的 E3/E4/E5/E7 四条证据也一起走归一化。
- **坐标规则重试 4 拍**（`SkipAccessibilityService.schedulePointTaps`）。原来是 `delayMs` 与 `delayMs+1000` 两次；现在 0/600/1200/1800 四拍。原因是开屏出现时界面还没就绪，第一下常落在入场动画上，落空后再没有机会。闸门只在第一拍记一次账，后三拍是同一轮重试，不被冷却挡掉。
- **盲点时间盒**：坐标规则在窗口出现超过 8 秒后不再执行（`POINT_MAX_WINDOW_AGE_MS`）。按坐标点是没有文本证据的盲点，窗口存活太久说明早不是开屏了，这时点下去是拿用户的操作界面赌运气。只作用于坐标规则，文字/控件匹配的规则有自己的形状闸。
- 版本 0.16.3 / versionCode 50。

**为什么**
- 用户要求重看 GKD 与 Android-Touch-Helper，取长补短。核对了这两个项目的实际实现（`SkipAdRules.java` 的 `KEYWORD_MAX_EXTRA_LENGTH`、`normalizeSeparators`、`findCompositeKeyword`、`PACKAGE_POSITION_CLICK_RETRY`），挑出四条改动成本低、收益直接的落地。

**影响面/备注**
- 相对闸用离线脚本验证（`check_len_gate.py`，复刻同一套规则）：`跳过`/`跳过 5s`/`跳 过`/`[跳过]`/`跳·过`/`跳\n过`/`Skip 3s`/`跳过广告，进入APP` 全部 hit；`跳过广告可以领取新人红包`（12 字）、`跳过广告并进入主界面浏览更多精彩内容`（18 字）被拒。
- 未采纳的两条：兄弟节点拼接关键字（要改 `collectSnaps` 的树遍历，单独一轮）、扫描背压队列（现有间隔节流够用）。
- 未采纳：无障碍披露确认（不上架应用商店，无政策要求）。

## 0.16.2 - 2026-11-01 · 权限全量审计 + 改出 release 包 + 推 tag 自动发 Release

**改了什么**
- 权限全量审计（以 `dumpsys package` 的 requested/install/runtime 三段为准，不看源码猜）：实际生效就 5 个，没有第三方库偷偷合并进来的（无 WAKE_LOCK / FOREGROUND_SERVICE / INTERNET）。逐个核对调用点，全部在用，删不掉：

  | 权限 | 实际用途 | 去掉的后果 |
  |---|---|---|
  | `RECEIVE_BOOT_COMPLETED` | `keepalive/BootReceiver.kt:18` 开机 / 覆盖安装后立刻尝试复活 | 开机后要等一个 Job 周期（15 分钟）才恢复，升级完无障碍被系统关掉也不会自动拉回 |
  | `SYSTEM_ALERT_WINDOW` | `util/CaptureBubble.kt:60,87` + `ui/RulesActivity.kt:56-65` 抓取悬浮窗 | 只能下拉通知栏抓快照，广告出现时来不及点 |
  | `POST_NOTIFICATIONS` | `keepalive/KeepAlive.kt:208` 掉线提醒、`SkipAccessibilityService.kt:818` 抓取完成提示 | 掉线不提醒，静默失效 |
  | `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | `ui/KeepAliveSettingsActivity.kt:68,91` 一键申请电池白名单 | 只能手动进系统设置翻 |
  | `WRITE_SECURE_SETTINGS` | `keepalive/KeepAlive.kt:123-140` 静默复活写回无障碍开关 | 静默模式失效（该权限 signature 级，普通安装拿不到，必须电脑 adb 手动给） |

  同时确认没有的：`INTERNET` / `ACCESS_NETWORK_STATE` / 存储读写（备份走 SAF + 应用私有目录）/ `QUERY_ALL_PACKAGES`（`<queries>` 只声明 LAUNCHER 与 HOME 两类 intent）/ `REQUEST_INSTALL_PACKAGES`。
- **CI 出包从 `assembleDebug` 改为 `assembleRelease`**。以前装到手机上的是 debug 包，`android:debuggable=true`（`dumpsys package` 里 `flags=[ DEBUGGABLE … ]`，`run-as` 直接能进），拿到手机的人可读私有数据、attach 调试器改内存。对一个常驻无障碍服务的 App 这不能留。签名仍是同一个 ci keystore，覆盖安装不受影响。
- 工作流加「已签名 + 非 debuggable」硬校验：`apksigner verify --print-certs` 输出 SHA-256（原来带 `|| true`，等于没校验）；`KEYSTORE_B64` 缺失直接失败；`aapt2 dump badging` 里出现 `application-debuggable` 直接失败。
- Release 步骤补 `name` / `prerelease: false`，`draft: false` 保持。推 `v*` tag 即自动发 Release，APK 匿名可下。
- 版本 0.16.2 / versionCode 49。

**为什么**
- 用户要求「把 App 内所有权限检查一遍，确保不需要的全部禁用」+「每次推 tag 都用 CI 自动发 Release，APK 可直接匿名下载」。审计结论是没有冗余权限，但发现出的是 debuggable 包，属于比多余权限更实际的口子。

**影响面/备注**
- 换成 release 包后 `run-as` 不可用，读 `rules.json` 要改用 App 内的备份导出（0.15.0 已有）。
- 不混淆（`minifyEnabled false`），崩溃栈仍可读。
- 该 App 至今 Release 停在 v0.10.1，0.11–0.16 都没打 tag，所以「手动下载更新」此前拿不到最新版；本轮补 `v0.16.2` tag。

## 0.16.1 - 2026-11-01 · 备份导入的容错与认人

**改了什么**
- `RuleStore.read()` / `KeywordStore.read()` 改成逐条解析（`parseOne` + `parseAll`）。以前 `getString("id")` / `getString("app")` / `getString("kind")` 是必填，**一条残缺就把整份读成空列表**，界面上看着像规则全没了；更糟的是此时随手点一下开关或删除，`write(context, read().filter{…})` 会把空列表写回磁盘，原数据真丢。现在缺 app / kind 的单条丢弃并计数（不知道作用域，留着反而会变成全局规则），缺 id 的补 `legacy-<位置>-<createdAt>` 稳定 id，其余照常加载。
- `RuleStore.importFrom` / `KeywordStore.importFrom` 改成「解析成对象 → 规范化 write → 返回真实可用条数」。原来是整份合法 JSON 数组就原样写回，残缺条目能骗过校验：提示恢复 5 条，实读 0 条。
- `Backup.restore` 真读 `manifest.json` 的 `app` / `version`。原来只判断文件是否存在，任何带 manifest.json 的 zip 都能过闸；现在 app 写了但不是 SkipAd 直接拒。三块数据各自 `runCatching`，某块坏了不连累另外两块（原来一处抛错整份恢复归零）。
- `RuleStore.write` / `KeywordStore.write` 改原子写（先写 `.tmp` 再 rename）。直接 `writeText` 若中途被杀会留下半截 JSON，那份文件连合法数组都不是。
- `SnapshotStore.loadNodes` / `loadMeta` 同样改 opt 取值 + 逐条兜；缺 `pkg` 时从目录名 `<ts>_<pkg>` 兜底。
- 恢复结果从 Toast 改成对话框，把「跳过 N 条」「哪一块文件损坏」「备份来源版本」都写清楚。
- 版本 0.16.1 / versionCode 48。

**为什么**
- 用户问「导入没做版本兼容处理是否需要现在完善」。核查结论：加字段那类兼容本来就有（读取全部走 `optXxx`，缺字段走默认值），不需要另立版本号；真正的坑是坏条目连带整份归零、以及 manifest 闸门形同虚设。

**影响面/备注**
- 真机实测（Redmi 22081212C / Android 15 / 0.16.1）：
  - 5 条规则（1 条缺 app、1 条缺 kind、1 条缺 id、1 条正常、1 条非对象）→ 规则页显示 3 条、不崩；改动作后文件被规范化写回，坏条目被清掉，缺 id 补成 `legacy-4-1761954700000`。
  - `bad-mixed.zip` 导入 → 「规则 2 条、关键字 2 条、快照 0 份 / 规则跳过 3 条 / 关键字跳过 1 条 / 来自 0.12.0」，落盘 JSON 规范。
  - `foreign.zip`（manifest app=OtherApp）→ 「恢复失败：不是可识别的备份」，原规则未被覆盖。
  - `broken-json.zip`（规则文件截断）→ 「规则文件不是合法 JSON，原有规则未被改动」，原 2 条规则完好。
- 未验证：规则页「删除」按钮用 adb 点不动（`clickable=true`、bounds 正确，`input tap` / 同点 swipe / `input touchscreen tap` 三种都无响应，也无确认框弹出），判断是该 TextView 在 row 里的触摸区域问题，早于本次改动就存在；`write` 写路径已由「改动作」实测覆盖。
- 测试数据已清理：`rules.json` / `keywords.json` 还原为 `[]`，`backup/` 下测试期间生成的 zip 全部删除。

## 0.16.0 - 2026-11-01 · 备份恢复（导入）

**改了什么**
- 「数据与维护 → 备份与导出」新增 **从备份恢复**（系统文件选择器，SAF 选 zip，不申请存储权限）与 **恢复最近一次备份**（直接吃 backup 目录里最新那份，省得每次翻文件）。
- `Backup.restore()`：读 zip 里的 `rules.json` / `keywords.json` / `snapshots/**/{meta,tree}.json`。
  - 备份里**没有**的那类数据不动（不会因为旧备份把现在的关键字清空）；
  - 快照按目录名合并，不删已有（目录名带时间戳，重名即同一份）；
  - 先校验 `manifest.json`，不是 SkipAd 备份就拒绝。
- 恢复前自动导出一份当前数据到 backup/（后悔药），Toast 里会报这次自保备份的文件名。
- `RuleStore.importFrom` / `KeywordStore.importFrom`：校验 JSON 合法才覆盖，并各自 bump 版本号，让无障碍服务立刻重建扫描器 / 重新取词，不用重装或重启。
- 版本 0.16.0 / versionCode 47。

**为什么**
- 用户指出只有导出没有导入，恢复链路不完整。

**影响面/备注**
- 恢复是覆盖式：同名快照会被备份里的版本替换；其余快照保留。
- 只认 zip，且必须含 manifest/规则/关键字/快照之一，其他 zip 直接拒绝。

## 0.15.0 - 2026-11-01 · 备份导出（数据与维护）+ 构建环境钉版本

**改了什么**
- 新增 `util/Backup`：把 `rules.json`、`keywords.json`、所有快照的 `meta.json` + `tree.json` 打包成 zip，附 `manifest.json`（版本号、时间、文件数、说明），落在 `Android/data/<包名>/files/backup/`。
- **不含 screen.png**：一份全屏图十几 MB，30 份快照就是几百 MB；备份的目的是保住「重建规则所需的最小数据」，节点树足够，截图可重抓。
- 「数据与维护」页新增「备份与导出」卡片 + 导出按钮：打包走 IO 线程，完成后 Toast 报文件名与大小，并拉起系统分享面板（FileProvider，`${applicationId}.fileprovider`），可直接存网盘或发给自己。
- 工作流 `runs-on` 从 `ubuntu-latest` 钉到 **ubuntu-24.04**：那条 “ubuntu-latest will migrate to Ubuntu 26” 是 GitHub 的 notice（不是错误），但迁移会换掉预装 JDK/SDK 组合，钉版本让构建环境可复现。
- 版本 0.15.0 / versionCode 46。

**为什么**
- 用户要求快照生成的规则可导出备份。现在规则全在本机 filesDir，换机或清数据就没了。

**影响面/备注**
- 导出文件在应用外部私有目录，卸载应用会被一起删掉；要长期保留请通过分享面板另存。
- 只做导出，没有导入：恢复需要解压覆盖 filesDir，涉及文件覆盖风险，等明确需求再做。

## 0.14.0 - 2026-11-01 · 快照补全：多窗口 + 结构路径 + 长按取点

**改了什么**
- **抓取覆盖多窗口**：同一个 App 的主窗口与浮层/对话框窗口全部抓（只收本 App 的窗口，避免混入输入法与别的 App 悬浮窗）；总上限从 400 提到 **1500**，单窗口 800。此前只抓活动窗口，应用内浮层弹窗的关闭钮经常根本不在树里。
- **节点记录结构路径**：每个节点存 `path`（窗口根 → 子索引，如 `0/3/1`）与 `winId`，纯图标按钮没有 text/desc/viewId 时也能唯一定位。
- **meta 记录屏幕尺寸** `screenW/screenH`，长按取点做 dp 换算要用。
- **新增规则类型「按结构路径」**：快照点选纯图标控件 → 存 path + 类名 + 尺寸(dp)。运行时服务直接用路径下钻（先活动窗口，再本 App 的其他窗口），并有**类名一致 + 尺寸偏差 ≤40%** 的校验，页面改版导致路径指向别的控件时不点。
- **新增「长按取点」**：在快照截图上长按任意位置，直接取点生成规则，不依赖节点树（H5、自绘控件、图片内部都能点）；坐标存成**相对屏幕中心的 dp**，换分辨率/密度按当前屏幕换算，不再是纯百分比。
- 规则页显示新字段：`路径=...`、`屏幕中心偏移 x,y dp`。
- 版本 0.14.0 / versionCode 43。

**为什么**
- 用户要求“快照要能精确点到纯图标的关闭按钮”。原实现单窗口 + 400 节点上限会漏，且图标节点没有 vid/文字时只能退化成屏幕比例坐标。

**影响面/备注**
- 快照体积变大（1500 节点，tree.json 约 200KB），单份仍有上限保护；`prune` 保留最近 30 份不变。
- 路径规则的稳定性依赖控件层级：App 改版可能失效，失效时不点（有校验）；重抓快照即可重建。
- 长按取点存 dp，同密度设备完全一致；跨密度按比例换算，误差在几 dp 内。

## 0.13.1 - 2026-11-01 · 关键字严格按窗口所属包取用（防跨应用误伤）

**改了什么**
- 原来关键字在事件入口按「前台包名」加载一次，但弹窗通道会扫**多个窗口**（最多 3 个，含浮层窗口），那些窗口可能属于别的包——等于把 A 应用的关键字套到 B 应用的窗口上。校验「跳过」这类泛词时，这就是实打实的跨应用误伤。
- 改成 `keywordsFor(pkg)` 按**窗口自己的包名**取词，带版本号缓存（改关键字即整份失效）；`tryPopupClose` 和 `findTargetInAnyWindow`（验证路径）都按窗口包名取。
- 加了 V 级日志 `kw <pkg>#<winId> hits=N excludes=M`，只在有词时打印，便于确认「这个窗口用的是谁的词」。
- 版本 0.13.1 / versionCode 42。

**为什么**
- 用户明确要求：针对某个 App 的关键字不能跨应用生效。关键字会放宽位置限制，跨应用生效等于把误点面放大到全部 App。

**影响面/备注**
- 「所有应用」条目仍是显式全局生效（用户主动选的），不接受这一点就不要建全局条目。

## 0.13.0 - 2026-11-01 · 自定义关键字（命中词提高识别 / 排除词防误点）

**改了什么**
- 新增 `KeywordStore`（`files/keywords.json`）与规则页「关键字」区块：每个作用对象一条，含**命中词**与**排除词**，可开关、可删；作用对象在弹窗里选（所有应用 + 已安装可启动应用，不用手打包名）。
- 引擎接入：`findPopupCloseTarget` 增加 `extraClose` / `extraExclude` 两个参数。
  - 命中词走新的 **E7** 证据：文字包含该词、控件尺寸像按钮（小控件 ≤22% 屏宽，或卡片级 ≤92% 宽 × ≤12% 高）即命中，不受位置限制，强度与 E5 同级（tier 2）。
  - 排除词并入 `businessWordIn` 的两道闸（中央区 + 卡片内），**排除优先**：命中就整窗放弃。
- 关键字改动即时生效：`KeywordStore` 自带版本号，服务按 `关键字版本|包名` 重新取词，不用重装或重启服务。
- 约束写死在存储层：单条 ≤10 字、每类 ≤20 条、去空去重；排除词优先级高于命中词。
- 版本 0.13.0 / versionCode 41。

**为什么**
- 内置词表只覆盖「关闭/跳过/×/我知道了」这类通用说法，App 自己的措辞只能靠几何证据硬猜，那正是误点高发区。用户知道某 App 的按钮叫什么，让他直接告诉引擎，是成本最低的覆盖率提升。

**影响面/备注**
- 关键字只作用于弹窗通道，不影响开屏跳过。
- 命中词会放宽位置限制，写「关闭」这种泛词等于把全屏任意位置的关闭类文字都当按钮——风险由用户自己承担，UI 上已写明「仍要求控件像按钮」。

## 0.12.1 - 2026-11-01 · Gradle 9 工具链（消掉 out of date 提示）

- Gradle wrapper 8.7 → **9.8.2**；AGP 8.2.2 → **9.5.0**；compileSdk 34 → **36**；CI JDK 17 → **21**（AGP 9 要求）。
- AGP 9 内置 Kotlin：删除 `org.jetbrains.kotlin.android` 插件（AGP 会直接报 `Failed to apply plugin` 并提示移除），`kotlinOptions {}` 换成顶层 `kotlin { compilerOptions { jvmTarget = ... } }`，jvmTarget 默认跟随 `compileOptions.targetCompatibility`。
- 工作流：安装 `platforms;android-36` + `build-tools;36.0.0`。
- 结果：`Gradle version is out of date` 提示消失（grep 日志 0 次），构建全绿，0.12.1 装机后服务连接、引擎扫描、界面渲染均正常。
- 残留（非阻塞）：`Deprecated Gradle features were used ... incompatible with Gradle 10`，来自 AGP/settings 脚本，Gradle 9 下不影响构建。
- 版本 0.12.1 / versionCode 40。

## 0.12.0 - 2026-10-31 · 弹窗候选打分 + 图片弹窗 E6 + 弱证据二次确认

**改了什么**
- **候选打分**：原来「BFS 先遇到谁就点谁」，低证据命中可能抢在高证据前面。现在按强度排序取最优——E3（文字就是关闭且在中下）> E5（关闭某活动）> E4（卡片全宽按钮）> E1（卡片边缘小控件）> E2（角落小图）> E6（图片弹窗唯一小控件），同档取面积更小的那个（更像按钮本体）。
- **E2 放宽**：不再只认「节点数 ≤60」，窗口本身没铺满屏幕（对话框/浮层）也算弹窗窗口。首页那种节点几百的浮层以前完全进不了 E2。
- **E6 图片弹窗**：整窗只有一个居中大卡片（面积 8%~55%、宽 30%~92%、高 12%~55%）且它下沿**只有一个**小可点控件时命中。针对没有营销文案的纯图片弹窗，此前三条证据都要文字或卡片文案，这类必漏。
- **弱证据二次确认**：E2 / E6 这类几何证据要求连续两次（间隔 ≤2.5s）命中同一控件同一位置才动手，首次命中只记账并 450ms 后补扫一次。弹窗插入瞬间布局未稳，单帧判断最容易点偏。
- **歧义放弃**：弱证据同时出现两个以上候选时直接不点，日志记 `popup-ambiguous`。
- **顽固窗口静默**：点 3 次仍没关掉的窗口，该窗口静默 30 秒，不再反复去点。
- 版本 0.12.0 / versionCode 39。

**为什么**
- 用户要求继续提高识别率、继续降误点。识别率的短板集中在「无文案的图片弹窗」和「满屏节点的浮层」；误点风险集中在「单帧弱证据」和「多点候选挑错」。

**影响面/备注**
- 弹窗通道单次扫描仍在 500 节点上限内，E6 只复用同一次 BFS 结果，不额外读节点。
- 弱证据多等一次扫描（≥450ms），换来「点错一次」的概率下降；强证据（E3/E5/E4/E1）不受影响，仍是即时命中。

## 0.11.2 - 2026-10-31 · E5 放开位置闸，修掉京东「关闭浮层活动」漏点

- 实测京东首页那个「关闭浮层活动」：`Button`，bounds `[1064,2170][1220,2222]`，宽 12.8% 屏宽、高 1.9% 屏高，中心 x=93.6%——尺寸没问题，卡在关闭钮位置闸的 92% 上限（它贴在屏幕右缘）。
- 新增 `closeSizeOk()`：只做尺寸与类名闸（宽 ≤22% 屏宽、高 ≤9% 屏高），不看位置；E5 改用它，E3/E4/E1/E2 维持原闸。
- E5 仍要求「文字以关闭开头 + 含活动/广告/浮层/弹窗/推荐/推广/营销」，业务词排除在前。
- 版本 0.11.2 / versionCode 38。

## 0.11.1 - 2026-10-31 · E5 关闭广告浮层 + 工作流升到 node24 Action

**改了什么**
- **E5 证据**：文字以「关闭」开头且含「活动/广告/浮层/弹窗/推荐/推广/营销」时直接命中，不再要求落在屏幕中央偏下。京东首页顶部的「关闭浮层活动」就是这么漏掉的（`startsWith("关闭")` 成立，但 top 区域被位置闸挡下，且页面营销文案分散、卡片包围盒不成立）。
- **服务连接日志**改成读 `PackageInfo.versionName`，不再写死版本号（0.11.0 装上去还打着 `service-connected 0.10.1`）。
- **工作流**：`actions/checkout@v7`、`actions/setup-java@v6`、`gradle/actions/setup-gradle@v6`、`actions/upload-artifact@v7`、`softprops/action-gh-release@v3`，全部 node24 运行时，消掉 Node 20 停用提示；Setup Gradle 加 `continue-on-error`，GitHub 缓存服务偶发 5xx 时只影响速度、不标红（日志里那条 “Our services aren’t available” 就是缓存服务抖动，构建本身是成功的）。
- 版本 0.11.1 / versionCode 37。

**影响面/备注**
- E5 放宽了位置，但仍是「小控件形状 + 明确关闭语义 + 广告词」三重条件，且业务词排除在前；风险面是某些 App 的「关闭活动面板」会被点掉（本就要关）。

## 0.11.0 - 2026-10-31 · 弹窗通道提覆盖：按窗口冷却、全宽关闭按钮、卡片内业务词、新增窗口触发

**改了什么**
- **冷却粒度**：弹窗点击冷却从「整 App 20 秒」改为**按窗口**——同窗口 4 秒内不重复点、最多 3 次，另加 1200ms 全局最小间隔（让 800ms 验证先跑完）。原来一个 App 里连着两个弹窗，第二个会被 20 秒冷却直接放过。
- **E4 证据**：卡片下沿 16% 范围内的全宽文字按钮（「我知道了」「以后再说」「暂不开启」）也可命中，宽度放开到 92% 屏宽、高度到 12% 屏高。这类按钮过不了 `closeCandidate` 的小控件形状闸，此前必然漏。
- **业务词优先**：业务词表从 17 个扩到 23 个（补收货、实名、绑定、注销、退款、提现、转账、银行卡、订单）；判断从「只看屏幕中央区」改为**两道**——先中央区早退，算出营销卡片后再在卡片范围内查一遍。命中业务词整窗放弃，宁可漏营销弹窗。
- **新增窗口触发**：无障碍配置加 `typeWindowsChanged`，`WINDOWS_CHANGE_ADDED` 时只走弹窗通道（400ms 间隔），解决浮层弹窗不改变活动 root、只靠 WSC/WCC 会漏的问题。
- **多窗口扫描**：弹窗通道不再只看 `rootInActiveWindow`，改为扫所有可交互窗口（活动窗口优先，最多 3 个），浮层弹窗常在独立窗口里。
- 手动执行坐标规则后的静默期独立成 `popupSuppressUntil`（8 秒），不再借用弹窗冷却字段。
- 版本 0.11.0 / versionCode 36。

**为什么**
- 用户要求「最大限度自动识别弹窗、最低限度误点」。上一版的漏点集中在：整 App 长冷却、全宽按钮形状闸、业务词只在中央区、浮层窗口不在活动 root；误点集中在业务词表太窄。

**影响面/备注**
- 弹窗通道扫描成本上升（最多 3 棵树 × 500 节点），但只在窗口变化/新增/SUBTREE 变化时触发，且有 400–1800ms 间隔；`NodeFactsCache` 让同一节点的属性只读一遍。
- 业务词命中即整窗放弃，代价是「开通会员立减」这类含业务词的营销弹窗会被放过（漏），这是刻意的取舍。
- 新增 `typeWindowsChanged` 后事件量略增，`THROTTLE_MS` 300ms 仍是第一道闸。

## 0.10.1 - 2026-10-31 · 服务连接留痕（排障用）

- `onServiceConnected` / `onUnbind` 各打一行日志（`service-connected 0.10.1`），并加 5 秒一次的事件心跳（`event <type> <pkg>`），确认装包后无障碍事件是否真的在进来；`builtinScanner` 未初始化时弹窗通道改为报 W 而不是静默返回。
- 为什么：0.10.0 装到机器上之后日志一片空白，无法判断是"没收到事件"还是"没命中"；实测根因是 HyperOS 在重新安装后把 `enabled_accessibility_services` 写成同值不触发重绑，需要先删再写才会重新连接（可用 `adb shell settings delete secure enabled_accessibility_services` 后重设，或在系统设置里关再开一次）。
- 版本 0.10.1 / versionCode 35。

## 0.10.0 - 2026-10-31 · 规则按 App 页面隔离 + 冷却限次 + 返回键/只匹配 + 相对坐标 + 节点属性缓存

**改了什么**
- **规则隔离**：`nodeRulesAsScannerRules` 此前完全不看 `app` 字段，一条淘宝规则会在所有 App 里生效（`maxAreaRatio` 还放宽到 0.3），是明确的误触隐患。现在节点规则与坐标规则都按 **包名 + 页面（Activity 类名，支持只写后缀）** 过滤，扫描器按 `规则版本|包名|页面` 重建；快照详情页新建的规则默认只在该快照的 Activity 生效，规则页显示生效范围。
- **冷却与次数上限**：规则加 `cooldownMs`（默认 1000ms）与 `maxCount`（默认 0 = 不限），动作前过闸，换页面清零。此前只有 900ms 延迟，页面卡住会连点。
- **动作类型**：`action` = click / back / none。back 走 `GLOBAL_ACTION_BACK`（有些弹窗只有返回键能关），none 只记命中不动手。规则页每条规则有「改动作」循环切换。
- **相对坐标**：坐标规则可挂锚点控件（viewId 或文字），落点 = 锚点中心 X + dx、锚点底边 Y + dy，单位 dp，锚点取命中的最小面积节点；找不到锚点才退回屏幕比例。快照详情页新增「相对此控件（推荐无文字按钮）」入口，默认 0,0 = 点该控件本身。
- **节点属性缓存**：新增 `NodeFacts`/`NodeFactsCache`，每个节点的 text/desc/viewId/clickable/visible/bounds 在一次事件内只跨进程读一遍，开屏通道与弹窗通道共用；TTL 1.2s、上限 1500 条、换 App 或换页清空。
- 版本 0.10.0 / versionCode 34。

**为什么**
- 接社区规则库（李跳跳 214 个 App / 528 条）之前必须先有包名隔离，否则等于把 528 条规则全局广播；
- 参考 GKD 的 `activityIds`、`actionCd`、`actionMaximum`、`position` 表达式与 `A11yQueryContext` 节点缓存四套机制，取其思路不搬其代码。

**影响面/备注**
- **行为变化**：老规则没有 `activity` 字段，按「全应用」处理，但从此只在自己那条 `app` 里生效；之前若有跨 App 误点，属本次修正。
- 相对坐标的 dx/dy 是 dp 不是比例，换密度不同的机型仍准；锚点若在新版 App 里改版消失，规则退回屏幕比例（有比例时），否则静默不执行。
- 节点缓存按 `AccessibilityNodeInfo` 的 equals（windowId + sourceNodeId）命中，主线程使用，不加锁。

## 0.8.0 - 2026-10-23 · 抓取悬浮窗（GKD 交互）+ 快照可视化点选 + 快照管理

**改了什么**
- **抓取悬浮窗**：SYSTEM_ALERT_WINDOW 权限 + CaptureBubble（TYPE_APPLICATION_OVERLAY 小圆钮，可拖动）；开启后常驻屏幕，点一下 → 圆钮自隐 → 抓取当前页 → 自动弹回，**不用再下拉通知栏**（广告 3 秒倒计时不再被通知栏路径耽误）；
- 快照列表显示 **App 图标名**（AppLabels，无文本广告也能认出是哪个 App）+ **删除**（带确认）；
- 快照详情改 **可视化点选**：截图上叠加全部节点框（可点击绿框/其余灰框），点图上任意元素即选中（红框高亮，选包含点且面积最小的最具体节点），底部信息条展示详情 + 生成规则（viewId/文本/坐标三选一）；
- tree.json 补 w/h 字段；版本 0.8.0 / versionCode 19。

**为什么**
- 用户实测反馈四连：抓快照抓到通知栏（0.7.2 已修收起逻辑但通知栏路径本身太慢）；快照列表只有包名分不清 App；快照不能删；节点平铺看不懂对不上元素。

**影响面/备注**
- 新增 SYSTEM_ALERT_WINDOW 权限（悬浮窗必需，规则页开关引导授权，或 adb appops）；开关偏好持久化，无障碍服务连接时自动恢复悬浮窗；
- 通知栏「抓取快照」保留（通知栏收起逻辑 0.7.2 已修，两条路径并存）。

## 0.7.2 - 2026-10-23 · 热修：抓快照抓到通知栏的问题

- 用户实测：从通知栏点「抓取快照」时，前台是通知栏自身——截图截到通知栏、控件树抓的也是通知栏节点，毫无用处；
- 修复：触发时若检测到前台为 com.android.systemui（通知栏），先 performGlobalAction(GLOBAL_ACTION_BACK) 收起通知栏，延迟 600ms 再截屏抓树；非通知栏触发则立即抓；
- 兜底：活动窗口仍是系统层时，从窗口列表里找第一个非系统/非自家的应用窗口抓取；成功/失败均有 Toast 与快照日志反馈；
- 版本 0.7.2 / versionCode 18。


## 0.7.1 - 2026-10-23 · 设置页重构：分组列表化，专页专责

**改了什么**
- 设置 Tab 从「所有内容平铺一页」重构为**分组入口列表**：广告跳过（跳过规则与快照）/ 保活（保活与后台）/ 通用（数据与维护），每行标题+副标题+箭头，点击进对应二级页；
- 新增 KeepAliveSettingsActivity（保活与后台：模式/adb 授权/电池优化/自启动/通知/保活日志/边界说明）与 MaintenanceActivity（数据与维护：内存占用/清缓存/清统计）——设置页不再堆内容；
- 首页不变：服务状态+立即自检+广告排行榜；版本 0.7.1 / versionCode 17。

**为什么**
- 用户令：「设置界面乱糟糟，什么东西都铺在这里，你看哪个软件这样设置？」

**影响面/踩坑**
- 纯 UI 重排，无逻辑变化；MainActivity 移除设置页相关字段与处理器（modeText/battery/notif/kaLog/mem/copy/settings_check），保活逻辑迁 KeepAliveSettingsActivity，维护逻辑迁 MaintenanceActivity。

## 0.7.0 - 2026-10-23 · GKD-lite：规则系统 + 快照点选生成规则（用户点选元素自动生成跳过规则）

**改了什么**
- **规则系统（M2）**：`RuleStore` JSON 落盘，规则 = App + 匹配条件（viewId / 文本包含 / 屏幕比例坐标）+ 启用开关；引擎**用户规则优先**于内置关键字（node 类规则复用 NodeScanner，版本号变化自动重建）；
- **快照抓取（M3 前置）**：服务常驻通知带「抓取快照」按钮（动态 receiver，NOT_EXPORTED），点击后 `takeScreenshot`（API 30+，config 已加 canTakeScreenshot）+ 400 节点上限的控件树 JSON 落盘 `snapshots/<时间戳>_<包名>/`（保留 30 份）；
- **快照点选生成规则（M3-lite）**：`RulesActivity`（规则列表：开关/删除；快照列表）+ `SnapshotDetailActivity`（广告截图 + 节点列表，可点击节点排前），点选节点 → 三选一生成规则：按控件 ID / 按文本 / 按坐标（比例坐标，跨分辨率有效）——规则立即生效；
- 设置页新增「快照与规则 ›」入口；版本 0.7.0 / versionCode 16。

**为什么**
- 用户令：「李跳跳 GKD 都是有规则来实现广告跳过的你咋没有？为什么没有那种选择页面元素模拟点击自动生成规则的功能？」——这就是 GKD 的核心闭环：抓快照 → 点选元素 → 生成规则 → 引擎自动跳。

**影响面**
- 新增 2 Activity + 1 receiver（动态注册，无清单权限变化）；规则/快照存 App 私有目录；无联网。

**踩坑/备注**
- window.root.className 是根视图类名（FrameLayout），Activity 类名要从 STATE_CHANGED 事件取（0.5.4 已修的点，本次快照 meta 复用）；
- 酷安广告页实测是 **virtualNode 虚拟节点**（连文本都没有，ids 是哈希）——文本/viewId 引擎对它失明，坐标点按规则是唯一解，印证 per-App 坐标规则的必要性；
- 动态 NOT_EXPORTED 接收器收不到 adb shell 的广播（仅同应用），远程测试需走通知按钮路径。

## 0.6.0 - 2026-10-23 · 引擎升级：viewId 结构匹配（GKD 路数）

**改了什么**
- SkipRule 新增 `viewIds` 字段；内置 `ad-skip-viewid` 规则：**viewIdResourceName 含 "skip"（忽略大小写）即命中**，无需任何文本；
- 国产广告 SDK 的跳过按钮普遍**有 id 无文本**（穿山甲 `tt_splash_skip_btn`、快手 `ksad_*_skip`、各家 `xxx:id/skip_btn`）——这正是酷安/邮箱大师此前零匹配的根因，文本引擎对它们天生失明，GKD 订阅规则的主力手法就是 viewId/结构匹配；
- viewId 命中**免文本长度检查与右上角位置闸**（id 里带 skip 的就是按钮本体）；仍要求可点击祖先 + 可见 + 面积 ≤12%；
- 诊断采样加入 `vid=` 记录：无文本广告的证据入口（下次漏网广告的树里能看到真实 viewId，按它补规则）；
- 版本 0.6.0 / versionCode 15。

**为什么**
- 用户令"好好学学李跳跳 GKD"。

**影响面/备注**
- viewId 匹配全设备生效、无位置假设；覆盖率待真实广告样本验证（酷安/邮箱大师广告填充有时段性，自动化冷启动两轮未出广告，靠日常使用积累样本）；
- SkipRule.patterns 改为有默认值（纯 viewId 规则可省略 patterns）。

## 0.5.4 - 2026-10-23 · 坐标点按跑通：一嗨租车真机实跳（截图证据）

**改了什么**
- per-App 右上角坐标点按（李跳跳同款兜底）全链路跑通：酷安 / 网易邮箱大师 / 一嗨租车（com.ehai）冷启动切入后 0.9s/1.9s/2.9s 朝 (93%W, 6.5%H) 真实手势点三下，专治跳过按钮无可读文本的广告；
- **广告在场闸**：每次点按前核验前台 Activity 类名，含 splash/ad/launch（如一嗨的 LoadingActivity）才真点——无广告的冷启动零误触（实测三次点按全被正确拦截）；
- 版本 0.5.4 / versionCode 14。

**为什么**
- 用户三连实测：酷安/邮箱大师零反应（跳过按钮无可读文本，关键字引擎天然失明）；一嗨租车假记账。关键字路线修到头后，坐标点按是确定性方案。

**影响面**
- 三个 App 的**每次冷启动**都会尝试点按（有广告就跳，没广告被闸门拦下）；坐标点按不记账（无法核验），统计只收文本引擎的验证跳过；其他 App 仍走关键字引擎。

**踩坑/备注（本版三连坑，全是真机调试实锤）**
- ① 调度必须用 `event.packageName` 且放在 root/黑名单判定**之前**：App 切换瞬间 rootInActiveWindow 还是旧窗口（桌面），包名判成桌面直接 return，点按永不调度；
- ② 前台切换事件常在 **4ms 内连发**（桌面→App），任何时间节流（哪怕 300ms）都会恰好吞掉切换事件——该路径只写 map 零开销，节流已删；
- ③ 广告在场闸不能用 `window.root.className`——那是根**视图**类名（恒 FrameLayout 之类），永远不含 splash/ad，闸门会拦掉一切；正确来源是 STATE_CHANGED 事件的 **Activity 类名**；
- 实测证据：一嗨租车 LoadingActivity 开屏（"跳过 3"按钮）→ corner#1 (93%W,6.5%H) ok=true → +1.5s 截图广告已消失、+5s 已进登录页；
- 已知边界：点按坐标固定 (93%, 6.5%)，个别广告按钮位置偏移的 App 后续 per-App 规则化（M2）。

## 0.4.4 - 2026-10-23 · 结构闸门：启动窗口闸 + 右上角锚定闸

- 实锤统计污染源：Via 浏览器开着含「跳过」字样的 ZCode 页面被匹配记账 2 次（假）；com.ehai 4 条为 0.4.1 假账；
- **启动窗口闸**：每 App 仅"新窗口出现后 8s 内"扫描（开屏广告只在此时段存在），浏览器长驻页面不再空转误触；
- **右上角锚定闸**：命中节点中心须在上半屏偏右（cx>40%W, cy<60%H），页面中部「跳过 xxx」文本直接拒绝。

## 0.4.3 - 2026-10-23 · 核验改全窗口扫描 + 控件树落盘诊断

- 一嗨租车假记账根因之一：开屏广告可能是 overlay 窗口，rootInActiveWindow 扫不到 → 误判已消失；verifySkip 改遍历 windows 找目标，全窗口无命中才记账；
- match/giveup 时完整控件树（文本/viewId/可点击/坐标）+ 窗口清单落盘 filesDir/diag/（run-as 可拉）；
- no-match 日志降 VERBOSE 防刷屏（实测 Via 浏览器含「跳过」字样会 13 次/秒全量扫描）。

## 0.4.2 - 2026-10-23 · 玻璃 Tab 栏重做：快照自模糊（不依赖 ROM 开关）

**改了什么**
- `GlassTabBar`（子窗口 blurBehind）**废弃**——真机上系统跨窗口模糊静默不渲染，用户看到的只是 65% 白透明贴片，设置页文字从后面透上来糊成一片（用户实测差评："明明就是透明效果"）；
- 新方案 `GlassBarView`（**快照自模糊，BlurView 库同款原理**）：挂在内容层 OnPreDraw 上，每帧把内容层 1/8 缩微截屏 → CPU 盒式模糊×3 → 放大垫底，叠 70% 白 + 圆角裁剪 + 描边；不依赖任何 ROM 模糊开关，效果全设备一致；继承 LinearLayout，三个 Tab 文字 weight 平分浮在玻璃上；
- 布局：三个页面 ScrollView 包进独立 `blur_content` 容器作模糊目标（**目标绝不能包含玻璃栏自己，否则 draw 自递归 StackOverflow**——首版实测）；
- 版本 0.4.2 / versionCode 7。

**为什么**
- 用户令：Tab 栏必须是真磨砂玻璃（酷安观感），透明贴片不算数；0.4.0 的子窗口方案在荣耀上没效果。

**影响面**
- 滚动期间每帧多一次内容层小区域绘制 + 百余像素的模糊，实测设置页长列表滚动流畅；玻璃栏必须为 `blur_content` 的兄弟节点。

**踩坑/备注**
- 首版把模糊目标设成含玻璃栏自己的 content_frame → `GlassBarView.onDraw` 里 `target.draw()` 无限自递归，StackOverflowError 启动即崩（logcat 栈里全是 onDraw 互调）；
- 玻璃栏从 LinearLayout 换 FrameLayout 时，子 Tab 文字的 `layout_width=0dp + weight` 失效 → 零宽全隐身（截图文字消失），改回继承 LinearLayout 解决；
- 手动安装的 platform-37 已随 0.4.0 就位，compileSdk 37 保留，为将来真上 `SurfaceView.setBlurRegions` 留着（那需要独立玻璃面板 overlay 场景）。

## 0.4.1 - 2026-10-23 · 点击后验证制 + 手势补刀 + 全链路诊断日志（修"记录了但没跳过"）

**改了什么**
- **真机实锤的失败模式**（用户报：一嗨租车广告没跳过、记录却上了）：`performAction(ACTION_CLICK)` 返回 true ≠ 广告被跳过——国产广告 SDK 普遍不理会无障碍点击、只认真实触摸，而旧版把"返回 true"当成功记账；
- **点击后验证制**：点击后 800ms 重扫当前窗口——目标已消失/换了 App → 才记一次跳过；目标还在 → 用 `dispatchGesture` 在目标中心**手势补刀**（模拟真实触摸，最多补 2 次），3 次都没点掉就不记账（诚实统计，失败只进诊断日志）；
- **全链路诊断日志**（TAG=`SkipAdEngine`）：每个非黑名单窗口的扫描结果全量输出——节点数、采样文本（前 20 条）、命中文案、拒绝原因（文本超长/无可点击祖先/祖先面积超限）——酷安、网易邮箱大师"零记录"类的失败从此有据可查；
- 版本 0.4.1 / versionCode 6。

**为什么**
- 用户实测三连失败：酷安/邮箱大师零反应零记录（疑似跳过按钮无可读文本，待诊断日志确认）；一嗨租车假成功（本次修的）。

**影响面**
- 统计口径变了：只记"验证消失"的真跳过，失败不记；补刀手势只点命中目标的中心，配合会话冷却不产生风暴。

**踩坑/备注**
- 验证的"消失判定"不能拿事件的 className 和重扫根节点的 className 比（前者是 Activity 名后者是布局类名，永不相等 → 永远误判已消失），只比包名 + 是否仍命中；
- NodeScanner 把拒绝原因分支从合并 if 拆成 when，文案直接进 lastDebug；
- 真机回归待用户解锁手机后进行（PIN 锁 adb 无法越过），测试入口：冷启动酷安 / 网易邮箱大师(com.netease.mail) / 一嗨租车。

## 0.4.0 - 2026-10-23 · 真·玻璃 Tab 栏（系统跨窗口模糊）+ 底部全沉浸 + compileSdk 37

**改了什么**
- **玻璃悬浮 Tab 栏**：`GlassTabBar` 用依附子窗口（TYPE_APPLICATION_ATTACHED_DIALOG）+ `FLAG_BLUR_BEHIND` + `blurBehindRadius`，走系统对话框同一条 Kawase 模糊管线，真实模糊栏后滚动的页面内容；**三个 Tab 文字放进玻璃窗口内**（玻璃必然盖住底下视图，文字必须在玻璃上面），窗口 NOT_FOCUSABLE＝可点不可焦点，点击回调切页；无模糊环境自动加浓白底退化；
- **底部全沉浸**：删掉底部 inset 垫片，页面内容直接滚到手势条和 Tab 栏底下（尾部留 96dp+inset 清空区），玻璃栏浮在手势条上方 14dp；
- **compileSdk 34→37**（targetSdk 仍 34）：AGP 8.2.2 + `android.suppressUnsupportedCompileSdk=37` 压警告，不冒险升 AGP/Gradle；platform-37 手动解压进 SDK 并手写 package.xml（api-level 整数 37）；
- 版本 0.4.0 / versionCode 5。

**为什么**
- 用户令：Tab 栏要「安卓17的玻璃，不是毛玻璃」≈ 酷安效果；底部安全区也要真沉浸（内容延伸到底）。

**影响面**
- Tab 文字从布局迁进子窗口：`selectTab` 双写（布局 Tab 兜底 + 玻璃 Tab），`currentTab` 统一状态；玻璃创建失败/低版本自动退回自绘底色的普通 Tab 栏，功能无损；无权限变化。

**踩坑/备注**
- **Android 17 玻璃 API 考据**（SDK 37 的 api-versions.xml 对比 36.1 差集）：37 新增 `android.view.BlurRegion` / `RoundedRectBlurRegion` / `SurfaceView.setBlurRegions()`——玻璃片语义，但 SurfaceView 在单窗口打孔模式下"身后"没有可模糊层，实测渲染成黑块；其正确场景是独立 overlay 的玻璃片。当前采用 **31+ 跨窗口模糊管线**（`mBlurEnabled=true` 实测可用，dumpsys 可见 `AtchDlg` 窗口 `blurBehindRadius=98`），后续做独立玻璃面板时再上 BlurRegion；
- **子窗口创建时机**：onCreate 阶段 `decorView.windowToken` 还是 null，addView 必 BadToken——必须推迟到首帧 attach 后（decorView.post 重试），就绪后回调里再隐藏布局 Tab 栏，失败保持兜底底色；
- Android 12+ 有些 ROM 把跨窗口模糊藏在开发者选项，关掉时 `isCrossWindowBlurEnabled=false`，本 App 自动加浓白底不破相；
- platform-37 的 source.properties 里 ApiLevel 写作 "37.0"（minor 版本化），手动装平台时 package.xml 的 api-level 要写整数 37。

## 0.3.1 - 2026-10-23 · 悬浮 Tab 信息架构（首页 / 设置 / 关于）

**改了什么**
- **单 Activity 三 Tab + 悬浮底部胶囊栏**（自定义实现，零新依赖）：首页＝服务状态 + 立即自检 + 广告排行榜；设置＝服务保活（模式/adb 授权/自检）+ 系统权限（电池优化/通知/自启动直达）+ 保活日志 + 应用维护（内存/清缓存/清统计）+ 边界说明；关于＝版本、定位、**隐私红线与权限清单**、开发路线（M1→M4 勾选清单）、开源信息（GitHub/MIT）；
- **砍掉 KeepAliveActivity 二级页**（内容摊平进设置 Tab，层级从"首页→二级页"降为"Tab 直达"）；最近记录保留二级页（长列表适合独立页，从首页排行榜卡进入）；
- Tab 切换原地显隐 + 胶囊高亮（bg_tab_on 浅绿底），悬浮栏 elevation 浮于内容上、随 inset 避开手势条；版本 0.3.1 / versionCode 4。

**为什么**
- 用户令：「菜单层级好混乱，加个悬浮 tab 栏，首页/设置/关于，好好梳理」——原结构首页塞了入口行 + 两个二级页（最近记录/保活）确实绕。

**影响面**
- KeepAliveActivity 及其布局删除（git rm）；Main 视图切换为显隐不重建，刷新逻辑统一在 onResume；无数据/权限变化。

**踩坑/备注**
- 对「桌面为何触发跳过」的结论沉淀：桌面没有广告，是通用关键字规则把**本 App 桌面图标文字里的 "skip"** 当跳过按钮点了（0.3.0 的 HOME 动态拉黑已根治，桌面整体不再扫描）；
- adb 远程验证教训：`input tap` 前必须先 `dumpsys window` 确认前台是我们自己的 App——本轮盲点坐标点进了用户正在用的酷安切了人家的 Tab；坐标换算按 截图像素 × (实际分辨率/截图分辨率) 算。

## 0.3.0 - 2026-10-23 · UI 二级页重构 + 统计数据库化 + 电池/自启动 + 沉浸式

**改了什么**
- **信息架构**：最近记录、保活设置收进二级页（`RecentActivity` / `KeepAliveActivity`），「立即自检」按需求留在首页；保活页补齐：模式与边界说明、adb 授权、**申请忽略电池优化**（新权限 REQUEST_IGNORE_BATTERY_OPTIMIZATIONS，弹系统确认框，状态实时显示）、**去自启动管理**（荣耀管家 `hihonor.intent.action.HSM_STARTUPAPP_MANAGER` → 已知组件 → 应用信息页逐级兜底，荣耀组件实测探测自真机）、去通知设置；保活页明示边界：**只保活 SkipAd 自己，无法替其他 App 保活**；
- **广告排行榜（分应用统计）**：新增 `StatsDb`（SQLiteOpenHelper，零外部依赖）单表事件流，聚合出累计次数/涉及应用数/分应用计数；首页 Top10 行 = 名次 + **真实应用图标 + 应用名 + 比例计数条**，超出部分汇总"还有 N 个应用"；`prune` 只留最近 1000 条事件；
- **最近记录页**：每行图标 + 应用名 + 时间 + 命中文案（图标名称经 `AppLabels` 进程内缓存，卸载应用回退包名+系统默认图标）；清空按钮与首页一致走警示弹窗（清空不可恢复）；
- **应用维护卡**：实时内存占用（自身进程 PSS，一位小数）+ 数据库体积；「清除内存缓存」（仅图标缓存，无数据影响）与「清空统计数据」（红色按钮 + AlertDialog 警示：累计/排行/最近记录全部归零不可恢复）；
- **沉浸式**：主题状态栏/导航栏透明 + `Ui.edgeToEdge`（systemBars+displayCutout inset 落到专用垫片 View），三页全部生效，浅色背景配深色状态栏图标；
- 修复：**桌面图标被当跳过按钮**——HOME 类应用动态拉黑（`CATEGORY_HOME` 解析，不枚举包名，全桌面通吃）；版本 0.3.0 / versionCode 3。

**为什么**
- 用户令：二级页收纳 + 统计样式重做（分应用/图标/排行榜）+ 本地数据库 + 内存占用与清缓存（带影响提示）+ 电池忽略优化 + 自启动入口 + 沉浸式，一次性全做。

**影响面**
- 统计从 SharedPreferences 迁 SQLite，旧统计（3 次误报）未迁移直接清零起算；保活日志环仍在 SP；事件表 1000 条上限，库体积有界；新增权限 REQUEST_IGNORE_BATTERY_OPTIMIZATIONS 属运营性，红线（无 INTERNET/存储/位置）不变。

**踩坑/备注**
- **真机抓到自点 bug**：荣耀桌面（com.hihonor.android.launcher）不在 M1 静态黑名单里，主屏上的「SkipAd」图标文字含 skip，被引擎连点 6 次（App 不断自己打开）；修复后桌面待 12 秒零记录；
- Kotlin 字符串模板会把 SQL 里的 `$_id` 当变量解析（Unresolved reference），建表语句改用列名常量；
- 内存 PSS 用 `ActivityManager.getProcessMemoryInfo`，系统对高频调用有节流，本 App 只在 onResume 刷新一次，无碍；
- 荣耀启动管理页无公开直达开关，action + 组件链兜底到应用信息页已在真机登记组件名。

## 0.2.0 - 2026-10-23 · 无障碍保活 + 首次真机部署

**改了什么**
- 新增 `keepalive/` 三件套：`KeepAlive`（保活中枢：配置态/运行态双检查、静默复活写入、周期 Job 调度、掉线本地通知、复活冷却阀）、`KeepAliveJobService`（JobScheduler 原生 15 分钟周期自检，persisted 跨重启，刻意不引 WorkManager 保持零重型依赖）、`BootReceiver`（BOOT_COMPLETED + MY_PACKAGE_REPLACED 兜底，开机/升级后立即尝试恢复）；
- 服务本体加 `onUnbind` 钩子：被解绑后的黄金几秒进程还活着，延迟 1.5s 自检——静默模式当场拉起，提醒模式立刻发通知；周期 Job 继续兜底"进程被整体杀掉"的场景；
- 分级保活：①**静默复活** = 电脑 adb 授权 WRITE_SECURE_SETTINGS 后，检测到自身服务掉线就把服务名写回 enabled_accessibility_services 并置 accessibility_enabled=1，系统自动重绑；写回分两路——配置缺失走单次追加（干净拉起），配置在但没绑定（开机被 ROM 拦）才走两段式制造变更；②**提醒模式** = 默认零授权，掉线发本地通知引导去设置页；
- 防震荡三阀：复活冷却 30s（`isRunningNow` 在系统重绑过渡期会滞后返回 false，没有冷却会震荡成每秒几十次的活循环，真机首测实锤后修）、`scheduleJob` 幂等（`getPendingJob` 已注册不重排，掐断"重连→重排 Job→Job 立即首跑"的反馈回路）、两段式写入仅在陈旧绑定场景启用；
- UI 新增「无障碍保活」卡：授权状态、一键复制 adb 授权命令、立即自检按钮；Android 13+ 首次打开请求通知权限；MainActivity 服务状态判断统一走 KeepAlive；StatsStore 抽出通用 logEvent（保活事件与跳过记录同环展示），服务连接/复活均留痕；
- Manifest：新增 RECEIVE_BOOT_COMPLETED / POST_NOTIFICATIONS / WRITE_SECURE_SETTINGS（tools:ignore ProtectedPermissions）；**红线不变——无 INTERNET / 存储 / 位置**；versionCode 2 / versionName 0.2.0；
- 构建配置：Gradle wrapper **8.2→8.7**（本机 JDK 21 最高只配 Gradle 8.2 不兼容，AGP 8.2.2/Kotlin 1.9.22 不动）；wrapper 发行包源改腾讯云镜像；settings.gradle 加阿里云镜像源（google/central 镜像在前、官方源兜底）——国内直连 mavenCentral 慢到卡死首建（102MB 缓存跑了 14 分钟没完，换镜像后全量解析+编译 76 秒）。

**为什么**
- 用户令：装机前先集成无障碍保活（服务被 ROM 杀 / 升级被关是类李跳跳 App 的头号痛点），原排 M3/M4 提前落地。

**影响面**
- 系统设置只写 enabled_accessibility_services / accessibility_enabled 两项，且仅在检测到自身服务掉线时写；授权静默后用户手动关闭也会被周期任务拉起（UI 有说明，撤销授权即回到提醒模式）；被一键强停后 App 处于 stopped 态、一切调度失效，需打开一次 App 恢复。

**踩坑/备注**
- **真机首测抓到两个保活 bug 并当场修掉**（荣耀 BKQ-AN10 / Android 17 实测）：① 热循环——最初"固定两段式写入 + 每次连接都重排 Job + isRunningNow 过渡期滞后"三者叠加，杀服务后日志出现同秒几十对"掉线→复活→连接"，极端时设置值被写空；修复=冷却阀 + 幂等调度 + 两段式只用于陈旧绑定。② 修掉热循环后暴露无快速触发——周期 Job 最长 15 分钟才跑，杀掉后服务干等；修复=服务加 `onUnbind` 黄金几秒自检。**最终复测通过：09:34:57 杀 → 09:35:00 自动复活，仅一次，30 秒稳定**；
- 首次构建在 Windows 工作站打通：本机 SDK 缺 android-34 / build-tools 34.0.0，已用 cmdline-tools 11 补齐；开发机 JAVA_HOME 是 JDK 21（DevEco JBR），故升 Gradle wrapper；本机 local.properties 指 D:\Program Files\Android-SDK\Sdk（gitignore 内，仅本机）；M1 代码一次编译通过率很高，仅 JobInfo/JobScheduler 导错包（在 android.app.job 非 android.app）、FEEDBACK_ALL 应为 FEEDBACK_ALL_MASK 两处小错；
- **已知行为（M2 待解）**：全局关键字会命中系统页面里含"跳过"的可点击节点（实测误点系统设置 3 次），4s 窗口冷却兜住了频次；per-App 规则（M2）才是根治；
- WRITE_SECURE_SETTINGS 是 signature 级：清单声明 + `adb shell pm grant` 手动给才生效，属"用户显式授权"而非悄悄索权；Android 13+ 侧载应用的「受限设置」会拦设置页里的手动开关，但 adb settings put / 本 App 静默写入不受影响；
- BOOT_COMPLETED receiver 用 exported=true：protected broadcast 仅系统发得出，无安全面、跨 ROM 兼容最稳；
- 荣耀 ROM 还需用户在 启动管理 里放行自启动（UI 有提示）；adb 调试坑：Git Bash 非登录 shell 会丢 MSYS_NO_PATHCONV，`adb shell` 里的 `/sdcard` 路径被转换成本地盘路径，必须命令前补 `MSYS_NO_PATHCONV=1`。

## 0.1.0 - 2026-10-22 · 节点1：M1 骨架 + 通用跳过引擎

**改了什么**
- 全新仓库。Kotlin + minSdk 26 / targetSdk 34 / AGP 8.2.2 / Gradle 8.2 / Kotlin 1.9.22，单模块，依赖仅 core-ktx + appcompat；
- 核心链路落地：`SkipAccessibilityService`（事件节流 150ms + 包名黑名单 + 会话冷却 4s）→ `NodeScanner`（BFS 遍历，双上限 800 节点/400ms；多语言关键字 + 倒计时正则；text/contentDescription 双查；沿父链找 clickable 祖先）→ `ClickPerformer`（ACTION_CLICK → 祖先逐级 → dispatchGesture 坐标兜底）；
- 防误触三保险：节点文本 ≤24 字、可点击祖先面积 ≤12% 屏、同窗口冷却；
- UI：服务状态卡（含跳转系统设置引导）、跳过统计、最近日志（50 条 ring buffer，SharedPreferences）；
- 文档：`docs/design.md`（五层匹配/快照截屏方案/规则格式/红线清单）、README、本 CHANGELOG；
- **Manifest 零权限**：不申请 INTERNET/存储/任何权限（隐私红线，永久保持）。

**为什么**
- 用户的类李跳跳自用需求；M1 先用"通用关键字 + 防误触约束"覆盖 ~80% 常规开屏，后续节点再加 per-App 规则与调试工具。

**影响面**
- 全新仓库，无存量影响。未经真机验证，预期下一节点在 Android Studio 首次构建并真机跑通。

**踩坑/备注**
- 本节点在 VM103（无 Android SDK/JDK）上完成，**代码未编译验证**：gradle wrapper 已用 Gradle 8.2 官方发行版生成，明天任何电脑 clone 后 Android Studio 直接可开；
- 有意不调用 `AccessibilityNodeInfo.recycle()`（API 33+ 已废弃，低版本不回收仅轻微内存压力，见 NodeScanner 注释）；
- `isAccessibilityTool` 属性写在服务配置 XML（API 31+ 强制声明要求，低版本系统忽略该属性不报错）；
- 图标用纯 XML adaptive icon（mipmap-anydpi-v26），minSdk 26 恰好全覆盖，无需 PNG 兜底；
- colors.xml 初版手滑混入一行 string 占位符，已修（历史见 git 历史）。
