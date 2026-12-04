package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.util.DownloadHelper
import com.example.util.ShareAndInstallHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Younis Mobile", appName)
    }

    @Test
    fun `social and external uris are detected accurately`() {
        assertTrue(ShareAndInstallHelper.isSocialOrExternalUri("https://wa.me/923001234567"))
        assertTrue(ShareAndInstallHelper.isSocialOrExternalUri("whatsapp://send?text=hello"))
        assertTrue(ShareAndInstallHelper.isSocialOrExternalUri("https://www.facebook.com/younismobile"))
        assertTrue(ShareAndInstallHelper.isSocialOrExternalUri("tel:+923001234567"))
        assertFalse(ShareAndInstallHelper.isSocialOrExternalUri(ShareAndInstallHelper.PORTAL_HOME_URL))
    }

    @Test
    fun `byte formatting produces readable sizes`() {
        assertEquals("0 B", DownloadHelper.formatBytes(0))
        assertEquals("512.0 KB", DownloadHelper.formatBytes(512 * 1024L))
        assertEquals("2.50 MB", DownloadHelper.formatBytes((2.5 * 1024 * 1024).toLong()))
    }
}
