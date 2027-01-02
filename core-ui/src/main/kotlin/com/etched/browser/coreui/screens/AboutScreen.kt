// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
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
import com.etched.browser.coreui.components.EtchedActionPill
import com.etched.browser.coreui.components.EtchedCard
import com.etched.browser.coreui.components.EtchedFooterNote
import com.etched.browser.coreui.components.EtchedMarkdownDocument
import com.etched.browser.coreui.components.EtchedPage
import com.etched.browser.coreui.components.EtchedPillStyle
import com.etched.browser.coreui.components.EtchedRow
import com.etched.browser.coreui.components.EtchedSection
import com.etched.browser.coreui.components.EtchedSegmented
import com.etched.browser.coreui.components.EtchedSwitchRow
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedMotion
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.RegisterBackHandler
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import java.text.DateFormat
import java.util.Date

data class EtchedAboutInfo(
    val versionName: String = "0.7.2-beta.1",
    val versionCode: Int = 14,
    val buildType: String = "release",
    val commitHash: String = "unknown",
    val geckoViewVersion: String = "162.0.20261214154921",
    val firefoxCompatVersion: String = "162",
    val extensionsApiStatus: String = "Enabled (GeckoView WebExtensions)",
)

private val ABOUT_MAX_CONTENT_WIDTH = com.etched.browser.coreui.theme.EtchedAdaptiveDimens.MaxContentWidth

private data class AboutNavSnapshot(
    val page: AboutSubPage,
    val depth: Int,
)

