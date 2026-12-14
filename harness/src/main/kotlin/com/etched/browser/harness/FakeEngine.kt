// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.harness

import com.etched.browser.engineapi.BlockedRequestEvent
import com.etched.browser.engineapi.BrowserEngine
import com.etched.browser.engineapi.ClearDataOption
import com.etched.browser.engineapi.EngineSessionListener
import com.etched.browser.engineapi.EngineSettingsController
import com.etched.browser.engineapi.EngineTabSession
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.ExtensionInstallPrompt
import com.etched.browser.engineapi.ExtensionsController
import com.etched.browser.engineapi.MediaPlaybackController
import com.etched.browser.engineapi.MediaPlaybackState
import com.etched.browser.engineapi.PermissionRadarEvent
import com.etched.browser.engineapi.SitePermissionPrompt
import com.etched.browser.engineapi.SitePermissionRecord
import com.etched.browser.engineapi.SitePermissionType
import com.etched.browser.engineapi.SitePermissionsController
import com.etched.browser.engineapi.StorageClearController
import com.etched.browser.engineapi.TrackingProtectionLevel
import com.etched.browser.engineapi.UrlParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-memory fake BrowserEngine for fast Compose/Haze/M3 Expressive UI iteration without GeckoView.
 */
class FakeEngine : BrowserEngine {
    override var isStarted: Boolean = false
        private set

    override val blockedRequests: StateFlow<Map<String, List<BlockedRequestEvent>>> = MutableStateFlow(emptyMap())
    override val permissionRadarLog: StateFlow<List<PermissionRadarEvent>> = MutableStateFlow(emptyList())
    override val media: MediaPlaybackController = object : MediaPlaybackController {
        override val state: StateFlow<MediaPlaybackState?> = MutableStateFlow(null)
        override fun play() {}
        override fun pause() {}
        override fun stop() {}
        override fun nextTrack() {}
        override fun previousTrack() {}
        override fun toggleMute() {}
    }

    override val extensions: ExtensionsController = object : ExtensionsController {
        private val _list = MutableStateFlow(
            listOf(
                ExtensionInfo(
                    id = "uBlock0@raymondhill.net",
                    name = "uBlock Origin",
                    version = "1.61.2",
                    description = "Wide-spectrum content blocker",
                    enabled = true,
                    allowedInPrivate = true,
                    pinned = true,
                    hasAction = true,
                ),
            ),
        )
        override val extensions: StateFlow<List<ExtensionInfo>> = _list.asStateFlow()
        override val pendingPrompt: StateFlow<ExtensionInstallPrompt?> = MutableStateFlow(null)
        override val activePopupTitle: StateFlow<String?> = MutableStateFlow(null)

        override fun refresh() {}
        override fun installFromUrl(xpiUrl: String, onComplete: (Result<ExtensionInfo>) -> Unit) {
            val info = ExtensionInfo("ext-${_list.value.size}", "Custom Extension", "1.0.0")
            _list.value = _list.value + info
            onComplete(Result.success(info))
        }

        override fun installUBlockOrigin(onComplete: (Result<ExtensionInfo>) -> Unit) {
            onComplete(Result.success(_list.value.first()))
        }

        override fun setEnabled(id: String, enabled: Boolean) {
            _list.value = _list.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
        }

        override fun setAllowedInPrivate(id: String, allowed: Boolean) {
            _list.value = _list.value.map { if (it.id == id) it.copy(allowedInPrivate = allowed) else it }
        }

        override fun setPinned(id: String, pinned: Boolean) {
            _list.value = _list.value.map { if (it.id == id) it.copy(pinned = pinned) else it }
        }

        override fun uninstall(id: String) {
            _list.value = _list.value.filterNot { it.id == id }
        }

        override fun update(id: String) {}
        override fun openOptions(id: String) {}
        override fun triggerAction(id: String) {}
        override fun dismissPopup() {}
    }

    override val storage: StorageClearController = object : StorageClearController {
        override fun clear(options: Set<ClearDataOption>, onComplete: () -> Unit) {
            onComplete()
        }
    }

    override val settings: EngineSettingsController = object : EngineSettingsController {
        override fun setTrackingProtection(level: TrackingProtectionLevel) {}
        override fun setHttpsOnly(enabled: Boolean) {}
        override fun setGlobalPrivacyControl(enabled: Boolean) {}
        override fun setDarkThemePreference(dark: Boolean?) {}
        override fun setTextZoomPercent(percent: Int) {}
    }

    override val sitePermissions: SitePermissionsController = object : SitePermissionsController {
        private val _perms = MutableStateFlow<List<SitePermissionRecord>>(emptyList())
        override val pendingPrompt: StateFlow<SitePermissionPrompt?> = MutableStateFlow(null)
        override val permissions: StateFlow<List<SitePermissionRecord>> = _perms.asStateFlow()
        override fun refresh() {}
        override fun setPermission(origin: String, type: SitePermissionType, allowed: Boolean) {
            _perms.value = _perms.value.filterNot { it.origin == origin && it.type == type } +
                SitePermissionRecord(origin, type, allowed)
        }
    }

    override fun start(onReady: () -> Unit) {
        isStarted = true
        onReady()
    }

    override fun createSession(
        tabId: String,
        isPrivate: Boolean,
        listener: EngineSessionListener,
    ): EngineTabSession = object : EngineTabSession {
        override val tabId: String = tabId
        override fun load(url: String) {
            listener.onStateChanged(tabId) {
                it.copy(url = url, title = UrlParser.displayHost(url), isLoading = false, progress = 100)
            }
            listener.onFirstContentfulPaint(tabId)
        }

        override fun restoreState(serializedState: String) {}
        override fun goBack() {}
        override fun goForward() {}
        override fun reload() {}
        override fun stop() {}
        override fun setActive(active: Boolean) {}
        override fun setDesktopMode(enabled: Boolean) {
            listener.onStateChanged(tabId) { it.copy(desktopMode = enabled) }
        }

        override fun findInPage(query: String, forward: Boolean) {}
        override fun clearFind() {}
        override fun close() {}
    }

    override fun attachSession(session: EngineTabSession?) {}
    override fun detachSession(): EngineTabSession? = null
    override fun setTabActiveForExtensions(session: EngineTabSession, active: Boolean) {}
}
