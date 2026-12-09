package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.EXPENSE_TITLE_MAX_LENGTH

/** What says "this is what was paid", in Spanish, Catalan and English. Matched in lower case, anywhere in a line. */
private val TOTAL_WORDS = listOf("total", "import", "a pagar", "amount due", "balance due")

/** Lines that hold a total word but are not the total: partial sums, what was handed over, the change, a discount. */
private val NOT_THE_TOTAL = listOf(
    "subtotal", "sub-total", "sub total", "base imp", "cambio", "canvi", "change",
    "entregado", "entregat", "tendered", "descuento", "descompte", "discount",
    "pagado", "pagat", "paid", "recibido", "rebut", "received", "efectivo", "efectiu", "cash", "tarjeta", "targeta", "card",
)

private val NUMBER = Regex("""\d+(?:[.,]\d+)*""")
private const val RECEIPT_HEAD_LINES = 5
private const val MIN_NAME_LETTERS = 3

/**
 * The amount a receipt asks for, in minor units, from the lines its text was recognised as. It looks only at lines
 * with a total word and takes the largest, so "TOTAL IVA" never beats "TOTAL"; a total whose amount sits alone on the
 * next line counts too. Null when nothing says total: a receipt's items are never added up or guessed.
 */
fun findReceiptTotal(lines: List<String>, decimals: Int): Long? =
    lines.indices.mapNotNull { index ->
        val lower = lines[index].lowercase()
        if (TOTAL_WORDS.none { it in lower } || NOT_THE_TOTAL.any { it in lower }) return@mapNotNull null
        lastAmount(lines[index], decimals)
            ?: lines.getOrNull(index + 1)?.takeIf { next -> next.none { it.isLetter() } }?.let { lastAmount(it, decimals) }
    }.maxOrNull()

/** The name at the top of the receipt: the first of its opening lines that reads as a name, not as numbers. */
fun findReceiptMerchant(lines: List<String>): String? =
    lines.take(RECEIPT_HEAD_LINES).map { it.trim() }.firstOrNull { line ->
        val letters = line.count { it.isLetter() }
        letters >= MIN_NAME_LETTERS && letters > line.count { it.isDigit() }
    }?.take(EXPENSE_TITLE_MAX_LENGTH)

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
