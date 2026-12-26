// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.updater

import android.content.SharedPreferences
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class UpdaterTest {

    private class FakeSharedPreferences : SharedPreferences {
        private val map = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = HashMap(map)
        override fun getString(key: String?, defValue: String?): String? = (map[key] as? String) ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? {
            @Suppress("UNCHECKED_CAST")
            return (map[key] as? Set<String>)?.toMutableSet() ?: defValues
        }

        override fun getInt(key: String?, defValue: Int): Int = (map[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (map[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (map[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (map[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = values?.toSet()
            }

            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = null
            }

            override fun clear(): SharedPreferences.Editor = apply { clearAll = true }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) map.clear()
                for ((k, v) in pending) {
                    if (v == null) map.remove(k) else map[k] = v
                }
            }
        }

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }

    private fun repoFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        return File("..", relativePath)
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun semanticVersionComparisonMatrix() {
        assertTrue(SemanticVersion.isNewer("0.4.2", null, "0.4.1", 5L))
        assertFalse(SemanticVersion.isNewer("0.4.1", null, "0.4.1", 5L))
        assertFalse(SemanticVersion.isNewer("0.4.0", 99L, "0.4.1", 5L))
        assertTrue(SemanticVersion.isNewer("0.4.1", 6L, "0.4.1", 5L))
        assertFalse(SemanticVersion.isNewer("0.4.1", 5L, "0.4.1", 5L))

        val beta1 = SemanticVersion.parse("0.5.0-beta.1")!!
        val beta2 = SemanticVersion.parse("0.5.0-beta.2")!!
        val stable = SemanticVersion.parse("0.5.0")!!
        assertTrue(beta1 < beta2)
        assertTrue(beta2 < stable)
        assertTrue(SemanticVersion.isNewer("0.5.0", null, "0.5.0-beta.2", 10L))
        assertFalse(SemanticVersion.isNewer("0.5.0-beta.1", null, "0.5.0", 10L))
    }

    @Test
    fun releaseParserFiltersDraftsPrereleasesAndSelectsBestAbi() {
        val json = """
            [
              {
                "tag_name": "v0.4.4",
                "draft": true,
                "prerelease": false,
                "body": "Draft",
                "html_url": "https://github.com/Burhanverse/etched/releases/tag/v0.4.4",
                "assets": [
                  {
                    "name": "etched-0.4.4-arm64-v8a.apk",
                    "size": 1024,
                    "browser_download_url": "https://github.com/Burhanverse/etched/releases/download/v0.4.4/etched-0.4.4-arm64-v8a.apk"
                  }
                ]
              },
              {
                "tag_name": "v0.4.3-beta.1",
                "draft": false,
                "prerelease": true,
                "body": "## Beta\n- Test fix",
                "html_url": "https://github.com/Burhanverse/etched/releases/tag/v0.4.3-beta.1",
                "assets": [
                  {
                    "name": "etched-0.4.3-beta.1-arm64-v8a.apk",
                    "size": 2048,
                    "browser_download_url": "https://github.com/Burhanverse/etched/releases/download/v0.4.3-beta.1/etched-0.4.3-beta.1-arm64-v8a.apk"
                  }
                ]
              },
              {
                "tag_name": "v0.4.2",
                "draft": false,
                "prerelease": false,
                "body": "### What's changed\n- Faster tabs (#12) by @user\n- Fix crash abcdef1 https://github.com/Burhanverse/etched/pull/12",
                "html_url": "https://github.com/Burhanverse/etched/releases/tag/v0.4.2",
                "assets": [
                  {
                    "name": "etched-0.4.2-universal.apk",
                    "size": 4096,
                    "browser_download_url": "https://github.com/Burhanverse/etched/releases/download/v0.4.2/etched-0.4.2-universal.apk"
                  },
                  {
                    "name": "etched-0.4.2-arm64-v8a.apk",
                    "size": 2048,
                    "browser_download_url": "https://github.com/Burhanverse/etched/releases/download/v0.4.2/etched-0.4.2-arm64-v8a.apk"
                  },
                  {
                    "name": "SHA256SUMS",
                    "size": 128,
                    "browser_download_url": "https://github.com/Burhanverse/etched/releases/download/v0.4.2/SHA256SUMS"
                  }
                ]
              },
              {
                "tag_name": "v0.4.1",
                "draft": false,
                "prerelease": false,
                "assets": []
              }
            ]
        """.trimIndent()

        val stable = UpdateReleaseParser.parseLatestEligibleRelease(
            jsonBody = json,
            channel = UpdateChannel.STABLE,
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
        )
        assertNotNull(stable)
        assertEquals("0.4.2", stable!!.versionName)
        assertEquals("etched-0.4.2-arm64-v8a.apk", stable.apkFileName)
        assertNotNull(stable.sha256SumsUrl)

        val beta = UpdateReleaseParser.parseLatestEligibleRelease(
            jsonBody = json,
            channel = UpdateChannel.BETA,
            supportedAbis = listOf("arm64-v8a"),
        )
        assertNotNull(beta)
        assertEquals("0.4.3-beta.1", beta!!.versionName)
        assertNull(beta.sha256SumsUrl)

        val fallbackUniversal = UpdateReleaseParser.parseLatestEligibleRelease(
            jsonBody = json,
            channel = UpdateChannel.STABLE,
            supportedAbis = listOf("x86_64"),
        )
        assertEquals("etched-0.4.2-universal.apk", fallbackUniversal?.apkFileName)

        assertNull(UpdateReleaseParser.parseLatestEligibleRelease("{bad json", UpdateChannel.STABLE, listOf("arm64-v8a")))
    }

    @Test
    fun sha256SumsParsingAndNotesSanitizer() {
        val sums = """
            aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa  etched-0.4.2-universal.apk
            BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB *etched-0.4.2-arm64-v8a.apk
        """.trimIndent()
        assertEquals(
            "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
            UpdateReleaseParser.parseSha256Sums(sums, "etched-0.4.2-arm64-v8a.apk"),
        )
        assertNull(UpdateReleaseParser.parseSha256Sums(sums, "missing.apk"))

        val formatted = ReleaseNotesFormatter.format(
            "## Highlights\n- Faster startup (#42) by @someone [details](https://example.com) 12345678\n* Clean UI\nhttps://github.com/a/b",
        )
        assertTrue(formatted.contains("Highlights"))
        assertTrue(formatted.contains("Faster startup"))
        assertFalse(formatted.contains("https://"))
        assertFalse(formatted.contains("#42"))
    }

    @Test
    fun urlPolicyRejectsUntrustedHostsAndHttp() {
        assertTrue(UpdateUrlPolicy.isAllowedApiUrl(UpdaterConfig.RELEASES_API_URL))
        assertFalse(UpdateUrlPolicy.isAllowedApiUrl("http://api.github.com/repos/Burhanverse/etched/releases"))
        assertFalse(UpdateUrlPolicy.isAllowedApiUrl("https://evil.example.com/releases"))

        val validDownload = "https://github.com/Burhanverse/etched/releases/download/v0.4.2/etched-0.4.2-arm64-v8a.apk"
        assertTrue(UpdateUrlPolicy.isAllowedDownloadUrl(validDownload))
        assertFalse(UpdateUrlPolicy.isAllowedDownloadUrl("https://github.com/other/repo/releases/download/v0.4.2/a.apk"))
        assertFalse(UpdateUrlPolicy.isAllowedDownloadUrl("http://github.com/Burhanverse/etched/releases/download/v0.4.2/a.apk"))

        assertTrue(UpdateUrlPolicy.isAllowedRedirectTarget("https://objects.githubusercontent.com/github-production-release-asset/123"))
        assertTrue(UpdateUrlPolicy.isAllowedRedirectTarget("https://release-assets.githubusercontent.com/123"))
        assertFalse(UpdateUrlPolicy.isAllowedRedirectTarget("https://evil.example.com/123"))

        assertTrue(UpdateUrlPolicy.isValidApkSize(1024L))
        assertFalse(UpdateUrlPolicy.isValidApkSize(0L))
        assertFalse(UpdateUrlPolicy.isValidApkSize(UpdaterConfig.MAX_APK_BYTES + 1L))

        assertFalse(UpdateUrlPolicy.isAllowedDownloadUrl("https://user@github.com/Burhanverse/etched/releases/download/v0.4.2/a.apk"))
        assertFalse(UpdateUrlPolicy.isAllowedDownloadUrl("https://github.com/Burhanverse/etched/releases/download/v0.4.2/../../other/repo/a.apk"))
        assertFalse(UpdateUrlPolicy.isAllowedDownloadUrl("https://github.com/Burhanverse/etched/releases/download/v0.4.2/%2e%2e/a.apk"))
        assertFalse(UpdateUrlPolicy.isAllowedRedirectTarget("https://objects.githubusercontent.com:8443/123"))
        assertFalse(UpdateUrlPolicy.isAllowedHtmlUrl("https://github.com/Burhanverse/etched/../../evil"))
    }

    @Test
    fun schedulerRespectsIntervalMeteredBackoffAndFlavorGate() {
        val now = 1_000_000_000L
        assertFalse(UpdateScheduler.shouldAutoCheck(false, true, true, false, 0L, 0L, now))
        assertFalse(UpdateScheduler.shouldAutoCheck(true, false, true, false, 0L, 0L, now))
        assertFalse(UpdateScheduler.shouldAutoCheck(true, true, false, true, 0L, 0L, now))
        assertFalse(UpdateScheduler.shouldAutoCheck(true, true, true, false, 0L, now + 60_000L, now))
        assertFalse(UpdateScheduler.shouldAutoCheck(true, true, true, false, now - 1000L, 0L, now))
        assertTrue(UpdateScheduler.shouldAutoCheck(true, true, false, false, now - UpdaterConfig.CHECK_INTERVAL_MS - 1L, 0L, now))

        assertFalse(UpdateScheduler.shouldShowBanner("0.4.2", "0.4.2", null, 0L, now, uiBlocked = false))
        assertFalse(UpdateScheduler.shouldShowBanner("0.4.2", null, "0.4.2", now - 1000L, now, uiBlocked = false))
        assertFalse(UpdateScheduler.shouldShowBanner("0.4.2", null, null, 0L, now, uiBlocked = true))
        assertTrue(UpdateScheduler.shouldShowBanner("0.4.2", "0.4.1", "0.4.1", now - 1000L, now, uiBlocked = false))
    }

    @Test
    fun gitHubCheckerHandlesEtag304AndRateLimitBackoff() {
        val mode = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        try {
            val port = server.address.port
            val baseUrl = "http://127.0.0.1:$port"
            val json = """
                [
                  {
                    "tag_name": "v0.4.2",
                    "draft": false,
                    "prerelease": false,
                    "body": "## Fix\n- Smooth scrolling",
                    "html_url": "https://github.com/Burhanverse/etched/releases/tag/v0.4.2",
                    "assets": [
                      {
                        "name": "etched-0.4.2-arm64-v8a.apk",
                        "size": 100,
                        "browser_download_url": "$baseUrl/downloads/etched-0.4.2-arm64-v8a.apk"
                      }
                    ]
                  }
                ]
            """.trimIndent().toByteArray()

            server.createContext("/repos/Burhanverse/etched/releases") { exchange ->
                when (mode.get()) {
                    0 -> {
                        val inm = exchange.requestHeaders.getFirst("If-None-Match")
                        if (inm == "\"etag-1\"") {
                            exchange.sendResponseHeaders(304, -1)
                        } else {
                            exchange.responseHeaders.add("ETag", "\"etag-1\"")
                            exchange.sendResponseHeaders(200, json.size.toLong())
                            exchange.responseBody.use { it.write(json) }
                        }
                    }
                    1 -> {
                        exchange.responseHeaders.add("Retry-After", "120")
                        exchange.sendResponseHeaders(429, -1)
                    }
                }
                exchange.close()
            }
            server.start()

            val cache = UpdateCacheStore(FakeSharedPreferences())
            val checker = GitHubUpdateChecker(
                cache = cache,
                installedVersionName = "0.4.1",
                installedVersionCode = 5L,
                supportedAbis = listOf("arm64-v8a"),
                debugMockBaseUrlProvider = { baseUrl },
            )

            val first = checker.check(UpdateChannel.STABLE, manual = true)
            assertTrue(first is CheckOutcome.UpdateFound)
            assertEquals("\"etag-1\"", cache.etag)

            val second = checker.check(UpdateChannel.STABLE, manual = true)
            assertTrue(second is CheckOutcome.UpdateFound)
            assertEquals("0.4.2", (second as CheckOutcome.UpdateFound).release.versionName)

            mode.set(1)
            cache.etag = null
            val rateLimited = checker.check(UpdateChannel.STABLE, manual = true)
            assertTrue(rateLimited is CheckOutcome.RateLimited)
            assertTrue(cache.backoffUntilMs > System.currentTimeMillis())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun downloaderSupportsResumeAndCancel() {
        val payload = ByteArray(16_384) { (it % 251).toByte() }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val tmpCache = kotlin.io.path.createTempDirectory("etched_dl_test").toFile()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            server.createContext("/downloads/etched-0.4.2-arm64-v8a.apk") { exchange ->
                val range = exchange.requestHeaders.getFirst("Range")
                if (range != null && range.startsWith("bytes=")) {
                    val start = range.removePrefix("bytes=").substringBefore("-").toInt()
                    val slice = payload.copyOfRange(start, payload.size)
                    exchange.responseHeaders.add("Content-Range", "bytes $start-${payload.size - 1}/${payload.size}")
                    exchange.sendResponseHeaders(206, slice.size.toLong())
                    exchange.responseBody.use { it.write(slice) }
                } else {
                    exchange.sendResponseHeaders(200, payload.size.toLong())
                    exchange.responseBody.use { it.write(payload) }
                }
                exchange.close()
            }
            server.start()

            val release = UpdateRelease(
                tagName = "v0.4.2",
                versionName = "0.4.2",
                versionCode = 6L,
                isPrerelease = false,
                publishedAt = "",
                releaseNotes = "",
                htmlUrl = "https://github.com/Burhanverse/etched/releases/tag/v0.4.2",
                apkUrl = "$baseUrl/downloads/etched-0.4.2-arm64-v8a.apk",
                apkFileName = "etched-0.4.2-arm64-v8a.apk",
                apkSizeBytes = payload.size.toLong(),
                sha256SumsUrl = null,
            )
            val downloader = UpdateDownloader(
                cacheDir = tmpCache,
                userAgent = "Etched/0.4.1",
                debugMockBaseUrlProvider = { baseUrl },
            )
            val target = downloader.targetFileFor(release)
            target.parentFile?.mkdirs()
            target.writeBytes(payload.copyOfRange(0, 4096))

            val outcome = downloader.download(release, AtomicBoolean(false)) { _, _ -> }
            assertTrue(outcome is DownloadOutcome.Completed)
            assertEquals(sha256Hex(payload), sha256Hex((outcome as DownloadOutcome.Completed).file.readBytes()))

            target.delete()
            val cancelled = downloader.download(release, AtomicBoolean(true)) { _, _ -> }
            assertTrue(cancelled is DownloadOutcome.Cancelled)
            assertFalse(target.exists())
        } finally {
            server.stop(0)
            tmpCache.deleteRecursively()
        }
    }

    @Test
    fun apkVerifierChecksHashPackageCertVersionCodeAndMinSdk() {
        val dir = kotlin.io.path.createTempDirectory("etched_verify_test").toFile()
        try {
            val bytes = "fake-apk-bytes".toByteArray()
            val expectedSize = bytes.size.toLong()
            val goodSha = sha256Hex(bytes)
            val installed = ApkPackageMetadata("com.etched.browser", 5L, 31, setOf("cert-a"))

            fun makeInspector(archive: ApkPackageMetadata?) = object : ApkInspector {
                override fun inspectArchive(apkFile: File): ApkPackageMetadata? = archive
                override fun installedAppMetadata(): ApkPackageMetadata = installed
            }

            fun tempApk(): File = File(dir, "update.apk").apply { writeBytes(bytes) }

            val okFile = tempApk()
            val ok = ApkVerifier(makeInspector(ApkPackageMetadata("com.etched.browser", 6L, 31, setOf("cert-a"))), deviceSdkInt = 34)
                .verify(okFile, goodSha, expectedSize)
            assertTrue(ok is ApkVerifyResult.Valid)
            assertTrue(okFile.exists())

            val noShaFile = tempApk()
            val noShaOk = ApkVerifier(makeInspector(ApkPackageMetadata("com.etched.browser", 6L, 31, setOf("cert-a"))), deviceSdkInt = 34)
                .verify(noShaFile, null, expectedSize)
            assertTrue(noShaOk is ApkVerifyResult.Valid)

            val badShaFile = tempApk()
            val badSha = ApkVerifier(makeInspector(ApkPackageMetadata("com.etched.browser", 6L, 31, setOf("cert-a"))), deviceSdkInt = 34)
                .verify(badShaFile, "0".repeat(64), expectedSize)
            assertTrue(badSha is ApkVerifyResult.Invalid)
            assertFalse(badShaFile.exists())

            val badPkgFile = tempApk()
            val badPkg = ApkVerifier(makeInspector(ApkPackageMetadata("com.evil.browser", 6L, 31, setOf("cert-a"))), deviceSdkInt = 34)
                .verify(badPkgFile, goodSha, expectedSize)
            assertTrue(badPkg is ApkVerifyResult.Invalid)
            assertFalse(badPkgFile.exists())

            val badCertFile = tempApk()
            val badCert = ApkVerifier(makeInspector(ApkPackageMetadata("com.etched.browser", 6L, 31, setOf("cert-b"))), deviceSdkInt = 34)
                .verify(badCertFile, goodSha, expectedSize)
            assertTrue(badCert is ApkVerifyResult.Invalid)
            assertFalse(badCertFile.exists())

            val downgradeFile = tempApk()
            val downgrade = ApkVerifier(makeInspector(ApkPackageMetadata("com.etched.browser", 5L, 31, setOf("cert-a"))), deviceSdkInt = 34)
                .verify(downgradeFile, goodSha, expectedSize)
            assertTrue(downgrade is ApkVerifyResult.Invalid)
            assertFalse(downgradeFile.exists())

            val highMinSdkFile = tempApk()
            val highMinSdk = ApkVerifier(makeInspector(ApkPackageMetadata("com.etched.browser", 6L, 35, setOf("cert-a"))), deviceSdkInt = 34)
                .verify(highMinSdkFile, goodSha, expectedSize)
            assertTrue(highMinSdk is ApkVerifyResult.Invalid)
            assertFalse(highMinSdkFile.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun apkVerifierAcceptsV2V3SigningInfoAndReleaseConfigUsesV2V3Only() {
        val certBytes = "etched-release-cert".toByteArray()
        val otherCertBytes = "other-cert".toByteArray()
        val expectedHex = sha256Hex(certBytes)

        val singleSignerHistory = AndroidApkInspector.extractSigningCertSha256(
            hasMultipleSigners = false,
            apkContentsSigners = listOf(certBytes),
            signingCertificateHistory = listOf(certBytes),
        )
        assertEquals(setOf(expectedHex), singleSignerHistory)

        val singleSignerFallback = AndroidApkInspector.extractSigningCertSha256(
            hasMultipleSigners = false,
            apkContentsSigners = listOf(certBytes),
            signingCertificateHistory = emptyList(),
        )
        assertEquals(setOf(expectedHex), singleSignerFallback)

        val multiSigner = AndroidApkInspector.extractSigningCertSha256(
            hasMultipleSigners = true,
            apkContentsSigners = listOf(certBytes, otherCertBytes),
            signingCertificateHistory = listOf(certBytes),
        )
        assertEquals(setOf(expectedHex, sha256Hex(otherCertBytes)), multiSigner)

        val dir = kotlin.io.path.createTempDirectory("etched_v2v3_test").toFile()
        try {
            val apkBytes = "v2-v3-apk-bytes".toByteArray()
            val apkFile = File(dir, "release.apk").apply { writeBytes(apkBytes) }
            val inspector = object : ApkInspector {
                override fun inspectArchive(apkFile: File) =
                    ApkPackageMetadata("com.etched.browser", 10L, 31, singleSignerHistory)

                override fun installedAppMetadata() =
                    ApkPackageMetadata("com.etched.browser", 9L, 31, singleSignerFallback)
            }
            val result = ApkVerifier(inspector, deviceSdkInt = 34)
                .verify(apkFile, sha256Hex(apkBytes), apkBytes.size.toLong())
            assertTrue(result is ApkVerifyResult.Valid)
        } finally {
            dir.deleteRecursively()
        }

        val appGradle = repoFile("app/build.gradle.kts").readText()
        assertTrue(appGradle.contains("enableV1Signing = false"))
        assertTrue(appGradle.contains("enableV2Signing = true"))
        assertTrue(appGradle.contains("enableV3Signing = true"))

        val verifierSource = repoFile("browser/src/main/kotlin/com/etched/browser/browser/updater/ApkVerifier.kt").readText()
        assertTrue(verifierSource.contains("PackageManager.GET_SIGNING_CERTIFICATES"))
        assertTrue(verifierSource.contains("info.signingInfo"))
        assertFalse(verifierSource.contains("GET_SIGNATURES"))
    }

    @Test
    fun releaseBuildHasNoDebugOverrideOrCleartextTraffic() {
        val manifest = repoFile("app/src/main/AndroidManifest.xml").readText()
        assertFalse(manifest.contains("usesCleartextTraffic=\"true\""))
        assertTrue(repoFile("app/src/debug/kotlin/com/etched/browser/updater/UpdaterDebugHook.kt").isFile)
        assertFalse(repoFile("app/src/main/kotlin/com/etched/browser/updater/UpdaterDebugHook.kt").exists())
        assertFalse(repoFile("app/src/release/kotlin/com/etched/browser/updater/UpdaterDebugHook.kt").exists())
    }

    @Test
    fun updaterIsDisabledForNonProductionApplicationIds() {
        assertTrue(UpdaterConfig.isUpdaterAllowedForApplicationId(true, "com.etched.browser"))
        assertFalse(UpdaterConfig.isUpdaterAllowedForApplicationId(true, "com.etched.browser.dev"))
        assertFalse(UpdaterConfig.isUpdaterAllowedForApplicationId(false, "com.etched.browser"))
        assertFalse(UpdaterConfig.isUpdaterAllowedForApplicationId(true, "com.etched.browser.other"))
    }

    @Test
    fun launchCheckFlightPolicyRecoversEarlyBackgroundAndCoalescesManualCheck() {
        assertTrue(
            LaunchCheckFlightPolicy.shouldResetIdleScheduleOnBackground(
                isChangingConfigurations = false,
                firstFrameIdleCompleted = false,
            ),
        )
        assertFalse(
            LaunchCheckFlightPolicy.shouldResetIdleScheduleOnBackground(
                isChangingConfigurations = true,
                firstFrameIdleCompleted = false,
            ),
        )
        assertFalse(
            LaunchCheckFlightPolicy.shouldResetIdleScheduleOnBackground(
                isChangingConfigurations = false,
                firstFrameIdleCompleted = true,
            ),
        )
        assertTrue(
            LaunchCheckFlightPolicy.shouldRunIdleOnForeground(
                updaterEnabled = true,
                firstFrameIdleCompleted = false,
            ),
        )
        assertFalse(
            LaunchCheckFlightPolicy.shouldRunIdleOnForeground(
                updaterEnabled = false,
                firstFrameIdleCompleted = false,
            ),
        )
        assertFalse(
            LaunchCheckFlightPolicy.shouldRunIdleOnForeground(
                updaterEnabled = true,
                firstFrameIdleCompleted = true,
            ),
        )
        assertTrue(LaunchCheckFlightPolicy.resolveEffectiveManual(manual = false, coalescedManual = true))
        assertTrue(LaunchCheckFlightPolicy.resolveEffectiveManual(manual = true, coalescedManual = false))
        assertFalse(LaunchCheckFlightPolicy.resolveEffectiveManual(manual = false, coalescedManual = false))
    }
}
