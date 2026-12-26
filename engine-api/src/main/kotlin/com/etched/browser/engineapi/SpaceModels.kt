// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.engineapi

/**
 * Tab workspace inside an active Profile. `zenUuid` is preserved for future Zen Sync mapping.
 */
data class SpaceRecord(
    val id: String,
    val profileId: String,
    val name: String,
    val icon: String = "globe",
    val colorHex: String? = null,
    val sortOrder: Int = 0,
    val isDefault: Boolean = false,
    val zenUuid: String? = null,
)

/**
 * Collapsible tab folder inside a Space. `zenFolderId` is preserved for future Zen Sync mapping.
 */
data class TabFolderRecord(
    val id: String,
    val profileId: String,
    val spaceId: String,
    val parentFolderId: String? = null,
    val name: String,
    val icon: String? = null,
    val isExpanded: Boolean = true,
    val sortOrder: Int = 0,
    val zenFolderId: String? = null,
)

/**
 * Pinned quick-access Essential tab/URL scoped to a Profile. `zenTabId` is preserved for future Zen Sync.
 */
data class EssentialRecord(
    val id: String,
    val profileId: String,
    val url: String,
    val title: String,
    val icon: String? = null,
    val sortOrder: Int = 0,
    val zenTabId: String? = null,
)
