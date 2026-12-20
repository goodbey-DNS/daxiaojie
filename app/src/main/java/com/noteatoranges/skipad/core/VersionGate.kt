package com.noteatoranges.skipad.core

/**
 * 0.18.31：规则限定 App 版本（0.18.26 待办 P2 最后一项，对照 GKD 的 versionCode / versionName matcher）。
 *
 * 用途：某个 App 改版换了控件之后，旧规则可能在新版上失配甚至点错；给它限定一个版本区间，
 * 版本一变规则自动停用（宁可漏跳，不可误点）。
 * 三个条件都是可选的：不填 = 对所有版本生效（旧规则 / 快照新建规则行为不变）。
 */
object VersionGate {

    /**
     * @param versionCode   已装 App 的 versionCode
     * @param versionName   已装 App 的 versionName（可为 null）
     * @param minVersionCode 最小 versionCode（0 = 不限，含）
     * @param maxVersionCode 最大 versionCode（0 = 不限，含）
     * @param versionNamePrefix versionName 前缀（空/null = 不限）
     */
    fun allows(
        versionCode: Long,
        versionName: String?,
        minVersionCode: Long,
        maxVersionCode: Long,
        versionNamePrefix: String?,
    ): Boolean {
        if (minVersionCode > 0L && versionCode < minVersionCode) return false
        if (maxVersionCode > 0L && versionCode > maxVersionCode) return false
        if (!versionNamePrefix.isNullOrBlank() && !(versionName ?: "").startsWith(versionNamePrefix)) return false
        return true
    }

    /** 三个限定都没填 → 不必去查已装版本（快路径） */
    fun constrained(minVersionCode: Long, maxVersionCode: Long, versionNamePrefix: String?): Boolean =
        minVersionCode > 0L || maxVersionCode > 0L || !versionNamePrefix.isNullOrBlank()
}
