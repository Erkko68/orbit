package com.orbit.app.feature.spacehome.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Schedule
import com.orbit.app.feature.spacehome.SpaceHomeViewModel
import com.orbit.app.testing.FakeConnectivity
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemoryLastSpaceRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.hasClickLabel
import com.orbit.app.testing.startTestKoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import org.koin.core.context.stopKoin
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

@OptIn(ExperimentalTestApi::class)
class SpaceHomeScreenTest : ComposeTest() {
    private val auth = InMemoryAuthRepository()
    private val spaces = InMemorySpaceRepository(auth)
    private val items = InMemoryItemRepository(auth)
    private val connectivity = FakeConnectivity()
    private val viewModel =
        SpaceHomeViewModel("space-1", spaces, items, InMemoryLastSpaceRepository(), auth, connectivity)
    private var settingsOpened = 0

    // The items get their view models from Koin.
    @BeforeTest
    fun startDi() {
        startTestKoin(auth, spaces, items)
    }

    @AfterTest
    fun stopDi() {
        stopKoin()
    }

    private fun ComposeUiTest.showTheSpace() = setContent {
        OrbitTheme {
            SpaceHomeScreen(
                "space-1",
                onBack = {},
                onOpenAccount = {},
                onOpenItem = {},
                onNewItem = {},
                onOpenAssistant = {},
                onOpenSettings = { settingsOpened++ },
                viewModel = viewModel,
            )
        }
    }

    @Test
    fun opensOnCalendarWithItsHeadlineAndTheAgenda() = runComposeUiTest {
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            spaces.createSpace("Flat 4B", accent = 0)
        }
        showTheSpace()

        onNodeWithText("Calendar").assertIsSelected()
        onNodeWithText("Nothing in orbit yet").assertIsDisplayed()
        onNodeWithText("Month").assertIsSelected()
        onNodeWithText("Nothing on this day").performScrollTo().assertIsDisplayed()

