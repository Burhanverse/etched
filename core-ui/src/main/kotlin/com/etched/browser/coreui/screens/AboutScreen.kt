// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.BgExecutors
import com.etched.browser.browser.updater.UpdateChannel
import com.etched.browser.browser.updater.UpdateState
import com.etched.browser.coreui.R
import com.etched.browser.coreui.components.EtchedCard
import com.etched.browser.coreui.components.EtchedFooterNote
import com.etched.browser.coreui.components.EtchedMarkdownDocument
import com.etched.browser.coreui.components.EtchedPage
import com.etched.browser.coreui.components.EtchedRow
import com.etched.browser.coreui.components.EtchedSection
import com.etched.browser.coreui.components.EtchedSegmented
import com.etched.browser.coreui.components.EtchedSwitchRow
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedMotion
import com.etched.browser.coreui.theme.RegisterBackHandler
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import java.text.DateFormat
import java.util.Date

data class EtchedAboutInfo(
    val versionName: String = "0.4.1",
    val versionCode: Int = 5,
    val buildType: String = "release",
    val commitHash: String = "unknown",
    val geckoViewVersion: String = "162.0.20261204170453",
    val firefoxCompatVersion: String = "162",
    val extensionsApiStatus: String = "Enabled (GeckoView WebExtensions)",
)

private val ABOUT_MAX_CONTENT_WIDTH = 600.dp

