// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLengthTrim
import com.etched.browser.coreui.components.rememberSyncedTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etched.browser.coreui.components.EtchedActionPill
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.components.EtchedRoundButton
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.overlays.AnchoredMenuGeometry
import com.etched.browser.coreui.overlays.AnchoredRectPx
import com.etched.browser.coreui.overlays.EtchedDialog
import com.etched.browser.coreui.overlays.LocalOverlayPortal
import com.etched.browser.coreui.overlays.LocalOverlayStackDepth
import com.etched.browser.coreui.overlays.PortalEntry
import com.etched.browser.coreui.overlays.resolveOverlayBackdrop
import com.etched.browser.coreui.theme.BackdropLayerKind
import com.etched.browser.coreui.theme.BackdropLayerSource
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import com.etched.browser.coreui.theme.rememberBackdropLayer
import java.util.UUID
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.ProfileIdentityValidator
import com.etched.browser.engineapi.ProfileInfo

@androidx.compose.runtime.Immutable
data class ShellProfilesState(
    val profiles: List<ProfileInfo> = listOf(
        ProfileInfo(DEFAULT_PROFILE_ID, "Default", DEFAULT_PROFILE_ID, isDefault = true),
    ),
    val activeProfileId: String = DEFAULT_PROFILE_ID,
    val singleProfileMode: Boolean = true,
    val lockedProfileIds: Set<String> = emptySet(),
) {
    val activeProfile: ProfileInfo
        get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.first()

    val showSwitcher: Boolean
        get() = !singleProfileMode || profiles.size > 1

    fun isProfileLocked(profileId: String): Boolean =
        profileId in lockedProfileIds || profiles.firstOrNull { it.id == profileId }?.locked == true
}

