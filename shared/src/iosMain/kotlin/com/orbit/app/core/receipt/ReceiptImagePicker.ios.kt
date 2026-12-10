package com.orbit.app.core.receipt

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import co.touchlab.kermit.Logger
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.writeToFile
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * The camera and the system's photo picker. The photo picker needs no permission; the camera asks once, with the
 * text in Info.plist. The simulator has no camera, so it answers [ReceiptPick.NoCamera] there and the gallery works.
 */
@Composable
actual fun rememberReceiptImagePicker(onResult: (ReceiptPick) -> Unit): ReceiptImagePicker {
    val currentOnResult by rememberUpdatedState(onResult)
    // UIKit holds its delegates weakly: this one lives as long as the form.
    val delegate = remember { ReceiptPickerDelegate { currentOnResult(it) } }
    return remember(delegate) {
        object : ReceiptImagePicker {
            override fun takePhoto() = delegate.takePhoto()
            override fun chooseFromGallery() = delegate.chooseFromGallery()
        }
    }
}

/** UIKit's side of the picker: Kotlin and Objective-C types cannot share a class, so this is apart. */
@OptIn(ExperimentalForeignApi::class)
private class ReceiptPickerDelegate(private val onResult: (ReceiptPick) -> Unit) :
    NSObject(),
    PHPickerViewControllerDelegateProtocol,
    UIImagePickerControllerDelegateProtocol,
    UINavigationControllerDelegateProtocol {

    fun takePhoto() {
        val source = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
        if (!UIImagePickerController.isSourceTypeAvailable(source)) return onResult(ReceiptPick.NoCamera)
        present(UIImagePickerController().apply {
            sourceType = source
            delegate = this@ReceiptPickerDelegate
        })
    }

    fun chooseFromGallery() {
        val configuration = PHPickerConfiguration().apply {
            filter = PHPickerFilter.imagesFilter
            selectionLimit = 1
        }
        present(PHPickerViewController(configuration).apply { delegate = this@ReceiptPickerDelegate })
    }

    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, completion = null)
        val provider = (didFinishPicking.firstOrNull() as? PHPickerResult)?.itemProvider
            ?: return onResult(ReceiptPick.Cancelled)
        provider.loadDataRepresentationForTypeIdentifier("public.image") { data, error ->
            val pick = data?.let { UIImage.imageWithData(it) }?.let(::picked) ?: run {
                Logger.e { "Could not load the receipt photo: ${error?.localizedDescription}" }
                ReceiptPick.Failed
            }
            dispatch_async(dispatch_get_main_queue()) { onResult(pick) }
        }
    }

    override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
        picker.dismissViewControllerAnimated(true, completion = null)
        val image = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
        onResult(image?.let(::picked) ?: ReceiptPick.Failed)
    }

    override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
        picker.dismissViewControllerAnimated(true, completion = null)
        onResult(ReceiptPick.Cancelled)
    }

    private fun present(controller: UIViewController) {
        var top = UIApplication.sharedApplication.keyWindow?.rootViewController
        while (top?.presentedViewController != null) top = top.presentedViewController
        top?.presentViewController(controller, animated = true, completion = null) ?: onResult(ReceiptPick.Failed)
    }

    /**
     * Writes the photo upright into the app's temporary folder, so Vision reads it the way it was taken; the recogniser
     * deletes it once read.
     */
    private fun picked(image: UIImage): ReceiptPick {
        val format = UIGraphicsImageRendererFormat().apply { scale = image.scale }
        val upright = UIGraphicsImageRenderer(size = image.size, format = format).imageWithActions {
            image.size.useContents { image.drawInRect(CGRectMake(0.0, 0.0, width, height)) }
        }
        val path = NSTemporaryDirectory() + "receipt-${NSUUID().UUIDString}.jpg"
        val written = UIImageJPEGRepresentation(upright, 0.9)?.writeToFile(path, atomically = true) == true
        if (!written) Logger.e { "Could not write the receipt photo" }
        return if (written) ReceiptPick.Picked(ReceiptImage(path)) else ReceiptPick.Failed
    }
}
