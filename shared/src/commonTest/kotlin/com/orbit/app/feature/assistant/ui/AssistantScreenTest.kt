package com.orbit.app.feature.assistant.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.AdjustedProposal
import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.AssistantException
import com.orbit.app.domain.model.InterviewQuestion
import com.orbit.app.domain.model.InterviewStep
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Plan
import com.orbit.app.domain.model.Removal
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.testing.FakeDictation
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.ScriptedAssistantRepository
import com.orbit.app.testing.startTestKoin
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.koin.core.context.stopKoin

@OptIn(ExperimentalTestApi::class)
class AssistantScreenTest : ComposeTest() {
    private val who = InterviewQuestion("q1", "Who lives there?", listOf("Roommates", "Family"), false, true)
    private val rooms = InterviewQuestion("q2", "Which rooms?", listOf("Kitchen", "Bathroom"), true, false)
    private val noPlan = InterviewStep.PlanReady(Plan(space = null, items = emptyList()))
    private val auth = InMemoryAuthRepository().apply {
        runBlocking {
            register("ana@orbit.app", "secret", "Ana López")
            acceptAiConsent()
        }
    }
    private val dictation = FakeDictation()
    private val items = InMemoryItemRepository(auth)
    private val spaces = InMemorySpaceRepository(auth).apply { runBlocking { createSpace("Flat 4B", accent = 0) } }
    private var saved: String? = null

    @AfterTest
    fun tearDown() {
        stopKoin()
    }

    private fun ComposeUiTest.show(
        assistant: ScriptedAssistantRepository,
        auth: AuthRepository = this@AssistantScreenTest.auth,
        unavailable: String? = null,
    ) {
        startTestKoin(auth = auth, spaces = spaces, items = items, assistant = assistant, dictation = dictation)
        setContent {
            OrbitTheme {
                AssistantScreen("space-1", {}, { saved = it }, unavailable = unavailable)
            }
        }
    }

    /** Opens the chat and starts planning: the first answer is the user's, and the scripted steps follow. */
    private fun ComposeUiTest.plan(assistant: ScriptedAssistantRepository) {
        show(assistant)
        onNodeWithText("Plan something").performScrollTo().performClick()
        say("The flat")
    }

    private fun ComposeUiTest.say(text: String) {
        onNode(hasSetTextAction()).performTextInput(text)
        onNodeWithContentDescription("Send").performClick()
    }

