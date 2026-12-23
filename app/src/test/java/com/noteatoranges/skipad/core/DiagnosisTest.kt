package com.noteatoranges.skipad.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 诊断翻译的回归测试。
 *
 * 这些场景在真机上很难逐个造出来（放弃、点进落地页、误点拦截都得等广告出问题），
 * 但它们的输入就是一行日志文本 —— 直接喂字符串比等真机便宜得多。
 */
class DiagnosisTest {

    private val labelOf: (String) -> String = { pkg ->
        when (pkg) {
            "com.sina.weibo" -> "微博"
            "com.tencent.mm" -> "微信"
            "com.taobao.taobao" -> "淘宝"
            else -> pkg
        }
    }

    private fun one(line: String): Diagnosis.Event? =
        Diagnosis.explain(listOf(line), labelOf).firstOrNull()

    @Test
    fun `verified 第一次点掉`() {
        val e = one("10:20:30.123 verified com.sina.weibo 「跳过」 (attempts=0)")
        requireNotNull(e)
        assertEquals(Diagnosis.Tone.OK, e.tone)
        assertEquals(Diagnosis.Kind.SKIP, e.kind)
        assertEquals("微博 跳过成功", e.title)
        assertTrue(e.detail.contains("第一次点击就生效"))
        assertEquals("10:20:30", e.time)
    }

    @Test
    fun `verified 补刀后成功要报次数`() {
        val e = one("10:20:30.123 verified com.sina.weibo 「跳过」 (attempts=2)")
        requireNotNull(e)
        assertTrue(e.detail.contains("点了 3 次才生效"))
    }

    @Test
    fun `giveup 报总点击次数且不计入跳过`() {
        val e = one(
            "10:20:30.123 giveup com.sina.weibo 「跳过」目标仍在(win, cls=android.widget.TextView " +
                "clickable=false bounds=(0, 0, 10, 10)), 已补刀2次不记账"
        )
        requireNotNull(e)
        assertEquals(Diagnosis.Tone.WARN, e.tone)
        assertEquals(Diagnosis.Kind.SKIP, e.kind)
        assertEquals("微博 没跳过去，已放弃", e.title)
        assertTrue(e.detail.contains("一共 3 次"))
        assertTrue(e.detail.contains("不计入跳过"))
    }

    @Test
    fun `landing 与 off-app 都算没跳成`() {
        val landing = one("10:20:30.123 landing com.taobao.taobao 新页面出现下载类 CTA，疑似点进广告，不记账")
        requireNotNull(landing)
        assertEquals("淘宝 点进了广告落地页", landing.title)
        assertEquals(Diagnosis.Kind.SKIP, landing.kind)

        val offApp = one("10:20:30.123 off-app com.sina.weibo → com.tencent.mm，不计入跳过")
        requireNotNull(offApp)
        assertEquals("微博 点完跳到了别的应用", offApp.title)
        assertTrue(offApp.detail.contains("微信"))
    }

    @Test
    fun `userfree-skip 说明为什么不敢点`() {
        val e = one("10:20:30.123 userfree-skip com.sina.weibo 「跳过」 无广告迹象且页面像主界面，不点")
        requireNotNull(e)
        assertEquals("微博 看到「跳过」但没敢点", e.title)
        assertEquals(Diagnosis.Tone.WARN, e.tone)
    }

    @Test
    fun `miss 把拒绝理由翻成人话`() {
        val e = one("10:20:30.123 miss com.taobao.taobao 「跳过」在中央区域(cx=610,cy=800) reject=「跳过」在中央区域(cx=610,cy=800)")
        requireNotNull(e)
        assertEquals(Diagnosis.Kind.MISS, e.kind)
        assertTrue(e.title.contains("淘宝"))
        assertTrue(e.detail.contains("屏幕正中间"))
    }

    @Test
    fun `miss 的 no-root 与 EXCLUDE 各有说法`() {
        val noRoot = one("10:20:30.123 miss com.sina.weibo reject=no-root")
        requireNotNull(noRoot)
        assertTrue(noRoot.detail.contains("系统没给出"))

        val exclude = one("10:20:30.123 miss com.sina.weibo EXCLUDE「教程」整屏放弃")
        requireNotNull(exclude)
        assertTrue(exclude.detail.contains("排除的词"))
    }

    @Test
    fun `预热期放过说清楚还会不会处理`() {
        val e = one("10:20:30.123 hot-skip com.sina.weibo warmup=8000ms")
        requireNotNull(e)
        assertEquals("微博 刚重连，先放过", e.title)
        assertTrue(e.detail.contains("8 秒"))
        assertTrue(e.detail.contains("之后再遇到会正常处理"))
    }