@Composable
fun AboutScreen(
    glassEnabled: Boolean,
    aboutInfo: EtchedAboutInfo = EtchedAboutInfo(),
    @Suppress("UNUSED_PARAMETER") extensionCount: Int = 0,
    onOpenUrl: (String) -> Unit = {},
    onOpenUrlInNewTab: (String) -> Unit = onOpenUrl,
    onShowToast: (String) -> Unit = {},
    updaterEnabled: Boolean = false,
    updateState: UpdateState = UpdateState.Idle,
    lastCheckedAtMs: Long = 0L,
    @Suppress("UNUSED_PARAMETER") hasPendingUpdate: Boolean = false,
    autoCheckEnabled: Boolean = true,
    channel: UpdateChannel = UpdateChannel.STABLE,
    allowMetered: Boolean = false,
    onCheckUpdates: () -> Unit = {},
    onOpenUpdateSheet: () -> Unit = {},
    onSetAutoCheck: (Boolean) -> Unit = {},
    onSetChannel: (UpdateChannel) -> Unit = {},
    onSetAllowMetered: (Boolean) -> Unit = {},
    openChangelogSignal: Int = 0,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val animationsEnabled = rememberAnimationsEnabled()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val navigator = remember(updaterEnabled) { AboutNavigator(updaterEnabled = updaterEnabled) }
    var subPage by remember { mutableStateOf(navigator.currentPage) }

    fun navigateTo(page: AboutSubPage) {
        navigator.open(page)
        subPage = navigator.currentPage
    }

    fun navigateBack() {
        if (navigator.handleBack()) {
            subPage = navigator.currentPage
        }
    }

    LaunchedEffect(openChangelogSignal) {
        if (openChangelogSignal > 0) {
            navigateTo(AboutSubPage.CHANGELOG)
        }
    }

    RegisterBackHandler(
        com.etched.browser.browser.BackPriority.PAGE,
        enabled = subPage != AboutSubPage.MAIN,
    ) {
        navigateBack()
    }

    val abi = remember { Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a" }
    val memoryMb = remember(context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.memoryClass ?: 0
    }
    val diagnostics = remember(aboutInfo, abi, memoryMb) {
        AboutDiagnosticsInfo(
            versionName = aboutInfo.versionName,
            versionCode = aboutInfo.versionCode,
            buildType = aboutInfo.buildType,
            commitHash = aboutInfo.commitHash,
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            androidApi = Build.VERSION.SDK_INT,
            abi = abi,
            runtime = "GeckoView",
            memoryClassMb = memoryMb,
            geckoViewFullVersion = aboutInfo.geckoViewVersion,
            webExtensionsStatus = aboutInfo.extensionsApiStatus,
        )
    }

    val transitionDuration = if (animationsEnabled) EtchedMotion.OVERLAY_TRANSITION_MS else 0
    val dirSign = if (isRtl) -1 else 1

    AnimatedContent(
        targetState = subPage,
        transitionSpec = {
            if (!animationsEnabled || transitionDuration == 0) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                val forward = targetState != AboutSubPage.MAIN
                val enterOffset: (Int) -> Int = { w ->
                    if (forward) dirSign * (w / 5) else -dirSign * (w / 6)
                }
                val exitOffset: (Int) -> Int = { w ->
                    if (forward) -dirSign * (w / 6) else dirSign * (w / 5)
                }
                (fadeIn(tween(transitionDuration)) + slideInHorizontally(tween(transitionDuration), enterOffset))
                    .togetherWith(
                        fadeOut(tween(transitionDuration)) + slideOutHorizontally(tween(transitionDuration), exitOffset),
                    )
            }
        },
        label = "aboutSubPageTransition",
    ) { page ->
        when (page) {
            AboutSubPage.MAIN -> AboutMainPage(
                glassEnabled = glassEnabled,
                aboutInfo = aboutInfo,
                updaterEnabled = updaterEnabled,
                updateState = updateState,
                lastCheckedAtMs = lastCheckedAtMs,
                animationsEnabled = animationsEnabled,
                onCheckUpdates = onCheckUpdates,
                onOpenUpdateSheet = onOpenUpdateSheet,
                onOpenChangelog = { navigateTo(AboutSubPage.CHANGELOG) },
                onOpenUpdateSettings = { navigateTo(AboutSubPage.UPDATE_SETTINGS) },
                onOpenLicenses = { navigateTo(AboutSubPage.LICENSES) },
                onOpenPrivacy = { navigateTo(AboutSubPage.PRIVACY) },
                onOpenAdvanced = { navigateTo(AboutSubPage.ADVANCED) },
                onOpenUrlInNewTab = onOpenUrlInNewTab,
                onBack = onBack,
            )

            AboutSubPage.UPDATE_SETTINGS -> AboutUpdateSettingsPage(
                glassEnabled = glassEnabled,
                autoCheckEnabled = autoCheckEnabled,
                channel = channel,
                allowMetered = allowMetered,
                onSetAutoCheck = onSetAutoCheck,
                onSetChannel = onSetChannel,
                onSetAllowMetered = onSetAllowMetered,
                onBack = { navigateBack() },
            )

            AboutSubPage.ADVANCED -> AboutAdvancedPage(
                glassEnabled = glassEnabled,
                diagnostics = diagnostics,
                onShowToast = onShowToast,
                onBack = { navigateBack() },
            )

            AboutSubPage.PRIVACY -> AboutPrivacyPage(
                glassEnabled = glassEnabled,
                updaterEnabled = updaterEnabled,
                onBack = { navigateBack() },
            )

            AboutSubPage.CHANGELOG -> BundledMarkdownAssetPage(
                title = stringResource(R.string.about_row_changelog),
                assetName = "CHANGELOG.txt",
                glassEnabled = glassEnabled,
                onOpenUrl = onOpenUrlInNewTab,
                onBack = { navigateBack() },
            )

            AboutSubPage.LICENSES -> BundledMarkdownAssetPage(
                title = stringResource(R.string.about_row_licenses),
                assetName = "LICENSES.txt",
                glassEnabled = glassEnabled,
                onOpenUrl = onOpenUrlInNewTab,
                onBack = { navigateBack() },
            )
        }
    }
}

