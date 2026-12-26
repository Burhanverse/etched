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
        val taskAffinityCount = Regex("""android:taskAffinity\s*=\s*""""").findAll(manifest).count()
        assertTrue("Expected MainActivity, WebAppActivity, and ShareActivity to clear taskAffinity, found $taskAffinityCount", taskAffinityCount >= 3)
        assertTrue(manifest.contains("""android.permission.CREDENTIAL_MANAGER_SET_ORIGIN"""))
        assertTrue(manifest.contains("""android.permission.CREDENTIAL_MANAGER_QUERY_CANDIDATE_CREDENTIALS"""))
        assertFalse(manifest.contains("REQUEST_INSTALL_PACKAGES"))

        assertTrue(File(root, "app/src/main/res/xml/data_extraction_rules.xml").exists())
        assertTrue(File(root, "app/src/main/res/xml/backup_rules.xml").exists())
        assertFalse(manifest.contains("hasFragileUserData"))
        val updaterManifest = File(root, "app/src/updater/AndroidManifest.xml").readText()
        assertTrue(updaterManifest.contains("REQUEST_INSTALL_PACKAGES"))
    }

    @Test
    fun `backup and device-transfer rules exclude all app data domains`() {
        val root = repoRoot()
        val domains = listOf("root", "file", "database", "sharedpref", "external")
        val extraction = File(root, "app/src/main/res/xml/data_extraction_rules.xml").readText()
        val cloudBlock = extraction.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")
        val transferBlock = extraction.substringAfter("<device-transfer>").substringBefore("</device-transfer>")
        val fullBackup = File(root, "app/src/main/res/xml/backup_rules.xml").readText()
        for (domain in domains) {
            val rule = """<exclude domain="$domain" path="." />"""
            assertTrue("cloud-backup must exclude $domain", cloudBlock.contains(rule))
            assertTrue("device-transfer must exclude $domain", transferBlock.contains(rule))
            assertTrue("full-backup-content must exclude $domain", fullBackup.contains(rule))
        }
    }

    @Test
    fun `debug suffix, label, and placeholder actions are configured without altering release`() {
        val root = repoRoot()
        val gradle = File(root, "app/build.gradle.kts").readText()
        assertTrue(gradle.contains("""applicationId = "com.etched.browser""""))
        assertTrue(gradle.contains("""applicationIdSuffix = ".dev""""))
        assertFalse(gradle.contains("""sourceSets.getByName("debug").manifest.srcFile("src/updater/AndroidManifest.xml")"""))

        val mainStrings = File(root, "app/src/main/res/values/strings.xml").readText()
        val debugStrings = File(root, "app/src/debug/res/values/strings.xml").readText()
        assertTrue(mainStrings.contains("<string name=\"app_name\">Etched</string>"))
        assertTrue(debugStrings.contains("<string name=\"app_name\">Etched Dev</string>"))

        val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("""android:label="@string/app_name""""))
        assertTrue(manifest.contains("""${'$'}{applicationId}.download.PAUSE"""))
        assertTrue(manifest.contains("""${'$'}{applicationId}.download.RESUME"""))
        assertTrue(manifest.contains("""${'$'}{applicationId}.download.CANCEL"""))
        assertFalse(manifest.contains("com.etched.browser.download."))

        val releaseMerged = File(root, "app/build/intermediates/merged_manifest/release/processReleaseManifest/AndroidManifest.xml")
        if (releaseMerged.isFile) {
            val text = releaseMerged.readText()
            assertTrue(text.contains("""package="com.etched.browser""""))
            assertFalse(text.contains("com.etched.browser.dev"))
        }

        val debugMerged = File(root, "app/build/intermediates/merged_manifest/debug/processDebugManifest/AndroidManifest.xml")
        if (debugMerged.isFile) {
            val text = debugMerged.readText()
            assertTrue(text.contains("""package="com.etched.browser.dev""""))
            assertTrue(text.contains("""android:authorities="com.etched.browser.dev.clipboard""""))
            assertTrue(text.contains("""android:authorities="com.etched.browser.dev.androidx-startup""""))
            assertFalse(text.contains("REQUEST_INSTALL_PACKAGES"))
        }
    }

    @Test
    fun `production sources do not hardcode applicationId literals`() {
        val root = repoRoot()
        val literalRegex = Regex(""""[^"]*com\.etched\.browser[^"]*"""")
        val violations = mutableListOf<String>()
        for (mod in listOf("app", "browser", "core-ui", "engine-api", "engine-gecko")) {
            val srcMain = File(root, "$mod/src/main")
            if (!srcMain.isDirectory) continue
            srcMain.walkTopDown()
                .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
                .forEach { file ->
                    val rel = file.relativeTo(root).path.replace('\\', '/')
                    file.readLines().forEachIndexed { idx, line ->
                        if (literalRegex.containsMatchIn(line)) {
                            val allowed = line.contains("""Class.forName("com.etched.browser.""") ||
                                line.contains("""const val PRODUCTION_APPLICATION_ID = "com.etched.browser"""") ||
                                line.contains("""android:name="com.etched.browser.""") ||
                                line.contains("\${com.etched.browser.")
                            if (!allowed) {
                                violations += "$rel:${idx + 1} ${line.trim()}"
                            }
                        }
                    }
                }
        }
        assertTrue(violations.joinToString("\n"), violations.isEmpty())
    }
}
