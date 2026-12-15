package com.orbit.app.feature.spacehome.expenses

import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.domain.model.ExpenseKind
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.MemberBalance
import com.orbit.app.domain.model.NewExpense
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Space
import com.orbit.app.domain.model.SuggestedPayment
import com.orbit.app.domain.usecase.DateRange
import com.orbit.app.domain.usecase.MemberFilter
import com.orbit.app.testing.ControlledExpenseRepository
import com.orbit.app.testing.FakeSpaceRepository
import com.orbit.app.testing.FlakySpaceRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryExpenseRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn

@OptIn(ExperimentalCoroutinesApi::class)
class SpaceExpensesViewModelTest : ComposeTest() {
    private val auth = InMemoryAuthRepository()
    private val ledger = InMemoryExpenseRepository(auth)

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun teardown() {
        Dispatchers.resetMain()
    }

    /**
     * Waits for a confirmed settlement to finish. Its title is read from the string resources, which is real I/O that
     * `advanceUntilIdle` does not wait for.
     */
    private suspend fun SpaceExpensesViewModel.settled() = uiState.first { !it.submitting }

    @Test
    fun observesAddsEditsAndDeletesInDateOrderAndKeepsSpacesSeparate() = runTest {
        auth.register("ana", "secret", "Ana")
        val spaces = FakeSpaceRepository.withMembers("ana" to com.orbit.app.domain.model.Role.OWNER)
        val vm = SpaceExpensesViewModel("space-1", ledger, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        assertTrue(vm.uiState.value.entries.isEmpty())
        val older = ledger.add("space-1", NewExpense("Old", "ana", mapOf("ana" to 10L), LocalDate(2026, 11, 1)))
        val newer = ledger.add("space-1", NewExpense("New", "ana", mapOf("ana" to 20L), LocalDate(2026, 11, 2)))
        ledger.add("other", NewExpense("Other", "ana", mapOf("ana" to 99L), LocalDate(2026, 11, 3)))
        assertEquals(listOf(newer, older), vm.uiState.value.entries.map { it.id })
        assertEquals("ana", vm.uiState.value.faces["ana"]?.name)
        ledger.edit("space-1", older, "Edited", "ana", mapOf("ana" to 30L), LocalDate(2026, 11, 4), null)
        assertEquals("Edited", vm.uiState.value.entries.first().title)
        ledger.delete("space-1", older)
        assertEquals(listOf(newer), vm.uiState.value.entries.map { it.id })
    }

    @Test
    fun settleUpListsEveryPaymentWithTheSignedInUsersFirst() = runTest {
        auth.register("ana", "secret", "Ana")
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER, "marc" to Role.MEMBER)
        val vm = SpaceExpensesViewModel("space-1", ledger, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        assertEquals("ana", vm.uiState.value.me)
        ledger.add("space-1", NewExpense("Food", "marc", mapOf("bea" to 500L), LocalDate(2026, 11, 1)))
        assertEquals(listOf(SuggestedPayment("bea", "marc", 500L)), vm.uiState.value.balances.payments)
        assertEquals(listOf(SuggestedPayment("bea", "marc", 500L)), vm.uiState.value.payments)
        ledger.add("space-1", NewExpense("Taxi", "ana", mapOf("marc" to 300L), LocalDate(2026, 11, 2)))
        assertEquals(SuggestedPayment("bea", "ana", 300L), vm.uiState.value.payments.first())
        assertEquals(vm.uiState.value.balances.payments.toSet(), vm.uiState.value.payments.toSet())
        assertEquals("bea", vm.uiState.value.name("bea"))
        assertEquals("gone", vm.uiState.value.name("gone"))
    }

    @Test
    fun filtersTheLedgerBetweenExpensesAndReimbursements() = runTest {
        auth.register("ana", "secret", "Ana")
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER)
        val vm = SpaceExpensesViewModel("space-1", ledger, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        val food = ledger.add("space-1", NewExpense("Food", "ana", mapOf("bea" to 500L), today))
        val paid = ledger.add(
            "space-1",
            NewExpense(
                "Reimbursement",
                "bea",
                mapOf("ana" to 500L),
                today.plus(1, DateTimeUnit.DAY),
                ExpenseKind.SETTLEMENT
            ),
        )

        assertEquals(listOf(paid, food), vm.uiState.value.shownEntries.map { it.id })
        vm.selectFilter(ExpenseFilter.EXPENSES)
        assertEquals(listOf(food), vm.uiState.value.shownEntries.map { it.id })
        vm.selectFilter(ExpenseFilter.REIMBURSEMENTS)
        assertEquals(listOf(paid), vm.uiState.value.shownEntries.map { it.id })
        assertEquals(2, vm.uiState.value.entries.size)
    }

    @Test
    fun aTimeRangeKeepsWhatIsDatedInItWithoutChangingBalances() = runTest {
        auth.register("ana", "secret", "Ana")
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER)
        val vm = SpaceExpensesViewModel("space-1", ledger, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        val now = ledger.add("space-1", NewExpense("Now", "ana", mapOf("bea" to 500L), today))
        ledger.add("space-1", NewExpense("Old", "ana", mapOf("bea" to 300L), today.minus(2, DateTimeUnit.MONTH)))
        val balances = vm.uiState.value.balances

        vm.selectRange(DateRange.MONTH)
        assertEquals(listOf(now), vm.uiState.value.shownEntries.map { it.id })
        assertEquals(1, vm.uiState.value.filterCount)
        assertEquals(balances, vm.uiState.value.balances)
        vm.selectRange(DateRange.ANY)
        assertEquals(2, vm.uiState.value.shownEntries.size)
    }

    @Test
    fun combinesPersonAndKindWithoutChangingBalancesAndFollowsLedgerEdits() = runTest {
        auth.register("ana", "secret", "Ana")
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER, "cam" to Role.MEMBER)
        val vm = SpaceExpensesViewModel("space-1", ledger, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        val older =
            ledger.add("space-1", NewExpense("Old", "bea", mapOf("ana" to 50L), today.minus(2, DateTimeUnit.MONTH)))
        val mine = ledger.add("space-1", NewExpense("Mine", "ana", mapOf("bea" to 100L), today))
        val shared = ledger.add("space-1", NewExpense("Shared", "bea", mapOf("ana" to 80L), today))
        val other = ledger.add("space-1", NewExpense("Other", "bea", mapOf("cam" to 20L), today))
        val paid = ledger.add("space-1", NewExpense("Paid", "bea", mapOf("ana" to 10L), today, ExpenseKind.SETTLEMENT))
        val balances = vm.uiState.value.balances
        val payments = vm.uiState.value.payments
        vm.selectMemberFilter(MemberFilter.Mine)
        assertEquals(setOf(older, mine, shared, paid), vm.uiState.value.shownEntries.map { it.id }.toSet())
        vm.selectFilter(ExpenseFilter.EXPENSES)
        assertEquals(setOf(older, mine, shared), vm.uiState.value.shownEntries.map { it.id }.toSet())
        vm.openFilters()
        assertTrue(vm.uiState.value.filtering)
        vm.selectMemberFilter(MemberFilter.Member("cam"))
        assertTrue(vm.uiState.value.filtering)
        assertEquals(MemberFilter.Member("cam"), vm.uiState.value.memberFilter)
        assertEquals(listOf(other), vm.uiState.value.shownEntries.map { it.id })
        assertEquals(balances, vm.uiState.value.balances)
        assertEquals(payments, vm.uiState.value.payments)
        ledger.edit("space-1", other, "Changed", "bea", mapOf("ana" to 20L), today, null)
        assertTrue(vm.uiState.value.shownEntries.isEmpty())
        vm.selectMemberFilter(MemberFilter.All)
        assertEquals(setOf(older, mine, shared, other), vm.uiState.value.shownEntries.map { it.id }.toSet())
        ledger.delete("space-1", other)
        assertEquals(setOf(older, mine, shared), vm.uiState.value.shownEntries.map { it.id }.toSet())
    }

    @Test
    fun theLedgerGoesByDayUnderTheUsersOwnBalanceAndTheViewSwitches() = runTest {
        auth.register("ana", "secret", "Ana")
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER)
        val vm = SpaceExpensesViewModel("space-1", ledger, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        val later = today.plus(1, DateTimeUnit.DAY)
        ledger.add("space-1", NewExpense("Food", "ana", mapOf("ana" to 300L, "bea" to 300L), today))
        ledger.add("space-1", NewExpense("Taxi", "bea", mapOf("ana" to 100L), later))
        ledger.add("space-1", NewExpense("Paid", "bea", mapOf("ana" to 50L), later, ExpenseKind.SETTLEMENT))

        val days = vm.uiState.value.days
        assertEquals(listOf(later, today), days.map { it.first })
        assertEquals(listOf(2, 1), days.map { it.second.size })
        assertEquals(150L, vm.uiState.value.myBalance?.cents)
        assertEquals(0, vm.uiState.value.filterCount)
        vm.selectMemberFilter(MemberFilter.Mine)
        vm.selectFilter(ExpenseFilter.EXPENSES)
        assertEquals(2, vm.uiState.value.filterCount)

        vm.switchView()
        assertTrue(vm.uiState.value.onBalances)
        vm.switchView()
        assertFalse(vm.uiState.value.onBalances)
    }

    @Test
    fun keepsPicksAfterCollectionStopsAndAcrossReadFailuresAndRetry() = runTest {
        auth.register("ana", "secret", "Ana")
        val controlled = ControlledExpenseRepository(ledger)
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER)
        val vm = SpaceExpensesViewModel("space-1", controlled, spaces, auth)
        var collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        vm.selectMemberFilter(MemberFilter.Mine)
        vm.selectFilter(ExpenseFilter.REIMBURSEMENTS)
        vm.openFilters()
        collector.cancel()
        advanceTimeBy(5_001)
        controlled.readFailures = 1
        collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        assertTrue(vm.uiState.value.loadFailed)
        vm.retry()
        assertFalse(vm.uiState.value.loadFailed)
        assertEquals(MemberFilter.Mine, vm.uiState.value.memberFilter)
        assertEquals(ExpenseFilter.REIMBURSEMENTS, vm.uiState.value.filter)
        assertTrue(vm.uiState.value.filtering)
        collector.cancel()
    }

