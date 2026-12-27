# 大小姐 设计文档

> 本文档是整个项目的演化蓝图。每个里程碑开工前先在这里补细节，避免边写边漂。
> 对应用户三大关切：① 更大程度的广告跳过能力；② 截屏/录屏辅助生成跳过脚本；③ 跳过按钮位置变化的应对。
>
> **名称说明**：应用显示名是「大小姐」（`@string/app_name`，见 0.17.50）。本文档与代码里的
> SkipAd 是历史工程代号（`com.noteatoranges.skipad`），改显示名不动包名——已装的旧版才能被覆盖，
> 规则、统计、无障碍授权也不会丢。新写的面向用户文案一律用「大小姐」。

## 1. 总体架构

```
┌─────────────────────────────────────────────────────┐
│  UI 层（MainActivity / 快照查看器 / 规则编辑器）      │
├─────────────────────────────────────────────────────┤
│  引擎层                                              │
│   SkipAccessibilityService                           │
│   ├─ 事件节流器（150ms 时间窗 + 包名黑名单粗筛）      │
│   ├─ NodeScanner（五层匹配，见 §2）                  │
│   ├─ ClickPerformer（ACTION_CLICK → 祖先 → 手势）    │
│   └─ 快照/截屏采集器（M3，takeScreenshot + dump）     │
├─────────────────────────────────────────────────────┤
│  数据层                                              │
│   SkipRule（规则模型）  StatsStore（统计/日志）       │
│   RuleStore（M2：JSON 规则导入导出/订阅）             │
└─────────────────────────────────────────────────────┘
```

## 2. 五层匹配策略（回应"更大程度实现广告跳过"）

按命中率与安全度排序，逐层降级：

| 层 | 手段 | 覆盖场景 | 状态 |
|---|---|---|---|
| L1 | 多语言关键字包含匹配（跳过/跳過/スキップ/건너뛰기/skip + contentDescription） | 80% 常规开屏；**位置怎么变都能找到**（按特征找节点，坐标跟随节点） | ✅ |
| L2 | 倒计时正则（"3s 跳过""5 秒后跳过""Skip 5s"） | L1 覆盖不到的倒排文案 | ✅ |
| L3 | per-App viewId 规则（`com.xxx:id/skip_btn`） | 图片型/无文本按钮 | ✅ |
| L4 | per-App 相对坐标（**角落锚定 + 屏幕比例**，非绝对像素） | WebView 渲染的开屏（节点树里只有 WebView 壳） | ❌ 已停用（0.17.72） |
| L5 | 端侧 OCR（ML Kit / Paddle），对 L4 场景截图识别"跳过"字样后按识别框点击 | WebView 内动态广告位 | 未做（L4 停了之后，这是唯一出路） |
| L5' | per-App 像素规则（**截图取点**：长按快照取 12×12 亮度签名，运行时截图在记录点附近比对，图案还在才点） | 节点树里根本没有节点的自绘弹窗 / 图片按钮（淘宝「超级吃货卡」弹窗） | ✅ 0.18.12（仅用户长按快照建的规则，只对规则 App 生效） |

> **L4 为什么停用（0.17.72）**：坐标点按只看位置、不看内容，开屏位置一变就点到别处，
> 不如用户自己点一下。`SkipAppRule` 里的 `dpX/dpY/xRatio/yRatio` 字段保留，只为让旧备份
> 还能反序列化、规则页还能把老规则列出来让人删；引擎不再执行 `kind=point` 的规则。
>
> 表外还有一层「右上角启发式」，不属于 L1–L5 任何一层，已于 0.17.62 停用
> （依据见第 8 节第 1 条）。
>
> **当前会执行动作的通道（0.18.14 口径，严格两阶段；页内无自动通道）**：
> 1. 开屏窗口内的内置词表（跳过/倒计时/skip viewId；文本规则受 0.18.0 主界面闸约束；
>    0.18.13 起增加关闭词「关闭/關閉/close」与 X 符号「× ✕ ✖ ╳ ✗ ✘」两条内置规则，
>    与跳过词同受主界面闸约束，但**不享**贴角例外）；
> 2. 用户自建规则（快照点选：文字 / viewId / 结构路径，按 App+页面隔离；0.18.6 起
>    可点祖先须按钮级、方向不符停用、记账只在成功后；**0.18.13 起严格按阶段**：
>    开屏快照采的只在开屏生效，页内快照采的只在页内生效，旧规则 null 归页内）；
> 3. 手输关键字（仅开屏窗口内，与内置词同套闸门；0.18.32 起全局，对所有 App 的开屏生效；页内规则只来自手动抓取的快照）；
> 4. 像素规则（0.18.12，用户长按快照截图建的 kind=pixel；只对规则里的 App 生效，
>    在记录点 ±10%W/±8%H 内比对 12×12 亮度签名，命中格占比 ≥0.90 才点；
>    冷却 2.5s + 每页 2 次 + 每 App 30s 最多 8 张截图；图案不在时次数清零、冷却保留）。
>
> **页内无自动通道（0.18.14 删除）**：原 `PageAdScanner` 四条几何自动通道（页内弹窗 ✕、
> 自营推广横幅、应用升级弹窗、自绘整图弹窗）与「关闭页内广告弹窗」开关、备份字段
> `pageAdAutoClose` 已整体移除。页内只认手动快照建的规则（节点/路径/像素），
> 宁可漏跳不可误点；开屏侧的自动通道只有通道 1 的内置词表（受主界面闸约束）。
>
> **阶段隔离（0.18.13 简化）**：通道 1、3 与开屏快照规则只在 `splash=true` 跑；
> 通道 2 的页内规则与通道 4 只在 `splash=false` 跑；两套互不串场，
> 没有「两阶段都生效」的中间态。
> 全部通道共用：危险词否决、页面控件闸、同 App 冷却、点击后核验；0.18.6 起按位置去重、
> 动作成功才记账。

> **现状（0.17.x 起点，与本表的关系）**：L1/L2 已收进「开屏窗口」硬边界 ——
> 只有 App 真的切到前台的头 4 秒内，内置词表才参与匹配；窗口之外内置词表不参与
> （0.17.0 撤掉全局词表扫描的原因：它在聊天页、信息流里也会命中短文本）。
> 窗口之外生效的是：用户从快照点选生成的**页内**规则（0.18.14 起页内无自动通道）。
>
> **用户规则的阶段归属（0.18.13 简化）**：规则新增 `splashOnly` 字段，以抓取快照时
> 是否在开屏窗口为准，严格二选一；没有阶段的旧规则一律按页内处理（开屏不跑，
> 宁可漏跳不可误点）。用户扫描器与结构路径规则仍只管「App + 页面」匹配，
> 但已经限定在各自的阶段内（开屏规则不进页内、页内规则不进开屏）。
>
> 位置证据（0.17.24）：文字规则记录用户点选时按钮的四边占屏比例（`zone*`），
> 命中节点必须落在这块区域附近才动手，取代了此前「屏幕正中一律算正文」的几何粗闸。
> 0.17.25 起同时记录记录时的屏幕方向（`zoneLand`），方向不一致时这一层约束不参与，
> 避免横竖屏互转后整条规则静默失配。

> **开屏窗口与续窗（0.17.53–0.17.56）**：窗口默认只从「真的切到这个 App」起算 4 秒。
> 但有些 App 把开屏拆成两段、且都在自己包里（360 清理大师：`SplashActivity` →
> `SplashRecommendActivity`）。第一段点掉后窗口立即关闭，第二段是同包换页，
> `freshSwitch` 要求「上一屏不是自己」，拿不到新窗口，整段不在射程内。
>
> 0.17.53 起加**续窗**：点击成功时记下时刻与当时的 Activity，若 6 秒内**同包**、
> **Activity 变了**，则清掉关窗标记、重置计时、再开一次窗口——**一轮只允许续一次**
> （`retriedAfterHit` 标记，真切换到这个 App 时清掉）。没有选择延长 `SPLASH_WINDOW_MS`：
> 那会让所有 App 的主界面都多扫两秒，而真正需要续扫的只有「刚点完又同包换页」这一种形态。
>
> 续窗必须同时清掉三层闸门，少一层就是空转（这层教训花了四个版本）：
> `ruleState` 里的规则冷却、`lastSkipPkg` 的同 App 冷却（`COOLDOWN_MS=4000`，
> **完全不经过 `ruleState`**）、以及 `clickedRects`（由 `onPageChanged` 清）。
> `lastSkipAt` 不能清 0——它还被 `landedOnAdPage` 用来判断「点击后 3 秒内有没有下载类 CTA」。

> **多窗口扫描（0.17.37 实装，0.17.57 实测确认是唯一路径）**：主窗口没命中时，
> 再看最多 2 个同包窗口（`MAX_EXTRA_WINDOWS=2`，按窗口去重）。
>
> 360 清理大师的开屏是百度 mobads 的短剧推广，「跳过」在**左下角**，而主窗口的
> 无障碍树长期只有 1 个节点——按钮根本不在主窗口里，是 `win-scan` 在另一个窗口
> 找到的（`win-hit → HIT「跳过」120x120`）。**只扫主窗口的话这类广告永远跳不掉**，
> 而且日志表现是「扫满十几次全部 no-match」，看起来像没广告，极具误导性。
>
> 判定顺序：路径规则 → 用户规则（主窗口 → 多窗口）→ 内置词表。右上角启发式已停用，
> 不再参与判定（0.17.62）。

防误触三保险（所有层共用，硬约束）：
1. 文本长度上限（24 字）：广告正文里提"跳过"的不是按钮；
2. 可点击祖先面积占屏上限（12%）：广告大图上印的假"跳过"直接排除；
3. 会话冷却（同窗口 4s）：跳过成功后不再动作，防误点二级页。

## 3. 稳定性设计

- 事件风暴：`TYPE_WINDOW_CONTENT_CHANGED` 一次开屏可触发上百个 → 全局 150ms 节流 + 包名黑名单（systemui/launcher 先排除）+ 遍历双上限（800 节点 / 400ms）。
- **桌面动态拉黑**（0.3.0）：静态包名黑名单会漏厂商桌面（荣耀桌面漏了 → 主屏「SkipAd」图标文字含 skip 被连点 6 次），改为 `CATEGORY_HOME` 动态解析全部桌面应用拉黑，桌面无开屏广告还可省遍历开销。
- `rootInActiveWindow` 优先于 `event.source`（后者在 CONTENT_CHANGED 中可能是局部节点）。
- 不调用 `AccessibilityNodeInfo.recycle()`：API 33+ 已废弃，低版本不回收仅轻微内存压力，规避 recycle 误用崩溃。
- 服务被杀：分级保活（§3.1）。未授权时 UI 检测"服务未连接"→ 引导跳设置页；授权静默后自动复活。
- **状态机与时间窗的改动，必须用受控 App 串起来跑一遍再发版**（0.17.53–0.17.56 教训）：
  同一个「续窗」机制被三层障碍卡住，每层单独看都像唯一障碍——换页判据用了被 `isSystemUiClass`
  过滤后的类名、防重入因为没有独立标记而失效（每次点击都会重写凭据）、两层冷却未清。
  四个版本依次修完，而**编译、单测、CI 自始至终全绿**，没有一个错能在静态检查里暴露。
  受控工程在 `H:\skiptest`，含 `TwoStageSplashActivity` → `SecondAdActivity` → `ThirdAdActivity`
  三连跳变体（第三段用来验证「只续一次」）。改这块逻辑先去那里复跑，不要等广告位。

### 3.1 无障碍保活（✅ 0.2.0 实装，提前自 M3/M4）

无障碍服务被 ROM 杀 / 开机拦绑定 / 升级被强制关闭，是这类 App 的头号痛点。分级方案：

| 模式 | 前提 | 行为 |
|---|---|---|
| 静默复活 | adb 授 WRITE_SECURE_SETTINGS（signature 级，正常安装拿不到） | 掉线时把服务写回 enabled_accessibility_services + accessibility_enabled=1，系统自动重绑 |
| 提醒模式 | 零授权（默认） | 掉线发本地通知，点按跳系统无障碍设置 |

- 触发源收敛到 `KeepAlive.checkAndRecover`：**服务 `onUnbind`（黄金几秒，延迟 1.5s 自检）**、BOOT_COMPLETED / MY_PACKAGE_REPLACED 广播、15 分钟周期 Job（JobScheduler persisted，跨重启）、UI「立即自检」；
- **三重防震荡**（真机实测教训）：复活冷却 30s（系统重绑过渡期 `isRunningNow` 滞后 false，否则震荡成活循环）、`scheduleJob` 幂等（重排周期 Job 会触发立即首跑，与重绑滞后叠加成反馈回路）、两段式写入仅在"配置在但没绑定"场景启用；
- **两段式写入**是关键细节：开机被 ROM 拦绑定时配置里服务还在，值不变系统不重新解析——先写"去掉自己"再写"加回自己"制造一次变更，系统才会重新绑定；
- 边界：**用户主动关闭后不再复活**——服务 `onUnbind` 延迟 1.5s 再读一次设置，确认里面已经没有本服务就记一条 `manual_off_at`，`checkAndRecover` 看到它只交代一句、不写回；覆盖安装也会清设置，靠 `lastUpdateTime` 2 分钟窗口排除掉，否则每次升级都会把自动复活永久关掉。用户重新打开（服务连上）时清标记，之后的崩溃仍可复活；强停后 App 进 stopped 态、一切调度失效，打开一次 App 恢复；
- 零依赖：用原生 JobScheduler 不引 WorkManager；不需要前台服务（服务绑定期间进程本身受系统保护）。