        onNodeWithText("List").performScrollTo().performClick().assertIsSelected()
        onNodeWithText("Nothing scheduled this week").performScrollTo().assertIsDisplayed()
        onAllNodes(hasClickLabel("Space settings")).onFirst().assertIsDisplayed()
    }

    @Test
    fun theCalendarListsTheDayPickedAndOpensItsItems() = runComposeUiTest {
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            val id = spaces.createSpace("Flat 4B", accent = 0)
            items.create(id, NewItem("Take the bins out", modules = ItemModules(schedule = Schedule(today))))
        }
        val opened = mutableListOf<String>()
        setContent {
            OrbitTheme {
                SpaceHomeScreen(
                    "space-1",
                    onBack = {},
                    onOpenAccount = {},
                    onOpenItem = { opened += it },
                    onNewItem = {},
                    onOpenAssistant = {},
                    onOpenSettings = {},
                    viewModel = viewModel,
                )
            }
        }

        onNodeWithText("Take the bins out").performScrollTo().performClick()
        onNodeWithText("List").performScrollTo().performClick()
        onNodeWithText("Take the bins out").performScrollTo().assertIsDisplayed()

        assertEquals(listOf("item-1"), opened)
    }

    @Test
    fun theFacesAndTheSettingsButtonOpenTheSettings() = runComposeUiTest {
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            spaces.createSpace("Flat 4B", accent = 0)
        }
        showTheSpace()

        onNode(hasClickLabel("Space settings")).performClick()
        onNodeWithContentDescription("Space settings").performClick()

        assertEquals(2, settingsOpened)
    }

    @Test
    fun theBarSwitchesBetweenTheDestinations() = runComposeUiTest {
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            spaces.createSpace("Flat 4B", accent = 0)
        }
        showTheSpace()
        onNodeWithContentDescription("Add").assertIsDisplayed()

        onAllNodesWithText("Tasks")[0].performClick()
        onNodeWithText("No items yet").assertIsDisplayed()
        onNodeWithContentDescription("Add").assertIsDisplayed()

        onNode(hasText("Expenses") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            .performClick().assertIsSelected()
        onNode(hasText("Ana López") and hasText("You're settled up")).performScrollTo().assertIsDisplayed()
        onNodeWithText("No expenses yet").performScrollTo().assertIsDisplayed()
        onNodeWithContentDescription("Add expense").assertIsDisplayed()

        onNodeWithText("Calendar").performClick().assertIsSelected()
        onNodeWithText("No expenses yet").assertDoesNotExist()
    }

    @Test
    fun theItemsKeepTheirFilterAcrossDestinations() = runComposeUiTest {
        showTheSpace()
        onAllNodesWithText("Tasks")[0].performClick()
        onNodeWithText("Type: All").performScrollTo().performClick()
        onNodeWithText("Lists").performScrollTo().performClick()

        onNodeWithText("Expenses").performClick()
        onAllNodesWithText("Tasks")[0].performClick()

        onNodeWithText("Type: Lists").performScrollTo().assertIsSelected()
    }

    @Test
    fun hasTheTopBarActions() = runComposeUiTest {
        var backs = 0
        var accounts = 0
        setContent {
            OrbitTheme {
                SpaceHomeScreen(
                    "space-1",
                    onBack = { backs++ },
                    onOpenAccount = { accounts++ },
                    onOpenItem = {},
                    onNewItem = {},
                    onOpenAssistant = {},
                    onOpenSettings = {},
                    viewModel = viewModel,
                )
            }
        }
        onNodeWithContentDescription("Account").performClick()
        assertEquals(1, accounts)
        assertEquals(0, backs)
    }

    @Test
    fun theTitleOpensTheSpaces() = runComposeUiTest {
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            spaces.createSpace("Flat 4B", accent = 0)
        }
        var backs = 0
        setContent {
            OrbitTheme {
                SpaceHomeScreen(
                    "space-1",
                    onBack = { backs++ },
                    onOpenAccount = {},
                    onOpenItem = {},
                    onNewItem = {},
                    onOpenAssistant = {},
                    onOpenSettings = {},
                    viewModel = viewModel,
                )
            }
        }
        onNodeWithText("Flat 4B").performClick()

        assertEquals(1, backs)
    }

    @Test
    fun showsTheFacesOfTheMembers() = runComposeUiTest {
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            spaces.createSpace("Flat 4B", accent = 0)
        }
        showTheSpace()

        onNodeWithText("Flat 4B").assertIsDisplayed()
        onNodeWithText("1 member").assertDoesNotExist()
        onAllNodesWithText("AL").assertCountEquals(2)
    }

    @Test
    fun theAddButtonOpensANewItem() = runComposeUiTest {
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            spaces.createSpace("Flat 4B", accent = 0)
        }
        var added = 0
        setContent {
            OrbitTheme {
                SpaceHomeScreen(
                    "space-1",
                    onBack = {},
                    onOpenAccount = {},
                    onOpenItem = {},
                    onNewItem = { added++ },
                    onOpenAssistant = {},
                    onOpenSettings = {},
                    viewModel = viewModel,
                )
            }
        }
        onNodeWithContentDescription("Add").performClick()
        onNodeWithText("New task").performClick()

        assertEquals(1, added)
    }

    @Test
    fun theAddMenuOpensTheAssistant() = runComposeUiTest {
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            spaces.createSpace("Flat 4B", accent = 0)
        }
        var opened = 0
        setContent {
            OrbitTheme {
                SpaceHomeScreen(
                    "space-1",
                    onBack = {},
                    onOpenAccount = {},
                    onOpenItem = {},
                    onNewItem = {},
                    onOpenAssistant = { opened++ },
                    onOpenSettings = {},
                    viewModel = viewModel,
                )
            }
        }
        onNodeWithText("Plan with the assistant").assertDoesNotExist()
        onNodeWithContentDescription("Add").performClick()
        onNodeWithText("Plan with the assistant").performClick()

        assertEquals(1, opened)
    }

    @Test
    fun theAddMenuDisablesTheAssistantOfflineAndKeepsNewTaskAvailable() = runComposeUiTest {
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            spaces.createSpace("Flat 4B", accent = 0)
        }
        connectivity.setOnline(false)
        var added = 0
        var assistantOpened = 0
        setContent {
            OrbitTheme {
                SpaceHomeScreen(
                    "space-1",
                    onBack = {},
                    onOpenAccount = {},
                    onOpenItem = {},
                    onNewItem = { added++ },
                    onOpenAssistant = { assistantOpened++ },
                    onOpenSettings = {},
                    viewModel = viewModel,
                )
            }
        }
        onNodeWithContentDescription("Add").performClick()
        onNodeWithText("Plan with the assistant").assertIsNotEnabled().performClick()
        // Quick add and the assistant each say why they are off.
        onAllNodesWithText("The assistant needs a connection. You can still add items by hand.").assertCountEquals(2)
        assertEquals(0, assistantOpened)

        onNodeWithText("New task").assertIsEnabled().performClick()
        assertEquals(1, added)

        connectivity.setOnline(true)
        onNodeWithContentDescription("Add").performClick()
        onAllNodesWithText("The assistant needs a connection. You can still add items by hand.").assertCountEquals(0)
        onNodeWithText("Plan with the assistant").assertIsEnabled().performClick()
        assertEquals(1, assistantOpened)
    }

    @Test
    fun theAddMenuOffersQuickAddAndDisablesItOffline() = runComposeUiTest {
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            auth.acceptAiConsent()
            spaces.createSpace("Flat 4B", accent = 0)
        }
        connectivity.setOnline(false)
        setContent {
            OrbitTheme {
                SpaceHomeScreen(
                    "space-1",
                    onBack = {},
                    onOpenAccount = {},
                    onOpenItem = {},
                    onNewItem = {},
                    onOpenAssistant = {},
                    onOpenSettings = {},
                    viewModel = viewModel,
                )
            }
        }
        onNodeWithContentDescription("Add").performClick()
        onNodeWithText("New task").assertIsEnabled()
        onNodeWithText("Quick add").assertIsNotEnabled().performClick()
        assertFalse(viewModel.uiState.value.quickAddOpen, "A disabled quick add opens nothing")
        onNodeWithContentDescription("Close").performClick()

        connectivity.setOnline(true)
        onNodeWithContentDescription("Add").performClick()
        // The menu fans out upwards: the first way to add sits lowest, next to the button.
        val task = onNodeWithText("New task").getUnclippedBoundsInRoot().top
        val quick = onNodeWithText("Quick add").getUnclippedBoundsInRoot().top
        val assistant = onNodeWithText("Plan with the assistant").getUnclippedBoundsInRoot().top
        assertTrue(task > quick && quick > assistant, "New task sits lowest, then Quick add, then the assistant")
        onNodeWithText("Quick add").assertIsEnabled().performClick()

        onNodeWithText("Pay the rent on the 1st every month, 650 €").assertIsDisplayed()
        assertTrue(viewModel.uiState.value.quickAddOpen, "Quick add opens once online")
    }

    @Test
    fun theAddMenuDisablesTheAssistantWhileTheAccountHasItOffAndKeepsNewTaskAvailable() = runComposeUiTest {
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            spaces.createSpace("Flat 4B", accent = 0)
            auth.setAssistantEnabled(false)
        }
        var added = 0
        var assistantOpened = 0
        setContent {
            OrbitTheme {
                SpaceHomeScreen(
                    "space-1",
                    onBack = {},
                    onOpenAccount = {},
                    onOpenItem = {},
                    onNewItem = { added++ },
                    onOpenAssistant = { assistantOpened++ },
                    onOpenSettings = {},
                    viewModel = viewModel,
                )
            }
        }
        onNodeWithContentDescription("Add").performClick()
        onNodeWithText("Plan with the assistant").assertIsNotEnabled().performClick()
        onAllNodesWithText("The assistant is turned off in your account. You can still add items by hand.").assertCountEquals(2)
        assertEquals(0, assistantOpened)

        onNodeWithText("New task").assertIsEnabled().performClick()
        assertEquals(1, added)

        runBlocking { auth.setAssistantEnabled(true) }
        onNodeWithContentDescription("Add").performClick()
        onAllNodesWithText("The assistant is turned off in your account. You can still add items by hand.").assertCountEquals(0)
        onNodeWithText("Plan with the assistant").assertIsEnabled().performClick()
        assertEquals(1, assistantOpened)
    }

    private fun ComposeUiTest.showTheSpaceWith(onNewItem: (LocalDate?) -> Unit) = setContent {
        OrbitTheme {
            SpaceHomeScreen(
                "space-1",
                onBack = {},
                onOpenAccount = {},
                onOpenItem = {},
                onNewItem = onNewItem,
                onOpenAssistant = {},
                onOpenSettings = {},
                viewModel = viewModel,
            )
        }
    }

    private fun addTaskDueToday(): LocalDate {
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            val id = spaces.createSpace("Flat 4B", accent = 0)
            items.create(id, NewItem("Take the bins out", modules = ItemModules(schedule = Schedule(today))))
        }
        return today
    }

    /** The host window is small and the add button floats over the end of a row: press the button by its action. */
    private fun ComposeUiTest.moveTheBinsOut() {
        onNodeWithContentDescription("Move Take the bins out to another day")
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    @Test
    fun theAddButtonCreatesOnTheDayPickedInTheMonthAndOnNoneFromTheList() = runComposeUiTest {
        val today = addTaskDueToday()
        val days = mutableListOf<LocalDate?>()
        showTheSpaceWith { days += it }

        onNodeWithContentDescription("Add").performClick()
        onNodeWithText("New task").performClick()
        onNodeWithText("List").performScrollTo().performClick()
        onNodeWithContentDescription("Add").performClick()
        onNodeWithText("New task").performClick()

        assertEquals(listOf(today, null), days)
    }

    @Test
    fun aRowMovesToAnotherDayFromItsOwnButton() = runComposeUiTest {
        val today = addTaskDueToday()
        showTheSpaceWith {}

        moveTheBinsOut()
        waitForIdle()
        onNodeWithText("Move to another day").assertExists()
        onNodeWithText("Choose").performScrollTo().performClick()
        waitForIdle()

        onNodeWithText("Move to another day").assertDoesNotExist()
        assertEquals(today, runBlocking { items.observeItems("space-1").first().single().modules.schedule?.date })
    }

    @Test
    fun closingTheMoveSheetLeavesTheRowWhereItWas() = runComposeUiTest {
        addTaskDueToday()
        showTheSpaceWith {}

        moveTheBinsOut()
        onNodeWithContentDescription("Close").performClick()
        waitForIdle()

        onNodeWithText("Move to another day").assertDoesNotExist()
    }

    @Test
    fun todayBringsBackTheMonthAfterLeavingIt() = runComposeUiTest {
        addTaskDueToday()
        showTheSpaceWith {}
        onNodeWithText("Take the bins out").performScrollTo().assertIsDisplayed()

        onNodeWithContentDescription("Next month").performScrollTo().performClick()
        onNodeWithText("Take the bins out").assertDoesNotExist()
        onNodeWithText("Today").performScrollTo().performClick()

        onNodeWithText("Take the bins out").performScrollTo().assertIsDisplayed()
    }
}
