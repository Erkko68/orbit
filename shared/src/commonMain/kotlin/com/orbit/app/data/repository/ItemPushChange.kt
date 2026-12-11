package com.orbit.app.data.repository

import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.usecase.newAssignees

/** One committed item change, even when its batch changes several fields. Contains ids only. */
data class ItemPushChange(
    val itemId: String,
    val completed: Boolean = false,
    val assignedIds: Set<String> = emptySet(),
    val turn: Boolean = false,
    /** Who assigned the item, told that its assignee declined it (ADR 0025). */
    val declinedTo: String? = null,
)

/**
 * The push change for an item written with [after] when it held [before] (null for a new item): who is newly assigned,
 * and whether it is a rotation, whose turn may have moved. [completed] marks the write that completes it.
 */
internal fun assignmentPushChange(
    itemId: String,
    before: Assignment?,
    after: Assignment?,
    completed: Boolean = false,
) = ItemPushChange(itemId, completed, newAssignees(before, after), after is Assignment.Rotation)
