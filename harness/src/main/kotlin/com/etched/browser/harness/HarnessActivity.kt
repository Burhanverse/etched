// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.harness

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.BrowserSettingsStore
import com.etched.browser.browser.TabManager
import com.etched.browser.browser.TabStore
import com.etched.browser.browser.ThumbnailStore
import com.etched.browser.coreui.EtchedBrowserShell
import com.etched.browser.coreui.EtchedOverlay
import com.etched.browser.coreui.screens.SettingsDestination
import com.etched.browser.coreui.theme.EtchedPalette
import com.etched.browser.coreui.theme.SampleAccentSeed
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.DownloadRecord
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.TabRuntimeState

class HarnessActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val seedArg = intent?.getStringExtra("seed")?.lowercase()
        val initialSeed = when (seedArg) {
            "teal" -> SampleAccentSeed.TEAL
            "violet" -> SampleAccentSeed.VIOLET
            else -> SampleAccentSeed.ROSE
        }
        val initialDark = intent?.getBooleanExtra("dark", false) ?: false
        val openMenuOnStart = intent?.getBooleanExtra("open_menu", false) ?: false
        val openSettingsOnStart = intent?.getBooleanExtra("open_settings", false) ?: false
        val settingsPageArg = intent?.getStringExtra("settings_page")?.lowercase()
        val initialSettingsPage = when (settingsPageArg) {
            "appearance" -> SettingsDestination.APPEARANCE
            "privacy" -> SettingsDestination.PRIVACY
            "about" -> SettingsDestination.ABOUT
            else -> SettingsDestination.MAIN
        }
        val hideSwitcher = intent?.getBooleanExtra("hide_switcher", false) ?: false

        var activeSeed by mutableStateOf(initialSeed)
        var activeDark by mutableStateOf(initialDark)
        var isBookmarked by mutableStateOf(false)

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
            val sitePermissions by engine.sitePermissions.permissions.collectAsState()

            val currentState = (selectedId?.let { runtimeMap[it] } ?: TabRuntimeState(tabId = "init")).copy(
                url = "https://encyclopedia.example/article/printing-press",
                title = "Open Encyclopedia",
                canGoBack = true,
                isSecure = true,
            )
            val paletteOverride = EtchedPalette.sampleRolePalette(activeSeed, activeDark)

            Box(modifier = Modifier.fillMaxSize()) {
                EtchedBrowserShell(
                    settings = settings,
                    paletteOverride = paletteOverride,
                    initialOverlay = when {
                        openSettingsOnStart -> EtchedOverlay.SETTINGS
                        openMenuOnStart -> EtchedOverlay.MENU
                        else -> null
                    },
                    initialSettingsPage = initialSettingsPage,
                    tabs = tabs,
                    selectedTabId = selectedId,
                    currentState = currentState,
                    closedTabs = closedTabs,
                    archivedTabs = archivedTabs,
                    undoTab = undoTab,
                    bookmarks = listOf(BookmarkRecord("https://encyclopedia.example", "Open Encyclopedia", 0L)),
                    isBookmarked = isBookmarked,
                    history = listOf(HistoryRecord("https://encyclopedia.example", "Open Encyclopedia", 0L)),
                    downloads = listOf(DownloadRecord("1", "sample.xpi", "https://encyclopedia.example/sample.xpi", 42_000L, true)),
                    extensions = extensions,
                    pendingExtensionPrompt = null,
                    sitePermissions = sitePermissions,
                    pendingSitePermissionPrompt = null,
                    onSetSitePermission = { origin, type, allowed ->
                        engine.sitePermissions.setPermission(origin, type, allowed)
                    },
                    activePopupTitle = null,
                    coldStartThumb = null,
                    showColdStartThumb = false,
                    overlaySnapshot = null,
                    thumbnailProvider = { null },
                    onCaptureOverlaySnapshot = {},
                    onSelectTab = { tabManager.selectTab(it) },
                    onCloseTab = { tabManager.closeTab(it) },
                    onTogglePinTab = { tabManager.togglePinTab(it) },
                    onUndoClose = { tabManager.undoLastClose() },
                    onReopenClosed = { tabManager.reopenClosedTab(it) },
                    onRestoreArchived = { tabManager.restoreArchivedTab(it) },
                    onNewTab = { tabManager.openNewTab(tabManager.defaultNewTabUrl(), it) },
                    onNavigate = { tabManager.navigateCurrent(it) },
                    onBack = {},
                    onForward = {},
                    onReloadOrStop = {},
                    onCopyLink = { Toast.makeText(this@HarnessActivity, "Copied link", Toast.LENGTH_SHORT).show() },
                    onShare = { Toast.makeText(this@HarnessActivity, "Share sheet", Toast.LENGTH_SHORT).show() },
                    onToggleBookmark = { isBookmarked = !isBookmarked },
                    onFindInPage = { _, _ -> },
                    onClearFind = {},
                    onToggleDesktop = { tabManager.currentSession()?.setDesktopMode(it) },
                    onUpdateSettings = { settingsStore.update(it) },
                    onClearData = { _, _ -> },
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
                                .background(MaterialTheme.colorScheme.surface)
                                .padding(horizontal = 24.dp, vertical = 72.dp),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    "Welcome to the open encyclopedia",
                                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    "Articles written and edited by volunteers, free to read in every language.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(18.dp))
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Text(
                                            "From today's featured article",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            "A short history of the printing press, from movable type to the modern newsroom.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    },
                )

                if (!hideSwitcher) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 6.dp, start = 12.dp, end = 12.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.88f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SampleAccentSeed.entries.forEach { seed ->
                            val selected = activeSeed == seed
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    )
                                    .clickable { activeSeed = seed }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    text = seed.label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.tertiaryContainer)
                                .clickable { activeDark = !activeDark }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = if (activeDark) "Dark" else "Light",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                }
            }
        }
    }
}