@Composable
private fun AboutMainPage(
    glassEnabled: Boolean,
    aboutInfo: EtchedAboutInfo,
    updaterEnabled: Boolean,
    updateState: UpdateState,
    lastCheckedAtMs: Long,
    animationsEnabled: Boolean,
    onCheckUpdates: () -> Unit,
    onOpenUpdateSheet: () -> Unit,
    onOpenChangelog: () -> Unit,
    onOpenUpdateSettings: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAdvanced: () -> Unit,
    onOpenUrlInNewTab: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val updateCard = remember(updaterEnabled, updateState) {
        AboutUiModel.resolveUpdateCard(updaterEnabled = updaterEnabled, updateState = updateState)
    }
    val lastCheckedLabel = remember(lastCheckedAtMs) {
        if (lastCheckedAtMs <= 0L) {
            context.getString(R.string.updater_last_checked_never)
        } else {
            val formatted = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                .format(Date(lastCheckedAtMs))
            context.getString(R.string.updater_last_checked_format, formatted)
        }
    }
    val shortGecko = remember(aboutInfo.geckoViewVersion) {
        AboutUiModel.shortGeckoVersion(aboutInfo.geckoViewVersion)
    }
    val shortCompat = remember(aboutInfo.firefoxCompatVersion) {
        AboutUiModel.shortGeckoVersion(aboutInfo.firefoxCompatVersion)
    }

    EtchedPage(
        title = stringResource(R.string.about_title),
        glassEnabled = glassEnabled,
        maxContentWidth = ABOUT_MAX_CONTENT_WIDTH,
        onBack = onBack,
    ) {
        // Hero: app icon, name, and clean version line only
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .semantics(mergeDescendants = true) { isTraversalGroup = true },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_etched_logo),
                contentDescription = stringResource(R.string.about_app_name),
                colorFilter = ColorFilter.tint(scheme.primary),
                modifier = Modifier.size(68.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.about_app_name),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.about_version_format, aboutInfo.versionName),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        // Card 1: What's new
        EtchedSection(
            title = stringResource(R.string.about_card_whats_new),
            glassEnabled = glassEnabled,
        ) {
            if (updateCard.showUpdaterControls) {
                AboutUpdateStatusBlock(
                    updateCard = updateCard,
                    lastCheckedLabel = lastCheckedLabel,
                )
                Spacer(Modifier.height(12.dp))
                val actionLabel = when (updateCard.primaryAction) {
                    AboutUpdatePrimaryAction.CHECK_FOR_UPDATES -> stringResource(R.string.updater_check_now)
                    AboutUpdatePrimaryAction.CHECKING -> stringResource(R.string.updater_checking)
                    AboutUpdatePrimaryAction.OPEN_UPDATE_SHEET -> stringResource(R.string.updater_action_update)
                    AboutUpdatePrimaryAction.RETRY -> stringResource(R.string.updater_action_retry)
                }
                val isChecking = updateCard.primaryAction == AboutUpdatePrimaryAction.CHECKING
                Button(
                    onClick = {
                        when (updateCard.primaryAction) {
                            AboutUpdatePrimaryAction.CHECK_FOR_UPDATES,
                            AboutUpdatePrimaryAction.RETRY,
                            -> onCheckUpdates()
                            AboutUpdatePrimaryAction.OPEN_UPDATE_SHEET -> onOpenUpdateSheet()
                            AboutUpdatePrimaryAction.CHECKING -> Unit
                        }
                    },
                    enabled = !isChecking,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.primary,
                        contentColor = scheme.onPrimary,
                        disabledContainerColor = scheme.primary.copy(alpha = 0.72f),
                        disabledContentColor = scheme.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    if (isChecking) {
                        if (animationsEnabled) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = scheme.onPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            SolarIcon(
                                icon = SolarIcons.RELOAD,
                                contentDescription = null,
                                tint = scheme.onPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(6.dp))
            }

            if (updateCard.showChangelogRow) {
                EtchedRow(
                    icon = SolarIcons.SUN,
                    title = stringResource(R.string.about_row_changelog),
                    summary = stringResource(R.string.about_row_changelog_sub, aboutInfo.versionName),
                    showChevron = true,
                    titleMaxLines = 2,
                    summaryMaxLines = 2,
                    onClick = onOpenChangelog,
                )
            }

            if (updateCard.showUpdateSettingsRow) {
                EtchedRow(
                    icon = SolarIcons.SETTINGS,
                    title = stringResource(R.string.about_row_update_settings),
                    summary = stringResource(R.string.about_row_update_settings_sub),
                    showChevron = true,
                    titleMaxLines = 2,
                    summaryMaxLines = 2,
                    onClick = onOpenUpdateSettings,
                )
            }
        }

        // Card 2: Engine
        EtchedSection(
            title = stringResource(R.string.about_card_engine),
            glassEnabled = glassEnabled,
        ) {
            AboutKeyValueRow(
                label = stringResource(R.string.about_engine_label),
                value = stringResource(R.string.about_engine_value_format, shortGecko),
            )
            AboutKeyValueRow(
                label = stringResource(R.string.about_compat_label),
                value = stringResource(R.string.about_compat_value_format, shortCompat),
            )
        }

        // Card 3: Privacy & legal
        EtchedSection(
            title = stringResource(R.string.about_card_privacy_legal),
            glassEnabled = glassEnabled,
        ) {
            EtchedRow(
                icon = SolarIcons.INFO,
                title = stringResource(R.string.about_row_licenses),
                summary = stringResource(R.string.about_row_licenses_sub),
                showChevron = true,
                titleMaxLines = 2,
                summaryMaxLines = 2,
                onClick = onOpenLicenses,
            )
            EtchedRow(
                icon = SolarIcons.SHIELD,
                title = stringResource(R.string.about_row_privacy),
                summary = stringResource(R.string.about_row_privacy_sub),
                showChevron = true,
                titleMaxLines = 2,
                summaryMaxLines = 2,
                onClick = onOpenPrivacy,
            )
            EtchedRow(
                icon = SolarIcons.GLOBE,
                title = stringResource(R.string.about_row_source_code),
                summary = stringResource(R.string.about_row_source_code_sub),
                showChevron = true,
                titleMaxLines = 2,
                summaryMaxLines = 2,
                onClick = { onOpenUrlInNewTab(AboutUiModel.REPO_URL) },
            )
            EtchedRow(
                icon = SolarIcons.BROKEN_SHIELD,
                title = stringResource(R.string.about_row_report_issue),
                summary = stringResource(R.string.about_row_report_issue_sub),
                showChevron = true,
                titleMaxLines = 2,
                summaryMaxLines = 2,
                onClick = { onOpenUrlInNewTab(AboutUiModel.ISSUES_URL) },
            )
            EtchedRow(
                icon = SolarIcons.COPY,
                title = stringResource(R.string.about_row_license_gpl),
                summary = stringResource(R.string.about_row_license_gpl_sub),
                showChevron = true,
                titleMaxLines = 2,
                summaryMaxLines = 2,
                onClick = { onOpenUrlInNewTab(AboutUiModel.LICENSE_URL) },
            )
        }

        // Default browser entry (moved from Settings main)
        EtchedCard(
            glassEnabled = glassEnabled,
            modifier = Modifier.semantics { isTraversalGroup = true },
        ) {
            EtchedRow(
                icon = SolarIcons.PHONE,
                title = stringResource(R.string.about_row_default_browser),
                summary = stringResource(R.string.about_row_default_browser_sub),
                showChevron = true,
                titleMaxLines = 2,
                summaryMaxLines = 2,
                onClick = {
                    val intent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(intent) }
                },
            )
        }

        // Low-emphasis Advanced entry
        EtchedCard(
            glassEnabled = glassEnabled,
            modifier = Modifier.semantics { isTraversalGroup = true },
        ) {
            EtchedRow(
                icon = SolarIcons.TUNING,
                iconTint = scheme.onSurfaceVariant,
                title = stringResource(R.string.about_row_advanced),
                summary = stringResource(R.string.about_row_advanced_sub),
                showChevron = true,
                titleMaxLines = 2,
                summaryMaxLines = 2,
                onClick = onOpenAdvanced,
            )
        }

        EtchedFooterNote(text = stringResource(R.string.about_trademark_footer))
    }
}

