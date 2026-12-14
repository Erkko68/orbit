package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Activity
import com.orbit.app.domain.model.ActivityTarget
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.deletableBy
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/** How long an item has to be left alone before it looks forgotten. */
const val FORGOTTEN_WEEKS = 4

/** How far back [suggestRemovals] needs the space's history. */
val FORGOTTEN_AFTER = (FORGOTTEN_WEEKS * 7).days

/** Why an item looks like one the space can do without. */
sealed interface RemovalReason {
    /** It was due on [deadline], weeks ago, and nobody did it or changed it since. */
    data class LongOverdue(val deadline: LocalDate) : RemovalReason

    /** Another open item has its title and schedule, as the plan checks (#86) define a duplicate. */
    data object Duplicate : RemovalReason

    /** A list without a date that nobody changed for [FORGOTTEN_WEEKS]. */
    data object ForgottenList : RemovalReason
}

data class SuggestedRemoval(val item: Item, val reason: RemovalReason)

/**
 * The open items of a space worth tidying up (#96), by plain rules: long overdue, then repeated, then forgotten lists,
 * each item once. [history] is the space's activity in the last [FORGOTTEN_AFTER]: an item it names, or one created
 * since, is in use, so only a duplicate of it can go. Of the items that repeat each other the one used last stays. Only
 * what [userId] may delete is suggested, and nothing is deleted here.
 */
fun suggestRemovals(
    items: List<Item>,
    history: List<Activity>,
    members: List<Member>,
    userId: String?,
    now: Instant,
    zone: TimeZone,
): List<SuggestedRemoval> {
    val since = now - FORGOTTEN_AFTER
    val sinceDay = since.toLocalDateTime(zone).date
    val lastChange = history.filter { it.target == ActivityTarget.ITEM }
        .groupBy { it.targetId }.mapValues { (_, entries) -> entries.maxOf { it.at } }

    fun Item.lastUsed(): Instant = maxOf(createdAt, lastChange[id] ?: createdAt)

    val open = items.filter { it.status == ItemStatus.Open }
    val (unused, inUse) = open.partition { it.lastUsed() < since }
    val overdue = unused.mapNotNull { item ->
        item.modules.schedule?.deadline?.takeIf { it < sinceDay }
            ?.let { SuggestedRemoval(item, RemovalReason.LongOverdue(it)) }
    }
    val rest = open - overdue.map { it.item }.toSet()
    val repeated = rest.groupBy { duplicateKey(it.title, it.modules) }.values.flatMap { same ->
        val kept = same.maxBy { it.lastUsed() }
        (same - kept).map { SuggestedRemoval(it, RemovalReason.Duplicate) }
    }
    val forgotten = (rest - repeated.map { it.item }.toSet() - inUse.toSet())
        .filter { it.modules.hasEntries && it.modules.schedule == null }
        .map { SuggestedRemoval(it, RemovalReason.ForgottenList) }
    return (overdue + repeated + forgotten).filter { it.item.deletableBy(userId, members) }
}