    @Test
    fun opensOnWhatItCanDo() = runComposeUiTest {
        show(ScriptedAssistantRepository(emptyList()))

        onNodeWithText("What needs doing?").performScrollTo().assertIsDisplayed()
        onNodeWithContentDescription("Stop").assertDoesNotExist()
        onNodeWithText("Tidy up").assertDoesNotExist()
        onNodeWithText("Plan something").performScrollTo().performClick()
        onNodeWithText("What are you planning?").performScrollTo().assertIsDisplayed()
        // While nothing is written, the send button stops the chat.
        onNode(hasSetTextAction()).performTextInput("A trip")
        onNodeWithContentDescription("Stop").assertDoesNotExist()
        onNode(hasSetTextAction()).performTextClearance()
        onNodeWithContentDescription("Stop").performClick()
        onNodeWithText("What needs doing?").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun whenItCannotBeUsedItSaysWhyAndTidyingUpStillWorks() = runComposeUiTest {
        show(ScriptedAssistantRepository(emptyList()), unavailable = "No connection")

        onNodeWithText("No connection").performScrollTo().assertIsDisplayed()
        onNodeWithContentDescription("Send").assertIsNotEnabled()
        onNodeWithText("Plan something").performScrollTo().performClick()
        onNodeWithText("What are you planning?").assertDoesNotExist()
        onNodeWithText("Tidy up").assertDoesNotExist()
    }

    @Test
    fun aLineBecomesAPlanInTheChatThatSavesWithoutWhatIsLeftOut() = runComposeUiTest {
        show(ScriptedAssistantRepository(emptyList(), quickAdds = listOf(listOf(NewItem("Rent"), NewItem("Bins")))))
        say("rent and bins")

        onNodeWithText("Here is what I would add.").assertExists()
        onNodeWithText("Bins").performClick()
        onNodeWithText("Leave out").performClick()
        onNodeWithText("Bins").assertDoesNotExist()
        onNodeWithText("1 task left out").assertExists()
        onNodeWithText("Undo").performClick()
        onNodeWithText("Bins").performClick()
        onNodeWithText("Leave out").performClick()

        onNodeWithText("Save to Flat 4B").performClick()
        onNodeWithText("Saved to Flat 4B").assertExists()
        onNodeWithText("See tasks").performClick()
        assertEquals("space-1", saved)
        assertEquals(listOf("Rent"), runBlocking { items.observeItems("space-1").first() }.map { it.title })
    }

    @Test
    fun writingOnChangesThePlanAndMarksWhatIsNew() = runComposeUiTest {
        show(
            ScriptedAssistantRepository(
                emptyList(), quickAdds = listOf(listOf(NewItem("Rent"))),
                adjustments = listOf(listOf(AdjustedProposal("proposal-0", NewItem("Rent")), AdjustedProposal(null, NewItem("Bins")))),
                replies = listOf("I added the bins."),
            ),
        )
        say("rent")
        say("and the bins")

        onNodeWithText("I added the bins.").assertExists()
        onNodeWithText("New").assertExists()
        onAllNodesWithText("Save to Flat 4B").assertCountEquals(1)
        onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Earlier plan · 1 task"))
        onNodeWithText("Earlier plan · 1 task").assertIsDisplayed()
    }

    @Test
    fun answersWithAChipAndTheAnswerJoinsTheChat() = runComposeUiTest {
        plan(ScriptedAssistantRepository(listOf(InterviewStep.Ask(who), InterviewStep.Ask(rooms))))

        onNodeWithText("Who lives there?").assertIsDisplayed()
        // Until a chip is picked, the button stops the chat instead.
        onNodeWithContentDescription("Send").assertDoesNotExist()
        onNodeWithContentDescription("Stop").assertIsDisplayed()
        onNodeWithText("Family").performClick()
        onNodeWithContentDescription("Send").assertIsEnabled().performClick()

        onNodeWithText("Which rooms?").assertIsDisplayed()
        // The chat stays on the newest question: the earlier ones are above it, composed only once scrolled to.
        onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Who lives there?"))
        onNodeWithText("Who lives there?").assertIsDisplayed()
        onNodeWithText("Family").assertIsDisplayed()
        onNodeWithText("Roommates").assertDoesNotExist()
    }

    @Test
    fun theChatStaysOnTheNewestQuestion() = runComposeUiTest {
        val questions = (1..6).map { InterviewQuestion("q$it", "Question $it?", listOf("Answer $it"), false, false) }
        plan(ScriptedAssistantRepository(questions.map { InterviewStep.Ask(it) }))

        for (question in questions.dropLast(1)) {
            onNodeWithText(question.options.single()).performClick()
            onNodeWithContentDescription("Send").performClick()
        }

        onNodeWithText("Question 6?").assertIsDisplayed()
        onNodeWithText("Answer 6").assertIsDisplayed()
    }

    @Test
    fun skipsGoesBackAndDecides() = runComposeUiTest {
        val suggested = who.copy(suggestion = "Family")
        plan(ScriptedAssistantRepository(listOf(InterviewStep.Ask(suggested), InterviewStep.Ask(rooms), InterviewStep.Ask(rooms))))

        tapOnQuestion("Skip")
        onNodeWithText("Skipped").assertIsDisplayed()
        onNodeWithText("Which rooms?").assertIsDisplayed()
        onNodeWithText("Decide for me").assertDoesNotExist()

        tapOnQuestion("Back")
        onNodeWithText("Skipped").assertDoesNotExist()
        onNodeWithText("Which rooms?").assertDoesNotExist()
        tapOnQuestion("Decide for me")

        onNodeWithText("Family (the assistant chose)").assertIsDisplayed()
    }

    /**
     * Taps a control of the waiting question. The chat runs under the composer, so scrolling to the control can leave it
     * there in the small test window: scrolled to the newest message, the question clears the composer.
     */
    private fun ComposeUiTest.tapOnQuestion(text: String) {
        onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        onNodeWithText(text).performClick()
    }

    @Test
    fun deletedTextStaysDeletedWhenAChipIsPicked() = runComposeUiTest {
        plan(ScriptedAssistantRepository(listOf(InterviewStep.Ask(who))))

        onNode(hasSetTextAction()).performTextInput("abc")
        onNode(hasSetTextAction()).performTextReplacement("ab")
        onNode(hasSetTextAction()).performTextReplacement("a")
        onNode(hasSetTextAction()).performTextReplacement("")
        onNodeWithText("Family").performClick()
        waitForIdle()

        onNodeWithText("abc").assertDoesNotExist()
        onNodeWithText("a").assertDoesNotExist()
    }

    @Test
    fun deletedDictationStaysDeletedWhileTheMicrophoneListens() = runComposeUiTest {
        plan(ScriptedAssistantRepository(listOf(InterviewStep.Ask(who))))

        onNodeWithContentDescription("Dictate").performClick()
        runOnIdle { dictation.say("three of us") }
        onNodeWithText("three of us").assertIsDisplayed()
        onNode(hasSetTextAction()).performTextReplacement("")
        onNodeWithText("Family").performClick()
        runOnIdle { dictation.say("three of us and a cat") }

        onNodeWithText("three of us", substring = true).assertDoesNotExist()
        onNodeWithText("and a cat").assertIsDisplayed()
    }

    @Test
    fun answersInWordsTypedOrDictated() = runComposeUiTest {
        plan(ScriptedAssistantRepository(listOf(InterviewStep.Ask(who), noPlan)))

        onNode(hasSetTextAction()).performTextInput("We are")
        onNodeWithContentDescription("Dictate").performClick()
        runOnIdle { dictation.say("three of us") }

        onNodeWithText("We are three of us").assertIsDisplayed()
        onNodeWithContentDescription("Stop dictating").performClick()
        onNodeWithContentDescription("Send").performClick()

        onNodeWithText("I found nothing to add", substring = true).assertExists()
    }

    @Test
    fun aQuestionWithoutFreeTextCannotBeTyped() = runComposeUiTest {
        plan(ScriptedAssistantRepository(listOf(InterviewStep.Ask(rooms))))

        onNodeWithText("Which rooms?").assertIsDisplayed()
        onNode(hasSetTextAction()).assertDoesNotExist()
        onNodeWithContentDescription("Dictate").assertDoesNotExist()
    }

    @Test
    fun anAssistantThatIsNotAvailableSaysSoAndOffersToTryAgain() = runComposeUiTest {
        plan(
            ScriptedAssistantRepository(
                steps = listOf(InterviewStep.Ask(who)),
                failures = mapOf(0 to AssistantException(AssistantError.UNAVAILABLE)),
            ),
        )

        onNodeWithText("The assistant is not available").assertIsDisplayed()
        onNodeWithText("Try again").performClick()

        onNodeWithText("Who lives there?").assertIsDisplayed()
        onNodeWithText("The assistant is not available").assertDoesNotExist()
    }

    @Test
    fun aRefusalCannotBeTriedAgain() = runComposeUiTest {
        plan(
            ScriptedAssistantRepository(
                steps = emptyList(),
                failures = mapOf(0 to AssistantException(AssistantError.QUOTA_EXCEEDED)),
            ),
        )

        onNodeWithText("That's all for now").assertIsDisplayed()
        onNodeWithText("Try again").assertDoesNotExist()
        // Nothing to send: the only way on is to stop.
        onNodeWithContentDescription("Send").assertDoesNotExist()
        onNodeWithContentDescription("Stop").assertIsEnabled()
    }

    @Test
    fun withoutTheConsentThePageIsItsNoticeAndAcceptingOpensTheChat() = runComposeUiTest {
        val assistant = ScriptedAssistantRepository(listOf(InterviewStep.Ask(who)))
        val fresh = InMemoryAuthRepository().apply { runBlocking { register("bo@orbit.app", "secret", "Bo") } }
        show(assistant, auth = fresh)

        onNodeWithText("Before the assistant starts").performScrollTo().assertIsDisplayed()
        onNodeWithText("What needs doing?").assertDoesNotExist()
        onNode(hasSetTextAction()).assertDoesNotExist()

        onNodeWithText("Accept").performClick()

        onNodeWithText("Before the assistant starts").assertDoesNotExist()
        onNodeWithText("What needs doing?").performScrollTo().assertIsDisplayed()
        assertTrue(runBlocking { fresh.session.first()!!.aiConsent })
        assertEquals(0, assistant.lines.size)
    }

    @Test
    fun aRemovalRequestShowsTheProposalAndDeletesWhatStaysTicked() = runComposeUiTest {
        val (bins, plants) = runBlocking { items.create("space-1", NewItem("Bins")) to items.create("space-1", NewItem("Plants")) }
        val removal = InterviewStep.RemovalReady(listOf(Removal(bins, "Bins", "Not done since March"), Removal(plants, "Plants", "")))
        plan(ScriptedAssistantRepository(listOf(InterviewStep.Ask(who), removal)))

        onNodeWithText("Family").performClick()
        onNodeWithContentDescription("Send").performClick()

        onNodeWithText("Remove these?").assertIsDisplayed()
        onNodeWithText("Not done since March").assertIsDisplayed()
        onNodeWithText("Delete 2 items").assertIsEnabled()
        onNodeWithContentDescription("Keep Plants").performScrollTo().performClick()
        onNodeWithText("Delete 1 item").performScrollTo().performClick()

        onNodeWithText("What needs doing?").assertExists()
        assertEquals(listOf("Plants"), runBlocking { items.observeItems("space-1").first() }.map { it.title })
    }

    @Test
    fun aProposalOfNothingSaysSoAndOffersNoDelete() = runComposeUiTest {
        plan(ScriptedAssistantRepository(listOf(InterviewStep.Ask(who), InterviewStep.RemovalReady(emptyList()))))

        onNodeWithText("Family").performClick()
        onNodeWithContentDescription("Send").performClick()

        onNodeWithText("The assistant found nothing", substring = true).assertIsDisplayed()
        onNodeWithText("Delete", substring = true).assertDoesNotExist()
    }
}