    @Test
    fun pickerCanBeDismissedAndSelectsFormerMembersAndZeroShares() = runTest {
        auth.register("ana", "secret", "Ana")
        val spaces = FakeSpaceRepository(
            Space("space-1", "Flat", 0, listOf("ana"), mapOf("bea" to "Beatrice")),
            listOf(Member("ana", "Ana", null, Role.OWNER)),
        )
        val vm = SpaceExpensesViewModel("space-1", ledger, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        ledger.add(
            "space-1", NewExpense(
                "Zero", "ana", mapOf("ana" to 100L), LocalDate(2026, 12, 1),
                customAllocation = mapOf("ana" to false, "bea" to true)
            )
        )
        vm.openFilters()
        vm.dismissFilters()
        assertFalse(vm.uiState.value.filtering)
        assertEquals(MemberFilter.All, vm.uiState.value.memberFilter)
        vm.openFilters()
        vm.selectMemberFilter(MemberFilter.Member("missing"))
        assertTrue(vm.uiState.value.filtering)
        assertEquals(MemberFilter.All, vm.uiState.value.memberFilter)
        vm.selectMemberFilter(MemberFilter.Member("bea"))
        assertEquals(MemberFilter.Member("bea"), vm.uiState.value.memberFilter)
        assertEquals(listOf("Ana", "Beatrice"), vm.uiState.value.filterMembers.map { it.name })
        assertEquals("Zero", vm.uiState.value.shownEntries.single().title)
        vm.selectMemberFilter(MemberFilter.Mine)
        assertEquals("Zero", vm.uiState.value.shownEntries.single().title)
        auth.signOut()
        assertTrue(vm.uiState.value.shownEntries.isEmpty())
    }

    @Test
    fun listsEveryMembersBalanceWithTheUsersOwnFirst() = runTest {
        auth.register("marc", "secret", "Marc")
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER, "marc" to Role.MEMBER)
        val vm = SpaceExpensesViewModel("space-1", ledger, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }

        assertEquals(listOf("marc", "ana", "bea"), vm.uiState.value.balanceRows.map { it.memberId })
    }

