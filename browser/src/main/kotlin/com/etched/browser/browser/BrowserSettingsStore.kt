// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.content.Context
import android.content.SharedPreferences
import com.etched.browser.engineapi.TrackingProtectionLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class TabLayoutMode {
    STACK,
    GRID,
}

data class BrowserSettings(
    val accentIndex: Int = 0,
    val useMaterialYou: Boolean = true,
    val glassEnabled: Boolean = true,
    val glassIntensity: Float = 0.78f,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val tabLayout: TabLayoutMode = TabLayoutMode.STACK,
    val trackingProtection: TrackingProtectionLevel = TrackingProtectionLevel.STANDARD,
    val httpsOnly: Boolean = false,
    val gpcEnabled: Boolean = true,
    val downloadLocation: String = "Downloads",
    val downloadAskEachTime: Boolean = false,
    val searchEngineId: String = "ddg",
    val archiveAfterHours: Int = 24,
    val onboardingCompleted: Boolean = false,
)

class BrowserSettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("etched_settings", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(readInitial())
    val state: StateFlow<BrowserSettings> = _state.asStateFlow()

    private fun readInitial(): BrowserSettings = BrowserSettings(
        accentIndex = prefs.getInt("accent_index", 0),
        useMaterialYou = prefs.getBoolean("material_you", true),
        glassEnabled = prefs.getBoolean("glass_enabled", true),
        glassIntensity = prefs.getFloat("glass_intensity", 0.78f),
        themeMode = runCatching {
            ThemeMode.valueOf(prefs.getString("theme_mode", ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM),
        tabLayout = runCatching {
            TabLayoutMode.valueOf(prefs.getString("tab_layout", TabLayoutMode.STACK.name) ?: TabLayoutMode.STACK.name)
        }.getOrDefault(TabLayoutMode.STACK),
        trackingProtection = runCatching {
            TrackingProtectionLevel.valueOf(
                prefs.getString("tracking_protection", TrackingProtectionLevel.STANDARD.name)
                    ?: TrackingProtectionLevel.STANDARD.name,
            )
        }.getOrDefault(TrackingProtectionLevel.STANDARD),
        httpsOnly = prefs.getBoolean("https_only", false),
        gpcEnabled = prefs.getBoolean("gpc_enabled", true),
        downloadLocation = prefs.getString("download_location", "Downloads") ?: "Downloads",
        downloadAskEachTime = prefs.getBoolean("download_ask", false),
        searchEngineId = prefs.getString("search_engine", "ddg") ?: "ddg",
        archiveAfterHours = prefs.getInt("archive_hours", 24),
        onboardingCompleted = prefs.getBoolean("onboarding_done", false),
    )

    fun update(transform: (BrowserSettings) -> BrowserSettings) {
        val next = transform(_state.value)
        _state.value = next
        prefs.edit()
            .putInt("accent_index", next.accentIndex)
            .putBoolean("material_you", next.useMaterialYou)
            .putBoolean("glass_enabled", next.glassEnabled)
            .putFloat("glass_intensity", next.glassIntensity)
            .putString("theme_mode", next.themeMode.name)
            .putString("tab_layout", next.tabLayout.name)
            .putString("tracking_protection", next.trackingProtection.name)
            .putBoolean("https_only", next.httpsOnly)
            .putBoolean("gpc_enabled", next.gpcEnabled)
            .putString("download_location", next.downloadLocation)
            .putBoolean("download_ask", next.downloadAskEachTime)
            .putString("search_engine", next.searchEngineId)
            .putInt("archive_hours", next.archiveAfterHours)
            .putBoolean("onboarding_done", next.onboardingCompleted)
            .apply()
    }
}
