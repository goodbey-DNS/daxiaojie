package com.noteatoranges.skipad.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 补刀前的身份核对（`PendingIdentity`）：0.18.6 P1-4。
 *
 * 点击后 800ms 核验时，同一 App 的页面可能已经换了内容。只按规则名/路径复核，
 * 会把「新页面上同路径或同位置的另一个控件」当成原目标补点一下。
 * 记下的是空串表示当时没采到，这一项不做要求——这条边界正是下面在测的。
 */
class PendingIdentityTest {

    private val cls = "android.widget.ImageView"
    private val rect = "100|200|110|220"

    // —— pathOk ——

    @Test
    fun `路径复核_类名与位置都一致才放行`() {
        assertTrue(PendingIdentity.pathOk(cls, rect, cls, rect))
    }

    @Test
    fun `路径复核_类名变了不放行`() {
        assertFalse(PendingIdentity.pathOk("android.widget.TextView", rect, cls, rect))
    }

    @Test
    fun `路径复核_位置桶变了不放行`() {
        assertFalse(PendingIdentity.pathOk(cls, "999|200|110|220", cls, rect))
    }

    @Test
    fun `路径复核_点击时没采到类名只看位置`() {
        assertTrue(PendingIdentity.pathOk("android.widget.TextView", rect, "", rect))
        assertFalse(PendingIdentity.pathOk("android.widget.TextView", "999|200|110|220", "", rect))
    }

    @Test
    fun `路径复核_点击时没采到位置桶只看类名`() {
        assertTrue(PendingIdentity.pathOk(cls, "999|200|110|220", cls, ""))
        assertFalse(PendingIdentity.pathOk("android.widget.TextView", rect, cls, ""))
    }

    @Test
    fun `路径复核_两项都没记下时恒放行`() {
        assertTrue(PendingIdentity.pathOk("", "", "", ""))
    }

    @Test
    fun `路径复核_当前读不到类名或位置而点击时记了_不放行`() {
        assertFalse(PendingIdentity.pathOk("", rect, cls, rect))
        assertFalse(PendingIdentity.pathOk(cls, "", cls, rect))
    }

    // —— userOk ——

    @Test
    fun `规则复核_页面与位置都一致才放行`() {
        assertTrue(PendingIdentity.userOk(rect, "com.a.SplashActivity", "com.a.SplashActivity", rect))
    }

    @Test
    fun `规则复核_页面变了不放行`() {
        assertFalse(PendingIdentity.userOk(rect, "com.a.SplashActivity", "com.a.MainActivity", rect))
    }

    @Test
    fun `规则复核_当前位置变了不放行`() {
        assertFalse(PendingIdentity.userOk("1|2|3|4", "com.a.SplashActivity", "com.a.SplashActivity", rect))
    }

    @Test
    fun `规则复核_当前页面未知时不比页面`() {
        assertTrue(PendingIdentity.userOk(rect, "com.a.SplashActivity", "", rect))
    }

    @Test
    fun `规则复核_点击时页面未知时不比页面`() {
        // 部分 App 的 WSC 事件不带类名：p_act 为空，只看位置
        assertTrue(PendingIdentity.userOk(rect, "", "com.a.MainActivity", rect))
    }

    @Test
    fun `规则复核_当前读不到位置而点击时记了_不放行`() {
        assertFalse(PendingIdentity.userOk("", "com.a.SplashActivity", "com.a.SplashActivity", rect))
    }

    @Test
    fun `规则复核_点击时没记位置桶只看页面`() {
        assertTrue(PendingIdentity.userOk("1|2|3|4", "com.a.SplashActivity", "com.a.SplashActivity", ""))
        assertFalse(PendingIdentity.userOk("1|2|3|4", "com.a.SplashActivity", "com.a.MainActivity", ""))
    }

    @Test
    fun `规则复核_两项都没记下时恒放行`() {
        assertTrue(PendingIdentity.userOk("", "", "", ""))
    }
}
