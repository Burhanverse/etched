// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.Manifest
import android.app.PictureInPictureUiState
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StrictMode
import android.os.SystemClock
import android.os.Trace
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.etched.browser.browser.BgExecutors
import com.etched.browser.browser.BookmarksHtml
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.FaviconStore
import com.etched.browser.browser.BrowserSettingsStore
import com.etched.browser.browser.BoundedMediaSnapshot
import com.etched.browser.browser.ClearTimeRange
import com.etched.browser.browser.MediaCommandGateway
import com.etched.browser.browser.MediaIdentityRules
import com.etched.browser.browser.MediaOwnerKey
import com.etched.browser.browser.DownloadStore
import com.etched.browser.browser.download.AndroidDownloadNotifications
import com.etched.browser.browser.download.DownloadDbStore
import com.etched.browser.browser.download.DownloadHub
import com.etched.browser.browser.download.DownloadManager
import com.etched.browser.browser.download.DownloadNetworkMonitor
import com.etched.browser.browser.download.DuplicateAction
import com.etched.browser.browser.download.DuplicatePrompt
import com.etched.browser.browser.download.MediaStoreDownloadStorage
import com.etched.browser.browser.download.toDownloadManagerSettings
import com.etched.browser.browser.FilterRuleStore
import com.etched.browser.browser.HistoryBookmarkDb
import com.etched.browser.browser.HttpSuggestionTransport
import com.etched.browser.browser.RemoteSuggestionProvider
import com.etched.browser.browser.TabManager
import com.etched.browser.browser.TabStore
import com.etched.browser.browser.ThumbnailStore
import com.etched.browser.coreui.EtchedBrowserShell
import com.etched.browser.coreui.ShellDownloadCallbacks
import com.etched.browser.coreui.ShellMediaAndPromptsCallbacks
import com.etched.browser.coreui.ShellMediaAndPromptsState
import com.etched.browser.coreui.ShellNavigationCallbacks
import com.etched.browser.coreui.ShellSecurityCallbacks
import com.etched.browser.coreui.ShellSecurityState
import com.etched.browser.coreui.ShellTabState
import com.etched.browser.coreui.ShellViewportCallbacks
import com.etched.browser.coreui.ShellVisualState
import com.etched.browser.coreui.screens.EtchedAboutInfo
import com.etched.browser.coreui.viewmodel.DownloadsViewModel
import com.etched.browser.coreui.viewmodel.ExtensionsViewModel
import com.etched.browser.coreui.viewmodel.PlacesViewModel
import com.etched.browser.coreui.viewmodel.ProfilesViewModel
import com.etched.browser.coreui.viewmodel.SettingsViewModel
import com.etched.browser.coreui.viewmodel.ShellNavigationViewModel
import com.etched.browser.coreui.viewmodel.ShieldViewModel
import com.etched.browser.coreui.viewmodel.SyncViewModel
import com.etched.browser.coreui.viewmodel.TabsViewModel
import com.etched.browser.coreui.viewmodel.TranslationViewModel
import com.etched.browser.coreui.viewmodel.WebAppsViewModel
import com.etched.browser.coreui.viewmodel.etchedViewModelFactory
import com.etched.browser.coreui.theme.GlassBlurState
import com.etched.browser.coreui.theme.GlassSurfaceController
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.CastRouteInfo
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadStatus
import com.etched.browser.engineapi.ExternalDownloadRequest
import com.etched.browser.engineapi.ExternalDownloadSource
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.LinkPeekRequest
import com.etched.browser.engineapi.MediaPlaybackState
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.enginegecko.GeckoEngine
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.UUID


// Extracted backdrop capture, theme settle sampling, and media/PiP helpers from MainActivity.

internal fun MainActivity.fullRegionPx(): com.etched.browser.engineapi.BackdropRegion {
    val w = window.decorView.width.coerceAtLeast(1)
    val h = window.decorView.height.coerceAtLeast(1)
    return com.etched.browser.engineapi.BackdropRegion(0, 0, w, h)
}

internal fun MainActivity.pillRegionPx(): com.etched.browser.engineapi.BackdropRegion {
    val w = window.decorView.width.coerceAtLeast(1)
    val h = window.decorView.height.coerceAtLeast(1)
    val cropH = (h * 0.16f).toInt().coerceIn(1, h)
    val isTopToolbar = settingsStore.state.value.toolbarPosition ==
        com.etched.browser.browser.ToolbarPosition.TOP
    return if (isTopToolbar) {
        com.etched.browser.engineapi.BackdropRegion(0, 0, w, cropH)
    } else {
        com.etched.browser.engineapi.BackdropRegion(0, h - cropH, w, h)
    }
}

