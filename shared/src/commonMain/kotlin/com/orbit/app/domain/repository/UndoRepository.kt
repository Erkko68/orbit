package com.orbit.app.domain.repository

/**
 * Puts back what a change of the history replaced (#84). The change is judged by the use case `undoOf`; the
 * repository applies it and records the undo as an entry of its own in the same batch. Throws on failure, and when its
 * entry no longer applies because something changed its target since.
 */
interface UndoRepository {
    /** Undoes the entry [activityId] of the history of [spaceId]. */
    suspend fun undo(spaceId: String, activityId: String)

    /** Undoes every entry of the assistant confirmation [planId] in one batch: all of them or none. */
    suspend fun undoPlan(spaceId: String, planId: String)
}