    @Test
    fun ledgerAndMemberAndSpaceReadsAllExposeFailureAndRetry() = runTest {
        val controlled = ControlledExpenseRepository(ledger).apply { readFailures = 1 }
        val cases = listOf(
            controlled to FlakySpaceRepository(),
            ledger to FlakySpaceRepository(memberFailures = 1),
            ledger to FlakySpaceRepository(spaceFailures = 1),
        )
        for ((expenses, spaces) in cases) {
            val vm = SpaceExpensesViewModel("space-1", expenses, spaces, auth)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
            assertTrue(vm.uiState.value.loadFailed)
            assertFalse(vm.uiState.value.loading)
            vm.retry()
            assertFalse(vm.uiState.value.loadFailed)
            assertEquals("ana", vm.uiState.value.faces["ana"]?.name)
        }
    }

    @Test
    fun balancesFollowAddsEditsAndDeletesAndIncludeCurrentZeroBalances() = runTest {
        auth.register("ana", "secret", "Ana")
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER, "cam" to Role.MEMBER)
        val vm = SpaceExpensesViewModel("space-1", ledger, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        assertEquals(listOf(0L, 0L, 0L), vm.uiState.value.balances.members.map { it.cents })
        val id = ledger.add(
            "space-1",
            NewExpense("Food", "ana", mapOf("ana" to 1000L, "bea" to 1000L), LocalDate(2026, 11, 4))
        )
        assertEquals(
            listOf(MemberBalance("ana", 1000), MemberBalance("bea", -1000), MemberBalance("cam", 0)),
            vm.uiState.value.balances.members
        )
        assertEquals(listOf(SuggestedPayment("bea", "ana", 1000)), vm.uiState.value.balances.payments)
        ledger.add("other", NewExpense("Elsewhere", "bea", mapOf("ana" to 999L), LocalDate(2026, 11, 4)))
        assertEquals(1000L, vm.uiState.value.balances.members.first().cents)
        ledger.edit("space-1", id, "Food", "ana", mapOf("bea" to 500L), LocalDate(2026, 11, 4), null)
        assertEquals(listOf(SuggestedPayment("bea", "ana", 500)), vm.uiState.value.balances.payments)
        ledger.delete("space-1", id)
        assertTrue(vm.uiState.value.balances.payments.isEmpty())
        assertTrue(vm.uiState.value.balances.members.all { it.cents == 0L })
    }

