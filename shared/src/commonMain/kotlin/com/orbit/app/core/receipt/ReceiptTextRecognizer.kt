package com.orbit.app.core.receipt

import kotlin.jvm.JvmInline

/** A photo of a receipt, as the platform names it (a content or file URI). It stays on the phone. */
@JvmInline
value class ReceiptImage(val uri: String)

/** Text recognition on the phone: ML Kit on Android, Vision on iOS (#334). The image never leaves the device. */
interface ReceiptTextRecognizer {
    /** The platform can read text from a photo. Where it cannot, the form does not offer to scan. */
    fun isAvailable(): Boolean

    /** The lines of text in [image] in reading order, empty when it holds none. Throws when it cannot be read. */
    suspend fun recognise(image: ReceiptImage): List<String>
}
