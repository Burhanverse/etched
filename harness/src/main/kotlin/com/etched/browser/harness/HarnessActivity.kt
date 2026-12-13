// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.harness

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.BrowserSettingsStore
import com.etched.browser.browser.TabManager
import com.etched.browser.browser.TabStore
import com.etched.browser.browser.ThumbnailStore
import com.etched.browser.coreui.EtchedBrowserShell
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.DownloadRecord
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.TabRuntimeState

class HarnessActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settingsStore = BrowserSettingsStore(applicationContext)
        settingsStore.update { it.copy(onboardingCompleted = true) }
        val engine = FakeEngine()
        val tabManager = TabManager(
            engine = engine,
            store = TabStore(filesDir),
            thumbnails = ThumbnailStore(cacheDir),
            settings = settingsStore,
        )
        tabManager.loadInitialSnapshotAsync {
            engine.start { tabManager.attachSelectedIfReady() }
        }

        setContent {
            val settings by settingsStore.state.collectAsState()
            val tabs by tabManager.tabs.collectAsState()
            val selectedId by tabManager.selectedTabId.collectAsState()
            val runtimeMap by tabManager.runtimeStates.collectAsState()
            val closedTabs by tabManager.closedTabs.collectAsState()
            val archivedTabs by tabManager.archivedTabs.collectAsState()
            val undoTab by tabManager.undoBannerTab.collectAsState()
            val extensions by engine.extensions.extensions.collectAsState()

            val currentState = selectedId?.let { runtimeMap[it] } ?: TabRuntimeState(tabId = "init")

            EtchedBrowserShell(
                settings = settings,
                tabs = tabs,
                selectedTabId = selectedId,
                currentState = currentState,
                closedTabs = closedTabs,
                archivedTabs = archivedTabs,
                undoTab = undoTab,
                bookmarks = listOf(BookmarkRecord("https://example.org", "Example", 0L)),
                isBookmarked = false,
                history = listOf(HistoryRecord("https://example.org", "Example", 0L)),
                downloads = listOf(DownloadRecord("1", "sample.xpi", "https://example.org/sample.xpi", 42_000L, true)),
                extensions = extensions,
                pendingExtensionPrompt = null,
                activePopupTitle = null,
                coldStartThumb = null,
                showColdStartThumb = false,
                overlaySnapshot = null,
                thumbnailProvider = { null },
                onCaptureOverlaySnapshot = {},
                onSelectTab = { tabManager.selectTab(it) },
                onCloseTab = { tabManager.closeTab(it) },
                onUndoClose = { tabManager.undoLastClose() },
                onReopenClosed = { tabManager.reopenClosedTab(it) },
                onRestoreArchived = { tabManager.restoreArchivedTab(it) },
                onNewTab = { tabManager.openNewTab("about:blank", it) },
                onNavigate = { tabManager.navigateCurrent(it) },
                onBack = {},
                onForward = {},
                onReloadOrStop = {},
                onCopyLink = { Toast.makeText(this, "Copied URL", Toast.LENGTH_SHORT).show() },
                onShare = { Toast.makeText(this, "Share sheet", Toast.LENGTH_SHORT).show() },
                onToggleBookmark = {},
                onFindInPage = { _, _ -> },
                onClearFind = {},
                onToggleDesktop = { tabManager.currentSession()?.setDesktopMode(it) },
                onUpdateSettings = { settingsStore.update(it) },
                onClearData = {},
                onInstallUBlock = { cb -> engine.extensions.installUBlockOrigin(cb) },
                onInstallExtensionUrl = { u, cb -> engine.extensions.installFromUrl(u, cb) },
                onSetExtensionEnabled = { id, en -> engine.extensions.setEnabled(id, en) },
                onSetExtensionPrivate = { id, p -> engine.extensions.setAllowedInPrivate(id, p) },
                onSetExtensionPinned = { id, p -> engine.extensions.setPinned(id, p) },
                onUpdateExtension = {},
                onOpenExtensionOptions = {},
                onTriggerExtensionAction = {},
                onRemoveExtension = { engine.extensions.uninstall(it) },
                onDismissPopup = {},
                popupContentSlot = {},
                engineContentSlot = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                            Text(currentState.title, style = MaterialTheme.typography.headlineSmall)
                            Text(currentState.url, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
            )
        }
    }
}
