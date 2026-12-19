package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.EXPENSE_TITLE_MAX_LENGTH
import com.orbit.app.domain.model.ReceiptItem
import com.orbit.app.domain.model.ReceiptReading
import com.orbit.app.domain.model.RecognisedLine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/*
 * Reading a receipt on the phone (#78, #98, ADR 0024): the recognised lines are put back into the rows the receipt
 * printed, then plain rules find the merchant, the total and the lines bought, in Spanish, Catalan and English. Nothing
 * is guessed: what the rules miss shows in the form as a difference to check, and the user fixes it by hand.
 */

/** What says "this is what was paid". Matched in lower case, anywhere in a row. */
private val TOTAL_WORDS = listOf("total", "import", "a pagar", "amount due", "balance due")

/** Rows that hold a total word but are not the total: partial sums, what was handed over, the change, a discount. */
private val NOT_THE_TOTAL = listOf(
    "subtotal", "sub-total", "sub total", "base imp", "cambio", "canvi", "change",
    "entregado", "entregat", "tendered", "descuento", "descompte", "discount",
    "pagado", "pagat", "paid", "recibido", "rebut", "received", "efectivo", "efectiu", "cash", "tarjeta", "targeta", "card",
)

/** A discount prints as a line of its own, below what it takes off: it is a line too, with its amount below zero. */
private val DISCOUNT = listOf("descuento", "descompte", "discount", "dto", "promocion", "promocio", "ahorro", "estalvi")
    .map(::words).toSet()

/**
 * Rows with an amount that are not something bought: the sums, the tax and how it was paid. Matched as whole words, so
 * "cash" leaves "cashews" alone. Written as [words] writes a row: lower case, only letters, one space between words.
 */
private val NOT_AN_ITEM = (TOTAL_WORDS + NOT_THE_TOTAL + listOf("iva", "i v a", "vat", "tax", "base imponible", "dto"))
    .map(::words).toSet()

/** What a price row says besides the name: units, a weight's price, the sign between a quantity and its price. */
private val NOT_A_NAME = setOf("x", "×", "kg", "g", "l", "ud", "uds", "u", "€/kg", "€/ud", "/kg", "eur", "€")

private val NUMBER = Regex("""\d+(?:[.,]\d+)*""")
private val QUANTITY = Regex("""[xX×]?(\d{1,3})[xX×]?""")
private const val MAX_QUANTITY = 999
private const val RECEIPT_HEAD_LINES = 5
private const val MIN_NAME_LETTERS = 3

/** Everything the phone can read from a receipt's [lines], with amounts in a currency with [decimals]. */
fun readReceipt(lines: List<RecognisedLine>, decimals: Int): ReceiptReading {
    val rows = receiptRows(lines)
    val total = totalRow(rows, decimals)
    // What was bought is printed above the total; below it come the tax, how it was paid and the change.
    val items = findReceiptItems(rows.take(total?.index ?: rows.size), decimals)
    return ReceiptReading(findReceiptMerchant(rows), total?.value, items)
}

/**
 * The rows the receipt printed, top to bottom, each as its text left to right. A recogniser reads the names column and
 * the prices column as separate blocks; a line joins the row whose first line it sits level with. On a tilted photo
 * "level" follows the receipt's tilt: the lines' middles are turned back by their median angle before comparing.
 */
fun receiptRows(lines: List<RecognisedLine>): List<String> {
    val shown = lines.filter { it.text.isNotBlank() }
    val tilt = shown.map { it.angle }.sorted().getOrNull(shown.size / 2)?.let { it * PI.toFloat() / 180f } ?: 0f
    // How far down the receipt a line sits, measured square to its rows; and how tall its text is, not its box.
    val level = { line: RecognisedLine ->
        (line.top + line.bottom) / 2 * cos(tilt) - (line.left + line.right) / 2 * sin(tilt)
    }
    val height = { line: RecognisedLine ->
        maxOf(line.bottom - line.top - (line.right - line.left) * abs(sin(tilt)), (line.bottom - line.top) / 4)
    }
    val rows = mutableListOf<MutableList<RecognisedLine>>()
    shown.sortedBy(level).forEach { line ->
        val anchor = rows.lastOrNull()?.first()
        if (anchor != null && abs(level(line) - level(anchor)) <= height(anchor) / 2) rows.last() += line
        else rows += mutableListOf(line)
    }
    return rows.map { row -> row.sortedBy { it.left }.joinToString(" ") { it.text.trim() } }
}

/**
 * The amount a receipt asks for, in minor units, from its rows. It looks only at rows with a total word and takes the
 * largest, so "TOTAL IVA" never beats "TOTAL"; a total whose amount sits alone on the next row counts too. Null when
 * nothing says total: the lines are never added up to make one.
 */
fun findReceiptTotal(rows: List<String>, decimals: Int): Long? = totalRow(rows, decimals)?.value