目标：把"写一条 per-App 规则"的成本从"会无障碍开发"降到"点两下屏幕"。

### 4.1 节点快照 + 截屏（M3 核心，走无障碍自带能力，零新权限）

- `AccessibilityService.takeScreenshot()`（**API 30+**，无障碍服务原生 API，**不需要 MediaProjection、不需要存储权限**，回调给 Bitmap）；
- 同时 dump 当前窗口节点树（text / contentDescription / viewIdResourceName / className / bounds / clickable）成 JSON；
- 两者时间对齐打包成一份"快照"（GKD 同款思路），存 App 私有目录；
- **快照查看器**：App 内页展示截图，节点 bounds 画半透明框叠加，点选任一节点即生成对应规则（viewId 优先、文本兜底、desc 兜底），一键保存并立即生效；
- 触发方式（0.17.87 现状，按可靠度排序）：
  1. **指定 App 自动抓一张**（真机验证后新增，见下）；
  2. 悬浮球：点一下即抓，但需要「显示在其他应用上层」，MIUI 上还得单独放行；
  3. 通知栏常驻动作：`下拉 → 更多通知（HyperOS 会折叠）→ 抓取`，三步在 3~5 秒的开屏里**实际不可用**——
     这是 0.17.87 真机测试得出的结论，也是新增 1 的原因。
  设计稿里的「无障碍快捷方式（长按音量键）」从未实装，这里更正。

**指定 App 自动抓一张（0.17.87）**

- 规则页「抓不到的开屏，让它下次自动抓一张」→ 选 App → 包名进入 `pending_capture` 集合；
- `enterHotWindow` 看到该包在集合里，就在开屏窗口打开后 **650ms** 抓一次：
  更早广告还没渲染，更晚可能已经被引擎点掉（点掉就不需要快照了）；
- **只在「本轮 0 命中」时抓**并消费标记：命中了说明引擎已处理，标记留到下一次冷启动，不白白用掉机会；
- 不无条件抓的原因：每次冷启动都截图会把正常页面一起存下来，隐私与存储都不可接受。
  现在只会抓「用户指定过 + 这次没跳过」的那一张。
- 真机验证（2026-12-10）：抖音（无按钮、0 命中）与探针（临时关掉内置词制造 0 命中）都成功自动落盘；
  探针那张的 `tree.json` 里正好是 `跳过` + `5s 后进入`，证明抓的是开屏页而不是主页。

### 4.2 录屏时序分析（M3.5，降级实现）

- 原始方案：MediaProjection 录制整个开屏过程 → 逐帧回放定位"跳过按钮首次出现的时刻"→ 自动给规则加 `actionDelay`；
- 降级方案（零权限优先）：**高频快照序列**——在检测到目标 App 开屏 Activity 时自动连续抓 N 张截图（如 500ms × 10 张），回放时人工/半自动选帧，效果等价且不引 MediaProjection；
- 录屏方案保留为可选高级功能（用户显式授权时才启用）。

### 4.3 快照分享

导出快照（截图+JSON 打包）为单文件，便于换机调试与社区互助定位问题节点。

## 5. 规则格式（M2 冻结）

```json5
{
  "version": 1,
  "rules": [
    {
      "id": "com.xxx.splash",
      "app": "com.xxx",                 // 缺省 = 全局规则
      "activityPrefix": "Ad",           // 可选：限定 Activity（粗筛提性能）
      "match": {
        "textContains": ["跳过"],
        "viewId": "com.xxx:id/skip",
        "regex": ["(?i)skip\\s*\\d"]
      },
      "anchor": { "corner": "topRight", "xRatio": 0.92, "yRatio": 0.08 },  // L4 坐标：四角锚定+比例，换分辨率不失效
      "maxAreaRatio": 0.12,
      "actionDelay": 0,
      "enabled": true
    }
  ]
}
```

- 位置变化的应对总结：**L1/L2/L3 按特征找节点，天然跟随位置**；只有 L4 用坐标，而 L4 用"四角锚定 + 比例"，同一广告 SDK 四角随机也只需把 corner 写成候选数组；
- 社区兼容评估：GKD 订阅是类 CSS 选择器体系（GPL 项目，只借鉴思路不搬代码），LiTiaotiao 社区规则是文本 DSL——M2 先定自家 JSON，M4 评估写转换器白嫖社区规则。

## 6. 已知红线与不做清单

- 不申请 INTERNET / 存储 / 位置权限，永远；保活相关的 RECEIVE_BOOT_COMPLETED / POST_NOTIFICATIONS / WRITE_SECURE_SETTINGS 属运营性权限（不碰用户数据，后者还必须 adb 手动授予才生效），不在红线内；
- 不做"自动抢红包/砍价/拉活"等灰产自动化，专注跳广告与关弹窗；
- 不上架国内应用商店（李跳跳 2023 年前车之鉴），发布渠道 = GitHub Release + APK；
- GPL 项目的代码不抄（GKD），MIT 项目（Android-Touch-Helper）可借鉴，借鉴处在 CHANGELOG 致谢。

## 7. 里程碑

| 节点 | 内容 | 状态 |
|---|---|---|
| M1 | 骨架 + L1/L2 通用引擎 + 状态/统计 UI + 零权限 | ✅ 2026-10-22（2026-10-23 首次编译打通并真机部署） |
| M1.5 | 无障碍保活（分级：静默复活 / 提醒模式，提前自 M3/M4） | ✅ 2026-10-23 |
| M1.6 | UI 二级页重构 + SQLite 分应用统计/排行榜 + 电池优化/自启动直达 + 沉浸式 | ✅ 2026-10-23 |
| M1.7 | 悬浮 Tab 信息架构（首页/设置/关于，砍保活二级页，新增关于页） | ✅ 2026-10-23 |
| M1.8 | 真·玻璃 Tab 栏（31+ 跨窗口模糊管线）+ 底部全沉浸 + compileSdk 37 | ✅ 2026-10-23 |
| M2 | per-App 规则（L3 viewId + L4 锚定坐标）+ 规则导入导出 | ✅ 0.10.0 起，0.16.x 补齐结构路径与锚点偏移 |
| M3 | 快照 + 截屏采集器 + 快照查看器 + 规则点选生成 | ✅ 0.12.0 起（takeScreenshot + 节点树 JSON + 点选生成） |
| M3.5 | 快照序列时序分析（录屏降级方案） | 未做 |
| M4 | 社区规则转换器 / 选择器子集 / OCR / 保活引导页 | 部分：保活引导页已完成（KeepAliveSettingsActivity）；其余未做 |

## 8. 当前已知缺口（截至 0.17.86）

按「会不会真的咬人」排序，不是待办清单：

1. **右上角启发式是几何猜测，不可能零风险——已于 0.17.62 停用**：它在开屏窗口内、切前台 2.5 秒内，按「右上角、小、可点击」找按钮。曾有五道约束（黑名单 / 预热 20s / 2.5s 时间闸 / 任意可滚动整页放弃 / 用户开关），但没有文本和 id 证据。0.17.33 起它不再补刀（`maxRetry=0`），判错一次最多点一下。**0.17.60 跑批两次实测误点（高德地图）**：冷启动直接进主界面时，右上角「图层入口」（`bounds=(1072,288,1204,408)`）被点中，一次冷启动点了两下；补刀判据把它拦下没有记账，但点击已经发出去了。两次观测位置完全一致，不是偶发。窗口里没有倒计时、没有广告字样——这正是「几何猜测」绕不过去的地方。**24 次冷启动只触发 2 次、成功 0 次，0.17.62 直接停用**（代码 `CornerSkipFinder` 保留，事件路径那一行已注释）。
2. **viewId 通道依赖广告 SDK 的命名**：0.17.33 起要求「SDK 前缀 + 关闭语义」双命中，`gdt_btn_download` 这类广告 CTA 不再命中；代价是 SDK 若把关闭钮命名成 `gdt_btn_x` 这种无语义名字就会漏。漏跳可接受，误点不可。
3. **测试只覆盖纯逻辑**：截至 2026-12-16，`src/test` 有 271 个用例（viewId 判定、文本长度闸、内置规则 id 契约、诊断翻译、开屏记账、规则页面匹配、核验包名判定、节点几何闸、祖先类名闸、可点祖先过大时的回退判定、右上角启发式判据与打分），跑在 `testDebugUnitTest`。0.17.80 之后陆续把「只能上真机」的判定抽成了纯函数：核验包名 → `VerifyJudge`（15 条）、`NodeScanner` 的中央区/面积/文本长度 → `NodeGates`（12 条）、`CornerSkipFinder` 的几何与打分 → `CornerGates`（18 条）、祖先类名闸 → `NodeGates.ancestorAllowed`（7 条）、祖先过大退回点自身 → `NodeGates.shouldFallbackToSelf`（4 条）；0.18.10 把服务层状态机抽出：规则闸门 → `RuleGate`（15 条）、续窗判定 → `RetryWindow`（18 条）、补刀身份核对 → `PendingIdentity`（15 条）。仍然没有覆盖的是「必须摸 `AccessibilityNodeInfo` 或真实跳转时序」的部分：BFS 遍历本身、可点击祖先查找、`findBuiltinTarget` 的同位置复核、以及整条「事件 → 命中 → 点击 → 核验」链路，这些要 Robolectric 或上设备才行。
4. **zone 对显示大小的适应性**：只处理了方向，没处理「用户改了显示大小或分辨率」导致的纵向比例偏移，靠 8%/12% 容差硬吃。0.17.33 已把扫描基准统一到 `realScreenPx()`（与记录口径一致），但显示大小变化仍未覆盖。
5. **`SkipAccessibilityService` 约 2500 行**，同时承担跳过引擎、快照抓取（约 300 行）、悬浮钮回调、保活通知、节点路径查找。坐标规则已于 0.17.72 **停用**（数据保留，引擎不再执行 `kind=point`），但文件规模仍是改动风险最集中的地方；拆分会牵动服务生命周期，暂不做。
6. **构造场景为主**：真实开屏广告的验证样本有限，主要靠快照回放与人工构造。0.17.30–0.17.32 的两次误点都是真机跑出来的——构造场景测得出「能不能跳」，测不出「会不会点错」。
7. **诊断落盘有写放大**：`EngineTrace` 每条都 flush，开屏窗口内每秒十几条。文件数与行数有限（3 份 × 300 行），但不是零成本。
8. **核验只在能复现的前提下成立**：0.17.38 起内置规则命中也会复核（同扫描器、同规则 id、同页面），但它只回答「同一个词还在不在」。如果广告本身把「跳过」画在图片里、或点击区域不是文字所在的节点，复核会一直判「还在」然后 giveup——不再虚报成功，但也帮不上把它点掉。
9. **多窗口扫描的边界**：0.17.37 起主窗口没命中时会再看最多 2 个同包窗口，但只限开屏窗口内。
10. **WebView 不是盲区（0.17.44 实测结论，推翻此前的判断）**：受控 App 里放一个 `loadDataWithBaseURL` 的 WebView，HTML 里画一个「跳过」。第一次扫描（44ms）`nodes=2 texts=[]`——DOM 还没挂到无障碍树上；174ms 后热窗口的下一次主动扫描就命中了，用的是纯文本规则（`规则=splash-common-text`），与元素的 id 无关。也就是说标准 WebView 的 DOM 是暴露的，只存在「晚到一百多毫秒」的时序问题，而 120ms 的主动扫描节拍本来就盖得住。**因此 L5 OCR 对这类 H5 开屏不必要**。仍然扫不到的只剩真正没有 DOM 的形态：视频开屏用 SurfaceView/TextureView 渲染、或 SDK 主动把 WebView 标成 `importantForAccessibility=no`。
11. **同包落地页只按 CTA 文案判**：0.17.40 起「点击后换页 + 新页面出现下载/安装 CTA」判为疑似点进广告。它是启发式：落地页上没有那几种说法（比如只放一张图和品牌名）就判不出来，会当成真跳过；反过来，如果某个 App 的确会在跳过后落到带「立即下载」的自家页面，就会少记一次。两边的代价都是统计口径，不是点击行为。
12. **「冷启动」必须确认进程真的死了（0.17.45 排查教训）**：曾一度判定微博「对第三方无障碍零事件」，理由是冷启动后引擎日志 0 行、滑动也没有。**这个结论是错的**。按「先 `am force-stop`、确认 `pidof` 为空、再从 `.SplashActivity` 启动」重测，事件正常到达：`wsc ... prev=com.miui.home fresh=true cls=com.sina.weibo.SplashActivity` → `hot-open`。之前的 0 行是因为 App 只是从后台被唤回，没有产生新的窗口状态事件。
    真正要注意的是另一件事：`freshSwitch` 要求 `prev != 当前包`。如果杀进程后桌面切换事件没被观察到，`prev` 仍是同一个包，开屏窗口不会打开——表现同样是「不跳」。用桌面或另一个 App 过一手再启动即可；日常从桌面点图标本来就是这个顺序。