/**
 * Current backdrop content identity: a frame is valid only while this is
 * unchanged (same tab, same URL, same theme epoch). Any change nulls the
 * exposed snapshots (tint-only) until a matching capture lands — a stale
 * frame from another tab/page is never shown.
 */
internal fun MainActivity.currentContentKey(): com.etched.browser.coreui.theme.BackdropContentKey {
    val s = settingsStore.state.value
    val epoch = java.util.Objects.hash(
        s.accentIndex, s.useMaterialYou, s.themeMode,
        s.matchActiveTabColors, themeRefreshTick, backdropLifecycleEpoch,
    )
    return com.etched.browser.coreui.theme.BackdropContentKey(
        tabId = tabManager.selectedTabId.value,
        url = runCatching { tabManager.currentState()?.url }.getOrNull(),
        themeEpoch = epoch,
    )
}

internal fun MainActivity.pillBackdropKey(): com.etched.browser.coreui.theme.BackdropKey {
    val r = pillRegionPx()
    return com.etched.browser.coreui.theme.BackdropKey(currentContentKey(), r.width, r.height)
}

internal fun MainActivity.fullBackdropKey(): com.etched.browser.coreui.theme.BackdropKey {
    val r = fullRegionPx()
    return com.etched.browser.coreui.theme.BackdropKey(currentContentKey(), r.width, r.height)
}


internal fun MainActivity.schedulePillBackdropCapture(delayMs: Long = 150L) {
    pillCaptureRunnable?.let { mainHandler.removeCallbacks(it) }
    val r = Runnable {
        val activeUrl = tabManager.currentState()?.url
        if (activeUrl == null || activeUrl == "about:blank") {
            pillGlassController.invalidate()
            pillBackdropState = pillGlassController.state
            return@Runnable
        }
        pillGlassController.onCaptureRequested()
        pillBackdropState = pillGlassController.state
        // Scheduled captures (navigation, tab switch, reveal) are already
        // debounced by the postDelayed above — always force the capture.
        backdropSource.requestPill(pillRegionPx(), pillBackdropKey(), force = true)
    }
    pillCaptureRunnable = r
    mainHandler.postDelayed(r, delayMs)
}

internal fun MainActivity.captureOverlayAndThumbnail() {
    val activeUrl = tabManager.currentState()?.url
    if (activeUrl == "about:blank") {
        overlayGlassController.invalidate()
        overlayBackdropState = overlayGlassController.state
        overlayBackdropArgb = null
        return
    }
    val id = tabManager.selectedTabId.value
    overlayGlassController.onCaptureRequested()
    overlayBackdropState = overlayGlassController.state
    // Live backdrop via the shared source (region capture, downscaled).
    backdropSource.requestFull(fullRegionPx(), fullBackdropKey(), force = true)
    // Tab thumbnail still uses a full capturePixels readback (full-res copy).
    captureThumbnailOnly(id)
}

internal fun MainActivity.captureThumbnailOnly(tabId: String?) {
    if (tabId == null) return
    engine.captureVisiblePixels { bmp ->
        if (bmp != null && !bmp.isRecycled) {
            tabManager.saveThumbnail(tabId, bmp)
        }
    }
}

internal fun MainActivity.captureCurrentThumbnail() {
    val id = tabManager.selectedTabId.value ?: return
    engine.captureVisiblePixels { bmp ->
        if (bmp != null) tabManager.saveThumbnail(id, bmp)
    }
}


internal fun MainActivity.scheduleThemeSettleSampling(tabId: String, url: String, includeSeries: Boolean) {
    pendingThemeSampleRunnables.forEach(mainHandler::removeCallbacks)
    pendingThemeSampleRunnables.clear()
    val settingsNow = settingsStore.state.value
    if (!settingsNow.statusBarFollowsPage && !settingsNow.matchActiveTabColors) return
    if (!backdropLifecycle.isForeground) return
    if (com.etched.browser.browser.ThemeColorResolver.isSpecialOrInternalPage(url)) return
    val gen = ++themeSettleGeneration
    val delays = if (includeSeries) longArrayOf(150L, 400L, 1_000L, 2_500L) else longArrayOf(120L)
    delays.forEach { delayMs ->
        val r = Runnable {
            if (gen != themeSettleGeneration || !backdropLifecycle.isForeground) return@Runnable
            if (tabManager.selectedTabId.value != tabId) return@Runnable
            engine.requestThemeProbe()
            sampleActiveTabTopStrip(tabId, url)
        }
        pendingThemeSampleRunnables += r
        mainHandler.postDelayed(r, delayMs)
    }
}

