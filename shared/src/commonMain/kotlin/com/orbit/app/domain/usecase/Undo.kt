package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Activity
import com.orbit.app.domain.model.ActivityAction
import com.orbit.app.domain.model.ActivityTarget
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Role
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** How long after a change the history still offers to undo it (#84). */
val UndoWindow = 24.hours

/** Why an entry of the history cannot be undone (#84). */
enum class UndoBlock {
    /** Something else changed its target after it, so undoing would overwrite that. */
    CHANGED_SINCE,

    /** The member could not make the opposite change themselves (ADR 0022). */
    NOT_ALLOWED,

    /**
     * A recurring item moved on to its next date. Its cost was charged and its effort credited, and neither can be
     * taken back, so moving it back would charge and credit them twice (ADR 0021). Its date is changed by hand.
     */
    MOVED_ON,

    /** The entry kept no previous values, so there is nothing to put back. */
    NOTHING_KEPT,
}

/** What the history offers for one entry (#84). */
sealed interface Undo {
    /** "Undo" is offered. */
    data object Available : Undo

    /**
     * Nothing to offer and nothing to explain: a reopening is itself the way back from a completion, and an entry older
     * than [UndoWindow] is simply history (#355).
     */
    data object NotOffered : Undo

    data class Blocked(val reason: UndoBlock) : Undo
}

/**
 * Whether [entry] can be undone by [userId], whose [role] in a space with [permissions], at [now], judged against the
 * whole [history]. An entry is undoable while its target is still as the entry left it: no later entry is about the
 * same item or expense. That is stricter than the field-level merge of a write (#85), on purpose: an undo puts old
 * values back, so it must not overwrite what someone did after.
 */
fun undoOf(
    entry: Activity,
    history: List<Activity>,
    now: Instant,
    userId: String?,
    role: Role?,
    permissions: Permissions,
): Undo = when {
    entry.action == ActivityAction.REOPEN || now - entry.at > UndoWindow -> Undo.NotOffered
    history.any { it.target == entry.target && it.targetId == entry.targetId && it.at > entry.at } ->
        Undo.Blocked(UndoBlock.CHANGED_SINCE)

    entry.action == ActivityAction.COMPLETE && entry.changedFields.isNotEmpty() -> Undo.Blocked(UndoBlock.MOVED_ON)
    userId == null || !mayUndo(entry, userId, role, permissions.forRole(role)) -> Undo.Blocked(UndoBlock.NOT_ALLOWED)

    (entry.action == ActivityAction.EDIT || entry.action == ActivityAction.DELETE) && entry.changedFields.isEmpty() ->
        Undo.Blocked(UndoBlock.NOTHING_KEPT)

    else -> Undo.Available
}

/**
 * The member could make the opposite change themselves, as the rules decide it (ADR 0022). Undoing a creation is a
 * delete, the creator's or a manager's. Reopening a completion is doing the item, which its completer may. Anything
 * else puts an item or an expense back as it was: planning the item, or adding expenses.
 */
private fun mayUndo(entry: Activity, userId: String, role: Role?, may: Permissions): Boolean = when {
    entry.action == ActivityAction.CREATE -> entry.actorId == userId || role?.managesSpace == true
    entry.action == ActivityAction.COMPLETE -> true
    entry.target == ActivityTarget.ITEM -> may.plan
    else -> may.expenses
}

/**
 * Whether the whole confirmation [planId] in [spaceId] can be undone in one go: it has entries and every one of them
 * can be undone (#84). Undoing half of a plan would leave a setup nobody confirmed. A plan that created its space
 * takes the space's id as its own, and is not undone whole: that would leave an empty space, and deleting the space
 * in its settings is the way back.
 */
fun planUndoable(
    planId: String,
    spaceId: String,
    history: List<Activity>,
    now: Instant,
    userId: String?,
    role: Role?,
    permissions: Permissions,
): Boolean {
    val entries = history.filter { it.planId == planId }
    return planId != spaceId && entries.isNotEmpty() && entries.all { undoOf(it, history, now, userId, role, permissions) == Undo.Available }
}