13. **viewId 特征库的证据有天花板（0.17.46 复核结论）**：ARSC id 全表能回答「这个 id 名在包里存在」，回答不了「它被哪个布局用、是不是开屏那个按钮」。49 个样本里 `tt_` 覆盖 31 个包，但含 close 的 24 个 id 中只有 4 个属于真穿山甲，其余是淘宝 3D 试穿、支付弹窗取消这类业务控件——纯静态数据只能靠命名语义猜，所以 `tt_` 已移除。判断任何前缀该不该加，先问它在 `skip` 规则之外还剩什么增量。
14. **部分样本的布局 XML 根本不在 APK 里**：淘宝 1468 个 layout 资源、京东 200 个，在 zip 里找不到对应文件（重动态化，开屏走 Weex/WebView/纯图片）。这类 App 靠 viewId 静态提取天然无效，只能靠文本规则与坐标兜底。另外 49 个 APK 里 7 个资源严重残缺（京东仅 774 个 id、快手极速版 763、WPS lite 823、护眼仪 0），占 14%——基于这些包得出的「有/没有某 SDK」结论不可信。
15. **开屏可能不在目标 App 自己的包名里（小米）**：HyperOS 会把开屏交给 `com.miui.systemAdSolution` 渲染。它不是「没有广告」，是广告换了宿主，而引擎原来只认「有启动图标或桌面」的包，它两样都不满足，于是 WSC 分支整段被跳过，最后静默 return。0.17.48 用 `SYSTEM_AD_GATEWAYS` 豁免，实测能跳过（倒计时「跳过 | 3」时点击，0.4 秒回主界面）。**但只收有实机节点证据的包名**：华为、OPPO、vivo、荣耀都有各自的开屏容器，本机拿不到那些设备的节点树，凭包名猜着加等于把未验证的名字当证据。
16. **排查「某 App 完全不跳」先看 logcat 缓冲区（0.17.48 教训）**：测京东时连续三次「引擎零日志」，一度怀疑 Android 11 包可见性让 `getLaunchIntentForPackage` 返回 null。实际是 logcat 环形缓冲区被京东冷启动的 36 万字符日志冲掉了，SkipAd 的 VERBOSE 日志全被挤出去。`adb shell logcat -G 16M` 后同一操作立刻正常。同理，0.17.51 之前 `scanAndAct` 有两处静默 return（拿不到 root、热窗口内无规则），一点痕迹都不留，现在都记 `reject=no-root` / `reject=no-rule-in-hot`，且只在 `isHot` 为真时记，避免刷屏。
17. **日志的数值精度会主动误导人（0.17.52 教训）**：面积日志原本是 `(area / screenArea * 100).toInt()`，整数截断让**所有小于 1% 的节点都显示成「面积0%」**。1220×2712 的屏上 1% 是三万三千平方像素，0.99% 也有 180×180——一个完全正常的按钮，在日志里和 1 平方像素的碎屑长得一模一样。0.17.51 排查时据此判成「极小节点被误点」，差点去收紧面积闸，读了代码才发现只是打印精度。现在改打像素尺寸（`126x64`）。判断逻辑没动：`area in 1f..screenArea * maxAreaRatio` 的下限确实是 1 平方像素、很松，但收紧需要真实误点的尺寸证据，不能凭「一行可疑日志」就改。
18. **启动页自带的「跳过」会被计数（0.17.52 观察，0.17.60 定论）**：清理大师冷启动时，引擎在 `SplashAdActivity` 出现前 86ms 点了它启动页上的「跳过」（`126x64`，`规则=splash-common-text`），核验通过并记了一次 `verified`。**0.17.60 查清了两件事**：① 0.17.53 加了续窗之后，第二段的点击会覆盖第一段的 pending（引擎同一时刻只有一个 pending，核验延迟 800ms），所以「启动页记一次 + 广告页再记一次」在大多数情况下已经不会发生——这个缺口大半是被续窗顺带修掉的；② 只有第二段比 800ms 核验更晚出现（实测 360 两段间隔 493–1400ms）才会两条都记。0.17.60 给这类情况加了兜底：命中那一刻采集广告迹象（SDK 资源名前缀 / 「广告」「推广」字样 / 倒计时数字），同一 App 两秒内又 verified 一次且前一条是弱证据时，把前一条从统计里删掉。判错的方向永远是「多记」，不是把真广告撤掉。
19. **开屏可能是多段、且都在同一个包里（0.17.53–0.17.56 实测）**：360 清理大师是 `SplashActivity`（2–3.2s）→ `SplashRecommendActivity`（4.5–6.3s）→ `MainActivity`。第一段点掉时窗口关闭，第二段同包换页 `freshSwitch=false` 拿不到新窗口；时间上第二段出现时 4 秒窗口只剩 65ms。续窗一次可解决，但有两个残留风险：① 点击后主界面若恰好换了 Activity，也会触发这一次续窗，代价是多扫四秒（只有当主界面上确实有「跳过」两字才会点下去）；② 6 秒有效期是拿 360 的 493ms 定的经验值，真实 App 若第二段延迟超过 6 秒仍会漏。
20. **续窗已在真实 360 上验证成立（0.17.57 实测），但曾因跨轮残留而不生效（0.17.58 修）**：第一段点掉 884ms 后 `SplashRecommendActivity` 出现，`retry-window` 触发，第二段 `HIT「跳过」180x84` 被点掉。而 09:55 那次同样条件却一条 `retry-window` 都没有——原因后来查清了：`retried=true` 从上一轮残留下来（`onAppSwitched` 只在 WSC 的 `freshSwitch` 分支调，而 360 冷启动走 `wcc-switch` 兜底路径）。0.17.58 抽出 `resetRetryState`，两个入口都调，重跑 5 次每轮 `retried=null`。
21. **续窗可能落在主界面上（0.17.58 观察，0.17.60 改为事后学习）**：日志里出现过 `retry-window MainActivity@831ms`——点击后直接进主界面也会续窗，白开一次四秒的窗。**0.17.60 没有改「开窗时判断」**：实测第二段广告在点击后 493–1400ms 才出现，任何提前收窗都会把真广告一起漏掉。改成了事后学习——同一页面连续两次作为续窗落点、整轮零命中，才不再为它开窗（`plain-act learn` → `retry-skip-plain`），命中一次立刻作废。学习键要求是可用类名（`android.widget.FrameLayout` 这类控件类名直接拒收，否则整个 App 的页面会共用同一个「空窗」标记）。首次仍会白扫四秒，之后不会。
21. **百度 mobads 的开屏按钮在独立窗口里，靠多窗口扫描才能找到（0.17.57 实测）**：360 清理大师的开屏是百度 mobads 的短剧推广，「跳过」在**左下角**、灰色圆钮、无倒计时。主窗口的无障碍树长期只有 1 个节点（`nodes=1`），按钮根本不在那里；是 `win-scan` 在另一个窗口里找到的（`win-hit → HIT「跳过」120x120`）。**如果只扫主窗口，这类广告永远跳不掉。** 这也解释了此前多次「扫满 17 次全部 no-match」：不是没广告，是广告在别的窗口里。
22. **360 自身会因百度 SDK 崩溃，与跳过动作无关（0.17.57 观察）**：用户手动点跳过时 360 崩在 `com.baidu.mobads.sdk.api.SplashAd.destroy` —— 广告关闭后百度调 `cancelVibration`，而 360 没申请 `VIBRATE` 权限，抛 `SecurityException` 自杀。同一轮里我们自动点的那几次，360 进程存活、无 FATAL。这是 360 集成百度 SDK 的缺陷，不要因为它去改跳过的实现。
23. **续窗状态分散在三个 Map，清理入口却有两个（0.17.58 教训）**：`lastHitAt`、`lastHitAct`、`retriedAfterHit` 三份状态，但「新一轮」有两个入口——WSC 的 `freshSwitch` 分支（走 `onAppSwitched`）和 `wcc-switch` 兜底路径。只清前者，续窗在后者进来的每一轮里都是死的。**以后往续窗里加任何状态，必须同时确认两个入口都清**，否则就是一个只能靠日志看出来的静默失效。
24. **统计写入会整段失效，进程重启后自愈（0.17.62 观察，根因未定位；0.17.82 起有埋点）**：2026-11-03 12:26–14:52 期间 10 次 `verified` 全部没有写进 `skipad.db`——「最近记录」最新一条停在 12:05，累计次数一直停在 37；`DaxiaojieIo` 没有任何 `stats-insert failed`。14:53 `force-stop` 进程后恢复。**0.17.82 追查到的关键事实**：`SQLiteDatabase.insert()` 写失败时不抛异常、只返回 -1，异常被它自己吞掉并打在 `SQLiteDatabase` 这个 tag 上——所以「一句失败都没有」本身不能证明写入成功过。现在三处补了痕迹：`insert()` 检查返回值并重试一次（间隔 50ms）、失败时服务侧记 `stats-insert-fail <pkg> 「<detail>」`（同时进 `decision.log`）、`Io` 对「排队超过 3 秒」「单任务超过 5 秒」告警（单线程队列里排队的任务原先一行日志都不会留）。根因仍未复现；下次出现时先看这三行，能立刻区分「线程被堵」还是「写被拒」。复现工具：`tools/soak-stats.py`（循环冷启动目标 App，逐轮统计 `verified` / `stats-insert-fail` / 排队超 3 秒 / 执行超 5 秒四列）。
25. **服务重连后的 20 秒预热期内，系统容器广告必然漏跳（0.17.62 观察，0.17.63 只放行容器）**：`SERVICE_WARMUP_MS` 期间 `freshSwitch` 一律为 false，WSC 与兜底两条都进不去，日志表现为 `wsc ... fresh=false` 且零扫描。0.17.63 起 `SYSTEM_AD_GATEWAYS` 内的包（当前仅小米容器）在预热期放行，因为容器页只有开屏按钮、没有正文误伤面；普通 App 仍照旧拦。**如果以后要给别的包加豁免，必须有「该包页面上不存在可误点的正文控件」的证据，不能因为漏跳就放宽**。
26. **`uiautomator dump` 会解绑并重建无障碍服务，重建后进入 20 秒预热期（2026-11-03 实测）**：只做一次 `uiautomator dump`，日志立刻出现 `service-unbind`；随后冷启动任何 App 都是 `wsc ... prev=null fresh=false`，整轮零扫描。这条推翻了 0.17.62 回归里「猎豹 r1 漏跳是未知服务重连」的归因——那次是脚本每轮读统计（`dump`）自己造成的。**做批量验证时，读数与启动必须隔开至少 20 秒**，否则测出来的全是预热期行为；不读数的批量（如 `run-splash-batch.py`）不受影响。真实场景里重启、系统重绑、覆盖安装同样会触发重连，所以 0.17.63 的容器放行仍然有效，只是不是那次漏跳的原因。
27. **图片型开屏在无障碍层无解（0.17.77 实测）**：微博的肯德基开屏把「跳过」画在图片里，扫描时业务节点只有 31 个、没有该文本，3 轮冷启动 0 命中。同批 360 清理的文字型「跳过」3 轮 2 次成功：一次 7ms 首点、一次 3248ms——后者不是引擎慢，广告页本身 3 秒才出按钮，引擎连扫 12 次等到它出现。与第 8、14 条同源，只能靠 OCR 或坐标，前者未做、后者已明确不做。
28. **备份包含快照页面的文字（0.17.78 起导出前提示）**：`Backup` 只打 `meta.json` + `tree.json`，不含截图；但 `tree.json` 存了整页节点的 `text` / `desc`。用户在聊天、账单、验证码页面抓过快照时，这些文字会进入备份 zip。0.17.78 起导出前弹确认框说明，文件本身仍在应用私有目录，风险只发生在用户主动分享之后。
29. **「内置默认词」开关是文字型广告的总闸（0.17.80 真机实测）**：开关为 false 时词表扫描器只装用户自建词，页面上明明有可点的「跳过」也一律 `scan ... no-match`，从日志看和「引擎坏了」没有区别。**排查顺序必须是先看开关再看规则**：`EnginePrefs.builtinWordsEnabled()` 缺省 `true`，被关掉只可能是本地存了 false。开关改动即时生效（`kwScanCache` 的键含开关状态），不需要重启服务，也不需要重装。
30. **同一个 App 的开屏素材可读性并不稳定（0.17.80 实测）**：360 清理三轮里有一轮主窗口 `nodes=1`，当帧是拼多多素材、文字「跳过」在右上角可见，但无障碍层读不到，多窗口扫描也没有命中；另两轮正常命中并 `verified`（首点 3702ms / 3363ms）。与第 21 条同源——百度 mobads 的按钮在独立窗口里，能否读到取决于这一帧有没有把子树挂上来。**验收不能只跑一轮**，单轮「没跳」不足以判定引擎失效。
31. **adb 注入触摸在 MIUI 上会被随机丢弃（0.17.80 测试方法学）**：同一坐标 `input tap` 连点三次，可能只有一两次真正到达；`MIUIInput` 对成功和失败都只打一行 `Input event injection from package: null action ACTION_DOWN/UP`，**判据是后面有没有跟 `[MotionEvent] publisher ..., channel '<window> (server)'`**。批量点击脚本必须「点完回读状态」，按「点过就算」会得出错误结论——本轮就因此误判过一次「通知栏抓取按钮失效」（3 次点中 2 次成功，失败那次同坐标再点即通；点通知标题区也能兜底，因为整块 RemoteViews 绑的是同一个 PendingIntent）。
32. **`force-stop` 会摘掉无障碍且不自动恢复（0.17.80 教训）**：停进程后包变 `stopped=true`、`enabled_accessibility_services` 直接变成 null，服务不再被绑定，静态广播与 `BOOT_COMPLETED` 同时失效，直到应用被手动打开一次。本轮为了应用深色模式停了一次进程，结果服务掉线。**做界面回归不要用 force-stop 换配置**，直接 `am start` 或等配置变更重建即可；恢复用
`settings put secure enabled_accessibility_services <pkg>/<cls>` 写回清单，再 `am start` 一次清掉 `stopped`。

