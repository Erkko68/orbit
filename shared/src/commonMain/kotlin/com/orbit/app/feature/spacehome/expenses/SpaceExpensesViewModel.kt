package com.orbit.app.feature.spacehome.expenses

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.Load
import com.orbit.app.core.asLoad
import com.orbit.app.core.attempt
import com.orbit.app.core.valueOrNull
import com.orbit.app.domain.model.SpaceCurrency
import com.orbit.app.domain.model.rescaleShares
import com.orbit.app.domain.model.Balances
import com.orbit.app.domain.model.Expense
import com.orbit.app.domain.model.ExpenseKind
import com.orbit.app.domain.model.MemberBalance
import com.orbit.app.domain.model.NewExpense
import com.orbit.app.domain.model.SuggestedPayment
import com.orbit.app.domain.model.newestFirst
import com.orbit.app.domain.model.validateExpense
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ExpenseRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.domain.usecase.calculateBalances
import com.orbit.app.domain.usecase.filterExpenses
import com.orbit.app.feature.item.ItemFace
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.expenses_settlement_title
import orbit.shared.generated.resources.filter_all
import orbit.shared.generated.resources.filter_expenses
import orbit.shared.generated.resources.filter_reimbursements
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.time.Clock

data class SpaceExpensesUiState(
    val currency: SpaceCurrency = SpaceCurrency.EUR,
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    val entries: List<Expense> = emptyList(),
    /** Members, and former members by the name they left with, in their colour and shape. */
    val faces: Map<String, ItemFace> = emptyMap(),
    /** The signed-in user, whose payments Settle up shows. */
    val me: String? = null,
    val balances: Balances = Balances(emptyList(), emptyList()),
    val pendingPayment: SuggestedPayment? = null,
    val pendingCurrency: SpaceCurrency? = null,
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
        get() = pendingPayment != null && (pendingPayment !in balances.payments || pendingCurrency != currency) && !loading && !loadFailed && !submitting

    val canConfirm: Boolean
        get() = pendingPayment != null && pendingPayment.paidBy == me && pendingPayment in balances.payments && pendingCurrency == currency && !loading && !loadFailed && !submitting
}

sealed interface ExpenseMemberFilter {
    data object All : ExpenseMemberFilter
    data object Mine : ExpenseMemberFilter
    data class Member(val id: String) : ExpenseMemberFilter
}

private data class LedgerFilters(
    val kind: ExpenseFilter = ExpenseFilter.ALL,
    val month: LocalDate = currentMonth(),
    val member: ExpenseMemberFilter = ExpenseMemberFilter.All,
    val pickingMember: Boolean = false,
)

private fun currentMonth(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault()).let {
    LocalDate(it.year, it.month, 1)
}

/** The filters over the ledger: spending, or the reimbursements recorded through Settle up. */
enum class ExpenseFilter(val label: StringResource, val matches: (Expense) -> Boolean) {
    ALL(Res.string.filter_all, { true }),
    EXPENSES(Res.string.filter_expenses, { it.kind != ExpenseKind.SETTLEMENT }),
    REIMBURSEMENTS(Res.string.filter_reimbursements, { it.kind == ExpenseKind.SETTLEMENT }),
}

private data class SettlementState(
    val payment: SuggestedPayment? = null,
    val currency: SpaceCurrency? = null,
    val submitting: Boolean = false,
    val failed: Boolean = false,
)

/**
 * Balances follow the ledger. A payment is recorded only by who pays it, after an explicit confirmation: the one who
 * owes is trusted to say they paid, and nobody confirms receiving it (the rules hold the same).
 */
