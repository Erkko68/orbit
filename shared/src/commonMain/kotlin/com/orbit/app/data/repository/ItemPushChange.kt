package com.orbit.app.data.repository

import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.usecase.newAssignees

/** One committed item change, even when its batch changes several fields. Contains ids only. */
data class ItemPushChange(
    val itemId: String,
    val completed: Boolean = false,
    val assignedIds: Set<String> = emptySet(),
    val turn: Boolean = false,
)

internal fun assignmentPushChange(
    itemId: String,
    before: Assignment?,
    after: Assignment?,
    completed: Boolean = false,
) = ItemPushChange(itemId, completed, newAssignees(before, after), after is Assignment.Rotation)
