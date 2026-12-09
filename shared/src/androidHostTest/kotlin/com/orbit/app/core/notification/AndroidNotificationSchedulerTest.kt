package com.orbit.app.core.notification

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.os.Looper
import com.orbit.app.core.designsystem.ComposeTest
import com.russhwolf.settings.MapSettings
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import com.orbit.app.domain.model.ReminderRepeat
import com.orbit.app.domain.usecase.nextReminder
import kotlinx.datetime.TimeZone

class AndroidNotificationSchedulerTest : ComposeTest() {
    @Test
    fun changingTimeZoneKeepsTheChosenLocalClockTime() {
        val oldZone = java.util.TimeZone.getDefault()
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"))
            scheduler.replaceRepeats(
                listOf(
                    RepeatingNotification(
                        "repeat-bins", Instant.parse("2099-01-02T09:00:00Z"), ReminderRepeat.DAILY, "Bins", "Home",
                    )
                )
            )
            assertEquals(
                Instant.parse("2099-01-03T09:00:00Z").toEpochMilliseconds(),
                alarms.scheduledAlarms.single().triggerAtMs
            )
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Paris"))
            BootReceiver().onReceive(app, Intent(Intent.ACTION_TIMEZONE_CHANGED))
            assertEquals(
                Instant.parse("2099-01-03T08:00:00Z").toEpochMilliseconds(),
                alarms.scheduledAlarms.single().triggerAtMs
            )
        } finally {
            java.util.TimeZone.setDefault(oldZone)
        }
    }

    @Test
    fun aRepeatSurvivesDeliveryAndRebootAndCancelsCompletely() {
        val reminder = RepeatingNotification("repeat-bins", at, ReminderRepeat.DAILY, "Bins", "Home")
        scheduler.replaceRepeats(listOf(reminder))
        val first = alarms.scheduledAlarms.single().triggerAtMs
        scheduler.replaceRepeats(listOf(reminder))
        assertEquals(first, alarms.scheduledAlarms.single().triggerAtMs)
        fireNextAlarm()
        assertNotNull(notifications.getNotification("repeat-bins", 0))
        val next = alarms.scheduledAlarms.single().triggerAtMs
        assertEquals(
            nextReminder(
                at,
                ReminderRepeat.DAILY,
                Instant.fromEpochMilliseconds(first),
                TimeZone.currentSystemDefault()
            ).toEpochMilliseconds(), next
        )
        scheduler.rescheduleAll()
        assertEquals(1, alarms.scheduledAlarms.size)
        scheduler.cancel("repeat-bins")
        assertTrue(alarms.scheduledAlarms.isEmpty())
        assertTrue(store.keys.isEmpty())
        assertNull(notifications.getNotification("repeat-bins", 0))
    }

    @Test
    fun repeatsStillAdvanceWhenNotificationsAreRefusedAndReplacementDropsOldOnes() {
        notifications.setNotificationsEnabled(false)
        scheduler.replaceRepeats(
            listOf(
                RepeatingNotification(
                    "repeat-bins",
                    at,
                    ReminderRepeat.HOURLY,
                    "Bins",
                    "Home"
                )
            )
        )
        fireNextAlarm()
        assertEquals(0, notifications.size())
        assertEquals(1, alarms.scheduledAlarms.size)
        scheduler.replaceRepeats(emptyList())
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test
    fun changingAnOccurrenceDismissesItsAlreadyShownReminder() {
        val reminder = RepeatingNotification("repeat-bins", at, ReminderRepeat.HOURLY, "Bins", "Home")
        scheduler.replaceRepeats(listOf(reminder))
        fireNextAlarm()
        assertNotNull(notifications.getNotification("repeat-bins", 0))
        scheduler.replaceRepeats(listOf(reminder.copy(due = Instant.parse("2099-01-01T09:00:00Z"))))
        assertNull(notifications.getNotification("repeat-bins", 0))
        assertEquals(
            Instant.parse("2099-01-01T10:00:00Z").toEpochMilliseconds(),
            alarms.scheduledAlarms.single().triggerAtMs
        )
    }

    private val app = RuntimeEnvironment.getApplication()
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val store = MapSettings()
    private val scheduler = AndroidNotificationScheduler(app, store)
    private val at = Instant.parse("2026-11-02T18:00:00Z")

    @BeforeTest
    fun setUp() {
        // The receivers find the scheduler through Koin, as in the app.
        startKoin { modules(module { single { scheduler } }) }
    }

    @AfterTest
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun schedulesAnAlarmThatFiresInDozeAtTheInstant() {
        scheduler.schedule("bins", at, "Take out the bins", "Flat 4B")

        val alarm = alarms.scheduledAlarms.single()
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.type)
        assertEquals(at.toEpochMilliseconds(), alarm.triggerAtMs)
        assertTrue(alarm.isAllowWhileIdle)
    }

    @Test
    fun schedulingAnIdAgainReplacesItsAlarm() {
        scheduler.schedule("bins", at, "Take out the bins", "Flat 4B")
        scheduler.schedule("rent", at, "Pay the rent", "Flat 4B")
        val later = Instant.parse("2026-11-03T08:00:00Z")
        scheduler.schedule("bins", later, "Take out the bins", "Flat 4B")

        assertEquals(
            listOf(at.toEpochMilliseconds(), later.toEpochMilliseconds()),
            alarms.scheduledAlarms.map { it.triggerAtMs }.sorted(),
        )
    }

    @Test
    fun theAlarmShowsTheNotification() {
        scheduler.schedule("bins", at, "Take out the bins", "Flat 4B")

        fireNextAlarm()

        val notification = assertNotNull(notifications.getNotification("bins", 0))
        assertEquals("Take out the bins", notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Flat 4B", notification.extras.getString(Notification.EXTRA_TEXT))
        assertEquals("Reminders", notifications.notificationChannels.single().name)
    }

    @Test
    fun nothingShowsWhenTheUserTurnedNotificationsOff() {
        notifications.setNotificationsEnabled(false)
        scheduler.schedule("bins", at, "Take out the bins", "Flat 4B")

        fireNextAlarm()

        assertEquals(0, notifications.size())
    }

    @Test
    fun aPushNoticeShowsImmediatelyWithoutAnAlarm() {
        scheduler.showNow("assigned-dinner", "Ana assigned you Dinner", "Flat 4B")
        assertTrue(alarms.scheduledAlarms.isEmpty())
        val notice = assertNotNull(notifications.getNotification("assigned-dinner", 0))
        assertEquals("Ana assigned you Dinner", notice.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Flat 4B", notice.extras.getString(Notification.EXTRA_TEXT))
        assertTrue(store.keys.isEmpty())
    }

    @Test
    fun anImmediatePushNoticeStillRespectsTheSystemPermission() {
        notifications.setNotificationsEnabled(false)
        scheduler.showNow("assigned-dinner", "Ana assigned you Dinner", "Flat 4B")
        assertEquals(0, notifications.size())
        assertTrue(alarms.scheduledAlarms.isEmpty())
        assertTrue(store.keys.isEmpty())
    }

    @Test
    fun cancelDropsThePendingAlarm() {
        scheduler.schedule("bins", at, "Take out the bins", "Flat 4B")
        scheduler.schedule("rent", at, "Pay the rent", "Flat 4B")

        scheduler.cancel("bins")

        val alarm = alarms.scheduledAlarms.single()
        assertEquals("rent", shadowOf(alarm.operation).savedIntent.data?.schemeSpecificPart)
        assertEquals(setOf("rent"), store.keys)
    }

    @Test
    fun cancelDismissesAShownNotification() {
        scheduler.schedule("bins", at, "Take out the bins", "Flat 4B")
        fireNextAlarm()

        scheduler.cancel("bins")

        assertNull(notifications.getNotification("bins", 0))
    }

    @Test
    fun aRebootSetsThePendingAlarmsAgain() {
        scheduler.schedule("bins", at, "Take out the bins", "Flat 4B")
        scheduler.schedule("rent", Instant.parse("2026-11-03T08:00:00Z"), "Pay the rent", "Flat 4B")
        fireNextAlarm()
        // A reboot drops every alarm.
        alarms.scheduledAlarms.forEach { app.getSystemService(AlarmManager::class.java).cancel(it.operation!!) }
        assertTrue(alarms.scheduledAlarms.isEmpty())

        BootReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))

        val alarm = alarms.scheduledAlarms.single()
        assertEquals("rent", shadowOf(alarm.operation).savedIntent.data?.schemeSpecificPart)
    }

    private fun fireNextAlarm() {
        alarms.fireAlarm(alarms.peekNextScheduledAlarm())
        shadowOf(Looper.getMainLooper()).idle()
    }
}
