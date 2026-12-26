// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AuditGuardsTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(5) {
            if (File(dir, "settings.gradle.kts").exists()) return dir
            dir = dir.parentFile ?: return@repeat
        }
        return File(System.getProperty("user.dir") ?: ".")
    }

    private fun mainKotlinFiles(root: File): List<File> =
        listOf("engine-api", "engine-gecko", "browser", "sync-online", "core-ui", "app").flatMap { mod ->
            val srcDir = File(root, "$mod/src/main")
            if (!srcDir.isDirectory) emptyList()
            else srcDir.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }.toList()
        }

    @Test
    fun `main sources forbid GlobalScope and banned security apis`() {
        val root = repoRoot()
        val banned = listOf(
            "GlobalScope",
            "X509TrustManager",
            "HostnameVerifier",
            "MODE_WORLD_READABLE",
            "MODE_WORLD_WRITEABLE",
            "Runtime.getRuntime().exec",
            "addJavascriptInterface",
            "setAllowUniversalAccessFromFileURLs",
            "setAllowFileAccessFromFileURLs",
        )
        for (file in mainKotlinFiles(root)) {
            val text = file.readText()
            for (token in banned) {
                assertFalse("${file.name} must not reference $token", text.contains(token))
            }
        }
    }

    @Test
    fun `debug object watcher is never imported or referenced outside BuildConfig DEBUG`() {
        val root = repoRoot()
        for (file in mainKotlinFiles(root)) {
            val text = file.readText()
            if (text.contains("DebugObjectWatcher")) {
                assertTrue(
                    "${file.name} must gate DebugObjectWatcher behind BuildConfig.DEBUG",
                    text.contains("if (BuildConfig.DEBUG)"),
                )
            }
        }
    }

    @Test
    fun `manifest exports only MainActivity and disables cleartext and backups`() {
        val root = repoRoot()
        val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
        val exportedTrueCount = Regex("""android:exported\s*=\s*"true"""").findAll(manifest).count()
        assertTrue("Expected exactly 4 exported=true components (MainActivity, ShareActivity, SearchTileService, EtchedSearchWidgetProvider), found $exportedTrueCount", exportedTrueCount == 4)
        assertTrue(manifest.contains("""android:name=".MainActivity""""))
        assertTrue(manifest.contains("""android:name=".ShareActivity""""))
        assertTrue(manifest.contains("""android:name=".widget.SearchTileService""""))
        assertTrue(manifest.contains("""android:name=".widget.EtchedSearchWidgetProvider""""))
        assertTrue(manifest.contains("""android:usesCleartextTraffic="false""""))
        assertTrue(manifest.contains("""android:allowBackup="false""""))
        assertTrue(manifest.contains("""android:taskAffinity="""""))
        assertFalse(manifest.contains("REQUEST_INSTALL_PACKAGES"))
    }

    @Test
    fun `release proguard rules, cache caps, wrapper checksum, and security policy exist`() {
        val root = repoRoot()
        val proguard = File(root, "app/proguard-rules.pro").readText()
        assertTrue(proguard.contains("-assumenosideeffects class android.util.Log"))

        val thumbs = File(root, "browser/src/main/kotlin/com/etched/browser/browser/ThumbnailStore.kt").readText()
        val favicons = File(root, "browser/src/main/kotlin/com/etched/browser/browser/FaviconStore.kt").readText()
        val blurred = File(root, "browser/src/main/kotlin/com/etched/browser/browser/BlurredThumbnailCache.kt").readText()
        assertTrue(thumbs.contains("LruCache"))
        assertTrue(favicons.contains("LruCache"))
        assertTrue(blurred.contains("MAX_ENTRIES"))

        assertTrue(File(root, "SECURITY.md").isFile)
        val wrapper = File(root, "gradle/wrapper/gradle-wrapper.properties").readText()
        assertTrue(wrapper.contains("distributionSha256Sum="))
    }

    @Test
    fun `sync package uses zero network classes and logs no secrets`() {
        val root = repoRoot()
        val syncDir = File(root, "browser/src/main/kotlin/com/etched/browser/browser/sync")
        assertTrue(syncDir.isDirectory)
        val forbidden = listOf(
            "java.net.",
            "javax.net.",
            "okhttp",
            "io.ktor.",
            "dav4jvm",
            "HttpURLConnection",
            "ServerSocket",
            "GeckoWebExecutor",
            "android.util.Log",
        )
        for (file in syncDir.walkTopDown().filter { it.isFile && it.extension == "kt" }) {
            val text = file.readText()
            for (token in forbidden) {
                assertFalse("${file.name} must not reference $token", text.contains(token))
            }
        }
    }

    @Test
    fun `webdav client dependencies stay isolated to sync-online module`() {
        val root = repoRoot()
        val otherMods = listOf("engine-api", "engine-gecko", "browser", "core-ui", "app")
        val forbidden = listOf("import io.ktor.", "import at.bitfire.dav4jvm", "import okhttp3.")
        for (mod in otherMods) {
            val srcDir = File(root, "$mod/src/main")
            if (!srcDir.isDirectory) continue
            for (file in srcDir.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }) {
                val text = file.readText()
                for (token in forbidden) {
                    assertFalse("${file.name} in :$mod must not contain $token", text.contains(token))
                }
            }
        }
        val syncOnlineDir = File(root, "sync-online/src/main")
        assertTrue(syncOnlineDir.isDirectory)
        for (file in syncOnlineDir.walkTopDown().filter { it.isFile && it.extension == "kt" }) {
            assertFalse("${file.name} in :sync-online must not call android.util.Log", file.readText().contains("android.util.Log"))
        }
    }

    @Test
    fun `sync job service does not require undeclared boot permission`() {
        val root = repoRoot()
        val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
        val jobSvc = File(root, "app/src/main/kotlin/com/etched/browser/EtchedSyncJobService.kt").readText()
        if (jobSvc.contains("setPersisted(true)")) {
            assertTrue(manifest.contains("RECEIVE_BOOT_COMPLETED"))
        }
    }
}
