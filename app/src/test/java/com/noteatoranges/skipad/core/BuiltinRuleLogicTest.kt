package com.noteatoranges.skipad.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 内置规则与文本长度闸的纯逻辑测试。
 *
 * 只测两样东西：viewId 怎么判命中、文本长度上限怎么算。它们都不依赖 Android 运行时，
 * 所以能在 JVM 上直接跑，不需要 Robolectric，也不需要伪造 AccessibilityNodeInfo。
 *
 * 为什么先测这两个：
 * - viewId 判定是 0.17.33 最大一次改动的核心（SDK 前缀 + 关闭语义），改错就是点击
 *   广告上的「下载」按钮，后果最重；
 * - 文本长度闸决定正文里提到关键字会不会被点，是误点的第二道闸。
 *
 * 其余依赖节点的判定（面积、位置、可见性）不在这一层测——那需要真实节点树，
 * 在没设备的时候伪造出来只会测到假东西。
 */
class BuiltinRuleLogicTest {

    private fun rule(id: String) = BuiltinRules.defaults().first { it.id == id }

    // —— viewId 判定 ——

    @Test
    fun `SDK 前缀必须带关闭语义才算命中`() {
        val r = rule("ad-sdk-viewid")
        // 广告 CTA：含 gdt_ 但不是关闭按钮，必须拒绝
        assertFalse(r.viewIdHit("com.qq.e:id/gdt_btn_download"))
        assertFalse(r.viewIdHit("com.qq.e:id/gdt_btn_install"))
        assertFalse(r.viewIdHit("topon:layout/topon_btn_cta"))
        // 关闭钮：前缀 + close/skip，必须命中
        assertTrue(r.viewIdHit("com.qq.e:id/gdt_btn_close"))
        assertTrue(r.viewIdHit("ksad_skip_view"))
        assertTrue(r.viewIdHit("hiad_splash_close"))
        assertTrue(r.viewIdHit("topon_splash_dismiss"))
        // 0.17.46 起 tt_ 不再由这条规则负责；tt_splash_skip_btn 含 skip，
        // 由 ad-skip-viewid 命中（见「skip 关键字规则只看有没有 skip」）
        assertFalse(r.viewIdHit("tt_splash_skip_btn"))
    }

    @Test
    fun `tt_ 前缀下的业务关闭钮不能进射程`() {
        val r = rule("ad-sdk-viewid")
        // 49 个真实 APK 的 ARSC 全表里，tt_ 覆盖 31 个包，其中 30 个包里
        // 含 close 的 id 全是业务控件。移除 tt_ 就是为这组名字：它们点了没有一次
        // 是「跳过广告」，淘宝 3D 试穿的关闭被点掉会直接打断用户正在做的事。
        assertFalse(r.viewIdHit("tt_detail_3d_tryon_close"))
        assertFalse(r.viewIdHit("tt_detail_3d_tryon_error_close"))
        assertFalse(r.viewIdHit("tt_cj_pay_common_dialog_cancel_btn_view"))
        assertFalse(r.viewIdHit("tt_time_list_close_btn"))
        assertFalse(r.viewIdHit("tt_comment_close"))
        assertFalse(r.viewIdHit("tt_titlebar_close"))
    }

    @Test
    fun `bsyad 与 mimo 两家前缀命中真实关闭钮`() {
        val r = rule("ad-sdk-viewid")
        // 名字取自 ARSC 全表，两家的 id 在各自 2 个包里逐字相同
        assertTrue(r.viewIdHit("bsyad_plg_iv_ad_close"))
        assertTrue(r.viewIdHit("bsyad_plg_iv_patch_close"))
        assertTrue(r.viewIdHit("bsyad_plg_reward_qget_close"))
        assertTrue(r.viewIdHit("mimo_banner_view_close"))
        assertTrue(r.viewIdHit("mimo_interstitial_close_img"))
        assertTrue(r.viewIdHit("mimo_reward_close_img"))
    }

