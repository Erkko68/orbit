package com.orbit.app.feature.spacehome.expenses

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.Load
import com.orbit.app.core.asLoad
import com.orbit.app.core.attempt
import com.orbit.app.core.today
import com.orbit.app.core.valueOrNull
import com.orbit.app.domain.model.DEFAULT_CURRENCY
import com.orbit.app.domain.model.ExpenseKind
import com.orbit.app.domain.model.NewExpense
import com.orbit.app.domain.model.SuggestedPayment
import com.orbit.app.domain.model.newestFirst
import com.orbit.app.domain.model.validateExpense
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ExpenseRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.domain.usecase.MemberFilter
import com.orbit.app.domain.usecase.calculateBalances
import com.orbit.app.feature.item.ItemFace
import com.orbit.app.feature.item.faces
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.expenses_settlement_title
import org.jetbrains.compose.resources.getString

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

    /** What the user picked and the settlement under way. [uiState] puts the ledger under it. */
    private val form = MutableStateFlow(SpaceExpensesUiState())

    private val loaded = combine(
        expenses.observeExpenses(spaceId),
        spaces.observeMembers(spaceId),
        spaces.observeSpaces(),
        auth.session,
    ) { ledger, members, allSpaces, user ->
        val space = allSpaces.firstOrNull { it.id == spaceId }
        val former = space?.formerMembers.orEmpty()
        val current = members.faces()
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

    val uiState = combine(loaded, form) { load, form ->
        val state =
            load.valueOrNull ?: SpaceExpensesUiState(loading = load == Load.Loading, loadFailed = load == Load.Failed)
        state.copy(
            pendingPayment = form.pendingPayment,
            submitting = form.submitting,
            failed = form.failed,
            filter = form.filter,
            month = form.month,
            memberFilter = form.memberFilter,
            filtering = form.filtering,
            tab = form.tab,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpaceExpensesUiState())

    fun selectFilter(filter: ExpenseFilter) {
        form.update { it.copy(filter = filter) }
    }

    /** A member who is not in the list is ignored. */
    fun selectMemberFilter(filter: MemberFilter) {
        if (filter is MemberFilter.Member && filter.id !in uiState.value.faces) return
        form.update { it.copy(memberFilter = filter) }
    }

    fun selectTab(tab: ExpensesTab) {
        form.update { it.copy(tab = tab) }
    }

    fun openFilters() {
        form.update { it.copy(filtering = true) }
    }

    fun dismissFilters() {
        form.update { it.copy(filtering = false) }
    }

    fun previousMonth() {
        form.update { it.copy(month = it.month.minus(1, DateTimeUnit.MONTH)) }
    }

    fun nextMonth() {
        form.update { it.copy(month = it.month.plus(1, DateTimeUnit.MONTH)) }
    }

    fun retry() {
        if (uiState.value.loadFailed) retries.trySend(Unit)
    }

    fun requestSettlement(payment: SuggestedPayment) {
        val state = uiState.value
        if (!state.loading && !state.loadFailed && !form.value.submitting && payment.paidBy == state.me &&
            payment in state.balances.payments
        ) {
            form.update { it.copy(pendingPayment = payment, failed = false) }
        }
    }

    fun dismissSettlement() {
        if (!form.value.submitting) form.update { it.copy(pendingPayment = null, failed = false) }
    }

    fun confirmSettlement() {
        val state = uiState.value
        if (!state.canConfirm || form.value.submitting) return
        val payment = state.pendingPayment ?: return
        if (form.value.pendingPayment != payment) return
        form.update { it.copy(submitting = true, failed = false) }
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
                        today(),
                        ExpenseKind.SETTLEMENT
                    ),
                )
            }
            form.update {
                if (result.isSuccess) it.copy(pendingPayment = null, submitting = false, failed = false)
                else it.copy(submitting = false, failed = true)
            }
        }
    }
}
