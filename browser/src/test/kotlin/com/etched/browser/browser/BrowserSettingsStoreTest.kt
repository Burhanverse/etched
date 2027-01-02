// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.SharedPreferences
import com.etched.browser.engineapi.CookieBlockingPolicy
import com.etched.browser.engineapi.DohMode
import com.etched.browser.engineapi.DohProvider
import com.etched.browser.engineapi.TrackingProtectionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.lang.reflect.Modifier

class BrowserSettingsStoreTest {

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

    @Test
    fun everySettingPersistsAndReloadsAcrossStoreInstances() {
        val defaults = BrowserSettings()
        val nonDefaults = BrowserSettings(
            accentIndex = 4,
            useMaterialYou = false,
            matchActiveTabColors = false,
            statusBarFollowsPage = false,
            glassEnabled = false,
            exitOnBackAtHomepage = true,
            themeMode = ThemeMode.BLACK,
            tabLayout = TabLayoutMode.GRID,
            tabLayoutExplicit = true,
            trackingProtection = TrackingProtectionLevel.STRICT,
            cookieBlockingPolicy = CookieBlockingPolicy.BLOCK_ALL,
            dohMode = DohMode.STRICT,
            dohProvider = DohProvider.CUSTOM,
            dohCustomUrl = "https://dns.example.org/dns-query",
            httpsOnly = true,
            gpcEnabled = true,
            fingerprintingProtectionEnabled = true,
            webrtcProtectionEnabled = true,
            fissionEnabled = true,
            strictCertificatesEnabled = true,
            appLockEnabled = true,
            appLockTimeoutSeconds = 300,
            screenshotBlockingEnabled = true,
            incognitoKeyboardEnabled = true,
            clipboardAutoClearSeconds = 60,
            clearOnExitEnabled = true,
            clearOnExitHistory = false,
            clearOnExitCookies = false,
            clearOnExitCache = false,
            clearOnExitTabs = true,
            websiteBlockerJson = """{"profiles":{"default":{"enabled":true}}}""",
            linkCleaningEnabled = false,
            popupBlockingEnabled = false,
            downloadLocation = "Downloads/Etched",
            downloadAskEachTime = true,
            downloadAutoStart = false,
            downloadUnmeteredOnly = true,
            downloadGlobalSpeedLimitBytesPerSec = 1024L * 1024L,
            downloadMaxRetries = 3,
            maxConcurrentDownloads = 5,
            downloadManualParts = 4,
            searchEngineId = "custom",
            privateSearchEngineId = "brave",
            searchSuggestionsEnabled = false,
            remoteSuggestionsEnabled = false,
            historySuggestionsEnabled = false,
            bookmarkSuggestionsEnabled = false,
            openTabSuggestionsEnabled = false,
            inlineAutocompleteEnabled = false,
            privateTabRemoteSuggestionsEnabled = true,
            customSearchName = "MySearch",
            customSearchUrlTemplate = "https://search.example.org/?q={q}",
            customSuggestUrlTemplate = "https://search.example.org/suggest?q={searchTerms}",
            archiveAfterHours = 72,
            homepageShortcutsEnabled = false,
            homepageRecentClosedEnabled = false,
            homepageShortcutsRows = 3,
            homepageFillMostVisited = true,
            homepageShortcutsFirst = false,
            homepageRecentClosedCount = 8,
            toolbarPosition = ToolbarPosition.TOP,
            edgeToEdgeWebsites = true,
            edgeToEdgeSiteOverrides = mapOf("youtube.com" to true, "example.org" to false),
            pageExtendsUnderPill = true,
            bottomBarStyle = BottomBarStyle.DOCKED,
            immersiveScrolling = ImmersiveScrollingMode.PILL_AND_BARS,
            pullToRefreshEnabled = false,
            restoreTabsOnLaunch = false,
            closedTabHistoryLimit = 50,
            newTabBehavior = NewTabBehavior.BLANK,
            undoCloseWindowSeconds = 12,
            desktopByDefault = true,
            desktopByDefaultUserSet = true,
            tabletTabStripEnabled = false,
            forceDarkWeb = true,
            textZoomPercent = 130,
            backgroundAudioEnabled = true,
            showDebugOverlay = true,
            onboardingCompleted = true,
            pinnedShortcuts = listOf("https://mozilla.org", "https://example.org"),
            hiddenShortcutHosts = setOf("ads.example.com", "tracker.test"),
            translationOfferEnabled = false,
            translationDefaultProvider = "yandex",
            translationTargetLanguage = "fr",
            translationWifiOnlyModels = false,
            translationYandexConsent = true,
            externalLinkPreviewEnabled = true,
            appLinksMode = com.etched.browser.engineapi.AppLinksMode.ALWAYS,
            commandSheetLayoutJson = """{"v":1,"pages":[["settings","find"]]}""",
            updaterAutoCheckEnabled = false,
            updaterChannel = com.etched.browser.browser.updater.UpdateChannel.BETA,
            updaterAllowMetered = true,
            updaterNotifyOnLaunch = false,
            singleProfileMode = false,
            activeProfileId = "prof_work",
            lockedProfileIds = setOf("prof_work"),
            legacyPrivateLockRemovedNoticePending = true,
            installExtensionsFromFileEnabled = true,
            devToolsEnabled = true,
            remoteDebuggingEnabled = true,
            aboutConfigEnabled = true,
            reverseImageSearchEnabled = true,
            reverseImageSearchConsentGiven = true,
            reverseImageSearchEngine = "bing",
            panelsDrawerOrder = "history,downloads,bookmarks,spaces",
            panelsDrawerHidden = "history",
            panelsDrawerLastPage = "downloads",
        )

        // Ensure every single declared field in BrowserSettings is exercised with a non-default value.
        for (field in BrowserSettings::class.java.declaredFields) {
            if (Modifier.isStatic(field.modifiers) || field.isSynthetic) continue
            field.isAccessible = true
            assertNotEquals(
                "Field '${field.name}' must use a non-default value in round-trip test",
                field.get(defaults),
                field.get(nonDefaults),
            )
        }

        val prefs = FakeSharedPreferences()
        val store = BrowserSettingsStore(prefs)
        store.update { nonDefaults }
        assertEquals(nonDefaults, store.state.value)

        val reloaded = BrowserSettingsStore(prefs)
        assertEquals(nonDefaults, reloaded.state.value)
    }

