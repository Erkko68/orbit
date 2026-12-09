package com.orbit.app.testing

import com.orbit.app.core.receipt.ReceiptImage
import com.orbit.app.core.receipt.ReceiptImagePicker
import com.orbit.app.core.receipt.ReceiptPick

/**
 * The camera and the gallery with no system behind them: each answers at once with [answer] through [onResult], the
 * way the real ones answer when the user comes back. Counts how often each was opened.
 */
class FakeReceiptImagePicker(
    var answer: ReceiptPick = ReceiptPick.Picked(ReceiptImage("file:///receipt.jpg")),
    private val onResult: (ReceiptPick) -> Unit,
) : ReceiptImagePicker {
    var photos = 0
        private set
    var galleries = 0
        private set

    override fun takePhoto() {
        photos++
        onResult(answer)
    }

    override fun chooseFromGallery() {
        galleries++
        onResult(answer)
    }
}
