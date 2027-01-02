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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID


// Extracted intent, SAF, download, and extension-routing helpers from MainActivity.

internal fun MainActivity.exportBookmarksTo(uri: Uri) {
    val pid = activeProfileIdNow()
    BgExecutors.io.execute {
        val result = runCatching {
            val bookmarks = placesDb.listBookmarksForProfile(pid)
            val html = BookmarksHtml.export(bookmarks)
            val stream = contentResolver.openOutputStream(uri, "wt")
                ?: throw java.io.IOException("Unable to open output stream")
            stream.use { it.write(html.toByteArray(Charsets.UTF_8)) }
            bookmarks.size
        }
        runOnUiThread {
            val count = result.getOrNull()
            val failed = count == null
            val msg = if (failed) {
                "Export failed: ${result.exceptionOrNull()?.message ?: "unable to write file"}"
            } else {
                "Exported $count bookmark${if (count == 1) "" else "s"}"
            }
            toastController.show(
                message = msg,
                kind = if (failed) com.etched.browser.coreui.overlays.GlassToastKind.ERROR else com.etched.browser.coreui.overlays.GlassToastKind.INFO,
                isError = failed,
            )
        }
    }
}

internal fun MainActivity.importBookmarksFrom(uri: Uri) {
    val pid = activeProfileIdNow()
    BgExecutors.io.execute {
        val result = runCatching {
            val stream = contentResolver.openInputStream(uri)
                ?: throw java.io.IOException("Unable to open input stream")
            val html = stream.use { BookmarksHtml.readBoundedUtf8(it) }
            val parsed = BookmarksHtml.parse(html)
            if (parsed.isEmpty()) {
                throw IllegalArgumentException("No valid bookmarks found in file")
            }
            val added = placesDb.importBookmarks(pid, parsed)
            val skipped = (parsed.size - added).coerceAtLeast(0)
            Triple(added, skipped, parsed.size)
        }
        runOnUiThread {
            placesViewModel.refreshForProfile(pid)
            val summary = result.getOrNull()
            val failed = summary == null
            val msg = if (failed) {
                result.exceptionOrNull()?.message ?: "Import failed"
            } else {
                val (added, skipped, total) = summary
                when {
                    added > 0 && skipped > 0 ->
                        "Imported $added bookmark${if (added == 1) "" else "s"} ($skipped already saved)"
                    added > 0 -> "Imported $added bookmark${if (added == 1) "" else "s"}"
                    else -> "All $total bookmarks already exist"
                }
            }
            toastController.show(
                message = msg,
                kind = if (failed) com.etched.browser.coreui.overlays.GlassToastKind.ERROR else com.etched.browser.coreui.overlays.GlassToastKind.INFO,
                isError = failed,
            )
        }
    }
}

internal fun MainActivity.launchLocalExtensionPicker(
    onComplete: (Result<com.etched.browser.engineapi.ExtensionInfo>) -> Unit,
) {
    if (!settingsStore.state.value.installExtensionsFromFileEnabled) {
        val msg = "Enable 'Install extensions from file' in Advanced settings first."
        toastController.show(
            message = msg,
            kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
            isError = true,
        )
        onComplete(Result.failure(IllegalStateException(msg)))
        return
    }
    pendingLocalExtensionCallback = onComplete
    pickLocalExtensionLauncher.launch(
        arrayOf(
            "application/x-xpinstall",
            "application/x-mozilla-xpinstall",
            "application/zip",
            "application/octet-stream",
            "*/*",
        ),
    )
}