    @Test
    fun `看了一圈没命中才出结论 命中过的不重复说`() {
        val miss = one("10:20:30.123 hot-close com.sina.weibo scans=6 hits=0")
        requireNotNull(miss)
        assertEquals("微博 看了一圈，没找到跳过按钮", miss.title)

        assertNull(one("10:20:30.123 hot-close com.sina.weibo scans=6 hits=2"))
        assertNull(one("10:20:30.123 hot-close com.sina.weibo scans=0 hits=0"))
    }

    @Test
    fun `抓取的三种结局`() {
        val ok = one("10:20:30.123 capture nodes=48 pkg=com.sina.weibo windows=2")
        requireNotNull(ok)
        assertEquals("抓取快照：找到 48 个控件", ok.title)
        assertTrue(ok.detail.contains("微博"))

        val saved = one("10:20:30.123 snapshot saved /data/user/0/x/files/snap/1 nodes=48 1220x2712")
        requireNotNull(saved)
        assertEquals("快照已保存", saved.title)

        val empty = one("10:20:30.123 capture-empty attempts=3 fg=com.sina.weibo")
        requireNotNull(empty)
        assertEquals("快照没抓到内容", empty.title)
        assertTrue(empty.detail.contains("3 次"))
    }

    @Test
    fun `服务事件单独归类 不算跳过`() {
        val conn = one("10:20:30.123 service-connected 0.17.75")
        requireNotNull(conn)
        assertEquals(Diagnosis.Kind.SERVICE, conn.kind)
        assertTrue(conn.detail.contains("0.17.75"))

        val unbind = one("10:20:30.123 service-unbind")
        requireNotNull(unbind)
        assertEquals(Diagnosis.Kind.SERVICE, unbind.kind)
        assertEquals(Diagnosis.Tone.WARN, unbind.tone)
    }

    @Test
    fun `噪声行不产生事件`() {
        val noise = listOf(
            "10:20:30.123 scan com.sina.weibo 18ms: 「跳过」在中央区域(cx=1,cy=2) reject=「跳过」",
            "10:20:30.123 wsc com.sina.weibo prev=com.miui.home fresh=true cls=com.sina.weibo.MainActivity",
            "这一行根本没有时间戳",
            "",
        )
        assertTrue(Diagnosis.explain(noise, labelOf).isEmpty())
    }

    @Test
    fun `落盘时间戳也能解析`() {
        val e = one("11-04 10:20:30.123 verified com.sina.weibo 「跳过」 (attempts=0)")
        requireNotNull(e)
        assertEquals("10:20:30", e.time)
    }

    @Test
    fun `跳过成功后紧接着的过程行不再重复出现`() {
        val events = Diagnosis.explain(
            listOf(
                "10:20:30.123 verified com.sina.weibo 「跳过」 (attempts=0)",
                // 点掉之后引擎会再开一次窗口、扫几遍没命中：这条不能和上面同时展示
                "10:20:33.123 hot-close com.sina.weibo scans=3 hits=0",
                // 一分钟后又是一次独立开屏，应该保留
                "10:21:30.123 hot-close com.sina.weibo scans=3 hits=0",
            ),
            labelOf,
        )
        assertEquals(1, events.count { it.kind == Diagnosis.Kind.SKIP })
        assertEquals(1, events.count { it.kind == Diagnosis.Kind.MISS })
    }

    @Test
    fun `统计只算跳过结果 不把服务连接算成功`() {
        val events = Diagnosis.explain(
            listOf(
                "10:20:30.123 service-connected 0.17.75",
                "10:20:31.123 service-connected 0.17.75",
                "10:20:32.123 verified com.sina.weibo 「跳过」 (attempts=0)",
                "10:20:33.123 giveup com.taobao.taobao 「跳过」目标仍在(x, cls=y), 已补刀0次不记账",
            ),
            labelOf,
        )
        val t = Diagnosis.tally(events)
        assertEquals(1, t.ok)
        assertEquals(1, t.warn)

        val last = Diagnosis.lastSkip(events)
        requireNotNull(last)
        assertEquals("微博 跳过成功", last.title)

        val service = Diagnosis.lastService(events)
        requireNotNull(service)
        assertEquals(Diagnosis.Tone.OK, service.tone)
    }

    // —— 0.18.20：像素规则 / 采集 / 规则生成 的诊断翻译 ——

