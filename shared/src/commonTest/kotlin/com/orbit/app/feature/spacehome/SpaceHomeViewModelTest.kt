package com.orbit.app.feature.spacehome

import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Schedule
import com.orbit.app.testing.ControlledItemRepository
import com.orbit.app.testing.FakeConnectivity
import com.orbit.app.testing.FakeReceiptTextRecognizer
import com.orbit.app.testing.FlakySpaceRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemoryLastSpaceRepository
import com.orbit.app.testing.InMemorySpaceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.assistant_off
import orbit.shared.generated.resources.assistant_offline
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

/** The in-memory user's id is their email. */
private const val ANA = "ana@orbit.app"

@OptIn(ExperimentalCoroutinesApi::class)
class SpaceHomeViewModelTest {
    private val auth = InMemoryAuthRepository()
    private val spaces = InMemorySpaceRepository(auth)
    private val items = InMemoryItemRepository(auth)
    private val lastSpace = InMemoryLastSpaceRepository()
    private val connectivity = FakeConnectivity()
    private val receipts = FakeReceiptTextRecognizer()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun showsTheSpaceAndTheUsersAvatar() = runTest {
        auth.register("ana@orbit.app", "secret", displayName = "Ana López")
        val id = spaces.createSpace("Flat 4B", accent = 2)

        val state = SpaceHomeViewModel(id, spaces, items, lastSpace, auth, connectivity, receipts).uiState.first { it.name.isNotEmpty() }

        assertEquals("Flat 4B", state.name)
        assertEquals("AL", state.userInitials)
    }

    private suspend fun dueItem(title: String, userId: String, due: LocalDate, spaceId: String) = items.create(
        spaceId,
        NewItem(
            title,
            modules = ItemModules(assignment = Assignment.ToMembers(setOf(userId)), schedule = Schedule(due)),
        ),
    )

    @Test
    fun aSpaceWithoutItemsSaysSo() = runTest {
        auth.register("ana@orbit.app", "secret", displayName = "Ana López")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        val viewModel = collected(SpaceHomeViewModel(id, spaces, items, lastSpace, auth, connectivity, receipts))

        assertEquals(SpaceHeadline.Empty, viewModel.uiState.value.headline)
    }

    @Test
    fun countsWhatIsDueForTheUserTodayOrOverdue() = runTest {
        auth.register("ana@orbit.app", "secret", displayName = "Ana López")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        dueItem("Today", ANA, today, id)
        dueItem("Overdue", ANA, today.minus(1, DateTimeUnit.DAY), id)
        dueItem("Tomorrow", ANA, today.plus(1, DateTimeUnit.DAY), id)
        dueItem("Not mine", "ben", today, id)
        val viewModel = collected(SpaceHomeViewModel(id, spaces, items, lastSpace, auth, connectivity, receipts))

        assertEquals(SpaceHeadline.Due(2), viewModel.uiState.value.headline)
    }

    @Test
    fun allClearOnceNothingIsDue() = runTest {
        auth.register("ana@orbit.app", "secret", displayName = "Ana López")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        val item = dueItem("Today", ANA, today, id)
        val viewModel = collected(SpaceHomeViewModel(id, spaces, items, lastSpace, auth, connectivity, receipts))

        items.complete(id, item, null)

        assertEquals(SpaceHeadline.AllClear, viewModel.uiState.value.headline)
    }

    @Test
    fun opensOnCalendarAndSwitchesDestination() = runTest {
        val viewModel = SpaceHomeViewModel("space-1", spaces, items, lastSpace, auth, connectivity, receipts)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        assertEquals(SpaceHomeTab.CALENDAR, viewModel.uiState.value.tab)

        viewModel.selectTab(SpaceHomeTab.EXPENSES)

        assertEquals(SpaceHomeTab.EXPENSES, viewModel.uiState.value.tab)
        assertFalse(viewModel.uiState.value.canAddItem)

        viewModel.selectTab(SpaceHomeTab.CALENDAR)
        assertTrue(viewModel.uiState.value.canAddItem)
    }

