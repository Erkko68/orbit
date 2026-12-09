package com.orbit.app.core.receipt

import com.orbit.app.domain.model.RecognisedLine

/**
 * Vision's text recognition arrives with #334. Until then iOS says it cannot read a photo, and the expense form
 * does not offer to scan: typing the amount works as always.
 */
class IosReceiptTextRecognizer : ReceiptTextRecognizer {
    override fun isAvailable(): Boolean = false

    override suspend fun recognise(image: ReceiptImage): List<RecognisedLine> =
        error("Receipt text recognition on iOS is #334")
}
