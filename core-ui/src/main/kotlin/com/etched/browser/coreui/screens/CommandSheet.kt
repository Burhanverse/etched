// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.components.EtchedCardGroup
import com.etched.browser.coreui.components.EtchedDivider
import com.etched.browser.coreui.components.EtchedHeaderBar
import com.etched.browser.coreui.components.EtchedNavRow
import com.etched.browser.coreui.components.EtchedToggleRow
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.SnapshotBlurBackdrop
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.DownloadRecord
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.TabRuntimeState
import dev.chrisbanes.haze.rememberHazeState

private enum class SheetSubDrawer {
    MAIN,
    BOOKMARKS,
    HISTORY,
    DOWNLOADS,
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CommandSheet(
    state: TabRuntimeState,
    isBookmarked: Boolean,
    bookmarks: List<BookmarkRecord>,
    history: List<HistoryRecord>,
    downloads: List<DownloadRecord>,
    canReopenClosed: Boolean,
    snapshot: Bitmap?,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onDismiss: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onCopyLink: () -> Unit,
    onShare: () -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenExtensions: () -> Unit,
    onFindInPage: (String, Boolean) -> Unit,
    onClearFind: () -> Unit,
    onToggleDesktop: (Boolean) -> Unit,
    onReopenClosed: () -> Unit,
    onOpenSitePanel: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val hazeState = rememberHazeState()
    var drawer by remember { mutableStateOf(SheetSubDrawer.MAIN) }
    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }

