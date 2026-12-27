// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.updater.UpdateChannel
import com.etched.browser.browser.updater.UpdateRelease
import com.etched.browser.browser.updater.UpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsViewModelTest {

    private class FakeSettingsStore(
        initial: BrowserSettings = BrowserSettings(),
    ) : SettingsStorePort {
        override val state = MutableStateFlow(initial)
        var updateCount = 0
        override fun update(transform: (BrowserSettings) -> BrowserSettings) {
            updateCount++
            state.value = transform(state.value)
        }
    }

    private class FakeUpdater : UpdaterPort {
        override val state = MutableStateFlow<UpdateState>(UpdateState.Idle)
        override val bannerRelease = MutableStateFlow<UpdateRelease?>(null)
        override val lastCheckedAtMs = MutableStateFlow(0L)
        override val hasPendingUpdate = MutableStateFlow(false)
        override val showWhatsNewBanner = MutableStateFlow(false)
        override val launchToastRelease = MutableStateFlow<UpdateRelease?>(null)
        override val skippedVersionFlow = MutableStateFlow<String?>(null)
        override val isFirstLaunchFreshInstall = MutableStateFlow(false)
        override val launchShownThisLaunch = false
        override val launchDismissedThisSession = false

        var events = mutableListOf<String>()
        override fun checkForUpdates(manual: Boolean) { events += "check:$manual" }
        override fun startDownload(release: UpdateRelease) { events += "start:${release.tagName}" }
        override fun cancelDownload() { events += "cancel" }
        override fun installReadyApk() { events += "install" }
        override fun skipVersion(release: UpdateRelease) { events += "skip:${release.tagName}" }
        override fun dismissBanner(markShown: Boolean) { events += "dismissBanner:$markShown" }
        override fun dismissWhatsNewBanner() { events += "dismissWhatsNew" }
        override fun markLaunchToastShown() { events += "markShown" }
        override fun consumeLaunchToast(dismissed: Boolean) { events += "consume:$dismissed" }
        override fun onHostResumed() { events += "hostResumed" }
        override fun onAppIdleAfterFirstFrame() { events += "idle" }
        override fun onAppForegrounded() { events += "foreground" }
        override fun onAppBackgrounded(isChangingConfigurations: Boolean) {
            events += "background:$isChangingConfigurations"
        }
    }

    private fun release(tag: String = "v1.0.0") = UpdateRelease(
        tagName = tag,
        versionName = "1.0.0",
        versionCode = 9L,
        isPrerelease = false,
        publishedAt = "2026-01-01",
        releaseNotes = "notes",
        htmlUrl = "https://example.org/release",
        apkUrl = "https://example.org/app.apk",
        apkFileName = "etched.apk",
        apkSizeBytes = 1024L,
        sha256SumsUrl = null,
    )

    private fun create(store: FakeSettingsStore = FakeSettingsStore(), updater: UpdaterPort? = FakeUpdater()) =
        SettingsViewModel(
            settingsStore = store,
            updater = updater,
            updaterEnabled = updater != null,
            installedVersionName = "0.5.2",
            collectorDispatcher = Dispatchers.Unconfined,
        )

    @Test
    fun initialStateExposesSettingsAndUpdaterDefaults() {
        val store = FakeSettingsStore(BrowserSettings(updaterAutoCheckEnabled = true))
        val vm = create(store)
        val s = vm.state.value
        assertTrue(s.settings.updaterAutoCheckEnabled)
        assertTrue(s.updater.enabled)
        assertEquals("0.5.2", s.updater.installedVersionName)
        assertEquals(UpdateState.Idle, s.updater.state)
        assertFalse(s.showWhatsNewBanner)
        assertEquals(0, s.updater.openSheetSignal)
        assertEquals(0, s.updater.openChangelogSignal)
        assertEquals(0, s.openUnknownSourcesSettingsSignal)
    }

    @Test
    fun repositoryFlowChangesReachStateFlow() {
        val store = FakeSettingsStore()
        val updater = FakeUpdater()
        val vm = create(store, updater)
        store.state.value = store.state.value.copy(updaterChannel = UpdateChannel.BETA)
        updater.state.value = UpdateState.Checking
        updater.bannerRelease.value = release()
        updater.showWhatsNewBanner.value = true
        assertEquals(UpdateChannel.BETA, vm.state.value.settings.updaterChannel)
        assertEquals(UpdateState.Checking, vm.state.value.updater.state)
        assertEquals("v1.0.0", vm.state.value.updater.bannerRelease?.tagName)
        assertTrue(vm.state.value.showWhatsNewBanner)
    }

    @Test
    fun unknownSourcesSignalsAndDialogTransitions() {
        val vm = create()
        vm.onUnknownSourcesPermissionNeeded()
        assertTrue(vm.state.value.updater.showUnknownSourcesDialog)
        vm.onDismissUnknownSourcesDialog()
        assertFalse(vm.state.value.updater.showUnknownSourcesDialog)
        vm.onUnknownSourcesPermissionNeeded()
        vm.updaterCallbacks().onOpenUnknownSourcesSettings()
        assertFalse(vm.state.value.updater.showUnknownSourcesDialog)
        assertEquals(1, vm.state.value.openUnknownSourcesSettingsSignal)
    }

    @Test
    fun openSheetAndChangelogSignalsIncrement() {
        val vm = create()
        vm.onOpenUpdateSheet()
        vm.onOpenChangelog()
        vm.updaterCallbacks().onDismissBanner()
        assertEquals(1, vm.state.value.updater.openSheetSignal)
        assertEquals(1, vm.state.value.updater.openChangelogSignal)
    }

    @Test
    fun settingsEventsPersistThroughStorePort() {
        val store = FakeSettingsStore()
        val vm = create(store)
        vm.updateSettings { it.copy(backgroundAudioEnabled = true) }
        vm.updaterCallbacks().onSetAutoCheck(false)
        vm.updaterCallbacks().onSetChannel(UpdateChannel.BETA)
        vm.updaterCallbacks().onSetAllowMetered(true)
        vm.updaterCallbacks().onSetNotifyOnLaunch(false)
        assertTrue(store.state.value.backgroundAudioEnabled)
        assertFalse(store.state.value.updaterAutoCheckEnabled)
        assertEquals(UpdateChannel.BETA, store.state.value.updaterChannel)
        assertTrue(store.state.value.updaterAllowMetered)
        assertFalse(store.state.value.updaterNotifyOnLaunch)
        assertEquals(5, store.updateCount)
        assertTrue(vm.state.value.settings.updaterAllowMetered)
    }

    @Test
    fun updaterEventsDelegateAndCallbacksMatchDirectEvents() {
        val updater = FakeUpdater()
        val vm = create(updater = updater)
        val rel = release()
        vm.onCheckUpdates()
        vm.updaterCallbacks().onStartDownload(rel)
        vm.onCancelDownload()
        vm.updaterCallbacks().onInstallReady()
        vm.onSkipVersion(rel)
        vm.onDismissWhatsNewBanner()
        vm.onMarkLaunchToastShown()
        vm.updaterCallbacks().onConsumeLaunchToast(true)
        vm.onHostResumed()
        vm.onAppIdleAfterFirstFrame()
        vm.onAppForegrounded()
        vm.onAppBackgrounded(true)
        assertEquals(
            listOf(
                "check:true", "start:v1.0.0", "cancel", "install", "skip:v1.0.0",
                "dismissWhatsNew", "markShown", "consume:true", "hostResumed",
                "idle", "foreground", "background:true",
            ),
            updater.events,
        )
    }

    @Test
    fun nullUpdaterKeepsDefaultsAndIgnoresEvents() {
        val vm = create(updater = null)
        assertFalse(vm.state.value.updater.enabled)
        assertNull(vm.state.value.updater.bannerRelease)
        vm.onCheckUpdates()
        vm.onAppBackgrounded(false)
        assertEquals(0, vm.state.value.updater.openSheetSignal)
    }

    @Test
    fun whatsNewBannerFlowEmissionUpdatesStateDeterministically() {
        val updater = FakeUpdater()
        val vm = create(updater = updater)
        assertFalse(vm.state.value.showWhatsNewBanner)
        updater.showWhatsNewBanner.value = true
        assertTrue(vm.state.value.showWhatsNewBanner)
        updater.showWhatsNewBanner.value = false
        assertFalse(vm.state.value.showWhatsNewBanner)
    }
}