internal fun MainActivity.sampleActiveTabTopStrip(tabId: String, url: String) {
    if (!backdropLifecycle.isForeground || !engine.isStarted) return
    if (com.etched.browser.browser.ThemeColorResolver.isSpecialOrInternalPage(url)) return
    val isPrivate = tabManager.tabs.value.firstOrNull { it.id == tabId }?.isPrivate == true
    mediaScope.launch {
        val sampled = engine.sampleTopStripColor(topOffsetPx = 0)
        themeColorResolver.onRenderedTopStripSampled(tabId, url, isPrivate, sampled)
    }
}

internal fun MainActivity.maybeDispatchResumeBackdropCapture() {
    val activeId = tabManager.selectedTabId.value
    val activeUrlNow = tabManager.currentState()?.url ?: "about:blank"
    if (activeId != null) {
        scheduleThemeSettleSampling(activeId, activeUrlNow, includeSeries = false)
    }
    if (!backdropLifecycle.shouldCaptureNow()) return
    val activeUrl = tabManager.currentState()?.url
    if (activeUrl == null || activeUrl == "about:blank") {
        backdropLifecycle.markCaptureDispatched()
        return
    }
    backdropLifecycle.markCaptureDispatched()
    pillGlassController.invalidate()
    pillBackdropState = pillGlassController.state
    overlayGlassController.invalidate()
    overlayBackdropState = overlayGlassController.state
    schedulePillBackdropCapture(80L)
    mainHandler.postDelayed({
        if (backdropLifecycle.isForeground && backdropLifecycle.hasValidSurface &&
            tabManager.currentState()?.url != "about:blank"
        ) {
            overlayGlassController.onCaptureRequested()
            overlayBackdropState = overlayGlassController.state
            backdropSource.requestFull(fullRegionPx(), fullBackdropKey(), force = true)
        }
    }, 80L)
}

internal fun MainActivity.ownerKeyFrom(ms: com.etched.browser.engineapi.MediaPlaybackState): MediaOwnerKey =
    MediaOwnerKey(
        tabId = ms.tabId,
        profileId = ms.profileId,
        sessionToken = ms.sessionToken,
        viewToken = ms.viewToken,
        navigationGeneration = ms.navigationGeneration,
        isPrivate = ms.isPrivate,
    )

internal fun MainActivity.buildServiceSnapshot(ms: com.etched.browser.engineapi.MediaPlaybackState?): BoundedMediaSnapshot? {
    if (ms == null || !ms.isActive || ms.isPrivate) return null
    val owner = ownerKeyFrom(ms)
    if (!owner.isValid) return null
    val durationSec = if (ms.durationMs > 0L) ms.durationMs / 1000.0 else Double.POSITIVE_INFINITY
    val positionSec = if (ms.positionMs >= 0L) ms.positionMs / 1000.0 else -1.0
    val base = MediaIdentityRules.buildBoundedSnapshot(
        owner = owner,
        rawTitle = ms.title,
        rawUrl = ms.origin.ifBlank { tabManager.runtimeStates.value[ms.tabId]?.url.orEmpty() },
        positionSeconds = positionSec,
        durationSeconds = durationSec,
        playbackRate = ms.playbackRate.toDouble(),
        isPlaying = ms.isPlaying,
        hasVideo = ms.hasVideo,
        videoWidth = ms.videoWidth,
        videoHeight = ms.videoHeight,
    ) ?: return null
    return if (ms.canSeek && ms.durationMs > 0L) base else base.copy(canSeek = false)
}

internal fun MainActivity.enterInAppPipWithBackdrop() {
    val prev = inAppPipPageSnapshot
    var entered = false
    val activate = {
        if (!entered) {
            entered = true
            inAppPipState.value = true
            inAppPipActive = true
        }
    }
    val fallback = Runnable { activate() }
    mainHandler.postDelayed(fallback, 180L)
    engine.captureVisiblePixels { bmp ->
        mainHandler.removeCallbacks(fallback)
        if (bmp != null && !bmp.isRecycled) {
            val copy = runCatching {
                bmp.copy(bmp.config ?: Bitmap.Config.ARGB_8888, false)
            }.getOrNull()
            if (!bmp.isRecycled) bmp.recycle()
            runOnUiThread {
                inAppPipPageSnapshot = copy
                if (prev != null && prev !== copy && !prev.isRecycled) {
                    mainHandler.postDelayed({ if (!prev.isRecycled) prev.recycle() }, 250L)
                }
                activate()
            }
        } else {
            runOnUiThread { activate() }
        }
    }
}

internal fun MainActivity.clearInAppPipState() {
    clearInAppPipRunnable?.let(mainHandler::removeCallbacks)
    clearInAppPipRunnable = null
    inAppPipState.value = false
    inAppPipActive = false
    val old = inAppPipPageSnapshot
    inAppPipPageSnapshot = null
    if (old != null && !old.isRecycled) {
        mainHandler.postDelayed({ if (!old.isRecycled) old.recycle() }, 250L)
    }
}

