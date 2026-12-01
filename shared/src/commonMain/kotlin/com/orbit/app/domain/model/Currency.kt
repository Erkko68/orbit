package com.orbit.app.domain.model

/** What a space without a currency field uses: every space before #111 counted in euros. */
const val DEFAULT_CURRENCY = "EUR"

/** ISO 4217 cash currencies (SIX list one, 2026). Funds and precious metals are left out. */
val CURRENCIES: List<String> = """
    AED AFN ALL AMD AOA ARS AUD AWG AZN BAM BBD BDT BHD BIF BMD BND BOB BRL BSD BTN BWP BYN BZD CAD CDF CHF
    CLP CNY COP CRC CUP CVE CZK DJF DKK DOP DZD EGP ERN ETB EUR FJD FKP GBP GEL GHS GIP GMD GNF GTQ GYD HKD
    HNL HTG HUF IDR ILS INR IQD IRR ISK JMD JOD JPY KES KGS KHR KMF KPW KRW KWD KYD KZT LAK LBP LKR LRD LSL
    LYD MAD MDL MGA MKD MMK MNT MOP MRU MUR MVR MWK MXN MYR MZN NAD NGN NIO NOK NPR NZD OMR PAB PEN PGK PHP
    PKR PLN PYG QAR RON RSD RUB RWF SAR SBD SCR SDG SEK SGD SHP SLE SOS SRD SSP STN SVC SYP SZL THB TJS TMT
    TND TOP TRY TTD TWD TZS UAH UGX USD UYU UZS VED VES VND VUV WST XAF XCD XCG XOF XPF YER ZAR ZMW ZWG
""".split(' ', '\n').filter { it.isNotBlank() }

private val NO_DECIMALS = setOf(
    "BIF", "CLP", "DJF", "GNF", "ISK", "JPY", "KMF", "KRW", "PYG", "RWF", "UGX", "VND", "VUV", "XAF", "XOF", "XPF",
)
private val THREE_DECIMALS = setOf("BHD", "IQD", "JOD", "KWD", "LYD", "OMR", "TND")

/** How many decimals the amounts of [currency] carry: they are stored in its minor unit (ADR 0020). */
fun currencyDecimals(currency: String): Int = when (currency) {
    in NO_DECIMALS -> 0
    in THREE_DECIMALS -> 3
    else -> 2
}

/**
 * The currencies a space in [currency] can change to. Nothing is converted, so the stored amounts must mean the
 * same: only currencies with the same decimals.
 */
fun currenciesLike(currency: String): List<String> =
    CURRENCIES.filter { currencyDecimals(it) == currencyDecimals(currency) }
