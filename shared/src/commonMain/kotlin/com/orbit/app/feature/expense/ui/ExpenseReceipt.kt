package com.orbit.app.feature.expense.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.orbit.app.core.designsystem.component.OrbitActionRow
import com.orbit.app.core.designsystem.component.OrbitAmountRow
import com.orbit.app.core.designsystem.component.OrbitCheck
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitFaceStack
import com.orbit.app.core.designsystem.component.OrbitGroup
import com.orbit.app.core.designsystem.component.OrbitGroupRow
import com.orbit.app.core.designsystem.component.OrbitHeading
import com.orbit.app.core.designsystem.component.OrbitLoadingState
import com.orbit.app.core.designsystem.component.OrbitMemberRow
import com.orbit.app.core.designsystem.component.OrbitMoneyField
import com.orbit.app.core.designsystem.component.OrbitNumberWheel
import com.orbit.app.core.designsystem.component.OrbitSectionHeader
import com.orbit.app.core.designsystem.component.OrbitSheet
import com.orbit.app.core.designsystem.component.OrbitTextField
import com.orbit.app.core.formatMoney
import com.orbit.app.core.receipt.ReceiptImagePicker
import com.orbit.app.domain.usecase.ExpenseSplit
import com.orbit.app.feature.expense.ExpenseUiState
import com.orbit.app.feature.expense.ExpenseViewModel
import com.orbit.app.feature.expense.receipt.ReceiptLine
import com.orbit.app.feature.expense.receipt.ReceiptScanFailure
import com.orbit.app.feature.item.ui.face
import orbit.shared.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlin.math.absoluteValue

/*
 * The receipt part of the expense form (#78, #98): the row that scans, what went wrong, the lines read for review and
 * the sheets that pick the photo and change a line. Everything is read on the phone (ADR 0024).
 */

