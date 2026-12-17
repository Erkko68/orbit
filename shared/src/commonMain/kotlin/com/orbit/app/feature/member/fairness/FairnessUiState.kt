package com.orbit.app.feature.member.fairness

import com.orbit.app.domain.usecase.EffortShare

data class FairnessUiState(
    val loading: Boolean = true,
    val historyFailed: Boolean = false,
    val membersFailed: Boolean = false,
    val shares: List<EffortShare> = emptyList(),
) {
    val loadFailed: Boolean get() = historyFailed || membersFailed
    val hasEffort: Boolean get() = shares.any { it.totalMinutes > 0 }
    /** The share of [memberId], once anyone has effort: without any there is nothing to compare. */
    fun share(memberId: String): EffortShare? = shares.firstOrNull { it.memberId == memberId }?.takeIf { hasEffort }
}

/** Display-only rounding; exact minute totals remain available to the calculation and future callers. */
internal val EffortShare.roundedPercentage: Int
    get() = if (totalMinutes == 0L) 0 else ((minutes * 100 + totalMinutes / 2) / totalMinutes).toInt()

internal val EffortShare.roundedEqualPercentage: Int
    get() = if (memberCount == 0) 0 else (100 + memberCount / 2) / memberCount
