// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import com.etched.browser.coreui.overlays.AnchoredMenuGeometry
import com.etched.browser.coreui.overlays.EtchedAnchoredMenu
import com.etched.browser.coreui.overlays.EtchedMenuOption
import com.etched.browser.coreui.overlays.LocalOverlayPortal
import com.etched.browser.coreui.overlays.LocalOverlayStackDepth
import com.etched.browser.coreui.overlays.PortalEntry
import com.etched.browser.coreui.overlays.resolveOverlayBackdrop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import com.etched.browser.coreui.overlays.AnchoredRectPx
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.util.UUID
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.CoverCarouselLayout
import com.etched.browser.browser.CoverFrostCurve
import com.etched.browser.browser.CoverPagingConfig
import com.etched.browser.browser.CoverPagingController
import com.etched.browser.browser.TabLayoutMode
import com.etched.browser.browser.VerticalTabStackLayout
import com.etched.browser.coreui.BuildConfig
import com.etched.browser.coreui.components.GlassIconButton
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.BackdropLayerKind
import com.etched.browser.coreui.theme.BackdropLayerSource
import com.etched.browser.coreui.theme.EtchedContrast
import com.etched.browser.coreui.theme.EtchedTheme
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.etchedCachedSoftShadow
import com.etched.browser.coreui.theme.etchedSoftShadow
import com.etched.browser.coreui.theme.SnapshotBlurBackdrop
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import com.etched.browser.coreui.theme.rememberBackdropLayer
import com.etched.browser.engineapi.ArchivedTabRecord
import com.etched.browser.engineapi.ClosedTabRecord
import com.etched.browser.engineapi.EssentialRecord
import com.etched.browser.engineapi.FaviconContrastAnalyzer
import com.etched.browser.engineapi.SpaceRecord
import com.etched.browser.engineapi.TabRecord
import com.etched.browser.engineapi.UrlParser
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private typealias FloatAnimatable = Animatable<Float, androidx.compose.animation.core.AnimationVector1D>

