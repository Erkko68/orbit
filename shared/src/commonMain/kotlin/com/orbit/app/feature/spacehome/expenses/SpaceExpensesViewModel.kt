package com.orbit.app.feature.spacehome.expenses

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.Load
import com.orbit.app.core.asLoad
import com.orbit.app.core.attempt
import com.orbit.app.core.valueOrNull
import com.orbit.app.domain.model.Balances
import com.orbit.app.domain.model.DEFAULT_CURRENCY
import com.orbit.app.domain.model.ExpenseKind
import com.orbit.app.domain.model.NewExpense
import com.orbit.app.domain.model.SuggestedPayment
import com.orbit.app.domain.model.newestFirst
import com.orbit.app.domain.model.validateExpense
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ExpenseRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.domain.usecase.calculateBalances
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
import org.jetbrains.compose.resources.getString
import kotlin.time.Clock

private data class LedgerFilters(
    val kind: ExpenseFilter = ExpenseFilter.ALL,
    val month: LocalDate = currentMonth(),
    val member: ExpenseMemberFilter = ExpenseMemberFilter.All,
    val open: Boolean = false,
    val tab: ExpensesTab = ExpensesTab.EXPENSES,
)

private data class SettlementState(
    val payment: SuggestedPayment? = null,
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
        val space = allSpaces.firstOrNull { it.id == spaceId }
        val former = space?.formerMembers.orEmpty()
        val current = members.mapIndexed { index, it -> ItemFace(it.userId, it.displayName, index, it.photoUrl) }
        val left = (former.keys - current.map { it.id }.toSet()).sorted().mapIndexed { index, id ->
            ItemFace(id, former.getValue(id), members.size + index, null)
        }
        SpaceExpensesUiState(
            loading = false,
            currency = space?.currency ?: DEFAULT_CURRENCY,
            entries = ledger.newestFirst(),
            faces = (current + left).associateBy { it.id },
            me = user?.id,
            balances = calculateBalances(ledger, members.map { it.userId }),
        )
    }.asLoad("Loading the ledger of $spaceId", retries)

    val uiState = combine(loaded, settlement, filters) { load, selected, filters ->
        val state =
            load.valueOrNull ?: SpaceExpensesUiState(loading = load == Load.Loading, loadFailed = load == Load.Failed)
        state.copy(
            pendingPayment = selected.payment,
            submitting = selected.submitting,
            failed = selected.failed,
            filter = filters.kind,
            month = filters.month,
            memberFilter = filters.member,
            filtering = filters.open,
            tab = filters.tab,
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

    fun selectTab(tab: ExpensesTab) {
        filters.update { it.copy(tab = tab) }
    }

    fun openFilters() {
        filters.update { it.copy(open = true) }
    }

    fun dismissFilters() {
        filters.update { it.copy(open = false) }
    }

    fun selectMember(id: String) {
        if (id !in uiState.value.faces) return
        filters.update { it.copy(member = ExpenseMemberFilter.Member(id)) }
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
            settlement.value = SettlementState(payment)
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
        settlement.value = SettlementState(payment, submitting = true)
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
                        ExpenseKind.SETTLEMENT
                    ),
                )
            }
            settlement.value = if (result.isSuccess) SettlementState() else SettlementState(payment, failed = true)
        }
    }
}
