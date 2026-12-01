package com.orbit.app.core.notification

import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Reminder
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Schedule
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.testing.FlakySpaceRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.RecordingNotificationScheduler
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

// A ComposeTest for the resources: the notice is a string resource.
class ReceivedChangesTest : ComposeTest() {
    private val auth = InMemoryAuthRepository()
    private val spaces = InMemorySpaceRepository(auth)
    private val items = InMemoryItemRepository(auth)
    private val scheduler = RecordingNotificationScheduler()
    private val settings = MapSettings()

    private val dinner = NewItem(
        title = "Dinner",
        modules = ItemModules(
            schedule = Schedule(LocalDate(2099, 1, 2), LocalTime(20, 0)),
            reminder = Reminder(listOf(30.minutes)),
        ),
    )

    private fun received(spaces: SpaceRepository = this.spaces) =
        ReceivedChanges(auth, spaces, items, ReminderSync(auth, spaces, items, scheduler, settings), scheduler)

    private suspend fun spaceWithBo(): String {
        auth.signIn("ana@orbit.app", "secret")
        val spaceId = spaces.createSpace("Flat 4B", accent = 0)
        spaces.addMember(spaceId, Member("bo@orbit.app", "Bo", photoUrl = null, role = Role.MEMBER))
        return spaceId
    }

    private fun change(spaceId: String, itemId: String, event: String = "completed", actor: String = "bo@orbit.app") =
        mapOf("spaceId" to spaceId, "itemId" to itemId, "event" to event, "actor" to actor)

    private val notices get() = scheduler.pending.filterKeys { it.startsWith("completed-") }

    @Test
    fun tellsTheCreatorThatSomeoneElseCompletedTheirItem() = runTest {
        val spaceId = spaceWithBo()
        val itemId = items.create(spaceId, NewItem("Dinner"))

        received().handle(change(spaceId, itemId))

        val notice = notices.getValue("completed-$itemId")
        assertEquals("Bo completed Dinner", notice.title)
        assertEquals("Flat 4B", notice.body)
    }

    @Test
    fun tellsTheAssigneeToo() = runTest {
        val spaceId = spaceWithBo()
        auth.signIn("bo@orbit.app", "secret")
        val modules = ItemModules(assignment = Assignment.ToMembers(setOf("ana@orbit.app")))
        val itemId = items.create(spaceId, NewItem("Dinner", modules = modules))
        auth.signIn("ana@orbit.app", "secret")

        received().handle(change(spaceId, itemId))

        assertEquals(setOf("completed-$itemId"), notices.keys)
    }

    @Test
    fun saysNothingOfAnItemTheUserNeitherCreatedNorHas() = runTest {
        val spaceId = spaceWithBo()
        auth.signIn("bo@orbit.app", "secret")
        val itemId = items.create(spaceId, NewItem("Dinner"))
        auth.signIn("ana@orbit.app", "secret")

        received().handle(change(spaceId, itemId))

        assertTrue(notices.isEmpty())
    }

    @Test
    fun saysNothingOfTheUsersOwnCompletion() = runTest {
        val spaceId = spaceWithBo()
        val itemId = items.create(spaceId, NewItem("Dinner"))

        received().handle(change(spaceId, itemId, actor = "ana@orbit.app"))

        assertTrue(notices.isEmpty())
    }

    @Test
    fun anyOtherChangeOnlyResyncsTheReminders() = runTest {
        val spaceId = spaceWithBo()
        val itemId = items.create(spaceId, dinner)

        received().handle(change(spaceId, itemId, event = "changed"))

        assertEquals(setOf("reminder-$itemId-30"), scheduler.pending.keys)
    }

    @Test
    fun aFailedReadShowsNothingAndStillReturns() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val itemId = items.create("space-1", NewItem("Dinner"))

        received(FlakySpaceRepository(memberFailures = 1)).handle(change("space-1", itemId))

        assertTrue(notices.isEmpty())
    }

    @Test
    fun ignoresAPushWithoutItsIds() = runTest {
        spaceWithBo()

        received().handle(mapOf("event" to "completed"))

        assertTrue(scheduler.pending.isEmpty())
    }
}
