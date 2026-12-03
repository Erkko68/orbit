package com.orbit.app.core.share

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.writeToFile
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.popoverPresentationController

actual class PlatformJsonFileSharer : JsonFileSharer {
    @OptIn(ExperimentalForeignApi::class)
    actual override suspend fun share(contents: String) = withContext(Dispatchers.Main) {
        var top =
            checkNotNull(UIApplication.sharedApplication.keyWindow?.rootViewController) { "No presentation window" }
        while (top.presentedViewController != null) top = checkNotNull(top.presentedViewController)
        val path = NSTemporaryDirectory() + "orbit-data-${NSUUID().UUIDString}.json"
        withContext(Dispatchers.Default) {
            check(
                NSString.create(string = contents)
                    .writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)
            )
        }
        val sheet = UIActivityViewController(listOf(checkNotNull(NSURL.fileURLWithPath(path))), null)
        sheet.popoverPresentationController?.let {
            it.sourceView = top.view
            it.sourceRect = top.view.bounds
        }
        top.presentViewController(sheet, animated = true, completion = null)
    }
}
