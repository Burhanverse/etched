// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.coreui.screens

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.BackPriority
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.NewTabBehavior
import com.etched.browser.browser.OnboardingChoices
import com.etched.browser.browser.OnboardingStep
import com.etched.browser.browser.onboardingPath
import com.etched.browser.browser.sync.SyncUiState
import com.etched.browser.coreui.R
import com.etched.browser.coreui.components.EtchedActionPill
import com.etched.browser.coreui.components.EtchedCard
import com.etched.browser.coreui.components.EtchedChipTone
import com.etched.browser.coreui.components.EtchedGlassChip
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.components.EtchedRow
import com.etched.browser.coreui.components.EtchedSection
import com.etched.browser.coreui.components.EtchedStatusChip
import com.etched.browser.coreui.components.EtchedSwitchRow
import com.etched.browser.coreui.components.GlassIconButton
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedAdaptiveDimens
import com.etched.browser.coreui.theme.EtchedAmbientBackdrop
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.RegisterBackHandler
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import com.etched.browser.engineapi.CookieBannerMode
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.SearchEngine
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay

internal val OnboardingChoicesSaver = listSaver<OnboardingChoices, Any>(
    save = {
        listOf(it.searchEngineId, it.blocksAdsAndTrackers, it.cookies.name, it.newTabBehavior.name)
    },
    restore = {
        OnboardingChoices(
            searchEngineId = it[0] as String,
            blocksAdsAndTrackers = it[1] as Boolean,
            cookies = CookieBannerMode.valueOf(it[2] as String),
            newTabBehavior = NewTabBehavior.valueOf(it[3] as String),
        )
    },
)

private enum class OnboardingFeatureHighlight(val label: String, val icon: SolarIcons, val summary: String) {
    DRAWER("Panels drawer", SolarIcons.TABS, "Swipe left from the right edge for Bookmarks, Spaces, History, and Downloads."),
    SPLIT("Split view", SolarIcons.LAYOUT_GRID, "Browse two pages side by side with a resizable divider and foldable postures."),
    PROFILES("Profiles & lock", SolarIcons.PROFILES, "Isolate cookies and history by profile, protected with biometric or screen lock."),
    EXTENSIONS("Extensions", SolarIcons.EXTENSIONS, "Install compatible .xpi add-ons like uBlock Origin and manage built-ins in Etched XT."),
}

private fun isDefaultBrowser(context: Context): Boolean {
    val roleManager = context.getSystemService(RoleManager::class.java)
    return if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
        roleManager.isRoleHeld(RoleManager.ROLE_BROWSER)
    } else {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
        val resolved = context.packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName
        resolved == context.packageName
    }
}

/**
 * Paged onboarding flow with animated demos, shared-X transitions, and delta-only persistence.
 * Never enables Mozilla sync writes.
 */
