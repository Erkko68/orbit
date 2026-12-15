package com.orbit.app.feature.spacehome.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.NewItem
import com.orbit.app.testing.FakeConnectivity
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.hasClickLabel
import com.orbit.app.testing.startTestKoin
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import org.koin.core.context.stopKoin

@OptIn(ExperimentalTestApi::class)
class SpaceHomeScreenTest : ComposeTest() {
    private val auth = InMemoryAuthRepository()
    private val spaces = InMemorySpaceRepository(auth)
    private val items = InMemoryItemRepository(auth)
    private val connectivity = FakeConnectivity()
    private val spaceId = runBlocking {
        auth.register("ana@orbit.app", "secret", displayName = "Ana López")
        spaces.createSpace("Flat 4B", accent = 0)
    }
    private val opened = mutableListOf<String>()

    // The destinations get their view models from Koin.
    @BeforeTest
    fun startDi() {
        startTestKoin(auth, spaces, items, connectivity = connectivity)
    }

    @AfterTest
    fun stopDi() {
        stopKoin()
    }

    private fun ComposeUiTest.showTheSpace() = setContent {
        OrbitTheme {
            SpaceHomeScreen(
                spaceId,
                onBack = { opened += "spaces" },
                onOpenAccount = { opened += "account" },
                onOpenItem = { opened += it },
                onNewItem = { opened += "new item" },
                onOpenCompleted = { opened += "completed" },
                onOpenSettings = { opened += "settings" },
                onNewExpense = { opened += "new expense" },
                onScanReceipt = { opened += "scan" },
            )
        }
    }

    private fun tab(name: String) =
        hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    @Test
    fun opensOnTasksBetweenTheOtherTwo() = runComposeUiTest {
        showTheSpace()

        onNode(tab("Tasks")).assertIsSelected()
        onNodeWithText("0 to do").assertIsDisplayed()
        val places = listOf("Assistant", "Tasks", "Expenses").map { onNode(tab(it)).fetchSemanticsNode().boundsInRoot.left }
        assertEquals(places.sorted(), places)
        onNodeWithContentDescription("New task").performClick()
        onNodeWithContentDescription("Completed").performClick()
        assertEquals(listOf("new item", "completed"), opened)
    }

    @Test
    fun theBarSwitchesBetweenTheDestinationsWhichKeepTheirState() = runComposeUiTest {
        showTheSpace()
        onNodeWithContentDescription("Show the calendar").performClick()

        onNode(tab("Assistant")).performClick().assertIsSelected()
        onNodeWithText("What needs doing?").performScrollTo().assertIsDisplayed()
        onNodeWithContentDescription("New task").assertDoesNotExist()

        onNode(tab("Expenses")).performClick().assertIsSelected()
        onNodeWithText("You're settled up").assertIsDisplayed()

        onNode(tab("Tasks")).performClick()
        onNodeWithContentDescription("Show the list").assertIsDisplayed()
    }

    @Test
    fun aSwipeMovesToTheDestinationBesideAndTheBarFollows() = runComposeUiTest {
        showTheSpace()

        onRoot().performTouchInput { swipeLeft() }
        onNode(tab("Expenses")).assertIsSelected()
        onNodeWithText("You're settled up").assertIsDisplayed()

        onRoot().performTouchInput { swipeRight() }
        onRoot().performTouchInput { swipeRight() }
        onNode(tab("Assistant")).assertIsSelected()
        onNodeWithText("What needs doing?").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theTopBarOpensTheSpacesTheSettingsAndTheAccount() = runComposeUiTest {
        showTheSpace()

        onNodeWithText("Flat 4B").performClick()
        onNode(hasClickLabel("Space settings")).performClick()
        onNodeWithContentDescription("Space settings").performClick()
        onNodeWithContentDescription("Account").performClick()

        assertEquals(listOf("spaces", "settings", "settings", "account"), opened)
    }

    @Test
    fun expensesAddAnExpenseOrStartFromAReceipt() = runComposeUiTest {
        showTheSpace()
        onNode(tab("Expenses")).performClick()
        onNodeWithContentDescription("New expense").performClick()
        onNodeWithContentDescription("Scan receipt").performClick()

        assertEquals(listOf("new expense", "scan"), opened)
    }

    @Test
    fun tidyUpOpensFromTheAssistantAndProposesWhatRepeats() = runComposeUiTest {
        runBlocking { repeat(2) { items.create(spaceId, NewItem("Bins")) } }
        showTheSpace()
        onNode(tab("Assistant")).performClick()
        onNodeWithText("Tidy up").performScrollTo().performClick()

        onNodeWithText("Delete 1 item").assertExists()
    }

    @Test
    fun offlineTheAssistantSaysWhyAndTasksStillAdd() = runComposeUiTest {
        connectivity.setOnline(false)
        showTheSpace()
        onNode(tab("Assistant")).performClick()
        onNodeWithText("The assistant needs a connection. You can still add items by hand.").performScrollTo().assertIsDisplayed()
        onNodeWithContentDescription("Send").assertIsNotEnabled()

        onNode(tab("Tasks")).performClick()
        onNodeWithContentDescription("New task").performClick()
        assertEquals(listOf("new item"), opened)
    }

    @Test
    fun theAssistantTurnedOffSaysSo() = runComposeUiTest {
        runBlocking { auth.setAssistantEnabled(false) }
        showTheSpace()
        onNode(tab("Assistant")).performClick()

        onNodeWithText("The assistant is turned off", substring = true).performScrollTo().assertIsDisplayed()
    }
}
