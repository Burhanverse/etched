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
import com.etched.browser.engineapi.LinkPeekRequest
import com.etched.browser.engineapi.SearchEngine
import com.etched.browser.engineapi.TabRecord
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.engineapi.UrlParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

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
    private val onVisitRecorded: (url: String, title: String) -> Unit = { _, _ -> },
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
    private val onNavigationSettledTrigger: (tabId: String, url: String) -> Unit = { _, _ -> },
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

    private val _tabs = MutableStateFlow<List<TabRecord>>(emptyList())
    val tabs: StateFlow<List<TabRecord>> = _tabs.asStateFlow()

    private val _selectedTabId = MutableStateFlow<String?>(null)
    val selectedTabId: StateFlow<String?> = _selectedTabId.asStateFlow()

    private val _runtimeStates = MutableStateFlow<Map<String, TabRuntimeState>>(emptyMap())
    val runtimeStates: StateFlow<Map<String, TabRuntimeState>> = _runtimeStates.asStateFlow()

    private val _closedTabs = MutableStateFlow<List<ClosedTabRecord>>(emptyList())
    val closedTabs: StateFlow<List<ClosedTabRecord>> = _closedTabs.asStateFlow()

    private val _archivedTabs = MutableStateFlow<List<ArchivedTabRecord>>(emptyList())
    val archivedTabs: StateFlow<List<ArchivedTabRecord>> = _archivedTabs.asStateFlow()

    private val _undoBannerTab = MutableStateFlow<TabRecord?>(null)
    val undoBannerTab: StateFlow<TabRecord?> = _undoBannerTab.asStateFlow()

    private var persistRunnable: Runnable? = null

    fun loadInitialSnapshotAsync(onSnapshotReady: (TabRecord?) -> Unit) {
        BgExecutors.io.execute {
            Trace.beginSection("etched.tab.restore")
            val snap = store.readSnapshot()
            val tabs = if (!settings.state.value.restoreTabsOnLaunch || snap.tabs.isEmpty()) {
                listOf(newRecord(defaultNewTabUrl(), "New Tab", isPrivate = false))
            } else {
                snap.tabs
            }
            val selectedId = snap.selectedTabId?.takeIf { id -> tabs.any { it.id == id } }
                ?: tabs.first().id

            mainHandler.post {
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
                    )
                }
                _runtimeStates.value = map
                onSnapshotReady(tabs.firstOrNull { it.id == selectedId })
                Trace.endSection()
            }
        }
    }

    fun attachSelectedIfReady() {
        if (!engine.isStarted || !engine.isMainViewReady) return
        val id = _selectedTabId.value ?: return
        selectTab(id)
    }

    fun selectTab(tabId: String) {
        val prevId = _selectedTabId.value
        _selectedTabId.value = tabId
        engine.setSelectedTabForPrompts(tabId)
        val rec = _tabs.value.firstOrNull { it.id == tabId } ?: return
        rec.lastActiveEpochMs = System.currentTimeMillis()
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
        }
    }

    fun openNewTab(url: String = defaultNewTabUrl(), isPrivate: Boolean = false): String {
        val parsed = if (url == "about:blank" || url == "about:empty") url else UrlParser.parseOrSearch(url, currentSearchEngine())
        val rec = newRecord(parsed, if (parsed.startsWith("about:")) "New Tab" else UrlParser.displayHost(parsed), isPrivate)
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
        selectTab(rec.id)
        schedulePersistTabs()
        return rec.id
    }

    fun navigateCurrent(rawInput: String) {
        val id = _selectedTabId.value ?: openNewTab("about:blank", false)
        val url = UrlParser.parseOrSearch(rawInput, currentSearchEngine())
        _tabs.value.firstOrNull { it.id == id }?.let {
            it.url = url
            it.lastActiveEpochMs = System.currentTimeMillis()
        }
        onStateChanged(id) { it.copy(url = url) }
        val session = liveSessions[id]
        if (session != null) {
            loadGenerations[id] = (loadGenerations[id] ?: 0L) + 1L
            freshTabIds.remove(id)
            engine.attachSession(session)
            session.setActive(true)
            engine.setTabActiveForExtensions(session, true)
            session.load(url)
        } else if (engine.isStarted) {
            loadGenerations[id] = (loadGenerations[id] ?: 0L) + 1L
            freshTabIds.add(id)
            selectTab(id)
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
    fun closeTab(tabId: String) {
        onTabClosedForDownloads(tabId)
        val list = _tabs.value
        val rec = list.firstOrNull { it.id == tabId } ?: return
        val remaining = list.filterNot { it.id == tabId }
        _tabs.value = remaining

        val live = liveSessions.remove(tabId)
        engine.cancelPromptsForTab(tabId)
        if (_selectedTabId.value == tabId) {
            engine.detachSession()
            val next = remaining.lastOrNull { it.isPrivate == rec.isPrivate } ?: remaining.firstOrNull()
            if (next != null) {
                selectTab(next.id)
            } else {
                openNewTab("about:blank", rec.isPrivate)
            }
        }

        if (rec.isPrivate) {
            onTabThemeClosed(tabId)
            themeResolver?.onTabClosed(tabId)
            blurredThumbnails?.evict(tabId)
            if (_tabs.value.none { it.isPrivate }) {
                blurredThumbnails?.clearPrivate()
            }
            live?.close()
            _runtimeStates.value = _runtimeStates.value - tabId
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
        val ids = _tabs.value.filter { it.isPrivate == isPrivate }.map { it.id }
        for (id in ids) {
            closeTab(id)
        }
        if (isPrivate) {
            blurredThumbnails?.clearPrivate()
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

    /**
     * Tier 1 Undo (instant re-attach) or Tier 2 fallback if timer already fired.
     */
    fun undoLastClose() {
        val target = _undoBannerTab.value ?: return
        _undoBannerTab.value = null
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

    /**
     * Tier 2 reopen from closed ring buffer.
     */
    fun reopenClosedTab(closedId: String? = null) {
        Trace.beginSection("etched.tab.reopen")
        try {
            val currentClosed = _closedTabs.value
            val target = if (closedId != null) {
                currentClosed.lastOrNull { it.record.id == closedId }
            } else {
                currentClosed.lastOrNull()
            } ?: return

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

    /** Removes one entry from the closed ring buffer (homepage Recently closed). */
    fun removeClosedTab(closedId: String) {
        _closedTabs.value = _closedTabs.value.filterNot { it.record.id == closedId }
        persistClosedAsync()
    }

    /** Clears the whole closed ring buffer. */
    fun clearClosedTabs() {
        _closedTabs.value = emptyList()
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
        themeResolver?.onNavigationStarted(tabId, url, isPrivate)
    }

    override fun onPageNavigationCommitted(tabId: String, url: String) {
        val isPrivate = _tabs.value.firstOrNull { it.id == tabId }?.isPrivate ?: false
        themeResolver?.onNavigationCommitted(tabId, url, isPrivate)
        if (tabId == _selectedTabId.value) {
            onNavigationSettledTrigger(tabId, url)
        }
    }

    override fun onPageLoadFinished(tabId: String, url: String, success: Boolean) {
        val isPrivate = _tabs.value.firstOrNull { it.id == tabId }?.isPrivate ?: false
        themeResolver?.onLoadFinished(tabId, url, success, isPrivate)
        if (tabId == _selectedTabId.value) {
            onNavigationSettledTrigger(tabId, url)
        }
    }

    private fun finalizeClose(tabId: String) {
        onTabThemeClosed(tabId)
        themeResolver?.onTabClosed(tabId)
        bottomBarStore?.onTabClosed(tabId)
        val pending = pendingCloses.remove(tabId) ?: return
        mainHandler.removeCallbacks(pending.timerRunnable)
        if (_undoBannerTab.value?.id == tabId) _undoBannerTab.value = null

        val stateStr = pending.serializedState ?: latestStates[tabId]
        engine.cancelPromptsForTab(tabId)
        pending.session?.close()

        val entry = ClosedTabRecord(pending.record, stateStr, System.currentTimeMillis())
        val cap = settings.state.value.closedTabHistoryLimit.coerceIn(5, TabStore.MAX_CLOSED)
        val updated = (_closedTabs.value + entry).takeLast(cap)
        _closedTabs.value = updated
        persistClosedAsync()
    }

    fun archiveIdleTabsNow() {
        val hours = settings.state.value.archiveAfterHours
        if (hours <= 0) return
        val cutoff = System.currentTimeMillis() - hours * 3_600_000L
        val selected = _selectedTabId.value
        val toArchive = _tabs.value.filter {
            !it.isPrivate && !it.pinned && it.id != selected && it.lastActiveEpochMs in 1 until cutoff &&
                !engine.hasActiveInlineDrain(it.id)
        }
        if (toArchive.isEmpty()) return

        val archivedIds = toArchive.map { it.id }.toSet()
        _tabs.value = _tabs.value.filterNot { it.id in archivedIds }
        for (t in toArchive) {
            liveSessions.remove(t.id)?.close()
            _runtimeStates.value = _runtimeStates.value - t.id
        }
        val newRecords = toArchive.map {
            ArchivedTabRecord(it.id, it.url, it.title, System.currentTimeMillis())
        }
        _archivedTabs.value = newRecords + _archivedTabs.value
        BgExecutors.io.execute {
            store.writeArchive(_archivedTabs.value)
            store.writeTabs(_tabs.value, _selectedTabId.value)
        }
    }

    fun restoreArchivedTab(archiveId: String) {
        val item = _archivedTabs.value.firstOrNull { it.id == archiveId } ?: return
        _archivedTabs.value = _archivedTabs.value.filterNot { it.id == archiveId }
        BgExecutors.io.execute { store.writeArchive(_archivedTabs.value) }
        openNewTab(item.url, isPrivate = false)
    }

    fun clearArchivedTabs() {
        _archivedTabs.value = emptyList()
        BgExecutors.io.execute { store.writeArchive(emptyList()) }
    }

    fun saveThumbnail(tabId: String, bitmap: Bitmap) {
        val rec = _tabs.value.firstOrNull { it.id == tabId } ?: return
        if (rec.isPrivate) return
        thumbnails.writeAsync(tabId, bitmap)
    }

    /**
     * Single desktop-mode command path: persists the per-tab flag
     * (non-private tabs to disk via TabStore, private in memory only)
     * and drives the live session when one exists.
     */
    fun setTabDesktopMode(tabId: String, enabled: Boolean): Boolean {
        val rec = _tabs.value.firstOrNull { it.id == tabId } ?: return false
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
        val session = engine.createSession(rec.id, rec.isPrivate, this)
        val wantDesktop = rec.desktopMode || settings.state.value.desktopByDefault
        if (wantDesktop) {
            // Apply before restore/load; no reload needed on a fresh session.
            session.setDesktopMode(true, reloadPage = false)
            if (settings.state.value.desktopByDefault && !rec.desktopMode) {
                rec.desktopMode = true
            }
        }
        val expectedGen = (loadGenerations[rec.id] ?: 0L) + 1L
        loadGenerations[rec.id] = expectedGen
        val isFresh = freshTabIds.remove(rec.id)
        val cached = if (isFresh) null else latestStates[rec.id]
        if (cached != null) {
            session.restoreState(cached)
        } else if (isFresh || rec.isPrivate) {
            if (!rec.url.startsWith("about:")) {
                session.load(rec.url)
            }
        } else {
            BgExecutors.io.execute {
                val diskState = store.readState(rec.id)
                mainHandler.post {
                    if (loadGenerations[rec.id] != expectedGen) return@post
                    if (diskState != null) {
                        latestStates[rec.id] = diskState
                        session.restoreState(diskState)
                    } else if (!rec.url.startsWith("about:")) {
                        session.load(rec.url)
                    }
                }
            }
        }
        return session
    }

    override fun onStateChanged(tabId: String, updater: (TabRuntimeState) -> TabRuntimeState) {
        val currentMap = _runtimeStates.value
        val prev = currentMap[tabId] ?: TabRuntimeState(tabId = tabId)
        val next = updater(prev)
        _runtimeStates.value = currentMap + (tabId to next)

        _tabs.value.firstOrNull { it.id == tabId }?.let { rec ->
            val changed = rec.url != next.url || rec.title != next.title
            rec.url = next.url
            rec.title = next.title
            if (changed) schedulePersistTabs()
            if (!rec.isPrivate && !next.isLoading && next.url != "about:blank") {
                BgExecutors.io.execute { onVisitRecorded(next.url, next.title) }
            }
        }
    }

    override fun onSessionStateSerialized(tabId: String, serializedState: String) {
        val rec = _tabs.value.firstOrNull { it.id == tabId }
        if (rec?.isPrivate == true) return
        latestStates[tabId] = serializedState
        BgExecutors.io.execute { store.writeState(tabId, serializedState) }
    }

    override fun onFirstContentfulPaint(tabId: String) {
        val rec = _tabs.value.firstOrNull { it.id == tabId }
        if (rec != null) {
            themeResolver?.onFirstContentfulPaint(tabId, rec.url, rec.isPrivate)
        }
        if (tabId == _selectedTabId.value) {
            onFirstContentPaint()
        }
    }

    override fun onOpenNewTab(url: String, isPrivate: Boolean) {
        openNewTab(url, isPrivate)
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

    private fun currentSearchEngine(): SearchEngine {
        val s = settings.state.value
        return SearchEngine.resolve(
            s.searchEngineId, s.customSearchName, s.customSearchUrlTemplate, s.customSuggestUrlTemplate,
        )
    }

    fun defaultNewTabUrl(): String = when (settings.state.value.newTabBehavior) {
        NewTabBehavior.START_PAGE -> "about:blank"
        NewTabBehavior.BLANK -> "about:empty"
    }

    private fun schedulePersistTabs() {
        persistRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            val snapshotTabs = _tabs.value.map { it.copy() }
            val selected = _selectedTabId.value
            BgExecutors.io.execute { store.writeTabs(snapshotTabs, selected) }
        }
        persistRunnable = r
        mainHandler.postDelayed(r, 400L)
    }

    private fun persistClosedAsync() {
        val snapshot = _closedTabs.value.toList()
        BgExecutors.io.execute { store.writeClosed(snapshot) }
    }

    private fun newRecord(url: String, title: String, isPrivate: Boolean): TabRecord = TabRecord(
        id = UUID.randomUUID().toString(),
        url = url,
        title = title,
        lastActiveEpochMs = System.currentTimeMillis(),
        pinned = false,
        isPrivate = isPrivate,
    )

    companion object {
        private const val UNDO_WINDOW_MS = 6000L
    }
}
