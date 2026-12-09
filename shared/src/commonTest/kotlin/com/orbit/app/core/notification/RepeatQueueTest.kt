package com.orbit.app.core.notification

import com.orbit.app.domain.model.ReminderRepeat
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class RepeatQueueTest {
    private val due = Instant.parse("2026-03-28T08:00:00Z")
    private val daily = RepeatingNotification("daily", due, ReminderRepeat.DAILY, "Bins", "Home")
    private val zone = TimeZone.of("Europe/Paris")

    @Test
    fun respectsGlobalCapacityAndKeepsTheEarliestNotifications() {
        val hourly = daily.copy(id = "hourly", repeat = ReminderRepeat.HOURLY)
        val queue = repeatQueue(listOf(daily, hourly), due, zone, 24)
        assertEquals(24, queue.size)
        assertTrue(queue.zipWithNext().all { (first, second) -> first.second <= second.second })
        assertEquals(1, queue.count { it.first.id == "daily" })
        assertEquals(Instant.parse("2026-03-29T07:00:00Z"), queue.first { it.first.id == "daily" }.second)
    }

    @Test
    fun renewalSkipsElapsedRemindersAndEmptyOrFullQueuesStayEmpty() {
        val later = Instant.parse("2026-12-03T12:00:00Z")
        assertTrue(repeatQueue(listOf(daily), later, zone, 60).all { it.second > later })
        assertTrue(repeatQueue(listOf(daily), later, zone, 0).isEmpty())
        assertTrue(repeatQueue(emptyList(), later, zone, 60).isEmpty())
    }
}
