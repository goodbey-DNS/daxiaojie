package com.noteatoranges.skipad.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 0.18.32：开屏关键字一律全局（所有 App 的开屏生效）的数据契约。 */
class KeywordRuleTest {

    @Test
    fun `全局词表的 app 是星号`() {
        val g = KeywordRule(id = "1", app = KeywordRule.GLOBAL_APP, appLabel = KeywordStore.ALL_APPS_LABEL, hits = listOf("放弃福利"), excludes = emptyList())
        assertTrue(g.isGlobal)
        val p = KeywordRule(id = "2", app = "com.taobao.taobao", appLabel = "淘宝", hits = listOf("x"), excludes = emptyList())
        assertFalse(p.isGlobal)
    }

    @Test
    fun `desc 拼接命中与排除`() {
        val k = KeywordRule(id = "1", app = KeywordRule.GLOBAL_APP, appLabel = "", hits = listOf("放弃福利", "暂不需要"), excludes = listOf("开通会员"))
        assertEquals("命中：放弃福利、暂不需要　排除：开通会员", k.desc)
        assertEquals("（空）", KeywordRule(id = "2", app = KeywordRule.GLOBAL_APP, appLabel = "", hits = emptyList(), excludes = emptyList()).desc)
    }
}
