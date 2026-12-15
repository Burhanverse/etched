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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.BgExecutors
import com.etched.browser.coreui.R
import com.etched.browser.coreui.components.EtchedCard
import com.etched.browser.coreui.components.EtchedFooterNote
import com.etched.browser.coreui.components.EtchedPage
import com.etched.browser.coreui.components.EtchedRow
import com.etched.browser.coreui.components.EtchedSection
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

    EtchedPage(title = "About", glassEnabled = glassEnabled, onBack = onBack) {
        // Minimalist centered identity header
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_etched_logo),
                contentDescription = "Etched",
                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.primary),
                modifier = Modifier.size(68.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Etched",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "v${aboutInfo.versionName} (${aboutInfo.versionCode}) · ${aboutInfo.buildType} · ${aboutInfo.commitHash}",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        // Engine & Device in two clean minimalist cards
        EtchedSection(title = "Engine", glassEnabled = glassEnabled) {
            AboutKeyValue("GeckoView", aboutInfo.geckoViewVersion)
            AboutKeyValue("Firefox compat", "Firefox ${aboutInfo.firefoxCompatVersion} (Lite)")
            AboutKeyValue("WebExtensions", "${aboutInfo.extensionsApiStatus} · $extensionCount installed")
        }

        EtchedSection(title = "Device & Diagnostics", glassEnabled = glassEnabled) {
            AboutKeyValue("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            AboutKeyValue("ABI", abi)
            AboutKeyValue("Runtime", "Independent of system WebView")
            AboutKeyValue("Memory class", "${memoryMb} MB")
            Spacer(Modifier.height(10.dp))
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

        EtchedCard(glassEnabled = glassEnabled) {
            EtchedRow(
                icon = SolarIcons.SUN,
                title = "What's new",
                summary = "Changelog for v${aboutInfo.versionName}",
                showChevron = true,
                onClick = { subPage = AboutSubPage.CHANGELOG },
            )
            EtchedRow(
                icon = SolarIcons.INFO,
                title = "Open-source licenses",
                summary = "GPL-3.0, GeckoView MPL-2.0, Solar Icons CC BY 4.0",
                showChevron = true,
                onClick = { subPage = AboutSubPage.LICENSES },
            )
            EtchedRow(
                icon = SolarIcons.GLOBE,
                title = "Source repository",
                summary = "github.com/burhancodes/etched",
                showChevron = true,
                onClick = { onOpenUrl("https://github.com/burhancodes/etched") },
            )
            EtchedRow(
                icon = SolarIcons.BROKEN_SHIELD,
                title = "Issue tracker",
                summary = "github.com/burhancodes/etched/issues",
                showChevron = true,
                onClick = { onOpenUrl("https://github.com/burhancodes/etched/issues") },
            )
        }

        EtchedSection(title = "Privacy & Legal", glassEnabled = glassEnabled) {
            Text(
                text = "Zero telemetry, zero analytics, zero sponsored content. All browsing data stays local (tabs.json, closed.json, archive.json, etched_places.db, WebP thumbnails).",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            EtchedFooterNote(
                text = "Built on GeckoView. Etched is not affiliated with Mozilla; Firefox is a trademark of the Mozilla Foundation. Credits: GeckoView (MPL-2.0), Solar Icons by 480 Design (CC BY 4.0), Haze & AndroidX (Apache-2.0).",
            )
        }
    }
}

@Composable
private fun AboutKeyValue(label: String, value: String) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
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

    EtchedPage(title = title, glassEnabled = glassEnabled, onBack = onBack) {
        EtchedCard(glassEnabled = glassEnabled) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
