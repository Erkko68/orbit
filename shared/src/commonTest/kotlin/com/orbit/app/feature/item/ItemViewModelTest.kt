package com.orbit.app.feature.item

import com.orbit.app.core.PlanDraft
import androidx.lifecycle.ViewModelStore
import com.orbit.app.feature.item.reminder.CustomDuration
import com.orbit.app.feature.item.reminder.DurationUnit
import com.orbit.app.feature.item.schedule.RepeatUnit
import com.orbit.app.feature.item.schedule.ScheduleDate
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.core.navigation.encodePlannedCost
import com.orbit.app.domain.model.Cost
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.ModuleType
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.Reminder
import com.orbit.app.domain.model.ReminderRepeat
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Schedule
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.testing.ControlledItemRepository
import com.orbit.app.testing.FailingItemRepository
import com.orbit.app.testing.FakeSpaceRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryExpenseRepository
import com.orbit.app.testing.InMemoryItemRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.runBlocking
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ItemViewModelTest {
    @Test
    fun enablingAnOldEmptyReminderRequestsPermissionOnlyAfterSave() = runTest {
        val id = createItem(ItemModules(schedule = Schedule(monday), reminder = Reminder(emptyList())))
        val model = loadedModel(id)
        model.openReminder()
        model.selectReminderRepeat(ReminderRepeat.HOURLY)
        assertFalse(model.uiState.value.askNotifications)
        model.saveReminder()
        assertTrue(model.uiState.value.askNotifications)
    }

    @Test
    fun reminderEditsAreOnlyPersistedBySave() = runTest {
        val original = Reminder(listOf(10.minutes))
        val id = createItem(ItemModules(schedule = Schedule(monday), reminder = original))
        val model = loadedModel(id)
        model.openReminder()
        model.selectReminderRepeat(ReminderRepeat.DAILY)
        model.removeReminderOffset(10.minutes)
        model.addReminderOffset(60.minutes)
        assertEquals(original, items.observeItems("space-1").first().single().modules.reminder)
        assertEquals(Reminder(listOf(60.minutes), ReminderRepeat.DAILY), model.uiState.value.reminderDraft?.reminder)
        model.saveReminder()
        assertFalse(model.uiState.value.editingReminder)
        assertEquals(Reminder(listOf(60.minutes), ReminderRepeat.DAILY), model.uiState.value.reminder)
        model.openReminder()
        model.selectReminderRepeat(null)
        model.removeReminderOffset(60.minutes)
        model.saveReminder()
        assertNull(model.uiState.value.reminder)
    }

    @Test
    fun dismissingReminderDiscardsAllChangesAndReopeningLoadsSavedValues() = runTest {
        val original = Reminder(listOf(10.minutes), ReminderRepeat.DAILY)
        val id = createItem(ItemModules(schedule = Schedule(monday), reminder = original))
        val controlled = ControlledItemRepository(items)
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.openReminder()
        model.selectReminderRepeat(ReminderRepeat.HOURLY)
        model.removeReminderOffset(10.minutes)
        model.dismissReminder()
        model.openReminder()
        assertEquals(original, model.uiState.value.reminderDraft?.reminder)
        assertTrue(controlled.writes.isEmpty())
        assertFalse(model.uiState.value.askNotifications)
    }

    @Test
    fun reminderSaveFailureKeepsTheDraftForRetry() = runTest {
        val id = createItem(ItemModules(schedule = Schedule(monday)))
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { error("Denied") } }
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.openReminder()
        model.selectReminderRepeat(ReminderRepeat.HOURLY)
        assertTrue(controlled.writes.isEmpty())
        model.saveReminder()
        assertTrue(model.uiState.value.failed)
        assertTrue(model.uiState.value.editingReminder)
        assertNull(model.uiState.value.reminder)
        assertEquals(ReminderRepeat.HOURLY, model.uiState.value.reminderRepeat)
        controlled.beforeWrite = {}
        model.saveReminder()
        assertFalse(model.uiState.value.failed)
        assertFalse(model.uiState.value.editingReminder)
        assertEquals(ReminderRepeat.HOURLY, model.uiState.value.reminderRepeat)
        assertTrue(model.uiState.value.askNotifications)
    }

    @Test
    fun reminderSaveCannotRunTwiceAndRemovalFailureKeepsSavedValues() = runTest {
        val original = Reminder(emptyList(), ReminderRepeat.DAILY)
        val id = createItem(ItemModules(schedule = Schedule(monday), reminder = original))
        val waiting = CompletableDeferred<Unit>()
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { waiting.await() } }
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.openReminder()
        model.selectReminderRepeat(ReminderRepeat.HOURLY)
        model.saveReminder()
        assertTrue(model.uiState.value.submitting)
        model.saveReminder()
        assertTrue(model.uiState.value.editingReminder)
        assertEquals(1, controlled.writes.size)
        waiting.complete(Unit)
        model.openReminder()
        controlled.beforeWrite = { error("Denied") }
        model.selectReminderRepeat(null)
        model.saveReminder()
        assertTrue(model.uiState.value.failed)
        assertEquals(ReminderRepeat.HOURLY, model.uiState.value.reminder?.repeat)
        assertNull(model.uiState.value.reminderRepeat)
    }

    @Test
    fun newItemReminderNeedsSaveThenCreateAndRequiresADate() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val model = loadedModel("")
        model.openReminder()
        assertFalse(model.uiState.value.editingReminder)
        val dated = loadedModel("", date = monday.toString())
        dated.openReminder()
        dated.selectReminderRepeat(ReminderRepeat.DAILY)
        assertNull(dated.uiState.value.reminder)
        dated.saveReminder()
        assertEquals(ReminderRepeat.DAILY, dated.uiState.value.reminderRepeat)
        assertTrue(items.observeItems("space-1").first().isEmpty())
        dated.onTitleChange("Bins")
        dated.create()
        assertEquals(ReminderRepeat.DAILY, items.observeItems("space-1").first().single().modules.reminder?.repeat)
    }

    private val auth = InMemoryAuthRepository()
    private val items = InMemoryItemRepository(auth)
    private val spaces = FakeSpaceRepository.withMembers("ana@orbit.app" to Role.OWNER, "mika@orbit.app" to Role.MEMBER)
    private val viewModels = ViewModelStore()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        viewModels.clear()
        Dispatchers.resetMain()
    }

    private fun proposed(item: NewItem) = PlanDraft().apply {
        propose(com.orbit.app.domain.model.Plan(space = null, items = listOf(item)))
    }

    private fun TestScope.proposal(plan: PlanDraft, spaceId: String = "space-1", proposalId: String = "proposal-0") =
        track(ItemViewModel(spaceId, "", proposalId, items, spaces, auth, plan)).also { model ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        }

    @Test
    fun aProposalOpensFilledInFromThePlan() = runTest {
        val bins = NewItem("Bins", "Every Monday", ItemModules(assignment = Assignment.Anyone))
        val state = proposal(proposed(bins)).uiState.first { it.members.isNotEmpty() }

        assertTrue(state.proposing)
        assertEquals("Bins", state.shownTitle)
        assertEquals("Every Monday", state.shownDescription)
        assertTrue(state.isAnyones)
        assertTrue(state.canCreate)
        assertTrue(state.canDelete)
        assertTrue(state.costShown)
    }

    @Test
    fun doneHandsTheEditedProposalBackAcceptedAndWritesNothing() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val plan = proposed(NewItem("Bins"))
        val model = proposal(plan)

        model.onTitleChange("Take the bins out")
        model.openMemberPicker()
        model.toggleAnyone()
        model.saveAssignment()
        model.create()

        val edited = plan.review.value!!.proposals.single()
        assertTrue(edited.accepted)
        assertEquals(NewItem("Take the bins out", modules = ItemModules(assignment = Assignment.Anyone)), edited.item)
        assertTrue(model.uiState.value.created)
        assertTrue(items.observeItems("space-1").first().isEmpty())
    }

    private fun TestScope.quickAdded(plan: PlanDraft, repository: ItemRepository = items) =
        track(
            ItemViewModel(
                "space-1",
                "",
                "proposal-0",
                repository,
                spaces,
                auth,
                plan,
                quickAdd = true
            )
        ).also { model ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        }

    @Test
    fun aQuickAddedItemOpensFilledInAndCreateWritesIt() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val rent = NewItem("Rent", modules = ItemModules(assignment = Assignment.Anyone))
        val plan = proposed(rent)
        val model = quickAdded(plan)

        val state = model.uiState.first { it.members.isNotEmpty() }
        assertFalse(state.proposing)
        assertTrue(state.isNew)
        assertEquals("Rent", state.shownTitle)
        assertTrue(state.isAnyones)

        model.create()

        assertTrue(model.uiState.value.created)
        val written = items.observeItems("space-1").first().single()
        assertEquals("Rent", written.title)
        assertEquals(Assignment.Anyone, written.modules.assignment)
    }

    @Test
    fun aQuickAddedItemThatFailsToSaveKeepsTheFormAndFlagsIt() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val model = quickAdded(proposed(NewItem("Rent")), FailingItemRepository())

        model.create()

        assertTrue(model.uiState.value.failed)
        assertFalse(model.uiState.value.created)
        assertEquals("Rent", model.uiState.value.shownTitle)
    }

    @Test
    fun aQuickAddedItemNoLongerInThePlanIsNotFound() = runTest {
        val state = quickAdded(PlanDraft()).uiState.value

        assertTrue(state.notFound)
        assertFalse(state.canCreate)
    }

    @Test
    fun deletingAProposalTakesItOutOfThePlan() = runTest {
        val plan = proposed(NewItem("Bins"))
        val model = proposal(plan)

        model.openDelete()
        model.deleteItem()

        assertTrue(plan.review.value!!.proposals.isEmpty())
        assertTrue(model.uiState.value.deleted)
    }

    @Test
    fun aProposalNoLongerInThePlanIsNotFound() = runTest {
        val state = proposal(proposed(NewItem("Bins")), proposalId = "proposal-9").uiState.value

        assertTrue(state.notFound)
        assertFalse(state.canCreate)
    }

    @Test
    fun aProposalForANewSpaceHasOnlyTheUserAndNoCost() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val state = proposal(proposed(NewItem("Bins")), spaceId = "").uiState.first { it.members.isNotEmpty() }

        assertEquals(listOf("ana@orbit.app"), state.members.map { it.userId })
        assertEquals(Role.OWNER, state.members.single().role)
        assertFalse(state.costShown)
    }

    @Test
    fun resolvesSpaceAndMemberNames() = runTest {
        val id = createItem()
        val context = FakeSpaceRepository(
            com.orbit.app.domain.model.Space("space-1", "Flat 4B", 0, listOf("ana@orbit.app")),
            listOf(com.orbit.app.domain.model.Member("ana@orbit.app", "Ana", null, Role.OWNER)),
        )
        val model = track(ItemViewModel("space-1", id, "", items, context, auth, PlanDraft()))
        val state = model.uiState.first { !it.loading && it.spaceName != null }
        assertEquals("Flat 4B", state.spaceName)
        assertEquals("Ana", state.memberNames["ana@orbit.app"])
    }

    @Test
    fun failedMemberReadDoesNotHideTheItemOrDisableItsActions() = runTest {
        val id = createItem()
        val failing = object : com.orbit.app.domain.repository.SpaceRepository by spaces {
            override fun observeMembers(spaceId: String): Flow<List<com.orbit.app.domain.model.Member>> =
                kotlinx.coroutines.flow.flow { error("Read denied") }
        }
        val model = track(ItemViewModel("space-1", id, "", items, failing, auth, PlanDraft()))
        val state = model.uiState.first { !it.loading }
        assertEquals("Test item", state.title)
        assertTrue(state.canSubmit)
        assertFalse(state.loadFailed)
        assertTrue(state.memberNames.isEmpty())
    }

    @Test
    fun addModuleSetsModuleOnRepository() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val spaceId = "space-1"
        val itemId = items.create(spaceId, NewItem(title = "Task without modules"))
        val viewModel = track(ItemViewModel(spaceId, itemId, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.openMemberPicker()
        viewModel.toggleAnyone()
        viewModel.saveAssignment()

        val updated = items.observeItems(spaceId).first().first { it.id == itemId }
        assertEquals(Assignment.Anyone, updated.modules.assignment)
    }

    @Test
    fun removeModuleRemovesModuleFromRepository() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val spaceId = "space-1"
        val itemId = items.create(
            spaceId,
            NewItem(
                title = "Anyone's task",
                modules = ItemModules(assignment = Assignment.Anyone),
            ),
        )
        val viewModel = track(ItemViewModel(spaceId, itemId, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.openMemberPicker()
        viewModel.toggleAnyone()
        viewModel.saveAssignment()

        val updated = items.observeItems(spaceId).first().first { it.id == itemId }
        assertNull(updated.modules.assignment)
    }

    @Test
    fun removingScheduleAlsoRemovesReminder() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val spaceId = "space-1"
        val schedule = Schedule(date = LocalDate(2026, 10, 26))
        val reminder = Reminder(listOf(Duration.ZERO))
        val itemId = items.create(
            spaceId,
            NewItem(
                title = "Event",
                modules = ItemModules(schedule = schedule, reminder = reminder),
            ),
        )
        val viewModel = track(ItemViewModel(spaceId, itemId, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.removeSchedule()

        val updated = items.observeItems(spaceId).first().first { it.id == itemId }
        assertNull(updated.modules.schedule)
        assertNull(updated.modules.reminder)
    }

    @Test
    fun writeFailureFlagsFailedState() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val failingRepo = FailingItemRepository(
            items = listOf(
                Item(
                    id = "item-1",
                    title = "Test Item",
                    description = null,
                    status = ItemStatus.Open,
                    createdBy = "user-1",
                    createdAt = Instant.fromEpochMilliseconds(0),
                ),
            ),
        )
        val viewModel = track(ItemViewModel("space-1", "item-1", "", failingRepo, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        assertFalse(viewModel.uiState.value.failed)
        viewModel.openMemberPicker()
        viewModel.toggleAnyone()
        viewModel.saveAssignment()
        assertTrue(viewModel.uiState.value.failed)
    }

    @Test
    fun missingItemEndsLoadingAndCannotBeChanged() = runTest {
        val controlled = ControlledItemRepository(items)
        val viewModel = track(ItemViewModel("space-1", "missing", "", controlled, spaces, auth, PlanDraft()))
        val state = viewModel.uiState.first { !it.loading }
        assertTrue(state.notFound)
        assertFalse(state.loadFailed)
        viewModel.openMemberPicker()
        viewModel.toggleAnyone()
        viewModel.saveAssignment()
        viewModel.removeSchedule()
        assertTrue(controlled.writes.isEmpty())
    }

    @Test
    fun loadingItemCannotBeChanged() = runTest {
        val controlled = ControlledItemRepository(object : ItemRepository by items {
            override fun observeItems(spaceId: String) = emptyFlow<List<Item>>()
        })
        val viewModel = track(ItemViewModel("space-1", "item-1", "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        assertTrue(viewModel.uiState.value.loading)
        viewModel.openMemberPicker()
        viewModel.toggleAnyone()
        viewModel.saveAssignment()
        assertTrue(controlled.writes.isEmpty())
    }

    @Test
    fun readFailureIsDistinctFromMissingAndRetryLoadsTheItem() = runTest {
        val id = createItem()
        val controlled = ControlledItemRepository(items).apply {
            beforeRead = { error("Read denied") }
        }
        val viewModel = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        assertTrue(viewModel.uiState.value.loadFailed)
        assertFalse(viewModel.uiState.value.loading)
        assertFalse(viewModel.uiState.value.notFound)
        assertTrue(controlled.writes.isEmpty())
        controlled.beforeRead = {}
        viewModel.retry()
        assertEquals("Test item", viewModel.uiState.value.title)
        assertFalse(viewModel.uiState.value.loadFailed)
        assertEquals(2, controlled.readAttempts)
        viewModel.retry()
        assertEquals(2, controlled.readAttempts)
    }

    @Test
    fun removeFailurePreservesTheModuleAndFlagsTheError() = runTest {
        val id = createItem(ItemModules(assignment = Assignment.Anyone))
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { error("Write denied") } }
        val viewModel = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        viewModel.openMemberPicker()
        viewModel.toggleAnyone()
        viewModel.saveAssignment()
        assertTrue(viewModel.uiState.value.failed)
        assertFalse(viewModel.uiState.value.submitting)
        assertEquals(1, viewModel.uiState.value.modules.all.size)
        assertEquals(listOf("remove:ASSIGNMENT"), controlled.writes)
    }

    @Test
    fun nextWriteClearsTheErrorAndCanSucceed() = runTest {
        val id = createItem()
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { error("Write denied") } }
        val viewModel = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        viewModel.openMemberPicker()
        viewModel.toggleAnyone()
        viewModel.saveAssignment()
        assertTrue(viewModel.uiState.value.failed)
        controlled.beforeWrite = {}
        viewModel.openMemberPicker()
        viewModel.toggleAnyone()
        viewModel.saveAssignment()
        assertFalse(viewModel.uiState.value.failed)
        assertEquals(ModuleType.ASSIGNMENT, viewModel.uiState.value.modules.all.single().type)
    }

    @Test
    fun reminderRemovalFailureDoesNotRemoveItsSchedule() = runTest {
        val id = createItem(
            ItemModules(
                schedule = Schedule(LocalDate(2026, 10, 26)), reminder = Reminder(listOf(10.minutes)),
            )
        )
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { error("Write denied") } }
        val viewModel = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        viewModel.removeSchedule()
        assertTrue(viewModel.uiState.value.failed)
        assertEquals(listOf("remove:REMINDER"), controlled.writes)
        assertEquals(2, viewModel.uiState.value.modules.all.size)
    }

    @Test
    fun scheduleRemovalFailureAfterReminderRemovalKeepsAValidItem() = runTest {
        val id = createItem(
            ItemModules(
                schedule = Schedule(LocalDate(2026, 10, 26)), reminder = Reminder(listOf(Duration.ZERO)),
            )
        )
        val controlled = ControlledItemRepository(items).apply {
            beforeWrite = { if (it == "remove:SCHEDULE") error("Write denied") }
        }
        val viewModel = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        viewModel.removeSchedule()
        assertTrue(viewModel.uiState.value.failed)
        assertEquals(listOf(ModuleType.SCHEDULE), viewModel.uiState.value.modules.all.map { it.type })
        assertEquals(listOf("remove:REMINDER", "remove:SCHEDULE"), controlled.writes)
    }

    @Test
    fun cancellationIsNotReportedAsAWriteFailure() = runTest {
        val id = createItem()
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { throw CancellationException() } }
        val viewModel = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        viewModel.openMemberPicker()
        viewModel.toggleAnyone()
        viewModel.saveAssignment()
        assertFalse(viewModel.uiState.value.failed)
        assertFalse(viewModel.uiState.value.submitting)
        assertTrue(viewModel.uiState.value.modules.all.isEmpty())
    }

    @Test
    fun editsTheScheduleAndClosesTheEditor() = runTest {
        val id = createItem(ItemModules(schedule = Schedule(LocalDate(2026, 10, 26))))
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.editSchedule()
        assertEquals(LocalDate(2026, 10, 26), model.uiState.value.scheduleDraft?.date)
        model.pickScheduleDate(ScheduleDate.START)
        model.onScheduleDatePicked(LocalDate(2026, 10, 27))
        model.onScheduleTimePicked(18, 30)
        model.onDurationHoursChange(1)
        model.onDurationMinutesChange(45)
        model.saveSchedule()

        val saved = items.observeItems("space-1").first().single { it.id == id }.modules.schedule
        assertEquals(Schedule(LocalDate(2026, 10, 27), time = LocalTime(18, 30), duration = 105.minutes), saved)
        assertNull(model.uiState.value.scheduleDraft)
    }

    @Test
    fun savesAWindowWithItsPickedEnd() = runTest {
        val id = createItem(ItemModules(schedule = Schedule(LocalDate(2026, 10, 26))))
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.editSchedule()
        model.setScheduleWindow(true)
        model.pickScheduleDate(ScheduleDate.END)
        model.onScheduleDatePicked(LocalDate(2026, 10, 30))
        model.saveSchedule()

        val saved = items.observeItems("space-1").first().single { it.id == id }.modules.schedule
        assertEquals(Schedule(LocalDate(2026, 10, 26), endDate = LocalDate(2026, 10, 30)), saved)
    }

    @Test
    fun aFailedSaveKeepsTheEditorUntilTheNextEdit() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val schedule = Schedule(LocalDate(2026, 10, 26))
        val model = track(
            ItemViewModel(
                "space-1",
                "item-1",
                "",
                FailingItemRepository(
                    items = listOf(
                        Item(
                            id = "item-1",
                            title = "Test Item",
                            description = null,
                            status = ItemStatus.Open,
                            createdBy = "user-1",
                            createdAt = Instant.fromEpochMilliseconds(0),
                            modules = ItemModules(schedule = schedule),
                        ),
                    ),
                ),
                spaces,
                auth,
                PlanDraft(),
            ),
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.editSchedule()
        model.onScheduleTimePicked(8, 0)
        model.saveSchedule()

        val failed = model.uiState.value
        assertTrue(failed.failed)
        assertFalse(failed.submitting)
        assertEquals(LocalTime(8, 0), failed.scheduleDraft?.time)

        model.onScheduleTimePicked(8, 15)
        assertFalse(model.uiState.value.failed)
    }

    @Test
    fun dismissingTheEditorWritesNothing() = runTest {
        val id = createItem(ItemModules(schedule = Schedule(LocalDate(2026, 10, 26))))
        val controlled = ControlledItemRepository(items)
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.editSchedule()
        model.onScheduleTimePicked(8, 0)
        model.dismissScheduleEditor()

        assertNull(model.uiState.value.scheduleDraft)
        assertTrue(controlled.writes.isEmpty())
    }

    @Test
    fun completesAndReopensTheItem() = runTest {
        val id = createItem()
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        assertFalse(model.uiState.value.isDone)

        model.complete()
        val completed = model.uiState.first { it.isDone }
        assertTrue(completed.isDone)

        model.reopen()
        val reopened = model.uiState.first { !it.isDone }
        assertFalse(reopened.isDone)
    }

    @Test
    fun completeFailureFlagsState() = runTest {
        val id = createItem()
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { error("Write failed") } }
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.complete()
        val state = model.uiState.first { it.failed }
        assertTrue(state.failed)
        assertFalse(state.submitting)
    }

    @Test
    fun reopenFailureFlagsState() = runTest {
        val id = createItem()
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { error("Write failed") } }
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.reopen()
        val state = model.uiState.first { it.failed }
        assertTrue(state.failed)
        assertFalse(state.submitting)
    }

    @Test
    fun assignToAnyoneUpdatesModule() = runTest {
        val id = createItem(ItemModules(assignment = Assignment.ToMembers(setOf("mika@orbit.app"))))
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.openMemberPicker()
        model.toggleAnyone()
        model.saveAssignment()
        val updated = model.uiState.first { it.assignment == Assignment.Anyone }
        assertEquals(Assignment.Anyone, updated.assignment)
        assertEquals(Assignment.Anyone, items.observeItems("space-1").first().single { it.id == id }.modules.assignment)
    }

    @Test
    fun openAndDismissMemberPicker() = runTest {
        val id = createItem()
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        assertFalse(model.uiState.value.pickingMember)
        model.openMemberPicker()
        assertTrue(model.uiState.value.pickingMember)
        model.dismissMemberPicker()
        assertFalse(model.uiState.value.pickingMember)
    }

    @Test
    fun assignToUnknownMemberIsIgnored() = runTest {
        val id = createItem(ItemModules(assignment = Assignment.Anyone))
        val controlled = ControlledItemRepository(items)
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.openMemberPicker()
        model.toggleAssignee("stranger@orbit.app")
        model.saveAssignment()
        assertTrue(controlled.writes.isEmpty())
    }

    @Test
    fun assignToAnyoneFailureFlagsState() = runTest {
        val id = createItem(ItemModules(assignment = Assignment.ToMembers(setOf("mika@orbit.app"))))
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { error("Write failed") } }
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.openMemberPicker()
        model.toggleAnyone()
        model.saveAssignment()
        val state = model.uiState.first { it.failed }
        assertTrue(state.failed)
        assertFalse(state.submitting)
    }

    @Test
    fun assignToMemberFailureFlagsStateAndKeepsPickerOpen() = runTest {
        val id = createItem(ItemModules(assignment = Assignment.Anyone))
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { error("Write failed") } }
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.openMemberPicker()
        model.openMemberPicker()
        model.toggleAssignee("mika@orbit.app")
        model.saveAssignment()
        val state = model.uiState.first { it.failed }
        assertTrue(state.failed)
        assertFalse(state.submitting)
        assertTrue(state.pickingMember)
    }

    @Test
    fun loadsItem() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val schedule = Schedule(date = LocalDate(2026, 10, 26))
        val modules = ItemModules(schedule = schedule)
        val itemId = items.create("space-1", NewItem("Book plumber", "Kitchen leak", modules))

        val viewModel = track(ItemViewModel("space-1", itemId, "", items, spaces, auth, PlanDraft()))
        val state = viewModel.uiState.first { !it.loading }

        assertEquals("Book plumber", state.title)
        assertEquals("Kitchen leak", state.shownDescription)
        assertEquals(ItemModules(schedule = schedule), state.modules)
        assertFalse(state.isNew)
    }

    @Test
    fun aPendingWriteHoldsBackWritesThatMustNotRunTwice() = runTest {
        val id = createItem(ItemModules(schedule = Schedule(LocalDate(2026, 10, 26))))
        val gate = CompletableDeferred<Unit>()
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { gate.await() } }
        val viewModel = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        viewModel.complete()
        assertTrue(viewModel.uiState.value.submitting)
        assertFalse(viewModel.uiState.value.canSubmit)
        viewModel.complete()
        viewModel.reopen()
        assertEquals(listOf("complete"), controlled.writes)
        gate.complete(Unit)
        assertFalse(viewModel.uiState.value.submitting)
        assertTrue(viewModel.uiState.value.canSubmit)
    }

    @Test
    fun tapsInARowAreNotHeldBackByAWriteTheServerHasNotConfirmed() = runTest {
        val entries = listOf(ChecklistEntry("milk", "Milk"), ChecklistEntry("bread", "Bread"))
        val id = createItem(ItemModules(checklist = Checklist(entries)))
        val gate = CompletableDeferred<Unit>()
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { gate.await() } }
        val viewModel = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.toggleChecklistEntry("milk")
        viewModel.toggleChecklistEntry("bread")
        assertEquals(listOf("checkEntry", "checkEntry"), controlled.writes)
        assertFalse(viewModel.uiState.value.submitting)
        gate.complete(Unit)
    }

    @Test
    fun aTickedEntryStaysAMomentThenMoves() = runTest {
        val id = createItem(ItemModules(checklist = Checklist(listOf(ChecklistEntry("milk", "Milk")))))
        val viewModel = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.toggleChecklistEntry("milk")

        val ticked = viewModel.uiState.first { it.checkedCount == 1 }
        assertEquals("milk", ticked.shownEntries.first().id)
        assertTrue(ticked.shownEntries.first().checked)

        testScheduler.advanceTimeBy(1.seconds)

        assertEquals("milk", viewModel.uiState.value.shownEntries.last().id)
    }

    @Test
    fun aFailedTickKeepsTheEntryAndSaysSo() = runTest {
        val id = createItem(ItemModules(checklist = Checklist(listOf(ChecklistEntry("milk", "Milk")))))
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { error("Write denied") } }
        val viewModel = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.toggleChecklistEntry("milk")

        assertTrue(viewModel.uiState.value.failed)
        assertEquals(0, viewModel.uiState.value.checkedCount)
    }

    @Test
    fun entriesAreAddedEditedAndRemovedWithoutChangingOthers() = runTest {
        val id = createItem(ItemModules(checklist = Checklist(listOf(ChecklistEntry("first", "Milk")))))
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.onNewEntryChange(" Bread ")
        model.addNewEntry()
        val added = model.uiState.value.entries.last()
        assertEquals("Bread", added.text)

        model.editChecklistEntry(added.id)
        model.onChecklistTextChange("Rolls")
        model.onChecklistQuantityChange("2")
        model.saveChecklistEntry()
        assertNull(model.uiState.value.checklistDraft.editing)
        val changed = model.uiState.value.entries
        assertEquals(ChecklistEntry(added.id, "Rolls", quantity = 2, order = 1), changed.last())
        assertEquals(ChecklistEntry("first", "Milk"), changed.first())

        model.editChecklistEntry(added.id)
        model.removeChecklistEntry()
        assertEquals(
            listOf(ChecklistEntry("first", "Milk")),
            model.uiState.value.entries
        )
    }

    @Test
    fun anEntryTypedWhileAWriteRunsStaysTypedAndIsAddedAfterwards() = runTest {
        val id = createItem(ItemModules(checklist = Checklist(listOf(ChecklistEntry("first", "Milk")))))
        val waiting = CompletableDeferred<Unit>()
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { waiting.await() } }
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }
        model.openEffort()
        model.selectEffort(3)
        model.saveEffort()
        assertTrue(model.uiState.value.submitting)

        model.onNewEntryChange("Bread")
        model.addNewEntry()
        assertEquals("Bread", model.uiState.value.checklistDraft.newEntry)
        assertEquals(1, controlled.writes.size)

        waiting.complete(Unit)
        model.uiState.first { !it.submitting }
        model.addNewEntry()
        assertEquals("", model.uiState.value.checklistDraft.newEntry)
        assertEquals("Bread", model.uiState.value.entries.last().text)
    }

    @Test
    fun checklistEditorRejectsBlankNamesAndInvalidQuantities() = runTest {
        val id = createItem(ItemModules(checklist = Checklist(listOf(ChecklistEntry("first", "Milk")))))
        val controlled = ControlledItemRepository(items)
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.editChecklistEntry("first")
        model.onChecklistTextChange("  ")
        model.saveChecklistEntry()
        model.onChecklistTextChange("Milk")
        for (quantity in listOf("0", "-2", "abc", "999999999999")) {
            model.onChecklistQuantityChange(quantity)
            assertTrue(model.uiState.value.checklistDraft.editing?.quantityInvalid == true)
            model.saveChecklistEntry()
        }
        assertTrue(controlled.writes.isEmpty())
        model.onChecklistQuantityChange("")
        assertTrue(model.uiState.value.canSaveChecklist)
    }

    @Test
    fun checklistWriteFailuresKeepTheEditorAvailableForRetry() = runTest {
        val id = createItem(ItemModules(checklist = Checklist(listOf(ChecklistEntry("first", "Milk")))))
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { error("Write denied") } }
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.editChecklistEntry("first")
        model.onChecklistTextChange("Oat milk")
        model.saveChecklistEntry()
        assertTrue(model.uiState.value.failed)
        assertEquals("Oat milk", model.uiState.value.checklistDraft.editing?.text)

        model.removeChecklistEntry()
        assertTrue(model.uiState.value.failed)
        assertEquals("first", model.uiState.value.checklistDraft.editing?.entryId)
        assertEquals(listOf("updateEntry", "removeEntry"), controlled.writes)
        assertEquals(
            listOf(ChecklistEntry("first", "Milk")),
            model.uiState.value.entries
        )
    }

    @Test
    fun anyoneTogglesOffAndReplacesWhoWasPicked() = runTest {
        val id = createItem(ItemModules(assignment = Assignment.ToMembers(setOf("mika@orbit.app"))))
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { it.assignment != null }

        model.openMemberPicker()
        model.toggleAnyone()
        model.saveAssignment()
        assertTrue(model.uiState.first { it.isAnyones }.assigneeIds.isEmpty())

        model.openMemberPicker()
        model.toggleAnyone()
        model.saveAssignment()
        assertNull(model.uiState.first { it.assignment == null }.assignment)
    }

    @Test
    fun theDescriptionIsSavedAndClearedWhenLeft() = runTest {
        val id = createItem()
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.onDescriptionChange("  Kitchen leak ")
        model.saveDrafts()
        val saved = model.uiState.first { it.description == "Kitchen leak" }
        assertNull(saved.descriptionDraft)

        model.onDescriptionChange("")
        model.saveDrafts()
        assertNull(model.uiState.first { it.description == null }.description)
    }

    @Test
    fun aFailedDescriptionKeepsWhatWasTyped() = runTest {
        val id = createItem()
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { error("Write failed") } }
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.onDescriptionChange("Kitchen leak")
        model.saveDrafts()

        assertEquals("Kitchen leak", model.uiState.first { it.failed }.shownDescription)
    }

    @Test
    fun aNewItemFillsInAnyOrderAndWritesNothingUntilCreated() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val model = track(ItemViewModel("space-1", "", "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }

        val state = model.uiState.value
        assertTrue(state.isNew)
        assertTrue(state.canEdit)
        assertFalse(state.canCreate)

        model.openMemberPicker()
        model.toggleAnyone()
        model.saveAssignment()
        model.onNewEntryChange("Milk")
        model.addNewEntry()
        model.editSchedule()
        model.saveSchedule()
        model.onTitleChange("Groceries")
        model.saveDrafts()

        val filled = model.uiState.value
        assertEquals(Assignment.Anyone, filled.assignment)
        assertEquals(listOf("Milk"), filled.shownEntries.map { it.text })
        assertTrue(filled.schedule != null)
        assertTrue(filled.canCreate)
        assertTrue(items.observeItems("space-1").first().isEmpty())
    }

    @Test
    fun createWritesEverythingInOneGoThenTheScreenCloses() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val controlled = ControlledItemRepository(items)
        val model = track(ItemViewModel("space-1", "", "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.onTitleChange(" Groceries ")
        model.onDescriptionChange("From the market")
        model.openMemberPicker()
        model.toggleAssignee("mika@orbit.app")
        model.saveAssignment()
        model.onNewEntryChange("Milk")
        model.addNewEntry()
        model.onNewEntryChange("Bread")
        model.addNewEntry()
        model.toggleChecklistEntry(model.uiState.value.shownEntries.first().id)

        model.create()

        assertTrue(model.uiState.value.created)
        assertTrue(controlled.writes.isEmpty())
        val saved = items.observeItems("space-1").first().single()
        assertEquals("Groceries", saved.title)
        assertEquals("From the market", saved.description)
        assertEquals(setOf("mika@orbit.app"), saved.modules.assignment?.assigneeIds)
        assertEquals(
            listOf("Milk" to true, "Bread" to false),
            saved.modules.checklist?.entries?.map { it.text to it.checked })
    }

    @Test
    fun aNewItemNeedsANameToBeCreated() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val model = track(ItemViewModel("space-1", "", "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }

        model.onTitleChange("   ")
        model.create()

        assertFalse(model.uiState.value.created)
        assertTrue(items.observeItems("space-1").first().isEmpty())
    }

    @Test
    fun anEntryOfANewItemIsEditedAndRemovedInPlace() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val model = track(ItemViewModel("space-1", "", "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.onNewEntryChange("Milk")
        model.addNewEntry()
        val id = model.uiState.value.shownEntries.single().id

        model.editChecklistEntry(id)
        model.onChecklistTextChange("Oat milk")
        model.onChecklistQuantityChange("2")
        model.saveChecklistEntry()
        assertEquals(ChecklistEntry(id, "Oat milk", quantity = 2, order = 0), model.uiState.value.shownEntries.single())
        assertNull(model.uiState.value.checklistDraft.editing)

        model.editChecklistEntry(id)
        model.removeChecklistEntry()
        assertFalse(model.uiState.value.hasEntries)
    }

    @Test
    fun aFailedCreateKeepsEverythingForTheNextTry() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val failing = object : ItemRepository by items {
            override suspend fun create(spaceId: String, item: NewItem): String = error("Write denied")
        }
        val model = track(ItemViewModel("space-1", "", "", failing, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.onTitleChange("Groceries")
        model.openMemberPicker()
        model.toggleAnyone()
        model.saveAssignment()

        model.create()

        val state = model.uiState.first { it.failed }
        assertEquals("Groceries", state.shownTitle)
        assertEquals(Assignment.Anyone, state.assignment)
        assertTrue(state.isNew)
        assertFalse(state.created)
        assertFalse(state.submitting)
    }

    @Test
    fun theDeleteActionStaysAvailableWhileSomethingIsWritten() = runTest {
        val id = createItem()
        val gate = CompletableDeferred<Unit>()
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { gate.await() } }
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { it.canDelete }

        model.complete()

        assertTrue(model.uiState.value.submitting)
        assertTrue(model.uiState.value.canDelete)
        gate.complete(Unit)
    }

    @Test
    fun aReminderAsksForNotificationsUntilAnswered() = runTest {
        val id = createItem(ItemModules(schedule = Schedule(LocalDate(2026, 10, 26))))
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { it.schedule != null }

        model.openMemberPicker()
        model.toggleAnyone()
        model.saveAssignment()
        assertFalse(model.uiState.value.askNotifications)

        model.openReminder()
        model.addReminderOffset(Duration.ZERO)
        model.saveReminder()
        assertTrue(model.uiState.first { it.askNotifications }.askNotifications)

        model.onNotificationsAnswered()
        assertFalse(model.uiState.value.askNotifications)
    }

    @Test
    fun aMomentOnTheWheelsJoinsTheListAndLeavesThePage() = runTest {
        val id = createItem(
            ItemModules(
                schedule = Schedule(LocalDate(2026, 10, 26)),
                reminder = Reminder(listOf(10.minutes))
            )
        )
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { it.reminder != null }

        model.openReminder()
        model.openAddReminder()
        assertTrue(model.uiState.value.addingReminder)
        assertEquals(listOf(Duration.ZERO, 1.hours, 1.days), model.uiState.value.reminderChoices)
        model.onCustomReminderAmountChange(0)
        model.addCustomReminder()
        assertEquals(listOf(10.minutes), model.uiState.value.reminderOffsets)

        model.onCustomReminderAmountChange(2)
        model.selectCustomReminderUnit(DurationUnit.DAYS)
        model.addCustomReminder()

        val saved = model.uiState.first { it.reminderOffsets.size == 2 }
        assertEquals(listOf(10.minutes, 2.days), saved.reminderOffsets)
        assertFalse(saved.addingReminder)
        assertTrue(saved.editingReminder)
    }

    @Test
    fun aZeroAmountIsNotAMoment() {
        assertNull(CustomDuration(amount = 0).length)
        assertEquals(90.minutes, CustomDuration(90, DurationUnit.MINUTES).length)
    }

    @Test
    fun removingEveryMomentTakesTheReminderOff() = runTest {
        val id = createItem(
            ItemModules(
                schedule = Schedule(LocalDate(2026, 10, 26)),
                reminder = Reminder(listOf(Duration.ZERO, 10.minutes))
            ),
        )
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { it.reminder != null }

        model.openReminder()
        model.removeReminderOffset(Duration.ZERO)
        model.uiState.first { it.reminderOffsets == listOf(10.minutes) }
        model.removeReminderOffset(10.minutes)
        model.saveReminder()

        val state = model.uiState.first { it.reminder == null }
        assertFalse(state.editingReminder)
        assertTrue(state.reminderOffsets.isEmpty())
    }

    @Test
    fun savesAWeeklyRepeatWithTheSchedule() = runTest {
        val id = createItem(ItemModules(schedule = Schedule(monday)))
        val model = loadedModel(id)

        model.editSchedule()
        model.openRepeat()
        model.openCustomRepeat()
        assertEquals(RepeatUnit.WEEKS, model.uiState.value.scheduleDraft?.repeat)
        model.onRepeatEveryChange(2)
        model.toggleRepeatWeekday(DayOfWeek.FRIDAY)
        model.pickScheduleDate(ScheduleDate.UNTIL)
        model.onScheduleDatePicked(LocalDate(2030, 1, 31))
        model.finishCustomRepeat()
        model.saveSchedule()

        val saved = items.observeItems("space-1").first().single { it.id == id }.modules
        assertEquals(
            Recurrence.Weeks(2, setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), LocalDate(2030, 1, 31)),
            saved.recurrence
        )
        assertEquals(saved.recurrence, model.uiState.value.recurrence)
    }

    @Test
    fun theRepeatOpensAsSavedAndNeverStopsIt() = runTest {
        val id = createItem(ItemModules(schedule = Schedule(monday), recurrence = Recurrence.Months(3, 7)))
        val model = loadedModel(id)

        model.editSchedule()
        val editor = model.uiState.value.scheduleDraft!!
        assertEquals(RepeatUnit.MONTHS, editor.repeat)
        assertEquals(3, editor.repeatEvery)
        model.openRepeat()
        model.pickRepeat(null)
        assertFalse(model.uiState.value.scheduleDraft!!.editingRepeat)
        model.saveSchedule()

        assertNull(items.observeItems("space-1").first().single { it.id == id }.modules.recurrence)
    }

    @Test
    fun removingTheScheduleAlsoRemovesItsRepeat() = runTest {
        val id = createItem(ItemModules(schedule = Schedule(monday), recurrence = Recurrence.Days(1)))
        val model = loadedModel(id)

        model.removeSchedule()

        val modules = items.observeItems("space-1").first().single { it.id == id }.modules
        assertNull(modules.schedule)
        assertNull(modules.recurrence)
    }

    @Test
    fun completingARecurringItemMovesItToItsNextDateAndKeepsItOpen() = runTest {
        val id = createItem(
            ItemModules(
                schedule = Schedule(monday),
                recurrence = Recurrence.Weeks(1, setOf(DayOfWeek.MONDAY))
            )
        )
        val model = loadedModel(id)

        model.complete()

        val state = model.uiState.first { it.schedule?.date == LocalDate(2030, 1, 14) }
        assertFalse(state.isDone)
        assertEquals(1, items.observeCompletions("space-1", id).first().size)
    }

    @Test
    fun aFailedRepeatSaveKeepsTheEditorAndWritesNoRepeat() = runTest {
        val id = createItem(ItemModules(schedule = Schedule(monday)))
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { error("Write failed") } }
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.editSchedule()
        model.pickRepeat(Recurrence.Days(1))
        model.saveSchedule()

        val state = model.uiState.first { it.failed }
        assertEquals(RepeatUnit.DAYS, state.scheduleDraft?.repeat)
        assertNull(items.observeItems("space-1").first().single { it.id == id }.modules.recurrence)
    }

    @Test
    fun aYearlyRepeatIsTwelveMonthsOnTheStartsDay() = runTest {
        val id = createItem(ItemModules(schedule = Schedule(monday)))
        val model = loadedModel(id)

        model.editSchedule()
        model.openCustomRepeat()
        model.selectRepeatUnit(RepeatUnit.YEARS)
        model.finishCustomRepeat()
        model.saveSchedule()

        val saved = items.observeItems("space-1").first().single { it.id == id }.modules.recurrence
        assertEquals(Recurrence.Months(12, 7), saved)
        model.editSchedule()
        val editor = model.uiState.value.scheduleDraft!!
        assertEquals(RepeatUnit.YEARS, editor.repeat)
        assertFalse(editor.isCustomRepeat)
    }

    private val ledger = InMemoryExpenseRepository(auth)
    private val charging = InMemoryItemRepository(auth, ledger, spaces)
    private val planned = Cost("ana@orbit.app", mapOf("ana@orbit.app" to 600L, "mika@orbit.app" to 400L))

    private suspend fun TestScope.costModel(modules: ItemModules): Pair<String, ItemViewModel> {
        auth.signIn("ana@orbit.app", "secret")
        val id = charging.create("space-1", NewItem("Detergent", modules = modules))
        val model = track(ItemViewModel("space-1", id, "", charging, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading && it.members.isNotEmpty() }
        return id to model
    }

    @Test
    fun completingChargesThePlannedCostOnceEvenAfterReopening() = runTest {
        val (id, model) = costModel(ItemModules(cost = planned))
        model.complete()
        model.uiState.first { it.isDone && it.costCharged }
        model.reopen()
        model.uiState.first { !it.isDone }
        model.complete()
        model.uiState.first { it.isDone }
        val expense = ledger.observeExpenses("space-1").first().single()
        assertEquals(
            listOf("Detergent", "ana@orbit.app", planned.split, id),
            listOf(expense.title, expense.paidBy, expense.split, expense.itemId)
        )
    }

    @Test
    fun eachOccurrenceOfARecurringItemIsChargedAgain() = runTest {
        val today = kotlin.time.Clock.System.todayIn(kotlinx.datetime.TimeZone.currentSystemDefault())
        val (id, model) = costModel(
            ItemModules(
                schedule = Schedule(today),
                recurrence = Recurrence.Days(1),
                cost = planned
            )
        )
        model.complete()
        model.uiState.first { it.schedule?.date != today }
        model.complete()
        model.uiState.first { (it.schedule?.date ?: today) > today.plus(1, kotlinx.datetime.DateTimeUnit.DAY) }
        assertEquals(2, ledger.observeExpenses("space-1").first().size)
        assertNull(charging.observeItems("space-1").first().single { it.id == id }.costExpenseId)
    }

    @Test
    fun theLastTickOfAListWithACostChargesIt() = runTest {
        val list = Checklist(listOf(ChecklistEntry("milk", "Milk", checked = true), ChecklistEntry("bread", "Bread")))
        val (_, model) = costModel(ItemModules(checklist = list, cost = planned))
        model.toggleChecklistEntry("bread")
        model.uiState.first { it.isDone }
        assertEquals(1, ledger.observeExpenses("space-1").first().size)
    }

    @Test
    fun aCostThatChargesSomeoneWhoLeftBlocksMarkDone() = runTest {
        val (id, model) = costModel(ItemModules(cost = planned.copy(split = mapOf("zoe" to 1000L))))
        assertTrue(model.uiState.value.costInvalid)
        assertFalse(model.uiState.value.canComplete)
        model.complete()
        assertTrue(storedStatusIn(charging, id) is ItemStatus.Open)
        assertTrue(ledger.observeExpenses("space-1").first().isEmpty())
    }

    @Test
    fun aNewItemKeepsItsPlannedCostUntilCreate() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val model = track(ItemViewModel("space-1", "", "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.planCost(encodePlannedCost(planned))
        assertEquals(planned, model.uiState.value.cost)
        assertEquals(encodePlannedCost(planned), model.uiState.value.draftCost)
        assertTrue(items.observeItems("space-1").first().isEmpty())
        model.planCost(encodePlannedCost(null))
        assertNull(model.uiState.value.cost)
        model.planCost(encodePlannedCost(planned))
        model.onTitleChange("Rent")
        model.create()
        assertEquals(planned, items.observeItems("space-1").first().single().modules.cost)
    }

    @Test
    fun aNewItemMadeFromADayOfCalendarStartsOnItAndKeepsItOnCreate() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val model = loadedModel("", date = monday.toString())

        assertEquals(Schedule(monday), model.uiState.value.schedule)
        model.onTitleChange("Dentist")
        model.create()

        assertEquals(Schedule(monday), items.observeItems("space-1").first().single().modules.schedule)
    }

    @Test
    fun aWrittenItemIgnoresTheDayOfCalendar() = runTest {
        val id = createItem()
        val model = loadedModel(id, date = monday.toString())

        assertNull(model.uiState.value.schedule)
    }

    private suspend fun storedStatusIn(repository: ItemRepository, id: String) =
        repository.observeItems("space-1").first().single { it.id == id }.status

    private val monday = LocalDate(2030, 1, 7)

    private suspend fun TestScope.loadedModel(id: String, date: String = ""): ItemViewModel {
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft(), date))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }
        return model
    }

    private fun track(viewModel: ItemViewModel): ItemViewModel = viewModel.also { viewModels.put("item", it) }

    private suspend fun createItem(modules: ItemModules = ItemModules()): String {
        auth.signIn("ana@orbit.app", "secret")
        return items.create("space-1", NewItem(title = "Test item", modules = modules))
    }

    /** Ana owns the space, which lets members neither plan nor add expenses; Mika is a plain member. */
    private val strict = FakeSpaceRepository.withMembers(
        "ana@orbit.app" to Role.OWNER, "mika@orbit.app" to Role.MEMBER,
        permissions = Permissions(plan = false, expenses = false),
    )

    private suspend fun TestScope.asMika(modules: ItemModules): Pair<String, ItemViewModel> {
        val id = createItem(modules)
        auth.signIn("mika@orbit.app", "secret")
        val model = track(ItemViewModel("space-1", id, "", items, strict, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading && it.members.isNotEmpty() }
        return id to model
    }

    @Test
    fun aMemberWhoDoesNotPlanOnlyReadsSomeoneElsesItem() = runTest {
        val (id, model) = asMika(ItemModules(assignment = Assignment.ToMembers(setOf("ana@orbit.app"))))
        val state = model.uiState.value
        assertFalse(state.canEdit)
        assertFalse(state.canComplete)
        assertFalse(state.canDelete)

        model.onTitleChange("Mine now")
        model.saveDrafts()
        model.openMemberPicker()
        model.toggleAnyone()
        model.saveAssignment()
        model.editSchedule()
        model.complete()
        val stored = items.observeItems("space-1").first().single { it.id == id }
        assertEquals("Test item", stored.title)
        assertEquals(Assignment.ToMembers(setOf("ana@orbit.app")), stored.modules.assignment)
        assertNull(model.uiState.value.scheduleDraft)
        assertTrue(stored.status is ItemStatus.Open)
    }

    @Test
    fun aMemberWhoDoesNotPlanDoesWhatIsTheirsAndTicksAndAddsToItsList() = runTest {
        val (id, model) = asMika(
            ItemModules(
                assignment = Assignment.ToMembers(setOf("mika@orbit.app")),
                checklist = Checklist(listOf(ChecklistEntry("milk", "Milk"), ChecklistEntry("bread", "Bread"))),
            ),
        )
        assertFalse(model.uiState.value.canEdit)
        assertTrue(model.uiState.value.does)

        model.toggleChecklistEntry("milk")
        model.onNewEntryChange("Eggs")
        model.addNewEntry()
        model.editChecklistEntry("bread")
        assertNull(model.uiState.value.checklistDraft.editing)

        val entries = model.uiState.first { it.entryCount == 3 }.shownEntries
        assertTrue(entries.single { it.text == "Milk" }.checked)
        assertEquals(3, items.observeItems("space-1").first().single { it.id == id }.modules.checklist?.entries?.size)
    }

    @Test
    fun aMemberWhoDoesNotPlanCompletesAnItemThatIsNoOnes() = runTest {
        val (id, model) = asMika(ItemModules())
        assertTrue(model.uiState.value.canComplete)

        model.complete()
        model.uiState.first { it.isDone }
        assertTrue(storedStatus(id) is ItemStatus.Done)
        assertTrue(model.uiState.value.canDo)
    }

    @Test
    fun aMemberWhoDoesNotPlanGivesTheirOwnItemOnlyToThemselvesAndPlansNoCost() = runTest {
        auth.signIn("mika@orbit.app", "secret")
        val model = track(ItemViewModel("space-1", "", "", items, strict, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        val state = model.uiState.first { it.members.isNotEmpty() }
        assertTrue(state.canEdit)
        assertFalse(state.assignsOthers)
        assertFalse(state.canPlanCost)
        assertEquals(listOf("mika@orbit.app"), state.pickableFaces.map { it.id })

        model.openMemberPicker()
        model.toggleAssignee("ana@orbit.app")
        model.saveAssignment()
        model.openMemberPicker()
        model.toggleAnyone()
        model.saveAssignment()
        model.openMemberPicker()
        model.toggleRotation()
        model.saveAssignment()
        assertNull(model.uiState.value.assignment)
        model.openMemberPicker()
        model.toggleAssignee("mika@orbit.app")
        model.saveAssignment()
        assertEquals(Assignment.ToMembers(setOf("mika@orbit.app")), model.uiState.value.assignment)
    }

    @Test
    fun picksATimeAndClearsIt() = runTest {
        val id = createItem(ItemModules(schedule = Schedule(LocalDate(2026, 10, 26))))
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }
        model.editSchedule()

        model.pickScheduleTime()
        assertTrue(model.uiState.value.scheduleDraft!!.pickingTime)
        assertEquals(LocalTime(9, 0), model.uiState.value.scheduleDraft!!.pickerTime)

        model.onScheduleTimePicked(7, 5)
        assertFalse(model.uiState.value.scheduleDraft!!.pickingTime)
        assertEquals(LocalTime(7, 5), model.uiState.value.scheduleDraft!!.time)

        model.clearScheduleTime()
        assertNull(model.uiState.value.scheduleDraft!!.time)
    }

    @Test
    fun aLengthGoesOnTheWheelsAndZeroTakesItOff() = runTest {
        val id = createItem(ItemModules(schedule = Schedule(LocalDate(2026, 10, 26), duration = 45.minutes)))
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }
        model.editSchedule()

        assertEquals(0, model.uiState.value.scheduleDraft?.durationHours)
        assertEquals(45, model.uiState.value.scheduleDraft?.durationMinutes)

        model.onDurationMinutesChange(0)
        model.saveSchedule()

        assertNull(items.observeItems("space-1").first().single { it.id == id }.modules.schedule?.duration)
    }

    @Test
    fun addsToAListAndClearsTheField() = runTest {
        val id = createItem(ItemModules(checklist = Checklist(emptyList())))
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }
        assertFalse(model.uiState.value.canAddEntry)

        model.onNewEntryChange("  Milk  ")
        assertTrue(model.uiState.value.canAddEntry)
        model.addNewEntry()

        assertEquals("", model.uiState.value.checklistDraft.newEntry)
        assertEquals(listOf("Milk"), model.uiState.value.shownEntries.map { it.text })
    }

    @Test
    fun aFailedAddKeepsWhatWasTyped() = runTest {
        val item = Item(
            id = "item-1",
            title = "Groceries",
            description = null,
            status = ItemStatus.Open,
            createdBy = "ana@orbit.app",
            createdAt = Instant.fromEpochMilliseconds(0),
            modules = ItemModules(checklist = Checklist(emptyList())),
        )
        val model = track(
            ItemViewModel(
                "space-1",
                "item-1",
                "",
                FailingItemRepository(items = listOf(item)),
                spaces,
                auth,
                PlanDraft()
            )
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.onNewEntryChange("Milk")
        model.addNewEntry()

        assertTrue(model.uiState.value.failed)
        assertEquals("Milk", model.uiState.value.checklistDraft.newEntry)

        model.onNewEntryChange("Milk!")
        assertFalse(model.uiState.value.failed)
    }

    @Test
    fun savingTheTitleRenamesAndDropsTheDraft() = runTest {
        val id = createItem()
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.onTitleChange("  Call the plumber ")
        assertEquals("  Call the plumber ", model.uiState.value.shownTitle)
        model.saveDrafts()

        val state = model.uiState.first { it.title == "Call the plumber" }
        assertNull(state.titleDraft)
    }

    @Test
    fun aBlankTitleGoesBackWithoutWriting() = runTest {
        val id = createItem()
        val controlled = ControlledItemRepository(items)
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        val title = model.uiState.first { !it.loading }.title

        model.onTitleChange("   ")
        model.saveDrafts()

        assertEquals(title, model.uiState.value.shownTitle)
        assertTrue(controlled.writes.isEmpty())
    }

    @Test
    fun aFailedRenameKeepsWhatWasTyped() = runTest {
        val id = createItem()
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { error("Write failed") } }
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.onTitleChange("Call the plumber")
        model.saveDrafts()

        val state = model.uiState.first { it.failed }
        assertEquals("Call the plumber", state.shownTitle)
    }

    @Test
    fun deletingMarksTheItemGone() = runTest {
        val id = createItem()
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { it.canDelete }

        model.openDelete()
        assertTrue(model.uiState.value.confirmingDelete)
        model.deleteItem()

        assertTrue(model.uiState.first { it.deleted }.deleted)
    }

    @Test
    fun dismissingDeleteKeepsTheItem() = runTest {
        val id = createItem()
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { it.canDelete }

        model.openDelete()
        model.dismissDelete()

        assertFalse(model.uiState.value.confirmingDelete)
    }

    @Test
    fun aFailedDeleteKeepsTheSheetOpen() = runTest {
        val id = createItem()
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { error("Write failed") } }
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { it.canDelete }

        model.openDelete()
        model.deleteItem()

        val state = model.uiState.first { it.failed }
        assertTrue(state.confirmingDelete)
        assertFalse(state.deleted)
    }

    @Test
    fun aNewItemHasNothingToDeleteYet() {
        val owner = Member("ana", "Ana", null, Role.OWNER)
        val state = ItemUiState(loading = false, isNew = true, currentUserId = "ana", members = listOf(owner))

        assertFalse(state.canDelete)
        assertTrue(state.copy(isNew = false).canDelete)
    }

    @Test
    fun onlyTheCreatorOrAManagerCanDelete() {
        val member = Member("mika", "Mika", null, Role.MEMBER)
        val admin = Member("rui", "Rui", null, Role.ADMIN)
        val state = ItemUiState(loading = false, createdBy = "ana", members = listOf(member, admin))

        assertTrue(state.copy(currentUserId = "ana").canDelete)
        assertTrue(state.copy(currentUserId = "rui").canDelete)
        assertFalse(state.copy(currentUserId = "mika").canDelete)
        assertFalse(state.canDelete)
    }

    @Test
    fun theHeaderShowsWhoHasTheItem() {
        val members = listOf(Member("ana", "Ana", null, Role.OWNER), Member("mika", "Mika", null, Role.MEMBER))
        val state = ItemUiState(loading = false, members = members)

        assertTrue(state.assigneeFaces.isEmpty())
        assertEquals(2, state.copy(modules = ItemModules(assignment = Assignment.Anyone)).assigneeFaces.size)
        assertEquals(
            listOf("mika"),
            state.copy(modules = ItemModules(assignment = Assignment.ToMembers(setOf("mika")))).assigneeFaces.map { it.id })
    }

    @Test
    fun theFirstReminderMomentAsksForNotificationsAndTheLastTakesItOff() = runTest {
        val id = createItem(ItemModules(schedule = Schedule(LocalDate(2026, 10, 26))))
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { it.schedule != null }

        model.openReminder()
        assertTrue(model.uiState.value.editingReminder)
        model.addReminderOffset(10.minutes)
        model.saveReminder()
        assertTrue(model.uiState.first { it.reminder != null }.askNotifications)

        model.openReminder()
        model.removeReminderOffset(10.minutes)
        model.saveReminder()
        assertNull(model.uiState.first { it.reminder == null }.reminder)
    }

    @Test
    fun aReminderNeedsASchedule() = runTest {
        val id = createItem()
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.openReminder()

        assertFalse(model.uiState.value.showsReminder)
        assertFalse(model.uiState.value.editingReminder)
        assertNull(model.uiState.value.scheduleDraft)
    }

    @Test
    fun aFailedReminderKeepsTheSheetOpen() = runTest {
        val id = createItem(ItemModules(schedule = Schedule(LocalDate(2026, 10, 26))))
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { error("Write failed") } }
        val model = track(ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { it.schedule != null }

        model.openReminder()
        model.addReminderOffset(Duration.ZERO)
        model.saveReminder()

        val state = model.uiState.first { it.failed }
        assertTrue(state.editingReminder)
    }

    @Test
    fun anItemWithoutAScheduleEditsOneFromToday() = runTest {
        val id = createItem()
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading }

        model.editSchedule()
        assertTrue(model.uiState.value.scheduleDraft != null)
        model.saveSchedule()

        assertTrue(model.uiState.first { it.schedule != null }.scheduleDraft == null)
    }

    @Test
    fun removingTheScheduleClosesItsSheet() = runTest {
        val id = createItem(ItemModules(schedule = Schedule(LocalDate(2026, 10, 26))))
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { it.schedule != null }

        model.editSchedule()
        model.removeSchedule()

        val state = model.uiState.first { it.schedule == null }
        assertNull(state.scheduleDraft)
    }

    private suspend fun storedStatus(id: String) = items.observeItems("space-1").first().single { it.id == id }.status

    private fun TestScope.listModel(vararg entries: ChecklistEntry): Pair<String, ItemViewModel> {
        val id = runBlocking {
            items.create(
                "space-1",
                NewItem("Groceries", modules = ItemModules(checklist = Checklist(entries.toList())))
            )
        }
        val model = track(ItemViewModel("space-1", id, "", items, spaces, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        return id to model
    }

    @Test
    fun tickingTheLastEntryCompletesTheItemAndUntickingOneOpensIt() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val (id, model) = listModel(ChecklistEntry("milk", "Milk", checked = true), ChecklistEntry("bread", "Bread"))
        model.uiState.first { it.hasEntries }

        model.toggleChecklistEntry("bread")
        model.uiState.first { it.isDone }
        assertTrue(storedStatus(id) is ItemStatus.Done)

        model.toggleChecklistEntry("milk")
        model.uiState.first { !it.isDone }
        assertTrue(storedStatus(id) is ItemStatus.Open)
    }

    @Test
    fun addingToAFinishedListOpensItAgain() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val (id, model) = listModel(ChecklistEntry("milk", "Milk", checked = true))
        model.uiState.first { it.hasEntries }
        items.complete("space-1", id, null)
        model.uiState.first { it.isDone }

        model.onNewEntryChange("Eggs")
        model.addNewEntry()

        model.uiState.first { !it.isDone }
        assertEquals(2, model.uiState.value.entryCount)
    }

    @Test
    fun removingTheOnlyEntryLeftOpenFinishesTheList() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val (_, model) = listModel(ChecklistEntry("milk", "Milk", checked = true), ChecklistEntry("bread", "Bread"))
        model.uiState.first { it.hasEntries }

        model.editChecklistEntry("bread")
        model.removeChecklistEntry()

        model.uiState.first { it.isDone }
        assertEquals(1, model.uiState.value.entryCount)
    }

    private suspend fun TestScope.rotationModel(
        modules: ItemModules = ItemModules(),
        repository: ItemRepository = items,
        space: SpaceRepository = spaces,
    ): Pair<ItemViewModel, String> {
        val id = createItem(modules)
        val model = track(ItemViewModel("space-1", id, "", repository, space, auth, PlanDraft()))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        return model to id
    }

    private suspend fun assignmentOf(id: String) =
        items.observeItems("space-1").first().first { it.id == id }.modules.assignment

    @Test
    fun takingTurnsStartsOnEveryoneWithTheFirstMemberHavingTheTurn() = runTest {
        val (model, id) = rotationModel()

        model.openMemberPicker()
        model.toggleRotation()
        model.saveAssignment()

        assertEquals(Assignment.Rotation(listOf("ana@orbit.app", "mika@orbit.app"), "ana@orbit.app"), assignmentOf(id))
        assertNotNull(model.uiState.value.rotation)
    }

    @Test
    fun takingTurnsKeepsTheMemberWhoHasItAtTheFront() = runTest {
        val (model, id) = rotationModel(ItemModules(assignment = Assignment.ToMembers(setOf("mika@orbit.app"))))

        model.openMemberPicker()
        model.toggleRotation()
        model.saveAssignment()

        assertEquals(Assignment.Rotation(listOf("mika@orbit.app", "ana@orbit.app"), "mika@orbit.app"), assignmentOf(id))
    }

    @Test
    fun stoppingTheTurnsLeavesTheItemWithWhoseTurnItWas() = runTest {
        val order = listOf("ana@orbit.app", "mika@orbit.app")
        val (model, id) = rotationModel(ItemModules(assignment = Assignment.Rotation(order, "mika@orbit.app")))

        model.openMemberPicker()
        model.toggleRotation()
        model.saveAssignment()

        assertEquals(Assignment.ToMembers(setOf("mika@orbit.app")), assignmentOf(id))
        assertNull(model.uiState.value.rotation)
    }

    @Test
    fun aSpaceOfOneMemberCannotTakeTurns() = runTest {
        val alone = FakeSpaceRepository.withMembers("ana@orbit.app" to Role.OWNER)
        val (model, id) = rotationModel(space = alone)

        model.openMemberPicker()
        model.toggleRotation()
        model.saveAssignment()

        assertNull(assignmentOf(id))
    }

    @Test
    fun theTurnGoesToWhoeverIsTappedAndOnlyToAMemberOfTheOrder() = runTest {
        val order = listOf("ana@orbit.app", "mika@orbit.app")
        val (model, id) = rotationModel(ItemModules(assignment = Assignment.Rotation(order, "ana@orbit.app")))

        model.openMemberPicker()
        model.giveTurn("mika@orbit.app")
        model.saveAssignment()
        assertEquals(Assignment.Rotation(order, "mika@orbit.app"), assignmentOf(id))

        model.openMemberPicker()
        model.giveTurn("zoe@orbit.app")
        model.saveAssignment()
        assertEquals(Assignment.Rotation(order, "mika@orbit.app"), assignmentOf(id))
    }

    @Test
    fun aMemberMovesEarlierOrLaterInTheOrderButNotPastItsEnds() = runTest {
        val team = FakeSpaceRepository.withMembers(
            "ana@orbit.app" to Role.OWNER,
            "mika@orbit.app" to Role.MEMBER,
            "cy@orbit.app" to Role.MEMBER
        )
        val order = listOf("ana@orbit.app", "mika@orbit.app", "cy@orbit.app")
        val (model, id) = rotationModel(
            ItemModules(assignment = Assignment.Rotation(order, "ana@orbit.app")),
            space = team
        )

        model.openMemberPicker()
        model.moveInRotation("cy@orbit.app", later = false)
        model.saveAssignment()
        assertEquals(
            listOf("ana@orbit.app", "cy@orbit.app", "mika@orbit.app"),
            (assignmentOf(id) as Assignment.Rotation).order
        )

        model.openMemberPicker()
        model.moveInRotation("ana@orbit.app", later = false)
        model.saveAssignment()
        model.openMemberPicker()
        model.moveInRotation("mika@orbit.app", later = true)
        model.saveAssignment()
        assertEquals(
            listOf("ana@orbit.app", "cy@orbit.app", "mika@orbit.app"),
            (assignmentOf(id) as Assignment.Rotation).order
        )

        model.openMemberPicker()
        model.moveInRotation("ana@orbit.app", later = true)
        model.saveAssignment()
        assertEquals(
            listOf("cy@orbit.app", "ana@orbit.app", "mika@orbit.app"),
            (assignmentOf(id) as Assignment.Rotation).order
        )
        assertEquals("ana@orbit.app", (assignmentOf(id) as Assignment.Rotation).current)
    }

    @Test
    fun aMemberTheOrderDoesNotHaveIsAddedAtTheEnd() = runTest {
        val team = FakeSpaceRepository.withMembers(
            "ana@orbit.app" to Role.OWNER,
            "mika@orbit.app" to Role.MEMBER,
            "cy@orbit.app" to Role.MEMBER
        )
        val order = listOf("ana@orbit.app", "mika@orbit.app")
        val (model, id) = rotationModel(
            ItemModules(assignment = Assignment.Rotation(order, "ana@orbit.app")),
            space = team
        )
        model.openMemberPicker()
        assertEquals(listOf("cy@orbit.app"), model.uiState.value.pickingOutsideRotationFaces.map { it.id })
        model.toggleAssignee("cy@orbit.app")
        assertTrue(model.uiState.value.pickingOutsideRotationFaces.isEmpty())
        model.saveAssignment()

        assertEquals(order + "cy@orbit.app", (assignmentOf(id) as Assignment.Rotation).order)
    }

    @Test
    fun aFailedChangeOfTheRotationIsSaidAndLeavesTheOrderAsItWas() = runTest {
        val order = listOf("ana@orbit.app", "mika@orbit.app")
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { error("Write denied") } }
        val (model, id) = rotationModel(
            ItemModules(assignment = Assignment.Rotation(order, "ana@orbit.app")),
            controlled
        )

        model.openMemberPicker()
        model.moveInRotation("mika@orbit.app", later = false)
        model.saveAssignment()
        assertTrue(model.uiState.value.failed)

        model.openMemberPicker()
        model.giveTurn("mika@orbit.app")
        model.saveAssignment()
        assertTrue(model.uiState.value.failed)
        assertEquals(Assignment.Rotation(order, "ana@orbit.app"), assignmentOf(id))
    }
}