33. **「锁父容器」（`SkipRule.parentNames`）是收紧项，代价是改版即失配（0.17.85）**：
    从 GKD 的选择器里只取了「爹是谁」这一层——命中节点的祖先类名必须包含指定短名，向上看 6 层。
    它要解决的是「同一个词、甚至同一个含 close 的资源 id，可能既是淘宝 3D 试穿的业务控件，
    又是广告 SDK 的退出按钮」，静态分析回答不了归属，看父容器能（第 13 条的正面解法）。
    **默认不在任何规则上启用**：只有用户在快照确认框里点「锁父容器」才写入 `parentCls`，
    此时规则描述会显示「锁定父容器 X」。祖先读不到时**按不通过处理**，方向与全局一致。
    注意它是双刃：App 改版换容器类名 → 这条规则静默失效（漏跳，不会乱点）。

34. **可点祖先是整屏容器时，退回点命中节点自身（0.17.86，借鉴 autoskip）**：
    不少 App 把根布局设成 `clickable` 实现「点空白关闭弹窗」，开屏页的「跳过」就挂在这层容器下，
    于是可点祖先 = 整屏 → 面积闸判掉 → 连带把真按钮一起放弃，日志只写「超出面积上限」。
    现在改为：祖先超限而命中节点自身合规时，点节点自身（命中日志带 `(祖先过大→点自身)`）。
    安全性来自方向一致——点几十像素的小控件一定落在按钮上，点整屏容器中心才会落到随机内容；
    两边都超限仍然放弃。触发面受 `kwSc` 只在开屏窗口存在的限制，非开屏页不受影响。

35. **Android 13+ 侧载应用的无障碍开关是灰的，不是 App 坏了（0.17.86 补引导）**：
    系统对非应用商店安装的应用默认拒绝无障碍权限，开关点不动、弹「已拒绝」。
    解法四步：先点一次灰开关让它记录尝试 → 进应用详情 → 右上角 ⋮ →「允许受限制的设置」→ 回来就能开。
    首页在「设置里没开」时显示这段说明并给出「打开应用详情页」按钮。
    **用 `adb install` 装的应用有时不出现这个入口**，需要卸载后从文件管理点 APK 重装一次。
    这条不是我们能绕过的限制，只能把路径指清楚。

    **2026-11-15 实测（ac250e7d / Android 15，0.17.86）**：显示侧与按钮跳转都验过。
    关掉无障碍后首页文案与「打开应用详情页」正常出现、布局无空白；点按钮落在 MIUI 自家的
    「大小姐 · 0.17.86」应用信息页，右上角 ⋮ 确实在文案说的位置，四步指引与本机 ROM 一致。
    验证时会撞到两条坑：（a）只清 `enabled_accessibility_services` 会被
    `KeepAliveJobService` 在包被拉起瞬间补跑写回，2 秒内复原，必须先 revoke
    `WRITE_SECURE_SETTINGS` 才复现得出来；（b）`pm disable` 对发布版应用报
    `Shell cannot change component state`，停不掉这个 Job。

36. **页内广告弹窗用几何+上下文判定，不并进内置词表（0.17.89）** ——
    **【已删除，仅作历史记录】`core/PageAdScanner` 整条页内自动几何通道已在 0.18.14 删除**
    （连同 `findClose`/`findBannerClose`/`findUpdateCancel`/`findSelfDrawnClose` 与探针）；
    当前版本页内弹窗**只认手动快照建的规则**（节点/路径/像素），无用户规则时不动作。
    下面与后续演进表（0.17.90–0.18.5）描述的行为在当前版本都不存在，留档只为看懂旧日志与旧版行为：
    App 内的广告弹窗大多没有文字，只有一个 X。把「关闭」加进内置词会误伤一切业务弹窗
    （「设置已保存」「今日推荐」全都叫关闭），所以另起一条通道 `core/PageAdScanner`：
    容器 ≥ 22% 屏 + 角部小 X（2.5%~16% 短边）+ 容器内有广告迹象（广告词 / SDK 前缀 /
    图片 ≥ 35%），再加危险词一票否决（权限、支付、实名、登录、密码、验证码、隐私）。
    只在开屏窗口之外、用户规则未命中时跑，冷却 10 秒、每页 1 次。
    **代价是概率性的**：活动页、会员页的 X 与广告 X 同形，可能被关掉；所以默认开、
    可一键关，且每次点击都写 `page-ad-hit` 日志留证据。
    激励视频也在这条通道里被关——用户明确不需要奖励；若要保留，把「领取奖励 /
    5s 后获得」加进危险词即可。

    **后续演进（0.17.90–0.17.98，真机采样逼出来的）**：

    | 版本 | 补充 | 起因 |
    |---|---|---|
    | 0.17.90 | 角部判定加下沿 25%；容器上限 88% 屏 | 淘宝消费券弹窗，圆圈白 X 在左下角 |
    | 0.17.91 | X 的位置从硬闸降为排序加分 | 用户纠正「X 位置固定」是错的 |
    | 0.17.92 | `isAdjacent` 几何紧贴，支持「X 与卡片是兄弟节点」 | 实拍：灰圆白 X 浮在红卡下沿外侧 |
    | 0.17.93 | 纯图通道（容器文字 ≤6 且图像 ≥40%），媒体类扩到 Video/WebView | 用户：主流弹窗根本没文字 |
    | 0.17.94 | 宽高比 0.70~1.43 | 之前「圆」这个特征一次都没判过 |
    | 0.17.95 | `isListLike`：容器直接子节点 ≥3 且面积 ≥12% → 判列表页放弃 | 小米商店「免费无广告看热门短剧」卡片被误点 |
    | 0.17.96 | 业务词表 + `hasPageControl`（容器含 EditText/SearchView/RecyclerView 放弃） | 淘宝首页「红包签到」被误点 |
    | 0.17.97 | `findBannerClose` 横幅通道：满宽 85%、高 2.2%~12%、**贴顶/贴底 20%** | 淘宝消费券横幅只有 4.3% 屏高，进不了 22% 门槛 |
    | 0.17.98 | `bannerProbe` + `strip-miss` 日志（同包 10s 一条） | 京东红包条不关却没有任何日志可查 |
    | 0.17.99 | `looksLikeSplashSkip`：页面出现「跳过 / 跳过 3 / skip」整串文本时整页让给开屏通道 | 用户要求区分「开屏带跳过文字」与「页内圆圈 ✕ 无文字」；`CLOSE_WORDS` 含跳过是历史破口 |
    | 0.18.0 | `looksLikeMainPage`：内置「跳过」文本规则在主界面/列表页/输入框页一律不点（节点 >40 或含滚动容器/输入框） | 用户：开屏跳过规则不能误碰页内跳过关键字；开屏窗口是 4 秒时间窗，这 4 秒里页面可能已是首页/引导页 |
    | 0.18.2 | `findCloseProbe` + `page-ad-miss` 日志（`shapes/words/pick/rej` 计数，同包 10s 一条）；`shapeOkOf` 抽公共 filter | 页内几何通道在真实 App 0 命中且静默，无法知道「没候选」还是「被闸拦」 |
    | 0.18.3 | `findSelfDrawnClose` 新通道：desc 含「弹窗」+ 面积 ≥20% 屏 + 子树无任何 clickable + 无危险词 + 无字方形 ImageView 在 22–88% 祖先角部 → `dispatchGesture` 点中心 | 抖音商城「狂欢季消费券」弹窗：12 节点全 clickable=false，✕ 是不可点 ImageView、文字全是图 |
    | 0.18.4 | `findBannerClose` 无广告词路径：容器子树有 `banner` 语义 viewId + 唯一 close 语义 viewId 的 ✕（宽高比放宽到 `BANNER_CLOSE_MAX_ASPECT=1.60`）；`bannerProbe` 加 `banner=` 字段 | 小米商店「种果树，领水果」自营横幅：无任何广告词，✕=`orchard_banner_close` 96×66（宽高比 1.455），卡片 7.5% 屏（用户：自营推广弹窗也算广告，要自动关） |
    | 0.18.5 | `findUpdateCancel`：升级标题词 + 可点升级 CTA + 唯一取消类按钮（精确「取消」优先），无危险词/页面控件/WebView；命中点取消（tag=update-cancel） | 用户：各类 App 的升级弹窗也算广告，识别取消按钮；迅雷 `XUpgradeActivity`「发现新版本 / 取消 / 安装」 |
    | 0.18.6 | 按 codex 全量审查修 P0×2 + P1×10：`ClickPerformer` 去无条件祖先冒泡；`findClose/findBannerClose` 单候选也要求 close 语义（`noSem` 拒绝）；`NodeGates.buttonAncestorAllowed`（宽≤4×、高≤2.2×）；`PendingSkip` 记 `winId/类名/矩形桶/action` 并复核；`ACTION_BACK` 不补刀；`zoneMismatch` 整条停用；`hasAdEvidence` 数字须配「跳过/关闭」；`gate`/`commitGate` 拆分；页内补扫加全局冷却/pending/页面指纹（变化重排≤2 次）；`NodeFactsCache` 每次扫描清、TTL 400ms；`findSelfDrawnClose` 须有广告词或 SDK 前缀；同包其它窗口补 `inAppPage` 闸 | 审查报告 `Skip-代码审查报告-codex-20261215.md`；探针回归发现其它窗口路径漏闸 |
    | 0.18.7 | 剩余 P2×11：EngineTrace 后台单线程批量写+有界队列；诊断导出隐私确认；升级弹窗精确短语+危险词补删除/卸载+整页不认；删 typeWindowsChanged 声明；页内计数按命中位置桶；备份两段式(先校验后提交+manifest 必填+回滚)+RestoreResult；Store 读改写同锁；Keyword 导入规范化；onDestroy 清回调；S1 补刀要求 Activity 已知且一致 + 续窗只给类名像开屏的新页 | codex 审查 P2/P3 + 探针 S1 回归（`PROBE main skip clicked`） |
    | 0.18.8 | P2-22 轻量：`activeScan` 在事件扫描后 120ms 内跳过（`ACTIVE_SCAN_GAP_MS`）；`NodeFacts.children` 缓存子节点列表，`NodeScanner` BFS/兄弟枚举复用（单次扫描内第二次遍历不再重复 getChild） | 用户问 P2-22 重构收益；单次扫描共享快照的低风险等价实现 |
    | 0.18.9 | 规则作用域闭环：`SnapshotStore.Meta.splash` + `SkipAppRule.splashOnly`（开屏/页内/旧规则三态）+ `RuleStore.phaseMatches`，`nodeRulesAsScannerRules`/`pathRules` 按阶段过滤，`scanAndAct` 把 splash 纳入 userScannerKey | 用户三条不变量：开屏规则不碰页内、页内规则不碰开屏、规则只对采集 App 生效 |
    | 0.18.11 | 主界面闸贴角例外：`NodeGates.cornerSkipButton`（贴右 ≤2% 屏宽 + 顶边 ≤6% 屏高 + 宽 ≤40% + 高 ≤16%），主/同包其它窗口两处 `inAppPage` 分支均放行贴角跳过钮，日志 `splash-text-corner` | 京东开屏广告是 MainFrameActivity 里的全屏浮层（首页 RecyclerView 同树 114 节点）→ 被 `splash-text-in-app` 拒掉，连续几次都没跳过；快照实测「跳过」desc，bounds (937,0) 263×285 |
    | 0.18.12 | 像素规则 `kind=pixel`（`core/PixelMatcher`）：模板=半边长 3% 屏宽的方块→12×12 亮度签名（Base64），在记录点 ±10%W/±8%H 内 2px 步长积分图搜索，单格容差 36、命中格占比 ≥0.90；`RuleStore.pixelRuleBelongs`（app 精确相等 + 阶段 + kind + 字段齐全）；快照详情页长按取点建规则；引擎 no-hit 时截图比对→命中过 gate→dispatchGesture，1s 后二次截图核验；快照预览画布只认截图尺寸（`SnapshotViewport`：淘宝 ViewPager 离屏节点 r 到 21664，旧 `max(meta.screenW, nodeMaxR)` 把预览压成 130px 细线），节点框按图像区域裁剪、列表隐藏离屏节点 | 淘宝「超级吃货卡」弹窗由 Surface/WebView 自绘：uiautomator dump 126 节点全是首页，弹窗文字与 X 零命中，添加规则选不中 X；用户要求像素通道只对指定 App 生效；12:36 新抓快照（310 节点）预览变细线实测 |