@Composable
private fun AboutUpdateStatusBlock(
    updateCard: AboutUpdateCardState,
    lastCheckedLabel: String,
) {
    val scheme = MaterialTheme.colorScheme
    val statusText = when (updateCard.statusKind) {
        AboutUpdateStatusKind.UP_TO_DATE -> stringResource(R.string.about_status_up_to_date)
        AboutUpdateStatusKind.CHECKING -> stringResource(R.string.updater_checking)
        AboutUpdateStatusKind.AVAILABLE -> stringResource(
            R.string.about_status_available_format,
            updateCard.availableVersionName.orEmpty(),
        )
        AboutUpdateStatusKind.READY_TO_INSTALL -> stringResource(
            R.string.about_status_ready_format,
            updateCard.availableVersionName.orEmpty(),
        )
        AboutUpdateStatusKind.IN_PROGRESS -> stringResource(
            R.string.about_status_in_progress_format,
            updateCard.availableVersionName.orEmpty(),
        )
        AboutUpdateStatusKind.ERROR -> updateCard.errorMessage.orEmpty()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (updateCard.showCheckIcon) {
                SolarIcon(
                    icon = SolarIcons.CHECK,
                    contentDescription = null,
                    tint = scheme.tertiary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
            } else if (updateCard.showAccentDot) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(scheme.primary),
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (updateCard.showAccentDot) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = when {
                    updateCard.statusKind == AboutUpdateStatusKind.ERROR -> scheme.error
                    updateCard.showAccentDot -> scheme.primary
                    else -> scheme.onSurface
                },
                maxLines = 2,
            )
        }
        if (updateCard.statusKind != AboutUpdateStatusKind.ERROR && !updateCard.errorMessage.isNullOrBlank()) {
            Text(
                text = updateCard.errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.error,
                maxLines = 2,
            )
        }
        if (updateCard.statusKind != AboutUpdateStatusKind.CHECKING) {
            Text(
                text = lastCheckedLabel,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
    }
}

@Composable
private fun AboutUpdateSettingsPage(
    glassEnabled: Boolean,
    autoCheckEnabled: Boolean,
    channel: UpdateChannel,
    allowMetered: Boolean,
    onSetAutoCheck: (Boolean) -> Unit,
    onSetChannel: (UpdateChannel) -> Unit,
    onSetAllowMetered: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    EtchedPage(
        title = stringResource(R.string.about_update_settings_title),
        glassEnabled = glassEnabled,
        maxContentWidth = ABOUT_MAX_CONTENT_WIDTH,
        onBack = onBack,
    ) {
        EtchedCard(
            glassEnabled = glassEnabled,
            modifier = Modifier.semantics { isTraversalGroup = true },
        ) {
            EtchedSwitchRow(
                icon = SolarIcons.RELOAD,
                title = stringResource(R.string.updater_auto_check),
                summary = stringResource(R.string.updater_auto_check_sub),
                checked = autoCheckEnabled,
                titleMaxLines = 2,
                summaryMaxLines = 4,
                onCheckedChange = onSetAutoCheck,
            )
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            ) {
                Text(
                    text = stringResource(R.string.updater_channel),
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .semantics { heading() },
                )
                EtchedSegmented(
                    options = listOf(
                        UpdateChannel.STABLE to stringResource(R.string.updater_channel_stable),
                        UpdateChannel.BETA to stringResource(R.string.updater_channel_beta),
                    ),
                    selected = channel,
                    onSelect = onSetChannel,
                )
            }
            Spacer(Modifier.height(4.dp))
            EtchedSwitchRow(
                icon = SolarIcons.GLOBE,
                title = stringResource(R.string.updater_allow_metered),
                summary = stringResource(R.string.updater_allow_metered_sub),
                checked = allowMetered,
                titleMaxLines = 2,
                summaryMaxLines = 4,
                onCheckedChange = onSetAllowMetered,
            )
        }
    }
}

