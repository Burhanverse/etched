// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.overlays

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.ThemeMode
import com.etched.browser.coreui.components.EtchedCard
import com.etched.browser.coreui.components.FindInPageBar
import com.etched.browser.coreui.components.FloatingPillBar
import com.etched.browser.coreui.components.EtchedPage
import com.etched.browser.coreui.components.EtchedRow
import com.etched.browser.coreui.components.EtchedSection
import com.etched.browser.coreui.components.EtchedSegmented
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedPalette
import com.etched.browser.coreui.theme.EtchedTheme
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.SampleAccentSeed
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import com.etched.browser.engineapi.WebChoiceItem
import com.etched.browser.engineapi.WebChoiceMode
import com.etched.browser.engineapi.WebPromptKind
import com.etched.browser.engineapi.WebPromptRequest

private enum class AuditOverlayDemo {
    NONE,
    DIALOG,
    SHEET,
    STACKED_DIALOG_ON_SHEET,
    ANCHORED_MENU,
    TOAST,
    TOOLTIP,
    CHOICE_SHEET,
    WEB_ALERT,
    WEB_TEXT,
    WEB_AUTH,
}

/**
 * Debug-only Glass Audit screen for exercising every EtchedOverlayKit surface
 * across Rose/Teal/Violet x Light/Dark palettes directly inside :app.
 */
