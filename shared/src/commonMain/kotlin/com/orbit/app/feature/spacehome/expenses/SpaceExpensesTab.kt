package com.orbit.app.feature.spacehome.expenses

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.designsystem.component.OrbitAddButton
import com.orbit.app.core.designsystem.component.OrbitAmount
import com.orbit.app.core.designsystem.component.OrbitAmountRow
import com.orbit.app.core.designsystem.component.OrbitAmountSign
import com.orbit.app.core.designsystem.component.OrbitAvatar
import com.orbit.app.core.designsystem.component.OrbitAvatarSize
import com.orbit.app.core.designsystem.component.OrbitDayLabel
import com.orbit.app.core.designsystem.component.OrbitEmptyState
import com.orbit.app.core.designsystem.component.OrbitErrorState
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitFaceStack
import com.orbit.app.core.designsystem.component.OrbitFilterButton
import com.orbit.app.core.designsystem.component.OrbitFilterGroup
import com.orbit.app.core.designsystem.component.OrbitFilterOption
import com.orbit.app.core.designsystem.component.OrbitGroup
import com.orbit.app.core.designsystem.component.OrbitIconButton
import com.orbit.app.core.designsystem.component.OrbitLoadingState
import com.orbit.app.core.designsystem.component.OrbitMemberRow
import com.orbit.app.core.designsystem.component.OrbitScreen
import com.orbit.app.core.designsystem.component.OrbitSectionHeader
import com.orbit.app.core.designsystem.component.OrbitSheet
import com.orbit.app.core.designsystem.component.OrbitTextButton
import com.orbit.app.core.designsystem.component.OrbitTransferRow
import com.orbit.app.core.designsystem.component.orbitGroup
import com.orbit.app.core.designsystem.component.orbitItem
import com.orbit.app.core.designsystem.theme.OrbitMotion
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.core.formatMoney
import com.orbit.app.domain.model.ContextualTip
import com.orbit.app.domain.model.Expense
import com.orbit.app.domain.model.ExpenseKind
import com.orbit.app.domain.model.MemberBalance
import com.orbit.app.domain.model.SuggestedPayment
import com.orbit.app.domain.usecase.MemberFilter
import com.orbit.app.feature.contextualtip.ContextualTipCard
import com.orbit.app.feature.item.ui.face
import com.orbit.app.feature.item.ui.itemDueLabel
import com.orbit.app.feature.spacehome.RangeFilter
import kotlin.math.absoluteValue
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.close
import orbit.shared.generated.resources.expense_add
import orbit.shared.generated.resources.expense_paid_by_value
import orbit.shared.generated.resources.expense_scan_receipt
import orbit.shared.generated.resources.expense_write_failed
import orbit.shared.generated.resources.expenses_balances
import orbit.shared.generated.resources.expenses_confirm_body
import orbit.shared.generated.resources.expenses_confirm_title
import orbit.shared.generated.resources.expenses_empty_body
import orbit.shared.generated.resources.expenses_empty_title
import orbit.shared.generated.resources.expenses_even
import orbit.shared.generated.resources.expenses_filter_kind
import orbit.shared.generated.resources.expenses_filter_member
import orbit.shared.generated.resources.expenses_filter_person
import orbit.shared.generated.resources.expenses_filters_empty
import orbit.shared.generated.resources.expenses_load_failed
import orbit.shared.generated.resources.expenses_loading
import orbit.shared.generated.resources.expenses_mark_paid
import orbit.shared.generated.resources.expenses_mark_paid_of
import orbit.shared.generated.resources.expenses_no_payments
import orbit.shared.generated.resources.expenses_owes_to
import orbit.shared.generated.resources.expenses_owes_you
import orbit.shared.generated.resources.expenses_paid_to
import orbit.shared.generated.resources.expenses_payment
import orbit.shared.generated.resources.expenses_payment_changed
import orbit.shared.generated.resources.expenses_payments
import orbit.shared.generated.resources.expenses_pays
import orbit.shared.generated.resources.expenses_receives
import orbit.shared.generated.resources.expenses_recording
import orbit.shared.generated.resources.expenses_you_even
import orbit.shared.generated.resources.expenses_you_owe_to
import orbit.shared.generated.resources.expenses_you_paid
import orbit.shared.generated.resources.expenses_you_pay
import orbit.shared.generated.resources.expenses_you_receive
import orbit.shared.generated.resources.expenses_your_share
import orbit.shared.generated.resources.filter_all
import orbit.shared.generated.resources.filter_everyone
import orbit.shared.generated.resources.filter_expenses
import orbit.shared.generated.resources.filter_mine
import orbit.shared.generated.resources.ic_balance
import orbit.shared.generated.resources.ic_list
import orbit.shared.generated.resources.ic_receipt
import orbit.shared.generated.resources.items_filters
import orbit.shared.generated.resources.items_filters_active
import orbit.shared.generated.resources.items_filters_done
import orbit.shared.generated.resources.load_failed_body
import orbit.shared.generated.resources.retry
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Expenses, as Tricount splits them: the user's own balance over the ledger by day, newest first. Its buttons switch to
 * the balances, the payments that would settle the group and then everyone's balance, and open the ledger's filters. A
 * payment is recorded only after its confirmation sheet. The add button starts an expense through [onNewExpense], or
 * from a receipt through [onScanReceipt], each null when the user cannot. [topBar] and [bottomBar] are the space's.
 */