    @Test
    fun `pixel-hit 带模板序号能翻译成命中`() {
        val e = one("10:20:30.123 pixel-hit com.taobao.taobao id=r1 score=1.00 at=(949,1677) tpl=2")
        requireNotNull(e)
        assertEquals(Diagnosis.Tone.OK, e.tone)
        assertEquals(Diagnosis.Kind.SKIP, e.kind)
        assertEquals("淘宝 像素规则命中", e.title)
        assertTrue(e.detail.contains("相似度 1.00"))
        assertTrue(e.detail.contains("第 2 个模板"))
        // 主模板命中（无 tpl 后缀）不带模板序号
        val main = one("10:20:30.123 pixel-hit com.taobao.taobao id=r1 score=0.98 at=(949,1677)")
        requireNotNull(main)
        assertTrue(!main.detail.contains("模板"))
    }

    @Test
    fun `pixel-verify 三种结论分别翻译`() {
        val ok = one("10:20:31.123 pixel-verify ok com.taobao.taobao id=r1 tries=2")
        requireNotNull(ok)
        // INFO 而不是 OK：跳过成功由 pixel-hit 记，避免概览双重计数
        assertEquals(Diagnosis.Tone.INFO, ok.tone)
        assertTrue(ok.title.contains("像素规则生效"))

        val still = one("10:20:31.123 pixel-verify still-final com.taobao.taobao id=r1 score=0.92 tries=2")
        requireNotNull(still)
        assertEquals(Diagnosis.Tone.WARN, still.tone)
        assertTrue(still.title.contains("点了没关掉"))
        assertTrue(still.detail.contains("核验 2 次"))

        val inc = one("10:20:31.123 pixel-verify inconclusive com.taobao.taobao id=r1 code=3")
        requireNotNull(inc)
        assertEquals(Diagnosis.Tone.INFO, inc.tone)
        assertTrue(inc.title.contains("没截到核验图"))

        // 过程行（still 带 retry）不进诊断：不是结论
        assertNull(one("10:20:31.123 pixel-verify still com.taobao.taobao id=r1 score=0.92 retry=1"))
    }

    @Test
    fun `像素未命中 自动抓取 限流重试 都有人话`() {
        val miss = one("10:20:30.123 pixel-miss com.taobao.taobao id=r1 best=0.7638889 tpl=0/2")
        requireNotNull(miss)
        assertEquals(Diagnosis.Kind.MISS, miss.kind)
        assertTrue(miss.title.contains("没匹配到图案"))
        assertTrue(miss.detail.contains("0.7638889"))

        val ac = one("10:20:30.123 auto-capture com.taobao.taobao")
        requireNotNull(ac)
        assertEquals(Diagnosis.Kind.CAPTURE, ac.kind)
        assertTrue(ac.title.contains("自动抓一张快照"))

        val rl = one("10:20:30.123 capture-shot-ratelimit retry=1")
        requireNotNull(rl)
        assertEquals(Diagnosis.Tone.WARN, rl.tone)
        assertTrue(rl.title.contains("限流"))
    }

    @Test
    fun `规则生成三行能翻译 并进结论日志`() {
        val rg = one("10:20:30.123 pixel-rule-gen app=com.taobao.taobao id=r1 at=(499,2000) ratio=0.4,0.7 half=37 activity=-")
        requireNotNull(rg)
        assertEquals("淘宝 保存了一条像素规则", rg.title)
        val add = one("10:20:30.123 pixel-tpl-add app=com.taobao.taobao id=r1 n=2 at=(949,1678) ratio=0.7,0.6")
        requireNotNull(add)
        assertTrue(add.title.contains("第 2 个模板"))
        val node = one("10:20:30.123 rule-gen app=com.sina.weibo id=r9 vid=- text=跳过 path=- zone=-,-,-,- parent=- action=click")
        requireNotNull(node)
        assertEquals("微博 保存了一条规则", node.title)
        assertTrue(EngineTrace.isDecisionLine("pixel-rule-gen app=com.taobao.taobao id=r1 at=(1,2)"))
        assertTrue(EngineTrace.isDecisionLine("pixel-tpl-add app=com.taobao.taobao id=r1 n=2"))
        assertTrue(EngineTrace.isDecisionLine("rule-gen app=com.sina.weibo id=r9"))
    }

