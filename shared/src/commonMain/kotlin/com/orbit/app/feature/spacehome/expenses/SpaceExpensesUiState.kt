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
    val pickingMember: Boolean = false,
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

    /** All three filters affect the ledger alone, never balances or settlement proposals. */
    val shownEntries: List<Expense>
        get() = if (memberFilter == ExpenseMemberFilter.Mine && me == null) emptyList() else
            filterExpenses(entries, month, filteredMemberId).filter(filter.matches)

    val filterMembers: List<ItemFace> get() = faces.values.sortedWith(compareBy({ it.name }, { it.id }))

    /** Every member's balance, the user's own first. */
    val balanceRows: List<MemberBalance> get() = balances.members.sortedByDescending { it.memberId == me }

    /** The payments the user is in, paying or getting paid: the only ones Settle up shows. */
    val myPayments: List<SuggestedPayment>
        get() = balances.payments.filter { it.paidBy == me || it.paidTo == me }

    val paymentChanged: Boolean
        get() = pendingPayment != null && pendingPayment !in balances.payments && !loading && !loadFailed && !submitting

    val canConfirm: Boolean
        get() = pendingPayment != null && pendingPayment.paidBy == me && pendingPayment in balances.payments && !loading && !loadFailed && !submitting
}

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
