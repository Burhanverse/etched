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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.sync.AvailableBackupItem
import com.etched.browser.browser.sync.RestoreMode
import com.etched.browser.browser.sync.SyncBackendKind
import com.etched.browser.browser.sync.SyncUiState
import com.etched.browser.coreui.components.EtchedActionPill
import com.etched.browser.coreui.components.EtchedControlRow
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.components.EtchedRow
import com.etched.browser.coreui.components.EtchedSection
import com.etched.browser.coreui.components.EtchedTonalField
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.EtchedUiTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal const val ONBOARDING_MOZILLA_UNOFFICIAL_NOTICE =
    "Mozilla sync in Etched is unofficial, unaffiliated with Mozilla or Zen, and may stop working if Mozilla or Zen changes their services. Sign-in runs on accounts.firefox.com; Etched never reads or stores your password, sync starts read-only, and private tabs never sync."

private enum class OnboardingRestoreMode {
    MENU,
    MOZILLA_NOTICE,
    RESTORE_SOURCE,
    FOLDER,
    WEBDAV,
    BACKUP_LIST,
    PREVIEW,
    DONE,
}

/**
 * Early, skippable onboarding step offering Mozilla sync sign-in (with an unofficial notice),
 * encrypted backup restore (Local folder, WebDAV, or bookmarks HTML), or starting fresh.
 * Never creates a new vault from this step.
 */
