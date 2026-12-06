package com.orbit.app.core.receipt

import androidx.compose.runtime.Composable

/** What came back from the camera or the gallery. */
sealed interface ReceiptPick {
    data class Picked(val image: ReceiptImage) : ReceiptPick

    /** The user closed the camera or the gallery without choosing. */
    data object Cancelled : ReceiptPick

    /** There is no camera app to take the photo. */
    data object NoCamera : ReceiptPick

    /** The camera or the gallery could not be opened for any other reason. */
    data object Failed : ReceiptPick
}

/** Gets a photo of a receipt: the answer arrives in the `onResult` of [rememberReceiptImagePicker]. */
interface ReceiptImagePicker {
    fun takePhoto()
    fun chooseFromGallery()
}

/**
 * The system's own camera and photo picker, so the app holds no camera permission. Its launchers outlive the
 * activity being recreated, unlike a plain callback.
 */
@Composable
expect fun rememberReceiptImagePicker(onResult: (ReceiptPick) -> Unit): ReceiptImagePicker
