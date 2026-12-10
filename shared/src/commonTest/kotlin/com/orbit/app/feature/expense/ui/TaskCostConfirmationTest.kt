package com.orbit.app.feature.expense.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.core.deviceMoneyLocale
import com.orbit.app.core.moneyInput
import com.orbit.app.domain.model.Cost
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Role
import com.orbit.app.feature.expense.ExpenseViewModel
import com.orbit.app.testing.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class TaskCostConfirmationTest : ComposeTest() {
    @Test
    fun backFromANewTasksCostDoesNotConfirmTheDraft() = runComposeUiTest {
        val auth = InMemoryAuthRepository().apply { runBlocking { signIn("ana", "secret") } }
        val items = InMemoryItemRepository(auth)
        val ledger = InMemoryExpenseRepository(auth)
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER)
        val model =
            ExpenseViewModel("space-1", "", "", "null", ledger, spaces, auth, items, FakeReceiptTextRecognizer())
        var handed = false
        var left = false
        setContent {
            OrbitTheme {
                ExpenseScreen(
                    "space-1",
                    "",
                    { left = true },
                    draftCost = "null",
                    onCostPlanned = { handed = true },
                    viewModel = model
                )
            }
        }
        onNode(hasSetTextAction() and hasContentDescription("Amount")).performScrollTo()
            .performTextInput(moneyInput(1000, deviceMoneyLocale()))
        onNodeWithContentDescription("Back").performClick()
        assertTrue(left)
        assertFalse(handed)
        assertTrue(runBlocking { items.observeItems("space-1").first().isEmpty() })
        assertTrue(runBlocking { ledger.observeExpenses("space-1").first().isEmpty() })
    }

    @Test
    fun aPendingTaskCostCannotBeClosedAndFailureKeepsTheAmountForRetry() = runComposeUiTest {
        val auth = InMemoryAuthRepository().apply { runBlocking { signIn("ana", "secret") } }
        val items = InMemoryItemRepository(auth)
        val ledger = InMemoryExpenseRepository(auth)
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER)
        val id = runBlocking { items.create("space-1", NewItem("Bins")) }
        val gate = CompletableDeferred<Unit>()
        var fail = true
        val controlled =
            ControlledItemRepository(items).apply { beforeWrite = { gate.await(); if (fail) error("Write failed") } }
        val model =
            ExpenseViewModel("space-1", "", id, "", ledger, spaces, auth, controlled, FakeReceiptTextRecognizer())
        var left = false
        setContent { OrbitTheme { ExpenseScreen("space-1", "", { left = true }, itemId = id, viewModel = model) } }
        onNode(hasSetTextAction() and hasContentDescription("Amount")).performScrollTo()
            .performTextInput(moneyInput(1000, deviceMoneyLocale()))
        onNodeWithText("Save").performClick()
        onNodeWithContentDescription("Back").performClick()
        assertFalse(left)
        runOnIdle { model.save() }
        assertEquals(1, controlled.writes.size)
        runOnIdle { gate.complete(Unit) }
        waitForIdle()
        assertTrue(model.uiState.value.failed)
        assertEquals(1000L, model.uiState.value.cents)
        assertFalse(left)
        runOnIdle { fail = false; model.save() }
        waitForIdle()
        assertTrue(left)
        assertTrue(runBlocking { ledger.observeExpenses("space-1").first().isEmpty() })
    }

    @Test
    fun aPendingCostRemovalCannotBeDismissedAndFailureCanBeRetried() = runComposeUiTest {
        val auth = InMemoryAuthRepository().apply { runBlocking { signIn("ana", "secret") } }
        val items = InMemoryItemRepository(auth)
        val ledger = InMemoryExpenseRepository(auth)
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER)
        val original = Cost("ana", mapOf("ana" to 1000L))
        val id = runBlocking { items.create("space-1", NewItem("Bins", modules = ItemModules(cost = original))) }
        val gate = CompletableDeferred<Unit>()
        var fail = true
        val controlled = ControlledItemRepository(items).apply {
            beforeWrite = { gate.await(); if (fail) error("Write failed") }
        }
        val model =
            ExpenseViewModel("space-1", "", id, "", ledger, spaces, auth, controlled, FakeReceiptTextRecognizer())
        var left = false
        setContent { OrbitTheme { ExpenseScreen("space-1", "", { left = true }, itemId = id, viewModel = model) } }
        onNodeWithContentDescription("Delete").performClick()
        onNodeWithText("Remove").performScrollTo().performClick()
        onNodeWithContentDescription("Close").assertIsNotEnabled()
        runOnIdle { model.dismissDelete(); model.delete() }
        assertTrue(model.uiState.value.deleteOpen)
        assertEquals(1, controlled.writes.size)
        runOnIdle { gate.complete(Unit) }
        waitForIdle()
        assertTrue(model.uiState.value.failed)
        onNodeWithText("Could not save the change. Try again.").performScrollTo().assertIsDisplayed()
        onNodeWithContentDescription("Close").performScrollTo().assertIsEnabled()
        assertEquals(original, runBlocking { items.observeItems("space-1").first().single().modules.cost })
        assertFalse(left)
        runOnIdle { fail = false; model.delete() }
        waitForIdle()
        assertTrue(left)
        assertNull(runBlocking { items.observeItems("space-1").first().single().modules.cost })
        assertTrue(runBlocking { ledger.observeExpenses("space-1").first().isEmpty() })
    }
}
