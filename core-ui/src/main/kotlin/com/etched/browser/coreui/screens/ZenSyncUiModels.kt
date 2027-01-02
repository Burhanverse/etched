// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.compose.runtime.Immutable

@Immutable
data class ZenPreviewTabUi(
    val id: String,
    val url: String,
    val title: String,
    val pinned: Boolean,
)

@Immutable
data class ZenPreviewFolderUi(
    val id: String,
    val name: String,
    val tabs: List<ZenPreviewTabUi>,
    val subfolders: List<ZenPreviewFolderUi>,
    val liveType: String? = null,
    val liveSourceUrl: String? = null,
)

@Immutable
data class ZenPreviewSplitUi(
    val id: String,
    val gridType: String?,
    val tabs: List<ZenPreviewTabUi>,
)

@Immutable
data class ZenPreviewSpaceUi(
    val id: String,
    val name: String,
    val colorHex: String?,
    val essentials: List<ZenPreviewTabUi>,
    val pinnedTabs: List<ZenPreviewTabUi>,
    val normalTabs: List<ZenPreviewTabUi>,
    val folders: List<ZenPreviewFolderUi>,
    val splits: List<ZenPreviewSplitUi>,
)

@Immutable
data class ZenPreviewBookmarkUi(
    val id: String,
    val title: String,
    val url: String?,
    val isFolder: Boolean,
    val isSeparator: Boolean,
    val isSynthetic: Boolean,
    val children: List<ZenPreviewBookmarkUi>,
)

@Immutable
data class ZenSendTabDeviceUi(
    val id: String,
    val name: String,
    val type: String,
)

@Immutable
data class ZenIncomingTabUi(
    val index: Long,
    val url: String,
    val title: String,
    val fromDeviceName: String?,
)

@Immutable
data class ZenSyncUiState(
    val signedIn: Boolean = false,
    val email: String? = null,
    val syncing: Boolean = false,
    val lastSyncMs: Long = 0L,
    val lastBackupMs: Long = 0L,
    val writesEnabled: Boolean = false,
    val writesPausedAfterRestore: Boolean = false,
    val syncBookmarks: Boolean = true,
    val autoSync: Boolean = true,
    val webDavBookmarkConflict: Boolean = false,
    val webDavTabConflict: Boolean = false,
    val sharedEssentials: List<ZenPreviewTabUi> = emptyList(),
    val spaces: List<ZenPreviewSpaceUi> = emptyList(),
    val bookmarks: List<ZenPreviewBookmarkUi> = emptyList(),
    val bookmarksWritable: Boolean = false,
    val sendTabDevices: List<ZenSendTabDeviceUi> = emptyList(),
    val incomingTabs: List<ZenIncomingTabUi> = emptyList(),
    val currentTabUrl: String? = null,
    val currentTabTitle: String = "",
    val currentTabIsPrivate: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val sessionExpiredNotice: Boolean = false,
)

data class ShellZenSyncCallbacks(
    val onOpenSignIn: () -> Unit = {},
    val onSignOut: () -> Unit = {},
    val onSyncNow: () -> Unit = {},
    val onImportIntoEtched: () -> Unit = {},
    val onSetWritesEnabled: (Boolean) -> Unit = {},
    val onAcknowledgeWritesPaused: () -> Unit = {},
    val onSetSyncBookmarks: (Boolean) -> Unit = {},
    val onSetAutoSync: (Boolean) -> Unit = {},
    val onAddCurrentTabToSpace: (spaceId: String) -> Unit = {},
    val onDeleteSyncedTab: (tabId: String) -> Unit = {},
    val onAddCurrentBookmark: () -> Unit = {},
    val onDeleteSyncedBookmark: (id: String, url: String?) -> Unit = { _, _ -> },
    val onSendCurrentTab: (deviceId: String) -> Unit = {},
    val onOpenIncomingTab: (index: Long) -> Unit = {},
    val onDismissIncomingTab: (index: Long) -> Unit = {},
    val onOpenSplitTabs: (url1: String, url2: String) -> Unit = { _, _ -> },
    val onClearMessages: () -> Unit = {},
)