    @Test
    fun `开屏漏跳回执与作用域行能翻译`() {
        val ev = one("10:20:30.123 splash-evidence com.taobao.taobao scan=3")
        requireNotNull(ev)
        assertEquals(Diagnosis.Kind.MISS, ev.kind)
        assertEquals("淘宝 开屏页像有广告", ev.title)
        assertTrue(ev.detail.contains("第 3 次"))

        val miss = one("10:20:31.123 splash-miss com.taobao.taobao scans=31")
        requireNotNull(miss)
        assertEquals(Diagnosis.Tone.WARN, miss.tone)
        assertEquals(Diagnosis.Kind.MISS, miss.kind)
        assertEquals("淘宝 开屏没跳过", miss.title)
        assertTrue(miss.detail.contains("31 次"))

        val ex = one("10:20:32.123 splash-extend com.xunlei.downloadprovider cls=LaunchActivity +786ms")
        requireNotNull(ex)
        assertTrue(ex.title.contains("开屏页晚到"))
        assertTrue(ex.detail.contains("LaunchActivity"))
        assertTrue(ex.detail.contains("786ms"))

        val al = one("10:20:33.123 splash-act-allow com.test.splashprobe act=SplashGateActivity 规则=splash-close-text 开屏类 Activity，主界面闸放行")
        requireNotNull(al)
        assertTrue(al.title.contains("开屏类页面放行了文本规则"))
        assertTrue(al.detail.contains("SplashGateActivity"))
        assertTrue(al.detail.contains("splash-close-text"))

        // splash-window 只进原始日志，不进时间线（太频繁，留给原始日志看）
        assertNull(one("10:20:34.123 splash-window com.taobao.taobao open"))

        val mac = one("10:20:35.123 miss-auto-capture com.taobao.taobao")
        requireNotNull(mac)
        assertEquals(Diagnosis.Kind.CAPTURE, mac.kind)
        assertEquals("淘宝 开屏没跳过，已自动抓一张快照", mac.title)
    }

    // —— 0.18.35：没开窗 / 命中被闸 / 续窗 / 用户切走 的诊断翻译 ——

    @Test
    fun `switch-blocked 三种原因各有说法`() {
        val warm = one("10:20:30.123 switch-blocked com.sina.weibo reason=warmup prev=com.miui.home")
        requireNotNull(warm)
        assertEquals(Diagnosis.Kind.MISS, warm.kind)
        assertEquals("微博 这次没有开窗", warm.title)
        assertTrue(warm.detail.contains("20 秒预热"))

        val prev = one("10:20:31.123 switch-blocked com.sina.weibo reason=prev-unknown prev=null")
        requireNotNull(prev)
        assertTrue(prev.detail.contains("还认不出上一个 App"))

        val gap = one("10:20:32.123 switch-blocked com.sina.weibo reason=fallback-gap prev=com.miui.home")
        requireNotNull(gap)
        assertTrue(gap.detail.contains("60 秒"))

        val self = one("10:20:33.123 wcc-switch com.sina.weibo self=820ms 自证在场，判为滞后不切窗")
        requireNotNull(self)
        assertTrue(self.title.contains("判为滞后"))
        assertTrue(self.detail.contains("820ms"))

        val open = one("10:20:34.123 wcc-switch com.sina.weibo prev=com.miui.home")
        requireNotNull(open)
        assertTrue(open.title.contains("靠兜底开了开屏窗口"))
        assertTrue(open.detail.contains("com.miui.home"))
    }

    @Test
    fun `命中被闸拦下的几种原因都能翻译`() {
        val cd = one("10:20:30.123 gate-cd com.sina.weibo|splash-common-text 300ms/1200ms")
        requireNotNull(cd)
        assertEquals(Diagnosis.Kind.MISS, cd.kind)
        assertTrue(cd.title.contains("规则在冷却中"))
        assertTrue(cd.detail.contains("splash-common-text"))
        assertTrue(cd.detail.contains("300ms"))

        val max = one("10:20:31.123 gate-max com.sina.weibo|user:12 2/2")
        requireNotNull(max)
        assertTrue(max.title.contains("次数到上限"))
        assertTrue(max.detail.contains("2/2"))

        val cooldown = one("10:20:32.123 cooldown com.sina.weibo 367ms")
        requireNotNull(cooldown)
        assertTrue(cooldown.detail.contains("367ms"))

        val dup = one("10:20:33.123 match-dup com.sina.weibo 规则=splash-common-text")
        requireNotNull(dup)
        assertTrue(dup.title.contains("已经点过"))

        val clickDup = one("10:20:34.123 click-dup 121|10|151|19")
        requireNotNull(clickDup)
        assertTrue(clickDup.title.contains("已经点过"))

        val budget = one("10:20:35.123 hot-budget com.sina.weibo 40")
        requireNotNull(budget)
        assertTrue(budget.title.contains("扫描次数用完"))
        assertTrue(budget.detail.contains("40"))

        val dw = one("10:20:36.123 delay-wait com.sina.weibo 规则=user:1 30ms/150ms")
        requireNotNull(dw)
        assertTrue(dw.title.contains("等界面稳定"))

        val dt = one("10:20:37.123 delay-timeout com.sina.weibo 规则=user:1 9000ms>5000ms")
        requireNotNull(dt)
        assertEquals(Diagnosis.Tone.WARN, dt.tone)
        assertTrue(dt.title.contains("时序闸超时"))
    }

