package com.orbit.app.feature.spacehome.expenses

import com.orbit.app.domain.model.Balances
import com.orbit.app.domain.model.DEFAULT_CURRENCY
import com.orbit.app.domain.model.Expense
import com.orbit.app.domain.model.ExpenseKind
import com.orbit.app.domain.model.MemberBalance
import com.orbit.app.domain.model.SuggestedPayment
import com.orbit.app.domain.usecase.filterExpenses
import com.orbit.app.feature.item.ItemFace
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.expenses_balances
import orbit.shared.generated.resources.expenses_filter_all_kinds
import orbit.shared.generated.resources.filter_expenses
import orbit.shared.generated.resources.filter_reimbursements
import org.jetbrains.compose.resources.StringResource
import kotlin.time.Clock

data class SpaceExpensesUiState(
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    /** The space's currency: every amount here is in its minor unit. */
    val currency: String = DEFAULT_CURRENCY,
    val entries: List<Expense> = emptyList(),
    /** Members, and former members by the name they left with, in their colour and shape. */
    val faces: Map<String, ItemFace> = emptyMap(),
    /** The signed-in user, whose payments Settle up shows. */
    val me: String? = null,
    val balances: Balances = Balances(emptyList(), emptyList()),
    val pendingPayment: SuggestedPayment? = null,
    val submitting: Boolean = false,
    val failed: Boolean = false,
    val filter: ExpenseFilter = ExpenseFilter.ALL,
    val month: LocalDate = currentMonth(),
    val memberFilter: ExpenseMemberFilter = ExpenseMemberFilter.All,
    /** The filter sheet is open. */
    val filtering: Boolean = false,
    val tab: ExpensesTab = ExpensesTab.EXPENSES,
    val today: LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault()),
) {
    fun name(id: String): String = faces[id]?.name ?: id

    private val filteredMemberId: String?
        get() = when (val selected = memberFilter) {
            ExpenseMemberFilter.All -> null
            ExpenseMemberFilter.Mine -> me
            is ExpenseMemberFilter.Member -> selected.id
        }

    val selectedMemberName: String?
        get() = (memberFilter as? ExpenseMemberFilter.Member)?.let { name(it.id) }

    /** How many filters the sheet has on: the button that opens it shows the count. */
    val filterCount: Int
        get() = (if (memberFilter == ExpenseMemberFilter.All) 0 else 1) + (if (filter == ExpenseFilter.ALL) 0 else 1)

    /** All three filters affect the ledger alone, never balances or settlement proposals. */
    val shownEntries: List<Expense>
        get() = if (memberFilter == ExpenseMemberFilter.Mine && me == null) emptyList() else
            filterExpenses(entries, month, filteredMemberId).filter(filter.matches)

    val filterMembers: List<ItemFace> get() = faces.values.sortedWith(compareBy({ it.name }, { it.id }))

    /** The ledger of the month by day, newest first, each with what was spent on it (reimbursements are not spending). */
    val days: List<ExpenseDay>
        get() = shownEntries.groupBy { it.date }.map { (date, entries) ->
            ExpenseDay(date, entries, entries.filter { it.kind != ExpenseKind.SETTLEMENT }.sumOf { it.total })
        }

    /** The user's own balance, which heads both tabs. Null until it is known, or when they are not a member. */
    val myBalance: MemberBalance? get() = balances.members.firstOrNull { it.memberId == me }

    /** Every member's balance, the user's own first. */
    val balanceRows: List<MemberBalance> get() = balances.members.sortedByDescending { it.memberId == me }

    /** The payments that would settle the group, the ones the user is in first. */
    val payments: List<SuggestedPayment>
        get() = balances.payments.sortedByDescending { it.paidBy == me || it.paidTo == me }

    val paymentChanged: Boolean
        get() = pendingPayment != null && pendingPayment !in balances.payments && !loading && !loadFailed && !submitting

    val canConfirm: Boolean
        get() = pendingPayment != null && pendingPayment.paidBy == me && pendingPayment in balances.payments && !loading && !loadFailed && !submitting
}

/** The two halves of Expenses: the ledger, and who owes whom. */
enum class ExpensesTab(val label: StringResource) {
    EXPENSES(Res.string.filter_expenses),
    BALANCES(Res.string.expenses_balances),
}

data class ExpenseDay(val date: LocalDate, val entries: List<Expense>, val spent: Long)

sealed interface ExpenseMemberFilter {
    data object All : ExpenseMemberFilter
    data object Mine : ExpenseMemberFilter
    data class Member(val id: String) : ExpenseMemberFilter
}

internal fun currentMonth(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault()).let {
    LocalDate(it.year, it.month, 1)
}

/** The filters over the ledger: spending, or the reimbursements recorded through Settle up. */
enum class ExpenseFilter(val label: StringResource, val matches: (Expense) -> Boolean) {
    ALL(Res.string.expenses_filter_all_kinds, { true }),
    EXPENSES(Res.string.filter_expenses, { it.kind != ExpenseKind.SETTLEMENT }),
    REIMBURSEMENTS(Res.string.filter_reimbursements, { it.kind == ExpenseKind.SETTLEMENT }),
}
