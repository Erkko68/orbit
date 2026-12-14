package com.orbit.app.feature.spacehome.expenses

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.core.formatMoney
import com.orbit.app.domain.model.ExpenseKind
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewExpense
import com.orbit.app.domain.model.Role
import com.orbit.app.testing.ControlledExpenseRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryExpenseRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.startTestKoin
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import org.koin.core.context.stopKoin

@OptIn(ExperimentalTestApi::class)
class SpaceExpensesTabTest : ComposeTest() {
    @AfterTest
    fun stopDi() = stopKoin()

    /** The list only composes what is on screen. */
    private fun ComposeUiTest.scrollTo(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        onNode(hasScrollToNodeAction()).performScrollToNode(matcher)
        return onNode(matcher)
    }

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
                SpaceExpensesTab("space-1", {}, {}, { opened = it }, null, null, vm)
            }
        }
        scrollTo(hasText("Food") and hasText("You paid") and hasText(formatMoney(1240, "EUR"))).assertIsDisplayed()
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
        setContent { OrbitTheme { SpaceExpensesTab("space-1", {}, {}, {}, null, null, vm) } }
        onNodeWithContentDescription("Balances").performClick()
        scrollTo(hasText("Ana") and hasText("You owe")).assertIsDisplayed()
        scrollTo(hasText("Bea") and hasText("Gets back")).assertIsDisplayed()
        scrollTo(hasText("You owe Bea")).assertIsDisplayed()
        scrollTo(hasText("Settling up")).assertIsDisplayed()
        scrollTo(hasText("Got it")).performClick()
        onNodeWithText("Settling up").assertDoesNotExist()
        scrollTo(hasContentDescription("Mark as paid: You owe Bea")).performClick()
        onNodeWithText("Record this payment?").assertIsDisplayed()
        runOnIdle { assertEquals(0, controlled.writes) }
        onNodeWithContentDescription("Close").performClick()
        onNodeWithText("Record this payment?").assertDoesNotExist()
        runOnIdle { assertEquals(0, controlled.writes) }
        scrollTo(hasContentDescription("Mark as paid: You owe Bea")).performClick()
        onAllNodesWithText("Mark as paid").onLast().performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000L) { onAllNodesWithText("Record this payment?").fetchSemanticsNodes().isEmpty() }
        onNodeWithText("Record this payment?").assertDoesNotExist()
        scrollTo(hasText("Ana") and hasText("You're settled up")).assertIsDisplayed()
        scrollTo(hasText("Bea") and hasText("Settled up")).assertIsDisplayed()
        scrollTo(hasText("Everyone is settled up.")).assertIsDisplayed()
        onNodeWithContentDescription("Expenses").performClick()
        scrollTo(hasText("Ana paid Bea")).assertIsDisplayed()
        runOnIdle {
            val entry =
                runBlocking { ledger.observeExpenses("space-1").first().single { it.kind == ExpenseKind.SETTLEMENT } }
            assertEquals(1, controlled.writes)
            assertEquals("ana", entry.paidBy)
            assertEquals(mapOf("bea" to 1240L), entry.split)
            runBlocking { ledger.delete("space-1", entry.id) }
        }
        onNodeWithText("Ana paid Bea").assertDoesNotExist()
        onNodeWithContentDescription("Balances").performClick()
        scrollTo(hasText("Bea") and hasText("Gets back")).assertIsDisplayed()
        scrollTo(hasText("You owe Bea")).assertIsDisplayed()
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
        setContent { OrbitTheme { SpaceExpensesTab("space-1", {}, {}, {}, null, null, vm) } }
        onNodeWithContentDescription("Balances").performClick()
        scrollTo(hasContentDescription("Mark as paid: You owe Bea")).performClick()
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
        scrollTo(hasText("Everyone is settled up.")).assertIsDisplayed()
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
        setContent { OrbitTheme { SpaceExpensesTab("space-1", {}, {}, {}, null, null, vm) } }

        onNodeWithContentDescription("Filters").performClick()
        onNodeWithText("Reimbursements").performScrollTo().performClick()
        onNodeWithText("Done").performClick()
        onNodeWithText("Groceries").assertDoesNotExist()
        scrollTo(hasText("Ana paid Ana")).assertIsDisplayed()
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
                SpaceExpensesTab("space-1", {}, {}, {}, { added = true }, null, vm)
            }
        }
        scrollTo(hasText("No expenses yet")).assertIsDisplayed()
        onNodeWithContentDescription("New expense").performClick()
        assertTrue(added)
        onNodeWithContentDescription("Balances").performClick()
        scrollTo(hasText("Ana") and hasText("You're settled up")).assertIsDisplayed()
        onAllNodesWithText(formatMoney(0, "EUR")).onFirst().assertIsDisplayed()
        scrollTo(hasText("Everyone is settled up.")).assertIsDisplayed()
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
        setContent { OrbitTheme { SpaceExpensesTab("space-1", {}, {}, {}, null, null, vm) } }
        onNodeWithContentDescription("Balances").performClick()
        scrollTo(hasText("Bea owes you")).assertIsDisplayed()
        onNodeWithContentDescription("Mark as paid", substring = true).assertDoesNotExist()
        runOnIdle {
            vm.requestSettlement(vm.uiState.value.balances.payments.single())
            assertEquals(null, vm.uiState.value.pendingPayment)
        }
    }
}