    @Test
    fun `续窗链路四行能翻译`() {
        val chk = one("10:20:30.123 retry-check com.sina.weibo new=SplashRecommendActivity lastHit=SplashActivity age=500 retried=null")
        requireNotNull(chk)
        assertTrue(chk.title.contains("续窗检查"))
        assertTrue(chk.detail.contains("retried=null"))

        val win = one("10:20:31.123 retry-window com.sina.weibo act=SplashRecommendActivity after=493ms")
        requireNotNull(win)
        assertTrue(win.title.contains("续开了一次开屏窗口"))
        assertTrue(win.detail.contains("493ms"))

        val hold = one("10:20:32.123 retry-hold-unknown com.sina.weibo cls=android.widget.FrameLayout 等下一次带类名的 WSC")
        requireNotNull(hold)
        assertTrue(hold.title.contains("续窗暂缓"))
        assertTrue(hold.detail.contains("FrameLayout"))

        val ns = one("10:20:33.123 retry-skip-not-splash com.sina.weibo act=MainActivity")
        requireNotNull(ns)
        assertTrue(ns.title.contains("不续窗"))

        val plain = one("10:20:34.123 retry-skip-plain com.sina.weibo act=MainActivity")
        requireNotNull(plain)
        assertTrue(plain.title.contains("空窗页"))
    }

    @Test
    fun `用户切走 命中未点 这些结果也有翻译`() {
        val u = one("10:20:30.123 user-left com.sina.weibo → com.miui.home（用户切走），不拉黑不记账")
        requireNotNull(u)
        assertEquals(Diagnosis.Kind.SKIP, u.kind)
        assertTrue(u.title.contains("点完你切走了"))
        assertTrue(u.detail.contains("com.miui.home"))

        val af = one("10:20:31.123 action-fail com.sina.weibo click 规则=splash-common-text")
        requireNotNull(af)
        assertTrue(af.title.contains("点击没发出去"))
        assertEquals(Diagnosis.Tone.WARN, af.tone)

        val mo = one("10:20:32.123 match-only com.sina.weibo 「跳过」 规则=user:1")
        requireNotNull(mo)
        assertTrue(mo.title.contains("只记录"))

        val ae = one("10:20:33.123 ad-evidence com.sina.weibo 「跳过」 规则=splash-common-text")
        requireNotNull(ae)
        assertEquals(Diagnosis.Kind.SKIP, ae.kind)
        assertTrue(ae.title.contains("采到广告证据"))

        val nae = one("10:20:34.123 no-ad-evidence com.sina.weibo 「跳过」 规则=splash-common-text")
        requireNotNull(nae)
        assertTrue(nae.title.contains("没广告迹象"))

        val st = one("10:20:35.123 splash-text-in-app com.sina.weibo 规则=splash-common-text 页面像主界面，不点")
        requireNotNull(st)
        assertTrue(st.title.contains("主界面闸拦下"))
    }

    @Test
    fun `miss 拒绝理由补齐 父容器 按钮级 主界面闸 方向`() {
        assertTrue(one("10:20:30.123 miss com.sina.weibo reject=「跳过」父容器不符")!!.detail.contains("父容器"))
        assertTrue(one("10:20:31.123 miss com.sina.weibo reject=「跳过」可点祖先不像按钮(1080x180)")!!.detail.contains("横幅或卡片"))
        assertTrue(one("10:20:32.123 miss com.sina.weibo reject=splash-text-in-app 规则=splash-common-text")!!.detail.contains("主界面/列表/输入框"))
        assertTrue(one("10:20:33.123 miss com.sina.weibo reject=「跳过」屏幕方向与记录不一致，规则停用")!!.detail.contains("屏幕方向"))
    }
}
