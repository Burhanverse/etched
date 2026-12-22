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
import com.etched.browser.browser.sync.EtchedSyncManager
import com.etched.browser.browser.sync.PassphraseStrength
import com.etched.browser.browser.sync.SyncBackendKind
import com.etched.browser.browser.sync.SyncCrypto
import com.etched.browser.browser.sync.SyncFolderInspectResult
import com.etched.browser.browser.sync.SyncStatusKind
import com.etched.browser.browser.sync.SyncUiState
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedDialog
import com.etched.browser.coreui.theme.EtchedThemeTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal const val SYNC_TURN_OFF_WARNING =
    "Bookmarks, shortcuts, and history on this device stay intact, and files in your sync folder are left untouched. Turning Sync off and back on later can restore items that were deleted on other devices while Sync was off."

data class SyncWebDavTestUiResult(
    val ok: Boolean,
    val hasExistingVault: Boolean = false,
    val message: String,
)

data class ShellSyncCallbacks(
    val onSetBackendKind: (SyncBackendKind) -> Unit = {},
    val onPickFolder: () -> Unit = {},
    val onCompleteSetup: (passphrase: String, onDone: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    val onTestWebDav: (url: String, username: String, password: String, onDone: (SyncWebDavTestUiResult) -> Unit) -> Unit = { _, _, _, cb ->
        cb(SyncWebDavTestUiResult(false, message = "WebDAV unavailable"))
    },
    val onCompleteWebDavSetup: (passphrase: String, onDone: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    val onUnlockPassphrase: (passphrase: String, onDone: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    val onChangePassphrase: (oldPass: String, newPass: String, onDone: (String?) -> Unit) -> Unit = { _, _, cb -> cb(null) },
    val onSyncNow: () -> Unit = {},
    val onSetToggle: (key: String, value: Boolean) -> Unit = { _, _ -> },
    val onSetDeviceName: (name: String) -> Unit = {},
    val onSendTabToDevice: (deviceId: String) -> Unit = {},
    val onConsumeIncomingTab: (id: String) -> Unit = {},
    val onDismissIncomingTab: (id: String) -> Unit = {},
    val onTurnOff: (deleteRemote: Boolean, onDone: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    val pendingFolderInspect: SyncFolderInspectResult? = null,
    val onClearPendingFolder: () -> Unit = {},
)

@Composable
fun SyncSettingsScreen(
    syncState: SyncUiState,
    callbacks: ShellSyncCallbacks,
    glassEnabled: Boolean,
    onOpenUrlInNewTab: (String) -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var showChangePassDialog by remember { mutableStateOf(false) }
    var showTurnOffDialog by remember { mutableStateOf(false) }
    var showTurnOffRemoteDialog by remember { mutableStateOf(false) }
    var showDeviceNameDialog by remember { mutableStateOf(false) }
    var unlockPass by remember { mutableStateOf("") }
    var unlockErr by remember { mutableStateOf<String?>(null) }

    SettingsPageScaffold(
        title = "Sync",
        glassEnabled = glassEnabled,
        onBack = onBack,
    ) {
        if (!syncState.enabled) {
            SyncSetupSection(
                backendKind = syncState.backendKind,
                pendingFolder = callbacks.pendingFolderInspect,
                glassEnabled = glassEnabled,
                onSelectBackend = callbacks.onSetBackendKind,
                onPickFolder = callbacks.onPickFolder,
                onChangeFolder = {
                    callbacks.onClearPendingFolder()
                    callbacks.onPickFolder()
                },
                onCompleteSetup = callbacks.onCompleteSetup,
                onTestWebDav = callbacks.onTestWebDav,
                onCompleteWebDavSetup = callbacks.onCompleteWebDavSetup,
            )
        } else {
            // 1. Status card with single action when attention is needed + Sync now
            SettingsGlassCard(glassEnabled = glassEnabled) {
                Text(
                    text = "Status",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.primary,
                )
                Spacer(Modifier.height(8.dp))
                val statusLabel = when (syncState.status) {
                    SyncStatusKind.SYNCING -> "Syncing…"
                    SyncStatusKind.NEEDS_PASSPHRASE -> "Passphrase required"
                    SyncStatusKind.FOLDER_ACCESS_LOST -> "Folder permission lost"
                    SyncStatusKind.STILL_SYNCING -> "Waiting for folder provider"
                    SyncStatusKind.ERROR -> "Sync needs attention"
                    else -> syncState.statusMessage ?: "Ready"
                }
                val lastText = if (syncState.lastSyncMs > 0L) {
                    "Last synced ${formatSyncTime(syncState.lastSyncMs)}"
                } else {
                    val label = if (syncState.backendKind == SyncBackendKind.WEBDAV) "WebDAV" else "Folder"
                    "$label: ${syncState.folderName ?: "Configured"}"
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                )
                Text(
                    text = syncState.errorMessage ?: lastText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (syncState.errorMessage != null) scheme.error else scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                when (syncState.status) {
                    SyncStatusKind.NEEDS_PASSPHRASE -> {
                        SyncPassphraseField(
                            value = unlockPass,
                            onValueChange = { unlockPass = it; unlockErr = null },
                            placeholder = "Enter sync passphrase",
                        )
                        if (unlockErr != null) {
                            Spacer(Modifier.height(6.dp))
                            Text(unlockErr!!, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                        }
                        Spacer(Modifier.height(10.dp))
                        SyncPrimaryPillButton("Unlock Sync", enabled = unlockPass.length >= SyncCrypto.MIN_PASSPHRASE_LENGTH) {
                            callbacks.onUnlockPassphrase(unlockPass) { err ->
                                unlockErr = err
                                if (err == null) unlockPass = ""
                            }
                        }
                    }
                    SyncStatusKind.FOLDER_ACCESS_LOST -> {
                        val label = if (syncState.backendKind == SyncBackendKind.WEBDAV) "Reconnect WebDAV" else "Re-select folder"
                        SyncPrimaryPillButton(label) {
                            if (syncState.backendKind == SyncBackendKind.WEBDAV) {
                                callbacks.onTurnOff(false) {}
                            } else {
                                callbacks.onPickFolder()
                            }
                        }
                    }
                    else -> {
                        SyncPrimaryPillButton(
                            label = if (syncState.syncing) "Syncing…" else "Sync now",
                            enabled = !syncState.syncing,
                            onClick = callbacks.onSyncNow,
                        )
                    }
                }
            }

            // 2. Data toggles (history and open tabs off by default)
            SettingsGlassCard(glassEnabled = glassEnabled) {
                Text(
                    text = "What to sync",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.primary,
                )
                Spacer(Modifier.height(4.dp))
                SettingsSwitchRow(
                    icon = SolarIcons.BOOKMARK,
                    title = "Bookmarks & folders",
                    summary = "Folders, order, and URLs",
                    checked = syncState.syncBookmarks,
                    onCheckedChange = { callbacks.onSetToggle(EtchedSyncManager.KEY_SYNC_BOOKMARKS, it) },
                )
                SettingsSwitchRow(
                    icon = SolarIcons.GLOBE,
                    title = "Home shortcuts",
                    summary = "Start page tiles",
                    checked = syncState.syncShortcuts,
                    onCheckedChange = { callbacks.onSetToggle(EtchedSyncManager.KEY_SYNC_SHORTCUTS, it) },
                )
                SettingsSwitchRow(
                    icon = SolarIcons.TUNING,
                    title = "Settings",
                    summary = "Appearance, search, privacy preferences",
                    checked = syncState.syncSettings,
                    onCheckedChange = { callbacks.onSetToggle(EtchedSyncManager.KEY_SYNC_SETTINGS, it) },
                )
                SettingsSwitchRow(
                    icon = SolarIcons.HISTORY,
                    title = "History",
                    summary = "Last 90 days · Off by default",
                    checked = syncState.syncHistory,
                    onCheckedChange = { callbacks.onSetToggle(EtchedSyncManager.KEY_SYNC_HISTORY, it) },
                )
                SettingsSwitchRow(
                    icon = SolarIcons.TABS,
                    title = "Open tabs",
                    summary = "Non-private tabs · Off by default",
                    checked = syncState.syncOpenTabs,
                    onCheckedChange = { callbacks.onSetToggle(EtchedSyncManager.KEY_SYNC_TABS, it) },
                )
                SettingsSwitchRow(
                    icon = SolarIcons.RELOAD,
                    title = "Sync automatically",
                    summary = "On start, background, edits, and every 6 hours",
                    checked = syncState.autoSync,
                    onCheckedChange = { callbacks.onSetToggle(EtchedSyncManager.KEY_AUTO_SYNC, it) },
                )
            }

            // 3. Devices list + editable this-device name
            SettingsGlassCard(glassEnabled = glassEnabled) {
                Text(
                    text = "Devices",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.primary,
                )
                Spacer(Modifier.height(4.dp))
                SettingsNavRow(
                    icon = SolarIcons.PHONE,
                    title = syncState.deviceName,
                    summary = "This device · Tap to rename",
                    onClick = { showDeviceNameDialog = true },
                )
                syncState.devices.forEach { dev ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SolarIcon(
                            icon = SolarIcons.PHONE,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = dev.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = scheme.onSurface,
                            )
                            Text(
                                text = "Last seen ${formatSyncTime(dev.lastSeenMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // 4. Tabs from other devices
            val remoteTabs = remember(syncState.devices) {
                syncState.devices.flatMap { d -> d.openTabs.map { tab -> d.name to tab } }
            }
            if (remoteTabs.isNotEmpty()) {
                SettingsGlassCard(glassEnabled = glassEnabled) {
                    Text(
                        text = "Tabs from other devices",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.primary,
                    )
                    Spacer(Modifier.height(4.dp))
                    remoteTabs.take(30).forEach { (devName, tab) ->
                        SettingsNavRow(
                            icon = SolarIcons.TABS,
                            title = tab.title.ifBlank { tab.url },
                            summary = devName,
                            onClick = { onOpenUrlInNewTab(tab.url) },
                        )
                    }
                }
            }

            // 5. Plain-language note + Vault management
            SettingsGlassCard(glassEnabled = glassEnabled) {
                Text(
                    text = "Send to device is as fast as your folder provider syncs. If you forget your passphrase, you must reset the vault and re-upload.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                SettingsNavRow(
                    icon = SolarIcons.LOCK,
                    title = "Change passphrase",
                    summary = "Re-encrypt vault metadata with a new passphrase",
                    onClick = { showChangePassDialog = true },
                )
                SettingsNavRow(
                    icon = SolarIcons.OUTLINE_CLOSE,
                    title = "Turn off Sync",
                    summary = "Keep local data and leave folder files untouched",
                    onClick = { showTurnOffDialog = true },
                )
                SettingsNavRow(
                    icon = SolarIcons.TRASH,
                    title = "Turn off and delete remote data",
                    summary = "Erase encrypted vault in the sync folder",
                    onClick = { showTurnOffRemoteDialog = true },
                )
            }
        }
    }

    if (showDeviceNameDialog) {
        var draft by remember { mutableStateOf(syncState.deviceName) }
        EtchedDialog(
            title = "Rename this device",
            confirmLabel = "Save",
            dismissLabel = "Cancel",
            onConfirm = {
                callbacks.onSetDeviceName(draft)
                showDeviceNameDialog = false
            },
            onDismiss = { showDeviceNameDialog = false },
            content = {
                SyncPassphraseField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = "Device name",
                    isPassword = false,
                )
            },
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
                    if (err != null) {
                        Text(err!!, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                    }
                }
            },
        )
    }

    if (showTurnOffDialog) {
        EtchedDialog(
            title = "Turn off Sync?",
            message = SYNC_TURN_OFF_WARNING,
            confirmLabel = "Turn off",
            dismissLabel = "Cancel",
            onConfirm = {
                showTurnOffDialog = false
                callbacks.onTurnOff(false) {}
            },
            onDismiss = { showTurnOffDialog = false },
        )
    }

    if (showTurnOffRemoteDialog) {
        EtchedDialog(
            title = "Delete remote sync data?",
            message = "This permanently deletes EtchedSync from your sync folder. Bookmarks, shortcuts, and history on this phone stay intact.",
            confirmLabel = "Delete & turn off",
            dismissLabel = "Cancel",
            onConfirm = {
                showTurnOffRemoteDialog = false
                callbacks.onTurnOff(true) {}
            },
            onDismiss = { showTurnOffRemoteDialog = false },
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.SyncSetupSection(
    backendKind: SyncBackendKind,
    pendingFolder: SyncFolderInspectResult?,
    glassEnabled: Boolean,
    onSelectBackend: (SyncBackendKind) -> Unit,
    onPickFolder: () -> Unit,
    onChangeFolder: () -> Unit,
    onCompleteSetup: (String, (String?) -> Unit) -> Unit,
    onTestWebDav: (String, String, String, (SyncWebDavTestUiResult) -> Unit) -> Unit,
    onCompleteWebDavSetup: (String, (String?) -> Unit) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var webDavUrl by remember { mutableStateOf("") }
    var webDavUser by remember { mutableStateOf("") }
    var webDavPass by remember { mutableStateOf("") }
    var webDavTesting by remember { mutableStateOf(false) }
    var webDavTestResult by remember { mutableStateOf<SyncWebDavTestUiResult?>(null) }

    SettingsGlassCard(glassEnabled = glassEnabled) {
        Text(
            text = "End-to-end encrypted sync",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.primary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Choose a synced folder (Syncthing, Nextcloud, Drive, SD card) or connect directly to a WebDAV server over HTTPS.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SyncModePill(
                label = "Folder",
                selected = backendKind == SyncBackendKind.FOLDER,
                onClick = { onSelectBackend(SyncBackendKind.FOLDER) },
            )
            SyncModePill(
                label = "WebDAV",
                selected = backendKind == SyncBackendKind.WEBDAV,
                onClick = { onSelectBackend(SyncBackendKind.WEBDAV) },
            )
        }
        Spacer(Modifier.height(14.dp))
        if (backendKind == SyncBackendKind.FOLDER) {
            if (pendingFolder == null) {
                SyncPrimaryPillButton("Step 1 · Pick sync folder", onClick = onPickFolder)
            } else {
                SyncSetupPassphraseForm(
                    folder = pendingFolder,
                    onChangeFolder = onChangeFolder,
                    onCompleteSetup = onCompleteSetup,
                )
            }
        } else {
            val tested = webDavTestResult
            if (tested?.ok == true) {
                SyncSetupPassphraseForm(
                    folder = SyncFolderInspectResult(
                        folderName = "WebDAV",
                        hasExistingVault = tested.hasExistingVault,
                    ),
                    onChangeFolder = { webDavTestResult = null },
                    onCompleteSetup = onCompleteWebDavSetup,
                )
            } else {
                SyncPassphraseField(
                    value = webDavUrl,
                    onValueChange = { webDavUrl = it; webDavTestResult = null },
                    placeholder = "https://cloud.example/remote.php/dav/files/user/",
                    isPassword = false,
                )
                Spacer(Modifier.height(8.dp))
                SyncPassphraseField(
                    value = webDavUser,
                    onValueChange = { webDavUser = it; webDavTestResult = null },
                    placeholder = "Username",
                    isPassword = false,
                )
                Spacer(Modifier.height(8.dp))
                SyncPassphraseField(
                    value = webDavPass,
                    onValueChange = { webDavPass = it; webDavTestResult = null },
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
                Spacer(Modifier.height(12.dp))
                SyncPrimaryPillButton(
                    label = if (webDavTesting) "Testing…" else "Test connection",
                    enabled = !webDavTesting && webDavUrl.isNotBlank(),
                ) {
                    webDavTesting = true
                    onTestWebDav(webDavUrl, webDavUser, webDavPass) { res ->
                        webDavTesting = false
                        webDavTestResult = res
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncModePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (selected) scheme.primary else scheme.surfaceVariant)
            .etchedClickable(RoundedCornerShape(24.dp), onClickLabel = label, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
        )
    }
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
        text = "Folder: ${folder.folderName}",
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = scheme.onSurface,
    )
    Text(
        text = when {
            folder.error != null -> folder.error.orEmpty()
            folder.stillSyncing -> "Sync data is still downloading — try again shortly."
            folder.hasExistingVault -> "Existing sync data found: enter passphrase"
            else -> "Create new sync vault — choose a passphrase (at least 8 characters). A forgotten passphrase means resetting the vault."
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
        Box(
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(scheme.surfaceVariant)
                .etchedClickable(RoundedCornerShape(24.dp), onClickLabel = "Change folder") { onChangeFolder() }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Change folder", style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
        }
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

private fun formatSyncTime(epochMs: Long): String {
    if (epochMs <= 0L) return "never"
    return SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(epochMs))
}
