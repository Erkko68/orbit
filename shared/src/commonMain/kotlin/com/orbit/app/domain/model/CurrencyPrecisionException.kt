package com.orbit.app.domain.model

/** Saving this currency would change an existing monetary value or exceed Long precision. */
class CurrencyPrecisionException :
    IllegalArgumentException("Existing amounts cannot be represented exactly in this currency")
