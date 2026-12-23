// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.EtchedDialog
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.ProfileIdentityValidator
import com.etched.browser.engineapi.ProfileInfo

data class ShellProfilesState(
    val profiles: List<ProfileInfo> = listOf(
        ProfileInfo(DEFAULT_PROFILE_ID, "Default", DEFAULT_PROFILE_ID, isDefault = true),
    ),
    val activeProfileId: String = DEFAULT_PROFILE_ID,
    val singleProfileMode: Boolean = true,
) {
    val activeProfile: ProfileInfo
        get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.first()

    val showSwitcher: Boolean
        get() = !singleProfileMode || profiles.size > 1
}

data class ShellProfilesCallbacks(
    val onSwitchProfile: (profileId: String) -> Unit = {},
    val onCreateProfile: (name: String, colorIndex: Int, icon: String, emoji: String) -> Unit = { _, _, _, _ -> },
    val onRenameProfile: (profileId: String, name: String, colorIndex: Int, icon: String, emoji: String) -> Unit = { _, _, _, _, _ -> },
    val onDeleteProfile: (profileId: String) -> Unit = {},
    val onSetSingleProfileMode: (enabled: Boolean) -> Unit = {},
)

@Composable
internal fun profileAccentColors(): List<Pair<Color, Color>> {
    val scheme = MaterialTheme.colorScheme
    return listOf(
        scheme.primary to scheme.onPrimary,
        scheme.secondary to scheme.onSecondary,
        scheme.tertiary to scheme.onTertiary,
        scheme.primaryContainer to scheme.onPrimaryContainer,
        scheme.secondaryContainer to scheme.onSecondaryContainer,
        scheme.tertiaryContainer to scheme.onTertiaryContainer,
    )
}

internal fun profileIconForKey(key: String): SolarIcons? = when (key) {
    "user" -> SolarIcons.PROFILE_USER
    "briefcase" -> SolarIcons.PROFILE_BRIEFCASE
    "home" -> SolarIcons.PROFILE_HOME
    "heart" -> SolarIcons.PROFILE_HEART
    "star" -> SolarIcons.PROFILE_STAR
    "book" -> SolarIcons.PROFILE_BOOK
    "globe" -> SolarIcons.GLOBE
    "shield" -> SolarIcons.SHIELD
    "moon" -> SolarIcons.MOON
    else -> null
}

/**
 * Shared profile avatar badge used in Settings, Tab Switcher chip/sheet, and address pill.
 * Fallback precedence: valid single emoji -> built-in duotone icon -> first letter of name.
 */
@Composable
fun ProfileAvatar(
    profile: ProfileInfo,
    size: Dp = 34.dp,
    subtle: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = profileAccentColors()
    val (rawBg, rawFg) = palette[profile.colorIndex.mod(palette.size)]
    val bg = if (subtle) rawBg.copy(alpha = 0.22f) else rawBg
    val fg = if (subtle) MaterialTheme.colorScheme.onSurfaceVariant else rawFg
    val validEmoji = remember(profile.emoji) { ProfileIdentityValidator.sanitizeEmoji(profile.emoji) }
    val icon = remember(profile.icon) { profileIconForKey(profile.icon) }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        when {
            validEmoji.isNotEmpty() -> Text(
                text = validEmoji,
                fontSize = (size.value * 0.56f).sp,
                lineHeight = (size.value * 0.65f).sp,
            )
            icon != null -> SolarIcon(
                icon = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(size * 0.58f),
            )
            else -> Text(
                text = profile.name.trim().take(1).uppercase().ifBlank { "P" },
                fontSize = (size.value * 0.44f).sp,
                fontWeight = FontWeight.Bold,
                color = fg,
            )
        }
    }
}

