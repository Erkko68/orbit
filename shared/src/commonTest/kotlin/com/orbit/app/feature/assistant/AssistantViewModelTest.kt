package com.orbit.app.feature.assistant

import com.orbit.app.domain.model.AdjustedProposal
import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.AssistantException
import com.orbit.app.domain.model.ChatLine
import com.orbit.app.domain.model.InterviewAnswer
import com.orbit.app.domain.model.InterviewQuestion
import com.orbit.app.domain.model.InterviewStep
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Plan
import com.orbit.app.domain.model.ProposalChange
import com.orbit.app.domain.model.Removal
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.SpaceProposal
import com.orbit.app.domain.model.User
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.PlanRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.testing.ControlledItemRepository
import com.orbit.app.testing.FailingAuthRepository
import com.orbit.app.testing.FailingItemRepository
import com.orbit.app.testing.FakeSpaceRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemoryPlanRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.ScriptedAssistantRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class AssistantViewModelTest {
    private val who = question("q1", "Who lives there?", listOf("Roommates", "Family"))
    private val rooms = question("q2", "Which rooms?", listOf("Kitchen", "Bathroom"), multiSelect = true)
    private val noPlan = InterviewStep.PlanReady(Plan(space = null, items = emptyList()))
    private val auth = InMemoryAuthRepository().apply {
        runBlocking {
            signIn("ana", "secret")
            acceptAiConsent()
        }
    }
    private val items = InMemoryItemRepository(auth)
    private val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER)
    private val plans = InMemoryPlanRepository(InMemorySpaceRepository(auth), items)
    private val collecting = CoroutineScope(UnconfinedTestDispatcher())

    /** What starts a plan: the first answer, to the question the screen asks itself. */
    private val opening = ChatMessage("The flat", mine = true)

    private fun question(id: String, text: String, options: List<String>, multiSelect: Boolean = false) =
        InterviewQuestion(id, text, options, multiSelect, freeText = true)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        collecting.cancel()
        Dispatchers.resetMain()
    }

    private fun chat(
        assistant: ScriptedAssistantRepository,
        repository: ItemRepository = items,
        plans: PlanRepository = this.plans,
        spaceId: String = "space-1",
        spaces: SpaceRepository = this.spaces,
    ) = AssistantViewModel(spaceId, assistant, plans, repository, spaces, auth).also { viewModel ->
        collecting.launch { viewModel.uiState.collect {} }
    }

    /** A chat that is planning, with [opening] sent. */
    private fun started(
        steps: List<InterviewStep>,
        failures: Map<Int, Exception> = emptyMap(),
        repository: ItemRepository = items,
    ) = ScriptedAssistantRepository(steps, failures).let { it to chat(it, repository) }.also { (_, viewModel) ->
        viewModel.startPlanning()
        viewModel.say("The flat")
    }

    private fun AssistantViewModel.say(text: String) {
        onTextChange(text)
        send()
    }

    private val AssistantViewModel.state get() = uiState.value

    /** The titles the newest plan would save. */
    private val AssistantViewModel.rows get() = state.rows.map { it.item.title }

    @Test
    fun untilTheConsentIsAcceptedNothingIsSentAndAcceptingTurnsTheAssistantOn() {
        runBlocking { auth.withdrawAiConsent() }
        val assistant = ScriptedAssistantRepository(emptyList(), quickAdds = listOf(listOf(NewItem("Rent"))))
        val viewModel = chat(assistant)
        assertTrue(viewModel.state.consentKnown)
        assertFalse(viewModel.state.consented)

        viewModel.say("pay the rent")
        assertFalse(viewModel.state.canSend)
        assertTrue(assistant.lines.isEmpty())

        viewModel.acceptConsent()
        assertTrue(viewModel.state.consented)
        assertTrue(runBlocking { auth.session.first()!!.aiConsent })
        viewModel.send()
        assertEquals(listOf("pay the rent"), assistant.lines)
        assertEquals(listOf("Rent"), viewModel.rows)
    }

    @Test
    fun aFailedAcceptanceSaysSoAndTheNoticeStays() {
        val failing = FailingAuthRepository(user = User("ana", "Ana", null))
        val viewModel = AssistantViewModel("space-1", ScriptedAssistantRepository(emptyList()), plans, items, spaces, failing)
        collecting.launch { viewModel.uiState.collect {} }

        viewModel.acceptConsent()

        assertTrue(viewModel.state.acceptFailed)
        assertFalse(viewModel.state.accepting)
        assertFalse(viewModel.state.consented)
    }

    @Test
    fun planningStartsWithTheUsersWordsAndAsksNothingBeforeThem() {
        val assistant = ScriptedAssistantRepository(listOf(InterviewStep.Ask(who)))
        val viewModel = chat(assistant)
        viewModel.startPlanning()
        assertTrue(assistant.calls.isEmpty())

        viewModel.say("The flat")

        assertEquals("The flat", assistant.calls.single().single().text)
        assertEquals(who, viewModel.state.question)
        assertFalse(viewModel.state.loading)
        assertFalse(viewModel.state.canSend)
        assertEquals(listOf(opening, ChatMessage("Who lives there?", mine = false)), viewModel.state.messages)
    }

    @Test
    fun aLineBecomesAPlanThatWaitsToBeSaved() {
        val viewModel = chat(ScriptedAssistantRepository(emptyList(), quickAdds = listOf(listOf(NewItem("Rent"), NewItem("Bins")))))

        viewModel.say("pay the rent and take the bins out")

        assertEquals(listOf("Rent", "Bins"), viewModel.rows)
        assertTrue(viewModel.state.canSave)
        assertTrue(titles().isEmpty())

        viewModel.save()
        assertEquals(listOf("Rent", "Bins"), titles())
        assertTrue(viewModel.state.plan!!.saved)
        assertEquals("space-1", viewModel.state.savedSpaceId)
        assertFalse(viewModel.state.canSave)

        viewModel.save()
        assertEquals(2, titles().size)
    }

    @Test
    fun aLineWithNothingToAddSaysSo() {
        val viewModel = chat(ScriptedAssistantRepository(emptyList(), quickAdds = listOf(emptyList())))

        viewModel.say("hello")

        assertEquals("", viewModel.state.messages.last().text)
        assertTrue(viewModel.rows.isEmpty())
        assertFalse(viewModel.state.canSave)
    }

    @Test
    fun whatIsLeftOutIsNotSavedUnlessItIsPutBack() {
        val viewModel = chat(ScriptedAssistantRepository(emptyList(), quickAdds = listOf(listOf(NewItem("Rent"), NewItem("Bins")))))
        viewModel.say("rent, bins")
        val bins = viewModel.state.rows.last().item.id
        viewModel.toggleRow(bins)
        assertEquals(bins, viewModel.state.openRow)

        viewModel.leaveOut(bins)
        assertEquals(listOf("Rent"), viewModel.rows)
        assertEquals(1, viewModel.state.leftOut)
        assertNull(viewModel.state.openRow)
        viewModel.restore()
        assertEquals(listOf("Rent", "Bins"), viewModel.rows)

        viewModel.leaveOut(bins)
        viewModel.save()
        assertEquals(listOf("Rent"), titles())
    }

    @Test
    fun writingOnChangesThePlanWithTheConversationSoFar() {
        val bins = NewItem("Bins")
        val assistant = ScriptedAssistantRepository(
            listOf(InterviewStep.PlanReady(Plan(null, listOf(bins, NewItem("Dishes"))))),
            adjustments = listOf(listOf(AdjustedProposal("proposal-0", bins), AdjustedProposal(null, NewItem("Hall")))),
            replies = listOf("I added the hall."),
        )
        val viewModel = chat(assistant)
        viewModel.startPlanning()
        viewModel.say("The flat")
        val first = viewModel.state.plan

        viewModel.say("the hall too")

        assertEquals(listOf("the hall too"), assistant.requests)
        assertEquals(listOf(ChatLine(true, "The flat")), assistant.conversations.single())
        assertEquals("I added the hall.", viewModel.state.messages.last().text)
        assertEquals(listOf(null, ProposalChange.ADDED), viewModel.state.rows.map { it.change })
        // The older plan stays in the chat, and only the newest one is saved.
        assertTrue(first in viewModel.state.messages)
        viewModel.save()
        assertEquals(listOf("Bins", "Hall"), titles())
    }

    @Test
    fun afterSavingTheNextMessageAddsMore() {
        val assistant = ScriptedAssistantRepository(
            emptyList(), quickAdds = listOf(listOf(NewItem("Rent")), listOf(NewItem("Bins"))),
        )
        val viewModel = chat(assistant)
        viewModel.say("rent")
        viewModel.save()

        viewModel.say("and the bins")

        assertTrue(assistant.requests.isEmpty())
        assertEquals(listOf(ChatLine(true, "rent")), assistant.conversations.last())
        assertEquals(listOf("Bins"), viewModel.rows)
        viewModel.save()
        assertEquals(listOf("Rent", "Bins"), titles())
    }

    @Test
    fun aFailedSaveWritesNothingAndCanBeTriedAgain() {
        var fail = true
        val flaky = PlanRepository { spaceId, plan -> if (fail) error("offline") else plans.confirm(spaceId, plan) }
        val viewModel = chat(ScriptedAssistantRepository(emptyList(), quickAdds = listOf(listOf(NewItem("Rent")))), plans = flaky)
        viewModel.say("rent")

        viewModel.save()
        assertTrue(viewModel.state.saveFailed)
        assertFalse(viewModel.state.saving)
        assertTrue(titles().isEmpty())

        fail = false
        viewModel.save()
        assertFalse(viewModel.state.saveFailed)
        assertEquals(listOf("Rent"), titles())
    }

    @Test
    fun stopForgetsTheConversationButNotTheConsent() {
        val (_, viewModel) = started(listOf(InterviewStep.Ask(who)))

        viewModel.stop()

        assertTrue(viewModel.state.messages.isEmpty())
        assertFalse(viewModel.state.planning)
        assertFalse(viewModel.state.canGoBack)
        assertTrue(viewModel.state.consented)
    }

    @Test
    fun aNewSpaceIsPlannedFromTheStartAndSavedWithItsItems() {
        val plan = Plan(SpaceProposal("New flat", accent = 1), listOf(NewItem("Bins")))
        val mine = InMemorySpaceRepository(auth)
        val viewModel = chat(
            ScriptedAssistantRepository(listOf(InterviewStep.PlanReady(plan))),
            plans = InMemoryPlanRepository(mine, items), spaceId = "", spaces = mine,
        )
        assertTrue(viewModel.state.planning)

        viewModel.say("A flat for three")
        assertEquals("New flat", viewModel.state.spaceName)
        viewModel.save()

        assertEquals("New flat", runBlocking { mine.observeSpaces().first() }.single { it.id == viewModel.state.savedSpaceId }.name)
    }

    @Test
    fun readsThatFailLeaveThePlanWithoutChecksButItCanBeSaved() {
        val items = ControlledItemRepository(items).apply { beforeRead = { error("offline") } }
        val viewModel = chat(ScriptedAssistantRepository(emptyList(), quickAdds = listOf(listOf(NewItem("Rent")))), items)
        viewModel.say("rent")

        assertTrue(viewModel.state.checksFailed)
        assertTrue(viewModel.state.canSave)
    }

    @Test
    fun aProposalLikeWhatTheSpaceHasCarriesAWarning() {
        runBlocking { items.create("space-1", NewItem("Rent")) }
        val viewModel = chat(ScriptedAssistantRepository(emptyList(), quickAdds = listOf(listOf(NewItem("Rent")))))

        viewModel.say("rent")

        assertEquals(1, viewModel.state.rows.single().warnings.size)
    }

    @Test
    fun aMessageIsCutToWhatTheServerTakes() {
        val viewModel = chat(ScriptedAssistantRepository(emptyList()))

        viewModel.onTextChange("a".repeat(400))

        assertEquals(300, viewModel.state.text.length)
    }

    @Test
    fun aSingleChoiceReplacesTheSelectionAndTappingAgainClearsIt() {
        val (_, viewModel) = started(listOf(InterviewStep.Ask(who)))

        viewModel.select("Roommates")
        viewModel.select("Family")
        assertEquals(setOf("Family"), viewModel.uiState.value.selected)

        viewModel.select("Family")
        assertTrue(viewModel.uiState.value.selected.isEmpty())
    }

    @Test
    fun aMultipleChoiceTogglesInTheSelection() {
        val (_, viewModel) = started(listOf(InterviewStep.Ask(rooms)))

        viewModel.select("Kitchen")
        viewModel.select("Bathroom")
        viewModel.select("Kitchen")

        assertEquals(setOf("Bathroom"), viewModel.uiState.value.selected)
    }

    @Test
    fun dictationGoesAfterWhatWasTyped() {
        val (_, viewModel) = started(listOf(InterviewStep.Ask(who)))
        viewModel.onTextChange("We are ")

        viewModel.onDictationStart()
        viewModel.onDictation("three")
        viewModel.onDictation("three of us")

        assertEquals("We are three of us", viewModel.uiState.value.text)
        assertTrue(viewModel.uiState.value.canSend)
    }

    @Test
    fun whatIsDeletedWhileDictatingStaysDeleted() {
        val (_, viewModel) = started(listOf(InterviewStep.Ask(who)))
        viewModel.onDictationStart()
        viewModel.onDictation("three of us")

        viewModel.onTextChange("")
        viewModel.onDictation("three of us")
        assertEquals("", viewModel.uiState.value.text)

        viewModel.onDictation("three of us and a cat")
        assertEquals("and a cat", viewModel.uiState.value.text)
    }

    @Test
    fun whatIsTypedWhileDictatingKeepsWhatIsHeardAfterIt() {
        val (_, viewModel) = started(listOf(InterviewStep.Ask(who)))
        viewModel.onDictationStart()
        viewModel.onDictation("three of")

        viewModel.onTextChange("Three of")
        viewModel.onDictation("three of us")

        assertEquals("Three of us", viewModel.uiState.value.text)
    }

    @Test
    fun anAnswerSentKeepsItsDictationOutOfTheNext() {
        val (_, viewModel) = started(listOf(InterviewStep.Ask(who), InterviewStep.Ask(rooms)))
        viewModel.onDictationStart()
        viewModel.onDictation("three of us")
        viewModel.send()

        viewModel.onDictation("three of us")
        assertEquals("", viewModel.uiState.value.text)

        viewModel.onDictation("three of us kitchen")
        assertEquals("kitchen", viewModel.uiState.value.text)
    }

    @Test
    fun sendingAsksForTheNextStepWithEveryAnswerSoFar() {
        val (assistant, viewModel) = started(listOf(InterviewStep.Ask(who), InterviewStep.Ask(rooms)))
        viewModel.select("Roommates")
        viewModel.onTextChange("  Three of us ")

        viewModel.send()

        val state = viewModel.uiState.value
        assertEquals(rooms, state.question)
        assertTrue(state.selected.isEmpty())
        assertEquals("", state.text)
        assertEquals(InterviewAnswer("q1", "Who lives there?", setOf("Roommates"), "Three of us"), assistant.calls[1].last())
        assertEquals(2, assistant.calls[1].size)
        assertEquals(listOf("space-1", "space-1"), assistant.spaceIds)
        assertEquals(
            listOf(
                opening,
                ChatMessage("Who lives there?", mine = false),
                ChatMessage("Roommates, Three of us", mine = true),
                ChatMessage("Which rooms?", mine = false),
            ),
            state.messages,
        )
    }

    @Test
    fun theAnswerKeepsTheOrderOfTheChips() {
        val (_, viewModel) = started(listOf(InterviewStep.Ask(rooms), noPlan))
        viewModel.select("Bathroom")
        viewModel.select("Kitchen")

        viewModel.send()

        assertEquals(ChatMessage("Kitchen, Bathroom", mine = true), viewModel.uiState.value.messages.last { it.mine })
    }

    @Test
    fun onlyAQuestionWithFreeTextCanBeTyped() {
        val (_, chips) = started(listOf(InterviewStep.Ask(rooms.copy(freeText = false))))
        val (_, words) = started(listOf(InterviewStep.Ask(who)))

        assertFalse(chips.uiState.value.canType)
        assertTrue(words.uiState.value.canType)
    }

    @Test
    fun sendingWithoutAnAnswerDoesNothing() {
        val (assistant, viewModel) = started(listOf(InterviewStep.Ask(who)))

        viewModel.send()

        assertEquals(1, assistant.calls.size)
    }

    @Test
    fun aFailureThatCanPassIsRetriedWithTheSameAnswers() {
        val (assistant, viewModel) = started(
            steps = listOf(InterviewStep.Ask(who), InterviewStep.Ask(rooms)),
            failures = mapOf(1 to AssistantException(AssistantError.NETWORK)),
        )
        viewModel.select("Family")
        viewModel.send()

        assertEquals(AssistantError.NETWORK, viewModel.uiState.value.error)
        assertTrue(viewModel.uiState.value.canRetry)
        assertFalse(viewModel.uiState.value.canSend)
        assertNull(viewModel.uiState.value.question)
        assertEquals(ChatMessage("Family", mine = true), viewModel.uiState.value.messages.last())

        viewModel.retry()

        assertNull(viewModel.uiState.value.error)
        assertEquals(rooms, viewModel.uiState.value.question)
        assertEquals(assistant.calls[1], assistant.calls[2])
    }

    @Test
    fun anUnexpectedFailureReadsAsUnknown() {
        val (_, viewModel) = started(emptyList(), mapOf(0 to IllegalStateException("boom")))

        assertEquals(AssistantError.UNKNOWN, viewModel.uiState.value.error)
    }

    @Test
    fun aSpentQuotaSaysWhichDayItIsBack() {
        val resetsAt = Instant.parse("2026-11-18T00:00:00Z")
        val refusal = AssistantException(AssistantError.QUOTA_EXCEEDED, resetsAt = resetsAt)

        val (_, viewModel) = started(emptyList(), mapOf(0 to refusal))

        assertEquals(resetsAt.toLocalDateTime(TimeZone.currentSystemDefault()).date, viewModel.uiState.value.quotaResetsOn)
    }

    @Test
    fun skipLeavesTheQuestionUnansweredAndMovesOn() {
        val (assistant, viewModel) = started(listOf(InterviewStep.Ask(who), InterviewStep.Ask(rooms)))

        viewModel.skip()

        assertEquals(InterviewAnswer("q1", "Who lives there?", emptySet(), ""), assistant.calls[1].last())
        val state = viewModel.uiState.value
        assertEquals(rooms, state.question)
        assertEquals(ChatMessage("", mine = true), state.messages[2])
    }

    @Test
    fun decideAnswersWithTheSuggestionAndShowsIt() {
        val suggested = who.copy(suggestion = "Family")
        val (assistant, viewModel) = started(listOf(InterviewStep.Ask(suggested), InterviewStep.Ask(rooms)))

        assertTrue(viewModel.uiState.value.canDecide)
        viewModel.decide()

        assertEquals(InterviewAnswer("q1", "Who lives there?", setOf("Family"), "", decided = true), assistant.calls[1].last())
        assertEquals(ChatMessage("Family", mine = true, decided = true), viewModel.uiState.value.messages[2])
    }

    @Test
    fun aSuggestionInWordsIsWrittenAsTheAnswer() {
        val words = who.copy(options = emptyList(), suggestion = "Three of us")
        val (assistant, viewModel) = started(listOf(InterviewStep.Ask(words), InterviewStep.Ask(rooms)))

        viewModel.decide()

        assertEquals(InterviewAnswer("q1", "Who lives there?", emptySet(), "Three of us", decided = true), assistant.calls[1].last())
    }

    @Test
    fun withoutASuggestionTheAssistantCannotDecide() {
        val (assistant, viewModel) = started(listOf(InterviewStep.Ask(who)))

        assertFalse(viewModel.uiState.value.canDecide)
        viewModel.decide()

        assertEquals(1, assistant.calls.size)
    }

    @Test
    fun backReturnsToThePreviousQuestionWithItsAnswerKept() {
        val (assistant, viewModel) = started(listOf(InterviewStep.Ask(who), InterviewStep.Ask(rooms), InterviewStep.Ask(rooms)))
        viewModel.select("Family")
        viewModel.onTextChange("two kids")
        viewModel.send()

        viewModel.back()

        val state = viewModel.uiState.value
        assertEquals(who, state.question)
        assertEquals(setOf("Family"), state.selected)
        assertEquals("two kids", state.text)
        assertEquals(listOf(opening, ChatMessage("Who lives there?", mine = false)), state.messages)
        assertEquals(2, assistant.calls.size)

        viewModel.select("Roommates")
        viewModel.send()
        assertEquals(setOf("Roommates"), assistant.calls[2].last().selected)
    }

    @Test
    fun backFromTheFirstQuestionReturnsToWhatStartedThePlan() {
        val (_, viewModel) = started(listOf(InterviewStep.Ask(who)))

        viewModel.back()

        assertTrue(viewModel.state.messages.isEmpty())
        assertTrue(viewModel.state.planning)
        assertNull(viewModel.state.question)
        assertEquals("The flat", viewModel.state.text)
        assertFalse(viewModel.state.canGoBack)
    }

    @Test
    fun backAfterAFailureReturnsToTheQuestionThatFailed() {
        val (_, viewModel) = started(listOf(InterviewStep.Ask(who)), mapOf(1 to AssistantException(AssistantError.NETWORK)))
        viewModel.select("Family")
        viewModel.send()
        assertEquals(AssistantError.NETWORK, viewModel.uiState.value.error)

        viewModel.back()

        assertNull(viewModel.uiState.value.error)
        assertEquals(who, viewModel.uiState.value.question)
        assertEquals(setOf("Family"), viewModel.uiState.value.selected)
    }

    @Test
    fun aRefusalCannotBeRetried() {
        val (quotaAssistant, quota) = started(emptyList(), mapOf(0 to AssistantException(AssistantError.QUOTA_EXCEEDED)))
        val (offAssistant, off) = started(emptyList(), mapOf(0 to AssistantException(AssistantError.DISABLED)))

        quota.retry()
        off.retry()

        assertFalse(quota.uiState.value.canRetry)
        assertFalse(off.uiState.value.canRetry)
        assertEquals(1, quotaAssistant.calls.size)
        assertEquals(1, offAssistant.calls.size)
    }

    /** Ana asked to remove things, and the assistant proposes deleting Bins and Plants. */
    private fun removalProposed(repository: ItemRepository = items): AssistantViewModel {
        val (bins, plants) = runBlocking { items.create("space-1", NewItem("Bins")) to items.create("space-1", NewItem("Plants")) }
        val removal = InterviewStep.RemovalReady(listOf(Removal(bins, "Bins", "Not done since March"), Removal(plants, "Plants", "")))
        val (_, viewModel) = started(listOf(InterviewStep.Ask(who), removal), repository = repository)
        viewModel.onTextChange("We don't do the bins or the plants anymore")
        viewModel.send()
        return viewModel
    }

    private fun titles() = runBlocking { items.observeItems("space-1").first() }.map { it.title }

    @Test
    fun aRemovalRequestProposesItemsAllTickedAndDeletesNothingYet() {
        val viewModel = removalProposed()

        val state = viewModel.uiState.value
        assertEquals(listOf("Bins", "Plants"), state.removal?.map { it.title })
        assertEquals(listOf("Not done since March", ""), state.removal?.map { it.reason })
        assertEquals(2, state.toDelete)
        assertTrue(state.canDelete)
        assertFalse(state.loading)
        assertEquals(listOf("Bins", "Plants"), titles())
    }

    @Test
    fun confirmingDeletesOnlyTheTickedOnesInOneBatch() {
        val viewModel = removalProposed()
        val plants = viewModel.uiState.value.removal!!.last().itemId

        viewModel.toggleRemoval(plants)
        assertEquals(1, viewModel.uiState.value.toDelete)
        viewModel.confirmRemoval()

        assertNull(viewModel.uiState.value.removal)
        assertTrue(viewModel.uiState.value.messages.isEmpty())
        assertEquals(listOf("Plants"), titles())
        assertEquals(1, items.proposedDeletions.size)
    }

    @Test
    fun nothingTickedDeletesNothing() {
        val viewModel = removalProposed()
        viewModel.uiState.value.removal!!.forEach { viewModel.toggleRemoval(it.itemId) }

        assertFalse(viewModel.uiState.value.canDelete)
        viewModel.confirmRemoval()

        assertTrue(items.proposedDeletions.isEmpty())
    }

    @Test
    fun aFailedDeleteSaysSoAndDeletesNothing() {
        val viewModel = removalProposed(FailingItemRepository())

        viewModel.confirmRemoval()

        val state = viewModel.uiState.value
        assertTrue(state.deleteFailed)
        assertFalse(state.deleting)
        assertEquals(listOf("Bins", "Plants"), titles())

        viewModel.toggleRemoval(state.removal!!.first().itemId)
        assertFalse(viewModel.uiState.value.deleteFailed)
    }

    @Test
    fun dismissingTheProposalGoesBackToTheRequestAsWritten() {
        val viewModel = removalProposed()

        viewModel.dismissRemoval()

        val state = viewModel.uiState.value
        assertNull(state.removal)
        assertEquals(who, state.question)
        assertEquals("We don't do the bins or the plants anymore", state.text)
        assertEquals(listOf("Bins", "Plants"), titles())
    }

    @Test
    fun aProposalOfNothingHasNothingToDelete() {
        val (_, viewModel) = started(listOf(InterviewStep.Ask(who), InterviewStep.RemovalReady(emptyList())))
        viewModel.select("Family")
        viewModel.send()

        val state = viewModel.uiState.value
        assertEquals(emptyList(), state.removal)
        assertFalse(state.canDelete)
    }
}
