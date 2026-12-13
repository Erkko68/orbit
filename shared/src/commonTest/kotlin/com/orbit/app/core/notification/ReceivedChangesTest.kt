package com.orbit.app.core.notification

import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.NotificationKind
import com.orbit.app.domain.model.Reminder
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Schedule
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.testing.FlakySpaceRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.RecordingNotificationScheduler
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.BeforeTest
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.runBlocking
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.notification_item_assigned
import orbit.shared.generated.resources.notification_item_completed
import orbit.shared.generated.resources.notification_item_declined
import orbit.shared.generated.resources.notification_item_turn
import org.jetbrains.compose.resources.getString

// A ComposeTest for the resources: the notice is a string resource.
class ReceivedChangesTest : ComposeTest() {
    @BeforeTest
    fun loadNoticeResourcesBeforeUsingTheVirtualTimeoutClock() = runBlocking {
        // Resource IO uses real threads: do not race a cold load against runTest's auto-advanced four-second budget.
        getString(Res.string.notification_item_assigned, "Bo", "Dinner")
        getString(Res.string.notification_item_completed, "Bo", "Dinner")
        getString(Res.string.notification_item_turn, "Dinner")
        getString(Res.string.notification_item_declined, "Bo", "Dinner")
        Unit
    }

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
        ReceivedChanges(
            auth,
            spaces,
            items,
            ReminderSync(auth, spaces, items, scheduler, settings),
            scheduler,
            settings
        )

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

    private fun assigned(spaceId: String, itemId: String, event: String = "changed", turn: Boolean = false) =
        change(spaceId, itemId, event) + mapOf(
            "assignedIds" to "[\"ana@orbit.app\"]", "changeId" to "change-1", "turn" to turn.toString(),
        )

    private suspend fun assignedDinner(spaceId: String): String {
        auth.signIn("bo@orbit.app", "secret")
        val id = items.create(
            spaceId, dinner.copy(
                modules = dinner.modules.copy(
                    assignment = Assignment.ToMembers(setOf("ana@orbit.app")),
                )
            )
        )
        auth.signIn("ana@orbit.app", "secret")
        return id
    }

    @Test
    fun tellsOnlyTheNewAssigneeAndStillSchedulesTheirReminder() = runTest {
        val spaceId = spaceWithBo()
        val itemId = assignedDinner(spaceId)
        received().handle(assigned(spaceId, itemId))
        assertEquals("Bo assigned you Dinner", scheduler.pending.getValue("assigned-$itemId").title)
        assertTrue("reminder-$itemId-30" in scheduler.pending)
    }

    @Test
    fun aTurnAndCompletionShowOneTurnNotice() = runTest {
        val spaceId = spaceWithBo()
        val itemId = assignedDinner(spaceId)
        received().handle(assigned(spaceId, itemId, event = "completed", turn = true))
        assertEquals("It’s your turn: Dinner", scheduler.pending.getValue("assigned-$itemId").title)
        assertTrue(notices.isEmpty())
    }

    @Test
    fun ignoresTheSameChangeAfterRecreatingTheReceiver() = runTest {
        val spaceId = spaceWithBo()
        val itemId = assignedDinner(spaceId)
        received().handle(assigned(spaceId, itemId))
        scheduler.cancel("assigned-$itemId")
        received().handle(assigned(spaceId, itemId))
        assertTrue("assigned-$itemId" !in scheduler.pending)
        received().handle(assigned(spaceId, itemId) + ("changeId" to "change-2"))
        assertTrue("assigned-$itemId" in scheduler.pending)
    }

    @Test
    fun selfAssignmentShowsNothing() = runTest {
        val spaceId = spaceWithBo()
        val itemId = assignedDinner(spaceId)
        received().handle(assigned(spaceId, itemId) + ("actor" to "ana@orbit.app"))
        assertTrue("assigned-$itemId" !in scheduler.pending)
    }

    @Test
    fun aRecipientWhoNoLongerHasTheItemSeesNothing() = runTest {
        val spaceId = spaceWithBo()
        val itemId = items.create(spaceId, dinner)
        received().handle(assigned(spaceId, itemId))
        assertTrue("assigned-$itemId" !in scheduler.pending)
    }

    @Test
    fun anExistingAssigneeDoesNotGetAnotherAssignmentNotice() = runTest {
        val spaceId = spaceWithBo()
        val itemId = assignedDinner(spaceId)
        received().handle(assigned(spaceId, itemId) + ("assignedIds" to "[\"someone-else\"]"))
        assertTrue("assigned-$itemId" !in scheduler.pending)
    }