@Composable
fun TabSwitcherScreen(
    settings: BrowserSettings,
    tabs: List<TabRecord>,
    selectedTabId: String?,
    closedTabs: List<ClosedTabRecord>,
    archivedTabs: List<ArchivedTabRecord>,
    undoTab: TabRecord?,
    layoutMode: TabLayoutMode,
    profilesState: ShellProfilesState = ShellProfilesState(),
    initialShowArchive: Boolean = false,
    thumbnailProvider: (String) -> Bitmap?,
    blurredThumbnailProvider: (String) -> Bitmap? = { null },
    onPrefetchBlurredThumbnails: (List<String>) -> Unit = {},
    faviconFor: (String) -> Bitmap? = { null },
    faviconForTab: (String, Boolean) -> Bitmap? = { url, isPrivate ->
        if (isPrivate) null else faviconFor(url)
    },
    pageColorFor: (String) -> Int? = { null },
    glassEnabled: Boolean,
    glassIntensity: Float,
    onSelectTab: (String) -> Unit,
    onSwitchProfile: (String) -> Unit = {},
    onManageProfiles: () -> Unit = {},
    onCloseTab: (String) -> Unit,
    onTogglePinTab: (String) -> Unit = {},
    onToggleKeepTabOpen: (String) -> Unit = {},
    spacesState: com.etched.browser.browser.SpacesUiState = com.etched.browser.browser.SpacesUiState(),
    onSelectSpace: (String) -> Unit = {},
    onCreateSpace: (String) -> Unit = {},
    onDeleteSpace: (String) -> Unit = {},
    onCreateFolder: (String) -> Unit = {},
    onDeleteFolder: (String) -> Unit = {},
    onMoveTabToSpace: (String, String?) -> Unit = { _, _ -> },
    onMoveTabToFolder: (String, String?) -> Unit = { _, _ -> },
    onAddEssential: (String, String) -> Unit = { _, _ -> },
    onRemoveEssential: (String) -> Unit = {},
    onChangeLayoutMode: (TabLayoutMode) -> Unit = {},
    onCloseAllTabs: (Boolean) -> Unit = {},
    onUndoClose: () -> Unit,
    onReopenClosed: (String) -> Unit,
    onRestoreArchived: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onCloseSwitcher: () -> Unit,
) {
    val effectiveHazeState: HazeState? = null
    val resolvedBackdrop = com.etched.browser.coreui.overlays.resolveOverlayBackdrop(
        layerId = "screen_TAB_SWITCHER",
        kind = com.etched.browser.coreui.theme.BackdropLayerKind.FULLSCREEN_SCREEN,
    )
    var privateFilter by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var searchExpanded by remember { mutableStateOf(false) }
    val searchKeyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(searchQuery) {
        kotlinx.coroutines.delay(100L)
        debouncedQuery = searchQuery
    }
    fun collapseSearch() {
        searchExpanded = false
        searchQuery = ""
        debouncedQuery = ""
        searchKeyboard?.hide()
    }
    var showOverflow by remember { mutableStateOf(false) }
    var showProfileSheet by remember { mutableStateOf(false) }
    var profileChipBounds by remember { mutableStateOf<AnchoredRectPx?>(null) }
    val profileChipFocusRequester = remember { FocusRequester() }
    var showSpaceMenu by remember { mutableStateOf(false) }
    var spaceChipBounds by remember { mutableStateOf<AnchoredRectPx?>(null) }
    val spaceChipFocusRequester = remember { FocusRequester() }
    var showRecentlyClosed by remember { mutableStateOf(false) }
    var showArchive by remember(initialShowArchive) { mutableStateOf(initialShowArchive) }
    var actionMenuTab by remember { mutableStateOf<TabRecord?>(null) }
    var essentialMenuTarget by remember { mutableStateOf<EssentialRecord?>(null) }
    val openEssential: (EssentialRecord) -> Unit = { ess ->
        val match = tabs.firstOrNull { !it.isPrivate && it.url == ess.url }
        if (match != null) {
            onSelectTab(match.id)
        } else {
            onNewTab(false)
        }
    }
    var selectedFolderFilterId by remember(spacesState.activeSpaceId, privateFilter) { mutableStateOf<String?>(null) }
    var showCreateSpaceDialog by remember { mutableStateOf(false) }
    var newSpaceDraft by remember { mutableStateOf("") }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var newFolderDraft by remember { mutableStateOf("") }

    com.etched.browser.coreui.theme.RegisterBackHandler(
        com.etched.browser.browser.BackPriority.TAB_OVERVIEW,
        enabled = actionMenuTab != null || essentialMenuTarget != null ||
            showCreateSpaceDialog || showCreateFolderDialog ||
            showProfileSheet || showSpaceMenu || showRecentlyClosed || showArchive || searchExpanded,
    ) {
        when {
            showCreateSpaceDialog -> showCreateSpaceDialog = false
            showCreateFolderDialog -> showCreateFolderDialog = false
            actionMenuTab != null -> actionMenuTab = null
            essentialMenuTarget != null -> essentialMenuTarget = null
            showProfileSheet -> showProfileSheet = false
            showSpaceMenu -> showSpaceMenu = false
            searchExpanded -> collapseSearch()
            else -> {
                showRecentlyClosed = false
                showArchive = false
            }
        }
    }

    val countsByProfile = remember(tabs) {
        com.etched.browser.browser.ProfileTabRules.nonPrivateCountsByProfile(tabs)
    }
    val defaultSpaceId = remember(spacesState.spaces) {
        spacesState.spaces.firstOrNull { it.isDefault }?.id ?: spacesState.spaces.firstOrNull()?.id.orEmpty()
    }
    val activeSpace = remember(spacesState.spaces, spacesState.activeSpaceId) {
        spacesState.spaces.firstOrNull { it.id == spacesState.activeSpaceId }
            ?: spacesState.spaces.firstOrNull { it.isDefault }
            ?: spacesState.spaces.firstOrNull()
    }
    val activeSpaceName = activeSpace?.name?.ifBlank { "Default" } ?: "Spaces"
    val tabCountsBySpace = remember(tabs, profilesState.activeProfileId, defaultSpaceId) {
        com.etched.browser.browser.ProfileTabRules
            .visibleTabs(tabs, profilesState.activeProfileId, isPrivate = false)
            .groupingBy { it.spaceId ?: defaultSpaceId }
            .eachCount()
    }
    val filtered = remember(
        tabs,
        profilesState.activeProfileId,
        privateFilter,
        debouncedQuery,
        settings.privateTabLockEnabled,
        spacesState.spaces,
        spacesState.activeSpaceId,
        defaultSpaceId,
        selectedFolderFilterId,
    ) {
        val q = debouncedQuery.trim()
        com.etched.browser.browser.ProfileTabRules
            .visibleTabs(tabs, profilesState.activeProfileId, privateFilter)
            .filter { t ->
                if (privateFilter || spacesState.spaces.size <= 1) {
                    true
                } else {
                    val tabSpace = t.spaceId ?: defaultSpaceId
                    tabSpace == spacesState.activeSpaceId
                }
            }
            .filter { t ->
                privateFilter || selectedFolderFilterId == null || t.folderId == selectedFolderFilterId
            }
            .map { t ->
                if (settings.privateTabLockEnabled && t.isPrivate) {
                    t.copy(title = "Private tab", url = "about:blank")
                } else {
                    t
                }
            }
            .filter { t ->
                q.isEmpty() || t.title.contains(q, ignoreCase = true) || t.url.contains(q, ignoreCase = true)
            }
    }
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    LaunchedEffect(listState.isScrollInProgress, gridState.isScrollInProgress) {
        if (listState.isScrollInProgress || gridState.isScrollInProgress) {
            if (showProfileSheet) showProfileSheet = false
            if (showSpaceMenu) showSpaceMenu = false
        }
    }
    LaunchedEffect(privateFilter) {
        if (privateFilter) {
            showProfileSheet = false
            showSpaceMenu = false
        }
    }
    LaunchedEffect(selectedTabId, privateFilter, showArchive, showRecentlyClosed) {
        if (!showArchive && !showRecentlyClosed) {
            val idx = filtered.indexOfFirst { it.id == selectedTabId }
            if (idx >= 0) {
                if (layoutMode == TabLayoutMode.GRID) gridState.scrollToItem(idx)
                else listState.scrollToItem(idx)
            }
        }
    }

    val content: @Composable () -> Unit = {
        val tokens = EtchedThemeTokens.colors
        val scheme = MaterialTheme.colorScheme
        Box(modifier = Modifier.fillMaxSize()) {
            SnapshotBlurBackdrop(
                snapshot = resolvedBackdrop.snapshot,
                hazeState = effectiveHazeState,
                blurFullScreen = true,
                glassEnabled = glassEnabled,
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when {
                        privateFilter -> {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                GlassSurface(
                                    hazeState = effectiveHazeState,
                                    glassEnabled = glassEnabled,
                                    glassIntensity = glassIntensity,
                                    shape = CircleShape,
                                    preBlurredBackdrop = true,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 40.dp)
                                            .semantics(mergeDescendants = true) {
                                                contentDescription = "Private browsing"
                                            }
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        SolarIcon(
                                            icon = SolarIcons.PRIVATE,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = "Private",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        profilesState.showSwitcher -> {
                            val activeProf = profilesState.activeProfile
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .focusRequester(profileChipFocusRequester)
                                        .onGloballyPositioned { coords ->
                                            val b = coords.boundsInRoot()
                                            profileChipBounds = AnchoredRectPx(b.left, b.top, b.right, b.bottom)
                                        }
                                        .semantics(mergeDescendants = true) {
                                            contentDescription = "Profile: ${activeProf.name}"
                                        }
                                        .etchedClickable(CircleShape, onClickLabel = "Switch profile") {
                                            showSpaceMenu = false
                                            showProfileSheet = true
                                        },
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    GlassSurface(
                                        hazeState = effectiveHazeState,
                                        glassEnabled = glassEnabled,
                                        glassIntensity = glassIntensity,
                                        shape = CircleShape,
                                        preBlurredBackdrop = true,
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            ProfileAvatar(profile = activeProf, size = 26.dp)
                                            Text(
                                                text = activeProf.name,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            SolarIcon(
                                                icon = SolarIcons.OUTLINE_CHEVRON_DOWN,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        else -> Text(
                            text = "Tabs",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // Single style switcher: shows the CURRENT style icon,
                    // tap cycles Cover -> Grid -> List -> Stack.
                    Box(
                        modifier = Modifier.semantics(mergeDescendants = true) {
                            liveRegion = LiveRegionMode.Polite
                            contentDescription = "${layoutMode.label} layout"
                        },
                    ) {
                        val styleHaptic = LocalHapticFeedback.current
                        val styleAnimations = com.etched.browser.coreui.theme.rememberAnimationsEnabled()
                        AnimatedContent(
                            targetState = layoutMode,
                            transitionSpec = {
                                (fadeIn(tween(if (styleAnimations) 150 else 0)) +
                                    scaleIn(tween(if (styleAnimations) 150 else 0), initialScale = 0.8f)) togetherWith
                                    (fadeOut(tween(if (styleAnimations) 150 else 0)) +
                                        scaleOut(tween(if (styleAnimations) 150 else 0), targetScale = 0.8f))
                            },
                            label = "tabStyleIcon",
                        ) { mode ->
                            GlassIconButton(
                                icon = tabLayoutIcon(mode),
                                contentDescription = "Tab layout: ${layoutMode.label}. Tap to switch to ${layoutMode.next().label}",
                                hazeState = effectiveHazeState,
                                glassEnabled = glassEnabled,
                                onClick = {
                                    styleHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onChangeLayoutMode(layoutMode.next())
                                },
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    GlassIconButton(
                        icon = SolarIcons.MENU,
                        contentDescription = "More",
                        hazeState = effectiveHazeState,
                        glassEnabled = glassEnabled,
                        onClick = { showOverflow = true },
                    )
                    Spacer(Modifier.width(8.dp))
                    GlassIconButton(
                        icon = SolarIcons.CLOSE,
                        contentDescription = "Close Tabs",
                        hazeState = effectiveHazeState,
                        glassEnabled = glassEnabled,
                        onClick = onCloseSwitcher,
                    )
                }

            val stripAnimations = com.etched.browser.coreui.theme.rememberAnimationsEnabled()
            val showSpaceChip = !privateFilter && !showRecentlyClosed && !showArchive &&
                (spacesState.spaces.size > 1 || spacesState.essentials.isNotEmpty())
            val showFoldersStrip = !privateFilter && !showRecentlyClosed && !showArchive &&
                spacesState.folders.isNotEmpty()

            if (showSpaceChip || showFoldersStrip) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (showSpaceChip) {
                        val chevronRotation by animateFloatAsState(
                            targetValue = if (showSpaceMenu) 180f else 0f,
                            animationSpec = tween(durationMillis = if (stripAnimations) 160 else 0),
                            label = "spaceChevronRotation",
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .focusRequester(spaceChipFocusRequester)
                                    .onGloballyPositioned { coords ->
                                        val b = coords.boundsInRoot()
                                        spaceChipBounds = AnchoredRectPx(b.left, b.top, b.right, b.bottom)
                                    }
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = "Space: $activeSpaceName"
                                        stateDescription = if (showSpaceMenu) "Expanded" else "Collapsed"
                                    }
                                    .etchedClickable(
                                        CircleShape,
                                        onClickLabel = if (showSpaceMenu) "Close spaces menu" else "Open spaces menu",
                                    ) {
                                        showProfileSheet = false
                                        showSpaceMenu = !showSpaceMenu
                                    },
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                GlassSurface(
                                    hazeState = effectiveHazeState,
                                    glassEnabled = glassEnabled,
                                    glassIntensity = glassIntensity,
                                    shape = CircleShape,
                                    preBlurredBackdrop = true,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(
                                            start = 12.dp,
                                            end = 10.dp,
                                            top = 7.dp,
                                            bottom = 7.dp,
                                        ),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = activeSpaceName,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = scheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 220.dp),
                                        )
                                        SolarIcon(
                                            icon = SolarIcons.OUTLINE_CHEVRON_DOWN,
                                            contentDescription = null,
                                            tint = scheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .size(14.dp)
                                                .graphicsLayer { rotationZ = chevronRotation },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (showFoldersStrip) {
                        val foldersListState = rememberLazyListState()
                        LazyRow(
                            state = foldersListState,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalEdgeFade(
                                    showStart = foldersListState.canScrollBackward,
                                    showEnd = foldersListState.canScrollForward,
                                    maskColor = scheme.onSurface,
                                ),
                        ) {
                            items(spacesState.folders, key = { it.id }) { fld ->
                                val active = selectedFolderFilterId == fld.id
                                val chipShape = RoundedCornerShape(12.dp)
                                GlassSurface(
                                    hazeState = effectiveHazeState,
                                    glassEnabled = glassEnabled,
                                    shape = chipShape,
                                    preBlurredBackdrop = true,
                                    tintOverride = if (active) scheme.secondaryContainer else null,
                                    innerModifier = Modifier
                                        .defaultMinSize(minHeight = 36.dp)
                                        .combinedClickable(
                                            onClick = {
                                                selectedFolderFilterId = if (active) null else fld.id
                                            },
                                            onLongClick = {
                                                if (active) selectedFolderFilterId = null
                                                onDeleteFolder(fld.id)
                                            },
                                        ),
                                ) {
                                    Text(
                                        text = fld.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .widthIn(max = 156.dp)
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    showRecentlyClosed -> {
                        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                TextButton(onClick = { showRecentlyClosed = false }) { Text("← Back to Tabs") }
                            }
                            items(closedTabs.reversed(), key = { it.record.id }, contentType = { "closed" }) { closed ->
                                GlassSurface(effectiveHazeState, glassEnabled, glassIntensity, RoundedCornerShape(20.dp), preBlurredBackdrop = true) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .etchedClickable(RoundedCornerShape(20.dp)) {
                                                onReopenClosed(closed.record.id)
                                                showRecentlyClosed = false
                                            }
                                            .padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        SolarIcon(
                                            SolarIcons.UNDO,
                                            null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(closed.record.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                            Text(closed.record.url, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    showArchive -> {
                        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                TextButton(onClick = { showArchive = false }) { Text("← Back to Tabs") }
                            }
                            items(archivedTabs, key = { it.id }, contentType = { "archived" }) { item ->
                                GlassSurface(effectiveHazeState, glassEnabled, glassIntensity, RoundedCornerShape(20.dp), preBlurredBackdrop = true) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .etchedClickable(RoundedCornerShape(20.dp)) {
                                                onRestoreArchived(item.id)
                                                showArchive = false
                                            }
                                            .padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        SolarIcon(
                                            SolarIcons.ARCHIVE,
                                            null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                            Text(item.url, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    filtered.isEmpty() -> {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                if (searchExpanded && debouncedQuery.isNotBlank()) {
                                    "No tabs found"
                                } else if (privateFilter) {
                                    "No Private Tabs"
                                } else {
                                    "No Open Tabs"
                                },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            )
                            if (privateFilter) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Private tabs aren't saved to your history or disk.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    layoutMode == TabLayoutMode.COVER_FLOW -> {
                        // Recents fan: ONE gesture owner on the root Box and ONE
                        // CoverPagingController owning fractional scrollPos.
                        val coverHaptic = LocalHapticFeedback.current
                        val coverAnimations = com.etched.browser.coreui.theme.rememberAnimationsEnabled()
                        val reduceMotion = !coverAnimations
                        val coverRtl = androidx.compose.ui.platform.LocalLayoutDirection.current ==
                            androidx.compose.ui.unit.LayoutDirection.Rtl
                        val coverScope = rememberCoroutineScope()
                        val controller = remember { CoverPagingController() }
                        var focusedTabId by rememberSaveable { mutableStateOf(selectedTabId) }
                        var previousIds by remember { mutableStateOf<List<String>>(emptyList()) }
                        var scrollPosState by remember { mutableFloatStateOf(0f) }
                        var animJob by remember { mutableStateOf<Job?>(null) }
                        val dismissOffsets = remember { mutableStateMapOf<String, Float>() }
                        val flyOffProgressMap = remember { mutableStateMapOf<String, Float>() }
                        var dismissJob by remember { mutableStateOf<Job?>(null) }
                        val coverContext = androidx.compose.ui.platform.LocalContext.current
                        val blurAvailable = glassEnabled &&
                            !com.etched.browser.coreui.theme.isReduceTransparencyOrPowerSave(coverContext)

                        controller.onFocusedIndexChanged = { _ ->
                            coverHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        controller.debugTraceLogger = if (BuildConfig.DEBUG) {
                            { trace ->
                                android.util.Log.d(
                                    "etched.cover",
                                    "start=${trace.startIndex} vPx=${trace.releaseVelocityPxPerSec} " +
                                        "vCards=${trace.releaseVelocityCardsPerSec} drag=${trace.dragDeltaCards} " +
                                        "delta=${trace.delta} target=${trace.chosenTarget} " +
                                        "settleMs=${trace.settleTimeMs} path=${trace.transitions.joinToString("->")}",
                                )
                            }
                        } else {
                            null
                        }

                        fun launchSpringLoop() {
                            animJob?.cancel()
                            if (!controller.isAnimating) {
                                scrollPosState = controller.position
                                focusedTabId = filtered.getOrNull(controller.focusedIndex)?.id
                                return
                            }
                            animJob = coverScope.launch {
                                var lastNanos = 0L
                                while (controller.isAnimating) {
                                    withFrameNanos { frameNanos ->
                                        if (lastNanos == 0L) {
                                            lastNanos = frameNanos
                                        } else {
                                            val dtSec = (frameNanos - lastNanos) / 1_000_000_000f
                                            lastNanos = frameNanos
                                            controller.stepFrame(dtSec)
                                            scrollPosState = controller.position
                                        }
                                    }
                                }
                                scrollPosState = controller.position
                                focusedTabId = filtered.getOrNull(controller.focusedIndex)?.id
                            }
                        }

                        val currentIds = remember(filtered) { filtered.map { it.id } }
                        LaunchedEffect(currentIds, selectedTabId, reduceMotion) {
                            val preferred = focusedTabId?.takeIf { it in currentIds } ?: selectedTabId
                            controller.onItemsChanged(
                                oldIds = previousIds,
                                newIds = currentIds,
                                preferredSelectedId = preferred,
                                reduceMotion = reduceMotion,
                            )
                            previousIds = currentIds
                            scrollPosState = controller.position
                            focusedTabId = filtered.getOrNull(controller.focusedIndex)?.id
                            if (controller.isAnimating) {
                                launchSpringLoop()
                            }
                        }

                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val density = LocalDensity.current
                            val containerWPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                            val containerHPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
                            val labelHeightDp = (30f * density.fontScale.coerceAtLeast(1f)).coerceAtLeast(30f).dp
                            val labelHPx = with(density) { (labelHeightDp + 6.dp).toPx() }
                            val (cardWPx, cardHPx) = CoverCarouselLayout.focusedCardSizePx(
                                containerWidthPx = containerWPx,
                                containerHeightPx = containerHPx,
                                labelHeightPx = labelHPx,
                            )
                            val cardW = with(density) { cardWPx.toDp() }
                            val cardH = with(density) { cardHPx.toDp() }
                            val cardPitchPx = CoverCarouselLayout.cardPitchPx(cardWPx, controller.config)
                            val dismissThresholdPx = with(density) { controller.config.dismissThresholdDp.dp.toPx() }
                            val dismissVelocityThresholdPx = with(density) {
                                controller.config.dismissVelocityDpPerSec.dp.toPx()
                            }
                            val hitPose = remember { CoverCarouselLayout.MutablePose() }
                            val velocityTracker = remember { VelocityTracker() }

                            fun hitIndexAt(
                                xPx: Float,
                                yPx: Float,
                                pos: Float,
                                centerXPx: Float,
                                centerYPx: Float,
                            ): Int? {
                                val count = filtered.size
                                if (count <= 0) return null
                                val center = CoverCarouselLayout.nearestIndex(pos, count)
                                val minIdx = (center - 3).coerceAtLeast(0)
                                val maxIdx = (center + 3).coerceAtMost(count - 1)
                                var bestIndex: Int? = null
                                var bestDist = Float.MAX_VALUE
                                for (index in minIdx..maxIdx) {
                                    if (!CoverCarouselLayout.isVisible(index, pos, controller.config)) continue
                                    val dist = abs(index - pos)
                                    if (dist >= bestDist) continue
                                    CoverCarouselLayout.computePoseInto(
                                        index = index,
                                        scrollPosition = pos,
                                        focusedWidthPx = cardWPx,
                                        cardPitchPx = cardPitchPx,
                                        rtl = coverRtl,
                                        reduceMotion = reduceMotion,
                                        out = hitPose,
                                        config = controller.config,
                                    )
                                    val cx = centerXPx + hitPose.translationXPx
                                    val halfW = cardWPx * hitPose.scale / 2f
                                    val halfCol = (cardHPx + labelHPx) * hitPose.scale / 2f
                                    if (xPx in (cx - halfW)..(cx + halfW) &&
                                        yPx in (centerYPx - halfCol)..(centerYPx + halfCol)
                                    ) {
                                        bestDist = dist
                                        bestIndex = index
                                    }
                                }
                                return bestIndex
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .onPreviewKeyEvent { keyEvent ->
                                        if (keyEvent.nativeKeyEvent.action != android.view.KeyEvent.ACTION_DOWN) {
                                            return@onPreviewKeyEvent false
                                        }
                                        val nearest = CoverCarouselLayout.nearestIndex(controller.position, filtered.size)
                                        when (keyEvent.nativeKeyEvent.keyCode) {
                                            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> {
                                                controller.animateToIndex(
                                                    nearest + if (coverRtl) 1 else -1,
                                                    filtered.size,
                                                    reduceMotion,
                                                )
                                                launchSpringLoop()
                                            }
                                            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                                controller.animateToIndex(
                                                    nearest + if (coverRtl) -1 else 1,
                                                    filtered.size,
                                                    reduceMotion,
                                                )
                                                launchSpringLoop()
                                            }
                                            android.view.KeyEvent.KEYCODE_ENTER,
                                            android.view.KeyEvent.KEYCODE_NUMPAD_ENTER ->
                                                filtered.getOrNull(nearest)?.let { onSelectTab(it.id) }
                                            android.view.KeyEvent.KEYCODE_DEL,
                                            android.view.KeyEvent.KEYCODE_FORWARD_DEL ->
                                                filtered.getOrNull(nearest)?.let { onCloseTab(it.id) }
                                            else -> return@onPreviewKeyEvent false
                                        }
                                        true
                                    }
                                    .pointerInput(
                                        filtered.size,
                                        coverRtl,
                                        reduceMotion,
                                        cardPitchPx,
                                        cardWPx,
                                        cardHPx,
                                        containerWPx,
                                    ) {
                                        val touchSlopPx = viewConfiguration.touchSlop
                                        awaitPointerEventScope {
                                            while (true) {
                                                val down = awaitPointerEvent(
                                                    androidx.compose.ui.input.pointer.PointerEventPass.Initial,
                                                ).changes.firstOrNull { it.changedToDownIgnoreConsumed() }
                                                    ?: continue
                                                // Synchronously cancel any running animator and grab at exact p.
                                                animJob?.cancel()
                                                animJob = null
                                                controller.onTouchDown(filtered.size)
                                                scrollPosState = controller.position
                                                down.consume()

                                                val startX = down.position.x
                                                val startY = down.position.y
                                                val startTime = down.uptimeMillis
                                                var axis = 0
                                                var dismissTabId: String? = null
                                                velocityTracker.resetTracking()
                                                velocityTracker.addPosition(down.uptimeMillis, down.position)

                                                var finished = false
                                                while (!finished) {
                                                    val event = awaitPointerEvent(
                                                        androidx.compose.ui.input.pointer.PointerEventPass.Initial,
                                                    )
                                                    val change = event.changes.firstOrNull { it.id == down.id }
                                                    if (change == null) {
                                                        if (axis == 1) {
                                                            controller.onDragCancel(reduceMotion)
                                                            launchSpringLoop()
                                                        }
                                                        finished = true
                                                        break
                                                    }
                                                    if (!change.pressed) {
                                                        val velocity = velocityTracker.calculateVelocity()
                                                        when (axis) {
                                                            1 -> {
                                                                controller.onDragEnd(
                                                                    velocityXPxPerSec = velocity.x,
                                                                    cardPitchPx = cardPitchPx,
                                                                    containerWidthPx = containerWPx,
                                                                    density = density.density,
                                                                    rtl = coverRtl,
                                                                    reduceMotion = reduceMotion,
                                                                )
                                                                launchSpringLoop()
                                                            }
                                                            -1 -> {
                                                                val tabId = dismissTabId
                                                                if (tabId != null) {
                                                                    val curOffset = dismissOffsets[tabId] ?: 0f
                                                                    if (CoverCarouselLayout.shouldDismiss(
                                                                            dyPx = curOffset,
                                                                            velocityYPxPerSec = velocity.y,
                                                                            thresholdPx = dismissThresholdPx,
                                                                            velocityThresholdPxPerSec = dismissVelocityThresholdPx,
                                                                        )
                                                                    ) {
                                                                        dismissJob?.cancel()
                                                                        dismissJob = coverScope.launch {
                                                                            val targetY = -dismissThresholdPx * 4f
                                                                            val startYOffset = curOffset
                                                                            val span = (startYOffset - targetY).coerceAtLeast(1f)
                                                                            val anim = Animatable(curOffset)
                                                                            anim.animateTo(
                                                                                targetY,
                                                                                tween(
                                                                                    durationMillis = if (reduceMotion) 0 else 200,
                                                                                    easing = androidx.compose.animation.core.FastOutSlowInEasing,
                                                                                ),
                                                                            ) {
                                                                                dismissOffsets[tabId] = value
                                                                                flyOffProgressMap[tabId] =
                                                                                    ((startYOffset - value) / span).coerceIn(0f, 1f)
                                                                            }
                                                                            onCloseTab(tabId)
                                                                            dismissOffsets.remove(tabId)
                                                                            flyOffProgressMap.remove(tabId)
                                                                        }
                                                                    } else {
                                                                        dismissJob?.cancel()
                                                                        dismissJob = coverScope.launch {
                                                                            flyOffProgressMap.remove(tabId)
                                                                            val anim = Animatable(curOffset)
                                                                            anim.animateTo(
                                                                                0f,
                                                                                spring(dampingRatio = 1.0f, stiffness = 300f),
                                                                            ) {
                                                                                dismissOffsets[tabId] = value
                                                                            }
                                                                            dismissOffsets.remove(tabId)
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                            else -> {
                                                                if (change.changedToUp()) {
                                                                    if (!controller.shouldOpenOnTap()) {
                                                                        // Tapping while moving only stops motion.
                                                                        controller.onTapUpWhileStopping(reduceMotion)
                                                                        launchSpringLoop()
                                                                    } else {
                                                                        val heldMs = change.uptimeMillis - startTime
                                                                        val posNow = controller.position
                                                                        val hit = hitIndexAt(
                                                                            startX,
                                                                            startY,
                                                                            posNow,
                                                                            size.width / 2f,
                                                                            size.height / 2f,
                                                                        )
                                                                        if (hit != null) {
                                                                            val tab = filtered[hit]
                                                                            when {
                                                                                heldMs >= 400L -> {
                                                                                    coverHaptic.performHapticFeedback(
                                                                                        HapticFeedbackType.LongPress,
                                                                                    )
                                                                                    actionMenuTab = tab
                                                                                }
                                                                                hit == CoverCarouselLayout.nearestIndex(
                                                                                    posNow,
                                                                                    filtered.size,
                                                                                ) -> onSelectTab(tab.id)
                                                                                else -> {
                                                                                    controller.animateToIndex(
                                                                                        hit,
                                                                                        filtered.size,
                                                                                        reduceMotion,
                                                                                    )
                                                                                    launchSpringLoop()
                                                                                }
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                        finished = true
                                                        break
                                                    }

                                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                                    val dxTotal = change.position.x - startX
                                                    val dyTotal = change.position.y - startY
                                                    if (axis == 0 &&
                                                        (abs(dxTotal) > touchSlopPx || abs(dyTotal) > touchSlopPx)
                                                    ) {
                                                        axis = if (abs(dxTotal) >= abs(dyTotal) * controller.config.axisLockBias) {
                                                            controller.onDragStart()
                                                            1
                                                        } else {
                                                            val hit = hitIndexAt(
                                                                startX,
                                                                startY,
                                                                controller.position,
                                                                size.width / 2f,
                                                                size.height / 2f,
                                                            )
                                                            dismissTabId = hit?.let { filtered.getOrNull(it)?.id }
                                                            -1
                                                        }
                                                    }
                                                    when (axis) {
                                                        1 -> {
                                                            controller.onDragDelta(
                                                                totalDxPx = dxTotal,
                                                                cardPitchPx = cardPitchPx,
                                                                containerWidthPx = containerWPx,
                                                                rtl = coverRtl,
                                                            )
                                                            scrollPosState = controller.position
                                                            focusedTabId = filtered.getOrNull(controller.focusedIndex)?.id
                                                            change.consume()
                                                        }
                                                        -1 -> {
                                                            dismissTabId?.let { id ->
                                                                dismissOffsets[id] = dyTotal.coerceAtMost(0f)
                                                            }
                                                            change.consume()
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    },
                            ) {
                                val count = filtered.size
                                val centerIdx by remember(count) {
                                    derivedStateOf { CoverCarouselLayout.nearestIndex(scrollPosState, count) }
                                }
                                LaunchedEffect(centerIdx, currentIds, blurAvailable) {
                                    if (blurAvailable && count > 0) {
                                        val pMin = (centerIdx - 3).coerceAtLeast(0)
                                        val pMax = (centerIdx + 3).coerceAtMost(count - 1)
                                        val ids = ArrayList<String>(pMax - pMin + 1)
                                        for (i in pMin..pMax) ids.add(filtered[i].id)
                                        onPrefetchBlurredThumbnails(ids)
                                    }
                                }
                                val minVis = (centerIdx - 2).coerceAtLeast(0)
                                val maxVis = (centerIdx + 2).coerceAtMost(count - 1)
                                for (index in minVis..maxVis) {
                                    val tab = filtered[index]
                                    val isFocused = index == centerIdx
                                    key(tab.id) {
                                        RecentsCoverCard(
                                            tab = tab,
                                            index = index,
                                            count = count,
                                            isSelected = tab.id == selectedTabId,
                                            isFocused = isFocused,
                                            scrollPosProvider = { scrollPosState },
                                            dismissOffsetProvider = { dismissOffsets[tab.id] ?: 0f },
                                            flyOffProgressProvider = { flyOffProgressMap[tab.id] ?: 0f },
                                            focusedWidthPx = cardWPx,
                                            cardPitchPx = cardPitchPx,
                                            rtl = coverRtl,
                                            reduceMotion = reduceMotion,
                                            blurAvailable = blurAvailable,
                                            config = controller.config,
                                            cardWidth = cardW,
                                            cardHeight = cardH,
                                            labelHeight = labelHeightDp,
                                            dismissThresholdPx = dismissThresholdPx,
                                            thumbnail = thumbnailProvider(tab.id),
                                            blurredThumbnail = blurredThumbnailProvider(tab.id),
                                            icon = faviconForTab(tab.url, tab.isPrivate),
                                            pageColorArgb = pageColorFor(tab.id),
                                            onOpen = {
                                                if (isFocused) {
                                                    onSelectTab(tab.id)
                                                } else {
                                                    controller.animateToIndex(index, count, reduceMotion)
                                                    launchSpringLoop()
                                                }
                                            },
                                            onClose = { onCloseTab(tab.id) },
                                            modifier = Modifier.align(Alignment.Center),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    layoutMode == TabLayoutMode.LIST -> {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(filtered, key = { it.id }, contentType = { "tab_list" }) { tab ->
                                val dismissState = rememberSwipeToDismissBoxState()
                                LaunchedEffect(dismissState.currentValue) {
                                    if (dismissState.currentValue != SwipeToDismissBoxValue.Settled) {
                                        onCloseTab(tab.id)
                                    }
                                }
                                SwipeToDismissBox(
                                    state = dismissState,
                                    backgroundContent = {},
                                ) {
                                    TabListRow(
                                        tab = tab,
                                        isSelected = tab.id == selectedTabId,
                                        thumbnail = thumbnailProvider(tab.id),
                                        icon = faviconForTab(tab.url, tab.isPrivate),
                                        pageColorArgb = pageColorFor(tab.id),
                                        hazeState = effectiveHazeState,
                                        glassEnabled = glassEnabled,
                                        onSelect = { onSelectTab(tab.id) },
                                        onClose = { onCloseTab(tab.id) },
                                        onTogglePin = { onTogglePinTab(tab.id) },
                                    )
                                }
                            }
                        }
                    }
                    layoutMode == TabLayoutMode.GRID -> {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(filtered, key = { it.id }, contentType = { "tab_grid" }) { tab ->
                                GridTabCard(
                                    tab = tab,
                                    isSelected = tab.id == selectedTabId,
                                    thumbnail = thumbnailProvider(tab.id),
                                    icon = faviconForTab(tab.url, tab.isPrivate),
                                    pageColorArgb = pageColorFor(tab.id),
                                    hazeState = effectiveHazeState,
                                    glassEnabled = glassEnabled,
                                    onSelect = { onSelectTab(tab.id) },
                                    onClose = { onCloseTab(tab.id) },
                                    onTogglePin = { actionMenuTab = tab },
                                )
                            }
                        }
                    }
                    else -> {
                        VerticalTabCardStack(
                            tabs = filtered,
                            selectedTabId = selectedTabId,
                            privateFilter = privateFilter,
                            reduceMotion = !com.etched.browser.coreui.theme.rememberAnimationsEnabled(),
                            thumbnailProvider = thumbnailProvider,
                            faviconForTab = faviconForTab,
                            pageColorFor = pageColorFor,
                            hazeState = effectiveHazeState,
                            glassEnabled = glassEnabled,
                            onSelectTab = onSelectTab,
                            onCloseTab = onCloseTab,
                            onLongPressTab = { actionMenuTab = it },
                            onScrollStarted = {
                                if (showProfileSheet) showProfileSheet = false
                                if (showSpaceMenu) showSpaceMenu = false
                            },
                        )
                    }
                }
                    // Tap-outside collapse while the query is empty (first
                    // tap defocuses/collapses instead of selecting a tab).
                    if (searchExpanded && debouncedQuery.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = remember {
                                        androidx.compose.foundation.interaction.MutableInteractionSource()
                                    },
                                    indication = null,
                                ) { collapseSearch() },
                        )
                    }
            }

            // Bottom controls: compact glass cluster (idle) that expands
            // in place into the search row (searching). Same 48dp glass
            // circles as the pill; the Column's imePadding keeps the row
            // flush above the keyboard with no window pan.
            if (searchExpanded) {
                TabSearchFieldRow(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    onClose = { collapseSearch() },
                    hazeState = effectiveHazeState,
                    glassEnabled = glassEnabled,
                    glassIntensity = glassIntensity,
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .then(
                                    if (privateFilter) Modifier.background(scheme.primaryContainer, CircleShape)
                                    else Modifier,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            GlassIconButton(
                                icon = SolarIcons.PRIVATE,
                                contentDescription = "Toggle Private Tabs",
                                hazeState = effectiveHazeState,
                                glassEnabled = glassEnabled,
                                tint = if (privateFilter) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                onClick = { privateFilter = !privateFilter },
                            )
                        }
                        GlassIconButton(
                            icon = SolarIcons.SEARCH,
                            contentDescription = "Search Tabs",
                            hazeState = effectiveHazeState,
                            glassEnabled = glassEnabled,
                            tint = scheme.onSurfaceVariant,
                            onClick = { searchExpanded = true },
                        )
                        GlassIconButton(
                            icon = SolarIcons.ADD,
                            contentDescription = "New Tab",
                            hazeState = effectiveHazeState,
                            glassEnabled = glassEnabled,
                            tint = scheme.onSurfaceVariant,
                            onClick = { onNewTab(privateFilter) },
                        )
                    }
                }
            }
        }
        EtchedAnchoredMenu(
            expanded = showOverflow,
            items = buildList {
                add(
                    EtchedMenuOption("recently_closed", "Recently Closed (${closedTabs.size})", SolarIcons.HISTORY) {
                        showRecentlyClosed = true
                    },
                )
                add(
                    EtchedMenuOption("archive", "Archive (${archivedTabs.size})", SolarIcons.ARCHIVE) {
                        showArchive = true
                    },
                )
                add(
                    EtchedMenuOption("new_private_tab", "New Private Tab", SolarIcons.PRIVATE) {
                        onNewTab(true)
                    },
                )
                if (!privateFilter) {
                    add(
                        EtchedMenuOption("new_space", "New space", SolarIcons.OUTLINE_ADD) {
                            newSpaceDraft = ""
                            showCreateSpaceDialog = true
                        },
                    )
                    add(
                        EtchedMenuOption("new_folder", "New folder", SolarIcons.OUTLINE_ADD) {
                            newFolderDraft = ""
                            showCreateFolderDialog = true
                        },
                    )
                    add(
                        EtchedMenuOption("profiles", "Manage profiles", SolarIcons.PROFILES) {
                            onManageProfiles()
                        },
                    )
                }
                add(
                    EtchedMenuOption("close_all_tabs", "Close All Tabs", SolarIcons.CLOSE, isDestructive = true) {
                        onCloseAllTabs(privateFilter)
                    },
                )
                add(
                    EtchedMenuOption("settings", "Settings", SolarIcons.SETTINGS) {
                        onOpenSettings()
                    },
                )
            },
            alignment = Alignment.TopEnd,
            onDismiss = { showOverflow = false },
        )
        if (showProfileSheet && !privateFilter) {
            ProfileAnchoredMenu(
                anchorBounds = profileChipBounds,
                preferAbove = false,
                alignEndOfAnchor = false,
                profilesState = profilesState,
                tabCountsByProfile = countsByProfile,
                onSwitchProfile = onSwitchProfile,
                onManageProfiles = onManageProfiles,
                anchorFocusRequester = profileChipFocusRequester,
                onDismiss = { showProfileSheet = false },
            )
        }
        if (!privateFilter) {
            SpaceAnchoredMenu(
                expanded = showSpaceMenu,
                anchorBounds = spaceChipBounds,
                spacesState = spacesState,
                activeSpace = activeSpace,
                tabs = tabs,
                tabCountsBySpace = tabCountsBySpace,
                faviconForTab = faviconForTab,
                onOpenEssential = openEssential,
                onEssentialLongPress = { ess -> essentialMenuTarget = ess },
                onSelectSpace = onSelectSpace,
                onNewSpace = {
                    newSpaceDraft = ""
                    showCreateSpaceDialog = true
                },
                onNewFolder = {
                    newFolderDraft = ""
                    showCreateFolderDialog = true
                },
                onDeleteSpace = onDeleteSpace,
                anchorFocusRequester = spaceChipFocusRequester,
                onDismiss = { showSpaceMenu = false },
            )
        }
        EtchedAnchoredMenu(
            expanded = actionMenuTab != null,
            items = actionMenuTab?.let { tab ->
                buildList {
                    add(
                        EtchedMenuOption(
                            id = "pin",
                            label = if (tab.pinned) "Unpin tab" else "Pin tab",
                            icon = SolarIcons.OUTLINE_PIN,
                        ) {
                            onTogglePinTab(tab.id)
                        },
                    )
                    if (!tab.isPrivate && !tab.pinned) {
                        add(
                            EtchedMenuOption(
                                id = "keep_open",
                                label = if (tab.keepOpenFromArchive) "Allow auto-archive" else "Keep tab open",
                                icon = SolarIcons.LOCK,
                            ) {
                                onToggleKeepTabOpen(tab.id)
                            },
                        )
                    }
                    if (!tab.isPrivate && tab.url.startsWith("http", ignoreCase = true)) {
                        add(
                            EtchedMenuOption(
                                id = "add_essential",
                                label = "Add to Essentials",
                                icon = SolarIcons.OUTLINE_PIN,
                            ) {
                                onAddEssential(tab.url, tab.title.ifBlank { tab.url })
                            },
                        )
                    }
                    if (!tab.isPrivate && spacesState.spaces.size > 1) {
                        val curSpaceId = tab.spaceId ?: defaultSpaceId
                        val nextSpace = spacesState.spaces.firstOrNull { it.id != curSpaceId }
                        if (nextSpace != null) {
                            add(
                                EtchedMenuOption(
                                    id = "move_space",
                                    label = "Move to ${nextSpace.name}",
                                    icon = SolarIcons.GLOBE,
                                ) {
                                    onMoveTabToSpace(tab.id, if (nextSpace.isDefault) null else nextSpace.id)
                                },
                            )
                        }
                    }
                    if (!tab.isPrivate && spacesState.folders.isNotEmpty()) {
                        if (tab.folderId != null) {
                            add(
                                EtchedMenuOption(
                                    id = "remove_folder",
                                    label = "Remove from folder",
                                    icon = SolarIcons.CLOSE,
                                ) {
                                    onMoveTabToFolder(tab.id, null)
                                },
                            )
                        } else {
                            val firstFolder = spacesState.folders.first()
                            add(
                                EtchedMenuOption(
                                    id = "move_folder",
                                    label = "Move to ${firstFolder.name}",
                                    icon = SolarIcons.OUTLINE_ADD,
                                ) {
                                    onMoveTabToFolder(tab.id, firstFolder.id)
                                },
                            )
                        }
                    }
                    add(
                        EtchedMenuOption(
                            id = "close",
                            label = "Close tab",
                            icon = SolarIcons.CLOSE,
                            isDestructive = true,
                        ) {
                            onCloseTab(tab.id)
                        },
                    )
                }
            } ?: emptyList(),
            alignment = Alignment.Center,
            onDismiss = { actionMenuTab = null },
        )
        if (showCreateSpaceDialog) {
            com.etched.browser.coreui.overlays.EtchedDialog(
                title = "New space",
                message = "Organize tabs in the active profile into a workspace.",
                icon = SolarIcons.OUTLINE_ADD,
                confirmLabel = "Create",
                dismissLabel = "Cancel",
                onConfirm = {
                    val clean = newSpaceDraft.trim()
                    if (clean.isNotEmpty()) onCreateSpace(clean)
                    showCreateSpaceDialog = false
                },
                onDismiss = { showCreateSpaceDialog = false },
                content = {
                    com.etched.browser.coreui.components.EtchedTonalField(
                        value = newSpaceDraft,
                        onValueChange = { newSpaceDraft = it },
                        placeholder = "Space name",
                    )
                },
            )
        }
        if (showCreateFolderDialog) {
            com.etched.browser.coreui.overlays.EtchedDialog(
                title = "New folder",
                message = "Group related tabs inside the current space.",
                icon = SolarIcons.OUTLINE_ADD,
                confirmLabel = "Create",
                dismissLabel = "Cancel",
                onConfirm = {
                    val clean = newFolderDraft.trim()
                    if (clean.isNotEmpty()) onCreateFolder(clean)
                    showCreateFolderDialog = false
                },
                onDismiss = { showCreateFolderDialog = false },
                content = {
                    com.etched.browser.coreui.components.EtchedTonalField(
                        value = newFolderDraft,
                        onValueChange = { newFolderDraft = it },
                        placeholder = "Folder name",
                    )
                },
            )
        }
        essentialMenuTarget?.let { ess ->
            val displayTitle = ess.title.ifBlank { UrlParser.displayHost(ess.url).ifBlank { "Essential" } }
            val host = UrlParser.displayHost(ess.url).takeIf { it.isNotBlank() && it != displayTitle }
            com.etched.browser.coreui.overlays.EtchedSheet(
                title = displayTitle,
                subtitle = host,
                icon = SolarIcons.OUTLINE_PIN,
                onDismiss = { essentialMenuTarget = null },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .etchedClickable(RoundedCornerShape(14.dp), onClickLabel = "Open") {
                            essentialMenuTarget = null
                            openEssential(ess)
                        }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SolarIcon(SolarIcons.GLOBE, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    Text("Open", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .etchedClickable(RoundedCornerShape(14.dp), onClickLabel = "Remove from Essentials") {
                            essentialMenuTarget = null
                            onRemoveEssential(ess.id)
                        }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SolarIcon(SolarIcons.OUTLINE_TRASH, null, tint = scheme.error, modifier = Modifier.size(20.dp))
                    Text("Remove from Essentials", style = MaterialTheme.typography.bodyLarge, color = scheme.error)
                }
            }
        }
    }
    }
    if (privateFilter) {
        EtchedTheme(settings = settings, isPrivate = true, syncSystemBars = true, content = content)
    } else {
        content()
    }
}

/**
 * One card in the recents fan. Non-interactive surface: the carousel
 * root owns all touches (drag/tap/dismiss hit-tested by geometry).
 * Label sits above this card's top-left, clipped to its visible strip
 * and faded as the strip shrinks; the focused card's label is full.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentsCoverCard(
    tab: TabRecord,
    index: Int,
    count: Int,
    isSelected: Boolean,
    isFocused: Boolean,
    scrollPosProvider: () -> Float,
    dismissOffsetProvider: () -> Float,
    flyOffProgressProvider: () -> Float,
    focusedWidthPx: Float,
    cardPitchPx: Float,
    rtl: Boolean,
    reduceMotion: Boolean,
    blurAvailable: Boolean,
    config: CoverPagingConfig,
    cardWidth: androidx.compose.ui.unit.Dp,
    cardHeight: androidx.compose.ui.unit.Dp,
    labelHeight: Dp = 30.dp,
    dismissThresholdPx: Float,
    thumbnail: Bitmap?,
    blurredThumbnail: Bitmap? = null,
    icon: Bitmap? = null,
    pageColorArgb: Int? = null,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(CoverCarouselLayout.CORNER_RADIUS_DP.dp)
    val titleText = tab.title.ifBlank { UrlParser.displayHost(tab.url).ifBlank { "New Tab" } }
    val layerPose = remember { CoverCarouselLayout.MutablePose() }
    val frostLayerPose = remember { CoverFrostCurve.MutableFrostVisuals() }
    val frostBlurPose = remember { CoverFrostCurve.MutableFrostVisuals() }
    val frostTintPose = remember { CoverFrostCurve.MutableFrostVisuals() }
    val hasBlurred = blurredThumbnail != null && !blurredThumbnail.isRecycled
    val blurredImageBitmap = remember(blurredThumbnail) {
        if (blurredThumbnail != null && !blurredThumbnail.isRecycled) blurredThumbnail.asImageBitmap() else null
    }

    Column(
        modifier = modifier
            .width(cardWidth)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    val d = abs(index.toFloat() - scrollPosProvider())
                    placeable.place(0, 0, zIndex = -d)
                }
            }
            .graphicsLayer {
                val pos = scrollPosProvider()
                if (!CoverCarouselLayout.isVisible(index, pos, config)) {
                    alpha = 0f
                    return@graphicsLayer
                }
                CoverCarouselLayout.computePoseInto(
                    index = index,
                    scrollPosition = pos,
                    focusedWidthPx = focusedWidthPx,
                    cardPitchPx = cardPitchPx,
                    rtl = rtl,
                    reduceMotion = reduceMotion,
                    out = layerPose,
                    config = config,
                )
                val dismissOffsetPx = dismissOffsetProvider()
                val dismissFraction = (abs(dismissOffsetPx) / dismissThresholdPx).coerceIn(0f, 1f)
                val dismissScale = 1f - 0.06f * dismissFraction
                val flyOff = flyOffProgressProvider()
                CoverFrostCurve.computeInto(
                    absDistance = abs(index.toFloat() - pos),
                    dismissProgress = dismissFraction,
                    flyOffProgress = flyOff,
                    blurAvailable = blurAvailable,
                    blurredBitmapReady = hasBlurred,
                    out = frostLayerPose,
                    config = config,
                )
                translationX = layerPose.translationXPx
                translationY = dismissOffsetPx
                scaleX = layerPose.scale * dismissScale
                scaleY = layerPose.scale * dismissScale
                alpha = if (reduceMotion) {
                    layerPose.alpha * frostLayerPose.cardOpacity
                } else {
                    frostLayerPose.cardOpacity
                }
            }
            .semantics(mergeDescendants = true) {
                contentDescription = "$titleText, tab ${index + 1} of $count"
                stateDescription = when {
                    tab.isPrivate && isSelected -> "Private tab, current tab"
                    tab.isPrivate -> "Private tab"
                    isSelected -> "Current tab"
                    else -> ""
                }
                customActions = listOf(
                    androidx.compose.ui.semantics.CustomAccessibilityAction("Open tab") {
                        onOpen(); true
                    },
                    androidx.compose.ui.semantics.CustomAccessibilityAction("Close tab") {
                        onClose(); true
                    },
                )
            }
            .focusable(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(labelHeight)
                .padding(start = 2.dp, bottom = 6.dp)
                .graphicsLayer {
                    alpha = CoverCarouselLayout.labelAlpha(index, scrollPosProvider())
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TabFaviconBadge(icon = icon, isPrivate = tab.isPrivate, sizeDp = 22)
            Spacer(Modifier.width(8.dp))
            Text(
                text = titleText,
                style = if (isFocused) {
                    MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                } else {
                    MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                },
                color = if (isFocused) scheme.onSurface else scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (tab.pinned) {
                Spacer(Modifier.width(6.dp))
                SolarIcon(
                    SolarIcons.OUTLINE_PIN,
                    "Pinned",
                    tint = scheme.primary,
                    modifier = Modifier.size(14.dp),
                )
            } else if (tab.keepOpenFromArchive) {
                Spacer(Modifier.width(6.dp))
                SolarIcon(
                    SolarIcons.LOCK,
                    "Kept open from archive",
                    tint = scheme.primary,
                    modifier = Modifier.size(13.dp),
                )
            }
            if (isSelected) {
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(scheme.primary),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(cardHeight)
                .etchedCachedSoftShadow(
                    cornerRadius = CoverCarouselLayout.CORNER_RADIUS_DP.dp,
                    elevation = 12.dp,
                    yOffset = 3.dp,
                )
                .clip(shape)
                .background(scheme.surfaceContainerHigh),
        ) {
            TabPreviewContent(
                tab = tab,
                thumbnail = thumbnail,
                pageColorArgb = pageColorArgb,
                modifier = Modifier.fillMaxSize(),
            )
            if (blurredImageBitmap != null) {
                Image(
                    bitmap = blurredImageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.FillWidth,
                    alignment = androidx.compose.ui.AbsoluteAlignment.TopLeft,
                    filterQuality = FilterQuality.Low,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val dismissFraction = (abs(dismissOffsetProvider()) / dismissThresholdPx).coerceIn(0f, 1f)
                            CoverFrostCurve.computeInto(
                                absDistance = abs(index.toFloat() - scrollPosProvider()),
                                dismissProgress = dismissFraction,
                                flyOffProgress = flyOffProgressProvider(),
                                blurAvailable = blurAvailable,
                                blurredBitmapReady = true,
                                out = frostBlurPose,
                                config = config,
                            )
                            alpha = frostBlurPose.blurredLayerAlpha
                        },
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val dismissFraction = (abs(dismissOffsetProvider()) / dismissThresholdPx).coerceIn(0f, 1f)
                        CoverFrostCurve.computeInto(
                            absDistance = abs(index.toFloat() - scrollPosProvider()),
                            dismissProgress = dismissFraction,
                            flyOffProgress = flyOffProgressProvider(),
                            blurAvailable = blurAvailable,
                            blurredBitmapReady = hasBlurred,
                            out = frostTintPose,
                            config = config,
                        )
                        alpha = frostTintPose.tintOverlayAlpha
                    }
                    .background(scheme.surfaceContainerHigh),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridTabCard(
    tab: TabRecord,
    isSelected: Boolean,
    thumbnail: Bitmap?,
    icon: Bitmap? = null,
    pageColorArgb: Int? = null,
    hazeState: HazeState?,
    glassEnabled: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onTogglePin: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(22.dp)
    val titleText = tab.title.ifBlank { UrlParser.displayHost(tab.url).ifBlank { "New Tab" } }
    val pillTint = if (isSelected) {
        scheme.primaryContainer.copy(alpha = 0.92f)
    } else {
        scheme.surfaceContainerHigh.copy(alpha = 0.86f)
    }
    val pillContentColor = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.73f)
            .shadow(elevation = if (isSelected) 12.dp else 4.dp, shape = shape)
            .clip(shape)
            .background(scheme.surfaceContainerHigh)
            .combinedClickable(
                onClickLabel = "Switch to $titleText",
                onLongClickLabel = if (tab.pinned) "Unpin tab" else "Pin tab",
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onTogglePin()
                },
                onClick = onSelect,
            ),
    ) {
        TabPreviewContent(
            tab = tab,
            thumbnail = thumbnail,
            pageColorArgb = pageColorArgb,
            modifier = Modifier.fillMaxSize(),
        )

        // Soft top scrim for floating pill legibility
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(scheme.scrim.copy(alpha = 0.24f), Color.Transparent),
                    ),
                ),
        )

        // Floating frosted title pill + circular close button
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(start = 8.dp, top = 2.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            GlassSurface(
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                shape = CircleShape,
                preBlurredBackdrop = true,
                blurRadius = 24.dp,
                tintOverride = pillTint,
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TabFaviconBadge(icon = icon, isPrivate = tab.isPrivate, sizeDp = 18)
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = pillContentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (tab.pinned) {
                        SolarIcon(
                            SolarIcons.OUTLINE_PIN,
                            "Pinned",
                            tint = if (isSelected) scheme.onPrimaryContainer else scheme.primary,
                            modifier = Modifier.size(12.dp),
                        )
                    } else if (tab.keepOpenFromArchive) {
                        SolarIcon(
                            SolarIcons.LOCK,
                            "Kept open from archive",
                            tint = if (isSelected) scheme.onPrimaryContainer else scheme.primary,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .etchedClickable(CircleShape, onClickLabel = "Close tab", onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                GlassSurface(
                    hazeState = hazeState,
                    glassEnabled = glassEnabled,
                    shape = CircleShape,
                    preBlurredBackdrop = true,
                    blurRadius = 24.dp,
                    tintOverride = pillTint,
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        SolarIcon(
                            SolarIcons.CLOSE,
                            "Close tab",
                            tint = pillContentColor,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}

internal fun needsLightFaviconTile(
    stats: FaviconContrastAnalyzer.PixelStats,
    tileBgLuminance: Float,
): Boolean {
    if (tileBgLuminance >= 0.35f || stats.opaqueRatio <= 0.01f) return false
    if (FaviconContrastAnalyzer.chooseContrastPlate(stats, tileBgLuminance) == FaviconContrastAnalyzer.ContrastPlate.LIGHT) {
        return true
    }
    return stats.avgLuminance < 0.20f && FaviconContrastAnalyzer.contrastRatio(stats.avgLuminance, tileBgLuminance) < 2.2f
}

internal fun sampleBitmapPixelStats(bitmap: Bitmap): FaviconContrastAnalyzer.PixelStats {
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
        return FaviconContrastAnalyzer.PixelStats(0f, 0.5f, 0f, false)
    }
    return runCatching {
        val sampleSide = 16
        val w = bitmap.width
        val h = bitmap.height
        val samples = IntArray(sampleSide * sampleSide)
        var idx = 0
        for (sy in 0 until sampleSide) {
            val y = ((sy + 0.5f) / sampleSide * h).toInt().coerceIn(0, h - 1)
            for (sx in 0 until sampleSide) {
                val x = ((sx + 0.5f) / sampleSide * w).toInt().coerceIn(0, w - 1)
                samples[idx++] = bitmap.getPixel(x, y)
            }
        }
        FaviconContrastAnalyzer.analyzePixels(samples)
    }.getOrElse {
        FaviconContrastAnalyzer.PixelStats(0f, 0.5f, 0f, false)
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun SpaceAnchoredMenu(
    expanded: Boolean,
    anchorBounds: AnchoredRectPx?,
    spacesState: com.etched.browser.browser.SpacesUiState,
    activeSpace: SpaceRecord?,
    tabs: List<TabRecord>,
    tabCountsBySpace: Map<String, Int>,
    faviconForTab: (String, Boolean) -> Bitmap?,
    onOpenEssential: (EssentialRecord) -> Unit,
    onEssentialLongPress: (EssentialRecord) -> Unit,
    onSelectSpace: (String) -> Unit,
    onNewSpace: () -> Unit,
    onNewFolder: () -> Unit,
    onDeleteSpace: (String) -> Unit,
    anchorFocusRequester: FocusRequester?,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val depth = LocalOverlayStackDepth.current
    val animationsEnabled = rememberAnimationsEnabled()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val orientation = LocalConfiguration.current.orientation
    val initialOrientation = remember { orientation }

    var rendered by remember { mutableStateOf(expanded) }
    val reveal = remember { Animatable(if (expanded) 1f else 0f) }
    val menuFocusRequester = remember { FocusRequester() }
    var measuredWidthPx by remember { mutableIntStateOf(0) }
    var measuredHeightPx by remember { mutableIntStateOf(0) }

    fun dismissAndRestoreFocus() {
        onDismiss()
        runCatching { anchorFocusRequester?.requestFocus() }
    }

    LaunchedEffect(orientation) {
        if (orientation != initialOrientation && expanded) {
            dismissAndRestoreFocus()
        }
    }
    LaunchedEffect(expanded, animationsEnabled) {
        if (expanded) {
            rendered = true
            if (animationsEnabled) {
                reveal.animateTo(1f, tween(durationMillis = 160, easing = FastOutSlowInEasing))
            } else {
                reveal.snapTo(1f)
            }
            runCatching { menuFocusRequester.requestFocus() }
        } else if (rendered) {
            if (animationsEnabled) {
                reveal.animateTo(0f, tween(durationMillis = 120, easing = FastOutSlowInEasing))
            } else {
                reveal.snapTo(0f)
            }
            rendered = false
        }
    }

    com.etched.browser.coreui.theme.RegisterBackHandler(
        com.etched.browser.browser.BackPriority.POPUP,
        enabled = expanded,
    ) { dismissAndRestoreFocus() }

    if (!rendered) return

    val layerId = remember { "space_menu_${UUID.randomUUID()}" }
    val entry = rememberBackdropLayer(
        id = layerId,
        kind = BackdropLayerKind.POPUP,
        source = BackdropLayerSource.SolidFallback,
        active = rendered,
    )
    val backdrop = resolveOverlayBackdrop(layerId, BackdropLayerKind.POPUP, entry.zOrder, entry.sequence)

    val portal = LocalOverlayPortal.current
    val overlayBody: @Composable BoxScope.() -> Unit = {
        CompositionLocalProvider(LocalOverlayStackDepth provides (depth + 1)) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .semantics { paneTitle = "Spaces and Essentials" },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (expanded) dismissAndRestoreFocus()
                        },
                )

                val vpW = constraints.maxWidth.toFloat()
                val vpH = constraints.maxHeight.toFloat()
                val marginPx = with(density) { 16.dp.toPx() }
                val gapPx = with(density) { 8.dp.toPx() }
                val topInsetPx = WindowInsets.statusBars.getTop(density).toFloat()
                val bottomInsetPx = WindowInsets.navigationBars.getBottom(density).toFloat()
                val menuWidthDp = (with(density) { vpW.toDp() } - 32.dp).coerceIn(240.dp, 304.dp)
                val menuWidthPx = with(density) { menuWidthDp.toPx() }
                val maxCapHeightPx = min(
                    with(density) { 460.dp.toPx() },
                    (vpH - topInsetPx - bottomInsetPx - 2f * marginPx).coerceAtLeast(120f),
                )
                val estimatedRowPx = with(density) { 52.dp.toPx() }
                val essentialsRows = if (spacesState.essentials.isEmpty()) 0 else ((spacesState.essentials.size + 3) / 4)
                val essentialsHeightPx = if (essentialsRows > 0) with(density) { (essentialsRows * 56 + 34).dp.toPx() } else 0f
                val actionsCount = 2 + if (activeSpace != null && !activeSpace.isDefault) 1 else 0
                val fallbackHeightPx = (
                    essentialsHeightPx +
                        (spacesState.spaces.size + actionsCount) * estimatedRowPx +
                        with(density) { 44.dp.toPx() }
                    ).coerceAtMost(maxCapHeightPx)

                val effectiveAnchor = anchorBounds ?: AnchoredRectPx(
                    left = marginPx,
                    top = topInsetPx + marginPx + with(density) { 56.dp.toPx() },
                    right = marginPx + with(density) { 140.dp.toPx() },
                    bottom = topInsetPx + marginPx + with(density) { 104.dp.toPx() },
                )
                val placement = AnchoredMenuGeometry.computePlacement(
                    anchor = effectiveAnchor,
                    menuWidthPx = if (measuredWidthPx > 0) measuredWidthPx.toFloat() else menuWidthPx,
                    estimatedMenuHeightPx = if (measuredHeightPx > 0) measuredHeightPx.toFloat() else fallbackHeightPx,
                    viewportWidthPx = vpW,
                    viewportHeightPx = vpH,
                    preferAbove = false,
                    alignEndOfAnchor = false,
                    isRtl = isRtl,
                    marginPx = marginPx,
                    gapPx = gapPx,
                    topInsetPx = topInsetPx,
                    bottomInsetPx = bottomInsetPx,
                    maxCapHeightPx = maxCapHeightPx,
                )
                val maxHeightDp = with(density) { placement.maxHeightPx.toDp() }

                GlassSurface(
                    hazeState = backdrop.hazeState,
                    hasHazeSource = backdrop.hasHazeSource,
                    backdropSnapshot = backdrop.snapshot,
                    backdropState = backdrop.backdropState,
                    glassEnabled = backdrop.glassEnabled,
                    glassIntensity = backdrop.glassIntensity,
                    tintOverride = null,
                    shape = RoundedCornerShape(20.dp),
                    elevated = true,
                    modifier = Modifier
                        .offset { IntOffset(placement.xPx, placement.yPx) }
                        .width(menuWidthDp)
                        .onSizeChanged {
                            measuredWidthPx = it.width
                            measuredHeightPx = it.height
                        }
                        .graphicsLayer {
                            val p = reveal.value
                            alpha = p
                            val s = 0.90f + 0.10f * p
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(placement.pivotXFraction, placement.pivotYFraction)
                        },
                ) {
                    Column(
                        modifier = Modifier
                            .heightIn(max = maxHeightDp)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 8.dp),
                    ) {
                        if (spacesState.essentials.isNotEmpty()) {
                            Text(
                                text = "Essentials",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                            )
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                spacesState.essentials.forEach { ess ->
                                    val tileShape = RoundedCornerShape(14.dp)
                                    val displayTitle = ess.title.ifBlank {
                                        UrlParser.displayHost(ess.url).ifBlank { "Essential" }
                                    }
                                    val isOpen = tabs.any { !it.isPrivate && it.url == ess.url }
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(tileShape)
                                            .background(tokens.tileFill)
                                            .semantics(mergeDescendants = true) {
                                                contentDescription = displayTitle
                                            }
                                            .combinedClickable(
                                                onClickLabel = "Open $displayTitle",
                                                onLongClickLabel = "Essential options for $displayTitle",
                                                onClick = {
                                                    if (!expanded) return@combinedClickable
                                                    dismissAndRestoreFocus()
                                                    onOpenEssential(ess)
                                                },
                                                onLongClick = {
                                                    if (!expanded) return@combinedClickable
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    dismissAndRestoreFocus()
                                                    onEssentialLongPress(ess)
                                                },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        TabFaviconBadge(
                                            icon = faviconForTab(ess.url, false),
                                            isPrivate = false,
                                            sizeDp = 30,
                                            surfaceBackgroundColor = tokens.tileFill,
                                        )
                                        if (isOpen) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .padding(bottom = 4.dp)
                                                    .size(4.dp)
                                                    .clip(CircleShape)
                                                    .background(scheme.primary),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (spacesState.spaces.isNotEmpty()) {
                            Text(
                                text = "Spaces",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(
                                    start = 14.dp,
                                    end = 14.dp,
                                    top = if (spacesState.essentials.isNotEmpty()) 12.dp else 4.dp,
                                    bottom = 4.dp,
                                ),
                            )
                            spacesState.spaces.forEachIndexed { idx, sp ->
                                val active = sp.id == spacesState.activeSpaceId
                                val tabCount = tabCountsBySpace[sp.id] ?: 0
                                val countLabel = if (tabCount == 1) "1 tab" else "$tabCount tabs"
                                val rowShape = RoundedCornerShape(14.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                        .clip(rowShape)
                                        .background(if (active) scheme.primaryContainer else Color.Transparent)
                                        .then(if (idx == 0) Modifier.focusRequester(menuFocusRequester) else Modifier)
                                        .semantics(mergeDescendants = true) {
                                            selected = active
                                            contentDescription = "Space: ${sp.name}, $countLabel"
                                        }
                                        .combinedClickable(
                                            onClickLabel = "Switch to ${sp.name} space",
                                            onLongClickLabel = if (!sp.isDefault) "Delete ${sp.name} space" else null,
                                            onClick = {
                                                if (!expanded) return@combinedClickable
                                                dismissAndRestoreFocus()
                                                if (!active) onSelectSpace(sp.id)
                                            },
                                            onLongClick = {
                                                if (!expanded || sp.isDefault) return@combinedClickable
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                dismissAndRestoreFocus()
                                                onDeleteSpace(sp.id)
                                            },
                                        )
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    SolarIcon(
                                        icon = SolarIcons.TABS,
                                        contentDescription = null,
                                        tint = if (active) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = sp.name,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                            ),
                                            color = if (active) scheme.onPrimaryContainer else scheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = countLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (active) {
                                                scheme.onPrimaryContainer.copy(alpha = 0.80f)
                                            } else {
                                                scheme.onSurfaceVariant
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (active) {
                                        SolarIcon(
                                            icon = SolarIcons.CHECK,
                                            contentDescription = "Active space",
                                            tint = scheme.onPrimaryContainer,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 6.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .etchedClickable(
                                    RoundedCornerShape(14.dp),
                                    onClickLabel = "New space",
                                ) {
                                    if (!expanded) return@etchedClickable
                                    dismissAndRestoreFocus()
                                    onNewSpace()
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SolarIcon(
                                icon = SolarIcons.OUTLINE_ADD,
                                contentDescription = null,
                                tint = scheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "New space",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 6.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .etchedClickable(
                                    RoundedCornerShape(14.dp),
                                    onClickLabel = "New folder",
                                ) {
                                    if (!expanded) return@etchedClickable
                                    dismissAndRestoreFocus()
                                    onNewFolder()
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SolarIcon(
                                icon = SolarIcons.OUTLINE_ADD,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "New folder",
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (activeSpace != null && !activeSpace.isDefault) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .padding(horizontal = 6.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .etchedClickable(
                                        RoundedCornerShape(14.dp),
                                        onClickLabel = "Delete ${activeSpace.name}",
                                    ) {
                                        if (!expanded) return@etchedClickable
                                        dismissAndRestoreFocus()
                                        onDeleteSpace(activeSpace.id)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                SolarIcon(
                                    icon = SolarIcons.OUTLINE_TRASH,
                                    contentDescription = null,
                                    tint = scheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "Delete ${activeSpace.name}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.error,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    val currentBody by rememberUpdatedState(overlayBody)
    if (portal != null) {
        DisposableEffect(portal, layerId, entry.zOrder, entry.sequence) {
            portal.upsert(PortalEntry(layerId, entry.zOrder, entry.sequence) { currentBody() })
            onDispose { portal.remove(layerId) }
        }
    } else {
        Box(modifier = Modifier.fillMaxSize()) { currentBody() }
    }
}

@Composable
private fun TabFaviconBadge(
    icon: Bitmap?,
    isPrivate: Boolean,
    sizeDp: Int,
    surfaceBackgroundColor: Color = EtchedThemeTokens.colors.tileFill,
) {
    val scheme = MaterialTheme.colorScheme
    if (icon != null && !icon.isRecycled) {
        val iconBitmap = remember(icon) { icon.asImageBitmap() }
        val pixelStats = remember(icon) { sampleBitmapPixelStats(icon) }
        val needsLightTile = needsLightFaviconTile(pixelStats, surfaceBackgroundColor.luminance())
        val cornerRadius = (sizeDp / 4).coerceAtLeast(4).dp
        if (needsLightTile) {
            Box(
                modifier = Modifier
                    .size(sizeDp.dp)
                    .clip(RoundedCornerShape((sizeDp / 3.5f).coerceAtLeast(5f).dp))
                    .background(scheme.onSurface.copy(alpha = 0.90f)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier
                        .size((sizeDp - 6).coerceAtLeast(12).dp)
                        .clip(RoundedCornerShape(cornerRadius)),
                )
            }
        } else {
            Image(
                bitmap = iconBitmap,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                filterQuality = FilterQuality.High,
                modifier = Modifier
                    .size(sizeDp.dp)
                    .clip(RoundedCornerShape(cornerRadius)),
            )
        }
    } else {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape((sizeDp / 4).coerceAtLeast(4).dp))
                .background(scheme.primaryContainer.copy(alpha = 0.72f)),
            contentAlignment = Alignment.Center,
        ) {
            SolarIcon(
                icon = if (isPrivate) SolarIcons.PRIVATE else SolarIcons.GLOBE,
                contentDescription = null,
                tint = scheme.onPrimaryContainer,
                modifier = Modifier.size((sizeDp * 0.68f).dp),
            )
        }
    }
}

@Composable
private fun TabPreviewContent(
    tab: TabRecord,
    thumbnail: Bitmap?,
    pageColorArgb: Int? = null,
    modifier: Modifier = Modifier,
) {
    val isNewTab = tab.url == "about:blank" || tab.url == "about:empty"
    val showThumb = !isNewTab && thumbnail != null && !thumbnail.isRecycled
    if (showThumb && thumbnail != null) {
        val thumbBitmap = remember(thumbnail) { thumbnail.asImageBitmap() }
        val fillColor = pageColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.surfaceContainerHigh
        Box(
            modifier = modifier
                .background(fillColor)
                .clipToBounds(),
        ) {
            Image(
                bitmap = thumbBitmap,
                contentDescription = null,
                contentScale = ContentScale.FillWidth,
                alignment = androidx.compose.ui.AbsoluteAlignment.TopLeft,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier.fillMaxSize(),
            )
        }
    } else {
        Box(
            modifier = modifier
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SolarIcon(
                    icon = when {
                        tab.isPrivate -> SolarIcons.PRIVATE
                        isNewTab -> SolarIcons.SEARCH
                        else -> SolarIcons.GLOBE
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                    modifier = Modifier.size(34.dp),
                )
                if (isNewTab) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Start page",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

internal data class StackHeaderPalette(
    val headerBgArgb: Int,
    val titleArgb: Int,
    val iconArgb: Int,
    val glassAlpha: Float,
)

internal fun resolveStackHeaderPalette(
    pageColorArgb: Int?,
    isSelected: Boolean,
    isPrivate: Boolean,
    isDark: Boolean,
    glassEnabled: Boolean,
    surfaceArgb: Int,
    surfaceContainerHighArgb: Int,
    primaryContainerArgb: Int,
    onSurfaceArgb: Int,
    onPrimaryContainerArgb: Int,
): StackHeaderPalette {
    val base = if (isSelected) primaryContainerArgb else surfaceContainerHighArgb
    val tinted = if (pageColorArgb != null && !isPrivate) {
        val opaquePage = (255 shl 24) or (pageColorArgb and 16777215)
        val fraction = if (isSelected) {
            if (isDark) 0.22f else 0.16f
        } else {
            if (isDark) 0.26f else 0.18f
        }
        EtchedContrast.compositeOver(opaquePage, base, fraction)
    } else {
        base
    }
    val glassAlpha = if (glassEnabled) 0.80f else 0.94f
    val effectiveBg = EtchedContrast.compositeOver(tinted, surfaceArgb, glassAlpha)
    val r = ((effectiveBg ushr 16) and 255) / 255f
    val g = ((effectiveBg ushr 8) and 255) / 255f
    val b = (effectiveBg and 255) / 255f
    val bgLum = 0.2126f * r + 0.7152f * g + 0.0722f * b
    val bgIsDark = bgLum < 0.35f
    val candidateFg = if (isSelected) onPrimaryContainerArgb else onSurfaceArgb
    val safeTitle = EtchedContrast.ensureContrast(candidateFg, effectiveBg, darkSurface = bgIsDark)
    return StackHeaderPalette(
        headerBgArgb = tinted,
        titleArgb = safeTitle,
        iconArgb = safeTitle,
        glassAlpha = glassAlpha,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VerticalTabCardStack(
    tabs: List<TabRecord>,
    selectedTabId: String?,
    privateFilter: Boolean,
    reduceMotion: Boolean,
    thumbnailProvider: (String) -> Bitmap?,
    faviconForTab: (String, Boolean) -> Bitmap?,
    pageColorFor: (String) -> Int?,
    hazeState: HazeState?,
    glassEnabled: Boolean,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onLongPressTab: (TabRecord) -> Unit,
    onScrollStarted: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val decay = remember { exponentialDecay<Float>(frictionMultiplier = 1.6f) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val vpW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val vpH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val metrics = remember(vpW, vpH, density.density, configuration.fontScale) {
            VerticalTabStackLayout.computeMetrics(
                viewportWidthPx = vpW,
                viewportHeightPx = vpH,
                density = density.density,
                fontScale = configuration.fontScale,
            )
        }
        val maxScroll = remember(tabs.size, metrics, vpH) {
            VerticalTabStackLayout.maxScrollPx(tabs.size, metrics, vpH)
        }
        val scrollOffsetAnim = remember { Animatable(0f) }
        val spreadAnim = remember { Animatable(0f) }
        var scrollJob by remember { mutableStateOf<Job?>(null) }
        var spreadJob by remember { mutableStateOf<Job?>(null) }
        var openingTabId by remember { mutableStateOf<String?>(null) }
        val openProgress = remember { Animatable(0f) }

        val activeIndex = remember(tabs, selectedTabId) {
            val idx = tabs.indexOfFirst { it.id == selectedTabId }
            if (idx >= 0) idx else (tabs.lastIndex).coerceAtLeast(0)
        }
        LaunchedEffect(selectedTabId, tabs.size, privateFilter, metrics) {
            val target = VerticalTabStackLayout.scrollForTab(activeIndex, tabs.size, metrics, vpH)
            scrollJob?.cancel()
            scrollOffsetAnim.snapTo(target.coerceIn(0f, maxScroll))
            spreadAnim.snapTo(0f)
        }

        val visibleRange by remember(tabs.size, vpH, metrics) {
            derivedStateOf {
                VerticalTabStackLayout.visibleIndexRange(
                    count = tabs.size,
                    scrollOffsetPx = scrollOffsetAnim.value,
                    viewportHeightPx = vpH,
                    metrics = metrics,
                    overscan = 2,
                )
            }
        }

        val overscrollLimit = with(density) { 72.dp.toPx() }
        val verticalDragState = rememberDraggableState { delta ->
            val current = scrollOffsetAnim.value
            val nextRaw = current - delta
            val clamped = when {
                nextRaw < 0f -> nextRaw.coerceAtLeast(-overscrollLimit)
                nextRaw > maxScroll -> nextRaw.coerceAtMost(maxScroll + overscrollLimit)
                else -> nextRaw
            }
            scope.launch { scrollOffsetAnim.snapTo(clamped) }
        }

        val cardWidthDp = with(density) { metrics.cardWidthPx.toDp() }
        val cardHeightDp = with(density) { metrics.cardHeightPx.toDp() }
        val headerHeightDp = with(density) { metrics.headerHeightPx.toDp() }
        val cardShape = RoundedCornerShape(22.dp)
        val headerShape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)

        val surfaceArgb = remember(scheme.surface) { scheme.surface.toArgb() }
        val surfaceContainerHighArgb = remember(scheme.surfaceContainerHigh) { scheme.surfaceContainerHigh.toArgb() }
        val primaryContainerArgb = remember(scheme.primaryContainer) { scheme.primaryContainer.toArgb() }
        val onSurfaceArgb = remember(scheme.onSurface) { scheme.onSurface.toArgb() }
        val onPrimaryContainerArgb = remember(scheme.onPrimaryContainer) { scheme.onPrimaryContainer.toArgb() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .draggable(
                    orientation = Orientation.Vertical,
                    state = verticalDragState,
                    enabled = openingTabId == null,
                    onDragStarted = {
                        onScrollStarted()
                        scrollJob?.cancel()
                        if (!reduceMotion) {
                            spreadJob?.cancel()
                            spreadJob = scope.launch {
                                spreadAnim.animateTo(1f, tween(durationMillis = 140))
                            }
                        }
                    },
                    onDragStopped = { velocity ->
                        scrollJob?.cancel()
                        scrollJob = scope.launch {
                            val current = scrollOffsetAnim.value
                            if (current < 0f || current > maxScroll) {
                                scrollOffsetAnim.animateTo(
                                    current.coerceIn(0f, maxScroll),
                                    spring(stiffness = Spring.StiffnessMedium),
                                )
                            } else {
                                scrollOffsetAnim.updateBounds(lowerBound = 0f, upperBound = maxScroll)
                                runCatching {
                                    scrollOffsetAnim.animateDecay(-velocity, decay)
                                }
                                scrollOffsetAnim.updateBounds(lowerBound = null, upperBound = null)
                            }
                            if (!reduceMotion) {
                                spreadJob?.cancel()
                                spreadJob = scope.launch {
                                    spreadAnim.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                }
                            }
                        }
                    },
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            for (index in visibleRange) {
                val tab = tabs[index]
                key(tab.id) {
                    val isSelected = tab.id == selectedTabId
                    val isOpening = openingTabId == tab.id
                    val thumbnail = thumbnailProvider(tab.id)
                    val icon = faviconForTab(tab.url, tab.isPrivate)
                    val pageColor = if (tab.isPrivate) null else pageColorFor(tab.id)
                    val titleText = tab.title.ifBlank { UrlParser.displayHost(tab.url).ifBlank { "New Tab" } }

                    val headerPalette = remember(
                        pageColor,
                        isSelected,
                        tab.isPrivate,
                        tokens.isDark,
                        glassEnabled,
                        surfaceArgb,
                        surfaceContainerHighArgb,
                        primaryContainerArgb,
                        onSurfaceArgb,
                        onPrimaryContainerArgb,
                    ) {
                        resolveStackHeaderPalette(
                            pageColorArgb = pageColor,
                            isSelected = isSelected,
                            isPrivate = tab.isPrivate,
                            isDark = tokens.isDark,
                            glassEnabled = glassEnabled,
                            surfaceArgb = surfaceArgb,
                            surfaceContainerHighArgb = surfaceContainerHighArgb,
                            primaryContainerArgb = primaryContainerArgb,
                            onSurfaceArgb = onSurfaceArgb,
                            onPrimaryContainerArgb = onPrimaryContainerArgb,
                        )
                    }

                    val swipeX = remember(tab.id) { Animatable(0f) }
                    val dismissThresholdPx = metrics.cardWidthPx * 0.34f
                    val dismissVelocityPx = with(density) { 900.dp.toPx() }
                    val horizontalDragState = rememberDraggableState { delta ->
                        scope.launch { swipeX.snapTo(swipeX.value + delta) }
                    }
                    val pose = remember { VerticalTabStackLayout.MutableCardPose() }

                    Box(
                        modifier = Modifier
                            .size(width = cardWidthDp, height = cardHeightDp)
                            .zIndex(if (isOpening) tabs.size + 10f else index.toFloat())
                            .graphicsLayer {
                                VerticalTabStackLayout.computeCardPoseInto(
                                    index = index,
                                    scrollOffsetPx = scrollOffsetAnim.value,
                                    spreadFactor = spreadAnim.value,
                                    viewportHeightPx = vpH,
                                    metrics = metrics,
                                    reduceMotion = reduceMotion,
                                    out = pose,
                                )
                                val openP = openProgress.value
                                val dragX = swipeX.value
                                val swipeAlpha = (1f - (abs(dragX) / metrics.cardWidthPx) * 0.85f).coerceIn(0f, 1f)
                                if (isOpening) {
                                    val targetScaleX = (vpW / metrics.cardWidthPx).coerceAtLeast(1f)
                                    val targetScaleY = (vpH / metrics.cardHeightPx).coerceAtLeast(1f)
                                    translationX = dragX * (1f - openP)
                                    translationY = pose.translationYPx * (1f - openP)
                                    scaleX = pose.scale + (targetScaleX - pose.scale) * openP
                                    scaleY = pose.scale + (targetScaleY - pose.scale) * openP
                                    transformOrigin = TransformOrigin(0.5f, 0f)
                                    alpha = 1f
                                } else {
                                    translationX = dragX
                                    translationY = pose.translationYPx
                                    scaleX = pose.scale
                                    scaleY = pose.scale
                                    transformOrigin = TransformOrigin(0.5f, 0f)
                                    alpha = swipeAlpha * (if (openingTabId != null) 1f - openP * 0.85f else 1f)
                                }
                            }
                            .etchedCachedSoftShadow(
                                cornerRadius = 22.dp,
                                elevation = if (isSelected) 14.dp else 6.dp,
                                yOffset = if (isSelected) 6.dp else 3.dp,
                            )
                            .draggable(
                                orientation = Orientation.Horizontal,
                                state = horizontalDragState,
                                enabled = openingTabId == null,
                                onDragStopped = { velocity ->
                                    val dx = swipeX.value
                                    val shouldClose = abs(dx) > dismissThresholdPx || abs(velocity) > dismissVelocityPx
                                    scope.launch {
                                        if (shouldClose) {
                                            val dir = if (dx != 0f) kotlin.math.sign(dx) else kotlin.math.sign(velocity)
                                            if (!reduceMotion) {
                                                swipeX.animateTo(
                                                    dir * (metrics.cardWidthPx + with(density) { 48.dp.toPx() }),
                                                    tween(durationMillis = 150),
                                                )
                                            }
                                            onCloseTab(tab.id)
                                        } else {
                                            swipeX.animateTo(0f, spring(stiffness = Spring.StiffnessMedium))
                                        }
                                    }
                                },
                            )
                            .semantics(mergeDescendants = true) {
                                contentDescription = titleText
                                selected = isSelected
                                customActions = listOf(
                                    androidx.compose.ui.semantics.CustomAccessibilityAction("Close tab") {
                                        onCloseTab(tab.id)
                                        true
                                    },
                                    androidx.compose.ui.semantics.CustomAccessibilityAction("Tab options") {
                                        onLongPressTab(tab)
                                        true
                                    },
                                )
                            }
                            .combinedClickable(
                                onClickLabel = "Switch to $titleText",
                                onLongClickLabel = "Tab options",
                                onLongClick = {
                                    if (openingTabId != null) return@combinedClickable
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onLongPressTab(tab)
                                },
                                onClick = {
                                    if (openingTabId != null) return@combinedClickable
                                    if (reduceMotion) {
                                        onSelectTab(tab.id)
                                    } else {
                                        openingTabId = tab.id
                                        scope.launch {
                                            openProgress.snapTo(0f)
                                            openProgress.animateTo(
                                                1f,
                                                tween(durationMillis = 190, easing = FastOutSlowInEasing),
                                            )
                                            onSelectTab(tab.id)
                                            openingTabId = null
                                            openProgress.snapTo(0f)
                                        }
                                    }
                                },
                            ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(cardShape)
                                .background(scheme.surfaceContainerHigh),
                        ) {
                            GlassSurface(
                                hazeState = hazeState,
                                glassEnabled = glassEnabled,
                                shape = headerShape,
                                preBlurredBackdrop = true,
                                blurRadius = 28.dp,
                                tintOverride = Color(headerPalette.headerBgArgb),
                                tintAlphaOverride = headerPalette.glassAlpha,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(headerHeightDp)
                                    .graphicsLayer {
                                        alpha = if (isOpening) (1f - openProgress.value * 1.8f).coerceIn(0f, 1f) else 1f
                                    },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(start = 12.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    TabFaviconBadge(
                                        icon = icon,
                                        isPrivate = tab.isPrivate,
                                        sizeDp = 22,
                                        surfaceBackgroundColor = Color(headerPalette.headerBgArgb),
                                    )
                                    Text(
                                        text = titleText,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                        ),
                                        color = Color(headerPalette.titleArgb),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (tab.pinned) {
                                        SolarIcon(
                                            icon = SolarIcons.OUTLINE_PIN,
                                            contentDescription = "Pinned",
                                            tint = Color(headerPalette.iconArgb).copy(alpha = 0.85f),
                                            modifier = Modifier.size(14.dp),
                                        )
                                    } else if (tab.keepOpenFromArchive) {
                                        SolarIcon(
                                            icon = SolarIcons.LOCK,
                                            contentDescription = "Kept open from archive",
                                            tint = Color(headerPalette.iconArgb).copy(alpha = 0.85f),
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .etchedClickable(CircleShape, onClickLabel = "Close tab") {
                                                onCloseTab(tab.id)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        SolarIcon(
                                            icon = SolarIcons.CLOSE,
                                            contentDescription = "Close tab",
                                            tint = Color(headerPalette.iconArgb),
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                            TabPreviewContent(
                                tab = tab,
                                thumbnail = thumbnail,
                                pageColorArgb = if (tab.isPrivate) null else pageColor,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabListRow(
    tab: TabRecord,
    isSelected: Boolean,
    thumbnail: Bitmap?,
    icon: Bitmap? = null,
    pageColorArgb: Int? = null,
    hazeState: HazeState?,
    glassEnabled: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onTogglePin: () -> Unit = {},
) {
    val shape = RoundedCornerShape(18.dp)
    val scheme = MaterialTheme.colorScheme
    GlassSurface(
        hazeState = hazeState,
        glassEnabled = glassEnabled,
        shape = shape,
        preBlurredBackdrop = true,
        blurRadius = 36.dp,
        elevated = true,
        tintOverride = if (isSelected) scheme.primaryContainer.copy(alpha = 0.55f) else null,
        innerModifier = Modifier.etchedClickable(shape, onClick = onSelect),
        modifier = Modifier.fillMaxWidth(),
    ) {
        val thumbImage = remember(thumbnail) {
            thumbnail?.takeIf { !it.isRecycled }?.asImageBitmap()
        }
        val iconImage = remember(icon) {
            icon?.takeIf { !it.isRecycled }?.asImageBitmap()
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val showThumb = tab.url != "about:blank" && thumbImage != null
            if (showThumb && thumbImage != null) {
                Box(
                    modifier = Modifier
                        .size(width = 48.dp, height = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(pageColorArgb?.let { Color(it) } ?: scheme.surfaceContainerHigh),
                ) {
                    Image(
                        bitmap = thumbImage,
                        contentDescription = null,
                        contentScale = ContentScale.FillWidth,
                        alignment = androidx.compose.ui.AbsoluteAlignment.TopLeft,
                        filterQuality = FilterQuality.Low,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(scheme.primaryContainer.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (iconImage != null) {
                        Image(
                            bitmap = iconImage,
                            contentDescription = null,
                            modifier = Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)),
                        )
                    } else {
                        SolarIcon(
                            icon = if (tab.isPrivate) SolarIcons.PRIVATE else SolarIcons.GLOBE,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = tab.title.ifBlank { "New Tab" },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (tab.keepOpenFromArchive && !tab.pinned) {
                        Spacer(Modifier.width(6.dp))
                        SolarIcon(
                            SolarIcons.LOCK,
                            "Kept open from archive",
                            tint = scheme.primary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
                Text(
                    text = UrlParser.displayHost(tab.url),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .etchedClickable(CircleShape, onClickLabel = if (tab.pinned) "Unpin tab" else "Pin tab", onClick = onTogglePin),
                contentAlignment = Alignment.Center,
            ) {
                SolarIcon(
                    SolarIcons.OUTLINE_PIN,
                    if (tab.pinned) "Unpin tab" else "Pin tab",
                    tint = if (tab.pinned) scheme.primary else scheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .etchedClickable(CircleShape, onClickLabel = "Close tab", onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                SolarIcon(
                    SolarIcons.CLOSE,
                    "Close tab",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/** Solar icon for each tab layout (switcher shows the CURRENT style). */
private fun tabLayoutIcon(mode: TabLayoutMode): SolarIcons = when (mode) {
    TabLayoutMode.COVER_FLOW -> SolarIcons.LAYOUT_COVER
    TabLayoutMode.GRID -> SolarIcons.LAYOUT_GRID
    TabLayoutMode.LIST -> SolarIcons.LAYOUT_LIST
    TabLayoutMode.STACK -> SolarIcons.LAYOUT_STACK
}

/**
 * Expanded tab-search row: full-width glass bar with [close] [field]
 * (search icon + clear X). Focused on expand; sits flush above the
 * keyboard via the parent Column's imePadding (no window pan).
 */
@Composable
private fun TabSearchFieldRow(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    hazeState: dev.chrisbanes.haze.HazeState?,
    glassEnabled: Boolean,
    glassIntensity: Float,
) {
    val scheme = MaterialTheme.colorScheme
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }
    GlassSurface(
        hazeState = hazeState,
        glassEnabled = glassEnabled,
        glassIntensity = glassIntensity,
        shape = RoundedCornerShape(28.dp),
        preBlurredBackdrop = true,
        blurRadius = 38.dp,
        elevated = true,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconButton(
                icon = SolarIcons.OUTLINE_CLOSE,
                contentDescription = "Close search",
                hazeState = hazeState,
                glassEnabled = glassEnabled,
                tint = scheme.onSurfaceVariant,
                onClick = onClose,
            )
            Spacer(Modifier.width(4.dp))
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(scheme.surfaceContainerHighest.copy(alpha = 0.56f))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SolarIcon(
                    icon = SolarIcons.SEARCH,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) {
                                Text("Search tabs", color = scheme.onSurfaceVariant, maxLines = 1)
                            }
                            inner()
                        }
                    },
                )
                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .etchedClickable(CircleShape, onClickLabel = "Clear search") {
                                onQueryChange("")
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        SolarIcon(
                            icon = SolarIcons.OUTLINE_CLOSE,
                            contentDescription = "Clear search",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun Modifier.horizontalEdgeFade(
    showStart: Boolean,
    showEnd: Boolean,
    maskColor: Color,
    edgeWidth: Dp = 24.dp,
): Modifier {
    if (!showStart && !showEnd) return this
    return graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            val fadePx = edgeWidth.toPx().coerceAtMost(size.width * 0.25f)
            if (fadePx <= 0f) return@drawWithContent
            val transparentMask = maskColor.copy(alpha = 0f)
            if (showStart) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(transparentMask, maskColor),
                        startX = 0f,
                        endX = fadePx,
                    ),
                    size = androidx.compose.ui.geometry.Size(fadePx, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
            if (showEnd) {
                val startX = size.width - fadePx
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(maskColor, transparentMask),
                        startX = startX,
                        endX = size.width,
                    ),
                    topLeft = androidx.compose.ui.geometry.Offset(startX, 0f),
                    size = androidx.compose.ui.geometry.Size(fadePx, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
}
