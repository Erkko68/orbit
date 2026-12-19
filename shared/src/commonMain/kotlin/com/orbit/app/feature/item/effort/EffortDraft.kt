package com.orbit.app.feature.item.effort

import com.orbit.app.domain.model.Effort
import kotlin.time.Duration

private const val MINUTES_PER_HOUR = 60

/** The effort being edited in its sheet: how long it takes on the time wheel, or the module [removing] altogether. */
data class EffortDraft(
    val hours: Int = 0,
    val minutes: Int = 0,
    val removing: Boolean = false,
) {
    private val total: Int get() = hours * MINUTES_PER_HOUR + minutes

    val canSave: Boolean get() = removing || total in Effort.MINUTES

    /** What Save writes, or null when it removes the effort. */
    fun toEffort(): Effort? = if (removing) null else Effort(total)

    fun withHours(hours: Int): EffortDraft = copy(hours = hours, removing = false)

    fun withMinutes(minutes: Int): EffortDraft = copy(minutes = minutes, removing = false)

    fun remove(): EffortDraft = copy(removing = true)

    companion object {
        /** The sheet opened on what the item has, or on how long its schedule says it takes, or on nothing. */
        fun of(effort: Effort?, duration: Duration?): EffortDraft {
            val total = effort?.minutes ?: scheduledMinutes(duration)
            return EffortDraft(total / MINUTES_PER_HOUR, total % MINUTES_PER_HOUR)
        }

        /** How long the schedule says the item takes, when the wheel can show it, else nothing. */
        private fun scheduledMinutes(duration: Duration?): Int {
            val minutes = duration?.inWholeMinutes?.toInt()
            return if (minutes != null && minutes in Effort.MINUTES) minutes else 0
        }
    }
}