private fun totalRow(rows: List<String>, decimals: Int): IndexedValue<Long>? =
    rows.indices.mapNotNull { index ->
        val lower = rows[index].lowercase()
        if (TOTAL_WORDS.none { it in lower } || NOT_THE_TOTAL.any { it in lower }) return@mapNotNull null
        val amount = lastAmount(rows[index], decimals) ?: amountBelow(rows, index, decimals)
        amount?.let { IndexedValue(index, it) }
    }.maxByOrNull { it.value }

/** The amount on the row under [index], when that row is only numbers: a total printed below its word. */
private fun amountBelow(rows: List<String>, index: Int, decimals: Int): Long? =
    rows.getOrNull(index + 1)?.takeIf { next -> next.none { it.isLetter() } }?.let { lastAmount(it, decimals) }

/** The name at the top of the receipt: the first of its opening rows that reads as a name, not as numbers. */
fun findReceiptMerchant(rows: List<String>): String? =
    rows.take(RECEIPT_HEAD_LINES).map { it.trim() }.firstOrNull { line ->
        val letters = line.count { it.isLetter() }
        letters >= MIN_NAME_LETTERS && letters > line.count { it.isDigit() }
    }?.take(EXPENSE_TITLE_MAX_LENGTH)

/**
 * The things bought, from the rows above the total: a row ending in an amount is a line, unless it is a sum, the tax or
 * a payment. A leading count ("2 LECHE") or one by an x ("LECHE x2") is its quantity, and the last amount its price,
 * so a unit price before it is passed over. A row with only a weight and prices ("0,560 kg x 2,99 €/kg 1,67") takes
 * its name from the row above, as a weighed item prints. A discount is a line that takes its amount off.
 */
fun findReceiptItems(rows: List<String>, decimals: Int): List<ReceiptItem> {
    val items = mutableListOf<ReceiptItem>()
    var nameAbove: String? = null
    for (row in rows) {
        val rowWords = " ${words(row)} "
        val discount = DISCOUNT.any { " $it " in rowWords } && TOTAL_WORDS.none { " ${words(it)} " in rowWords }
        if (!discount && NOT_AN_ITEM.any { " $it " in rowWords }) {
            nameAbove = null
            continue
        }
        val tokens = row.split(' ', '\t').filter { it.isNotBlank() }
        val name = tokens.filter { token ->
            token.any { it.isLetter() } && token.lowercase() !in NOT_A_NAME && !QUANTITY.matches(token)
        }.joinToString(" ").take(EXPENSE_TITLE_MAX_LENGTH)
        val amount = lastAmount(row, decimals)
        if (amount == null) {
            nameAbove = name.takeIf { it.isNotEmpty() }
            continue
        }
        val signed = if (discount) -amount else amount
        (name.ifEmpty { nameAbove })?.let { items += ReceiptItem(it, quantity(tokens), signed) }
        nameAbove = null
    }
    return items
}

/** A count at the start of a row or by an x, never a number with decimals: those are prices and weights. */
private fun quantity(tokens: List<String>): Int {
    val byX = tokens.indices.firstNotNullOfOrNull { index ->
        val token = tokens[index]
        val next = tokens.getOrNull(index + 1)
        when {
            token.length > 1 && token.any { it in "xX×" } -> QUANTITY.matchEntire(token)?.groupValues?.get(1)
            token in setOf("x", "X", "×") && next?.all { it.isDigit() } == true -> next
            else -> null
        }
    }
    val leading = tokens.firstOrNull()?.takeIf { first -> first.all { it.isDigit() } && tokens.size > 1 }
    return (byX ?: leading)?.toIntOrNull()?.takeIf { it in 1..MAX_QUANTITY } ?: 1
}

/** [text] lower case, with only its letters, one space between words: "I.V.A. 21%" is "i v a". */
private fun words(text: String): String =
    text.lowercase().map { if (it.isLetter()) it else ' ' }.joinToString("").split(' ').filter { it.isNotEmpty() }
        .joinToString(" ")

private fun lastAmount(line: String, decimals: Int): Long? =
    NUMBER.findAll(line).mapNotNull { amount(it.value, decimals) }.lastOrNull()

/**
 * One number as minor units, or null when it is not an amount in a currency with [decimals]. With decimals, only a
 * number that ends in exactly that many fraction digits is: a count, a date or a phone number is not. The whole part may
 * be grouped by thousands with the other separator, so "1.234,56" and "1,234.56" both read.
 */
private fun amount(number: String, decimals: Int): Long? {
    val separator = number.indexOfLast { it == '.' || it == ',' }
    val (whole, fraction) = when {
        decimals == 0 -> number to ""
        separator < 0 || number.length - separator - 1 != decimals -> return null
        else -> number.substring(0, separator) to number.substring(separator + 1)
    }
    val groups = whole.split('.', ',')
    val grouped = groups.size > 1
    if (grouped && (whole.any { it == '.' } && whole.any { it == ',' } ||
                groups.first().length !in 1..3 || groups.drop(1).any { it.length != 3 })
    ) return null
    return (groups.joinToString("") + fraction).toLongOrNull()?.takeIf { it > 0 }
}