| 0.18.36 | viewId 匹配只认资源名本体（真机探针 D2 回归）：`SkipRule.viewIdHit` 先 `substringAfterLast('/')` 再去大小写匹配——完整资源名 `包名:id/条目名` 的包名片段不再当证据（探针 `com.test.splashprobe2:id/iv_close` 被 `splash-close-viewid` 误点）；单测 326→327 | 0.18.35 真机回归 16 场景 15 PASS/1 FAIL（D2）；0.18.24 新增 splash-close-viewid 起潜伏，凡包名含 splash / SDK 前缀的 App 同受影 |
| 0.18.37 | 2026-12-24 实测修复两处：①无文字开屏页证据——NodeGates.bareFullscreenSplash（节点 1–4、无任何文字、根节点 ≥90% 屏、非主界面）接入 anyWindowBareSplash → splash-evidence / 漏跳回执 / 自动快照（UC 实测 nodes=2 texts=[]，三条旧证据全空导致漏跳无回执无快照）；②预热期放行「从桌面切进 App」——SwitchFreshness.isFreshSwitch 新增 prevIsHome，handleEvent WSC / WCC 兜底 / enterHotWindow 三处同口径（实测服务重连后 20s 内 4 次 switch-blocked reason=warmup 整轮零扫描）；单测 327→329 | 2026-12-24 22 App 开屏实测：6 个命中 verified，UC 浏览器广告页 3 次 scan no-match nodes=2 texts=[] 后自动跳第三方 |
| 0.18.39 | 漏跳的无文字开屏页「下次自动采集」：`core/AutoRuleCapture`（两帧亮度差，8px 块、阈 40，只看右 55%×上 25%，包围盒 ≤30%W×10%H → 归一化中心）；服务 `splash-evidence`+bare → `maybeAutoRuleCapture`（同 App 30 分钟一次，两帧截图间隔 800ms、4px 下采样）→ `auto-rule-captured` 存点（`EnginePrefs.autoClickPoint`）；开屏 bare 页 → `auto-rule-click` 点该点 → 1.2s 后 `verifyAutoRule`（仍在 bare 页 → `auto-rule-failed` 停用）；`armPendingCapture` 改为轮询 `hotAdEvidence`（650ms×≤5）再拍快照，修「UC 快照抓在 hot-open 650ms 白屏帧」；单测 332→335 | 2026-12-24 实测：UC 自动快照（21:35）整张白屏无法取点；0.18.39 真机 UC 3 轮 round1 `auto-rule-try`→`auto-rule-nopoint`（两帧无变化），自动采集成点待续 |
| 0.18.40 | 自动采集三处修正：①触发不挂 bareLike——`splash-evidence` 任一来源（实测 UC 白页阶段 `ad=true`：`bare=false img=false ad=true`）都进 `maybeArmAutoRule`，证据日志补 `bare/img/ad`；②修 `autoRuleTryAt` 首试被拦（`last=0` 时 `now-0 < 30min`，开机 30 分钟内永不采）→ `last>0L && …`；③采集不跟开屏窗口一起关：`autoRuleUntil = now + 4000ms`、`AUTO_RULE_MAX_SHOTS=8`、逐帧与上一帧比（`AUTO_RULE_SHOT_GAP_MS=400`），不再只拍两帧（UC 证据常在 +2.2~3.6s、窗口只剩 0.4s） | 2026-12-25 07:17 UC round3：`splash-evidence … ad=true` → `auto-rule-try` → shots=7 → `auto-rule-nopoint`（4 秒 7 帧没找到变化块，待查：帧是否全白/包围盒过大） |
| 0.18.41 | 自动采集两处：①命中/点掉后停采（`onShot` 开头 `hotHitCount > 0` → `auto-rule-stop`，不再白拍、不跟核验抢截图配额）；②`onFail` 按 `AUTO_RULE_FAIL_BACKOFF_MS=900ms` 退避重试（`shots` 不涨，在 `autoRuleUntil` 内），修 takeScreenshot code=3 限流；`AUTO_RULE_MAX_SHOTS 8→10`；单测仍 335 | 06:45 六 App 实测：知乎/微博/爱奇艺 `auto-rule-shot-fail code=3`；去哪儿命中后多拍 5 帧；爱奇艺 2/3 轮「关闭」240x108 被 `splash-text-in-app` 拒（漏跳待修） |
| 0.18.51~0.18.58 | 页内自动通道：0.18.51 `findPageInAutoTarget`（升级弹窗标题词+关闭钮 / 横幅容器 ad/banner 语义+子树唯一关闭钮；60s 冷却；文字规则不进页内）；0.18.52 挪进「无规则早退」分支（原为死代码）+ ad 容器 token 收紧；0.18.53 诊断 `page-scan/page-adc/page-upg`；0.18.54 切 App 后 2.5s/5s 定时补扫 `pageInAutoScan`；0.18.55 扩到同包其它窗口；0.18.56/57 诊断 `page-ids`（全窗口 ad/banner viewId）；0.18.58 页内漏跳回执+自动快照（`treeHasAdEvidence` → `page-miss-capture` 24h/App 一次 / `page-miss`） | 真机：百度升级弹窗 `page-hit「关闭」规则=page-upgrade-close`（唯一真实命中）；微博横幅：0.18.57 曾据 page-ids 空判「不在无障碍树」→ 10:39 更正：page-ids 只收 ad/banner viewId；scan 样例见 com.sina.weibo:id/close、rp_container_rl 在树里（close clickable=true 1064,2126–1190,2198），page-scan hit=null 因容器 rp_container_rl 无 ad/banner token 被 isAdContainer 筛掉；微博「点击领红包」挂件 ✕ 点了不关（手动 tap 也不消失）；美团外卖 banner_placeholder closes=0；360 `page-miss` 已触发（快照额度占用未 capture） |
| 0.18.59 | 负向词 `NEGATIVE_HINTS` 补「定位」（0.18.58 页内回归 31×3 发现 58同城 r1 把首页定位弹窗的「关闭定位提示」66x66 当开屏关闭点掉，no-ad-evidence） | 0.18.59 真机 58同城 3 轮：r2 `reject=「关闭定位提示」疑似教程/引导/登录类` 被拦不再点；头条极速 r1 仍 `HIT「跳过广告」verified`；单测 335 |
| 0.18.59 补充实测 | 页内像素通道四段验通 + sweep59 全量回归 + 测试残留清理 | 知乎登录页普通弹窗：pixel-hit score=1.00 at=(83,183) → pixel-verify ok tries=1 → pixel-miss best=0.896；sweep59 31 App×3 轮 20 verified / 7 App、hit 22、无新误点、page-hit 0、page-miss 10、无 page-miss-capture；测试像素规则 bc652476/9e783dad、测试快照（微博 10:36/10:35、知乎 11:06）、抓取悬浮窗、appops SYSTEM_ALERT_WINDOW 已还原 |
| 0.18.60 | 页内自动通道去文字判据：`findPageInAutoTarget` 删「升级弹窗」分支（`有新版本`/`发现新版本` 标题词 + `findCloseNear`）；`collectClosesIn` 只认 viewId token `close`/`dismiss`/`skip`（不再认 `关闭`/`×`/`✕` 文案与 desc） | 页内不依靠任何文字识别（广告会伪装成升级弹窗），升级弹窗走用户快照规则；百度 `page-upgrade-close` 命中不再出现；`treeHasAdEvidence` 文字证据仍只用于漏跳回执/快照取证（不点击）；versionCode 232，单测 335 |
| 0.18.61 | 白屏不再当广告证据：`bare` 只当候选，截一帧确认非空白页（mean 21..244）才算；强证据 imgLike/adEv 不变；每轮热窗口最多截一次 `bareShotPkg` | 无开屏广告 App（作业帮/知乎/去哪儿/西瓜/大众点评）不再因 bare=true 被 miss-auto-capture 抓快照；UC 无文字开屏页（有画面）仍成立；versionCode 233，单测 335 |
| 0.18.62 | 回执/自动快照的证据门槛：新增 `hotMissEvidence`——`imgLike` 直接算；`adEv` 须 `!inAppPage(root)` 才算，否则 `splash-evidence-weak-main` 不记回执/不抓快照（`hotAdEvidence` 不变，evAllow 仍用） | 豆包输入法设置页（inAppPage=true +「已关闭」文本+数字）不再 splash-miss；爱奇艺 evAllow 不受影响；| 0.18.63 | bare 截图证据加「本轮已见文字页」门槛：新增 `hotSawText`（`enterHotWindow` 复位）——`scanAndAct` 没命中时 `treeHasAnyText(root)` 置 true，`maybeBareEvidenceByShot` 截图通过也打 `bare-shot-text-skip`、不置 `hotAdEvidence`/`hotMissEvidence` | sweep62 的 5 次 splash-miss 误报（小米社区3 / 去哪儿1 / 大众点评1）消掉；无文字开屏页仍成立；| 0.18.64 | 页内「遮罩弹窗」图像治理：`OverlayGate`（亮度画像/遮罩判据）+ `ShapeFinder`（整屏找圆形 ✕）+ 服务页内每 2.2s 截屏，遮罩 → ✕点击 / 返回键 → 1s 后核验（`overlay-ok/fail`），失败 60s 冷却 | 淘宝飞猪礼包弹窗真机 `overlay-ok action=shape`；sweep64 verified 21 轮/9 App，overlay 0 误触发；| 0.18.65 | 返回键兜底实测 + `ShapeFinder.MIN_SCORE=35`（文字 ✕ 字形 21.7 分误配拦下）+ 规则页「页内遮罩弹窗治理（图像）」开关（`overlay_watch_switch`，默认开可关） | 模拟器 overlay_nox：`overlay-trigger action=back` → `overlay-ok action=back before=124 after=240`；开关关 → 0 条 overlay 日志；| 0.18.66 | 页内遮罩监控自驱动循环 `scheduleOverlayTick`（静态页无事件也拍；`exitHotWindow` 起循环）+ `overlayGapFor`（切 App 前 30s 2.2s/张、之后 6s/张）+ 熄屏不拍（`PowerManager.isInteractive`） | mock 静态页：hot-close 后 41.0 首拍、2.2s 一拍到 05.36、之后 6s 一拍；`overlay-budget count=10` → reset；overlay_nox 复测 `action=back` → `overlay-ok` 不变；sweep66 verified 20 轮/8 App，overlay-shot 136、overlay-trigger 1（大众点评登录弹窗 → back → overlay-ok）、无新误点；| 0.18.67 | 收窄遮罩治理副作用 + 形状泛化：`OverlayGate.isLoginLikeActivity`（登录/账号页不处理）；找不到 ✕ 不再按返回键（`overlay-nox` 只记不动）；`ShapeFinder.findPlainX` 纯 ✕（无圆环）（分数 ≥100、亮格占比 ≤55%）；`find()` 先圆环后纯 ✕ | 模拟器 overlay_nox → `overlay-nox` 不动手；overlay_plainx → `action=shape kind=plain score=209` → `overlay-ok`；sweep67 verified 25 轮/9 App、overlay-trigger 0（无新误点）；| 0.18.68 | 形状匹配只认弹窗区：`ShapeFinder.popupZone`（行 p90≥230 亮行 → 高 ≥6%H、宽 ≥25%W 亮块、取离屏幕中心最近 → 外扩 4%W、向下 22%H）+ `cornerZone`（x≥70%W、y 4.5%~20%H）+ 输入法弹出跳过（`isImeVisible`） | 弹窗区外正文 ✕ 不认；`find()` 弹窗区（圆环→纯 ✕）→ 右上角小区；sweep68 verified 20 轮/8 App、overlay-trigger 0；单测 356；| 0.18.69 | 真机误点修复：`findRoundXIn` 加 `CENTER_MIN_DIFF=25`（圆心−轴心）；`overlayPrevAct` + `overlay-act-skip`（换 Activity 前后帧差不判遮罩）；`saveOverlayDiag`（判定帧存 filesDir/diag，`overlay_*` 留 12 张） | 淘宝直播首页过渡帧两次误配（79.9 @306,1046 / 168 @754,1206）点击进直播间 → 复测 overlay-act-skip 无 trigger；mock 复测通过；sweep69 verified 22 轮/8 App、overlay-trigger 0；单测 357；| 0.18.70 | `saveOverlayDiag` 落盘后补 `overlay-diag-saved <pkg> tag=… bytes=…` 日志；真机补验输入法跳过（高德搜索 `overlay-ime`）+ 模拟器新场景 `overlay_plainx_corner`（右上角小区 kind=plain 256.5 → overlay-ok） | mock `overlay_nox` → `overlay-diag-saved … bytes=120769`；`overlay_plainx_corner` → at=(1086,354) → `overlay-ok`；只加一行 traceV，未复跑 sweep；| 0.18.71 | `saveOverlayDiag` 改存 `getExternalFilesDir(null)/diag`（/sdcard/Android/data/<pkg>/files/diag，adb pull 可取）；验证 pull 到 1220×2712 PNG | mock corner trigger → `overlay-diag-saved tag=trigger bytes=74596` → pull 成功；mock nox → `tag=nox bytes=119080` → 外部目录可见；观察到一次 act-skip 吃掉 nox（WSC 晚到，重跑正常）；| 0.18.72 | 彩色卡片：`OverlayGate.profile` 加 `centerPlateau`（16 级亮度箱最大占比，起点≥90）；looksOverlay 亮卡 = `centerBright≥0.18 \|\| centerPlateau≥0.35`；`popupZone` 阈值相对化 `min(绝对, max(115, 均+40))`；`findPlainXIn` 加圆心亮点闸 `CENTER_MIN_DIFF` | 真机红包签到绿卡→`overlay-trigger kind=round 188.9 at=(1126,202)`→`overlay-ok`（点中小程序胶囊◎）；「¥3.05」白卡误点（plain 132.6）被圆心闸拦；sweep69 离线 465 对：朴素相对 +7 对（不可取）→ plateau 仅 +1 对无命中；sweep72 verified 25 轮/9 App、overlay-trigger 0；单测 360；| 0.18.73 | 页内删除、只留开屏：删 OverlayGate/ShapeFinder（文件+单测+资源）、overlay 监控与字段、页内自动通道（pageInAutoScan/findPageInAutoTarget 等）、规则页 overlay 开关；`phaseMatches` 只认开屏（splash && splashOnly==true）；`scanAndAct` 非开屏直接 false | sweep73 verified 23 轮/9 App、overlay/page 全 0；单测 335；| 0.18.74 | 页内清理彻底：删规则页旧规则迁移提示与字符串（legacy_phase_*/rule_phase_*）、规则摘要不再显示阶段、`RuleStore.read` 只留 `splashOnly==true`（旧页内/旧规则丢弃）、删 `legacyPhaseRules`、快照规则统一 `splashOnly=true`、README 只描述开屏 | 单测 334；| 0.18.75 | 快照规则只认开屏快照：`SnapshotDetailActivity.confirm()` / `createPixelRule()` 在 `meta.splash != true` 时拒绝并 Toast；`scopeNote()` 同提示（防页内快照落成开屏规则） | 单测 334；0.18.74 真机墨迹 HIT→verified；versionCode 247 |
| 0.18.50 | `AUTO_RULE_ENABLED=false`（无文字开屏页自动采集默认关闭，无正例/两次误采）→ 只走漏跳回执+自动快照+用户建规则闭环；0.18.50 回归 3×31：19 轮 verified/10 App，无回归 | UC 等无文字开屏页不再自动采集 |
| 0.18.49 | 清旧自动点版本号 2→3（服务启动再清一次，清掉 0.18.47 之后采的 360 误采点 612,196） | 21:34 复测 360 仍 auto-rule-click 612,196 |
| 0.18.77 | 删除「自动采集」整条代码（0.18.50 已停用；0.18.75 测试 0 触发 0 误采）：删 `core/AutoRuleCapture.kt` + 单测、服务 `maybeArmAutoRule`/`autoRuleShot`/`autoRuleDims`/`autoRuleLum`/`maybeAutoRuleClick`/`verifyAutoRule` 与 9 个 `AUTO_RULE_*` 常量/3 个字段/2 个调用点、`EnginePrefs.autoClickPoint` 等 3 个函数；保留 `clearLegacyAutoPointsOnce`（阈值 3→4）与新的 `meanLumOf(bitmap)` | 单测 334→331；lint 无 issue；versionCode 249 |
| 0.18.76 | 页内残留清理（纯清理，无行为变化）：代码/单测里「页内」字样 55 处→0；UI Toast/说明去掉「（页内已下线）」；删 0.18.51/52/54/64 的孤立空注释；日志 `demote-page-skip`→`demote-skip`（EngineTrace/Diagnosis 同步）；清编译告警：`gate()` 重复 COOLDOWN 分支、WSC `else if` 重复死块、恒真条件与多余 `?.`；design.md 里 18 处被写坏的字面换行转义符还原为换行、0.18.49/0.18.50 两行挪回版本表 | 单测 334；lint 无 issue；versionCode 248 |
| 0.18.48 | 自动采集收紧：①`if (!inAppPage(root)) maybeArmAutoRule`，主界面不采（`auto-rule-skip-mainpage`）；②`AutoRuleCapture.locate` 包围盒宽高都须 ≥2 块（拒 18%x2% 细条） | 18:45 360清理 evid 截图证实采到首页顶部标题栏（cap_1798195501766，.temp\splashtest\evid360\cap360.jpg），第二次误采；21:23 复测 6 轮样本无效（4 轮无窗口日志） |
| 0.18.47 | 白屏/黑屏帧不采自动点：`autoRuleShot.onShot` 得点后看整帧 `meanLum`，≥245 或 ≤20 → `auto-rule-blank-skip`（UC (1108,228) 是 mean=254 白屏帧 blk=16 噪声）；`EnginePrefs.clearLegacyAutoPointsOnce`（服务启动一次，auto_pt_ver<2 清所有 auto_pt_*）；单测 335 | 17:40 UC 2 轮：r2 try→9 帧 mean=252~254→nopoint、无 click（旧点已清）；17:43 UC 8 轮仍无广告画面 |
| 0.18.42 | 爱奇艺漏跳修：主界面闸 `splash-text-in-app` 增加 `evAllow`——开屏窗口内 `hotAdEvidence`（任一来源的 splash-evidence）成立 + 命中 `CornerGate.closeNeedsEvidence` 词族（关闭/×）时放行，日志 `splash-evidence-allow`；主窗口与同包其它窗口两处同口径；单测 335 不变 | 08:07 爱奇艺 2/3 轮「关闭」240x108 在 MainActivity 里被主界面闸拒（ad=true 也拒）；08:26 复测 4 轮未复现该拒（r2 命中 verified，r3 无命中，r1/r4 无广告）→ evAllow 未在实际拒点上验证到 |
| 0.18.38 | 迅雷实测两条：①`splash-close-viewid` 的 viewIdNeeds 加 `hide`（仍要求含 splash）→ 迅雷 `splash_member_ad_hide_view` 命中（0.18.37 pass2 扫 30 次零命中漏跳）；②`NodeScanner` 负向词 `NEGATIVE_HINTS` 挪到文件顶层并抽纯函数 `negativeHintHit()`，新增登录/注册族（登录/登陆/login/sign in/signin/sign up/signup/注册/register）→ 拦 迅雷 登录浮层 LoginContainerActivity 的「关闭登录」144x144 误点（0.18.37 pass1 被 splash-close-text 命中并记 verified）；单测 329→332 | 2026-12-24 补充测试新装 6 个 App：迅雷开屏会员推广页漏跳 + 登录浮层误点；真机 0.18.38 round3 `HIT「…splash_member_ad_hide_view」314x72 规则=splash-close-viewid(viewId)` → `ad-evidence` → `verified` |
| 0.18.35 | 日志可维护性补齐（不改判据）：`DECISION_PREFIXES` 新增 `switch-blocked`（预热 / 上下文未知 / WCC 兜底 60s 限流）与 `gate-max` / `gate-cd` / `cooldown` / `match-dup` / `click-dup` / `hot-budget` / `delay-wait` / `delay-timeout` / `retry-check` / `retry-window` / `retry-hold-unknown` / `retry-skip-not-splash` / `retry-skip-plain` / `user-left`；服务 `blockedTrace()` 同键 2s 节流（WCC 阻塞 15s）；`Diagnosis` 新增 20+ 条翻译（含 `wcc-switch`、`action-fail`、`match-only`、`ad-evidence`、`no-ad-evidence`、`splash-text-in-app`）与 `reasonOf` 四条映射（父容器 / 祖先不像按钮 / 祖先过大自身不可点 / 方向不一致）；`DiagnosisActivity.showRawLog` 改用 `EngineTrace.exportText()`（全量日志），README 同步；单测 320→326 | 0.18.34 检查发现：诊断页看不见「为什么没开窗 / 命中被闸拦 / 续窗失败 / 用户切走」，`原始日志` 只读内存 400 条不含 `decision.log` |
| 0.18.34 | 开屏覆盖检查修复（F1–F11）：`onAppSwitched` 清 `lastActivityClass` / `stateActivity`（首条 WSC 无类名不再沿用上一轮 Activity）；纯图开屏证据 `NodeGates.fullScreenMedia` + 服务 `anyWindowHasImageSplashEvidence`（非主界面 + ≥50% 屏媒体节点）接入 `splash-evidence`；`BuiltinRules.scannerVerifyAllowed`（内置开关关掉仍复核手输 kw）；`adTextHint` 按词长放宽（sponsored / advertisement 复活）；全角倒计时数字、countdown-num zone 放到顶部整幅 45%、邻词补 close / 건너뛰기；新规则 `splash-close-letter-x`（整串 X，归关闭/X 族）；RetryWindow 词根补 loading / interstitial；`keywordScannerFor` 去 pkg 缓存、关键字规则 id 改常量 `kw`；`AD_EVIDENCE_MAX_NODES` 400→800、子节点 20→64；README / design / TODO 词表口径同步；单测 314→320 | 0.18.33 检查发现 F1/F2 两处 P1 与 9 条次级问题；主界面闸（F7）不放松，按宁可漏跳 |
| 0.18.33 | 开屏识别完善（审视后第一批，不改判据方向）：`scanAndAct` 广告证据改在命中树 `hitRoot` 上算（原 `hitRoot` 赋了值没用，同包其它窗口命中的贴角例外 / userfree 闸拿主窗口树取证）+ `dumpTree(hitRoot)`；新 `anyWindowHasAdEvidence`（no-hit 的 `splash-evidence` 除主窗口再看 ≤2 个同包窗口）；`NodeScanner` strictText 首尾判定抽纯函数 `strictKeywordHit` + 前置倒计时放行（`5s 跳过广告` / `3秒后跳过广告` / `3秒后关闭广告`；`3步` / `2026` / `100s` 仍拒）；`RetryWindow` 新 `UNKNOWN_PAGE`（空 / 控件类名不删续窗凭据，服务 `retry-hold-unknown`）；`usableAct` 补 androidx / internal；单测 308→314 | 审视发现 4 处缺口：多窗口命中取证算错树、前置倒计时文案被 strictText 拒、控件类名 WSC 把续窗凭据删掉、多窗口广告漏跳不触发回执 / 自动快照 |
| 0.18.32 | 开屏关键字一律全局（用户 2026-12-20 要求）：`KeywordStore.activeWords` 取全部启用条目（不再按 app 过滤；`forApp` 保留转调）；`read()` 把旧按 App 存的词表归一为全局（app="*"、appLabel="所有 App 的开屏"）并写回；规则页「+ 添加」直接弹填词框（删除作用对象选择）；服务 `keywordScannerFor` 改调 `activeWords`；页内规则（节点/路径/像素）仍按 App | 开屏内置词/手输关键字是「开屏那几秒」的通用词表，不该按 App 单独设置；只有页内规则才针对单个 App |
| 0.18.31 | 规则限定 App 版本（对照 GKD versionCode/versionName matcher）：`core/VersionGate`（allows 区间含端点/前缀；constrained 快路径）；`SkipAppRule` 新增 `minVersionCode`/`maxVersionCode`/`versionNamePrefix`（JSON 读写 + sameMatcherOf 比较）；`RuleStore.versionAllows(context, rule)` 接进 forApp / nodeRulesAsScannerRules / pixelRules / pathRules 四处过滤（都没填不查包；填了读不到版本 → false） | App 改版换控件后旧规则可能失配甚至点错；限定版本区间，版本一变规则自动停用（宁可漏跳不可误点） |
| 0.18.30 | 开屏漏跳现场自动快照：`core/MissCapture`（每 App 24h 最多 1 次）；`EnginePrefs.missCaptureAllowed/markMissCapture/missAutoCaptured`；服务 `splash-evidence` 首次成立即 `maybeMissAutoCapture` → `miss-auto-capture` + `snapshotCapture.takeSnapshot()`；首页提示变体「已自动抓一张快照」；`miss-auto-capture` 进结论日志 + 诊断翻译 | 0.18.25 闭环要用户点按钮再等下次开屏；漏跳当场直接抓，配合 0.18.28 预演形成「漏跳→自动快照→点选建规则→预演→保存」闭环 |
| 0.18.29 | 时序闸门（对照 GKD matchDelay / matchTime，默认 0 不改现状）：`core/MatchTiming`（enabled / decide → Click·Wait·Timeout / clampDelay 0..3000·clampTime 0..10000）；`SkipRule`/`SkipAppRule` 新增 `matchDelayMs`/`matchTimeMs`（JSON 读写 + sameMatcherOf 比较）；`scanAndAct` 在 gate 之后按「规则闸键|矩形键」记首次命中时刻：Wait 记 `delay-wait` 不点、Timeout 清状态记 `delay-timeout`、Click 清状态照常点；换 App/换页清 `matchFirstSeen` | 命中即点，转场动画里闪过的文字/数字可能瞬时命中；GKD 用 matchDelay 等界面稳定、matchTime 给匹配状态设有效期 |
| 0.18.28 | 快照审查「规则 → 命中节点」预演：`core/RulePreview`（与线上同闸门：textLenLimit 24/余量 8、负向词、areaAllowed 0.12、inCenterRegion、zone 容差 8%W/12%H 且相交 ≥25%）输出 Verdict 列表 + 预计点击点；`SnapshotDetailActivity.preview()` 在 viewId / textContains 两分支追加「预演：能过闸 N、被拒 M」+ 逐节点 ✓/✗ 原因（最多 5 个），只提示不拦保存；纯展示不入线上决策 | 快照建规则只有「命中 N 个节点」粗计数，看不到谁能过闸、被哪道闸拒、会点哪；对照 GKD inspect 的实时高亮 |
| 0.18.27 | 可观测性补齐（不改判据）：`EngineTrace.DECISION_PREFIXES` 增补 `splash-act-allow` / `splash-evidence` / `splash-miss` / `splash-extend` / `splash-window`；`Diagnosis` 新增 4 条翻译（开屏页像有广告 / 开屏没跳过 / 开屏页晚到多留了一会儿 / 开屏类页面放行了文本规则；splash-window 只进原始日志）；探针 SG1 改为 SceneActivity→300ms→SplashGateActivity（同 App 内切 Activity 才带 Activity 类名） | 这些行只走 logcat（抽签），App 诊断页/导出里看不到；MIUI 冷启动第一个窗口 WSC 常报 FrameLayout → activity 作用域取证依赖同 App 内 Activity 切换 |
| 0.18.26 | 开屏 Activity 前缀作用域（对照 GKD activityIds / excludeActivityIds）：`core/ActivityScope`（`matches` 排除优先/双空不限、`hit` 前缀 startsWith + 兼容旧后缀短名、`effectivePrefixes` 前缀空退回 `activity`、`isSplashLike` = SplashExtend 词根不含 welcome）；`scanAndAct` 主窗口与同包其它窗口两条分支：原本被 `inAppPage` 拒的文本命中，若当前 Activity 是开屏类 → 记 `splash-act-allow` 放行（其它闸不动）；`SkipAppRule` 新增 `activityPrefixes` / `excludeActivityPrefixes`（JSON 读写 + 导入闸）；探针 `SplashGateActivity` + 场景 `SG1`（CLICKED）、`N5` 登记 STAY | 页面像主界面的开屏类 Activity（Splash/Launch/Loading/Startup）里文本命中被主界面闸一律拒 → 开屏漏跳；用户规则只绑快照那一个 activity 全名，换同前缀开屏 Activity 即失效 |
| 0.18.25 | 开屏漏跳回执（闭环提示）：`core/MissHint`（shouldRecord = 0 命中 + 扫够 3 轮 + 页面有广告迹象；isFresh 24h；shouldCheckEvidence 每 3 轮）；服务 no-hit 时查 `treeHasAdEvidence`（从 `hasAdEvidence` 抽出的整树证据判据），窗口关闭满足条件 → `EnginePrefs.recordSplashMiss` + 日志 `splash-evidence`/`splash-miss`；首页提示条「上次「XX」开屏没跳过」→ 按钮 `armCapture(pkg)` 复用「下次开屏自动抓一张」；探针 E1（只有「广告」字样、无跳过钮） | 漏跳后无回执，用户不知道错过、也不会去抓快照建规则，链路断在「漏跳 → 抓不到 → 建不了规则」 |
    | 0.18.24 | 贴角例外放宽（有证据才放）+ 内置开屏关闭钮 viewId：`core/CornerGate`（跳过/倒计时贴角无条件；关闭词/X 符号贴角需 `hasAdEvidence`）；新内置规则 `splash-close-viewid`（id 同时含 splash + 关闭语义：close/dismiss/skip/cancel/关闭/跳过，viewId 规则不过主界面闸） | 0.18.13 把关闭词/X 的贴角例外直接砍掉（防首页角落关闭钮）；App 自命名的开屏关闭钮（splash_close）无 SDK 前缀、text 规则够不着 |
    | 0.18.23 | 开屏窗口自适应：`core/SplashExtend`（同包 WSC 类名含 splash/launch/loading/startup 且窗口仍开 → 窗口起点顺延、总上限 8 秒、补扫描预算；`welcome` 不算）；`splashSwitchAt`/`hotScanBudget` 配套 | 2026-12-19 基线：迅雷 3/3 命中但 `hot-hit` 3.18s / 3.66s，4 秒窗口余量只剩 0.3–0.8s；品牌页先出、广告晚到会漏 |
    | 0.18.22 | 重启后首开不开热窗口修复：`core/SwitchFreshness`（`boundNearBoot` = 服务绑定在开机 180s 内；WSC `fresh = (已知别家上家 \|\| (prev==null && boundNearBoot)) && (!warmingUp \|\| 豁免)`），`onServiceConnected` 记 `boundNearBoot`；平时重绑仍不认 prev==null | 2026-12-19 多轮测试 4/4：重启 → 服务在桌面/锁屏绑定 → lastShownPkg=null → `prev=null fresh=false` → 热窗口不开 → 开屏不跳过；对照：按一次 Home 后恢复 |
    | 0.18.20 | 日志完善（没电脑也能查）：`EngineTrace` 结论日志收录前缀扩充（hot-open/hot-hit、match-only/no-ad-evidence/action-fail、pixel-hit/pixel-miss/pixel-verify ok·still-final·inconclusive/pixel-gate、auto-capture/capture attempt=/capture-shot-ratelimit、rule-gen/pixel-rule-gen/pixel-tpl-add 等），DECISION_KEEP 240→400 / 64→96KB；规则生成 3 行日志改走 `traceRule()`（logcat + EngineTrace）；`Diagnosis` 新增像素链路/自动抓取/限流/规则生成的翻译（`pixel-verify ok` 用 INFO 防双重计数） | 用户：日志在 App 里要完善，出问题有迹可循，电脑不能随时抓 logcat |
    | 0.18.19 | 工程重构（不改判据）：快照采集子系统（广播 / 通知 / 候选窗口 / 控件树拍平 / 截图+限流重试 / 落盘）从服务拆到 `capture/SnapshotCapture.kt`，服务 3235→2754 行（扫描/点击/核验仍在服务，后续可再拆）；探针回归固化 `tools/regression/probe-regression.ps1`（期望矩阵 + PASS/FAIL）；design.md 第 36 条标注 PageAdScanner 自 0.18.14 已删除；EngineTrace 落盘环形日志 + 导出 0.17.29 已有，核对入档 | 3000 行服务类改一处要通读全文；探针矩阵只在一次性脚本里；文档还留着看似有效的老通道描述 |
    | 0.18.18 | 像素规则第二梯队：多模板（`SkipAppRule.altTemplates` + `RuleStore.pixelSlots`/`appendPixelTemplate`，一条规则最多 3 个模板、任一过阈值即命中、阈值仍 0.90；快照建规则时同 App 已有像素规则弹「追加为模板 / 另建一条」）；核验时序 `core/PixelVerify`（点击后 1s 拍第一张，still 再隔 0.8s 复核一次，核验截图频控用 CaptureRetry 补拍一次，日志 `pixel-verify still`/`still-final`/`ok`/`inconclusive`）；`core/PixelTuning` + 规则页「像素规则高级设置」行（搜索 ±X/±Y、阈值 0.85–1.00 可调，默认 ±10%/±8%/0.90） | 多模板：同一 X 不同形态/位置不用建多条规则（共用冷却与次数上限）；核验时序：关闭动画慢时单次核验会误记 still；高级设置：默认保守，只给折腾的人留口子 |
    | 0.18.17 | 规则健康与引导四件：`core/RuleHealth`（7 天起显示记账行、满 30 天警示色 + 「长期未命中，App 可能改版了，可重抓快照」）抽纯函数并在组头加「N 条长期未命中」徽标；`core/CaptureRetry` 截图限流（errorCode=3）自动 700ms 重试一次 + 最终失败专属提示；`RuleStore.legacyPhaseRules` + 规则页一次性迁移对话框（列出 splashOnly==null 的旧 node/pixel 规则，提示重抓开屏快照）；规则页空态改三步建规则引导 | 旁观者视角补短板：规则死了没人知道、旧规则 0.18.13 静默失效、自动通道删除后新用户不知从哪下手、截图频控静默失败 |
    | 0.18.16 | 作用域总闸 `RuleStore.ruleScopeAllows`（启用 + app 精确相等 + activity 匹配 + phaseMatches），node/path/pixel 三种查询统一走它；单测跨 App/跨阶段/相似包名/停用 | 用户强调：开屏与页内规则绝不相互影响；采集规则只对采集 App 有效 |
    | 0.18.15 | 分层建规则 |
    | 0.18.14 | 删除页内自动通道：移除 `core/PageAdScanner`（findClose/findBannerClose/findUpdateCancel/findSelfDrawnClose 及探针）、引擎 `tryPageAdClose`/`schedulePageAdSweep`/`firePageAd`/`flattenForPageAd`/`probe*Miss`/`prunePageAdGateKeys` 及相关常量字段、`BuiltinRules.PAGE_AD_RULE`、`EnginePrefs.pageAdAutoClose`（`page_ad_auto_close`）、规则页开关与字符串、备份字段 `pageAdAutoClose`、两个测试文件 | 用户：自动通道删除，依赖手动获取快照执行，安全可靠；页内只认快照建的规则 |
    | 0.18.13 | 严格两阶段：`RuleStore.phaseMatches` 改为 `(splashOnly == true) == splash`（旧规则 null 归页内，取消两阶段放行）；开屏内置补 `splash-close-text`（关闭/關閉/close，strictText）与 `splash-close-symbol`（× ✕ ✖ ╳ ✗ ✘，maxTextLength=2，不剥首尾符号）；`isSplashTextRule` 纳入两条新规则、贴角例外只给跳过/倒计时（`cornerExceptionAllowed`）；规则页显示「开屏时生效 / 页内生效」 | 用户要简化逻辑：开屏规则独立屏蔽页内（识别跳过文字与 X + 关键字），页内规则独立屏蔽开屏（依赖手动抓快照） |

    **危险词一票否决对开屏同样生效（0.18.4 后实测）**：迅雷 25.3.50.336 冷启动出现过一次
    旺脉 SDK 开屏广告（`com.wangmai.appsdkdex.WMPortraitActivity`，拼多多「2026开年抽好运」）：
    `page-ad-miss com.xunlei.downloadprovider shapes=1 pick=0 rej(… danger=1 …)` —— 几何候选有 1 个，
    但广告顶部披露条「应用版本 8.36.0｜应用权限｜隐私政策｜功能介绍」命中 DANGER_WORDS（隐私/权限），
    被一票否决，未关。**用户明确：这类带 隐私政策/应用权限 披露条的开屏广告不能放行** ——
    危险词闸不按 SDK 类型或开屏场景开口子；同次测试迅雷自己的开屏「跳过 5」/「5 | 跳过」5 次冷启动全部
    命中 `splash-common-text` 并跳过。

    位置闸在 0.17.98 有直接证据支撑不放宽：京东首页红包条 `w=1220 h=228 cy=22%`
    的 `strip-miss` 里 `cands=0`——条内一个可点小控件都没有，✕ 是自绘/图片。
    放宽只会把中屏促销条当弹窗点，收益为零。

    **开屏与页内的分界（0.17.99 写死）**：开屏的跳过**有文字**（跳过 / 跳过 3 /
    5s 跳过 / skip），页内的圆圈 ✕ **没有文字**。两条通道各自成立，但
    `CLOSE_WORDS` 含「跳过」（有些 App 的 ✕ 就写着跳过），所以开屏页在形态上也能
    过页内判据。现在页内通道看到「整串即跳过」的节点就整页让出，只让开屏通道
    处理——它才有热窗口、4 秒预算与点击后收手。含「跳过」的长文案（向导页
    「跳过此步骤」）不触发让出。

    **开屏文本规则的主界面闸（0.18.0）**：开屏窗口是 4 秒时间窗，不是「页面还是开屏页」
    的保证——这 4 秒里页面可能已经是首页 / 引导页。所以内置的 `splash-common-text`
    与 `splash-countdown-*` 命中前先查 `NodeGates.looksLikeMainPage`：前 60 个节点内
    数到 >40、或出现 RecyclerView/ListView/ScrollView/ViewPager/EditText/SearchView，
    就判「像主界面」，不点，日志 `splash-text-in-app`。viewId 规则不在这道闸里。

    **主界面闸的贴角例外（0.18.11，京东开屏广告实测）**：京东的开屏广告是
    「MainFrameActivity 里全屏浮层盖在首页上」——控件树里同时有首页的 RecyclerView /
    ViewPager（114 节点）和广告的「跳过」钮（说明「跳过」，bounds (937,0) 263×285，
    贴顶贴右）。主界面闸把它判成「像主界面」→ 开屏广告没被跳过（诊断
    `splash-text-in-app`）。例外做在 `NodeGates.cornerSkipButton`：命中节点
    **右边贴屏幕右缘（≤2% 屏宽）+ 顶边 ≤6% 屏高 + 宽 ≤40% 屏宽 + 高 ≤16% 屏高**
    才放行，日志 `splash-text-corner`。页内右上「跳过」带边距（探针 N5 right 24dp=72px、
    top 40dp）不贴右缘 → 仍被拒；引导页 / 列表 / 视频页的「跳过」都不满足。

