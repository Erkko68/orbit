package com.orbit.app.core.receipt

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import co.touchlab.kermit.Logger
import java.io.IOException

/**
 * The camera app and the system's photo picker: neither needs a permission of ours, because the user is the one
 * who takes or chooses the photo. The camera writes into [ReceiptPhotos]; a gallery photo is read where it is.
 */
@Composable
actual fun rememberReceiptImagePicker(onResult: (ReceiptPick) -> Unit): ReceiptImagePicker {
    val context = LocalContext.current
    val currentOnResult by rememberUpdatedState(onResult)
    // Not screen state: the file the camera was handed has to survive the activity being recreated while it is open.
    var photo by rememberSaveable { mutableStateOf<String?>(null) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val uri = photo?.let(Uri::parse)
        photo = null
        when {
            uri == null -> currentOnResult(ReceiptPick.Cancelled)
            taken -> currentOnResult(ReceiptPick.Picked(ReceiptImage(uri.toString())))
            else -> {
                ReceiptPhotos.discard(context, uri)
                currentOnResult(ReceiptPick.Cancelled)
            }
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        currentOnResult(uri?.let { ReceiptPick.Picked(ReceiptImage(it.toString())) } ?: ReceiptPick.Cancelled)
    }

    return remember(camera, gallery, context) {
        object : ReceiptImagePicker {
            override fun takePhoto() {
                val uri = try {
                    ReceiptPhotos.create(context)
                } catch (e: IOException) {
                    Logger.e(e) { "Could not make a file for the receipt photo" }
                    return currentOnResult(ReceiptPick.Failed)
                } catch (e: IllegalArgumentException) {
                    Logger.e(e) { "Could not share a file for the receipt photo" }
                    return currentOnResult(ReceiptPick.Failed)
                }
                photo = uri.toString()
                try {
                    camera.launch(uri)
                } catch (_: ActivityNotFoundException) {
                    photo = null
                    ReceiptPhotos.discard(context, uri)
                    currentOnResult(ReceiptPick.NoCamera)
                } catch (e: SecurityException) {
                    Logger.e(e) { "The camera app refused the receipt photo" }
                    photo = null
                    ReceiptPhotos.discard(context, uri)
                    currentOnResult(ReceiptPick.Failed)
                }
            }

            override fun chooseFromGallery() {
                try {
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                } catch (e: ActivityNotFoundException) {
                    Logger.e(e) { "There is no photo picker for the receipt" }
                    currentOnResult(ReceiptPick.Failed)
                }
            }
        }
    }
}
