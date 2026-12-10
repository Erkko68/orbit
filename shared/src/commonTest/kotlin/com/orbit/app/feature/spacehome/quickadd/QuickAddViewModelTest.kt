package com.orbit.app.feature.spacehome.quickadd

import com.orbit.app.core.PlanDraft
import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.AssistantException
import com.orbit.app.domain.model.InterviewAnswer
import com.orbit.app.domain.model.InterviewStep
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Proposal
import com.orbit.app.domain.repository.AssistantRepository
import com.orbit.app.testing.ScriptedAssistantRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class QuickAddViewModelTest {
    private val draft = PlanDraft()
    private val rent = NewItem("Pay the rent")
    private val milk = NewItem("Groceries")

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun quickAdd(
        answers: List<List<NewItem>> = emptyList(),
        failures: Map<Int, Exception> = emptyMap(),
    ): Pair<ScriptedAssistantRepository, QuickAddViewModel> {
        val assistant = ScriptedAssistantRepository(emptyList(), quickAdds = answers, quickAddFailures = failures)
        return assistant to QuickAddViewModel("space-1", assistant, draft).apply { onConsent() }
    }

    @Test
    fun sendsNothingBeforeConsent() {
        val assistant = ScriptedAssistantRepository(emptyList(), quickAdds = listOf(listOf(rent)))
        val viewModel = QuickAddViewModel("space-1", assistant, draft)

        viewModel.onTextChange("rent")
        viewModel.send()

        assertFalse(viewModel.uiState.value.canSend)
        assertTrue(assistant.lines.isEmpty())
    }

    @Test
    fun oneItemOpensItsProposalInTheForm() {
        val (assistant, viewModel) = quickAdd(listOf(listOf(rent)))

        viewModel.onTextChange("  rent on the 1st  ")
        viewModel.send()

        assertEquals(listOf("rent on the 1st"), assistant.lines)
        assertEquals(listOf("space-1"), assistant.spaceIds)
        val proposal = draft.review.value!!.proposals.single()
        assertEquals(rent, proposal.item)
        assertEquals(QuickAddResult.One(proposal.id), viewModel.uiState.value.result)
        assertFalse(viewModel.uiState.value.sending)
    }

    @Test
    fun severalItemsGoToTheReviewBoard() {
        val (_, viewModel) = quickAdd(listOf(listOf(rent, milk)))

        viewModel.onTextChange("rent and milk")
        viewModel.send()

        assertEquals(listOf(rent, milk), draft.review.value!!.proposals.map { it.item })
        assertNull(draft.review.value!!.space)
        assertEquals(QuickAddResult.Several, viewModel.uiState.value.result)
    }

    @Test
    fun nothingFoundOffersTheManualPathAndTheNextEditClearsIt() {
        val (_, viewModel) = quickAdd(listOf(emptyList()))

        viewModel.onTextChange("hello")
        viewModel.send()

        assertTrue(viewModel.uiState.value.nothingFound)
        assertTrue(viewModel.uiState.value.offersManual)
        assertNull(viewModel.uiState.value.result)
        assertNull(draft.review.value)

        viewModel.onTextChange("hello there")
        assertFalse(viewModel.uiState.value.nothingFound)
    }

    @Test
    fun aFailureThatSendingAgainFixesCanBeRetried() {
        val (assistant, viewModel) = quickAdd(
            listOf(listOf(rent)),
            mapOf(0 to AssistantException(AssistantError.NETWORK)),
        )

        viewModel.onTextChange("rent")
        viewModel.send()

        assertEquals(AssistantError.NETWORK, viewModel.uiState.value.error)
        assertTrue(viewModel.uiState.value.offersManual)
        assertTrue(viewModel.uiState.value.canSend)

        viewModel.send()

        assertEquals(2, assistant.lines.size)
        assertNull(viewModel.uiState.value.error)
        assertEquals(QuickAddResult.One(draft.review.value!!.proposals.single().id), viewModel.uiState.value.result)
    }

    @Test
    fun aRefusalLeavesOnlyTheManualPath() {
        for (error in listOf(AssistantError.QUOTA_EXCEEDED, AssistantError.DISABLED)) {
            val (assistant, viewModel) = quickAdd(failures = mapOf(0 to AssistantException(error)))

            viewModel.onTextChange("rent")
            viewModel.send()
            viewModel.send()

            assertEquals(error, viewModel.uiState.value.error)
            assertFalse(viewModel.uiState.value.canSend)
            assertEquals(1, assistant.lines.size)
        }
    }

    @Test
    fun aSpentQuotaSaysWhenItIsBack() {
        val resetsAt = Instant.parse("2026-11-18T00:00:00Z")
        val (_, viewModel) = quickAdd(
            failures = mapOf(0 to AssistantException(AssistantError.QUOTA_EXCEEDED, resetsAt = resetsAt)),
        )

        viewModel.onTextChange("rent")
        viewModel.send()

        assertEquals(resetsAt.toLocalDateTime(TimeZone.currentSystemDefault()).date, viewModel.uiState.value.quotaResetsOn)
    }

    @Test
    fun anUnexpectedFailureIsUnknownAndUnavailableIsRetryable() {
        val (_, viewModel) = quickAdd(
            failures = mapOf(
                0 to IllegalStateException("boom"),
                1 to AssistantException(AssistantError.UNAVAILABLE),
            ),
        )

        viewModel.onTextChange("rent")
        viewModel.send()
        assertEquals(AssistantError.UNKNOWN, viewModel.uiState.value.error)

        viewModel.send()
        assertEquals(AssistantError.UNAVAILABLE, viewModel.uiState.value.error)
        assertTrue(viewModel.uiState.value.canSend)
    }

    @Test
    fun aBlankLineIsNotSentAndALongOneIsCut() {
        val (assistant, viewModel) = quickAdd(listOf(listOf(rent)))

        viewModel.onTextChange("   ")
        viewModel.send()
        assertTrue(assistant.lines.isEmpty())

        viewModel.onTextChange("x".repeat(QUICK_ADD_MAX_LENGTH + 10))
        assertEquals(QUICK_ADD_MAX_LENGTH, viewModel.uiState.value.text.length)
    }

    @Test
    fun aLineOnItsWayIsSentOnceAndCannotBeEdited() {
        val answer = CompletableDeferred<List<NewItem>>()
        val lines = mutableListOf<String>()
        val slow = object : AssistantRepository {
            override suspend fun nextStep(spaceId: String, answers: List<InterviewAnswer>): InterviewStep = error("unused")

            override suspend fun quickAdd(spaceId: String, text: String): List<NewItem> {
                lines += text
                return answer.await()
            }

            override suspend fun adjustPlan(spaceId: String, proposals: List<Proposal>, text: String) = error("unused")
        }
        val viewModel = QuickAddViewModel("space-1", slow, draft).apply { onConsent() }

        viewModel.onTextChange("rent")
        viewModel.send()
        viewModel.send()
        viewModel.onTextChange("milk")

        assertTrue(viewModel.uiState.value.sending)
        assertFalse(viewModel.uiState.value.canSend)
        assertEquals("rent", viewModel.uiState.value.text)
        assertEquals(listOf("rent"), lines)

        answer.complete(listOf(rent))
        assertEquals(QuickAddResult.One(draft.review.value!!.proposals.single().id), viewModel.uiState.value.result)
    }

    @Test
    fun resetStartsTheNextQuickAddEmptyAndStillConsented() {
        val (_, viewModel) = quickAdd(listOf(listOf(rent)))
        viewModel.onTextChange("rent")
        viewModel.send()

        viewModel.reset()

        assertEquals(QuickAddUiState(consented = true), viewModel.uiState.value)
    }
}