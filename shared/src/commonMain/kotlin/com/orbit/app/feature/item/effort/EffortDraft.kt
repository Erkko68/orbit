package com.orbit.app.feature.item.effort

import com.orbit.app.domain.model.Effort

/** The effort being edited in its sheet: a number of [points], or the module [removing] altogether. */
data class EffortDraft(
    val points: Int = 1,
    val removing: Boolean = false,
) {
    val canSave: Boolean get() = removing || points in Effort.POINTS

    /** What Save writes, or null when it removes the effort. */
    fun toEffort(): Effort? = if (removing) null else Effort(points)

    /** Picks [points], unless it is not one of the choices. */
    fun select(points: Int): EffortDraft = if (points in Effort.POINTS) copy(points = points, removing = false) else this

    fun remove(): EffortDraft = copy(removing = true)

    companion object {
        /** The sheet opened on what the item has, or on the smallest effort without one. */
        fun of(effort: Effort?): EffortDraft = EffortDraft(effort?.points ?: 1)
    }
}
