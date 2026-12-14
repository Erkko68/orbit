package com.orbit.app.feature.expense.receipt

import com.orbit.app.core.MoneyLocale
import com.orbit.app.core.isMoneyInput
import com.orbit.app.core.moneyInput
import com.orbit.app.core.parseMoney
import com.orbit.app.domain.model.ReceiptReading
import kotlin.math.absoluteValue

/**
 * The receipt of an expense, scanned (#98) or typed: its [lines], the one open in its sheet, and where a scan is.
 * Never saved: it checks the amount, and #99 splits by it.
 */
data class ReceiptDraft(
    val lines: List<ReceiptLine> = emptyList(),
    /** The line open in its sheet, being added or changed. */
    val line: ReceiptLineDraft? = null,
    /** The sheet that offers the camera or the gallery is open. */
    val choosing: Boolean = false,
    /** A photo is being read. */
    val scanning: Boolean = false,
    val failure: ReceiptScanFailure? = null,
) {
    /** What the lines add up to. */
    val total: Long get() = lines.sumOf { it.amount }

    fun choosePhoto(): ReceiptDraft = copy(choosing = true, failure = null)

    fun closePhoto(): ReceiptDraft = copy(choosing = false)

    fun withFailure(failure: ReceiptScanFailure): ReceiptDraft = copy(choosing = false, failure = failure)

    fun startScan(): ReceiptDraft = copy(choosing = false, scanning = true, failure = null)

    /**
     * The scan ended: the lines it found replace the last one's, and what it missed is said. Without a [reading] the
     * photo could not be read and the lines stay. [foundText] says the photo held any text at all.
     */
    fun withReading(reading: ReceiptReading?, foundText: Boolean): ReceiptDraft = copy(
        scanning = false,
        failure = when {
            reading == null -> ReceiptScanFailure.FAILED
            !foundText -> ReceiptScanFailure.NO_TEXT
            reading.total == null -> ReceiptScanFailure.NO_TOTAL
            else -> null
        },
        lines = reading?.items?.mapIndexed { index, item ->
            ReceiptLine(index + 1, item.name, item.quantity, item.amount)
        } ?: lines,
        line = null,
    )

    /** A line opens in its sheet, to change or remove it. A discount shows what it takes off. */
    fun openLine(id: Int, locale: MoneyLocale, decimals: Int): ReceiptDraft {
        val opened = lines.firstOrNull { it.id == id } ?: return this
        val amount = moneyInput(opened.amount.absoluteValue, locale, decimals)
        return copy(line = ReceiptLineDraft(id, opened.name, amount, opened.quantity, opened.members))
    }

    /** A line the scan missed, added by hand. */
    fun addLine(): ReceiptDraft = copy(line = ReceiptLineDraft())

    fun closeLine(): ReceiptDraft = copy(line = null)

    fun withLineName(value: String): ReceiptDraft = copy(line = line?.copy(name = value))

    fun withLineAmount(value: String): ReceiptDraft = if (isMoneyInput(value)) copy(line = line?.copy(amount = value)) else this

    fun withLineQuantity(value: Int): ReceiptDraft = copy(line = line?.copy(quantity = value))

    /** Who had the line: starting from [everyone] in the split, and back to everyone once all of them have it again. */
    fun withLineMemberToggled(id: String, everyone: Set<String>): ReceiptDraft {
        val draft = line ?: return this
        val members = (draft.members ?: everyone).let { if (id in it) it - id else it + id }
        return copy(line = draft.copy(members = members.takeUnless { it == everyone }))
    }

    /** The sheet's line replaces the one it opened, keeping whether it is a discount, or joins the end. */
    fun saveLine(locale: MoneyLocale, decimals: Int): ReceiptDraft {
        val draft = line?.takeIf { it.canSave(locale, decimals) } ?: return this
        val amount = draft.cents(locale, decimals) ?: return this
        val name = draft.name.trim()
        val saved = if (draft.id == null) {
            lines + ReceiptLine((lines.maxOfOrNull { it.id } ?: 0) + 1, name, draft.quantity, amount, draft.members)
        } else {
            lines.map {
                if (it.id != draft.id) return@map it
                it.copy(
                    name = name,
                    quantity = draft.quantity,
                    amount = if (it.amount < 0) -amount else amount,
                    members = draft.members,
                )
            }
        }
        return copy(lines = saved, line = null)
    }

    fun removeLine(): ReceiptDraft = copy(lines = lines.filterNot { it.id == line?.id }, line = null)
}

/** The line open in its sheet: the [id] of the one being changed, or null for a new one, and what is typed. */
data class ReceiptLineDraft(
    val id: Int? = null,
    val name: String = "",
    val amount: String = "",
    val quantity: Int = 1,
    val members: Set<String>? = null,
) {
    /** The amount typed, in minor units, or null when it is not one above zero. */
    fun cents(locale: MoneyLocale, decimals: Int): Long? = parseMoney(amount, locale, decimals)?.takeIf { it > 0 }

    fun canSave(locale: MoneyLocale, decimals: Int): Boolean =
        name.isNotBlank() && quantity > 0 && members?.isEmpty() != true && cents(locale, decimals) != null
}

/** Why scanning a receipt filled nothing in, in terms the form can explain. Typing the expense by hand still works. */
enum class ReceiptScanFailure {
    /** There is no camera app on the phone. */
    NO_CAMERA,

    /** The photo holds no text the phone could read. */
    NO_TEXT,

    /** There is text, but nothing in it says what the total is. */
    NO_TOTAL,

    /** The phone could not read the photo. */
    FAILED,
}

/**
 * One line of a receipt as the form lists it, scanned (#98) or typed: what was bought, how many, its [amount] in minor
 * units, and the [members] who had it, or null for everyone in the split. [id] only tells the lines apart on screen.
 * Lines are never saved: they check the amount, and splitting by line (#99) turns them into each person's share.
 */
data class ReceiptLine(
    val id: Int,
    val name: String,
    val quantity: Int,
    val amount: Long,
    val members: Set<String>? = null,
)
