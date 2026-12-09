package com.orbit.app.feature.spacehome.expenses

import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.component.OrbitScreen
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.core.formatMoney
import com.orbit.app.domain.model.ExpenseKind
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewExpense
import com.orbit.app.domain.model.Role
import com.orbit.app.testing.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.test.Test
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.koin.core.context.stopKoin

@OptIn(ExperimentalTestApi::class)
class SpaceExpensesTabTest : ComposeTest() {
    @AfterTest
    fun stopDi() = stopKoin()

    private fun currentDate(day: Int): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault()).let {
        LocalDate(it.year, it.month, day)
    }

    @Test
    fun showsTheLedgerWithTitleTotalPayerAndDateAndOpensTheSelectedEntry() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        val ledger = InMemoryExpenseRepository(auth)
        val id = runBlocking {
            auth.register("ana", "secret", "Ana")
            spaces.createSpace("Flat", 0)
            ledger.add("space-1", NewExpense("Food", "ana", mapOf("ana" to 1240L), currentDate(4)))
        }
        val vm = SpaceExpensesViewModel("space-1", ledger, spaces, auth)
        var opened = ""
        setContent {
            OrbitTheme {
                OrbitScreen(scrollable = true) {
                    SpaceExpensesTab(
                        "space-1",
                        { opened = it },
                        viewModel = vm
                    )
                }
            }
        }
        // The day's header totals what was spent, and the row says the user paid it.
        onAllNodesWithText(formatMoney(1240, "EUR")).assertCountEquals(2)
        onNode(hasText("Food") and hasText("You paid")).performScrollTo().assertIsDisplayed()
        onNodeWithText("Food").performClick()
        assertEquals(id, opened)
    }

    @Test
    fun confirmsAPaymentAndUpdatesBalancesSuggestionsAndLedgerThenDeletionRestoresDebt() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        val ledger = InMemoryExpenseRepository(auth)
        runBlocking {
            auth.register("ana", "secret", "Ana")
            spaces.createSpace("Flat", 0)
            spaces.addMember("space-1", Member("bea", "Bea", null, Role.MEMBER))
            ledger.add("space-1", NewExpense("Food", "bea", mapOf("ana" to 1240L), currentDate(4)))
        }
        val controlled = ControlledExpenseRepository(ledger)
        startTestKoin(auth, spaces, expenses = controlled)
        val vm = SpaceExpensesViewModel("space-1", controlled, spaces, auth)
        setContent { OrbitTheme { OrbitScreen(scrollable = true) { SpaceExpensesTab("space-1", {}, viewModel = vm) } } }
        // The user's own balance opens the balances.
        onNode(hasText("You owe") and hasClickAction()).performClick()
        onNode(hasText("Ana") and hasText("You owe")).performScrollTo().assertIsDisplayed()
        onNode(hasText("Bea") and hasText("Gets back")).performScrollTo().assertIsDisplayed()
        onNodeWithText("You owe Bea").performScrollTo().assertIsDisplayed()
        onNodeWithText("Settling up").performScrollTo().assertIsDisplayed()
        onNodeWithText("Got it").performScrollTo().performClick()
        onNodeWithText("Settling up").assertDoesNotExist()
        onNodeWithContentDescription("Mark as paid: You owe Bea").performScrollTo().performClick()
        onNodeWithText("Record this payment?").assertIsDisplayed()
        runOnIdle { assertEquals(0, controlled.writes) }
        onNodeWithContentDescription("Close").performClick()
        onNodeWithText("Record this payment?").assertDoesNotExist()
        runOnIdle { assertEquals(0, controlled.writes) }
        onNodeWithContentDescription("Mark as paid: You owe Bea").performScrollTo().performClick()
        onAllNodesWithText("Mark as paid").onLast().performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000L) { onAllNodesWithText("Record this payment?").fetchSemanticsNodes().isEmpty() }
        onNodeWithText("Record this payment?").assertDoesNotExist()
        onNode(hasText("Ana") and hasText("You're settled up")).performScrollTo().assertIsDisplayed()
        onNode(hasText("Bea") and hasText("Settled up")).performScrollTo().assertIsDisplayed()
        onNodeWithText("Everyone is settled up.").performScrollTo().assertIsDisplayed()
        onNodeWithText("Expenses").performClick()
        onNodeWithText("Ana paid Bea").performScrollTo().assertIsDisplayed()
        runOnIdle {
            val entry =
                runBlocking { ledger.observeExpenses("space-1").first().single { it.kind == ExpenseKind.SETTLEMENT } }
            assertEquals(1, controlled.writes)
            assertEquals("ana", entry.paidBy)
            assertEquals(mapOf("bea" to 1240L), entry.split)
            runBlocking { ledger.delete("space-1", entry.id) }
        }
        onNodeWithText("Ana paid Bea").assertDoesNotExist()
        onNodeWithText("Balances").performClick()
        onNode(hasText("Bea") and hasText("Gets back")).performScrollTo().assertIsDisplayed()
        onNodeWithText("You owe Bea").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun failedPaymentStaysOpenAndCanBeRetried() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        val ledger = InMemoryExpenseRepository(auth)
        runBlocking {
            auth.register("ana", "secret", "Ana")
            spaces.createSpace("Flat", 0)
            spaces.addMember("space-1", Member("bea", "Bea", null, Role.MEMBER))
            ledger.add("space-1", NewExpense("Food", "bea", mapOf("ana" to 1240L), currentDate(4)))
        }
        val controlled = ControlledExpenseRepository(ledger).apply { failWrites = true }
        startTestKoin(auth, spaces, expenses = controlled)
        val vm = SpaceExpensesViewModel("space-1", controlled, spaces, auth)
        setContent { OrbitTheme { OrbitScreen(scrollable = true) { SpaceExpensesTab("space-1", {}, viewModel = vm) } } }
        onNodeWithText("Balances").performClick()
        onNodeWithContentDescription("Mark as paid: You owe Bea").performScrollTo().performClick()
        onAllNodesWithText("Mark as paid").onLast().performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000L) {
            onAllNodesWithText("Could not save the change. Try again.").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("Could not save the change. Try again.").performScrollTo().assertIsDisplayed()
        onNodeWithText("Record this payment?").assertIsDisplayed()
        runOnIdle {
            assertTrue(vm.uiState.value.balances.payments.isNotEmpty())
            controlled.failWrites = false
        }
        onAllNodesWithText("Mark as paid").onLast().performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000L) { onAllNodesWithText("Record this payment?").fetchSemanticsNodes().isEmpty() }
        onNodeWithText("Record this payment?").assertDoesNotExist()
        onNodeWithText("Everyone is settled up.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theLedgerFiltersShowExpensesOrReimbursements() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        val ledger = InMemoryExpenseRepository(auth)
        runBlocking {
            auth.register("ana", "secret", "Ana")
            spaces.createSpace("Flat", 0)
            ledger.add("space-1", NewExpense("Groceries", "ana", mapOf("ana" to 500L), currentDate(1)))
            ledger.add(
                "space-1",
                NewExpense("Reimbursement", "ana", mapOf("ana" to 300L), currentDate(2), ExpenseKind.SETTLEMENT),
            )
        }
        val vm = SpaceExpensesViewModel("space-1", ledger, spaces, auth)
        setContent { OrbitTheme { OrbitScreen(scrollable = true) { SpaceExpensesTab("space-1", {}, viewModel = vm) } } }

        onNodeWithContentDescription("Filters").performClick()
        onNodeWithText("Reimbursements").performScrollTo().performClick()
        onNodeWithText("Done").performClick()
        onNodeWithText("Groceries").assertDoesNotExist()
        onNodeWithText("Ana paid Ana").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun emptyLedgerStillShowsCurrentMembersAtZero() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        runBlocking {
            auth.register("ana", "secret", "Ana")
            spaces.createSpace("Flat", 0)
        }
        val vm = SpaceExpensesViewModel("space-1", InMemoryExpenseRepository(auth), spaces, auth)
        var added = false
        setContent {
            OrbitTheme {
                OrbitScreen(scrollable = true) {
                    SpaceExpensesTab("space-1", {}, viewModel = vm, onNewExpense = { added = true })
                }
            }
        }
        onNodeWithText("No expenses yet").performScrollTo().assertIsDisplayed()
        onNodeWithText("New expense").performScrollTo().performClick()
        assertTrue(added)
        onNodeWithText("Balances").performClick()
        onNode(hasText("Ana") and hasText("You're settled up")).performScrollTo().assertIsDisplayed()
        onAllNodesWithText(formatMoney(0, "EUR")).onFirst().assertIsDisplayed()
        onNodeWithText("Everyone is settled up.").performScrollTo().assertIsDisplayed()
        onNodeWithContentDescription("Mark as paid", substring = true).assertDoesNotExist()
    }

    @Test
    fun moneyOwedToTheUserIsShownWithoutAnythingToConfirm() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        val ledger = InMemoryExpenseRepository(auth)
        runBlocking {
            auth.register("ana", "secret", "Ana")
            spaces.createSpace("Flat", 0)
            spaces.addMember("space-1", Member("bea", "Bea", null, Role.MEMBER))
            ledger.add("space-1", NewExpense("Food", "ana", mapOf("bea" to 1240L), currentDate(4)))
        }
        startTestKoin(auth, spaces, expenses = ledger)
        val vm = SpaceExpensesViewModel("space-1", ledger, spaces, auth)
        setContent { OrbitTheme { OrbitScreen(scrollable = true) { SpaceExpensesTab("space-1", {}, viewModel = vm) } } }
        onNodeWithText("Balances").performClick()
        onNodeWithText("Bea owes you").performScrollTo().assertIsDisplayed()
        onNodeWithText("Pay").assertDoesNotExist()
        onNodeWithContentDescription("Mark as paid", substring = true).assertDoesNotExist()
        runOnIdle {
            vm.requestSettlement(vm.uiState.value.balances.payments.single())
            assertEquals(null, vm.uiState.value.pendingPayment)
        }
    }
}
