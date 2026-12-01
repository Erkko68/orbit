package com.orbit.app.domain.model

/** Saved numeric precision travels with money, so changing a space currency never rewrites its ledger. */
fun rescaleShares(shares: Map<String, Long>, fromDecimals: Int, currency: SpaceCurrency): Map<String, Long>? {
    val scaled = shares.mapValues { (_, value) -> rescaleMoney(value, fromDecimals, currency.decimals) ?: return null }
    var total = 0L
    for (value in scaled.values) {
        if (value < 0 || total > Long.MAX_VALUE - value) return null
        total += value
    }
    return scaled
}

/** Each share must fit, including a payer's own share, not just the total or outstanding balance. */
fun canUseCurrency(currency: SpaceCurrency, expenses: List<Expense>, costs: List<Cost>): Boolean =
    expenses.all { rescaleShares(it.split, it.amountDecimals, currency) != null } &&
            costs.all { rescaleShares(it.split, it.amountDecimals, currency) != null }
