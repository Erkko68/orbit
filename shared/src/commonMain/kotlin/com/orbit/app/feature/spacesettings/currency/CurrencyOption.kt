package com.orbit.app.feature.spacesettings.currency

import com.orbit.app.core.currencyName
import com.orbit.app.domain.model.SpaceCurrency

data class CurrencyOption(val currency: SpaceCurrency, val label: String)

/** Localized names and filtering belong to the state, not the sheet rendering it. */
private val quickCurrencyCodes = listOf("EUR", "USD", "GBP", "JPY")

fun currencyOptions(query: String): List<CurrencyOption> {
    val currencies = if (query.isBlank()) {
        quickCurrencyCodes.map { requireNotNull(SpaceCurrency.of(it)) } +
                SpaceCurrency.all.filterNot { it.code in quickCurrencyCodes }
    } else {
        SpaceCurrency.all
    }
    return currencies.map {
        CurrencyOption(it, "${it.code} · ${currencyName(it)}")
    }.filter { it.label.contains(query.trim(), ignoreCase = true) }
}