private fun copyDebugInfoToClipboard(
    context: Context,
    diagnostics: AboutDiagnosticsInfo,
    copiedToastText: String,
    onShowToast: (String) -> Unit,
) {
    val report = AboutDebugInfoFormatter.format(diagnostics)
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("Etched debug info", report))
    onShowToast(copiedToastText)
}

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
    notifyOnLaunch: Boolean = true,
    channel: UpdateChannel = UpdateChannel.STABLE,
    allowMetered: Boolean = false,
    onCheckUpdates: () -> Unit = {},
    onOpenUpdateSheet: () -> Unit = {},
    onSetAutoCheck: (Boolean) -> Unit = {},
    onSetNotifyOnLaunch: (Boolean) -> Unit = {},
    onSetChannel: (UpdateChannel) -> Unit = {},
    onSetAllowMetered: (Boolean) -> Unit = {},
    openChangelogSignal: Int = 0,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val animationsEnabled = rememberAnimationsEnabled()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val navigator = remember(updaterEnabled) { AboutNavigator(updaterEnabled = updaterEnabled) }
    var navSnapshot by remember { mutableStateOf(AboutNavSnapshot(navigator.currentPage, navigator.depth)) }

    fun navigateTo(page: AboutSubPage) {
        navigator.open(page)
        navSnapshot = AboutNavSnapshot(navigator.currentPage, navigator.depth)
    }

    fun navigateBack() {
        if (navigator.handleBack()) {
            navSnapshot = AboutNavSnapshot(navigator.currentPage, navigator.depth)
        }
    }

    LaunchedEffect(openChangelogSignal) {
        if (openChangelogSignal > 0) {
            navigateTo(AboutSubPage.CHANGELOG)
        }
    }

    RegisterBackHandler(
        com.etched.browser.browser.BackPriority.PAGE,
        enabled = navSnapshot.page != AboutSubPage.MAIN,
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
    val copiedToastText = stringResource(R.string.about_copied_toast)

    val transitionDuration = if (animationsEnabled) EtchedMotion.OVERLAY_TRANSITION_MS else 0
    val dirSign = if (isRtl) -1 else 1

    AnimatedContent(
        targetState = navSnapshot,
        transitionSpec = {
            if (!animationsEnabled || transitionDuration == 0) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                val forward = targetState.depth >= initialState.depth && targetState.page != AboutSubPage.MAIN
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
    ) { snapshot ->
        when (snapshot.page) {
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
                onOpenPrivacyAndLicenses = { navigateTo(AboutSubPage.PRIVACY_AND_LICENSES) },
                onCopyDebugInfo = {
                    copyDebugInfoToClipboard(context, diagnostics, copiedToastText, onShowToast)
                },
                onOpenAdvanced = { navigateTo(AboutSubPage.ADVANCED) },
                onOpenUrlInNewTab = onOpenUrlInNewTab,
                onBack = onBack,
            )

            AboutSubPage.UPDATE_SETTINGS -> AboutUpdateSettingsPage(
                glassEnabled = glassEnabled,
                autoCheckEnabled = autoCheckEnabled,
                notifyOnLaunch = notifyOnLaunch,
                channel = channel,
                allowMetered = allowMetered,
                onSetAutoCheck = onSetAutoCheck,
                onSetNotifyOnLaunch = onSetNotifyOnLaunch,
                onSetChannel = onSetChannel,
                onSetAllowMetered = onSetAllowMetered,
                onBack = { navigateBack() },
            )

            AboutSubPage.ADVANCED -> AboutAdvancedPage(
                glassEnabled = glassEnabled,
                diagnostics = diagnostics,
                onCopyDebugInfo = {
                    copyDebugInfoToClipboard(context, diagnostics, copiedToastText, onShowToast)
                },
                onBack = { navigateBack() },
            )

            AboutSubPage.PRIVACY_AND_LICENSES -> AboutPrivacyAndLicensesPage(
                glassEnabled = glassEnabled,
                onOpenLicenses = { navigateTo(AboutSubPage.LICENSES) },
                onOpenPrivacy = { navigateTo(AboutSubPage.PRIVACY) },
                onOpenPrivacyPolicy = { onOpenUrlInNewTab(AboutUiModel.PRIVACY_URL) },
                onOpenTerms = { onOpenUrlInNewTab(AboutUiModel.TERMS_URL) },
                onOpenGplLicense = { onOpenUrlInNewTab(AboutUiModel.LICENSE_URL) },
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
    onOpenPrivacyAndLicenses: () -> Unit,
    onCopyDebugInfo: () -> Unit,
    onOpenAdvanced: () -> Unit,
    onOpenUrlInNewTab: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val updateCard = remember(updaterEnabled, updateState) {
        AboutUiModel.resolveUpdateCard(updaterEnabled = updaterEnabled, updateState = updateState)
    }
    val effectiveCheckedAtMs = maxOf(
        lastCheckedAtMs,
        (updateState as? UpdateState.UpToDate)?.checkedAtMs ?: 0L,
    )
    val checkedTimeText = remember(effectiveCheckedAtMs) {
        if (effectiveCheckedAtMs <= 0L) {
            null
        } else if (DateUtils.isToday(effectiveCheckedAtMs)) {
            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(effectiveCheckedAtMs))
        } else {
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                .format(Date(effectiveCheckedAtMs))
        }
    }
    val shortGecko = remember(aboutInfo.geckoViewVersion) {
        AboutUiModel.shortGeckoVersion(aboutInfo.geckoViewVersion)
    }
    val shortCompat = remember(aboutInfo.firefoxCompatVersion) {
        AboutUiModel.shortGeckoVersion(aboutInfo.firefoxCompatVersion)
    }
    val sections = remember { AboutUiModel.mainSections() }
    val updatesRows = remember(updaterEnabled) { AboutUiModel.updatesCardRows(updaterEnabled) }
    val linksRows = remember { AboutUiModel.linksCardRows() }

    EtchedPage(
        title = stringResource(R.string.about_title),
        glassEnabled = glassEnabled,
        maxContentWidth = ABOUT_MAX_CONTENT_WIDTH,
        onBack = onBack,
    ) {
        sections.forEach { section ->
            when (section) {
                AboutMainSectionId.HERO -> AboutHeroBlock(
                    versionName = aboutInfo.versionName,
                    updateCard = updateCard,
                    checkedTimeText = checkedTimeText,
                    animationsEnabled = animationsEnabled,
                    onCheckUpdates = onCheckUpdates,
                    onOpenUpdateSheet = onOpenUpdateSheet,
                )

                AboutMainSectionId.UPDATES_CARD -> EtchedCard(
                    glassEnabled = glassEnabled,
                    verticalPadding = 8.dp,
                    modifier = Modifier.semantics { isTraversalGroup = true },
                ) {
                    updatesRows.forEach { row ->
                        when (row) {
                            AboutMainRowId.WHATS_NEW -> EtchedRow(
                                icon = SolarIcons.SUN,
                                title = stringResource(R.string.about_row_whats_new),
                                summary = stringResource(R.string.about_row_whats_new_sub, aboutInfo.versionName),
                                showChevron = true,
                                titleMaxLines = 2,
                                summaryMaxLines = 1,
                                onClick = onOpenChangelog,
                            )

                            AboutMainRowId.UPDATE_SETTINGS -> EtchedRow(
                                icon = SolarIcons.SETTINGS,
                                title = stringResource(R.string.about_row_update_settings),
                                summary = stringResource(R.string.about_row_update_settings_sub),
                                showChevron = true,
                                titleMaxLines = 2,
                                summaryMaxLines = 1,
                                onClick = onOpenUpdateSettings,
                            )

                            else -> Unit
                        }
                    }
                }

                AboutMainSectionId.LINKS_CARD -> EtchedCard(
                    glassEnabled = glassEnabled,
                    verticalPadding = 8.dp,
                    modifier = Modifier.semantics { isTraversalGroup = true },
                ) {
                    linksRows.forEach { row ->
                        when (row) {
                            AboutMainRowId.SOURCE_CODE -> EtchedRow(
                                icon = SolarIcons.GLOBE,
                                title = stringResource(R.string.about_row_source_code),
                                summary = stringResource(R.string.about_row_source_code_sub),
                                showChevron = true,
                                titleMaxLines = 2,
                                summaryMaxLines = 1,
                                onClick = { onOpenUrlInNewTab(AboutUiModel.REPO_URL) },
                            )

                            AboutMainRowId.REPORT_ISSUE -> EtchedRow(
                                icon = SolarIcons.BROKEN_SHIELD,
                                title = stringResource(R.string.about_row_report_issue),
                                summary = stringResource(R.string.about_row_report_issue_short_sub),
                                showChevron = true,
                                titleMaxLines = 2,
                                summaryMaxLines = 1,
                                onClick = { onOpenUrlInNewTab(AboutUiModel.ISSUES_URL) },
                            )

                            AboutMainRowId.PRIVACY_AND_LICENSES -> EtchedRow(
                                icon = SolarIcons.SHIELD,
                                title = stringResource(R.string.about_row_privacy_licenses),
                                summary = stringResource(R.string.about_row_privacy_licenses_sub),
                                showChevron = true,
                                titleMaxLines = 2,
                                summaryMaxLines = 1,
                                onClick = onOpenPrivacyAndLicenses,
                            )

                            else -> Unit
                        }
                    }
                }

                AboutMainSectionId.FOOTER -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { isTraversalGroup = true },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val engineText = stringResource(
                        R.string.about_footer_engine_format,
                        shortGecko,
                    )
                    val copyDebugA11y = stringResource(R.string.about_footer_copy_debug_a11y)
                    Box(
                        modifier = Modifier
                            .heightIn(min = EtchedUiTokens.ControlHeight)
                            .etchedClickable(
                                shape = RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius),
                                onClickLabel = "$engineText, $copyDebugA11y",
                                role = Role.Button,
                                onClick = onCopyDebugInfo,
                            )
                            .padding(horizontal = EtchedUiTokens.ControlPaddingHorizontal, vertical = EtchedUiTokens.ControlPaddingVertical),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = engineText,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }

                    val advancedTitle = stringResource(R.string.about_row_advanced)
                    Row(
                        modifier = Modifier
                            .heightIn(min = EtchedUiTokens.ControlHeight)
                            .etchedClickable(
                                shape = RoundedCornerShape(EtchedUiTokens.CardRowCornerRadius),
                                onClickLabel = advancedTitle,
                                role = Role.Button,
                                onClick = onOpenAdvanced,
                            )
                            .padding(horizontal = EtchedUiTokens.ControlPaddingHorizontal, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = advancedTitle,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                            color = scheme.onSurfaceVariant,
                        )
                        SolarIcon(
                            icon = SolarIcons.CHEVRON_RIGHT,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                        )
                    }

                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.about_trademark_footer),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutHeroBlock(
    versionName: String,
    updateCard: AboutUpdateCardState,
    checkedTimeText: String?,
    animationsEnabled: Boolean,
    onCheckUpdates: () -> Unit,
    onOpenUpdateSheet: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 4.dp)
            .semantics { isTraversalGroup = true },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.semantics(mergeDescendants = true) {},
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_etched_logo),
                contentDescription = stringResource(R.string.about_app_name),
                colorFilter = ColorFilter.tint(scheme.primary),
                modifier = Modifier.size(EtchedUiTokens.HeroBadgeLargeSize),
            )
            Text(
                text = stringResource(R.string.about_app_name),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.about_version_format, versionName),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        if (updateCard.showUpdaterControls) {
            Spacer(Modifier.height(10.dp))
            AboutHeroStatusLine(
                updateCard = updateCard,
                checkedTimeText = checkedTimeText,
                animationsEnabled = animationsEnabled,
            )
            Spacer(Modifier.height(10.dp))
            AboutHeroActionPill(
                updateCard = updateCard,
                animationsEnabled = animationsEnabled,
                onCheckUpdates = onCheckUpdates,
                onOpenUpdateSheet = onOpenUpdateSheet,
            )
        }
    }
}

