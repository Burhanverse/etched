// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import com.etched.browser.browser.updater.UpdateState

enum class AboutSubPage {
    MAIN,
    UPDATE_SETTINGS,
    ADVANCED,
    PRIVACY,
    CHANGELOG,
    LICENSES,
}

/**
 * Pure navigation state holder for About and its sub-pages, integrated with [BackStack].
 */
class AboutNavigator(
    initialPage: AboutSubPage = AboutSubPage.MAIN,
    private val updaterEnabled: Boolean = true,
) {
    var currentPage: AboutSubPage = sanitize(initialPage)
        private set

    val canHandleBack: Boolean
        get() = currentPage != AboutSubPage.MAIN

    fun open(page: AboutSubPage) {
        currentPage = sanitize(page)
    }

    fun handleBack(): Boolean {
        if (currentPage == AboutSubPage.MAIN) return false
        currentPage = AboutSubPage.MAIN
        return true
    }

    private fun sanitize(page: AboutSubPage): AboutSubPage =
        if (!updaterEnabled && page == AboutSubPage.UPDATE_SETTINGS) AboutSubPage.MAIN else page
}

enum class AboutUpdateStatusKind {
    UP_TO_DATE,
    CHECKING,
    AVAILABLE,
    READY_TO_INSTALL,
    IN_PROGRESS,
    ERROR,
}

enum class AboutUpdatePrimaryAction {
    CHECK_FOR_UPDATES,
    CHECKING,
    OPEN_UPDATE_SHEET,
    RETRY,
}

data class AboutUpdateCardState(
    val showUpdaterControls: Boolean,
    val showUpdateSettingsRow: Boolean,
    val showChangelogRow: Boolean,
    val statusKind: AboutUpdateStatusKind,
    val primaryAction: AboutUpdatePrimaryAction,
    val availableVersionName: String?,
    val errorMessage: String?,
    val showAccentDot: Boolean,
    val showCheckIcon: Boolean,
)

data class AboutDiagnosticsInfo(
    val versionName: String,
    val versionCode: Int,
    val buildType: String,
    val commitHash: String,
    val androidRelease: String,
    val androidApi: Int,
    val abi: String,
    val runtime: String = "GeckoView",
    val memoryClassMb: Int,
    val geckoViewFullVersion: String,
    val webExtensionsStatus: String,
)

enum class AboutMainSectionId {
    HERO,
    UPDATES_CARD,
    LINKS_CARD,
    FOOTER,
}

enum class AboutMainRowId {
    WHATS_NEW,
    UPDATE_SETTINGS,
    SOURCE_CODE,
    REPORT_ISSUE,
    PRIVACY_AND_LICENSES,
}

object AboutUiModel {
    const val REPO_URL = "https://github.com/Burhanverse/etched"
    const val ISSUES_URL = "https://github.com/Burhanverse/etched/issues"
    const val LICENSE_URL = "https://github.com/Burhanverse/etched/blob/main/LICENSE"

    fun mainSections(): List<AboutMainSectionId> = listOf(
        AboutMainSectionId.HERO,
        AboutMainSectionId.UPDATES_CARD,
        AboutMainSectionId.LINKS_CARD,
        AboutMainSectionId.FOOTER,
    )

    fun updatesCardRows(updaterEnabled: Boolean): List<AboutMainRowId> =
        if (updaterEnabled) {
            listOf(AboutMainRowId.WHATS_NEW, AboutMainRowId.UPDATE_SETTINGS)
        } else {
            listOf(AboutMainRowId.WHATS_NEW)
        }

    fun linksCardRows(): List<AboutMainRowId> = listOf(
        AboutMainRowId.SOURCE_CODE,
        AboutMainRowId.REPORT_ISSUE,
        AboutMainRowId.PRIVACY_AND_LICENSES,
    )

    fun allMainCardRows(updaterEnabled: Boolean): List<AboutMainRowId> =
        updatesCardRows(updaterEnabled) + linksCardRows()

    fun shortGeckoVersion(fullVersion: String): String {
        val trimmed = fullVersion.trim()
        return trimmed.substringBefore('.').ifEmpty { trimmed }
    }

