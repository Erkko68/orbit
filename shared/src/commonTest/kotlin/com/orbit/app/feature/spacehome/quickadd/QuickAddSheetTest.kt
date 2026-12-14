package com.orbit.app.feature.spacehome.quickadd

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.PlanDraft
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.AssistantException
import com.orbit.app.domain.model.NewItem
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.ScriptedAssistantRepository
import com.orbit.app.testing.startTestKoin
import kotlinx.coroutines.runBlocking
import org.koin.core.context.stopKoin
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class QuickAddSheetTest : ComposeTest() {
    private val draft = PlanDraft()
    private val results = mutableListOf<QuickAddResult>()
    private var byHand = 0
    private var tidyUps = 0

    @AfterTest
    fun tearDown() {
        stopKoin()
    }

    private fun ComposeUiTest.show(assistant: ScriptedAssistantRepository, consented: Boolean = true) {
        val auth = InMemoryAuthRepository().apply {
            runBlocking {
                register("ana@orbit.app", "secret", "Ana López")
                if (consented) acceptAiConsent()
            }
        }
        startTestKoin(auth = auth, spaces = InMemorySpaceRepository(auth), assistant = assistant)
        setContent {
            OrbitTheme {
                QuickAddSheet(
                    spaceId = "space-1",
                    onDismiss = {},
                    onAddByHand = { byHand++ },
                    onResult = { results += it },
                    onOpenAssistant = {},
                    onTidyUp = { tidyUps++ },
                    assistantUnavailable = null,
                    viewModel = QuickAddViewModel("space-1", assistant, draft),
                )
            }
        }
    }

    @Test
    fun aLineTurnedIntoOneItemOpensItsProposal() = runComposeUiTest {
        val assistant = ScriptedAssistantRepository(emptyList(), quickAdds = listOf(listOf(NewItem("Pay the rent"))))
        show(assistant)

        onNodeWithText("Add").performScrollTo().assertIsNotEnabled()
        onNodeWithText("Pay the rent on the 1st every month, 650 €").performTextInput("rent on the 1st, 650")
        onNodeWithText("Add").performScrollTo().performClick()

        waitUntil { results.isNotEmpty() }
        assertEquals(listOf<QuickAddResult>(QuickAddResult.One(draft.review.value!!.proposals.single().id)), results)
        assertEquals(listOf("rent on the 1st, 650"), assistant.lines)
    }

    @Test
    fun nothingFoundSaysSoAndOffersToAddByHand() = runComposeUiTest {
        show(ScriptedAssistantRepository(emptyList(), quickAdds = listOf(emptyList())))

        onNodeWithText("Pay the rent on the 1st every month, 650 €").performTextInput("hello")
        onNodeWithText("Add").performScrollTo().performClick()

        onNodeWithText("The assistant found nothing to add", substring = true).performScrollTo().assertIsDisplayed()
        onNodeWithText("Add by hand").performScrollTo().performClick()
        assertEquals(1, byHand)
        assertTrue(results.isEmpty())
    }

    @Test
    fun aRefusalSaysWhyAndOnlyLeavesTheManualPath() = runComposeUiTest {
        val failures = mapOf(0 to AssistantException(AssistantError.DISABLED))
        show(ScriptedAssistantRepository(emptyList(), quickAddFailures = failures))

        onNodeWithText("Pay the rent on the 1st every month, 650 €").performTextInput("rent")
        onNodeWithText("Add").performScrollTo().performClick()

        onNodeWithText("The assistant is switched off").performScrollTo().assertIsDisplayed()
        onNodeWithText("It is off for everyone for now. You can still add it by hand.").performScrollTo().assertIsDisplayed()
        onNodeWithText("Add").performScrollTo().assertIsNotEnabled()
        onNodeWithText("Add by hand").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun decliningTheConsentIsTheManualPathAndSendsNothing() = runComposeUiTest {
        val assistant = ScriptedAssistantRepository(emptyList(), quickAdds = listOf(listOf(NewItem("Rent"))))
        show(assistant, consented = false)

        onNodeWithText("Set up by hand").performScrollTo().performClick()

        waitForIdle()
        assertEquals(1, byHand)
        assertTrue(assistant.lines.isEmpty())
    }

    @Test
    fun tidyUpIsUnderTheAssistant() = runComposeUiTest {
        show(ScriptedAssistantRepository(emptyList()))

        onNodeWithText("Tidy up").performScrollTo().performClick()

        assertEquals(1, tidyUps)
    }
}
