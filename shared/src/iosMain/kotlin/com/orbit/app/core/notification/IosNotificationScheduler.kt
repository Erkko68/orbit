package com.orbit.app.core.notification

import co.touchlab.kermit.Logger
import kotlinx.datetime.TimeZone
import platform.Foundation.NSOperationQueue
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter
import kotlin.time.Clock
import kotlin.time.Instant

/** Schedules through [UNUserNotificationCenter], which keeps pending notifications across reboots on its own. */
class IosNotificationScheduler : NotificationScheduler {
    private val center = UNUserNotificationCenter.currentNotificationCenter()
    private var revision = 0

    override fun schedule(id: String, at: Instant, title: String, body: String) {
        NSOperationQueue.mainQueue.addOperationWithBlock { enqueue(id, at, title, body) }
    }

    private fun enqueue(id: String, at: Instant, title: String, body: String) {
        val content = UNMutableNotificationContent().apply {
            setTitle(title)
            setBody(body)
            setSound(UNNotificationSound.defaultSound)
        }
        // The trigger needs a positive interval: a time already past shows it at once, as on Android.
        val seconds = (at - Clock.System.now()).inWholeSeconds.coerceAtLeast(1)
        val trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(seconds.toDouble(), repeats = false)
        val request = UNNotificationRequest.requestWithIdentifier(id, content, trigger)
        center.addNotificationRequest(request) { error ->
            error?.let { Logger.e { "Notification $id not scheduled: ${it.localizedDescription}" } }
        }
    }

    override fun replaceRepeats(reminders: List<RepeatingNotification>) {
        // All mutations and callbacks are serialized on the main queue. A superseded callback must never
        // recreate a reminder cancelled by a newer sync. Leave four of iOS's 64 slots as headroom.
        NSOperationQueue.mainQueue.addOperationWithBlock {
            val version = ++revision
            center.getPendingNotificationRequestsWithCompletionHandler { requests ->
                NSOperationQueue.mainQueue.addOperationWithBlock {
                    if (version == revision) {
                        val pending = requests.orEmpty().filterIsInstance<UNNotificationRequest>()
                        val old = pending.filter { it.identifier.startsWith(REPEAT_PREFIX) }.map { it.identifier }
                        center.removePendingNotificationRequestsWithIdentifiers(old)
                        val capacity =
                            (60 - pending.count { !it.identifier.startsWith(REPEAT_PREFIX) }).coerceAtLeast(0)
                        repeatQueue(reminders, Clock.System.now(), TimeZone.currentSystemDefault(), capacity)
                            .forEachIndexed { index, (reminder, at) ->
                                enqueue("${REPEAT_PREFIX}${reminder.id}-$index", at, reminder.title, reminder.body)
                            }
                    }
                }
            }
        }
    }

    override fun cancel(id: String) {
        NSOperationQueue.mainQueue.addOperationWithBlock {
            val ids = listOf(id) + (0 until 60).map { "$REPEAT_PREFIX$id-$it" }
            center.removePendingNotificationRequestsWithIdentifiers(ids)
            center.removeDeliveredNotificationsWithIdentifiers(ids)
        }
    }

    private companion object {
        const val REPEAT_PREFIX = "orbit-repeat-"
    }
}
