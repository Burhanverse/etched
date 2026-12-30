// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.net.Uri
import androidx.compose.runtime.Composable
import com.etched.browser.browser.BgExecutors
import kotlinx.coroutines.launch
import com.etched.browser.browser.SiteShortcutDomainPolicy
import com.etched.browser.browser.WebAppIconFetcher
import com.etched.browser.browser.WebAppManifestValidator
import com.etched.browser.browser.WebAppShortcuts
import com.etched.browser.browser.sync.SyncAmoPolicy
import com.etched.browser.browser.sync.SyncBackendKind
import com.etched.browser.browser.sync.SyncFolderInspectResult
import com.etched.browser.coreui.overlays.GlassToastKind
import com.etched.browser.coreui.screens.PendingHomeShortcut
import com.etched.browser.coreui.screens.ShellProfilesCallbacks
import com.etched.browser.coreui.screens.ShellSyncCallbacks
import com.etched.browser.coreui.screens.ShellWebAppsCallbacks
import com.etched.browser.coreui.screens.ShellZenSyncCallbacks
import com.etched.browser.coreui.screens.SyncWebDavTestUiResult
import com.etched.browser.coreui.screens.ZenIncomingTabUi
import com.etched.browser.coreui.screens.ZenPreviewBookmarkUi
import com.etched.browser.coreui.screens.ZenPreviewFolderUi
import com.etched.browser.coreui.screens.ZenPreviewSpaceUi
import com.etched.browser.coreui.screens.ZenPreviewSplitUi
import com.etched.browser.coreui.screens.ZenPreviewTabUi
import com.etched.browser.coreui.screens.ZenSendTabDeviceUi
import com.etched.browser.coreui.screens.ZenSyncUiState
import com.etched.browser.syncmozilla.BookmarkNode
import com.etched.browser.syncmozilla.BookmarkNodeKind
import com.etched.browser.syncmozilla.ZenSpaces
import com.etched.browser.syncmozilla.ZenSyncState
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.ProfileInfo
import com.etched.browser.engineapi.ValidatedWebAppManifest
import com.etched.browser.engineapi.WebAppDisplayMode
import com.etched.browser.engineapi.WebAppOrientation
import com.etched.browser.engineapi.WebAppRecord
import com.etched.browser.synconline.WebDavConfig
import com.etched.browser.synconline.WebDavSyncBackend
import com.etched.browser.synconline.WebDavTestResult
import com.etched.browser.synconline.WebDavUrlRules
import java.net.URI

/**
 * Sync, profile, and web-app action builders extracted from [MainBrowserRoute]
 * so the route composable stays focused on wiring ViewModel state to [EtchedBrowserShell].
 */
