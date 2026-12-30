package org.hamconfig

import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

class OfflineManifestTest {
    @Test
    fun `manifest does not request network permissions`() {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
        )
        val manifest = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate AndroidManifest.xml")
        val text = manifest.readText()
        assertFalse(text.contains("android.permission.INTERNET"))
        assertFalse(text.contains("android.permission.ACCESS_NETWORK_STATE"))
        assertFalse(text.contains("android.permission.ACCESS_WIFI_STATE"))
    }
}