internal fun MainActivity.handlePickedLocalExtensionUri(uri: Uri?) {
    val callback = pendingLocalExtensionCallback
    pendingLocalExtensionCallback = null
    if (uri == null) return

    if (!settingsStore.state.value.installExtensionsFromFileEnabled) {
        val msg = "Enable 'Install extensions from file' in Advanced settings first."
        toastController.show(
            message = msg,
            kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
            isError = true,
        )
        callback?.invoke(Result.failure(IllegalStateException(msg)))
        return
    }

    val stagingDir = java.io.File(cacheDir, "local_xpi_staging")
    val displayName = runCatching {
        contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }.getOrNull()

    BgExecutors.io.execute {
        com.etched.browser.browser.LocalExtensionPackageValidator.cleanupStagingDir(stagingDir)
        val validation = try {
            val stream = contentResolver.openInputStream(uri)
                ?: throw java.io.IOException("Unable to open selected file")
            stream.use {
                com.etched.browser.browser.LocalExtensionPackageValidator.stageAndValidate(
                    input = it,
                    stagingDir = stagingDir,
                    displayName = displayName,
                )
            }
        } catch (_: Throwable) {
            com.etched.browser.browser.LocalExtensionPackageValidator.cleanupStagingDir(stagingDir)
            com.etched.browser.browser.LocalExtensionValidationResult.Invalid(
                com.etched.browser.browser.LocalExtensionErrorCode.IO_ERROR,
                "Could not read the selected extension file.",
            )
        }
        runOnUiThread {
            if (isDestroyed || isFinishing) {
                com.etched.browser.browser.LocalExtensionPackageValidator.cleanupStagingDir(stagingDir)
                return@runOnUiThread
            }
            when (validation) {
                is com.etched.browser.browser.LocalExtensionValidationResult.Invalid -> {
                    toastController.show(
                        message = validation.message,
                        kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                        isError = true,
                    )
                    callback?.invoke(Result.failure(IllegalArgumentException(validation.message)))
                }
                is com.etched.browser.browser.LocalExtensionValidationResult.Valid -> {
                    val staged = validation.stagedFile
                    extensionsViewModel.installFromFile(
                        fileUri = staged.toURI().toString(),
                        expectedId = validation.declaredId,
                    ) { result ->
                        BgExecutors.io.execute {
                            com.etched.browser.browser.LocalExtensionPackageValidator.deleteQuietly(staged)
                        }
                        result.onFailure { err ->
                            val msg = err.message ?: "Could not install add-on"
                            toastController.show(
                                message = msg,
                                kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                                isError = true,
                            )
                        }
                        callback?.invoke(result)
                    }
                }
            }
        }
    }
}

@Volatile internal var securityPromptActive: Boolean = false


internal fun MainActivity.dispatchDebugSyncIntent(intent: Intent) {
    if (!BuildConfig.DEBUG) return
    if (SafeIntentAccess.getBooleanExtra(intent, "debug_zen_readonly_audit", false)) {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching {
                val report = appContainer.zenSyncManager.accountStore.withClient { client ->
                    com.etched.browser.syncmozilla.ZenSyncReadOnlyAudit.run(client = client)
                }
                java.io.File(filesDir, "zen-readonly-audit.json")
                    .writeText(report.toString(2), Charsets.UTF_8)
            }.onFailure { err ->
                java.io.File(filesDir, "zen-readonly-audit.json")
                    .writeText(
                        org.json.JSONObject()
                            .put("error", err::class.java.simpleName)
                            .toString(2),
                        Charsets.UTF_8,
                    )
            }
        }
    }
    if (!SafeIntentAccess.hasExtra(intent, "debug_sync_cmd") &&
        !SafeIntentAccess.hasExtra(intent, "debug_sync_ui")
    ) {
        return
    }
    runCatching {
        val cls = Class.forName("com.etched.browser.sync.SyncDebugHarness")
        val instance = cls.getField("INSTANCE").get(null)
        val method = cls.getMethod(
            "handleDebugIntent",
            Context::class.java,
            Intent::class.java,
            com.etched.browser.browser.sync.EtchedSyncManager::class.java,
            HistoryBookmarkDb::class.java,
            BrowserSettingsStore::class.java,
        )
        method.invoke(instance, applicationContext, intent, syncManager, placesDb, settingsStore)
    }
}


