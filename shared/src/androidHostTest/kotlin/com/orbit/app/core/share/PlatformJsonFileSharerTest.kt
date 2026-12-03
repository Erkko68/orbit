package com.orbit.app.core.share

import android.content.Intent
import android.net.Uri
import com.orbit.app.core.designsystem.ComposeTest
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.resetMain
import kotlin.test.BeforeTest
import kotlin.test.AfterTest
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implements
import org.robolectric.annotation.Implementation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@Config(shadows = [HostFileProviderPaths::class])
class PlatformJsonFileSharerTest : ComposeTest() {
    @BeforeTest
    fun setup() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun teardown() = Dispatchers.resetMain()

    @Test
    @Suppress("DEPRECATION")
    fun sharesReadableUtf8JsonWithTemporaryPermissionAndUniqueNames() {
        val application = RuntimeEnvironment.getApplication()
        val sharer = PlatformJsonFileSharer(application)
        val contents = "{\"title\":\"caffè ☕\"}"
        val directory = File(application.cacheDir, "personal-exports").apply { mkdirs() }
        val stale = File(directory, "old.json").apply { writeText("old"); setLastModified(1) }
        fun share(): Uri {
            runBlocking { sharer.share(contents) }
            val chooser = assertNotNull(shadowOf(application).nextStartedActivity)
            assertEquals(Intent.ACTION_CHOOSER, chooser.action)
            assertTrue(chooser.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
            val send = assertNotNull(chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
            assertEquals("application/json", send.type)
            assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            val uri = assertNotNull(send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            assertEquals(uri, send.clipData?.getItemAt(0)?.uri)
            assertEquals("content", uri.scheme)
            assertTrue(uri.lastPathSegment!!.endsWith(".json"))
            val actual =
                application.contentResolver.openInputStream(uri)!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
            assertEquals(contents, actual)
            return uri
        }

        val first = share()
        assertNotEquals(first, share())
        assertTrue(application.contentResolver.openInputStream(first)!!.use { it.read() } >= 0)
        assertTrue(!stale.exists())
    }
}

/** FileProvider assumes Android's '/' separator. Use the host separator for that one check on Windows;
 * the real manifest, root resolution, URI generation and file reading are still exercised. */
@Implements(className = "androidx.core.content.FileProvider\$SimplePathStrategy", isInAndroidSdk = false)
class HostFileProviderPaths {
    @Implementation
    fun belongsToRoot(filePath: String, rootPath: String): Boolean =
        filePath.replace('\\', '/').startsWith(rootPath.replace('\\', '/').trimEnd('/') + '/')
}
