package com.orbit.app.feature.expense

import com.orbit.app.core.deviceMoneyLocale
import com.orbit.app.core.moneyInput
import com.orbit.app.domain.model.*
import com.orbit.app.feature.spacehome.expenses.SpaceExpensesViewModel
import com.orbit.app.testing.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class CurrencyExpenseFlowTest : com.orbit.app.core.designsystem.ComposeTest() {
    @BeforeTest
    fun setup() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun teardown() = Dispatchers.resetMain()

    @Test
    fun everyCurrencySavesEverySplitAndBalancesWithoutChangingTheTotal() = runTest {
        val auth = InMemoryAuthRepository()
        auth.signIn("ana", "secret")
        val spaces = InMemorySpaceRepository(auth)
        val ledger = InMemoryExpenseRepository(auth)
        val items = InMemoryItemRepository(auth)
        for (currency in SpaceCurrency.all) {
            val id = spaces.createSpace(currency.code, 0, currency)
            spaces.addMember(id, Member("bea", "Bea", null, Role.MEMBER))
            for (mode in ExpenseSplit.entries) {
                val vm = ExpenseViewModel(id, "", "", "", ledger, spaces, auth, items)
                val collector =
                    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
                vm.onTitleChange("Food")
                val amount = 12L * currency.factor
                vm.onAmountChange(moneyInput(amount, deviceMoneyLocale(), currency.decimals))
                vm.selectSplit(mode)
                assertTrue(vm.uiState.value.canSave, "${currency.code} $mode")
                assertEquals(amount, vm.uiState.value.split?.values?.sum())
                vm.save()
                assertTrue(vm.uiState.value.closed, "${currency.code} $mode")
                val saved = ledger.observeExpenses(id).first().first()
                assertEquals(currency.decimals, saved.amountDecimals)
                assertEquals(amount, saved.total)
                val edit = ExpenseViewModel(id, saved.id, "", "", ledger, spaces, auth, items)
                val editing =
                    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { edit.uiState.collect {} }
                assertEquals(saved.split, edit.uiState.value.split)
                assertEquals(amount, edit.uiState.value.cents)
                editing.cancel()
                collector.cancel()
                advanceTimeBy(5001)
                runCurrent()
            }
            val costForm = ExpenseViewModel(id, "", "", "null", ledger, spaces, auth, items)
            val costCollector =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { costForm.uiState.collect {} }
            costForm.onAmountChange(moneyInput(12L * currency.factor, deviceMoneyLocale(), currency.decimals))
            costForm.save()
            val cost =
                requireNotNull(com.orbit.app.core.navigation.decodePlannedCost(requireNotNull(costForm.uiState.value.plannedCost)))
            assertEquals(currency.decimals, cost.amountDecimals)
            assertEquals(12L * currency.factor, cost.total)
            val itemId = items.create(id, NewItem("Shopping", modules = ItemModules(cost = cost)))
            val item = items.observeItems(id).first().single()
            val charge = requireNotNull(
                com.orbit.app.domain.usecase.itemCostExpense(
                    item,
                    listOf("ana", "bea"),
                    kotlinx.datetime.LocalDate(2026, 12, 1)
                )
            )
            assertEquals(itemId, charge.itemId)
            assertEquals(cost.split, charge.split)
            assertEquals(currency.decimals, charge.amountDecimals)
            costCollector.cancel()
            advanceTimeBy(5001)
            runCurrent()
            val tab = SpaceExpensesViewModel(id, ledger, spaces, auth)
            val collecting = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { tab.uiState.collect {} }
            assertFalse(tab.uiState.value.loadFailed)
            assertEquals(currency, tab.uiState.value.currency)
            assertEquals(4, tab.uiState.value.entries.size)
            assertEquals(0L, tab.uiState.value.balances.members.sumOf { it.cents })
            ledger.add(
                id,
                NewExpense(
                    "Other",
                    "bea",
                    mapOf("ana" to 100L * currency.factor),
                    kotlinx.datetime.LocalDate(2026, 12, 1),
                    amountDecimals = currency.decimals
                )
            )
            val payment = tab.uiState.value.myPayments.single()
            assertEquals("ana", payment.paidBy)
            tab.requestSettlement(payment)
            assertTrue(tab.uiState.value.canConfirm)
            tab.confirmSettlement()
            val settled = tab.uiState.first { !it.submitting }
            assertFalse(settled.failed)
            runCurrent()
            assertTrue(tab.uiState.value.balances.members.all { it.cents == 0L })
            assertTrue(
                ledger.observeExpenses(id).first()
                    .any { it.kind == ExpenseKind.SETTLEMENT && it.amountDecimals == currency.decimals })
            collecting.cancel()
            advanceTimeBy(5001)
            runCurrent()
        }
    }

    @Test
    fun aCurrencyChangeCannotReinterpretOrSaveAnOpenDraft() = runTest {
        val auth = InMemoryAuthRepository()
        auth.signIn("ana", "secret")
        val spaces = InMemorySpaceRepository(auth)
        val id = spaces.createSpace("Home", 0, SpaceCurrency.EUR)
        val ledger = InMemoryExpenseRepository(auth)
        val vm = ExpenseViewModel(id, "", "", "", ledger, spaces, auth, InMemoryItemRepository(auth))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.onTitleChange("Food")
        vm.onAmountChange(moneyInput(1050, deviceMoneyLocale()))
        spaces.changeCurrency(id, requireNotNull(SpaceCurrency.of("JPY")))
        assertTrue(vm.uiState.value.currencyChanged)
        assertEquals(SpaceCurrency.EUR, vm.uiState.value.currency)
        assertFalse(vm.uiState.value.canSave)
        vm.save()
        assertTrue(ledger.observeExpenses(id).first().isEmpty())
    }

    @Test
    fun missingSpaceCannotDisplayALedgerInAGuessedCurrency() = runTest {
        val auth = InMemoryAuthRepository()
        auth.signIn("ana", "secret")
        val spaces = InMemorySpaceRepository(auth)
        val ledger = InMemoryExpenseRepository(auth)
        val tab = SpaceExpensesViewModel("missing", ledger, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { tab.uiState.collect {} }
        assertTrue(tab.uiState.value.loading)
        assertTrue(tab.uiState.value.entries.isEmpty())
        assertFalse(tab.uiState.value.canConfirm)
    }

    @Test
    fun failedSpaceReadDoesNotLabelAnItemCostAsEuros() = runTest {
        val auth = InMemoryAuthRepository()
        auth.signIn("ana", "secret")
        val spaces = InMemorySpaceRepository(auth)
        val items = InMemoryItemRepository(auth)
        val id = items.create(
            "space-1",
            NewItem("Food", modules = ItemModules(cost = Cost("ana", mapOf("ana" to 12345L), amountDecimals = 3)))
        )
        val failing = object : com.orbit.app.domain.repository.SpaceRepository by spaces {
            override fun observeSpaces() = kotlinx.coroutines.flow.flow<List<Space>> { error("Unavailable") }
        }
        val vm = com.orbit.app.feature.item.ItemViewModel(
            "space-1",
            id,
            "",
            items,
            failing,
            auth,
            com.orbit.app.core.PlanDraft()
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        assertFalse(vm.uiState.value.currencyAvailable)
        assertEquals(12345L, vm.uiState.value.cost?.total)
    }
}