    @Test
    fun `bsyad 与 mimo 两家的广告 CTA 仍在射程外`() {
        val r = rule("ad-sdk-viewid")
        assertFalse(r.viewIdHit("bsyad_plg_tv_cta_cli"))
        assertFalse(r.viewIdHit("bsyad_plg_interaction_view"))
        assertFalse(r.viewIdHit("mimo_splash_download_btn"))
        assertFalse(r.viewIdHit("mimo_splash_media_view"))
    }

    @Test
    fun `穿山甲广告角标不能当成关闭按钮`() {
        val r = rule("ad-sdk-viewid")
        // csj_ad_logo 曾在内置表里，点击是打开落地页，不是关闭
        assertFalse(r.viewIdHit("csj_ad_logo"))
    }

    @Test
    fun `不含任何 SDK 前缀的 id 不走这条规则`() {
        val r = rule("ad-sdk-viewid")
        assertFalse(r.viewIdHit("com.example:id/close_btn"))
        assertFalse(r.viewIdHit("mine_edit_button"))
    }

    @Test
    fun `TopOn京东腾讯三家前缀命中真实关闭钮`() {
        val r = rule("ad-sdk-viewid")
        // 名字取自 0.17.36 的真机 APK 资源表，不是编的
        assertTrue(r.viewIdHit("anythink_splash_tv_skip"))
        assertTrue(r.viewIdHit("anythink_myoffer_splash_skip_area"))
        assertTrue(r.viewIdHit("jad_splash_skip_btn"))
        assertTrue(r.viewIdHit("noah_native_splash_skip"))
        assertTrue(r.viewIdHit("noah_mm_splash_skip"))
    }

    @Test
    fun `三家前缀不会把广告 CTA 放进射程`() {
        val r = rule("ad-sdk-viewid")
        // 含前缀但没有关闭语义：点了就是唤起商店或触发下载
        assertFalse(r.viewIdHit("anythink_myoffer_splash_ad_install_btn"))
        assertFalse(r.viewIdHit("jad_splash_click_area_container"))
        assertFalse(r.viewIdHit("noah_splash_lp_top"))
        // 倒计时数字单独存在时不算关闭钮，只能是按钮的一部分
        assertFalse(r.viewIdHit("jad_tv_video_count"))
        assertFalse(r.viewIdHit("noah_native_splash_countdown"))
    }

    @Test
    fun `百度 bd_ 前缀命中真实关闭钮`() {
        val r = rule("ad-sdk-viewid")
        // 0.17.88 起 bd_ 进入点击前缀表。证据是官方 aar 的 R.txt（com.baidu:mobads:9.46.0），
        // 155 条资源里 140 余条以 bd_ 开头；下面按同一命名规范取关闭钮样本
        assertTrue(r.viewIdHit("bd_btn_close"))
        assertTrue(r.viewIdHit("bd_splash_close"))
        assertTrue(r.viewIdHit("bd_ad_close_img"))
        assertTrue(r.viewIdHit("bd_splash_skip"))
        assertTrue(r.viewIdHit("bd_btn_dismiss"))
        assertTrue(r.viewIdHit("BD_SPLASH_CLOSE"))
    }

    @Test
    fun `百度 bd_ 前缀下的广告 CTA 仍在射程外`() {
        val r = rule("ad-sdk-viewid")
        // 开屏上这些全是「点击即跳落地页 / 唤起下载」，点错一次就是一次广告转化
        assertFalse(r.viewIdHit("bd_btn_more"))
        assertFalse(r.viewIdHit("bd_btn_download"))
        assertFalse(r.viewIdHit("bd_btn_install"))
        assertFalse(r.viewIdHit("bd_ad_logo"))
        assertFalse(r.viewIdHit("bd_ic_white_cross"))   // 关闭图标的 drawable 名，不含 close
        assertFalse(r.viewIdHit("bd_progressbar"))      // 倒计时环
        assertFalse(r.viewIdHit("bd_btn_video_play"))
    }

    @Test
    fun `mobads 只作证据前缀不进点击面`() {
        val r = rule("ad-sdk-viewid")
        // 百度老式资源命名（mobads_cutom_notification_layout）。没人验证过它下面
        // 关闭钮长什么样，所以只让 hasAdEvidence 认，不让点击规则认
        assertTrue(BuiltinRules.AD_EVIDENCE_PREFIXES.any { "mobads_splash_close".contains(it) })
        assertFalse(r.viewIdHit("mobads_splash_close"))
    }