    @Test
    fun onlyConfirmationWritesTheExactSettlementAndDeletingItRestoresTheDebt() = runTest {
        auth.register("ana", "secret", "Ana")
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER)
        ledger.add("space-1", NewExpense("Food", "bea", mapOf("ana" to 1240L), LocalDate(2026, 11, 4)))
        val controlled = ControlledExpenseRepository(ledger)
        val vm = SpaceExpensesViewModel("space-1", controlled, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        val payment = vm.uiState.value.balances.payments.single()
        vm.confirmSettlement()
        vm.requestSettlement(payment.copy(paidBy = "bea", paidTo = "ana"))
        assertNull(vm.uiState.value.pendingPayment)
        vm.requestSettlement(payment.copy(cents = 1))
        assertNull(vm.uiState.value.pendingPayment)
        vm.requestSettlement(payment)
        assertTrue(vm.uiState.value.canConfirm)
        assertEquals(0, controlled.writes)
        vm.dismissSettlement()
        vm.confirmSettlement()
        assertEquals(0, controlled.writes)
        vm.requestSettlement(payment)
        val before = Clock.System.todayIn(TimeZone.currentSystemDefault())
        vm.confirmSettlement()
        vm.settled()
        val after = Clock.System.todayIn(TimeZone.currentSystemDefault())
        assertEquals(1, controlled.writes)
        assertNull(vm.uiState.value.pendingPayment)
        assertFalse(vm.uiState.value.submitting)
        assertFalse(vm.uiState.value.failed)
        val entry = vm.uiState.value.entries.single { it.kind == ExpenseKind.SETTLEMENT }
        assertEquals("ana", entry.paidBy)
        assertEquals(mapOf("bea" to 1240L), entry.split)
        assertEquals("ana", entry.createdBy)
        assertTrue(entry.title.isNotBlank())
        assertTrue(entry.date == before || entry.date == after)
        assertNull(entry.itemId)
        assertTrue(vm.uiState.value.balances.payments.isEmpty())
        assertTrue(vm.uiState.value.balances.members.all { it.cents == 0L })
        ledger.delete("space-1", entry.id)
        assertEquals(listOf(payment), vm.uiState.value.balances.payments)
    }

