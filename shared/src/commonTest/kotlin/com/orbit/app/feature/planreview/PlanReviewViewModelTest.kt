package com.orbit.app.feature.planreview

import com.orbit.app.core.PlanDraft
import com.orbit.app.domain.model.AdjustedProposal
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.AssistantException
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Plan
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.PlanReview
import com.orbit.app.domain.model.ProposalChange
import com.orbit.app.domain.repository.AssistantRepository
import com.orbit.app.domain.model.InterviewAnswer
import com.orbit.app.domain.model.InterviewStep
import com.orbit.app.domain.model.Proposal
import com.orbit.app.domain.model.SpaceProposal
import com.orbit.app.domain.repository.PlanRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.testing.FakeSpaceRepository
import com.orbit.app.testing.FlakySpaceRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemoryPlanRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.ScriptedAssistantRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PlanReviewViewModelTest {
    private val auth = InMemoryAuthRepository()
    private val bins = NewItem("Bins", modules = ItemModules(assignment = Assignment.ToMembers(setOf("ben"))))
    private val groceries = NewItem("Groceries", description = "Milk\nBread")
    private val savedSpaces = InMemorySpaceRepository(auth)
    private val savedItems = InMemoryItemRepository(auth)
    private var assistant = ScriptedAssistantRepository(emptyList())

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.board(
        plan: PlanDraft,
        spaceId: String = "space-1",
        spaces: SpaceRepository = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "ben" to Role.MEMBER),
        plans: PlanRepository = InMemoryPlanRepository(savedSpaces, savedItems),
    ) = PlanReviewViewModel(spaceId, plan, plans, assistant, spaces, auth, savedItems).also { viewModel ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
    }

    private fun draft(space: SpaceProposal? = null) =
        PlanDraft().apply { propose(Plan(space, listOf(bins, groceries))) }

    @Test
    fun showsEachProposalAsItsTasksRowInTheSpace() = runTest {
        val state = board(draft()).uiState.value

        assertFalse(state.missing)
        assertEquals("Flat 4B", state.spaceName)
        assertEquals(listOf("Bins", "Groceries"), state.proposals.map { it.item.title })
        assertEquals(listOf("ben"), state.proposals[0].item.faces.map { it.id })
        assertEquals("Milk", state.proposals[1].item.summary)
        assertEquals(0, state.acceptedCount)
        assertTrue(state.canAcceptAll)
    }

    @Test
    fun theCheckAcceptsAProposalAndTakesItBack() = runTest {
        val plan = draft()
        val viewModel = board(plan)

        viewModel.toggleAccepted("proposal-0")
        assertEquals(listOf(true, false), viewModel.uiState.value.proposals.map { it.accepted })
        assertEquals(listOf("proposal-0"), plan.review.value?.accepted?.map { it.id })

        viewModel.toggleAccepted("proposal-0")
        assertEquals(0, viewModel.uiState.value.acceptedCount)
    }

    @Test
    fun acceptAllAcceptsTheRest() = runTest {
        val viewModel = board(draft())
        viewModel.toggleAccepted("proposal-1")

        viewModel.acceptAll()

        assertEquals(2, viewModel.uiState.value.acceptedCount)
        assertFalse(viewModel.uiState.value.canAcceptAll)
    }

    @Test
    fun aNewSpaceShowsItsProposedNameWithTheUserAsItsOnlyMember() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val state = board(draft(SpaceProposal("New flat", accent = 2)), spaceId = "").uiState.value

        assertEquals("New flat", state.spaceName)
        assertEquals(2, state.proposals.size)
        // Ben is not in a space that does not exist yet.
        assertTrue(state.proposals[0].item.faces.isEmpty())
    }

    @Test
    fun withoutAPlanThereIsNothingToReview() = runTest {
        val state = board(PlanDraft()).uiState.value

        assertTrue(state.missing)
        assertTrue(state.empty)
    }

    @Test
    fun removingEveryProposalLeavesTheBoardEmpty() = runTest {
        val plan = draft()
        val viewModel = board(plan)

        plan.update { it.remove("proposal-0").remove("proposal-1") }

        assertTrue(viewModel.uiState.value.empty)
        assertFalse(viewModel.uiState.value.missing)
    }

    @Test
    fun failedReadsOnlyLoseTheDecoration() = runTest {
        val state = board(draft(), spaces = FlakySpaceRepository(spaceFailures = 1, memberFailures = 1)).uiState.value

        assertEquals(null, state.spaceName)
        assertEquals(listOf("Bins", "Groceries"), state.proposals.map { it.item.title })
        assertTrue(state.proposals[0].item.faces.isEmpty())
    }

    @Test
    fun confirmingSavesOnlyTheAcceptedProposalsAndOpensTheSpace() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val viewModel = board(draft())
        viewModel.toggleAccepted("proposal-0")

        viewModel.openConfirm()
        assertTrue(viewModel.uiState.value.confirming)
        assertFalse(viewModel.uiState.value.newSpace)
        viewModel.confirm()

        val state = viewModel.uiState.value
        assertEquals("space-1", state.savedSpaceId)
        assertFalse(state.confirming)
        assertEquals(listOf("Bins"), savedItems.observeItems("space-1").first().map { it.title })
    }

    @Test
    fun confirmingANewSpaceCreatesItWithItsItems() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val viewModel = board(draft(SpaceProposal("New flat", accent = 2)), spaceId = "")
        viewModel.acceptAll()

        viewModel.openConfirm()
        assertTrue(viewModel.uiState.value.newSpace)
        viewModel.confirm()

        val space = savedSpaces.observeSpaces().first().single()
        assertEquals("New flat", space.name)
        assertEquals(space.id, viewModel.uiState.value.savedSpaceId)
        assertEquals(listOf("Bins", "Groceries"), savedItems.observeItems(space.id).first().map { it.title })
    }

    @Test
    fun nothingAcceptedHasNothingToConfirm() = runTest {
        val viewModel = board(draft())

        viewModel.openConfirm()
        viewModel.confirm()

        assertFalse(viewModel.uiState.value.canConfirm)
        assertFalse(viewModel.uiState.value.confirming)
        assertNull(viewModel.uiState.value.savedSpaceId)
    }

    @Test
    fun aFailedSaveKeepsTheSummaryOpenAndTheNextAttemptClearsIt() = runTest {
        var failures = 1
        val flaky = object : PlanRepository {
            override suspend fun confirm(spaceId: String, plan: PlanReview): String {
                if (failures-- > 0) error("Refused")
                return spaceId
            }
        }
        val viewModel = board(draft(), plans = flaky)
        viewModel.acceptAll()
        viewModel.openConfirm()

        viewModel.confirm()
        assertTrue(viewModel.uiState.value.saveFailed)
        assertTrue(viewModel.uiState.value.confirming)
        assertNull(viewModel.uiState.value.savedSpaceId)

        viewModel.confirm()
        assertFalse(viewModel.uiState.value.saveFailed)
        assertEquals("space-1", viewModel.uiState.value.savedSpaceId)
    }

    @Test
    fun aSaveInProgressRunsOnceAndCannotBeClosed() = runTest {
        var calls = 0
        val gate = CompletableDeferred<Unit>()
        val slow = object : PlanRepository {
            override suspend fun confirm(spaceId: String, plan: PlanReview): String {
                calls++
                gate.await()
                return spaceId
            }
        }
        val viewModel = board(draft(), plans = slow)
        viewModel.acceptAll()
        viewModel.openConfirm()

        viewModel.confirm()
        viewModel.confirm()
        viewModel.closeConfirm()
        assertTrue(viewModel.uiState.value.saving)
        assertTrue(viewModel.uiState.value.confirming)
        assertFalse(viewModel.uiState.value.canConfirm)

        gate.complete(Unit)
        assertEquals(1, calls)
        assertFalse(viewModel.uiState.value.saving)
    }

    @Test
    fun closingTheSummaryGoesBackToTheBoard() = runTest {
        val viewModel = board(draft())
        viewModel.acceptAll()
        viewModel.openConfirm()

        viewModel.closeConfirm()

        assertFalse(viewModel.uiState.value.confirming)
    }

    @Test
    fun aRequestedChangeMarksWhatWasAddedChangedAndRemoved() = runTest {
        val dinner = NewItem("Dinner")
        val binsByAna = bins.copy(modules = ItemModules(assignment = Assignment.ToMembers(setOf("ana"))))
        assistant = ScriptedAssistantRepository(
            emptyList(),
            adjustments = listOf(listOf(AdjustedProposal("proposal-0", binsByAna), AdjustedProposal(null, dinner))),
        )
        val plan = draft()
        val viewModel = board(plan)
        viewModel.acceptAll()

        viewModel.onRequestChange("Ana does the bins, add dinner, forget the groceries")
        assertTrue(viewModel.uiState.value.canAdjust)
        viewModel.adjust()

        val state = viewModel.uiState.value
        assertEquals(listOf("Ana does the bins, add dinner, forget the groceries"), assistant.requests)
        assertEquals(listOf("proposal-0", "proposal-1"), assistant.adjusted.single().map { it.id })
        assertEquals(listOf("Bins", "Dinner", "Groceries"), state.proposals.map { it.item.title })
        assertEquals(
            listOf(ProposalChange.CHANGED, ProposalChange.ADDED, ProposalChange.REMOVED),
            state.proposals.map { it.change },
        )
        // A change waits to be accepted again, and a removed proposal is not saved unless the user keeps it.
        assertEquals(0, state.acceptedCount)
        assertEquals("", state.request)
        assertFalse(state.adjusting)
    }

    @Test
    fun acceptAllLeavesTheRemovedOutAndItsCheckKeepsOne() = runTest {
        assistant =
            ScriptedAssistantRepository(emptyList(), adjustments = listOf(listOf(AdjustedProposal("proposal-0", bins))))
        val plan = draft()
        val viewModel = board(plan)
        viewModel.onRequestChange("forget the groceries")
        viewModel.adjust()

        viewModel.acceptAll()
        assertEquals(listOf(true, false), viewModel.uiState.value.proposals.map { it.accepted })
        assertFalse(viewModel.uiState.value.canAcceptAll)

        viewModel.toggleAccepted("proposal-1")
        assertEquals(listOf("Bins", "Groceries"), plan.review.value?.accepted?.map { it.item.title })
    }

    @Test
    fun dictationGoesAfterWhatWasTyped() = runTest {
        val viewModel = board(draft())

        viewModel.onRequestChange("Ben does")
        viewModel.onDictationStart()
        viewModel.onDictation("the bins")

        assertEquals("Ben does the bins", viewModel.uiState.value.request)
    }

    @Test
    fun aFailedChangeKeepsThePlanAndTheRequestAndTheNextEditClearsIt() = runTest {
        assistant = ScriptedAssistantRepository(
            emptyList(),
            adjustments = listOf(listOf(AdjustedProposal("proposal-0", bins))),
            adjustFailures = mapOf(0 to AssistantException(AssistantError.UNAVAILABLE)),
        )
        val plan = draft()
        val viewModel = board(plan)
        viewModel.onRequestChange("forget the groceries")

        viewModel.adjust()
        assertEquals(AssistantError.UNAVAILABLE, viewModel.uiState.value.adjustError)
        assertEquals("forget the groceries", viewModel.uiState.value.request)
        assertEquals(listOf(null, null), viewModel.uiState.value.proposals.map { it.change })
        assertTrue(viewModel.uiState.value.canAdjust)

        viewModel.adjust()
        assertNull(viewModel.uiState.value.adjustError)
        assertEquals(ProposalChange.REMOVED, viewModel.uiState.value.proposals.last().change)
    }

    @Test
    fun aRefusalLeavesOnlyTheManualPath() = runTest {
        assistant = ScriptedAssistantRepository(
            emptyList(),
            adjustFailures = mapOf(0 to AssistantException(AssistantError.QUOTA_EXCEEDED)),
        )
        val viewModel = board(draft())
        viewModel.onRequestChange("forget the groceries")
        viewModel.adjust()

        viewModel.adjust()

        assertEquals(AssistantError.QUOTA_EXCEEDED, viewModel.uiState.value.adjustError)
        assertFalse(viewModel.uiState.value.canAdjust)
        assertEquals(1, assistant.requests.size)
    }

    @Test
    fun anyOtherFailureIsUnknown() = runTest {
        assistant = ScriptedAssistantRepository(emptyList(), adjustFailures = mapOf(0 to IllegalStateException("boom")))
        val viewModel = board(draft())
        viewModel.onRequestChange("forget the groceries")

        viewModel.adjust()

        assertEquals(AssistantError.UNKNOWN, viewModel.uiState.value.adjustError)
    }

    @Test
    fun aChangeOnItsWayRunsOnceAndHoldsTheRequestAndTheConfirmation() = runTest {
        val answer = CompletableDeferred<List<AdjustedProposal>>()
        val requests = mutableListOf<String>()
        val slow = object : AssistantRepository {
            override suspend fun nextStep(spaceId: String, answers: List<InterviewAnswer>): InterviewStep =
                error("unused")

            override suspend fun quickAdd(spaceId: String, text: String): List<NewItem> = error("unused")

            override suspend fun adjustPlan(
                spaceId: String,
                proposals: List<Proposal>,
                text: String
            ): List<AdjustedProposal> {
                requests += text
                return answer.await()
            }
        }
        val viewModel = PlanReviewViewModel(
            "space-1", draft(), InMemoryPlanRepository(savedSpaces, savedItems), slow,
            FakeSpaceRepository.withMembers("ana" to Role.OWNER), auth, savedItems
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        viewModel.acceptAll()
        viewModel.onRequestChange("forget the groceries")

        viewModel.adjust()
        viewModel.adjust()
        viewModel.onRequestChange("something else")
        viewModel.onDictation("else")
        viewModel.openConfirm()

        val state = viewModel.uiState.value
        assertTrue(state.adjusting)
        assertFalse(state.canAdjust)
        assertFalse(state.canConfirm)
        assertFalse(state.confirming)
        assertEquals("forget the groceries", state.request)
        answer.complete(emptyList())
        assertEquals(listOf("forget the groceries"), requests)
    }

    @Test
    fun nothingToAskWithoutARequestOrAPlan() = runTest {
        val viewModel = board(PlanDraft())
        viewModel.onRequestChange("forget the groceries")

        viewModel.adjust()
        board(draft()).adjust()

        assertFalse(viewModel.uiState.value.canAdjust)
        assertTrue(assistant.requests.isEmpty())
    }
}
