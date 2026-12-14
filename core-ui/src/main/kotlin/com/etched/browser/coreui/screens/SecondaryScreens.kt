// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.material3.Button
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.R
import com.etched.browser.coreui.components.EtchedBadgeRole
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
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.PermissionRadarEvent
import com.etched.browser.engineapi.SitePermissionRecord
import com.etched.browser.engineapi.SitePermissionType
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.engineapi.UrlParser
import dev.chrisbanes.haze.rememberHazeState

@Composable
fun StartPage(
    glassEnabled: Boolean = true,
    onOpenOmnibox: () -> Unit,
    onOpenExtensions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hazeState = rememberHazeState()
    EtchedAmbientBackdrop(hazeState = hazeState, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GlassSurface(
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                shape = RoundedCornerShape(32.dp),
                blurRadius = 38.dp,
                elevated = true,
                modifier = Modifier.size(104.dp),
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Image(
                        painter = painterResource(R.drawable.ic_etched_logo),
                        contentDescription = "Etched",
                        modifier = Modifier.size(68.dp),
                    )
                }
            }
            Spacer(Modifier.height(22.dp))
            GlassSurface(
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                shape = CircleShape,
                blurRadius = 34.dp,
                elevated = true,
                modifier = Modifier.etchedClickable(CircleShape, onClick = onOpenExtensions),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SolarIcon(
                        SolarIcons.EXTENSIONS,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Extensions & uBlock Origin",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            GlassSurface(
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                shape = CircleShape,
                blurRadius = 32.dp,
                modifier = Modifier.etchedClickable(CircleShape, onClick = onOpenOmnibox),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SolarIcon(
                        SolarIcons.SEARCH,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Search or enter URL",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
fun SitePanelSheet(
    state: TabRuntimeState,
    sitePermissions: List<SitePermissionRecord> = emptyList(),
    blockedEvents: List<BlockedRequestEvent> = emptyList(),
    permissionRadarLog: List<PermissionRadarEvent> = emptyList(),
    isAllowlisted: Boolean = false,
    glassEnabled: Boolean = true,
    onSetPermission: (String, SitePermissionType, Boolean) -> Unit = { _, _, _ -> },
    onToggleAllowlist: (String) -> Unit = {},
    onBlockHostRule: (String) -> Unit = {},
    onOpenFilterStudio: () -> Unit = {},
    onClearSiteData: () -> Unit,
    onBack: () -> Unit,
) {
    val host = UrlParser.displayHost(state.url).ifBlank { "Current page" }
    SettingsPageScaffold(
        title = "Site & Privacy X-Ray",
        glassEnabled = glassEnabled,
        onBack = onBack,
    ) {
        PrivacyXRayCard(
            host = host,
            events = blockedEvents,
            isAllowlisted = isAllowlisted,
            glassEnabled = glassEnabled,
            onToggleAllowlist = { onToggleAllowlist(host) },
            onBlockHostRule = onBlockHostRule,
            onOpenFilterStudio = onOpenFilterStudio,
        )

        SettingsGlassCard(glassEnabled = glassEnabled) {
            SettingsSectionHeader("Permissions for $host")
            Spacer(Modifier.height(6.dp))
            SitePermissionType.entries.forEach { permType ->
                val allowed = sitePermissions.firstOrNull {
                    it.origin == host && it.type == permType
                }?.allowed ?: false
                SettingsSwitchRow(
                    icon = SolarIcons.SHIELD,
                    title = permType.label,
                    summary = if (allowed) "Allowed" else "Blocked",
                    checked = allowed,
                    onCheckedChange = { onSetPermission(host, permType, it) },
                )
            }
        }

        PermissionRadarCard(
            events = permissionRadarLog.filter { it.origin == host || host == "Current page" },
            glassEnabled = glassEnabled,
        )

        SettingsGlassCard(glassEnabled = glassEnabled, onClick = onClearSiteData, onClickLabel = "Clear Site Data") {
            Text(
                text = if (state.isSecure) "Connection is secure (HTTPS)" else "Connection is not secure",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Clear Site Data",
                color = MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
fun ClearDataScreen(
    glassEnabled: Boolean = true,
    onClear: (Set<ClearDataOption>) -> Unit,
    onBack: () -> Unit,
) {
    var selected by remember {
        mutableStateOf(setOf(ClearDataOption.HISTORY, ClearDataOption.CACHE))
    }
    val hazeState = rememberHazeState()

    EtchedAmbientBackdrop(hazeState = hazeState) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            EtchedHeaderBar("Clear Browsing Data", hazeState = hazeState, glassEnabled = glassEnabled, onBack = onBack)
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                EtchedSectionLabel("Clear")
                EtchedFrostedSection {
                    ClearDataOption.entries.forEachIndexed { i, opt ->
                        val label = when (opt) {
                            ClearDataOption.HISTORY -> "History"
                            ClearDataOption.CACHE -> "Cache"
                            ClearDataOption.COOKIES -> "Cookies"
                            ClearDataOption.SITE_DATA -> "Site Data"
                            ClearDataOption.SITE_SETTINGS -> "Site Permissions"
                        }
                        EtchedToggleRow(
                            icon = null,
                            title = label,
                            checked = opt in selected,
                            hazeState = hazeState,
                            glassEnabled = glassEnabled,
                            position = segmentPositionFor(i, ClearDataOption.entries.size),
                        ) { checked ->
                            selected = if (checked) selected + opt else selected - opt
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                EtchedFrostedSection {
                    EtchedFrostedCard(
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        position = SegmentPosition.SINGLE,
                        onClick = { onClear(selected) },
                    ) {
                        Text(
                            text = "Clear Data…",
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun OnboardingScreen(
    glassEnabled: Boolean = true,
    onInstallUBlock: () -> Unit,
    onFinish: () -> Unit,
) {
    var step by remember { mutableIntStateOf(0) }
    val hazeState = rememberHazeState()

    EtchedAmbientBackdrop(hazeState = hazeState) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (step) {
                    0 -> {
                        GlassSurface(
                            hazeState = hazeState,
                            glassEnabled = glassEnabled,
                            shape = RoundedCornerShape(32.dp),
                            elevated = true,
                            modifier = Modifier.size(108.dp),
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Image(
                                    painter = painterResource(R.drawable.ic_etched_logo),
                                    contentDescription = "Etched",
                                    modifier = Modifier.size(72.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                        Text(
                            "Meet your new\nfavorite browser",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Fast, frosted-glass Android browsing on GeckoView with extensions.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    1 -> {
                        EtchedFrostedSection {
                            EtchedNavRow(
                                SolarIcons.SHIELD,
                                EtchedBadgeRole.PRIMARY,
                                "Tracking Protection Active",
                                hazeState = hazeState,
                                glassEnabled = glassEnabled,
                                position = SegmentPosition.TOP,
                            ) {}
                            EtchedNavRow(
                                SolarIcons.EXTENSIONS,
                                EtchedBadgeRole.PRIMARY,
                                "Install uBlock Origin",
                                "Tap",
                                hazeState = hazeState,
                                glassEnabled = glassEnabled,
                                position = SegmentPosition.BOTTOM,
                                onClick = onInstallUBlock,
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "Built for privacy\nand extensions",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                    }
                    else -> {
                        EtchedFrostedSection {
                            EtchedNavRow(
                                SolarIcons.ADD,
                                EtchedBadgeRole.PRIMARY,
                                "Tap + for a new tab",
                                hazeState = hazeState,
                                glassEnabled = glassEnabled,
                                position = SegmentPosition.TOP,
                            ) {}
                            EtchedNavRow(
                                SolarIcons.TABS,
                                EtchedBadgeRole.PRIMARY,
                                "Swipe pill up for Tabs",
                                hazeState = hazeState,
                                glassEnabled = glassEnabled,
                                position = SegmentPosition.MIDDLE,
                            ) {}
                            EtchedNavRow(
                                SolarIcons.UNDO,
                                EtchedBadgeRole.PRIMARY,
                                "Long-press tab count to reopen",
                                hazeState = hazeState,
                                glassEnabled = glassEnabled,
                                position = SegmentPosition.BOTTOM,
                            ) {}
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "You're all set!",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            Button(
                onClick = { if (step < 2) step++ else onFinish() },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text(if (step == 0) "Get Started" else if (step < 2) "Continue" else "Start Browsing")
            }
        }
    }
}
