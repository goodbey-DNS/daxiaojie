package com.noteatoranges.skipad.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 0.18.31：规则限定 App 版本（对照 GKD 的 versionCode / versionName matcher）。 */
class VersionGateTest {

    @Test
    fun `三个条件都不填 对所有版本生效`() {
        assertTrue(VersionGate.allows(123, "1.2.3", 0L, 0L, null))
        assertTrue(VersionGate.allows(123, null, 0L, 0L, ""))
        assertFalse(VersionGate.constrained(0L, 0L, null))
        assertFalse(VersionGate.constrained(0L, 0L, "  "))
    }

    @Test
    fun `versionCode 区间 含端点`() {
        assertFalse(VersionGate.allows(99, "x", 100L, 200L, null))
        assertTrue(VersionGate.allows(100, "x", 100L, 200L, null))
        assertTrue(VersionGate.allows(200, "x", 100L, 200L, null))
        assertFalse(VersionGate.allows(201, "x", 100L, 200L, null))
    }

    @Test
    fun `只填下限或上限`() {
        assertTrue(VersionGate.allows(500, "x", 500L, 0L, null))
        assertFalse(VersionGate.allows(499, "x", 500L, 0L, null))
        assertTrue(VersionGate.allows(500, "x", 0L, 600L, null))
        assertFalse(VersionGate.allows(601, "x", 0L, 600L, null))
    }

    @Test
    fun `versionName 前缀 空值不放行`() {
        assertTrue(VersionGate.allows(1, "9.1.0-beta", 0L, 0L, "9.1"))
        assertFalse(VersionGate.allows(1, "9.2.0", 0L, 0L, "9.1"))
        assertFalse(VersionGate.allows(1, null, 0L, 0L, "9.1"))
        assertTrue(VersionGate.constrained(0L, 0L, "9.1"))
    }
}
