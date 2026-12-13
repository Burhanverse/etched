// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.TabLayoutMode
import com.etched.browser.browser.ThemeMode
import com.etched.browser.coreui.R
import com.etched.browser.coreui.components.EtchedBadgeRole
import com.etched.browser.coreui.components.EtchedChoiceRow
import com.etched.browser.coreui.components.EtchedFrostedCard
import com.etched.browser.coreui.components.EtchedFrostedSection
import com.etched.browser.coreui.components.EtchedHeaderBar
import com.etched.browser.coreui.components.EtchedNavRow
import com.etched.browser.coreui.components.EtchedSectionLabel
import com.etched.browser.coreui.components.EtchedToggleRow
import com.etched.browser.coreui.components.SegmentPosition
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.components.segmentPositionFor
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedAmbientBackdrop
import com.etched.browser.coreui.theme.EtchedPalette
import com.etched.browser.engineapi.SearchEngine
import com.etched.browser.engineapi.TrackingProtectionLevel
import dev.chrisbanes.haze.rememberHazeState

private enum class SettingsPage {
    MAIN,
    APPEARANCE,
    SEARCH_ENGINE,
    ABOUT,
}

@Composable
fun SettingsScreen(
    settings: BrowserSettings,
    extensionCount: Int,
    archivedCount: Int = 0,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onOpenArchive: () -> Unit = {},
    onOpenExtensions: () -> Unit,
    onOpenClearData: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onClose: () -> Unit,
) {
    var page by remember { mutableStateOf(SettingsPage.MAIN) }
    val context = LocalContext.current
    val hazeState = rememberHazeState()
    val glass = settings.glassEnabled

    BackHandler(enabled = page != SettingsPage.MAIN) {
        page = SettingsPage.MAIN
    }

    EtchedAmbientBackdrop(hazeState = hazeState) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            when (page) {
                SettingsPage.MAIN -> EtchedHeaderBar(
                    title = "Settings",
                    hazeState = hazeState,
                    glassEnabled = glass,
                    onClose = onClose,
                )
                SettingsPage.APPEARANCE -> EtchedHeaderBar(
                    title = "Appearance",
                    hazeState = hazeState,
                    glassEnabled = glass,
                    onBack = { page = SettingsPage.MAIN },
                )
                SettingsPage.SEARCH_ENGINE -> EtchedHeaderBar(
                    title = "Search Engine",
                    hazeState = hazeState,
                    glassEnabled = glass,
                    onBack = { page = SettingsPage.MAIN },
                )
                SettingsPage.ABOUT -> EtchedHeaderBar(
                    title = "About Etched",
                    hazeState = hazeState,
                    glassEnabled = glass,
                    onBack = { page = SettingsPage.MAIN },
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 28.dp),
            ) {
                when (page) {
                    SettingsPage.MAIN -> {
                        EtchedFrostedSection {
                            EtchedFrostedCard(
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.SINGLE,
                                onClick = onOpenArchive,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 15.dp, horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    SolarIcon(
                                        SolarIcons.ARCHIVE,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (archivedCount > 0) "Archive ($archivedCount)" else "Archive",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    )
                                }
                            }
                        }

                        EtchedSectionLabel("General")
                        EtchedFrostedSection {
                            val themeLabel = settings.themeMode.name.lowercase().replaceFirstChar { it.uppercase() }
                            EtchedNavRow(
                                icon = SolarIcons.TUNING,
                                role = EtchedBadgeRole.PRIMARY,
                                title = "Appearance",
                                value = "${if (glass) "Glass" else "Classic"}, $themeLabel",
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.TOP,
                            ) { page = SettingsPage.APPEARANCE }

                            EtchedToggleRow(
                                icon = SolarIcons.GLOBE,
                                role = EtchedBadgeRole.TERTIARY,
                                title = "Material You",
                                checked = settings.useMaterialYou,
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.MIDDLE,
                            ) { onUpdateSettings { s -> s.copy(useMaterialYou = it) } }

                            EtchedNavRow(
                                icon = SolarIcons.EXTENSIONS,
                                role = EtchedBadgeRole.SECONDARY,
                                title = "Extensions",
                                value = "$extensionCount installed",
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.MIDDLE,
                                onClick = onOpenExtensions,
                            )

                            EtchedNavRow(
                                icon = SolarIcons.PHONE,
                                role = EtchedBadgeRole.NEUTRAL,
                                title = "Default Browser",
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.BOTTOM,
                            ) {
                                val intent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { context.startActivity(intent) }
                            }
                        }

                        EtchedSectionLabel("Search & Tabs")
                        EtchedFrostedSection {
                            EtchedNavRow(
                                icon = SolarIcons.SEARCH,
                                role = EtchedBadgeRole.PRIMARY,
                                title = "Search Engine",
                                value = SearchEngine.byId(settings.searchEngineId).name,
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.TOP,
                            ) { page = SettingsPage.SEARCH_ENGINE }

                            EtchedNavRow(
                                icon = SolarIcons.ARCHIVE,
                                role = EtchedBadgeRole.SECONDARY,
                                title = "Archive Inactive Tabs",
                                value = formatArchiveHours(settings.archiveAfterHours),
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.BOTTOM,
                            ) {
                                val next = cycleArchiveHours(settings.archiveAfterHours)
                                onUpdateSettings { s -> s.copy(archiveAfterHours = next) }
                            }
                        }

                        EtchedSectionLabel("Privacy")
                        EtchedFrostedSection {
                            EtchedNavRow(
                                icon = SolarIcons.SHIELD,
                                role = EtchedBadgeRole.PRIMARY,
                                title = "Tracking Protection",
                                value = settings.trackingProtection.name.lowercase().replaceFirstChar { it.uppercase() },
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.TOP,
                            ) {
                                val levels = TrackingProtectionLevel.entries
                                val next = levels[(settings.trackingProtection.ordinal + 1) % levels.size]
                                onUpdateSettings { s -> s.copy(trackingProtection = next) }
                            }

                            EtchedToggleRow(
                                icon = SolarIcons.LOCK,
                                role = EtchedBadgeRole.TERTIARY,
                                title = "HTTPS-Only Mode",
                                checked = settings.httpsOnly,
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.MIDDLE,
                            ) { onUpdateSettings { s -> s.copy(httpsOnly = it) } }

                            EtchedNavRow(
                                icon = SolarIcons.TRASH,
                                role = EtchedBadgeRole.DANGER,
                                title = "Clear Browsing Data",
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.BOTTOM,
                                onClick = onOpenClearData,
                            )
                        }

                        EtchedSectionLabel("About")
                        EtchedFrostedSection {
                            EtchedNavRow(
                                icon = SolarIcons.SUN,
                                role = EtchedBadgeRole.TERTIARY,
                                title = "Show Onboarding",
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.TOP,
                                onClick = onOpenOnboarding,
                            )

                            EtchedNavRow(
                                icon = SolarIcons.INFO,
                                role = EtchedBadgeRole.NEUTRAL,
                                title = "About Etched",
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.BOTTOM,
                            ) { page = SettingsPage.ABOUT }
                        }
                    }

                    SettingsPage.APPEARANCE -> {
                        EtchedSectionLabel("Accent Theme")
                        EtchedFrostedSection {
                            EtchedFrostedCard(
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.SINGLE,
                            ) {
                                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            "Palette",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        )
                                        if (settings.useMaterialYou) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                            ) {
                                                Text(
                                                    "Material You",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(14.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        EtchedPalette.PRESETS.forEachIndexed { idx, preset ->
                                            val selected = !settings.useMaterialYou && settings.accentIndex == idx
                                            Box(
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .etchedClickable(CircleShape) {
                                                        onUpdateSettings { s -> s.copy(useMaterialYou = false, accentIndex = idx) }
                                                    }
                                                    .background(Color(preset.accentArgb), CircleShape)
                                                    .then(
                                                        if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                                        else Modifier,
                                                    ),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        EtchedSectionLabel("Interface Style")
                        EtchedFrostedSection {
                            EtchedChoiceRow(
                                label = "Frosted Glass (Haze)",
                                selected = settings.glassEnabled,
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.TOP,
                            ) { onUpdateSettings { s -> s.copy(glassEnabled = true) } }

                            EtchedChoiceRow(
                                label = "Classic (Solid)",
                                selected = !settings.glassEnabled,
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.BOTTOM,
                            ) { onUpdateSettings { s -> s.copy(glassEnabled = false) } }
                        }

                        EtchedSectionLabel("Light or Dark")
                        EtchedFrostedSection {
                            ThemeMode.entries.forEachIndexed { i, mode ->
                                EtchedChoiceRow(
                                    label = mode.name.lowercase().replaceFirstChar { it.uppercase() },
                                    selected = settings.themeMode == mode,
                                    hazeState = hazeState,
                                    glassEnabled = glass,
                                    position = segmentPositionFor(i, ThemeMode.entries.size),
                                ) { onUpdateSettings { s -> s.copy(themeMode = mode) } }
                            }
                        }
                        Text(
                            "System follows this device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                        )

                        EtchedSectionLabel("Tabs Layout")
                        EtchedFrostedSection {
                            EtchedChoiceRow(
                                label = "Stack",
                                selected = settings.tabLayout == TabLayoutMode.STACK,
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.TOP,
                            ) { onUpdateSettings { s -> s.copy(tabLayout = TabLayoutMode.STACK) } }

                            EtchedChoiceRow(
                                label = "Grid",
                                selected = settings.tabLayout == TabLayoutMode.GRID,
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.BOTTOM,
                            ) { onUpdateSettings { s -> s.copy(tabLayout = TabLayoutMode.GRID) } }
                        }
                        Text(
                            "How your open tabs are laid out. Swipe up on the bottom bar to see them.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                        )
                    }

                    SettingsPage.SEARCH_ENGINE -> {
                        EtchedFrostedSection {
                            SearchEngine.BUILT_IN.forEachIndexed { i, engine ->
                                EtchedChoiceRow(
                                    label = engine.name,
                                    selected = settings.searchEngineId == engine.id,
                                    hazeState = hazeState,
                                    glassEnabled = glass,
                                    position = segmentPositionFor(i, SearchEngine.BUILT_IN.size),
                                ) { onUpdateSettings { s -> s.copy(searchEngineId = engine.id) } }
                            }
                        }
                    }

                    SettingsPage.ABOUT -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_etched_logo),
                                contentDescription = "Etched",
                                modifier = Modifier.size(72.dp),
                            )
                            Spacer(Modifier.height(10.dp))
                            Text("Etched", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "0.2.0 • Built on GeckoView (Lite)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        EtchedFrostedSection {
                            EtchedNavRow(
                                SolarIcons.INFO,
                                EtchedBadgeRole.PRIMARY,
                                "License: GPL-3.0-only",
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.TOP,
                            ) {}
                            EtchedNavRow(
                                SolarIcons.SHIELD,
                                EtchedBadgeRole.SECONDARY,
                                "GeckoView 162 (MPL-2.0)",
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.MIDDLE,
                            ) {}
                            EtchedNavRow(
                                SolarIcons.SUN,
                                EtchedBadgeRole.TERTIARY,
                                "Solar Icons BoldDuotone (CC BY 4.0)",
                                hazeState = hazeState,
                                glassEnabled = glass,
                                position = SegmentPosition.BOTTOM,
                            ) {}
                        }
                    }
                }
            }
        }
    }
}

private fun formatArchiveHours(hours: Int): String = when {
    hours <= 0 -> "Never"
    hours < 24 -> "After ${hours}h"
    hours == 24 -> "After 1 day"
    else -> "After ${hours / 24} days"
}

private fun cycleArchiveHours(current: Int): Int {
    val options = listOf(1, 12, 24, 168, 0)
    val idx = options.indexOf(current)
    return if (idx < 0) 24 else options[(idx + 1) % options.size]
}