@Composable
private fun AboutHeroStatusLine(
    updateCard: AboutUpdateCardState,
    checkedTimeText: String?,
    animationsEnabled: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val version = updateCard.availableVersionName.orEmpty()
    val statusText = when (updateCard.statusKind) {
        AboutUpdateStatusKind.UP_TO_DATE -> if (checkedTimeText != null) {
            stringResource(R.string.about_status_up_to_date_checked, checkedTimeText)
        } else {
            stringResource(R.string.about_status_up_to_date)
        }

        AboutUpdateStatusKind.CHECKING -> stringResource(R.string.about_status_checking_short)

        AboutUpdateStatusKind.AVAILABLE -> stringResource(R.string.about_status_available_short_format, version)

        AboutUpdateStatusKind.DOWNLOADING -> {
            val pct = updateCard.downloadProgressPercent
            if (pct != null) {
                stringResource(R.string.about_status_downloading_percent_format, version, pct)
            } else {
                stringResource(R.string.about_status_downloading_format, version)
            }
        }

        AboutUpdateStatusKind.VERIFYING -> stringResource(R.string.about_status_verifying_format, version)

        AboutUpdateStatusKind.READY_TO_INSTALL -> stringResource(R.string.about_status_ready_short_format, version)

        AboutUpdateStatusKind.INSTALLING -> stringResource(R.string.about_status_installing_format, version)

        AboutUpdateStatusKind.ERROR -> {
            val reason = updateCard.errorMessage.orEmpty()
            if (updateCard.availableVersionName != null) {
                stringResource(R.string.about_status_update_error_format, reason)
            } else {
                stringResource(R.string.about_status_error_format, reason)
            }
        }
    }

    val statusColor = when (updateCard.statusKind) {
        AboutUpdateStatusKind.AVAILABLE,
        AboutUpdateStatusKind.DOWNLOADING,
        AboutUpdateStatusKind.VERIFYING,
        AboutUpdateStatusKind.READY_TO_INSTALL,
        AboutUpdateStatusKind.INSTALLING,
        -> scheme.primary

        AboutUpdateStatusKind.ERROR -> scheme.error
        AboutUpdateStatusKind.UP_TO_DATE,
        AboutUpdateStatusKind.CHECKING,
        -> scheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        when (updateCard.statusKind) {
            AboutUpdateStatusKind.UP_TO_DATE -> SolarIcon(
                icon = SolarIcons.CHECK,
                contentDescription = null,
                tint = scheme.tertiary,
                modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
            )

            AboutUpdateStatusKind.CHECKING,
            AboutUpdateStatusKind.DOWNLOADING,
            AboutUpdateStatusKind.VERIFYING,
            AboutUpdateStatusKind.INSTALLING,
            -> if (animationsEnabled) {
                val fraction = updateCard.downloadProgressFraction
                if (updateCard.statusKind == AboutUpdateStatusKind.DOWNLOADING && fraction != null) {
                    CircularProgressIndicator(
                        progress = { fraction },
                        strokeWidth = 2.dp,
                        color = statusColor,
                        modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                    )
                } else {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = statusColor,
                        modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                    )
                }
            } else {
                SolarIcon(
                    icon = if (updateCard.statusKind == AboutUpdateStatusKind.DOWNLOADING) {
                        SolarIcons.DOWNLOAD
                    } else {
                        SolarIcons.RELOAD
                    },
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                )
            }

            AboutUpdateStatusKind.AVAILABLE,
            AboutUpdateStatusKind.READY_TO_INSTALL,
            -> SolarIcon(
                icon = SolarIcons.DOWNLOAD,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
            )

            AboutUpdateStatusKind.ERROR -> SolarIcon(
                icon = SolarIcons.INFO,
                contentDescription = null,
                tint = scheme.error,
                modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = if (updateCard.showAccentDot) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = statusColor,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}

@Composable
private fun AboutHeroActionPill(
    updateCard: AboutUpdateCardState,
    animationsEnabled: Boolean,
    onCheckUpdates: () -> Unit,
    onOpenUpdateSheet: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val version = updateCard.availableVersionName.orEmpty()
    val isChecking = updateCard.primaryAction == AboutUpdatePrimaryAction.CHECKING
    val label = when (updateCard.statusKind) {
        AboutUpdateStatusKind.UP_TO_DATE -> stringResource(R.string.updater_check_now)
        AboutUpdateStatusKind.CHECKING -> stringResource(R.string.about_status_checking_short)
        AboutUpdateStatusKind.AVAILABLE -> stringResource(R.string.about_action_update_to_format, version)
        AboutUpdateStatusKind.DOWNLOADING -> {
            val pct = updateCard.downloadProgressPercent
            if (pct != null) {
                stringResource(R.string.about_action_downloading_percent_format, pct)
            } else {
                stringResource(R.string.about_action_downloading)
            }
        }
        AboutUpdateStatusKind.VERIFYING -> stringResource(R.string.about_action_verifying)
        AboutUpdateStatusKind.READY_TO_INSTALL -> stringResource(R.string.about_action_install_format, version)
        AboutUpdateStatusKind.INSTALLING -> stringResource(R.string.updater_action_installing)
        AboutUpdateStatusKind.ERROR -> {
            if (updateCard.primaryAction == AboutUpdatePrimaryAction.OPEN_UPDATE_SHEET) {
                stringResource(R.string.about_action_update_to_format, version)
            } else {
                stringResource(R.string.updater_action_retry)
            }
        }
    }

    val onClick = {
        when (updateCard.primaryAction) {
            AboutUpdatePrimaryAction.CHECK_FOR_UPDATES,
            AboutUpdatePrimaryAction.RETRY,
            -> onCheckUpdates()
            AboutUpdatePrimaryAction.OPEN_UPDATE_SHEET -> onOpenUpdateSheet()
            AboutUpdatePrimaryAction.CHECKING -> Unit
        }
    }

    val pillContent: @Composable (androidx.compose.ui.graphics.Color) -> Unit = { contentColor ->
        val showInlineProgress = updateCard.statusKind == AboutUpdateStatusKind.CHECKING ||
            updateCard.statusKind == AboutUpdateStatusKind.DOWNLOADING ||
            updateCard.statusKind == AboutUpdateStatusKind.VERIFYING ||
            updateCard.statusKind == AboutUpdateStatusKind.INSTALLING
        if (showInlineProgress) {
            if (animationsEnabled) {
                val fraction = updateCard.downloadProgressFraction
                if (updateCard.statusKind == AboutUpdateStatusKind.DOWNLOADING && fraction != null) {
                    CircularProgressIndicator(
                        progress = { fraction },
                        strokeWidth = 2.dp,
                        color = contentColor,
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = contentColor,
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else {
                SolarIcon(
                    icon = if (updateCard.statusKind == AboutUpdateStatusKind.DOWNLOADING) {
                        SolarIcons.DOWNLOAD
                    } else {
                        SolarIcons.RELOAD
                    },
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(EtchedUiTokens.InlineIndicatorSize),
                )
            }
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }

    val pillPadding = PaddingValues(horizontal = EtchedUiTokens.ControlPaddingHorizontal, vertical = 10.dp)
    if (updateCard.pillTone == AboutUpdatePillTone.PRIMARY) {
        Button(
            onClick = onClick,
            shape = CircleShape,
            contentPadding = pillPadding,
            colors = ButtonDefaults.buttonColors(
                containerColor = scheme.primary,
                contentColor = scheme.onPrimary,
            ),
            modifier = Modifier.heightIn(min = EtchedUiTokens.ControlHeight),
        ) {
            pillContent(scheme.onPrimary)
        }
    } else {
        FilledTonalButton(
            onClick = onClick,
            enabled = !isChecking,
            shape = CircleShape,
            contentPadding = pillPadding,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = scheme.secondaryContainer,
                contentColor = scheme.onSecondaryContainer,
                disabledContainerColor = scheme.secondaryContainer.copy(alpha = 0.72f),
                disabledContentColor = scheme.onSecondaryContainer,
            ),
            modifier = Modifier.heightIn(min = EtchedUiTokens.ControlHeight),
        ) {
            pillContent(scheme.onSecondaryContainer)
        }
    }
}

@Composable
private fun AboutPrivacyAndLicensesPage(
    glassEnabled: Boolean,
    onOpenLicenses: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onOpenTerms: () -> Unit,
    onOpenGplLicense: () -> Unit,
    onBack: () -> Unit,
) {
    EtchedPage(
        title = stringResource(R.string.about_privacy_licenses_title),
        glassEnabled = glassEnabled,
        maxContentWidth = ABOUT_MAX_CONTENT_WIDTH,
        onBack = onBack,
    ) {
        EtchedCard(
            glassEnabled = glassEnabled,
            verticalPadding = 8.dp,
            modifier = Modifier.semantics { isTraversalGroup = true },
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
                summary = stringResource(R.string.about_row_privacy_short_sub),
                showChevron = true,
                titleMaxLines = 2,
                summaryMaxLines = 2,
                onClick = onOpenPrivacy,
            )
            EtchedRow(
                icon = SolarIcons.SHIELD,
                title = stringResource(R.string.about_row_privacy_policy),
                summary = stringResource(R.string.about_row_privacy_policy_sub),
                showChevron = true,
                titleMaxLines = 2,
                summaryMaxLines = 2,
                onClick = onOpenPrivacyPolicy,
            )
            EtchedRow(
                icon = SolarIcons.INFO,
                title = stringResource(R.string.about_row_terms),
                summary = stringResource(R.string.about_row_terms_sub),
                showChevron = true,
                titleMaxLines = 2,
                summaryMaxLines = 2,
                onClick = onOpenTerms,
            )
            EtchedRow(
                icon = SolarIcons.COPY,
                title = stringResource(R.string.about_row_license_gpl),
                summary = stringResource(R.string.about_row_license_gpl_sub),
                showChevron = true,
                titleMaxLines = 2,
                summaryMaxLines = 2,
                onClick = onOpenGplLicense,
            )
        }
    }
}

@Composable
private fun AboutUpdateSettingsPage(
    glassEnabled: Boolean,
    autoCheckEnabled: Boolean,
    notifyOnLaunch: Boolean,
    channel: UpdateChannel,
    allowMetered: Boolean,
    onSetAutoCheck: (Boolean) -> Unit,
    onSetNotifyOnLaunch: (Boolean) -> Unit,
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
            EtchedSwitchRow(
                icon = SolarIcons.INFO,
                title = stringResource(R.string.updater_notify_on_launch),
                summary = stringResource(R.string.updater_notify_on_launch_sub),
                checked = notifyOnLaunch,
                titleMaxLines = 2,
                summaryMaxLines = 3,
                onCheckedChange = onSetNotifyOnLaunch,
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
    onCopyDebugInfo: () -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme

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

            EtchedActionPill(
                label = stringResource(R.string.about_copy_debug_info),
                tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                leadingIcon = SolarIcons.COPY,
                style = EtchedPillStyle.PRIMARY,
                modifier = Modifier.fillMaxWidth(),
                onClick = onCopyDebugInfo,
            )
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
