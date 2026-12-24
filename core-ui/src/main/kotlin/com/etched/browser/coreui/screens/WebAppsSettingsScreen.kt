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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedDialog
import com.etched.browser.coreui.overlays.WebPromptOverlay
import com.etched.browser.coreui.theme.EtchedThemeTokens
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

data class PendingWebAppInstall(
    val manifest: ValidatedWebAppManifest,
    val profile: ProfileInfo,
    val previewIcon: Bitmap?,
)

data class PendingSiteShortcutEditor(
    val existingId: String? = null,
    val startUrl: String,
    val initialName: String,
    val initialDomains: String,
    val initialAllowSubdomains: Boolean = true,
    val profile: ProfileInfo,
    val previewIcon: Bitmap? = null,
    val themeColorArgb: Int? = null,
    val backgroundColorArgb: Int? = null,
)

data class ShellWebAppsState(
    val installedApps: List<WebAppRecord> = emptyList(),
    val appIcons: Map<String, Bitmap> = emptyMap(),
    val currentTabManifest: ValidatedWebAppManifest? = null,
    val currentTabInstalledApp: WebAppRecord? = null,
    val pendingInstall: PendingWebAppInstall? = null,
    val pendingSiteShortcut: PendingSiteShortcutEditor? = null,
)

data class ShellWebAppsCallbacks(
    val onRequestInstall: () -> Unit = {},
    val onConfirmInstall: (customName: String) -> Unit = {},
    val onDismissInstall: () -> Unit = {},
    val onAddHomeShortcut: () -> Unit = {},
    val onRequestCreateSiteShortcut: () -> Unit = {},
    val onConfirmSiteShortcut: (name: String, rawDomains: String, allowSubdomains: Boolean) -> Unit = { _, _, _ -> },
    val onDismissSiteShortcut: () -> Unit = {},
    val onEditSiteShortcut: (appId: String) -> Unit = {},
    val onPinAppShortcut: (appId: String) -> Unit = {},
    val onLaunchApp: (appId: String) -> Unit = {},
    val onUninstallApp: (appId: String) -> Unit = {},
    val onRefreshIcon: (appId: String) -> Unit = {},
    val onRefreshAllIcons: () -> Unit = {},
)

