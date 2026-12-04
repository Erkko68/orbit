package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.ReminderRepeat
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class NextReminderTest {
    private val zone = TimeZone.of("Europe/Paris")

    @Test
    fun neverRepeatsBeforeTheDeadlineOrAtTheDeadline() {
        val due = Instant.parse("2026-03-28T08:00:00Z")
        assertEquals(Instant.parse("2026-03-28T09:00:00Z"), nextReminder(due, ReminderRepeat.HOURLY, due, zone))
        assertEquals(Instant.parse("2026-03-29T07:00:00Z"), nextReminder(due, ReminderRepeat.DAILY, due, zone))
        assertEquals(
            Instant.parse("2026-03-29T07:00:00Z"),
            nextReminder(due, ReminderRepeat.DAILY, Instant.parse("2026-03-01T00:00:00Z"), zone)
        )
    }

    @Test
    fun dailyKeepsTheLocalTimeAcrossBothClockChanges() {
        val spring = Instant.parse("2026-03-28T08:00:00Z")
        assertEquals(
            Instant.parse("2026-03-30T07:00:00Z"),
            nextReminder(spring, ReminderRepeat.DAILY, Instant.parse("2026-03-29T07:00:00Z"), zone)
        )
        val autumn = Instant.parse("2026-10-24T07:00:00Z")
        assertEquals(Instant.parse("2026-10-25T08:00:00Z"), nextReminder(autumn, ReminderRepeat.DAILY, autumn, zone))
    }

    @Test
    fun hourlySkipsMissedSlotsAndKeepsItsOriginalRhythm() {
        val due = Instant.parse("2026-01-01T08:15:00Z")
        assertEquals(
            Instant.parse("2026-12-03T11:15:00Z"),
            nextReminder(due, ReminderRepeat.HOURLY, Instant.parse("2026-12-03T10:59:00Z"), zone)
        )
    }

    @Test
    fun dailySkipsMissedDaysAndUsesTheCurrentZone() {
        val due = Instant.parse("2026-01-01T08:15:00Z")
        assertEquals(
            Instant.parse("2026-12-04T08:15:00Z"),
            nextReminder(due, ReminderRepeat.DAILY, Instant.parse("2026-12-03T10:59:00Z"), zone)
        )
    }

    @Test
    fun aMissingLocalTimeMovesForwardForThatDayWithoutChangingTheFollowingDays() {
        val due = Instant.parse("2026-03-28T01:30:00Z")
        val first = nextReminder(due, ReminderRepeat.DAILY, due, zone)
        assertEquals(Instant.parse("2026-03-29T01:30:00Z"), first)
        assertEquals(Instant.parse("2026-03-30T00:30:00Z"), nextReminder(due, ReminderRepeat.DAILY, first, zone))
    }
}