internal fun MainActivity.ensureDownloadManager(): DownloadManager {
    val manager = appContainer.ensureDownloadManager()
    attachDownloadCollectors(manager)
    return manager
}

internal fun MainActivity.attachDownloadCollectors(manager: DownloadManager) {
    if (downloadCollectorsStarted) return
    downloadCollectorsStarted = true
    mediaScope.launch {
        manager.downloads.collect { items ->
            downloadsViewModel.onManagerDownloadsUpdated(items)
        }
    }
    mediaScope.launch {
        manager.pendingConfirm.collect { downloadsViewModel.onPendingConfirmChanged(it) }
    }
    mediaScope.launch {
        manager.duplicatePrompt.collect { downloadsViewModel.onDuplicatePromptChanged(it) }
    }
}

internal fun MainActivity.isClosableBlankPopupTab(tabId: String): Boolean {
    if (!tabManager.isUncommittedPopupTab(tabId)) return false
    val tabs = tabManager.tabs.value
    if (tabs.size <= 1) return false
    val tab = tabs.firstOrNull { it.id == tabId } ?: return false
    if (tab.url != "about:blank" && tab.url != "about:empty") return false
    val rt = tabManager.runtimeStates.value[tabId]
    return rt == null || (!rt.canGoBack && !rt.canGoForward)
}

internal fun MainActivity.handleExternalDownloadRequest(request: ExternalDownloadRequest) {
    requestNotifPermissionOnce()
    val blankPopupTabId = request.tabId.takeIf {
        request.source in setOf(ExternalDownloadSource.HTTP_RESPONSE, ExternalDownloadSource.INLINE_DRAIN) &&
            isClosableBlankPopupTab(it)
    }
    if (blankPopupTabId != null) {
        val parentTabId = tabManager.popupParentTabId(blankPopupTabId).orEmpty()
        val effectiveTabId = if (request.isPrivate) parentTabId else ""
        val effectiveProfileId = tabManager.tabs.value.firstOrNull { it.id == blankPopupTabId }?.profileId
            ?: tabManager.tabs.value.firstOrNull { it.id == parentTabId }?.profileId
            ?: activeProfileIdNow()
        ensureDownloadManager().handleExternal(request.copy(tabId = effectiveTabId, profileId = effectiveProfileId))
        val capture = request.captureState
        if (capture == null || capture.isFinished) {
            if (isClosableBlankPopupTab(blankPopupTabId)) {
                tabManager.closeTransientPopupTab(blankPopupTabId)
            }
        } else {
            mediaScope.launch {
                withContext(Dispatchers.IO) { capture.awaitFinished() }
                if (!isDestroyed && isClosableBlankPopupTab(blankPopupTabId)) {
                    tabManager.closeTransientPopupTab(blankPopupTabId)
                }
            }
        }
        return
    }
    if (request.tabId.isBlank()) {
        val current = runCatching { tabManager.currentState() }.getOrNull()
        val currentProfileId = current?.tabId?.let { id ->
            tabManager.tabs.value.firstOrNull { it.id == id }?.profileId
        } ?: activeProfileIdNow()
        val withTab = request.copy(tabId = current?.tabId.orEmpty(), profileId = currentProfileId)
        ensureDownloadManager().handleExternal(withTab)
    } else {
        val tabProfileId = tabManager.tabs.value.firstOrNull { it.id == request.tabId }?.profileId
            ?: activeProfileIdNow()
        ensureDownloadManager().handleExternal(request.copy(profileId = tabProfileId))
    }
}

