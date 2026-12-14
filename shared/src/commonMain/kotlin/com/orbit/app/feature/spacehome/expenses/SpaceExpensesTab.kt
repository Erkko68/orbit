package com.orbit.app.feature.spacehome.expenses

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.intl.Locale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.designsystem.component.OrbitActionRow
import com.orbit.app.core.designsystem.component.OrbitAmountRow
import com.orbit.app.core.designsystem.component.OrbitAmountSign
import com.orbit.app.core.designsystem.component.OrbitAvatar
import com.orbit.app.core.designsystem.component.OrbitAvatarSize
import com.orbit.app.core.designsystem.component.OrbitEmptyState
import com.orbit.app.core.designsystem.component.OrbitErrorState
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitFaceStack
import com.orbit.app.core.designsystem.component.OrbitFilterButton
import com.orbit.app.core.designsystem.component.OrbitFilterGroup
import com.orbit.app.core.designsystem.component.OrbitFilterOption
import com.orbit.app.core.designsystem.component.OrbitGroup
import com.orbit.app.core.designsystem.component.OrbitLoadingState
import com.orbit.app.core.designsystem.component.OrbitMemberRow
import com.orbit.app.core.designsystem.component.OrbitMonthSelector
import com.orbit.app.core.designsystem.component.OrbitSectionHeader
import com.orbit.app.core.designsystem.component.OrbitSegmentedButtons
import com.orbit.app.core.designsystem.component.OrbitSheet
import com.orbit.app.core.designsystem.component.OrbitTextButton
import com.orbit.app.core.designsystem.component.OrbitTransferRow
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.core.formatMoney
import com.orbit.app.core.formatMonth
import com.orbit.app.domain.model.ContextualTip
import com.orbit.app.domain.model.Expense
import com.orbit.app.domain.model.ExpenseKind
import com.orbit.app.domain.model.MemberBalance
import com.orbit.app.domain.model.SuggestedPayment
import com.orbit.app.domain.usecase.MemberFilter
import com.orbit.app.feature.contextualtip.ContextualTipCard
import com.orbit.app.feature.item.ui.face
import com.orbit.app.feature.item.ui.itemDueLabel
import orbit.shared.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.math.absoluteValue

/**
 * Expenses, as Tricount splits them: the user's own balance on top, then two tabs. Expenses is the ledger of a month by
 * day, newest first, with one button for its filters. Balances is the payments that would settle the group, the user's
 * own first, then everyone's balance. A payment is recorded only after its confirmation sheet.
 */
@Composable
internal fun SpaceExpensesTab(
    spaceId: String,
    onOpenExpense: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SpaceExpensesViewModel = koinViewModel(key = "expenses-$spaceId") { parametersOf(spaceId) },
    onNewExpense: (() -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(OrbitSpacing.sm)) {
        when {
            state.loading -> OrbitLoadingState(stringResource(Res.string.expenses_loading), Modifier.fillMaxWidth())
            state.loadFailed -> OrbitErrorState(
                stringResource(Res.string.expenses_load_failed), stringResource(Res.string.load_failed_body),
                stringResource(Res.string.retry), viewModel::retry, Modifier.fillMaxWidth(),
            )

            else -> {
                state.myBalance?.let { MyBalance(it, state, { viewModel.selectTab(ExpensesTab.BALANCES) }) }
                OrbitSegmentedButtons(
                    options = ExpensesTab.entries.map { stringResource(it.label) },
                    selectedIndex = state.tab.ordinal,
                    onSelect = { viewModel.selectTab(ExpensesTab.entries[it]) },
                    modifier = Modifier.fillMaxWidth(),
                )
                when (state.tab) {
                    ExpensesTab.EXPENSES -> Ledger(state, viewModel, onOpenExpense, onNewExpense)
                    ExpensesTab.BALANCES -> Balances(state, viewModel::requestSettlement)
                }
            }
        }
    }
    if (state.pendingPayment != null) SettlementConfirmation(state, viewModel)
    // Keep the page's loading/error and retry reachable if a read fails while the sheet is open.
    if (state.filtering && !state.loading && !state.loadFailed) FilterSheet(state, viewModel)
}

