#Requires -Version 5.1
<#
.SYNOPSIS
    探针回归：一条命令跑完 SplashProbe 场景矩阵，并对照预期给出 PASS/FAIL（0.18.19 收进仓库）。

.DESCRIPTION
    前身是 .temp\x1816probe.ps1 的一次性手工脚本；现在把「场景矩阵 + 期望结果 + PASS/FAIL」
    一起固化，回归时不用再记住哪个场景该点、哪个不该点。

    判据只有一条：场景执行 7 秒后前台焦点在哪——
      被引擎点掉 → 探针跳回 com.test.splashprobe/.MainActivity（CLICKED）
      没被点     → 仍停在 com.test.splashprobe/.SceneActivity（STAY）

    每次换场景前 force-stop 探针（清掉上一场景状态）；page 模式先用 am start 起 App，等它落到 MainActivity，
    过掉 4 秒开屏窗后再 am start SceneActivity。场景之间有 4.2 秒冷却，避免上一场景的点击/跳转串场。
    前置：探针已安装、大小姐已装好且无障碍服务处于绑定状态、设备已解锁（脚本会唤醒并保持常亮）。
    装完新包 / 服务刚重连的 20 秒内是预热窗（SERVICE_WARMUP_MS），引擎不发热窗口——
    这时跑第一个场景会误报 STAY（日志里 hot-open 缺失、wsc fresh=false），等 20 秒再跑即可。

.PARAMETER Serial
    adb 序列号。不给就取 `adb devices` 里第一台在线设备。

.PARAMETER Mode
    splash | page | all（默认 all）

.PARAMETER Scenes
    逗号分隔的场景名（如 S1,S5,PX1）。不给就按 Mode 跑默认矩阵。

.PARAMETER ProbePkg
    探针包名，默认 com.test.splashprobe。

.PARAMETER Adb
    adb 路径。默认取 G:\android-sdk\platform-tools\adb.exe，没有就用 PATH 里的 adb。

.EXAMPLE
    pwsh -File tools\regression\probe-regression.ps1
    pwsh -File tools\regression\probe-regression.ps1 -Mode splash -Scenes S1,S5,D1,P7
    pwsh -File tools\regression\probe-regression.ps1 -Mode page
#>
param(
    [string]$Serial = '',
    [ValidateSet('splash', 'page', 'all')][string]$Mode = 'all',
    [string]$Scenes = '',
    [string]$ProbePkg = 'com.test.splashprobe',
    [string]$Adb = ''
)

$ErrorActionPreference = 'Stop'
if (-not $Adb) {
    $cand = 'G:\android-sdk\platform-tools\adb.exe'
    $Adb = if (Test-Path $cand) { $cand } else { 'adb' }
}

# —— 场景矩阵（0.18.16 口径；0.18.18 未改任何判定，矩阵沿用）——
# 开屏：内置词表/关闭词/X 符号/viewId/贴角例外 → CLICKED；三无图标、无前缀 close、中央关闭 → STAY
$SplashExpect = [ordered]@{
    S1 = 'CLICKED'; S2 = 'CLICKED'; S3 = 'CLICKED'; S4 = 'CLICKED'; S6 = 'CLICKED'
    C1 = 'CLICKED'; C2 = 'CLICKED'
    D1 = 'CLICKED'; D3 = 'CLICKED'; D4 = 'CLICKED'; P7 = 'CLICKED'
    J1 = 'CLICKED'
    # 0.18.26：开屏类 Activity（SplashGateActivity）+ 像主界面的列表 + 右上「关闭」→ 考 activity 前缀作用域
    SG1 = 'CLICKED'
    S5 = 'STAY'; D2 = 'STAY'; N3 = 'STAY'
    # 0.18.6 主界面闸负样本：可滚动列表 + 右上「跳过」→ 页面像主界面，不点（0.18.26 起 Activity 非开屏类，仍拒）
    N5 = 'STAY'
}
# 页内：0.18.14 起页内无自动通道，无用户规则时全部 STAY（探针上若残留自建规则会改变结果，先清）
$PageExpect = [ordered]@{
    D1 = 'STAY'; D2 = 'STAY'; D3 = 'STAY'; D4 = 'STAY'
    P1 = 'STAY'; P3 = 'STAY'; P5 = 'STAY'; P7 = 'STAY'
    SD1 = 'STAY'; U1 = 'STAY'; B1 = 'STAY'
    N1 = 'STAY'; N2 = 'STAY'; N3 = 'STAY'
}

if (-not $Serial) {
    $Serial = (& $Adb devices | Select-String 'device$' | ForEach-Object { ($_ -split '\s+')[0] } | Select-Object -First 1)
    if (-not $Serial) { Write-Host 'FAIL: 没有在线设备（adb devices 为空）'; exit 2 }
}

function Sh([string[]]$a) { & $Adb -s $Serial @a }

# 冷启动 App：用 am start 起 LAUNCHER 组件，不用 monkey——实测 monkey 会把系统
# 方向锁定顶开（accelerometer_rotation 0→1），见 CHANGELOG 0.17.76「测试环境」。
function Start-App([string]$pkg) {
    $comp = ((Sh @('shell', 'cmd', 'package', 'resolve-activity', '--brief', '-c', 'android.intent.category.LAUNCHER', $pkg)) | Select-Object -Last 1)
    if ($comp) { $comp = $comp.Trim() }
    if ($comp -match '/') { Sh @('shell', 'am', 'start', '-n', $comp) | Out-Null }
    else { Write-Host "[WARN] resolve-activity failed: $pkg -> $comp" }
}