internal fun MainActivity.requestNotifPermissionOnce() {
    if (notifPermissionRequested) return
    notifPermissionRequested = true
    if (Build.VERSION.SDK_INT >= 33 &&
        androidx.core.content.ContextCompat.checkSelfPermission(
            this, Manifest.permission.POST_NOTIFICATIONS,
        ) != PackageManager.PERMISSION_GRANTED
    ) {
        runCatching { requestNotifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }
}

internal fun MainActivity.openDownloadItem(item: DownloadItem) {
    if (item.status != DownloadStatus.COMPLETE) return
    val uriStr = item.contentUri
    if (uriStr.isNullOrBlank()) {
        if (item.url.startsWith("https://", ignoreCase = true) || item.url.startsWith("http://", ignoreCase = true)) {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url)))
            }
        }
        return
    }
    val uri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return
    if (!uri.scheme.equals("content", ignoreCase = true)) return
    val resolvedMime = com.etched.browser.browser.download.DownloadFilenameResolver.mimeTypeForFilename(item.filename)
    val mime = if (!com.etched.browser.browser.download.DownloadFilenameResolver.hasExtension(item.filename)) {
        item.mimeType ?: contentResolver.getType(uri) ?: resolvedMime
    } else {
        resolvedMime
    }
    if (com.etched.browser.browser.download.DownloadFilenameResolver.isApkDownload(item.filename, mime)) {
        downloadsViewModel.requestApkOpen(item, uri.toString())
        return
    }
    launchDownloadOpenIntent(uri, mime)
}

internal fun MainActivity.shareDownloadItem(item: DownloadItem) {
    if (item.status != DownloadStatus.COMPLETE) return
    val uri = item.contentUri?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return
    if (!uri.scheme.equals("content", ignoreCase = true)) return
    val resolvedMime = com.etched.browser.browser.download.DownloadFilenameResolver.mimeTypeForFilename(item.filename)
    val mime = if (!com.etched.browser.browser.download.DownloadFilenameResolver.hasExtension(item.filename)) {
        item.mimeType ?: contentResolver.getType(uri) ?: resolvedMime
    } else {
        resolvedMime
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = android.content.ClipData.newUri(contentResolver, item.filename, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { startActivity(Intent.createChooser(send, "Share ${item.filename}")) }
}

internal fun MainActivity.launchDownloadOpenIntent(uri: Uri, mime: String) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mime)
        addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_ACTIVITY_NEW_TASK
        )
    }
    runCatching { startActivity(intent) }
}

internal fun MainActivity.navigateFromInput(
    rawInput: String,
    source: com.etched.browser.engineapi.InputSource = com.etched.browser.engineapi.InputSource.TYPED,
) {
    when (val outcome = tabManager.navigateCurrent(rawInput, source, engine.extensions.extensions.value)) {
        is TabManager.NavigationOutcome.Navigated -> Unit
        is TabManager.NavigationOutcome.ExternalIntent -> {
            shellNavigationViewModel.setPendingExternalUri(outcome.uri)
        }
        is TabManager.NavigationOutcome.Rejected -> {
            toastController.show(
                message = outcome.message,
                kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                isError = true,
            )
        }
    }
}

internal fun MainActivity.openExtensionOptions(extensionId: String, explicitUrl: String? = null): Boolean {
    val ext = engine.extensions.extensions.value.firstOrNull { it.id == extensionId }
    val isPrivate = tabManager.currentState()?.isPrivate == true
    if (ext == null) {
        val fallbackUrl = explicitUrl?.trim()
        if (!fallbackUrl.isNullOrBlank() && com.etched.browser.engineapi.UrlParser.isExtensionPage(fallbackUrl)) {
            if (isPrivate) {
                toastController.show(
                    message = "Extension isn't allowed in private tabs",
                    kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                    isError = true,
                )
                return false
            }
            tabManager.openDirectUrl(fallbackUrl, isPrivate = false, reuseBlankCurrent = true)
            return true
        }
        toastController.show(
            message = "Extension not found",
            kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
            isError = true,
        )
        return false
    }
    if (!ext.enabled) {
        toastController.show(
            message = "Enable ${ext.name} to open its options",
            kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
            isError = true,
        )
        return false
    }
    if (isPrivate && !ext.allowedInPrivate) {
        toastController.show(
            message = "${ext.name} isn't allowed in private tabs",
            kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
            isError = true,
        )
        return false
    }
    if (!ext.openOptionsPageInTab && explicitUrl.isNullOrBlank()) {
        engine.extensions.openOptions(extensionId)
        return true
    }
    val url = (explicitUrl?.takeIf { it.isNotBlank() } ?: ext.optionsPageUrl)?.trim()
    if (url.isNullOrBlank()) {
        toastController.show(
            message = "${ext.name} has no options page",
            kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
            isError = true,
        )
        return false
    }
    tabManager.openDirectUrl(url, isPrivate = isPrivate, reuseBlankCurrent = true)
    return true
}