    @Test
    fun malformedAssignmentStillResyncsReminders() = runTest {
        val spaceId = spaceWithBo()
        val itemId = assignedDinner(spaceId)
        received().handle(assigned(spaceId, itemId) + ("assignedIds" to "invalid"))
        assertTrue("assigned-$itemId" !in scheduler.pending)
        assertTrue("reminder-$itemId-30" in scheduler.pending)
    }

    @Test
    fun waitsForTheAssignmentWhenTheCacheAnswersWithTheOldItemFirst() = runTest {
        val spaceId = spaceWithBo()
        val itemId = items.create(spaceId, dinner)
        backgroundScope.launch {
            delay(100)
            items.setModule(spaceId, itemId, Assignment.ToMembers(setOf("ana@orbit.app")))
        }
        received().handle(assigned(spaceId, itemId))
        assertEquals("Bo assigned you Dinner", scheduler.pending.getValue("assigned-$itemId").title)
    }

    @Test
    fun anAssignmentWithoutAChangeIdentityShowsNothingButStillResyncs() = runTest {
        val spaceId = spaceWithBo()
        val itemId = assignedDinner(spaceId)
        received().handle(assigned(spaceId, itemId) - "changeId")
        assertTrue("assigned-$itemId" !in scheduler.pending)
        assertTrue("reminder-$itemId-30" in scheduler.pending)
    }

    // The user's own switches for the space (#103)

    @Test
    fun aCompletionNoticeTheUserTurnedOffIsNotShownButTheRemindersStillResync() = runTest {
        val spaceId = spaceWithBo()
        val itemId = items.create(spaceId, dinner)
        spaces.setNotification(spaceId, NotificationKind.CHANGES, enabled = false)

        received().handle(change(spaceId, itemId))

        assertTrue(notices.isEmpty())
        assertTrue("reminder-$itemId-30" in scheduler.pending)
    }

    @Test
    fun anAssignmentNoticeTheUserTurnedOffIsNotShownNorRememberedAsShown() = runTest {
        val spaceId = spaceWithBo()
        val itemId = assignedDinner(spaceId)
        spaces.setNotification(spaceId, NotificationKind.ASSIGNMENTS, enabled = false)

        received().handle(assigned(spaceId, itemId))
        assertTrue("assigned-$itemId" !in scheduler.pending)
        assertTrue("reminder-$itemId-30" in scheduler.pending)

        // Turned back on, the same push would show: switching off did not use it up.
        spaces.setNotification(spaceId, NotificationKind.ASSIGNMENTS, enabled = true)
        received().handle(assigned(spaceId, itemId))
        assertEquals("Bo assigned you Dinner", scheduler.pending.getValue("assigned-$itemId").title)
    }

    @Test
    fun turningOffOneKindLeavesTheOtherOn() = runTest {
        val spaceId = spaceWithBo()
        val itemId = assignedDinner(spaceId)
        spaces.setNotification(spaceId, NotificationKind.CHANGES, enabled = false)
        received().handle(assigned(spaceId, itemId))
        assertTrue("assigned-$itemId" in scheduler.pending)

        spaces.setNotification(spaceId, NotificationKind.CHANGES, enabled = true)
        spaces.setNotification(spaceId, NotificationKind.ASSIGNMENTS, enabled = false)
        val own = items.create(spaceId, NewItem("Laundry"))
        received().handle(change(spaceId, own))
        assertEquals(setOf("completed-$own"), notices.keys)
    }

    @Test
    fun anotherMembersSwitchesDoNotSilenceTheUser() = runTest {
        val spaceId = spaceWithBo()
        val itemId = items.create(spaceId, dinner)
        auth.signIn("bo@orbit.app", "secret")
        spaces.setNotification(spaceId, NotificationKind.CHANGES, enabled = false)
        auth.signIn("ana@orbit.app", "secret")

        received().handle(change(spaceId, itemId))

        assertEquals(setOf("completed-$itemId"), notices.keys)
    }

    @Test
    fun incompleteOrUnsupportedMessagesAreIgnored() = runTest {
        val data = change("space1", "item1")
        for (key in listOf("spaceId", "itemId", "actor")) received().handle(data - key)
        received().handle(data + ("event" to "unknown"))
        assertTrue(scheduler.pending.isEmpty())
    }

    @Test
    fun aSignedOutPhoneShowsNoNotice() = runTest {
        received().handle(change("space1", "item1"))
        assertTrue(scheduler.pending.isEmpty())
    }