/** The user's own balance, the one vivid fill here: what they get back or owe, and a tap to see who with. */
@Composable
private fun MyBalance(balance: MemberBalance, state: SpaceExpensesUiState, onClick: () -> Unit) {
    OrbitGroup(listOf(balance), key = { it.memberId }, Modifier.fillMaxWidth()) {
        OrbitAmountRow(
            title = stringResource(balance.status(mine = true)),
            supporting = null,
            amount = formatMoney(balance.cents.absoluteValue, state.currency),
            modifier = Modifier.fillMaxWidth(),
            onClick = onClick,
            sign = balance.sign(),
        )
    }
}

@Composable
private fun Balances(state: SpaceExpensesUiState, onRequest: (SuggestedPayment) -> Unit) {
    OrbitSectionHeader(
        stringResource(Res.string.expenses_payments),
        Modifier.fillMaxWidth(),
        count = state.payments.size.toString(),
    )
    if (state.payments.isEmpty()) {
        Text(
            stringResource(Res.string.expenses_no_payments),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        if (state.payments.any { it.paidBy == state.me }) ContextualTipCard(ContextualTip.SETTLEMENT)
        OrbitGroup(state.payments, key = { it }, Modifier.fillMaxWidth()) { payment ->
            PaymentRow(payment, state, onRequest)
        }
    }
    OrbitSectionHeader(stringResource(Res.string.filter_everyone), Modifier.fillMaxWidth())
    OrbitGroup(state.balanceRows, key = { it.memberId }, Modifier.fillMaxWidth()) { balance ->
        BalanceRow(balance, state)
    }
}

/**
 * A payment that would settle part of the group, as a sentence with both faces. Who owes it has the button that
 * records it: there is nothing for the one getting it, or anyone else, to confirm.
 */
@Composable
private fun PaymentRow(payment: SuggestedPayment, state: SpaceExpensesUiState, onRequest: (SuggestedPayment) -> Unit) {
    val faces = listOfNotNull(state.faces[payment.paidBy], state.faces[payment.paidTo]).map { it.face() }
    val amount = formatMoney(payment.cents, state.currency)
    when (state.me) {
        payment.paidBy -> {
            val sentence = stringResource(Res.string.expenses_you_owe_to, state.name(payment.paidTo))
            OrbitTransferRow(
                faces = faces,
                sentence = sentence,
                amount = amount,
                modifier = Modifier.fillMaxWidth(),
                action = stringResource(Res.string.expenses_pay),
                actionIcon = Res.drawable.ic_wallet,
                actionDescription = stringResource(Res.string.expenses_mark_paid_of, sentence),
                onPaid = { onRequest(payment) },
                enabled = !state.submitting,
            )
        }

        payment.paidTo -> OrbitTransferRow(
            faces = faces,
            sentence = stringResource(Res.string.expenses_owes_you, state.name(payment.paidBy)),
            amount = amount,
            modifier = Modifier.fillMaxWidth(),
        )

        else -> OrbitTransferRow(
            faces = faces,
            sentence = stringResource(Res.string.expenses_owes_to, state.name(payment.paidBy), state.name(payment.paidTo)),
            amount = amount,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Someone's balance, quiet: the sign and the word say which way it goes, so the colour stays with the user's own. */
@Composable
private fun BalanceRow(balance: MemberBalance, state: SpaceExpensesUiState) {
    OrbitAmountRow(
        title = state.name(balance.memberId),
        supporting = stringResource(balance.status(mine = balance.memberId == state.me)),
        amount = formatMoney(balance.cents.absoluteValue, state.currency),
        modifier = Modifier.fillMaxWidth(),
        sign = balance.sign(),
        leading = state.faces[balance.memberId]?.let { person ->
            {
                val face = person.face()
                OrbitAvatar(face.initials, face.color, photoUrl = face.photoUrl, shape = face.shape, size = OrbitAvatarSize.Small)
            }
        },
        quiet = true,
    )
}

private fun MemberBalance.status(mine: Boolean) = when {
    cents > 0 -> if (mine) Res.string.expenses_you_receive else Res.string.expenses_receives
    cents < 0 -> if (mine) Res.string.expenses_you_pay else Res.string.expenses_pays
    else -> if (mine) Res.string.expenses_you_even else Res.string.expenses_even
}

private fun MemberBalance.sign() = when {
    cents > 0 -> OrbitAmountSign.Plus
    cents < 0 -> OrbitAmountSign.Minus
    else -> null
}

@Composable
private fun Ledger(
    state: SpaceExpensesUiState,
    viewModel: SpaceExpensesViewModel,
    onOpenExpense: (String) -> Unit,
    onNewExpense: (() -> Unit)?,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(OrbitSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OrbitMonthSelector(
            title = formatMonth(state.month, Locale.current.toLanguageTag()),
            previousLabel = stringResource(Res.string.calendar_previous_month),
            onPrevious = viewModel::previousMonth,
            nextLabel = stringResource(Res.string.calendar_next_month),
            onNext = viewModel::nextMonth,
            modifier = Modifier.weight(1f),
        )
        OrbitFilterButton(
            activeCount = state.filterCount,
            contentDescription = if (state.filterCount == 0) stringResource(Res.string.items_filters)
            else stringResource(Res.string.items_filters_active, state.filterCount),
            onClick = viewModel::openFilters,
        )
    }
    if (state.entries.isEmpty()) {
        OrbitEmptyState(
            stringResource(Res.string.expenses_empty_title),
            stringResource(Res.string.expenses_empty_body),
            Modifier.fillMaxWidth(),
        )
        if (onNewExpense != null) {
            OrbitActionRow(
                stringResource(Res.string.expense_add), Res.drawable.ic_add, onNewExpense,
                Modifier.fillMaxWidth(), wrapText = true,
            )
        }
        return
    }
    if (state.days.isEmpty()) {
        Text(
            stringResource(Res.string.expenses_filters_empty),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    for (day in state.days) {
        OrbitSectionHeader(
            itemDueLabel(day.date, state.today),
            Modifier.fillMaxWidth(),
            count = day.spent.takeIf { it > 0 }?.let { formatMoney(it, state.currency) },
        )
        OrbitGroup(day.entries, key = { it.id }, Modifier.fillMaxWidth()) { entry ->
            LedgerRow(entry, state, onOpenExpense)
        }
    }
}

/** One sheet for the ledger's filters: whose entries, which kind, or one person's. */
@Composable
private fun FilterSheet(state: SpaceExpensesUiState, viewModel: SpaceExpensesViewModel) {
    OrbitSheet(
        title = stringResource(Res.string.items_filters),
        closeDescription = stringResource(Res.string.close),
        onDismiss = viewModel::dismissFilters,
        confirmText = stringResource(Res.string.items_filters_done),
        onConfirm = viewModel::dismissFilters,
    ) {
        OrbitFilterGroup(
            stringResource(Res.string.expenses_filter_person),
            listOf(
                OrbitFilterOption(stringResource(Res.string.filter_all), state.memberFilter == MemberFilter.All),
                OrbitFilterOption(stringResource(Res.string.filter_mine), state.memberFilter == MemberFilter.Mine),
            ),
            { viewModel.selectMemberFilter(if (it == 0) MemberFilter.All else MemberFilter.Mine) },
        )
        OrbitFilterGroup(
            stringResource(Res.string.expenses_filter_kind),
            ExpenseFilter.entries.map { OrbitFilterOption(stringResource(it.label), it == state.filter) },
            { viewModel.selectFilter(ExpenseFilter.entries[it]) },
        )
        OrbitSectionHeader(stringResource(Res.string.expenses_filter_member), Modifier.fillMaxWidth())
        OrbitGroup(state.filterMembers, key = { it.id }, Modifier.fillMaxWidth()) { person ->
            OrbitMemberRow(
                person.face(),
                state.memberFilter == MemberFilter.Member(person.id),
                { viewModel.selectMemberFilter(MemberFilter.Member(person.id)) },
                Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * An expense: who paid it as a face, its title over the user's part in it, and the amount. A reimbursement is money
 * moving between two people, not spending, so it reads differently: both faces, "Bea paid Ana", and the tint of a
 * ticked row. Its split is owed by the one it went to.
 */
@Composable
private fun LedgerRow(entry: Expense, state: SpaceExpensesUiState, onOpenExpense: (String) -> Unit) {
    val settlement = entry.kind == ExpenseKind.SETTLEMENT
    val payee = entry.split.keys.firstOrNull().orEmpty()
    val share = state.me?.let { entry.split[it] }
    OrbitAmountRow(
        title = if (settlement) {
            stringResource(Res.string.expenses_paid_to, state.name(entry.paidBy), state.name(payee))
        } else {
            entry.title
        },
        supporting = when {
            settlement -> null
            entry.paidBy == state.me -> stringResource(Res.string.expenses_you_paid)
            share != null -> stringResource(Res.string.expenses_your_share, formatMoney(share, state.currency))
            else -> stringResource(Res.string.expense_paid_by_value, state.name(entry.paidBy))
        },
        amount = formatMoney(entry.total, state.currency),
        modifier = Modifier.fillMaxWidth(),
        onClick = { onOpenExpense(entry.id) },
        leading = {
            val people = if (settlement) listOf(entry.paidBy, payee) else listOf(entry.paidBy)
            OrbitFaceStack(people.mapNotNull { state.faces[it]?.face() })
        },
        done = settlement,
    )
}

@Composable
private fun SettlementConfirmation(state: SpaceExpensesUiState, viewModel: SpaceExpensesViewModel) {
    val payment = state.pendingPayment ?: return
    OrbitSheet(
        title = stringResource(Res.string.expenses_confirm_title),
        closeDescription = stringResource(Res.string.close),
        onDismiss = viewModel::dismissSettlement,
        confirmText = stringResource(if (state.submitting) Res.string.expenses_recording else Res.string.expenses_mark_paid),
        confirmEnabled = state.canConfirm,
        onConfirm = viewModel::confirmSettlement,
    ) {
        Text(paymentLabel(payment, state), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(Res.string.expenses_confirm_body), style = MaterialTheme.typography.bodyMedium)
        if (state.failed) OrbitErrorText(stringResource(Res.string.expense_write_failed))
        if (state.paymentChanged) OrbitErrorText(stringResource(Res.string.expenses_payment_changed))
        if (state.loadFailed) {
            OrbitErrorText(stringResource(Res.string.expenses_load_failed))
            OrbitTextButton(stringResource(Res.string.retry), viewModel::retry)
        }
    }
}

/** Keeps the translated sentence together, with only its exact monetary value in the data typeface. */
@Composable
private fun paymentLabel(payment: SuggestedPayment, state: SpaceExpensesUiState): AnnotatedString {
    val amount = formatMoney(payment.cents, state.currency)
    val text =
        stringResource(Res.string.expenses_payment, state.name(payment.paidBy), amount, state.name(payment.paidTo))
    val amountStart = text.indexOf(amount)
    val style = OrbitTheme.data.large.toSpanStyle()
    return buildAnnotatedString {
        append(text)
        if (amountStart >= 0) addStyle(style, amountStart, amountStart + amount.length)
    }
}