@Composable
fun GlassAuditScreen(
    settings: BrowserSettings,
    onBack: () -> Unit,
) {
    var seed by remember { mutableStateOf(SampleAccentSeed.ROSE) }
    var themeVariant by remember { mutableStateOf(1) } // 0 = Light, 1 = Dark, 2 = AMOLED
    var activeDemo by remember { mutableStateOf(AuditOverlayDemo.NONE) }
    var stackedDialogOpen by remember { mutableStateOf(false) }

    val isDark = themeVariant != 0
    val isAmoled = themeVariant == 2
    val palette = remember(seed, isDark, isAmoled) {
        val base = EtchedPalette.sampleRolePalette(seed, isDark)
        if (isAmoled) base.toAmoledBlack() else base
    }
    val effectiveSettings = remember(settings, themeVariant) {
        settings.copy(
            themeMode = when (themeVariant) {
                0 -> ThemeMode.LIGHT
                2 -> ThemeMode.BLACK
                else -> ThemeMode.DARK
            },
        )
    }

    EtchedTheme(
        settings = effectiveSettings,
        paletteOverride = palette,
    ) {
        EtchedOverlayHost(
            hasActiveOverlay = activeDemo != AuditOverlayDemo.NONE,
            backdrop = OverlayBackdropContext(
                glassEnabled = settings.glassEnabled,
                glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
            ),
            content = {
                com.etched.browser.coreui.theme.BackdropLayerHost(
                    id = "glass_audit_screen",
                    kind = com.etched.browser.coreui.theme.BackdropLayerKind.FULLSCREEN_SCREEN,
                ) {
                    EtchedPage(
                        title = "Glass Audit",
                        glassEnabled = settings.glassEnabled,
                        onBack = onBack,
                    ) {
                    EtchedSection(title = "Palette Switcher", glassEnabled = settings.glassEnabled) {
                        EtchedSegmented(
                            options = SampleAccentSeed.entries.map { it to it.label },
                            selected = seed,
                            onSelect = { seed = it },
                        )
                        Spacer(Modifier.height(10.dp))
                        EtchedSegmented(
                            options = listOf(0 to "Light", 1 to "Dark", 2 to "AMOLED"),
                            selected = themeVariant,
                            onSelect = { themeVariant = it },
                        )
                    }

                    EtchedSection(title = "Backdrop grain (5% · 7% · 9%)", glassEnabled = settings.glassEnabled) {
                        val auditScheme = MaterialTheme.colorScheme
                        val strengths = listOf(0.05f to "5%", 0.07f to "7%", 0.09f to "9%")
                        val previewHaze = rememberHazeState()
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .hazeSource(previewHaze)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                auditScheme.primaryContainer,
                                                auditScheme.tertiaryContainer,
                                                auditScheme.surfaceContainer,
                                            ),
                                        ),
                                    ),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                strengths.forEach { (alpha, label) ->
                                    GlassSurface(
                                        hazeState = previewHaze,
                                        glassEnabled = true,
                                        includeBackdropGrain = true,
                                        grainAlphaOverride = alpha,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(104.dp),
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                                color = auditScheme.onSurface,
                                            )
                                            GlassSurface(
                                                hazeState = null,
                                                glassEnabled = true,
                                                preBlurredBackdrop = true,
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Text(
                                                    text = "Clean card",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = auditScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        GlassSurface(
                            hazeState = null,
                            glassEnabled = false,
                            includeBackdropGrain = true,
                            grainAlphaOverride = 0.09f,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(
                                    text = "Fallback (no blur, no grain)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = auditScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    EtchedSection(title = "Overlay Kit Primitives", glassEnabled = settings.glassEnabled) {
                        EtchedRow(
                            icon = SolarIcons.INFO,
                            title = "EtchedDialog",
                            summary = "Centered glass dialog",
                            showChevron = true,
                            onClick = { activeDemo = AuditOverlayDemo.DIALOG },
                        )
                        EtchedRow(
                            icon = SolarIcons.TABS,
                            title = "EtchedSheet",
                            summary = "Bottom glass sheet with drag dismiss",
                            showChevron = true,
                            onClick = { activeDemo = AuditOverlayDemo.SHEET },
                        )
                        EtchedRow(
                            icon = SolarIcons.SHIELD,
                            title = "Stacked Dialog over Sheet",
                            summary = "Depth >= 1 stronger tint (no double blur)",
                            showChevron = true,
                            onClick = {
                                stackedDialogOpen = true
                                activeDemo = AuditOverlayDemo.STACKED_DIALOG_ON_SHEET
                            },
                        )
                        EtchedRow(
                            icon = SolarIcons.MENU,
                            title = "EtchedAnchoredMenu",
                            summary = "Borderless frosted popup menu",
                            showChevron = true,
                            onClick = { activeDemo = AuditOverlayDemo.ANCHORED_MENU },
                        )
                        EtchedRow(
                            icon = SolarIcons.UNDO,
                            title = "GlassToast",
                            summary = "Single-slot pill toast with action",
                            showChevron = true,
                            onClick = { activeDemo = AuditOverlayDemo.TOAST },
                        )
                        EtchedRow(
                            icon = SolarIcons.INFO,
                            title = "EtchedTooltip",
                            summary = "Frosted tooltip pill",
                            showChevron = true,
                            onClick = { activeDemo = AuditOverlayDemo.TOOLTIP },
                        )
                        EtchedRow(
                            icon = SolarIcons.CHECK,
                            title = "EtchedChoiceSheet",
                            summary = "Multi-select choice sheet",
                            showChevron = true,
                            onClick = { activeDemo = AuditOverlayDemo.CHOICE_SHEET },
                        )
                    }

                    EtchedSection(title = "GeckoView Web Prompts", glassEnabled = settings.glassEnabled) {
                        EtchedRow(
                            icon = SolarIcons.GLOBE,
                            title = "JS Alert Prompt",
                            summary = "WebPromptKind.Alert",
                            showChevron = true,
                            onClick = { activeDemo = AuditOverlayDemo.WEB_ALERT },
                        )
                        EtchedRow(
                            icon = SolarIcons.OUTLINE_EDIT,
                            title = "JS Text Prompt",
                            summary = "WebPromptKind.Text",
                            showChevron = true,
                            onClick = { activeDemo = AuditOverlayDemo.WEB_TEXT },
                        )
                        EtchedRow(
                            icon = SolarIcons.LOCK,
                            title = "HTTP Auth Prompt",
                            summary = "WebPromptKind.Auth",
                            showChevron = true,
                            onClick = { activeDemo = AuditOverlayDemo.WEB_AUTH },
                        )
                    }

                    EtchedSection(title = "Bottom Bars", glassEnabled = settings.glassEnabled) {
                        Text(
                            text = "Floating pill",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Spacer(Modifier.height(8.dp))
                        FloatingPillBar(
                            url = "https://m.youtube.com/",
                            tabCount = 4,
                            isSecure = true,
                            isLoading = false,
                            progress = 100,
                            isPrivate = false,
                            hazeState = null,
                            hasHazeSource = false,
                            glassEnabled = settings.glassEnabled,
                            glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
                            dockedFraction = 0f,
                            onOpenTabSwitcher = {},
                            onLongPressTabs = {},
                            onOpenOmnibox = {},
                            onOpenMenu = {},
                            onNewTab = {},
                            onSwipeTab = {},
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "Tablet tab strip (expanded width 840dp+)",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Spacer(Modifier.height(8.dp))
                        com.etched.browser.coreui.components.TabletTabStrip(
                            tabs = listOf(
                                com.etched.browser.engineapi.TabRecord(
                                    id = "audit_1",
                                    url = "https://github.com/Burhanverse/etched",
                                    title = "Etched Browser",
                                    lastActiveEpochMs = 1L,
                                    pinned = true,
                                ),
                                com.etched.browser.engineapi.TabRecord(
                                    id = "audit_2",
                                    url = "https://developer.android.com",
                                    title = "Android Developers",
                                    lastActiveEpochMs = 2L,
                                ),
                            ),
                            selectedTabId = "audit_2",
                            isPrivate = false,
                            activeSpaceName = "Work",
                            activeProfile = null,
                            showProfileIndicator = false,
                            faviconStateFor = { _, _ -> com.etched.browser.browser.FaviconLoadState.None },
                            glassEnabled = settings.glassEnabled,
                            onSelectTab = {},
                            onCloseTab = {},
                            onNewTab = {},
                            onOpenTabSwitcher = {},
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "Docked bar (same controls, edge-to-edge glass)",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Spacer(Modifier.height(8.dp))
                        FloatingPillBar(
                            url = "https://m.youtube.com/",
                            tabCount = 4,
                            isSecure = true,
                            isLoading = false,
                            progress = 100,
                            isPrivate = false,
                            hazeState = null,
                            hasHazeSource = false,
                            glassEnabled = settings.glassEnabled,
                            glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
                            dockedFraction = 1f,
                            onOpenTabSwitcher = {},
                            onLongPressTabs = {},
                            onOpenOmnibox = {},
                            onOpenMenu = {},
                            onNewTab = {},
                            onSwipeTab = {},
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Find bar (replaces the pill while searching)",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Spacer(Modifier.height(8.dp))
                        FindInPageBar(
                            query = "port",
                            current = 2,
                            total = 5,
                            wrapped = false,
                            docked = true,
                            hazeState = null,
                            hasHazeSource = false,
                            backdropSnapshot = null,
                            backdropState = com.etched.browser.coreui.theme.GlassBlurState.NONE,
                            isCroppedBackdrop = true,
                            glassEnabled = settings.glassEnabled,
                            glassIntensity = com.etched.browser.coreui.theme.DEFAULT_GLASS_INTENSITY,
                            onQueryChange = {},
                            onNext = {},
                            onPrev = {},
                            onClose = {},
                        )
                    }
                    }
                }
            },
            overlays = {
                when (activeDemo) {
                    AuditOverlayDemo.NONE -> {}
                    AuditOverlayDemo.DIALOG -> EtchedDialog(
                        title = "Sample Glass Dialog",
                        message = "Centered frosted dialog using Material You role colors and zero outlines.",
                        icon = SolarIcons.SHIELD,
                        confirmLabel = "Confirm",
                        dismissLabel = "Cancel",
                        onConfirm = { activeDemo = AuditOverlayDemo.NONE },
                        onDismiss = { activeDemo = AuditOverlayDemo.NONE },
                    )
                    AuditOverlayDemo.SHEET -> EtchedSheet(
                        title = "Sample Glass Sheet",
                        subtitle = "${seed.label} · ${if (isAmoled) "AMOLED" else if (isDark) "Dark" else "Light"}",
                        icon = SolarIcons.EXTENSIONS,
                        onDismiss = { activeDemo = AuditOverlayDemo.NONE },
                    ) {
                        Text(
                            text = "Every overlay shares the EtchedOverlayHost backdrop and spring motion.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Button(onClick = { activeDemo = AuditOverlayDemo.NONE }, modifier = Modifier.fillMaxWidth()) {
                            Text("Close Sheet")
                        }
                    }
                    AuditOverlayDemo.STACKED_DIALOG_ON_SHEET -> {
                        EtchedSheet(
                            title = "Base Sheet (Depth 0)",
                            onDismiss = { activeDemo = AuditOverlayDemo.NONE },
                        ) {
                            Text("Underlying frosted sheet.")
                            Button(onClick = { stackedDialogOpen = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("Open Stacked Dialog")
                            }
                        }
                        if (stackedDialogOpen) {
                            EtchedDialog(
                                title = "Stacked Dialog (Depth 1)",
                                message = "Uses elevated stronger role tint instead of re-blurring a blur.",
                                onConfirm = {
                                    stackedDialogOpen = false
                                    activeDemo = AuditOverlayDemo.NONE
                                },
                                onDismiss = { stackedDialogOpen = false },
                            )
                        }
                    }
                    AuditOverlayDemo.ANCHORED_MENU -> EtchedAnchoredMenu(
                        expanded = true,
                        items = listOf(
                            EtchedMenuOption("a", "Pin item", SolarIcons.OUTLINE_PIN) {},
                            EtchedMenuOption("b", "Share", SolarIcons.SHARE) {},
                            EtchedMenuOption("c", "Delete", SolarIcons.TRASH, isDestructive = true) {},
                        ),
                        onDismiss = { activeDemo = AuditOverlayDemo.NONE },
                    )
                    AuditOverlayDemo.TOAST -> Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding()
                            .padding(16.dp),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        GlassToast(
                            spec = GlassToastMessage(
                                id = 1L,
                                message = "Glass toast preview",
                                actionLabel = "Undo",
                                onAction = { activeDemo = AuditOverlayDemo.NONE },
                            ),
                            onDismiss = { activeDemo = AuditOverlayDemo.NONE },
                        )
                    }
                    AuditOverlayDemo.TOOLTIP -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        EtchedTooltip("Frosted tooltip preview")
                        Row(modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp)) {
                            Button(onClick = { activeDemo = AuditOverlayDemo.NONE }) { Text("Dismiss Tooltip") }
                        }
                    }
                    AuditOverlayDemo.CHOICE_SHEET -> EtchedChoiceSheet(
                        title = "Select Options",
                        options = listOf("1" to "Option One", "2" to "Option Two", "3" to "Option Three"),
                        selectedIds = setOf("1"),
                        multiSelect = true,
                        onConfirm = { activeDemo = AuditOverlayDemo.NONE },
                        onDismiss = { activeDemo = AuditOverlayDemo.NONE },
                    )
                    AuditOverlayDemo.WEB_ALERT -> WebPromptOverlay(
                        prompt = WebPromptRequest("audit-1", "t1", "example.org says", WebPromptKind.Alert("Hello from JS!")) {},
                        onComplete = { activeDemo = AuditOverlayDemo.NONE },
                    )
                    AuditOverlayDemo.WEB_TEXT -> WebPromptOverlay(
                        prompt = WebPromptRequest("audit-2", "t1", "example.org", WebPromptKind.Text("Enter value", "etched")) {},
                        onComplete = { activeDemo = AuditOverlayDemo.NONE },
                    )
                    AuditOverlayDemo.WEB_AUTH -> WebPromptOverlay(
                        prompt = WebPromptRequest("audit-3", "t1", "Sign in to example.org", WebPromptKind.Auth("Protected realm", "user")) {},
                        onComplete = { activeDemo = AuditOverlayDemo.NONE },
                    )
                }
            },
        )
    }
}
