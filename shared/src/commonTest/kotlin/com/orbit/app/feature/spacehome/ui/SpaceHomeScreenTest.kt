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
import com.orbit.app.testing.FakeReceiptTextRecognizer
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
        SpaceHomeViewModel("space-1", spaces, items, InMemoryLastSpaceRepository(), auth, connectivity, FakeReceiptTextRecognizer())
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

        // A calendar row only opens its item: it has no check to complete it by mistake.
        onNodeWithContentDescription("Complete Take the bins out").assertDoesNotExist()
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
        onNodeWithContentDescription("Add on", substring = true).assertIsDisplayed()

        onAllNodesWithText("Tasks")[0].performClick()
        onNodeWithText("No items yet").assertIsDisplayed()
        onNodeWithContentDescription("New task").assertIsDisplayed()

        onNode(hasText("Expenses") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            .performClick().assertIsSelected()
        onNodeWithText("You're settled up").performScrollTo().assertIsDisplayed()
        onNodeWithText("No expenses yet").performScrollTo().assertIsDisplayed()
        onNodeWithContentDescription("New expense").assertIsDisplayed()

        onNodeWithText("Calendar").performClick().assertIsSelected()
        onNodeWithText("No expenses yet").assertDoesNotExist()
    }

    @Test
    fun theItemsKeepTheirFilterAcrossDestinations() = runComposeUiTest {
        showTheSpace()
        onAllNodesWithText("Tasks")[0].performClick()
        onNodeWithContentDescription("Filters").performScrollTo().performClick()
        onNodeWithText("Lists").performScrollTo().performClick()
        onNodeWithText("Done").performClick()

        onNodeWithText("Expenses").performClick()
        onAllNodesWithText("Tasks")[0].performClick()

        onNodeWithContentDescription("Filters · 1").performScrollTo().assertIsDisplayed()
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
    fun theAddButtonSaysWhatItAddsAndAddsInOneTap() = runComposeUiTest {
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            spaces.createSpace("Flat 4B", accent = 0)
        }
        var added = 0
        showTheSpaceWith { added++ }

        onNodeWithContentDescription("Add on", substring = true).performClick()
        onNodeWithText("Tasks").performClick()
        onNodeWithContentDescription("New task").performClick()

        assertEquals(2, added)
    }

    @Test
    fun theSmallButtonOpensQuickAddWithTheAssistantUnderIt() = runComposeUiTest {
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            auth.acceptAiConsent()
            spaces.createSpace("Flat 4B", accent = 0)
        }
        var opened = 0
        showTheSpaceWith(onOpenAssistant = { opened++ }) {}

        onNodeWithContentDescription("Quick add or plan with the assistant").performClick()
        onNodeWithText("Pay the rent on the 1st every month, 650 €").assertIsDisplayed()
        onNodeWithText("Plan with the assistant").performScrollTo().performClick()

        assertEquals(1, opened)
        assertFalse(viewModel.uiState.value.quickAddOpen)
    }

    @Test
    fun tidyUpOpensFromQuickAddAndProposesWhatRepeats() = runComposeUiTest {
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            auth.acceptAiConsent()
            val spaceId = spaces.createSpace("Flat 4B", accent = 0)
            repeat(2) { items.create(spaceId, NewItem("Bins")) }
        }
        showTheSpaceWith {}

        onNodeWithContentDescription("Quick add or plan with the assistant").performClick()
        onNodeWithText("Tidy up").performScrollTo().performClick()

        onNodeWithText("Delete 1 item").assertExists()
        assertFalse(viewModel.uiState.value.quickAddOpen)
    }

    @Test
    fun offlineTheAssistantSaysWhyAndNewTaskStillAdds() = runComposeUiTest {
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            auth.acceptAiConsent()
            spaces.createSpace("Flat 4B", accent = 0)
        }
        connectivity.setOnline(false)
        var added = 0
        var opened = 0
        showTheSpaceWith(onOpenAssistant = { opened++ }) { added++ }

        onNodeWithContentDescription("Quick add or plan with the assistant").performClick()
        onNodeWithText("The assistant needs a connection. You can still add items by hand.")
            .performScrollTo().assertIsDisplayed()
        onNodeWithText("Plan with the assistant").performScrollTo().performClick()
        assertEquals(0, opened)
        onNodeWithContentDescription("Close").performClick()

        onNodeWithContentDescription("Add on", substring = true).performClick()
        assertEquals(1, added)
    }

    @Test
    fun theAssistantTurnedOffLeavesOnlyTheButtonThatAdds() = runComposeUiTest {
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            spaces.createSpace("Flat 4B", accent = 0)
            auth.setAssistantEnabled(false)
        }
        var added = 0
        showTheSpaceWith { added++ }

        onNodeWithContentDescription("Quick add or plan with the assistant").assertDoesNotExist()
        onNodeWithContentDescription("Add on", substring = true).performClick()
        assertEquals(1, added)

        runBlocking { auth.setAssistantEnabled(true) }
        onNodeWithContentDescription("Quick add or plan with the assistant").assertIsDisplayed()
    }

    @Test
    fun expensesAddAnExpenseOrStartFromAReceipt() = runComposeUiTest {
        runBlocking {
            auth.register("ana@orbit.app", "secret", displayName = "Ana López")
            spaces.createSpace("Flat 4B", accent = 0)
        }
        var expenses = 0
        var scans = 0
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
                    onNewExpense = { expenses++ },
                    onScanReceipt = { scans++ },
                    viewModel = viewModel,
                )
            }
        }
        onNodeWithText("Expenses").performClick()
        onNodeWithContentDescription("New expense").performClick()
        onNodeWithContentDescription("Scan receipt").performClick()

        assertEquals(1, expenses)
        assertEquals(1, scans)
    }

    private fun ComposeUiTest.showTheSpaceWith(
        onOpenAssistant: () -> Unit = {},
        onNewItem: (LocalDate?) -> Unit,
    ) = setContent {
        OrbitTheme {
            SpaceHomeScreen(
                "space-1",
                onBack = {},
                onOpenAccount = {},
                onOpenItem = {},
                onNewItem = onNewItem,
                onOpenAssistant = onOpenAssistant,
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

    @Test
    fun theAddButtonCreatesOnTheDayPickedInTheMonthAndOnNoneFromTheList() = runComposeUiTest {
        val today = addTaskDueToday()
        val days = mutableListOf<LocalDate?>()
        showTheSpaceWith { days += it }

        onNodeWithContentDescription("Add on", substring = true).performClick()
        onNodeWithText("List").performScrollTo().performClick()
        onNodeWithContentDescription("New task").performClick()

        assertEquals(listOf(today, null), days)
    }

    @Test
    fun todayBringsBackTheMonthAfterLeavingIt() = runComposeUiTest {
        addTaskDueToday()
        showTheSpaceWith {}
        onNodeWithText("Take the bins out").performScrollTo().assertIsDisplayed()

        onNodeWithContentDescription("Next month").performScrollTo().performClick()
        onNodeWithText("Take the bins out").assertDoesNotExist()
        onNodeWithContentDescription("Today").performScrollTo().performClick()

        onNodeWithText("Take the bins out").performScrollTo().assertIsDisplayed()
    }
}