internal fun MainActivity.launchExternalUri(rawUri: String) {
    try {
        val viewIntent = ExternalIntentSanitizer.parse(
            rawUri = rawUri,
            ownPackageName = packageName,
            addNewTask = false,
        ) ?: throw SecurityException("Blocked external intent")
        startActivity(viewIntent)
    } catch (_: Throwable) {
        toastController.show(
            message = "No app available to open this link",
            kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
            isError = true,
        )
    }
}

internal fun MainActivity.handleViewIntent(intent: Intent?) {
    val action = SafeIntentAccess.action(intent)
    if (profileLockController.state.value.isLocked(activeProfileIdNow())) {
        if (action == Intent.ACTION_VIEW ||
            action == Intent.ACTION_SEND ||
            action == "$packageName.ACTION_OPEN_SHARED" ||
            action == "$packageName.ACTION_QUICK_SEARCH" ||
            action == "$packageName.ACTION_NEW_PRIVATE_TAB"
        ) {
            pendingIntentWhenUnlocked = intent
            return
        }
    }
    if (action == "$packageName.ACTION_QUICK_SEARCH") {
        quickSearchTrigger++
        return
    }
    if (action == "$packageName.ACTION_NEW_PRIVATE_TAB") {
        tabManager.openNewTab(tabManager.defaultNewTabUrl(), isPrivate = true)
        quickSearchTrigger++
        return
    }
    if (action == "$packageName.ACTION_OPEN_SHARED") {
        val url = SafeIntentAccess.getStringExtra(intent, ShareActivity.EXTRA_SHARED_URL)?.trim().orEmpty()
        val priv = SafeIntentAccess.getBooleanExtra(intent, ShareActivity.EXTRA_SHARED_PRIVATE, false)
        if (url.isNotEmpty()) {
            tabManager.openNewTab(url, isPrivate = priv, source = com.etched.browser.engineapi.InputSource.SHARE_IN)
        }
        return
    }
    if (action == "$packageName.${com.etched.browser.browser.WebAppShortcuts.ACTION_LAUNCH_WEB_APP}") {
        val appId = SafeIntentAccess.getStringExtra(intent, com.etched.browser.browser.WebAppShortcuts.EXTRA_WEB_APP_ID)?.trim()
        if (!appId.isNullOrEmpty()) {
            launchWebAppById(appId)
        }
        return
    }
    if (updaterEffectiveEnabled &&
        action == com.etched.browser.browser.updater.UpdateNotifications.actionOpenUpdate(packageName)
    ) {
        settingsViewModel.onOpenUpdateSheet()
        return
    }
    // Security: external VIEW / SEND intents must never open internal moz-extension:// or file:// pages.
    when (action) {
        Intent.ACTION_VIEW -> {
            val raw = SafeIntentAccess.dataString(intent) ?: return
            when (
                val classified = com.etched.browser.engineapi.UrlParser.classify(
                    raw,
                    source = com.etched.browser.engineapi.InputSource.EXTERNAL_INTENT,
                )
            ) {
                is com.etched.browser.engineapi.UrlClassification.Url -> {
                    if (com.etched.browser.browser.ExternalLinkPreviewPolicy.shouldOpenInPreview(
                            settingEnabled = settingsStore.state.value.externalLinkPreviewEnabled,
                            intentAction = action,
                            classified = classified,
                        )
                    ) {
                        captureOverlayAndThumbnail()
                        shellNavigationViewModel.showLinkPeek(
                            com.etched.browser.engineapi.LinkPeekRequest(
                                url = classified.url,
                                isExternalPreview = true,
                            ),
                        )
                        engine.openLinkPeek(classified.url, isPrivate = true)
                    } else {
                        tabManager.openNewTab(
                            classified.url,
                            isPrivate = false,
                            source = com.etched.browser.engineapi.InputSource.EXTERNAL_INTENT,
                        )
                    }
                }
                is com.etched.browser.engineapi.UrlClassification.Search ->
                    tabManager.openNewTab(raw, isPrivate = false, source = com.etched.browser.engineapi.InputSource.EXTERNAL_INTENT)
                is com.etched.browser.engineapi.UrlClassification.ExternalIntent ->
                    shellNavigationViewModel.setPendingExternalUri(classified.uri)
                is com.etched.browser.engineapi.UrlClassification.Blocked,
                is com.etched.browser.engineapi.UrlClassification.UnknownScheme,
                -> toastController.show(
                    message = "Can't open this address",
                    kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                    isError = true,
                )
            }
        }
        Intent.ACTION_SEND -> {
            val shared = SafeIntentAccess.getStringExtra(intent, Intent.EXTRA_TEXT)
            val subject = SafeIntentAccess.getStringExtra(intent, Intent.EXTRA_SUBJECT)
            when (val parsed = com.etched.browser.browser.ShareIntentParser.parse(shared, subject)) {
                is com.etched.browser.browser.ParsedSharePayload.WebUrl ->
                    tabManager.openNewTab(parsed.url, isPrivate = false, source = com.etched.browser.engineapi.InputSource.SHARE_IN)
                is com.etched.browser.browser.ParsedSharePayload.SearchQuery ->
                    tabManager.openNewTab(parsed.query, isPrivate = false, source = com.etched.browser.engineapi.InputSource.SHARE_IN)
                com.etched.browser.browser.ParsedSharePayload.Unsupported -> toastController.show(
                    message = "Can't open this address",
                    kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                    isError = true,
                )
            }
        }
        Intent.ACTION_SEARCH, Intent.ACTION_WEB_SEARCH -> {
            val query = SafeIntentAccess.getStringExtra(intent, android.app.SearchManager.QUERY)?.trim()
                ?.takeIf { it.isNotEmpty() } ?: return
            when (
                val classified = com.etched.browser.engineapi.UrlParser.classify(
                    query,
                    source = com.etched.browser.engineapi.InputSource.EXTERNAL_INTENT,
                )
            ) {
                is com.etched.browser.engineapi.UrlClassification.Url ->
                    tabManager.openNewTab(classified.url, isPrivate = false, source = com.etched.browser.engineapi.InputSource.EXTERNAL_INTENT)
                is com.etched.browser.engineapi.UrlClassification.Search ->
                    tabManager.openNewTab(query, isPrivate = false, source = com.etched.browser.engineapi.InputSource.EXTERNAL_INTENT)
                is com.etched.browser.engineapi.UrlClassification.ExternalIntent ->
                    shellNavigationViewModel.setPendingExternalUri(classified.uri)
                is com.etched.browser.engineapi.UrlClassification.Blocked,
                is com.etched.browser.engineapi.UrlClassification.UnknownScheme,
                -> toastController.show(
                    message = "Can't open this address",
                    kind = com.etched.browser.coreui.overlays.GlassToastKind.ERROR,
                    isError = true,
                )
            }
        }
    }
}

