// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.coreui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.components.EtchedActionPill
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.engineapi.ProfileInfo

/**
 * Opaque full-screen cover rendered over a locked profile until the user authenticates or
 * switches to another profile. Consumes all pointer events so touches never reach engine views,
 * and never exposes tabs, counts, URLs, or previews of locked profiles.
 */
@Composable
fun ProfileLockCover(
    profileName: String,
    glassEnabled: Boolean,
    authenticating: Boolean,
    unavailableMessage: String? = null,
    otherProfiles: List<ProfileInfo> = emptyList(),
    lockedProfileIds: Set<String> = emptySet(),
    secondaryLabel: String? = null,
    isAppLock: Boolean = false,
    onUnlock: () -> Unit,
    onSwitchProfile: (String) -> Unit = {},
    onSecondary: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    var pickingProfile by remember(profileName) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.background)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            hazeState = null,
            glassEnabled = glassEnabled,
            shape = RoundedCornerShape(EtchedUiTokens.SheetCornerRadius),
            elevated = true,
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 360.dp)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(EtchedUiTokens.CapsuleHeight)
                        .clip(CircleShape)
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(
                        icon = SolarIcons.LOCK,
                        contentDescription = "$profileName is locked",
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(ControlTier.LARGE.iconSize),
                    )
                }
                Text(
                    text = if (isAppLock) "Etched is locked" else "$profileName is locked",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = unavailableMessage ?: if (isAppLock) {
                        "Unlock to continue browsing."
                    } else {
                        "Unlock to view this profile's tabs and data."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (unavailableMessage != null) scheme.error else scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                if (pickingProfile && otherProfiles.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        otherProfiles.forEach { prof ->
                            val isProfLocked = prof.locked || prof.id in lockedProfileIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = EtchedUiTokens.TouchTargetSize)
                                    .clip(RoundedCornerShape(EtchedUiTokens.SheetCardCornerRadius))
                                    .background(tokens.dockFill)
                                    .etchedClickable(
                                        RoundedCornerShape(EtchedUiTokens.SheetCardCornerRadius),
                                        onClickLabel = "Switch to ${prof.name}",
                                    ) {
                                        pickingProfile = false
                                        onSwitchProfile(prof.id)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ProfileAvatar(profile = prof, size = EtchedUiTokens.MediumControlHeight)
                                Text(
                                    text = prof.name,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isProfLocked) {
                                    SolarIcon(
                                        icon = SolarIcons.LOCK,
                                        contentDescription = "Locked",
                                        tint = scheme.onSurfaceVariant,
                                        modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                                    )
                                }
                            }
                        }
                    }
                    EtchedActionPill(
                        label = "Back",
                        tier = ControlTier.LARGE,
                        style = EtchedPillStyle.SECONDARY,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { pickingProfile = false },
                    )
                } else {
                    Spacer(Modifier.height(4.dp))
                    EtchedActionPill(
                        label = if (authenticating) "Unlocking..." else "Unlock",
                        tier = ControlTier.LARGE,
                        style = EtchedPillStyle.PRIMARY,
                        enabled = !authenticating,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onUnlock,
                    )
                    if (!isAppLock && otherProfiles.isNotEmpty()) {
                        EtchedActionPill(
                            label = "Switch profile",
                            tier = ControlTier.LARGE,
                            style = EtchedPillStyle.SECONDARY,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { pickingProfile = true },
                        )
                    } else if (secondaryLabel != null && onSecondary != null) {
                        EtchedActionPill(
                            label = secondaryLabel,
                            tier = ControlTier.LARGE,
                            style = EtchedPillStyle.SECONDARY,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = onSecondary,
                        )
                    }
                }
            }
        }
    }
}