    @Test
    fun tabLayoutDefaultsToCoverAndMigratesImplicitStackOnly() {
        // Fresh install: Cover.
        val fresh = BrowserSettingsStore(FakeSharedPreferences())
        assertEquals(TabLayoutMode.COVER_FLOW, fresh.state.value.tabLayout)

        // Legacy implicit STACK (rewritten by old updates, no explicit flag): migrate.
        val legacyPrefs = FakeSharedPreferences()
        legacyPrefs.edit().putString("tab_layout", TabLayoutMode.STACK.name).apply()
        val legacy = BrowserSettingsStore(legacyPrefs)
        assertEquals(TabLayoutMode.COVER_FLOW, legacy.state.value.tabLayout)

        // Explicit STACK choice is preserved.
        val explicitPrefs = FakeSharedPreferences()
        explicitPrefs.edit()
            .putString("tab_layout", TabLayoutMode.STACK.name)
            .putBoolean("tab_layout_explicit", true)
            .apply()
        val explicit = BrowserSettingsStore(explicitPrefs)
        assertEquals(TabLayoutMode.STACK, explicit.state.value.tabLayout)
    }

    @Test
    fun tabLayoutCycleOrderIsCoverGridListStack() {
        assertEquals(TabLayoutMode.GRID, TabLayoutMode.COVER_FLOW.next())
        assertEquals(TabLayoutMode.LIST, TabLayoutMode.GRID.next())
        assertEquals(TabLayoutMode.STACK, TabLayoutMode.LIST.next())
        assertEquals(TabLayoutMode.COVER_FLOW, TabLayoutMode.STACK.next())
    }

    @Test
    fun privateSearchEngineRoundTripsAndOldBackupDefaultsToSameAsNormal() {
        val prefs = FakeSharedPreferences()
        val store = BrowserSettingsStore(prefs)
        assertEquals("", store.state.value.privateSearchEngineId)
        store.update { it.copy(searchEngineId = "google", privateSearchEngineId = "brave") }
        val reloaded = BrowserSettingsStore(prefs)
        assertEquals("brave", reloaded.state.value.privateSearchEngineId)
        assertEquals("google", reloaded.state.value.resolveSearchEngine(isPrivate = false).id)
        assertEquals("brave", reloaded.state.value.resolveSearchEngine(isPrivate = true).id)

        val exported = reloaded.exportAllSettingsForBackup()
        assertEquals("brave", exported["privateSearchEngineId"])
        val restoreStore = BrowserSettingsStore(FakeSharedPreferences())
        restoreStore.applyRestoredSnapshotSettings(exported, replaceMode = true)
        assertEquals("brave", restoreStore.state.value.privateSearchEngineId)

        // Old backup missing privateSearchEngineId defaults to "" (same as normal tabs)
        val oldBackup = exported.toMutableMap().apply { remove("privateSearchEngineId") }
        val oldStore = BrowserSettingsStore(FakeSharedPreferences())
        oldStore.applyRestoredSnapshotSettings(oldBackup, replaceMode = true)
        assertEquals("", oldStore.state.value.privateSearchEngineId)
        assertEquals(
            oldStore.state.value.resolveSearchEngine(false).id,
            oldStore.state.value.resolveSearchEngine(true).id,
        )

        // Invalid value is ignored safely
        val badStore = BrowserSettingsStore(FakeSharedPreferences())
        badStore.applyRestoredSnapshotSettings(mapOf("privateSearchEngineId" to "bad id!"), replaceMode = true)
        assertEquals("", badStore.state.value.privateSearchEngineId)

        // SyncSettingsPolicy round-trip and validation
        assertEquals(
            "brave",
            com.etched.browser.browser.sync.SyncSettingsPolicy.readSettingValue(
                reloaded.state.value,
                "privateSearchEngineId",
            ),
        )
        assertEquals(
            true,
            com.etched.browser.browser.sync.SyncSettingsPolicy.validateValue("privateSearchEngineId", ""),
        )
        assertEquals(
            true,
            com.etched.browser.browser.sync.SyncSettingsPolicy.validateValue("privateSearchEngineId", "brave"),
        )
        assertEquals(
            false,
            com.etched.browser.browser.sync.SyncSettingsPolicy.validateValue("privateSearchEngineId", "bad id!"),
        )
    }

