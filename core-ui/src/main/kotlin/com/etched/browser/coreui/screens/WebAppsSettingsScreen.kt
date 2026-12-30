// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthReject
import com.etched.browser.coreui.components.rememberSyncedTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.components.EtchedActionPill
import com.etched.browser.coreui.components.EtchedControlRow
import com.etched.browser.coreui.components.EtchedGlassChip
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.components.EtchedRoundButton
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedDialog
import com.etched.browser.coreui.overlays.WebPromptOverlay
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.engineapi.ProfileInfo
import com.etched.browser.engineapi.SitePermissionPrompt
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.engineapi.UrlParser
import com.etched.browser.engineapi.ValidatedWebAppManifest
import com.etched.browser.engineapi.WebAppDisplayMode
import com.etched.browser.engineapi.WebAppRecord
import com.etched.browser.engineapi.WebPromptOutcome
import com.etched.browser.engineapi.WebPromptRequest

data class PendingHomeShortcut(
    val existingId: String? = null,
    val existingIsSiteShortcut: Boolean = false,
    val existingScope: String? = null,
    val isFromSettings: Boolean = false,
    val startUrl: String,
    val origin: String,
    val manifest: ValidatedWebAppManifest? = null,
    val initialName: String,
    val initialOpenAsApp: Boolean,
    val initialDomains: String,
    val initialAllowSubdomains: Boolean = true,
    val initialProfileId: String,
    val availableProfiles: List<ProfileInfo> = emptyList(),
    val previewIcon: Bitmap? = null,
    val themeColorArgb: Int? = null,
    val backgroundColorArgb: Int? = null,
)

@androidx.compose.runtime.Immutable
data class ShellWebAppsState(
    val installedApps: List<WebAppRecord> = emptyList(),
    val appIcons: Map<String, Bitmap> = emptyMap(),
    val currentTabManifest: ValidatedWebAppManifest? = null,
    val currentTabInstalledApp: WebAppRecord? = null,
    val pendingShortcut: PendingHomeShortcut? = null,
)

data class ShellWebAppsCallbacks(
    val onRequestAddToHome: () -> Unit = {},
    val onConfirmAddToHome: (
        name: String,
        openAsApp: Boolean,
        profileId: String,
        rawDomains: String,
        allowSubdomains: Boolean,
    ) -> Unit = { _, _, _, _, _ -> },
    val onDismissAddToHome: () -> Unit = {},
    val onEditWebApp: (appId: String) -> Unit = {},
    val onPinAppShortcut: (appId: String) -> Unit = {},
    val onLaunchApp: (appId: String) -> Unit = {},
    val onUninstallApp: (appId: String) -> Unit = {},
    val onRefreshIcon: (appId: String) -> Unit = {},
    val onRefreshAllIcons: () -> Unit = {},
)

/**
 * Unified "Add to Home screen" sheet replacing the separate Install app, Home screen,
 * and Site shortcut flows. Supports editable name, highest-quality adaptive icon preview,
 * App (standalone) vs Browser tab mode, profile choice, and allowed-domain bounds.
 */
