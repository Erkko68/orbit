package com.orbit.app.feature.item.reminder

import com.orbit.app.domain.model.Reminder
import com.orbit.app.domain.model.ReminderRepeat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class ReminderDraftTest {
    @Test
    fun offsetsStayDistinctAndSorted() {
        val draft = ReminderDraft().withOffset(1.hours).withOffset(10.minutes).withOffset(1.hours)
        assertEquals(listOf(10.minutes, 1.hours), draft.offsets)
        assertEquals(listOf(1.hours), draft.withoutOffset(10.minutes).offsets)
    }

    @Test
    fun addingAMomentGoesBackToTheList() {
        val adding = ReminderDraft().startAdding()
        assertTrue(adding.adding)
        assertFalse(adding.withOffset(1.days).adding)
        assertFalse(adding.stopAdding().adding)
    }

    @Test
    fun startingToAddResetsTheWheels() {
        val used = ReminderDraft().withCustomAmount(5).withCustomUnit(DurationUnit.DAYS)
        assertEquals(5.days, used.custom.length)
        assertEquals(CustomDuration(), used.startAdding().custom)
    }

    @Test
    fun customMomentCanBeAddedOnlyOnce() {
        val draft = ReminderDraft().withCustomAmount(2).withCustomUnit(DurationUnit.HOURS)
        assertTrue(draft.canAddCustom)
        assertFalse(draft.withOffset(2.hours).canAddCustom)
        assertFalse(draft.withCustomAmount(0).canAddCustom)
    }

    @Test
    fun choicesLeaveOutWhatTheDraftHas() {
        assertEquals(listOf(Duration.ZERO, 10.minutes, 1.hours, 1.days), ReminderDraft().choices)
        assertEquals(listOf(Duration.ZERO, 10.minutes, 1.days), ReminderDraft().withOffset(1.hours).choices)
    }

    @Test
    fun savesNothingWithoutMomentOrRepeat() {
        assertNull(ReminderDraft().toReminder())
        assertEquals(
            Reminder(emptyList(), ReminderRepeat.DAILY),
            ReminderDraft().withRepeat(ReminderRepeat.DAILY).toReminder(),
        )
        assertEquals(Reminder(listOf(1.hours)), ReminderDraft().withOffset(1.hours).toReminder())
        assertNull(ReminderDraft.of(null).toReminder())
    }

    @Test
    fun opensOnWhatTheItemHas() {
        val draft = ReminderDraft.of(Reminder(listOf(1.hours), ReminderRepeat.HOURLY))
        assertEquals(listOf(1.hours), draft.offsets)
        assertEquals(ReminderRepeat.HOURLY, draft.repeat)
    }
}
