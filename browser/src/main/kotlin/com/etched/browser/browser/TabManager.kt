// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.Trace
import com.etched.browser.engineapi.ArchivedTabRecord
import com.etched.browser.engineapi.BrowserEngine
import com.etched.browser.engineapi.ClosedTabRecord
import com.etched.browser.engineapi.EngineSessionListener
import com.etched.browser.engineapi.EngineTabSession
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.InputSource
import com.etched.browser.engineapi.LinkPeekRequest
import com.etched.browser.engineapi.LoadProgressPhase
import com.etched.browser.engineapi.PageLoadEvent
import com.etched.browser.engineapi.SearchEngine
import com.etched.browser.engineapi.TabLoadProgress
import com.etched.browser.engineapi.TabRecord
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.engineapi.UrlClassification
import com.etched.browser.engineapi.UrlParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates lazy tab restore, Tier 1 close + Undo, Tier 2 closed-history reopen,
 * idle tab archiving, and disk thumbnails.
 */
class TabManager(
    private val engine: BrowserEngine,
    private val store: TabStore,
    private val thumbnails: ThumbnailStore,
    private val settings: BrowserSettingsStore,
    private val onFirstContentPaint: () -> Unit = {},
    private val onVisitRecorded: (profileId: String, url: String, title: String) -> Unit = { _, _, _ -> },
    private val onDownload: (url: String, fileName: String, bytes: Long) -> Unit = { _, _, _ -> },
    private val onLinkLongPressCallback: (LinkPeekRequest) -> Unit = {},
    private val onExternalDownloadCallback: (com.etched.browser.engineapi.ExternalDownloadRequest) -> Unit = {},
    private val onTabClosedForDownloads: (String) -> Unit = {},
    private val onTabThemeSeed: (String, Int, com.etched.browser.engineapi.TabThemeSource) -> Unit =
        { _, _, _ -> },
    private val onTabPageColorSeed: (String, Int, com.etched.browser.engineapi.PageColorSource) -> Unit =
        { _, _, _ -> },
    private val onTabThemeClosed: (String) -> Unit = {},
    private val themeResolver: ThemeColorResolver? = null,
    private val blurredThumbnails: BlurredThumbnailCache? = null,
    private val bottomBarStore: BottomBarProbeStore? = null,
    private val faviconStore: FaviconStore? = null,
    private val onNavigationSettledTrigger: (tabId: String, url: String) -> Unit = { _, _ -> },
    private val onNavigationBlockedCallback: (tabId: String, event: com.etched.browser.engineapi.BlockedNavigationEvent) -> Unit = { _, _ -> },
    private val isWebsiteBlocked: (url: String, profileId: String) -> Boolean = { _, _ -> false },
    private val onWebsiteBlockedCallback: (tabId: String, host: String) -> Unit = { _, _ -> },
    private val onPrivateTabOpenedCallback: (tabId: String, openerTabId: String?) -> Unit = { _, _ -> },
    private val onPrivateTabsClearedCallback: () -> Unit = {},
    private val onFrontTabChangedCallback: (tabId: String?, isPrivate: Boolean) -> Unit = { _, _ -> },
    private val onSplitTabInvalidated: (tabId: String) -> Unit = {},
    private val onSessionAttachedCallback: (tabId: String) -> Unit = {},
    private val smallestScreenWidthDpProvider: () -> Int = { 0 },
) : EngineSessionListener {

    private data class PendingClose(
        val record: TabRecord,
        val session: EngineTabSession?,
        val serializedState: String?,
        val timerRunnable: Runnable,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val liveSessions = HashMap<String, EngineTabSession>()
    private val latestStates = HashMap<String, String>()
    private val pendingCloses = LinkedHashMap<String, PendingClose>()
    private val loadGenerations = HashMap<String, Long>()
    private val freshTabIds = HashSet<String>()
    private val progressShowRunnables = HashMap<String, Runnable>()
    private val progressCancelRunnables = HashMap<String, Runnable>()
    private val progressFinishRunnables = HashMap<String, Runnable>()
    private val progressWatchdogRunnables = HashMap<String, Runnable>()
    private var memoryBudgetPolicy: MemoryBudgetPolicy =
        MemoryBudgetPolicy(MemoryProfile("balanced", foreground = 4, background = 0)) {
            android.os.SystemClock.elapsedRealtime()
        }
    private data class PendingSuspend(
        val session: EngineTabSession,
        val timeoutRunnable: Runnable,
    )

    private var activeSplitSecondaryTabId: String? = null
    private val formDataProtectedTabs = HashSet<String>()
    private val formCheckInFlight = HashMap<String, EngineTabSession>()
    private val pendingSuspendFlushes = HashMap<String, PendingSuspend>()
    private val lastCommittedUrls = HashMap<String, String>()
    private var progressDebugObserver: ((String, PageLoadEvent, Boolean, TabLoadProgress) -> Unit)? = null

    private fun cancelPendingSuspend(tabId: String) {
        formCheckInFlight.remove(tabId)
        pendingSuspendFlushes.remove(tabId)?.let { mainHandler.removeCallbacks(it.timeoutRunnable) }
    }

    fun configureMemoryBudget(lowRam: Boolean, totalRamMiB: Long, memoryClass: Int) {
        val profile = MemoryProfile.forDevice(lowRam, totalRamMiB, memoryClass)
        memoryBudgetPolicy = MemoryBudgetPolicy(profile) {
            android.os.SystemClock.elapsedRealtime()
        }
    }

    fun onAppVisibilityChanged(visible: Boolean, splitSecondaryTabId: String? = activeSplitSecondaryTabId) {
        activeSplitSecondaryTabId = splitSecondaryTabId
        memoryBudgetPolicy.setVisible(visible)
        updateSessionPriorities()
        if (!visible) {
            suspendIdleBackgroundTabs(maxLiveOverride = memoryBudgetPolicy.limit)
        }
    }

    fun onTrimMemory(level: Int, splitSecondaryTabId: String? = activeSplitSecondaryTabId): Int {
        activeSplitSecondaryTabId = splitSecondaryTabId
        memoryBudgetPolicy.onTrimMemory(level)
        val critical = level >= MemoryTrimLevels.LEGACY_RUNNING_CRITICAL &&
            level < android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= MemoryTrimLevels.LEGACY_COMPLETE
        return if (critical) {
            suspendIdleBackgroundTabs(maxLiveOverride = 1)
        } else if (MemoryBudgetPolicy.shouldClearBrowserMemory(level)) {
            suspendIdleBackgroundTabs(maxLiveOverride = memoryBudgetPolicy.limit)
        } else {
            0
        }
    }

    private fun computePopupPairTabIds(openIds: Set<String>): Set<String> = buildSet {
        for ((child, parent) in popupOpenerParents) {
            if (child in openIds) {
                add(child)
                if (parent in openIds) add(parent)
            }
        }
        for ((child, parent) in uncommittedPopupParents) {
            if (child in openIds) {
                add(child)
                if (parent in openIds) add(parent)
            }
        }
    }

    private fun computeProtectedTabIds(extraProtectedIds: Set<String>): Set<String> {
        val tabsSnapshot = _tabs.value
        val runtimeSnapshot = _runtimeStates.value
        val openIds = tabsSnapshot.mapTo(HashSet()) { it.id }
        val privateIds = tabsSnapshot.asSequence().filter { it.isPrivate }.map { it.id }.toSet()
        val loadingIds = buildSet {
            runtimeSnapshot.forEach { (id, rt) ->
                if (rt.isLoading) add(id)
            }
            liveSessions.forEach { (id, session) ->
                if (session.isLoadingNow()) add(id)
            }
        }
        val mediaIds = runtimeSnapshot.asSequence().filter { it.value.isMediaPlaying }.map { it.key }.toSet()
        val drainIds = liveSessions.keys.filter { engine.hasActiveInlineDrain(it) }.toSet()
        return MemoryBudgetPolicy.protectedForSuspension(
            selectedTabId = _selectedTabId.value,
            splitSecondaryTabId = activeSplitSecondaryTabId,
            privateTabIds = privateIds,
            loadingTabIds = loadingIds,
            mediaPlayingTabIds = mediaIds,
            inlineDrainTabIds = drainIds,
            pendingCloseTabIds = pendingCloses.keys,
            extraProtectedIds = extraProtectedIds,
            engineProtectedTabIds = engine.protectedSessionTabIds(),
            popupPairTabIds = computePopupPairTabIds(openIds),
            formDataTabIds = formDataProtectedTabs,
        )
    }

    fun suspendIdleBackgroundTabs(
        protectedTabIds: Set<String> = emptySet(),
        maxLiveOverride: Int? = null,
    ): Int {
        val maxLive = maxLiveOverride ?: memoryBudgetPolicy.limit
        if (liveSessions.size <= maxLive) return 0
        val lastActiveById = _tabs.value.associate { it.id to it.lastActiveEpochMs }
        val inFlight = HashSet<String>(formCheckInFlight.size + pendingSuspendFlushes.size).apply {
            addAll(formCheckInFlight.keys)
            addAll(pendingSuspendFlushes.keys)
        }
        val protected = computeProtectedTabIds(protectedTabIds + inFlight)
        val toSuspend = MemoryBudgetPolicy.selectTabsToSuspend(
            liveTabIds = liveSessions.keys.toList(),
            lastActiveByTabId = lastActiveById,
            protectedIds = protected,
            maxLive = maxLive,
        )
        var started = 0
        for (id in toSuspend) {
            val session = liveSessions[id] ?: continue
            formCheckInFlight[id] = session
            started++
            session.checkContainsFormData { hasFormData ->
                runOnMain {
                    if (formCheckInFlight[id] !== session) return@runOnMain
                    formCheckInFlight.remove(id)
                    if (liveSessions[id] !== session) return@runOnMain
                    if (id in computeProtectedTabIds(protectedTabIds)) return@runOnMain
                    if (hasFormData) {
                        formDataProtectedTabs.add(id)
                        session.setPriorityHigh(true)
                        return@runOnMain
                    }
                    val timeoutRunnable = Runnable {
                        finalizePendingSuspend(id, session, fromFlushCallback = false)
                    }
                    pendingSuspendFlushes[id] = PendingSuspend(session, timeoutRunnable)
                    mainHandler.postDelayed(timeoutRunnable, SUSPEND_FLUSH_TIMEOUT_MS)
                    runCatching { session.flushSessionState() }
                }
            }
        }
        return started
    }

    private fun finalizePendingSuspend(
        tabId: String,
        expectedSession: EngineTabSession,
        fromFlushCallback: Boolean,
    ) {
        val pending = pendingSuspendFlushes[tabId] ?: return
        if (pending.session !== expectedSession) return
        pendingSuspendFlushes.remove(tabId)
        mainHandler.removeCallbacks(pending.timeoutRunnable)
        if (liveSessions[tabId] !== expectedSession) return
        if (tabId in computeProtectedTabIds(emptySet())) return
        val tabUrl = _tabs.value.firstOrNull { it.id == tabId }?.url.orEmpty()
        val isBlank = tabUrl.isBlank() || tabUrl == "about:blank" || tabUrl == "about:empty"
        if (!fromFlushCallback && latestStates[tabId].isNullOrEmpty() && !isBlank) {
            return
        }
        liveSessions.remove(tabId)
        if (!isBlank) {
            val currentMap = _runtimeStates.value
            val prev = currentMap[tabId]
            if (prev != null && prev.hasFirstContentfulPaint) {
                _runtimeStates.value = currentMap + (tabId to prev.copy(hasFirstContentfulPaint = false))
            }
        }
        runCatching { expectedSession.close() }
    }

    private fun updateSessionPriorities() {
        val selected = _selectedTabId.value
        val secondary = activeSplitSecondaryTabId
        val runtimeSnapshot = _runtimeStates.value
        val openIds = _tabs.value.mapTo(HashSet()) { it.id }
        val engineProtected = engine.protectedSessionTabIds()
        val popupPairs = computePopupPairTabIds(openIds)
        liveSessions.forEach { (id, session) ->
            val high = id == selected ||
                id == secondary ||
                id in engineProtected ||
                id in popupPairs ||
                id in formDataProtectedTabs ||
                runtimeSnapshot[id]?.isMediaPlaying == true
            session.setPriorityHigh(high)
        }
    }

    private val progressMachine: PageLoadProgressMachine = PageLoadProgressMachine(
        nowMs = { android.os.SystemClock.elapsedRealtime() },
        scheduleShow = { tabId, generation, delayMs ->
            progressShowRunnables.remove(tabId)?.let { mainHandler.removeCallbacks(it) }
            val r = Runnable {
                progressShowRunnables.remove(tabId)
                progressMachine.onShowTimeout(tabId, generation)?.let { applyLoadProgress(tabId, it) }
            }
            progressShowRunnables[tabId] = r
            mainHandler.postDelayed(r, delayMs)
        },
        scheduleFinish = { tabId, generation, delayMs ->
            progressFinishRunnables.remove(tabId)?.let { mainHandler.removeCallbacks(it) }
            val r = Runnable {
                progressFinishRunnables.remove(tabId)
                progressMachine.onFinishTimeout(tabId, generation)?.let { applyLoadProgress(tabId, it) }
            }
            progressFinishRunnables[tabId] = r
            mainHandler.postDelayed(r, delayMs)
        },
        scheduleCancel = { tabId, generation, delayMs ->
            progressCancelRunnables.remove(tabId)?.let { mainHandler.removeCallbacks(it) }
            val r = Runnable {
                progressCancelRunnables.remove(tabId)
                progressMachine.onCancelTimeout(tabId, generation)?.let { applyLoadProgress(tabId, it) }
            }
            progressCancelRunnables[tabId] = r
            mainHandler.postDelayed(r, delayMs)
        },
        scheduleWatchdog = { tabId, generation, delayMs ->
            progressWatchdogRunnables.remove(tabId)?.let { mainHandler.removeCallbacks(it) }
            val r = Runnable {
                progressWatchdogRunnables.remove(tabId)
                progressMachine.onWatchdogTimeout(tabId, generation)?.let { applyLoadProgress(tabId, it) }
            }
            progressWatchdogRunnables[tabId] = r
            mainHandler.postDelayed(r, delayMs)
        },
    )

    fun setProgressDebugObserver(
        observer: ((tabId: String, event: PageLoadEvent, isSelected: Boolean, result: TabLoadProgress) -> Unit)?,
    ) {
        progressDebugObserver = observer
    }

    @Volatile var onNonPrivateTabsChanged: (() -> Unit)? = null
    @Volatile var activeProfileId: String = settings.state.value.activeProfileId.trim().ifBlank {
        com.etched.browser.engineapi.DEFAULT_PROFILE_ID
    }
    @Volatile var profileContextIdResolver: (String) -> String? = { it }
    @Volatile var profileIdForContextIdResolver: (String?) -> String? = { ctx ->
        ctx?.trim()?.takeIf { it.isNotEmpty() }
    }
    private var lastNonPrivateTabsSignature: String = ""

    private fun requireProfileId(profileId: String): String =
        profileId.trim().also { require(it.isNotEmpty()) { "profileId must not be blank" } }

    private val _tabs = MutableStateFlow<List<TabRecord>>(emptyList())
    val tabs: StateFlow<List<TabRecord>> = _tabs.asStateFlow()

    private val _selectedTabId = MutableStateFlow<String?>(null)
    val selectedTabId: StateFlow<String?> = _selectedTabId.asStateFlow()

    private val _initialSnapshotLoaded = MutableStateFlow(false)
    val initialSnapshotLoaded: kotlinx.coroutines.flow.StateFlow<Boolean> = _initialSnapshotLoaded.asStateFlow()

    private val _runtimeStates = MutableStateFlow<Map<String, TabRuntimeState>>(emptyMap())
    val runtimeStates: StateFlow<Map<String, TabRuntimeState>> = _runtimeStates.asStateFlow()

    private val _closedTabs = MutableStateFlow<List<ClosedTabRecord>>(emptyList())
    val closedTabs: StateFlow<List<ClosedTabRecord>> = _closedTabs.asStateFlow()

    private val _archivedTabs = MutableStateFlow<List<ArchivedTabRecord>>(emptyList())
    val archivedTabs: StateFlow<List<ArchivedTabRecord>> = _archivedTabs.asStateFlow()

    private val _undoBannerTab = MutableStateFlow<TabRecord?>(null)
    val undoBannerTab: StateFlow<TabRecord?> = _undoBannerTab.asStateFlow()

    private val _webAppManifests = MutableStateFlow<Map<String, com.etched.browser.engineapi.ValidatedWebAppManifest>>(emptyMap())
    private val uncommittedPopupParents = ConcurrentHashMap<String, String>()
    private val popupOpenerParents = ConcurrentHashMap<String, String>()
    val webAppManifests: StateFlow<Map<String, com.etched.browser.engineapi.ValidatedWebAppManifest>> = _webAppManifests.asStateFlow()
    private val pageFaviconCandidates = HashMap<String, List<com.etched.browser.engineapi.FaviconCandidate>>()

    fun pageIconCandidates(tabId: String): List<com.etched.browser.engineapi.FaviconCandidate> =
        pageFaviconCandidates[tabId].orEmpty()

    var translationController: TranslationController? = null

    fun sessionPageTranslation(tabId: String): com.etched.browser.engineapi.PageTranslationController? =
        liveSessions[tabId]?.pageTranslation

    fun navigateReplacingHistory(tabId: String, url: String) {
        val rec = _tabs.value.firstOrNull { it.id == tabId } ?: return
        val session = liveSessions[tabId] ?: openLiveSession(rec)
        if (_selectedTabId.value == tabId) {
            engine.attachSession(session)
        }
        session.loadReplacingHistory(url)
    }

    private var persistRunnable: Runnable? = null

    fun loadInitialSnapshotAsync(onSnapshotReady: (TabRecord?) -> Unit) {
        if (_initialSnapshotLoaded.value) {
            val current = _tabs.value.firstOrNull { it.id == _selectedTabId.value }
            onSnapshotReady(current)
            return
        }
        val targetProfileId = requireProfileId(activeProfileId)
        val t0 = android.os.SystemClock.elapsedRealtime()
        BgExecutors.io.execute {
            if (BuildConfig.DEBUG) {
                android.util.Log.d("etched.startup", "tabSnapshot.ioStart dt=${android.os.SystemClock.elapsedRealtime() - t0}ms")
            }
            Trace.beginSection("etched.tab.restore")
            val snap = try {
                store.readSnapshot()
            } finally {
                Trace.endSection()
            }
            if (BuildConfig.DEBUG) {
                android.util.Log.d("etched.startup", "tabSnapshot.ioDone dt=${android.os.SystemClock.elapsedRealtime() - t0}ms tabs=${snap.tabs.size}")
            }
            val effectiveProfileId = activeProfileId.trim().ifBlank { targetProfileId }
            val baseTabs = if (!settings.state.value.restoreTabsOnLaunch || snap.tabs.isEmpty()) {
                listOf(newRecord(defaultNewTabUrl(), "New Tab", isPrivate = false, profileId = effectiveProfileId))
            } else {
                snap.tabs
            }
            val activeProfileTabs = baseTabs.filter { !it.isPrivate && it.profileId == effectiveProfileId }
            val tabs = if (activeProfileTabs.isEmpty()) {
                baseTabs + newRecord(defaultNewTabUrl(), "New Tab", isPrivate = false, profileId = effectiveProfileId)
            } else {
                baseTabs
            }
            val selectedId = snap.selectedTabId?.takeIf { id ->
                tabs.any { it.id == id && !it.isPrivate && it.profileId == effectiveProfileId }
            } ?: tabs
                .filter { !it.isPrivate && it.profileId == effectiveProfileId }
                .maxByOrNull { it.lastActiveEpochMs }
                ?.id
                ?: tabs.first { !it.isPrivate && it.profileId == effectiveProfileId }.id
            val selectedRec = tabs.firstOrNull { it.id == selectedId }
            var selectedDiskState: String? = null
            if (selectedRec != null && !com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(selectedRec.url)) {
                thumbnails.loadSyncForColdStart(selectedId)
                if (BuildConfig.DEBUG) {
                    android.util.Log.d("etched.startup", "tabSnapshot.thumbDone dt=${android.os.SystemClock.elapsedRealtime() - t0}ms")
                }
                if (!selectedRec.isPrivate) {
                    selectedDiskState = store.readState(selectedId)
                    if (BuildConfig.DEBUG) {
                        android.util.Log.d(
                            "etched.startup",
                            "tabSnapshot.stateDone dt=${android.os.SystemClock.elapsedRealtime() - t0}ms hasState=${selectedDiskState != null}",
                        )
                    }
                }
            }

            runOnMain {
                if (!_initialSnapshotLoaded.value) {
                    if (selectedDiskState != null) {
                        latestStates[selectedId] = selectedDiskState
                    }
                    _tabs.value = tabs
                    _selectedTabId.value = selectedId
                    _closedTabs.value = snap.closed.takeLast(settings.state.value.closedTabHistoryLimit)
                    _archivedTabs.value = snap.archived
                    val map = HashMap<String, TabRuntimeState>(tabs.size)
                    for (t in tabs) {
                        map[t.id] = TabRuntimeState(
                            tabId = t.id,
                            url = t.url,
                            title = t.title,
                            isPrivate = t.isPrivate,
                            hasFirstContentfulPaint = com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(t.url),
                        )
                    }
                    _runtimeStates.value = map
                    _initialSnapshotLoaded.value = true
                }
                if (BuildConfig.DEBUG) {
                    android.util.Log.d("etched.startup", "tabSnapshot.mainApplied dt=${android.os.SystemClock.elapsedRealtime() - t0}ms selectedBlank=${com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(selectedRec?.url)}")
                }
                onSnapshotReady(_tabs.value.firstOrNull { it.id == _selectedTabId.value })
            }
        }
    }

    fun attachSelectedIfReady() {
        if (!engine.isStarted || !engine.isMainViewReady) return
        val id = _selectedTabId.value ?: return
        selectTab(id)
    }

    fun selectTab(tabId: String) {
        val rec = _tabs.value.firstOrNull { it.id == tabId } ?: return
        if (!rec.isPrivate && rec.profileId != activeProfileId) return
        cancelPendingSuspend(tabId)
        val prevId = _selectedTabId.value
        _selectedTabId.value = tabId
        engine.setSelectedTabForPrompts(tabId)
        rec.lastActiveEpochMs = System.currentTimeMillis()
        onFrontTabChangedCallback(rec.id, rec.isPrivate)
        schedulePersistTabs()

        if (!engine.isStarted || !engine.isMainViewReady) return
        val prevIsPlayingMedia = prevId != null &&
            prevId != tabId &&
            _runtimeStates.value[prevId]?.let { !it.isPrivate && it.isMediaPlaying } == true
        val deferAttachForMiniPlayer = prevIsPlayingMedia && !rec.isPrivate && rec.url == "about:blank"
        if (prevId != null && prevId != tabId) {
            liveSessions[prevId]?.let {
                val keepMediaAlive = (settings.state.value.backgroundAudioEnabled || deferAttachForMiniPlayer) && prevIsPlayingMedia
                if (!keepMediaAlive) {
                    it.setActive(false)
                }
                engine.setTabActiveForExtensions(it, false)
            }
        }

        val session = liveSessions.getOrPut(tabId) { openLiveSession(rec) }
        // Keep the playing regular video session attached on GeckoView when switching to StartPage
        // so the single-renderer in-app mini-player continues displaying live video until a web URL loads.
        if (!deferAttachForMiniPlayer) {
            engine.attachSession(session)
            session.setActive(true)
            engine.setTabActiveForExtensions(session, true)
            if (tabId == _selectedTabId.value) {
                onSessionAttachedCallback(tabId)
            }
        }
        updateSessionPriorities()
        if (liveSessions.size > memoryBudgetPolicy.limit) {
            suspendIdleBackgroundTabs()
        }
    }

    sealed interface NavigationOutcome {
        data class Navigated(val url: String) : NavigationOutcome
        data class ExternalIntent(val uri: String, val scheme: String) : NavigationOutcome
        data class Rejected(val message: String) : NavigationOutcome
    }

    fun openNewTab(
        url: String = defaultNewTabUrl(),
        isPrivate: Boolean = false,
        source: InputSource = InputSource.TYPED,
        profileId: String = activeProfileId,
    ): String {
        val resolvedProfileId = if (isPrivate) {
            com.etched.browser.engineapi.DEFAULT_PROFILE_ID
        } else {
            requireProfileId(profileId)
        }
        val parsed = if (url == "about:blank" || url == "about:empty") {
            url
        } else {
            when (val c = UrlParser.classify(url, currentSearchEngine(isPrivate), source)) {
                is UrlClassification.Url -> c.url
                is UrlClassification.Search -> c.searchUrl
                is UrlClassification.ExternalIntent,
                is UrlClassification.Blocked,
                is UrlClassification.UnknownScheme,
                -> defaultNewTabUrl()
            }
        }
        val openerId = _selectedTabId.value
        val title = if (parsed == "about:blank" || parsed == "about:empty") "New Tab" else UrlParser.displayHost(parsed)
        val rec = newRecord(parsed, title, isPrivate, resolvedProfileId)
        freshTabIds.add(rec.id)
        _tabs.value = _tabs.value + rec
        _runtimeStates.value = _runtimeStates.value + (
            rec.id to TabRuntimeState(
                tabId = rec.id,
                url = rec.url,
                title = rec.title,
                isPrivate = isPrivate,
            )
        )
        if (isPrivate) {
            onPrivateTabOpenedCallback(rec.id, openerId)
        }
        selectTab(rec.id)
        schedulePersistTabs()
        return rec.id
    }

    /**
     * Opens an already-validated internal/extension URL directly without search fallback,
     * optionally reusing the selected tab when it is a blank start/new tab of matching privacy.
     */
    fun openDirectUrl(
        url: String,
        isPrivate: Boolean,
        reuseBlankCurrent: Boolean = false,
        profileId: String = activeProfileId,
    ): String {
        val resolvedProfileId = if (isPrivate) {
            com.etched.browser.engineapi.DEFAULT_PROFILE_ID
        } else {
            requireProfileId(profileId)
        }
        if (reuseBlankCurrent) {
            val currentId = _selectedTabId.value
            val current = _tabs.value.firstOrNull { it.id == currentId }
            if (current != null &&
                current.isPrivate == isPrivate &&
                (isPrivate || current.profileId == resolvedProfileId) &&
                (current.url == "about:blank" || current.url == "about:empty")
            ) {
                loadUrlInTab(current.id, url)
                return current.id
            }
        }
        val openerId = _selectedTabId.value
        val title = if (url == "about:blank" || url == "about:empty") "New Tab" else UrlParser.displayHost(url)
        val rec = newRecord(url, title, isPrivate, resolvedProfileId)
        freshTabIds.add(rec.id)
        _tabs.value = _tabs.value + rec
        _runtimeStates.value = _runtimeStates.value + (
            rec.id to TabRuntimeState(
                tabId = rec.id,
                url = rec.url,
                title = rec.title,
                isPrivate = isPrivate,
            )
        )
        if (isPrivate) {
            onPrivateTabOpenedCallback(rec.id, openerId)
        }
        selectTab(rec.id)
        schedulePersistTabs()
        return rec.id
    }

    fun navigateCurrent(
        rawInput: String,
        source: InputSource = InputSource.TYPED,
        extensions: List<ExtensionInfo> = emptyList(),
    ): NavigationOutcome {
        val id = _selectedTabId.value ?: openNewTab("about:blank", false)
        val currentRec = _tabs.value.firstOrNull { it.id == id }
        val isPrivate = currentRec?.isPrivate == true
        val classification = UrlParser.classify(rawInput, currentSearchEngine(isPrivate), source)
        val targetUrl = when (classification) {
            is UrlClassification.Blocked,
            is UrlClassification.UnknownScheme,
            -> return NavigationOutcome.Rejected("Can't open this address")
            is UrlClassification.ExternalIntent ->
                return NavigationOutcome.ExternalIntent(classification.uri, classification.scheme)
            is UrlClassification.Url -> classification.url
            is UrlClassification.Search -> classification.searchUrl
        }
        if (UrlParser.isExtensionPage(targetUrl) && isPrivate) {
            val ext = UrlParser.findExtensionForUrl(targetUrl, extensions)
            if (ext != null && ext.enabled && !ext.allowedInPrivate) {
                return NavigationOutcome.Rejected("${ext.name} isn't allowed in private browsing")
            }
        }
        loadUrlInTab(id, targetUrl)
        return NavigationOutcome.Navigated(targetUrl)
    }

    fun loadInTab(tabId: String, url: String) {
        loadUrlInTab(tabId, url)
    }

    private fun loadUrlInTab(tabId: String, url: String) {
        _tabs.value.firstOrNull { it.id == tabId }?.let {
            it.url = url
            it.lastActiveEpochMs = System.currentTimeMillis()
        }
        onStateChanged(tabId) { it.copy(url = url) }
        val session = liveSessions[tabId]
        if (session != null) {
            loadGenerations[tabId] = (loadGenerations[tabId] ?: 0L) + 1L
            freshTabIds.remove(tabId)
            engine.attachSession(session)
            session.setActive(true)
            engine.setTabActiveForExtensions(session, true)
            session.load(url, allowDataUri = url.startsWith("data:", ignoreCase = true))
        } else if (engine.isStarted) {
            loadGenerations[tabId] = (loadGenerations[tabId] ?: 0L) + 1L
            freshTabIds.add(tabId)
            selectTab(tabId)
        }
        schedulePersistTabs()
    }

    fun currentSession(): EngineTabSession? = _selectedTabId.value?.let { liveSessions[it] }

    /** Clears find highlights on a specific (possibly background) tab. */
    fun clearFindFor(tabId: String) {
        liveSessions[tabId]?.clearFind()
    }

    fun currentState(): TabRuntimeState? = _selectedTabId.value?.let { _runtimeStates.value[it] }

    /**
     * Tier 1 close: detaches session and holds it in pendingClose for ~6 s with Undo.
     */
    fun attachSplitSecondary(tabId: String?) {
        if (tabId != null) cancelPendingSuspend(tabId)
        activeSplitSecondaryTabId = tabId
        if (tabId == null) {
            engine.attachSecondarySession(null)
            updateSessionPriorities()
            return
        }
        val primary = _selectedTabId.value?.let { id -> _tabs.value.firstOrNull { it.id == id } }
        val secondary = _tabs.value.firstOrNull { it.id == tabId } ?: return
        if (primary != null && (primary.isPrivate != secondary.isPrivate || primary.profileId != secondary.profileId)) {
            return
        }
        if (!engine.isStarted) return
        val session = liveSessions.getOrPut(tabId) { openLiveSession(secondary) }
        engine.attachSecondarySession(session)
        session.setActive(true)
        updateSessionPriorities()
    }

    fun closeTab(tabId: String) {
        cancelPendingSuspend(tabId)
        onSplitTabInvalidated(tabId)
        onTabClosedForDownloads(tabId)
        uncommittedPopupParents.remove(tabId)
        popupOpenerParents.remove(tabId)
        val list = _tabs.value
        val rec = list.firstOrNull { it.id == tabId } ?: return
        val remaining = list.filterNot { it.id == tabId }
        _tabs.value = remaining

        val live = liveSessions.remove(tabId)
        engine.cancelPromptsForTab(tabId)
        if (_selectedTabId.value == tabId) {
            engine.detachSession()
            val next = ProfileTabRules.nextTabAfterClose(remaining, rec)
            if (next != null) {
                selectTab(next.id)
            } else {
                openNewTab("about:blank", rec.isPrivate, profileId = rec.profileId)
            }
        }

        if (rec.isPrivate) {
            if (_tabs.value.none { it.isPrivate }) {
                blurredThumbnails?.clearPrivate()
                faviconStore?.clearPrivate()
                onPrivateTabsClearedCallback()
            }
            live?.close()
            evictTabState(tabId, deleteDiskState = false)
            return
        }
        blurredThumbnails?.evict(tabId)

        live?.setActive(false)
        val r = Runnable { finalizeClose(tabId) }
        pendingCloses[tabId] = PendingClose(rec, live, latestStates[tabId], r)
        _undoBannerTab.value = rec
        val delayMs = settings.state.value.undoCloseWindowSeconds.coerceAtLeast(1) * 1000L
        mainHandler.postDelayed(r, delayMs)
        schedulePersistTabs()
    }

    fun closeAllTabs(isPrivate: Boolean) {
        val ids = ProfileTabRules.tabsToCloseAll(_tabs.value, activeProfileId, isPrivate)
        for (id in ids) {
            closeTab(id)
        }
        if (isPrivate) {
            blurredThumbnails?.clearPrivate()
            faviconStore?.clearPrivate()
            onPrivateTabsClearedCallback()
        }
    }

    fun togglePinTab(tabId: String) {
        val current = _tabs.value
        if (current.none { it.id == tabId }) return
        val updated = current
            .map { if (it.id == tabId) it.copy(pinned = !it.pinned) else it }
            .sortedByDescending { it.pinned }
        _tabs.value = updated
        schedulePersistTabs()
    }

    fun toggleKeepTabOpen(tabId: String) {
        val current = _tabs.value
        val target = current.firstOrNull { it.id == tabId } ?: return
        if (target.isPrivate) return
        _tabs.value = current.map {
            if (it.id == tabId) it.copy(keepOpenFromArchive = !it.keepOpenFromArchive) else it
        }
        schedulePersistTabs()
    }

    fun setTabSpace(tabId: String, spaceId: String?) {
        val current = _tabs.value
        val target = current.firstOrNull { it.id == tabId } ?: return
        if (target.isPrivate) return
        _tabs.value = current.map {
            if (it.id == tabId) it.copy(spaceId = spaceId, folderId = null) else it
        }
        schedulePersistTabs()
    }

    fun setTabFolder(tabId: String, folderId: String?) {
        val current = _tabs.value
        val target = current.firstOrNull { it.id == tabId } ?: return
        if (target.isPrivate) return
        _tabs.value = current.map {
            if (it.id == tabId) it.copy(folderId = folderId) else it
        }
        schedulePersistTabs()
    }

    fun clearSpaceFromTabs(profileId: String, deletedSpaceId: String) {
        var changed = false
        _tabs.value = _tabs.value.map {
            if (!it.isPrivate && it.profileId == profileId && it.spaceId == deletedSpaceId) {
                changed = true
                it.copy(spaceId = null, folderId = null)
            } else {
                it
            }
        }
        if (changed) schedulePersistTabs()
    }

    fun clearFolderFromTabs(profileId: String, deletedFolderId: String) {
        var changed = false
        _tabs.value = _tabs.value.map {
            if (!it.isPrivate && it.profileId == profileId && it.folderId == deletedFolderId) {
                changed = true
                it.copy(folderId = null)
            } else {
                it
            }
        }
        if (changed) schedulePersistTabs()
    }

    /**
     * Tier 1 Undo (instant re-attach) or Tier 2 fallback if timer already fired.
     */
    fun undoLastClose() {
        val target = _undoBannerTab.value ?: return
        _undoBannerTab.value = null
        if (!target.isPrivate && target.profileId != activeProfileId) return
        val pending = pendingCloses.remove(target.id)
        if (pending != null) {
            mainHandler.removeCallbacks(pending.timerRunnable)
            _tabs.value = _tabs.value + pending.record
            pending.session?.let { liveSessions[pending.record.id] = it }
            selectTab(pending.record.id)
            schedulePersistTabs()
        } else {
            reopenClosedTab(target.id)
        }
    }

    /** Clears any active undo-close banner (e.g. when switching profiles). */
    fun clearUndoBanner() {
        _undoBannerTab.value = null
    }

    /**
     * Tier 2 reopen from closed ring buffer, strictly scoped to the active profile.
     */
    fun reopenClosedTab(closedId: String? = null) {
        Trace.beginSection("etched.tab.reopen")
        try {
            val currentClosed = _closedTabs.value
            val target = ProfileTabRules.closedTabToReopen(currentClosed, activeProfileId, closedId) ?: return

            _closedTabs.value = currentClosed.filterNot { it.record.id == target.record.id }
            val rec = target.record.copy(lastActiveEpochMs = System.currentTimeMillis())
            val savedState = target.sessionState
            if (savedState != null) {
                latestStates[rec.id] = savedState
                BgExecutors.io.execute { store.writeState(rec.id, savedState) }
            }
            _tabs.value = _tabs.value + rec
            _runtimeStates.value = _runtimeStates.value + (
                rec.id to TabRuntimeState(tabId = rec.id, url = rec.url, title = rec.title)
            )
            selectTab(rec.id)
            persistClosedAsync()
            schedulePersistTabs()
        } finally {
            Trace.endSection()
        }
    }

    /** Removes one entry belonging to the active profile from the closed ring buffer. */
    fun removeClosedTab(closedId: String) {
        val pid = activeProfileId
        _closedTabs.value = _closedTabs.value.filterNot { it.record.id == closedId && it.record.profileId == pid }
        persistClosedAsync()
    }

    /** Clears the closed ring buffer for the active profile only. */
    fun clearClosedTabs() {
        val pid = activeProfileId
        _closedTabs.value = _closedTabs.value.filterNot { it.record.profileId == pid }
        persistClosedAsync()
    }

    fun finalizeAllPendingCloses() {
        val keys = pendingCloses.keys.toList()
        for (k in keys) finalizeClose(k)
    }

    override fun onTabThemeColor(tabId: String, argb: Int, source: com.etched.browser.engineapi.TabThemeSource) {
        onTabThemeSeed(tabId, argb, source)
        val isPrivate = _tabs.value.firstOrNull { it.id == tabId }?.isPrivate ?: false
        if (source == com.etched.browser.engineapi.TabThemeSource.MANIFEST) {
            themeResolver?.onManifestThemeColor(tabId, isPrivate, argb)
        }
    }

    override fun onTabPageColor(tabId: String, argb: Int, source: com.etched.browser.engineapi.PageColorSource) {
        onTabPageColorSeed(tabId, argb, source)
    }

    override fun onDomThemeExtracted(tabId: String, report: com.etched.browser.engineapi.DomThemeReport) {
        val isPrivate = _tabs.value.firstOrNull { it.id == tabId }?.isPrivate ?: false
        themeResolver?.onDomThemeExtracted(tabId, isPrivate, report)
    }

    override fun onBottomBarProbe(tabId: String, report: com.etched.browser.engineapi.BottomBarReport) {
        bottomBarStore?.onReport(tabId, report)
    }

    override fun onPageNavigationStarted(tabId: String, url: String) {
        val isPrivate = _tabs.value.firstOrNull { it.id == tabId }?.isPrivate ?: false
        _webAppManifests.value = _webAppManifests.value - tabId
        pageFaviconCandidates.remove(tabId)
        themeResolver?.onNavigationStarted(tabId, url, isPrivate)
    }

    override fun onPageNavigationCommitted(tabId: String, url: String) {
        val prevCommitted = lastCommittedUrls.put(tabId, url)
        if (prevCommitted != null && prevCommitted.substringBefore('#') != url.substringBefore('#')) {
            formDataProtectedTabs.remove(tabId)
        }
        if (url != "about:blank" && url != "about:empty") {
            uncommittedPopupParents.remove(tabId)
        }
        val isPrivate = _tabs.value.firstOrNull { it.id == tabId }?.isPrivate ?: false
        themeResolver?.onNavigationCommitted(tabId, url, isPrivate)
        translationController?.onTabNavigated(tabId, url, isPrivate)
        if (tabId == _selectedTabId.value) {
            onNavigationSettledTrigger(tabId, url)
        }
    }

    override fun onTranslationOffer(tabId: String) {
        translationController?.onTabEngineOffer(tabId)
    }

    override fun onPageTranslationStateChanged(
        tabId: String,
        state: com.etched.browser.engineapi.PageTranslationState,
    ) {
        translationController?.onTabEngineStateChanged(tabId, state)
    }

    override fun onPageLoadFinished(tabId: String, url: String, success: Boolean) {
        val isPrivate = _tabs.value.firstOrNull { it.id == tabId }?.isPrivate ?: false
        val currentMap = _runtimeStates.value
        val prev = currentMap[tabId]
        val isSpuriousBlankStop = prev != null &&
            com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(url) &&
            !com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(prev.url)
        val settledFirstPaint = prev != null && !prev.hasFirstContentfulPaint && !isSpuriousBlankStop
        if (settledFirstPaint) {
            _runtimeStates.value = currentMap + (tabId to prev.copy(hasFirstContentfulPaint = true))
        }
        themeResolver?.onLoadFinished(tabId, url, success, isPrivate)
        translationController?.onTabLoadFinished(tabId, url, success)
        if (tabId == _selectedTabId.value) {
            if (settledFirstPaint) {
                onFirstContentPaint()
            }
            onNavigationSettledTrigger(tabId, url)
        }
    }

    private fun finalizeClose(tabId: String) {
        val pending = pendingCloses.remove(tabId) ?: return
        mainHandler.removeCallbacks(pending.timerRunnable)
        if (_undoBannerTab.value?.id == tabId) _undoBannerTab.value = null

        val stateStr = pending.serializedState ?: latestStates[tabId]
        pending.session?.close()
        evictTabState(tabId, deleteDiskState = false)
        if (pending.record.isPrivate) return

        val entry = ClosedTabRecord(pending.record, stateStr, System.currentTimeMillis())
        val cap = settings.state.value.closedTabHistoryLimit.coerceIn(5, TabStore.MAX_CLOSED)
        val combined = _closedTabs.value + entry
        val evicted = if (combined.size > cap) combined.dropLast(cap) else emptyList()
        val updated = combined.takeLast(cap)
        _closedTabs.value = updated
        if (evicted.isNotEmpty()) {
            BgExecutors.io.execute {
                evicted.forEach { store.deleteState(it.record.id) }
            }
        }
        persistClosedAsync()
    }

    fun archiveIdleTabsNow() {
        val hours = settings.state.value.archiveAfterHours
        if (hours <= 0) return
        val cutoff = System.currentTimeMillis() - hours * 3_600_000L
        val selected = _selectedTabId.value
        val toArchive = _tabs.value.filter {
            !it.isPrivate && !it.pinned && !it.keepOpenFromArchive && it.id != selected &&
                it.lastActiveEpochMs in 1 until cutoff && !engine.hasActiveInlineDrain(it.id)
        }
        if (toArchive.isEmpty()) return

        val archivedIds = toArchive.map { it.id }.toSet()
        _tabs.value = _tabs.value.filterNot { it.id in archivedIds }
        for (t in toArchive) {
            liveSessions.remove(t.id)?.close()
            evictTabState(t.id, deleteDiskState = false)
        }
        val newRecords = toArchive.map {
            ArchivedTabRecord(it.id, it.url, it.title, System.currentTimeMillis(), profileId = it.profileId)
        }
        _archivedTabs.value = newRecords + _archivedTabs.value
        BgExecutors.io.execute {
            store.writeArchive(_archivedTabs.value)
            store.writeTabs(_tabs.value, _selectedTabId.value)
        }
    }

    fun restoreArchivedTab(archiveId: String) {
        val pid = activeProfileId
        val item = _archivedTabs.value.firstOrNull { it.id == archiveId && it.profileId == pid } ?: return
        _archivedTabs.value = _archivedTabs.value.filterNot { it.id == archiveId && it.profileId == pid }
        BgExecutors.io.execute { store.writeArchive(_archivedTabs.value) }
        openNewTab(item.url, isPrivate = false, profileId = item.profileId)
    }

    fun clearArchivedTabs() {
        val pid = activeProfileId
        _archivedTabs.value = _archivedTabs.value.filterNot { it.profileId == pid }
        BgExecutors.io.execute { store.writeArchive(_archivedTabs.value) }
    }

    fun saveThumbnail(tabId: String, bitmap: Bitmap) {
        val rec = _tabs.value.firstOrNull { it.id == tabId }
        if (rec == null || rec.isPrivate ||
            rec.url == "about:blank" || rec.url == "about:empty" ||
            UrlParser.isExtensionPage(rec.url)
        ) {
            if (!bitmap.isRecycled) bitmap.recycle()
            return
        }
        thumbnails.writeAsync(tabId, bitmap)
    }

    private fun evictTabState(tabId: String, deleteDiskState: Boolean) {
        _webAppManifests.value = _webAppManifests.value - tabId
        pageFaviconCandidates.remove(tabId)
        onTabThemeClosed(tabId)
        themeResolver?.onTabClosed(tabId)
        bottomBarStore?.onTabClosed(tabId)
        translationController?.onTabClosed(tabId)
        blurredThumbnails?.evict(tabId)
        thumbnails.deleteAsync(tabId)
        engine.cancelPromptsForTab(tabId)
        _runtimeStates.value = _runtimeStates.value - tabId
        latestStates.remove(tabId)
        loadGenerations.remove(tabId)
        freshTabIds.remove(tabId)
        progressShowRunnables.remove(tabId)?.let { mainHandler.removeCallbacks(it) }
        progressCancelRunnables.remove(tabId)?.let { mainHandler.removeCallbacks(it) }
        progressFinishRunnables.remove(tabId)?.let { mainHandler.removeCallbacks(it) }
        progressWatchdogRunnables.remove(tabId)?.let { mainHandler.removeCallbacks(it) }
        progressMachine.onTabClosed(tabId)
        cancelPendingSuspend(tabId)
        formDataProtectedTabs.remove(tabId)
        lastCommittedUrls.remove(tabId)
        uncommittedPopupParents.remove(tabId)
        popupOpenerParents.remove(tabId)
        if (deleteDiskState) {
            BgExecutors.io.execute { store.deleteState(tabId) }
        }
    }

    fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
        persistRunnable = null
        pendingCloses.values.forEach { runCatching { it.session?.close() } }
        pendingCloses.clear()
        liveSessions.values.forEach { runCatching { it.close() } }
        liveSessions.clear()
        formCheckInFlight.clear()
        pendingSuspendFlushes.clear()
        formDataProtectedTabs.clear()
        lastCommittedUrls.clear()
        uncommittedPopupParents.clear()
        popupOpenerParents.clear()
    }

    /**
     * Single desktop-mode command path: persists the per-tab flag
     * (non-private tabs to disk via TabStore, private in memory only)
     * and drives the live session when one exists.
     */
    fun setTabDesktopMode(tabId: String, enabled: Boolean): Boolean {
        val rec = _tabs.value.firstOrNull { it.id == tabId } ?: return false
        if (UrlParser.isExtensionPage(rec.url)) return false
        rec.desktopMode = enabled
        if (!rec.isPrivate) {
            BgExecutors.io.execute { store.writeTabs(_tabs.value, _selectedTabId.value) }
        }
        val session = liveSessions[tabId]
        return if (session != null) {
            val applied = runCatching { session.setDesktopMode(enabled) }.getOrDefault(false)
            if (!applied) {
                rec.desktopMode = !enabled
                if (!rec.isPrivate) {
                    BgExecutors.io.execute { store.writeTabs(_tabs.value, _selectedTabId.value) }
                }
            }
            applied
        } else {
            // No live session yet (lazy restore): flag applies on open.
            true
        }
    }

    private fun openLiveSession(rec: TabRecord): EngineTabSession {
        val ctxId = if (rec.isPrivate) {
            null
        } else {
            profileContextIdResolver(rec.profileId)?.trim()?.takeIf { it.isNotEmpty() } ?: rec.profileId
        }
        val session = engine.createSession(rec.id, rec.isPrivate, this, ctxId)
        val defaultDesktop = settings.state.value.effectiveDesktopByDefault(smallestScreenWidthDpProvider())
        val wantDesktop = !UrlParser.isExtensionPage(rec.url) &&
            (rec.desktopMode || defaultDesktop)
        if (wantDesktop) {
            // Apply before restore/load; no reload needed on a fresh session.
            session.setDesktopMode(true, reloadPage = false)
            if (defaultDesktop && !rec.desktopMode) {
                rec.desktopMode = true
            }
        }
        val expectedGen = (loadGenerations[rec.id] ?: 0L) + 1L
        loadGenerations[rec.id] = expectedGen
        val isFresh = freshTabIds.remove(rec.id)
        val cached = if (isFresh) null else latestStates[rec.id]
        val isBlankStart = rec.url == "about:blank" || rec.url == "about:empty"
        val allowData = rec.url.startsWith("data:", ignoreCase = true)
        if (!isBlankStart) {
            session.seedRestoredUrl(rec.url)
        }
        if (cached != null) {
            session.restoreState(cached)
        } else if (isFresh || rec.isPrivate) {
            if (!isBlankStart) {
                session.load(rec.url, allowDataUri = allowData)
            }
        } else {
            BgExecutors.io.execute {
                val diskState = store.readState(rec.id)
                mainHandler.post {
                    if (loadGenerations[rec.id] != expectedGen || liveSessions[rec.id] !== session) return@post
                    if (diskState != null) {
                        latestStates[rec.id] = diskState
                        session.restoreState(diskState)
                    } else if (!isBlankStart) {
                        session.load(rec.url, allowDataUri = allowData)
                    }
                }
            }
        }
        return session
    }

    override fun onPageLoadEvent(tabId: String, event: PageLoadEvent) {
        val next = progressMachine.onEvent(tabId, event)
        if (event.kind == com.etched.browser.engineapi.PageLoadEventKind.CRASH_OR_KILL) {
            val currentMap = _runtimeStates.value
            val prev = currentMap[tabId]
            if (prev != null && prev.hasFirstContentfulPaint &&
                !com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(prev.url)
            ) {
                _runtimeStates.value = currentMap + (tabId to prev.copy(hasFirstContentfulPaint = false))
            }
        }
        applyLoadProgress(tabId, next)
        progressDebugObserver?.invoke(tabId, event, tabId == _selectedTabId.value, next)
    }

    private fun applyLoadProgress(tabId: String, next: TabLoadProgress) {
        if (next.phase != LoadProgressPhase.LOADING || next.visible) {
            progressShowRunnables.remove(tabId)?.let { mainHandler.removeCallbacks(it) }
        }
        val currentMap = _runtimeStates.value
        val prev = currentMap[tabId] ?: TabRuntimeState(tabId = tabId)
        val loading = next.phase == LoadProgressPhase.LOADING
        if (prev.loadProgress == next && prev.isLoading == loading && prev.progress == next.progress) return
        _runtimeStates.value = currentMap + (
            tabId to prev.copy(
                loadProgress = next,
                isLoading = loading,
                progress = next.progress,
            )
        )
    }

    override fun onStateChanged(tabId: String, updater: (TabRuntimeState) -> TabRuntimeState) {
        val currentMap = _runtimeStates.value
        val prev = currentMap[tabId] ?: TabRuntimeState(tabId = tabId)
        val updated = updater(prev)
        val next = if (!updated.hasFirstContentfulPaint &&
            (updated.errorMessage != null || com.etched.browser.engineapi.StartupStateResolver.isBlankStartUrl(updated.url))
        ) {
            updated.copy(hasFirstContentfulPaint = true)
        } else {
            updated
        }
        _runtimeStates.value = currentMap + (tabId to next)
        if (prev.isMediaPlaying != next.isMediaPlaying) {
            updateSessionPriorities()
        }
        if (!prev.hasFirstContentfulPaint && next.hasFirstContentfulPaint && tabId == _selectedTabId.value) {
            onFirstContentPaint()
        }

        _tabs.value.firstOrNull { it.id == tabId }?.let { rec ->
            val changed = rec.url != next.url || rec.title != next.title
            rec.url = next.url
            rec.title = next.title
            if (changed) schedulePersistTabs()
            if (!rec.isPrivate && !next.isLoading && !UrlParser.isExcludedFromHistory(next.url)) {
                val visitProfileId = rec.profileId
                BgExecutors.io.execute { onVisitRecorded(visitProfileId, next.url, next.title) }
            }
        }
    }

    override fun onSessionStateSerialized(tabId: String, serializedState: String) {
        val rec = _tabs.value.firstOrNull { it.id == tabId }
        if (rec?.isPrivate == true) return
        latestStates[tabId] = serializedState
        BgExecutors.io.execute { store.writeState(tabId, serializedState) }
        val pending = pendingSuspendFlushes[tabId]
        if (pending != null) {
            finalizePendingSuspend(tabId, pending.session, fromFlushCallback = true)
        }
    }

    override fun onFirstContentfulPaint(tabId: String) {
        val currentMap = _runtimeStates.value
        val prev = currentMap[tabId]
        if (prev != null && !prev.hasFirstContentfulPaint) {
            _runtimeStates.value = currentMap + (tabId to prev.copy(hasFirstContentfulPaint = true))
        }
        val rec = _tabs.value.firstOrNull { it.id == tabId }
        if (rec != null) {
            themeResolver?.onFirstContentfulPaint(tabId, rec.url, rec.isPrivate)
        }
        if (tabId == _selectedTabId.value) {
            onFirstContentPaint()
        }
    }

    override val supportsNewTabSessions: Boolean = true

    override fun onNewTabSession(
        url: String,
        isPrivate: Boolean,
        parentTabId: String,
        session: EngineTabSession,
    ): Boolean {
        val parentProfileId = _tabs.value.firstOrNull { it.id == parentTabId }?.profileId
            ?: profileIdForContextIdResolver(session.contextId)
            ?: activeProfileId
        val profileId = if (isPrivate) {
            com.etched.browser.engineapi.DEFAULT_PROFILE_ID
        } else {
            requireProfileId(parentProfileId)
        }
        val id = session.tabId
        val rec = TabRecord(
            id = id,
            url = "about:blank",
            title = "",
            lastActiveEpochMs = System.currentTimeMillis(),
            isPrivate = isPrivate,
            profileId = profileId,
        )
        liveSessions[id] = session
        uncommittedPopupParents[id] = parentTabId
        popupOpenerParents[id] = parentTabId
        _tabs.value = _tabs.value + rec
        _runtimeStates.value = _runtimeStates.value + (
            id to TabRuntimeState(
                tabId = id,
                url = "about:blank",
                title = "",
                isPrivate = isPrivate,
            )
        )
        if (Looper.getMainLooper() != null) {
            mainHandler.post {
                val cur = _tabs.value.firstOrNull { it.id == id } ?: return@post
                if (cur.isPrivate || cur.profileId == activeProfileId) {
                    selectTab(id)
                }
            }
        } else {
            val cur = _tabs.value.firstOrNull { it.id == id }
            if (cur != null && (cur.isPrivate || cur.profileId == activeProfileId)) {
                selectTab(id)
            }
        }
        schedulePersistTabs()
        return true
    }

    fun isUncommittedPopupTab(tabId: String): Boolean = uncommittedPopupParents.containsKey(tabId)

    fun popupParentTabId(tabId: String): String? = uncommittedPopupParents[tabId]

    fun closeTransientPopupTab(tabId: String) {
        if (!uncommittedPopupParents.containsKey(tabId)) return
        cancelPendingSuspend(tabId)
        val list = _tabs.value
        if (list.size <= 1) return
        val rec = list.firstOrNull { it.id == tabId } ?: return
        val parentId = uncommittedPopupParents.remove(tabId)
        popupOpenerParents.remove(tabId)
        val remaining = list.filterNot { it.id == tabId }
        _tabs.value = remaining
        val live = liveSessions.remove(tabId)
        if (_selectedTabId.value == tabId) {
            engine.detachSession()
            val next = parentId?.let { pid -> remaining.firstOrNull { it.id == pid } }
                ?: ProfileTabRules.nextTabAfterClose(remaining, rec)
            if (next != null) {
                selectTab(next.id)
            }
        }
        live?.close()
        evictTabState(tabId, deleteDiskState = true)
        schedulePersistTabs()
    }

    override fun onTabCloseRequested(tabId: String) {
        val parentId = popupOpenerParents.remove(tabId) ?: return
        cancelPendingSuspend(tabId)
        uncommittedPopupParents.remove(tabId)
        val list = _tabs.value
        if (list.size <= 1) return
        val rec = list.firstOrNull { it.id == tabId } ?: return
        val remaining = list.filterNot { it.id == tabId }
        _tabs.value = remaining
        val live = liveSessions.remove(tabId)
        engine.cancelPromptsForTab(tabId)
        if (_selectedTabId.value == tabId) {
            engine.detachSession()
            val next = remaining.firstOrNull { it.id == parentId }
                ?: ProfileTabRules.nextTabAfterClose(remaining, rec)
            if (next != null) {
                selectTab(next.id)
            }
        }
        live?.close()
        evictTabState(tabId, deleteDiskState = true)
        schedulePersistTabs()
    }

    override fun onOpenNewTab(url: String, isPrivate: Boolean) {
        openNewTab(url, isPrivate, source = InputSource.WEB_NAVIGATION)
    }

    override fun onOpenExtensionTab(url: String, isPrivate: Boolean) {
        openNewTab(url, isPrivate, source = InputSource.EXTENSION)
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    override fun onExtensionNewTabSession(
        url: String,
        isPrivate: Boolean,
        active: Boolean,
        pinned: Boolean,
        session: EngineTabSession,
    ) {
        val sessionProfileId = if (isPrivate) {
            com.etched.browser.engineapi.DEFAULT_PROFILE_ID
        } else {
            val fromCtx = session.contextId?.let { profileIdForContextIdResolver(it) }?.trim()?.takeIf { it.isNotEmpty() }
            fromCtx ?: requireProfileId(activeProfileId)
        }
        runOnMain {
            val id = session.tabId
            val cleanUrl = url.ifBlank { "about:blank" }
            val title = if (cleanUrl == "about:blank") "New Tab" else UrlParser.displayHost(cleanUrl)
            val rec = TabRecord(
                id = id,
                url = cleanUrl,
                title = title,
                lastActiveEpochMs = System.currentTimeMillis(),
                pinned = pinned,
                isPrivate = isPrivate,
                profileId = sessionProfileId,
            )
            liveSessions[id] = session
            _tabs.value = _tabs.value + rec
            _runtimeStates.value = _runtimeStates.value + (
                id to TabRuntimeState(
                    tabId = id,
                    url = cleanUrl,
                    title = title,
                    isPrivate = isPrivate,
                )
            )
            if (active && (isPrivate || sessionProfileId == activeProfileId)) {
                if (Looper.getMainLooper() != null) {
                    mainHandler.post {
                        val cur = _tabs.value.firstOrNull { it.id == id } ?: return@post
                        if (cur.isPrivate || cur.profileId == activeProfileId) {
                            selectTab(id)
                        }
                    }
                } else {
                    val cur = _tabs.value.firstOrNull { it.id == id }
                    if (cur != null && (cur.isPrivate || cur.profileId == activeProfileId)) {
                        selectTab(id)
                    }
                }
            }
            schedulePersistTabs()
        }
    }

    override fun onExtensionCloseTab(tabId: String) {
        runOnMain {
            closeTab(tabId)
        }
    }

    override fun onExtensionUpdateTab(
        tabId: String,
        update: com.etched.browser.engineapi.ExtensionTabUpdate,
    ) {
        runOnMain {
            val rec = _tabs.value.firstOrNull { it.id == tabId } ?: return@runOnMain
            if (update.pinned != null && rec.pinned != update.pinned) {
                togglePinTab(tabId)
            }
            val nextUrl = update.url?.trim()
            if (!nextUrl.isNullOrEmpty()) {
                val classified = UrlParser.classify(nextUrl, currentSearchEngine(rec.isPrivate), InputSource.EXTENSION)
                if (classified is UrlClassification.Url) {
                    loadUrlInTab(tabId, classified.url)
                }
            }
            if (update.active == true) {
                selectTab(tabId)
            }
        }
    }

    override fun onDownloadRequested(url: String, fileName: String, totalBytes: Long) {
        onDownload(url, fileName, totalBytes)
    }

    override fun onExternalDownload(request: com.etched.browser.engineapi.ExternalDownloadRequest) {
        mainHandler.post { onExternalDownloadCallback(request) }
    }

    override fun onLinkLongPress(request: LinkPeekRequest) {
        mainHandler.post { onLinkLongPressCallback(request) }
    }

    override fun shouldAllowTopLevelNavigation(tabId: String, url: String, isRedirect: Boolean): Boolean {
        val tab = _tabs.value.firstOrNull { it.id == tabId }
        val profileId = tab?.profileId ?: activeProfileId
        if (isWebsiteBlocked(url, profileId)) {
            val host = com.etched.browser.browser.blocker.WebsiteBlockerPolicy.extractHost(url) ?: url
            onWebsiteBlockedCallback(tabId, host)
            return false
        }
        return true
    }

    override fun onNavigationBlocked(
        tabId: String,
        event: com.etched.browser.engineapi.BlockedNavigationEvent,
    ) {
        mainHandler.post {
            if (_selectedTabId.value == tabId) {
                onNavigationBlockedCallback(tabId, event)
            }
        }
    }

    fun allowBlockedNavigation(
        tabId: String,
        event: com.etched.browser.engineapi.BlockedNavigationEvent,
    ) {
        val tab = _tabs.value.firstOrNull { it.id == tabId }
        when (event.kind) {
            com.etched.browser.engineapi.BlockedNavigationKind.POPUP -> {
                openNewTab(
                    event.url,
                    isPrivate = tab?.isPrivate ?: false,
                    profileId = tab?.profileId ?: activeProfileId,
                )
            }
            com.etched.browser.engineapi.BlockedNavigationKind.REDIRECT -> {
                val session = liveSessions[tabId]
                if (session != null) {
                    session.allowBlockedRedirect(event.url)
                } else if (tab != null) {
                    selectTab(tabId)
                    loadInTab(tabId, event.url)
                }
            }
        }
    }

    override fun onWebAppManifest(
        tabId: String,
        pageUrl: String,
        isPrivate: Boolean,
        manifestJson: String,
    ) {
        if (isPrivate) return
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        if (tab.isPrivate) return
        val validated = WebAppManifestValidator.validate(manifestJson, pageUrl, tab.title) ?: return
        if (!validated.isInstallable) return
        _webAppManifests.value = _webAppManifests.value + (tabId to validated)
    }

    override fun onFaviconCandidates(
        tabId: String,
        pageUrl: String,
        isPrivate: Boolean,
        candidates: List<com.etched.browser.engineapi.FaviconCandidate>,
    ) {
        val rec = _tabs.value.firstOrNull { it.id == tabId }
        val effectivePrivate = rec?.isPrivate ?: isPrivate
        if (!effectivePrivate && candidates.isNotEmpty()) {
            pageFaviconCandidates[tabId] = candidates.take(16)
        }
        faviconStore?.onCandidatesDiscovered(
            pageUrl = pageUrl,
            candidates = candidates,
            isPrivate = effectivePrivate,
            profileId = rec?.profileId ?: activeProfileId,
        )
    }

    private fun currentSearchEngine(isPrivate: Boolean): SearchEngine =
        settings.state.value.resolveSearchEngine(isPrivate)

    fun defaultNewTabUrl(): String = when (settings.state.value.newTabBehavior) {
        NewTabBehavior.START_PAGE -> "about:blank"
        NewTabBehavior.BLANK -> "about:empty"
    }

    data class TabSnapshotRestoreResult(
        val restoredCount: Int,
        val skippedUnknownProfileCount: Int = 0,
        val unknownProfileIds: Set<String> = emptySet(),
    )

    /**
     * Reopens synced non-private tabs lazily (records only, no GeckoSession opened until tapped).
     * Requires an explicit [profileId] and scopes deduplication strictly to that profile.
     * Returns the number of tabs added.
     */
    fun restoreTabsLazily(
        tabsToRestore: List<com.etched.browser.browser.sync.SyncOpenTab>,
        profileId: String,
    ): Int {
        val targetProfileId = requireProfileId(profileId)
        if (tabsToRestore.isEmpty()) return 0
        val existingUrls = _tabs.value
            .filter { !it.isPrivate && it.profileId == targetProfileId }
            .mapTo(HashSet()) { it.url }
        val newRecords = ArrayList<TabRecord>()
        val newRuntime = LinkedHashMap<String, TabRuntimeState>(_runtimeStates.value)
        for (item in tabsToRestore.take(com.etched.browser.browser.sync.SyncConstants.MAX_OPEN_TABS)) {
            if (!com.etched.browser.browser.sync.SyncIds.isAllowedSyncUrl(item.url)) continue
            if (!existingUrls.add(item.url)) continue
            val rec = TabRecord(
                id = UUID.randomUUID().toString(),
                url = item.url,
                title = item.title.ifBlank { UrlParser.displayHost(item.url) },
                lastActiveEpochMs = item.lastActiveMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
                pinned = false,
                isPrivate = false,
                profileId = targetProfileId,
            )
            newRecords.add(rec)
            newRuntime[rec.id] = TabRuntimeState(
                tabId = rec.id,
                url = rec.url,
                title = rec.title,
                isPrivate = false,
            )
        }
        if (newRecords.isEmpty()) return 0
        _tabs.value = _tabs.value + newRecords
        _runtimeStates.value = newRuntime
        lastNonPrivateTabsSignature = computeNonPrivateTabsSignature(_tabs.value)
        schedulePersistTabs()
        return newRecords.size
    }

    /**
     * Imports non-private lazy tabs (e.g. from Zen Sync) preserving [TabRecord.spaceId],
     * [TabRecord.folderId], [TabRecord.pinned], and [TabRecord.profileId].
     */
    fun importLazyTabs(records: List<TabRecord>): Int {
        if (records.isEmpty()) return 0
        val existingKeys = _tabs.value
            .filter { !it.isPrivate }
            .mapTo(HashSet()) { Triple(it.profileId, it.spaceId, it.url) }
        val newRecords = ArrayList<TabRecord>()
        val newRuntime = LinkedHashMap<String, TabRuntimeState>(_runtimeStates.value)
        for (item in records.take(com.etched.browser.browser.sync.SyncConstants.MAX_OPEN_TABS)) {
            if (item.isPrivate) continue
            if (item.profileId.isBlank()) continue
            if (!com.etched.browser.browser.sync.SyncIds.isAllowedSyncUrl(item.url)) continue
            val key = Triple(item.profileId, item.spaceId, item.url)
            if (!existingKeys.add(key)) continue
            val rec = item.copy(
                id = item.id.ifBlank { UUID.randomUUID().toString() },
                title = item.title.ifBlank { UrlParser.displayHost(item.url) },
                lastActiveEpochMs = item.lastActiveEpochMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
                isPrivate = false,
            )
            newRecords.add(rec)
            newRuntime[rec.id] = TabRuntimeState(
                tabId = rec.id,
                url = rec.url,
                title = rec.title,
                isPrivate = false,
            )
        }
        if (newRecords.isEmpty()) return 0
        _tabs.value = _tabs.value + newRecords
        _runtimeStates.value = newRuntime
        lastNonPrivateTabsSignature = computeNonPrivateTabsSignature(_tabs.value)
        schedulePersistTabs()
        return newRecords.size
    }

    /**
     * Restores a complete per-device open-tab snapshot across all profiles in exact order,
     * preserving pinned, desktopMode, and active tab flags. All non-active tabs remain lazy
     * (no live GeckoSession created until selected). Replaces an initial lone blank tab.
     */
    fun restoreFullTabsSnapshot(
        tabsToRestore: List<com.etched.browser.browser.sync.BackupTabEntry>,
        knownProfileIds: Set<String> = setOf(com.etched.browser.engineapi.DEFAULT_PROFILE_ID),
        restoredActiveProfileId: String = activeProfileId,
        replaceMode: Boolean = false,
    ): Int = restoreFullTabsSnapshotDetailed(
        tabsToRestore = tabsToRestore,
        knownProfileIds = knownProfileIds,
        restoredActiveProfileId = restoredActiveProfileId,
        replaceMode = replaceMode,
    ).restoredCount

    fun restoreFullTabsSnapshotDetailed(
        tabsToRestore: List<com.etched.browser.browser.sync.BackupTabEntry>,
        knownProfileIds: Set<String> = setOf(com.etched.browser.engineapi.DEFAULT_PROFILE_ID),
        restoredActiveProfileId: String = activeProfileId,
        replaceMode: Boolean = false,
    ): TabSnapshotRestoreResult {
        if (tabsToRestore.isEmpty() && !replaceMode) return TabSnapshotRestoreResult(0)
        val sorted = tabsToRestore
            .sortedBy { it.order }
            .filter {
                com.etched.browser.browser.sync.SyncIds.isAllowedSyncUrl(it.url) ||
                    it.url == "about:blank"
            }
            .take(com.etched.browser.browser.sync.DeviceBackupSnapshot.MAX_TABS)
        if (sorted.isEmpty() && !replaceMode) return TabSnapshotRestoreResult(0)

        val currentNonPrivate = _tabs.value.filter { !it.isPrivate }
        val isFreshLoneBlank = currentNonPrivate.size == 1 &&
            (currentNonPrivate[0].url == "about:blank" || currentNonPrivate[0].url == "about:empty")
        val existingPrivate = _tabs.value.filter { it.isPrivate }
        val keptBase = if (replaceMode || isFreshLoneBlank) {
            currentNonPrivate.forEach { oldTab ->
                liveSessions.remove(oldTab.id)?.close()
                evictTabState(oldTab.id, deleteDiskState = true)
            }
            existingPrivate
        } else {
            _tabs.value
        }

        val seenByProfile = keptBase
            .filter { !it.isPrivate }
            .mapTo(HashSet()) { "${it.profileId}|${it.url}" }
        val newRecords = ArrayList<TabRecord>(sorted.size)
        val newRuntime = LinkedHashMap<String, TabRuntimeState>(_runtimeStates.value)
        var targetActiveId: String? = null
        var firstRestoredInActiveProfile: String? = null
        var skippedUnknown = 0
        val unknownIds = LinkedHashSet<String>()

        for (item in sorted) {
            val pid = item.profileId.trim()
            if (pid.isEmpty() || pid !in knownProfileIds) {
                skippedUnknown++
                if (pid.isNotEmpty()) unknownIds.add(pid)
                continue
            }
            val key = "$pid|${item.url}"
            if (item.url != "about:blank" && !seenByProfile.add(key)) continue
            val rec = TabRecord(
                id = UUID.randomUUID().toString(),
                url = item.url,
                title = item.title.ifBlank {
                    if (item.url == "about:blank") "New Tab" else UrlParser.displayHost(item.url)
                },
                lastActiveEpochMs = item.lastActiveMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
                pinned = item.pinned,
                isPrivate = false,
                desktopMode = item.desktopMode,
                profileId = pid,
                spaceId = item.spaceId,
                folderId = item.folderId,
            )
            newRecords.add(rec)
            newRuntime[rec.id] = TabRuntimeState(
                tabId = rec.id,
                url = rec.url,
                title = rec.title,
                isPrivate = false,
                desktopMode = item.desktopMode,
            )
            if (item.isActive && pid == restoredActiveProfileId && targetActiveId == null) {
                targetActiveId = rec.id
            }
            if (pid == restoredActiveProfileId && firstRestoredInActiveProfile == null) {
                firstRestoredInActiveProfile = rec.id
            }
        }
        val effectiveActivePid = restoredActiveProfileId.takeIf { it in knownProfileIds }
            ?: com.etched.browser.engineapi.DEFAULT_PROFILE_ID
        if (newRecords.isEmpty()) {
            if (replaceMode) {
                val blank = TabRecord(
                    id = UUID.randomUUID().toString(),
                    url = "about:blank",
                    title = "New Tab",
                    lastActiveEpochMs = System.currentTimeMillis(),
                    isPrivate = false,
                    profileId = effectiveActivePid,
                )
                val updatedRuntime = LinkedHashMap<String, TabRuntimeState>(_runtimeStates.value)
                updatedRuntime[blank.id] = TabRuntimeState(tabId = blank.id, url = blank.url, title = blank.title, isPrivate = false)
                _tabs.value = keptBase + blank
                _runtimeStates.value = updatedRuntime
                activeProfileId = effectiveActivePid
                _selectedTabId.value = blank.id
                lastNonPrivateTabsSignature = computeNonPrivateTabsSignature(_tabs.value)
                schedulePersistTabs()
            }
            return TabSnapshotRestoreResult(0, skippedUnknown, unknownIds)
        }

        val existingInActiveProfile = keptBase.lastOrNull { !it.isPrivate && it.profileId == effectiveActivePid }?.id
        var nextSelected = targetActiveId ?: firstRestoredInActiveProfile ?: existingInActiveProfile
        if (nextSelected == null) {
            val blank = TabRecord(
                id = UUID.randomUUID().toString(),
                url = "about:blank",
                title = "New Tab",
                lastActiveEpochMs = System.currentTimeMillis(),
                isPrivate = false,
                profileId = effectiveActivePid,
            )
            newRecords.add(blank)
            newRuntime[blank.id] = TabRuntimeState(tabId = blank.id, url = blank.url, title = blank.title, isPrivate = false)
            nextSelected = blank.id
        }

        _tabs.value = keptBase + newRecords
        _runtimeStates.value = newRuntime
        activeProfileId = effectiveActivePid
        _selectedTabId.value = nextSelected
        lastNonPrivateTabsSignature = computeNonPrivateTabsSignature(_tabs.value)
        schedulePersistTabs()
        return TabSnapshotRestoreResult(newRecords.size, skippedUnknown, unknownIds)
    }

    /**
     * Restores recently closed non-private tabs per profile without duplicates.
     */
    fun restoreClosedTabsSnapshot(
        items: List<com.etched.browser.browser.sync.BackupClosedTabEntry>,
        knownProfileIds: Set<String> = setOf(com.etched.browser.engineapi.DEFAULT_PROFILE_ID),
        replaceMode: Boolean = false,
    ): Int = restoreClosedTabsSnapshotDetailed(
        items = items,
        knownProfileIds = knownProfileIds,
        replaceMode = replaceMode,
    ).restoredCount

    fun restoreClosedTabsSnapshotDetailed(
        items: List<com.etched.browser.browser.sync.BackupClosedTabEntry>,
        knownProfileIds: Set<String> = setOf(com.etched.browser.engineapi.DEFAULT_PROFILE_ID),
        replaceMode: Boolean = false,
    ): TabSnapshotRestoreResult {
        if (items.isEmpty()) {
            if (replaceMode) {
                _closedTabs.value = emptyList()
            }
            return TabSnapshotRestoreResult(0)
        }
        val existingKeys = if (replaceMode) {
            HashSet()
        } else {
            _closedTabs.value.mapTo(HashSet()) { "${it.record.profileId}|${it.record.url}" }
        }
        val additions = ArrayList<ClosedTabRecord>()
        var skippedUnknown = 0
        val unknownIds = LinkedHashSet<String>()
        for (item in items.take(com.etched.browser.browser.sync.DeviceBackupSnapshot.MAX_CLOSED_TABS)) {
            if (!com.etched.browser.browser.sync.SyncIds.isAllowedSyncUrl(item.url)) continue
            val pid = item.profileId.trim()
            if (pid.isEmpty() || pid !in knownProfileIds) {
                skippedUnknown++
                if (pid.isNotEmpty()) unknownIds.add(pid)
                continue
            }
            if (!existingKeys.add("$pid|${item.url}")) continue
            additions.add(
                ClosedTabRecord(
                    record = TabRecord(
                        id = item.id.ifBlank { UUID.randomUUID().toString() },
                        url = item.url,
                        title = item.title.ifBlank { UrlParser.displayHost(item.url) },
                        lastActiveEpochMs = item.closedAtMs,
                        isPrivate = false,
                        profileId = pid,
                    ),
                    sessionState = null,
                    closedAtEpochMs = item.closedAtMs,
                ),
            )
        }
        if (additions.isEmpty()) {
            if (replaceMode) _closedTabs.value = emptyList()
            return TabSnapshotRestoreResult(0, skippedUnknown, unknownIds)
        }
        _closedTabs.value = if (replaceMode) {
            additions.take(100)
        } else {
            (additions + _closedTabs.value).take(100)
        }
        return TabSnapshotRestoreResult(additions.size, skippedUnknown, unknownIds)
    }

    fun switchActiveProfile(profileId: String) {
        activeProfileId = profileId
        val target = ProfileTabRules.targetTabForProfileSwitch(_tabs.value, profileId)
        if (target != null) {
            selectTab(target.id)
        } else {
            openNewTab(defaultNewTabUrl(), isPrivate = false)
        }
    }

    /** Closes and removes all non-private tabs owned by [profileId] and deletes their saved states. */
    fun purgeProfileTabs(profileId: String) {
        if (profileId == com.etched.browser.engineapi.DEFAULT_PROFILE_ID) return
        val toClose = _tabs.value.filter { !it.isPrivate && it.profileId == profileId }
        val toCloseIds = toClose.map { it.id }.toSet()
        for (rec in toClose) {
            liveSessions.remove(rec.id)?.close()
            evictTabState(rec.id, deleteDiskState = true)
        }
        _tabs.value = _tabs.value.filterNot { it.id in toCloseIds }
        val removedClosed = _closedTabs.value.filter { it.record.profileId == profileId }
        if (removedClosed.isNotEmpty()) {
            BgExecutors.io.execute { removedClosed.forEach { store.deleteState(it.record.id) } }
        }
        _closedTabs.value = _closedTabs.value.filterNot { it.record.profileId == profileId }
        _archivedTabs.value = _archivedTabs.value.filterNot { it.profileId == profileId }
        if (_undoBannerTab.value?.profileId == profileId) _undoBannerTab.value = null
        BgExecutors.io.execute { store.writeArchive(_archivedTabs.value) }
        if (activeProfileId == profileId) {
            switchActiveProfile(com.etched.browser.engineapi.DEFAULT_PROFILE_ID)
        } else if (_selectedTabId.value in toCloseIds) {
            val fallback = _tabs.value.lastOrNull { !it.isPrivate && it.profileId == activeProfileId }
            if (fallback != null) selectTab(fallback.id) else openNewTab(defaultNewTabUrl(), isPrivate = false, profileId = activeProfileId)
        }
        schedulePersistTabs()
        persistClosedAsync()
    }

    private fun computeNonPrivateTabsSignature(list: List<TabRecord>): String = buildString {
        for (t in list) {
            if (!t.isPrivate &&
                t.profileId == com.etched.browser.engineapi.DEFAULT_PROFILE_ID &&
                com.etched.browser.browser.sync.SyncIds.isAllowedSyncUrl(t.url)
            ) {
                append(t.url).append('\u0000').append(t.title).append('\n')
            }
        }
    }

    private fun schedulePersistTabs() {
        persistRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            val snapshotTabs = _tabs.value.map { it.copy() }
            val selected = _selectedTabId.value
            val sig = computeNonPrivateTabsSignature(snapshotTabs)
            val tabsChanged = sig != lastNonPrivateTabsSignature
            if (tabsChanged) lastNonPrivateTabsSignature = sig
            BgExecutors.io.execute { store.writeTabs(snapshotTabs, selected) }
            if (tabsChanged) onNonPrivateTabsChanged?.invoke()
        }
        persistRunnable = r
        mainHandler.postDelayed(r, 400L)
    }

    private fun persistClosedAsync() {
        val snapshot = _closedTabs.value.toList()
        BgExecutors.io.execute { store.writeClosed(snapshot) }
    }

    private fun newRecord(
        url: String,
        title: String,
        isPrivate: Boolean,
        profileId: String,
    ): TabRecord = TabRecord(
        id = UUID.randomUUID().toString(),
        url = url,
        title = title,
        lastActiveEpochMs = System.currentTimeMillis(),
        pinned = false,
        isPrivate = isPrivate,
        profileId = if (isPrivate) com.etched.browser.engineapi.DEFAULT_PROFILE_ID else requireProfileId(profileId),
    )

    companion object {
        private const val UNDO_WINDOW_MS = 6000L
        private const val SUSPEND_FLUSH_TIMEOUT_MS = 1_500L
    }
}