@Composable
internal fun SpaceExpensesTab(
    spaceId: String,
    topBar: @Composable () -> Unit,
    bottomBar: @Composable () -> Unit,
    onOpenExpense: (String) -> Unit,
    onNewExpense: (() -> Unit)?,
    onScanReceipt: (() -> Unit)?,
    viewModel: SpaceExpensesViewModel = koinViewModel(key = "expenses-$spaceId") { parametersOf(spaceId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    OrbitScreen(
        topBar = topBar,
        bottomBar = bottomBar,
        floatingActionButton = onNewExpense?.let { add ->
            {
                OrbitAddButton(
                    label = stringResource(Res.string.expense_add),
                    onClick = add,
                    secondaryIcon = Res.drawable.ic_receipt.takeIf { onScanReceipt != null },
                    secondaryDescription = stringResource(Res.string.expense_scan_receipt),
                    onSecondary = { onScanReceipt?.invoke() },
                )
            }
        },
        list = {
            when {
                state.loading -> item {
                    OrbitLoadingState(stringResource(Res.string.expenses_loading), Modifier.fillMaxWidth())
                }

                state.loadFailed -> item {
                    OrbitErrorState(
                        stringResource(Res.string.expenses_load_failed), stringResource(Res.string.load_failed_body),
                        stringResource(Res.string.retry), viewModel::retry, Modifier.fillMaxWidth(),
                    )
                }

                else -> {
                    item(key = "controls") { Controls(state, viewModel) }
                    if (state.onBalances) balances(state, viewModel::requestSettlement) else ledger(state, onOpenExpense)
                }
            }
        },
    )
    if (state.pendingPayment != null) SettlementConfirmation(state, viewModel)
    // Keep the page's loading/error and retry reachable if a read fails while the sheet is open.
    if (state.filtering && !state.loading && !state.loadFailed) FilterSheet(state, viewModel)
}

/** The user's own balance, what they get back or owe, and the buttons over the list, the most used one first. */
@Composable
private fun Controls(state: SpaceExpensesUiState, viewModel: SpaceExpensesViewModel) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(OrbitSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            state.myBalance?.let { balance ->
                Text(
                    stringResource(balance.status(mine = true)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OrbitAmount(formatMoney(balance.cents.absoluteValue, state.currency), balance.sign())
            }
        }
        // The filters only change the ledger, so they leave with it.
        AnimatedVisibility(
            !state.onBalances,
            enter = fadeIn(OrbitMotion.effects()) + scaleIn(OrbitMotion.spatial()),
            exit = fadeOut(OrbitMotion.effects()) + scaleOut(OrbitMotion.spatial()),
        ) {
            OrbitFilterButton(
                activeCount = state.filterCount,
                contentDescription = if (state.filterCount == 0) stringResource(Res.string.items_filters)
                else stringResource(Res.string.items_filters_active, state.filterCount),
                onClick = viewModel::openFilters,
            )
        }
        OrbitIconButton(
            if (state.onBalances) Res.drawable.ic_list else Res.drawable.ic_balance,
            stringResource(if (state.onBalances) Res.string.filter_expenses else Res.string.expenses_balances),
            viewModel::switchView,
            raised = true,
        )
    }
}

private fun LazyListScope.balances(state: SpaceExpensesUiState, onRequest: (SuggestedPayment) -> Unit) {
    item(key = "payments") { OrbitDayLabel(stringResource(Res.string.expenses_payments), Modifier.fillMaxWidth()) }
    if (state.payments.isEmpty()) {
        item(key = "settled") {
            Text(
                stringResource(Res.string.expenses_no_payments),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else if (state.payments.any { it.paidBy == state.me }) {
        item(key = "tip") { ContextualTipCard(ContextualTip.SETTLEMENT) }
    }
    orbitGroup(state.payments, key = { "${it.paidBy}-${it.paidTo}" }) { PaymentRow(it, state, onRequest) }
    item(key = "everyone") { OrbitDayLabel(stringResource(Res.string.filter_everyone), Modifier.fillMaxWidth()) }
    orbitGroup(state.balanceRows, key = { it.memberId }) { BalanceRow(it, state) }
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
                action = stringResource(Res.string.expenses_mark_paid),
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

/** Someone's balance: the sign and the word say which way it goes. */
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

private fun LazyListScope.ledger(state: SpaceExpensesUiState, onOpenExpense: (String) -> Unit) {
    if (state.entries.isEmpty()) {
        item(key = "empty") {
            OrbitEmptyState(
                stringResource(Res.string.expenses_empty_title),
                stringResource(Res.string.expenses_empty_body),
                Modifier.fillMaxWidth(),
            )
        }
    } else if (state.days.isEmpty()) {
        item(key = "filtered") {
            Text(
                stringResource(Res.string.expenses_filters_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    for ((day, entries) in state.days) {
        item(key = "day-$day") {
            OrbitDayLabel(itemDueLabel(day, state.today), Modifier.fillMaxWidth(), strong = day == state.today)
        }
        orbitGroup(entries, key = { it.id }) { LedgerRow(it, state, onOpenExpense) }
    }
}

/** One sheet for the ledger's filters: whose entries, which kind, when, or one person's. */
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
        RangeFilter(state.range, viewModel::selectRange)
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