    @Test
    fun `viewId 判定忽略大小写`() {
        val r = rule("ad-sdk-viewid")
        assertTrue(r.viewIdHit("GDT_BTN_CLOSE"))
        assertFalse(r.viewIdHit("GDT_BTN_DOWNLOAD"))
    }
    @Test
    fun `skip 关键字规则只看有没有 skip`() {
        val r = rule("ad-skip-viewid")
        assertTrue(r.viewIdHit("tt_splash_skip_btn"))
        assertTrue(r.viewIdHit("skip"))
        assertFalse(r.viewIdHit("gdt_btn_download"))
    }

    @Test
    fun `splash 加关闭语义的 viewId 无 SDK 前缀也命中`() {
        // 0.18.24：App 自己的命名（splash_close / splashAdSkip）——按钮纯图、无文字时的开屏关闭钮
        val r = rule("splash-close-viewid")
        assertTrue(r.viewIdHit("com.x:id/splash_close"))
        assertTrue(r.viewIdHit("com.x:id/splashAdClose"))
        assertTrue(r.viewIdHit("com.x:id/splash_skip_btn"))
        assertTrue(r.viewIdHit("com.x:id/splash_dialog_dismiss"))
        // 只有 splash 没有关闭语义，或只有关闭语义不叫 splash → 不认
        assertFalse(r.viewIdHit("com.x:id/splash_ad_download"))
        assertFalse(r.viewIdHit("com.x:id/splash_loading"))
        assertFalse(r.viewIdHit("com.x:id/close_btn"))
        assertFalse(r.viewIdHit("com.x:id/main_splash_banner"))
    }

    @Test
    fun `开屏会员推广页的 hide_view 关闭钮（迅雷实测）也命中`() {
        // 0.18.38：迅雷 2026-12-24 实测 viewId = splash_member_ad_hide_view，无文字无 desc，
        // 旧关闭语义词表（close/dismiss/skip/cancel）一条都不沾 → 30 次扫描零命中。
        val r = rule("splash-close-viewid")
        assertTrue(r.viewIdHit("com.xunlei.downloadprovider:id/splash_member_ad_hide_view"))
        assertTrue(r.viewIdHit("com.x:id/splash_ad_hide"))
        assertTrue(r.viewIdHit("com.x:id/splashHideView"))
        // hide 只在 splash-close-viewid 生效，SDK 前缀规则（ad-sdk-viewid）不跟着放宽
        assertFalse(rule("ad-sdk-viewid").viewIdHit("com.qq.e:id/gdt_btn_hide"))
    }

    @Test
    fun `内置规则 id 集合覆盖核验依赖的全部条目`() {
        // 核验靠这个集合判断「这条命中该用内置扫描器复核」。规则改名而这里没跟上，
        // 结果就是又退回「点完就记账」——统计重新开始说谎，且没有任何报错。
        assertEquals(
            setOf(
                "ad-skip-viewid",
                "ad-sdk-viewid",
                "splash-close-viewid",
                "splash-common-text",
                "splash-close-text",
                "splash-close-symbol",
                "splash-close-letter-x",
                "splash-countdown-regex",
                "splash-countdown-num",
            ),
            BuiltinRules.ids,
        )
    }

    @Test
    fun `开屏关闭词用首尾闸 X 符号单独一条用长度闸`() {
        // 关闭词：strictText 要求落在文本首尾；不含单字符符号（否则会被剥成空串）
        val t = rule("splash-close-text")
        assertTrue(t.strictText)
        assertTrue(t.patterns.containsAll(listOf("关闭", "關閉", "close")))
        assertFalse(t.patterns.any { it.length <= 1 })
        assertEquals(12, t.maxTextLength)
        // X 符号：strictText 会把「×」当首尾符号剥掉 → 必须关掉，靠 2 字长度闸兜底
        val s = rule("splash-close-symbol")
        assertFalse(s.strictText)
        assertTrue(s.patterns.containsAll(listOf("×", "✕")))
        assertEquals(2, s.maxTextLength)
    }

    // —— 文本长度闸 ——

