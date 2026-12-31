// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import com.etched.browser.coreui.icons.SolarIcons

data class RegisteredPage(
    val id: String,
    val title: String,
    val icon: SolarIcons,
    val sourceFile: String,
    val migratedToEtchedPage: Boolean = true,
)

/**
 * Canonical registry of all non-browsing pages in Etched.
 */
object PageRegistry {
    val ALL: List<RegisteredPage> = listOf(
        RegisteredPage("settings_main", "Settings", SolarIcons.SETTINGS, "SettingsScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_appearance", "Appearance", SolarIcons.SUN, "SettingsScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_privacy", "Privacy & security", SolarIcons.SHIELD, "SettingsScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_tabs", "Tabs & startup", SolarIcons.TABS, "SettingsScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_search", "Search", SolarIcons.SEARCH, "SettingsScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_homepage", "Homepage", SolarIcons.GLOBE, "SettingsScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_extensions", "Extensions", SolarIcons.EXTENSIONS, "SettingsScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_etched_xt", "Etched XT", SolarIcons.SHIELD, "EtchedXtScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_downloads", "Downloads", SolarIcons.DOWNLOAD, "SettingsScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("bookmarks", "Bookmarks", SolarIcons.BOOKMARK, "BookmarksScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("history", "History", SolarIcons.HISTORY, "HistoryScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("downloads", "Downloads", SolarIcons.DOWNLOAD, "DownloadsScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_site", "Site settings", SolarIcons.LOCK, "SettingsScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_shield", "Etched Shield", SolarIcons.SHIELD, "ProtectionScreens.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_data", "Data & storage", SolarIcons.ARCHIVE, "SettingsScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_advanced", "Advanced", SolarIcons.TUNING, "SettingsScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_about", "About", SolarIcons.INFO, "AboutScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_about_updates", "Update settings", SolarIcons.DOWNLOAD, "AboutScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_about_advanced", "Advanced", SolarIcons.TUNING, "AboutScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_about_privacy", "Privacy", SolarIcons.SHIELD, "AboutScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_about_privacy_licenses", "Privacy & licenses", SolarIcons.SHIELD, "AboutScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("extensions_manager", "Extensions Manager", SolarIcons.EXTENSIONS, "ExtensionsScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("extension_detail", "Extension Detail", SolarIcons.EXTENSIONS, "ExtensionsScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("clear_data", "Clear Browsing Data", SolarIcons.TRASH, "SecondaryScreens.kt", migratedToEtchedPage = true),
        RegisteredPage("site_panel", "Site Panel", SolarIcons.SHIELD, "SecondaryScreens.kt", migratedToEtchedPage = true),
        RegisteredPage("onboarding", "Onboarding", SolarIcons.GLOBE, "SecondaryScreens.kt", migratedToEtchedPage = true),
        RegisteredPage("glass_audit", "Glass Audit", SolarIcons.SUN, "../overlays/GlassAuditScreen.kt", migratedToEtchedPage = true),
        RegisteredPage("settings_translation", "Translation", SolarIcons.GLOBE, "TranslationSettingsScreen.kt", migratedToEtchedPage = true),
    )
}
