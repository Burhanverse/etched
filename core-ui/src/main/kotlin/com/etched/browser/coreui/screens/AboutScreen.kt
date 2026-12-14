// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.BgExecutors
import com.etched.browser.coreui.R
import com.etched.browser.coreui.icons.SolarIcons

data class EtchedAboutInfo(
    val versionName: String = "0.2.0",
    val versionCode: Int = 2,
    val buildType: String = "release",
    val commitHash: String = "unknown",
    val geckoViewVersion: String = "162.0.20261204170453",
    val firefoxCompatVersion: String = "162",
    val extensionsApiStatus: String = "Enabled (GeckoView WebExtensions)",
)

private enum class AboutSubPage {
    MAIN,
    LICENSES,
    CHANGELOG,
}

@Composable
fun AboutScreen(
    glassEnabled: Boolean,
    aboutInfo: EtchedAboutInfo = EtchedAboutInfo(),
    extensionCount: Int = 0,
    onOpenUrl: (String) -> Unit = {},
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    var subPage by remember { mutableStateOf(AboutSubPage.MAIN) }
    var copiedReport by remember { mutableStateOf(false) }

    BackHandler(enabled = subPage != AboutSubPage.MAIN) {
        subPage = AboutSubPage.MAIN
    }

    when (subPage) {
        AboutSubPage.LICENSES -> {
            BundledTextAssetPage(
                title = "Open-source licenses",
                assetName = "LICENSES.txt",
                glassEnabled = glassEnabled,
                onBack = { subPage = AboutSubPage.MAIN },
            )
            return
        }
        AboutSubPage.CHANGELOG -> {
            BundledTextAssetPage(
                title = "What's new",
                assetName = "CHANGELOG.txt",
                glassEnabled = glassEnabled,
                onBack = { subPage = AboutSubPage.MAIN },
            )
            return
        }
        AboutSubPage.MAIN -> {}
    }

    val abi = remember { Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a" }
    val memoryMb = remember(context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.memoryClass ?: 0
    }

    SettingsPageScaffold(title = "About Etched", glassEnabled = glassEnabled, onBack = onBack) {
        // Header card
        SettingsGlassCard(glassEnabled = glassEnabled) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(R.drawable.ic_etched_logo),
                    contentDescription = "Etched",
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.size(64.dp),
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Etched",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                    )
                    Text(
                        text = "Version ${aboutInfo.versionName} (${aboutInfo.versionCode}) · ${aboutInfo.buildType}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(scheme.primaryContainer)
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = "commit ${aboutInfo.commitHash}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = scheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }

        // Engine card
        SettingsGlassCard(glassEnabled = glassEnabled) {
            SettingsSectionHeader("Engine")
            Spacer(Modifier.height(8.dp))
            AboutKeyValue("GeckoView", aboutInfo.geckoViewVersion)
            AboutKeyValue("Gecko / Firefox compat", "Firefox ${aboutInfo.firefoxCompatVersion} (Lite)")
            AboutKeyValue("WebExtensions API", "${aboutInfo.extensionsApiStatus} · $extensionCount installed")
        }

        // Device and diagnostics card
        SettingsGlassCard(glassEnabled = glassEnabled) {
            SettingsSectionHeader("Device & Diagnostics")
            Spacer(Modifier.height(8.dp))
            AboutKeyValue("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            AboutKeyValue("Primary ABI", abi)
            AboutKeyValue("Web runtime", "Independent of system WebView (GeckoView)")
            AboutKeyValue("App memory class", "${memoryMb} MB")
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    val report = buildString {
                        appendLine("Etched ${aboutInfo.versionName} (${aboutInfo.versionCode}) [${aboutInfo.buildType}]")
                        appendLine("Commit: ${aboutInfo.commitHash}")
                        appendLine("Engine: GeckoView ${aboutInfo.geckoViewVersion} (Firefox ${aboutInfo.firefoxCompatVersion} compat)")
                        appendLine("Extensions API: ${aboutInfo.extensionsApiStatus} ($extensionCount installed)")
                        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ABI: $abi")
                        appendLine("WebView-independent: true, Memory class: ${memoryMb}MB")
                    }
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("Etched debug info", report))
                    copiedReport = true
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(if (copiedReport) "Copied debug info" else "Copy debug info")
            }
        }

        // What's new & Open-source licenses (from bundled assets)
        SettingsGlassCard(glassEnabled = glassEnabled) {
            SettingsNavRow(
                icon = SolarIcons.SUN,
                title = "What's new",
                summary = "Changelog for v${aboutInfo.versionName} and earlier",
                onClick = { subPage = AboutSubPage.CHANGELOG },
            )
            SettingsNavRow(
                icon = SolarIcons.INFO,
                title = "Open-source licenses",
                summary = "GPL-3.0, GeckoView MPL-2.0, Solar Icons CC BY 4.0",
                onClick = { subPage = AboutSubPage.LICENSES },
            )
        }

        // Privacy statement
        SettingsGlassCard(glassEnabled = glassEnabled) {
            SettingsSectionHeader("Privacy")
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Etched collects zero telemetry, zero analytics, and zero sponsored content. All browsing data stays on your device in local app storage (tabs.json, closed.json, archive.json, etched_places.db, and WebP thumbnails).",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }

        // Links
        SettingsGlassCard(glassEnabled = glassEnabled) {
            SettingsSectionHeader("Links")
            Spacer(Modifier.height(6.dp))
            SettingsNavRow(
                icon = SolarIcons.GLOBE,
                title = "Source repository",
                summary = "github.com/burhancodes/etched",
                onClick = { onOpenUrl("https://github.com/burhancodes/etched") },
            )
            SettingsNavRow(
                icon = SolarIcons.SHIELD,
                title = "Issue tracker",
                summary = "github.com/burhancodes/etched/issues",
                onClick = { onOpenUrl("https://github.com/burhancodes/etched/issues") },
            )
        }

        // Legal & Credits
        SettingsGlassCard(glassEnabled = glassEnabled) {
            SettingsSectionHeader("Legal & Credits")
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Built on GeckoView. Etched is not affiliated with Mozilla; Firefox is a trademark of the Mozilla Foundation.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Credits: Mozilla GeckoView (MPL-2.0) · Solar Icons BoldDuotone & Linear by 480 Design (CC BY 4.0) · Haze (Apache-2.0) · AndroidX & Material 3 Expressive (Apache-2.0).",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AboutKeyValue(label: String, value: String) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = scheme.onSurface,
        )
    }
}

@Composable
private fun BundledTextAssetPage(
    title: String,
    assetName: String,
    glassEnabled: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var text by remember(assetName) { mutableStateOf("Loading…") }

    LaunchedEffect(assetName) {
        BgExecutors.io.execute {
            val loaded = runCatching {
                context.assets.open(assetName).bufferedReader().use { it.readText() }
            }.getOrElse { "Unable to load $assetName" }
            text = loaded
        }
    }

    SettingsPageScaffold(title = title, glassEnabled = glassEnabled, onBack = onBack) {
        SettingsGlassCard(glassEnabled = glassEnabled) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
