// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

/**
 * Metadata for a bundled WebExtension shipped inside the Etched APK ("Etched XT").
 */
data class BuiltInExtensionSpec(
    val id: String,
    val displayName: String,
    val description: String,
    val iconKey: String,
    val assetUri: String,
    val version: String,
    val defaultEnabled: Boolean = true,
    val allowedInPrivateDefault: Boolean = true,
    val settingsRoute: String? = null,
)

/**
 * Single source of truth for all built-in WebExtensions bundled in Etched.
 */
object BuiltInExtensions {
    val ETCHED_SHIELD = BuiltInExtensionSpec(
        id = "etched-shield@etched.browser",
        displayName = "Etched Shield",
        description = "Local EasyList/EasyPrivacy request blocker and Reader view",
        iconKey = "shield",
        assetUri = "resource://android/assets/extensions/etched_shield/",
        version = "1.2.0",
        defaultEnabled = true,
        allowedInPrivateDefault = true,
        settingsRoute = "etched_shield",
    )

    val ETCHED_MEDIA = BuiltInExtensionSpec(
        id = "etched-media@etched.browser",
        displayName = "Etched Media & PiP",
        description = "Video frame isolation and aspect-ratio bridge for Picture-in-Picture",
        iconKey = "pip",
        assetUri = "resource://android/assets/extensions/etched_media/",
        version = "1.6.0",
        defaultEnabled = true,
        allowedInPrivateDefault = false,
        settingsRoute = null,
    )

    val ETCHED_THEME = BuiltInExtensionSpec(
        id = "etched-theme@etched.browser",
        displayName = "Etched Theme Observer",
        description = "Extracts page theme-color meta tags and header backgrounds for adaptive bars",
        iconKey = "palette",
        assetUri = "resource://android/assets/extensions/etched_theme/",
        version = "1.0.0",
        defaultEnabled = true,
        allowedInPrivateDefault = true,
        settingsRoute = null,
    )

    val ETCHED_DEVTOOLS = BuiltInExtensionSpec(
        id = "etched-devtools@etched.browser",
        displayName = "Etched Developer Tools",
        description = "On-demand console, DOM, network, storage, and source inspector",
        iconKey = "devtools",
        assetUri = "resource://android/assets/extensions/etched_devtools/",
        version = "1.0.0",
        defaultEnabled = false,
        allowedInPrivateDefault = true,
        settingsRoute = null,
    )

    val ALL: List<BuiltInExtensionSpec> = listOf(ETCHED_SHIELD, ETCHED_MEDIA, ETCHED_THEME, ETCHED_DEVTOOLS)

    val ALL_IDS: Set<String> = ALL.mapTo(LinkedHashSet()) { it.id }

    fun byId(id: String): BuiltInExtensionSpec? = ALL.firstOrNull { it.id == id }

    fun isBuiltInId(id: String): Boolean = id in ALL_IDS

    fun isBuiltIn(ext: ExtensionInfo): Boolean = ext.isBuiltIn || isBuiltInId(ext.id)

    fun filterUserExtensions(all: List<ExtensionInfo>): List<ExtensionInfo> =
        all.filterNot { isBuiltIn(it) }

    fun activeBuiltInCount(all: List<ExtensionInfo>): Int =
        ALL.count { spec ->
            val found = all.firstOrNull { it.id == spec.id }
            found != null && found.enabled && found.installError == null
        }
}
