package com.orbit.app.feature.item.reminder

import com.orbit.app.domain.model.Reminder
import com.orbit.app.domain.model.ReminderRepeat
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** The usual moments to be reminded. */
private val ReminderPresets = listOf(Duration.ZERO, 10.minutes, 1.hours, 1.days)

/**
 * The reminders being edited in their sheet: Save writes [toReminder], closing discards the draft. The sheet lists the
 * moments, or is [adding] one on its page of wheels, [custom].
 */
data class ReminderDraft(
    val reminder: Reminder = NoReminder,
    /** The sheet is on its page that adds one. */
    val adding: Boolean = false,
    /** The moment on that page's wheels. */
    val custom: CustomDuration = CustomDuration(),
) {
    val offsets: List<Duration> get() = reminder.offsets
    val repeat: ReminderRepeat? get() = reminder.repeat

    /** The usual moments the draft does not have yet. */
    val choices: List<Duration> get() = ReminderPresets - offsets.toSet()

    /** The wheels hold a moment the draft does not have yet. */
    val canAddCustom: Boolean get() = custom.length?.let { it !in offsets } == true

    /** What Save writes: null, which removes the reminder, when the draft has no moment and no repeat. */
    fun toReminder(): Reminder? = reminder.takeIf { it.isSet }

    fun startAdding(): ReminderDraft = copy(adding = true, custom = CustomDuration())

    fun stopAdding(): ReminderDraft = copy(adding = false)

    /** Adds the moment to the list, which the sheet then shows again. */
    fun withOffset(offset: Duration): ReminderDraft = copy(adding = false).withOffsets(offsets + offset)

    fun withoutOffset(offset: Duration): ReminderDraft = withOffsets(offsets - offset)

    fun withRepeat(repeat: ReminderRepeat?): ReminderDraft = copy(reminder = reminder.copy(repeat = repeat))

    fun withCustomAmount(amount: Int): ReminderDraft = copy(custom = custom.copy(amount = amount))

    fun withCustomUnit(unit: DurationUnit): ReminderDraft = copy(custom = custom.copy(unit = unit))

    private fun withOffsets(offsets: List<Duration>) =
        copy(reminder = reminder.copy(offsets = offsets.distinct().sorted()))

    companion object {
        /** The sheet opened on what the item has, or on nothing. */
        fun of(reminder: Reminder?): ReminderDraft = ReminderDraft(reminder ?: NoReminder)
    }
}

/** A reminder with no moment and no repeat: what the sheet starts from, and what Save turns into no reminder. */
private val NoReminder = Reminder(emptyList())