internal fun MainActivity.buildSyncCallbacks(
    pendingFolderInspect: SyncFolderInspectResult?,
    zenSyncState: ZenSyncUiState = ZenSyncUiState(),
    zenSyncCallbacks: ShellZenSyncCallbacks = ShellZenSyncCallbacks(),
    zenSignInOverlaySlot: (@Composable () -> Unit)? = null,
): ShellSyncCallbacks = ShellSyncCallbacks(
    onSetBackendKind = { kind ->
        syncViewModel.setBackendKind(kind)
    },
    onPickFolder = { syncFolderLauncher.launch(null) },
    onTestWebDav = { rawUrl, user, pass, cb ->
        mediaScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val normalized = WebDavUrlRules.normalizeBaseUrl(rawUrl)
            if (normalized == null) {
                runOnUiThread {
                    cb(
                        SyncWebDavTestUiResult(
                            ok = false,
                            message = "Enter a valid https:// WebDAV URL without embedded credentials or query parameters.",
                        ),
                    )
                }
                return@launch
            }
            val cfg = WebDavConfig(normalized, user.trim(), pass)
            val res = try {
                WebDavSyncBackend(cfg).use { it.testConnection() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                WebDavTestResult(
                    ok = false,
                    message = e.message ?: "Could not connect to WebDAV server.",
                )
            }
            if (res.ok) {
                pendingWebDavConfig = cfg
            }
            runOnUiThread {
                cb(
                    SyncWebDavTestUiResult(
                        ok = res.ok,
                        hasExistingVault = res.hasExistingVault,
                        message = res.message,
                    ),
                )
            }
        }
    },
    onCompleteWebDavSetup = { pass, cb ->
        val cfg = pendingWebDavConfig
        if (cfg == null) {
            cb("Test your WebDAV connection first.")
        } else {
            syncManager.completeOnlineSetup(pass) { res ->
                runOnUiThread {
                    if (res.isSuccess) {
                        val linked = syncManager.uiState.value.backendState(SyncBackendKind.WEBDAV).enabled
                        if (linked) {
                            webDavCredentialStore.save(cfg)
                            pendingWebDavConfig = null
                        }
                        cb(null)
                    } else {
                        cb(res.exceptionOrNull()?.message ?: "WebDAV setup failed.")
                    }
                }
            }
        }
    },
    onAttachWebDav = { cb ->
        val cfg = pendingWebDavConfig
        if (cfg == null) {
            cb("Test your WebDAV connection first.")
        } else {
            syncManager.attachAdditionalBackend(SyncBackendKind.WEBDAV) { res ->
                runOnUiThread {
                    if (res.isSuccess) {
                        val openedPrompt = res.getOrDefault(false)
                        if (!openedPrompt) {
                            webDavCredentialStore.save(cfg)
                            pendingWebDavConfig = null
                        }
                        cb(null)
                    } else {
                        cb(res.exceptionOrNull()?.message ?: "Could not link WebDAV.")
                    }
                }
            }
        }
    },
    onCompleteSetup = { pass, cb ->
        val uri = syncViewModel.pendingFolder.value.uriString?.let(Uri::parse)
        if (uri == null) {
            cb("Pick a sync folder first.")
        } else {
            syncManager.completeSetup(uri, pass) { res ->
                runOnUiThread {
                    if (res.isSuccess) {
                        syncViewModel.clearPendingFolder()
                        cb(null)
                    } else {
                        cb(res.exceptionOrNull()?.message ?: "Setup failed.")
                    }
                }
            }
        }
    },
    onAttachFolder = { cb ->
        val uri = syncViewModel.pendingFolder.value.uriString?.let(Uri::parse)
        if (uri == null) {
            cb("Pick a sync folder first.")
        } else {
            syncManager.attachAdditionalBackend(
                SyncBackendKind.FOLDER,
                treeUri = uri,
            ) { res ->
                runOnUiThread {
                    if (res.isSuccess) {
                        val openedPrompt = res.getOrDefault(false)
                        if (!openedPrompt) {
                            syncViewModel.clearPendingFolder()
                        }
                        cb(null)
                    } else {
                        cb(res.exceptionOrNull()?.message ?: "Could not link folder.")
                    }
                }
            }
        }
    },
    onUnlockPassphrase = { pass, cb ->
        syncViewModel.unlockWithPassphrase(pass) { res ->
            runOnUiThread { cb(res.exceptionOrNull()?.message) }
        }
    },
    onUnlockDifferentVault = { pass, cb ->
        syncViewModel.unlockDifferentVault(pass) { res ->
            runOnUiThread { cb(res.exceptionOrNull()?.message) }
        }
    },
    onConfirmMergeDifferentVault = { cb ->
        syncViewModel.confirmMergeDifferentVault { res ->
            runOnUiThread {
                if (res.isSuccess) {
                    syncViewModel.clearPendingFolder()
                    pendingWebDavConfig = null
                }
                cb(res.exceptionOrNull()?.message)
            }
        }
    },
    onCancelDifferentVault = {
        pendingWebDavConfig = null
        syncViewModel.cancelDifferentVault()
    },
    onConfirmRestoreDevice = { selectedId, cb ->
        syncManager.confirmRestoreDevice(selectedId) { res ->
            runOnUiThread {
                if (res.isSuccess) {
                    pendingWebDavConfig?.let { cfg ->
                        if (syncViewModel.uiState.value.backendState(SyncBackendKind.WEBDAV).enabled) {
                            webDavCredentialStore.save(cfg)
                            pendingWebDavConfig = null
                        }
                    }
                    syncViewModel.clearPendingFolder()
                }
                cb(res.exceptionOrNull()?.message)
            }
        }
    },
    onCancelRestoreJoin = {
        pendingWebDavConfig = null
        syncViewModel.cancelRestoreJoin()
    },
    onPreviewFolderRestore = { pass, cb ->
        val uri = syncViewModel.pendingFolder.value.uriString?.let(Uri::parse)
        if (uri == null) {
            cb("Pick a sync folder first.")
        } else {
            syncManager.previewExistingVaultForRestore(
                kind = SyncBackendKind.FOLDER,
                treeUri = uri,
                passphrase = pass,
            ) { res ->
                runOnUiThread { cb(res.exceptionOrNull()?.message) }
            }
        }
    },
    onPreviewWebDavRestore = { pass, cb ->
        val cfg = pendingWebDavConfig
        if (cfg == null) {
            cb("Test your WebDAV connection first.")
        } else {
            syncManager.previewExistingVaultForRestore(
                kind = SyncBackendKind.WEBDAV,
                treeUri = null,
                passphrase = pass,
            ) { res ->
                runOnUiThread { cb(res.exceptionOrNull()?.message) }
            }
        }
    },
    onInstallRestoredExtensions = { list ->
        syncManager.clearExtensionRestorePrompt()
        val validUrls = list.mapNotNull {
            SyncAmoPolicy.deriveAmoInstallUrl(it.amoListingUrl)
        }
        if (validUrls.isNotEmpty()) {
            fun installNext(idx: Int) {
                if (idx >= validUrls.size) return
                engine.extensions.installFromUrl(validUrls[idx]) {
                    runOnUiThread { installNext(idx + 1) }
                }
            }
            installNext(0)
        }
    },
    onDismissExtensionRestore = { syncManager.clearExtensionRestorePrompt() },
    onPinRestoredShortcut = { wa ->
        val rec = wa.toRecord()
        val canvasPx = WebAppShortcuts.launcherCanvasSizePx(applicationContext)
        com.etched.browser.browser.BgExecutors.io.execute {
            val icon = WebAppIconFetcher.loadSavedIcon(
                WebAppIconFetcher.iconFile(filesDir, rec.id).absolutePath,
            ) ?: WebAppShortcuts.createAdaptiveIcon(
                raw = null,
                label = rec.shortName.ifBlank { rec.name },
                backgroundColorArgb = rec.backgroundColorArgb ?: rec.themeColorArgb,
                isMaskable = false,
                canvasSizePx = canvasPx,
            )
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                val ok = WebAppShortcuts.pinWebAppShortcut(
                    context = applicationContext,
                    app = rec,
                    iconBitmap = icon,
                    trampolineActivityClass = MainActivity::class.java,
                )
                toastController.show(
                    if (ok) "Confirm pin for ${rec.name}" else "Could not request shortcut pin",
                    kind = GlassToastKind.INFO,
                )
            }
        }
    },
    onDismissShortcutRestore = { syncManager.clearShortcutRestorePrompt() },
    onClearRestoreSummary = { syncManager.clearRestoreSummary() },
    onClearNotice = { syncManager.clearNoticeMessage() },
    onRemoveDevice = { devId, cb ->
        syncViewModel.removeDevice(devId) { res ->
            runOnUiThread { cb(res.exceptionOrNull()?.message) }
        }
    },
    onDisconnectBackend = { kind, deleteRemote, cb ->
        syncViewModel.disconnectBackend(kind, deleteRemote) { res ->
            runOnUiThread {
                if (kind != SyncBackendKind.FOLDER) {
                    pendingWebDavConfig = null
                }
                appContainer.refreshZenConflictFlagsIfLoaded()
                cb(res.exceptionOrNull()?.message)
            }
        }
    },
    onChangePassphrase = { oldP, newP, cb ->
        syncViewModel.changePassphrase(oldP, newP) { res ->
            runOnUiThread { cb(res.exceptionOrNull()?.message) }
        }
    },
    onSyncNow = { syncViewModel.syncNow() },
    onSetToggle = { k, v ->
        syncViewModel.setToggle(k, v)
        appContainer.refreshZenConflictFlagsIfLoaded()
    },
    onSetDeviceName = { name -> syncViewModel.setDeviceName(name) },
    onSendTabToDevice = { devId ->
        val st = tabManager.currentState()
        val isDefaultProfile = settingsStore.state.value.activeProfileId == DEFAULT_PROFILE_ID
        if (!isDefaultProfile) {
            toastController.show(
                "Send to device is available only in the Default profile",
                kind = GlassToastKind.INFO,
            )
        } else if (st != null && !st.isPrivate) {
            syncViewModel.sendTabToDevice(devId, st.url, st.title)
            toastController.show("Sent to device", kind = GlassToastKind.INFO)
        }
    },
    onConsumeIncomingTab = { id -> syncViewModel.consumeIncomingTab(id) },
    onDismissIncomingTab = { id -> syncViewModel.dismissIncomingTab(id) },
    onTurnOff = { deleteRemote, cb ->
        syncViewModel.turnOff(deleteRemote) { res ->
            runOnUiThread {
                appContainer.refreshZenConflictFlagsIfLoaded()
                cb(res.exceptionOrNull()?.message)
            }
        }
    },
    onBackupNow = { cb ->
        syncViewModel.backupNow { res ->
            runOnUiThread { cb(res.exceptionOrNull()?.message) }
        }
    },
    onBackupBackendNow = { kind, cb ->
        syncViewModel.backupBackendNow(kind) { res ->
            runOnUiThread { cb(res.exceptionOrNull()?.message) }
        }
    },
    onRefreshBackups = { syncViewModel.refreshAvailableBackups() },
    onSetBackupSchedule = { schedule -> syncViewModel.setBackupSchedule(schedule) },
    onSetKeepLastN = { count -> syncViewModel.setKeepLastN(count) },
    onInspectBackupsForRestore = { kind, passphrase, cb ->
        val uri = if (kind == SyncBackendKind.FOLDER) {
            syncViewModel.pendingFolder.value.uriString?.let(Uri::parse)
        } else {
            null
        }
        syncManager.inspectBackupsForRestore(kind, uri, passphrase) { res ->
            runOnUiThread { cb(res) }
        }
    },
    onValidateBackupForPreview = { item, cb ->
        syncViewModel.validateBackupForPreview(item) { res ->
            runOnUiThread { cb(res.exceptionOrNull()?.message) }
        }
    },
    onConfirmApplyValidatedRestore = { mode, linkDestination, cb ->
        syncViewModel.confirmApplyValidatedRestore(mode, linkDestination) { res ->
            runOnUiThread {
                if (res.isSuccess && linkDestination) {
                    pendingWebDavConfig?.let { cfg ->
                        if (syncViewModel.uiState.value.backendState(SyncBackendKind.WEBDAV).enabled) {
                            webDavCredentialStore.save(cfg)
                            pendingWebDavConfig = null
                        }
                    }
                    syncViewModel.clearPendingFolder()
                }
                cb(res.exceptionOrNull()?.message)
            }
        }
    },
    onCancelValidatedRestore = {
        pendingWebDavConfig = null
        syncViewModel.cancelValidatedRestore()
    },
    pendingFolderInspect = pendingFolderInspect,
    onClearPendingFolder = { syncViewModel.clearPendingFolder() },
    zenSyncState = zenSyncState,
    zenSyncCallbacks = zenSyncCallbacks,
    zenSignInOverlaySlot = zenSignInOverlaySlot,
)

