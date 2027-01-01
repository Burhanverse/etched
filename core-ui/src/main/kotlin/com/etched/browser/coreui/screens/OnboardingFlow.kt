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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.etched.browser.coreui.components.EtchedGlassChip
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.components.EtchedRow
import com.etched.browser.coreui.components.EtchedSection
import com.etched.browser.coreui.components.EtchedSwitchRow
import com.etched.browser.coreui.components.GlassIconButton
import com.etched.browser.coreui.components.SearchEngineLogo
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.ControlTier
import com.etched.browser.coreui.theme.EtchedAdaptiveDimens
import com.etched.browser.coreui.theme.EtchedAmbientBackdrop
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.RegisterBackHandler
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import com.etched.browser.engineapi.CookieBannerMode
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.SearchEngine
import dev.chrisbanes.haze.rememberHazeState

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

/**
 * Minimal paged onboarding: identical shared demo frame across every step, one title,
 * one short line, at most one control group, and one primary button.
 */
@Composable
fun OnboardingFlow(
    settings: BrowserSettings,
    initialChoices: OnboardingChoices,
    glassEnabled: Boolean,
    defaultBrowserHeld: Boolean = false,
    extensions: List<ExtensionInfo> = emptyList(),
    syncState: SyncUiState = SyncUiState(),
    syncCallbacks: ShellSyncCallbacks = ShellSyncCallbacks(),
    onImportBookmarks: () -> Unit = {},
    onInstallUBlock: ((Result<ExtensionInfo>) -> Unit) -> Unit = {},
    onInstallExtensionUrl: (String, (Result<ExtensionInfo>) -> Unit) -> Unit = { _, _ -> },
    brandLogo: @Composable (Modifier) -> Unit = { m ->
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(id = R.drawable.ic_etched_logo),
            contentDescription = null,
            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.primary),
            modifier = m,
        )
    },
    onFinish: (OnboardingChoices) -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val hazeState = rememberHazeState()
    val animationsEnabled = rememberAnimationsEnabled()

    var stepName by rememberSaveable { mutableStateOf(OnboardingStep.WELCOME.name) }
    val step = runCatching { OnboardingStep.valueOf(stepName) }.getOrDefault(OnboardingStep.WELCOME)
    var choices by rememberSaveable(stateSaver = OnboardingChoicesSaver) { mutableStateOf(initialChoices) }
    var forward by remember { mutableStateOf(true) }
    var installingExtKey by remember { mutableStateOf<String?>(null) }
    var extStatusMsg by remember { mutableStateOf<String?>(null) }
    val userExtensions = remember(extensions) {
        com.etched.browser.engineapi.BuiltInExtensions.filterUserExtensions(extensions)
    }

    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        val held = runCatching {
            val rm = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
            rm?.isRoleHeld(RoleManager.ROLE_BROWSER) == true
        }.getOrDefault(false)
        if (held) {
            val offersDefault = !held
            val p = onboardingPath(offersDefaultBrowser = offersDefault)
            val curIdx = p.indexOf(step).coerceAtLeast(0)
            stepName = p.getOrElse(curIdx + 1) { OnboardingStep.MORE }.name
        }
    }

    val openDefaultBrowserPrompt = {
        val rm = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
        val intent = if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
            rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER)
        } else {
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        runCatching { roleLauncher.launch(intent) }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }

    val offersDefaultBrowser = !defaultBrowserHeld || step == OnboardingStep.DEFAULT_BROWSER
    val path = onboardingPath(offersDefaultBrowser = offersDefaultBrowser)
    val index = path.indexOf(step).coerceAtLeast(0)

    fun go(target: OnboardingStep) {
        forward = path.indexOf(target) >= index
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        stepName = target.name
    }

    fun next() {
        if (index + 1 < path.size) go(path[index + 1]) else onFinish(choices)
    }

    fun back() {
        if (index > 0) go(path[index - 1])
    }

    LaunchedEffect(defaultBrowserHeld, step) {
        if (defaultBrowserHeld && step == OnboardingStep.DEFAULT_BROWSER) next()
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
    val chosenEngine = remember(availableEngines, choices.searchEngineId) {
        availableEngines.firstOrNull { it.id == choices.searchEngineId } ?: SearchEngine.BUILT_IN.first()
    }

    EtchedAmbientBackdrop(hazeState = hazeState) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = EtchedAdaptiveDimens.MaxContentWidth)
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = EtchedUiTokens.ScreenMargin),
        ) {
            // Identical demo frame budget and control-zone cap on every step across phone, landscape, and tablet.
            val isShort = maxHeight < 520.dp
            val sharedDemoHeight = if (isShort) {
                (maxHeight * 0.34f).coerceIn(130.dp, 200.dp)
            } else {
                (maxHeight * 0.38f).coerceIn(190.dp, 320.dp)
            }
            val controlsMaxHeight = if (isShort) {
                (maxHeight * 0.28f).coerceIn(96.dp, 150.dp)
            } else {
                (maxHeight * 0.32f).coerceIn(140.dp, 260.dp)
            }
            Column(modifier = Modifier.fillMaxSize()) {
                // Minimal top bar: Back, progress dots, Skip
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = EtchedUiTokens.TouchTargetSize)
                        .padding(vertical = 6.dp),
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
                            val dotColor by animateColorAsState(
                                targetValue = if (active) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.28f),
                                animationSpec = tween(if (animationsEnabled) 250 else 0),
                                label = "onboardingDotColor",
                            )
                            Box(
                                modifier = Modifier
                                    .width(dotWidth)
                                    .height(6.dp)
                                    .clip(CircleShape)
                                    .background(dotColor),
                            )
                        }
                    }

                    val canSkip = step == OnboardingStep.SEARCH ||
                        step == OnboardingStep.PRIVACY ||
                        step == OnboardingStep.DEFAULT_BROWSER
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
                            (slideInHorizontally(tween(340, delayMillis = 40)) { it / 6 * dir } + fadeIn(tween(220, delayMillis = 70)))
                                .togetherWith(slideOutHorizontally(tween(300)) { -it / 6 * dir } + fadeOut(tween(110)))
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    label = "onboardingStep",
                ) { shown ->
                    val isCurrent = shown == step
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // Top zone: centered title & subtitle directly below the progress bar.
                        Spacer(Modifier.height(if (isShort) 4.dp else 10.dp))
                        when (shown) {
                            OnboardingStep.WELCOME -> StepHeader(
                                "Etched",
                                "The web, with room to breathe. Open-source GeckoView browsing with frosted glass, Etched Shield, Spaces, and encrypted backups.",
                            )
                            OnboardingStep.SEARCH -> StepHeader(
                                "Bottom search",
                                "Quick engine switching, live suggestions, and a separate engine option for private tabs.",
                            )
                            OnboardingStep.PRIVACY -> StepHeader(
                                "Etched Shield",
                                "Tracking protection, local EasyList and EasyPrivacy rules, cosmetic ad hiding, and cookie-banner rejection.",
                            )
                            OnboardingStep.SYNC_RESTORE -> StepHeader(
                                "Sync & backups",
                                "Opt-in unofficial Mozilla sync or AES-256-GCM encrypted backups.",
                            )
                            OnboardingStep.DEFAULT_BROWSER -> StepHeader(
                                "Make Etched default",
                                "Open web links directly in Etched and confirm App Links before leaving.",
                            )
                            OnboardingStep.MORE -> StepHeader(
                                "Swipe for panels & add-ons",
                                "Swipe left on home for bookmarks, Spaces, history, and downloads. Install recommended add-ons anytime.",
                            )
                        }

                        // Flexible middle zone: demo centered evenly in the remaining space at a consistent frame size.
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(vertical = if (isShort) 6.dp else 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(sharedDemoHeight),
                                contentAlignment = Alignment.Center,
                            ) {
                                when (shown) {
                                    OnboardingStep.WELCOME -> OnboardingWelcomeDemo(
                                        animationsEnabled = animationsEnabled,
                                        active = isCurrent,
                                    )
                                    OnboardingStep.SEARCH -> OnboardingSearchDemo(
                                        engine = chosenEngine,
                                        animationsEnabled = animationsEnabled,
                                        active = isCurrent,
                                    )
                                    OnboardingStep.PRIVACY -> OnboardingPrivacyDemo(
                                        blocking = choices.blocksAdsAndTrackers,
                                        cookieMode = choices.cookies,
                                        active = isCurrent,
                                        animationsEnabled = animationsEnabled,
                                    )
                                    OnboardingStep.SYNC_RESTORE -> OnboardingSyncDemo(
                                        active = isCurrent,
                                        animationsEnabled = animationsEnabled,
                                    )
                                    OnboardingStep.DEFAULT_BROWSER -> OnboardingDefaultBrowserDemo(
                                        active = isCurrent,
                                        animationsEnabled = animationsEnabled,
                                    )
                                    OnboardingStep.MORE -> OnboardingPanelsDemo(
                                        brandLogo = brandLogo,
                                        active = isCurrent,
                                        animationsEnabled = animationsEnabled,
                                    )
                                }
                            }
                        }

                        // Bottom controls zone: anchored right above the fixed primary button.
                        val hasControls = shown == OnboardingStep.SEARCH ||
                            shown == OnboardingStep.PRIVACY ||
                            shown == OnboardingStep.SYNC_RESTORE ||
                            shown == OnboardingStep.MORE
                        if (hasControls) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = controlsMaxHeight)
                                    .verticalScroll(rememberScrollState())
                                    .padding(bottom = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                when (shown) {
                                    OnboardingStep.SEARCH -> {
                                        EtchedSection(glassEnabled = glassEnabled) {
                                            availableEngines.forEach { engine ->
                                                val selected = choices.searchEngineId == engine.id
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .defaultMinSize(minHeight = EtchedUiTokens.TouchTargetSize)
                                                        .clip(CircleShape)
                                                        .background(
                                                            if (selected) scheme.primaryContainer.copy(alpha = 0.65f)
                                                            else scheme.surfaceContainerHigh.copy(alpha = 0f),
                                                        )
                                                        .etchedClickable(CircleShape, onClickLabel = engine.name) {
                                                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                                            choices = choices.copy(searchEngineId = engine.id)
                                                        }
                                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                ) {
                                                    SearchEngineLogo(engine = engine, size = EtchedUiTokens.MediumControlIconSize)
                                                    Text(
                                                        text = engine.name,
                                                        style = MaterialTheme.typography.bodyLarge.copy(
                                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                        ),
                                                        color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    if (selected) {
                                                        SolarIcon(
                                                            icon = SolarIcons.CHECK,
                                                            contentDescription = "Selected",
                                                            tint = scheme.onPrimaryContainer,
                                                            modifier = Modifier.size(EtchedUiTokens.MediumControlIconSize),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    OnboardingStep.PRIVACY -> {
                                        EtchedSection(glassEnabled = glassEnabled) {
                                            EtchedSwitchRow(
                                                icon = SolarIcons.SHIELD,
                                                title = "Block ads & trackers",
                                                summary = "Local EasyList and EasyPrivacy rules",
                                                checked = choices.blocksAdsAndTrackers,
                                                onCheckedChange = { choices = choices.copy(blocksAdsAndTrackers = it) },
                                            )
                                            Spacer(Modifier.height(8.dp))
                                            SettingsExpandingPill(
                                                title = "Cookie banners",
                                                options = listOf(
                                                    CookieBannerMode.DECLINE to "Reject all",
                                                    CookieBannerMode.ACCEPT to "Accept all",
                                                    CookieBannerMode.OFF to "Off",
                                                ),
                                                selected = choices.cookies,
                                                onSelect = { choices = choices.copy(cookies = it) },
                                            )
                                        }
                                    }
                                    OnboardingStep.SYNC_RESTORE -> {
                                        OnboardingRestoreStep(
                                            syncState = syncState,
                                            callbacks = syncCallbacks,
                                            glassEnabled = glassEnabled,
                                            onImportBookmarks = onImportBookmarks,
                                            onStartFresh = ::next,
                                            onRestoreComplete = ::next,
                                            showHeader = false,
                                        )
                                    }
                                    OnboardingStep.MORE -> {
                                        EtchedSection(title = "Recommended extensions", glassEnabled = glassEnabled) {
                                            RecommendedExtensionsListContent(
                                                userExtensions = userExtensions,
                                                installingKey = installingExtKey,
                                                onInstall = { rec ->
                                                    installingExtKey = rec.idMatch
                                                    extStatusMsg = null
                                                    val callback: (Result<ExtensionInfo>) -> Unit = { res ->
                                                        installingExtKey = null
                                                        extStatusMsg = res.fold(
                                                            onSuccess = { "Installed ${it.name}" },
                                                            onFailure = { "Install failed: ${it.message}" },
                                                        )
                                                    }
                                                    if (rec.isUBlock) {
                                                        onInstallUBlock(callback)
                                                    } else {
                                                        onInstallExtensionUrl(rec.xpiUrl, callback)
                                                    }
                                                },
                                            )
                                        }
                                        extStatusMsg?.let { msg ->
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = msg,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = scheme.primary,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    }
                }

                // Single primary CTA per page
                val primaryLabel = when (step) {
                    OnboardingStep.WELCOME -> "Get started"
                    OnboardingStep.DEFAULT_BROWSER -> "Set as default"
                    OnboardingStep.MORE -> "Start browsing"
                    else -> "Continue"
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 14.dp),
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
                }
            }
        }
    }
}

@Composable
private fun StepHeader(title: String, subtitle: String) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = scheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
