// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.etched.browser.coreui.components.EtchedBadgeRole
import com.etched.browser.coreui.overlays.EtchedAnchoredMenu
import com.etched.browser.coreui.overlays.EtchedMenuOption
import com.etched.browser.browser.FaviconLoadState
import com.etched.browser.coreui.components.EtchedFrostedCard
import com.etched.browser.coreui.components.FaviconImage
import com.etched.browser.coreui.components.EtchedFrostedSection
import com.etched.browser.coreui.components.EtchedHeaderBar
import com.etched.browser.coreui.components.EtchedNavRow
import com.etched.browser.coreui.components.SegmentPosition
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.components.etchedCombinedClickable
import com.etched.browser.coreui.components.segmentPositionFor
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedContrast
import com.etched.browser.coreui.theme.EtchedMotion
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.SnapshotBlurBackdrop
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import com.etched.browser.engineapi.AmoOriginPolicy
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.BuiltInExtensions
import com.etched.browser.browser.download.DownloadEta
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.TabRuntimeState
import com.etched.browser.engineapi.UrlParser
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal data class MenuTileSpec(
    val id: String,
    val label: String,
    val contentDescription: String,
    val icon: SolarIcons,
)

internal val COMMAND_SHEET_TILES = listOf(
    MenuTileSpec("find", "Find", "Find on page", SolarIcons.SEARCH),
    MenuTileSpec("reopen", "Reopen", "Reopen closed tab", SolarIcons.UNDO),
    MenuTileSpec("bookmarks", "Bookmarks", "Open bookmarks", SolarIcons.BOOKMARK),
    MenuTileSpec("history", "History", "Open history", SolarIcons.HISTORY),
    MenuTileSpec("downloads", "Downloads", "Open downloads", SolarIcons.DOWNLOAD),
    MenuTileSpec("desktop", "Desktop", "Toggle desktop site", SolarIcons.DESKTOP),
    MenuTileSpec("translate", "Translate", "Translate page", SolarIcons.GLOBE),
    MenuTileSpec("settings", "Settings", "Open Etched settings", SolarIcons.SETTINGS),
)

private enum class SheetSubDrawer {
    MAIN,
    BOOKMARKS,
    HISTORY,
    DOWNLOADS,
    EXTENSIONS,
    SEND_TO_DEVICE,
}