internal fun ZenSyncState.toZenSyncUiState(
    currentTabUrl: String?,
    currentTabTitle: String,
    currentTabIsPrivate: Boolean,
): ZenSyncUiState = ZenSyncUiState(
    signedIn = signedIn,
    email = email,
    syncing = syncing,
    lastSyncMs = lastSyncMs,
    lastBackupMs = lastBackupMs,
    writesEnabled = writesEnabled,
    writesPausedAfterRestore = writesPausedAfterRestore,
    syncBookmarks = syncBookmarks,
    autoSync = autoSync,
    webDavBookmarkConflict = webDavBookmarkConflict,
    webDavTabConflict = webDavTabConflict,
    spaces = snapshot?.let { snap ->
        snap.spaces.map { sp ->
            ZenPreviewSpaceUi(
                id = sp.id,
                name = sp.name,
                colorHex = sp.themeColors.firstOrNull(),
                essentials = snap.essentialsFor(sp).map { it.toZenPreviewTabUi(pinned = true) },
                pinnedTabs = sp.pinned.filterIsInstance<ZenSpaces.ZenItem.Tab>().map { it.tab.toZenPreviewTabUi(pinned = true) },
                normalTabs = sp.tabs.filterIsInstance<ZenSpaces.ZenItem.Tab>().map { it.tab.toZenPreviewTabUi(pinned = false) },
                folders = (sp.pinned + sp.tabs).filterIsInstance<ZenSpaces.ZenItem.Folder>().map { it.folder.toZenPreviewFolderUi() },
                splits = (sp.pinned + sp.tabs).filterIsInstance<ZenSpaces.ZenItem.Split>().map { splitItem ->
                    ZenPreviewSplitUi(
                        id = splitItem.split.id,
                        gridType = splitItem.split.gridType,
                        tabs = splitItem.split.tabs.map { it.toZenPreviewTabUi(pinned = false) },
                    )
                },
            )
        }
    }.orEmpty(),
    bookmarks = bookmarkTree.map { it.toZenPreviewBookmarkUi() },
    bookmarksWritable = bookmarksWritable,
    sendTabDevices = sendTabDevices.map { ZenSendTabDeviceUi(id = it.id, name = it.name, type = it.type) },
    incomingTabs = incomingTabs.map {
        ZenIncomingTabUi(index = it.index, url = it.url, title = it.title.orEmpty(), fromDeviceName = it.fromDeviceName)
    },
    currentTabUrl = currentTabUrl,
    currentTabTitle = currentTabTitle,
    currentTabIsPrivate = currentTabIsPrivate,
    statusMessage = statusMessage,
    errorMessage = errorMessage,
    sessionExpiredNotice = sessionExpiredNotice,
)

