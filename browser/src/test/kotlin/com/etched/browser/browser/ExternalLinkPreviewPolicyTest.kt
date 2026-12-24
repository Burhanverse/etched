// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.SharedPreferences
import com.etched.browser.browser.sync.SyncSettingsPolicy
import com.etched.browser.engineapi.UrlClassification
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalLinkPreviewPolicyTest {

    @Test
    fun previewsOnlyHttpHttpsViewIntentsWhenEnabledAndNeverOverridesInternalActions() {
        val httpsUrl = UrlClassification.Url("https://example.com/article", "https")
        val httpUrl = UrlClassification.Url("http://example.com/article", "http")
        val extIntent = UrlClassification.ExternalIntent("intent://foo", "intent")
        val blocked = UrlClassification.Blocked("javascript:alert(1)", "javascript")

        // Setting off behaves identically to before.
        assertFalse(ExternalLinkPreviewPolicy.shouldOpenInPreview(false, "android.intent.action.VIEW", httpsUrl))

        // Setting on previews plain http/https VIEW intents.
        assertTrue(ExternalLinkPreviewPolicy.shouldOpenInPreview(true, "android.intent.action.VIEW", httpsUrl))
        assertTrue(ExternalLinkPreviewPolicy.shouldOpenInPreview(true, "android.intent.action.VIEW", httpUrl))

        // Never overrides internal app/shortcut launches, SEND intents, or hostile schemes.
        assertFalse(ExternalLinkPreviewPolicy.shouldOpenInPreview(true, "android.intent.action.VIEW", httpsUrl, isInternalPackageAction = true))
        assertFalse(ExternalLinkPreviewPolicy.shouldOpenInPreview(true, "android.intent.action.SEND", httpsUrl))
        assertFalse(ExternalLinkPreviewPolicy.shouldOpenInPreview(true, "android.intent.action.VIEW", extIntent))
        assertFalse(ExternalLinkPreviewPolicy.shouldOpenInPreview(true, "android.intent.action.VIEW", blocked))
        assertFalse(ExternalLinkPreviewPolicy.shouldOpenInPreview(true, "android.intent.action.VIEW", UrlClassification.Url("moz-extension://abc/x.html", "moz-extension")))
        assertFalse(ExternalLinkPreviewPolicy.shouldOpenInPreview(true, "android.intent.action.VIEW", UrlClassification.Url("file:///etc/passwd", "file")))
    }

    @Test
    fun externalLinkPreviewSettingIsOffByDefaultAndStrictlyLocal() {
        assertFalse(SyncSettingsPolicy.isAllowedKey("externalLinkPreviewEnabled"))
        val store = BrowserSettingsStore(emptyPrefs())
        assertFalse(store.state.value.externalLinkPreviewEnabled)
        store.update { it.copy(externalLinkPreviewEnabled = true) }
        assertTrue(store.state.value.externalLinkPreviewEnabled)
        assertFalse(store.exportAllSettingsForBackup().containsKey("externalLinkPreviewEnabled"))
    }

    private fun emptyPrefs(): SharedPreferences {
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