@Composable
fun CommandSheet(
    state: TabRuntimeState,
    isBookmarked: Boolean,
    bookmarks: List<BookmarkRecord>,
    history: List<HistoryRecord>,
    downloads: List<DownloadItem>,
    extensions: List<ExtensionInfo> = emptyList(),
    trackingProtectionEnabled: Boolean = true,
    blockedCountOnTab: Int = 0,
    canReopenClosed: Boolean,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onDismiss: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onCopyLink: () -> Unit,
    onShare: () -> Unit,
    syncDevices: List<com.etched.browser.browser.sync.SyncRemoteDevice> = emptyList(),
    onSendToDevice: (String) -> Unit = {},
    onToggleBookmark: () -> Unit,
    isShortcut: Boolean = false,
    onToggleShortcut: () -> Unit = {},
    onSetExtensionEnabled: (String, Boolean) -> Unit = { _, _ -> },
    onOpenExtensionOptions: (String) -> Unit = {},
    onRemoveExtension: (String) -> Unit = {},
    onDeleteBookmark: (String) -> Unit = {},
    onRenameBookmark: (String, String) -> Unit = { _, _ -> },
    onSetBookmarkFolder: (String, String) -> Unit = { _, _ -> },
    onToggleReader: () -> Unit = {},
    faviconFor: (String) -> Bitmap? = { null },
    faviconStateFor: (String, Boolean) -> FaviconLoadState = { _, _ -> FaviconLoadState.None },
    extensionIcons: Map<String, Bitmap> = emptyMap(),
    tabActions: Map<String, com.etched.browser.engineapi.ExtensionActionState> = emptyMap(),
    onOpenExtensionDetail: (String) -> Unit = {},
    onDeleteHistory: (String) -> Unit = {},
    onOpenSystemDownloads: () -> Unit = {},
    onOpenDownload: (DownloadItem) -> Unit = {},
    onPauseDownload: (String) -> Unit = {},
    onResumeDownload: (String) -> Unit = {},
    onCancelDownload: (String) -> Unit = {},
    onDeleteDownload: (String) -> Unit = {},
    onRenameDownload: (String, String) -> Unit = { _, _ -> },
    onRetryDownload: (String) -> Unit = {},
    onClearFinishedDownloads: () -> Unit = {},
    onManualDownloadUrl: (String) -> Unit = {},
    onSetDownloadSpeedLimit: (String, Long) -> Unit = { _, _ -> },
    onSetDownloadParts: (String, Int) -> Unit = { _, _ -> },
    onDownloadsPageOpened: () -> Unit = {},
    onDeleteDownloadRequest: (DownloadItem) -> Unit = {},
    onClearFinishedRequest: () -> Unit = {},
    onShowDownloadOptions: (DownloadItem) -> Unit = {},
    onOpenUrl: (String) -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenEtchedXt: () -> Unit = {},
    onTriggerExtensionAction: (String) -> Unit = {},
    onOpenFindBar: () -> Unit = {},
    findEnabled: Boolean = true,
    isTranslated: Boolean = false,
    translateEnabled: Boolean = true,
    translateSubtitle: String? = null,
    onOpenTranslate: () -> Unit = {},
    onToggleDesktop: (Boolean) -> Unit,
    onReopenClosed: () -> Unit,
    onOpenSitePanel: () -> Unit,
    onOpenSettings: () -> Unit,
    canInstallWebApp: Boolean = false,
    installedWebAppName: String? = null,
    onInstallWebApp: () -> Unit = {},
    onOpenInstalledWebApp: () -> Unit = {},
    onAddHomeShortcut: () -> Unit = {},
    onCreateSiteShortcut: () -> Unit = {},
    initialShowDownloads: Boolean = false,
) {
    val hazeState = rememberHazeState()
    val animationsEnabled = rememberAnimationsEnabled()
    val scope = rememberCoroutineScope()
    var drawer by remember(initialShowDownloads) {
        mutableStateOf(if (initialShowDownloads) SheetSubDrawer.DOWNLOADS else SheetSubDrawer.MAIN)
    }
    var extMenuTarget by remember { mutableStateOf<String?>(null) }
    var drawerFilter by remember { mutableStateOf("") }
    val downloadEta = remember { DownloadEta() }
    androidx.compose.runtime.LaunchedEffect(downloads) {
        downloads.forEach { downloadEta.observe(it) }
    }
    // DL-04: lazily init the download manager when the Downloads drawer actually opens
    // (keying only on `downloads` missed the open transition after a process restart,
    // leaving the page permanently empty despite persisted rows).
    androidx.compose.runtime.LaunchedEffect(drawer) {
        if (drawer == SheetSubDrawer.DOWNLOADS) onDownloadsPageOpened()
    }
    var editingBookmarkUrl by remember { mutableStateOf<String?>(null) }
    var editingBookmarkTitle by remember { mutableStateOf("") }
    var editingBookmarkFolder by remember { mutableStateOf("") }
    // null = all folders, "" = unsorted
    var folderFilter by remember { mutableStateOf<String?>(null) }
    var sheetHeightPx by remember { mutableIntStateOf(0) }
    var isDismissing by remember { mutableStateOf(false) }
    val sheetOffsetY = remember { Animatable(if (animationsEnabled) 1200f else 0f) }
    val scrimAlpha = remember { Animatable(if (animationsEnabled) 0f else EtchedMotion.SCRIM_ALPHA) }

    fun dismissAnimated() {
        if (isDismissing) return
        isDismissing = true
        if (!animationsEnabled) {
            onDismiss()
            return
        }
        scope.launch {
            val target = if (sheetHeightPx > 0) sheetHeightPx.toFloat() else 1200f
            launch {
                scrimAlpha.animateTo(
                    0f,
                    tween(durationMillis = EtchedMotion.DISMISS_EASE_MS, easing = FastOutLinearInEasing),
                )
            }
            sheetOffsetY.animateTo(
                target,
                tween(durationMillis = EtchedMotion.DISMISS_EASE_MS, easing = FastOutLinearInEasing),
            )
            onDismiss()
        }
    }

    LaunchedEffect(Unit) {
        if (animationsEnabled) {
            val measured = snapshotFlow { sheetHeightPx }.first { it > 0 }
            sheetOffsetY.snapTo(measured.toFloat())
            launch {
                scrimAlpha.animateTo(
                    EtchedMotion.SCRIM_ALPHA,
                    tween(durationMillis = EtchedMotion.SCRIM_FADE_MS),
                )
            }
            launch {
                sheetOffsetY.animateTo(0f, animationSpec = EtchedMotion.SheetOpenSpring)
            }
        }
    }

    com.etched.browser.coreui.theme.RegisterBackHandler(com.etched.browser.browser.BackPriority.POPUP) {
        if (drawer != SheetSubDrawer.MAIN) {
            drawer = SheetSubDrawer.MAIN
        } else {
            dismissAnimated()
        }
    }

    val tokens = EtchedThemeTokens.colors
    val scheme = MaterialTheme.colorScheme
    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.80f).dp
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val layerEntry = com.etched.browser.coreui.theme.rememberBackdropLayer(
        id = "command_sheet",
        kind = com.etched.browser.coreui.theme.BackdropLayerKind.SHEET,
        source = com.etched.browser.coreui.theme.BackdropLayerSource.LiveHaze(hazeState),
        active = !isDismissing,
    )
    val resolvedBackdrop = com.etched.browser.coreui.overlays.resolveOverlayBackdrop(
        layerId = "command_sheet",
        kind = com.etched.browser.coreui.theme.BackdropLayerKind.SHEET,
        zOrder = layerEntry.zOrder,
        sequence = layerEntry.sequence,
    )
    val sheetFill = if (glassEnabled) {
        val adaptedAlpha = if (resolvedBackdrop.averageArgb != null) {
            EtchedContrast.safeGlassAlpha(
                textArgb = scheme.onSurface.toArgb(),
                glassBaseArgb = scheme.surfaceContainerHigh.toArgb(),
                backdropArgb = resolvedBackdrop.averageArgb,
                baseAlpha = tokens.glassTint.alpha,
            )
        } else {
            tokens.glassTint.alpha
        }
        tokens.glassTint.copy(alpha = adaptedAlpha)
    } else {
        scheme.surfaceContainerHigh
    }
    val scrimColor = scheme.scrim

    Box(modifier = Modifier.fillMaxSize().hazeSource(hazeState)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val a = scrimAlpha.value
                    if (a > 0f) drawRect(scrimColor, alpha = a)
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { dismissAnimated() },
                ),
        )

        GlassSurface(
            hazeState = resolvedBackdrop.hazeState,
            hasHazeSource = resolvedBackdrop.hasHazeSource,
            backdropSnapshot = resolvedBackdrop.snapshot,
            backdropState = resolvedBackdrop.backdropState,
            glassEnabled = glassEnabled,
            glassIntensity = glassIntensity,
            shape = sheetShape,
            blurRadius = 40.dp,
            elevated = true,
            tintOverride = sheetFill,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .onSizeChanged { sheetHeightPx = it.height }
                .graphicsLayer {
                    translationY = sheetOffsetY.value
                    compositingStrategy = if (sheetOffsetY.isRunning || isDismissing) {
                        CompositingStrategy.Offscreen
                    } else {
                        CompositingStrategy.Auto
                    }
                }
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { delta ->
                        if (!isDismissing) {
                            scope.launch {
                                val next = (sheetOffsetY.value + delta).coerceAtLeast(0f)
                                sheetOffsetY.snapTo(next)
                                val h = sheetHeightPx.coerceAtLeast(1).toFloat()
                                val frac = (1f - (next / h)).coerceIn(0f, 1f)
                                scrimAlpha.snapTo(EtchedMotion.SCRIM_ALPHA * frac)
                            }
                        }
                    },
                    onDragStopped = { velocity ->
                        if (!isDismissing) {
                            val h = sheetHeightPx.coerceAtLeast(1).toFloat()
                            val shouldDismiss = sheetOffsetY.value > h * 0.28f || velocity > 900f
                            if (shouldDismiss) {
                                isDismissing = true
                                scope.launch {
                                    launch {
                                        scrimAlpha.animateTo(
                                            0f,
                                            tween(durationMillis = EtchedMotion.DISMISS_EASE_MS),
                                        )
                                    }
                                    sheetOffsetY.animateTo(
                                        targetValue = h,
                                        animationSpec = EtchedMotion.SheetOpenSpring,
                                        initialVelocity = velocity,
                                    )
                                    onDismiss()
                                }
                            } else {
                                scope.launch {
                                    launch {
                                        scrimAlpha.animateTo(
                                            EtchedMotion.SCRIM_ALPHA,
                                            tween(durationMillis = EtchedMotion.SCRIM_FADE_MS),
                                        )
                                    }
                                    sheetOffsetY.animateTo(
                                        targetValue = 0f,
                                        animationSpec = EtchedMotion.SheetOpenSpring,
                                        initialVelocity = velocity,
                                    )
                                }
                            }
                        }
                    },
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp),
            ) {
                // Handle: 10dp top inset, 36x4dp bar, 14dp below
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(scheme.onSurfaceVariant.copy(alpha = 0.36f))
                        .align(Alignment.CenterHorizontally),
                )
                Spacer(Modifier.height(14.dp))

                if (drawer != SheetSubDrawer.MAIN) {
                    val label = when (drawer) {
                        SheetSubDrawer.BOOKMARKS -> "Bookmarks"
                        SheetSubDrawer.HISTORY -> "History"
                        SheetSubDrawer.DOWNLOADS -> "Downloads"
                        SheetSubDrawer.EXTENSIONS -> "Extensions"
                        SheetSubDrawer.SEND_TO_DEVICE -> "Send to device"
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
                                OutlinedTextField(
                                    value = drawerFilter,
                                    onValueChange = { drawerFilter = it },
                                    placeholder = { Text("Search bookmarks") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                )
                                val folders = bookmarks.map { it.folder }.filter { it.isNotBlank() }.distinct().sorted()
                                if (folders.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(bottom = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        (listOf<String?>(null, "") + folders).forEach { f ->
                                            val active = folderFilter == f
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(if (active) scheme.primaryContainer else scheme.surfaceContainerHighest.copy(alpha = 0.6f))
                                                    .etchedClickable(CircleShape) { folderFilter = f }
                                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                            ) {
                                                Text(
                                                    when (f) {
                                                        null -> "All"
                                                        "" -> "Unsorted"
                                                        else -> f
                                                    },
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = if (active) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                                val filtered = bookmarks.filter {
                                    (folderFilter == null || it.folder == folderFilter) &&
                                        (
                                            drawerFilter.isBlank() ||
                                                it.title.contains(drawerFilter, ignoreCase = true) ||
                                                it.url.contains(drawerFilter, ignoreCase = true)
                                            )
                                }
                                if (filtered.isEmpty()) {
                                    EtchedFrostedCard(hazeState, glassEnabled) {
                                        Text("No matching bookmarks.", modifier = Modifier.padding(16.dp))
                                    }
                                } else {
                                    filtered.forEachIndexed { i, b ->
                                        EtchedFrostedCard(
                                            hazeState = hazeState,
                                            glassEnabled = glassEnabled,
                                            position = segmentPositionFor(i, filtered.size),
                                            onClick = {
                                                onOpenUrl(b.url)
                                                onDismiss()
                                            },
                                        ) {
                                            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    val icon = faviconFor(b.url)
                                                    if (icon != null && !icon.isRecycled) {
                                                        Image(
                                                            bitmap = icon.asImageBitmap(),
                                                            contentDescription = null,
                                                            modifier = Modifier.size(20.dp).clip(RoundedCornerShape(5.dp)),
                                                        )
                                                    } else {
                                                        SolarIcon(SolarIcons.BOOKMARK, null, tint = scheme.primary, modifier = Modifier.size(20.dp))
                                                    }
                                                    Spacer(Modifier.width(12.dp))
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(b.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text(
                                                            if (b.folder.isNotBlank() && folderFilter == null) "${b.folder} · ${UrlParser.displayHost(b.url)}"
                                                            else UrlParser.displayHost(b.url),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = scheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                        )
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .size(48.dp)
                                                            .etchedClickable(CircleShape, onClickLabel = "Edit bookmark") {
                                                                editingBookmarkUrl = if (editingBookmarkUrl == b.url) null else b.url
                                                                editingBookmarkTitle = b.title
                                                                editingBookmarkFolder = b.folder
                                                            },
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        SolarIcon(SolarIcons.OUTLINE_EDIT, "Edit bookmark", tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .size(48.dp)
                                                            .etchedClickable(CircleShape, onClickLabel = "Delete bookmark") {
                                                                onDeleteBookmark(b.url)
                                                            },
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        SolarIcon(SolarIcons.OUTLINE_TRASH, "Delete bookmark", tint = scheme.error, modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                                if (editingBookmarkUrl == b.url) {
                                                    Spacer(Modifier.height(8.dp))
                                                    OutlinedTextField(
                                                        value = editingBookmarkTitle,
                                                        onValueChange = { editingBookmarkTitle = it },
                                                        label = { Text("Name") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth(),
                                                    )
                                                    Spacer(Modifier.height(6.dp))
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        OutlinedTextField(
                                                            value = editingBookmarkFolder,
                                                            onValueChange = { editingBookmarkFolder = it },
                                                            label = { Text("Folder (empty = unsorted)") },
                                                            singleLine = true,
                                                            modifier = Modifier.weight(1f),
                                                        )
                                                        Spacer(Modifier.width(8.dp))
                                                        TextButton(onClick = {
                                                            if (editingBookmarkTitle != b.title) onRenameBookmark(b.url, editingBookmarkTitle)
                                                            if (editingBookmarkFolder.trim() != b.folder) onSetBookmarkFolder(b.url, editingBookmarkFolder)
                                                            editingBookmarkUrl = null
                                                        }) { Text("Save") }
                                                    }
                                                    if (folders.isNotEmpty()) {
                                                        Row(
                                                            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp),
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        ) {
                                                            folders.forEach { f ->
                                                                Text(
                                                                    f,
                                                                    style = MaterialTheme.typography.labelMedium,
                                                                    color = scheme.primary,
                                                                    modifier = Modifier
                                                                        .clip(CircleShape)
                                                                        .etchedClickable(CircleShape) { editingBookmarkFolder = f }
                                                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            SheetSubDrawer.HISTORY -> {
                                OutlinedTextField(
                                    value = drawerFilter,
                                    onValueChange = { drawerFilter = it },
                                    placeholder = { Text("Search history") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                )
                                val filtered = history.filter {
                                    drawerFilter.isBlank() ||
                                        it.title.contains(drawerFilter, ignoreCase = true) ||
                                        it.url.contains(drawerFilter, ignoreCase = true)
                                }
                                if (filtered.isEmpty()) {
                                    EtchedFrostedCard(hazeState, glassEnabled) {
                                        Text("No matching history.", modifier = Modifier.padding(16.dp))
                                    }
                                } else {
                                    filtered.forEachIndexed { i, h ->
                                        EtchedFrostedCard(
                                            hazeState = hazeState,
                                            glassEnabled = glassEnabled,
                                            position = segmentPositionFor(i, filtered.size),
                                            onClick = {
                                                onOpenUrl(h.url)
                                                onDismiss()
                                            },
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                FaviconImage(
                                                    state = faviconStateFor(h.url, state.isPrivate),
                                                    size = 20.dp,
                                                    cornerRadius = 5.dp,
                                                    chipBackgroundColor = scheme.surfaceContainerHigh,
                                                ) {
                                                    SolarIcon(SolarIcons.HISTORY, null, tint = scheme.primary, modifier = Modifier.size(20.dp))
                                                }
                                                Spacer(Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(h.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(UrlParser.displayHost(h.url), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1)
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .size(48.dp)
                                                        .etchedClickable(CircleShape, onClickLabel = "Delete history entry") {
                                                            onDeleteHistory(h.url)
                                                        },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    SolarIcon(SolarIcons.OUTLINE_TRASH, "Delete history entry", tint = scheme.error, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            SheetSubDrawer.DOWNLOADS -> {
                                DownloadsDrawerContent(
                                    downloads = downloads,
                                    eta = downloadEta,
                                    hazeState = hazeState,
                                    glassEnabled = glassEnabled,
                                    onOpen = { item ->
                                        onOpenDownload(item)
                                    },
                                    onPause = onPauseDownload,
                                    onResume = { id ->
                                        // FAILED rows resume via retry semantics in the manager.
                                        onResumeDownload(id)
                                    },
                                    onCancel = onCancelDownload,
                                    onDelete = onDeleteDownload,
                                    onRename = onRenameDownload,
                                    onClearFinished = onClearFinishedDownloads,
                                    onManualUrl = onManualDownloadUrl,
                                    onSetSpeedLimit = onSetDownloadSpeedLimit,
                                    onSetParts = onSetDownloadParts,
                                    onDeleteRequest = onDeleteDownloadRequest,
                                    onClearRequest = onClearFinishedRequest,
                                    onOptionsRequest = onShowDownloadOptions,
                                )
                            }
                            SheetSubDrawer.EXTENSIONS -> {
                                val userExts = BuiltInExtensions.filterUserExtensions(extensions)
                                    .sortedWith(
                                        compareByDescending<com.etched.browser.engineapi.ExtensionInfo> { it.enabled }
                                            .thenBy { it.name.lowercase() },
                                    )
                                if (userExts.isEmpty()) {
                                    EtchedFrostedCard(hazeState, glassEnabled) {
                                        Text(
                                            "No extensions installed",
                                            modifier = Modifier.padding(16.dp),
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Button(
                                        onClick = {
                                            onDismiss()
                                            onOpenUrl(AmoOriginPolicy.AMO_ANDROID_URL)
                                        },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    ) {
                                        Text("Browse Firefox Add-ons")
                                    }
                                } else {
                                    userExts.forEachIndexed { i, ext ->
                                        val notAllowedPrivate = state.isPrivate && !ext.allowedInPrivate
                                        val baseAction = if (ext.hasAction) {
                                            com.etched.browser.engineapi.ExtensionActionState(
                                                title = ext.actionTitle,
                                                badgeText = ext.badgeText,
                                                badgeBackgroundColor = ext.badgeBackgroundColor,
                                                badgeTextColor = ext.badgeTextColor,
                                                enabled = ext.actionEnabled,
                                                isPageAction = ext.hasPageAction,
                                            )
                                        } else {
                                            null
                                        }
                                        val resolvedAction = com.etched.browser.engineapi.ExtensionStateReducer.resolveActionForTab(
                                            baseAction,
                                            tabActions[ext.id],
                                        )
                                        val effectiveEnabled = resolvedAction?.enabled != false
                                        val effectiveBadge = resolvedAction?.badgeText ?: ext.badgeText
                                        val effectiveTitle = resolvedAction?.title ?: ext.actionTitle
                                        val containers = listOf(
                                            scheme.primaryContainer,
                                            scheme.secondaryContainer,
                                            scheme.tertiaryContainer,
                                            scheme.surfaceContainerHighest,
                                        )
                                        val tileColor = containers[
                                            kotlin.math.abs(ext.name.hashCode()) % containers.size
                                        ]
                                        EtchedFrostedCard(
                                            hazeState = hazeState,
                                            glassEnabled = glassEnabled,
                                            position = segmentPositionFor(i, userExts.size),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .etchedCombinedClickable(
                                                        shape = RoundedCornerShape(16.dp),
                                                        onClickLabel = ext.name,
                                                        onLongClickLabel = "Extension actions",
                                                        onLongClick = { extMenuTarget = ext.id },
                                                        onClick = {
                                                            when {
                                                                notAllowedPrivate || !ext.enabled -> {
                                                                    onOpenExtensionOptions(ext.id)
                                                                }
                                                                ext.hasAction && effectiveEnabled -> {
                                                                    onDismiss()
                                                                    onTriggerExtensionAction(ext.id)
                                                                }
                                                                !ext.optionsPageUrl.isNullOrBlank() -> {
                                                                    onDismiss()
                                                                    onOpenExtensionOptions(ext.id)
                                                                }
                                                                else -> {
                                                                    onDismiss()
                                                                    onOpenExtensions()
                                                                }
                                                            }
                                                        },
                                                    )
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(tileColor),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    val extIcon = extensionIcons[ext.id]
                                                    if (extIcon != null && !extIcon.isRecycled) {
                                                        Image(
                                                            bitmap = extIcon.asImageBitmap(),
                                                            contentDescription = ext.name,
                                                            modifier = Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)),
                                                        )
                                                    } else {
                                                        Text(
                                                            ext.name.firstOrNull()?.uppercase() ?: "?",
                                                            style = MaterialTheme.typography.titleSmall.copy(
                                                                fontWeight = FontWeight.Bold,
                                                            ),
                                                            color = scheme.onSurface,
                                                            maxLines = 1,
                                                        )
                                                    }
                                                }
                                                Spacer(Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        ext.name,
                                                        style = MaterialTheme.typography.bodyMedium.copy(
                                                            fontWeight = FontWeight.Medium,
                                                        ),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        when {
                                                            notAllowedPrivate -> "Not available in private tabs"
                                                            ext.installError != null -> "Failed to load"
                                                            !ext.enabled -> "Disabled"
                                                            !effectiveEnabled -> "Unavailable on this page"
                                                            !effectiveTitle.isNullOrBlank() -> effectiveTitle
                                                            else -> effectiveBadge ?: "Enabled"
                                                        },
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = scheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                                if (!effectiveBadge.isNullOrBlank() && ext.enabled && !notAllowedPrivate) {
                                                    val badgeBg = resolvedAction?.badgeBackgroundColor?.let {
                                                        androidx.compose.ui.graphics.Color(it)
                                                    } ?: scheme.primaryContainer
                                                    val badgeFg = resolvedAction?.badgeTextColor?.let {
                                                        androidx.compose.ui.graphics.Color(it)
                                                    } ?: scheme.onPrimaryContainer
                                                    Box(
                                                        modifier = Modifier
                                                            .padding(start = 6.dp)
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(badgeBg)
                                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                                    ) {
                                                        Text(
                                                            text = effectiveBadge,
                                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                            color = badgeFg,
                                                            maxLines = 1,
                                                        )
                                                    }
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                androidx.compose.material3.Switch(
                                                    checked = ext.enabled,
                                                    enabled = !notAllowedPrivate && ext.installError == null,
                                                    onCheckedChange = { onSetExtensionEnabled(ext.id, it) },
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .size(48.dp)
                                                        .etchedClickable(
                                                            CircleShape,
                                                            onClickLabel = "More actions for ${ext.name}",
                                                        ) { extMenuTarget = ext.id },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    SolarIcon(
                                                        SolarIcons.MENU_VERTICAL,
                                                        "More actions",
                                                        tint = scheme.onSurfaceVariant,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    TextButton(
                                        onClick = {
                                            onDismiss()
                                            onOpenUrl(AmoOriginPolicy.AMO_ANDROID_URL)
                                        },
                                        modifier = Modifier.align(Alignment.CenterHorizontally),
                                    ) {
                                        Text("Browse add-ons")
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = {
                                        onDismiss()
                                        onOpenExtensions()
                                    },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                ) {
                                    Text("Manage extensions")
                                }
                                val menuExt = userExts.firstOrNull { it.id == extMenuTarget }
                                if (menuExt != null) {
                                    val menuNotAllowedPrivate = state.isPrivate && !menuExt.allowedInPrivate
                                    val menuItems = buildList {
                                        if (!menuExt.optionsPageUrl.isNullOrBlank() &&
                                            menuExt.enabled &&
                                            !menuNotAllowedPrivate
                                        ) {
                                            add(
                                                EtchedMenuOption(
                                                    id = "options",
                                                    label = "Settings",
                                                    icon = SolarIcons.SETTINGS,
                                                    onClick = {
                                                        onDismiss()
                                                        onOpenExtensionOptions(menuExt.id)
                                                    },
                                                ),
                                            )
                                        }
                                        add(
                                            EtchedMenuOption(
                                                id = "permissions",
                                                label = "Permissions",
                                                icon = SolarIcons.SHIELD,
                                                onClick = {
                                                    onDismiss()
                                                    onOpenExtensionDetail(menuExt.id)
                                                },
                                            ),
                                        )
                                        add(
                                            EtchedMenuOption(
                                                id = "toggle_enabled",
                                                label = if (menuExt.enabled) "Disable" else "Enable",
                                                icon = SolarIcons.EXTENSIONS,
                                                onClick = { onSetExtensionEnabled(menuExt.id, !menuExt.enabled) },
                                            ),
                                        )
                                        add(
                                            EtchedMenuOption(
                                                id = "remove",
                                                label = "Remove",
                                                icon = SolarIcons.OUTLINE_TRASH,
                                                isDestructive = true,
                                                onClick = { onRemoveExtension(menuExt.id) },
                                            ),
                                        )
                                    }
                                    EtchedAnchoredMenu(
                                        expanded = true,
                                        items = menuItems,
                                        alignment = Alignment.Center,
                                        onDismiss = { extMenuTarget = null },
                                    )
                                }
                            }
                            SheetSubDrawer.SEND_TO_DEVICE -> {
                                val scheme = MaterialTheme.colorScheme
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "Arrives as fast as your sync folder updates.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                                    )
                                    syncDevices.forEach { dev ->
                                        EtchedNavRow(
                                            icon = SolarIcons.PHONE,
                                            title = "Send to ${dev.name}",
                                            value = state.title.ifBlank { state.url }.take(28),
                                            glassEnabled = glassEnabled,
                                            onClick = {
                                                onSendToDevice(dev.deviceId)
                                                onDismiss()
                                            },
                                        )
                                    }
                                    EtchedNavRow(
                                        icon = SolarIcons.LINEAR_SHARE,
                                        title = "Share via other apps",
                                        value = "System",
                                        glassEnabled = glassEnabled,
                                        onClick = {
                                            onShare()
                                            onDismiss()
                                        },
                                    )
                                }
                            }
                            SheetSubDrawer.MAIN -> {}
                        }
                    }
                    return@Column
                }

                // Header (52dp, horizontal margin 20dp): whole row is one button = copy link
                val compactDisplay = UrlParser.formatCompactDisplay(state.url, extensions)
                val host = if (compactDisplay.isExtensionPage) {
                    compactDisplay.primaryText
                } else {
                    UrlParser.displayHost(state.url).ifBlank { state.title }
                }
                val initial = host.firstOrNull { it.isLetterOrDigit() }?.lowercaseChar()?.toString() ?: "e"
                val extBlocked = extensions
                    .filter { it.enabled }
                    .sumOf { it.badgeText?.toIntOrNull() ?: 0 }
                val blockedCount = blockedCountOnTab + extBlocked
                val chipLabel = when {
                    blockedCount > 0 -> blockedCount.toString()
                    trackingProtectionEnabled -> "On"
                    else -> "Off"
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .heightIn(min = 52.dp)
                        .etchedClickable(
                            shape = RoundedCornerShape(20.dp),
                            onClickLabel = "Copy link",
                            onClick = {
                                onCopyLink()
                                onDismiss()
                            },
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(scheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (compactDisplay.isExtensionPage) {
                            val extIcon = compactDisplay.extensionId?.let { extensionIcons[it] }
                            if (extIcon != null && !extIcon.isRecycled) {
                                Image(
                                    bitmap = extIcon.asImageBitmap(),
                                    contentDescription = compactDisplay.primaryText,
                                    modifier = Modifier.size(22.dp).clip(CircleShape),
                                )
                            } else {
                                SolarIcon(
                                    icon = SolarIcons.EXTENSIONS,
                                    contentDescription = "Extension page",
                                    tint = scheme.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            FaviconImage(
                                state = faviconStateFor(state.url, state.isPrivate),
                                size = 22.dp,
                                chipBackgroundColor = scheme.primaryContainer,
                            ) {
                                Text(
                                    text = initial,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = host,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when {
                                compactDisplay.isExtensionPage -> "Extension page, tap to copy link"
                                state.isSecure -> "Secure connection, tap to copy link"
                                else -> "Not secure, tap to copy link"
                            },
                            fontSize = 12.sp,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    if (state.url.startsWith("http")) {
                        // Reader view: icon-only (48dp target, tonal circle).
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .etchedClickable(CircleShape, onClickLabel = "Reader view") {
                                    onToggleReader()
                                    onDismiss()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(scheme.secondaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                SolarIcon(
                                    SolarIcons.FIND,
                                    "Reader view",
                                    tint = scheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(2.dp))
                    }
                    if (!state.isPrivate &&
                        (state.url.startsWith("https://") || state.url.startsWith("http://"))
                    ) {
                        // Add/remove shortcut, directly beside the shield chip.
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .etchedCombinedClickable(
                                    shape = CircleShape,
                                    onClickLabel = if (isShortcut) "Remove from shortcuts" else "Add to shortcuts",
                                    onLongClickLabel = if (isShortcut) "Remove from shortcuts" else "Add to shortcuts",
                                    onLongClick = onToggleShortcut,
                                    onClick = onToggleShortcut,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isShortcut) scheme.primaryContainer
                                        else scheme.surfaceContainerHighest,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                SolarIcon(
                                    if (isShortcut) SolarIcons.CHECK else SolarIcons.ADD,
                                    if (isShortcut) "Remove from shortcuts" else "Add to shortcuts",
                                    tint = if (isShortcut) {
                                        scheme.onPrimaryContainer
                                    } else {
                                        scheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(2.dp))
                    }
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(CircleShape)
                            .background(scheme.tertiaryContainer)
                            .etchedClickable(CircleShape, onClickLabel = "Open Etched Shield") {
                                onDismiss()
                                onOpenSitePanel()
                            }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SolarIcon(
                            icon = SolarIcons.SHIELD,
                            contentDescription = "Blocked count",
                            tint = scheme.onTertiaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = chipLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onTertiaryContainer,
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // 4x2 Tile Grid (10dp gaps, 16dp side margin, 80dp tall, 20dp radius)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SheetTile(
                            icon = SolarIcons.SEARCH,
                            label = "Find",
                            enabled = findEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenFindBar() },
                        )
                        SheetTile(
                            icon = SolarIcons.UNDO,
                            label = "Reopen",
                            enabled = canReopenClosed,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onReopenClosed()
                                onDismiss()
                            },
                        )
                        SheetTile(
                            icon = SolarIcons.BOOKMARK,
                            label = "Bookmarks",
                            modifier = Modifier.weight(1f),
                            onClick = { drawer = SheetSubDrawer.BOOKMARKS },
                        )
                        SheetTile(
                            icon = SolarIcons.HISTORY,
                            label = "History",
                            modifier = Modifier.weight(1f),
                            onClick = { drawer = SheetSubDrawer.HISTORY },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SheetTile(
                            icon = SolarIcons.DOWNLOAD,
                            label = "Downloads",
                            modifier = Modifier.weight(1f),
                            onClick = { drawer = SheetSubDrawer.DOWNLOADS },
                        )
                        SheetToggleTile(
                            icon = SolarIcons.DESKTOP,
                            label = "Desktop",
                            checked = state.desktopMode,
                            enabled = !compactDisplay.isExtensionPage,
                            modifier = Modifier.weight(1f),
                            onToggle = { onToggleDesktop(!state.desktopMode) },
                        )
                        SheetToggleTile(
                            icon = SolarIcons.GLOBE,
                            label = "Translate",
                            checked = isTranslated,
                            enabled = translateEnabled,
                            modifier = Modifier
                                .weight(1f)
                                .then(
                                    if (!translateSubtitle.isNullOrBlank()) {
                                        Modifier.semantics { contentDescription = "Translate, $translateSubtitle" }
                                    } else {
                                        Modifier
                                    },
                                ),
                            onToggle = {
                                onDismiss()
                                onOpenTranslate()
                            },
                        )
                        SheetTile(
                            icon = SolarIcons.SETTINGS,
                            label = "Settings",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onDismiss()
                                onOpenSettings()
                            },
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                if (!state.isPrivate && (state.url.startsWith("https://") || state.url.startsWith("http://"))) {
                    val label = when {
                        installedWebAppName != null -> "Open $installedWebAppName"
                        canInstallWebApp -> "Install app"
                        else -> "Add to Home screen"
                    }
                    val icon = when {
                        installedWebAppName != null -> SolarIcons.PHONE
                        canInstallWebApp -> SolarIcons.DOWNLOAD
                        else -> SolarIcons.ADD
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(tokens.dockFill)
                            .etchedClickable(RoundedCornerShape(18.dp), onClickLabel = label) {
                                onDismiss()
                                when {
                                    installedWebAppName != null -> onOpenInstalledWebApp()
                                    canInstallWebApp -> onInstallWebApp()
                                    else -> onAddHomeShortcut()
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SolarIcon(
                            icon = icon,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        SolarIcon(
                            icon = SolarIcons.CHEVRON_RIGHT,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (installedWebAppName == null) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(tokens.dockFill)
                                .etchedClickable(RoundedCornerShape(18.dp), onClickLabel = "Create site shortcut") {
                                    onDismiss()
                                    onCreateSiteShortcut()
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SolarIcon(
                                icon = SolarIcons.GLOBE,
                                contentDescription = null,
                                tint = scheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Create site shortcut",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            SolarIcon(
                                icon = SolarIcons.CHEVRON_RIGHT,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                // Bottom Dock: 64dp tall, 32dp radius, glass, 16dp side margin, 6 equal 48dp buttons
                val hasActiveExtensionBadge = extensions.any {
                    it.enabled && (it.hasAction || !it.badgeText.isNullOrBlank())
                }
                val dockShape = RoundedCornerShape(32.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(64.dp)
                        .clip(dockShape)
                        .background(tokens.dockFill)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    DockButton(
                        icon = SolarIcons.LINEAR_BACK,
                        contentDescription = "Back",
                        enabled = state.canGoBack,
                        onClick = {
                            onBack()
                            onDismiss()
                        },
                    )
                    DockButton(
                        icon = SolarIcons.LINEAR_FORWARD,
                        contentDescription = "Forward",
                        enabled = state.canGoForward,
                        onClick = {
                            onForward()
                            onDismiss()
                        },
                    )
                    DockButton(
                        icon = if (state.isLoading) SolarIcons.LINEAR_STOP else SolarIcons.LINEAR_RELOAD,
                        contentDescription = if (state.isLoading) "Stop" else "Reload",
                        onClick = {
                            onReloadOrStop()
                            onDismiss()
                        },
                    )
                    DockButton(
                        icon = SolarIcons.LINEAR_EXTENSIONS,
                        contentDescription = "Extensions",
                        showBadgeDot = hasActiveExtensionBadge,
                        onLongClick = {
                            onDismiss()
                            onOpenExtensions()
                        },
                        onClick = { drawer = SheetSubDrawer.EXTENSIONS },
                    )
                    DockButton(
                        icon = SolarIcons.LINEAR_SHARE,
                        contentDescription = "Share",
                        onClick = {
                            val canSend = syncDevices.isNotEmpty() &&
                                !state.isPrivate &&
                                com.etched.browser.browser.sync.SyncIds.isAllowedSyncUrl(state.url)
                            if (canSend) {
                                drawer = SheetSubDrawer.SEND_TO_DEVICE
                            } else {
                                onShare()
                                onDismiss()
                            }
                        },
                    )
                    DockButton(
                        icon = if (isBookmarked) SolarIcons.LINEAR_BOOKMARK_FILLED else SolarIcons.LINEAR_BOOKMARK,
                        contentDescription = if (isBookmarked) "Remove bookmark" else "Bookmark",
                        tint = if (isBookmarked) scheme.primary else scheme.onSurfaceVariant,
                        isToggle = true,
                        checked = isBookmarked,
                        onClick = onToggleBookmark,
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetTile(
    icon: SolarIcons,
    label: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .height(80.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .etchedClickable(
                shape = shape,
                enabled = enabled,
                onClickLabel = label,
                onClick = onClick,
            )
            .background(tokens.tileFill)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        SolarIcon(
            icon = icon,
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SheetToggleTile(
    icon: SolarIcons,
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val shape = RoundedCornerShape(20.dp)
    val animationsEnabled = rememberAnimationsEnabled()
    val duration = if (animationsEnabled) EtchedMotion.COLOR_CROSSFADE_MS else 0
    val fill by animateColorAsState(
        targetValue = if (checked) scheme.primaryContainer else tokens.tileFill,
        animationSpec = tween(durationMillis = duration),
        label = "tileToggleFill",
    )
    val fg by animateColorAsState(
        targetValue = if (checked) scheme.onPrimaryContainer else scheme.onSurface,
        animationSpec = tween(durationMillis = duration),
        label = "tileToggleFg",
    )
    val iconTint by animateColorAsState(
        targetValue = if (checked) scheme.onPrimaryContainer else scheme.primary,
        animationSpec = tween(durationMillis = duration),
        label = "tileToggleIcon",
    )

    Column(
        modifier = modifier
            .height(80.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .semantics {
                toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
                stateDescription = if (checked) "On" else "Off"
                contentDescription = label
            }
            .etchedClickable(
                shape = shape,
                enabled = enabled,
                onClickLabel = label,
                onClick = onToggle,
            )
            .background(fill)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        SolarIcon(
            icon = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DockButton(
    icon: SolarIcons,
    contentDescription: String,
    enabled: Boolean = true,
    tint: androidx.compose.ui.graphics.Color? = null,
    showBadgeDot: Boolean = false,
    isToggle: Boolean = false,
    checked: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val resolvedTint = tint ?: scheme.onSurfaceVariant
    val a11yModifier = if (isToggle) {
        Modifier.semantics {
            toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
            stateDescription = if (checked) "Saved" else "Not saved"
        }
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .size(48.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .then(a11yModifier)
            .then(
                if (onLongClick != null) {
                    Modifier.etchedCombinedClickable(
                        shape = CircleShape,
                        enabled = enabled,
                        onClickLabel = contentDescription,
                        onLongClickLabel = "Manage extensions",
                        onLongClick = onLongClick,
                        onClick = onClick,
                    )
                } else {
                    Modifier.etchedClickable(
                        shape = CircleShape,
                        enabled = enabled,
                        onClickLabel = contentDescription,
                        onClick = onClick,
                    )
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        SolarIcon(
            icon = icon,
            contentDescription = contentDescription,
            tint = resolvedTint,
            modifier = Modifier.size(24.dp),
        )
        if (showBadgeDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 10.dp, end = 10.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(scheme.tertiary),
            )
        }
    }
}