private fun ZenSpaces.ZenTab.toZenPreviewTabUi(pinned: Boolean): ZenPreviewTabUi = ZenPreviewTabUi(
    id = id,
    url = url,
    title = displayTitle,
    pinned = pinned,
)

private fun ZenSpaces.ZenFolder.toZenPreviewFolderUi(): ZenPreviewFolderUi = ZenPreviewFolderUi(
    id = id,
    name = name,
    tabs = tabs.map { it.toZenPreviewTabUi(pinned = true) },
    subfolders = subfolders.orEmpty().map { it.toZenPreviewFolderUi() },
    liveType = live?.type,
    liveSourceUrl = live?.sourceURL,
)

private fun BookmarkNode.toZenPreviewBookmarkUi(): ZenPreviewBookmarkUi = ZenPreviewBookmarkUi(
    id = id,
    title = title,
    url = url,
    isFolder = kind == BookmarkNodeKind.FOLDER,
    isSeparator = kind == BookmarkNodeKind.SEPARATOR,
    isSynthetic = isSynthetic,
    children = children.map { it.toZenPreviewBookmarkUi() },
)

internal fun MainActivity.buildZenSyncCallbacks(
    onOpenSignIn: () -> Unit,
): ShellZenSyncCallbacks = ShellZenSyncCallbacks(
    onOpenSignIn = onOpenSignIn,
    onSignOut = { appContainer.zenSyncManager.signOut() },
    onSyncNow = { appContainer.zenSyncManager.syncNow(manual = true) },
    onImportIntoEtched = { appContainer.zenSyncManager.applySnapshotToEtched() },
    onSetWritesEnabled = { enabled -> appContainer.zenSyncManager.setWritesEnabled(enabled) },
    onAcknowledgeWritesPaused = { appContainer.zenSyncManager.acknowledgeWritesPausedKeepReadOnly() },
    onSetSyncBookmarks = { enabled -> appContainer.zenSyncManager.setSyncBookmarks(enabled) },
    onSetAutoSync = { enabled -> appContainer.zenSyncManager.setAutoSync(enabled) },
    onAddCurrentTabToSpace = { spaceId ->
        val st = tabManager.currentState()
        if (st != null) {
            appContainer.zenSyncManager.addTabToSpace(st.url, st.title, spaceId, isPrivate = st.isPrivate)
        }
    },
    onDeleteSyncedTab = { tabId -> appContainer.zenSyncManager.deleteSyncedTab(tabId) },
    onAddCurrentBookmark = {
        val st = tabManager.currentState()
        if (st != null) {
            appContainer.zenSyncManager.addSyncedBookmark(st.url, st.title, isPrivate = st.isPrivate)
        }
    },
    onDeleteSyncedBookmark = { id, url -> appContainer.zenSyncManager.deleteSyncedBookmark(id, url) },
    onSendCurrentTab = { deviceId ->
        val st = tabManager.currentState()
        appContainer.zenSyncManager.sendCurrentTab(
            deviceId = deviceId,
            url = st?.url,
            title = st?.title.orEmpty(),
            isPrivate = st?.isPrivate ?: false,
        )
    },
    onOpenIncomingTab = { index ->
        appContainer.zenSyncManager.consumeIncomingTab(index)?.let { tab ->
            val safeUrl = com.etched.browser.engineapi.ExternalSyncUrlPolicy.sanitizeHttpUrl(tab.url)
            if (safeUrl != null) {
                tabManager.openNewTab(
                    url = safeUrl,
                    isPrivate = false,
                    source = com.etched.browser.engineapi.InputSource.EXTERNAL_INTENT,
                )
            }
        }
    },
    onDismissIncomingTab = { index -> appContainer.zenSyncManager.dismissIncomingTab(index) },
    onOpenSplitTabs = { url1, url2 -> openSplitUrls(url1, url2) },
    onClearMessages = { appContainer.zenSyncManagerOrNull?.clearMessages() },
)