    fun resolveUpdateCard(
        updaterEnabled: Boolean,
        updateState: UpdateState,
    ): AboutUpdateCardState {
        if (!updaterEnabled) {
            return AboutUpdateCardState(
                showUpdaterControls = false,
                showUpdateSettingsRow = false,
                showChangelogRow = true,
                statusKind = AboutUpdateStatusKind.UP_TO_DATE,
                primaryAction = AboutUpdatePrimaryAction.CHECK_FOR_UPDATES,
                availableVersionName = null,
                errorMessage = null,
                showAccentDot = false,
                showCheckIcon = false,
            )
        }
        return when (updateState) {
            is UpdateState.Idle,
            is UpdateState.UpToDate,
            -> AboutUpdateCardState(
                showUpdaterControls = true,
                showUpdateSettingsRow = true,
                showChangelogRow = true,
                statusKind = AboutUpdateStatusKind.UP_TO_DATE,
                primaryAction = AboutUpdatePrimaryAction.CHECK_FOR_UPDATES,
                availableVersionName = null,
                errorMessage = null,
                showAccentDot = false,
                showCheckIcon = true,
            )

            is UpdateState.Checking -> AboutUpdateCardState(
                showUpdaterControls = true,
                showUpdateSettingsRow = true,
                showChangelogRow = true,
                statusKind = AboutUpdateStatusKind.CHECKING,
                primaryAction = AboutUpdatePrimaryAction.CHECKING,
                availableVersionName = null,
                errorMessage = null,
                showAccentDot = false,
                showCheckIcon = false,
            )

            is UpdateState.Available -> AboutUpdateCardState(
                showUpdaterControls = true,
                showUpdateSettingsRow = true,
                showChangelogRow = true,
                statusKind = AboutUpdateStatusKind.AVAILABLE,
                primaryAction = AboutUpdatePrimaryAction.OPEN_UPDATE_SHEET,
                availableVersionName = updateState.release.versionName,
                errorMessage = null,
                showAccentDot = true,
                showCheckIcon = false,
            )

            is UpdateState.ReadyToInstall -> AboutUpdateCardState(
                showUpdaterControls = true,
                showUpdateSettingsRow = true,
                showChangelogRow = true,
                statusKind = AboutUpdateStatusKind.READY_TO_INSTALL,
                primaryAction = AboutUpdatePrimaryAction.OPEN_UPDATE_SHEET,
                availableVersionName = updateState.release.versionName,
                errorMessage = null,
                showAccentDot = true,
                showCheckIcon = false,
            )

            is UpdateState.Downloading -> AboutUpdateCardState(
                showUpdaterControls = true,
                showUpdateSettingsRow = true,
                showChangelogRow = true,
                statusKind = AboutUpdateStatusKind.IN_PROGRESS,
                primaryAction = AboutUpdatePrimaryAction.OPEN_UPDATE_SHEET,
                availableVersionName = updateState.release.versionName,
                errorMessage = null,
                showAccentDot = true,
                showCheckIcon = false,
            )

            is UpdateState.Verifying -> AboutUpdateCardState(
                showUpdaterControls = true,
                showUpdateSettingsRow = true,
                showChangelogRow = true,
                statusKind = AboutUpdateStatusKind.IN_PROGRESS,
                primaryAction = AboutUpdatePrimaryAction.OPEN_UPDATE_SHEET,
                availableVersionName = updateState.release.versionName,
                errorMessage = null,
                showAccentDot = true,
                showCheckIcon = false,
            )

            is UpdateState.Installing -> AboutUpdateCardState(
                showUpdaterControls = true,
                showUpdateSettingsRow = true,
                showChangelogRow = true,
                statusKind = AboutUpdateStatusKind.IN_PROGRESS,
                primaryAction = AboutUpdatePrimaryAction.OPEN_UPDATE_SHEET,
                availableVersionName = updateState.release.versionName,
                errorMessage = null,
                showAccentDot = true,
                showCheckIcon = false,
            )

            is UpdateState.Error -> {
                val rel = updateState.release
                if (rel != null) {
                    AboutUpdateCardState(
                        showUpdaterControls = true,
                        showUpdateSettingsRow = true,
                        showChangelogRow = true,
                        statusKind = AboutUpdateStatusKind.AVAILABLE,
                        primaryAction = AboutUpdatePrimaryAction.OPEN_UPDATE_SHEET,
                        availableVersionName = rel.versionName,
                        errorMessage = updateState.message,
                        showAccentDot = true,
                        showCheckIcon = false,
                    )
                } else {
                    AboutUpdateCardState(
                        showUpdaterControls = true,
                        showUpdateSettingsRow = true,
                        showChangelogRow = true,
                        statusKind = AboutUpdateStatusKind.ERROR,
                        primaryAction = AboutUpdatePrimaryAction.RETRY,
                        availableVersionName = null,
                        errorMessage = updateState.message,
                        showAccentDot = false,
                        showCheckIcon = false,
                    )
                }
            }
        }
    }
}

object AboutDebugInfoFormatter {
    fun format(info: AboutDiagnosticsInfo): String = buildString {
        appendLine("Etched: ${info.versionName} (${info.versionCode})")
        appendLine("Build type: ${info.buildType}")
        appendLine("Commit: ${info.commitHash}")
        appendLine("Android: ${info.androidRelease} (API ${info.androidApi})")
        appendLine("ABI: ${info.abi}")
        appendLine("Runtime: ${info.runtime}")
        appendLine("Memory class: ${info.memoryClassMb} MB")
        appendLine("GeckoView: ${info.geckoViewFullVersion}")
        append("WebExtensions: ${info.webExtensionsStatus}")
    }
}
