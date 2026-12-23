# 0.18.26 待办（按重要性，2026-12-20 定）

> 背景：0.18.25 已发版（漏跳回执）。当前项目分 **开屏 / 页内** 两条通道，规则互不影响：
> 开屏规则（`splashOnly=true`）只在 4s 热窗口内跑；页内规则只在页内跑；页内弹窗只认手动快照规则。
> 但开屏仍有漏跳、误判被闸拦的情况。下列条目对照 GKD（`gkd-kit/gkd` 2026-12-20 复核：
> `AppRule.matchActivity` / `ResolvedRule` / `RuleStatus` / `RuleQuery` / `gkd-selector`）按
> 「收益 ÷ 风险 × 成本」排序；红线不变：**宁可漏跳，不可误点**；每条先小成本验证再放量。

## P0 · 开屏：activity 前缀作用域（activityIds / excludeActivityIds）—— ✅ 0.18.26 已实现（见 CHANGELOG 0.18.26）

**为什么**：开屏判定现在靠「4s 热窗口 + `inAppPage` 主界面启发式 + 贴角例外」。
同一个 App 的 Activity 名是最强的上下文证据（GKD 的 `matchActivity` 就是要求
activityId `startsWith` 配置前缀、且不在 exclude 里，再叠版本号）。
现状有两类漏跳/误判都和缺少 activity 级作用域有关：
- 全屏浮层开屏挂在主界面 Activity 上（京东 `MainFrameActivity` 型）→ 被 `inAppPage` 判成主界面拒掉，
  目前只能用「贴角例外」补，覆盖面窄；
- 开屏在多个 splash/welcome/launch Activity 间跳（SplashExtend 已在用的词根），
  用户规则只记了快照那一个 activity 的全名，换一个开屏 Activity 就不生效。

**做法**：
1. 新 `core/ActivityScope.kt`（纯函数，JVM 可测）：
   - `activityMatches(act, prefixes, excludes)`：前缀 `startsWith`、排除优先、空列表=不限；
   - `isSplashLike(act)`：复用 `SplashExtend.looksSplashLike` 词根（splash/launch/loading/startup），
     `welcome` 不单独认（0.18.23 的教训：淘宝 `WelcomeActivity` 就是主界面）。
2. 内置开屏闸门：当 `lastActivityClass[pkg]` 是 splash-like 且原本会被 `inAppPage` 拒的文本命中
   → 放行并记 `splash-act-allow`（先只写日志观察一轮，下一版再放量）；非 splash-like 维持拒绝。
3. 用户规则：`SkipAppRule.activity` 单值精确匹配 → 兼容扩展 `activityPrefixes` +
   `excludeActivityPrefixes`；快照建规则默认填「快照 activity 全名作为前缀」；旧规则字段照读。
4. 验收：探针新增两场景——同包主界面 Activity 含「跳过」→ 仍 STAY；
   splash-like Activity 含「关闭」→ CLICKED。真机淘宝/京东各 3 轮冷启动复盘
   （本轮 8 轮未遇开屏广告，需等样本）。

**风险控制**：只对「原本已经被 `inAppPage` 拒」的命中用 activity 证据翻案；其余闸（长度/面积/中央区/排除词）不动。

## P1 · 快照审查「规则 → 命中节点」预演 —— ✅ 0.18.28 已实现（见 CHANGELOG 0.18.28）

**为什么**：现在快照详情是「点节点 → 生成规则」，这条规则在快照树上会命中谁、
会不会被长度 / 位置 / 面积 / 中央区 / 主界面闸拒，保存前看不到。
GKD 的 inspect 审查工具支持选择器实时高亮会点的节点，这就是它规则质量高的关键一环。

