package com.noteatoranges.skipad.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 0.18.64：页内遮罩弹窗检测（OverlayGate） */
class OverlayGateTest {

    /** 造一张 100×200 的亮度图：底 90，中间一块亮卡片 240 */
    private fun overlayFrame(): IntArray {
        val w = 100; val h = 200
        val a = IntArray(w * h) { 90 }
        for (y in (h * 0.25f).toInt() until (h * 0.80f).toInt()) {
            for (x in (w * 0.10f).toInt() until (w * 0.90f).toInt()) a[y * w + x] = 240
        }
        return a
    }

    @Test
    fun `白页整屏 230 的画像`() {
        val lum = IntArray(100 * 200) { 230 }
        val p = OverlayGate.profile(lum, 100, 200)
        assertEquals(230, p.mean)
        assertEquals(1f, p.centerBright, 0.001f)
        assertEquals(230, p.centerMean)
    }

    @Test
    fun `暗底加中间亮卡片 → 遮罩弹窗判成立`() {
        val prev = OverlayGate.profile(IntArray(100 * 200) { 230 }, 100, 200)
        val cur = OverlayGate.profile(overlayFrame(), 100, 200)
        assertEquals(156, cur.mean)
        assertEquals(1f, cur.centerBright, 0.001f)
        assertTrue(OverlayGate.looksOverlay(prev, cur))
    }

    @Test
    fun `没有上一帧不算遮罩`() {
        val cur = OverlayGate.profile(overlayFrame(), 100, 200)
        assertFalse(OverlayGate.looksOverlay(null, cur))
    }

    @Test
    fun `亮度没怎么掉不算遮罩`() {
        val prev = OverlayGate.profile(IntArray(100 * 200) { 200 }, 100, 200)
        val cur = OverlayGate.profile(IntArray(100 * 200) { 190 }, 100, 200)
        assertFalse(OverlayGate.looksOverlay(prev, cur))
    }

    @Test
    fun `整屏还很亮不算遮罩`() {
        // 白页换灰白页：掉得不多、平均 210 仍偏亮
        val prev = OverlayGate.profile(IntArray(100 * 200) { 230 }, 100, 200)
        val cur = OverlayGate.profile(IntArray(100 * 200) { 210 }, 100, 200)
        assertFalse(OverlayGate.looksOverlay(prev, cur))
    }

    @Test
    fun `变暗但中心没有亮卡片（暗色页面）不算遮罩`() {
        val prev = OverlayGate.profile(IntArray(100 * 200) { 230 }, 100, 200)
        val cur = OverlayGate.profile(IntArray(100 * 200) { 40 }, 100, 200)
        assertFalse(OverlayGate.looksOverlay(prev, cur))
    }

    @Test
    fun `动作后屏幕亮回来算清掉了`() {
        val before = OverlayGate.profile(overlayFrame(), 100, 200)
        val after = OverlayGate.profile(IntArray(100 * 200) { 230 }, 100, 200)
        assertTrue(OverlayGate.cleared(before, after))
    }

    @Test
    fun `动作后屏幕没变亮算没清掉`() {
        val before = OverlayGate.profile(overlayFrame(), 100, 200)
        val after = OverlayGate.profile(overlayFrame(), 100, 200)
        assertFalse(OverlayGate.cleared(before, after))
    }

    @Test
    fun `空数组或尺寸不对返回空画像`() {
        val p = OverlayGate.profile(IntArray(0), 100, 200)
        assertEquals(0, p.mean)
        assertEquals(0f, p.centerBright, 0.001f)
        assertFalse(OverlayGate.looksOverlay(OverlayGate.Profile(230, 1f, 230), p))
    }

    @Test
    fun `登录账号类 Activity 不做遮罩治理`() {
        // sweep66 实测：大众点评 LoginLiteActivity「登录领券」被遮罩治理按了返回键
        assertTrue(OverlayGate.isLoginLikeActivity("com.dianping.main.login.picassologin.LoginLiteActivity"))
        assertTrue(OverlayGate.isLoginLikeActivity("com.xiaomi.mi.launch.login.LoginLoadingActivity"))
        assertTrue(OverlayGate.isLoginLikeActivity("com.foo.PassportActivity"))
        assertTrue(OverlayGate.isLoginLikeActivity("com.foo.SignInActivity"))
        assertTrue(OverlayGate.isLoginLikeActivity("com.foo.OAuthWebActivity"))
        assertFalse(OverlayGate.isLoginLikeActivity("com.taobao.tao.TBMainActivity"))
        assertFalse(OverlayGate.isLoginLikeActivity("com.ss.android.ugc.aweme.main.MainActivity"))
        assertFalse(OverlayGate.isLoginLikeActivity(null))
        assertFalse(OverlayGate.isLoginLikeActivity(""))
    }

    @Test
    fun `0点18点72 彩色卡片（绿色 120 亮度在暗底 76 上）—— 中心均匀亮块也判遮罩`() {
        // 淘宝红包签到绿卡：整屏均值 76、卡色亮度 ~120（<200，绝对亮格 0）——16 级亮度箱占中心 0.82
        val w = 100
        val h = 200
        val cur = IntArray(w * h) { 76 }
        for (y in 40 until 140) for (x in 10 until 90) cur[y * w + x] = 120
        val prev = IntArray(w * h) { 230 }
        val pc = OverlayGate.profile(cur, w, h)
        assertTrue("绝对亮格（≥200）仍是 0", pc.centerBright < 0.18f)
        assertTrue("中心均匀亮块应 ≥0.35", pc.centerPlateau >= 0.35f)
        assertTrue(OverlayGate.looksOverlay(OverlayGate.profile(prev, w, h), pc))
    }
}