@Composable
fun OnboardingFlow(
    settings: BrowserSettings,
    initialChoices: OnboardingChoices,
    glassEnabled: Boolean,
    syncState: SyncUiState,
    syncCallbacks: ShellSyncCallbacks,
    onInstallUBlock: ((Result<ExtensionInfo>) -> Unit) -> Unit,
    onImportBookmarks: () -> Unit,
    brandLogo: @Composable (Modifier) -> Unit = { m -> SolarIcon(SolarIcons.GLOBE, contentDescription = "Etched", modifier = m) },
    onFinish: (OnboardingChoices) -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val animationsEnabled = rememberAnimationsEnabled()
    val scheme = MaterialTheme.colorScheme
    val hazeState = rememberHazeState()

    var choices by rememberSaveable(stateSaver = OnboardingChoicesSaver) { mutableStateOf(initialChoices) }
    var step by rememberSaveable { mutableStateOf(OnboardingStep.WELCOME) }
    var forward by remember { mutableStateOf(true) }
    var uBlockStatus by rememberSaveable { mutableStateOf("Optional") }
    var highlight by rememberSaveable { mutableStateOf(OnboardingFeatureHighlight.DRAWER) }
    var defaultBrowserHeld by remember { mutableStateOf(isDefaultBrowser(context)) }

    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        defaultBrowserHeld = isDefaultBrowser(context)
    }
    val openDefaultBrowserPrompt = {
        val roleManager = context.getSystemService(RoleManager::class.java)
        val launched = if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_BROWSER) && !roleManager.isRoleHeld(RoleManager.ROLE_BROWSER)) {
            runCatching { roleLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_BROWSER)) }.isSuccess
        } else {
            false
        }
        if (!launched) {
            val primary = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(primary) }.isFailure) {
                runCatching { context.startActivity(fallback) }
            }
        }
    }

    val offersDefaultBrowser = !defaultBrowserHeld || step == OnboardingStep.DEFAULT_BROWSER
    val path = onboardingPath(offersDefaultBrowser = offersDefaultBrowser)
    val index = path.indexOf(step).coerceAtLeast(0)

    fun go(target: OnboardingStep) {
        forward = path.indexOf(target) >= index
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        step = target
    }

    fun next() {
        if (index + 1 < path.size) go(path[index + 1]) else onFinish(choices)
    }

    fun back() {
        if (index > 0) go(path[index - 1])
    }

    LaunchedEffect(defaultBrowserHeld, step) {
        if (defaultBrowserHeld && step == OnboardingStep.DEFAULT_BROWSER) {
            next()
        }
    }

    RegisterBackHandler(BackPriority.PAGE, enabled = index > 0) { back() }

    val availableEngines = remember(settings.customSearchName, settings.customSearchUrlTemplate) {
        if (settings.customSearchUrlTemplate.contains("{q}")) {
            SearchEngine.BUILT_IN + SearchEngine.resolve(
                "custom",
                settings.customSearchName,
                settings.customSearchUrlTemplate,
                settings.customSuggestUrlTemplate,
            )
        } else {
            SearchEngine.BUILT_IN
        }
    }

    EtchedAmbientBackdrop(hazeState = hazeState) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = EtchedAdaptiveDimens.MaxContentWidth)
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = EtchedUiTokens.ScreenMargin),
        ) {
            // Top bar: Back, progress dots, Skip
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = EtchedUiTokens.TouchTargetSize)
                    .padding(vertical = 8.dp),
            ) {
                if (index > 0) {
                    GlassIconButton(
                        icon = SolarIcons.LINEAR_BACK,
                        contentDescription = "Back",
                        tier = ControlTier.MEDIUM,
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        onClick = ::back,
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .semantics { contentDescription = "Step ${index + 1} of ${path.size}" },
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    path.indices.forEach { i ->
                        val active = i == index
                        val dotWidth by animateDpAsState(
                            targetValue = if (active) 22.dp else 6.dp,
                            animationSpec = tween(if (animationsEnabled) 250 else 0),
                            label = "onboardingDotWidth",
                        )
                        Box(
                            modifier = Modifier
                                .width(dotWidth)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.28f),
                                ),
                        )
                    }
                }

                val canSkip = step == OnboardingStep.SEARCH || step == OnboardingStep.PRIVACY || step == OnboardingStep.START
                if (canSkip) {
                    EtchedGlassChip(
                        label = "Skip",
                        tier = ControlTier.MEDIUM,
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        contentColor = scheme.onSurfaceVariant,
                        onClickLabel = "Skip step",
                        onClick = { go(step.skipTarget(path)) },
                        modifier = Modifier.align(Alignment.CenterEnd),
                    )
                }
            }

            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    if (!animationsEnabled) {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    } else {
                        val dir = if (forward) 1 else -1
                        (slideInHorizontally(tween(380, delayMillis = 50)) { it / 6 * dir } + fadeIn(tween(240, delayMillis = 90)))
                            .togetherWith(slideOutHorizontally(tween(360)) { -it / 6 * dir } + fadeOut(tween(110)))
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                label = "onboardingStep",
            ) { shown ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    when (shown) {
                        OnboardingStep.WELCOME -> WelcomeStepContent(animationsEnabled = animationsEnabled, brandLogo = brandLogo)
                        OnboardingStep.SEARCH -> {
                            StepHeader("Choose search", "Pick your default search engine. You can also set a separate engine for private tabs in Settings.")
                            Spacer(Modifier.height(20.dp))
                            EtchedSection(title = "Search engines", glassEnabled = glassEnabled) {
                                availableEngines.forEach { engine ->
                                    val selected = choices.searchEngineId == engine.id
                                    EtchedRow(
                                        icon = SolarIcons.SEARCH,
                                        title = engine.name,
                                        summary = if (selected) "Selected" else null,
                                        showChevron = false,
                                        trailing = if (selected) {
                                            {
                                                SolarIcon(
                                                    SolarIcons.CHECK,
                                                    contentDescription = "Selected",
                                                    tint = scheme.primary,
                                                    modifier = Modifier.size(EtchedUiTokens.MediumControlIconSize),
                                                )
                                            }
                                        } else null,
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                            choices = choices.copy(searchEngineId = engine.id)
                                        },
                                    )
                                }
                            }
                        }
                        OnboardingStep.PRIVACY -> {
                            PrivacyAdDemo(
                                blocking = choices.blocksAdsAndTrackers,
                                cookieMode = choices.cookies,
                                glassEnabled = glassEnabled,
                                animationsEnabled = animationsEnabled,
                            )
                            Spacer(Modifier.height(16.dp))
                            StepHeader("Privacy by default", "Etched Shield runs local EasyList and EasyPrivacy rules with zero telemetry.")
                            Spacer(Modifier.height(16.dp))
                            EtchedSection(title = "Shield defaults", glassEnabled = glassEnabled) {
                                EtchedSwitchRow(
                                    icon = SolarIcons.SHIELD,
                                    title = "Block ads & trackers",
                                    summary = "EasyList & EasyPrivacy core rules",
                                    checked = choices.blocksAdsAndTrackers,
                                    onCheckedChange = { choices = choices.copy(blocksAdsAndTrackers = it) },
                                )
                                SettingsExpandingPill(
                                    title = "Cookie banners",
                                    options = listOf(
                                        CookieBannerMode.DECLINE to "Reject all",
                                        CookieBannerMode.ACCEPT to "Accept all",
                                        CookieBannerMode.OFF to "Off",
                                    ),
                                    selected = choices.cookies,
                                    helperText = "Can also be paused per site from the Shield panel.",
                                    onSelect = { choices = choices.copy(cookies = it) },
                                )
                            }
                        }
                        OnboardingStep.SYNC_RESTORE -> OnboardingRestoreStep(
                            syncState = syncState,
                            callbacks = syncCallbacks,
                            glassEnabled = glassEnabled,
                            onImportBookmarks = onImportBookmarks,
                            onStartFresh = ::next,
                            onRestoreComplete = ::next,
                        )
                        OnboardingStep.DEFAULT_BROWSER -> {
                            DefaultBrowserPreview(glassEnabled = glassEnabled, animationsEnabled = animationsEnabled)
                            Spacer(Modifier.height(20.dp))
                            StepHeader("Make Etched default", "Open web links from other apps directly in Etched with App Link confirmation controls.")
                        }
                        OnboardingStep.START -> {
                            StartBehaviorPreview(behavior = choices.newTabBehavior, glassEnabled = glassEnabled, brandLogo = brandLogo)
                            Spacer(Modifier.height(20.dp))
                            StepHeader("New tab start", "Choose what opens whenever you create a new tab.")
                            Spacer(Modifier.height(16.dp))
                            EtchedSection(title = "New tabs open to", glassEnabled = glassEnabled) {
                                NewTabBehavior.entries.forEach { behavior ->
                                    val selected = choices.newTabBehavior == behavior
                                    EtchedRow(
                                        icon = if (behavior == NewTabBehavior.START_PAGE) SolarIcons.TABS else SolarIcons.ADD,
                                        title = if (behavior == NewTabBehavior.START_PAGE) "Start page" else "Blank tab",
                                        summary = if (behavior == NewTabBehavior.START_PAGE) {
                                            "Search bar, shortcuts, and recently closed"
                                        } else {
                                            "Quiet empty page"
                                        },
                                        showChevron = false,
                                        trailing = if (selected) {
                                            {
                                                SolarIcon(
                                                    SolarIcons.CHECK,
                                                    contentDescription = "Selected",
                                                    tint = scheme.primary,
                                                    modifier = Modifier.size(EtchedUiTokens.MediumControlIconSize),
                                                )
                                            }
                                        } else null,
                                        onClick = { choices = choices.copy(newTabBehavior = behavior) },
                                    )
                                }
                            }
                        }
                        OnboardingStep.MORE -> {
                            MoreHighlightsCard(highlight = highlight, glassEnabled = glassEnabled)
                            Spacer(Modifier.height(16.dp))
                            StepHeader("Ready to browse", "Explore a few highlights below, or jump straight in.")
                            Spacer(Modifier.height(14.dp))
                            @OptIn(ExperimentalLayoutApi::class)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                OnboardingFeatureHighlight.entries.forEach { item ->
                                    val active = item == highlight
                                    EtchedGlassChip(
                                        label = item.label,
                                        tier = ControlTier.SMALL,
                                        hazeState = hazeState,
                                        glassEnabled = glassEnabled,
                                        contentColor = if (active) scheme.onPrimaryContainer else scheme.onSurface,
                                        onClickLabel = item.label,
                                        onClick = { highlight = item },
                                    )
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            EtchedSection(title = "Optional add-on", glassEnabled = glassEnabled) {
                                EtchedRow(
                                    icon = SolarIcons.EXTENSIONS,
                                    title = "Install uBlock Origin",
                                    summary = "Additional content blocker from Mozilla Add-ons",
                                    valueText = uBlockStatus,
                                    showChevron = true,
                                    onClick = {
                                        if (uBlockStatus == "Optional" || uBlockStatus == "Retry") {
                                            uBlockStatus = "Installing…"
                                            onInstallUBlock { res ->
                                                uBlockStatus = if (res.isSuccess) "Installed" else "Retry"
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Bottom CTA
            val primaryLabel = when (step) {
                OnboardingStep.WELCOME -> "Get started"
                OnboardingStep.DEFAULT_BROWSER -> "Set as default"
                OnboardingStep.MORE -> "Start browsing"
                else -> "Continue"
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EtchedActionPill(
                    label = primaryLabel,
                    style = EtchedPillStyle.PRIMARY,
                    onClick = {
                        when (step) {
                            OnboardingStep.DEFAULT_BROWSER -> openDefaultBrowserPrompt()
                            else -> next()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (step == OnboardingStep.DEFAULT_BROWSER) {
                    EtchedActionPill(
                        label = "Not now",
                        style = EtchedPillStyle.SECONDARY,
                        onClick = ::next,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepHeader(title: String, subtitle: String) {
    val scheme = MaterialTheme.colorScheme
    Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
        color = scheme.onSurface,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = scheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 12.dp),
    )
}

@Composable
private fun WelcomeStepContent(
    animationsEnabled: Boolean,
    brandLogo: @Composable (Modifier) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var revealed by remember { mutableStateOf(!animationsEnabled) }
    LaunchedEffect(Unit) {
        if (animationsEnabled) {
            delay(80)
            revealed = true
        }
    }
    val logoScale by animateFloatAsState(
        targetValue = if (revealed) 1f else 0.85f,
        animationSpec = tween(if (animationsEnabled) 450 else 0),
        label = "welcomeLogoScale",
    )
    Box(
        modifier = Modifier
            .size(104.dp)
            .graphicsLayer {
                scaleX = logoScale
                scaleY = logoScale
            }
            .clip(CircleShape)
            .background(scheme.primaryContainer.copy(alpha = 0.45f)),
        contentAlignment = Alignment.Center,
    ) {
        brandLogo(Modifier.size(64.dp))
    }
    Spacer(Modifier.height(20.dp))
    Text(
        text = "Welcome to Etched",
        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
        color = scheme.onSurface,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = "Private, frosted-glass browsing built on GeckoView with Material You.",
        style = MaterialTheme.typography.bodyLarge,
        color = scheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 12.dp),
    )
    Spacer(Modifier.height(14.dp))
    EtchedStatusChip(
        text = "Zero Telemetry · Local-First",
        tone = EtchedChipTone.PRIMARY,
        horizontalPaddingDp = 14,
        verticalPaddingDp = 6,
    )
}

@Composable
private fun PrivacyAdDemo(
    blocking: Boolean,
    cookieMode: CookieBannerMode,
    glassEnabled: Boolean,
    animationsEnabled: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    EtchedCard(glassEnabled = glassEnabled, modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AnimatedVisibility(
                visible = !blocking,
                enter = if (animationsEnabled) expandVertically() + fadeIn() else fadeIn(tween(0)),
                exit = if (animationsEnabled) shrinkVertically() + fadeOut() else fadeOut(tween(0)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(scheme.errorContainer)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "Sponsored banner & tracker",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onErrorContainer,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(scheme.onSurface.copy(alpha = 0.16f)),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(scheme.onSurface.copy(alpha = 0.10f)),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(scheme.onSurface.copy(alpha = 0.10f)),
            )
            AnimatedVisibility(
                visible = cookieMode == CookieBannerMode.OFF,
                enter = if (animationsEnabled) expandVertically() + fadeIn() else fadeIn(tween(0)),
                exit = if (animationsEnabled) shrinkVertically() + fadeOut() else fadeOut(tween(0)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(scheme.secondaryContainer)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "Cookie banner waiting for your tap",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSecondaryContainer,
                    )
                }
            }
            if (cookieMode != CookieBannerMode.OFF) {
                Text(
                    text = if (cookieMode == CookieBannerMode.ACCEPT) "Cookie banner dismissed (accept all)" else "Cookie banner rejected automatically",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.primary,
                )
            }
        }
    }
}

@Composable
private fun DefaultBrowserPreview(glassEnabled: Boolean, animationsEnabled: Boolean) {
    val scheme = MaterialTheme.colorScheme
    var pulse by remember { mutableStateOf(false) }
    LaunchedEffect(animationsEnabled) {
        if (!animationsEnabled) return@LaunchedEffect
        while (true) {
            delay(1400)
            pulse = !pulse
        }
    }
    val scale by animateFloatAsState(
        targetValue = if (pulse) 1.03f else 1f,
        animationSpec = tween(if (animationsEnabled) 450 else 0),
        label = "defaultPreviewScale",
    )
    GlassSurface(
        hazeState = null,
        glassEnabled = glassEnabled,
        shape = RoundedCornerShape(28.dp),
        elevated = true,
        modifier = Modifier
            .widthIn(max = 260.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SolarIcon(
                icon = SolarIcons.PHONE,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(EtchedUiTokens.HeroIconSize),
            )
            Text(
                text = "Tap a link anywhere",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface,
            )
            Text(
                text = "Opens directly in Etched",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StartBehaviorPreview(
    behavior: NewTabBehavior,
    glassEnabled: Boolean,
    brandLogo: @Composable (Modifier) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    EtchedCard(glassEnabled = glassEnabled, modifier = Modifier.widthIn(max = 260.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (behavior == NewTabBehavior.START_PAGE) {
                brandLogo(Modifier.size(EtchedUiTokens.MediumControlHeight))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.85f)
                        .height(22.dp)
                        .clip(CircleShape)
                        .background(scheme.surfaceContainerHighest),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(4) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(scheme.surfaceContainerHighest),
                        )
                    }
                }
            } else {
                Spacer(Modifier.height(24.dp))
                Text(
                    text = "Quiet blank tab",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun MoreHighlightsCard(highlight: OnboardingFeatureHighlight, glassEnabled: Boolean) {
    val scheme = MaterialTheme.colorScheme
    EtchedCard(glassEnabled = glassEnabled, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(EtchedUiTokens.LargeControlHeight)
                    .clip(CircleShape)
                    .background(scheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                SolarIcon(
                    icon = highlight.icon,
                    contentDescription = null,
                    tint = scheme.onPrimaryContainer,
                    modifier = Modifier.size(EtchedUiTokens.LargeControlIconSize),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = highlight.label,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                )
                Text(
                    text = highlight.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}