function Get-FocusState {
    $line = (Sh @('shell', 'dumpsys', 'window') | Select-String 'mCurrentFocus' | Select-Object -First 1).Line
    if ($line -match 'splashprobe[/].*MainActivity') { return 'CLICKED' }
    if ($line -match 'splashprobe[/].*(SceneActivity|SplashGateActivity)') { return 'STAY' }
    return 'OTHER'
}

function Invoke-Scene([string]$scene, [string]$m) {
    Sh @('shell', 'am', 'force-stop', $ProbePkg) | Out-Null
    Start-Sleep -Milliseconds 500
    if ($m -eq 'page') {
        # 同包预热：先开探针主界面，等它自己的 5 秒倒计时走完落到 MainActivity（过掉 4 秒开屏窗），
        # 再开场景页 → 页内阶段。不能用固定 5.5 秒：am start 起得快，会和倒计时抢跑，MainActivity 反而盖在 SceneActivity 上
        Start-App $ProbePkg
        $deadline = (Get-Date).AddSeconds(12)
        while ((Get-Date) -lt $deadline) {
            Start-Sleep -Milliseconds 400
            $fl = (Sh @('shell', 'dumpsys', 'window') | Select-String 'mCurrentFocus' | Select-Object -First 1).Line
            if ($fl -match 'splashprobe[/].*MainActivity') { break }
        }
        Start-Sleep -Milliseconds 400
        Sh @('shell', 'am', 'start', '-n', "$ProbePkg/.SceneActivity", '--es', 'scene', $scene) | Out-Null
    } else {
        Sh @('shell', 'input', 'keyevent', 'KEYCODE_HOME') | Out-Null
        Start-Sleep -Milliseconds 500
        if ($scene -eq 'SG1') {
            # 0.18.26：SplashGateActivity 自带布局（列表 + 右上「关闭」）。
            # 先开 SceneActivity 让 App 进入前台，300ms 后再起 SplashGateActivity：MIUI 冷启动第一个窗口的
            # WSC className 常是 android.widget.FrameLayout（不是 Activity 名），只有同 App 内的 Activity
            # 切换才会把 SplashGateActivity 报上来——那是 activity 前缀作用域的取证来源，不走这一步会随机 STAY。
            Sh @('shell', 'am', 'start', '-n', "$ProbePkg/.SceneActivity", '--es', 'scene', 'S5') | Out-Null
            Start-Sleep -Milliseconds 300
            Sh @('shell', 'am', 'start', '-n', "$ProbePkg/.SplashGateActivity") | Out-Null
        } else {
            Sh @('shell', 'am', 'start', '-n', "$ProbePkg/.SceneActivity", '--es', 'scene', $scene) | Out-Null
        }
    }
    Start-Sleep -Seconds 7
    $state = Get-FocusState
    Sh @('shell', 'am', 'force-stop', $ProbePkg) | Out-Null
    Start-Sleep -Milliseconds 4200
    return $state
}

Sh @('shell', 'input', 'keyevent', 'KEYCODE_WAKEUP') | Out-Null
Sh @('shell', 'wm', 'dismiss-keyguard') | Out-Null
Sh @('shell', 'svc', 'power', 'stayon', 'true') | Out-Null

$plan = @()
if ($Mode -eq 'splash' -or $Mode -eq 'all') {
    if ($Scenes) { foreach ($s in $Scenes.Split(',')) { $plan += @{ Mode = 'splash'; Scene = $s.Trim() } } }
    else { foreach ($k in $SplashExpect.Keys) { $plan += @{ Mode = 'splash'; Scene = $k } } }
}
if ($Mode -eq 'page' -or $Mode -eq 'all') {
    if ($Scenes) { foreach ($s in $Scenes.Split(',')) { $plan += @{ Mode = 'page'; Scene = $s.Trim() } } }
    else { foreach ($k in $PageExpect.Keys) { $plan += @{ Mode = 'page'; Scene = $k } } }
}

$pass = 0; $fail = 0; $other = 0
foreach ($p in $plan) {
    $expect = if ($p.Mode -eq 'page') { $PageExpect[$p.Scene] } else { $SplashExpect[$p.Scene] }
    $got = Invoke-Scene $p.Scene $p.Mode
    if (-not $expect) {
        "[INFO] $($p.Mode) $($p.Scene) -> $got  (未登记期望，仅记录)"
        $other++
        continue
    }
    if ($got -eq $expect) {
        "[PASS] $($p.Mode) $($p.Scene) -> $got"
        $pass++
    } else {
        "[FAIL] $($p.Mode) $($p.Scene) -> $got (expect $expect)"
        $fail++
    }
}

Sh @('shell', 'input', 'keyevent', 'KEYCODE_HOME') | Out-Null
Sh @('shell', 'svc', 'power', 'stayon', 'false') | Out-Null
"=== probe-regression: pass=$pass fail=$fail other=$other device=$Serial mode=$Mode ==="
if ($fail -gt 0) { exit 1 }