internal fun MainActivity.buildProfilesCallbacks(): ShellProfilesCallbacks = ShellProfilesCallbacks(
    onSwitchProfile = { profileId -> switchActiveProfile(profileId) },
    onCreateProfile = { name, colorIdx, icon, emoji ->
        profilesViewModel.onCreateProfile(name, colorIdx, icon, emoji)
    },
    onRenameProfile = { profileId, name, colorIdx, icon, emoji ->
        profilesViewModel.onRenameProfile(profileId, name, colorIdx, icon, emoji)
    },
    onDeleteProfile = { profileId ->
        if (profileId == DEFAULT_PROFILE_ID) return@ShellProfilesCallbacks
        val targetCtx = profilesViewModel.getActiveProfileContextId(profileId)
        tabManager.purgeProfileTabs(profileId)
        engine.storage.clearForContext(targetCtx)
        engine.sitePermissions.clearContext(targetCtx)
        shieldViewModel.updateFilterConfig { it.withoutProfileAllowlist(profileId) }
        appLinkPreferenceStore.clearForProfile(profileId)
        spacesStore.deleteForProfile(profileId)
        BgExecutors.io.execute {
            val removedApps = placesDb.listWebAppsForProfile(profileId)
            removedApps.forEach { WebAppIconFetcher.deleteIcon(filesDir, it.id) }
            WebAppShortcuts.disableWebAppShortcuts(
                applicationContext,
                removedApps.map { it.id },
            )
            placesDb.deleteProfileData(profileId)
            val all = placesDb.listProfiles()
            val remainingApps = placesDb.listAllWebApps()
            runOnUiThread {
                profilesViewModel.onProfilesUpdated(all)
                webAppsViewModel.onWebAppsUpdated(remainingApps)
                webAppIconsState = webAppIconsState.filterKeys { k -> removedApps.none { it.id == k } }
                if (settingsStore.state.value.activeProfileId == profileId) {
                    switchActiveProfile(DEFAULT_PROFILE_ID)
                }
                toastController.show("Profile deleted", kind = GlassToastKind.INFO)
            }
        }
    },
    onSetSingleProfileMode = { enabled ->
        profilesViewModel.onSetSingleProfileMode(enabled)
    },
)

