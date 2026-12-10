package com.orbit.app.domain.usecase

import kotlin.math.absoluteValue

/** The saved shares, in uid order. No zero shares are stored, even when cents are fewer than people. */
fun splitEqually(cents: Long, memberIds: Collection<String>): Map<String, Long> {
    require(cents > 0)
    val ids = memberIds.distinct().sorted()
    require(ids.isNotEmpty())
    val each = cents / ids.size
    val extra = cents % ids.size
    return ids.mapIndexedNotNull { index, id ->
        val share = each + if (index < extra) 1 else 0
        (id to share).takeIf { share > 0 }
    }.toMap()
}

/** Exact shares must be non-negative and sum to the typed total without overflowing Long. */
fun splitExactly(cents: Long, shares: Map<String, Long>): Map<String, Long>? {
    if (cents <= 0 || shares.isEmpty()) return null
    var remaining = cents
    for (share in shares.values) {
        if (share < 0 || share > remaining) return null
        remaining -= share
    }
    return if (remaining == 0L) shares.toSortedMapByUid() else null
}

private fun Map<String, Long>.toSortedMapByUid(): Map<String, Long> =
    keys.sorted().mapNotNull { id -> getValue(id).takeIf { it > 0 }?.let { id to it } }.toMap()

/** A receipt line in a split (#99): its [amount] in minor units, below 0 for a discount, and the [members] who share it. */
data class SplitLine(val amount: Long, val members: Set<String>)

/**
 * Each line split evenly between its members, added up per person. Null unless the lines add up to exactly [cents],
 * every line has someone, and nobody ends up owed by a discount.
 */
// ponytail: each line's leftover cent goes to the lowest uid, so one person can carry a few cents; spread them if anyone minds.
fun splitByLines(cents: Long, lines: List<SplitLine>): Map<String, Long>? {
    if (cents <= 0 || lines.sumOf { it.amount } != cents || lines.any { it.members.isEmpty() }) return null
    val totals = mutableMapOf<String, Long>()
    lines.filter { it.amount != 0L }.forEach { line ->
        val sign = if (line.amount < 0) -1 else 1
        splitEqually(line.amount.absoluteValue, line.members).forEach { (id, part) ->
            totals[id] = (totals[id] ?: 0L) + sign * part
        }
    }
    return splitExactly(cents, totals)
}

/** Above this, `cents % sum * weight` could overflow Long. Real splits (2 : 1 : 1, percentages) are far below it. */
const val MAX_WEIGHT_SUM = 1_000_000_000L

/**
 * Weights (2 : 1 : 1) as cents: each person gets the floor of their part, and the leftover cents go one each to
 * the people with a positive weight, in uid order. A zero weight owes nothing.
 */
fun splitByWeights(cents: Long, weights: Map<String, Long>): Map<String, Long>? {
    if (cents <= 0 || weights.values.any { it !in 0..MAX_WEIGHT_SUM }) return null
    val sum = weights.values.sum()
    if (sum !in 1..MAX_WEIGHT_SUM) return null
    val floors = weights.mapValues { (_, weight) -> cents / sum * weight + cents % sum * weight / sum }
    var leftover = cents - floors.values.sum()
    return weights.keys.sorted().mapNotNull { id ->
        val extra = if (leftover > 0 && weights.getValue(id) > 0) 1L.also { leftover-- } else 0L
        (floors.getValue(id) + extra).takeIf { it > 0 }?.let { id to it }
    }.toMap()
}

/** Percentages in hundredths (12,50 % is 1250). They must add up to exactly 100 %. */
fun splitByPercentages(cents: Long, hundredths: Map<String, Long>): Map<String, Long>? =
    if (hundredths.values.all { it in 0..HUNDRED_PERCENT } && hundredths.values.sum() == HUNDRED_PERCENT) {
        splitByWeights(cents, hundredths)
    } else {
        null
    }

/** 100 %, in hundredths. */
const val HUNDRED_PERCENT = 10_000L

/** Fix the manual cents and share only the remainder. Zero remains selectable, but is not a saved debt. */
fun allocateCustom(cents: Long, manual: Map<String, Long>, automatic: Set<String>): Map<String, Long>? {
    if (cents <= 0 || manual.keys.any { it in automatic } || manual.isEmpty() && automatic.isEmpty()) return null
    var remaining = cents
    for (share in manual.values) {
        if (share < 0 || share > remaining) return null
        remaining -= share
    }
    if (automatic.isEmpty()) return splitExactly(cents, manual)
    val distributed = if (remaining == 0L) emptyMap() else splitEqually(remaining, automatic)
    return (manual + distributed).toSortedMapByUid()
}

/**
 * Manual hundredths stay fixed; automatic people share the exact remaining proportion, not rounded labels.
 * Only fractional entitlements receive residual cents. Fully manual input keeps #55's rounding.
 */
fun allocatePercentages(cents: Long, manual: Map<String, Long>, automatic: Set<String>): Map<String, Long>? {
    if (cents <= 0 || manual.keys.any { it in automatic }) return null
    if (automatic.isEmpty()) return splitByPercentages(cents, manual)
    var remaining = HUNDRED_PERCENT
    for (share in manual.values) {
        if (share < 0 || share > remaining) return null
        remaining -= share
    }
    // At most Int.MAX_VALUE people: denominator * numerator is below 2.2e17, even at Long.MAX_VALUE cents.
    val automaticDenominator = HUNDRED_PERCENT * automatic.size
    val parts = manual.mapValues { (_, value) -> percentagePart(cents, value, HUNDRED_PERCENT) } +
            automatic.associateWith { percentagePart(cents, remaining, automaticDenominator) }
    var leftover = cents - parts.values.sumOf { it.first }
    return parts.keys.sorted().mapNotNull { id ->
        val (floor, fractional) = parts.getValue(id)
        val extra = if (leftover > 0 && fractional) 1L.also { leftover-- } else 0L
        (floor + extra).takeIf { it > 0 }?.let { id to it }
    }.toMap()
}

private fun percentagePart(cents: Long, numerator: Long, denominator: Long): Pair<Long, Boolean> {
    val remainder = cents % denominator * numerator
    return (cents / denominator * numerator + remainder / denominator) to (remainder % denominator != 0L)
}
