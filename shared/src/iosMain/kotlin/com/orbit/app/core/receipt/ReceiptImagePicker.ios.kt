package com.orbit.app.core.receipt

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import co.touchlab.kermit.Logger

/**
 * The camera and the photo library on iOS arrive with #334, together with text recognition. Nothing offers them
 * until then, so this only answers "cancelled" if it is ever called, and says so in the log.
 */
@Composable
actual fun rememberReceiptImagePicker(onResult: (ReceiptPick) -> Unit): ReceiptImagePicker =
    remember(onResult) {
        object : ReceiptImagePicker {
            override fun takePhoto() = unsupported()
            override fun chooseFromGallery() = unsupported()

            private fun unsupported() {
                Logger.w { "Picking a receipt photo on iOS is #334" }
                onResult(ReceiptPick.Cancelled)
            }
        }
    }
