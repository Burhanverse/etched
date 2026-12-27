// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.updater.UpdateChannel
import com.etched.browser.browser.updater.UpdateRelease
import com.etched.browser.browser.updater.UpdateState
import com.etched.browser.coreui.ShellUpdaterCallbacks
import com.etched.browser.coreui.ShellUpdaterState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

interface SettingsStorePort {
    val state: StateFlow<BrowserSettings>
    fun update(transform: (BrowserSettings) -> BrowserSettings)
}

interface UpdaterPort {
    val state: StateFlow<UpdateState>
    val bannerRelease: StateFlow<UpdateRelease?>
    val lastCheckedAtMs: StateFlow<Long>
    val hasPendingUpdate: StateFlow<Boolean>
    val showWhatsNewBanner: StateFlow<Boolean>
    val launchToastRelease: StateFlow<UpdateRelease?>
    val skippedVersionFlow: StateFlow<String?>
    val isFirstLaunchFreshInstall: StateFlow<Boolean>
    val launchShownThisLaunch: Boolean
    val launchDismissedThisSession: Boolean
    fun checkForUpdates(manual: Boolean)
    fun startDownload(release: UpdateRelease)
    fun cancelDownload()
    fun installReadyApk()
    fun skipVersion(release: UpdateRelease)
    fun dismissBanner(markShown: Boolean)
    fun dismissWhatsNewBanner()
    fun markLaunchToastShown()
    fun consumeLaunchToast(dismissed: Boolean)
    fun onHostResumed()
    fun onAppIdleAfterFirstFrame()
    fun onAppForegrounded()
    fun onAppBackgrounded(isChangingConfigurations: Boolean)
}

data class SettingsUiState(
    val settings: BrowserSettings = BrowserSettings(),
    val updater: ShellUpdaterState = ShellUpdaterState(),
    val showWhatsNewBanner: Boolean = false,
    val openUnknownSourcesSettingsSignal: Int = 0,
)

/**
 * Owns persisted settings and update UI state; delegates platform effects (install settings
 * intent, toasts) back to the host through immutable state signals and event methods.
 * Holds no Activity, View, or Context references.
 */
