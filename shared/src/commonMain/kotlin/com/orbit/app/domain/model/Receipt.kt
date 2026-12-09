package com.orbit.app.domain.model

/**
 * A line of text the phone recognised in a photo, and where it sits: its box's edges in the photo, any unit, y down,
 * and the [angle] it runs at, in degrees clockwise. The position is what lets a receipt's name and price columns be put
 * back together into rows (ADR 0024), and the angle keeps them together on a tilted photo.
 */
data class RecognisedLine(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val angle: Float = 0f,
)

/** One thing on a receipt: what was bought, how many, and what the line costs in minor units, below 0 for a discount. */
data class ReceiptItem(val name: String, val quantity: Int, val amount: Long)

/**
 * What a receipt says, as far as the phone could read it: the [merchant] at its top, the [total] it asks for, and its
 * [items]. Any of them may be missing. Nothing here is stored: it only fills in the expense form for review.
 */
data class ReceiptReading(val merchant: String?, val total: Long?, val items: List<ReceiptItem>)
