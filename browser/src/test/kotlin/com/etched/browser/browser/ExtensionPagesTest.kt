// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.SharedPreferences
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.BrowserEngine
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.EngineSessionListener
import com.etched.browser.engineapi.EngineSettingsController
import com.etched.browser.engineapi.EngineTabSession
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.ExtensionInstallPrompt
import com.etched.browser.engineapi.ExtensionsController
import com.etched.browser.engineapi.MediaPlaybackController
import com.etched.browser.engineapi.MediaPlaybackState
import com.etched.browser.engineapi.PermissionRadarEvent
import com.etched.browser.engineapi.SitePermissionPrompt
import com.etched.browser.engineapi.SitePermissionRecord
import com.etched.browser.engineapi.SitePermissionType
import com.etched.browser.engineapi.SitePermissionsController
import com.etched.browser.engineapi.StorageClearController
import com.etched.browser.engineapi.TrackingProtectionLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExtensionPagesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeSession(
        override val tabId: String,
    ) : EngineTabSession {
        val loadedUrls = mutableListOf<String>()
        val seededUrls = mutableListOf<String>()
        val restoredStates = mutableListOf<String>()
        override fun seedRestoredUrl(url: String) {
            seededUrls += url
        }
        override fun load(url: String, allowDataUri: Boolean) {
            loadedUrls += url
        }
        override fun restoreState(serializedState: String) {
            restoredStates += serializedState
        }
        override fun goBack() {}
        override fun goForward() {}
        override fun reload() {}
        override fun stop() {}
        override fun setActive(active: Boolean) {}
        override fun setDesktopMode(enabled: Boolean, reloadPage: Boolean): Boolean = true
        override fun findInPage(query: String, forward: Boolean) {}
        override fun clearFind() {}
        override fun close() {}
    }

    private class FakeEngine : BrowserEngine {
        override var isStarted: Boolean = true
        val sessions = LinkedHashMap<String, FakeSession>()
        override val extensions = object : ExtensionsController {
            override val extensions: StateFlow<List<ExtensionInfo>> = MutableStateFlow(emptyList())
            override val pendingPrompt: StateFlow<ExtensionInstallPrompt?> = MutableStateFlow(null)
            override val activePopupTitle: StateFlow<String?> = MutableStateFlow(null)
            override fun refresh() {}
            override fun installFromUrl(xpiUrl: String, onComplete: (Result<ExtensionInfo>) -> Unit) {}
            override fun installUBlockOrigin(onComplete: (Result<ExtensionInfo>) -> Unit) {}
            override fun setEnabled(id: String, enabled: Boolean) {}
            override fun setAllowedInPrivate(id: String, allowed: Boolean) {}
            override fun setPinned(id: String, pinned: Boolean) {}
            override fun uninstall(id: String) {}
            override fun update(id: String) {}
            override fun openOptions(id: String) {}
            override fun triggerAction(id: String) {}
            override fun dismissPopup() {}
        }
        override val storage = object : StorageClearController {
            override fun clear(options: Set<ClearDataOption>, onComplete: () -> Unit) = onComplete()
        }
        override val settings = object : EngineSettingsController {
            override fun setTrackingProtection(level: TrackingProtectionLevel) {}
            override fun setHttpsOnly(enabled: Boolean) {}
            override fun setGlobalPrivacyControl(enabled: Boolean) {}
            override fun setDarkThemePreference(dark: Boolean?) {}
            override fun setTextZoomPercent(percent: Int) {}
        }
        override val sitePermissions = object : SitePermissionsController {
            override val pendingPrompt: StateFlow<SitePermissionPrompt?> = MutableStateFlow(null)
            override val permissions: StateFlow<List<SitePermissionRecord>> = MutableStateFlow(emptyList())
            override fun refresh() {}
            override fun setPermission(origin: String, type: SitePermissionType, allowed: Boolean) {}
        }
        override val blockedRequests: StateFlow<Map<String, List<BlockedRequestEvent>>> = MutableStateFlow(emptyMap())
        override val permissionRadarLog: StateFlow<List<PermissionRadarEvent>> = MutableStateFlow(emptyList())
        override val media = object : MediaPlaybackController {
            override val state: StateFlow<MediaPlaybackState?> = MutableStateFlow(null)
            override fun play() {}
            override fun pause() {}
            override fun stop() {}
            override fun nextTrack() {}
            override fun previousTrack() {}
            override fun toggleMute() {}
        }
        override fun start(onReady: () -> Unit) = onReady()
        override fun createSession(tabId: String, isPrivate: Boolean, listener: EngineSessionListener): EngineTabSession =
            FakeSession(tabId).also { sessions[tabId] = it }
        override fun attachSession(session: EngineTabSession?) {}
        override fun detachSession(): EngineTabSession? = null
        override fun setTabActiveForExtensions(session: EngineTabSession, active: Boolean) {}
    }

    private fun memoryPrefs(): SharedPreferences {
        val backing = HashMap<String, Any?>()
        return object : SharedPreferences {
            override fun getAll(): MutableMap<String, *> = backing.toMutableMap()
            override fun getString(key: String?, defValue: String?): String? = (backing[key] as? String) ?: defValue
            override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
            override fun getInt(key: String?, defValue: Int): Int = (backing[key] as? Int) ?: defValue
            override fun getLong(key: String?, defValue: Long): Long = (backing[key] as? Long) ?: defValue
            override fun getFloat(key: String?, defValue: Float): Float = (backing[key] as? Float) ?: defValue
            override fun getBoolean(key: String?, defValue: Boolean): Boolean = (backing[key] as? Boolean) ?: defValue
            override fun contains(key: String?): Boolean = backing.containsKey(key)
            override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
                override fun putString(k: String?, v: String?) = apply { if (k != null) backing[k] = v }
                override fun putStringSet(k: String?, v: MutableSet<String>?) = apply { if (k != null) backing[k] = v }
                override fun putInt(k: String?, v: Int) = apply { if (k != null) backing[k] = v }
                override fun putLong(k: String?, v: Long) = apply { if (k != null) backing[k] = v }
                override fun putFloat(k: String?, v: Float) = apply { if (k != null) backing[k] = v }
                override fun putBoolean(k: String?, v: Boolean) = apply { if (k != null) backing[k] = v }
                override fun remove(k: String?) = apply { backing.remove(k) }
                override fun clear() = apply { backing.clear() }
                override fun commit(): Boolean = true
                override fun apply() {}
            }
            override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
            override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        }
    }

    @Test
    fun privateTabRespectsExtensionPrivateBrowsingFlag() {
        val dir = tempFolder.newFolder("ext-private")
        val engine = FakeEngine()
        val mgr = TabManager(engine, TabStore(dir), ThumbnailStore(dir), BrowserSettingsStore(memoryPrefs()))
        val uuid = "12345678-1234-1234-1234-123456789abc"
        val url = "moz-extension://$uuid/dashboard.html"
        val extDisallowed = ExtensionInfo(
            id = "ext1",
            name = "uBlock Origin",
            version = "1.60.0",
            enabled = true,
            allowedInPrivate = false,
            baseUrl = "moz-extension://$uuid/",
            optionsPageUrl = url,
        )
        val extAllowed = extDisallowed.copy(allowedInPrivate = true)

        mgr.openNewTab("about:blank", isPrivate = true)
        val rejected = mgr.navigateCurrent(url, extensions = listOf(extDisallowed))
        assertTrue(rejected is TabManager.NavigationOutcome.Rejected)
        assertTrue((rejected as TabManager.NavigationOutcome.Rejected).message.contains("private", ignoreCase = true))

        val allowed = mgr.navigateCurrent(url, extensions = listOf(extAllowed))
        assertTrue(allowed is TabManager.NavigationOutcome.Navigated)
        assertEquals(url, (allowed as TabManager.NavigationOutcome.Navigated).url)

        // Unknown UUID or disabled extension loads via engine (to show Gecko error page), never falls back to search.
        val unknown = mgr.navigateCurrent("moz-extension://00000000-0000-0000-0000-000000000000/opt.html", extensions = listOf(extDisallowed))
        assertTrue(unknown is TabManager.NavigationOutcome.Navigated)
        assertTrue((unknown as TabManager.NavigationOutcome.Navigated).url.startsWith("moz-extension://"))
    }

    @Test
    fun openDirectUrlReusesBlankTabAndOpensNewTabOtherwise() {
        val dir = tempFolder.newFolder("ext-direct")
        val engine = FakeEngine()
        val mgr = TabManager(engine, TabStore(dir), ThumbnailStore(dir), BrowserSettingsStore(memoryPrefs()))
        val optUrl = "moz-extension://12345678-1234-1234-1234-123456789abc/dashboard.html"

        val blankId = mgr.openNewTab("about:blank", isPrivate = false)
        val reusedId = mgr.openDirectUrl(optUrl, isPrivate = false, reuseBlankCurrent = true)
        assertEquals(blankId, reusedId)
        assertEquals(1, mgr.tabs.value.size)

        val secondId = mgr.openDirectUrl(optUrl, isPrivate = false, reuseBlankCurrent = true)
        assertNotEquals(blankId, secondId)
        assertEquals(2, mgr.tabs.value.size)
    }

    @Test
    fun extensionPagesExcludedFromHistoryDesktopModeAndHostColorCache() {
        val dir = tempFolder.newFolder("ext-exclusions")
        val engine = FakeEngine()
        val recorded = mutableListOf<String>()
        val mgr = TabManager(
            engine = engine,
            store = TabStore(dir),
            thumbnails = ThumbnailStore(dir),
            settings = BrowserSettingsStore(memoryPrefs()),
            onVisitRecorded = { _, url, _ -> recorded += url },
        )
        val extUrl = "moz-extension://12345678-1234-1234-1234-123456789abc/dashboard.html"
        val tabId = mgr.openNewTab(extUrl, isPrivate = false)
        mgr.onStateChanged(tabId) { it.copy(url = extUrl, isLoading = false) }
        assertTrue(recorded.isEmpty())

        assertFalse(mgr.setTabDesktopMode(tabId, true))

        assertFalse(ThemeColorResolver.isSpecialOrInternalPage(extUrl))
        assertFalse(ThemeColorResolver.shouldPersistHostColor(extUrl, isPrivate = false))
    }

    @Test
    fun extensionTabDelegateCreatesUpdatesAndClosesTabs() {
        val dir = tempFolder.newFolder("ext-tabs")
        val engine = FakeEngine()
        val mgr = TabManager(engine, TabStore(dir), ThumbnailStore(dir), BrowserSettingsStore(memoryPrefs()))
        val extSession = FakeSession("ext-tab-1")

        mgr.onExtensionNewTabSession(
            url = "https://example.org/welcome",
            isPrivate = false,
            active = true,
            pinned = true,
            session = extSession,
        )
        val created = mgr.tabs.value.firstOrNull { it.id == "ext-tab-1" }
        assertTrue(created != null)
        assertTrue(created!!.pinned)
        assertEquals("ext-tab-1", mgr.selectedTabId.value)

        mgr.onExtensionUpdateTab(
            "ext-tab-1",
            com.etched.browser.engineapi.ExtensionTabUpdate(
                pinned = false,
                url = "https://example.org/updated",
            ),
        )
        assertFalse(mgr.tabs.value.first { it.id == "ext-tab-1" }.pinned)
        assertTrue(extSession.loadedUrls.contains("https://example.org/updated"))

        // Unsafe javascript: scheme in updateTab must be ignored.
        mgr.onExtensionUpdateTab(
            "ext-tab-1",
            com.etched.browser.engineapi.ExtensionTabUpdate(url = "javascript:alert(1)"),
        )
        assertFalse(extSession.loadedUrls.any { it.startsWith("javascript:") })

        mgr.onExtensionCloseTab("ext-tab-1")
        assertTrue(mgr.tabs.value.none { it.id == "ext-tab-1" })
    }

    @Test
    fun extensionOnboardingWithQueryLoadsWithoutDoubleLoadAndWebRemainsBlocked() {
        val dir = tempFolder.newFolder("ext-onboarding")
        val engine = FakeEngine()
        val mgr = TabManager(engine, TabStore(dir), ThumbnailStore(dir), BrowserSettingsStore(memoryPrefs()))
        val uuid = "12345678-1234-1234-1234-123456789abc"
        val onboardingUrl = "moz-extension://$uuid/ui/options.html?onboarding"
        val extSession = FakeSession("ext-onboard-1")

        mgr.onExtensionNewTabSession(
            url = onboardingUrl,
            isPrivate = false,
            active = true,
            pinned = false,
            session = extSession,
        )
        val created = mgr.tabs.value.firstOrNull { it.id == "ext-onboard-1" }
        assertTrue(created != null)
        assertEquals(onboardingUrl, created!!.url)
        assertEquals("ext-onboard-1", mgr.selectedTabId.value)
        // Gecko loads createDetails.url when opening the returned session; TabManager must not load twice.
        assertTrue(extSession.loadedUrls.isEmpty())

        val updatedUrl = "moz-extension://$uuid/ui/options.html?tab=general#top"
        mgr.onExtensionUpdateTab(
            "ext-onboard-1",
            com.etched.browser.engineapi.ExtensionTabUpdate(url = updatedUrl),
        )
        assertTrue(extSession.loadedUrls.contains(updatedUrl))

        mgr.onOpenExtensionTab(onboardingUrl, isPrivate = false)
        assertTrue(mgr.tabs.value.any { it.url == onboardingUrl && it.id != "ext-onboard-1" })

        val beforeCount = mgr.tabs.value.size
        mgr.onOpenNewTab(onboardingUrl, isPrivate = false)
        assertEquals(beforeCount + 1, mgr.tabs.value.size)
        // Web-initiated new tab must still block moz-extension:// and fall back to about:blank.
        assertEquals("about:blank", mgr.tabs.value.last().url)
    }

    @Test
    fun extensionTabOpenSeedsUrlWithQueryString() {
        val dir = tempFolder.newFolder("ext-restore")
        val engine = FakeEngine()
        val mgr = TabManager(engine, TabStore(dir), ThumbnailStore(dir), BrowserSettingsStore(memoryPrefs()))
        val uuid = "12345678-1234-1234-1234-123456789abc"
        val onboardingUrl = "moz-extension://$uuid/ui/options.html?onboarding"

        val tabId = mgr.openDirectUrl(onboardingUrl, isPrivate = false)
        val session = engine.sessions[tabId]!!
        assertTrue(session.seededUrls.contains(onboardingUrl))
        assertTrue(session.loadedUrls.contains(onboardingUrl))

        val secondId = mgr.openNewTab(onboardingUrl, isPrivate = false, source = com.etched.browser.engineapi.InputSource.EXTENSION)
        val secondSession = engine.sessions[secondId]!!
        assertTrue(secondSession.seededUrls.contains(onboardingUrl))
        assertTrue(secondSession.loadedUrls.contains(onboardingUrl))
    }
}
