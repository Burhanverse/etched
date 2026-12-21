// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.updater

import android.content.SharedPreferences
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

class LaunchUpdateCoordinatorTest {

    private class FakeSharedPreferences : SharedPreferences {
        private val map = LinkedHashMap<String, Any?>()
        override fun getAll(): MutableMap<String, *> = HashMap(map)
        override fun getString(key: String?, defValue: String?): String? = (map[key] as? String) ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = (map[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (map[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (map[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (map[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { map.clear() }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                for ((k, v) in pending) {
                    if (v == null) map.remove(k) else map[k] = v
                }
            }
        }
    }

    private fun baseUiContext(
        updaterEnabled: Boolean = true,
        notifyOnLaunch: Boolean = true,
        onboardingCompleted: Boolean = true,
        isFirstLaunchAfterFreshInstall: Boolean = false,
        releaseVersion: String? = "0.6.0",
        skippedVersion: String? = null,
        shownThisLaunch: Boolean = false,
        dismissedThisSession: Boolean = false,
        isFullscreenVideo: Boolean = false,
        isInPipMode: Boolean = false,
        imeVisible: Boolean = false,
        isTabOverviewActive: Boolean = false,
        hasBlockingOverlay: Boolean = false,
        hasActiveOtherToast: Boolean = false,
    ) = LaunchUpdateUiContext(
        updaterEnabled = updaterEnabled,
        notifyOnLaunch = notifyOnLaunch,
        onboardingCompleted = onboardingCompleted,
        isFirstLaunchAfterFreshInstall = isFirstLaunchAfterFreshInstall,
        releaseVersion = releaseVersion,
        skippedVersion = skippedVersion,
        shownThisLaunch = shownThisLaunch,
        dismissedThisSession = dismissedThisSession,
        isFullscreenVideo = isFullscreenVideo,
        isInPipMode = isInPipMode,
        imeVisible = imeVisible,
        isTabOverviewActive = isTabOverviewActive,
        hasBlockingOverlay = hasBlockingOverlay,
        hasActiveOtherToast = hasActiveOtherToast,
    )

    @Test
    fun `scheduling enforces cold launch, 1h cache reuse, 30m foreground recheck, and rotation immunity`() {
        var now = 10_000_000L
        val coord = LaunchUpdateCoordinator(clockMs = { now })

        // Cold launch with no recent check -> network fetch
        assertEquals(
            LaunchCheckDecision.FETCH_NETWORK,
            coord.evaluateLaunchCheck(
                updaterEnabled = true,
                notifyOnLaunch = true,
                autoCheckEnabled = true,
                onboardingCompleted = true,
                isFirstLaunchAfterFreshInstall = false,
                allowMetered = false,
                isMeteredNetwork = false,
                lastCheckedAtMs = 0L,
                backoffUntilMs = 0L,
                hasCachedJson = false,
            ),
        )
        coord.markCheckStarted()

        // Same session -> skipped
        assertEquals(
            LaunchCheckDecision.SKIP,
            coord.evaluateLaunchCheck(
                updaterEnabled = true,
                notifyOnLaunch = true,
                autoCheckEnabled = true,
                onboardingCompleted = true,
                isFirstLaunchAfterFreshInstall = false,
                allowMetered = false,
                isMeteredNetwork = false,
                lastCheckedAtMs = 0L,
                backoffUntilMs = 0L,
                hasCachedJson = false,
            ),
        )

        // Rotation (isChangingConfigurations = true) does not reset or retrigger
        coord.onAppBackgrounded(isChangingConfigurations = true, nowMs = now)
        now += 40 * 60 * 1000L
        assertFalse(coord.shouldRecheckOnForeground(nowMs = now))

        // Real background < 30 min -> no recheck
        coord.onAppBackgrounded(isChangingConfigurations = false, nowMs = now)
        now += 15 * 60 * 1000L
        assertFalse(coord.shouldRecheckOnForeground(nowMs = now))

        // Real background >= 30 min -> recheck allowed; < 1h cache reuses cache
        coord.onAppBackgrounded(isChangingConfigurations = false, nowMs = now)
        val lastCheck = now - 5 * 60 * 1000L
        now += 31 * 60 * 1000L
        assertTrue(coord.shouldRecheckOnForeground(nowMs = now))
        assertEquals(
            LaunchCheckDecision.USE_CACHE,
            coord.evaluateLaunchCheck(
                updaterEnabled = true,
                notifyOnLaunch = true,
                autoCheckEnabled = true,
                onboardingCompleted = true,
                isFirstLaunchAfterFreshInstall = false,
                allowMetered = false,
                isMeteredNetwork = false,
                lastCheckedAtMs = lastCheck,
                backoffUntilMs = 0L,
                hasCachedJson = true,
            ),
        )

        // Cache >= 1h old -> network fetch
        val staleCheck = now - 61 * 60 * 1000L
        assertEquals(
            LaunchCheckDecision.FETCH_NETWORK,
            coord.evaluateLaunchCheck(
                updaterEnabled = true,
                notifyOnLaunch = true,
                autoCheckEnabled = true,
                onboardingCompleted = true,
                isFirstLaunchAfterFreshInstall = false,
                allowMetered = false,
                isMeteredNetwork = false,
                lastCheckedAtMs = staleCheck,
                backoffUntilMs = 0L,
                hasCachedJson = true,
            ),
        )
    }

    @Test
    fun `scheduling respects settings, updater flavor flag, metered network, and session failure backoff`() {
        val now = 50_000_000L
        val coord = LaunchUpdateCoordinator(clockMs = { now })

        assertEquals(
            LaunchCheckDecision.SKIP,
            coord.evaluateLaunchCheck(
                updaterEnabled = false,
                notifyOnLaunch = true,
                autoCheckEnabled = true,
                onboardingCompleted = true,
                isFirstLaunchAfterFreshInstall = false,
                allowMetered = true,
                isMeteredNetwork = false,
                lastCheckedAtMs = 0L,
                backoffUntilMs = 0L,
                hasCachedJson = false,
            ),
        )
        assertEquals(
            LaunchCheckDecision.SKIP,
            coord.evaluateLaunchCheck(
                updaterEnabled = true,
                notifyOnLaunch = false,
                autoCheckEnabled = true,
                onboardingCompleted = true,
                isFirstLaunchAfterFreshInstall = false,
                allowMetered = true,
                isMeteredNetwork = false,
                lastCheckedAtMs = 0L,
                backoffUntilMs = 0L,
                hasCachedJson = false,
            ),
        )
        assertEquals(
            LaunchCheckDecision.SKIP,
            coord.evaluateLaunchCheck(
                updaterEnabled = true,
                notifyOnLaunch = true,
                autoCheckEnabled = false,
                onboardingCompleted = true,
                isFirstLaunchAfterFreshInstall = false,
                allowMetered = true,
                isMeteredNetwork = false,
                lastCheckedAtMs = 0L,
                backoffUntilMs = 0L,
                hasCachedJson = false,
            ),
        )
        assertEquals(
            LaunchCheckDecision.SKIP,
            coord.evaluateLaunchCheck(
                updaterEnabled = true,
                notifyOnLaunch = true,
                autoCheckEnabled = true,
                onboardingCompleted = true,
                isFirstLaunchAfterFreshInstall = false,
                allowMetered = false,
                isMeteredNetwork = true,
                lastCheckedAtMs = 0L,
                backoffUntilMs = 0L,
                hasCachedJson = false,
            ),
        )
        assertEquals(
            LaunchCheckDecision.FETCH_NETWORK,
            coord.evaluateLaunchCheck(
                updaterEnabled = true,
                notifyOnLaunch = true,
                autoCheckEnabled = true,
                onboardingCompleted = true,
                isFirstLaunchAfterFreshInstall = false,
                allowMetered = true,
                isMeteredNetwork = true,
                lastCheckedAtMs = 0L,
                backoffUntilMs = 0L,
                hasCachedJson = false,
            ),
        )

        coord.markCheckFailed()
        assertEquals(
            LaunchCheckDecision.SKIP,
            coord.evaluateLaunchCheck(
                updaterEnabled = true,
                notifyOnLaunch = true,
                autoCheckEnabled = true,
                onboardingCompleted = true,
                isFirstLaunchAfterFreshInstall = false,
                allowMetered = true,
                isMeteredNetwork = false,
                lastCheckedAtMs = 0L,
                backoffUntilMs = 0L,
                hasCachedJson = false,
            ),
        )
    }

    @Test
    fun `politeness policy enforces every suppression condition and toast queueing`() {
        assertEquals(LaunchToastDisplayAction.SHOW, LaunchUpdateToastPolicy.evaluate(baseUiContext()))
        assertEquals(LaunchToastDisplayAction.QUEUE_BEHIND_TOAST, LaunchUpdateToastPolicy.evaluate(baseUiContext(hasActiveOtherToast = true)))
        assertEquals(LaunchToastDisplayAction.SUPPRESS_DROP, LaunchUpdateToastPolicy.evaluate(baseUiContext(updaterEnabled = false)))
        assertEquals(LaunchToastDisplayAction.SUPPRESS_DROP, LaunchUpdateToastPolicy.evaluate(baseUiContext(notifyOnLaunch = false)))
        assertEquals(LaunchToastDisplayAction.SUPPRESS_DROP, LaunchUpdateToastPolicy.evaluate(baseUiContext(onboardingCompleted = false)))
        assertEquals(LaunchToastDisplayAction.SUPPRESS_DROP, LaunchUpdateToastPolicy.evaluate(baseUiContext(isFirstLaunchAfterFreshInstall = true)))
        assertEquals(LaunchToastDisplayAction.SUPPRESS_DROP, LaunchUpdateToastPolicy.evaluate(baseUiContext(releaseVersion = null)))
        assertEquals(LaunchToastDisplayAction.SUPPRESS_DROP, LaunchUpdateToastPolicy.evaluate(baseUiContext(skippedVersion = "0.6.0")))
        assertEquals(LaunchToastDisplayAction.SHOW, LaunchUpdateToastPolicy.evaluate(baseUiContext(releaseVersion = "0.6.1", skippedVersion = "0.6.0")))
        assertEquals(LaunchToastDisplayAction.SUPPRESS_DROP, LaunchUpdateToastPolicy.evaluate(baseUiContext(shownThisLaunch = true)))
        assertEquals(LaunchToastDisplayAction.SUPPRESS_DROP, LaunchUpdateToastPolicy.evaluate(baseUiContext(dismissedThisSession = true)))
        assertEquals(LaunchToastDisplayAction.SUPPRESS_DROP, LaunchUpdateToastPolicy.evaluate(baseUiContext(isFullscreenVideo = true)))
        assertEquals(LaunchToastDisplayAction.SUPPRESS_DROP, LaunchUpdateToastPolicy.evaluate(baseUiContext(isInPipMode = true)))
        assertEquals(LaunchToastDisplayAction.SUPPRESS_DROP, LaunchUpdateToastPolicy.evaluate(baseUiContext(imeVisible = true)))
        assertEquals(LaunchToastDisplayAction.SUPPRESS_DROP, LaunchUpdateToastPolicy.evaluate(baseUiContext(isTabOverviewActive = true)))
        assertEquals(LaunchToastDisplayAction.SUPPRESS_DROP, LaunchUpdateToastPolicy.evaluate(baseUiContext(hasBlockingOverlay = true)))
    }

    @Test
    fun `checker handles version comparison, 304 ETag, rate limit backoff, malformed json, and offline errors`() {
        val statusToReturn = AtomicInteger(200)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val bodyToReturn = StringBuilder()
        server.createContext("/repos/Burhanverse/etched/releases") { ex ->
            val code = statusToReturn.get()
            if (code == 304) {
                ex.sendResponseHeaders(304, -1)
                ex.close()
                return@createContext
            }
            if (code == 429) {
                ex.responseHeaders.add("Retry-After", "120")
                ex.sendResponseHeaders(429, -1)
                ex.close()
                return@createContext
            }
            val bytes = bodyToReturn.toString().toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("ETag", "\"etag-1\"")
            ex.sendResponseHeaders(code, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            bodyToReturn.append(
                """[{"tag_name":"v0.6.0","draft":false,"prerelease":false,"published_at":"2026-12-20T00:00:00Z","body":"Notes","html_url":"https://github.com/Burhanverse/etched/releases/tag/v0.6.0","assets":[{"name":"etched-0.6.0-arm64-v8a.apk","browser_download_url":"$base/etched.apk","size":1024}]}]""",
            )
            val cache = UpdateCacheStore(FakeSharedPreferences())
            var now = 1_000_000L
            val checker = GitHubUpdateChecker(
                cache = cache,
                installedVersionName = "0.5.1",
                installedVersionCode = 7L,
                supportedAbis = listOf("arm64-v8a"),
                debugMockBaseUrlProvider = { base },
                clockMs = { now },
            )

            // 1. Newer stable version found
            val found = checker.check(UpdateChannel.STABLE, manual = false)
            assertTrue(found is CheckOutcome.UpdateFound)
            assertEquals("0.6.0", (found as CheckOutcome.UpdateFound).release.versionName)

            // 2. Conditional 304 reuses cached JSON
            statusToReturn.set(304)
            now += 10_000L
            val cached = checker.check(UpdateChannel.STABLE, manual = false)
            assertTrue(cached is CheckOutcome.UpdateFound)

            // 3. Equal or older version -> UpToDate
            statusToReturn.set(200)
            bodyToReturn.setLength(0)
            bodyToReturn.append("""[{"tag_name":"v0.5.1","draft":false,"prerelease":false,"published_at":"2026-12-20T00:00:00Z","body":"Notes","html_url":"https://github.com/Burhanverse/etched/releases/tag/v0.5.1","assets":[{"name":"etched-0.5.1-arm64-v8a.apk","browser_download_url":"$base/etched.apk","size":1024}]}]""")
            assertTrue(checker.check(UpdateChannel.STABLE, manual = false) is CheckOutcome.UpToDate)

            // 4. Prerelease ignored on STABLE, accepted on BETA
            bodyToReturn.setLength(0)
            bodyToReturn.append("""[{"tag_name":"v0.6.0-beta.1","draft":false,"prerelease":true,"published_at":"2026-12-20T00:00:00Z","body":"Beta","html_url":"https://github.com/Burhanverse/etched/releases/tag/v0.6.0-beta.1","assets":[{"name":"etched-0.6.0-beta.1-arm64-v8a.apk","browser_download_url":"$base/etched.apk","size":1024}]}]""")
            assertTrue(checker.check(UpdateChannel.STABLE, manual = false) is CheckOutcome.UpToDate)
            assertTrue(checker.check(UpdateChannel.BETA, manual = false) is CheckOutcome.UpdateFound)

            // 5. Malformed JSON does not crash
            bodyToReturn.setLength(0)
            bodyToReturn.append("{not valid json")
            assertTrue(checker.check(UpdateChannel.STABLE, manual = false) is CheckOutcome.UpToDate)

            // 6. Rate limited 429 with Retry-After sets backoff
            statusToReturn.set(429)
            val rl = checker.check(UpdateChannel.STABLE, manual = false)
            assertTrue(rl is CheckOutcome.RateLimited)
            assertTrue(cache.backoffUntilMs >= now + 120_000L)
        } finally {
            server.stop(0)
        }

        // 7. Offline / connection refused fails gracefully
        val offlineChecker = GitHubUpdateChecker(
            cache = UpdateCacheStore(FakeSharedPreferences()),
            installedVersionName = "0.5.1",
            installedVersionCode = 7L,
            supportedAbis = listOf("arm64-v8a"),
            debugMockBaseUrlProvider = { "http://127.0.0.1:1" },
        )
        assertTrue(offlineChecker.check(UpdateChannel.STABLE, manual = false) is CheckOutcome.Failed)
    }

    @Test
    fun `debug updater hook is absent from main and release source sets`() {
        val repoRoot = listOf(File(".."), File(".")).first { File(it, "settings.gradle.kts").exists() }
        assertTrue(File(repoRoot, "app/src/debug/kotlin/com/etched/browser/updater/UpdaterDebugHook.kt").isFile)
        assertFalse(File(repoRoot, "app/src/main/kotlin/com/etched/browser/updater/UpdaterDebugHook.kt").exists())
        assertFalse(File(repoRoot, "app/src/release/kotlin/com/etched/browser/updater/UpdaterDebugHook.kt").exists())
    }
}
