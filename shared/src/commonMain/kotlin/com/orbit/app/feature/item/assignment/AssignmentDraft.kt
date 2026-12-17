package com.orbit.app.feature.item.assignment

import com.orbit.app.domain.model.Assignment

/** Who is being chosen in the sheet, separate from the item's confirmed assignment until Save. */
data class AssignmentDraft(val assignment: Assignment?) {
    fun toggle(memberId: String): AssignmentDraft = changed(assignment.toggled(memberId))
    fun toggleRotation(members: List<String>): AssignmentDraft = changed(assignment.rotated(members))
    fun giveTurn(memberId: String): AssignmentDraft = changed((assignment as? Assignment.Rotation)?.withTurn(memberId))
    fun move(memberId: String, later: Boolean): AssignmentDraft =
        changed((assignment as? Assignment.Rotation)?.moved(memberId, later))

    fun setFairRotation(fair: Boolean): AssignmentDraft {
        val rotation = assignment as? Assignment.Rotation ?: return this
        return copy(assignment = rotation.copy(fair = fair))
    }

    fun toggleAnyone(): AssignmentDraft = changed(assignment.anyones())

    private fun changed(change: AssignmentChange?): AssignmentDraft =
        if (change == null) this else copy(assignment = change.assignment)
}
