// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedDialog
import com.etched.browser.coreui.theme.EtchedUiTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal const val MOZILLA_SYNC_UNOFFICIAL_NOTICE =
    "Mozilla sync in Etched is unofficial, unaffiliated with Mozilla or Zen, and may stop working if Mozilla or Zen changes their services. Sign-in runs inside an isolated page on accounts.firefox.com; Etched never reads or stores your password."

@Composable
fun ZenSyncSettingsScreen(
    state: ZenSyncUiState,
    callbacks: ShellZenSyncCallbacks,
    glassEnabled: Boolean,
    onOpenUrlInNewTab: (String) -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var showEnableWritesConfirm by remember { mutableStateOf(false) }
    var expandedSpaceIds by remember { mutableStateOf(setOf<String>()) }
    var expandedBookmarkIds by remember { mutableStateOf(setOf<String>()) }

    SettingsPageScaffold(
        title = "Mozilla sync",
        glassEnabled = glassEnabled,
        onBack = onBack,
    ) {
        SettingsGlassCard(glassEnabled = glassEnabled) {
            Text(
                text = "Unofficial · May stop working",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.primary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = MOZILLA_SYNC_UNOFFICIAL_NOTICE,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }

        state.errorMessage?.let { err ->
            SettingsGlassCard(glassEnabled = glassEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    ZenActionPill("OK", onClick = callbacks.onClearMessages, primary = false)
                }
            }
        }

        state.statusMessage?.let { msg ->
            SettingsGlassCard(glassEnabled = glassEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    ZenActionPill("OK", onClick = callbacks.onClearMessages, primary = false)
                }
            }
        }

        if (!state.signedIn) {
            SettingsGlassCard(glassEnabled = glassEnabled) {
                Text(
                    text = if (state.sessionExpiredNotice) "Session expired" else "Not signed in",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Initial sync is read-only and saves a local backup before importing anything into Etched. Private tabs are never synced.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                ZenActionPill(
                    label = "Sign in with Mozilla account",
                    onClick = callbacks.onOpenSignIn,
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            return@SettingsPageScaffold
        }

        SettingsGlassCard(glassEnabled = glassEnabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SolarIcon(
                    icon = SolarIcons.PROFILE_USER,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(com.etched.browser.coreui.theme.EtchedUiTokens.ControlIconSize),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.email ?: "Mozilla account",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Last sync: ${formatZenTime(state.lastSyncMs)} · Backup: ${formatZenTime(state.lastBackupMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ZenActionPill(
                    label = if (state.syncing) "Syncing…" else "Sync now",
                    onClick = { if (!state.syncing) callbacks.onSyncNow() },
                    primary = true,
                    enabled = !state.syncing,
                    modifier = Modifier.weight(1f),
                )
                ZenActionPill(
                    label = "Sign out",
                    onClick = { showSignOutConfirm = true },
                    primary = false,
                )
            }
        }

        if (state.writesPausedAfterRestore) {
            SettingsGlassCard(glassEnabled = glassEnabled) {
                Text(
                    text = "Writes paused after restore",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.primary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "A backup was restored on this device. Mozilla sync writes were paused so older data or deletions are not pushed to your account.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ZenActionPill(
                        label = "Re-enable writes",
                        onClick = { showEnableWritesConfirm = true },
                        primary = true,
                        modifier = Modifier.weight(1f),
                    )
                    ZenActionPill(
                        label = "Keep read-only",
                        onClick = callbacks.onAcknowledgeWritesPaused,
                        primary = false,
                    )
                }
            }
        }

        SettingsCategoryLabel("Controls")
        SettingsGroupedCard(glassEnabled = glassEnabled) {
            SettingsGroupSwitchRow(
                icon = SolarIcons.OUTLINE_EDIT,
                title = "Allow writing changes",
                summary = if (state.writesEnabled) "On · Uses conflict checks" else "Off · Read-only preview",
                checked = state.writesEnabled,
                onCheckedChange = { enable ->
                    if (enable) showEnableWritesConfirm = true else callbacks.onSetWritesEnabled(false)
                },
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.BOOKMARK,
                title = "Sync bookmarks",
                summary = if (state.bookmarksWritable) "Writable (v2)" else "Read-only",
                checked = state.syncBookmarks,
                onCheckedChange = callbacks.onSetSyncBookmarks,
            )
            SettingsGroupSwitchRow(
                icon = SolarIcons.RELOAD,
                title = "Auto-sync in background",
                summary = "Every 6 hours & app open when online",
                checked = state.autoSync,
                onCheckedChange = callbacks.onSetAutoSync,
            )
            SettingsGroupRow(
                icon = SolarIcons.DOWNLOAD,
                title = "Import into Etched",
                summary = "Non-destructive merge · creates local backup first",
                showChevron = true,
                onClick = callbacks.onImportIntoEtched,
            )
        }

        if (state.incomingTabs.isNotEmpty()) {
            SettingsCategoryLabel("Incoming tabs")
            SettingsGroupedCard(glassEnabled = glassEnabled) {
                state.incomingTabs.forEach { tab ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tab.title.ifBlank { tab.url },
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = tab.fromDeviceName?.let { "From $it" } ?: "From another device",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        ZenActionPill("Open", onClick = { callbacks.onOpenIncomingTab(tab.index) }, primary = true)
                        ZenActionPill("Dismiss", onClick = { callbacks.onDismissIncomingTab(tab.index) }, primary = false)
                    }
                }
            }
        }

        SettingsCategoryLabel("Send tab to device")
        SettingsGlassCard(glassEnabled = glassEnabled) {
            when {
                state.currentTabIsPrivate -> Text(
                    text = "Private tabs cannot be sent to other devices.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                state.currentTabUrl.isNullOrBlank() || !state.currentTabUrl.startsWith("http") -> Text(
                    text = "Open an http or https page to send it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                state.sendTabDevices.isEmpty() -> Text(
                    text = "No other Send Tab devices found yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.sendTabDevices.forEach { dev ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SolarIcon(
                                icon = SolarIcons.PHONE,
                                contentDescription = null,
                                tint = scheme.primary,
                                modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.name, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
                                if (dev.type.isNotBlank()) {
                                    Text(dev.type, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                                }
                            }
                            ZenActionPill("Send", onClick = { callbacks.onSendCurrentTab(dev.id) }, primary = true)
                        }
                    }
                }
            }
        }

        if (state.sharedEssentials.isNotEmpty()) {
            SettingsCategoryLabel("Shared essentials (${state.sharedEssentials.size})")
            SettingsGlassCard(glassEnabled = glassEnabled) {
                state.sharedEssentials.forEach { t ->
                    PreviewTabRow(t, state.writesEnabled && !state.writesPausedAfterRestore, onOpenUrlInNewTab, callbacks.onDeleteSyncedTab)
                }
            }
        }

        SettingsCategoryLabel("Spaces preview (${state.spaces.size})")
        if (state.spaces.isEmpty()) {
            SettingsGlassCard(glassEnabled = glassEnabled) {
                Text(
                    text = "No synced spaces pulled yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        } else {
            state.spaces.forEach { space ->
                val expanded = space.id in expandedSpaceIds
                SettingsGlassCard(glassEnabled = glassEnabled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
                            .clip(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius))
                            .etchedClickable(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius), onClickLabel = space.name) {
                                expandedSpaceIds = if (expanded) expandedSpaceIds - space.id else expandedSpaceIds + space.id
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(EtchedUiTokens.ControlIconTextGap),
                    ) {
                        SolarIcon(
                            icon = SolarIcons.TABS,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = space.name.ifBlank { "Space" },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurface,
                            )
                            val essPrefix = if (space.essentials.isNotEmpty()) "${space.essentials.size} essentials · " else ""
                            Text(
                                text = "$essPrefix${space.pinnedTabs.size} pinned · ${space.normalTabs.size} tabs · ${space.folders.size} folders · ${space.splits.size} splits",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (expanded) {
                        Spacer(Modifier.height(8.dp))
                        if (state.writesEnabled && !state.writesPausedAfterRestore && !state.currentTabIsPrivate &&
                            state.currentTabUrl?.startsWith("http") == true
                        ) {
                            ZenActionPill(
                                label = "Add current page here",
                                onClick = { callbacks.onAddCurrentTabToSpace(space.id) },
                                primary = false,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        if (space.essentials.isNotEmpty()) {
                            PreviewSectionLabel("Essentials")
                            space.essentials.forEach { t ->
                                PreviewTabRow(t, state.writesEnabled && !state.writesPausedAfterRestore, onOpenUrlInNewTab, callbacks.onDeleteSyncedTab)
                            }
                        }
                        if (space.pinnedTabs.isNotEmpty()) {
                            PreviewSectionLabel("Pinned")
                            space.pinnedTabs.forEach { t ->
                                PreviewTabRow(t, state.writesEnabled && !state.writesPausedAfterRestore, onOpenUrlInNewTab, callbacks.onDeleteSyncedTab)
                            }
                        }
                        if (space.normalTabs.isNotEmpty()) {
                            PreviewSectionLabel("Open tabs")
                            space.normalTabs.forEach { t ->
                                PreviewTabRow(t, state.writesEnabled && !state.writesPausedAfterRestore, onOpenUrlInNewTab, callbacks.onDeleteSyncedTab)
                            }
                        }
                        space.folders.forEach { folder ->
                            PreviewFolderSection(folder, state.writesEnabled && !state.writesPausedAfterRestore, onOpenUrlInNewTab, callbacks.onDeleteSyncedTab)
                        }
                        space.splits.forEach { split ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Split (${split.tabs.size} tabs)",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = scheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                if (split.tabs.size >= 2) {
                                    ZenActionPill(
                                        label = "Open split",
                                        onClick = { callbacks.onOpenSplitTabs(split.tabs[0].url, split.tabs[1].url) },
                                        primary = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.syncBookmarks) {
            SettingsCategoryLabel("Bookmarks preview")
            SettingsGlassCard(glassEnabled = glassEnabled) {
                if (state.writesEnabled && state.bookmarksWritable && !state.writesPausedAfterRestore &&
                    !state.currentTabIsPrivate && state.currentTabUrl?.startsWith("http") == true
                ) {
                    ZenActionPill(
                        label = "Save current page to Mobile Bookmarks",
                        onClick = callbacks.onAddCurrentBookmark,
                        primary = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                }
                if (state.bookmarks.isEmpty()) {
                    Text(
                        text = "No synced bookmarks loaded yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                } else {
                    state.bookmarks.forEach { node ->
                        BookmarkPreviewRow(
                            node = node,
                            expandedIds = expandedBookmarkIds,
                            canDelete = state.writesEnabled && state.bookmarksWritable && !state.writesPausedAfterRestore,
                            onToggleExpand = { id ->
                                expandedBookmarkIds = if (id in expandedBookmarkIds) expandedBookmarkIds - id else expandedBookmarkIds + id
                            },
                            onOpenUrl = onOpenUrlInNewTab,
                            onDelete = callbacks.onDeleteSyncedBookmark,
                            depth = 0,
                        )
                    }
                }
            }
        }
    }

    if (showSignOutConfirm) {
        EtchedDialog(
            title = "Sign out of Mozilla Sync?",
            message = "Local tokens, keys, Send Tab state, and cached remote previews will be wiped from this device. Your local Etched bookmarks and tabs remain intact.",
            confirmLabel = "Sign out",
            dismissLabel = "Cancel",
            isDestructive = true,
            onConfirm = {
                showSignOutConfirm = false
                callbacks.onSignOut()
            },
            onDismiss = { showSignOutConfirm = false },
        )
    }

    if (showEnableWritesConfirm) {
        val msg = if (state.writesPausedAfterRestore) {
            "A backup was recently restored on this device. Re-enabling writes allows Mozilla sync to upload future edits. Existing local or remote data is never deleted automatically."
        } else {
            "Edits you trigger in Mozilla sync will be uploaded with strict version and conflict checks. Existing local or remote data is never deleted automatically."
        }
        EtchedDialog(
            title = "Enable remote writes?",
            message = msg,
            confirmLabel = "Enable writes",
            dismissLabel = "Keep read-only",
            onConfirm = {
                showEnableWritesConfirm = false
                callbacks.onSetWritesEnabled(true)
            },
            onDismiss = { showEnableWritesConfirm = false },
        )
    }
}

@Composable
private fun PreviewSectionLabel(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
    )
}

@Composable
private fun PreviewTabRow(
    tab: ZenPreviewTabUi,
    canDelete: Boolean,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
            .clip(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius))
            .etchedClickable(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius), onClickLabel = tab.title) { onOpen(tab.url) }
            .padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = tab.title.ifBlank { tab.url },
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (canDelete) {
            com.etched.browser.coreui.components.EtchedRoundButton(
                icon = SolarIcons.OUTLINE_TRASH,
                contentDescription = "Delete",
                tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                contentColor = scheme.error,
                onClick = { onDelete(tab.id) },
            )
        }
    }
}

@Composable
private fun PreviewFolderSection(
    folder: ZenPreviewFolderUi,
    canDelete: Boolean,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val liveSuffix = folder.liveType?.let { " (Live: $it)" }.orEmpty()
    Text(
        text = "${folder.name.ifBlank { "Folder" }}$liveSuffix",
        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
        color = scheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
    )
    folder.tabs.forEach { t ->
        PreviewTabRow(t, canDelete, onOpen, onDelete)
    }
    folder.subfolders.forEach { sub ->
        PreviewFolderSection(sub, canDelete, onOpen, onDelete)
    }
}

@Composable
private fun BookmarkPreviewRow(
    node: ZenPreviewBookmarkUi,
    expandedIds: Set<String>,
    canDelete: Boolean,
    onToggleExpand: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onDelete: (String, String?) -> Unit,
    depth: Int,
) {
    val scheme = MaterialTheme.colorScheme
    val indent = (depth * 14).dp
    if (node.isSeparator) {
        Text(
            text = "—",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = indent, top = 2.dp, bottom = 2.dp),
        )
        return
    }
    val expanded = node.id in expandedIds
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = indent)
            .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
            .clip(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius))
            .etchedClickable(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius), onClickLabel = node.title) {
                if (node.isFolder) onToggleExpand(node.id) else node.url?.let(onOpenUrl)
            }
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SolarIcon(
            icon = if (node.isFolder) SolarIcons.BOOKMARK else SolarIcons.GLOBE,
            contentDescription = null,
            tint = if (node.isFolder) scheme.primary else scheme.onSurfaceVariant,
            modifier = Modifier.size(com.etched.browser.coreui.theme.EtchedUiTokens.ControlIconSize),
        )
        Text(
            text = node.title.ifBlank { node.url ?: "Bookmark" },
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!node.isFolder && canDelete) {
            com.etched.browser.coreui.components.EtchedRoundButton(
                icon = SolarIcons.OUTLINE_TRASH,
                contentDescription = "Delete",
                tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                contentColor = scheme.error,
                onClick = { onDelete(node.id, node.url) },
            )
        }
    }
    if (node.isFolder && expanded) {
        node.children.forEach { child ->
            BookmarkPreviewRow(child, expandedIds, canDelete, onToggleExpand, onOpenUrl, onDelete, depth + 1)
        }
    }
}

@Composable
private fun ZenActionPill(
    label: String,
    onClick: () -> Unit,
    primary: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    com.etched.browser.coreui.components.EtchedActionPill(
        label = label,
        tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
        style = if (primary) com.etched.browser.coreui.components.EtchedPillStyle.PRIMARY else com.etched.browser.coreui.components.EtchedPillStyle.SECONDARY,
        enabled = enabled,
        onClick = onClick,
        modifier = modifier,
    )
}

private fun formatZenTime(epochMs: Long): String {
    if (epochMs <= 0L) return "never"
    return SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(epochMs))
}