/** "Scan receipt" while the form can start from a photo, the wait while it is read, and why it filled nothing in. */
@Composable
internal fun ReceiptScan(state: ExpenseUiState, viewModel: ExpenseViewModel) {
    if (state.receiptDraft.scanning) {
        OrbitLoadingState(stringResource(Res.string.expense_scanning), Modifier.fillMaxWidth())
    } else if (state.canScan) {
        OrbitGroup(listOf("scan"), key = { it }, modifier = Modifier.fillMaxWidth()) {
            OrbitActionRow(
                title = stringResource(Res.string.expense_scan_receipt),
                supporting = stringResource(Res.string.expense_scan_receipt_hint),
                icon = Res.drawable.ic_wallet,
                onClick = viewModel::scanReceipt,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    state.receiptDraft.failure?.let { OrbitErrorText(stringResource(it.message)) }
}

private val ReceiptScanFailure.message
    get() = when (this) {
        ReceiptScanFailure.NO_CAMERA -> Res.string.expense_scan_no_camera
        ReceiptScanFailure.NO_TEXT -> Res.string.expense_scan_no_text
        ReceiptScanFailure.NO_TOTAL -> Res.string.expense_scan_no_total
        ReceiptScanFailure.FAILED -> Res.string.expense_scan_failed
    }

/** A row of the receipt's group: a line, the difference to check, or the row that adds one. */
private sealed interface ReceiptRow {
    data class Line(val line: ReceiptLine) : ReceiptRow
    data class ToCheck(val difference: Long) : ReceiptRow
    data object Add : ReceiptRow
}

/**
 * The receipt's lines, scanned or typed, under what they add up to: tapping one opens its sheet. A difference from the
 * amount is a row of its own, to check against the paper; it never stops Save. With no lines yet, only the row that
 * adds one shows. While the split goes by line, each line shows the faces of who had it.
 */
@Composable
internal fun ReceiptLines(state: ExpenseUiState, viewModel: ExpenseViewModel) {
    if (!state.showsLines) return
    OrbitSectionHeader(
        title = stringResource(Res.string.expense_receipt_lines),
        modifier = Modifier.fillMaxWidth(),
        count = if (state.receiptDraft.lines.isEmpty()) {
            null
        } else {
            stringResource(Res.string.expense_receipt_lines_total, formatMoney(state.receiptDraft.total, state.currency))
        },
    )
    val rows = state.receiptDraft.lines.map { ReceiptRow.Line(it) } +
            listOfNotNull(state.receiptDifference?.let { ReceiptRow.ToCheck(it) }) + ReceiptRow.Add
    val key = { row: ReceiptRow ->
        when (row) {
            is ReceiptRow.Line -> "line-${row.line.id}"
            is ReceiptRow.ToCheck -> "to-check"
            ReceiptRow.Add -> "add"
        }
    }
    OrbitGroup(rows, key = key, modifier = Modifier.fillMaxWidth()) { row ->
        when (row) {
            is ReceiptRow.Line -> OrbitAmountRow(
                title = row.line.name,
                supporting = stringResource(Res.string.expense_receipt_line_quantity, row.line.quantity),
                amount = formatMoney(row.line.amount, state.currency),
                modifier = Modifier.fillMaxWidth(),
                onClick = { viewModel.openReceiptLine(row.line.id) },
                leading = state.linePeople(row.line).takeIf { it.isNotEmpty() }?.let { people ->
                    { OrbitFaceStack(people.map { it.face() }) }
                },
            )

            is ReceiptRow.ToCheck -> OrbitAmountRow(
                title = stringResource(Res.string.expense_receipt_to_check),
                supporting = stringResource(
                    if (row.difference > 0) Res.string.expense_receipt_missing else Res.string.expense_receipt_over,
                ),
                amount = formatMoney(row.difference.absoluteValue, state.currency),
                modifier = Modifier.fillMaxWidth(),
            )

            ReceiptRow.Add -> OrbitActionRow(
                title = stringResource(Res.string.expense_receipt_add_line),
                supporting = stringResource(Res.string.expense_receipt_add_line_hint),
                icon = Res.drawable.ic_add,
                onClick = viewModel::addReceiptLine,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * One line to add or change: what was bought, what the line cost and how many, who had it while the split goes by line,
 * and Remove for one already there. Done keeps it.
 */
@Composable
internal fun ReceiptLineSheet(state: ExpenseUiState, viewModel: ExpenseViewModel) {
    val draft = state.receiptDraft.line ?: return
    OrbitSheet(
        title = stringResource(
            if (draft.id == null) Res.string.expense_receipt_add_line else Res.string.expense_receipt_line,
        ),
        closeDescription = stringResource(Res.string.close),
        onDismiss = viewModel::dismissReceiptLine,
        confirmText = stringResource(Res.string.expense_receipt_line_done),
        onConfirm = viewModel::saveReceiptLine,
        confirmEnabled = state.canSaveLine,
    ) {
        OrbitTextField(
            value = draft.name,
            onValueChange = viewModel::onLineNameChange,
            placeholder = stringResource(Res.string.expense_receipt_line_name),
            modifier = Modifier.fillMaxWidth(),
        )
        OrbitMoneyField(
            value = draft.amount,
            onValueChange = viewModel::onLineAmountChange,
            label = stringResource(Res.string.expense_receipt_line_price),
            placeholder = state.amountPlaceholder,
            modifier = Modifier.fillMaxWidth(),
            isError = draft.amount.isNotEmpty() && state.lineDraftCents == null,
            errorText = stringResource(Res.string.expense_amount_invalid),
            prefix = state.currencyPrefix,
            suffix = state.currencySuffix,
        )
        val quantity = stringResource(Res.string.expense_receipt_line_count)
        OrbitGroup(listOf(quantity), key = { it }, modifier = Modifier.fillMaxWidth()) {
            OrbitGroupRow(Modifier.fillMaxWidth()) {
                Text(quantity, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                OrbitNumberWheel(draft.quantity, viewModel::onLineQuantityChange, quantity)
            }
        }
        if (state.sharesDraft.mode == ExpenseSplit.LINES) {
            OrbitSectionHeader(stringResource(Res.string.expense_receipt_line_who), Modifier.fillMaxWidth())
            OrbitGroup(state.people, key = { it.id }, modifier = Modifier.fillMaxWidth()) { person ->
                OrbitMemberRow(
                    person.face(),
                    person.id in state.lineMembers(draft.members),
                    { viewModel.toggleLineMember(person.id) },
                    Modifier.fillMaxWidth(),
                )
            }
        }
        if (draft.id != null) {
            OrbitGroup(listOf("remove"), key = { it }, modifier = Modifier.fillMaxWidth()) {
                OrbitActionRow(
                    title = stringResource(Res.string.expense_receipt_line_remove),
                    icon = Res.drawable.ic_remove,
                    onClick = viewModel::removeReceiptLine,
                    danger = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * What the saved receipt seems to have bought (#100): the open entries of the space's lists that match its lines, all
 * ticked, to mark as bought. Closing the sheet leaves the lists as they were.
 */
@Composable
internal fun BoughtSheet(state: ExpenseUiState, viewModel: ExpenseViewModel) {
    val offer = state.bought ?: return
    OrbitSheet(
        title = stringResource(Res.string.expense_bought_title),
        closeDescription = stringResource(Res.string.close),
        onDismiss = viewModel::dismissBought,
        confirmText = stringResource(Res.string.expense_bought_confirm),
        onConfirm = viewModel::confirmBought,
        confirmEnabled = !offer.applying && offer.ticked.isNotEmpty(),
        dismissEnabled = !offer.applying,
    ) {
        Text(stringResource(Res.string.expense_bought_body), style = MaterialTheme.typography.bodyLarge)
        OrbitGroup(offer.entries, key = { it.key }, modifier = Modifier.fillMaxWidth()) { entry ->
            OrbitGroupRow(Modifier.fillMaxWidth(), onClick = { viewModel.toggleBought(entry.key) }) {
                OrbitHeading(entry.text, entry.itemTitle, Modifier.weight(1f))
                OrbitCheck(
                    entry.key in offer.ticked,
                    { viewModel.toggleBought(entry.key) },
                    entry.text,
                    enabled = !offer.applying,
                    compact = true,
                )
            }
        }
        if (offer.failed) OrbitErrorText(stringResource(Res.string.expense_bought_failed))
    }
}

/** Where the photo of a receipt comes from. */
private enum class ReceiptSource { CAMERA, GALLERY }

/**
 * Take the photo or choose one: each is a row, and the system's own camera or picker answers. The sheet says the photo
 * is read on the phone, because that is what someone about to photograph a receipt wants to know.
 */
@Composable
internal fun ReceiptSheet(picker: ReceiptImagePicker, viewModel: ExpenseViewModel) {
    OrbitSheet(
        title = stringResource(Res.string.expense_scan_receipt),
        closeDescription = stringResource(Res.string.close),
        onDismiss = viewModel::dismissScan,
    ) {
        OrbitGroup(ReceiptSource.entries, key = { it.name }, Modifier.fillMaxWidth()) { source ->
            val take = source == ReceiptSource.CAMERA
            OrbitGroupRow(
                Modifier.fillMaxWidth(),
                onClick = { if (take) picker.takePhoto() else picker.chooseFromGallery() },
            ) {
                OrbitHeading(
                    stringResource(if (take) Res.string.expense_scan_take_photo else Res.string.expense_scan_choose_photo),
                    stringResource(
                        if (take) Res.string.expense_scan_take_photo_hint else Res.string.expense_scan_choose_photo_hint,
                    ),
                    Modifier.weight(1f),
                )
            }
        }
        Text(
            stringResource(Res.string.expense_scan_privacy),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
