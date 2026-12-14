package com.orbit.app.feature.expense

import com.orbit.app.domain.usecase.ExpenseSplit
import com.orbit.app.core.deviceMoneyLocale
import com.orbit.app.core.moneyInput
import com.orbit.app.core.navigation.decodePlannedCost
import com.orbit.app.core.navigation.encodePlannedCost
import com.orbit.app.core.receipt.ReceiptImage
import com.orbit.app.core.receipt.ReceiptPick
import com.orbit.app.domain.model.*
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.Space
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.testing.*
import com.orbit.app.feature.expense.receipt.ReceiptLine
import com.orbit.app.feature.expense.receipt.ReceiptLineDraft
import com.orbit.app.feature.expense.receipt.ReceiptScanFailure
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import kotlinx.datetime.LocalDate
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class ExpenseViewModelTest {
    private val auth = InMemoryAuthRepository()
    private val ledger = InMemoryExpenseRepository(auth)
    private val controlled = ControlledExpenseRepository(ledger)
    private val locale = deviceMoneyLocale()

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun teardown() {
        Dispatchers.resetMain()
    }

    private suspend fun signIn() = auth.register("ana", "secret", "Ana")
    private fun people(role: Role = Role.OWNER) =
        FakeSpaceRepository.withMembers("ana" to role, "bea" to Role.MEMBER, "marc" to Role.MEMBER)

    private fun TestScope.open(
        id: String = "",
        spaces: SpaceRepository = people(),
        receipts: FakeReceiptTextRecognizer = FakeReceiptTextRecognizer(),
    ): ExpenseViewModel {
        val vm = ExpenseViewModel("space-1", id, "", "", controlled, spaces, auth, InMemoryItemRepository(auth), receipts)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        return vm
    }

    private fun ExpenseViewModel.fill() {
        onTitleChange("  Food  ")
        onAmountChange(moneyInput(1000, locale))
        pickDate(LocalDate(2026, 11, 4))
    }

    private fun TestScope.purchase(itemId: String, repository: ItemRepository = items): ExpenseViewModel {
        val vm = ExpenseViewModel("space-1", "", "", "", controlled, people(), auth, repository, FakeReceiptTextRecognizer(), sourceItemId = itemId)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        return vm
    }

    @Test
    fun aSpaceInYenTakesWholeAmountsOnly() = runTest {
        signIn()
        val yen = FakeSpaceRepository(
            Space("space-1", "Tokyo trip", accent = 0, memberIds = listOf("ana", "bea"), currency = "JPY"),
            listOf(Member("ana", "ana", null, Role.OWNER), Member("bea", "bea", null, Role.MEMBER)),
        )
        val vm = open(spaces = yen)
        assertEquals("JPY", vm.uiState.value.currency)
        assertEquals("0", vm.uiState.value.amountPlaceholder)

        vm.onTitleChange("Sushi")
        vm.onAmountChange("12${locale.decimal}5")
        assertTrue(vm.uiState.value.amountInvalid)
        vm.onAmountChange("1250")
        vm.save()

        assertEquals(mapOf("ana" to 625L, "bea" to 625L), ledger.observeExpenses("space-1").first().single().split)
    }

    @Test
    fun aChecklistPurchaseStartsEqualAndOnlySaveAddsTheLinkedExpense() = runTest {
        signIn()
        val modules = ItemModules(
            checklist = Checklist(listOf(ChecklistEntry("milk", "Milk"))),
            cost = Cost("bea", mapOf("bea" to 900L)),
        )
        val itemId = items.create("space-1", NewItem("Weekly shopping", modules = modules))
        val vm = purchase(itemId)
        val state = vm.uiState.value
        assertEquals("Weekly shopping", state.title)
        assertEquals("ana", state.paidBy)
        assertEquals(ExpenseSplit.EQUAL, state.sharesDraft.mode)
        assertEquals(setOf("ana", "bea", "marc"), state.sharesDraft.selected)
        assertEquals("", state.amount)
        assertFalse(state.planning)
        assertFalse(state.canSave)
        assertEquals(0, controlled.writes)
        vm.onAmountChange(moneyInput(1000, locale))
        assertEquals(0, controlled.writes)
        vm.onAmountChange(moneyInput(1200, locale))
        assertEquals(mapOf("ana" to 400L, "bea" to 400L, "marc" to 400L), vm.uiState.value.split)
        assertEquals(0, controlled.writes)
        vm.onAmountChange(moneyInput(1000, locale))
        vm.save()
        val expense = ledger.observeExpenses("space-1").first().single()
        assertEquals(itemId, expense.itemId)
        assertEquals("Weekly shopping", expense.title)
        assertEquals(mapOf("ana" to 334L, "bea" to 333L, "marc" to 333L), expense.split)
        assertEquals(modules, items.observeItems("space-1").first().single().modules)
    }

    @Test
    fun editingAPurchaseChangesTheLedgerAndKeepsItsSourceWithoutChangingTheItem() = runTest {
        signIn()
        val modules = ItemModules(
            checklist = Checklist(listOf(ChecklistEntry("milk", "Milk"))),
            cost = Cost("bea", mapOf("bea" to 900L)),
        )
        val itemId = items.create("space-1", NewItem("Shopping", modules = modules))
        val id = ledger.add(
            "space-1", NewExpense(
                "Shopping", "ana", mapOf("ana" to 334L, "bea" to 333L, "marc" to 333L),
                LocalDate(2026, 11, 13), itemId = itemId,
            )
        )
        val vm = ExpenseViewModel("space-1", id, "", "", controlled, people(), auth, items, FakeReceiptTextRecognizer())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        assertEquals(ExpenseSplit.EXACT, vm.uiState.value.sharesDraft.mode)
        vm.selectSplit(ExpenseSplit.EQUAL)
        vm.onAmountChange(moneyInput(1200, locale))
        assertEquals(1000L, ledger.observeExpenses("space-1").first().single().total)
        vm.save()
        val edited = ledger.observeExpenses("space-1").first().single()
        assertEquals(1200L, edited.total)
        assertEquals(itemId, edited.itemId)
        assertEquals(modules, items.observeItems("space-1").first().single().modules)
    }

    @Test
    fun aMissingSourceOrAChecklistRemovedWhileEditingBlocksSaving() = runTest {
        signIn()
        assertTrue(purchase("missing").uiState.value.missing)
        val itemId =
            items.create("space-1", NewItem("Shopping", modules = ItemModules(checklist = Checklist(emptyList()))))
        val vm = purchase(itemId)
        vm.onAmountChange(moneyInput(1000, locale))
        items.removeModule("space-1", itemId, ModuleType.CHECKLIST)
        assertTrue(vm.uiState.value.missing)
        vm.save()
        assertEquals(0, controlled.writes)
    }

    @Test
    fun aFailedSourceReadCanBeRetriedWithoutCreatingAnExpense() = runTest {
        signIn()
        val itemId =
            items.create("space-1", NewItem("Shopping", modules = ItemModules(checklist = Checklist(emptyList()))))
        val repository = ControlledItemRepository(items)
        var fail = true
        repository.beforeRead = { if (fail) error("Unavailable") }
        val vm = purchase(itemId, repository)
        assertTrue(vm.uiState.value.loadFailed)
        fail = false
        vm.retry()
        assertFalse(vm.uiState.value.loadFailed)
        assertEquals("Shopping", vm.uiState.value.title)
        assertEquals(0, controlled.writes)
    }

    @Test
    fun aPurchaseWriteCanBeRetriedAndDoubleSaveCreatesOneExpense() = runTest {
        signIn()
        val itemId =
            items.create("space-1", NewItem("Shopping", modules = ItemModules(checklist = Checklist(emptyList()))))
        val vm = purchase(itemId)
        vm.onAmountChange(moneyInput(1000, locale))
        controlled.failWrites = true
        vm.save()
        assertTrue(vm.uiState.value.failed)
        assertFalse(vm.uiState.value.closed)
        assertEquals(itemId, vm.uiState.value.sourceItemId)
        assertTrue(ledger.observeExpenses("space-1").first().isEmpty())
        controlled.failWrites = false
        val gate = CompletableDeferred<Unit>()
        controlled.gate = gate
        vm.save()
        vm.save()
        assertEquals(2, controlled.writes)
        gate.complete(Unit)
        assertEquals(itemId, ledger.observeExpenses("space-1").first().single().itemId)
    }

    private suspend fun stored(creator: String = "ana"): String {
        auth.register(creator, "secret", creator)
        return ledger.add(
            "space-1",
            NewExpense("Old", "ana", mapOf("ana" to 333L, "bea" to 667L), LocalDate(2026, 11, 1))
        )
    }

    @Test
    fun editsFixOnlyTheirOwnShareAndMakeAutomaticReleasesIt() = runTest {
        signIn()
        val vm = open()
        vm.fill()
        vm.onAmountChange(moneyInput(4000, locale))
        vm.selectSplit(ExpenseSplit.EXACT)
        assertEquals(setOf("ana", "bea", "marc"), vm.uiState.value.sharesDraft.automatic)
        vm.onShareChange("ana", moneyInput(1600, locale))
        assertEquals(mapOf("ana" to 1600L, "bea" to 1200L, "marc" to 1200L), vm.uiState.value.split)
        vm.onShareChange("bea", moneyInput(1000, locale))
        assertEquals(setOf("marc"), vm.uiState.value.sharesDraft.automatic)
        vm.makeAutomatic("ana")
        assertEquals(mapOf("ana" to 1500L, "bea" to 1000L, "marc" to 1500L), vm.uiState.value.split)
        vm.onAmountChange(moneyInput(7000, locale))
        assertEquals(mapOf("ana" to 3000L, "bea" to 1000L, "marc" to 3000L), vm.uiState.value.split)
        assertEquals(0, controlled.writes)
    }

    @Test
    fun emptyManualInputAndExcessRemainDraftsUntilExplicitlyReleased() = runTest {
        signIn()
        val vm = open()
        vm.fill()
        vm.selectSplit(ExpenseSplit.EXACT)
        vm.onShareChange("ana", "1")
        vm.onShareChange("ana", "")
        assertFalse("ana" in vm.uiState.value.sharesDraft.automatic)
        assertEquals("", vm.uiState.value.sharesDraft.exact["ana"])
        assertNull(vm.uiState.value.split)
        assertEquals("", vm.uiState.value.sharesDraft.inputs["bea"])
        vm.selectSplit(ExpenseSplit.PERCENTAGES)
        assertEquals(ExpenseSplit.EXACT, vm.uiState.value.sharesDraft.mode)
        assertTrue(vm.uiState.value.sharesDraft.conversionFailed)
        vm.onShareChange("ana", moneyInput(1100, locale))
        assertEquals(100L, vm.uiState.value.splitProgress?.excess)
        assertFalse(vm.uiState.value.canSave)
        vm.makeAutomatic("ana")
        assertTrue(vm.uiState.value.canSave)
        vm.onShareChange("ana", "0")
        assertFalse("ana" in vm.uiState.value.sharesDraft.automatic)
        assertEquals(mapOf("bea" to 500L, "marc" to 500L), vm.uiState.value.split)
    }

    @Test
    fun selectionRestoresManualDraftAndNewPeopleStartAutomatic() = runTest {
        signIn()
        val vm = open()
        vm.fill()
        vm.selectSplit(ExpenseSplit.EXACT)
        vm.onShareChange("ana", moneyInput(400, locale))
        vm.toggleMember("ana")
        assertEquals(mapOf("bea" to 500L, "marc" to 500L), vm.uiState.value.split)
        vm.toggleMember("ana")
        assertFalse("ana" in vm.uiState.value.sharesDraft.automatic)
        assertEquals(400L, vm.uiState.value.split?.get("ana"))
        vm.selectSplit(ExpenseSplit.EQUAL)
        vm.toggleMember("marc")
        vm.selectSplit(ExpenseSplit.PERCENTAGES)
        vm.toggleMember("marc")
        assertEquals(setOf("ana", "bea", "marc"), vm.uiState.value.sharesDraft.automatic)
        assertTrue(vm.uiState.value.canSave)
    }

    @Test
    fun percentagesKeepManualProportionsAndAutomaticThirdsAreComplete() = runTest {
        signIn()
        val vm = open()
        vm.fill()
        vm.selectSplit(ExpenseSplit.PERCENTAGES)
        assertEquals(10000L, vm.uiState.value.splitProgress?.assigned)
        assertTrue(vm.uiState.value.canSave)
        vm.onShareChange("ana", "50")
        vm.onAmountChange(moneyInput(8000, locale))
        assertEquals(mapOf("ana" to 4000L, "bea" to 2000L, "marc" to 2000L), vm.uiState.value.split)
        vm.openSplitPicker()
        vm.selectSplit(ExpenseSplit.PERCENTAGES)
        assertFalse(vm.uiState.value.sharesDraft.picking)
        assertFalse("ana" in vm.uiState.value.sharesDraft.automatic)
        vm.selectSplit(ExpenseSplit.EXACT)
        assertEquals(moneyInput(4000, locale), vm.uiState.value.sharesDraft.exact["ana"])
        assertEquals(setOf("bea", "marc"), vm.uiState.value.sharesDraft.automatic)
    }

    @Test
    fun aDeselectedDraftComesBackInItsModeAndIsDroppedOnAModeChange() = runTest {
        signIn()
        val vm = open()
        vm.fill()
        vm.selectSplit(ExpenseSplit.EXACT)
        vm.onShareChange("ana", moneyInput(400, locale))
        vm.toggleMember("ana")
        vm.toggleMember("ana")
        assertEquals(moneyInput(400, locale), vm.uiState.value.sharesDraft.exact["ana"])
        assertFalse("ana" in vm.uiState.value.sharesDraft.automatic)
        vm.toggleMember("ana")
        vm.selectSplit(ExpenseSplit.PERCENTAGES)
        vm.toggleMember("ana")
        assertTrue("ana" in vm.uiState.value.sharesDraft.automatic)
        assertTrue(vm.uiState.value.canSave)
    }

    @Test
    fun simpleModeConversionAcceptsRoundingWithoutRestoringHiddenRatios() = runTest {
        signIn()
        val id = ledger.add(
            "space-1", NewExpense(
                "Old", "ana", mapOf("ana" to 1L, "bea" to 99999L),
                LocalDate(2026, 11, 1)
            )
        )
        val vm = open(id)
        vm.selectSplit(ExpenseSplit.PERCENTAGES)
        assertEquals(mapOf("ana" to 10L, "bea" to 99990L), vm.uiState.value.split)
        vm.selectSplit(ExpenseSplit.EXACT)
        assertEquals(mapOf("ana" to 10L, "bea" to 99990L), vm.uiState.value.split)
        assertTrue(vm.uiState.value.sharesDraft.automatic.isEmpty())
    }

    @Test
    fun savedZeroSelectionAndStatusesSurviveReopenAndNonAllocationEdits() = runTest {
        signIn()
        val allocation = mapOf("ana" to false, "bea" to true, "marc" to true)
        // These saved automatic amounts deliberately differ: opening must not silently redistribute them.
        val id = ledger.add(
            "space-1", NewExpense(
                "Old", "ana", mapOf("bea" to 4L, "marc" to 6L),
                LocalDate(2026, 11, 1), customAllocation = allocation
            )
        )
        val vm = open(id)
        assertEquals(allocation.keys, vm.uiState.value.sharesDraft.selected)
        assertEquals(setOf("bea", "marc"), vm.uiState.value.sharesDraft.automatic)
        vm.onTitleChange("Renamed")
        vm.selectPayer("bea")
        vm.pickDate(LocalDate(2026, 11, 5))
        vm.save()
        val saved = ledger.observeExpenses("space-1").first().single()
        assertEquals(mapOf("bea" to 4L, "marc" to 6L), saved.split)
        assertEquals(allocation, saved.customAllocation)
        val reopened = open(id)
        reopened.onAmountChange(moneyInput(20, locale))
        assertEquals(mapOf("bea" to 10L, "marc" to 10L), reopened.uiState.value.split)
    }

    @Test
    fun metadataIsClearedByEqualAndWeightsAndInvalidContextFallsBackToManual() = runTest {
        signIn()
        val id = ledger.add(
            "space-1", NewExpense(
                "Old", "ana", mapOf("ana" to 10L),
                LocalDate(2026, 11, 1), customAllocation = mapOf("ana" to true, "unknown" to true)
            )
        )
        val vm = open(id)
        assertEquals(setOf("ana"), vm.uiState.value.sharesDraft.selected)
        assertTrue(vm.uiState.value.sharesDraft.automatic.isEmpty())
        vm.selectSplit(ExpenseSplit.EQUAL)
        vm.save()
        assertNull(ledger.observeExpenses("space-1").first().single().customAllocation)
        val weights = open(id)
        weights.selectSplit(ExpenseSplit.WEIGHTS)
        weights.selectSplit(ExpenseSplit.EXACT)
        assertTrue(weights.uiState.value.sharesDraft.automatic.isEmpty())
        weights.selectSplit(ExpenseSplit.WEIGHTS)
        weights.save()
        assertNull(ledger.observeExpenses("space-1").first().single().customAllocation)
    }

    @Test
    fun formerZeroParticipantsAreLoadedFromMetadata() = runTest {
        signIn()
        val id = ledger.add(
            "space-1", NewExpense(
                "Old", "ana", mapOf("ana" to 1L), LocalDate(2026, 11, 1),
                customAllocation = mapOf("ana" to true, "former" to false)
            )
        )
        val spaces = FakeSpaceRepository(
            Space("space-1", "Flat", 0, listOf("ana"), mapOf("former" to "Former")),
            listOf(Member("ana", "Ana", null, Role.OWNER))
        )
        val vm = open(id, spaces)
        assertEquals("Former", vm.uiState.value.people.first { it.id == "former" }.name)
        assertEquals(moneyInput(0, locale), vm.uiState.value.sharesDraft.exact["former"])
        assertFalse("former" in vm.uiState.value.sharesDraft.automatic)
        assertTrue(vm.uiState.value.canSave)
    }

    @Test
    fun defaultsToTheSignedInPayerAndEveryoneAndWritesOnlyOnSave() = runTest {
        signIn()
        val vm = open()
        assertEquals("ana", vm.uiState.value.paidBy)
        assertEquals(setOf("ana", "bea", "marc"), vm.uiState.value.sharesDraft.selected)
        vm.fill()
        assertTrue(vm.uiState.value.canSave)
        assertEquals(0, controlled.writes)
        vm.save()
        val saved = ledger.observeExpenses("space-1").first().single()
        assertEquals("Food", saved.title)
        assertEquals(mapOf("ana" to 334L, "bea" to 333L, "marc" to 333L), saved.split)
        assertEquals(LocalDate(2026, 11, 4), saved.date)
        assertTrue(vm.uiState.value.closed)
    }

    @Test
    fun aMemberWithoutExpensesNeitherAddsNorEditsButCorrectsTheirOwnSettlement() = runTest {
        val strict = FakeSpaceRepository.withMembers(
            "ana" to Role.OWNER, "bea" to Role.MEMBER, permissions = Permissions(expenses = false),
        )
        val dinner = stored()
        auth.register("bea", "secret", "Bea")
        val settlement = ledger.add(
            "space-1", NewExpense("Paid back", "bea", mapOf("ana" to 500L), LocalDate(2026, 11, 2), ExpenseKind.SETTLEMENT),
        )

        val adding = open(spaces = strict)
        adding.fill()
        assertFalse(adding.uiState.value.canWrite)
        assertFalse(adding.uiState.value.canSave)
        adding.save()
        assertFalse(open(dinner, strict).uiState.first { !it.loading }.canWrite)
        assertEquals(0, controlled.writes)

        assertTrue(open(settlement, strict).uiState.first { !it.loading }.canWrite)
    }

    @Test
    fun aMemberWithoutExpensesReadsAnEntryChangesNothingAndStillDeletesWhatTheyMay() = runTest {
        val strict = FakeSpaceRepository.withMembers(
            "ana" to Role.OWNER, "bea" to Role.MEMBER, permissions = Permissions(expenses = false),
        )
        val vm = open(stored("bea"), strict)
        val before = vm.uiState.first { !it.loading }
        assertFalse(before.canWrite)
        assertFalse(before.showsLines)

        vm.onTitleChange("Changed")
        vm.onAmountChange(moneyInput(5000, locale))
        vm.pickDate(LocalDate(2026, 11, 4))
        vm.openPayerPicker()
        vm.openSplitPicker()
        vm.openDatePicker()
        vm.selectSplit(ExpenseSplit.EQUAL)
        vm.toggleMember("bea")
        vm.addReceiptLine()
        assertEquals(before, vm.uiState.value)

        assertTrue(before.canDelete)
        vm.requestDelete()
        assertTrue(vm.uiState.value.deleteOpen)
        vm.dismissDelete()
        assertFalse(vm.uiState.value.deleteOpen)
        vm.requestDelete()
        vm.delete()
        assertTrue(ledger.observeExpenses("space-1").first().isEmpty())
        assertTrue(vm.uiState.value.closed)
    }

    @Test
    fun moneyFieldsTakeOnlyDigitsAndSeparatorsAndWeightsOnlyDigits() = runTest {
        signIn()
        val vm = open()
        vm.onAmountChange("12,50")
        for (typed in listOf("12,50a", "-12", "12 ", "€12", "1e3")) vm.onAmountChange(typed)
        assertEquals("12,50", vm.uiState.value.amount)
        vm.onAmountChange("1.234,5")
        assertEquals("1.234,5", vm.uiState.value.amount)
        vm.selectSplit(ExpenseSplit.EXACT)
        vm.onShareChange("ana", "x")
        assertFalse("x" in vm.uiState.value.sharesDraft.exact["ana"].orEmpty())
        vm.selectSplit(ExpenseSplit.WEIGHTS)
        vm.onShareChange("ana", "1,5")
        vm.onShareChange("ana", "-2")
        assertEquals("1", vm.uiState.value.sharesDraft.inputs["ana"])
        vm.onShareChange("ana", "3")
        assertEquals("3", vm.uiState.value.sharesDraft.inputs["ana"])
    }

    @Test
    fun percentagesStartFromTheSplitAndMustAddUpToOneHundred() = runTest {
        signIn()
        val vm = open()
        vm.fill()
        vm.toggleMember("marc")
        vm.selectSplit(ExpenseSplit.PERCENTAGES)
        assertEquals(moneyInput(5000, locale), vm.uiState.value.automaticInputs["ana"])
        assertTrue(vm.uiState.value.canSave)
        vm.onShareChange("ana", "60")
        assertTrue(vm.uiState.value.canSave)
        vm.onShareChange("bea", "50")
        assertEquals(1000L, vm.uiState.value.splitProgress?.excess)
        assertFalse(vm.uiState.value.canSave)
        vm.onShareChange("bea", "")
        assertEquals(setOf("bea"), vm.uiState.value.invalidShareIds)
        vm.onShareChange("bea", "40")
        assertEquals(mapOf("ana" to 600L, "bea" to 400L), vm.uiState.value.shares)
        vm.selectSplit(ExpenseSplit.EXACT)
        assertEquals(moneyInput(600, locale), vm.uiState.value.sharesDraft.exact["ana"])
        vm.save()
        assertEquals(mapOf("ana" to 600L, "bea" to 400L), ledger.observeExpenses("space-1").first().single().split)
    }

    @Test
    fun weightsStartAtOneAndAreKeptAcrossModes() = runTest {
        signIn()
        val vm = open()
        vm.fill()
        vm.openSplitPicker()
        vm.selectSplit(ExpenseSplit.EQUAL)
        assertFalse(vm.uiState.value.sharesDraft.picking)
        vm.openSplitPicker()
        assertTrue(vm.uiState.value.sharesDraft.picking)
        vm.dismissSplitPicker()
        assertFalse(vm.uiState.value.sharesDraft.picking)
        vm.openSplitPicker()
        vm.selectSplit(ExpenseSplit.WEIGHTS)
        assertFalse(vm.uiState.value.sharesDraft.picking)
        assertEquals(mapOf("ana" to 334L, "bea" to 333L, "marc" to 333L), vm.uiState.value.shares)
        vm.onShareChange("ana", "2")
        assertEquals(mapOf("ana" to 500L, "bea" to 250L, "marc" to 250L), vm.uiState.value.shares)
        vm.onShareChange("bea", "")
        assertEquals(setOf("bea"), vm.uiState.value.invalidShareIds)
        assertFalse(vm.uiState.value.canSave)
        vm.onShareChange("bea", "0")
        vm.selectSplit(ExpenseSplit.EQUAL)
        vm.onShareChange("ana", "9")
        vm.selectSplit(ExpenseSplit.WEIGHTS)
        assertEquals(mapOf("ana" to "2", "bea" to "0", "marc" to "1"), vm.uiState.value.sharesDraft.inputs)
        vm.save()
        assertEquals(mapOf("ana" to 667L, "marc" to 333L), ledger.observeExpenses("space-1").first().single().split)
    }

    @Test
    fun exactAmountsMustMatchAndSwitchingModesKeepsTheEqualPreview() = runTest {
        signIn()
        val vm = open()
        vm.fill()
        vm.selectSplit(ExpenseSplit.EXACT)
        assertEquals(moneyInput(334, locale), vm.uiState.value.automaticInputs["ana"])
        assertTrue(vm.uiState.value.canSave)
        vm.onShareChange("ana", moneyInput(400, locale))
        assertTrue(vm.uiState.value.canSave)
        vm.onShareChange("bea", moneyInput(600, locale))
        vm.onShareChange("marc", "0")
        vm.selectPayer("bea")
        vm.save()
        val saved = ledger.observeExpenses("space-1").first().single()
        assertEquals("bea", saved.paidBy)
        assertEquals(mapOf("ana" to 400L, "bea" to 600L), saved.split)
    }

    @Test
    fun payerAndDateArePickedInTheirSheetsWhichCloseOnPick() = runTest {
        signIn()
        val vm = open()
        vm.openPayerPicker()
        assertTrue(vm.uiState.value.pickingPayer)
        vm.selectPayer("bea")
        assertFalse(vm.uiState.value.pickingPayer)
        assertEquals("bea", vm.uiState.value.payer?.name)
        vm.openPayerPicker()
        vm.dismissPayerPicker()
        assertFalse(vm.uiState.value.pickingPayer)
        assertEquals("bea", vm.uiState.value.paidBy)
        vm.openDatePicker()
        assertTrue(vm.uiState.value.pickingDate)
        vm.pickDate(LocalDate(2026, 3, 1))
        assertFalse(vm.uiState.value.pickingDate)
        assertEquals(LocalDate(2026, 3, 1), vm.uiState.value.date)
        vm.openDatePicker()
        vm.dismissDatePicker()
        assertFalse(vm.uiState.value.pickingDate)
    }

    @Test
    fun equalSharesFollowTheSelectionAndTypedSharesShowAsTyped() = runTest {
        signIn()
        val vm = open()
        vm.fill()
        assertEquals(mapOf("ana" to 334L, "bea" to 333L, "marc" to 333L), vm.uiState.value.shares)
        vm.toggleMember("marc")
        assertEquals(mapOf("ana" to 500L, "bea" to 500L), vm.uiState.value.shares)
        vm.selectSplit(ExpenseSplit.EXACT)
        vm.onShareChange("ana", "1")
        vm.onShareChange("ana", "")
        assertEquals(mapOf("ana" to 0L, "bea" to 0L), vm.uiState.value.shares)
    }

    @Test
    fun invalidFieldsAndAnEmptySelectionNeverWrite() = runTest {
        signIn()
        val vm = open()
        vm.fill()
        vm.onTitleChange("x".repeat(121))
        assertFalse(vm.uiState.value.canSave)
        vm.onTitleChange("Food")
        vm.onAmountChange("0")
        assertFalse(vm.uiState.value.canSave)
        vm.onAmountChange(moneyInput(1000, locale))
        for (id in listOf("ana", "bea", "marc")) vm.toggleMember(id)
        vm.save()
        assertFalse(vm.uiState.value.canSave)
        assertEquals(0, controlled.writes)
    }

    @Test
    fun failedAddKeepsInputsAndCanBeRetriedAndCannotRunTwice() = runTest {
        signIn()
        val vm = open()
        vm.fill()
        controlled.gate = CompletableDeferred()
        controlled.failWrites = true
        vm.save()
        vm.save()
        assertTrue(vm.uiState.value.submitting)
        assertFalse(vm.uiState.value.canSave)
        vm.onTitleChange("Ignored while saving")
        assertEquals("  Food  ", vm.uiState.value.title)
        assertEquals(1, controlled.writes)
        controlled.gate!!.complete(Unit)
        runCurrent()
        assertTrue(vm.uiState.value.failed)
        assertFalse(vm.uiState.value.closed)
        assertTrue(vm.uiState.value.canSave)
        vm.onTitleChange("Retry")
        assertFalse(vm.uiState.value.failed)
        controlled.failWrites = false
        vm.save()
        assertTrue(vm.uiState.value.closed)
    }

    @Test
    fun editPreservesStoredSharesAndReportsAFailedEdit() = runTest {
        val id = stored()
        val vm = open(id)
        assertEquals(ExpenseSplit.EXACT, vm.uiState.value.sharesDraft.mode)
        assertEquals(mapOf("ana" to 333L, "bea" to 667L), vm.uiState.value.split)
        vm.onTitleChange("Edited")
        controlled.failWrites = true
        vm.save()
        assertTrue(vm.uiState.value.failed)
        assertEquals("Old", ledger.observeExpenses("space-1").first().single().title)
        controlled.failWrites = false
        vm.save()
        assertEquals("Edited", ledger.observeExpenses("space-1").first().single().title)
        assertEquals(mapOf("ana" to 333L, "bea" to 667L), ledger.observeExpenses("space-1").first().single().split)
    }

    @Test
    fun deleteRequiresConfirmationHandlesFailureAndThenRemovesTheEntry() = runTest {
        val id = stored()
        val vm = open(id)
        vm.delete()
        assertEquals(0, controlled.writes)
        vm.requestDelete()
        vm.dismissDelete()
        assertFalse(vm.uiState.value.deleteOpen)
        vm.requestDelete()
        controlled.failWrites = true
        vm.delete()
        assertTrue(vm.uiState.value.failed)
        assertTrue(vm.uiState.value.deleteOpen)
        assertFalse(vm.uiState.value.closed)
        controlled.failWrites = false
        vm.delete()
        assertTrue(ledger.observeExpenses("space-1").first().isEmpty())
        assertTrue(vm.uiState.value.closed)
    }

    @Test
    fun membersEditAnyEntryButDeleteOnlyTheirOwnWhileManagersDeleteAny() = runTest {
        val id = stored("bea")
        signIn()
        val vm = open(id, people(Role.MEMBER))
        assertTrue(vm.uiState.value.canSave)
        assertFalse(vm.uiState.value.canDelete)
        vm.requestDelete()
        vm.delete()
        assertEquals(0, controlled.writes)
        val admin = open(id, people(Role.ADMIN))
        assertTrue(admin.uiState.value.canDelete)
        val ownId = stored()
        assertTrue(open(ownId, people(Role.MEMBER)).uiState.value.canDelete)
    }

    @Test
    fun keepsFormerParticipantsWhenEditingAndUsesTheirSavedNames() = runTest {
        signIn()
        val id =
            ledger.add("space-1", NewExpense("Old", "former", mapOf("former" to 7, "ana" to 3), LocalDate(2026, 11, 1)))
        val spaces = FakeSpaceRepository(
            Space("space-1", "Flat", 0, listOf("ana"), mapOf("former" to "Former name")),
            listOf(Member("ana", "Ana", null, Role.OWNER)),
        )
        val vm = open(id, spaces)
        assertEquals("Former name", vm.uiState.value.people.first { it.id == "former" }.name)
        assertTrue(vm.uiState.value.canSave)
        vm.save()
        assertEquals("former", ledger.observeExpenses("space-1").first().single().paidBy)
    }

    @Test
    fun everyReadFailureShowsRetryAndPreservesTypedFields() = runTest {
        signIn()
        val id = stored()
        controlled.readFailures = 1
        val vm = open(id)
        assertTrue(vm.uiState.value.loadFailed)
        assertFalse(vm.uiState.value.canSave)
        vm.retry()
        assertFalse(vm.uiState.value.loadFailed)
        assertTrue(vm.uiState.value.canSave)
        for (spaces in listOf(FlakySpaceRepository(spaceFailures = 1), FlakySpaceRepository(memberFailures = 1))) {
            val form = open(spaces = spaces)
            assertTrue(form.uiState.value.loadFailed)
            form.retry()
            assertFalse(form.uiState.value.loadFailed)
            form.fill()
            assertTrue(form.uiState.value.canSave)
        }
        val brokenAuth = object : com.orbit.app.domain.repository.AuthRepository by auth {
            override val session = flow<User?> { error("Auth read failed") }
        }
        val form = ExpenseViewModel(
            "space-1",
            "",
            "",
            "",
            controlled,
            people(),
            brokenAuth,
            InMemoryItemRepository(brokenAuth), FakeReceiptTextRecognizer()
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { form.uiState.collect() }
        assertTrue(form.uiState.value.loadFailed)
    }

    @Test
    fun missingExpenseAndSignedOutSessionCannotWrite() = runTest {
        signIn()
        val vm = open("missing")
        assertTrue(vm.uiState.value.missing)
        assertFalse(vm.uiState.value.canSave)
        auth.signOut()
        val new = open()
        assertTrue(new.uiState.value.missing)
        new.fill()
        new.save()
        assertEquals(0, controlled.writes)
    }

    private val items = InMemoryItemRepository(auth)

    private fun TestScope.plan(itemId: String, repository: ItemRepository = items): ExpenseViewModel {
        val vm = ExpenseViewModel("space-1", "", itemId, "", controlled, people(), auth, repository, FakeReceiptTextRecognizer())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        return vm
    }

    private suspend fun cost(itemId: String) =
        items.observeItems("space-1").first().first { it.id == itemId }.modules.cost

    @Test
    fun plansAnItemsCostOnTheSameFormAndSavesItToTheItemNotTheLedger() = runTest {
        signIn()
        val itemId = items.create("space-1", NewItem("Detergent"))
        val vm = plan(itemId)
        assertTrue(vm.uiState.value.planning)
        assertEquals("Detergent", vm.uiState.value.title)
        assertFalse(vm.uiState.value.canDelete)
        vm.onAmountChange(moneyInput(1000, locale))
        vm.selectSplit(ExpenseSplit.WEIGHTS)
        vm.onShareChange("ana", "2")
        vm.save()
        assertEquals(Cost("ana", mapOf("ana" to 500L, "bea" to 250L, "marc" to 250L)), cost(itemId))
        assertEquals(0, controlled.writes)
        assertTrue(vm.uiState.value.closed)
    }

    @Test
    fun aPlannedCostOpensWithItsSharesAndCanBeRemoved() = runTest {
        signIn()
        val planned = Cost("bea", mapOf("ana" to 700L, "bea" to 300L), mapOf("ana" to false, "bea" to true))
        val itemId = items.create("space-1", NewItem("Rent", modules = ItemModules(cost = planned)))
        val vm = plan(itemId)
        val state = vm.uiState.value
        assertEquals(
            listOf(ExpenseSplit.EXACT, "bea", setOf("ana", "bea"), setOf("bea")),
            listOf(state.sharesDraft.mode, state.paidBy, state.sharesDraft.selected, state.sharesDraft.automatic)
        )
        assertEquals(planned.split, state.split)
        assertTrue(state.canSave)
        vm.requestDelete()
        vm.delete()
        assertNull(cost(itemId))
        assertEquals(0, controlled.writes)
    }

    @Test
    fun aNewItemsCostIsHandedBackWithoutWritingAnything() = runTest {
        signIn()
        val planned = Cost("bea", mapOf("ana" to 700L, "bea" to 300L))
        fun TestScope.draft(cost: Cost?) =
            ExpenseViewModel("space-1", "", "", encodePlannedCost(cost), controlled, people(), auth, items, FakeReceiptTextRecognizer())
                .also { vm -> backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() } }

        val fresh = draft(null)
        assertTrue(fresh.uiState.value.planning)
        assertFalse(fresh.uiState.value.missing)
        fresh.onAmountChange(moneyInput(1000, locale))
        assertTrue(fresh.uiState.value.canSave)
        fresh.save()
        assertEquals(
            Cost("ana", mapOf("ana" to 334L, "bea" to 333L, "marc" to 333L)),
            decodePlannedCost(fresh.uiState.value.plannedCost!!)
        )
        assertTrue(fresh.uiState.value.closed)

        val edited = draft(planned)
        assertEquals(planned.split, edited.uiState.value.split)
        edited.requestDelete()
        edited.delete()
        assertEquals(encodePlannedCost(null), edited.uiState.value.plannedCost)
        assertEquals(0, controlled.writes)
        assertTrue(items.observeItems("space-1").first().isEmpty())
    }

    @Test
    fun aMissingOrUnreadableItemHasNoCostToPlan() = runTest {
        signIn()
        assertTrue(plan("missing").uiState.value.missing)
        val broken = object : ItemRepository by items {
            override fun observeItems(spaceId: String) = flow<List<Item>> { error("Items unavailable") }
        }
        assertTrue(plan("item-1", broken).uiState.value.loadFailed)
    }

    @Test
    fun aFailedCostWriteStaysOnTheFormWithItsError() = runTest {
        signIn()
        val itemId = items.create("space-1", NewItem("Rent"))
        val failing = object : ItemRepository by items {
            override suspend fun setModule(spaceId: String, itemId: String, module: Module) = error("Denied")
        }
        val vm = plan(itemId, failing)
        vm.onAmountChange(moneyInput(1000, locale))
        vm.save()
        assertTrue(vm.uiState.value.failed)
        assertFalse(vm.uiState.value.closed)
        assertNull(cost(itemId))
    }

    @Test
    fun anExpenseFromAnItemNamesItAndAFailedItemReadKeepsTheExpense() = runTest {
        signIn()
        val itemId = items.create("space-1", NewItem("Detergent"))
        val id = ledger.add(
            "space-1",
            NewExpense("Detergent", "ana", mapOf("ana" to 100L), LocalDate(2026, 11, 1), itemId = itemId)
        )
        val linked = ExpenseViewModel("space-1", id, "", "", controlled, people(), auth, items, FakeReceiptTextRecognizer())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { linked.uiState.collect() }
        assertEquals("Detergent", linked.uiState.value.sourceItemTitle)
        val broken = object : ItemRepository by items {
            override fun observeItems(spaceId: String) = flow<List<Item>> { error("Items unavailable") }
        }
        val vm = ExpenseViewModel("space-1", id, "", "", controlled, people(), auth, broken, FakeReceiptTextRecognizer())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        assertFalse(vm.uiState.value.loadFailed)
        assertNull(vm.uiState.value.sourceItemTitle)
        assertTrue(vm.uiState.value.canSave)
    }

    private val receiptImage = ReceiptImage("file:///receipt.jpg")
    private val receiptLines = listOf("MERCADONA S.A.", "PAN 1,20", "TOTAL 12,40")

    private fun ExpenseViewModel.scan() {
        scanReceipt()
        onReceiptPick(ReceiptPick.Picked(receiptImage))
    }

    @Test
    fun openedFromTheReceiptButtonItStartsByPickingThePhotoOnceItCanScan() = runTest {
        signIn()
        val vm = ExpenseViewModel(
            "space-1", "", "", "", controlled, people(), auth, InMemoryItemRepository(auth), FakeReceiptTextRecognizer(),
            scanOnOpen = true,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        assertTrue(vm.uiState.value.receiptDraft.choosing)

        // Elsewhere it waits for the user to ask.
        assertFalse(open().uiState.value.receiptDraft.choosing)
    }

    @Test
    fun aScannedReceiptFillsTheAmountAndAnEmptyTitleButSavesNothing() = runTest {
        signIn()
        val receipts = FakeReceiptTextRecognizer(lines = receiptLines)
        val vm = open(receipts = receipts)
        assertTrue(vm.uiState.value.canScan)

        vm.scanReceipt()
        assertTrue(vm.uiState.value.receiptDraft.choosing)
        vm.onReceiptPick(ReceiptPick.Picked(receiptImage))

        val state = vm.uiState.value
        assertFalse(state.receiptDraft.choosing)
        assertFalse(state.receiptDraft.scanning)
        assertNull(state.receiptDraft.failure)
        assertEquals("MERCADONA S.A.", state.title)
        assertEquals(moneyInput(1240, locale), state.amount)
        assertEquals(1240L, state.cents)
        assertEquals(listOf(receiptImage), receipts.recognised)
        assertEquals(0, controlled.writes)
    }

    @Test
    fun aScanKeepsTheTitleAlreadyTypedAndReplacesTheAmount() = runTest {
        signIn()
        val vm = open(receipts = FakeReceiptTextRecognizer(lines = receiptLines))
        vm.onTitleChange("Groceries")
        vm.onAmountChange(moneyInput(500, locale))

        vm.scan()

        assertEquals("Groceries", vm.uiState.value.title)
        assertEquals(1240L, vm.uiState.value.cents)
    }

    @Test
    fun aScannedTotalSavesLikeATypedOne() = runTest {
        signIn()
        val vm = open(receipts = FakeReceiptTextRecognizer(lines = receiptLines))
        vm.scan()
        vm.pickDate(LocalDate(2026, 11, 4))
        assertTrue(vm.uiState.value.canSave)
        vm.save()
        val saved = ledger.observeExpenses("space-1").first().single()
        assertEquals("MERCADONA S.A.", saved.title)
        assertEquals(1240L, saved.total)
    }

    @Test
    fun aPhotoWithoutTextSaysSoAndLeavesTheFormAlone() = runTest {
        signIn()
        val vm = open(receipts = FakeReceiptTextRecognizer(lines = emptyList()))
        vm.onTitleChange("Lunch")
        vm.scan()
        assertEquals(ReceiptScanFailure.NO_TEXT, vm.uiState.value.receiptDraft.failure)
        assertEquals("Lunch", vm.uiState.value.title)
        assertEquals("", vm.uiState.value.amount)
        assertFalse(vm.uiState.value.receiptDraft.scanning)
    }

    @Test
    fun aReceiptWithoutATotalFillsOnlyTheMerchantAndSaysWhatIsMissing() = runTest {
        signIn()
        val vm = open(receipts = FakeReceiptTextRecognizer(lines = listOf("MERCADONA S.A.", "PAN 1,20", "LECHE 0,95")))
        vm.scan()
        assertEquals(ReceiptScanFailure.NO_TOTAL, vm.uiState.value.receiptDraft.failure)
        assertEquals("MERCADONA S.A.", vm.uiState.value.title)
        assertEquals("", vm.uiState.value.amount)
        assertFalse(vm.uiState.value.canSave)
    }

    @Test
    fun aRecogniserThatFailsIsReportedAndTheNextEditClearsIt() = runTest {
        signIn()
        val vm = open(receipts = FakeReceiptTextRecognizer(failure = IllegalStateException("No model")))
        vm.onTitleChange("Lunch")
        vm.scan()
        assertEquals(ReceiptScanFailure.FAILED, vm.uiState.value.receiptDraft.failure)
        assertFalse(vm.uiState.value.receiptDraft.scanning)
        assertEquals("Lunch", vm.uiState.value.title)

        vm.onTitleChange("Lunch with Bea")
        assertNull(vm.uiState.value.receiptDraft.failure)
    }

    @Test
    fun aFailedScanCanBeTriedAgain() = runTest {
        signIn()
        val receipts = FakeReceiptTextRecognizer(failure = IllegalStateException("No model"))
        val vm = open(receipts = receipts)
        vm.scan()
        assertEquals(ReceiptScanFailure.FAILED, vm.uiState.value.receiptDraft.failure)

        receipts.failure = null
        receipts.lines = receiptLines
        vm.scan()
        assertNull(vm.uiState.value.receiptDraft.failure)
        assertEquals(1240L, vm.uiState.value.cents)
    }

    @Test
    fun closingTheCameraOrTheGalleryChangesNothing() = runTest {
        signIn()
        val receipts = FakeReceiptTextRecognizer(lines = receiptLines)
        val vm = open(receipts = receipts)
        vm.scanReceipt()
        vm.onReceiptPick(ReceiptPick.Cancelled)
        assertFalse(vm.uiState.value.receiptDraft.choosing)
        assertNull(vm.uiState.value.receiptDraft.failure)
        assertEquals("", vm.uiState.value.amount)
        assertTrue(receipts.recognised.isEmpty())

        vm.scanReceipt()
        vm.dismissScan()
        assertFalse(vm.uiState.value.receiptDraft.choosing)
    }

    @Test
    fun aPhoneWithoutACameraAppSaysSoAndTheNextEditClearsIt() = runTest {
        signIn()
        val vm = open(receipts = FakeReceiptTextRecognizer(lines = receiptLines))
        vm.scanReceipt()
        vm.onReceiptPick(ReceiptPick.NoCamera)
        assertFalse(vm.uiState.value.receiptDraft.choosing)
        assertEquals(ReceiptScanFailure.NO_CAMERA, vm.uiState.value.receiptDraft.failure)

        vm.onAmountChange(moneyInput(100, locale))
        assertNull(vm.uiState.value.receiptDraft.failure)
    }

    @Test
    fun aReceiptIsReadOnceAtATimeAndTypingWhileItReadsIsKept() = runTest {
        signIn()
        val receipts = FakeReceiptTextRecognizer(lines = receiptLines).apply { hold = CompletableDeferred() }
        val vm = open(receipts = receipts)
        vm.scan()
        assertTrue(vm.uiState.value.receiptDraft.scanning)
        assertFalse(vm.uiState.value.canScan)

        vm.scanReceipt()
        assertFalse(vm.uiState.value.receiptDraft.choosing)
        vm.onReceiptPick(ReceiptPick.Picked(ReceiptImage("file:///second.jpg")))
        assertEquals(listOf(receiptImage), receipts.recognised)

        vm.onTitleChange("Dinner")
        receipts.hold?.complete(Unit)

        assertFalse(vm.uiState.value.receiptDraft.scanning)
        assertEquals("Dinner", vm.uiState.value.title)
        assertEquals(1240L, vm.uiState.value.cents)
    }

    @Test
    fun scanningIsOfferedOnlyForANewEntryOnAPhoneThatCanRead() = runTest {
        signIn()
        val unavailable = FakeReceiptTextRecognizer(available = false, lines = receiptLines)
        val phone = open(receipts = unavailable)
        assertFalse(phone.uiState.value.canScan)
        phone.scanReceipt()
        assertFalse(phone.uiState.value.receiptDraft.choosing)
        phone.onReceiptPick(ReceiptPick.Picked(receiptImage))
        assertTrue(unavailable.recognised.isEmpty())

        val id = ledger.add("space-1", NewExpense("Lunch", "ana", mapOf("ana" to 100L), LocalDate(2026, 11, 1)))
        assertFalse(open(id).uiState.value.canScan)

        val itemId = items.create("space-1", NewItem("Rent"))
        assertFalse(plan(itemId).uiState.value.canScan)
    }

    @Test
    fun aCameraOrGalleryThatCannotOpenIsReportedAndTheFormStaysAsItWas() = runTest {
        signIn()
        val vm = open(receipts = FakeReceiptTextRecognizer(lines = receiptLines))
        vm.onTitleChange("Lunch")
        vm.scanReceipt()
        vm.onReceiptPick(ReceiptPick.Failed)
        assertFalse(vm.uiState.value.receiptDraft.choosing)
        assertEquals(ReceiptScanFailure.FAILED, vm.uiState.value.receiptDraft.failure)
        assertEquals("Lunch", vm.uiState.value.title)
    }

    @Test
    fun theFormCannotBeSavedWhileAPhotoIsBeingRead() = runTest {
        signIn()
        val receipts = FakeReceiptTextRecognizer(lines = receiptLines).apply { hold = CompletableDeferred() }
        val vm = open(receipts = receipts)
        vm.onTitleChange("Lunch")
        vm.onAmountChange(moneyInput(700, locale))
        vm.pickDate(LocalDate(2026, 11, 4))
        assertTrue(vm.uiState.value.canSave)

        vm.scan()
        assertFalse(vm.uiState.value.canSave)
        vm.save()
        assertEquals(0, controlled.writes)

        receipts.hold?.complete(Unit)
        assertTrue(vm.uiState.value.canSave)
        assertEquals(1240L, vm.uiState.value.cents)
    }

    private val itemisedReceipt = listOf("MERCADONA S.A.", "2 LECHE 1,98", "PAN 0,60", "DTO PAN -0,10", "TOTAL 2,48")

    @Test
    fun aScannedReceiptListsItsLinesForReviewAndTheyAddUpToTheAmount() = runTest {
        signIn()
        val vm = open(receipts = FakeReceiptTextRecognizer(lines = itemisedReceipt))
        vm.scan()
        val state = vm.uiState.value
        assertEquals(
            listOf(ReceiptLine(1, "LECHE", 2, 198), ReceiptLine(2, "PAN", 1, 60), ReceiptLine(3, "DTO PAN", 1, -10)),
            state.receiptDraft.lines,
        )
        assertEquals(248L, state.receiptDraft.total)
        assertNull(state.receiptDifference)
    }

    @Test
    fun aLineChangedInItsSheetKeepsItsQuantityAndTheDifferenceShows() = runTest {
        signIn()
        val vm = open(receipts = FakeReceiptTextRecognizer(lines = itemisedReceipt))
        vm.scan()
        vm.openReceiptLine(1)
        assertEquals(ReceiptLineDraft(1, "LECHE", moneyInput(198, locale), 2), vm.uiState.value.receiptDraft.line)
        vm.onLineNameChange("LECHE ENTERA")
        vm.onLineAmountChange("abc")
        assertEquals(moneyInput(198, locale), vm.uiState.value.receiptDraft.line?.amount)
        vm.onLineAmountChange(moneyInput(148, locale))
        vm.saveReceiptLine()

        val state = vm.uiState.value
        assertNull(state.receiptDraft.line)
        assertEquals(ReceiptLine(1, "LECHE ENTERA", 2, 148), state.receiptDraft.lines.first())
        assertEquals(50L, state.receiptDifference)
        // A difference is a line to check, never a reason not to save.
        vm.pickDate(LocalDate(2026, 11, 4))
        assertTrue(vm.uiState.value.canSave)
    }

    @Test
    fun aDiscountStaysADiscountWhenItsAmountIsChanged() = runTest {
        signIn()
        val vm = open(receipts = FakeReceiptTextRecognizer(lines = itemisedReceipt))
        vm.scan()
        vm.openReceiptLine(3)
        assertEquals(moneyInput(10, locale), vm.uiState.value.receiptDraft.line?.amount)
        vm.onLineAmountChange(moneyInput(20, locale))
        vm.saveReceiptLine()
        assertEquals(-20L, vm.uiState.value.receiptDraft.lines.last().amount)
        assertEquals(10L, vm.uiState.value.receiptDifference)
    }

    @Test
    fun aLineIsAddedByHandAndRemovedFromItsSheet() = runTest {
        signIn()
        val vm = open(receipts = FakeReceiptTextRecognizer(lines = itemisedReceipt))
        vm.scan()
        vm.addReceiptLine()
        assertFalse(vm.uiState.value.canSaveLine)
        vm.onLineNameChange("  BOLSA ")
        assertFalse(vm.uiState.value.canSaveLine)
        vm.onLineAmountChange(moneyInput(15, locale))
        assertTrue(vm.uiState.value.canSaveLine)
        vm.saveReceiptLine()
        assertEquals(ReceiptLine(4, "BOLSA", 1, 15), vm.uiState.value.receiptDraft.lines.last())
        assertEquals(-15L, vm.uiState.value.receiptDifference)

        vm.openReceiptLine(4)
        vm.removeReceiptLine()
        assertEquals(3, vm.uiState.value.receiptDraft.lines.size)
        assertNull(vm.uiState.value.receiptDraft.line)
    }

    @Test
    fun closingTheLineSheetKeepsTheLinesAsTheyWere() = runTest {
        signIn()
        val vm = open(receipts = FakeReceiptTextRecognizer(lines = itemisedReceipt))
        vm.scan()
        vm.openReceiptLine(2)
        vm.onLineNameChange("PAN INTEGRAL")
        vm.dismissReceiptLine()
        assertNull(vm.uiState.value.receiptDraft.line)
        assertEquals("PAN", vm.uiState.value.receiptDraft.lines[1].name)
        vm.openReceiptLine(99)
        assertNull(vm.uiState.value.receiptDraft.line)
    }

    @Test
    fun aNewScanReplacesTheLinesAndAFailedOneKeepsThem() = runTest {
        signIn()
        val receipts = FakeReceiptTextRecognizer(lines = itemisedReceipt)
        val vm = open(receipts = receipts)
        vm.scan()
        receipts.failure = IllegalStateException("No model")
        vm.scan()
        assertEquals(3, vm.uiState.value.receiptDraft.lines.size)
        receipts.failure = null
        receipts.lines = receiptLines
        vm.scan()
        assertEquals(listOf(ReceiptLine(1, "PAN", 1, 120)), vm.uiState.value.receiptDraft.lines)
        assertEquals(1120L, vm.uiState.value.receiptDifference)
    }

    @Test
    fun theLinesAreNeverSaved() = runTest {
        signIn()
        val vm = open(receipts = FakeReceiptTextRecognizer(lines = itemisedReceipt))
        vm.scan()
        vm.pickDate(LocalDate(2026, 11, 4))
        vm.save()
        val saved = ledger.observeExpenses("space-1").first().single()
        assertEquals(248L, saved.total)
        assertEquals("MERCADONA S.A.", saved.title)
    }

    @Test
    fun withoutAScanLinesAreTypedByHandWithHowMany() = runTest {
        signIn()
        val vm = open()
        assertTrue(vm.uiState.value.showsLines)
        vm.addReceiptLine()
        vm.onLineNameChange("Pizza")
        vm.onLineAmountChange(moneyInput(1200, locale))
        vm.onLineQuantityChange(0)
        assertFalse(vm.uiState.value.canSaveLine)
        vm.onLineQuantityChange(2)
        vm.saveReceiptLine()
        assertEquals(listOf(ReceiptLine(1, "Pizza", 2, 1200)), vm.uiState.value.receiptDraft.lines)

        vm.openReceiptLine(1)
        vm.onLineQuantityChange(3)
        vm.saveReceiptLine()
        assertEquals(3, vm.uiState.value.receiptDraft.lines.single().quantity)
    }

    @Test
    fun byLineEachPersonPaysTheLinesTheyHadAndSaveWritesTheirShares() = runTest {
        signIn()
        val vm = open()
        vm.fill()
        vm.openSplitPicker()
        vm.selectSplit(ExpenseSplit.LINES)
        assertFalse(vm.uiState.value.sharesDraft.typed)
        assertFalse(vm.uiState.value.sharesDraft.byPerson)
        // No lines yet: the whole amount is to check against them, so it cannot be saved.
        assertEquals(1000L, vm.uiState.value.receiptDifference)
        assertFalse(vm.uiState.value.canSave)

        vm.addReceiptLine()
        vm.onLineNameChange("Wine")
        vm.onLineAmountChange(moneyInput(400, locale))
        vm.toggleLineMember("marc")
        assertEquals(setOf("ana", "bea"), vm.uiState.value.receiptDraft.line?.members)
        vm.toggleLineMember("bea")
        vm.toggleLineMember("ana")
        assertFalse(vm.uiState.value.canSaveLine)
        vm.toggleLineMember("ana")
        vm.saveReceiptLine()
        vm.addReceiptLine()
        vm.onLineNameChange("Pizza")
        vm.onLineAmountChange(moneyInput(600, locale))
        vm.saveReceiptLine()

        val state = vm.uiState.value
        assertEquals(listOf("ana"), state.linePeople(state.receiptDraft.lines.first()).map { it.id })
        assertEquals(3, state.linePeople(state.receiptDraft.lines.last()).size)
        assertEquals(mapOf("ana" to 600L, "bea" to 200L, "marc" to 200L), state.split)
        assertTrue(state.canSave)
        vm.save()
        assertEquals(mapOf("ana" to 600L, "bea" to 200L, "marc" to 200L), ledger.observeExpenses("space-1").first().single().split)
    }

    @Test
    fun everyoneOnALineFollowsWhoIsInTheSplit() = runTest {
        signIn()
        val vm = open()
        vm.fill()
        vm.selectSplit(ExpenseSplit.LINES)
        vm.addReceiptLine()
        vm.onLineNameChange("Dinner")
        vm.onLineAmountChange(moneyInput(1000, locale))
        // Leaving someone out and putting them back is everyone again.
        vm.toggleLineMember("bea")
        vm.toggleLineMember("bea")
        assertNull(vm.uiState.value.receiptDraft.line?.members)
        vm.saveReceiptLine()
        vm.toggleMember("marc")
        assertEquals(mapOf("ana" to 500L, "bea" to 500L), vm.uiState.value.split)
    }

    // Ticking what a scanned receipt bought (#100)

    /** A new expense from [itemisedReceipt], ready to save: its lines are LECHE, PAN and the discount DTO PAN. */
    private fun TestScope.scanned(
        repository: ItemRepository,
        spaces: SpaceRepository = people(),
    ): ExpenseViewModel {
        val vm = ExpenseViewModel(
            "space-1", "", "", "", controlled, spaces, auth, repository,
            FakeReceiptTextRecognizer(lines = itemisedReceipt),
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        vm.scan()
        vm.pickDate(LocalDate(2026, 11, 4))
        return vm
    }

    private suspend fun shoppingList(
        repository: ItemRepository = items,
        assignment: Assignment? = null,
        entries: List<String> = listOf("Leche", "Pan", "Queso", "Dto"),
        cost: Cost? = null,
    ): String = repository.create(
        "space-1",
        NewItem(
            "Shopping",
            modules = ItemModules(
                checklist = Checklist(entries.mapIndexed { index, text -> ChecklistEntry("e${index + 1}", text) }),
                assignment = assignment,
                cost = cost,
            ),
        ),
    )

    private suspend fun statusOf(listId: String, repository: ItemRepository = items) =
        repository.observeItems("space-1").first().single { it.id == listId }.status

    private suspend fun tickedEntries(repository: ItemRepository = items) =
        repository.observeItems("space-1").first().flatMap { it.modules.checklist?.entries.orEmpty() }
            .filter { it.checked }.map { it.text }

    @Test
    fun aSavedReceiptOffersTheEntriesItBoughtAndOnlyConfirmingTicksThem() = runTest {
        signIn()
        val listId = shoppingList()
        val vm = scanned(items)
        vm.save()

        val state = vm.uiState.value
        assertEquals(1, ledger.observeExpenses("space-1").first().size)
        // The discount is not something bought, and an entry no line has stays off.
        assertEquals(listOf("$listId/e1", "$listId/e2"), state.bought?.entries?.map { it.key })
        assertEquals(state.bought?.entries?.map { it.key }?.toSet(), state.bought?.ticked)
        assertFalse(state.closed)
        assertFalse(state.canSave)
        assertEquals(emptyList(), tickedEntries())

        vm.toggleBought("$listId/e2")
        assertEquals(setOf("$listId/e1"), vm.uiState.value.bought?.ticked)
        vm.confirmBought()
        assertEquals(listOf("Leche"), tickedEntries())
        assertNull(vm.uiState.value.bought)
        assertTrue(vm.uiState.value.closed)
    }

    @Test
    fun closingTheOfferLeavesTheListsAsTheyWereAndKeepsTheExpense() = runTest {
        signIn()
        shoppingList()
        val vm = scanned(items)
        vm.save()
        assertNotNull(vm.uiState.value.bought)
        // The form behind the sheet takes no edits while it is open.
        vm.onTitleChange("Other")
        assertEquals("MERCADONA S.A.", vm.uiState.value.title)

        vm.dismissBought()
        assertNull(vm.uiState.value.bought)
        assertTrue(vm.uiState.value.closed)
        assertEquals(emptyList(), tickedEntries())
        assertEquals(1, ledger.observeExpenses("space-1").first().size)
    }

    @Test
    fun withNothingToTickTheScreenClosesAsItAlwaysDid() = runTest {
        signIn()
        shoppingList(entries = listOf("Queso", "Dto"))
        val vm = scanned(items)
        vm.save()
        assertNull(vm.uiState.value.bought)
        assertTrue(vm.uiState.value.closed)
    }

    @Test
    fun anExpenseWithoutAScanOrOfAnEditOffersNothing() = runTest {
        signIn()
        shoppingList(entries = listOf("Pan"))
        val typed = open()
        typed.fill()
        typed.save()
        assertNull(typed.uiState.value.bought)
        assertTrue(typed.uiState.value.closed)

        val id = ledger.observeExpenses("space-1").first().single().id
        val edit = open(id)
        edit.onTitleChange("Bread")
        edit.save()
        assertNull(edit.uiState.value.bought)
        assertTrue(edit.uiState.value.closed)
    }

    @Test
    fun aTickThatFailsStaysInTheSheetAndTheRetryTicksOnlyWhatIsLeft() = runTest {
        signIn()
        val controlledItems = ControlledItemRepository(items)
        val listId = shoppingList(controlledItems)
        val vm = scanned(controlledItems)
        vm.save()

        var writes = 0
        controlledItems.beforeWrite = { if (writes++ == 0) error("Denied") }
        vm.confirmBought()
        val state = vm.uiState.value
        assertTrue(state.bought?.failed == true)
        assertFalse(state.bought.applying)
        assertFalse(state.closed)
        assertEquals(listOf("$listId/e1"), state.bought.entries.map { it.key })
        assertEquals(listOf("Pan"), tickedEntries())

        vm.confirmBought()
        assertEquals(listOf("Leche", "Pan"), tickedEntries())
        assertTrue(vm.uiState.value.closed)
        assertNull(vm.uiState.value.bought)
    }

    @Test
    fun theOfferCannotBeAppliedTwiceWhileItWrites() = runTest {
        signIn()
        val controlledItems = ControlledItemRepository(items)
        shoppingList(controlledItems)
        val vm = scanned(controlledItems)
        vm.save()

        val gate = CompletableDeferred<Unit>()
        controlledItems.beforeWrite = { gate.await() }
        vm.confirmBought()
        assertTrue(vm.uiState.value.bought?.applying == true)
        vm.confirmBought()
        vm.dismissBought()
        assertNotNull(vm.uiState.value.bought)
        assertFalse(vm.uiState.value.closed)

        gate.complete(Unit)
        assertEquals(2, controlledItems.writes.count { it == "checkEntry" })
        assertTrue(vm.uiState.value.closed)
    }

    @Test
    fun aFailedReadOfTheListsStillSavesAndClosesTheExpense() = runTest {
        signIn()
        val controlledItems = ControlledItemRepository(items)
        shoppingList(controlledItems)
        val vm = scanned(controlledItems)
        controlledItems.beforeRead = { error("Items unavailable") }
        vm.save()
        assertEquals(1, ledger.observeExpenses("space-1").first().size)
        assertNull(vm.uiState.value.bought)
        assertTrue(vm.uiState.value.closed)
        assertFalse(vm.uiState.value.failed)
    }

    @Test
    fun aFailedExpenseWriteOffersNothingAndKeepsTheForm() = runTest {
        signIn()
        shoppingList()
        val vm = scanned(items)
        controlled.failWrites = true
        vm.save()
        assertNull(vm.uiState.value.bought)
        assertTrue(vm.uiState.value.failed)
        assertFalse(vm.uiState.value.closed)
    }

    @Test
    fun aListWhoseLastOpenEntriesAreBoughtIsCompleted() = runTest {
        signIn()
        val finished = shoppingList(entries = listOf("Leche", "Pan", "Sal"))
        items.setEntryChecked("space-1", finished, "e3", true)
        val unfinished = shoppingList()
        val vm = scanned(items)
        vm.save()
        vm.confirmBought()

        // Sal was ticked before, so Leche and Pan were all that was open on this list.
        assertTrue(statusOf(finished) is ItemStatus.Done)
        // Queso and Dto are still open on the other list.
        assertEquals(ItemStatus.Open, statusOf(unfinished))
        assertTrue(vm.uiState.value.closed)
    }

    @Test
    fun aListWithAnEntryLeftOutStaysOpen() = runTest {
        signIn()
        val listId = shoppingList(entries = listOf("Leche", "Pan"))
        val vm = scanned(items)
        vm.save()
        vm.toggleBought("$listId/e2")
        vm.confirmBought()

        assertEquals(listOf("Leche"), tickedEntries())
        assertEquals(ItemStatus.Open, statusOf(listId))
    }

    @Test
    fun aListWithAPlannedCostIsTickedButNotCompletedSoItsExpenseIsNotAddedTwice() = runTest {
        signIn()
        val listId = shoppingList(entries = listOf("Leche", "Pan"), cost = Cost("ana", mapOf("ana" to 248L)))
        val vm = scanned(items)
        vm.save()
        vm.confirmBought()

        assertEquals(listOf("Leche", "Pan"), tickedEntries())
        assertEquals(ItemStatus.Open, statusOf(listId))
        assertEquals(1, ledger.observeExpenses("space-1").first().size)
        assertTrue(vm.uiState.value.closed)
    }

    @Test
    fun aCompletionThatFailsStaysInTheSheetAndTheRetryCompletesTheList() = runTest {
        signIn()
        val controlledItems = ControlledItemRepository(items)
        val listId = shoppingList(controlledItems, entries = listOf("Leche", "Pan"))
        val vm = scanned(controlledItems)
        vm.save()

        controlledItems.beforeWrite = { if (it == "complete") error("Denied") }
        vm.confirmBought()
        val offer = vm.uiState.value.bought
        assertTrue(offer?.failed == true)
        assertFalse(vm.uiState.value.closed)
        assertEquals(listOf("Leche", "Pan"), tickedEntries(controlledItems))
        assertEquals(ItemStatus.Open, statusOf(listId, controlledItems))
        assertEquals(listOf("$listId/e1", "$listId/e2"), offer?.entries?.map { it.key })

        controlledItems.beforeWrite = {}
        vm.confirmBought()
        assertTrue(statusOf(listId, controlledItems) is ItemStatus.Done)
        assertTrue(vm.uiState.value.closed)
    }

    @Test
    fun aRetryDoesNotCompleteAgainAListThatAlreadyWas() = runTest {
        signIn()
        val controlledItems = ControlledItemRepository(items)
        val first = shoppingList(controlledItems, entries = listOf("Leche"))
        val second = shoppingList(controlledItems, entries = listOf("Pan"))
        val vm = scanned(controlledItems)
        vm.save()

        var ticks = 0
        // The first list is ticked and completed; the tick of the second one fails.
        controlledItems.beforeWrite = { if (it == "checkEntry" && ticks++ == 1) error("Denied") }
        vm.confirmBought()
        assertTrue(vm.uiState.value.bought?.failed == true)
        assertEquals(listOf("$second/e1"), vm.uiState.value.bought?.entries?.map { it.key })
        assertTrue(statusOf(first, controlledItems) is ItemStatus.Done)

        vm.confirmBought()
        assertTrue(statusOf(second, controlledItems) is ItemStatus.Done)
        assertTrue(vm.uiState.value.closed)
        // One completion for each list: the retry did not repeat the first.
        assertEquals(2, controlledItems.writes.count { it == "complete" })
    }

    @Test
    fun whatTheUserLeftOutStaysInTheSheetAfterAFailedTick() = runTest {
        signIn()
        val controlledItems = ControlledItemRepository(items)
        val first = shoppingList(controlledItems, entries = listOf("Leche", "Pan"))
        val second = shoppingList(controlledItems, entries = listOf("Pan"))
        val vm = scanned(controlledItems)
        vm.save()
        vm.toggleBought("$first/e2")

        // The first list's Leche is ticked; the tick of the second list's Pan fails.
        var ticks = 0
        controlledItems.beforeWrite = { if (it == "checkEntry" && ++ticks == 2) error("Denied") }
        vm.confirmBought()
        val offer = vm.uiState.value.bought
        assertEquals(setOf("$second/e1"), offer?.ticked)
        assertEquals(listOf("$first/e2", "$second/e1"), offer?.entries?.map { it.key })
        assertTrue(offer?.failed == true)
    }

    @Test
    fun onlyTheListsTheMemberMayTickAreOffered() = runTest {
        // Bea makes the lists; Ana, who may not plan for others, only does what is hers or no one's.
        auth.register("bea", "secret", "Bea")
        val restricted = FakeSpaceRepository.withMembers(
            "ana" to Role.MEMBER, "bea" to Role.MEMBER,
            permissions = Permissions(plan = false),
        )
        shoppingList(assignment = Assignment.ToMembers(setOf("bea")))
        val anyones = shoppingList(assignment = Assignment.Anyone)
        signIn()
        val vm = scanned(items, restricted)
        vm.save()
        // Only the list that is no one's: the other one is Bea's, and she did not plan it for Ana.
        assertEquals(listOf("$anyones/e1", "$anyones/e2"), vm.uiState.value.bought?.entries?.map { it.key })
    }
}
