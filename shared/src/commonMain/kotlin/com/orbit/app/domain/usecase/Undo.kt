package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Activity
import com.orbit.app.domain.model.ActivityAction
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** How long after a change the history still offers to undo it (#84). */
val UndoWindow = 24.hours

/** Why an entry of the history cannot be undone (#84). */
enum class UndoBlock {
    /** It is older than [UndoWindow]. */
    TOO_OLD,

    /** Something else changed its target after it, so undoing would overwrite that. */
    CHANGED_SINCE,

    /** The member could not do the opposite themselves: deleting what someone else made needs a manager. */
    NOT_ALLOWED,

    /** The entry kept no previous values, so there is nothing to put back. */
    NOTHING_KEPT,
}

/** What the history offers for one entry (#84). */
sealed interface Undo {
    /** "Undo" is offered. */
    data object Available : Undo

    /** Nothing to offer and nothing to explain: a reopening is itself the way back from a completion. */
    data object NotOffered : Undo

    data class Blocked(val reason: UndoBlock) : Undo
}

/**
 * Whether [entry] can be undone by [userId] at [now], judged against the whole [history]. An entry is undoable while
 * its target is still as the entry left it: no later entry is about the same item or expense. That is stricter than
 * the field-level merge of a write (#85), on purpose: an undo puts old values back, so it must not overwrite what
 * someone did after. [managesSpace] is the member's `Role.managesSpace`, because the rules let only the creator or a
 * manager delete, and undoing a creation is a delete. Every other undo is something any member may do.
 */
fun undoOf(entry: Activity, history: List<Activity>, now: Instant, userId: String?, managesSpace: Boolean): Undo = when {
    entry.action == ActivityAction.REOPEN -> Undo.NotOffered
    now - entry.at > UndoWindow -> Undo.Blocked(UndoBlock.TOO_OLD)
    history.any { it.target == entry.target && it.targetId == entry.targetId && it.at > entry.at } ->
        Undo.Blocked(UndoBlock.CHANGED_SINCE)

    userId == null || (entry.action == ActivityAction.CREATE && entry.actorId != userId && !managesSpace) ->
        Undo.Blocked(UndoBlock.NOT_ALLOWED)

    (entry.action == ActivityAction.EDIT || entry.action == ActivityAction.DELETE) && entry.changedFields.isEmpty() ->
        Undo.Blocked(UndoBlock.NOTHING_KEPT)

    else -> Undo.Available
}

/**
 * Whether the whole confirmation [planId] can be undone in one go: it has entries and every one of them can be
 * undone (#84). Undoing half of a plan would leave a setup nobody confirmed.
 */
fun planUndoable(planId: String, history: List<Activity>, now: Instant, userId: String?, managesSpace: Boolean): Boolean {
    val entries = history.filter { it.planId == planId }
    return entries.isNotEmpty() && entries.all { undoOf(it, history, now, userId, managesSpace) == Undo.Available }
}
