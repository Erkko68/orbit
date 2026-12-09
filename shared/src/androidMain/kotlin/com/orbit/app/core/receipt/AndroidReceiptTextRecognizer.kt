package com.orbit.app.core.receipt

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * ML Kit's text recognition with the model bundled in the app: it works offline, and the photo is read and then
 * deleted on the phone. Latin script covers Spanish, Catalan and English.
 */
class AndroidReceiptTextRecognizer(private val context: Context) : ReceiptTextRecognizer {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    override fun isAvailable(): Boolean = true

    override suspend fun recognise(image: ReceiptImage): List<String> {
        val uri = Uri.parse(image.uri)
        try {
            val input = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, uri) }
            return suspendCancellableCoroutine { continuation ->
                recognizer.process(input)
                    .addOnSuccessListener { text ->
                        continuation.resume(text.textBlocks.flatMap { block -> block.lines.map { it.text } })
                    }
                    .addOnFailureListener { continuation.resumeWithException(it) }
            }
        } finally {
            ReceiptPhotos.discard(context, uri)
        }
    }
}