@Composable
fun AddToHomeScreenSheet(
    pending: PendingHomeShortcut,
    onConfirm: (
        name: String,
        openAsApp: Boolean,
        profileId: String,
        rawDomains: String,
        allowSubdomains: Boolean,
    ) -> Unit,
    onOpenExisting: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    var name by remember(pending.startUrl, pending.existingId) { mutableStateOf(pending.initialName) }
    var openAsApp by remember(pending.startUrl, pending.existingId) { mutableStateOf(pending.initialOpenAsApp) }
    var selectedProfileId by remember(pending.startUrl, pending.existingId) { mutableStateOf(pending.initialProfileId) }
    var domains by remember(pending.startUrl, pending.existingId) { mutableStateOf(pending.initialDomains) }
    var allowSubdomains by remember(pending.startUrl, pending.existingId) { mutableStateOf(pending.initialAllowSubdomains) }

    val isUpdate = pending.existingId != null
    val hasManifest = pending.manifest?.isInstallable == true
    val showDomainControls = openAsApp && (!hasManifest || pending.existingIsSiteShortcut)
    val selectedProfileName = pending.availableProfiles.firstOrNull { it.id == selectedProfileId }?.name
        ?: selectedProfileId
    val openAsHelper = when {
        !openAsApp -> "Opens in a regular browser tab."
        hasManifest && !pending.existingIsSiteShortcut -> "Standalone window with its own recents entry."
        else -> "Standalone window limited to the allowed domains below."
    }

    com.etched.browser.coreui.overlays.EtchedSheet(
        title = if (isUpdate) "Update Home screen item" else "Add to Home screen",
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // Icon preview + origin/URL + update badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val bmp = pending.previewIcon
                if (bmp != null && !bmp.isRecycled) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = name,
                        modifier = Modifier
                            .size(EtchedUiTokens.ListThumbSize)
                            .clip(RoundedCornerShape(EtchedUiTokens.AppIconCornerRadius)),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(EtchedUiTokens.ListThumbSize)
                            .clip(RoundedCornerShape(EtchedUiTokens.AppIconCornerRadius))
                            .background(scheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = name.trim().take(1).uppercase().ifBlank { "A" },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onPrimaryContainer,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pending.origin.ifBlank { pending.startUrl },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isUpdate) {
                        Text(
                            text = "Already added · updates in place",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Text(
                            text = "Profile: $selectedProfileName",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Editable name
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Name",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
                        .clip(RoundedCornerShape(EtchedUiTokens.FieldCornerRadius))
                        .background(tokens.dockFill)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    val nameState = rememberSyncedTextFieldState(
                        value = name,
                        onValueChange = { if (it.length <= 64) name = it },
                    )
                    BasicTextField(
                        state = nameState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        inputTransformation = InputTransformation.maxLengthReject(64),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                        cursorBrush = SolidColor(scheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                        decorator = { inner ->
                            if (nameState.text.isEmpty()) {
                                Text("Shortcut name", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                            }
                            inner()
                        },
                    )
                }
            }

            // Open as: App (standalone) vs Browser tab
            if (!pending.isFromSettings) {
                SettingsExpandingPill(
                    title = "Open as",
                    options = listOf(
                        true to "App",
                        false to "Browser tab",
                    ),
                    selected = openAsApp,
                    helperText = openAsHelper,
                    onSelect = { openAsApp = it },
                )
            }

            // Profile selector (shown when multiple profiles exist and opening as App)
            if (openAsApp && pending.availableProfiles.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Profile",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    SettingsExpandingPill(
                        options = pending.availableProfiles.take(4).map { it.id to it.name },
                        selected = selectedProfileId,
                        onSelect = { selectedProfileId = it },
                    )
                }
            }

            // Allowed-domain bounds (for non-manifest standalone apps / existing site shortcuts)
            if (showDomainControls) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Allowed domains (comma-separated)",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
                            .clip(RoundedCornerShape(EtchedUiTokens.FieldCornerRadius))
                            .background(tokens.dockFill)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        val domainsState = rememberSyncedTextFieldState(
                            value = domains,
                            onValueChange = { if (it.length <= 512) domains = it },
                        )
                        BasicTextField(
                            state = domainsState,
                            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 3),
                            inputTransformation = InputTransformation.maxLengthReject(512),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                            cursorBrush = SolidColor(scheme.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
                            .clip(RoundedCornerShape(EtchedUiTokens.SheetCardCornerRadius))
                            .etchedClickable(RoundedCornerShape(EtchedUiTokens.SheetCardCornerRadius), onClickLabel = "Allow subdomains") {
                                allowSubdomains = !allowSubdomains
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Allow subdomains",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurface,
                        )
                        Text(
                            text = if (allowSubdomains) "On" else "Off",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = if (allowSubdomains) scheme.primary else scheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = "Limits top-level navigations, redirects, and new windows only. Subresources are not blocked — this is a navigation limit, not a sandbox.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            } else if (openAsApp && hasManifest) {
                Text(
                    text = "Opens in its own window with separate recents entry and stays local to this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }

            // Action row
            EtchedControlRow(
                tier = ControlTier.SMALL,
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(EtchedUiTokens.ControlGap, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isUpdate && !pending.isFromSettings && onOpenExisting != null) {
                    EtchedActionPill(
                        label = "Open app",
                        style = EtchedPillStyle.SECONDARY,
                        onClick = {
                            onDismiss()
                            onOpenExisting(pending.existingId)
                        },
                    )
                }
                Spacer(Modifier.weight(1f))
                EtchedActionPill(
                    label = "Cancel",
                    style = EtchedPillStyle.SECONDARY,
                    onClick = onDismiss,
                )
                EtchedActionPill(
                    label = if (isUpdate) "Update" else "Add",
                    style = EtchedPillStyle.PRIMARY,
                    onClick = {
                        val clean = name.trim().ifBlank { pending.initialName }
                        onConfirm(clean, openAsApp, selectedProfileId, domains, allowSubdomains)
                    },
                )
            }
        }
    }
}

@Composable
fun WebAppsSettingsScreen(
    webAppsState: ShellWebAppsState,
    profilesState: ShellProfilesState,
    callbacks: ShellWebAppsCallbacks,
    glassEnabled: Boolean,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var uninstallTarget by remember { mutableStateOf<WebAppRecord?>(null) }

    SettingsPageScaffold(
        title = "Web apps",
        glassEnabled = glassEnabled,
        onBack = onBack,
    ) {
        SettingsGlassCard(glassEnabled = glassEnabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Installed apps",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.primary,
                )
                if (webAppsState.installedApps.isNotEmpty()) {
                    EtchedGlassChip(
                        label = "Refresh icons",
                        tier = ControlTier.SMALL,
                        leadingIcon = SolarIcons.RELOAD,
                        containerColor = scheme.primaryContainer.copy(alpha = 0.55f),
                        contentColor = scheme.onPrimaryContainer,
                        onClick = { callbacks.onRefreshAllIcons() },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Web apps run in their own window using the profile that installed them. They stay local on this device and are not synced.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            if (webAppsState.installedApps.isEmpty()) {
                Text(
                    text = "No apps or shortcuts added yet. Open a site and choose \"Add to Home screen\" from the menu.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            } else {
                webAppsState.installedApps.forEach { app ->
                    val profileName = profilesState.profiles.firstOrNull { it.id == app.profileId }?.name ?: app.profileId
                    val icon = webAppsState.appIcons[app.id]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
                            .clip(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius))
                            .etchedClickable(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius), onClickLabel = "Launch ${app.name}") {
                                callbacks.onLaunchApp(app.id)
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (icon != null && !icon.isRecycled) {
                            Image(
                                bitmap = icon.asImageBitmap(),
                                contentDescription = app.name,
                                modifier = Modifier
                                    .size(EtchedUiTokens.AppIconTileSize)
                                    .clip(RoundedCornerShape(EtchedUiTokens.AppIconCornerRadius)),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(EtchedUiTokens.AppIconTileSize)
                                    .clip(RoundedCornerShape(EtchedUiTokens.AppIconCornerRadius))
                                    .background(scheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = app.name.take(1).uppercase().ifBlank { "A" },
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.onPrimaryContainer,
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.name,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val kindTag = if (app.isSiteShortcut) "Site shortcut · " else ""
                            Text(
                                text = "$kindTag${app.origin} · $profileName",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(0.dp),
                        ) {
                            EtchedRoundButton(
                                icon = SolarIcons.OUTLINE_EDIT,
                                contentDescription = "Edit ${app.name}",
                                tier = ControlTier.SMALL,
                                contentColor = scheme.onSurfaceVariant,
                                onClick = { callbacks.onEditWebApp(app.id) },
                            )
                            EtchedRoundButton(
                                icon = SolarIcons.ADD,
                                contentDescription = "Pin ${app.name}",
                                tier = ControlTier.SMALL,
                                contentColor = scheme.primary,
                                onClick = { callbacks.onPinAppShortcut(app.id) },
                            )
                            EtchedRoundButton(
                                icon = SolarIcons.RELOAD,
                                contentDescription = "Refresh icon for ${app.name}",
                                tier = ControlTier.SMALL,
                                contentColor = scheme.onSurfaceVariant,
                                onClick = { callbacks.onRefreshIcon(app.id) },
                            )
                            EtchedRoundButton(
                                icon = SolarIcons.TRASH,
                                contentDescription = "Uninstall ${app.name}",
                                tier = ControlTier.SMALL,
                                contentColor = scheme.error,
                                onClick = { uninstallTarget = app },
                            )
                        }
                    }
                }
            }
        }
    }

    uninstallTarget?.let { app ->
        EtchedDialog(
            title = "Uninstall ${app.name}?",
            message = "This removes the app entry and disables its home-screen shortcut. Your profile's cookies and site data remain untouched.",
            confirmLabel = "Uninstall",
            dismissLabel = "Cancel",
            onConfirm = {
                uninstallTarget = null
                callbacks.onUninstallApp(app.id)
            },
            onDismiss = { uninstallTarget = null },
        )
    }
}

/**
 * Standalone Compose shell hosted by `WebAppActivity` (keeps `:app` free of direct Material3/Haze deps).
 */
@Composable
fun WebAppShellContent(
    record: WebAppRecord?,
    appNotFound: Boolean,
    appIcon: Bitmap?,
    showSplash: Boolean,
    runtimeState: TabRuntimeState,
    inScope: Boolean,
    liveThemeColorArgb: Int?,
    glassEnabled: Boolean,
    glassIntensity: Float,
    activePrompt: WebPromptRequest?,
    pendingPermPrompt: SitePermissionPrompt?,
    pendingExternalUri: String?,
    pendingOutsideUrl: String? = null,
    pendingOutsideIsSignIn: Boolean = false,
    pendingOutsideHost: String? = null,
    isProfileLocked: Boolean = false,
    lockedProfileName: String = "",
    lockAuthenticating: Boolean = false,
    lockErrorMessage: String? = null,
    onUnlockProfile: () -> Unit = {},
    onClose: () -> Unit,
    onBackToApp: () -> Unit,
    onReload: () -> Unit = {},
    onShare: (String) -> Unit = {},
    onOpenInBrowser: (String) -> Unit,
    onAllowOutsideDomain: (String) -> Unit = {},
    onDismissOutsideUrl: () -> Unit = {},
    onCompletePrompt: (String, WebPromptOutcome) -> Unit,
    onPermissionDecision: (SitePermissionPrompt, Boolean) -> Unit,
    onConfirmExternal: (String) -> Unit,
    onDismissExternal: () -> Unit,
    contentSlot: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    if (appNotFound || record == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.surface)
                .padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "App unavailable",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface,
                )
                Text(
                    text = "This web app was removed or its profile no longer exists.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
                EtchedActionPill(
                    label = "Close",
                    style = EtchedPillStyle.PRIMARY,
                    onClick = onClose,
                )
            }
        }
        return
    }

    val currentUrl = runtimeState.url
    val isFs = runtimeState.isFullscreen || record.display == WebAppDisplayMode.FULLSCREEN
    val themeColor = liveThemeColorArgb?.let { Color(it) } ?: scheme.surface
    val splashBg = record.backgroundColorArgb?.let { Color(it) } ?: themeColor

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isProfileLocked) scheme.background else themeColor)
            .imePadding(),
    ) {
        if (isProfileLocked) {
            ProfileLockCover(
                profileName = lockedProfileName.ifBlank { "Profile" },
                glassEnabled = glassEnabled,
                authenticating = lockAuthenticating,
                unavailableMessage = lockErrorMessage,
                secondaryLabel = "Close",
                onUnlock = onUnlockProfile,
                onSecondary = onClose,
                modifier = Modifier.zIndex(10f),
            )
            return@Box
        }
        Column(modifier = Modifier.fillMaxSize()) {
            if ((record.isSiteShortcut || !inScope) && !runtimeState.isFullscreen) {
                val host = UrlParser.displayHost(currentUrl).ifBlank { UrlParser.displayHost(record.startUrl) }
                GlassSurface(
                    hazeState = null,
                    glassEnabled = glassEnabled,
                    glassIntensity = glassIntensity,
                    shape = RoundedCornerShape(0.dp),
                    elevated = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding(),
                ) {
                    EtchedControlRow(
                        tier = ControlTier.MEDIUM,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = if (!record.isSiteShortcut) {
                                    EtchedUiTokens.ScreenMargin - EtchedUiTokens.MediumTouchInset
                                } else {
                                    EtchedUiTokens.ScreenMargin
                                },
                                end = EtchedUiTokens.ScreenMargin,
                                top = 4.dp,
                                bottom = 4.dp,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!record.isSiteShortcut) {
                            EtchedRoundButton(
                                icon = SolarIcons.CLOSE,
                                contentDescription = "Back to ${record.shortName}",
                                contentColor = scheme.onSurface,
                                onClick = onBackToApp,
                            )
                        }
                        SolarIcon(
                            icon = if (runtimeState.isSecure) SolarIcons.LOCK else SolarIcons.BROKEN_SHIELD,
                            contentDescription = if (runtimeState.isSecure) "Secure" else "Not secure",
                            tint = if (runtimeState.isSecure) scheme.primary else scheme.error,
                            modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                        )
                        Text(
                            text = host,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp),
                        )
                        if (record.isSiteShortcut) {
                            EtchedRoundButton(
                                icon = SolarIcons.RELOAD,
                                contentDescription = "Reload",
                                contentColor = scheme.onSurfaceVariant,
                                onClick = onReload,
                            )
                            EtchedRoundButton(
                                icon = SolarIcons.SHARE,
                                contentDescription = "Share",
                                contentColor = scheme.onSurfaceVariant,
                                onClick = { onShare(currentUrl) },
                            )
                        }
                        EtchedActionPill(
                            label = "Browser",
                            style = EtchedPillStyle.SECONDARY,
                            onClick = { onOpenInBrowser(currentUrl) },
                        )
                    }
                }
            } else if (!isFs) {
                Spacer(Modifier.statusBarsPadding())
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(if (!isFs) Modifier.navigationBarsPadding() else Modifier),
            ) {
                contentSlot()
            }
        }

        AnimatedVisibility(
            visible = showSplash,
            exit = fadeOut(tween(220)),
            modifier = Modifier.fillMaxSize(),
        ) {
            val splashFg = if (splashBg.luminance() > 0.55f) {
                if (scheme.onSurface.luminance() < 0.5f) scheme.onSurface else scheme.surface
            } else {
                if (scheme.onSurface.luminance() > 0.5f) scheme.onSurface else scheme.surface
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(splashBg),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (appIcon != null && !appIcon.isRecycled) {
                        Image(
                            bitmap = appIcon.asImageBitmap(),
                            contentDescription = record.name,
                            modifier = Modifier
                                .size(84.dp)
                                .clip(RoundedCornerShape(22.dp)),
                        )
                    }
                    Text(
                        text = record.name,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = splashFg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        activePrompt?.let { prompt ->
            WebPromptOverlay(
                prompt = prompt,
                onComplete = { outcome -> onCompletePrompt(prompt.id, outcome) },
            )
        }

        pendingPermPrompt?.let { perm ->
            val names = perm.types.joinToString(", ") { it.label }
            EtchedDialog(
                title = "Site permission",
                message = "${perm.origin} wants $names.",
                confirmLabel = "Allow",
                dismissLabel = "Deny",
                onConfirm = { onPermissionDecision(perm, true) },
                onDismiss = { onPermissionDecision(perm, false) },
            )
        }

        pendingExternalUri?.let { uri ->
            EtchedDialog(
                title = "Open external app?",
                message = "This app wants to open an external link.",
                confirmLabel = "Open",
                dismissLabel = "Cancel",
                onConfirm = { onConfirmExternal(uri) },
                onDismiss = onDismissExternal,
            )
        }

        pendingOutsideUrl?.let { outUrl ->
            val destHost = pendingOutsideHost ?: UrlParser.displayHost(outUrl).ifBlank { outUrl }
            EtchedDialog(
                title = "Open outside link?",
                confirmLabel = "Open in browser",
                dismissLabel = "Stay here",
                onConfirm = {
                    onDismissOutsideUrl()
                    onOpenInBrowser(outUrl)
                },
                onDismiss = onDismissOutsideUrl,
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Destination: $destHost",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                        )
                        Text(
                            text = if (pendingOutsideIsSignIn) {
                                "This looks like a sign-in page outside this shortcut's allowed domains. You can allow this domain or open it in Etched. Note: this is a navigation limit, not a sandbox."
                            } else {
                                "This link is outside this shortcut's allowed domains. Note: this is a navigation limit, not a sandbox."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        if (pendingOutsideIsSignIn && pendingOutsideHost != null) {
                            EtchedActionPill(
                                label = "Allow $pendingOutsideHost",
                                tier = ControlTier.SMALL,
                                style = EtchedPillStyle.TONAL,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onAllowOutsideDomain(outUrl) },
                            )
                        }
                    }
                },
            )
        }
    }
}