    Box(modifier = Modifier.fillMaxSize()) {
        SnapshotBlurBackdrop(snapshot = snapshot, hazeState = hazeState)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onDismiss),
        )

        GlassSurface(
            hazeState = hazeState,
            glassEnabled = glassEnabled,
            glassIntensity = glassIntensity,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (drawer != SheetSubDrawer.MAIN) {
                    val label = when (drawer) {
                        SheetSubDrawer.BOOKMARKS -> "Bookmarks"
                        SheetSubDrawer.HISTORY -> "History"
                        SheetSubDrawer.DOWNLOADS -> "Downloads"
                        SheetSubDrawer.MAIN -> ""
                    }
                    EtchedHeaderBar(
                        title = label,
                        onBack = { drawer = SheetSubDrawer.MAIN },
                        trailingLabel = "Close",
                        onTrailingClick = onDismiss,
                    )
                    when (drawer) {
                        SheetSubDrawer.BOOKMARKS -> EtchedCardGroup {
                            if (bookmarks.isEmpty()) {
                                Text("No bookmarks yet.", modifier = Modifier.padding(16.dp))
                            } else {
                                bookmarks.forEachIndexed { i, b ->
                                    EtchedNavRow(SolarIcons.BOOKMARK, Color(0xFFD99E32), b.title) {
                                        onOpenUrl(b.url)
                                        onDismiss()
                                    }
                                    if (i < bookmarks.lastIndex) EtchedDivider()
                                }
                            }
                        }
                        SheetSubDrawer.HISTORY -> EtchedCardGroup {
                            if (history.isEmpty()) {
                                Text("No history yet.", modifier = Modifier.padding(16.dp))
                            } else {
                                history.forEachIndexed { i, h ->
                                    EtchedNavRow(SolarIcons.HISTORY, Color(0xFF4F88B8), h.title) {
                                        onOpenUrl(h.url)
                                        onDismiss()
                                    }
                                    if (i < history.lastIndex) EtchedDivider()
                                }
                            }
                        }
                        SheetSubDrawer.DOWNLOADS -> EtchedCardGroup {
                            if (downloads.isEmpty()) {
                                Text("No downloads yet.", modifier = Modifier.padding(16.dp))
                            } else {
                                downloads.forEachIndexed { i, d ->
                                    EtchedNavRow(SolarIcons.DOWNLOAD, Color(0xFF3DA678), d.fileName) {
                                        onDismiss()
                                    }
                                    if (i < downloads.lastIndex) EtchedDivider()
                                }
                            }
                        }
                        SheetSubDrawer.MAIN -> {}
                    }
                    return@Column
                }

                // Top Nav Row: < > title reload/stop
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack, enabled = state.canGoBack, modifier = Modifier.size(48.dp)) {
                        SolarIcon(SolarIcons.BACK, "Back", modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onForward, enabled = state.canGoForward, modifier = Modifier.size(48.dp)) {
                        SolarIcon(SolarIcons.FORWARD, "Forward", modifier = Modifier.size(20.dp))
                    }
                    Text(
                        text = state.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                    )
                    IconButton(onClick = onReloadOrStop, modifier = Modifier.size(48.dp)) {
                        SolarIcon(
                            if (state.isLoading) SolarIcons.CLOSE else SolarIcons.RELOAD,
                            if (state.isLoading) "Stop" else "Reload",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                // M3 Expressive ButtonGroup for quick actions
                ButtonGroup(
                    overflowIndicator = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    clickableItem(
                        onClick = {
                            onDismiss()
                            onOpenExtensions()
                        },
                        label = "Extensions",
                        icon = { SolarIcon(SolarIcons.EXTENSIONS, null, modifier = Modifier.size(18.dp)) },
                    )
                    clickableItem(
                        onClick = {
                            onCopyLink()
                            onDismiss()
                        },
                        label = "Copy",
                        icon = { SolarIcon(SolarIcons.COPY, null, modifier = Modifier.size(18.dp)) },
                    )
                    clickableItem(
                        onClick = {
                            onShare()
                            onDismiss()
                        },
                        label = "Share",
                        icon = { SolarIcon(SolarIcons.SHARE, null, modifier = Modifier.size(18.dp)) },
                    )
                    clickableItem(
                        onClick = onToggleBookmark,
                        label = if (isBookmarked) "Saved" else "Save",
                        icon = { SolarIcon(SolarIcons.BOOKMARK, null, modifier = Modifier.size(18.dp)) },
                    )
                }

                if (showFindBar) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = findQuery,
                            onValueChange = {
                                findQuery = it
                                onFindInPage(it, true)
                            },
                            placeholder = { Text("Find on page") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { onFindInPage(findQuery, true) }) { Text("Next") }
                        TextButton(onClick = {
                            showFindBar = false
                            findQuery = ""
                            onClearFind()
                        }) { Text("Close") }
                    }
                }

                Spacer(Modifier.height(6.dp))

                EtchedCardGroup {
                    EtchedNavRow(SolarIcons.FIND, Color(0xFF4F88B8), "Find on Page") {
                        showFindBar = !showFindBar
                    }
                    EtchedDivider()
                    if (canReopenClosed) {
                        EtchedNavRow(SolarIcons.UNDO, Color(0xFF8E5AD1), "Reopen Closed Tab") {
                            onReopenClosed()
                            onDismiss()
                        }
                        EtchedDivider()
                    }
                    EtchedNavRow(SolarIcons.BOOKMARK, Color(0xFFD99E32), "Bookmarks") {
                        drawer = SheetSubDrawer.BOOKMARKS
                    }
                    EtchedDivider()
                    EtchedNavRow(SolarIcons.HISTORY, Color(0xFF4F88B8), "History") {
                        drawer = SheetSubDrawer.HISTORY
                    }
                    EtchedDivider()
                    EtchedNavRow(SolarIcons.DOWNLOAD, Color(0xFF3DA678), "Downloads") {
                        drawer = SheetSubDrawer.DOWNLOADS
                    }
                }

                EtchedCardGroup {
                    EtchedToggleRow(
                        icon = SolarIcons.DESKTOP,
                        badgeColor = Color(0xFF3DA678),
                        title = "Desktop Site",
                        checked = state.desktopMode,
                        onCheckedChange = onToggleDesktop,
                    )
                    EtchedDivider()
                    EtchedNavRow(SolarIcons.SHIELD, Color(0xFFE05260), "Site Settings") {
                        onDismiss()
                        onOpenSitePanel()
                    }
                    EtchedDivider()
                    EtchedNavRow(SolarIcons.SETTINGS, Color(0xFF83898E), "Settings") {
                        onDismiss()
                        onOpenSettings()
                    }
                }
            }
        }
    }
}
