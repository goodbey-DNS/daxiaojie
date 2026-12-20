package com.noteatoranges.skipad.core

/**
 * 0.18.26：Activity 前缀作用域（对照 GKD 的 activityIds / excludeActivityIds）。
 *
 * 纯函数，JVM 可测。两种用法：
 * - 用户规则：[matches] 判断当前 Activity 是否落在规则的「前缀列表 + 排除列表」里；
 *   旧规则只存一个 activity 值，[effectivePrefixes] 把它当成唯一前缀，行为不变。
 * - 内置开屏闸门：[isSplashLike] 复用 [SplashExtend.looksSplashLike] 的词根
 *   （splash / launch / loading / startup，故意不含 welcome）。
 */
object ActivityScope {

    /** 前缀列表条数上限：外部导入的数组不能无限塞（与 RuleStore.MAX_FIELD_LEN 同思路的闸） */
    const val MAX_PREFIXES = 8

    /** 单条前缀最大长度 */
    const val MAX_PREFIX_LEN = 200

    /**
     * Activity 是否匹配「前缀列表 + 排除列表」：
     * - 两边都空 = 不限（该 App 全部页面）；
     * - 有前缀或排除时，当前 Activity 为空 → 不匹配（不知道在哪个页面，就不动手）；
     * - 排除优先：任何排除项命中即 false；
     * - 前缀列表为空（只有排除项）→ 只要没被排除就算匹配。
     */
    fun matches(activity: String?, prefixes: List<String>, excludes: List<String>): Boolean {
        val a = activity?.trim().orEmpty()
        if (prefixes.isEmpty() && excludes.isEmpty()) return true
        if (a.isEmpty()) return false
        if (excludes.any { hit(a, it) }) return false
        if (prefixes.isEmpty()) return true
        return prefixes.any { hit(a, it) }
    }

    /**
     * 单条前缀判定：
     * - 完整前缀：`com.foo.welcome.WelcomeActivity` 以 `com.foo.welcome.` 开头 → 命中（GKD 的 startsWith 口径）；
     * - 兼容旧写法（0.18.26 之前 [com.noteatoranges.skipad.db.RuleStore.activityMatches] 的语义）：
     *   短名 / 带点短名按后缀认，`MainActivity` 仍会命中 `com.x.SomeMainActivity`（宽松后缀，记录在案）。
     */
    fun hit(activity: String, prefix: String): Boolean {
        val p = prefix.trim()
        if (p.isEmpty()) return false
        return activity == p ||
            activity.startsWith(p) ||
            activity.endsWith(p) ||
            activity.endsWith(".$p")
    }

    /** 前缀列表为空时退回旧的单个 activity 值（当唯一前缀）；两边都空 → 空列表 = 不限 */
    fun effectivePrefixes(activity: String?, activityPrefixes: List<String>): List<String> =
        activityPrefixes.map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty {
            listOfNotNull(activity?.trim()?.takeIf { it.isNotEmpty() })
        }

    /** 当前 Activity 是不是开屏/启动页类（与 SplashExtend 同一词根，不另立口径） */
    fun isSplashLike(activity: String?): Boolean = SplashExtend.looksSplashLike(activity)
}
