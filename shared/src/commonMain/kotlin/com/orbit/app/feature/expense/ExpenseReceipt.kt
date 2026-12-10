package com.orbit.app.feature.expense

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

/** The line open in its sheet: the [id] of the one being changed, or null for a new one, and what is typed. */
data class ReceiptLineDraft(
    val id: Int? = null,
    val name: String = "",
    val amount: String = "",
    val quantity: Int = 1,
    val members: Set<String>? = null,
)
