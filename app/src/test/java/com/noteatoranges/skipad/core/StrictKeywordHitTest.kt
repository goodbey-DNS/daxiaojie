package com.noteatoranges.skipad.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.18.33：内置通用词（strictText）的首尾判定。
 *
 * 关键字本来就要落在文本首 / 尾（去掉首尾标点后）；0.18.33 额外放行「前置倒计时」
 * 写法（`5s 跳过广告` / `3秒后跳过广告`）——倒计时前缀本身就是开屏语境。
 * 判错方向是漏跳（少放行）不是误点，所以边界要钉死：只有「1~2 位数字 + 可选秒/s
 * + 可选后/之後 + 可选分隔符」能当前缀，其余正文照旧拒。
 */
class StrictKeywordHitTest {

    @Test
    fun `首尾命中照旧放行`() {
        assertTrue(strictKeywordHit("跳过", "跳过"))
        assertTrue(strictKeywordHit("跳过广告", "跳过"))
        assertTrue(strictKeywordHit("跳过广告 5s", "跳过"))
        assertTrue(strictKeywordHit("5s 跳过", "跳过"))
        assertTrue(strictKeywordHit("跳过广告，进入app", "跳过"))
        assertTrue(strictKeywordHit("开屏广告关闭", "关闭"))
    }

    @Test
    fun `前置倒计时之后关键字在开头_放行`() {
        assertTrue(strictKeywordHit("5s 跳过广告", "跳过"))
        assertTrue(strictKeywordHit("5s跳过广告", "跳过"))
        assertTrue(strictKeywordHit("3秒后跳过广告", "跳过"))
        assertTrue(strictKeywordHit("3秒之后跳过广告", "跳过"))
        assertTrue(strictKeywordHit("5 秒后，跳过广告", "跳过"))
        assertTrue(strictKeywordHit("10s 跳过广告", "跳过"))
        assertTrue(strictKeywordHit("3秒后关闭广告", "关闭"))
        // 全角数字同样认
        assertTrue(strictKeywordHit("５秒后跳过广告", "跳过"))
        // 英文倒计时也一样
        assertTrue(strictKeywordHit("5s skip ad", "skip"))
    }

    @Test
    fun `前置倒计时放行仍要求关键字本身命中`() {
        assertFalse(strictKeywordHit("5s 跳过广告", "关闭"))
    }

    @Test
    fun `正文里夹带关键字仍不放行`() {
        assertFalse(strictKeywordHit("广告跳过项目", "跳过"))
        assertFalse(strictKeywordHit("怎么跳过这一步", "跳过"))
        assertFalse(strictKeywordHit("如何跳过广告", "跳过"))
        assertFalse(strictKeywordHit("请关闭后重试", "关闭"))
    }

    @Test
    fun `数字后面不是计时单位时不当前置倒计时`() {
        assertFalse(strictKeywordHit("3步教你跳过广告", "跳过"))
        assertFalse(strictKeywordHit("2026跳过广告", "跳过"))
        assertFalse(strictKeywordHit("100s 跳过广告", "跳过"))
    }
}
