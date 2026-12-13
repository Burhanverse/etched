// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.R
import com.etched.browser.coreui.components.EtchedCardGroup
import com.etched.browser.coreui.components.EtchedDivider
import com.etched.browser.coreui.components.EtchedHeaderBar
import com.etched.browser.coreui.components.EtchedNavRow
import com.etched.browser.coreui.components.EtchedSectionLabel
import com.etched.browser.coreui.components.EtchedToggleRow
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.engineapi.UrlParser

@Composable
fun StartPage(
    onOpenOmnibox: () -> Unit,
    onOpenExtensions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canvas = EtchedThemeTokens.colors.canvas
    val primary = MaterialTheme.colorScheme.primary
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.14f),
                        canvas,
                    ),
                ),
            )
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_etched_logo),
            contentDescription = "Etched",
            modifier = Modifier.size(80.dp),
        )
        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(EtchedThemeTokens.colors.card)
                .clickable(onClick = onOpenExtensions)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SolarIcon(SolarIcons.EXTENSIONS, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "Extensions & uBlock Origin",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onOpenOmnibox) {
            Text("Tap to search or enter URL")
        }
    }
}

@Composable
fun SitePanelSheet(
    state: TabRuntimeState,
    onClearSiteData: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EtchedThemeTokens.colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        EtchedHeaderBar("Site Settings", onBack = onBack)
        EtchedCardGroup {
            EtchedNavRow(
                icon = if (state.isSecure) SolarIcons.LOCK else SolarIcons.GLOBE,
                badgeColor = if (state.isSecure) Color(0xFF3DA678) else Color(0xFFE05260),
                title = UrlParser.displayHost(state.url),
                value = if (state.isSecure) "Secure" else "Not secure",
                onClick = {},
            )
        }
        EtchedCardGroup {
            Text(
                text = "Clear Site Data",
                color = MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClearSiteData)
                    .padding(16.dp),
            )
        }
    }
}

@Composable
fun ClearDataScreen(
    onClear: (Set<ClearDataOption>) -> Unit,
    onBack: () -> Unit,
) {
    var selected by remember {
        mutableStateOf(setOf(ClearDataOption.HISTORY, ClearDataOption.CACHE))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EtchedThemeTokens.colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        EtchedHeaderBar("Clear Browsing Data", onBack = onBack)
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            EtchedSectionLabel("Clear")
            EtchedCardGroup {
                ClearDataOption.entries.forEachIndexed { i, opt ->
                    val label = when (opt) {
                        ClearDataOption.HISTORY -> "History"
                        ClearDataOption.CACHE -> "Cache"
                        ClearDataOption.COOKIES -> "Cookies"
                        ClearDataOption.SITE_DATA -> "Site Data"
                        ClearDataOption.SITE_SETTINGS -> "Site Permissions"
                    }
                    EtchedToggleRow(null, Color.Transparent, label, opt in selected) { checked ->
                        selected = if (checked) selected + opt else selected - opt
                    }
                    if (i < ClearDataOption.entries.lastIndex) EtchedDivider(insetStart = 16.dp)
                }
            }
            EtchedCardGroup {
                Text(
                    text = "Clear Data…",
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onClear(selected) }
                        .padding(16.dp),
                )
            }
        }
    }
}

@Composable
fun OnboardingScreen(
    onInstallUBlock: () -> Unit,
    onFinish: () -> Unit,
) {
    var step by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EtchedThemeTokens.colors.canvas)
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
                    Image(
                        painter = painterResource(R.drawable.ic_etched_logo),
                        contentDescription = "Etched",
                        modifier = Modifier.size(84.dp),
                    )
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
                    EtchedCardGroup {
                        EtchedNavRow(SolarIcons.SHIELD, Color(0xFF3DA678), "Tracking Protection Active") {}
                        EtchedDivider()
                        EtchedNavRow(SolarIcons.EXTENSIONS, Color(0xFF4F88B8), "Install uBlock Origin", "Tap", onInstallUBlock)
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
                    EtchedCardGroup {
                        EtchedNavRow(SolarIcons.ADD, Color(0xFF6B77BA), "Tap + for a new tab") {}
                        EtchedDivider()
                        EtchedNavRow(SolarIcons.TABS, Color(0xFF4F88B8), "Swipe pill up for Tabs") {}
                        EtchedDivider()
                        EtchedNavRow(SolarIcons.UNDO, Color(0xFF8E5AD1), "Long-press tab count to reopen") {}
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
