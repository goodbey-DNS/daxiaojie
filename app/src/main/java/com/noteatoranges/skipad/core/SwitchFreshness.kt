package com.noteatoranges.skipad.core

/**
 * WSC「真的切进这个 App」的 freshSwitch 判定（0.18.22 从 SkipAccessibilityService 抽出，便于 JVM 单测）。
 *
 * 背景（2026-12-19 真机 4/4 复现）：重启手机后，服务在桌面/锁屏阶段就被系统自动绑定——
 * `onServiceConnected` 兜底补 lastShownPkg 时把桌面包排除（防 0.17.33「重绑瞬间停在正常页被当成切进来」），
 * 于是 `lastShownPkg` 一直是 null。重启后第一次打开任何 App 的 WSC 带着 `prev=null`，
 * 旧式 `prevShown != null && prevShown != ep` 判 false → 热窗口不开、零扫描 → 开屏广告「跳过/关闭/X」不点；
 * 直到用户按一次 Home 产生桌面 WSC 才恢复。
 *
 * 修正只放开一种情况：**本次服务绑定发生在开机 [BOOT_BIND_WINDOW_MS] 内**（重启后系统拉起的那一次）
 * 且 prev 还是 null → 视为「刚从桌面切来」。平时重绑（关开无障碍 / 崩溃重连，开机已久）仍按原规则不认，
 * 保住 0.17.33 的防线。预热期 [warmingUp] 照旧不放行，只有豁免包（系统广告容器）例外。
 */
object SwitchFreshness {

    /** 开机后多久以内发生的绑定算「重启后的那次绑定」（本机实测服务在 boot_completed 前后 ~20–40s 内绑定） */
    const val BOOT_BIND_WINDOW_MS = 180_000L

    /** 服务绑定的时刻（elapsedRealtime）是否落在开机窗口内 */
    fun boundNearBoot(elapsedRealtimeAtConnect: Long): Boolean =
        elapsedRealtimeAtConnect in 0 until BOOT_BIND_WINDOW_MS

    /**
     * 这次 WSC 能不能当「真的切进 ep」。
     *
     * @param prevShown   上一次记到的前台包；null = 服务绑定后还没见过任何前台
     * @param ep          本次 WSC 的包名
     * @param boundNearBoot 本次服务绑定是否发生在开机窗口内
     * @param warmingUp   是否仍在服务连接后的 20 秒预热窗内
     * @param warmupExempt ep 是否预热期豁免（系统广告容器）
     */
    fun isFreshSwitch(
        prevShown: String?,
        ep: String,
        boundNearBoot: Boolean,
        warmingUp: Boolean,
        warmupExempt: Boolean,
    ): Boolean {
        val warmOk = !warmingUp || warmupExempt
        val knownPrev = prevShown != null && prevShown != ep
        val bootFresh = prevShown == null && boundNearBoot
        return (knownPrev || bootFresh) && warmOk
    }
}
