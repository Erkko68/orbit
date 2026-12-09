package com.orbit.app.core.notification

import kotlin.time.Clock
import kotlin.time.Instant

/** Local notifications the system shows at a set time, even when the app is closed. */
interface NotificationScheduler {
    /** Shows [title] and [body] at [at]. Scheduling an [id] again replaces its notification. */
    fun schedule(id: String, at: Instant, title: String, body: String)

    /** A received push is due now; platforms can post it directly without an inexact reminder alarm. */
    fun showNow(id: String, title: String, body: String) = schedule(id, Clock.System.now(), title, body)

    /** Drops the notification [id], whether it is still pending or already shown. */
    fun cancel(id: String)
}
