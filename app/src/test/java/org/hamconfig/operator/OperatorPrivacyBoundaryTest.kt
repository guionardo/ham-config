package org.hamconfig.operator

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OperatorPrivacyBoundaryTest {
    private fun sourceRoot(): File = listOf(
        File("src/main/java/org/hamconfig"),
        File("app/src/main/java/org/hamconfig"),
    ).firstOrNull { it.isDirectory } ?: error("Could not locate main sources")

    @Test
    fun profileTypesStayOutOfExportRadioDiagnosticsAndJournalCode() {
        val root = sourceRoot()
        val outside = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.parentFile?.name != "operator" }
            .filter { it.name != "OperatorDialog.kt" && it.name != "HamConfigNavigation.kt" }
        val references = outside.filter { file ->
            val text = file.readText()
            "org.hamconfig.operator" in text ||
                Regex("\\bOperator(Profile|Draft|Snapshot|Form|ViewModel|Store)\\b").containsMatchIn(text)
        }.map { it.relativeTo(root).path }.toList()
        assertTrue("Unexpected operator references: $references", references.isEmpty())

        val operatorFiles = root.resolve("operator").walkTopDown()
            .filter { it.isFile && it.extension == "kt" } + root.resolve("ui/OperatorDialog.kt")
        val forbidden = listOf(
            "android.util.Log",
            "println(",
            "ChirpCsv",
            "RadioBackupStore",
            "DraftJournal",
            "DiagnosticUiState",
            "ACCESS_FINE_LOCATION",
            "INTERNET",
        )
        for (file in operatorFiles) {
            val text = file.readText()
            for (marker in forbidden) {
                assertFalse("${file.name} must not reference $marker", marker in text)
            }
        }
    }

    @Test
    fun profileUsesNoBackupStorageAndManifestKeepsExistingScope() {
        val root = sourceRoot()
        val dialog = root.resolve("ui/OperatorDialog.kt").readText()
        assertTrue(dialog.contains("noBackupFilesDir"))
        assertFalse(dialog.contains("filesDir"))
        assertFalse(dialog.contains("cacheDir"))
        assertFalse(dialog.contains("getExternalFilesDir"))

        val manifest = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
        ).first { it.isFile }.readText()
        val permissions = Regex("uses-permission[^>]*android:name=\"([^\"]+)\"")
            .findAll(manifest).map { it.groupValues[1] }.toSet()
        assertEquals(
            setOf(
                "android.permission.ACCESS_COARSE_LOCATION",
                "android.permission.ACCESS_FINE_LOCATION",
            ),
            permissions,
        )
        assertTrue(manifest.contains("android:allowBackup=\"true\""))
    }
}
