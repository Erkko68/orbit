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
 * One line of a scanned receipt as the form lists it (#98): what was bought, how many, and its [amount] in minor units.
 * [id] only tells the lines apart on screen. Lines are never saved: they check the amount, and #99 splits by them.
 */
data class ReceiptLine(val id: Int, val name: String, val quantity: Int, val amount: Long)

/** The line open in its sheet: the [id] of the one being changed, or null for a new one, and what is typed. */
data class ReceiptLineDraft(val id: Int? = null, val name: String = "", val amount: String = "")
