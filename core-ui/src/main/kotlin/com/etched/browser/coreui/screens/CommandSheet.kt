// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.components.EtchedBadgeRole
import com.etched.browser.coreui.components.EtchedFrostedCard
import com.etched.browser.coreui.components.EtchedFrostedSection
import com.etched.browser.coreui.components.EtchedHeaderBar
import com.etched.browser.coreui.components.EtchedNavRow
import com.etched.browser.coreui.components.EtchedToggleRow
import com.etched.browser.coreui.components.GlassIconButton
import com.etched.browser.coreui.components.SegmentPosition
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.components.segmentPositionFor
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

    BackHandler(enabled = drawer != SheetSubDrawer.MAIN || showFindBar) {
        if (drawer != SheetSubDrawer.MAIN) {
            drawer = SheetSubDrawer.MAIN
        } else {
            showFindBar = false
            findQuery = ""
            onClearFind()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SnapshotBlurBackdrop(snapshot = snapshot, hazeState = hazeState)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.36f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )

        GlassSurface(
            hazeState = hazeState,
            glassEnabled = glassEnabled,
            glassIntensity = glassIntensity,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            blurRadius = 40.dp,
            elevated = true,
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
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 2.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                        .align(Alignment.CenterHorizontally),
                )
                if (drawer != SheetSubDrawer.MAIN) {
                    val label = when (drawer) {
                        SheetSubDrawer.BOOKMARKS -> "Bookmarks"
                        SheetSubDrawer.HISTORY -> "History"
                        SheetSubDrawer.DOWNLOADS -> "Downloads"
                        SheetSubDrawer.MAIN -> ""
                    }
                    EtchedHeaderBar(
                        title = label,
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        onBack = { drawer = SheetSubDrawer.MAIN },
                        onClose = onDismiss,
                    )
                    EtchedFrostedSection {
                        when (drawer) {
                            SheetSubDrawer.BOOKMARKS -> {
                                if (bookmarks.isEmpty()) {
                                    EtchedFrostedCard(hazeState, glassEnabled) {
                                        Text("No bookmarks yet.", modifier = Modifier.padding(16.dp))
                                    }
                                } else {
                                    bookmarks.forEachIndexed { i, b ->
                                        EtchedNavRow(
                                            icon = SolarIcons.BOOKMARK,
                                            role = EtchedBadgeRole.PRIMARY,
                                            title = b.title,
                                            hazeState = hazeState,
                                            glassEnabled = glassEnabled,
                                            position = segmentPositionFor(i, bookmarks.size),
                                        ) {
                                            onOpenUrl(b.url)
                                            onDismiss()
                                        }
                                    }
                                }
                            }
                            SheetSubDrawer.HISTORY -> {
                                if (history.isEmpty()) {
                                    EtchedFrostedCard(hazeState, glassEnabled) {
                                        Text("No history yet.", modifier = Modifier.padding(16.dp))
                                    }
                                } else {
                                    history.forEachIndexed { i, h ->
                                        EtchedNavRow(
                                            icon = SolarIcons.HISTORY,
                                            role = EtchedBadgeRole.SECONDARY,
                                            title = h.title,
                                            hazeState = hazeState,
                                            glassEnabled = glassEnabled,
                                            position = segmentPositionFor(i, history.size),
                                        ) {
                                            onOpenUrl(h.url)
                                            onDismiss()
                                        }
                                    }
                                }
                            }
                            SheetSubDrawer.DOWNLOADS -> {
                                if (downloads.isEmpty()) {
                                    EtchedFrostedCard(hazeState, glassEnabled) {
                                        Text("No downloads yet.", modifier = Modifier.padding(16.dp))
                                    }
                                } else {
                                    downloads.forEachIndexed { i, d ->
                                        EtchedNavRow(
                                            icon = SolarIcons.DOWNLOAD,
                                            role = EtchedBadgeRole.TERTIARY,
                                            title = d.fileName,
                                            hazeState = hazeState,
                                            glassEnabled = glassEnabled,
                                            position = segmentPositionFor(i, downloads.size),
                                        ) { onDismiss() }
                                    }
                                }
                            }
                            SheetSubDrawer.MAIN -> {}
                        }
                    }
                    return@Column
                }

                // Top Nav Row: frosted < > title reload/stop
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlassIconButton(
                        icon = SolarIcons.BACK,
                        contentDescription = "Back",
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        enabled = state.canGoBack,
                        onClick = onBack,
                    )
                    GlassIconButton(
                        icon = SolarIcons.FORWARD,
                        contentDescription = "Forward",
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        enabled = state.canGoForward,
                        onClick = onForward,
                    )
                    Text(
                        text = state.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                    )
                    GlassIconButton(
                        icon = if (state.isLoading) SolarIcons.CLOSE else SolarIcons.RELOAD,
                        contentDescription = if (state.isLoading) "Stop" else "Reload",
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        onClick = onReloadOrStop,
                    )
                }

                // Connected M3 Expressive action pill row with bounded rounded press springs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SheetQuickAction(
                        icon = SolarIcons.EXTENSIONS,
                        label = "Extensions",
                        shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 6.dp, bottomEnd = 6.dp),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onDismiss()
                            onOpenExtensions()
                        },
                    )
                    SheetQuickAction(
                        icon = SolarIcons.COPY,
                        label = "Copy",
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onCopyLink()
                            onDismiss()
                        },
                    )
                    SheetQuickAction(
                        icon = SolarIcons.SHARE,
                        label = "Share",
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onShare()
                            onDismiss()
                        },
                    )
                    SheetQuickAction(
                        icon = SolarIcons.BOOKMARK,
                        label = if (isBookmarked) "Saved" else "Save",
                        shape = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 20.dp, bottomEnd = 20.dp),
                        modifier = Modifier.weight(1f),
                        onClick = onToggleBookmark,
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

                EtchedFrostedSection {
                    EtchedNavRow(
                        icon = SolarIcons.FIND,
                        role = EtchedBadgeRole.PRIMARY,
                        title = "Find on Page",
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        position = SegmentPosition.TOP,
                    ) { showFindBar = !showFindBar }

                    if (canReopenClosed) {
                        EtchedNavRow(
                            icon = SolarIcons.UNDO,
                            role = EtchedBadgeRole.TERTIARY,
                            title = "Reopen Closed Tab",
                            hazeState = hazeState,
                            glassEnabled = glassEnabled,
                            position = SegmentPosition.MIDDLE,
                        ) {
                            onReopenClosed()
                            onDismiss()
                        }
                    }

                    EtchedNavRow(
                        icon = SolarIcons.BOOKMARK,
                        role = EtchedBadgeRole.PRIMARY,
                        title = "Bookmarks",
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        position = SegmentPosition.MIDDLE,
                    ) { drawer = SheetSubDrawer.BOOKMARKS }

                    EtchedNavRow(
                        icon = SolarIcons.HISTORY,
                        role = EtchedBadgeRole.SECONDARY,
                        title = "History",
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        position = SegmentPosition.MIDDLE,
                    ) { drawer = SheetSubDrawer.HISTORY }

                    EtchedNavRow(
                        icon = SolarIcons.DOWNLOAD,
                        role = EtchedBadgeRole.TERTIARY,
                        title = "Downloads",
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        position = SegmentPosition.BOTTOM,
                    ) { drawer = SheetSubDrawer.DOWNLOADS }
                }

                Spacer(Modifier.height(8.dp))

                EtchedFrostedSection {
                    EtchedToggleRow(
                        icon = SolarIcons.DESKTOP,
                        role = EtchedBadgeRole.SECONDARY,
                        title = "Desktop Site",
                        checked = state.desktopMode,
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        position = SegmentPosition.TOP,
                        onCheckedChange = onToggleDesktop,
                    )

                    EtchedNavRow(
                        icon = SolarIcons.SHIELD,
                        role = EtchedBadgeRole.PRIMARY,
                        title = "Site Settings",
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        position = SegmentPosition.MIDDLE,
                    ) {
                        onDismiss()
                        onOpenSitePanel()
                    }

                    EtchedNavRow(
                        icon = SolarIcons.SETTINGS,
                        role = EtchedBadgeRole.NEUTRAL,
                        title = "Settings",
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        position = SegmentPosition.BOTTOM,
                    ) {
                        onDismiss()
                        onOpenSettings()
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetQuickAction(
    icon: SolarIcons,
    label: String,
    shape: Shape,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .heightIn(min = 58.dp)
            .etchedClickable(shape = shape, onClickLabel = label, onClick = onClick)
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f))
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        SolarIcon(
            icon = icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