    @Test
    fun theAssistantOpensOnlyWithAConnectionAndTheAccountSwitchOn() = runTest {
        auth.signIn(ANA, "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        val viewModel = collected(SpaceHomeViewModel(id, spaces, items, lastSpace, auth, connectivity, receipts))
        assertNull(viewModel.uiState.value.assistantUnavailable)

        auth.setAssistantEnabled(false)
        assertFalse(viewModel.uiState.value.assistantEnabled)
        assertEquals(Res.string.assistant_off, viewModel.uiState.value.assistantUnavailable)

        // Without a connection that is what to fix first.
        connectivity.setOnline(false)
        assertEquals(Res.string.assistant_offline, viewModel.uiState.value.assistantUnavailable)

        connectivity.setOnline(true)
        auth.setAssistantEnabled(true)
        assertNull(viewModel.uiState.value.assistantUnavailable)
    }

    @Test
    fun aMemberWhoDoesNotPlanAddsByHandAndOnlyWhatTheSpaceAllows() = runTest {
        auth.signIn(ANA, "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        spaces.addMember(id, Member("cy@orbit.app", "Cy", photoUrl = null, role = Role.MEMBER))
        val viewModel = collected(SpaceHomeViewModel(id, spaces, items, lastSpace, auth, connectivity, receipts))
        assertTrue(viewModel.uiState.value.offersAssistant)

        spaces.setPermissions(id, Permissions(plan = false, expenses = false))
        assertTrue(viewModel.uiState.value.offersAssistant)
        auth.signIn("cy@orbit.app", "secret")
        assertFalse(viewModel.uiState.value.offersAssistant)
        assertTrue(viewModel.uiState.value.canAddItem)
        viewModel.selectTab(SpaceHomeTab.EXPENSES)
        assertFalse(viewModel.uiState.value.canAddExpense)

        auth.signIn(ANA, "secret")
        assertTrue(viewModel.uiState.value.canAddExpense)
    }

    @Test
    fun tidyUpTakesThePlaceOfQuickAdd() = runTest {
        val viewModel = collected(SpaceHomeViewModel("space-1", spaces, items, lastSpace, auth, connectivity, receipts))
        viewModel.openQuickAdd()

        viewModel.openTidyUp()
        assertTrue(viewModel.uiState.value.tidyUpOpen)
        assertFalse(viewModel.uiState.value.quickAddOpen)

        viewModel.closeTidyUp()
        assertFalse(viewModel.uiState.value.tidyUpOpen)
    }

    @Test
    fun quickAddOpensAndCloses() = runTest {
        val viewModel = collected(SpaceHomeViewModel("space-1", spaces, items, lastSpace, auth, connectivity, receipts))
        assertFalse(viewModel.uiState.value.quickAddOpen)

        viewModel.openQuickAdd()
        assertTrue(viewModel.uiState.value.quickAddOpen)

        viewModel.closeQuickAdd()
        assertFalse(viewModel.uiState.value.quickAddOpen)
    }

    @Test
    fun theAssistantTurnedOffInTheAccountLeavesOnlyTheManualWay() = runTest {
        auth.signIn(ANA, "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        val viewModel = collected(SpaceHomeViewModel(id, spaces, items, lastSpace, auth, connectivity, receipts))
        assertTrue(viewModel.uiState.value.offersAssistant)

        auth.setAssistantEnabled(false)
        assertFalse(viewModel.uiState.value.offersAssistant)
        assertTrue(viewModel.uiState.value.canAddItem)
    }

    @Test
    fun expensesOfferTheReceiptOnlyWhereThePhoneCanReadOne() = runTest {
        auth.signIn(ANA, "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        val reads = collected(SpaceHomeViewModel(id, spaces, items, lastSpace, auth, connectivity, receipts))
        val cannot = collected(
            SpaceHomeViewModel(id, spaces, items, lastSpace, auth, connectivity, FakeReceiptTextRecognizer(available = false)),
        )
        assertFalse(reads.uiState.value.offersScan)

        reads.selectTab(SpaceHomeTab.EXPENSES)
        cannot.selectTab(SpaceHomeTab.EXPENSES)
        assertTrue(reads.uiState.value.offersScan)
        assertFalse(cannot.uiState.value.offersScan)
        assertTrue(cannot.uiState.value.canAddExpense)
    }

    @Test
    fun followsTheConnectionAndFallsBackOnlineOnFailure() = runTest {
        connectivity.setOnline(false)
        val viewModel = collected(SpaceHomeViewModel("space-1", spaces, items, lastSpace, auth, connectivity, receipts))
        assertFalse(viewModel.uiState.value.online)

        connectivity.setOnline(true)
        assertTrue(viewModel.uiState.value.online)

        val broken = collected(
            SpaceHomeViewModel("space-1", spaces, items, lastSpace, auth, { flow { error("Broken") } }, receipts),
        )
        assertTrue(broken.uiState.value.online)
    }

    @Test
    fun hasNoNameForASpaceItCannotSee() = runTest {
        val viewModel = SpaceHomeViewModel("missing", spaces, items, lastSpace, auth, connectivity, receipts)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        assertEquals("", viewModel.uiState.value.name)
    }

    @Test
    fun remembersTheSpaceItOpensAsTheLastOne() {
        SpaceHomeViewModel("space-1", spaces, items, lastSpace, auth, connectivity, receipts)
        assertEquals("space-1", lastSpace.lastSpaceId())

        SpaceHomeViewModel("space-2", spaces, items, lastSpace, auth, connectivity, receipts)
        assertEquals("space-2", lastSpace.lastSpaceId())
    }

    private fun TestScope.collected(viewModel: SpaceHomeViewModel) = viewModel.also {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { it.uiState.collect {} }
    }

    @Test
    fun leavesTheHeaderEmptyWhenItsReadsFail() = runTest {
        val failingItems = ControlledItemRepository(items).apply { beforeRead = { error("Could not reach the server") } }
        val spaces = FlakySpaceRepository(spaceFailures = 1, memberFailures = 1)
        val viewModel = SpaceHomeViewModel("space-1", spaces, failingItems, lastSpace, auth, connectivity, receipts)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        val state = viewModel.uiState.value
        assertEquals("", state.name)
        assertNull(state.headline)
    }

    @Test
    fun aNewItemStartsOnTheDayPickedInCalendarAndOnNoneElsewhere() = runTest {
        val viewModel = collected(SpaceHomeViewModel("space-1", spaces, items, lastSpace, auth, connectivity, receipts))
        val day = LocalDate(2026, 12, 9)
        assertNull(viewModel.uiState.value.newItemDay)

        viewModel.pickDay(day)
        assertEquals(day, viewModel.uiState.value.newItemDay)

        viewModel.selectTab(SpaceHomeTab.TASKS)
        assertNull(viewModel.uiState.value.newItemDay)

        viewModel.selectTab(SpaceHomeTab.CALENDAR)
        assertEquals(day, viewModel.uiState.value.newItemDay)

        viewModel.pickDay(null)
        assertNull(viewModel.uiState.value.newItemDay)
    }
}
