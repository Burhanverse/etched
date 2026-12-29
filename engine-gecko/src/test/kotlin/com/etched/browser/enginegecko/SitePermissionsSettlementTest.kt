// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import android.content.SharedPreferences
import com.etched.browser.engineapi.SitePermissionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SitePermissionsSettlementTest {

    private class FakePrefs : SharedPreferences {
        val data = LinkedHashMap<String, Any?>()
        override fun getAll(): MutableMap<String, *> = HashMap(data)
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? MutableSet<String>) ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private var clear = false
            override fun putString(k: String?, v: String?) = apply { if (k != null) pending[k] = v }
            override fun putStringSet(k: String?, v: MutableSet<String>?) = apply { if (k != null) pending[k] = v }
            override fun putInt(k: String?, v: Int) = apply { if (k != null) pending[k] = v }
            override fun putLong(k: String?, v: Long) = apply { if (k != null) pending[k] = v }
            override fun putFloat(k: String?, v: Float) = apply { if (k != null) pending[k] = v }
            override fun putBoolean(k: String?, v: Boolean) = apply { if (k != null) pending[k] = v }
            override fun remove(k: String?) = apply { if (k != null) pending[k] = null }
            override fun clear() = apply { clear = true }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clear) data.clear()
                pending.forEach { (k, v) ->
                    if (v == null) data.remove(k) else data[k] = v
                }
            }
        }
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }

    @Test
    fun `queues prompts per tab and settles cancelled prompts once without persisting denial`() {
        val prefs = FakePrefs()
        val controller = GeckoSitePermissionsController(prefs) { _, _, _ -> }
        controller.setSelectedTab("tab-a")

        val callsA = mutableListOf<Boolean>()
        val callsB = mutableListOf<Boolean>()
        controller.handlePermissionRequest(
            origin = "https://a.example",
            types = listOf(SitePermissionType.LOCATION),
            isPrivate = false,
            resolvedContextId = null,
            tabId = "tab-a",
        ) { callsA += it }
        controller.handlePermissionRequest(
            origin = "https://b.example",
            types = listOf(SitePermissionType.CAMERA),
            isPrivate = false,
            resolvedContextId = null,
            tabId = "tab-b",
        ) { callsB += it }

        assertEquals("a.example", controller.pendingPrompt.value?.origin)
        assertEquals(setOf("tab-a", "tab-b"), controller.tabIdsWithPendingPrompts())
        controller.setSelectedTab("tab-b")
        assertEquals("b.example", controller.pendingPrompt.value?.origin)

        controller.cancelForTab("tab-a")
        assertEquals(setOf("tab-b"), controller.tabIdsWithPendingPrompts())
        assertEquals(listOf(false), callsA)
        assertEquals(0, prefs.data.size)
        assertNotNull(controller.pendingPrompt.value)

        controller.cancelAll()
        assertEquals(listOf(false), callsB)
        assertEquals(0, prefs.data.size)
        assertNull(controller.pendingPrompt.value)
    }

    @Test
    fun `prompt callback settles at most once`() {
        val prefs = FakePrefs()
        val controller = GeckoSitePermissionsController(prefs) { _, _, _ -> }
        controller.setSelectedTab("tab-1")
        var count = 0
        controller.handlePermissionRequest(
            origin = "https://once.example",
            types = listOf(SitePermissionType.LOCATION),
            isPrivate = false,
            resolvedContextId = null,
            tabId = "tab-1",
        ) { count++ }
        val prompt = controller.pendingPrompt.value!!
        prompt.onResult(true)
        prompt.onResult(false)
        assertEquals(1, count)
        assertNull(controller.pendingPrompt.value)
    }
}
