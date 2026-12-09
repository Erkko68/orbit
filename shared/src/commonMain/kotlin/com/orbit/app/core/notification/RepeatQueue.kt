package com.orbit.app.core.notification

import com.orbit.app.domain.usecase.nextReminder
import kotlinx.datetime.TimeZone
import kotlin.time.Instant

/** A bounded queue shared by the iOS adapter and its host tests. Earliest notifications get the available slots. */
internal fun repeatQueue(
    reminders: List<RepeatingNotification>,
    after: Instant,
    zone: TimeZone,
    capacity: Int,
): List<Pair<RepeatingNotification, Instant>> {
    val next = reminders.associateWith { nextReminder(it.due, it.repeat, after, zone) }.toMutableMap()
    return buildList {
        repeat(capacity.coerceAtLeast(0)) {
            val first = next.minByOrNull { it.value } ?: return@buildList
            add(first.key to first.value)
            next[first.key] = nextReminder(first.key.due, first.key.repeat, first.value, zone)
        }
    }
}