@Composable
fun ProfilesSettingsScreen(
    profilesState: ShellProfilesState,
    callbacks: ShellProfilesCallbacks,
    glassEnabled: Boolean,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<ProfileInfo?>(null) }
    var deletingProfile by remember { mutableStateOf<ProfileInfo?>(null) }

    SettingsPageScaffold(
        title = "Profiles",
        glassEnabled = glassEnabled,
        onBack = onBack,
    ) {
        // Explicit isolation & scope disclosure (extensions are global in Phase 1; sync is default-only)
        SettingsGlassCard(glassEnabled = glassEnabled) {
            Text(
                text = "Profile isolation",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.primary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Each profile keeps separate cookies, site storage, history, bookmarks, shortcuts, and site permissions. Private tabs stay in memory only and never persist. Extensions are shared across all profiles. Only the Default profile syncs — other profiles stay local on this device.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            SettingsSwitchRow(
                icon = SolarIcons.PROFILES,
                title = "Simple single-profile mode",
                summary = "Hide profile switcher when only Default is used",
                checked = profilesState.singleProfileMode,
                onCheckedChange = callbacks.onSetSingleProfileMode,
            )
        }

        SettingsGlassCard(glassEnabled = glassEnabled) {
            Text(
                text = "Profiles",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.primary,
            )
            Spacer(Modifier.height(6.dp))
            val palette = profileAccentColors()
            profilesState.profiles.forEach { profile ->
                val isActive = profile.id == profilesState.activeProfileId
                val (badgeColor, _) = palette[profile.colorIndex.mod(palette.size)]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isActive) badgeColor.copy(alpha = 0.14f) else Color.Transparent)
                        .semantics {
                            contentDescription = "Profile: ${profile.name}"
                        }
                        .etchedClickable(RoundedCornerShape(16.dp), onClickLabel = "Switch to ${profile.name}") {
                            callbacks.onSwitchProfile(profile.id)
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ProfileAvatar(profile = profile, size = 34.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = scheme.onSurface,
                        )
                        val meta = buildString {
                            if (isActive) append("Active · ")
                            append(if (profile.isDefault) "Default · Syncs" else "Local only")
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isActive) scheme.primary else scheme.onSurfaceVariant,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(CircleShape)
                            .etchedClickable(CircleShape, onClickLabel = "Edit ${profile.name}") {
                                editingProfile = profile
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        SolarIcon(
                            icon = SolarIcons.OUTLINE_EDIT,
                            contentDescription = "Edit profile",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    if (!profile.isDefault) {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(CircleShape)
                                .etchedClickable(CircleShape, onClickLabel = "Delete ${profile.name}") {
                                    deletingProfile = profile
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            SolarIcon(
                                icon = SolarIcons.TRASH,
                                contentDescription = "Delete profile",
                                tint = scheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(scheme.primary)
                    .etchedClickable(RoundedCornerShape(24.dp), onClickLabel = "New profile") {
                        showCreateDialog = true
                    }
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "New profile",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onPrimary,
                )
            }
        }
    }

    if (showCreateDialog) {
        ProfileEditorDialog(
            title = "New profile",
            initialName = "",
            initialColorIndex = profilesState.profiles.size,
            initialIcon = "user",
            initialEmoji = "",
            confirmLabel = "Create",
            onConfirm = { name, colorIdx, icon, emoji ->
                showCreateDialog = false
                callbacks.onCreateProfile(name, colorIdx, icon, emoji)
            },
            onDismiss = { showCreateDialog = false },
        )
    }

    editingProfile?.let { prof ->
        ProfileEditorDialog(
            title = "Edit profile",
            initialName = prof.name,
            initialColorIndex = prof.colorIndex,
            initialIcon = prof.icon,
            initialEmoji = prof.emoji,
            confirmLabel = "Save",
            onConfirm = { name, colorIdx, icon, emoji ->
                editingProfile = null
                callbacks.onRenameProfile(prof.id, name, colorIdx, icon, emoji)
            },
            onDismiss = { editingProfile = null },
        )
    }

    deletingProfile?.let { prof ->
        EtchedDialog(
            title = "Delete ${prof.name}?",
            message = "This permanently deletes all open tabs, cookies, site storage, history, bookmarks, shortcuts, and site permissions for ${prof.name}. Other profiles are untouched.",
            confirmLabel = "Delete",
            dismissLabel = "Cancel",
            onConfirm = {
                deletingProfile = null
                callbacks.onDeleteProfile(prof.id)
            },
            onDismiss = { deletingProfile = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileEditorDialog(
    title: String,
    initialName: String,
    initialColorIndex: Int,
    initialIcon: String,
    initialEmoji: String,
    confirmLabel: String,
    onConfirm: (name: String, colorIndex: Int, icon: String, emoji: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val palette = profileAccentColors()
    var name by remember { mutableStateOf(initialName) }
    var colorIdx by remember { mutableIntStateOf(initialColorIndex.mod(palette.size)) }
    var iconKey by remember { mutableStateOf(initialIcon.ifBlank { "user" }) }
    var emoji by remember { mutableStateOf(ProfileIdentityValidator.sanitizeEmoji(initialEmoji)) }
    var emojiFeedback by remember { mutableStateOf<String?>(null) }

    val previewProfile = ProfileInfo(
        id = "preview",
        name = name.trim().ifBlank { "Profile" },
        contextId = "preview",
        colorIndex = colorIdx,
        icon = iconKey,
        emoji = emoji,
    )

    EtchedDialog(
        title = title,
        confirmLabel = confirmLabel,
        dismissLabel = "Cancel",
        onConfirm = {
            onConfirm(
                name.trim().ifBlank { "Profile" },
                colorIdx,
                iconKey,
                ProfileIdentityValidator.sanitizeEmoji(emoji),
            )
        },
        onDismiss = onDismiss,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ProfileAvatar(profile = previewProfile, size = 48.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(tokens.dockFill)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (name.isEmpty()) {
                            Text(
                                "Profile name (e.g. Work)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        BasicTextField(
                            value = name,
                            onValueChange = { name = it.take(32) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                            cursorBrush = SolidColor(scheme.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                // Optional single emoji (uses system emoji keyboard)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(tokens.dockFill)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (emoji.isEmpty()) {
                                Text(
                                    "Custom emoji (optional)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                            BasicTextField(
                                value = emoji,
                                onValueChange = { raw ->
                                    if (raw.isEmpty()) {
                                        emoji = ""
                                        emojiFeedback = null
                                    } else {
                                        val picked = ProfileIdentityValidator.pickSingleEmojiFromInput(raw)
                                        if (picked.isNotEmpty()) {
                                            emoji = picked
                                            emojiFeedback = if (!ProfileIdentityValidator.isSingleEmoji(raw)) {
                                                "Using one emoji"
                                            } else {
                                                null
                                            }
                                        } else {
                                            emojiFeedback = "Enter a single emoji"
                                        }
                                    }
                                },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                                cursorBrush = SolidColor(scheme.primary),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (emoji.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(tokens.dockFill)
                                    .etchedClickable(CircleShape, onClickLabel = "Clear emoji") {
                                        emoji = ""
                                        emojiFeedback = null
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                SolarIcon(
                                    icon = SolarIcons.CLOSE,
                                    contentDescription = "Clear emoji",
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                    if (emojiFeedback != null) {
                        Text(
                            text = emojiFeedback!!,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.primary,
                        )
                    }
                }

                // Built-in icon picker (used when no emoji is set; "letter" falls back to initial)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProfileIdentityValidator.BUILT_IN_ICON_KEYS.forEach { key ->
                        val selected = emoji.isEmpty() && iconKey == key
                        val iconRes = profileIconForKey(key)
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) scheme.primaryContainer else tokens.dockFill,
                                )
                                .etchedClickable(
                                    CircleShape,
                                    onClickLabel = if (key == "letter") "First letter" else "Icon $key",
                                ) {
                                    iconKey = key
                                    emoji = ""
                                    emojiFeedback = null
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (iconRes != null) {
                                SolarIcon(
                                    icon = iconRes,
                                    contentDescription = null,
                                    tint = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            } else {
                                Text(
                                    text = previewProfile.name.take(1).uppercase().ifBlank { "P" },
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // Accent color picker
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    palette.forEachIndexed { idx, (color, onColor) ->
                        val selected = idx == colorIdx
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .etchedClickable(CircleShape, onClickLabel = "Color ${idx + 1}") {
                                    colorIdx = idx
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(color),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    SolarIcon(
                                        icon = SolarIcons.CHECK,
                                        contentDescription = "Selected",
                                        tint = onColor,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
    )
}