    @Test
    fun v04DefaultsAndOneTimeUpgradeMigration() {
        val freshStore = BrowserSettingsStore(FakeSharedPreferences())
        assertEquals(false, freshStore.state.value.backgroundAudioEnabled)
        assertEquals(true, freshStore.state.value.matchActiveTabColors)
        assertEquals(true, freshStore.state.value.statusBarFollowsPage)

        // Legacy install with persisted v0.3 defaults (no defaults_migrated_v4 flag)
        val legacyPrefs = FakeSharedPreferences().apply {
            edit()
                .putBoolean("bg_audio", true)
                .putBoolean("match_tab_colors", false)
                .putBoolean("statusbar_follows_page", false)
                .apply()
        }
        val upgraded = BrowserSettingsStore(legacyPrefs)
        assertEquals(false, upgraded.state.value.backgroundAudioEnabled)
        assertEquals(true, upgraded.state.value.matchActiveTabColors)
        assertEquals(true, upgraded.state.value.statusBarFollowsPage)

        // User explicitly toggles them back; subsequent launches preserve user choices.
        upgraded.update {
            it.copy(
                backgroundAudioEnabled = true,
                matchActiveTabColors = false,
                statusBarFollowsPage = false,
            )
        }
        val nextLaunch = BrowserSettingsStore(legacyPrefs)
        assertEquals(true, nextLaunch.state.value.backgroundAudioEnabled)
        assertEquals(false, nextLaunch.state.value.matchActiveTabColors)
        assertEquals(false, nextLaunch.state.value.statusBarFollowsPage)
    }

    @Test
    fun legacyCustomUserAgentKeysAreClearedOnceOnUpgrade() {
        val legacyPrefs = FakeSharedPreferences().apply {
            edit()
                .putString("custom_user_agent", "some-stale-value")
                .putString("ua_override", "some-stale-value")
                .apply()
        }
        BrowserSettingsStore(legacyPrefs)
        assertEquals(null, legacyPrefs.getString("custom_user_agent", null))
        assertEquals(null, legacyPrefs.getString("ua_override", null))
        assertEquals(true, legacyPrefs.getBoolean("ua_policy_migrated_v1", false))

        // Fresh installs are clean: no legacy keys, marker still set.
        val freshPrefs = FakeSharedPreferences()
        BrowserSettingsStore(freshPrefs)
        assertEquals(null, freshPrefs.getString("custom_user_agent", null))
        assertEquals(true, freshPrefs.getBoolean("ua_policy_migrated_v1", false))
    }

    @Test
    fun legacyTranslationProviderMigratesToOnDeviceAndDeletesOldConsentKey() {
        val legacyPrefs = FakeSharedPreferences().apply {
            edit()
                .putString("translation_default_provider", "legacy_web_provider")
                .putBoolean("translation_legacy_consent", true)
                .putBoolean("translation_yandex_consent", true)
                .apply()
        }
        val store = BrowserSettingsStore(legacyPrefs)
        assertEquals("on_device", store.state.value.translationDefaultProvider)
        assertEquals(true, store.state.value.translationYandexConsent)
        assertEquals(false, legacyPrefs.contains("translation_legacy_consent"))
        assertEquals(true, legacyPrefs.getBoolean("translation_provider_migrated_v1", false))
    }

