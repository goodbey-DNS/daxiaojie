package com.noteatoranges.skipad.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 重启后首开 App 的 freshSwitch 判定（0.18.22）。
 *
 * 线上形态（报告 §44）：重启 → 服务在桌面绑定 → lastShownPkg=null → 第一次打开 App 的 WSC
 * `prev=null` → 旧判据 fresh=false → 热窗口不开 → 开屏不跳过（4/4 复现）。
 */
class SwitchFreshnessTest {

    @Test
    fun `重启后第一次开 App prev 为空也算真的切进来`() {
        assertTrue(
            SwitchFreshness.isFreshSwitch(
                prevShown = null, ep = "com.taobao.taobao",
                boundNearBoot = true, warmingUp = false, warmupExempt = false,
            )
        )
    }

    @Test
    fun `平时重绑 prev 为空不认 保住 0_17_33 防线`() {
        // 开机已久的重绑（关开无障碍/崩溃重连）：停在微博「我的」页时不能被当成刚切进来
        assertFalse(
            SwitchFreshness.isFreshSwitch(
                prevShown = null, ep = "com.sina.weibo",
                boundNearBoot = false, warmingUp = false, warmupExempt = false,
            )
        )
    }

    @Test
    fun `已知别的上家照旧算切进来`() {
        assertTrue(
            SwitchFreshness.isFreshSwitch(
                prevShown = "com.miui.home", ep = "com.taobao.taobao",
                boundNearBoot = false, warmingUp = false, warmupExempt = false,
            )
        )
    }

    @Test
    fun `同包再来的 WSC 永远不算`() {
        assertFalse(
            SwitchFreshness.isFreshSwitch(
                prevShown = "com.taobao.taobao", ep = "com.taobao.taobao",
                boundNearBoot = true, warmingUp = false, warmupExempt = false,
            )
        )
    }

    @Test
    fun `预热窗内不认 从桌面切来和豁免包例外`() {
        assertFalse(
            SwitchFreshness.isFreshSwitch(
                prevShown = null, ep = "com.taobao.taobao",
                boundNearBoot = true, warmingUp = true, warmupExempt = false,
            )
        )
        // 0.18.37：预热期内从别的 App / 未知页面切来仍不认
        assertFalse(
            SwitchFreshness.isFreshSwitch(
                prevShown = "com.sina.weibo", ep = "com.taobao.taobao",
                boundNearBoot = false, warmingUp = true, warmupExempt = false, prevIsHome = false,
            )
        )
        // 0.18.37：预热期内从桌面切进 App 放行（真实的冷启动）
        assertTrue(
            SwitchFreshness.isFreshSwitch(
                prevShown = "com.miui.home", ep = "com.taobao.taobao",
                boundNearBoot = false, warmingUp = true, warmupExempt = false, prevIsHome = true,
            )
        )
        // 不是预热期时，桌面切来原本就放行
        assertTrue(
            SwitchFreshness.isFreshSwitch(
                prevShown = "com.miui.home", ep = "com.taobao.taobao",
                boundNearBoot = false, warmingUp = false, warmupExempt = false, prevIsHome = true,
            )
        )
        // 同包不算，哪怕 prevIsHome 传了 true 也不影响「同包」这一条
        assertFalse(
            SwitchFreshness.isFreshSwitch(
                prevShown = "com.taobao.taobao", ep = "com.taobao.taobao",
                boundNearBoot = true, warmingUp = true, warmupExempt = false, prevIsHome = true,
            )
        )
        assertTrue(
            SwitchFreshness.isFreshSwitch(
                prevShown = null, ep = "com.miui.ad.container",
                boundNearBoot = true, warmingUp = true, warmupExempt = true,
            )
        )
    }

    @Test
    fun `绑定时刻落在开机窗口内才算 near boot`() {
        assertTrue(SwitchFreshness.boundNearBoot(0L))
        assertTrue(SwitchFreshness.boundNearBoot(30_000L))
        assertTrue(SwitchFreshness.boundNearBoot(179_999L))
        assertFalse(SwitchFreshness.boundNearBoot(SwitchFreshness.BOOT_BIND_WINDOW_MS))
        assertFalse(SwitchFreshness.boundNearBoot(3_600_000L))
        assertFalse(SwitchFreshness.boundNearBoot(-1L))
    }
}
