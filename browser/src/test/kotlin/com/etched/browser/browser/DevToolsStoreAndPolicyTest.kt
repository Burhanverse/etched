// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.SharedPreferences
import com.etched.browser.browser.devtools.DevToolsSanitizer
import com.etched.browser.browser.devtools.DevToolsSessionStore
import com.etched.browser.engineapi.BuiltInExtensions
import com.etched.browser.engineapi.DevToolsConsoleEvent
import com.etched.browser.engineapi.DevToolsConsoleLevel
import com.etched.browser.engineapi.DevToolsNetworkEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DevToolsStoreAndPolicyTest {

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
    fun devToolsTogglesDefaultOffAndAreNeverBackedUpOrRestoredAsOn() {
        val store = BrowserSettingsStore(memoryPrefs())
        assertFalse(store.state.value.devToolsEnabled)
        assertFalse(store.state.value.remoteDebuggingEnabled)
        assertFalse(store.state.value.aboutConfigEnabled)

        store.update {
            it.copy(
                devToolsEnabled = true,
                remoteDebuggingEnabled = true,
                aboutConfigEnabled = true,
            )
        }
        val exported = store.exportAllSettingsForBackup()
        assertFalse(exported.containsKey("devToolsEnabled"))
        assertFalse(exported.containsKey("remoteDebuggingEnabled"))
        assertFalse(exported.containsKey("aboutConfigEnabled"))

        val fresh = BrowserSettingsStore(memoryPrefs())
        fresh.applyRestoredSnapshotSettings(
            mapOf(
                "devToolsEnabled" to "true",
                "remoteDebuggingEnabled" to "true",
                "aboutConfigEnabled" to "true",
                "devtools_enabled" to "true",
                "remote_debugging_enabled" to "true",
                "about_config_enabled" to "true",
            ),
            replaceMode = false,
        )
        assertFalse(fresh.state.value.devToolsEnabled)
        assertFalse(fresh.state.value.remoteDebuggingEnabled)
        assertFalse(fresh.state.value.aboutConfigEnabled)

        fresh.update {
            it.copy(devToolsEnabled = true, remoteDebuggingEnabled = true, aboutConfigEnabled = true)
        }
        fresh.applyRestoredSnapshotSettings(
            mapOf("devToolsEnabled" to "true", "remoteDebuggingEnabled" to "true", "aboutConfigEnabled" to "true"),
            replaceMode = true,
        )
        assertFalse(fresh.state.value.devToolsEnabled)
        assertFalse(fresh.state.value.remoteDebuggingEnabled)
        assertFalse(fresh.state.value.aboutConfigEnabled)
    }

    @Test
    fun sessionStoreEnforcesBoundsSanitizationIsolationAndClearsOnLockOrClose() {
        val store = DevToolsSessionStore()
        // Drops everything while disabled.
        store.recordConsole(
            DevToolsConsoleEvent("t1", DevToolsConsoleLevel.LOG, "ignored", "", 0, 1L),
            profileId = "default",
            isPrivate = false,
            isProfileLocked = false,
        )
        assertTrue(store.tabs.value.isEmpty())

        store.setEnabled(true)
        // Drops everything when profile is locked.
        store.recordConsole(
            DevToolsConsoleEvent("t1", DevToolsConsoleLevel.LOG, "locked", "", 0, 2L),
            profileId = "default",
            isPrivate = false,
            isProfileLocked = true,
        )
        assertTrue(store.tabs.value.isEmpty())

        // Untrusted INPUT/RESULT level from page is downgraded to LOG and control chars stripped.
        store.recordConsole(
            DevToolsConsoleEvent("t1", DevToolsConsoleLevel.INPUT, "hi\u0000\u0007there", "", 0, 3L),
            profileId = "p1",
            isPrivate = false,
            isProfileLocked = false,
        )
        val entry = store.tabs.value["t1"]!!.console.single()
        assertEquals(DevToolsConsoleLevel.LOG, entry.level)
        assertEquals("hithere", entry.message)

        // Enforces console cap.
        for (i in 0 until DevToolsSessionStore.MAX_CONSOLE_ENTRIES + 50) {
            store.recordConsole(
                DevToolsConsoleEvent("t1", DevToolsConsoleLevel.INFO, "msg-$i", "", 0, 10L + i),
                profileId = "p1",
                isPrivate = false,
                isProfileLocked = false,
            )
        }
        assertEquals(DevToolsSessionStore.MAX_CONSOLE_ENTRIES, store.tabs.value["t1"]!!.console.size)

        // Navigation clears when preserveLog=false, keeps when preserveLog=true.
        store.recordNetwork(
            DevToolsNetworkEvent(
                tabId = "t1",
                method = "GET",
                url = "https://example.com",
                type = "document",
                status = 200,
                statusText = "OK",
                durationMs = 12L,
                sizeBytes = 100L,
                fromCache = false,
                error = "",
                requestHeaders = emptyList(),
                responseHeaders = emptyList(),
                isMainFrameNavigation = false,
                timestampMs = 100L,
            ),
            profileId = "p1",
            isPrivate = false,
            isProfileLocked = false,
        )
        store.onNavigationStarted("t1")
        assertTrue(store.tabs.value["t1"]!!.console.isEmpty())
        assertTrue(store.tabs.value["t1"]!!.network.isEmpty())

        store.setPreserveLog("t1", true, "p1", false)
        store.recordConsole(
            DevToolsConsoleEvent("t1", DevToolsConsoleLevel.WARN, "kept", "", 0, 200L),
            profileId = "p1",
            isPrivate = false,
            isProfileLocked = false,
        )
        store.onNavigationStarted("t1")
        assertEquals(1, store.tabs.value["t1"]!!.console.size)

        // Tab close and profile lock clear.
        store.recordConsole(
            DevToolsConsoleEvent("t2", DevToolsConsoleLevel.LOG, "p2", "", 0, 300L),
            profileId = "p2",
            isPrivate = true,
            isProfileLocked = false,
        )
        store.onTabClosed("t1")
        assertNull(store.tabs.value["t1"])
        store.clearForProfile("p2")
        assertNull(store.tabs.value["t2"])
        store.clearAll()
        assertTrue(store.tabs.value.isEmpty())
        assertEquals(DevToolsSanitizer.MAX_MESSAGE_CHARS, DevToolsSanitizer.sanitizeText("x".repeat(10_000)).length)
    }

    @Test
    fun devToolsExtensionIsSeparateWithZeroStaticInjection() {
        val repoRoot = listOf(File(".."), File(".")).first { File(it, "settings.gradle.kts").exists() }
        val dtDir = File(repoRoot, "app/src/main/assets/extensions/etched_devtools")
        val manifest = File(dtDir, "manifest.json").readText()
        assertTrue(manifest.contains(""""version": "${BuiltInExtensions.ETCHED_DEVTOOLS.version}""""))
        assertFalse("manifest.json must not statically inject content scripts", manifest.contains("content_scripts"))
        assertFalse("manifest.json must not request webRequestBlocking", manifest.contains("webRequestBlocking"))

        val bg = File(dtDir, "background.js").readText()
        assertTrue(bg.contains("let devToolsEnabled = false;"))
        assertTrue(bg.contains("removeListener(dtOnBeforeRequest)"))
        assertTrue(bg.contains("sender.frameId !== 0"))

        val hook = File(dtDir, "devtools_console_hook.js").readText()
        assertFalse("Console hook must never listen to page postMessage", hook.contains("postMessage"))
        assertFalse("Console hook must never expose eval", hook.contains("eval("))

        val shieldDir = File(repoRoot, "app/src/main/assets/extensions/etched_shield")
        assertFalse(File(shieldDir, "manifest.json").readText().contains("devtools_"))
        assertFalse(File(shieldDir, "background.js").readText().contains("devtools_"))
    }
}