    @Test
    fun `命中两字词只允许再加八个字`() {
        // 「跳过」+8 = 10：正常按钮文案都在这之内
        assertEquals(10, textLenLimit(maxTextLength = 24, byText = true, hitLen = 2, slack = 8))
    }

    @Test
    fun `长短语不超过规则绝对上限`() {
        assertEquals(24, textLenLimit(maxTextLength = 24, byText = true, hitLen = 20, slack = 8))
    }

    @Test
    fun `非文本命中用绝对上限`() {
        // viewId / 正则命中没有确定短语，不该被相对闸误杀
        assertEquals(24, textLenLimit(maxTextLength = 24, byText = false, hitLen = 0, slack = 8))
        assertEquals(24, textLenLimit(maxTextLength = 24, byText = true, hitLen = 0, slack = 8))
    }

    // —— 0.18.34：ASCII 单字母 X / 倒计时全角数字 / 广告词证据 / 核验通道 ——

    @Test
    fun `ASCII 单字母 X 关闭钮只认整串`() {
        val r = rule("splash-close-letter-x")
        assertTrue(r.regex)
        val re = r.patterns.single().toRegex()
        assertTrue(re.matches("X"))
        assertTrue(re.matches(" x "))
        assertTrue(re.matches("Ｘ"))
        assertFalse(re.matches("xx"))
        assertFalse(re.matches("x2"))
        assertFalse(re.matches("close"))
        assertEquals(4, r.maxTextLength)
    }

    @Test
    fun `倒计时规则认全角数字 邻词补 close 与韩文 位置放到顶部整幅`() {
        val num = rule("splash-countdown-num")
        val re = num.patterns.single().toRegex()
        assertTrue(re.matches("５"))
        assertTrue(re.matches("3秒"))
        // Android RectF 在 JVM 单测里是空实现（字段不存值），zone 只钉非空；边界靠代码审查
        assertTrue(num.zone != null)
        assertTrue(num.neighborHints.containsAll(listOf("close", "건너뛰기")))
        val cr = rule("splash-countdown-regex").patterns.single().toRegex()
        assertTrue(cr.containsMatchIn("５秒后跳过"))
        assertTrue(cr.containsMatchIn("3s后跳过"))
    }

    @Test
    fun `viewId 只看资源名本体 包名里的 splash 或 gdt_ 不算证据`() {
        // 0.18.36：完整资源名是 包名:id/条目名，包名片段不能当证据（探针 D2 回归）
        val splash = rule("splash-close-viewid")
        assertFalse(splash.viewIdHit("com.test.splashprobe2:id/iv_close"))
        assertTrue(splash.viewIdHit("com.test.splashprobe2:id/splash_close"))
        val sdk = rule("ad-sdk-viewid")
        assertFalse(sdk.viewIdHit("com.gdt.e:id/btn_close"))
        assertTrue(sdk.viewIdHit("com.gdt.e:id/gdt_btn_close"))
        val skip = rule("ad-skip-viewid")
        assertFalse(skip.viewIdHit("com.skip.e:id/btn_close"))
        assertTrue(skip.viewIdHit("com.skip.e:id/skip_btn"))
    }

    @Test
    fun `广告词证据按词长放宽 英文长词不再被卡死`() {
        assertTrue(BuiltinRules.adTextHint("广告"))
        assertTrue(BuiltinRules.adTextHint("Sponsored"))
        assertTrue(BuiltinRules.adTextHint("Advertisement"))
        assertFalse(BuiltinRules.adTextHint(null))
        assertFalse(BuiltinRules.adTextHint(""))
        assertFalse(BuiltinRules.adTextHint("这是一段很长的正文里面提到了广告两个字超过十个字"))
    }

    @Test
    fun `内置词表关闭后仍复核手输关键字`() {
        assertTrue(BuiltinRules.scannerVerifyAllowed("kw", false))
        assertTrue(BuiltinRules.scannerVerifyAllowed("kw:com.a", false))
        assertFalse(BuiltinRules.scannerVerifyAllowed("splash-common-text", false))
        assertTrue(BuiltinRules.scannerVerifyAllowed("splash-common-text", true))
    }
}