    @Test
    fun gpcDefaultsOffAndMigratesOncePreservingSubsequentUserChoice() {
        val legacyPrefs = FakeSharedPreferences().apply {
            edit().putBoolean("gpc_enabled", true).apply()
        }
        val store = BrowserSettingsStore(legacyPrefs)
        assertEquals(true, store.state.value.gpcEnabled)

        store.migrateGpcDefaultOnce()
        assertEquals(false, store.state.value.gpcEnabled)

        // Subsequent explicit user opt-in is preserved across future calls.
        store.update { it.copy(gpcEnabled = true) }
        store.migrateGpcDefaultOnce()
        assertEquals(true, store.state.value.gpcEnabled)
    }

    @Test
    fun installMarkerGuardsStaleBackupWithoutAffectingUpgradesOrUserData() {
        val tmpDir = kotlin.io.path.createTempDirectory("etched_marker_test").toFile()
        try {
            // 1. Clean install receiving stale backup with onboarding_done=true -> resets onboarding only.
            val staleMarker = java.io.File(tmpDir, "marker_stale")
            val stalePrefs = FakeSharedPreferences().apply {
                edit()
                    .putBoolean("onboarding_done", true)
                    .putBoolean("https_only", true)
                    .apply()
            }
            val staleStore = BrowserSettingsStore(stalePrefs, installMarkerFile = staleMarker, isUpgradeInstall = false)
            assertEquals(false, staleStore.state.value.onboardingCompleted)
            assertEquals(true, staleStore.state.value.httpsOnly)
            assertEquals(false, staleMarker.exists())

            // Completing onboarding creates the marker.
            staleStore.update { it.copy(onboardingCompleted = true) }
            assertEquals(true, staleMarker.exists())

            // 2. Upgrade from existing release with onboarding_done=true -> creates marker, never re-shows onboarding.
            val upgradeMarker = java.io.File(tmpDir, "marker_upgrade")
            val upgradePrefs = FakeSharedPreferences().apply {
                edit().putBoolean("onboarding_done", true).apply()
            }
            val upgradeStore = BrowserSettingsStore(upgradePrefs, installMarkerFile = upgradeMarker, isUpgradeInstall = true)
            assertEquals(true, upgradeStore.state.value.onboardingCompleted)
            val deadline = System.currentTimeMillis() + 2_000L
            while (!upgradeMarker.exists() && System.currentTimeMillis() < deadline) {
                Thread.sleep(10L)
            }
            assertEquals(true, upgradeMarker.exists())
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun upgradeCheckIsDeferredUntilOnboardingDoneWithoutMarker() {
        val tmpDir = kotlin.io.path.createTempDirectory("etched_lazy_upgrade_test").toFile()
        try {
            var providerCalls = 0
            // 1. Fresh install (onboarding_done=false): provider must NOT be called.
            BrowserSettingsStore(
                prefs = FakeSharedPreferences(),
                installMarkerFile = java.io.File(tmpDir, "missing_marker"),
                isUpgradeInstallProvider = {
                    providerCalls++
                    false
                },
            )
            assertEquals(0, providerCalls)

            // 2. Existing install with marker present: provider must NOT be called.
            val presentMarker = java.io.File(tmpDir, "present_marker").apply { writeText("1") }
            val donePrefs = FakeSharedPreferences().apply {
                edit().putBoolean("onboarding_done", true).apply()
            }
            BrowserSettingsStore(
                prefs = donePrefs,
                installMarkerFile = presentMarker,
                isUpgradeInstallProvider = {
                    providerCalls++
                    false
                },
            )
            assertEquals(0, providerCalls)

            // 3. Upgrade case (onboarding_done=true, marker missing): provider IS called once.
            BrowserSettingsStore(
                prefs = donePrefs,
                installMarkerFile = java.io.File(tmpDir, "upgrade_marker"),
                isUpgradeInstallProvider = {
                    providerCalls++
                    true
                },
            )
            assertEquals(1, providerCalls)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun legacyBackupWithRemovedWeatherKeysRestoresCleanly() {
        val store = BrowserSettingsStore(FakeSharedPreferences())
        val applied = store.applyRestoredSnapshotSettings(
            mapOf(
                "homepageShortcutsRows" to "3",
                "homepageWeatherEnabled" to "true",
                "homepageWeatherCity" to "London",
                "homepageWeatherLat" to "51.51",
                "homepageWeatherLon" to "-0.13",
                "homepageWeatherUnits" to "FAHRENHEIT",
                "homepageWeatherStyle" to "LARGE",
                "searchEssentialsEnabled" to "false",
                "searchEssentialsSource" to "custom",
            ),
            replaceMode = true,
        )
        assertEquals(1, applied)
        assertEquals(3, store.state.value.homepageShortcutsRows)
    }
}