class SettingsViewModel(
    private val settingsStore: SettingsStorePort,
    private val updater: UpdaterPort?,
    private val updaterEnabled: Boolean,
    private val installedVersionName: String,
    collectorDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : ViewModel() {

    private var showUnknownSourcesDialog = false
    private var openSheetSignal = 0
    private var openChangelogSignal = 0
    private var openUnknownSourcesSettingsSignal = 0

    val settings: StateFlow<BrowserSettings> = settingsStore.state

    private val _state = MutableStateFlow(
        SettingsUiState(
            settings = settingsStore.state.value,
            updater = ShellUpdaterState(
                enabled = updaterEnabled,
                installedVersionName = installedVersionName,
            ),
        ),
    )
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch(collectorDispatcher) {
            combine(
                settingsStore.state,
                portFlow(updater?.state, UpdateState.Idle),
                portFlow(updater?.bannerRelease, null),
                portFlow(updater?.lastCheckedAtMs, 0L),
                portFlow(updater?.hasPendingUpdate, false),
                portFlow(updater?.showWhatsNewBanner, false),
                portFlow(updater?.launchToastRelease, null),
                portFlow(updater?.skippedVersionFlow, null),
                portFlow(updater?.isFirstLaunchFreshInstall, false),
            ) { values ->
                @Suppress("UNCHECKED_CAST")
                val settings = values[0] as BrowserSettings
                publish(
                    settings = settings,
                    updateState = values[1] as UpdateState,
                    bannerRelease = values[2] as UpdateRelease?,
                    lastCheckedAtMs = values[3] as Long,
                    hasPendingUpdate = values[4] as Boolean,
                    showWhatsNewBanner = values[5] as Boolean,
                    launchToastRelease = values[6] as UpdateRelease?,
                    skippedVersion = values[7] as String?,
                    isFirstLaunchFreshInstall = values[8] as Boolean,
                )
            }.collect { }
        }
    }

    private fun <T> portFlow(flow: StateFlow<T>?, default: T): Flow<T> = flow ?: flowOf(default)

    private fun publish(
        settings: BrowserSettings = settingsStore.state.value,
        updateState: UpdateState = updater?.state?.value ?: UpdateState.Idle,
        bannerRelease: UpdateRelease? = updater?.bannerRelease?.value,
        lastCheckedAtMs: Long = updater?.lastCheckedAtMs?.value ?: 0L,
        hasPendingUpdate: Boolean = updater?.hasPendingUpdate?.value ?: false,
        showWhatsNewBanner: Boolean = updater?.showWhatsNewBanner?.value ?: false,
        launchToastRelease: UpdateRelease? = updater?.launchToastRelease?.value,
        skippedVersion: String? = updater?.skippedVersionFlow?.value,
        isFirstLaunchFreshInstall: Boolean = updater?.isFirstLaunchFreshInstall?.value ?: false,
    ) {
        _state.value = SettingsUiState(
            settings = settings,
            updater = ShellUpdaterState(
                enabled = updaterEnabled,
                state = updateState,
                bannerRelease = bannerRelease,
                lastCheckedAtMs = lastCheckedAtMs,
                hasPendingUpdate = hasPendingUpdate,
                installedVersionName = installedVersionName,
                showUnknownSourcesDialog = showUnknownSourcesDialog,
                openSheetSignal = openSheetSignal,
                openChangelogSignal = openChangelogSignal,
                launchToastRelease = launchToastRelease,
                skippedVersion = skippedVersion,
                launchToastShownThisLaunch = updater?.launchShownThisLaunch ?: false,
                launchToastDismissedThisSession = updater?.launchDismissedThisSession ?: false,
                isFirstLaunchAfterFreshInstall = isFirstLaunchFreshInstall,
            ),
            showWhatsNewBanner = showWhatsNewBanner,
            openUnknownSourcesSettingsSignal = openUnknownSourcesSettingsSignal,
        )
    }

    fun updateSettings(transform: (BrowserSettings) -> BrowserSettings) {
        settingsStore.update(transform)
    }

    fun onUnknownSourcesPermissionNeeded() {
        showUnknownSourcesDialog = true
        publish()
    }

    fun onDismissUnknownSourcesDialog() {
        showUnknownSourcesDialog = false
        publish()
    }

    fun onOpenUnknownSourcesSettings() {
        showUnknownSourcesDialog = false
        openUnknownSourcesSettingsSignal++
        publish()
    }

    fun onOpenUpdateSheet() {
        openSheetSignal++
        publish()
    }

    fun onOpenChangelog() {
        openChangelogSignal++
        publish()
    }

    fun onDismissWhatsNewBanner() {
        updater?.dismissWhatsNewBanner()
        publish()
    }

    fun onCheckUpdates() = updater?.checkForUpdates(manual = true)

    fun onStartDownload(release: UpdateRelease) = updater?.startDownload(release)

    fun onCancelDownload() = updater?.cancelDownload()

    fun onInstallReady() = updater?.installReadyApk()

    fun onSkipVersion(release: UpdateRelease) = updater?.skipVersion(release)

    fun onDismissBanner() = updater?.dismissBanner(markShown = true)

    fun onSetAutoCheck(enabled: Boolean) = settingsStore.update { it.copy(updaterAutoCheckEnabled = enabled) }

    fun onSetChannel(channel: UpdateChannel) = settingsStore.update { it.copy(updaterChannel = channel) }

    fun onSetAllowMetered(allow: Boolean) = settingsStore.update { it.copy(updaterAllowMetered = allow) }

    fun onSetNotifyOnLaunch(enabled: Boolean) = settingsStore.update { it.copy(updaterNotifyOnLaunch = enabled) }

    fun onMarkLaunchToastShown() = updater?.markLaunchToastShown()

    fun onConsumeLaunchToast(dismissed: Boolean) = updater?.consumeLaunchToast(dismissed)

    fun onHostResumed() = updater?.onHostResumed()

    fun onAppIdleAfterFirstFrame() = updater?.onAppIdleAfterFirstFrame()

    fun onAppForegrounded() = updater?.onAppForegrounded()

    fun onAppBackgrounded(isChangingConfigurations: Boolean) =
        updater?.onAppBackgrounded(isChangingConfigurations)

    fun updaterCallbacks(): ShellUpdaterCallbacks = ShellUpdaterCallbacks(
        onCheckUpdates = ::onCheckUpdates,
        onStartDownload = ::onStartDownload,
        onCancelDownload = ::onCancelDownload,
        onInstallReady = ::onInstallReady,
        onSkipVersion = ::onSkipVersion,
        onDismissBanner = ::onDismissBanner,
        onOpenUnknownSourcesSettings = ::onOpenUnknownSourcesSettings,
        onDismissUnknownSourcesDialog = ::onDismissUnknownSourcesDialog,
        onSetAutoCheck = ::onSetAutoCheck,
        onSetChannel = ::onSetChannel,
        onSetAllowMetered = ::onSetAllowMetered,
        onSetNotifyOnLaunch = ::onSetNotifyOnLaunch,
        onMarkLaunchToastShown = ::onMarkLaunchToastShown,
        onConsumeLaunchToast = ::onConsumeLaunchToast,
    )
}
