package com.orbit.app.testing

import com.orbit.app.core.receipt.ReceiptImage
import com.orbit.app.core.receipt.ReceiptTextRecognizer
import com.orbit.app.domain.model.RecognisedLine
import kotlinx.coroutines.CompletableDeferred

/**
 * A recogniser the test drives: it answers with [lines], fails with [failure], or waits for [hold] to finish so a
 * test can look at the form while it reads. Each of [lines] is one printed row, stacked top to bottom. Remembers what it
 * was asked to read.
 */
class FakeReceiptTextRecognizer(
    var available: Boolean = true,
    var lines: List<String> = emptyList(),
    var failure: Exception? = null,
) : ReceiptTextRecognizer {
    val recognised = mutableListOf<ReceiptImage>()
    var hold: CompletableDeferred<Unit>? = null

    override fun isAvailable(): Boolean = available

    override suspend fun recognise(image: ReceiptImage): List<RecognisedLine> {
        recognised += image
        hold?.await()
        failure?.let { throw it }
        return lines.mapIndexed { row, text -> RecognisedLine(text, 0f, row * 10f, 100f, row * 10f + 8f) }
    }
}