@Composable
fun OnboardingRestoreStep(
    syncState: SyncUiState,
    callbacks: ShellSyncCallbacks,
    glassEnabled: Boolean,
    onImportBookmarks: () -> Unit,
    onStartFresh: () -> Unit,
    onRestoreComplete: () -> Unit,
    showHeader: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    var mode by remember { mutableStateOf(OnboardingRestoreMode.MENU) }
    var passphrase by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var foundBackups by remember { mutableStateOf<List<AvailableBackupItem>>(emptyList()) }
    var restoreModeChoice by remember { mutableStateOf(RestoreMode.REPLACE) }

    var webDavUrl by remember { mutableStateOf("") }
    var webDavUser by remember { mutableStateOf("") }
    var webDavPass by remember { mutableStateOf("") }
    var webDavTesting by remember { mutableStateOf(false) }
    var webDavTestResult by remember { mutableStateOf<SyncWebDavTestUiResult?>(null) }

    LaunchedEffect(syncState.validatedRestorePreview) {
        if (syncState.validatedRestorePreview != null && mode != OnboardingRestoreMode.PREVIEW) {
            mode = OnboardingRestoreMode.PREVIEW
            working = false
            errorMsg = null
        }
    }

    com.etched.browser.coreui.theme.RegisterBackHandler(
        com.etched.browser.browser.BackPriority.PAGE,
        enabled = mode != OnboardingRestoreMode.MENU && mode != OnboardingRestoreMode.DONE,
    ) {
        errorMsg = null
        working = false
        passphrase = ""
        when (mode) {
            OnboardingRestoreMode.PREVIEW -> {
                callbacks.onCancelValidatedRestore()
                mode = if (foundBackups.isNotEmpty()) OnboardingRestoreMode.BACKUP_LIST else OnboardingRestoreMode.RESTORE_SOURCE
            }
            OnboardingRestoreMode.BACKUP_LIST -> {
                foundBackups = emptyList()
                mode = OnboardingRestoreMode.RESTORE_SOURCE
            }
            OnboardingRestoreMode.FOLDER -> {
                callbacks.onClearPendingFolder()
                mode = OnboardingRestoreMode.RESTORE_SOURCE
            }
            OnboardingRestoreMode.WEBDAV -> mode = OnboardingRestoreMode.RESTORE_SOURCE
            OnboardingRestoreMode.RESTORE_SOURCE, OnboardingRestoreMode.MOZILLA_NOTICE -> mode = OnboardingRestoreMode.MENU
            OnboardingRestoreMode.MENU, OnboardingRestoreMode.DONE -> Unit
        }
    }

    if (showHeader) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(scheme.primaryContainer.copy(alpha = 0.42f)),
            contentAlignment = Alignment.Center,
        ) {
            SolarIcon(
                icon = if (mode == OnboardingRestoreMode.MOZILLA_NOTICE) SolarIcons.RELOAD else SolarIcons.DOWNLOAD,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(EtchedUiTokens.HeroIconSize),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Sync or restore",
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = scheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Sign in to Mozilla sync, restore an encrypted backup, or skip and start fresh.",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        Spacer(Modifier.height(20.dp))
    }

    when (mode) {
        OnboardingRestoreMode.MENU -> {
            EtchedSection(title = if (showHeader) "Optional setup" else null, glassEnabled = glassEnabled) {
                EtchedRow(
                    icon = SolarIcons.RELOAD,
                    title = "Sign in to sync",
                    summary = if (callbacks.zenSyncState.signedIn) {
                        "Signed in (${callbacks.zenSyncState.email ?: "Mozilla account"})"
                    } else {
                        "Mozilla account · Unofficial"
                    },
                    showChevron = true,
                    onClick = {
                        errorMsg = null
                        mode = OnboardingRestoreMode.MOZILLA_NOTICE
                    },
                )
                EtchedRow(
                    icon = SolarIcons.DOWNLOAD,
                    title = "Restore a backup",
                    summary = "Local folder, WebDAV server, or bookmarks file",
                    showChevron = true,
                    onClick = {
                        errorMsg = null
                        passphrase = ""
                        foundBackups = emptyList()
                        mode = OnboardingRestoreMode.RESTORE_SOURCE
                    },
                )
                EtchedRow(
                    icon = SolarIcons.OUTLINE_CLOSE,
                    title = "Start fresh",
                    summary = "Skip sync and restore",
                    showChevron = true,
                    onClick = onStartFresh,
                )
            }
        }

        OnboardingRestoreMode.MOZILLA_NOTICE -> {
            val zenState = callbacks.zenSyncState
            EtchedSection(title = "Mozilla sync (Unofficial)", glassEnabled = glassEnabled) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (zenState.signedIn) {
                        Text(
                            text = "Signed in as ${zenState.email ?: "Mozilla account"}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.primary,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Sync starts read-only. You can manage spaces, bookmarks, and Send Tab in Settings → Mozilla sync.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        EtchedControlRow(tier = com.etched.browser.coreui.theme.ControlTier.SMALL) {
                            EtchedActionPill("Continue", style = EtchedPillStyle.PRIMARY, onClick = onStartFresh)
                            EtchedActionPill("Back", style = EtchedPillStyle.SECONDARY) { mode = OnboardingRestoreMode.MENU }
                        }
                    } else {
                        Text(
                            text = "Unofficial · May stop working",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.primary,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = ONBOARDING_MOZILLA_UNOFFICIAL_NOTICE,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        EtchedControlRow(tier = com.etched.browser.coreui.theme.ControlTier.SMALL) {
                            EtchedActionPill("Sign in with Mozilla", style = EtchedPillStyle.PRIMARY) {
                                callbacks.zenSyncCallbacks.onOpenSignIn()
                            }
                            EtchedActionPill("Back", style = EtchedPillStyle.SECONDARY) { mode = OnboardingRestoreMode.MENU }
                        }
                    }
                }
            }
        }

        OnboardingRestoreMode.RESTORE_SOURCE -> {
            EtchedSection(title = "Choose a backup source", glassEnabled = glassEnabled) {
                EtchedRow(
                    icon = SolarIcons.BOOKMARK,
                    title = "Local folder",
                    summary = "Pick EtchedSync or its parent folder",
                    showChevron = true,
                    onClick = {
                        errorMsg = null
                        passphrase = ""
                        callbacks.onClearPendingFolder()
                        callbacks.onPickFolder()
                        mode = OnboardingRestoreMode.FOLDER
                    },
                )
                EtchedRow(
                    icon = SolarIcons.GLOBE,
                    title = "WebDAV server",
                    summary = "Connect to Nextcloud, dufs, or HTTPS WebDAV",
                    showChevron = true,
                    onClick = {
                        errorMsg = null
                        passphrase = ""
                        webDavTestResult = null
                        mode = OnboardingRestoreMode.WEBDAV
                    },
                )
                EtchedRow(
                    icon = SolarIcons.DOWNLOAD,
                    title = "Bookmarks file",
                    summary = "Import bookmarks (.html)",
                    showChevron = true,
                    onClick = onImportBookmarks,
                )
                EtchedRow(
                    icon = SolarIcons.LINEAR_BACK,
                    title = "Back",
                    summary = "Return to options",
                    showChevron = false,
                    onClick = { mode = OnboardingRestoreMode.MENU },
                )
            }
        }

        OnboardingRestoreMode.FOLDER -> {
            val inspected = callbacks.pendingFolderInspect
            EtchedSection(title = "Local backup folder", glassEnabled = glassEnabled) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    when {
                        inspected == null -> {
                            Text(
                                text = "Choose your EtchedSync folder or the folder containing it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(10.dp))
                            EtchedControlRow(tier = com.etched.browser.coreui.theme.ControlTier.SMALL) {
                                EtchedActionPill("Pick folder", style = EtchedPillStyle.PRIMARY) { callbacks.onPickFolder() }
                                EtchedActionPill("Back", style = EtchedPillStyle.SECONDARY) { mode = OnboardingRestoreMode.RESTORE_SOURCE }
                            }
                        }
                        inspected.error != null -> {
                            Text(inspected.error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = scheme.error)
                            Spacer(Modifier.height(10.dp))
                            EtchedControlRow(tier = com.etched.browser.coreui.theme.ControlTier.SMALL) {
                                EtchedActionPill("Pick again", style = EtchedPillStyle.PRIMARY) {
                                    callbacks.onClearPendingFolder()
                                    callbacks.onPickFolder()
                                }
                                EtchedActionPill("Back", style = EtchedPillStyle.SECONDARY) {
                                    callbacks.onClearPendingFolder()
                                    mode = OnboardingRestoreMode.RESTORE_SOURCE
                                }
                            }
                        }
                        !inspected.hasExistingVault -> {
                            Text(
                                text = "No existing backup vault found in ${inspected.folderName}. Pick another folder or start fresh.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(10.dp))
                            EtchedControlRow(tier = com.etched.browser.coreui.theme.ControlTier.SMALL) {
                                EtchedActionPill("Pick again", style = EtchedPillStyle.PRIMARY) {
                                    callbacks.onClearPendingFolder()
                                    callbacks.onPickFolder()
                                }
                                EtchedActionPill("Start fresh", style = EtchedPillStyle.SECONDARY, onClick = onStartFresh)
                            }
                        }
                        else -> {
                            Text(
                                text = "Backup vault found in ${inspected.folderName}.",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurface,
                            )
                            Spacer(Modifier.height(8.dp))
                            EtchedTonalField(passphrase, { passphrase = it; errorMsg = null }, "Enter backup passphrase", isPassword = true)
                            errorMsg?.let { err ->
                                Spacer(Modifier.height(6.dp))
                                Text(err, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                            }
                            Spacer(Modifier.height(10.dp))
                            EtchedControlRow(tier = com.etched.browser.coreui.theme.ControlTier.SMALL) {
                                EtchedActionPill(
                                    label = if (working) "Unlocking…" else "Unlock backups",
                                    style = EtchedPillStyle.PRIMARY,
                                    enabled = !working && passphrase.isNotBlank(),
                                ) {
                                    working = true
                                    errorMsg = null
                                    callbacks.onInspectBackupsForRestore(SyncBackendKind.FOLDER, passphrase) { res ->
                                        res.onSuccess { items ->
                                            foundBackups = items
                                            if (items.size == 1) {
                                                callbacks.onValidateBackupForPreview(items.first()) { valErr ->
                                                    working = false
                                                    if (valErr != null) errorMsg = valErr
                                                }
                                            } else {
                                                working = false
                                                mode = OnboardingRestoreMode.BACKUP_LIST
                                            }
                                        }.onFailure { err ->
                                            working = false
                                            errorMsg = err.message ?: "Could not unlock backups."
                                        }
                                    }
                                }
                                EtchedActionPill("Change", style = EtchedPillStyle.SECONDARY) {
                                    passphrase = ""
                                    errorMsg = null
                                    callbacks.onClearPendingFolder()
                                    callbacks.onPickFolder()
                                }
                            }
                        }
                    }
                }
            }
        }

        OnboardingRestoreMode.WEBDAV -> {
            val tested = webDavTestResult
            EtchedSection(title = "WebDAV server", glassEnabled = glassEnabled) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (tested?.ok == true && !tested.hasExistingVault) {
                        Text(
                            text = "No existing backup vault found on this server. Try another server or start fresh.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        EtchedControlRow(tier = com.etched.browser.coreui.theme.ControlTier.SMALL) {
                            EtchedActionPill("Try again", style = EtchedPillStyle.PRIMARY) { webDavTestResult = null }
                            EtchedActionPill("Start fresh", style = EtchedPillStyle.SECONDARY, onClick = onStartFresh)
                        }
                    } else if (tested?.ok == true) {
                        Text(
                            text = "Backup vault found on server.",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                        )
                        Spacer(Modifier.height(8.dp))
                        EtchedTonalField(passphrase, { passphrase = it; errorMsg = null }, "Enter backup passphrase", isPassword = true)
                        errorMsg?.let { err ->
                            Spacer(Modifier.height(6.dp))
                            Text(err, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                        }
                        Spacer(Modifier.height(10.dp))
                        EtchedControlRow(tier = com.etched.browser.coreui.theme.ControlTier.SMALL) {
                            EtchedActionPill(
                                label = if (working) "Unlocking…" else "Unlock backups",
                                style = EtchedPillStyle.PRIMARY,
                                enabled = !working && passphrase.isNotBlank(),
                            ) {
                                working = true
                                errorMsg = null
                                callbacks.onInspectBackupsForRestore(SyncBackendKind.WEBDAV, passphrase) { res ->
                                    res.onSuccess { items ->
                                        foundBackups = items
                                        if (items.size == 1) {
                                            callbacks.onValidateBackupForPreview(items.first()) { valErr ->
                                                working = false
                                                if (valErr != null) errorMsg = valErr
                                            }
                                        } else {
                                            working = false
                                            mode = OnboardingRestoreMode.BACKUP_LIST
                                        }
                                    }.onFailure { err ->
                                        working = false
                                        errorMsg = err.message ?: "Could not unlock backups."
                                    }
                                }
                            }
                            EtchedActionPill("Change", style = EtchedPillStyle.SECONDARY) {
                                passphrase = ""
                                errorMsg = null
                                webDavTestResult = null
                            }
                        }
                    } else {
                        EtchedTonalField(webDavUrl, { webDavUrl = it; webDavTestResult = null }, "https://cloud.example/dav/", isPassword = false)
                        Spacer(Modifier.height(8.dp))
                        EtchedTonalField(webDavUser, { webDavUser = it; webDavTestResult = null }, "Username", isPassword = false)
                        Spacer(Modifier.height(8.dp))
                        EtchedTonalField(webDavPass, { webDavPass = it; webDavTestResult = null }, "Password or app password", isPassword = true)
                        if (tested != null) {
                            Spacer(Modifier.height(6.dp))
                            Text(tested.message, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                        }
                        Spacer(Modifier.height(10.dp))
                        EtchedControlRow(tier = com.etched.browser.coreui.theme.ControlTier.SMALL) {
                            EtchedActionPill(
                                label = if (webDavTesting) "Testing…" else "Test connection",
                                style = EtchedPillStyle.PRIMARY,
                                enabled = !webDavTesting && webDavUrl.isNotBlank(),
                            ) {
                                webDavTesting = true
                                callbacks.onTestWebDav(webDavUrl, webDavUser, webDavPass) { res ->
                                    webDavTesting = false
                                    webDavTestResult = res
                                }
                            }
                            EtchedActionPill("Back", style = EtchedPillStyle.SECONDARY) { mode = OnboardingRestoreMode.RESTORE_SOURCE }
                        }
                    }
                }
            }
        }

        OnboardingRestoreMode.BACKUP_LIST -> {
            EtchedSection(title = "Choose a backup", glassEnabled = glassEnabled) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    foundBackups.take(10).forEach { item ->
                        OnboardingBackupItemRow(item = item, enabled = !working) {
                            working = true
                            errorMsg = null
                            callbacks.onValidateBackupForPreview(item) { err ->
                                working = false
                                if (err != null) errorMsg = err
                            }
                        }
                    }
                    errorMsg?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                    }
                    EtchedActionPill(
                        "Back",
                        tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                        style = EtchedPillStyle.SECONDARY,
                        enabled = !working,
                    ) {
                        foundBackups = emptyList()
                        mode = OnboardingRestoreMode.RESTORE_SOURCE
                    }
                }
            }
        }

        OnboardingRestoreMode.PREVIEW -> {
            val preview = syncState.validatedRestorePreview
            EtchedSection(title = "Ready to restore", glassEnabled = glassEnabled) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (preview == null) {
                        Text("Validating backup…", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    } else {
                        val c = preview.counts
                        Text(
                            text = "${preview.item.label} · ${formatOnboardingSyncTime(preview.item.createdAtMs)}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "${c.bookmarks} bookmarks · ${c.history} history · ${c.openTabs} tabs · ${c.profiles} profiles · ${c.settings} settings",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        preview.warnings.forEach { w ->
                            Spacer(Modifier.height(4.dp))
                            Text(w, style = MaterialTheme.typography.bodySmall, color = scheme.primary)
                        }
                        Spacer(Modifier.height(8.dp))
                        SettingsExpandingPill(
                            title = "Restore mode",
                            options = listOf(
                                RestoreMode.REPLACE to "Replace",
                                RestoreMode.MERGE to "Merge",
                            ),
                            selected = restoreModeChoice,
                            helperText = if (restoreModeChoice == RestoreMode.REPLACE) {
                                "Restores this phone to match the backup."
                            } else {
                                "Keeps current items and merges backup items."
                            },
                            onSelect = { restoreModeChoice = it },
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "An automatic local safety backup is saved first. Cookies, logins, passwords, private tabs, and form data do not come back.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        errorMsg?.let { err ->
                            Spacer(Modifier.height(6.dp))
                            Text(err, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                        }
                        Spacer(Modifier.height(10.dp))
                        EtchedControlRow(tier = com.etched.browser.coreui.theme.ControlTier.SMALL) {
                            EtchedActionPill(
                                label = if (working) "Restoring…" else "Restore backup",
                                style = EtchedPillStyle.PRIMARY,
                                enabled = !working,
                            ) {
                                working = true
                                errorMsg = null
                                callbacks.onConfirmApplyValidatedRestore(restoreModeChoice, true) { err ->
                                    working = false
                                    if (err != null) {
                                        errorMsg = err
                                    } else {
                                        mode = OnboardingRestoreMode.DONE
                                        onRestoreComplete()
                                    }
                                }
                            }
                            EtchedActionPill("Cancel", style = EtchedPillStyle.SECONDARY, enabled = !working) {
                                callbacks.onCancelValidatedRestore()
                                passphrase = ""
                                mode = OnboardingRestoreMode.MENU
                            }
                        }
                    }
                }
            }
        }

        OnboardingRestoreMode.DONE -> {
            EtchedSection(title = "Restored", glassEnabled = glassEnabled) {
                val summary = syncState.restoreSummary
                EtchedRow(
                    icon = SolarIcons.CHECK,
                    title = "Backup restored",
                    summary = syncState.statusMessage ?: "Your data has been restored. Tap Continue.",
                )
                if (summary != null) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (summary.restoredItems.isNotEmpty()) {
                            Text(
                                text = "Restored: ${summary.restoredItems.joinToString(" · ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurface,
                            )
                        }
                        if (summary.skippedItems.isNotEmpty()) {
                            Text(
                                text = "Skipped: ${summary.skippedItems.joinToString(" · ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = summary.excludedNotice,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingBackupItemRow(
    item: AvailableBackupItem,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val rowShape = RoundedCornerShape(EtchedUiTokens.SheetCardCornerRadius)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
            .clip(rowShape)
            .background(tokens.dockFill)
            .then(
                if (enabled) Modifier.etchedClickable(rowShape, onClickLabel = item.label, onClick = onClick) else Modifier,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SolarIcon(
            SolarIcons.DOWNLOAD,
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(item.label, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = scheme.onSurface)
            Text(formatOnboardingSyncTime(item.createdAtMs), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        Text("Preview", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = scheme.primary)
    }
}

private fun formatOnboardingSyncTime(epochMs: Long): String {
    if (epochMs <= 0L) return "never"
    return SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(epochMs))
}
