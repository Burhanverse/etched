// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ManifestHardeningTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(5) {
            if (File(dir, "settings.gradle.kts").exists()) return dir
            dir = dir.parentFile ?: return@repeat
        }
        return File(System.getProperty("user.dir") ?: ".")
    }

    @Test
    fun `base manifest enforces backup exclusion, no cleartext, taskAffinity, and gates install permission`() {
        val root = repoRoot()
        val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("""android:allowBackup="false""""))
        assertTrue(manifest.contains("""android:dataExtractionRules="@xml/data_extraction_rules""""))
        assertTrue(manifest.contains("""android:fullBackupContent="@xml/backup_rules""""))
        assertTrue(manifest.contains("""android:usesCleartextTraffic="false""""))
        assertTrue(manifest.contains("""android:taskAffinity="""""))
        assertFalse(manifest.contains("REQUEST_INSTALL_PACKAGES"))

        assertTrue(File(root, "app/src/main/res/xml/data_extraction_rules.xml").exists())
        assertTrue(File(root, "app/src/main/res/xml/backup_rules.xml").exists())
        val updaterManifest = File(root, "app/src/updater/AndroidManifest.xml").readText()
        assertTrue(updaterManifest.contains("REQUEST_INSTALL_PACKAGES"))
    }
}
