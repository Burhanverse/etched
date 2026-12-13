// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import com.etched.browser.coreui.components.EtchedCardGroup
import com.etched.browser.coreui.components.EtchedDivider
import com.etched.browser.coreui.components.EtchedHeaderBar
import com.etched.browser.coreui.components.EtchedNavRow
import com.etched.browser.coreui.components.EtchedSectionLabel
import com.etched.browser.coreui.components.EtchedToggleRow
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedPalette
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.engineapi.SearchEngine
import com.etched.browser.engineapi.TrackingProtectionLevel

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

    BackHandler(enabled = page != SettingsPage.MAIN) {
        page = SettingsPage.MAIN
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EtchedThemeTokens.colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        when (page) {
            SettingsPage.MAIN -> EtchedHeaderBar("Settings", trailingLabel = "Done", onTrailingClick = onClose)
            SettingsPage.APPEARANCE -> EtchedHeaderBar("Appearance", onBack = { page = SettingsPage.MAIN })
            SettingsPage.SEARCH_ENGINE -> EtchedHeaderBar("Search Engine", onBack = { page = SettingsPage.MAIN })
            SettingsPage.ABOUT -> EtchedHeaderBar("About Etched", onBack = { page = SettingsPage.MAIN })
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp),
        ) {
            when (page) {
                SettingsPage.MAIN -> {
                    EtchedCardGroup {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenArchive)
                                .padding(vertical = 14.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SolarIcon(
                                SolarIcons.ARCHIVE,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (archivedCount > 0) "Archive ($archivedCount)" else "Archive",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }

                    EtchedSectionLabel("General")
                    EtchedCardGroup {
                        val themeLabel = settings.themeMode.name.lowercase().replaceFirstChar { it.uppercase() }
                        EtchedNavRow(
                            SolarIcons.TUNING,
                            Color(0xFFC77185),
                            "Appearance",
                            "${if (settings.glassEnabled) "Glass" else "Classic"}, $themeLabel",
                        ) { page = SettingsPage.APPEARANCE }
                        EtchedDivider()
                        EtchedToggleRow(
                            SolarIcons.GLOBE,
                            Color(0xFF6B77BA),
                            "Material You",
                            settings.useMaterialYou,
                        ) { onUpdateSettings { s -> s.copy(useMaterialYou = it) } }
                        EtchedDivider()
                        EtchedNavRow(
                            SolarIcons.EXTENSIONS,
                            Color(0xFF3DA678),
                            "Extensions",
                            "$extensionCount installed",
                            onOpenExtensions,
                        )
                        EtchedDivider()
                        EtchedNavRow(SolarIcons.PHONE, Color(0xFF4F88B8), "Default Browser") {
                            val intent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching { context.startActivity(intent) }
                        }
                    }

                    EtchedSectionLabel("Search & Tabs")
                    EtchedCardGroup {
                        EtchedNavRow(
                            SolarIcons.SEARCH,
                            Color(0xFF2882E6),
                            "Search Engine",
                            SearchEngine.byId(settings.searchEngineId).name,
                        ) { page = SettingsPage.SEARCH_ENGINE }
                        EtchedDivider()
                        EtchedNavRow(
                            SolarIcons.ARCHIVE,
                            Color(0xFF8E5AD1),
                            "Archive Inactive Tabs",
                            formatArchiveHours(settings.archiveAfterHours),
                        ) {
                            val next = cycleArchiveHours(settings.archiveAfterHours)
                            onUpdateSettings { s -> s.copy(archiveAfterHours = next) }
                        }
                    }

                    EtchedSectionLabel("Privacy")
                    EtchedCardGroup {
                        EtchedNavRow(
                            SolarIcons.SHIELD,
                            Color(0xFF3DA678),
                            "Tracking Protection",
                            settings.trackingProtection.name.lowercase().replaceFirstChar { it.uppercase() },
                        ) {
                            val levels = TrackingProtectionLevel.entries
                            val next = levels[(settings.trackingProtection.ordinal + 1) % levels.size]
                            onUpdateSettings { s -> s.copy(trackingProtection = next) }
                        }
                        EtchedDivider()
                        EtchedToggleRow(
                            SolarIcons.LOCK,
                            Color(0xFF4F88B8),
                            "HTTPS-Only Mode",
                            settings.httpsOnly,
                        ) { onUpdateSettings { s -> s.copy(httpsOnly = it) } }
                        EtchedDivider()
                        EtchedNavRow(
                            SolarIcons.TRASH,
                            Color(0xFFE05260),
                            "Clear Browsing Data",
                            onClick = onOpenClearData,
                        )
                    }

                    EtchedSectionLabel("About")
                    EtchedCardGroup {
                        EtchedNavRow(SolarIcons.SUN, Color(0xFFF09638), "Show Onboarding", onClick = onOpenOnboarding)
                        EtchedDivider()
                        EtchedNavRow(SolarIcons.INFO, Color(0xFF8C929A), "About Etched") {
                            page = SettingsPage.ABOUT
                        }
                    }
                }

                SettingsPage.APPEARANCE -> {
                    EtchedCardGroup {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Color",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            )
                            if (settings.useMaterialYou) {
                                Text(
                                    "Material You active",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            EtchedPalette.PRESETS.forEachIndexed { idx, preset ->
                                val selected = !settings.useMaterialYou && settings.accentIndex == idx
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(Color(preset.accentArgb))
                                        .then(
                                            if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                            else Modifier,
                                        )
                                        .clickable {
                                            onUpdateSettings { s -> s.copy(useMaterialYou = false, accentIndex = idx) }
                                        },
                                )
                            }
                        }
                    }

                    EtchedSectionLabel("Interface Style")
                    EtchedCardGroup {
                        ChoiceRow("Glass (Haze)", settings.glassEnabled) {
                            onUpdateSettings { s -> s.copy(glassEnabled = true) }
                        }
                        EtchedDivider(insetStart = 16.dp)
                        ChoiceRow("Classic (Solid)", !settings.glassEnabled) {
                            onUpdateSettings { s -> s.copy(glassEnabled = false) }
                        }
                        if (settings.glassEnabled) {
                            EtchedDivider(insetStart = 16.dp)
                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                                Text("Glass Tint Opacity", style = MaterialTheme.typography.bodyMedium)
                                Slider(
                                    value = settings.glassIntensity,
                                    onValueChange = { v -> onUpdateSettings { s -> s.copy(glassIntensity = v) } },
                                    valueRange = 0.66f..0.86f,
                                )
                            }
                        }
                    }

                    EtchedSectionLabel("Light or Dark")
                    EtchedCardGroup {
                        ThemeMode.entries.forEachIndexed { i, mode ->
                            ChoiceRow(mode.name.lowercase().replaceFirstChar { it.uppercase() }, settings.themeMode == mode) {
                                onUpdateSettings { s -> s.copy(themeMode = mode) }
                            }
                            if (i < ThemeMode.entries.lastIndex) EtchedDivider(insetStart = 16.dp)
                        }
                    }
                    Text(
                        "System follows this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                    )

                    EtchedSectionLabel("Tabs Layout")
                    EtchedCardGroup {
                        ChoiceRow("Stack", settings.tabLayout == TabLayoutMode.STACK) {
                            onUpdateSettings { s -> s.copy(tabLayout = TabLayoutMode.STACK) }
                        }
                        EtchedDivider(insetStart = 16.dp)
                        ChoiceRow("Grid", settings.tabLayout == TabLayoutMode.GRID) {
                            onUpdateSettings { s -> s.copy(tabLayout = TabLayoutMode.GRID) }
                        }
                    }
                    Text(
                        "How your open tabs are laid out. Swipe up on the bottom bar to see them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                    )
                }

                SettingsPage.SEARCH_ENGINE -> {
                    EtchedCardGroup {
                        SearchEngine.BUILT_IN.forEachIndexed { i, engine ->
                            ChoiceRow(engine.name, settings.searchEngineId == engine.id) {
                                onUpdateSettings { s -> s.copy(searchEngineId = engine.id) }
                            }
                            if (i < SearchEngine.BUILT_IN.lastIndex) EtchedDivider(insetStart = 16.dp)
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
                    EtchedCardGroup {
                        EtchedNavRow(SolarIcons.INFO, Color(0xFF4F88B8), "License: GPL-3.0-only") {}
                        EtchedDivider()
                        EtchedNavRow(SolarIcons.SHIELD, Color(0xFF3DA678), "GeckoView 162 (MPL-2.0)") {}
                        EtchedDivider()
                        EtchedNavRow(SolarIcons.SUN, Color(0xFFD99E32), "Solar Icons BoldDuotone (CC BY 4.0)") {}
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (selected) {
            SolarIcon(
                SolarIcons.CHECK,
                "Selected",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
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
