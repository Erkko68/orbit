package com.orbit.app.feature.planreview

import com.orbit.app.core.PlanDraft
import com.orbit.app.domain.model.AdjustedProposal
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Plan
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Space
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.domain.usecase.PlanWarning
import com.orbit.app.feature.item.ItemViewModel
import com.orbit.app.feature.item.schedule.ScheduleDate
import com.orbit.app.testing.ControlledItemRepository
import com.orbit.app.testing.FakeSpaceRepository
import com.orbit.app.testing.FlakySpaceRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemoryPlanRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.ScriptedAssistantRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PlanSanityViewModelTest {
    private val auth = InMemoryAuthRepository()
    private val items = InMemoryItemRepository(auth)
    private val members = listOf("ana", "ben").map {
        Member(it, it, null, Role.OWNER, LocalDate(2026, 12, 7), LocalDate(2026, 12, 13))
    }
    private val spaces = FakeSpaceRepository(Space("space-1", "Flat", 0, listOf("ana", "ben")), members)
    private val plan = PlanDraft().apply { propose(Plan(null, listOf(NewItem("Bins"), NewItem("Bins")))) }
    private val assistant = ScriptedAssistantRepository(emptyList())
    private fun TestScope.board(
        repository: ItemRepository = items,
        spaces: SpaceRepository = this@PlanSanityViewModelTest.spaces,
        spaceId: String = "space-1",
    ) = PlanReviewViewModel(
        spaceId, plan, InMemoryPlanRepository(InMemorySpaceRepository(auth), items), assistant,
        spaces, auth, repository
    ).also { model ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun warningDoesNotBlockConfirmationAndNothingIsSavedBeforeIt() = runTest {
        auth.signIn("ana", "password")
        val model = board()
        assertEquals(listOf(PlanWarning.Duplicate), model.uiState.value.proposals.first().warnings)
        assertTrue(items.observeItems("space-1").first().isEmpty())
        model.acceptAll()
        assertTrue(model.uiState.value.canConfirm)
        model.openConfirm()
        model.confirm()
        assertEquals("space-1", model.uiState.value.savedSpaceId)
    }

    @Test
    fun warningsRecomputeAfterEditRemoveAndAssistantAdjustment() = runTest {
        val model = board()
        plan.update { it.edit("proposal-0", NewItem("Dinner")) }
        assertTrue(model.uiState.value.proposals.all { it.warnings.isEmpty() })
        plan.update { it.adjust(listOf(AdjustedProposal("proposal-0", NewItem("Bins")))) }
        // The removed proposal stays on the board but does not contribute to any check.
        assertTrue(model.uiState.value.proposals.all { it.warnings.isEmpty() })
        model.toggleAccepted("proposal-1")
        assertTrue(model.uiState.value.proposals.all { PlanWarning.Duplicate in it.warnings })
        plan.update { it.remove("proposal-1") }
        assertTrue(model.uiState.value.proposals.single().warnings.isEmpty())
    }

    @Test
    fun failedItemChecksAreVisibleAndRetryWorksWithoutLosingAcceptance() = runTest {
        val controlled = ControlledItemRepository(items).apply {
            beforeRead = { if (readAttempts == 1) error("unavailable") }
        }
        val model = board(controlled)
        assertTrue(model.uiState.value.checksFailed)
        model.acceptAll()
        assertTrue(model.uiState.value.canConfirm)
        model.retryChecks()
        assertFalse(model.uiState.value.checksFailed)
        assertEquals(2, model.uiState.value.acceptedCount)
        assertEquals(listOf(PlanWarning.Duplicate), model.uiState.value.proposals.first().warnings)
    }

    @Test
    fun failedMemberChecksAreVisibleAndRetryWorks() = runTest {
        val model = board(spaces = FlakySpaceRepository(memberFailures = 1))
        assertTrue(model.uiState.value.checksFailed)
        model.retryChecks()
        assertFalse(model.uiState.value.checksFailed)
        assertFalse(model.uiState.value.checksLoading)
    }

    @Test
    fun newSpaceNeverReadsItemsFromAnEmptySpaceId() = runTest {
        auth.signIn("ana", "password")
        val controlled = ControlledItemRepository(items).apply { beforeRead = { error("must not read") } }
        val model = board(controlled, spaceId = "")
        assertEquals(0, controlled.readAttempts)
        assertFalse(model.uiState.value.checksFailed)
    }

    @Test
    fun manualFormReactsToScheduleChangesWithoutBlockingCreation() = runTest {
        auth.signIn("ana", "password")
        val model = ItemViewModel("space-1", "", "", items, spaces, auth, PlanDraft())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.onTitleChange("Bins")
        model.editSchedule()
        model.pickScheduleDate(ScheduleDate.START)
        model.onScheduleDatePicked(LocalDate(2026, 12, 7))
        model.saveSchedule()
        model.openMemberPicker()
        model.toggleRotation()
        assertEquals(listOf(PlanWarning.NobodyAvailable), model.uiState.value.editorPlanningWarnings)
        assertTrue(model.uiState.value.canSaveAssignment)
        model.saveAssignment()
        assertEquals(listOf(PlanWarning.NobodyAvailable), model.uiState.value.planningWarnings)
        assertTrue(model.uiState.value.canCreate)
        model.editSchedule()
        model.pickScheduleDate(ScheduleDate.START)
        model.onScheduleDatePicked(LocalDate(2026, 12, 14))
        assertTrue(model.uiState.value.editorPlanningWarnings.isEmpty())
        assertEquals(listOf(PlanWarning.NobodyAvailable), model.uiState.value.planningWarnings)
        model.saveSchedule()
        assertTrue(model.uiState.value.planningWarnings.isEmpty())
    }
}
