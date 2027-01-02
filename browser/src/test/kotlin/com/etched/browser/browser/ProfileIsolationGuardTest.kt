// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.SharedPreferences
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.BrowserEngine
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Guard & two-profile isolation tests covering places DB scoping, tab/extension
 * visit attribution, closed/archived tab scoping, and GeckoView clear-data safety.
 */
class ProfileIsolationGuardTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun repoRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        return when {
            File(cwd, "settings.gradle.kts").exists() -> cwd
            cwd.parentFile != null && File(cwd.parentFile, "settings.gradle.kts").exists() -> cwd.parentFile
            else -> cwd
        }
    }

    private fun runSqlite(dbFile: File, sql: String): String {
        val proc = ProcessBuilder("sqlite3", dbFile.absolutePath, sql)
            .redirectErrorStream(true)
            .start()
        val out = proc.inputStream.bufferedReader().readText()
        val exit = proc.waitFor()
        assertEquals("sqlite3 failed ($exit): $out", 0, exit)
        return out.trim()
    }

    @Test
    fun historyBookmarkDbHasNoMutableActiveProfileAndRequiresExplicitProfileId() {
        val src = File(
            repoRoot(),
            "browser/src/main/kotlin/com/etched/browser/browser/HistoryBookmarkDb.kt",
        ).readText()

        assertFalse(
            "HistoryBookmarkDb must not hold a mutable global activeProfileId field",
            Regex("""var\s+activeProfileId\b""").containsMatchIn(src),
        )

        val requiredMethods = listOf(
            "createBookmarkFolder",
            "renameBookmarkFolder",
            "moveBookmarkFolder",
            "deleteBookmarkFolder",
            "addBookmark",
            "importBookmarks",
            "setBookmarkFolder",
            "removeBookmark",
            "updateBookmarkTitle",
            "isBookmarked",
            "listBookmarksForProfile",
            "recordVisit",
            "listHistory",
            "getHistoryEntry",
            "restoreHistory",
            "deleteHistory",
            "clearHistorySince",
            "clearHistory",
            "listShortcuts",
            "addShortcut",
            "updateShortcut",
            "removeShortcut",
            "removeShortcutByUrl",
            "restoreShortcut",
            "reorderShortcuts",
            "seedShortcutsIfEmpty",
            "clearSearchHistory",
            "listWebAppsForProfile",
            "findWebAppByStartUrl",
        )
        for (method in requiredMethods) {
            val match = Regex("""fun\s+$method\s*\(([^)]*)\)""").find(src)
            assertTrue("Expected method $method in HistoryBookmarkDb.kt", match != null)
            val params = match!!.groupValues[1]
            assertTrue(
                "Method $method must require profileId: String without default value (got: $params)",
                Regex("""\bprofileId\s*:\s*String\b(?!\s*=)""").containsMatchIn(params),
            )
        }

        // Sync-only readers must stay pinned to profile_id = 'default'.
        for (syncMethod in listOf("listFoldersForSync", "listBookmarksForSync", "listShortcutsForSync", "listHistoryForSync")) {
            val idx = src.indexOf("fun $syncMethod(")
            assertTrue("Missing $syncMethod", idx >= 0)
            val slice = src.substring(idx, (idx + 600).coerceAtMost(src.length))
            assertTrue(
                "$syncMethod must explicitly filter profile_id = 'default'",
                slice.contains("profile_id = 'default'"),
            )
        }

        assertFalse(
            "HistoryBookmarkDb must not expose implicit 0-arg listBookmarks()",
            Regex("""fun\s+listBookmarks\s*\(\s*\)""").containsMatchIn(src),
        )
    }

    @Test
    fun tabManagerAndGeckoEnginePreserveProfileIsolationInvariants() {
        val root = repoRoot()
        val tabMgrSrc = File(root, "browser/src/main/kotlin/com/etched/browser/browser/TabManager.kt").readText()
        assertTrue(
            "onVisitRecorded must receive profileId explicitly",
            tabMgrSrc.contains("onVisitRecorded: (profileId: String, url: String, title: String) -> Unit"),
        )
        assertTrue(
            "onStateChanged must attribute visits to rec.profileId (the tab's own profile)",
            tabMgrSrc.contains("val visitProfileId = rec.profileId"),
        )
        val extIdx = tabMgrSrc.indexOf("override fun onExtensionNewTabSession(")
        assertTrue("Expected onExtensionNewTabSession in TabManager.kt", extIdx >= 0)
        val extSlice = tabMgrSrc.substring(extIdx, (extIdx + 1200).coerceAtMost(tabMgrSrc.length))
        assertTrue(
            "onExtensionNewTabSession must assign profileId explicitly",
            extSlice.contains("profileId = sessionProfileId"),
        )
        assertFalse(
            "restoreFullTabsSnapshotDetailed must never remap unknown profiles to DEFAULT_PROFILE_ID",
            tabMgrSrc.contains("if (item.profileId in knownProfileIds) item.profileId else com.etched.browser.engineapi.DEFAULT_PROFILE_ID"),
        )
        val shellEffectsSrc = File(root, "core-ui/src/main/kotlin/com/etched/browser/coreui/ShellEffects.kt").readText()
        assertTrue(
            "ShellEffects back navigation must use ProfileTabRules.backNavigationTargetTab",
            shellEffectsSrc.contains("ProfileTabRules.backNavigationTargetTab("),
        )
        val shellOverlaysSrc = File(root, "core-ui/src/main/kotlin/com/etched/browser/coreui/ShellOverlays.kt").readText()
        assertTrue(
            "ShellOverlays must scope openTabs to ProfileTabRules.visibleTabs",
            shellOverlaysSrc.contains("ProfileTabRules.visibleTabs("),
        )
        val panelsDrawerSrc = File(root, "core-ui/src/main/kotlin/com/etched/browser/coreui/screens/PanelsDrawerContent.kt").readText()
        assertTrue(
            "PanelsDrawerContent space tab counts must use ProfileTabRules.visibleTabs",
            panelsDrawerSrc.contains("ProfileTabRules"),
        )

        val engineGeckoFiles = File(root, "engine-gecko/src/main/kotlin/com/etched/browser/enginegecko")
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue("Expected engine-gecko Kotlin sources", engineGeckoFiles.isNotEmpty())
        for (file in engineGeckoFiles) {
            val geckoSrc = file.readText()
            assertFalse(
                "ClearDataOption.HISTORY must never map to StorageController.ClearFlags.ALL (${file.name})",
                Regex("""ClearDataOption\.HISTORY\s+in\s+options[^\n]*ClearFlags\.ALL""").containsMatchIn(geckoSrc),
            )
        }

        val mainSrc = File(root, "app/src/main/kotlin/com/etched/browser/MainActivity.kt").readText()
        val containerSrc = File(root, "app/src/main/kotlin/com/etched/browser/EtchedAppContainer.kt").readText()
        for ((name, src) in listOf("MainActivity" to mainSrc, "EtchedAppContainer" to containerSrc)) {
            assertFalse("$name must not call implicit listBookmarks()", src.contains("placesDb.listBookmarks()"))
            assertFalse("$name must not call implicit listShortcuts()", src.contains("placesDb.listShortcuts()"))
            assertFalse(
                "$name must not call implicit recordVisit(url, title)",
                Regex("""placesDb\.recordVisit\s*\(\s*url\s*,""").containsMatchIn(src),
            )
        }
        val placesUpdatedIdx = containerSrc.indexOf("onPlacesUpdated = {")
        assertTrue("Expected onPlacesUpdated in EtchedAppContainer.kt", placesUpdatedIdx >= 0)
        val placesUpdatedSlice = containerSrc.substring(placesUpdatedIdx, (placesUpdatedIdx + 600).coerceAtMost(containerSrc.length))
        assertTrue(
            "onPlacesUpdated in EtchedAppContainer must forward defaultPid explicitly",
            placesUpdatedSlice.contains("defaultPid"),
        )
        val bridgeIdx = mainSrc.indexOf("override fun onPlacesUpdated(")
        assertTrue("Expected onPlacesUpdated bridge in MainActivity.kt", bridgeIdx >= 0)
        val bridgeSlice = mainSrc.substring(bridgeIdx, (bridgeIdx + 500).coerceAtMost(mainSrc.length))
        assertTrue(
            "MainActivity bridge onPlacesUpdated must forward profileId explicitly",
            bridgeSlice.contains("placesViewModel.onPlacesUpdated(profileId"),
        )
        // The active-profile guard lives in PlacesViewModel (MVVM move):
        // updates for a non-active profile must be dropped there.
        val placesVmSrc = File(
            root,
            "core-ui/src/main/kotlin/com/etched/browser/coreui/viewmodel/PlacesViewModel.kt",
        ).readText()
        val vmIdx = placesVmSrc.indexOf("fun onPlacesUpdated(")
        assertTrue("Expected onPlacesUpdated in PlacesViewModel.kt", vmIdx >= 0)
        val vmSlice = placesVmSrc.substring(vmIdx, (vmIdx + 500).coerceAtMost(placesVmSrc.length))
        assertTrue(
            "PlacesViewModel onPlacesUpdated must drop updates for a non-active profile",
            vmSlice.contains("isActive(profileId)"),
        )
        assertTrue(
            "PlacesViewModel isActive must compare against the active profile id",
            placesVmSrc.contains("activeProfileId() == profileId"),
        )
    }

    @Test
    fun v8DatabaseIsolatesHistoryBookmarksFoldersShortcutsAndWebAppsAcrossTwoProfiles() {
        val dbFile = tempFolder.newFile("places_v8_isolation.db")
        val sql = buildString {
            PlacesSchema.V8_CREATE_STATEMENTS.forEach { append(it).append(";\n") }
            append("INSERT INTO profiles (id, name, context_id, color_index, icon, emoji, is_default, created_at) VALUES ('work', 'Work', 'work', 1, 'briefcase', '', 0, 2000);\n")
            append("INSERT INTO history VALUES ('default', 'https://alpha-only.example/', 'Alpha', 1000, 1, '', 0);\n")
            append("INSERT INTO history VALUES ('work', 'https://beta-only.example/', 'Beta', 2000, 1, '', 0);\n")
            append("INSERT INTO bookmarks VALUES ('default', 'https://bm-alpha.example/', 'BM Alpha', 1000, 'Read', 's1', NULL, 'a0', '', 0);\n")
            append("INSERT INTO bookmarks VALUES ('work', 'https://bm-beta.example/', 'BM Beta', 2000, 'Docs', 's2', NULL, 'a0', '', 0);\n")
            append("INSERT INTO bookmark_folders VALUES ('fld_a', 'default', 'Read', NULL, 'a0', '', 0);\n")
            append("INSERT INTO bookmark_folders VALUES ('fld_b', 'work', 'Docs', NULL, 'a0', '', 0);\n")
            append("INSERT INTO shortcuts VALUES ('sc_a', 'default', 'SC Alpha', 'https://sc-alpha.example/', NULL, 0, 1000, '', 'a0', '', 0);\n")
            append("INSERT INTO shortcuts VALUES ('sc_b', 'work', 'SC Beta', 'https://sc-beta.example/', NULL, 0, 2000, '', 'a0', '', 0);\n")
            append("INSERT INTO web_apps VALUES ('wa_a', 'default', 'App A', 'A', 'https://app-a.example/', 'https://app-a.example/', 'https://app-a.example', 'standalone', 'any', NULL, NULL, '', 1000, 1000);\n")
            append("INSERT INTO web_apps VALUES ('wa_b', 'work', 'App B', 'B', 'https://app-b.example/', 'https://app-b.example/', 'https://app-b.example', 'standalone', 'any', NULL, NULL, '', 2000, 2000);\n")
        }
        runSqlite(dbFile, sql)

        assertEquals("https://alpha-only.example/", runSqlite(dbFile, "SELECT url FROM history WHERE profile_id = 'default' AND deleted = 0;"))
        assertEquals("https://beta-only.example/", runSqlite(dbFile, "SELECT url FROM history WHERE profile_id = 'work' AND deleted = 0;"))
        assertEquals("https://bm-alpha.example/", runSqlite(dbFile, "SELECT url FROM bookmarks WHERE profile_id = 'default' AND deleted = 0;"))
        assertEquals("https://bm-beta.example/", runSqlite(dbFile, "SELECT url FROM bookmarks WHERE profile_id = 'work' AND deleted = 0;"))
        assertEquals("Read", runSqlite(dbFile, "SELECT name FROM bookmark_folders WHERE profile_id = 'default' AND deleted = 0;"))
        assertEquals("Docs", runSqlite(dbFile, "SELECT name FROM bookmark_folders WHERE profile_id = 'work' AND deleted = 0;"))
        assertEquals("https://sc-alpha.example/", runSqlite(dbFile, "SELECT url FROM shortcuts WHERE profile_id = 'default' AND deleted = 0;"))
        assertEquals("https://sc-beta.example/", runSqlite(dbFile, "SELECT url FROM shortcuts WHERE profile_id = 'work' AND deleted = 0;"))
        assertEquals("wa_a", runSqlite(dbFile, "SELECT id FROM web_apps WHERE profile_id = 'default';"))
        assertEquals("wa_b", runSqlite(dbFile, "SELECT id FROM web_apps WHERE profile_id = 'work';"))

        runSqlite(dbFile, "DELETE FROM history WHERE profile_id = 'work';")
        assertEquals("0", runSqlite(dbFile, "SELECT COUNT(*) FROM history WHERE profile_id = 'work';"))
        assertEquals("https://alpha-only.example/", runSqlite(dbFile, "SELECT url FROM history WHERE profile_id = 'default';"))

        runSqlite(
            dbFile,
            """
            DELETE FROM bookmarks WHERE profile_id = 'work';
            DELETE FROM history WHERE profile_id = 'work';
            DELETE FROM shortcuts WHERE profile_id = 'work';
            DELETE FROM bookmark_folders WHERE profile_id = 'work';
            DELETE FROM web_apps WHERE profile_id = 'work';
            """.trimIndent(),
        )
        assertEquals("1", runSqlite(dbFile, "SELECT COUNT(*) FROM bookmarks WHERE profile_id = 'default';"))
        assertEquals("1", runSqlite(dbFile, "SELECT COUNT(*) FROM history WHERE profile_id = 'default';"))
        assertEquals("1", runSqlite(dbFile, "SELECT COUNT(*) FROM shortcuts WHERE profile_id = 'default';"))
        assertEquals("1", runSqlite(dbFile, "SELECT COUNT(*) FROM bookmark_folders WHERE profile_id = 'default';"))
        assertEquals("1", runSqlite(dbFile, "SELECT COUNT(*) FROM web_apps WHERE profile_id = 'default';"))
    }

    @Test
    fun tabManagerAttributesVisitsAndExtensionTabsToOwningProfile() {
        val dir = tempFolder.newFolder("tab-iso")
        val visits = mutableListOf<Pair<String, String>>()
        val engine = FakeEngine()
        val mgr = TabManager(
            engine = engine,
            store = TabStore(dir),
            thumbnails = ThumbnailStore(dir),
            settings = BrowserSettingsStore(memoryPrefs()),
            onVisitRecorded = { pid, url, _ -> visits += pid to url },
        )

        mgr.activeProfileId = "work"
        val workTab = mgr.openNewTab("https://work-sentinel.example/", isPrivate = false)
        val extSession = FakeSession("ext-work-1")
        mgr.onExtensionNewTabSession(
            url = "https://work-ext.example/",
            isPrivate = false,
            active = false,
            pinned = false,
            session = extSession,
        )
        val extTab = mgr.tabs.value.first { it.url == "https://work-ext.example/" }
        assertEquals("work", extTab.profileId)

        // Switch active profile back to default; a background load finishing on workTab
        // must still record its visit under "work", never "default".
        mgr.switchActiveProfile(DEFAULT_PROFILE_ID)
        val defTab = mgr.openNewTab("https://default-sentinel.example/", isPrivate = false)
        mgr.onStateChanged(workTab) { it.copy(url = "https://work-sentinel.example/done", title = "Work Done", isLoading = false) }
        mgr.onStateChanged(defTab) { it.copy(url = "https://default-sentinel.example/done", title = "Def Done", isLoading = false) }

        val deadline = System.currentTimeMillis() + 3000L
        while (visits.size < 2 && System.currentTimeMillis() < deadline) {
            Thread.sleep(20L)
        }
        assertTrue("Expected work visit attributed to work, got: $visits", visits.contains("work" to "https://work-sentinel.example/done"))
        assertTrue("Expected default visit attributed to default, got: $visits", visits.contains(DEFAULT_PROFILE_ID to "https://default-sentinel.example/done"))
    }

    private class FakeSession(override val tabId: String) : EngineTabSession {
        override fun load(url: String, allowDataUri: Boolean) {}
        override fun restoreState(serializedState: String) {}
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
            FakeSession(tabId)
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
}
