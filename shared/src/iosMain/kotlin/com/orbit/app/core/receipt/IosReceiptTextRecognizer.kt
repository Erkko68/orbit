package com.orbit.app.core.receipt

import com.orbit.app.domain.model.RecognisedLine
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.useContents
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.UIKit.UIImage
import platform.Vision.VNImageRequestHandler
import platform.Vision.VNRecognizeTextRequest
import platform.Vision.VNRecognizedText
import platform.Vision.VNRecognizedTextObservation
import platform.Vision.VNRequestTextRecognitionLevelAccurate
import kotlin.math.PI
import kotlin.math.atan2

/**
 * Vision's text recognition, on the phone and offline. The photo is the upright copy the picker wrote, and it is
 * deleted once read. Vision reads line by line, as ML Kit does, and gives each line's corners: they make its box and
 * its angle in the photo's pixels, y down, the same as on Android.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosReceiptTextRecognizer : ReceiptTextRecognizer {
    override fun isAvailable(): Boolean = true

    override suspend fun recognise(image: ReceiptImage): List<RecognisedLine> = withContext(Dispatchers.IO) {
        try {
            val photo = checkNotNull(UIImage.imageWithContentsOfFile(image.uri)?.CGImage) { "Unreadable receipt photo" }
            val width = CGImageGetWidth(photo).toDouble()
            val height = CGImageGetHeight(photo).toDouble()
            val request = VNRecognizeTextRequest().apply {
                recognitionLevel = VNRequestTextRecognitionLevelAccurate
                recognitionLanguages = listOf("es-ES", "it-IT", "en-US")
                usesLanguageCorrection = true
            }
            memScoped {
                val error = alloc<ObjCObjectVar<NSError?>>()
                val handler = VNImageRequestHandler(cGImage = photo, options = emptyMap<Any?, Any?>())
                check(handler.performRequests(listOf(request), error.ptr)) {
                    "Vision could not read the receipt: ${error.value?.localizedDescription}"
                }
            }
            request.results.orEmpty().filterIsInstance<VNRecognizedTextObservation>().mapNotNull { line ->
                val text = (line.topCandidates(1u).firstOrNull() as? VNRecognizedText)?.string ?: return@mapNotNull null
                val box = line.boundingBox.useContents { VisionBox(origin.x, origin.y, size.width, size.height) }
                val topLeft = line.topLeft.useContents { x to y }
                val topRight = line.topRight.useContents { x to y }
                recognisedLine(text, box, topLeft, topRight, width, height)
            }
        } finally {
            NSFileManager.defaultManager.removeItemAtPath(image.uri, null)
        }
    }
}

/** A line's box as Vision gives it: fractions of the photo, from its bottom-left corner, y up. */
internal data class VisionBox(val x: Double, val y: Double, val width: Double, val height: Double)

/**
 * A line Vision read, in the photo's pixels with y down as ML Kit gives them, so a receipt is put back together the
 * same on both phones. Its angle, in degrees clockwise, comes from its top edge, [topLeft] to [topRight].
 */
internal fun recognisedLine(
    text: String,
    box: VisionBox,
    topLeft: Pair<Double, Double>,
    topRight: Pair<Double, Double>,
    width: Double,
    height: Double,
) = RecognisedLine(
    text = text,
    left = (box.x * width).toFloat(),
    top = ((1 - box.y - box.height) * height).toFloat(),
    right = ((box.x + box.width) * width).toFloat(),
    bottom = ((1 - box.y) * height).toFloat(),
    angle = (atan2((topLeft.second - topRight.second) * height, (topRight.first - topLeft.first) * width) * 180 / PI)
        .toFloat(),
)
