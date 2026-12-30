// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Petal (https://github.com/shreyagarwal72/petal), GPL-3.0-or-later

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
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.sync.AvailableBackupItem
import com.etched.browser.browser.sync.BackendSyncState
import com.etched.browser.browser.sync.BackupSchedule
import com.etched.browser.browser.sync.DifferentVaultPrompt
import com.etched.browser.browser.sync.PassphraseStrength
import com.etched.browser.browser.sync.RestoreDeviceCandidate
import com.etched.browser.browser.sync.RestoreDevicePrompt
import com.etched.browser.browser.sync.RestoreMode
import com.etched.browser.browser.sync.SyncBackendKind
import com.etched.browser.browser.sync.SyncCrypto
import com.etched.browser.browser.sync.SyncExtensionEntry
import com.etched.browser.browser.sync.SyncFolderInspectResult
import com.etched.browser.browser.sync.BackupWebAppEntry
import com.etched.browser.browser.sync.SyncStatusKind
import com.etched.browser.browser.sync.SyncUiState
import com.etched.browser.browser.sync.ValidatedBackupPreview
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedDialog
import com.etched.browser.coreui.theme.EtchedThemeTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal const val SYNC_TURN_OFF_WARNING =
    "Bookmarks, shortcuts, and history on this device stay intact, and your encrypted backup files on this destination are left untouched."

data class SyncWebDavTestUiResult(
    val ok: Boolean,
    val hasExistingVault: Boolean = false,
    val message: String,
)