@Composable
fun SiteShortcutEditorDialog(
    pending: PendingSiteShortcutEditor,
    onConfirm: (name: String, rawDomains: String, allowSubdomains: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    var name by remember(pending.startUrl, pending.existingId) { mutableStateOf(pending.initialName) }
    var domains by remember(pending.startUrl, pending.existingId) { mutableStateOf(pending.initialDomains) }
    var allowSubdomains by remember(pending.startUrl, pending.existingId) { mutableStateOf(pending.initialAllowSubdomains) }
    val isEditing = pending.existingId != null

    EtchedDialog(
        title = if (isEditing) "Edit site shortcut" else "Create site shortcut",
        confirmLabel = if (isEditing) "Save" else "Create",
        dismissLabel = "Cancel",
        onConfirm = {
            val clean = name.trim().ifBlank { pending.initialName }
            onConfirm(clean, domains, allowSubdomains)
        },
        onDismiss = onDismiss,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val icon = pending.previewIcon
                    if (icon != null && !icon.isRecycled) {
                        Image(
                            bitmap = icon.asImageBitmap(),
                            contentDescription = name,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp)),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(scheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = name.trim().take(1).uppercase().ifBlank { "S" },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = scheme.onPrimaryContainer,
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pending.startUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Profile: ${pending.profile.name}",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.primary,
                        )
                    }
                }
                BasicTextField(
                    value = name,
                    onValueChange = { if (it.length <= 64) name = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(tokens.dockFill)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
                Text(
                    text = "Allowed domains (comma-separated)",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
                BasicTextField(
                    value = domains,
                    onValueChange = { if (it.length <= 512) domains = it },
                    singleLine = false,
                    maxLines = 3,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(tokens.dockFill)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .etchedClickable(RoundedCornerShape(12.dp), onClickLabel = "Allow subdomains") {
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
        },
    )
}

@Composable
fun WebAppInstallDialog(
    pending: PendingWebAppInstall,
    onConfirm: (customName: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    var appName by remember(pending.manifest.startUrl) { mutableStateOf(pending.manifest.shortName.ifBlank { pending.manifest.name }) }

    EtchedDialog(
        title = "Install app",
        confirmLabel = "Install",
        dismissLabel = "Cancel",
        onConfirm = { onConfirm(appName.trim().ifBlank { pending.manifest.name }) },
        onDismiss = onDismiss,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val bmp = pending.previewIcon
                    if (bmp != null && !bmp.isRecycled) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = pending.manifest.name,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp)),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(scheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = appName.trim().take(1).uppercase().ifBlank { "A" },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = scheme.onPrimaryContainer,
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pending.manifest.origin,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Profile: ${pending.profile.name}",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(tokens.dockFill)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (appName.isEmpty()) {
                        Text("App name", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    }
                    BasicTextField(
                        value = appName,
                        onValueChange = { appName = it.take(64) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                        cursorBrush = SolidColor(scheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    text = "Opens in its own window with separate recents entry and stays local to this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        },
    )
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
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(scheme.primaryContainer.copy(alpha = 0.55f))
                            .etchedClickable(RoundedCornerShape(20.dp), onClickLabel = "Refresh all app icons") {
                                callbacks.onRefreshAllIcons()
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SolarIcon(
                            icon = SolarIcons.RELOAD,
                            contentDescription = null,
                            tint = scheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Refresh icons",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onPrimaryContainer,
                        )
                    }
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
                    text = "No web apps installed yet. Open an eligible site and choose \"Install app\" from the menu.",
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
                            .defaultMinSize(minHeight = 56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .etchedClickable(RoundedCornerShape(16.dp), onClickLabel = "Launch ${app.name}") {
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
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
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
                        if (app.isSiteShortcut) {
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 44.dp, minHeight = 48.dp)
                                    .clip(CircleShape)
                                    .etchedClickable(CircleShape, onClickLabel = "Edit ${app.name}") {
                                        callbacks.onEditSiteShortcut(app.id)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                SolarIcon(
                                    icon = SolarIcons.OUTLINE_EDIT,
                                    contentDescription = "Edit ${app.name}",
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 44.dp, minHeight = 48.dp)
                                .clip(CircleShape)
                                .etchedClickable(CircleShape, onClickLabel = "Pin ${app.name} shortcut") {
                                    callbacks.onPinAppShortcut(app.id)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            SolarIcon(
                                icon = SolarIcons.ADD,
                                contentDescription = "Pin ${app.name}",
                                tint = scheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(CircleShape)
                                .etchedClickable(CircleShape, onClickLabel = "Refresh icon for ${app.name}") {
                                    callbacks.onRefreshIcon(app.id)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            SolarIcon(
                                icon = SolarIcons.RELOAD,
                                contentDescription = "Refresh icon for ${app.name}",
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(CircleShape)
                                .etchedClickable(CircleShape, onClickLabel = "Uninstall ${app.name}") {
                                    uninstallTarget = app
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            SolarIcon(
                                icon = SolarIcons.TRASH,
                                contentDescription = "Uninstall ${app.name}",
                                tint = scheme.error,
                                modifier = Modifier.size(18.dp),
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
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(scheme.primary)
                        .etchedClickable(RoundedCornerShape(24.dp), onClickLabel = "Close", onClick = onClose)
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Close",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onPrimary,
                    )
                }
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
            .background(themeColor)
            .imePadding(),
    ) {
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (!record.isSiteShortcut) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .etchedClickable(CircleShape, onClickLabel = "Back to ${record.shortName}", onClick = onBackToApp),
                                contentAlignment = Alignment.Center,
                            ) {
                                SolarIcon(
                                    icon = SolarIcons.CLOSE,
                                    contentDescription = "Back to ${record.shortName}",
                                    tint = scheme.onSurface,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        SolarIcon(
                            icon = if (runtimeState.isSecure) SolarIcons.LOCK else SolarIcons.BROKEN_SHIELD,
                            contentDescription = if (runtimeState.isSecure) "Secure" else "Not secure",
                            tint = if (runtimeState.isSecure) scheme.primary else scheme.error,
                            modifier = Modifier.size(14.dp),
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
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .etchedClickable(CircleShape, onClickLabel = "Reload", onClick = onReload),
                                contentAlignment = Alignment.Center,
                            ) {
                                SolarIcon(
                                    icon = SolarIcons.RELOAD,
                                    contentDescription = "Reload",
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .etchedClickable(CircleShape, onClickLabel = "Share") { onShare(currentUrl) },
                                contentAlignment = Alignment.Center,
                            ) {
                                SolarIcon(
                                    icon = SolarIcons.SHARE,
                                    contentDescription = "Share",
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 40.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .etchedClickable(RoundedCornerShape(16.dp), onClickLabel = "Open in Etched") {
                                    onOpenInBrowser(currentUrl)
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Browser",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.primary,
                            )
                        }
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
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(EtchedThemeTokens.colors.dockFill)
                                    .etchedClickable(RoundedCornerShape(14.dp), onClickLabel = "Allow this domain") {
                                        onAllowOutsideDomain(outUrl)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = "Allow $pendingOutsideHost",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.primary,
                                )
                            }
                        }
                    }
                },
            )
        }
    }
}
