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
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.sync.RestoreDeviceCandidate
import com.etched.browser.browser.sync.SyncUiState
import com.etched.browser.coreui.components.EtchedRow
import com.etched.browser.coreui.components.EtchedSection
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedThemeTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class OnboardingRestoreMode {
    MENU,
    FOLDER,
    WEBDAV,
    PREVIEW,
    DONE,
}

/**
 * Early, skippable onboarding step for restoring data from an existing Etched Sync folder,
 * WebDAV server, or bookmarks HTML export. Never creates a new vault from onboarding.
 */
@Composable
fun OnboardingRestoreStep(
    syncState: SyncUiState,
    callbacks: ShellSyncCallbacks,
    glassEnabled: Boolean,
    onImportBookmarks: () -> Unit,
    onStartFresh: () -> Unit,
    onRestoreComplete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var mode by remember { mutableStateOf(OnboardingRestoreMode.MENU) }
    var passphrase by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var webDavUrl by remember { mutableStateOf("") }
    var webDavUser by remember { mutableStateOf("") }
    var webDavPass by remember { mutableStateOf("") }
    var webDavTesting by remember { mutableStateOf(false) }
    var webDavTestResult by remember { mutableStateOf<SyncWebDavTestUiResult?>(null) }

    // Switch to preview automatically when read-only preview returns a RestoreDevicePrompt.
    LaunchedEffect(syncState.restorePrompt) {
        if (syncState.restorePrompt != null && mode != OnboardingRestoreMode.PREVIEW) {
            mode = OnboardingRestoreMode.PREVIEW
            working = false
            errorMsg = null
        }
    }

    // Back inside a sub-mode safely cancels pending restore state without leaving onboarding.
    com.etched.browser.coreui.theme.RegisterBackHandler(
        com.etched.browser.browser.BackPriority.PAGE,
        enabled = mode != OnboardingRestoreMode.MENU && mode != OnboardingRestoreMode.DONE,
    ) {
        errorMsg = null
        working = false
        passphrase = ""
        if (mode == OnboardingRestoreMode.PREVIEW) {
            callbacks.onCancelRestoreJoin()
        }
        if (mode == OnboardingRestoreMode.FOLDER) {
            callbacks.onClearPendingFolder()
        }
        mode = OnboardingRestoreMode.MENU
    }

    Box(
        modifier = Modifier
            .size(76.dp)
            .clip(CircleShape)
            .background(scheme.primaryContainer.copy(alpha = 0.42f)),
        contentAlignment = Alignment.Center,
    ) {
        SolarIcon(
            icon = SolarIcons.DOWNLOAD,
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier.size(38.dp),
        )
    }
    Spacer(Modifier.height(14.dp))
    Text(
        text = "Restore your data",
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
        color = scheme.onSurface,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = "Bring back bookmarks, settings, history, and tabs from an existing backup or sync vault.",
        style = MaterialTheme.typography.bodyMedium,
        color = scheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 12.dp),
    )
    Spacer(Modifier.height(20.dp))

    when (mode) {
        OnboardingRestoreMode.MENU -> {
            EtchedSection(title = "Choose a source", glassEnabled = glassEnabled) {
                EtchedRow(
                    icon = SolarIcons.BOOKMARK,
                    title = "Sync folder",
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
                    title = "Backup file",
                    summary = "Import bookmarks (.html)",
                    showChevron = true,
                    onClick = onImportBookmarks,
                )
                EtchedRow(
                    icon = SolarIcons.OUTLINE_CLOSE,
                    title = "Start fresh",
                    summary = "Skip restore and continue setup",
                    showChevron = true,
                    onClick = onStartFresh,
                )
            }
        }

        OnboardingRestoreMode.FOLDER -> {
            val inspected = callbacks.pendingFolderInspect
            EtchedSection(title = "Sync folder", glassEnabled = glassEnabled) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    when {
                        inspected == null -> {
                            Text(
                                text = "Choose your EtchedSync folder or the folder containing it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OnboardingPillBtn("Pick folder", primary = true) { callbacks.onPickFolder() }
                                OnboardingPillBtn("Back", primary = false) { mode = OnboardingRestoreMode.MENU }
                            }
                        }
                        inspected.error != null -> {
                            Text(inspected.error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = scheme.error)
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OnboardingPillBtn("Pick again", primary = true) {
                                    callbacks.onClearPendingFolder()
                                    callbacks.onPickFolder()
                                }
                                OnboardingPillBtn("Back", primary = false) {
                                    callbacks.onClearPendingFolder()
                                    mode = OnboardingRestoreMode.MENU
                                }
                            }
                        }
                        !inspected.hasExistingVault -> {
                            Text(
                                text = "No existing sync data found in ${inspected.folderName}. Pick another folder or start fresh.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OnboardingPillBtn("Pick again", primary = true) {
                                    callbacks.onClearPendingFolder()
                                    callbacks.onPickFolder()
                                }
                                OnboardingPillBtn("Start fresh", primary = false, onClick = onStartFresh)
                            }
                        }
                        else -> {
                            Text(
                                text = "Existing sync vault found in ${inspected.folderName}.",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurface,
                            )
                            Spacer(Modifier.height(8.dp))
                            OnboardingField(passphrase, { passphrase = it; errorMsg = null }, "Enter sync passphrase", isPassword = true)
                            if (errorMsg != null) {
                                Spacer(Modifier.height(6.dp))
                                Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OnboardingPillBtn(
                                    label = if (working) "Checking…" else "Unlock & preview",
                                    primary = true,
                                    enabled = !working && passphrase.isNotBlank(),
                                ) {
                                    working = true
                                    errorMsg = null
                                    callbacks.onPreviewFolderRestore(passphrase) { err ->
                                        working = false
                                        if (err != null) errorMsg = err
                                    }
                                }
                                OnboardingPillBtn("Change", primary = false) {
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
                            text = "No existing sync data found on this server. Try another server or start fresh.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OnboardingPillBtn("Try again", primary = true) { webDavTestResult = null }
                            OnboardingPillBtn("Start fresh", primary = false, onClick = onStartFresh)
                        }
                    } else if (tested?.ok == true) {
                        Text(
                            text = "Existing sync vault found on server.",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                        )
                        Spacer(Modifier.height(8.dp))
                        OnboardingField(passphrase, { passphrase = it; errorMsg = null }, "Enter sync passphrase", isPassword = true)
                        if (errorMsg != null) {
                            Spacer(Modifier.height(6.dp))
                            Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OnboardingPillBtn(
                                label = if (working) "Checking…" else "Unlock & preview",
                                primary = true,
                                enabled = !working && passphrase.isNotBlank(),
                            ) {
                                working = true
                                errorMsg = null
                                callbacks.onPreviewWebDavRestore(passphrase) { err ->
                                    working = false
                                    if (err != null) errorMsg = err
                                }
                            }
                            OnboardingPillBtn("Change", primary = false) {
                                passphrase = ""
                                errorMsg = null
                                webDavTestResult = null
                            }
                        }
                    } else {
                        OnboardingField(webDavUrl, { webDavUrl = it; webDavTestResult = null }, "https://cloud.example/dav/", isPassword = false)
                        Spacer(Modifier.height(8.dp))
                        OnboardingField(webDavUser, { webDavUser = it; webDavTestResult = null }, "Username", isPassword = false)
                        Spacer(Modifier.height(8.dp))
                        OnboardingField(webDavPass, { webDavPass = it; webDavTestResult = null }, "Password or app password", isPassword = true)
                        if (tested != null) {
                            Spacer(Modifier.height(6.dp))
                            Text(tested.message, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OnboardingPillBtn(
                                label = if (webDavTesting) "Testing…" else "Test connection",
                                primary = true,
                                enabled = !webDavTesting && webDavUrl.isNotBlank(),
                            ) {
                                webDavTesting = true
                                callbacks.onTestWebDav(webDavUrl, webDavUser, webDavPass) { res ->
                                    webDavTesting = false
                                    webDavTestResult = res
                                }
                            }
                            OnboardingPillBtn("Back", primary = false) { mode = OnboardingRestoreMode.MENU }
                        }
                    }
                }
            }
        }

        OnboardingRestoreMode.PREVIEW -> {
            val prompt = syncState.restorePrompt
            EtchedSection(title = "Ready to restore", glassEnabled = glassEnabled) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (prompt == null) {
                        Text("Preparing preview…", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    } else {
                        val countsLine = "${prompt.bookmarkCount} bookmarks · ${prompt.historyCount} history · ${prompt.tabCount} tabs"
                        Text(
                            text = countsLine,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                        )
                        if (prompt.lastSyncMs > 0L) {
                            val backupSuffix = if (prompt.backedUpAtMs > 0L) {
                                " · Backup ${formatOnboardingSyncTime(prompt.backedUpAtMs)}"
                            } else {
                                ""
                            }
                            Text(
                                text = "Last synced ${formatOnboardingSyncTime(prompt.lastSyncMs)}$backupSuffix",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        val matched = prompt.matchedCandidate
                        if (matched != null) {
                            Text(
                                text = "Welcome back: ${matched.deviceName}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.primary,
                            )
                            if (matched.syncToggles?.openTabs == false) {
                                Text(
                                    text = "Open-tab sync was off on this backup, so tabs cannot be restored.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Logins, cookies, passwords, and extension data do not come back.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                            if (errorMsg != null) {
                                Spacer(Modifier.height(6.dp))
                                Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OnboardingPillBtn(
                                    label = if (working) "Restoring…" else "Restore everything",
                                    primary = true,
                                    enabled = !working,
                                ) {
                                    working = true
                                    errorMsg = null
                                    callbacks.onConfirmRestoreDevice(matched.deviceId) { err ->
                                        working = false
                                        if (err != null) {
                                            errorMsg = err
                                        } else {
                                            mode = OnboardingRestoreMode.DONE
                                            onRestoreComplete()
                                        }
                                    }
                                }
                                OnboardingPillBtn("Just link and merge", primary = false, enabled = !working) {
                                    working = true
                                    errorMsg = null
                                    callbacks.onConfirmRestoreDevice(null) { err ->
                                        working = false
                                        if (err != null) {
                                            errorMsg = err
                                        } else {
                                            mode = OnboardingRestoreMode.DONE
                                            onRestoreComplete()
                                        }
                                    }
                                }
                            }
                        } else {
                            val defaultCandId = remember(prompt.candidates) {
                                prompt.candidates.maxByOrNull { maxOf(it.backedUpAtMs, it.lastSeenMs) }?.deviceId
                            }
                            var selectedCandId by remember(prompt.candidates) { mutableStateOf(defaultCandId) }
                            Text(
                                text = "Pick which device's tabs and settings to restore (this phone keeps its own identity), or just link and merge. Cookies, logins, passwords, private tabs, and form data do not come back.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(8.dp))
                            prompt.candidates.take(5).forEach { cand ->
                                OnboardingCandidateRow(
                                    cand,
                                    enabled = !working,
                                    selected = cand.deviceId == selectedCandId,
                                ) {
                                    selectedCandId = cand.deviceId
                                }
                                Spacer(Modifier.height(6.dp))
                            }
                            if (errorMsg != null) {
                                Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                                Spacer(Modifier.height(6.dp))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OnboardingPillBtn(
                                    label = if (working) "Restoring…" else "Restore everything",
                                    primary = true,
                                    enabled = !working,
                                ) {
                                    working = true
                                    errorMsg = null
                                    callbacks.onConfirmRestoreDevice(selectedCandId) { err ->
                                        working = false
                                        if (err != null) {
                                            errorMsg = err
                                        } else {
                                            mode = OnboardingRestoreMode.DONE
                                            onRestoreComplete()
                                        }
                                    }
                                }
                                OnboardingPillBtn(
                                    label = "Just link and merge",
                                    primary = false,
                                    enabled = !working,
                                ) {
                                    working = true
                                    errorMsg = null
                                    callbacks.onConfirmRestoreDevice(null) { err ->
                                        working = false
                                        if (err != null) {
                                            errorMsg = err
                                        } else {
                                            mode = OnboardingRestoreMode.DONE
                                            onRestoreComplete()
                                        }
                                    }
                                }
                                OnboardingPillBtn("Cancel", primary = false, enabled = !working) {
                                    callbacks.onCancelRestoreJoin()
                                    passphrase = ""
                                    mode = OnboardingRestoreMode.MENU
                                }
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
                    title = "Sync is active",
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
private fun OnboardingCandidateRow(
    candidate: RestoreDeviceCandidate,
    enabled: Boolean,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val rowBg = if (selected) scheme.primaryContainer.copy(alpha = 0.55f) else tokens.dockFill
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(rowBg)
            .then(
                if (enabled) Modifier.etchedClickable(RoundedCornerShape(12.dp), onClickLabel = candidate.deviceName, onClick = onClick) else Modifier,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SolarIcon(SolarIcons.PHONE, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(candidate.deviceName, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = scheme.onSurface)
            val timeLine = if (candidate.backedUpAtMs > 0L) {
                "Last backup ${formatOnboardingSyncTime(candidate.backedUpAtMs)}"
            } else {
                "Last seen ${formatOnboardingSyncTime(candidate.lastSeenMs)}"
            }
            val tabSuffix = if (candidate.lastTabs.isNotEmpty()) {
                " · ${candidate.lastTabs.size} ${if (candidate.lastTabs.size == 1) "tab" else "tabs"}"
            } else {
                ""
            }
            Text(timeLine + tabSuffix, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        if (selected) {
            SolarIcon(SolarIcons.CHECK, contentDescription = "Selected", tint = scheme.primary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun OnboardingPillBtn(
    label: String,
    primary: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val bg = when {
        !enabled -> scheme.surfaceVariant
        primary -> scheme.primary
        else -> scheme.surfaceVariant
    }
    val fg = when {
        !enabled -> scheme.onSurfaceVariant
        primary -> scheme.onPrimary
        else -> scheme.onSurface
    }
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(bg)
            .then(
                if (enabled) Modifier.etchedClickable(RoundedCornerShape(24.dp), onClickLabel = label, onClick = onClick) else Modifier,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = fg)
    }
}

@Composable
private fun OnboardingField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isPassword: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(tokens.dockFill)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun formatOnboardingSyncTime(epochMs: Long): String {
    if (epochMs <= 0L) return "never"
    return SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(epochMs))
}
