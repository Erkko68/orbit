package com.orbit.app.core.receipt

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Where the camera writes a receipt's photo: the app's cache, shared with the camera app through the provider that
 * already serves the personal-data exports. The photo is deleted as soon as it has been read.
 */
internal object ReceiptPhotos {
    private const val DIRECTORY = "receipts"
    private const val RETENTION_MS = 60 * 60 * 1000L

    private fun authority(context: Context) = "${context.packageName}.exports"

    private fun directory(context: Context) = File(context.cacheDir, DIRECTORY)

    /**
     * An empty file for the camera to fill, and the URI it is handed. A photo is deleted when it is read or when the
     * camera is closed, but not when the app dies with the camera open: older ones are swept here.
     */
    fun create(context: Context): Uri {
        val directory = directory(context)
        if (!directory.mkdirs() && !directory.isDirectory) throw IOException("No folder for receipt photos")
        val oldest = System.currentTimeMillis() - RETENTION_MS
        directory.listFiles()?.filter { it.lastModified() < oldest }?.forEach { it.delete() }
        val file = File(directory, "receipt-${UUID.randomUUID()}.jpg")
        return FileProvider.getUriForFile(context, authority(context), file)
    }

    /** Deletes [uri] when it is one of ours; a photo picked from the gallery is the user's and is left alone. */
    fun discard(context: Context, uri: Uri) {
        if (uri.authority != authority(context) || uri.pathSegments.firstOrNull() != DIRECTORY) return
        uri.lastPathSegment?.let { File(directory(context), it).delete() }
    }
}