**做法**：新 `core/RulePreview.kt`（纯逻辑，JVM 可测）：
- 输入：快照节点树（可复用 `SnapshotStore.loadNodes` 的内存表示）+ 一条规则（节点/文字/viewId/路径）；
- 输出：命中节点列表 + 每个节点的通过/拒绝原因 + 预计点击点；
- 判定与线上同一份函数（`NodeScanner` 的 `textLenLimit` / `zoneHit` / `NodeGates.*`），不另写一套；
- `SnapshotDetailActivity` 在保存前显示「预演：命中 N 个节点，会点 [某节点]」；N=0 或 >1 红字提示，
  只提示不阻止保存（用户决定）；
- 单测覆盖：命中 1 个 / 超长被拒 / 区域外被拒 / 多命中提示 / 页内规则不匹配开屏快照。

## P1 · 时序闸门 matchDelay / matchTime —— ✅ 0.18.29 已实现（默认 0，见 CHANGELOG 0.18.29）

**为什么**：现在是「命中即点」。页面转场动画里闪过的倒计时数字或「关闭」文案也可能瞬时命中
（GKD 用 `matchDelay` 等界面稳定、`matchTime` 匹配有效期，配合已有的 `actionCd`/`actionMaximum`）。
开屏窗口很紧（0.18.23 才把余量从 0.3s 拉到 2s+），直接加延迟会漏跳。

**做法**：
- `matchDelay`：同一规则同一节点连续命中 ≥ N ms 才允许点击（首拍记时间，下一拍仍中且超时→点），
  默认 **0**（行为不变）；先只给内置文本规则（建议 100–150ms）与页内用户规则用；
- `matchTime`：匹配状态有效期，超过未执行则放弃（开屏已有窗口兜底，默认 0）；
- 日志：`delay-wait <pkg> <rule> <ms>`；单测覆盖边界；真机与默认 0 做 A/B 各 3 轮。
- 不改现有 `BUILTIN_COOLDOWN_MS`（1200ms）/ `BUILTIN_MAX_COUNT`（2）口径。

## P1（低成本）· 0.18.25 的日志纳入结论日志 + 诊断翻译 —— ✅ 0.18.27 已实现（见 CHANGELOG 0.18.27）

**为什么**：`splash-evidence` / `splash-miss` 目前只走 logcat（`traceV` 抽签记录），
没进 `EngineTrace.DECISION_PREFIXES`，诊断页 `Diagnosis.kt` 也没翻译——手机上没有电脑时看不到。
（用户明确要求「日志要在 App 里完善」。）

**做法**：`DECISION_PREFIXES` 增补 `splash-evidence ` / `splash-miss ` / `splash-extend ` /
`splash-window `；`Diagnosis.kt` 各加一条中文翻译（如「开屏页有广告迹象、没找到能点的跳过」）。
改完看诊断页真机截图。

## P2 · 开屏漏跳现场自动快照（0.18.25 闭环缩成 0 步） —— ✅ 0.18.30 已实现（见 CHANGELOG 0.18.30）

0.18.25 是「漏跳回执 → 首页提示 → 用户点按钮 → 下次开屏自动抓一张」。
下一步：`splash-evidence`（有广告迹象、0 命中）成立时，窗口内直接复用现有 `armCapture` 逻辑
自动抓一张（每 App 每日 1 次限频），首页提示改为「已自动抓一张，点这里去建规则」。
配合上面的「预演」形成闭环：漏跳 → 自动快照 → 预演 → 保存规则。

## P2 · 其它（低优先）

- ~~规则加版本号限定（GKD 的 versionCode/versionName matcher）~~ ✅ 0.18.31 已实现（`core/VersionGate` + `SkipAppRule` 三字段 + 四处过滤；JSON 配置，无 UI）；
- ~~内置词表扩充/归一化变体~~：0.18.33 `strictKeywordHit` 放行前置倒计时（`5s 跳过广告` / `3秒后跳过广告`）；0.18.34 补全角倒计时数字、ASCII 整串 X（`splash-close-letter-x`）、倒计时邻词 close / 건너뛰기；其余变体仍等真实漏跳样本。
