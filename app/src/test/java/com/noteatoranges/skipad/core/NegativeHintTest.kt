package com.noteatoranges.skipad.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 0.18.38：负向词（教程 / 引导 / 登录族）判定。
 *
 * 2026-12-24 迅雷实测：首页登录浮层 LoginContainerActivity 的关闭按钮 desc 是「关闭登录」
 * （144x144），被 `splash-close-text` 的前缀「关闭」命中并点掉，还记了一次 verified。
 * 登录浮层不是广告，关闭钮的文案 / desc 里带登录、注册字样的整条拒绝。
 *
 * 反向也要钉住：真正的开屏关闭词（关闭提示按钮 / 关闭 3）与跳过词不能被误拦——
 * 头条系的开屏关闭钮就叫「关闭提示按钮」，拦了就漏跳。
 */
class NegativeHintTest {

    @Test
    fun `登录浮层的关闭按钮被负向词拦住`() {
        assertTrue(negativeHintHit("关闭登录"))
        assertTrue(negativeHintHit("关闭登录页"))
        assertTrue(negativeHintHit("关闭登录弹窗"))
        assertTrue(negativeHintHit("close login"))
        assertTrue(negativeHintHit("com.xunlei.downloadprovider:id/login_close"))
        assertTrue(negativeHintHit("登录"))
        // 老词表里的引导类照旧拦
        assertTrue(negativeHintHit("跳过新手引导"))
        assertTrue(negativeHintHit("skip tutorial"))
        // 0.18.59：58同城首页定位弹窗的关闭按钮
        assertTrue(negativeHintHit("关闭定位提示"))
    }

    @Test
    fun `真正的开屏关闭词与跳过词不被负向词误拦`() {
        assertFalse(negativeHintHit("关闭提示按钮"))
        assertFalse(negativeHintHit("关闭 3"))
        assertFalse(negativeHintHit("关闭"))
        assertFalse(negativeHintHit("close"))
        assertFalse(negativeHintHit("跳过"))
        assertFalse(negativeHintHit("跳过 5s"))
        assertFalse(negativeHintHit("跳过广告，进入app"))
        assertFalse(negativeHintHit("Skip 5s"))
        assertFalse(negativeHintHit(""))
        assertFalse(negativeHintHit(null))
    }
}