data class ShellSyncCallbacks(
    val onSetBackendKind: (SyncBackendKind) -> Unit = {},
    val onPickFolder: () -> Unit = {},
    val onCompleteSetup: (passphrase: String, onDone: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    val onAttachFolder: (onDone: (String?) -> Unit) -> Unit = { cb -> cb(null) },
    val onTestWebDav: (url: String, username: String, password: String, onDone: (SyncWebDavTestUiResult) -> Unit) -> Unit = { _, _, _, cb ->
        cb(SyncWebDavTestUiResult(false, message = "WebDAV unavailable"))
    },
    val onCompleteWebDavSetup: (passphrase: String, onDone: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    val onAttachWebDav: (onDone: (String?) -> Unit) -> Unit = { cb -> cb(null) },
    val onUnlockPassphrase: (passphrase: String, onDone: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    val onUnlockDifferentVault: (passphrase: String, onDone: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    val onConfirmMergeDifferentVault: (onDone: (String?) -> Unit) -> Unit = { cb -> cb(null) },
    val onCancelDifferentVault: () -> Unit = {},
    val onConfirmRestoreDevice: (deviceId: String?, onDone: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    val onCancelRestoreJoin: () -> Unit = {},
    val onPreviewFolderRestore: (passphrase: String, onDone: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    val onPreviewWebDavRestore: (passphrase: String, onDone: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    val onInstallRestoredExtensions: (List<SyncExtensionEntry>) -> Unit = {},
    val onDismissExtensionRestore: () -> Unit = {},
    val onPinRestoredShortcut: (BackupWebAppEntry) -> Unit = {},
    val onDismissShortcutRestore: () -> Unit = {},
    val onClearRestoreSummary: () -> Unit = {},
    val onClearNotice: () -> Unit = {},
    val onRemoveDevice: (deviceId: String, onDone: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    val onChangePassphrase: (oldPass: String, newPass: String, onDone: (String?) -> Unit) -> Unit = { _, _, cb -> cb(null) },
    val onSyncNow: () -> Unit = {},
    val onSetToggle: (key: String, value: Boolean) -> Unit = { _, _ -> },
    val onSetDeviceName: (name: String) -> Unit = {},
    val onSendTabToDevice: (deviceId: String) -> Unit = {},
    val onConsumeIncomingTab: (id: String) -> Unit = {},
    val onDismissIncomingTab: (id: String) -> Unit = {},
    val onDisconnectBackend: (kind: SyncBackendKind, deleteRemote: Boolean, onDone: (String?) -> Unit) -> Unit = { _, _, cb -> cb(null) },
    val onTurnOff: (deleteRemote: Boolean, onDone: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    val onBackupNow: (onDone: (String?) -> Unit) -> Unit = { cb -> cb(null) },
    val onBackupBackendNow: (kind: SyncBackendKind, onDone: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    val onRefreshBackups: () -> Unit = {},
    val onSetBackupSchedule: (BackupSchedule) -> Unit = {},
    val onSetKeepLastN: (Int) -> Unit = {},
    val onInspectBackupsForRestore: (kind: SyncBackendKind, passphrase: String, onDone: (Result<List<AvailableBackupItem>>) -> Unit) -> Unit = { _, _, cb ->
        cb(Result.failure(IllegalStateException("Restore unavailable")))
    },
    val onValidateBackupForPreview: (item: AvailableBackupItem, onDone: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    val onConfirmApplyValidatedRestore: (mode: RestoreMode, linkDestination: Boolean, onDone: (String?) -> Unit) -> Unit = { _, _, cb -> cb(null) },
    val onCancelValidatedRestore: () -> Unit = {},
    val pendingFolderInspect: SyncFolderInspectResult? = null,
    val onClearPendingFolder: () -> Unit = {},
    val zenSyncState: ZenSyncUiState = ZenSyncUiState(),
    val zenSyncCallbacks: ShellZenSyncCallbacks = ShellZenSyncCallbacks(),
    val zenSignInOverlaySlot: (@Composable () -> Unit)? = null,
)

@Composable
fun SyncSettingsScreen(
    syncState: SyncUiState,
    callbacks: ShellSyncCallbacks,
    glassEnabled: Boolean,
    onOpenUrlInNewTab: (String) -> Unit,
    zenSyncSignedIn: Boolean = false,
    onOpenZenSync: () -> Unit = {},
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var showChangePassDialog by remember { mutableStateOf(false) }
    var disconnectTarget by remember { mutableStateOf<SyncBackendKind?>(null) }
    var deleteRemoteTarget by remember { mutableStateOf<SyncBackendKind?>(null) }
    var unlockPass by remember { mutableStateOf("") }
    var unlockErr by remember { mutableStateOf<String?>(null) }
    var reconnectWebDavForm by remember { mutableStateOf(false) }
    var backupListErr by remember { mutableStateOf<String?>(null) }
    var validatingBackupId by remember { mutableStateOf<String?>(null) }

    val anyEnabled = syncState.anyEnabled
    val folderState = syncState.backendState(SyncBackendKind.FOLDER)
    val webDavState = syncState.backendState(SyncBackendKind.WEBDAV)

    androidx.compose.runtime.LaunchedEffect(anyEnabled, syncState.status) {
        if (anyEnabled && syncState.status == SyncStatusKind.READY) {
            callbacks.onRefreshBackups()
        }
    }

    SettingsPageScaffold(
        title = "Backup & restore",
        glassEnabled = glassEnabled,
        onBack = onBack,
    ) {
        syncState.noticeMessage?.let { notice ->
            SettingsGlassCard(glassEnabled = glassEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    SyncSecondaryPillButton("OK", onClick = callbacks.onClearNotice)
                }
            }
        }

        if (!anyEnabled) {
            SettingsGlassCard(glassEnabled = glassEnabled) {
                Text(
                    text = "Encrypted snapshots",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.primary,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Save versioned, AES-256-GCM encrypted backups to a Local folder or WebDAV server. Includes bookmarks, history, tabs, spaces, profiles, settings, permissions, and web apps. Never includes private tabs, cookies, logins, passwords, or Mozilla tokens.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        } else {
            SettingsGlassCard(glassEnabled = glassEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (syncState.syncing) "Backing up…" else (syncState.statusMessage ?: "Backup ready"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                        )
                        val activeCount = listOf(folderState.enabled, webDavState.enabled).count { it }
                        val lastTime = maxOf(syncState.lastBackupMs, syncState.lastSyncMs)
                        Text(
                            text = "$activeCount ${if (activeCount == 1) "destination" else "destinations"} · Last backup ${formatSyncTime(lastTime)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.size(8.dp))
                    if (syncState.status != SyncStatusKind.NEEDS_PASSPHRASE) {
                        SyncPrimaryPillButton(
                            label = if (syncState.syncing) "Backing up…" else "Back up now",
                            enabled = !syncState.syncing,
                            onClick = { callbacks.onBackupNow { err -> backupListErr = err } },
                        )
                    }
                }
                if (syncState.status == SyncStatusKind.NEEDS_PASSPHRASE) {
                    Spacer(Modifier.height(10.dp))
                    SyncPassphraseField(
                        value = unlockPass,
                        onValueChange = { unlockPass = it; unlockErr = null },
                        placeholder = "Enter backup passphrase",
                    )
                    unlockErr?.let { errMsg ->
                        Spacer(Modifier.height(6.dp))
                        Text(errMsg, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                    }
                    Spacer(Modifier.height(10.dp))
                    SyncPrimaryPillButton(
                        label = "Unlock backups",
                        enabled = unlockPass.length >= SyncCrypto.MIN_PASSPHRASE_LENGTH,
                    ) {
                        callbacks.onUnlockPassphrase(unlockPass) { err ->
                            unlockErr = err
                            if (err == null) unlockPass = ""
                        }
                    }
                }
            }
        }

        SettingsCategoryLabel("Local backup")
        SyncFolderBackendCard(
            state = folderState,
            hasActiveVault = anyEnabled,
            pendingFolder = callbacks.pendingFolderInspect,
            glassEnabled = glassEnabled,
            onPickFolder = callbacks.onPickFolder,
            onClearPendingFolder = callbacks.onClearPendingFolder,
            onCompleteSetup = callbacks.onCompleteSetup,
            onAttachFolder = callbacks.onAttachFolder,
            onFixAccess = callbacks.onPickFolder,
            onDisconnect = { disconnectTarget = SyncBackendKind.FOLDER },
            onDeleteRemote = { deleteRemoteTarget = SyncBackendKind.FOLDER },
        )

        SettingsCategoryLabel("WebDAV backup")
        SyncWebDavBackendCard(
            state = webDavState,
            hasActiveVault = anyEnabled,
            showReconnectForm = reconnectWebDavForm,
            glassEnabled = glassEnabled,
            onTestWebDav = callbacks.onTestWebDav,
            onCompleteWebDavSetup = { pass, done ->
                callbacks.onCompleteWebDavSetup(pass) { err ->
                    if (err == null) reconnectWebDavForm = false
                    done(err)
                }
            },
            onAttachWebDav = { done ->
                callbacks.onAttachWebDav { err ->
                    if (err == null) reconnectWebDavForm = false
                    done(err)
                }
            },
            onFixAccess = { reconnectWebDavForm = true },
            onDisconnect = { disconnectTarget = SyncBackendKind.WEBDAV },
            onDeleteRemote = { deleteRemoteTarget = SyncBackendKind.WEBDAV },
        )

        if (anyEnabled) {
            SettingsCategoryLabel("Schedule & retention")
            SettingsGroupedCard(glassEnabled = glassEnabled) {
                val scheduleHelper = when (syncState.backupSchedule) {
                    BackupSchedule.MANUAL -> "Backups run only when you tap Back up now."
                    BackupSchedule.DAILY -> "Creates an encrypted snapshot automatically once a day."
                    BackupSchedule.WEEKLY -> "Creates an encrypted snapshot automatically once a week."
                }
                SettingsExpandingPill(
                    title = "Schedule",
                    options = listOf(
                        BackupSchedule.MANUAL to "Manual",
                        BackupSchedule.DAILY to "Daily",
                        BackupSchedule.WEEKLY to "Weekly",
                    ),
                    selected = syncState.backupSchedule,
                    helperText = scheduleHelper,
                    onSelect = callbacks.onSetBackupSchedule,
                )
                val keepOptions = listOf(3, 5, 10)
                val selectedKeep = if (syncState.keepLastN in keepOptions) syncState.keepLastN else 5
                SettingsExpandingPill(
                    title = "Keep last backups",
                    options = keepOptions.map { it to "$it" },
                    selected = selectedKeep,
                    helperText = "Older backups are pruned only after a new backup is verified. Legacy sync data is never deleted.",
                    onSelect = callbacks.onSetKeepLastN,
                )
                SettingsGroupRow(
                    icon = SolarIcons.LOCK,
                    title = "Change passphrase",
                    summary = "Updates active backup destinations",
                    showChevron = true,
                    onClick = { showChangePassDialog = true },
                )
            }

            SettingsCategoryLabel("Available backups")
            SettingsGlassCard(glassEnabled = glassEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Restore a snapshot",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                        )
                        Text(
                            text = "Validates integrity before previewing or restoring.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    SyncSecondaryPillButton(
                        label = if (syncState.loadingBackups) "Loading…" else "Refresh",
                        onClick = {
                            backupListErr = null
                            callbacks.onRefreshBackups()
                        },
                    )
                }
                backupListErr?.let { err ->
                    Spacer(Modifier.height(6.dp))
                    Text(err, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                }
                Spacer(Modifier.height(8.dp))
                if (syncState.availableBackups.isEmpty()) {
                    Text(
                        text = if (syncState.loadingBackups) "Checking backup destinations…" else "No backups found yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        syncState.availableBackups.forEach { item ->
                            val isChecking = validatingBackupId == item.id
                            val sizeSuffix = if (item.sizeBytes > 0L) " · ${formatBackupSize(item.sizeBytes)}" else ""
                            val sourceLabel = if (item.backendKind == SyncBackendKind.WEBDAV) "WebDAV" else "Local"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(EtchedThemeTokens.colors.dockFill)
                                    .etchedClickable(RoundedCornerShape(14.dp), onClickLabel = "Preview ${item.label}") {
                                        if (validatingBackupId != null) return@etchedClickable
                                        validatingBackupId = item.id
                                        backupListErr = null
                                        callbacks.onValidateBackupForPreview(item) { err ->
                                            validatingBackupId = null
                                            if (err != null) backupListErr = err
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                SolarIcon(
                                    icon = SolarIcons.DOWNLOAD,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.label,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = scheme.onSurface,
                                    )
                                    Text(
                                        text = "$sourceLabel · ${formatSyncTime(item.createdAtMs)}$sizeSuffix",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = if (isChecking) "Checking…" else "Restore",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            SettingsGlassCard(glassEnabled = glassEnabled) {
                Text(
                    text = "Logins, cookies, passwords, private tabs, and Mozilla tokens are never backed up. If you forget your passphrase, you must create a new backup vault.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }

    syncState.validatedRestorePreview?.let { preview ->
        BackupRestorePreviewDialog(
            preview = preview,
            zenSyncSignedIn = zenSyncSignedIn,
            restoring = syncState.restoring,
            onConfirm = { mode, onErr ->
                callbacks.onConfirmApplyValidatedRestore(mode, false, onErr)
            },
            onDismiss = callbacks.onCancelValidatedRestore,
        )
    }

    if (showChangePassDialog) {
        var oldPass by remember { mutableStateOf("") }
        var newPass by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        EtchedDialog(
            title = "Change passphrase",
            confirmLabel = "Update",
            dismissLabel = "Cancel",
            onConfirm = {
                callbacks.onChangePassphrase(oldPass, newPass) { msg ->
                    if (msg == null) showChangePassDialog = false else err = msg
                }
            },
            onDismiss = { showChangePassDialog = false },
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SyncPassphraseField(oldPass, { oldPass = it; err = null }, "Current passphrase")
                    SyncPassphraseField(newPass, { newPass = it; err = null }, "New passphrase (min 8 chars)")
                    err?.let { errMsg ->
                        Text(errMsg, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                    }
                }
            },
        )
    }

    disconnectTarget?.let { kind ->
        val name = kind.uiLabel()
        EtchedDialog(
            title = "Disconnect $name backup?",
            message = SYNC_TURN_OFF_WARNING,
            confirmLabel = "Disconnect",
            dismissLabel = "Cancel",
            onConfirm = {
                disconnectTarget = null
                callbacks.onDisconnectBackend(kind, false) {}
            },
            onDismiss = { disconnectTarget = null },
        )
    }

    deleteRemoteTarget?.let { kind ->
        val name = kind.uiLabel()
        EtchedDialog(
            title = "Delete $name remote backups?",
            message = "This permanently deletes EtchedSync backups from $name only. Other destinations and data on this phone stay intact.",
            confirmLabel = "Delete & disconnect",
            dismissLabel = "Cancel",
            onConfirm = {
                deleteRemoteTarget = null
                callbacks.onDisconnectBackend(kind, true) {}
            },
            onDismiss = { deleteRemoteTarget = null },
        )
    }

    syncState.differentVaultPrompt?.let { prompt ->
        DifferentVaultDialog(
            prompt = prompt,
            onUnlock = callbacks.onUnlockDifferentVault,
            onConfirmMerge = callbacks.onConfirmMergeDifferentVault,
            onCancel = callbacks.onCancelDifferentVault,
        )
    }

    syncState.restorePrompt?.let { prompt ->
        RestoreDeviceDialog(
            prompt = prompt,
            onRestore = callbacks.onConfirmRestoreDevice,
            onCancel = callbacks.onCancelRestoreJoin,
        )
    }

    syncState.restoreSummary?.let { summary ->
        EtchedDialog(
            title = if (summary.usedFullSnapshot) "Restore complete" else "Sync restore complete",
            confirmLabel = "Done",
            dismissLabel = null,
            onConfirm = callbacks.onClearRestoreSummary,
            onDismiss = callbacks.onClearRestoreSummary,
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (summary.restoredItems.isNotEmpty()) {
                        Text(
                            text = "Restored",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.primary,
                        )
                        summary.restoredItems.forEach { item ->
                            Text("• $item", style = MaterialTheme.typography.bodySmall, color = scheme.onSurface)
                        }
                    }
                    if (summary.skippedItems.isNotEmpty()) {
                        Text(
                            text = "Skipped",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurfaceVariant,
                        )
                        summary.skippedItems.forEach { item ->
                            Text("• $item", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        }
                    }
                    Text(
                        text = summary.excludedNotice,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            },
        )
    }

    if (syncState.shortcutRestorePrompt.isNotEmpty() && syncState.restorePrompt == null && syncState.restoreSummary == null && syncState.extensionRestorePrompt.isEmpty()) {
        EtchedDialog(
            title = "Pin restored app shortcuts",
            confirmLabel = "Done",
            dismissLabel = null,
            onConfirm = callbacks.onDismissShortcutRestore,
            onDismiss = callbacks.onDismissShortcutRestore,
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Android asks for confirmation before pinning each home-screen shortcut. Tap any app below to pin it now.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    syncState.shortcutRestorePrompt.take(12).forEach { wa ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(EtchedThemeTokens.colors.dockFill)
                                .etchedClickable(RoundedCornerShape(14.dp), onClickLabel = "Pin ${wa.name}") {
                                    callbacks.onPinRestoredShortcut(wa)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = wa.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = scheme.onSurface,
                            )
                            Text(
                                text = "Pin",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.primary,
                            )
                        }
                    }
                }
            },
        )
    }

    if (syncState.extensionRestorePrompt.isNotEmpty() && syncState.restorePrompt == null && syncState.restoreSummary == null) {
        ExtensionRestoreDialog(
            extensions = syncState.extensionRestorePrompt,
            onInstallSelected = callbacks.onInstallRestoredExtensions,
            onSkip = callbacks.onDismissExtensionRestore,
        )
    }
}

@Composable
internal fun BackupRestorePreviewDialog(
    preview: ValidatedBackupPreview,
    zenSyncSignedIn: Boolean,
    restoring: Boolean,
    onConfirm: (RestoreMode, onError: (String?) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var mode by remember { mutableStateOf(RestoreMode.MERGE) }
    var working by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val c = preview.counts
    val sourceLabel = if (preview.item.backendKind == SyncBackendKind.WEBDAV) "WebDAV" else "Local folder"

    EtchedDialog(
        title = "Restore backup",
        confirmLabel = if (working || restoring) "Restoring…" else "Restore backup",
        dismissLabel = "Cancel",
        onConfirm = {
            if (working || restoring) return@EtchedDialog
            working = true
            err = null
            onConfirm(mode) { msg ->
                working = false
                err = msg
            }
        },
        onDismiss = { if (!working && !restoring) onDismiss() },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${preview.item.label} · $sourceLabel · ${formatSyncTime(preview.item.createdAtMs)}",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                )
                Text(
                    text = "${c.bookmarks} bookmarks · ${c.history} history · ${c.openTabs} tabs · ${c.profiles} profiles · ${c.spaces} spaces · ${c.settings} settings · ${c.webApps} web apps",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                preview.warnings.forEach { w ->
                    Text(w, style = MaterialTheme.typography.bodySmall, color = scheme.primary)
                }
                SettingsExpandingPill(
                    title = "Restore mode",
                    options = listOf(
                        RestoreMode.MERGE to "Merge",
                        RestoreMode.REPLACE to "Replace",
                    ),
                    selected = mode,
                    helperText = if (mode == RestoreMode.MERGE) {
                        "Keeps existing data and adds items from this backup."
                    } else {
                        "Replaces non-private local data with this backup."
                    },
                    onSelect = { mode = it },
                )
                Text(
                    text = "An automatic local safety backup is saved first. Cookies, logins, passwords, private tabs, and page form data are not restored.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                if (zenSyncSignedIn) {
                    Text(
                        text = "Mozilla sync writes will be paused after restore until you review and re-enable them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.primary,
                    )
                }
                err?.takeIf { it.isNotBlank() }?.let { errMsg ->
                    Text(errMsg, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                }
            }
        },
    )
}

@Composable
private fun RestoreDeviceDialog(
    prompt: RestoreDevicePrompt,
    onRestore: (deviceId: String?, onDone: (String?) -> Unit) -> Unit,
    onCancel: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var working by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val matched = prompt.matchedCandidate

    if (matched != null) {
        val backupLine = if (matched.backedUpAtMs > 0L) {
            "Last backup ${formatSyncTime(matched.backedUpAtMs)}"
        } else {
            "Last seen ${formatSyncTime(matched.lastSeenMs)}"
        }
        val tabNote = when {
            matched.hasFullBackup && matched.lastTabs.isNotEmpty() -> "${matched.lastTabs.size} open ${if (matched.lastTabs.size == 1) "tab" else "tabs"}, profiles, settings, permissions & history will be restored."
            !matched.hasFullBackup && matched.syncToggles?.openTabs == false -> "Older backup has no full snapshot and open-tab sync was off."
            matched.lastTabs.isNotEmpty() -> "${matched.lastTabs.size} open ${if (matched.lastTabs.size == 1) "tab" else "tabs"} will reopen lazily."
            else -> "Bookmarks, history, shortcuts, and settings will be restored."
        }
        val extNote = if (matched.extensions.isNotEmpty()) {
            " ${matched.extensions.size} AMO ${if (matched.extensions.size == 1) "extension" else "extensions"} will be offered after restore."
        } else {
            ""
        }
        EtchedDialog(
            title = "Restore everything",
            confirmLabel = if (working) "Restoring…" else "Restore everything",
            dismissLabel = "Just link and merge",
            onConfirm = {
                if (working) return@EtchedDialog
                working = true
                err = null
                onRestore(matched.deviceId) { msg ->
                    working = false
                    err = msg
                }
            },
            onDismiss = {
                if (working) return@EtchedDialog
                working = true
                onRestore(null) { msg ->
                    working = false
                    if (msg != null) err = msg else onCancel()
                }
            },
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${matched.deviceName} · $backupLine",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                    )
                    Text(
                        text = "$tabNote$extNote Android shortcuts ask for confirmation per pin. Cookies, logins, passwords, private tabs, and form data do not come back.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    err?.takeIf { it.isNotBlank() }?.let { errMsg ->
                        Text(errMsg, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                    }
                }
            },
        )
    } else {
        val defaultCandId = remember(prompt.candidates) {
            prompt.candidates.maxByOrNull { maxOf(it.backedUpAtMs, it.lastSeenMs) }?.deviceId
        }
        var selectedCandId by remember(prompt.candidates) { mutableStateOf(defaultCandId) }
        EtchedDialog(
            title = "Restore everything",
            confirmLabel = if (working) "Restoring…" else "Restore everything",
            dismissLabel = "Just link and merge",
            onConfirm = {
                if (working) return@EtchedDialog
                working = true
                err = null
                onRestore(selectedCandId) { msg ->
                    working = false
                    err = msg
                }
            },
            onDismiss = {
                if (working) return@EtchedDialog
                working = true
                onRestore(null) { msg ->
                    working = false
                    if (msg != null) err = msg else onCancel()
                }
            },
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "This device gets its own identity. Pick which backup's tabs and device settings to restore, or just link and merge. Cookies, logins, passwords, private tabs, and form data do not come back.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    prompt.candidates.take(8).forEach { cand ->
                        val isSelected = cand.deviceId == selectedCandId
                        RestoreCandidateRow(
                            candidate = cand,
                            selected = isSelected,
                            enabled = !working,
                            onClick = { selectedCandId = cand.deviceId },
                        )
                    }
                    err?.takeIf { it.isNotBlank() }?.let { errMsg ->
                        Text(errMsg, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                    }
                }
            },
        )
    }
}

@Composable
private fun RestoreCandidateRow(
    candidate: RestoreDeviceCandidate,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val rowBg = if (selected) scheme.primaryContainer.copy(alpha = 0.55f) else tokens.dockFill
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(rowBg)
            .then(
                if (enabled) {
                    Modifier.etchedClickable(RoundedCornerShape(14.dp), onClickLabel = "Select ${candidate.deviceName}", onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SolarIcon(
            icon = SolarIcons.PHONE,
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(candidate.deviceName, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = scheme.onSurface)
            val tabInfo = when {
                candidate.hasFullBackup && candidate.lastTabs.isNotEmpty() -> "${candidate.lastTabs.size} saved ${if (candidate.lastTabs.size == 1) "tab" else "tabs"}"
                !candidate.hasFullBackup && candidate.syncToggles?.openTabs == false -> "Tab sync was off"
                candidate.lastTabs.isNotEmpty() -> "${candidate.lastTabs.size} saved ${if (candidate.lastTabs.size == 1) "tab" else "tabs"}"
                else -> "No saved tabs"
            }
            val timeInfo = if (candidate.backedUpAtMs > 0L) {
                "Last backup ${formatSyncTime(candidate.backedUpAtMs)}"
            } else {
                "Last seen ${formatSyncTime(candidate.lastSeenMs)}"
            }
            Text(
                text = "$timeInfo · $tabInfo",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        if (selected) {
            SolarIcon(
                icon = SolarIcons.CHECK,
                contentDescription = "Selected",
                tint = scheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ExtensionRestoreDialog(
    extensions: List<SyncExtensionEntry>,
    onInstallSelected: (List<SyncExtensionEntry>) -> Unit,
    onSkip: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    var selectedIds by remember(extensions) { mutableStateOf(extensions.map { it.id }.toSet()) }

    EtchedDialog(
        title = "Reinstall previous extensions?",
        confirmLabel = "Install selected",
        dismissLabel = "Skip",
        onConfirm = {
            onInstallSelected(extensions.filter { it.id in selectedIds })
        },
        onDismiss = onSkip,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Only add-ons from addons.mozilla.org are installed after you confirm. Logins, cookies, passwords, and extension data do not come back.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                extensions.take(20).forEach { ext ->
                    val checked = ext.id in selectedIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(tokens.dockFill)
                            .etchedClickable(RoundedCornerShape(12.dp), onClickLabel = ext.name) {
                                selectedIds = if (checked) selectedIds - ext.id else selectedIds + ext.id
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = if (checked) "✓" else "○",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (checked) scheme.primary else scheme.onSurfaceVariant,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ext.name, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
                            Text(ext.id, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun SyncFolderBackendCard(
    state: BackendSyncState,
    hasActiveVault: Boolean,
    pendingFolder: SyncFolderInspectResult?,
    glassEnabled: Boolean,
    onPickFolder: () -> Unit,
    onClearPendingFolder: () -> Unit,
    onCompleteSetup: (String, (String?) -> Unit) -> Unit,
    onAttachFolder: ((String?) -> Unit) -> Unit,
    onFixAccess: () -> Unit,
    onDisconnect: () -> Unit,
    onDeleteRemote: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var linking by remember { mutableStateOf(false) }
    var linkErr by remember { mutableStateOf<String?>(null) }

    SettingsGlassCard(glassEnabled = glassEnabled) {
        BackendCardHeader(title = "Folder", state = state)
        Spacer(Modifier.height(6.dp))
        if (state.enabled) {
            BackendActiveBody(
                state = state,
                fixLabel = if (state.status == SyncStatusKind.FOLDER_ACCESS_LOST) "Re-select folder" else null,
                onFix = onFixAccess,
                onDisconnect = onDisconnect,
                onDeleteRemote = onDeleteRemote,
            )
        } else if (pendingFolder == null) {
            Text(
                text = "Syncthing, Nextcloud, Drive, SD card, or USB folder.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            SyncPrimaryPillButton(
                label = if (hasActiveVault) "Add folder" else "Pick backup folder",
                onClick = onPickFolder,
            )
        } else if (hasActiveVault) {
            Text(
                text = "Folder: ${pendingFolder.folderName}",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface,
            )
            Text(
                text = when {
                    pendingFolder.error != null -> pendingFolder.error.orEmpty()
                    pendingFolder.isDifferentVault -> "Different sync vault found. Its files stay untouched unless you confirm merging."
                    pendingFolder.hasExistingVault -> "Same sync vault found — ready to link."
                    else -> "Empty folder — will be initialized with your current vault identity."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (pendingFolder.error != null) scheme.error else scheme.onSurfaceVariant,
            )
            linkErr?.let { errMsg ->
                Spacer(Modifier.height(4.dp))
                Text(errMsg, style = MaterialTheme.typography.bodySmall, color = scheme.error)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SyncPrimaryPillButton(
                    label = when {
                        linking -> "Checking…"
                        pendingFolder.isDifferentVault -> "Inspect vault"
                        else -> "Link folder"
                    },
                    enabled = !linking && pendingFolder.error == null && !pendingFolder.stillSyncing,
                ) {
                    linking = true
                    linkErr = null
                    onAttachFolder { err ->
                        linking = false
                        linkErr = err
                    }
                }
                SyncSecondaryPillButton("Change folder") {
                    linkErr = null
                    onClearPendingFolder()
                    onPickFolder()
                }
            }
        } else {
            SyncSetupPassphraseForm(
                folder = pendingFolder,
                onChangeFolder = {
                    onClearPendingFolder()
                    onPickFolder()
                },
                onCompleteSetup = onCompleteSetup,
            )
        }
    }
}

@Composable
private fun SyncWebDavBackendCard(
    state: BackendSyncState,
    hasActiveVault: Boolean,
    showReconnectForm: Boolean,
    glassEnabled: Boolean,
    onTestWebDav: (String, String, String, (SyncWebDavTestUiResult) -> Unit) -> Unit,
    onCompleteWebDavSetup: (String, (String?) -> Unit) -> Unit,
    onAttachWebDav: ((String?) -> Unit) -> Unit,
    onFixAccess: () -> Unit,
    onDisconnect: () -> Unit,
    onDeleteRemote: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var webDavUrl by remember { mutableStateOf("") }
    var webDavUser by remember { mutableStateOf("") }
    var webDavPass by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<SyncWebDavTestUiResult?>(null) }
    var linking by remember { mutableStateOf(false) }
    var linkErr by remember { mutableStateOf<String?>(null) }

    SettingsGlassCard(glassEnabled = glassEnabled) {
        BackendCardHeader(title = "WebDAV", state = state)
        Spacer(Modifier.height(6.dp))
        if (state.enabled && !showReconnectForm) {
            BackendActiveBody(
                state = state,
                fixLabel = if (state.status == SyncStatusKind.FOLDER_ACCESS_LOST) "Reconnect WebDAV" else null,
                onFix = onFixAccess,
                onDisconnect = onDisconnect,
                onDeleteRemote = onDeleteRemote,
            )
        } else {
            val tested = testResult
            if (tested?.ok == true) {
                if (hasActiveVault) {
                    Text(
                        text = if (tested.hasExistingVault) {
                            "Existing sync vault detected on server. Linking verifies whether it matches your active vault."
                        } else {
                            "Server ready — will initialize with your current vault identity."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    linkErr?.let { errMsg ->
                        Spacer(Modifier.height(4.dp))
                        Text(errMsg, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SyncPrimaryPillButton(
                            label = if (linking) "Linking…" else "Link WebDAV",
                            enabled = !linking,
                        ) {
                            linking = true
                            linkErr = null
                            onAttachWebDav { err ->
                                linking = false
                                linkErr = err
                            }
                        }
                        SyncSecondaryPillButton("Change server") {
                            linkErr = null
                            testResult = null
                        }
                    }
                } else {
                    SyncSetupPassphraseForm(
                        folder = SyncFolderInspectResult(
                            folderName = "WebDAV",
                            hasExistingVault = tested.hasExistingVault,
                        ),
                        onChangeFolder = { testResult = null },
                        onCompleteSetup = onCompleteWebDavSetup,
                    )
                }
            } else {
                Text(
                    text = "Connect directly to Nextcloud, dufs, or any HTTPS WebDAV server.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                SyncPassphraseField(
                    value = webDavUrl,
                    onValueChange = { webDavUrl = it; testResult = null },
                    placeholder = "https://cloud.example/remote.php/dav/files/user/",
                    isPassword = false,
                )
                Spacer(Modifier.height(8.dp))
                SyncPassphraseField(
                    value = webDavUser,
                    onValueChange = { webDavUser = it; testResult = null },
                    placeholder = "Username",
                    isPassword = false,
                )
                Spacer(Modifier.height(8.dp))
                SyncPassphraseField(
                    value = webDavPass,
                    onValueChange = { webDavPass = it; testResult = null },
                    placeholder = "Password or app password",
                    isPassword = true,
                )
                if (tested != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = tested.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (tested.ok) scheme.primary else scheme.error,
                    )
                }
                Spacer(Modifier.height(10.dp))
                SyncPrimaryPillButton(
                    label = if (testing) "Testing…" else "Test connection",
                    enabled = !testing && webDavUrl.isNotBlank(),
                ) {
                    testing = true
                    onTestWebDav(webDavUrl, webDavUser, webDavPass) { res ->
                        testing = false
                        testResult = res
                    }
                }
            }
        }
    }
}

@Composable
private fun BackendCardHeader(
    title: String,
    state: BackendSyncState,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.primary,
        )
        Text(
            text = if (state.enabled) "On" else "Off",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (state.enabled) scheme.primary else scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BackendActiveBody(
    state: BackendSyncState,
    fixLabel: String?,
    onFix: () -> Unit,
    onDisconnect: () -> Unit,
    onDeleteRemote: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val statusLine = when (state.status) {
        SyncStatusKind.SYNCING -> "Backing up…"
        SyncStatusKind.NEEDS_PASSPHRASE -> "Passphrase required"
        SyncStatusKind.FOLDER_ACCESS_LOST -> "Access lost"
        SyncStatusKind.STILL_SYNCING -> "Waiting for provider"
        SyncStatusKind.ERROR -> "Needs attention"
        else -> state.statusMessage ?: "Backup ready"
    }
    val detailLine = state.errorMessage ?: buildString {
        if (!state.folderName.isNullOrBlank()) append("${state.folderName} · ")
        append("Last backup ${formatSyncTime(state.lastSyncMs)}")
        if (state.pendingPassphraseUpdate) append(" · Passphrase update pending")
    }
    Text(
        text = statusLine,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = scheme.onSurface,
    )
    Text(
        text = detailLine,
        style = MaterialTheme.typography.bodySmall,
        color = if (state.errorMessage != null) scheme.error else scheme.onSurfaceVariant,
    )
    if (fixLabel != null) {
        Spacer(Modifier.height(10.dp))
        SyncPrimaryPillButton(label = fixLabel, onClick = onFix)
    }
    Spacer(Modifier.height(6.dp))
    SettingsNavRow(
        icon = SolarIcons.OUTLINE_CLOSE,
        title = "Disconnect",
        summary = "Keep local data and remote files untouched",
        onClick = onDisconnect,
    )
    SettingsNavRow(
        icon = SolarIcons.TRASH,
        title = "Delete remote backups",
        summary = "Erase encrypted backups on ${state.kind.uiLabel()} only",
        onClick = onDeleteRemote,
    )
}

@Composable
private fun DifferentVaultDialog(
    prompt: DifferentVaultPrompt,
    onUnlock: (String, (String?) -> Unit) -> Unit,
    onConfirmMerge: ((String?) -> Unit) -> Unit,
    onCancel: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var passphrase by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    EtchedDialog(
        title = "Different sync vault found",
        confirmLabel = if (prompt.unlocked) "Merge into current vault" else "Unlock & preview",
        dismissLabel = "Cancel",
        onConfirm = {
            if (working) return@EtchedDialog
            working = true
            err = null
            if (prompt.unlocked) {
                onConfirmMerge { msg ->
                    working = false
                    err = msg
                }
            } else {
                onUnlock(passphrase) { msg ->
                    working = false
                    err = msg
                }
            }
        },
        onDismiss = onCancel,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!prompt.unlocked) {
                    Text(
                        text = "${prompt.folderName} holds a different vault. Enter its passphrase to preview its items before deciding. Its files stay untouched.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    SyncPassphraseField(
                        value = passphrase,
                        onValueChange = { passphrase = it; err = null },
                        placeholder = "Other vault passphrase",
                    )
                } else {
                    Text(
                        text = "Ready to merge into your current vault: ${prompt.bookmarkCount} bookmarks, ${prompt.folderCount} folders, ${prompt.shortcutCount} shortcuts, ${prompt.historyCount} history items. Files in ${prompt.folderName} will be left untouched.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                val displayErr = err ?: prompt.error
                if (!displayErr.isNullOrBlank()) {
                    Text(displayErr, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                }
            }
        },
    )
}

@Composable
private fun SyncSetupPassphraseForm(
    folder: SyncFolderInspectResult,
    onChangeFolder: () -> Unit,
    onCompleteSetup: (String, (String?) -> Unit) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var passphrase by remember { mutableStateOf("") }
    var confirmPass by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }

    Text(
        text = "Target: ${folder.folderName}",
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = scheme.onSurface,
    )
    Text(
        text = when {
            folder.error != null -> folder.error.orEmpty()
            folder.stillSyncing -> "Backup data is still downloading — try again shortly."
            folder.hasExistingVault -> "Existing backup vault found: enter passphrase"
            else -> "Create encrypted backup vault — choose a passphrase (at least 8 characters). A forgotten passphrase means creating a new vault."
        },
        style = MaterialTheme.typography.bodySmall,
        color = if (folder.error != null) scheme.error else scheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(10.dp))
    SyncPassphraseField(
        value = passphrase,
        onValueChange = { passphrase = it; errorMsg = null },
        placeholder = if (folder.hasExistingVault) "Enter vault passphrase" else "Create passphrase",
    )
    val check = remember(passphrase) { SyncCrypto.evaluatePassphrase(passphrase.toCharArray()) }
    if (passphrase.isNotEmpty()) {
        Spacer(Modifier.height(4.dp))
        val strengthColor = when (check.strength) {
            PassphraseStrength.STRONG -> scheme.primary
            PassphraseStrength.FAIR -> scheme.onSurfaceVariant
            PassphraseStrength.WEAK, PassphraseStrength.TOO_SHORT -> scheme.error
        }
        Text(check.hint, style = MaterialTheme.typography.bodySmall, color = strengthColor)
    }
    if (!folder.hasExistingVault) {
        Spacer(Modifier.height(8.dp))
        SyncPassphraseField(
            value = confirmPass,
            onValueChange = { confirmPass = it; errorMsg = null },
            placeholder = "Confirm passphrase",
        )
    }
    if (errorMsg != null) {
        Spacer(Modifier.height(6.dp))
        Text(
            text = errorMsg.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.error,
        )
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val canSubmit = !working && folder.error == null && !folder.stillSyncing && check.valid &&
            (folder.hasExistingVault || passphrase == confirmPass)
        SyncPrimaryPillButton(
            label = when {
                working -> "Setting up…"
                folder.hasExistingVault -> "Restore & join"
                else -> "Create new"
            },
            enabled = canSubmit,
        ) {
            working = true
            onCompleteSetup(passphrase) { err ->
                working = false
                if (err != null) errorMsg = err else {
                    passphrase = ""
                    confirmPass = ""
                }
            }
        }
        SyncSecondaryPillButton("Change", onClick = onChangeFolder)
    }
}

@Composable
private fun SyncPrimaryPillButton(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (enabled) scheme.primary else scheme.surfaceVariant)
            .then(
                if (enabled) {
                    Modifier.etchedClickable(RoundedCornerShape(24.dp), onClickLabel = label) { onClick() }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = if (enabled) scheme.onPrimary else scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SyncSecondaryPillButton(
    label: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(scheme.surfaceVariant)
            .etchedClickable(RoundedCornerShape(24.dp), onClickLabel = label) { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
    }
}

@Composable
private fun SyncPassphraseField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isPassword: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(tokens.dockFill)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun SyncBackendKind.uiLabel(): String = when (this) {
    SyncBackendKind.FOLDER -> "Folder"
    SyncBackendKind.WEBDAV -> "WebDAV"
}

private fun formatSyncTime(epochMs: Long): String {
    if (epochMs <= 0L) return "never"
    return SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(epochMs))
}

private fun formatBackupSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    return String.format(Locale.US, "%.1f MB", kb / 1024.0)
}