class SpaceExpensesViewModel(
    private val spaceId: String,
    private val expenses: ExpenseRepository,
    spaces: SpaceRepository,
    auth: AuthRepository,
) : ViewModel() {
    private val retries = Channel<Unit>(Channel.CONFLATED)
    private val settlement = MutableStateFlow(SettlementState())
    private val filters = MutableStateFlow(LedgerFilters())
    private val loaded = combine(
        expenses.observeExpenses(spaceId),
        spaces.observeMembers(spaceId),
        spaces.observeSpaces(),
        auth.session,
    ) { ledger, members, allSpaces, user ->
        val space = allSpaces.firstOrNull { it.id == spaceId } ?: return@combine SpaceExpensesUiState()
        val former = space.formerMembers
        val current = members.mapIndexed { index, it -> ItemFace(it.userId, it.displayName, index, it.photoUrl) }
        val left = (former.keys - current.map { it.id }.toSet()).sorted().mapIndexed { index, id ->
            ItemFace(id, former.getValue(id), members.size + index, null)
        }
        val currency = space.currency
        val normalized = ledger.map {
            it.copy(
                split = requireNotNull(rescaleShares(it.split, it.amountDecimals, currency)),
                amountDecimals = currency.decimals
            )
        }
        SpaceExpensesUiState(
            currency = currency,
            loading = false,
            entries = normalized.newestFirst(),
            faces = (current + left).associateBy { it.id },
            me = user?.id,
            balances = calculateBalances(normalized, members.map { it.userId }),
        )
    }.asLoad("Loading the ledger of $spaceId", retries)

    val uiState = combine(loaded, settlement, filters) { load, selected, filters ->
        val state =
            load.valueOrNull ?: SpaceExpensesUiState(loading = load == Load.Loading, loadFailed = load == Load.Failed)
        state.copy(
            pendingPayment = selected.payment,
            pendingCurrency = selected.currency,
            submitting = selected.submitting,
            failed = selected.failed,
            filter = filters.kind,
            month = filters.month,
            memberFilter = filters.member,
            pickingMember = filters.pickingMember,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpaceExpensesUiState())

    fun selectFilter(filter: ExpenseFilter) {
        filters.update { it.copy(kind = filter) }
    }

    fun selectAllMembers() {
        filters.update { it.copy(member = ExpenseMemberFilter.All) }
    }

    fun selectMine() {
        filters.update { it.copy(member = ExpenseMemberFilter.Mine) }
    }

    fun openMemberPicker() {
        filters.update { it.copy(pickingMember = true) }
    }

    fun dismissMemberPicker() {
        filters.update { it.copy(pickingMember = false) }
    }

    fun selectMember(id: String) {
        if (id !in uiState.value.faces) return
        filters.update { it.copy(member = ExpenseMemberFilter.Member(id), pickingMember = false) }
    }

    fun previousMonth() {
        filters.update { it.copy(month = it.month.minus(1, DateTimeUnit.MONTH)) }
    }

    fun nextMonth() {
        filters.update { it.copy(month = it.month.plus(1, DateTimeUnit.MONTH)) }
    }

    fun retry() {
        if (uiState.value.loadFailed) retries.trySend(Unit)
    }

    fun requestSettlement(payment: SuggestedPayment) {
        val state = uiState.value
        if (!state.loading && !state.loadFailed && !settlement.value.submitting && payment.paidBy == state.me &&
            payment in state.balances.payments
        ) {
            settlement.value = SettlementState(payment, uiState.value.currency)
        }
    }

    fun dismissSettlement() {
        if (!settlement.value.submitting) settlement.value = SettlementState()
    }

    fun confirmSettlement() {
        val state = uiState.value
        if (!state.canConfirm || settlement.value.submitting) return
        val payment = state.pendingPayment ?: return
        if (settlement.value.payment != payment) return
        settlement.value = SettlementState(payment, state.currency, submitting = true)
        viewModelScope.launch {
            val result = attempt("Recording a settlement in $spaceId") {
                val title = getString(Res.string.expenses_settlement_title)
                val split = mapOf(payment.paidTo to payment.cents)
                val people = state.balances.members.map { it.memberId }
                check(validateExpense(title, payment.paidBy, split, payment.cents, people).isEmpty())
                expenses.add(
                    spaceId,
                    NewExpense(
                        title,
                        payment.paidBy,
                        split,
                        Clock.System.todayIn(TimeZone.currentSystemDefault()),
                        ExpenseKind.SETTLEMENT,
                        amountDecimals = state.currency.decimals,
                    ),
                )
            }
            settlement.value =
                if (result.isSuccess) SettlementState() else SettlementState(payment, state.currency, failed = true)
        }
    }
}
