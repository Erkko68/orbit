package com.orbit.app.feature.expense.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.core.deviceMoneyLocale
import com.orbit.app.core.formatMoney
import com.orbit.app.core.moneyInput
import com.orbit.app.core.receipt.ReceiptImage
import com.orbit.app.core.receipt.ReceiptPick
import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.NewExpense
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.Space
import com.orbit.app.domain.model.Role
import com.orbit.app.feature.expense.ExpenseViewModel
import com.orbit.app.testing.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse

@OptIn(ExperimentalTestApi::class)
class ExpenseScreenTest : ComposeTest() {
    @Test
    fun planningACostShowsTheItemsTitleWithoutADateAndSavesToTheItem() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val items = InMemoryItemRepository(auth)
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER)
        val ledger = InMemoryExpenseRepository(auth)
        val itemId = runBlocking { auth.signIn("ana", "secret"); items.create("space-1", NewItem("Weekly detergent")) }
        val vm = ExpenseViewModel("space-1", "", itemId, "", ledger, spaces, auth, items, FakeReceiptTextRecognizer())
        var closed = false
        setContent { OrbitTheme { ExpenseScreen("space-1", "", { closed = true }, itemId, viewModel = vm) } }

        onNodeWithText("Weekly detergent").assertIsDisplayed()
        onNodeWithText("Added to the expenses when the item is done").assertIsDisplayed()
        onNode(hasSetTextAction() and hasContentDescription("Title")).assertDoesNotExist()
        onNodeWithText("Date").assertDoesNotExist()
        onNode(hasSetTextAction() and hasContentDescription("Amount")).performScrollTo()
            .performTextInput(moneyInput(1000, deviceMoneyLocale()))
        onNodeWithText("Save").performClick()
        waitForIdle()
        assertTrue(closed)
        assertEquals(mapOf("ana" to 500L, "bea" to 500L), runBlocking { items.observeItems("space-1").first().single().modules.cost?.split })
        assertTrue(runBlocking { ledger.observeExpenses("space-1").first().isEmpty() })
    }

    @Test
    fun anExpenseFromAnItemOpensIt() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val items = InMemoryItemRepository(auth)
        val ledger = InMemoryExpenseRepository(auth)
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER)
        val itemId = runBlocking { auth.signIn("ana", "secret"); items.create("space-1", NewItem("Weekly detergent")) }
        val expenseId = runBlocking {
            ledger.add("space-1", NewExpense("Purchase", "ana", mapOf("ana" to 1000L), LocalDate(2026, 11, 12), itemId = itemId))
        }
        val vm = ExpenseViewModel("space-1", expenseId, "", "", ledger, spaces, auth, items, FakeReceiptTextRecognizer())
        var opened: String? = null
        setContent { OrbitTheme { ExpenseScreen("space-1", expenseId, {}, onOpenItem = { opened = it }, viewModel = vm) } }
        onNodeWithText("Weekly detergent").performScrollTo().performClick()
        runOnIdle { assertEquals(itemId, opened) }
    }

    @Test
    fun narrowScreenKeepsNamesAndActionsReadableAtNormalSize() = verifyNarrowRows(1f)

    @Test
    fun narrowScreenKeepsNamesAndActionsReadableWithLargerText() = verifyNarrowRows(1.5f)

    private fun verifyNarrowRows(fontScale: Float) = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = FakeSpaceRepository(
            Space("space-1", "Flat", 0, listOf("ana", "bea")), listOf(
                Member("ana", "Valerio Bianchi", null, Role.OWNER),
                Member("bea", "Alessandra Maria", null, Role.MEMBER),
            )
        )
        val ledger = InMemoryExpenseRepository(auth)
        val id = runBlocking {
            auth.register("ana", "secret", "Valerio Bianchi")
            ledger.add(
                "space-1", NewExpense(
                    "Food", "ana", mapOf("ana" to 1600L, "bea" to 2400L),
                    LocalDate(2026, 11, 1), customAllocation = mapOf("ana" to false, "bea" to true)
                )
            )
        }
        val vm = ExpenseViewModel("space-1", id, "", "", ledger, spaces, auth, InMemoryItemRepository(auth), FakeReceiptTextRecognizer())
        setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                OrbitTheme {
                    // A narrow phone viewport, using existing tokens rather than changing the app's typography.
                    Box(Modifier.width(OrbitSpacing.xl * 10)) { ExpenseScreen("space-1", id, {}, viewModel = vm) }
                }
            }
        }
        // Main's one-line row: the undo icon sits inside the field, and the field stays on screen.
        val root = onRoot().fetchSemanticsNode().boundsInRoot
        val field = onNodeWithContentDescription("Share for Valerio Bianchi").fetchSemanticsNode().boundsInRoot
        val reset = onNodeWithContentDescription("Make Valerio Bianchi automatic").fetchSemanticsNode().boundsInRoot
        assertTrue(reset.left >= field.left && reset.right <= field.right, "The undo icon is inside the field")
        assertTrue(field.right <= root.right)
        onNodeWithContentDescription("Automatic share for Alessandra Maria").assertExists()
    }

    @Test
    fun automaticRowsStayEditableAndTheExplicitActionReleasesAManualShare() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER, "marc" to Role.MEMBER)
        val ledger = InMemoryExpenseRepository(auth)
        val locale = deviceMoneyLocale()
        runBlocking { auth.register("ana", "secret", "Ana") }
        val vm = ExpenseViewModel("space-1", "", "", "", ledger, spaces, auth, InMemoryItemRepository(auth), FakeReceiptTextRecognizer())
        setContent { OrbitTheme { ExpenseScreen("space-1", "", {}, viewModel = vm) } }
        onNode(hasSetTextAction() and hasContentDescription("Amount")).performScrollTo().performTextInput(moneyInput(4000, locale))
        onNode(hasSetTextAction() and hasContentDescription("Title")).performTextInput("Food")
        onNodeWithText("Split").performScrollTo().performClick()
        onNodeWithText("Custom amounts").performClick()
        onNodeWithContentDescription("Automatic share for ana").performScrollTo().performClick()
        assertEquals(setOf("ana", "bea", "marc"), vm.uiState.value.sharesDraft.automatic)
        onNodeWithContentDescription("Automatic share for ana").performTextInput("16")
        onNodeWithContentDescription("Make ana automatic").assertExists()
        assertEquals(mapOf("ana" to 1600L, "bea" to 1200L, "marc" to 1200L), vm.uiState.value.split)
        onNodeWithContentDescription("Automatic share for bea").performScrollTo().performTextInput("10")
        onNodeWithContentDescription("Make ana automatic").performScrollTo().performClick()
        assertEquals(setOf("ana", "marc"), vm.uiState.value.sharesDraft.automatic)
        onNodeWithContentDescription("Share for bea").performScrollTo().performTextInput("0")
        // Typing again in the same row retains focus and text while automatic neighbours update.
        assertTrue("bea" !in vm.uiState.value.sharesDraft.automatic)
        onNodeWithContentDescription("Share for bea").assertIsFocused()
        onNodeWithContentDescription("Share for bea").performTextReplacement("10")
        // Save is in the fixed bottom action, outside the scrolling form.
        onNodeWithText("Save").assertIsDisplayed().performClick()
        val saved = runBlocking { ledger.observeExpenses("space-1").first().single() }
        assertEquals(mapOf("ana" to true, "bea" to false, "marc" to true), saved.customAllocation)
    }

    @Test
    fun percentagesAndWeightsShowWhatEachPersonPays() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER, "marc" to Role.MEMBER)
        val ledger = InMemoryExpenseRepository(auth)
        val locale = deviceMoneyLocale()
        runBlocking { auth.register("ana", "secret", "Ana") }
        val vm = ExpenseViewModel("space-1", "", "", "", ledger, spaces, auth, InMemoryItemRepository(auth), FakeReceiptTextRecognizer())
        setContent { OrbitTheme { ExpenseScreen("space-1", "", {}, viewModel = vm) } }
        onNode(hasSetTextAction() and hasContentDescription("Amount")).performScrollTo().performTextInput(moneyInput(4000, locale))
        onNode(hasSetTextAction() and hasContentDescription("Title")).performTextInput("Food")
        onNodeWithText("Split").performScrollTo().performClick()
        onNodeWithText("Whole numbers, such as 2 : 1 : 1.").assertIsDisplayed()
        onNodeWithText("Weights").performClick()
        onNodeWithContentDescription("Weight for ana").performScrollTo().performTextReplacement("2")
        onNodeWithText(formatMoney(2000, "EUR")).performScrollTo().assertIsDisplayed()
        onNodeWithText("Split").performScrollTo().performClick()
        onNodeWithText("Percentages").performClick()
        onNodeWithContentDescription("Share for marc").performScrollTo().performTextReplacement("24")
        onNodeWithText("Still to assign: ${moneyInput(100, locale)}%").performScrollTo().assertIsDisplayed()
        onNodeWithText("Save").assertIsNotEnabled()
        onNodeWithContentDescription("Share for marc").performScrollTo().performTextReplacement("25")
        onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(
            mapOf("ana" to 2000L, "bea" to 1000L, "marc" to 1000L),
            runBlocking { ledger.observeExpenses("space-1").first().single().split },
        )
    }

    @Test
    fun customSharesExplainMissingAndExcessAmountsBeforeSaving() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER)
        val ledger = InMemoryExpenseRepository(auth)
        val locale = deviceMoneyLocale()
        val id = runBlocking {
            auth.register("ana", "secret", "Ana")
            ledger.add(
                "space-1",
                NewExpense("Food", "ana", mapOf("ana" to 620L, "bea" to 620L), LocalDate(2026, 11, 4)),
            )
        }
        val vm = ExpenseViewModel("space-1", id, "", "", ledger, spaces, auth, InMemoryItemRepository(auth), FakeReceiptTextRecognizer())
        setContent { OrbitTheme { ExpenseScreen("space-1", id, {}, viewModel = vm) } }
        onNodeWithText("Custom amounts").performScrollTo().assertIsDisplayed()
        onNodeWithText("Assigned ${formatMoney(1240, "EUR")} of ${formatMoney(1240, "EUR")}").performScrollTo().assertIsDisplayed()
        onAllNodes(hasSetTextAction() and hasText(moneyInput(620, locale))).onFirst()
            .performScrollTo().performTextReplacement(moneyInput(700, locale))
        onNodeWithText("Over the total by ${formatMoney(80, "EUR")}. Reduce the shares.").performScrollTo().assertIsDisplayed()
        onNodeWithText("Save").assertIsNotEnabled()
        onNode(hasSetTextAction() and hasText(moneyInput(620, locale)))
            .performScrollTo().performTextReplacement(moneyInput(300, locale))
        onNodeWithText("Assigned ${formatMoney(1000, "EUR")} of ${formatMoney(1240, "EUR")}").performScrollTo().assertIsDisplayed()
        onNodeWithText("Still to assign: ${formatMoney(240, "EUR")}").performScrollTo().assertIsDisplayed()
        onNodeWithText("Save").assertIsNotEnabled()
        onNode(hasSetTextAction() and hasText(moneyInput(300, locale)))
            .performScrollTo().performTextReplacement(moneyInput(540, locale))
        onNodeWithText("Assigned ${formatMoney(1240, "EUR")} of ${formatMoney(1240, "EUR")}").performScrollTo().assertIsDisplayed()
        onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(
            mapOf("ana" to 700L, "bea" to 540L),
            runBlocking { ledger.observeExpenses("space-1").first().single().split },
        )
    }

    @Test
    fun editsExactSharesAndDeletesOnlyAfterConfirming() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        val ledger = InMemoryExpenseRepository(auth)
        val id = runBlocking {
            auth.register("ana", "secret", "Ana")
            spaces.createSpace("Flat", 0)
            ledger.add("space-1", NewExpense("Food", "ana", mapOf("ana" to 1240L), LocalDate(2026, 11, 4)))
        }
        val vm = ExpenseViewModel("space-1", id, "", "", ledger, spaces, auth, InMemoryItemRepository(auth), FakeReceiptTextRecognizer())
        setContent { OrbitTheme { ExpenseScreen("space-1", id, {}, viewModel = vm) } }
        onNode(hasSetTextAction() and hasContentDescription("Title")).performTextReplacement("Dinner")
        onNodeWithText("Custom amounts").performScrollTo().assertIsDisplayed()
        onNodeWithContentDescription("Delete").performClick()
        onNodeWithText("Delete this entry?").assertIsDisplayed()
        assertEquals(1, runBlocking { ledger.observeExpenses("space-1").first().size })
        onNodeWithText("Delete").performScrollTo().performClick()
        waitForIdle()
        assertTrue(runBlocking { ledger.observeExpenses("space-1").first().isEmpty() })
    }

    @Test
    fun addsAnExpenseOnlyAfterSaveAndReturnsToTheLedger() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        val ledger = InMemoryExpenseRepository(auth)
        runBlocking { auth.register("ana", "secret", "Ana"); spaces.createSpace("Flat", 0) }
        val vm = ExpenseViewModel("space-1", "", "", "", ledger, spaces, auth, InMemoryItemRepository(auth), FakeReceiptTextRecognizer())
        var closed = false
        setContent { OrbitTheme { ExpenseScreen("space-1", "", { closed = true }, viewModel = vm) } }
        onNode(hasSetTextAction() and hasContentDescription("Amount")).performScrollTo()
            .performTextInput(moneyInput(1240, deviceMoneyLocale()))
        onNode(hasSetTextAction() and hasContentDescription("Title")).performTextInput("Food")
        assertTrue(runBlocking { ledger.observeExpenses("space-1").first().isEmpty() })
        onNodeWithText("Save").performClick()
        waitForIdle()
        assertTrue(closed)
        val saved = runBlocking { ledger.observeExpenses("space-1").first().single() }
        assertEquals("Food", saved.title)
        assertEquals(1240L, saved.total)
    }

    @Test
    fun showsEqualSharesUnderParticipantsAndUpdatesThemWhenSomeoneIsExcluded() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER, "marc" to Role.MEMBER)
        val ledger = InMemoryExpenseRepository(auth)
        runBlocking { auth.register("ana", "secret", "Ana") }
        val vm = ExpenseViewModel("space-1", "", "", "", ledger, spaces, auth, InMemoryItemRepository(auth), FakeReceiptTextRecognizer())
        setContent { OrbitTheme { ExpenseScreen("space-1", "", {}, viewModel = vm) } }
        onNode(hasSetTextAction() and hasContentDescription("Amount")).performScrollTo()
            .performTextInput(moneyInput(1000, deviceMoneyLocale()))
        onNodeWithText(formatMoney(334, "EUR")).performScrollTo().assertIsDisplayed()
        onAllNodesWithText(formatMoney(333, "EUR")).onFirst().performScrollTo().assertIsDisplayed()
        onNodeWithContentDescription("marc").performScrollTo().performClick()
        onAllNodesWithText(formatMoney(500, "EUR")).onFirst().performScrollTo().assertIsDisplayed()
        onNodeWithText(formatMoney(0, "EUR")).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aMemberWithoutExpensesReadsTheEntryWithNothingToChange() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = FakeSpaceRepository.withMembers(
            "ana" to Role.OWNER, "bea" to Role.MEMBER, permissions = Permissions(expenses = false),
        )
        val ledger = InMemoryExpenseRepository(auth)
        val id = runBlocking {
            auth.register("bea", "secret", "Bea")
            ledger.add("space-1", NewExpense("Dinner", "ana", mapOf("ana" to 500L, "bea" to 500L), LocalDate(2026, 11, 1)))
        }
        val vm = ExpenseViewModel("space-1", id, "", "", ledger, spaces, auth, InMemoryItemRepository(auth), FakeReceiptTextRecognizer())
        setContent { OrbitTheme { ExpenseScreen("space-1", id, {}, viewModel = vm) } }

        onNodeWithText("Dinner").assertIsDisplayed()
        onAllNodes(hasSetTextAction()).assertCountEquals(0)
        onNodeWithText("Save").assertDoesNotExist()
        onNodeWithContentDescription("Amount").performScrollTo().assertIsNotEnabled()
        onNodeWithText("Paid by").performScrollTo().assertIsDisplayed()
        for (row in listOf("Paid by", "Date", "Split")) onNode(hasText(row) and hasClickAction()).assertDoesNotExist()
        onNodeWithContentDescription("bea").performScrollTo().performClick()
        waitForIdle()
        assertEquals(setOf("ana", "bea"), vm.uiState.value.sharesDraft.selected)
    }

    @Test
    fun picksThePayerAndTheDateFromTheirSheets() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER)
        val ledger = InMemoryExpenseRepository(auth)
        runBlocking { auth.register("ana", "secret", "Ana") }
        val vm = ExpenseViewModel("space-1", "", "", "", ledger, spaces, auth, InMemoryItemRepository(auth), FakeReceiptTextRecognizer())
        setContent { OrbitTheme { ExpenseScreen("space-1", "", {}, viewModel = vm) } }
        onNode(hasText("Paid by") and hasText("ana")).performScrollTo().performClick()
        onAllNodesWithText("bea").onLast().performClick()
        waitForIdle()
        assertEquals("bea", vm.uiState.value.paidBy)
        onNodeWithText("Date").performScrollTo().performClick()
        assertTrue(vm.uiState.value.pickingDate)
        onNodeWithContentDescription("Close").performClick()
        waitForIdle()
        assertTrue(!vm.uiState.value.pickingDate)
    }

    @Test
    fun failedSaveKeepsTheFormAndShowsAnError() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        runBlocking { auth.register("ana", "secret", "Ana"); spaces.createSpace("Flat", 0) }
        val ledger = ControlledExpenseRepository(InMemoryExpenseRepository(auth)).apply { failWrites = true }
        val vm = ExpenseViewModel("space-1", "", "", "", ledger, spaces, auth, InMemoryItemRepository(auth), FakeReceiptTextRecognizer())
        setContent { OrbitTheme { ExpenseScreen("space-1", "", {}, viewModel = vm) } }
        onNode(hasSetTextAction() and hasContentDescription("Amount")).performScrollTo()
            .performTextInput(moneyInput(1240, deviceMoneyLocale()))
        onNode(hasSetTextAction() and hasContentDescription("Title")).performTextInput("Food")
        onNodeWithText("Save").performClick()
        onNodeWithText("Could not save the change. Try again.").performScrollTo().assertIsDisplayed()
        assertEquals("Food", vm.uiState.value.title)
    }

    private fun ComposeUiTest.scanForm(
        recognizer: FakeReceiptTextRecognizer,
        answer: ReceiptPick = ReceiptPick.Picked(ReceiptImage("file:///receipt.jpg")),
    ): Pair<ExpenseViewModel, FakeReceiptImagePicker> {
        val auth = InMemoryAuthRepository()
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER)
        runBlocking { auth.register("ana", "secret", "Ana") }
        val vm = ExpenseViewModel(
            "space-1", "", "", "", InMemoryExpenseRepository(auth), spaces, auth, InMemoryItemRepository(auth), recognizer,
        )
        val picker = FakeReceiptImagePicker(answer) { vm.onReceiptPick(it) }
        setContent { OrbitTheme { ExpenseScreen("space-1", "", {}, viewModel = vm, picker = { picker }) } }
        return vm to picker
    }

    private val receipt = listOf("MERCADONA S.A.", "PAN 1,20", "TOTAL 12,40")

    @Test
    fun scanningAReceiptFillsTheAmountFromTheCameraAndSavesNothing() = runComposeUiTest {
        val (vm, picker) = scanForm(FakeReceiptTextRecognizer(lines = receipt))

        onNodeWithText("Scan receipt").performScrollTo().performClick()
        onNodeWithText("Take a photo").assertIsDisplayed()
        onNodeWithText("Choose from gallery").assertIsDisplayed()
        onNodeWithText("The photo is read on your phone and never leaves it.").assertIsDisplayed()
        onNodeWithText("Take a photo").performClick()
        waitForIdle()

        assertEquals(1, picker.photos)
        assertEquals(0, picker.galleries)
        assertEquals("MERCADONA S.A.", vm.uiState.value.title)
        onNode(hasSetTextAction() and hasContentDescription("Amount")).performScrollTo()
            .assertTextContains(moneyInput(1240, deviceMoneyLocale()), substring = true)
        onNodeWithText("Take a photo").assertDoesNotExist()
        onNodeWithText("Scan receipt").assertExists()
    }

    @Test
    fun theReceiptsLinesAreListedAndADifferenceShowsAsALineToCheck() = runComposeUiTest {
        val (vm, _) = scanForm(FakeReceiptTextRecognizer(lines = listOf("BAR PEPE", "2 CAFE 2,80", "TOTAL 4,00")))
        onNodeWithText("Scan receipt").performScrollTo().performClick()
        onNodeWithText("Take a photo").performClick()
        waitForIdle()

        onNodeWithText("On the receipt").performScrollTo().assertIsDisplayed()
        onNodeWithText("CAFE").performScrollTo().assertIsDisplayed()
        onNodeWithText("Quantity: 2").assertExists()
        onNodeWithText("To check").performScrollTo().assertIsDisplayed()
        onNodeWithText(formatMoney(120, vm.uiState.value.currency)).assertExists()

        onNodeWithText("Add a line").performScrollTo().performClick()
        onNode(hasSetTextAction() and hasText("What was bought")).performTextInput("PASTA")
        onNode(hasSetTextAction() and hasContentDescription("Price") and hasAnyAncestor(isDialog()))
            .performTextInput(moneyInput(120, deviceMoneyLocale()))
        onNodeWithText("Done").performClick()
        waitForIdle()

        onNodeWithText("PASTA").performScrollTo().assertIsDisplayed()
        onNodeWithText("To check").assertDoesNotExist()
    }

    @Test
    fun aLineOpensInItsSheetToBeRemoved() = runComposeUiTest {
        val (vm, _) = scanForm(FakeReceiptTextRecognizer(lines = listOf("BAR PEPE", "CAFE 1,40", "TOTAL 1,40")))
        onNodeWithText("Scan receipt").performScrollTo().performClick()
        onNodeWithText("Take a photo").performClick()
        waitForIdle()

        onNodeWithText("CAFE").performScrollTo().performClick()
        onNodeWithText("Line").assertIsDisplayed()
        onNodeWithText("Remove line").performScrollTo().performClick()
        waitForIdle()

        onNodeWithText("CAFE").assertDoesNotExist()
        // The section stays, with only the row that adds a line.
        onNodeWithText("Add a line").performScrollTo().assertIsDisplayed()
        assertEquals(140L, vm.uiState.value.cents)
    }

    @Test
    fun withoutAScanTheLinesAreTypedByHandAndSplitByWhoHadThem() = runComposeUiTest {
        val (vm, _) = scanForm(FakeReceiptTextRecognizer(available = false))
        val locale = deviceMoneyLocale()
        onNode(hasSetTextAction() and hasContentDescription("Amount")).performScrollTo()
            .performTextInput(moneyInput(1000, locale))
        onNodeWithText("Split").performScrollTo().performClick()
        onNodeWithText("By line").performClick()
        waitForIdle()

        onNode(hasText("Add a line") and hasClickAction()).performScrollTo().performClick()
        onNode(hasSetTextAction() and hasText("What was bought")).performTextInput("Wine")
        onNode(hasSetTextAction() and hasContentDescription("Price") and hasAnyAncestor(isDialog()))
            .performTextInput(moneyInput(400, locale))
        onNodeWithText("How many").assertExists()
        onNodeWithText("Who had it").performScrollTo().assertIsDisplayed()
        onNode(hasText("bea") and hasClickAction() and hasAnyAncestor(isDialog())).performScrollTo().performClick()
        onNodeWithText("Done").performScrollTo().performClick()
        waitForIdle()

        onNode(hasText("Add a line") and hasClickAction()).performScrollTo().performClick()
        onNode(hasSetTextAction() and hasText("What was bought")).performTextInput("Pizza")
        onNode(hasSetTextAction() and hasContentDescription("Price") and hasAnyAncestor(isDialog()))
            .performTextInput(moneyInput(600, locale))
        onNodeWithText("Done").performScrollTo().performClick()
        waitForIdle()

        onNodeWithText("Wine").performScrollTo().assertIsDisplayed()
        assertEquals(mapOf("ana" to 700L, "bea" to 300L), vm.uiState.value.split)
        // The lines say who pays what: there is no list of everyone's shares.
        onNodeWithText("Split between").assertDoesNotExist()
    }

    @Test
    fun theGalleryIsAnotherWayInAndOffersTheSameResult() = runComposeUiTest {
        val (vm, picker) = scanForm(FakeReceiptTextRecognizer(lines = receipt))
        onNodeWithText("Scan receipt").performScrollTo().performClick()
        onNodeWithText("Choose from gallery").performClick()
        waitForIdle()
        assertEquals(1, picker.galleries)
        assertEquals(1240L, vm.uiState.value.cents)
    }

    @Test
    fun theFormSaysItIsReadingWhileThePhotoIsRead() = runComposeUiTest {
        val recognizer = FakeReceiptTextRecognizer(lines = receipt).apply { hold = CompletableDeferred() }
        val (vm, _) = scanForm(recognizer)
        onNodeWithText("Scan receipt").performScrollTo().performClick()
        onNodeWithText("Take a photo").performClick()
        waitForIdle()

        onNodeWithText("Reading the receipt…").assertExists()
        onNodeWithText("Scan receipt").assertDoesNotExist()

        recognizer.hold?.complete(Unit)
        waitForIdle()

        onNodeWithText("Reading the receipt…").assertDoesNotExist()
        assertEquals(1240L, vm.uiState.value.cents)
    }

    @Test
    fun aPhotoWithoutTextExplainsItAndTheFormStillWorksByHand() = runComposeUiTest {
        val (vm, _) = scanForm(FakeReceiptTextRecognizer(lines = emptyList()))
        onNodeWithText("Scan receipt").performScrollTo().performClick()
        onNodeWithText("Take a photo").performClick()
        waitForIdle()

        onNodeWithText("No text found in the photo. Try again with the receipt flat and well lit, or type the amount.")
            .performScrollTo().assertIsDisplayed()
        onNode(hasSetTextAction() and hasContentDescription("Amount")).performScrollTo()
            .performTextInput(moneyInput(700, deviceMoneyLocale()))
        waitForIdle()
        assertEquals(700L, vm.uiState.value.cents)
        onNodeWithText("No text found in the photo. Try again with the receipt flat and well lit, or type the amount.")
            .assertDoesNotExist()
    }

    @Test
    fun aPhoneWithoutACameraAppSaysSo() = runComposeUiTest {
        scanForm(FakeReceiptTextRecognizer(lines = receipt), answer = ReceiptPick.NoCamera)
        onNodeWithText("Scan receipt").performScrollTo().performClick()
        onNodeWithText("Take a photo").performClick()
        waitForIdle()
        onNodeWithText("No camera app found. Choose a photo from the gallery or type the amount.")
            .performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aReceiptWithoutATotalSaysWhatIsMissing() = runComposeUiTest {
        scanForm(FakeReceiptTextRecognizer(lines = listOf("MERCADONA S.A.", "PAN 1,20")))
        onNodeWithText("Scan receipt").performScrollTo().performClick()
        onNodeWithText("Take a photo").performClick()
        waitForIdle()
        onNodeWithText("The photo was read, but there is no total in it. Type the amount.")
            .performScrollTo().assertIsDisplayed()
    }

    @Test
    fun scanningIsNotOfferedWhereThePhoneCannotReadText() = runComposeUiTest {
        scanForm(FakeReceiptTextRecognizer(available = false))
        onNode(hasSetTextAction() and hasContentDescription("Amount")).assertExists()
        onNodeWithText("Scan receipt").assertDoesNotExist()
    }

    @Test
    fun anExistingExpenseHasNoScanRow() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER)
        val ledger = InMemoryExpenseRepository(auth)
        val id = runBlocking {
            auth.register("ana", "secret", "Ana")
            ledger.add("space-1", NewExpense("Lunch", "ana", mapOf("ana" to 1000L), LocalDate(2026, 11, 1)))
        }
        val vm = ExpenseViewModel(
            "space-1", id, "", "", ledger, spaces, auth, InMemoryItemRepository(auth), FakeReceiptTextRecognizer(),
        )
        setContent { OrbitTheme { ExpenseScreen("space-1", id, {}, viewModel = vm) } }
        onNode(hasSetTextAction() and hasContentDescription("Amount")).assertExists()
        onNodeWithText("Scan receipt").assertDoesNotExist()
    }

    @Test
    fun aSavedReceiptOffersTheListEntriesItBoughtAndConfirmingTicksThem() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER)
        val items = InMemoryItemRepository(auth)
        runBlocking {
            auth.register("ana", "secret", "Ana")
            val entries = listOf(ChecklistEntry("e1", "Leche"), ChecklistEntry("e2", "Queso"))
            items.create("space-1", NewItem("Weekly shop", modules = ItemModules(checklist = Checklist(entries))))
        }
        var closed = false
        val vm = ExpenseViewModel(
            "space-1", "", "", "", InMemoryExpenseRepository(auth), spaces, auth, items,
            FakeReceiptTextRecognizer(lines = listOf("BAR PEPE", "LECHE ENTERA 1,40", "TOTAL 1,40")),
        )
        setContent { OrbitTheme { ExpenseScreen("space-1", "", { closed = true }, viewModel = vm) } }
        vm.scanReceipt()
        vm.onReceiptPick(ReceiptPick.Picked(ReceiptImage("file:///receipt.jpg")))
        waitForIdle()

        onNodeWithText("Save").performClick()
        waitForIdle()
        onNodeWithText("Tick what you bought").assertIsDisplayed()
        onNodeWithText("Leche").assertIsDisplayed()
        onNodeWithText("Weekly shop").assertIsDisplayed()
        onNodeWithText("Queso").assertDoesNotExist()
        assertFalse(closed)

        onNodeWithText("Mark as bought").performClick()
        waitForIdle()
        assertTrue(closed)
        val entries = runBlocking { items.observeItems("space-1").first().single().modules.checklist?.entries }
        assertEquals(listOf("Leche"), entries?.filter { it.checked }?.map { it.text })
    }
}