    @Test
    fun failedWriteKeepsConfirmationAndRetryPreventsDoubleSubmission() = runTest {
        auth.register("ana", "secret", "Ana")
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER)
        ledger.add("space-1", NewExpense("Food", "bea", mapOf("ana" to 1240L), LocalDate(2026, 11, 4)))
        val controlled = ControlledExpenseRepository(ledger).apply { failWrites = true }
        val vm = SpaceExpensesViewModel("space-1", controlled, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        val payment = vm.uiState.value.balances.payments.single()
        vm.requestSettlement(payment)
        vm.confirmSettlement()
        vm.settled()
        assertTrue(vm.uiState.value.failed)
        assertTrue(vm.uiState.value.canConfirm)
        assertEquals(payment, vm.uiState.value.pendingPayment)
        assertEquals(listOf(payment), vm.uiState.value.balances.payments)
        controlled.failWrites = false
        controlled.gate = CompletableDeferred()
        vm.confirmSettlement()
        runCurrent()
        assertTrue(vm.uiState.value.submitting)
        assertFalse(vm.uiState.value.failed)
        assertFalse(vm.uiState.value.canConfirm)
        vm.confirmSettlement()
        vm.dismissSettlement()
        vm.requestSettlement(payment)
        assertEquals(payment, vm.uiState.value.pendingPayment)
        assertEquals(2, controlled.writes)
        controlled.gate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(2, controlled.writes)
        assertEquals(1, vm.uiState.value.entries.count { it.kind == ExpenseKind.SETTLEMENT })
        assertNull(vm.uiState.value.pendingPayment)
    }

    @Test
    fun changedLedgerDisablesTheOldConfirmationAndRequiresANewSelection() = runTest {
        auth.register("ana", "secret", "Ana")
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER)
        val id = ledger.add("space-1", NewExpense("Food", "bea", mapOf("ana" to 1240L), LocalDate(2026, 11, 4)))
        val controlled = ControlledExpenseRepository(ledger)
        val vm = SpaceExpensesViewModel("space-1", controlled, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        vm.requestSettlement(vm.uiState.value.balances.payments.single())
        ledger.edit("space-1", id, "Food", "bea", mapOf("ana" to 500L), LocalDate(2026, 11, 4), null)
        assertTrue(vm.uiState.value.paymentChanged)
        assertFalse(vm.uiState.value.canConfirm)
        vm.confirmSettlement()
        assertEquals(0, controlled.writes)
        vm.dismissSettlement()
        assertNull(vm.uiState.value.pendingPayment)
        vm.requestSettlement(vm.uiState.value.balances.payments.single())
        assertTrue(vm.uiState.value.canConfirm)
        vm.confirmSettlement()
        vm.settled()
        assertEquals(mapOf("bea" to 500L), vm.uiState.value.entries.single { it.kind == ExpenseKind.SETTLEMENT }.split)
    }

    @Test
    fun formerMembersKeepTheirNamesAndCanBeSettledWithoutAMemberDocument() = runTest {
        auth.register("ana", "secret", "Ana")
        val spaces = FakeSpaceRepository(
            Space("space-1", "Flat", 0, listOf("ana"), mapOf("bea" to "Beatrice")),
            listOf(Member("ana", "Ana", null, Role.OWNER)),
        )
        ledger.add("space-1", NewExpense("Food", "bea", mapOf("ana" to 100L), LocalDate(2026, 11, 4)))
        val vm = SpaceExpensesViewModel("space-1", ledger, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        assertEquals("Beatrice", vm.uiState.value.faces["bea"]?.name)
        vm.requestSettlement(vm.uiState.value.balances.payments.single())
        vm.confirmSettlement()
        vm.settled()
        assertEquals(listOf(MemberBalance("ana", 0)), vm.uiState.value.balances.members)
    }

    @Test
    fun calculationFailureIsShownAsLoadFailureAndCanBeRetriedAfterLedgerCorrection() = runTest {
        auth.register("ana", "secret", "Ana")
        val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "bea" to Role.MEMBER)
        ledger.add("space-1", NewExpense("First", "ana", mapOf("bea" to Long.MAX_VALUE), LocalDate(2026, 11, 4)))
        val invalid = ledger.add("space-1", NewExpense("Second", "ana", mapOf("bea" to 1L), LocalDate(2026, 11, 4)))
        val vm = SpaceExpensesViewModel("space-1", ledger, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        assertTrue(vm.uiState.value.loadFailed)
        assertFalse(vm.uiState.value.canConfirm)
        vm.requestSettlement(SuggestedPayment("bea", "ana", 1))
        assertNull(vm.uiState.value.pendingPayment)
        ledger.delete("space-1", invalid)
        vm.retry()
        assertFalse(vm.uiState.value.loadFailed)
        assertEquals(Long.MAX_VALUE, vm.uiState.value.balances.payments.single().cents)
    }
}
