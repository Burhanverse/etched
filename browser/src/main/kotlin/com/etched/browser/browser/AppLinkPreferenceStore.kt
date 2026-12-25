// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.Context
import android.content.SharedPreferences
import com.etched.browser.engineapi.AppLinkSiteChoice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Profile-scoped store for per-site "Open links in apps" remembered choices.
 */
class AppLinkPreferenceStore internal constructor(
    private val prefs: SharedPreferences,
) {
    constructor(context: Context, prefsName: String = "etched_app_link_prefs") : this(
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE),
    )

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    private fun key(profileId: String, host: String): String {
        val cleanProfile = profileId.trim()
        require(cleanProfile.isNotEmpty()) { "profileId must not be blank" }
        return "$cleanProfile|${normalizeSiteHost(host)}"
    }

    fun get(profileId: String, host: String): AppLinkSiteChoice? {
        val norm = normalizeSiteHost(host)
        if (norm.isEmpty()) return null
        val raw = prefs.getString(key(profileId, norm), null) ?: return null
        return runCatching { AppLinkSiteChoice.valueOf(raw) }.getOrNull()
    }

    fun set(profileId: String, host: String, choice: AppLinkSiteChoice) {
        val norm = normalizeSiteHost(host)
        if (norm.isEmpty()) return
        prefs.edit().putString(key(profileId, norm), choice.name).apply()
        _revision.value++
    }

    fun remove(profileId: String, host: String) {
        val norm = normalizeSiteHost(host)
        if (norm.isEmpty()) return
        prefs.edit().remove(key(profileId, norm)).apply()
        _revision.value++
    }

    fun count(profileId: String): Int {
        val prefix = "${profileId.trim()}|"
        return prefs.all.keys.count { it.startsWith(prefix) }
    }

    fun clearForProfile(profileId: String) {
        val prefix = "${profileId.trim()}|"
        val editor = prefs.edit()
        var removed = false
        prefs.all.keys.filter { it.startsWith(prefix) }.forEach {
            editor.remove(it)
            removed = true
        }
        if (removed) {
            editor.apply()
            _revision.value++
        }
    }

    fun clearAll() {
        prefs.edit().clear().apply()
        _revision.value++
    }
}
