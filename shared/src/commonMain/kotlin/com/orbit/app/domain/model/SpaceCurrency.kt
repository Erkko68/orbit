package com.orbit.app.domain.model

/** ISO 4217 currencies with numeric minor units, SIX List One published 2026-09-17.
 * Funds with numeric precision are included; precious metals and codes without minor units are excluded.
 * The catalog is bundled: no currency service, exchange rates or network dependency.
 */
class SpaceCurrency private constructor(val code: String, val decimals: Int) {
    val factor: Long
        get() = when (decimals) {
            0 -> 1L; 2 -> 100L; 3 -> 1000L; 4 -> 10000L; else -> error("Unsupported precision")
        }

    companion object {
        private val precisions = mapOf(
            "AED" to 2, "AFN" to 2, "ALL" to 2, "AMD" to 2, "AOA" to 2, "ARS" to 2,
            "AUD" to 2, "AWG" to 2, "AZN" to 2, "BAM" to 2, "BBD" to 2, "BDT" to 2,
            "BHD" to 3, "BIF" to 0, "BMD" to 2, "BND" to 2, "BOB" to 2, "BOV" to 2,
            "BRL" to 2, "BSD" to 2, "BTN" to 2, "BWP" to 2, "BYN" to 2, "BZD" to 2,
            "CAD" to 2, "CDF" to 2, "CHE" to 2, "CHF" to 2, "CHW" to 2, "CLF" to 4,
            "CLP" to 0, "CNY" to 2, "COP" to 2, "COU" to 2, "CRC" to 2, "CUP" to 2,
            "CVE" to 2, "CZK" to 2, "DJF" to 0, "DKK" to 2, "DOP" to 2, "DZD" to 2,
            "EGP" to 2, "ERN" to 2, "ETB" to 2, "EUR" to 2, "FJD" to 2, "FKP" to 2,
            "GBP" to 2, "GEL" to 2, "GHS" to 2, "GIP" to 2, "GMD" to 2, "GNF" to 0,
            "GTQ" to 2, "GYD" to 2, "HKD" to 2, "HNL" to 2, "HTG" to 2, "HUF" to 2,
            "IDR" to 2, "ILS" to 2, "INR" to 2, "IQD" to 3, "IRR" to 2, "ISK" to 0,
            "JMD" to 2, "JOD" to 3, "JPY" to 0, "KES" to 2, "KGS" to 2, "KHR" to 2,
            "KMF" to 0, "KPW" to 2, "KRW" to 0, "KWD" to 3, "KYD" to 2, "KZT" to 2,
            "LAK" to 2, "LBP" to 2, "LKR" to 2, "LRD" to 2, "LSL" to 2, "LYD" to 3,
            "MAD" to 2, "MDL" to 2, "MGA" to 2, "MKD" to 2, "MMK" to 2, "MNT" to 2,
            "MOP" to 2, "MRU" to 2, "MUR" to 2, "MVR" to 2, "MWK" to 2, "MXN" to 2,
            "MXV" to 2, "MYR" to 2, "MZN" to 2, "NAD" to 2, "NGN" to 2, "NIO" to 2,
            "NOK" to 2, "NPR" to 2, "NZD" to 2, "OMR" to 3, "PAB" to 2, "PEN" to 2,
            "PGK" to 2, "PHP" to 2, "PKR" to 2, "PLN" to 2, "PYG" to 0, "QAR" to 2,
            "RON" to 2, "RSD" to 2, "RUB" to 2, "RWF" to 0, "SAR" to 2, "SBD" to 2,
            "SCR" to 2, "SDG" to 2, "SEK" to 2, "SGD" to 2, "SHP" to 2, "SLE" to 2,
            "SOS" to 2, "SRD" to 2, "SSP" to 2, "STN" to 2, "SVC" to 2, "SYP" to 2,
            "SZL" to 2, "THB" to 2, "TJS" to 2, "TMT" to 2, "TND" to 3, "TOP" to 2,
            "TRY" to 2, "TTD" to 2, "TWD" to 2, "TZS" to 2, "UAH" to 2, "UGX" to 0,
            "USD" to 2, "USN" to 2, "UYI" to 0, "UYU" to 2, "UYW" to 4, "UZS" to 2,
            "VED" to 2, "VES" to 2, "VND" to 0, "VUV" to 0, "WST" to 2, "XAD" to 2,
            "XAF" to 0, "XCD" to 2, "XCG" to 2, "XOF" to 0, "XPF" to 0, "YER" to 2,
            "ZAR" to 2, "ZMW" to 2, "ZWG" to 2,
        )
        val all: List<SpaceCurrency> = precisions.map { (code, decimals) -> SpaceCurrency(code, decimals) }
        val EUR: SpaceCurrency get() = requireNotNull(of("EUR"))
        fun of(code: String): SpaceCurrency? = all.firstOrNull { it.code == code }
    }
}

/** Exact change of numeric scale, never an exchange conversion or rounding. Null on loss or overflow. */
fun rescaleMoney(amount: Long, fromDecimals: Int, toDecimals: Int): Long? {
    require(fromDecimals in 0..4 && toDecimals in 0..4)
    var result = amount
    repeat(kotlin.math.abs(toDecimals - fromDecimals)) {
        if (toDecimals < fromDecimals) {
            if (result % 10L != 0L) return null
            result /= 10L
        } else {
            if (result > Long.MAX_VALUE / 10L || result < Long.MIN_VALUE / 10L) return null
            result *= 10L
        }
    }
    return result
}
