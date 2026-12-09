package com.orbit.app.core.receipt

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.orbit.app.domain.model.RecognisedLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * ML Kit's text recognition with the model bundled in the app: it works offline, and the photo is read and then
 * deleted on the phone. Latin script covers Spanish, Catalan and English. ML Kit has no receipt mode: what helps is
 * each line's box and angle, which it gives with the text.
 */
class AndroidReceiptTextRecognizer(private val context: Context) : ReceiptTextRecognizer {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    override fun isAvailable(): Boolean = true

    override suspend fun recognise(image: ReceiptImage): List<RecognisedLine> {
        val uri = Uri.parse(image.uri)
        try {
            val input = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, uri) }
            return suspendCancellableCoroutine { continuation ->
                recognizer.process(input)
                    .addOnSuccessListener { text ->
                        continuation.resume(text.textBlocks.flatMap { block -> block.lines.mapNotNull(::positioned) })
                    }
                    .addOnFailureListener { continuation.resumeWithException(it) }
            }
        } finally {
            ReceiptPhotos.discard(context, uri)
        }
    }

    /** ML Kit gives every line a box; one without has nowhere to go on the receipt, so it is left out. */
    private fun positioned(line: Text.Line): RecognisedLine? = line.boundingBox?.let { box ->
        RecognisedLine(
            line.text, box.left.toFloat(), box.top.toFloat(), box.right.toFloat(), box.bottom.toFloat(), line.angle,
        )
    }
}
