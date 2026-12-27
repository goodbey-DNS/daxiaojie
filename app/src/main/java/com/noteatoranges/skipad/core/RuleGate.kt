package com.noteatoranges.skipad.core

/** [RuleGate.check] 的判定结果 */
enum class GateVerdict {
    /** 放行，可以进入动作流程 */
    OK,

    /** 这个键的次数已经用满 */
    MAXED,

    /** 还在冷却期内 */
    COOLDOWN,
}

/**
 * 规则闸门：冷却与次数上限的「检查 / 记账」两步（0.18.6，P1-8 拆开）。
 *
 * 以前检查通过就立刻记账（lastAt / count++），广告证据检查、ACTION_NONE、重复点击
 * 判断、实际点击失败（节点失效 / 手势失败）都会白白消耗次数与冷却；用户规则
 * maxCount 常常只有 1~2，一次失败就可能把当前页面永久拦住。现在只有动作真的成功后才 [commit]。
 *
 * 抽成纯类的理由：这段状态机放进约 3000 行的服务类里只能上真机靠广告碰运气，
 * 放在 JVM 上可以把「检查不消耗」「冷却边界」「次数上限」「换页保留冷却」
 * 这些边界一条条钉死。不碰 Android API，约定调用方单线程使用（服务里是 Io 单线程）。
 */
class RuleGate {

    private class Entry(var lastAt: Long = 0L, var count: Int = 0)

    private val state = HashMap<String, Entry>()

    /**
     * 只检查、不记账。
     *
     * @param maxCount `<= 0` 表示不限次数
     * @param cooldownMs `<= 0` 表示不设冷却
     */
    fun check(key: String, cooldownMs: Long, maxCount: Int, now: Long): GateVerdict {
        val st = state.getOrPut(key) { Entry() }
        if (maxCount > 0 && st.count >= maxCount) return GateVerdict.MAXED
        if (cooldownMs > 0 && st.lastAt > 0 && now - st.lastAt < cooldownMs) {
            return GateVerdict.COOLDOWN
        }
        return GateVerdict.OK
    }

    /** 动作真的成功后记账：更新冷却时间并累计次数 */
    fun commit(key: String, now: Long) {
        val st = state.getOrPut(key) { Entry() }
        st.lastAt = now
        st.count++
    }

    /**
     * 换 App / 换页：该 App 前缀下的次数全部归零，**冷却保留**。
     * 切出去看一眼通知栏再回来，不该立刻又获得一次点击机会。
     */
    fun resetCounts(prefix: String) {
        state.keys.filter { it.startsWith(prefix) }.forEach { state[it]?.count = 0 }
    }

    /**
     * 续窗：该 App 前缀下的冷却与次数全部清零。
     * 第二段广告是另一个页面，冷却留着等于续了个空窗（实测整段停在 gate-cd 里）。
     */
    fun resetAll(prefix: String) {
        state.keys.filter { it.startsWith(prefix) }.forEach {
            state[it]?.lastAt = 0L
            state[it]?.count = 0
        }
    }

    /**
     * 前缀下的键超过 [limit] 个时，删到只剩 [keep] 个（0.18.7，P2-16）。
     * 只动匹配前缀的键，不碰其它规则。
     */
    fun prune(prefix: String, limit: Int, keep: Int) {
        val keys = state.keys.filter { it.startsWith(prefix) }
        if (keys.size <= limit) return
        keys.take(keys.size - keep).forEach { state.remove(it) }
    }

    /** 当前次数（日志用） */
    fun countOf(key: String): Int = state[key]?.count ?: 0

    /** 上次动作时间（日志用） */
    fun lastAtOf(key: String): Long = state[key]?.lastAt ?: 0L
}
