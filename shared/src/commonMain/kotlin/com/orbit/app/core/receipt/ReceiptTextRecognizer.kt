package com.orbit.app.core.receipt

import com.orbit.app.domain.model.RecognisedLine
import kotlin.jvm.JvmInline

/** A photo of a receipt, as the platform names it (a content or file URI). It stays on the phone. */
@JvmInline
value class ReceiptImage(val uri: String)

/** Text recognition on the phone: ML Kit on Android, Vision on iOS (#334). The image never leaves the device. */
interface ReceiptTextRecognizer {
    /** The platform can read text from a photo. Where it cannot, the form does not offer to scan. */
    fun isAvailable(): Boolean

    /**
     * The lines of text in [image], each with where it sits, empty when it holds none. Throws when it cannot be read.
     * The positions matter more than the order: they put a receipt's names and prices back together (ADR 0024).
     */
    suspend fun recognise(image: ReceiptImage): List<RecognisedLine>
}
