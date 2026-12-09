package com.orbit.app.core.notification

import com.orbit.app.domain.model.ReminderRepeat
import kotlin.time.Clock
import kotlin.time.Instant

/** Local notifications the system shows at a set time, even when the app is closed. */
interface NotificationScheduler {
    /** Shows [title] and [body] at [at]. Scheduling an [id] again replaces its notification. */
    fun schedule(id: String, at: Instant, title: String, body: String)

    /** A received push is due now; platforms can post it directly without an inexact reminder alarm. */
    fun showNow(id: String, title: String, body: String) = schedule(id, Clock.System.now(), title, body)

    /** Replaces all repeating reminders. iOS renews a bounded queue on each sync. */
    fun replaceRepeats(reminders: List<RepeatingNotification>)

    /** Drops the notification [id], whether it is still pending or already shown. */
    fun cancel(id: String)
}

data class RepeatingNotification(
    val id: String,
    val due: Instant,
    val repeat: ReminderRepeat,
    val title: String,
    val body: String,
)