@Composable
private fun AboutAdvancedPage(
    glassEnabled: Boolean,
    diagnostics: AboutDiagnosticsInfo,
    onShowToast: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val copiedToastText = stringResource(R.string.about_copied_toast)

    EtchedPage(
        title = stringResource(R.string.about_advanced_title),
        glassEnabled = glassEnabled,
        maxContentWidth = ABOUT_MAX_CONTENT_WIDTH,
        onBack = onBack,
    ) {
        EtchedSection(
            title = stringResource(R.string.about_advanced_card_diagnostics),
            glassEnabled = glassEnabled,
        ) {
            AboutKeyValueRow(
                label = stringResource(R.string.about_diag_version),
                value = diagnostics.versionName,
            )
            AboutKeyValueRow(
                label = stringResource(R.string.about_diag_version_code),
                value = diagnostics.versionCode.toString(),
            )
            AboutKeyValueRow(
                label = stringResource(R.string.about_diag_build_type),
                value = diagnostics.buildType,
            )
            AboutKeyValueRow(
                label = stringResource(R.string.about_diag_commit),
                value = diagnostics.commitHash,
            )
            AboutKeyValueRow(
                label = stringResource(R.string.about_diag_android),
                value = stringResource(
                    R.string.about_diag_android_value_format,
                    diagnostics.androidRelease,
                    diagnostics.androidApi,
                ),
            )
            AboutKeyValueRow(
                label = stringResource(R.string.about_diag_abi),
                value = diagnostics.abi,
            )
            AboutKeyValueRow(
                label = stringResource(R.string.about_diag_runtime),
                value = diagnostics.runtime,
            )
            AboutKeyValueRow(
                label = stringResource(R.string.about_diag_memory),
                value = stringResource(R.string.about_diag_memory_value_format, diagnostics.memoryClassMb),
            )
            AboutKeyValueRow(
                label = stringResource(R.string.about_diag_geckoview),
                value = diagnostics.geckoViewFullVersion,
            )
            AboutKeyValueRow(
                label = stringResource(R.string.about_diag_webextensions),
                value = diagnostics.webExtensionsStatus,
            )

            Spacer(Modifier.height(14.dp))

            Button(
                onClick = {
                    val report = AboutDebugInfoFormatter.format(diagnostics)
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("Etched debug info", report))
                    onShowToast(copiedToastText)
                },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.primary,
                    contentColor = scheme.onPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                SolarIcon(
                    icon = SolarIcons.COPY,
                    contentDescription = null,
                    tint = scheme.onPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.about_copy_debug_info),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun AboutPrivacyPage(
    glassEnabled: Boolean,
    updaterEnabled: Boolean,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    EtchedPage(
        title = stringResource(R.string.about_privacy_title),
        glassEnabled = glassEnabled,
        maxContentWidth = ABOUT_MAX_CONTENT_WIDTH,
        onBack = onBack,
    ) {
        EtchedSection(
            title = stringResource(R.string.about_privacy_card_local),
            glassEnabled = glassEnabled,
        ) {
            Text(
                text = stringResource(R.string.about_privacy_card_local_body),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        EtchedSection(
            title = stringResource(R.string.about_privacy_card_telemetry),
            glassEnabled = glassEnabled,
        ) {
            Text(
                text = stringResource(R.string.about_privacy_card_telemetry_body),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        EtchedSection(
            title = stringResource(R.string.about_privacy_card_network),
            glassEnabled = glassEnabled,
        ) {
            Text(
                text = stringResource(
                    if (updaterEnabled) R.string.about_privacy_card_network_body_updater
                    else R.string.about_privacy_card_network_body_no_updater,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        EtchedFooterNote(text = stringResource(R.string.about_trademark_footer))
    }
}

@Composable
private fun AboutKeyValueRow(label: String, value: String) {
    val scheme = MaterialTheme.colorScheme
    val fontScale = LocalConfiguration.current.fontScale
    if (fontScale >= 1.35f) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = scheme.onSurface,
            )
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 5.dp)
                .semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier
                    .weight(0.42f, fill = false)
                    .padding(end = 12.dp),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = scheme.onSurface,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.58f),
            )
        }
    }
}

@Composable
private fun BundledMarkdownAssetPage(
    title: String,
    assetName: String,
    glassEnabled: Boolean,
    onOpenUrl: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var markdown by remember(assetName) { mutableStateOf("") }

    LaunchedEffect(assetName) {
        BgExecutors.io.execute {
            val loaded = runCatching {
                context.assets.open(assetName).bufferedReader().use { it.readText() }
            }.getOrElse { "Unable to load `$assetName`." }
            markdown = loaded
        }
    }

    EtchedPage(
        title = title,
        glassEnabled = glassEnabled,
        maxContentWidth = ABOUT_MAX_CONTENT_WIDTH,
        onBack = onBack,
    ) {
        if (markdown.isEmpty()) {
            EtchedCard(glassEnabled = glassEnabled) {
                Text(
                    text = stringResource(R.string.about_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            EtchedMarkdownDocument(
                markdown = markdown,
                glassEnabled = glassEnabled,
                onOpenUrl = onOpenUrl,
            )
        }
    }
}