internal fun MainActivity.buildWebAppsCallbacks(
    profiles: List<ProfileInfo>,
    webAppManifestsMap: Map<String, ValidatedWebAppManifest>,
): ShellWebAppsCallbacks = ShellWebAppsCallbacks(
    onRequestAddToHome = {
        val st = tabManager.currentState() ?: return@ShellWebAppsCallbacks
        if (st.isPrivate || !st.url.startsWith("http", ignoreCase = true)) return@ShellWebAppsCallbacks
        val activeProfile = profiles.firstOrNull { it.id == activeProfileIdNow() }
            ?: profiles.first()
        val tabManifest = webAppManifestsMap[st.tabId]?.takeIf { it.isInstallable }
        val targetStartUrl = tabManifest?.startUrl ?: st.url
        val origin = tabManifest?.origin ?: runCatching {
            WebAppManifestValidator.originOf(URI(st.url))
        }.getOrNull().orEmpty()
        val existing = webAppsViewModel.state.value.installedApps.firstOrNull {
            it.profileId == activeProfile.id && (it.startUrl == targetStartUrl || it.startUrl == st.url)
        } ?: if (tabManifest != null) {
            webAppsViewModel.state.value.installedApps.firstOrNull {
                it.profileId == activeProfile.id &&
                    !it.isSiteShortcut &&
                    WebAppManifestValidator.isInScope(st.url, it)
            }
        } else {
            null
        }
        val defaultDomain = SiteShortcutDomainPolicy.defaultDomainFor(targetStartUrl)
        val initialName = (existing?.name
            ?: tabManifest?.shortName?.ifBlank { tabManifest.name }
            ?: st.title.ifBlank { defaultDomain })
            .ifBlank { "Shortcut" }
            .take(64)
        val pageCandidates = tabManager.pageIconCandidates(st.tabId)
        val ua = engine.currentUserAgent().orEmpty()
        val canvasPx = WebAppShortcuts.launcherCanvasSizePx(applicationContext)
        BgExecutors.io.execute {
            val requireHttps = targetStartUrl.startsWith("https://", ignoreCase = true)
            val discovered = if (pageCandidates.isEmpty() && tabManifest == null) {
                WebAppIconFetcher.discoverIconsFromPage(targetStartUrl, requireHttps, ua)
            } else {
                null
            }
            val fetched = WebAppIconFetcher.fetchBestIcon(
                candidates = tabManifest?.icons ?: discovered?.manifestIcons.orEmpty(),
                requireHttps = requireHttps,
                userAgent = ua,
                pageCandidates = pageCandidates.ifEmpty { discovered?.pageCandidates.orEmpty() },
                pageUrl = st.url,
            )
            val rawBmp = fetched?.first
            val maskable = fetched?.second ?: false
            val bgArgb = existing?.backgroundColorArgb
                ?: tabManifest?.backgroundColorArgb
                ?: tabManifest?.themeColorArgb
                ?: discovered?.backgroundColorArgb
            val preview = WebAppShortcuts.createAdaptiveIcon(
                raw = rawBmp,
                label = initialName,
                backgroundColorArgb = bgArgb,
                isMaskable = maskable,
                canvasSizePx = canvasPx,
            )
            runOnUiThread {
                pendingHomeShortcutRawIcon = rawBmp
                pendingHomeShortcutIconMaskable = maskable
                pendingHomeShortcutState = PendingHomeShortcut(
                    existingId = existing?.id,
                    existingIsSiteShortcut = existing?.isSiteShortcut ?: false,
                    existingScope = existing?.scope,
                    isFromSettings = false,
                    startUrl = existing?.startUrl ?: targetStartUrl,
                    origin = existing?.origin ?: origin,
                    manifest = tabManifest,
                    initialName = initialName,
                    initialOpenAsApp = existing != null || tabManifest != null,
                    initialDomains = existing?.allowedDomains?.joinToString(", ")?.ifBlank { defaultDomain } ?: defaultDomain,
                    initialAllowSubdomains = existing?.allowSubdomains ?: true,
                    initialProfileId = existing?.profileId ?: activeProfile.id,
                    availableProfiles = profiles,
                    previewIcon = preview,
                    themeColorArgb = existing?.themeColorArgb ?: tabManifest?.themeColorArgb ?: discovered?.themeColorArgb,
                    backgroundColorArgb = bgArgb,
                )
            }
        }
    },
    onConfirmAddToHome = { customName, openAsApp, profileId, rawDomains, allowSubdomains ->
        val pending = pendingHomeShortcutState ?: return@ShellWebAppsCallbacks
        val rawIcon = pendingHomeShortcutRawIcon
        val isMaskable = pendingHomeShortcutIconMaskable
        pendingHomeShortcutState = null
        pendingHomeShortcutRawIcon = null
        pendingHomeShortcutIconMaskable = false
        val cleanName = customName.trim().ifBlank { pending.initialName }.take(64)
        val canvasPx = WebAppShortcuts.launcherCanvasSizePx(applicationContext)
        val adaptive = WebAppShortcuts.createAdaptiveIcon(
            raw = rawIcon,
            label = cleanName,
            backgroundColorArgb = pending.backgroundColorArgb ?: pending.themeColorArgb,
            isMaskable = isMaskable,
            canvasSizePx = canvasPx,
        )
        val finalIcon = if (rawIcon != null) adaptive else (pending.previewIcon ?: adaptive)
        rawIcon?.recycle()

        if (!openAsApp) {
            val outcome = WebAppShortcuts.pinOrUpdateBrowserShortcut(
                context = applicationContext,
                title = cleanName,
                url = pending.startUrl,
                iconBitmap = finalIcon,
                mainActivityClass = MainActivity::class.java,
            )
            toastController.show(
                when (outcome) {
                    WebAppShortcuts.ShortcutOutcome.UPDATED -> "Updated $cleanName"
                    WebAppShortcuts.ShortcutOutcome.PIN_REQUESTED -> "Added $cleanName to Home screen"
                    WebAppShortcuts.ShortcutOutcome.FAILED -> "Could not add shortcut"
                },
                kind = GlassToastKind.INFO,
            )
            return@ShellWebAppsCallbacks
        }

        val chosenProfileId = profiles.firstOrNull { it.id == profileId }?.id
            ?: pending.initialProfileId
        val manifest = pending.manifest
        val useSiteShortcut = if (pending.existingId != null) {
            pending.existingIsSiteShortcut
        } else {
            manifest == null
        }
        val parsedDomains = if (useSiteShortcut) {
            SiteShortcutDomainPolicy.parseAllowedDomainsInput(rawDomains)
                .ifEmpty {
                    listOfNotNull(
                        SiteShortcutDomainPolicy.defaultDomainFor(pending.startUrl)
                            .ifBlank { null },
                    )
                }
        } else {
            emptyList()
        }
        BgExecutors.io.execute {
            val existingRecord = pending.existingId?.let { placesDb.getWebAppById(it) }
                ?: placesDb.findWebAppByStartUrl(chosenProfileId, pending.startUrl)
            val origin = existingRecord?.origin?.ifBlank { pending.origin }
                ?: pending.origin.ifBlank {
                    runCatching {
                        WebAppManifestValidator.originOf(URI(pending.startUrl))
                    }.getOrNull().orEmpty()
                }
            if (origin.isBlank()) return@execute
            val appId = existingRecord?.id
                ?: ((if (useSiteShortcut) "sc_" else "") +
                    WebAppManifestValidator.appIdFor(chosenProfileId, pending.startUrl))
            val savedPath = WebAppIconFetcher.saveIconPng(filesDir, appId, finalIcon)
                ?: existingRecord?.iconPath.orEmpty()
            val record = WebAppRecord(
                id = appId,
                profileId = chosenProfileId,
                name = cleanName,
                shortName = cleanName.take(24),
                startUrl = existingRecord?.startUrl ?: pending.startUrl,
                scope = existingRecord?.scope ?: pending.existingScope ?: manifest?.scope ?: "$origin/",
                origin = origin,
                display = existingRecord?.display ?: manifest?.display ?: WebAppDisplayMode.STANDALONE,
                orientation = existingRecord?.orientation ?: manifest?.orientation ?: WebAppOrientation.ANY,
                themeColorArgb = pending.themeColorArgb ?: existingRecord?.themeColorArgb,
                backgroundColorArgb = pending.backgroundColorArgb ?: existingRecord?.backgroundColorArgb,
                iconPath = savedPath,
                createdAtMs = existingRecord?.createdAtMs ?: System.currentTimeMillis(),
                lastLaunchedAtMs = existingRecord?.lastLaunchedAtMs ?: 0L,
                isSiteShortcut = existingRecord?.isSiteShortcut ?: useSiteShortcut,
                allowedDomains = if (useSiteShortcut) parsedDomains else existingRecord?.allowedDomains.orEmpty(),
                allowSubdomains = if (useSiteShortcut) allowSubdomains else (existingRecord?.allowSubdomains ?: true),
            )
            placesDb.insertWebApp(record)
            val outcome = WebAppShortcuts.pinOrUpdateWebAppShortcut(
                context = applicationContext,
                app = record,
                iconBitmap = finalIcon,
                trampolineActivityClass = MainActivity::class.java,
            )
            val allApps = placesDb.listAllWebApps()
            runOnUiThread {
                webAppsViewModel.onWebAppsUpdated(allApps)
                webAppIconsState = webAppIconsState + (appId to finalIcon)
                val msg = when {
                    existingRecord != null -> "Updated ${record.name}"
                    outcome == WebAppShortcuts.ShortcutOutcome.UPDATED -> "Updated ${record.name}"
                    outcome == WebAppShortcuts.ShortcutOutcome.PIN_REQUESTED -> "Added ${record.name}"
                    else -> "Saved ${record.name} in Web apps"
                }
                toastController.show(msg, kind = GlassToastKind.INFO)
            }
        }
    },
    onDismissAddToHome = {
        pendingHomeShortcutState = null
        pendingHomeShortcutRawIcon?.recycle()
        pendingHomeShortcutRawIcon = null
        pendingHomeShortcutIconMaskable = false
    },
    onEditWebApp = { appId ->
        val app = webAppsViewModel.state.value.installedApps.firstOrNull { it.id == appId } ?: return@ShellWebAppsCallbacks
        val defaultDomain = SiteShortcutDomainPolicy.defaultDomainFor(app.startUrl)
        pendingHomeShortcutRawIcon = null
        pendingHomeShortcutIconMaskable = false
        pendingHomeShortcutState = PendingHomeShortcut(
            existingId = app.id,
            existingIsSiteShortcut = app.isSiteShortcut,
            existingScope = app.scope,
            isFromSettings = true,
            startUrl = app.startUrl,
            origin = app.origin,
            manifest = null,
            initialName = app.name,
            initialOpenAsApp = true,
            initialDomains = app.allowedDomains.joinToString(", ").ifBlank { defaultDomain },
            initialAllowSubdomains = app.allowSubdomains,
            initialProfileId = app.profileId,
            availableProfiles = profiles,
            previewIcon = webAppIconsState[app.id],
            themeColorArgb = app.themeColorArgb,
            backgroundColorArgb = app.backgroundColorArgb,
        )
    },
    onPinAppShortcut = { appId ->
        val app = webAppsViewModel.state.value.installedApps.firstOrNull { it.id == appId } ?: return@ShellWebAppsCallbacks
        val canvasPx = WebAppShortcuts.launcherCanvasSizePx(applicationContext)
        val icon = webAppIconsState[app.id] ?: WebAppShortcuts.createAdaptiveIcon(
            raw = null,
            label = app.shortName.ifBlank { app.name },
            backgroundColorArgb = app.backgroundColorArgb ?: app.themeColorArgb,
            isMaskable = false,
            canvasSizePx = canvasPx,
        )
        val outcome = WebAppShortcuts.pinOrUpdateWebAppShortcut(
            context = applicationContext,
            app = app,
            iconBitmap = icon,
            trampolineActivityClass = MainActivity::class.java,
        )
        toastController.show(
            when (outcome) {
                WebAppShortcuts.ShortcutOutcome.UPDATED -> "Updated ${app.name}"
                WebAppShortcuts.ShortcutOutcome.PIN_REQUESTED -> "Confirm pin for ${app.name}"
                WebAppShortcuts.ShortcutOutcome.FAILED -> "Could not pin shortcut"
            },
            kind = GlassToastKind.INFO,
        )
    },
    onLaunchApp = { appId -> launchWebAppById(appId) },
    onUninstallApp = { appId ->
        BgExecutors.io.execute {
            placesDb.deleteWebApp(appId)
            WebAppIconFetcher.deleteIcon(filesDir, appId)
            WebAppShortcuts.disableWebAppShortcuts(applicationContext, listOf(appId))
            val remaining = placesDb.listAllWebApps()
            runOnUiThread {
                webAppsViewModel.onWebAppsUpdated(remaining)
                webAppIconsState = webAppIconsState - appId
                toastController.show("App uninstalled", kind = GlassToastKind.INFO)
            }
        }
    },
    onRefreshIcon = { appId ->
        val app = webAppsViewModel.state.value.installedApps.firstOrNull { it.id == appId } ?: return@ShellWebAppsCallbacks
        val ua = engine.currentUserAgent().orEmpty()
        val canvasPx = WebAppShortcuts.launcherCanvasSizePx(applicationContext)
        BgExecutors.io.execute {
            val requireHttps = app.origin.startsWith("https://", ignoreCase = true)
            val discovered = WebAppIconFetcher.discoverIconsFromPage(app.startUrl, requireHttps, ua)
            val fetched = WebAppIconFetcher.fetchBestIcon(
                candidates = discovered.manifestIcons,
                requireHttps = requireHttps,
                userAgent = ua,
                pageCandidates = discovered.pageCandidates,
                pageUrl = app.startUrl,
            )
            val refreshed = WebAppShortcuts.createAdaptiveIcon(
                raw = fetched?.first,
                label = app.shortName.ifBlank { app.name },
                backgroundColorArgb = discovered.backgroundColorArgb ?: app.backgroundColorArgb ?: app.themeColorArgb,
                isMaskable = fetched?.second ?: false,
                canvasSizePx = canvasPx,
            )
            fetched?.first?.recycle()
            WebAppIconFetcher.saveIconPng(filesDir, app.id, refreshed)
            WebAppShortcuts.updateWebAppShortcut(
                context = applicationContext,
                app = app,
                iconBitmap = refreshed,
                trampolineActivityClass = MainActivity::class.java,
            )
            runOnUiThread {
                webAppIconsState = webAppIconsState + (app.id to refreshed)
                toastController.show("Refreshed ${app.name} icon", kind = GlassToastKind.INFO)
            }
        }
    },
    onRefreshAllIcons = {
        val apps = webAppsViewModel.state.value.installedApps
        if (apps.isEmpty()) return@ShellWebAppsCallbacks
        val ua = engine.currentUserAgent().orEmpty()
        val canvasPx = WebAppShortcuts.launcherCanvasSizePx(applicationContext)
        BgExecutors.io.execute {
            val updatedIcons = HashMap<String, android.graphics.Bitmap>()
            for (app in apps) {
                val requireHttps = app.origin.startsWith("https://", ignoreCase = true)
                val discovered = WebAppIconFetcher.discoverIconsFromPage(app.startUrl, requireHttps, ua)
                val fetched = WebAppIconFetcher.fetchBestIcon(
                    candidates = discovered.manifestIcons,
                    requireHttps = requireHttps,
                    userAgent = ua,
                    pageCandidates = discovered.pageCandidates,
                    pageUrl = app.startUrl,
                )
                val refreshed = WebAppShortcuts.createAdaptiveIcon(
                    raw = fetched?.first,
                    label = app.shortName.ifBlank { app.name },
                    backgroundColorArgb = discovered.backgroundColorArgb ?: app.backgroundColorArgb ?: app.themeColorArgb,
                    isMaskable = fetched?.second ?: false,
                    canvasSizePx = canvasPx,
                )
                fetched?.first?.recycle()
                WebAppIconFetcher.saveIconPng(filesDir, app.id, refreshed)
                WebAppShortcuts.updateWebAppShortcut(
                    context = applicationContext,
                    app = app,
                    iconBitmap = refreshed,
                    trampolineActivityClass = MainActivity::class.java,
                )
                updatedIcons[app.id] = refreshed
            }
            runOnUiThread {
                webAppIconsState = webAppIconsState + updatedIcons
                toastController.show(
                    "Refreshed ${updatedIcons.size} app ${if (updatedIcons.size == 1) "icon" else "icons"}",
                    kind = GlassToastKind.INFO,
                )
            }
        }
    },
)
