package com.noteatoranges.skipad.core

import kotlin.math.abs

/**
 * 像素规则的可调参数（0.18.18，高级选项）。
 *
 * 默认值按淘宝样本调好：搜索 ±10% 屏宽 / ±8% 屏高，阈值 0.90
 * （同图自匹配 1.0、无弹窗探针页最高 0.72，留了余量）。默认不动。
 *
 * 只允许在保守区间内调：阈值低于 0.85 误点面明显变大；搜索窗超过 ±18% 宽 / ±14% 高
 * 就接近整屏乱找，一律夹回区间——宁可让折腾的人调不动，也不放开误点口子。
 */
object PixelTuning {

    const val DEFAULT_SEARCH_X = PixelMatcher.SEARCH_X_RATIO
    const val DEFAULT_SEARCH_Y = PixelMatcher.SEARCH_Y_RATIO
    const val DEFAULT_THRESHOLD = PixelMatcher.MATCH_THRESHOLD

    const val MIN_SEARCH_X = 0.04f
    const val MAX_SEARCH_X = 0.18f
    const val MIN_SEARCH_Y = 0.04f
    const val MAX_SEARCH_Y = 0.14f
    const val MIN_THRESHOLD = 0.85f
    const val MAX_THRESHOLD = 1.00f

    data class Tuning(val searchX: Float, val searchY: Float, val threshold: Float)

    val DEFAULT = Tuning(DEFAULT_SEARCH_X, DEFAULT_SEARCH_Y, DEFAULT_THRESHOLD)

    /** 非数字 / 非正数落回默认值，其余夹进区间 */
    fun clamp(searchX: Float, searchY: Float, threshold: Float): Tuning {
        fun c(v: Float, lo: Float, hi: Float, def: Float): Float =
            if (v.isNaN() || v <= 0f) def else v.coerceIn(lo, hi)
        return Tuning(
            c(searchX, MIN_SEARCH_X, MAX_SEARCH_X, DEFAULT_SEARCH_X),
            c(searchY, MIN_SEARCH_Y, MAX_SEARCH_Y, DEFAULT_SEARCH_Y),
            c(threshold, MIN_THRESHOLD, MAX_THRESHOLD, DEFAULT_THRESHOLD),
        )
    }

    fun isDefault(t: Tuning): Boolean =
        abs(t.searchX - DEFAULT_SEARCH_X) < 1e-4f &&
            abs(t.searchY - DEFAULT_SEARCH_Y) < 1e-4f &&
            abs(t.threshold - DEFAULT_THRESHOLD) < 1e-4f
}
