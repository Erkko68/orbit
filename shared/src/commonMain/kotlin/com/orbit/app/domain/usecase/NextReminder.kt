package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.ReminderRepeat
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** The next reminder strictly after both the deadline and [after]; missed reminders are skipped. */
fun nextReminder(due: Instant, repeat: ReminderRepeat, after: Instant, zone: TimeZone): Instant {
    val start = maxOf(due, after)
    if (repeat == ReminderRepeat.HOURLY) {
        return due + ((start - due).inWholeHours + 1).hours
    }
    val localDue = due.toLocalDateTime(zone)
    val date = start.toLocalDateTime(zone).date
    var days = maxOf(1, localDue.date.daysUntil(date))
    var next = localDue.date.plus(days, DateTimeUnit.DAY).atTime(localDue.time).toInstant(zone)
    while (next <= start) {
        days++
        next = localDue.date.plus(days, DateTimeUnit.DAY).atTime(localDue.time).toInstant(zone)
    }
    return next
}