## 9. 2026-12-10 审查修复记录（B1–B6 + M 系列）
> 起因：一次从 0 的静态审查；改完后在 JDK 21 + compileSdk 36 下补跑了完整构建（单测 112 全过、lintRelease 零 issue、
> debug/release 两个 APK 均能产出）。这里只记「改了什么、为什么」，不重复第 8 节的已知缺口。

| 编号 | 问题 | 处理 |
|---|---|---|
| B1 | `build.gradle` 被 GBK 转过一遍，换行被吞：`minifyEnabled` / `lint.disable` / `warningsAsErrors` / core-ktx 四行变成上一行注释的一部分，从 0.17.82 起静默失效 | 按损坏前原文（`HEAD~5`）恢复；CI 增加 `Guard build.gradle encoding and key flags`：python3 校验 UTF-8 合法、无乱码字符、四条配置独立成行 |
| B2 | 导出引擎日志后 `FileProvider.getUriForFile` 找不到根，分享必失败 | `file_paths.xml` 增加 `<files-path name="engine_export" path="engine-export/" />` |
| B3 | `SnapshotStore.save` 的 `FileOutputStream` 未关，每份快照漏一个 fd | 改 `use {}`；服务里两处 `bitmap.recycle()` 移进 `finally` |
| B4 | `RuleStore.write` 无锁 + 固定 tmp 名 + 失败先 `f.delete()`，最坏把 `rules.json` 清空 | `@Synchronized` + UUID tmp + 覆盖写回退；`KeywordStore.write` 同样处理 |
| B5 | `accessibility_service_description` 写「只在应用冷启动的头几秒内动作」，实际自建规则不受 4 秒窗口限制 | 文案改成真实边界：内置词限开屏窗口，自建规则限记录的应用与页面 |
| B6 | `StatsStore` 共用 `SimpleDateFormat`，且 `pushLog` 是读-改-写 | 换 `DateTimeFormatter` + `LocalDateTime.now()`；`logEvent` 加 `@Synchronized` |
| M5 | 快照广播接收器 `RECEIVER_EXPORTED` 且无权限，任何第三方 App 都能触发截屏抓树 | action 改成服务启动时随机生成（`TAKE_SNAPSHOT.<uuid>`），外部猜不到也重放不了 |
| M6 | 路径规则在「同 App 4 秒冷却」和「误点页 10 分钟静默」之前执行 | 两道闸前移到 `scanAndAct` 开头，三条通道一视同仁 |
| M7 | 同一 App 再存词表会静默覆盖上一份 | 改为并集合并，保留用户的启用状态 |
| M8 | 词表删除一点即删，与规则/快照的确认框不一致 | 加确认框 |
| M9 | 服务退出不撤销常驻通知，掉线后通知还挂着、点了没反应 | `onDestroy` 里 cancel |
| M10 | `NodeScanner` 用墙钟做遍历超时，系统改时间会让超时失真 | 改 `SystemClock.elapsedRealtime()` |
| M11 | 备份恢复无大小/条目上限（zip 炸弹、几万小文件） | 单条目 8MB、总量 64MB、条目 5000、快照目录 200，四道上限，超限即整份拒绝 |
| M12 | CI 用 `sed` 改 `settings.gradle`，验的不是仓库里的配置 | `settings.gradle` 用 `CI` 环境变量关镜像；CI 删掉那条 sed（wrapper 下载地址的 sed 保留，那是纯下载源） |
| M3/M4 | README「零权限」与 5 项权限不符；MIT 与「禁止商业用途」冲突 | README 增加权限表；许可表述改成以 MIT 为准 |
| M13 | 「静默复活」会在用户手动关掉无障碍后 15 分钟内自动重开（`KeepAlive` 的 KDoc 自认） | 加 `manual_off_at` 标记：`onUnbind` 延迟读设置确认是用户关的就记下，`checkAndRecover` 不再写回；覆盖安装用 `lastUpdateTime` 2 分钟窗口排除；服务重新连上即清标记 |
| M1/M2 | README 与本文档仍在讲坐标规则、右上角启发式 | 两份一起改到与代码一致 |
| L | `.gitignore` 补 `*.apk` / `dist/`；修三处格式；`!!` 清零；空 catch 留痕；新增 `.editorconfig`（`charset=utf-8`）；删掉 0 引用的 `util/GlassBar.kt`（`GlassTabBar`，0.6.x 被实测否定的实现，现役是 `GlassBarView`） |