data class ShellProfilesCallbacks(
    val onSwitchProfile: (profileId: String) -> Unit = {},
    val onCreateProfile: (name: String, colorIndex: Int, icon: String, emoji: String) -> Unit = { _, _, _, _ -> },
    val onRenameProfile: (profileId: String, name: String, colorIndex: Int, icon: String, emoji: String) -> Unit = { _, _, _, _, _ -> },
    val onDeleteProfile: (profileId: String) -> Unit = {},
    val onSetProfileLocked: (profileId: String, locked: Boolean) -> Unit = { _, _ -> },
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

/**
 * Anchored frosted drop-down menu for switching profiles, reusing the existing popup menu glass
 * style (`GlassSurface` + `BackdropLayerKind.POPUP` portal). Opens under the tab-switcher chip or
 * above the bottom-bar tab-count button, flipping and clamping inside the viewport.
 */
@Composable
fun ProfileAnchoredMenu(
    anchorBounds: AnchoredRectPx?,
    preferAbove: Boolean,
    alignEndOfAnchor: Boolean,
    profilesState: ShellProfilesState,
    tabCountsByProfile: Map<String, Int>,
    reopenClosedCount: Int = 0,
    onReopenClosedTab: (() -> Unit)? = null,
    onSwitchProfile: (String) -> Unit,
    onManageProfiles: () -> Unit,
    anchorFocusRequester: FocusRequester? = null,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val depth = LocalOverlayStackDepth.current
    val animationsEnabled = rememberAnimationsEnabled()
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val orientation = LocalConfiguration.current.orientation
    val initialOrientation = remember { orientation }

    val layerId = remember { "profile_menu_${UUID.randomUUID()}" }
    val entry = rememberBackdropLayer(
        id = layerId,
        kind = BackdropLayerKind.POPUP,
        source = BackdropLayerSource.SolidFallback,
        active = true,
    )
    val backdrop = resolveOverlayBackdrop(layerId, BackdropLayerKind.POPUP, entry.zOrder, entry.sequence)
    val menuFocusRequester = remember { FocusRequester() }
    val reveal = remember { Animatable(if (animationsEnabled) 0f else 1f) }
    var measuredWidthPx by remember { mutableIntStateOf(0) }
    var measuredHeightPx by remember { mutableIntStateOf(0) }

    fun dismissAndRestoreFocus() {
        onDismiss()
        runCatching { anchorFocusRequester?.requestFocus() }
    }

    LaunchedEffect(orientation) {
        if (orientation != initialOrientation) dismissAndRestoreFocus()
    }
    LaunchedEffect(Unit) {
        if (animationsEnabled) {
            reveal.animateTo(1f, tween(durationMillis = 160, easing = FastOutSlowInEasing))
        }
        runCatching { menuFocusRequester.requestFocus() }
    }

    com.etched.browser.coreui.theme.RegisterBackHandler(
        com.etched.browser.browser.BackPriority.POPUP,
    ) { dismissAndRestoreFocus() }

    val portal = LocalOverlayPortal.current
    val overlayBody: @Composable BoxScope.() -> Unit = {
        CompositionLocalProvider(LocalOverlayStackDepth provides (depth + 1)) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .semantics { paneTitle = "Switch profile" },
            ) {
                // Transparent outside-tap scrim
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = ::dismissAndRestoreFocus,
                        ),
                )

                val vpW = constraints.maxWidth.toFloat()
                val vpH = constraints.maxHeight.toFloat()
                val marginPx = with(density) { 16.dp.toPx() }
                val gapPx = with(density) { 8.dp.toPx() }
                val topInsetPx = WindowInsets.statusBars.getTop(density).toFloat()
                val bottomInsetPx = WindowInsets.navigationBars.getBottom(density).toFloat()
                val defaultWidthPx = with(density) { 256.dp.toPx() }
                val maxCapHeightPx = with(density) { 360.dp.toPx() }
                val estimatedRowPx = with(density) { 54.dp.toPx() }
                val extraRows = (if (onReopenClosedTab != null && reopenClosedCount > 0) 1 else 0) + 1
                val fallbackHeightPx = ((profilesState.profiles.size + extraRows) * estimatedRowPx + with(density) { 12.dp.toPx() })
                    .coerceAtMost(maxCapHeightPx)
                val effectiveAnchor = anchorBounds ?: AnchoredRectPx(
                    left = marginPx,
                    top = topInsetPx + marginPx,
                    right = marginPx + 120f,
                    bottom = topInsetPx + marginPx + 48f,
                )
                val placement = AnchoredMenuGeometry.computePlacement(
                    anchor = effectiveAnchor,
                    menuWidthPx = if (measuredWidthPx > 0) measuredWidthPx.toFloat() else defaultWidthPx,
                    estimatedMenuHeightPx = if (measuredHeightPx > 0) measuredHeightPx.toFloat() else fallbackHeightPx,
                    viewportWidthPx = vpW,
                    viewportHeightPx = vpH,
                    preferAbove = preferAbove,
                    alignEndOfAnchor = alignEndOfAnchor,
                    isRtl = isRtl,
                    marginPx = marginPx,
                    gapPx = gapPx,
                    topInsetPx = topInsetPx,
                    bottomInsetPx = bottomInsetPx,
                    maxCapHeightPx = maxCapHeightPx,
                )
                val maxHeightDp = with(density) { placement.maxHeightPx.toDp() }

                GlassSurface(
                    hazeState = backdrop.hazeState,
                    hasHazeSource = backdrop.hasHazeSource,
                    backdropSnapshot = backdrop.snapshot,
                    backdropState = backdrop.backdropState,
                    glassEnabled = backdrop.glassEnabled,
                    glassIntensity = backdrop.glassIntensity,
                    tintOverride = null,
                    shape = RoundedCornerShape(com.etched.browser.coreui.theme.EtchedUiTokens.CardCornerRadius),
                    elevated = true,
                    modifier = Modifier
                        .offset { IntOffset(placement.xPx, placement.yPx) }
                        .width(256.dp)
                        .onSizeChanged {
                            measuredWidthPx = it.width
                            measuredHeightPx = it.height
                        }
                        .graphicsLayer {
                            val p = reveal.value
                            alpha = p
                            val s = 0.90f + 0.10f * p
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(placement.pivotXFraction, placement.pivotYFraction)
                        },
                ) {
                    Column(
                        modifier = Modifier
                            .heightIn(max = maxHeightDp)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = com.etched.browser.coreui.theme.EtchedUiTokens.MenuInnerPadding),
                    ) {
                        val palette = profileAccentColors()
                        val rowShape = RoundedCornerShape(com.etched.browser.coreui.theme.EtchedUiTokens.MenuRowCornerRadius)
                        profilesState.profiles.forEachIndexed { idx, profile ->
                            val isActive = profile.id == profilesState.activeProfileId
                            val isLocked = profilesState.isProfileLocked(profile.id)
                            val tabCount = tabCountsByProfile[profile.id] ?: 0
                            val countLabel = if (isLocked && !isActive) {
                                "Locked"
                            } else if (tabCount == 1) {
                                "1 tab"
                            } else {
                                "$tabCount tabs"
                            }
                            val (badgeColor, _) = palette[profile.colorIndex.mod(palette.size)]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = com.etched.browser.coreui.theme.EtchedUiTokens.ControlHeight)
                                    .padding(horizontal = com.etched.browser.coreui.theme.EtchedUiTokens.MenuInnerPadding)
                                    .clip(rowShape)
                                    .background(if (isActive) badgeColor.copy(alpha = 0.14f) else Color.Transparent)
                                    .then(if (idx == 0) Modifier.focusRequester(menuFocusRequester) else Modifier)
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = "Profile: ${profile.name}"
                                        selected = isActive
                                    }
                                    .etchedClickable(
                                        rowShape,
                                        onClickLabel = "Switch to ${profile.name}",
                                    ) {
                                        dismissAndRestoreFocus()
                                        if (profile.id != profilesState.activeProfileId) {
                                            onSwitchProfile(profile.id)
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ProfileAvatar(profile = profile, size = 30.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = profile.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (profile.isDefault) "$countLabel · Default" else countLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isActive) scheme.primary else scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (isLocked) {
                                    SolarIcon(
                                        icon = SolarIcons.LOCK,
                                        contentDescription = "Locked",
                                        tint = if (isActive) scheme.primary else scheme.onSurfaceVariant,
                                        modifier = Modifier.size(com.etched.browser.coreui.theme.EtchedUiTokens.InlineIndicatorSize),
                                    )
                                }
                                if (isActive) {
                                    SolarIcon(
                                        icon = SolarIcons.CHECK,
                                        contentDescription = "Active profile",
                                        tint = scheme.primary,
                                        modifier = Modifier.size(com.etched.browser.coreui.theme.EtchedUiTokens.ControlIconSize),
                                    )
                                }
                            }
                        }
                        if (onReopenClosedTab != null && reopenClosedCount > 0) {
                            Spacer(Modifier.height(2.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = com.etched.browser.coreui.theme.EtchedUiTokens.ControlHeight)
                                    .padding(horizontal = com.etched.browser.coreui.theme.EtchedUiTokens.MenuInnerPadding)
                                    .clip(rowShape)
                                    .etchedClickable(
                                        rowShape,
                                        onClickLabel = "Reopen closed tab",
                                    ) {
                                        dismissAndRestoreFocus()
                                        onReopenClosedTab()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                SolarIcon(
                                    icon = SolarIcons.UNDO,
                                    contentDescription = null,
                                    tint = scheme.onSurface,
                                    modifier = Modifier.size(com.etched.browser.coreui.theme.EtchedUiTokens.ControlIconSize),
                                )
                                Text(
                                    text = "Reopen closed tab",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = com.etched.browser.coreui.theme.EtchedUiTokens.ControlHeight)
                                .padding(horizontal = com.etched.browser.coreui.theme.EtchedUiTokens.MenuInnerPadding)
                                .clip(rowShape)
                                .etchedClickable(
                                    rowShape,
                                    onClickLabel = "Manage profiles",
                                ) {
                                    dismissAndRestoreFocus()
                                    onManageProfiles()
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SolarIcon(
                                icon = SolarIcons.PROFILES,
                                contentDescription = null,
                                tint = scheme.primary,
                                modifier = Modifier.size(com.etched.browser.coreui.theme.EtchedUiTokens.ControlIconSize),
                            )
                            Text(
                                text = "Manage profiles",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
    val currentBody by rememberUpdatedState(overlayBody)
    if (portal != null) {
        DisposableEffect(portal, layerId, entry.zOrder, entry.sequence) {
            portal.upsert(PortalEntry(layerId, entry.zOrder, entry.sequence) { currentBody() })
            onDispose { portal.remove(layerId) }
        }
    } else {
        Box(modifier = Modifier.fillMaxSize()) { currentBody() }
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
                text = "Each profile keeps separate cookies, site storage, history, bookmarks, shortcuts, recently closed tabs, archived tabs, web apps, and site permissions. Private tabs stay in memory only and never persist.\n\nShared globally (no per-profile engine API or OS-shared): extensions, translation language exclusions, downloads & notifications, favicon cache, text zoom, and global Clear data (cookies/cache/site data). Only the Default profile syncs and exports bookmarks.",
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
                val isLocked = profilesState.isProfileLocked(profile.id)
                val (badgeColor, _) = palette[profile.colorIndex.mod(palette.size)]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
                        .clip(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius))
                        .background(if (isActive) badgeColor.copy(alpha = 0.14f) else Color.Transparent)
                        .semantics {
                            contentDescription = "Profile: ${profile.name}"
                        }
                        .etchedClickable(RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius), onClickLabel = "Switch to ${profile.name}") {
                            callbacks.onSwitchProfile(profile.id)
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProfileAvatar(profile = profile, size = EtchedUiTokens.PillInnerBadgeSize)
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
                            if (isLocked) append(" · Locked")
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isActive) scheme.primary else scheme.onSurfaceVariant,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        EtchedRoundButton(
                            icon = SolarIcons.LOCK,
                            contentDescription = if (isLocked) "Unlock settings for ${profile.name}" else "Lock ${profile.name}",
                            tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                            containerColor = if (isLocked) scheme.primaryContainer else null,
                            contentColor = if (isLocked) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                            onClick = { callbacks.onSetProfileLocked(profile.id, !isLocked) },
                        )
                        EtchedRoundButton(
                            icon = SolarIcons.OUTLINE_EDIT,
                            contentDescription = "Edit ${profile.name}",
                            tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                            contentColor = scheme.onSurfaceVariant,
                            onClick = { editingProfile = profile },
                        )
                        if (!profile.isDefault) {
                            EtchedRoundButton(
                                icon = SolarIcons.TRASH,
                                contentDescription = "Delete ${profile.name}",
                                tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                                contentColor = scheme.error,
                                onClick = { deletingProfile = profile },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            EtchedActionPill(
                label = "New profile",
                tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                style = EtchedPillStyle.PRIMARY,
                onClick = { showCreateDialog = true },
            )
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
                    ProfileAvatar(profile = previewProfile, size = EtchedUiTokens.ControlHeight)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
                            .clip(RoundedCornerShape(EtchedUiTokens.FieldCornerRadius))
                            .background(tokens.dockFill)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        val nameState = rememberSyncedTextFieldState(
                            value = name,
                            onValueChange = { name = it.take(32) },
                        )
                        BasicTextField(
                            state = nameState,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            inputTransformation = InputTransformation.maxLengthTrim(32),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                            cursorBrush = SolidColor(scheme.primary),
                            modifier = Modifier.fillMaxWidth(),
                            decorator = { inner ->
                                if (nameState.text.isEmpty()) {
                                    Text(
                                        "Profile name (e.g. Work)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                                inner()
                            },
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
                        val emojiState = rememberSyncedTextFieldState(
                            value = emoji,
                            onValueChange = { raw ->
                                emoji = if (raw.isEmpty()) {
                                    ""
                                } else {
                                    ProfileIdentityValidator.pickSingleEmojiFromInput(raw)
                                }
                            },
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = EtchedUiTokens.ControlHeight)
                                .clip(RoundedCornerShape(EtchedUiTokens.FieldCornerRadius))
                                .background(tokens.dockFill)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            BasicTextField(
                                state = emojiState,
                                lineLimits = TextFieldLineLimits.SingleLine,
                                inputTransformation = InputTransformation {
                                    val raw = asCharSequence().toString()
                                    if (raw.isEmpty()) {
                                        emojiFeedback = null
                                    } else {
                                        val picked = ProfileIdentityValidator.pickSingleEmojiFromInput(raw)
                                        if (picked.isNotEmpty()) {
                                            if (picked != raw) {
                                                replace(0, length, picked)
                                            }
                                            emojiFeedback = if (!ProfileIdentityValidator.isSingleEmoji(raw)) {
                                                "Using one emoji"
                                            } else {
                                                null
                                            }
                                        } else {
                                            revertAllChanges()
                                            emojiFeedback = "Enter a single emoji"
                                        }
                                    }
                                },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                                cursorBrush = SolidColor(scheme.primary),
                                modifier = Modifier.fillMaxWidth(),
                                decorator = { inner ->
                                    if (emojiState.text.isEmpty()) {
                                        Text(
                                            "Custom emoji (optional)",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = scheme.onSurfaceVariant,
                                        )
                                    }
                                    inner()
                                },
                            )
                        }
                        if (emojiState.text.isNotEmpty()) {
                            EtchedRoundButton(
                                icon = SolarIcons.CLOSE,
                                contentDescription = "Clear emoji",
                                tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                                containerColor = tokens.dockFill,
                                contentColor = scheme.onSurfaceVariant,
                                onClick = {
                                    emojiState.clearText()
                                    emoji = ""
                                    emojiFeedback = null
                                },
                            )
                        }
                    }
                    emojiFeedback?.let { feedback ->
                        Text(
                            text = feedback,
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
                                .size(EtchedUiTokens.ControlHeight)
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
                                    modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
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
                                .size(EtchedUiTokens.ControlHeight)
                                .clip(CircleShape)
                                .etchedClickable(CircleShape, onClickLabel = "Color ${idx + 1}") {
                                    colorIdx = idx
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(EtchedUiTokens.PillInnerBadgeSize)
                                    .clip(CircleShape)
                                    .background(color),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    SolarIcon(
                                        icon = SolarIcons.CHECK,
                                        contentDescription = "Selected",
                                        tint = onColor,
                                        modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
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
