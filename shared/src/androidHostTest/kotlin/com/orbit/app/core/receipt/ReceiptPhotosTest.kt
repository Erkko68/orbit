package com.orbit.app.core.receipt

import android.net.Uri
import androidx.core.content.FileProvider
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.share.HostFileProviderPaths
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@Config(shadows = [HostFileProviderPaths::class])
class ReceiptPhotosTest : ComposeTest() {
    private val application = RuntimeEnvironment.getApplication()
    private val directory get() = File(application.cacheDir, "receipts")

    private fun Uri.file() = File(directory, lastPathSegment!!)

    /**
     * FileProvider keeps the roots it read in a static map, and every Robolectric test has a cache folder of its
     * own: a later test would be handed the folder of an earlier one. Drop them before and after each test.
     */
    private fun forgetProviderRoots() {
        val cache = FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }
        (cache.get(null) as MutableMap<*, *>).clear()
    }

    @BeforeTest
    fun setup() = forgetProviderRoots()

    @AfterTest
    fun teardown() = forgetProviderRoots()

    @Test
    fun handsTheCameraAUniqueFileOfTheAppsOwnProvider() {
        val first = ReceiptPhotos.create(application)
        val second = ReceiptPhotos.create(application)

        assertEquals("content", first.scheme)
        assertEquals("${application.packageName}.exports", first.authority)
        assertEquals("receipts", first.pathSegments.first())
        assertTrue(first.lastPathSegment!!.endsWith(".jpg"))
        assertNotEquals(first, second)
    }

    @Test
    fun theCameraCanWriteThePhotoAndDiscardingItDeletesTheFile() {
        val uri = ReceiptPhotos.create(application)
        application.contentResolver.openOutputStream(uri)!!.use { it.write(byteArrayOf(1, 2, 3)) }
        assertTrue(uri.file().exists())

        ReceiptPhotos.discard(application, uri)

        assertTrue(!uri.file().exists())
    }

    @Test
    fun aPhotoFromTheGalleryIsNeverDeleted() {
        directory.mkdirs()
        val file = File(directory, "someone-elses.jpg").apply { writeText("photo") }
        val foreign = Uri.parse("content://media/external/receipts/${file.name}")

        ReceiptPhotos.discard(application, foreign)

        assertTrue(file.exists())
    }

    @Test
    fun aNewPhotoSweepsOnlyThePhotosLeftBehindForAnHour() {
        directory.mkdirs()
        val stale = File(directory, "stale.jpg").apply { writeText("old"); setLastModified(1) }
        val recent = File(directory, "recent.jpg").apply { writeText("new") }

        ReceiptPhotos.create(application)

        assertTrue(!stale.exists())
        assertTrue(recent.exists())
    }

    @Test
    fun discardingAFileThatIsAlreadyGoneIsHarmless() {
        val uri = ReceiptPhotos.create(application)
        ReceiptPhotos.discard(application, uri)
        ReceiptPhotos.discard(application, uri)
    }
}
