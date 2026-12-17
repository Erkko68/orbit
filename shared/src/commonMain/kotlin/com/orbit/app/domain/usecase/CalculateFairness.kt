package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Completion
import com.orbit.app.domain.model.Effort
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

val effortWindow = 30.days

/** Exact inputs for a member's share; rounding belongs only to the displayed percentage. */
data class EffortShare(val memberId: String, val minutes: Long, val totalMinutes: Long, val memberCount: Int)

/**
 * Current members' contributions in the inclusive interval [now - 30 days, now]. Former members' entries
 * remain in history but do not contribute to this comparison. Rejoining restores still-recent contributions.
 * No effort means no measured share, rather than evidence of unfairness.
 */
fun calculateFairness(completions: List<Completion>, memberIds: Collection<String>, now: Instant): List<EffortShare> {
    val members = memberIds.distinct().sorted()
    val since = now - effortWindow
    val minutes = completions.asSequence()
        .filter { !it.reopened && it.effortCredited && it.completedBy in members && it.completedAt in since..now }
        .mapNotNull { completion -> completion.effortMinutes?.takeIf { it in Effort.MINUTES }?.let { completion.completedBy to it.toLong() } }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, minutes) -> minutes.sum() }
    val total = minutes.values.sum()
    return members.map { EffortShare(it, minutes[it] ?: 0L, total, members.size) }
}