    @Test
    fun aSpaceNoLongerReadableShowsNoNotice() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        received().handle(change("old-space", "item1"))
        assertTrue(scheduler.pending.isEmpty())
    }

    @Test
    fun aMissingItemOrActorShowsNoNotice() = runTest {
        val spaceId = spaceWithBo()
        received().handle(change(spaceId, "gone-item"))
        val itemId = items.create(spaceId, NewItem("Dinner"))
        received().handle(change(spaceId, itemId, actor = "gone-member"))
        assertTrue(notices.isEmpty())
    }

    /** Ana gives Bo the item, so she is who assigned it; then Bo declines it and the push says so (ADR 0026). */
    private suspend fun declinedByBo(): Pair<String, String> {
        val spaceId = spaceWithBo()
        val modules = ItemModules(assignment = Assignment.ToMembers(setOf("bo@orbit.app")))
        val itemId = items.create(spaceId, NewItem("Dinner", modules = modules))
        auth.signIn("bo@orbit.app", "secret")
        items.declineAssignment(spaceId, itemId)
        auth.signIn("ana@orbit.app", "secret")
        return spaceId to itemId
    }

    private fun declined(spaceId: String, itemId: String, to: String = "ana@orbit.app") =
        change(spaceId, itemId, event = "changed") + mapOf("changeId" to "change-1", "declinedTo" to to)

    private val declines get() = scheduler.pending.filterKeys { it.startsWith("declined-") }

    @Test
    fun tellsWhoAssignedTheItemThatItsAssigneeDeclinedIt() = runTest {
        val (spaceId, itemId) = declinedByBo()

        received().handle(declined(spaceId, itemId))

        val notice = declines.getValue("declined-$itemId")
        assertEquals("Bo declined Dinner", notice.title)
        assertEquals("Flat 4B", notice.body)
    }

    @Test
    fun aDeclineFollowsTheAssignmentsSwitch() = runTest {
        val (spaceId, itemId) = declinedByBo()
        spaces.setNotification(spaceId, NotificationKind.ASSIGNMENTS, enabled = false)
        received().handle(declined(spaceId, itemId))
        assertTrue(declines.isEmpty())

        spaces.setNotification(spaceId, NotificationKind.ASSIGNMENTS, enabled = true)
        spaces.setNotification(spaceId, NotificationKind.CHANGES, enabled = false)
        received().handle(declined(spaceId, itemId))
        assertEquals(setOf("declined-$itemId"), declines.keys)
    }

    @Test
    fun aDeclineIsNotShownTwiceOrToSomeoneItWasNotAddressedTo() = runTest {
        val (spaceId, itemId) = declinedByBo()
        val handler = received()

        handler.handle(declined(spaceId, itemId))
        scheduler.pending.clear()
        handler.handle(declined(spaceId, itemId))
        assertTrue(declines.isEmpty())

        handler.handle(declined(spaceId, itemId, to = "bo@orbit.app").plus("changeId" to "change-2"))
        assertTrue(declines.isEmpty())
    }

    @Test
    fun aDeclineWithoutAChangeIdSaysNothing() = runTest {
        val (spaceId, itemId) = declinedByBo()

        received().handle(declined(spaceId, itemId) - "changeId")

        assertTrue(declines.isEmpty())
    }

    @Test
    fun aDeclineOfAnItemThatWasNotAssignedByTheUserSaysNothing() = runTest {
        val (spaceId, itemId) = declinedByBo()
        auth.signIn("bo@orbit.app", "secret")

        received().handle(declined(spaceId, itemId, to = "bo@orbit.app") + mapOf("actor" to "ana@orbit.app"))

        assertTrue(declines.isEmpty())
    }

    @Test
    fun waitsForTheDeclineWhenTheCacheStillHoldsTheItemAsItWas() = runTest {
        val (spaceId, itemId) = declinedByBo()
        val current = items.observeItems(spaceId).first()
        val stale = current.map { it.copy(assignmentRecord = it.assignmentRecord.copy(declinedBy = emptySet())) }
        val late = object : ItemRepository by items {
            override fun observeItems(spaceId: String) = flow {
                emit(stale)
                delay(100)
                emit(current)
            }
        }
        val handler = ReceivedChanges(
            auth, spaces, late, ReminderSync(auth, spaces, late, scheduler, settings), scheduler, settings,
        )

        handler.handle(declined(spaceId, itemId))

        assertEquals("Bo declined Dinner", declines.getValue("declined-$itemId").title)
    }

    @Test
    fun aDeclineNobodyMadeSaysNothing() = runTest {
        val (spaceId, itemId) = declinedByBo()

        // Ana herself claims, as another member, that Bo declined: the item says Bo did, so a different actor is refused.
        received().handle(declined(spaceId, itemId) + mapOf("actor" to "ana@orbit.app"))
        assertTrue(declines.isEmpty())
    }
}
