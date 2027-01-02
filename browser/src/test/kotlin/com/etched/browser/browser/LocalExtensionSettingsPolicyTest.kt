// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.SharedPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalExtensionSettingsPolicyTest {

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
    fun localExtensionToggleDefaultsOffAndIsExcludedFromBackupAndRestore() {
        val store = BrowserSettingsStore(memoryPrefs())
        assertFalse(store.state.value.installExtensionsFromFileEnabled)

        store.update { it.copy(installExtensionsFromFileEnabled = true) }
        assertTrue(store.state.value.installExtensionsFromFileEnabled)

        val exported = store.exportAllSettingsForBackup()
        assertFalse(exported.containsKey("installExtensionsFromFileEnabled"))
        assertFalse(exported.containsKey("install_extensions_from_file"))

        // Merge restore must never turn it on from a crafted backup payload.
        val freshStore = BrowserSettingsStore(memoryPrefs())
        freshStore.applyRestoredSnapshotSettings(
            mapOf(
                "installExtensionsFromFileEnabled" to "true",
                "install_extensions_from_file" to "true",
            ),
            replaceMode = false,
        )
        assertFalse(freshStore.state.value.installExtensionsFromFileEnabled)

        // Replace restore must also keep it off.
        freshStore.update { it.copy(installExtensionsFromFileEnabled = true) }
        freshStore.applyRestoredSnapshotSettings(
            mapOf("installExtensionsFromFileEnabled" to "true"),
            replaceMode = true,
        )
        assertFalse(freshStore.state.value.installExtensionsFromFileEnabled)
    }
}
