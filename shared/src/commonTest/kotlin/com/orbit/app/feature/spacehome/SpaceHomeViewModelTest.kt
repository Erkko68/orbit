package com.orbit.app.feature.spacehome

import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Role
import com.orbit.app.testing.FakeConnectivity
import com.orbit.app.testing.FakeReceiptTextRecognizer
import com.orbit.app.testing.FlakySpaceRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryLastSpaceRepository
import com.orbit.app.testing.InMemorySpaceRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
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
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.assistant_not_allowed
import orbit.shared.generated.resources.assistant_off
import orbit.shared.generated.resources.assistant_offline

/** The in-memory user's id is their email. */
private const val ANA = "ana@orbit.app"

@OptIn(ExperimentalCoroutinesApi::class)
class SpaceHomeViewModelTest {
    private val auth = InMemoryAuthRepository()
    private val spaces = InMemorySpaceRepository(auth)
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

        val state = SpaceHomeViewModel(id, spaces, lastSpace, auth, connectivity, receipts).uiState.first { it.name.isNotEmpty() }

        assertEquals("Flat 4B", state.name)
        assertEquals("AL", state.userInitials)
    }

    @Test
    fun opensOnTasksInTheMiddleAndSwitchesDestination() = runTest {
        val viewModel = collected(SpaceHomeViewModel("space-1", spaces, lastSpace, auth, connectivity, receipts))
        assertEquals(SpaceHomeTab.TASKS, viewModel.uiState.value.tab)
        assertEquals(1, SpaceHomeTab.TASKS.ordinal)

        viewModel.selectTab(SpaceHomeTab.EXPENSES)

        assertEquals(SpaceHomeTab.EXPENSES, viewModel.uiState.value.tab)
    }

    @Test
    fun theAssistantOpensOnlyWithAConnectionAndTheAccountSwitchOn() = runTest {
        auth.signIn(ANA, "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        val viewModel = collected(SpaceHomeViewModel(id, spaces, lastSpace, auth, connectivity, receipts))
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
    fun onlyWhoPlansForEveryoneHasTheAssistant() = runTest {
        auth.signIn(ANA, "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        spaces.addMember(id, Member("cy@orbit.app", "Cy", photoUrl = null, role = Role.MEMBER))
        val viewModel = collected(SpaceHomeViewModel(id, spaces, lastSpace, auth, connectivity, receipts))

        spaces.setPermissions(id, Permissions(plan = false, expenses = false))
        assertNull(viewModel.uiState.value.assistantUnavailable)
        assertTrue(viewModel.uiState.value.offersScan)

        auth.signIn("cy@orbit.app", "secret")
        assertEquals(Res.string.assistant_not_allowed, viewModel.uiState.value.assistantUnavailable)
        assertFalse(viewModel.uiState.value.offersScan)
    }

    @Test
    fun tidyUpOpensAndCloses() = runTest {
        val viewModel = collected(SpaceHomeViewModel("space-1", spaces, lastSpace, auth, connectivity, receipts))

        viewModel.openTidyUp()
        assertTrue(viewModel.uiState.value.tidyUpOpen)

        viewModel.closeTidyUp()
        assertFalse(viewModel.uiState.value.tidyUpOpen)
    }

    @Test
    fun expensesOfferTheReceiptOnlyWhereThePhoneCanReadOne() = runTest {
        auth.signIn(ANA, "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        val reads = collected(SpaceHomeViewModel(id, spaces, lastSpace, auth, connectivity, receipts))
        val cannot = collected(
            SpaceHomeViewModel(id, spaces, lastSpace, auth, connectivity, FakeReceiptTextRecognizer(available = false)),
        )

        assertTrue(reads.uiState.value.offersScan)
        assertFalse(cannot.uiState.value.offersScan)
        assertTrue(cannot.uiState.value.may.expenses)
    }

    @Test
    fun followsTheConnectionAndFallsBackOnlineOnFailure() = runTest {
        connectivity.setOnline(false)
        val viewModel = collected(SpaceHomeViewModel("space-1", spaces, lastSpace, auth, connectivity, receipts))
        assertFalse(viewModel.uiState.value.online)

        connectivity.setOnline(true)
        assertTrue(viewModel.uiState.value.online)

        val broken = collected(
            SpaceHomeViewModel("space-1", spaces, lastSpace, auth, { flow { error("Broken") } }, receipts),
        )
        assertTrue(broken.uiState.value.online)
    }

    @Test
    fun hasNoNameForASpaceItCannotSee() = runTest {
        val viewModel = SpaceHomeViewModel("missing", spaces, lastSpace, auth, connectivity, receipts)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        assertEquals("", viewModel.uiState.value.name)
    }

    @Test
    fun remembersTheSpaceItOpensAsTheLastOne() {
        SpaceHomeViewModel("space-1", spaces, lastSpace, auth, connectivity, receipts)
        assertEquals("space-1", lastSpace.lastSpaceId())

        SpaceHomeViewModel("space-2", spaces, lastSpace, auth, connectivity, receipts)
        assertEquals("space-2", lastSpace.lastSpaceId())
    }

    private fun TestScope.collected(viewModel: SpaceHomeViewModel) = viewModel.also {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { it.uiState.collect {} }
    }

    @Test
    fun leavesTheHeaderEmptyWhenItsReadsFail() = runTest {
        val spaces = FlakySpaceRepository(spaceFailures = 1, memberFailures = 1)
        val viewModel = SpaceHomeViewModel("space-1", spaces, lastSpace, auth, connectivity, receipts)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        val state = viewModel.uiState.value
        assertEquals("", state.name)
    }

}