**还没动的（要产品决策，不是纯代码问题）**：

- 发布包不混淆（`minifyEnabled false`）。理由写在 `build.gradle` 里，等于接受逆向成本。
- `SkipAccessibilityService` 仍是 2500+ 行单类，拆分要牵动服务生命周期。

**验证**：`python3` 编码/配置校验脚本本地实跑（修好后 exit 0，对 0.17.86 的损坏文件 exit 1）；
三个 XML 通过解析；`build.yml` 通过 PyYAML（15 step）并把新 step 的 `run` 抽出来用 Git bash 实跑通过；
五个改动过的 `.kt` 括号计数配平。**构建层验证（2026-12-10 补跑）**：`:app:testDebugUnitTest` 112 用例全过；
`:app:lintRelease` 零 issue（`warningsAsErrors` 生效）；`:app:assembleDebug` 3.94 MB / `:app:assembleRelease` 2.95 MB。
**真机六条回归**已于 2026-12-10 在 Xiaomi 22081212C / Android 15 / HyperOS 3 上跑完，逐条结果见 `CHANGELOG.md` 的 0.17.87 条目。

## 10. 2026-12-10 工具链升级（AGP 9.5.3 / Kotlin 2.5.0 / compileSdk 37）

> 只升级构建链，未改业务代码；完整记录与验证数据见 `CHANGELOG.md` 顶部「未发布」条目。

