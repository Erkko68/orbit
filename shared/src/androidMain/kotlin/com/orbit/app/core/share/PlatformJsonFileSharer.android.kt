package com.orbit.app.core.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

actual class PlatformJsonFileSharer(private val context: Context) : JsonFileSharer {
    actual override suspend fun share(contents: String) {
        val uri = withContext(Dispatchers.IO) { writeFile(contents) }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("Orbit JSON", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        withContext(Dispatchers.Main.immediate) {
            context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun writeFile(contents: String): android.net.Uri {
        val directory = File(context.cacheDir, "personal-exports").apply { check(mkdirs() || isDirectory) }
        // Separate names keep an earlier share valid while another app still reads it. Expire old files only.
        directory.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > EXPORT_RETENTION_MS }
            ?.forEach { it.delete() }
        val file = File(directory, "orbit-data-${UUID.randomUUID()}.json")
        file.writeText(contents, Charsets.UTF_8)
        return FileProvider.getUriForFile(context, "${context.packageName}.exports", file)
    }
}

private const val EXPORT_RETENTION_MS = 24 * 60 * 60 * 1000L