**当前基线**：JDK 21（Temurin 21.0.13）/ Gradle 9.8.2 / AGP 9.5.3 / KGP 2.5.0 / compileSdk 37（platform 37.0）/ minSdk 26 / targetSdk 34 / build-tools 36.0.0。

**三条关键约束（下次升级前先看这里）**：

1. AGP 9.x 内置 Kotlin：模块里不再应用 `org.jetbrains.kotlin.android`。KGP 版本由 AGP 默认（9.0–9.5 为 2.2.10，9.6 起默认 2.4.20）；要换版本只能在顶层用 `buildscript { classpath 'org.jetbrains.kotlin:kotlin-gradle-plugin:<ver>' }`，见官方 *Migrate to built-in Kotlin*。
2. `compileSdk` 上限由 AGP 决定：AGP 9.5 支持到 API 37。SDK 从 API 37 起用 minor release 命名，平台包是 `platforms;android-37.0`，不是 `android-37`。
3. 本机 `sdkmanager` 会卡在拉 repo-index（0 字节 `.part`，java 进程空转）。平台包可手动下载 zip 解压，但必须补 `package.xml`，否则 AGP 会走远程 manifest 并卡在 `Still waiting for package manifests to be fetched remotely`。

**为什么没跟 AGP 9.6 / Gradle 9.9.4**：9.6 只有 alpha08，正式项目不押 alpha；9.9.4 当天发布，腾讯镜像未同步、AGP 9.5.3 也未适配。等进入稳定窗口再动——届时 AGP 9.6 会把 KGP 默认值抬到 2.4.20，上面第 1 条的写法可以原样保留。

**下一轮候选**：core-ktx 1.18.0 → 1.19.1；targetSdk 34 → 36/37（需真机验证前台服务类型与后台限制）；Kotlin 2.5 新增的 38 条 `runCatching` 警告清理。

## 11. 2026-12-17 全量审查修复（0.18.21）

> 起因：用户要求全量检查「有什么问题」，审查（两个子代理 + 人工复核）出 3 P0 / 4 P1 / 一批 P2，
> 按严重度依次修复。完整清单与踩坑见 `CHANGELOG.md` 0.18.21 节；这里只记**有设计层含义**的四个机制。

### 11.1 去重比较必须包含阶段（sameMatcher 补 splashOnly）

规则的「同一匹配条件」判定从 0.18.13 阶段隔离起就必须包含 `splashOnly`：开屏采的「跳过」和
页内采的「跳过」是两条规则、分别服务两个阶段。漏比会让 `add()` 的 `removeAll` 把另一阶段
那条**静默删掉**——界面无提示、开屏从此漏跳。`nodeCls` / `nodeWinId`（路径规则的校验特征）
同理参与比较。这条是「字段清单随模型演进」的教训：往匹配模型加任何字段，先问去重比较有没有跟上。

### 11.2 快照包名归属：窗口树证据的优先级反转

旧判定「第一个非自身窗口的树包名 ?: 前台记录」把**面积排序**当了**用户意图**。分屏/画中画下
windows 里有多个可读窗口，排第一的不一定是用户焦点侧——快照记到错误 App 名下，用户对着
截图建的规则就挂错 App，那个 App 前台时按截图坐标点击 = 跨 App 误点。新优先级：

1. `isActive` 窗口（正在接收输入 = 用户正在操作的 App）；
2. `lastFgPkg`（事件流维护的前台记录，**须在候选窗口里找到对应窗口**才信）；
3. 旧的「第一个非自身窗口」兜底（仅前台记录为 null 时）；
4. 归属判不清（前台在但树里没有它的窗口）→ `UNKNOWN_PKG`，用户在详情页手动指定。

判不清时宁可 UNKNOWN（漏跳方向），绝不猜一个挂错 App 的名字。

### 11.3 兜底开窗的自证在场闸（FALLBACK_SELF_EVIDENCE_MS = 3s）

「内容变化兜底」是给不发 WSC 的应用（计算器）开屏窗用的，但 lastShownPkg 被画中画/分屏
带偏一拍时，App 内换页会被当成「刚切进来」，开屏窗开在普通页面、词表跑 4 秒。新闸：**ep 自己
最近 3 秒内被扫描过（`lastEventScanAt` 有新鲜记录）= 用户本来就在这个 App 里**，不是切 App，
不开窗。反向不误伤兜底功能：冷启动的 App 不可能有新鲜自证。3 秒取「A→B→A 快速往返」上界——
这么快的往返不会重新出开屏，压掉是对的。`wcc-switch` 行（含被闸压掉的）进结论日志，否则
「画中画场景开屏为什么没跳」在 App 里查不到。

### 11.4 核验三分变四分：USER_LEFT（用户自己切走）

核验只隔 800ms，这窗口内「用户按 Home」与「点击带我们跳进广告落地页」在包名上无法区分——
但前台是**桌面**这一个形态可以：点进广告去的是别的 App / 浏览器 / 商店，回桌面的只能是用户
自己的动作。`VerifyJudge` 新增 `USER_LEFT`：不拉黑（旧逻辑整 App 静默 10 分钟）、不记
「疑似点进广告」、也不计 verified（跳没跳成无从判断，宁可漏记）。桌面判定用精确包名匹配
（`findHomePackages` 只取默认桌面，同 §1.4 的理由）。

### 11.5 其余修复（简表）

| 项 | 一句话 |
|---|---|
| 销毁后回调 | `destroyed` 标志 + 两个截图回调基类闸 + 重试链入口闸；飞行中的系统回调销毁后不再点击 |
| 像素回调复查 | `handlePixelShot` 复查 `pending != null` 与同包冷却（截图是旧帧，回调时刻世界已变） |
| 路径窗口排序 | `winId==0` 歧义时「活动窗口优先」于 windows 列表顺序（漏跳方向） |
| badPageUntil 超限 | 过期清理 + 裁最早到期，替代 clear() 一刀切（一刀切清掉仍在保护期的误点页标记，与红线相反） |
| 复活冷却持久化 | 从已落盘的复活时间戳数组取最新值，跨进程/重启有效 |
| 导入规范化 | 字段长度闸 200 / 模板 600 / 总量 500，超长按坏条目丢弃（不截断——截断改变匹配语义） |
| 词表满额 | `MergeOutcome` 返回丢弃计数，Toast 明示「本次新增 N 条没存进去」 |
| 主线程 IO | 快照详情页解码/建像素规则全尺寸解码/日志导出自旋/StatsDb.clear/dumpSnapFailure 全部下沉 IO |
| meta 原子写 | SnapshotStore.save/rename/setPkg 统一 tmp+rename |
| BootReceiver | exported=true→false（系统广播投递不受影响，收掉第三方显式拉起面） |

**验证**：单测 250 条 0 失败（新增 8 条钉死：sameMatcher 阶段/USER_LEFT/wcc-switch 结论行）；
lintRelease 零 issue；APK 3,215,400 B / versionCode 193。**真机行为级验证待 ac250e7d 上线**
（分屏抓快照归属、画中画自证闸、Home 键核验判定）。



