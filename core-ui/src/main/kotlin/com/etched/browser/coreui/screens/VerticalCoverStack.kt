// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.screens

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.etched.browser.browser.CoverCarouselLayout
import com.etched.browser.browser.CoverPagingConfig
import com.etched.browser.browser.CoverPagingController
import com.etched.browser.browser.VerticalCoverStackLayout
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.etchedCachedSoftShadow
import com.etched.browser.engineapi.TabRecord
import com.etched.browser.engineapi.UrlParser
import dev.chrisbanes.haze.HazeState
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun VerticalCoverStack(
    tabs: List<TabRecord>,
    selectedTabId: String?,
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
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current

    val controller = remember { CoverPagingController() }
    var focusedTabId by rememberSaveable { mutableStateOf(selectedTabId) }
    var previousIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var scrollPosState by remember { mutableFloatStateOf(0f) }
    var animJob by remember { mutableStateOf<Job?>(null) }
    val dismissOffsets = remember { mutableStateMapOf<String, Float>() }
    val flyOffProgressMap = remember { mutableStateMapOf<String, Float>() }
    var dismissJob by remember { mutableStateOf<Job?>(null) }
    var openingTabId by remember { mutableStateOf<String?>(null) }
    val openProgress = remember { Animatable(0f) }

    val cachedThumbnails = remember { HashMap<String, Bitmap>() }
    LaunchedEffect(tabs) {
        val activeIds = tabs.mapTo(HashSet(tabs.size)) { it.id }
        cachedThumbnails.keys.retainAll(activeIds)
    }

    controller.onFocusedIndexChanged = { _ ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun launchSpringLoop() {
        animJob?.cancel()
        if (!controller.isAnimating) {
            scrollPosState = controller.position
            focusedTabId = tabs.getOrNull(controller.focusedIndex)?.id
            return
        }
        animJob = scope.launch {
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
            focusedTabId = tabs.getOrNull(controller.focusedIndex)?.id
        }
    }

    fun triggerOpenTab(tabId: String) {
        if (openingTabId != null) return
        if (reduceMotion) {
            onSelectTab(tabId)
        } else {
            openingTabId = tabId
            scope.launch {
                openProgress.snapTo(0f)
                openProgress.animateTo(
                    1f,
                    tween(durationMillis = 180, easing = FastOutSlowInEasing),
                )
                onSelectTab(tabId)
                openingTabId = null
                openProgress.snapTo(0f)
            }
        }
    }

    val currentIds = remember(tabs) { tabs.map { it.id } }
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
        focusedTabId = tabs.getOrNull(controller.focusedIndex)?.id
        if (controller.isAnimating) {
            launchSpringLoop()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val containerWPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerHPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val metrics = remember(containerWPx, containerHPx, density.density, configuration.fontScale) {
            VerticalCoverStackLayout.computeMetrics(
                containerWidthPx = containerWPx,
                containerHeightPx = containerHPx,
                density = density.density,
                fontScale = configuration.fontScale,
                config = controller.config,
            )
        }
        val cardW = with(density) { metrics.cardWidthPx.toDp() }
        val cardH = with(density) { metrics.cardHeightPx.toDp() }
        val headerH = with(density) { metrics.headerHeightPx.toDp() }
        val peekStripH = with(density) { metrics.peekStripHeightPx.toDp() }
        val dismissThresholdPx = with(density) { controller.config.dismissThresholdDp.dp.toPx() }
        val dismissVelocityThresholdPx = with(density) {
            controller.config.dismissVelocityDpPerSec.dp.toPx()
        }
        val hitPose = remember { VerticalCoverStackLayout.MutablePose() }

        val currentTabs by rememberUpdatedState(tabs)
        val currentMetrics by rememberUpdatedState(metrics)
        val currentReduceMotion by rememberUpdatedState(reduceMotion)
        val currentOpeningId by rememberUpdatedState(openingTabId)

        fun hitIndexAt(xPx: Float, yPx: Float, pos: Float): Int? {
            val count = currentTabs.size
            if (count <= 0) return null
            val m = currentMetrics
            val centerXPx = containerWPx * 0.5f
            val centerYPx = containerHPx * 0.5f
            val range = VerticalCoverStackLayout.visibleIndexRange(pos, count)
            var bestIndex: Int? = null
            var bestDist = Float.MAX_VALUE
            for (index in range) {
                val dist = abs(index - pos)
                if (dist >= bestDist) continue
                VerticalCoverStackLayout.computePoseInto(
                    index = index,
                    scrollPosition = pos,
                    metrics = m,
                    reduceMotion = currentReduceMotion,
                    out = hitPose,
                    config = controller.config,
                )
                if (hitPose.alpha <= 0.05f) continue
                val cy = centerYPx + hitPose.translationYPx
                val halfW = m.cardWidthPx * hitPose.scale * 0.5f
                val halfH = m.cardHeightPx * hitPose.scale * 0.5f
                if (xPx in (centerXPx - halfW)..(centerXPx + halfW) &&
                    yPx in (cy - halfH)..(cy + halfH)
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
                    if (keyEvent.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) {
                        return@onPreviewKeyEvent false
                    }
                    val nearest = CoverCarouselLayout.nearestIndex(controller.position, currentTabs.size)
                    when (keyEvent.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            controller.animateToIndex(nearest - 1, currentTabs.size, currentReduceMotion)
                            launchSpringLoop()
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            controller.animateToIndex(nearest + 1, currentTabs.size, currentReduceMotion)
                            launchSpringLoop()
                        }
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_NUMPAD_ENTER ->
                            currentTabs.getOrNull(nearest)?.let { triggerOpenTab(it.id) }
                        KeyEvent.KEYCODE_DEL,
                        KeyEvent.KEYCODE_FORWARD_DEL ->
                            currentTabs.getOrNull(nearest)?.let { onCloseTab(it.id) }
                        else -> return@onPreviewKeyEvent false
                    }
                    true
                }
                .pointerInput(metrics, containerWPx, containerHPx) {
                    val touchSlopPx = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (currentOpeningId != null) return@awaitEachGesture

                        animJob?.cancel()
                        animJob = null
                        controller.onTouchDown(currentTabs.size)
                        scrollPosState = controller.position

                        val startX = down.position.x
                        val startY = down.position.y
                        var axis = 0
                        var dismissTabId: String? = null
                        var longPressTriggered = false
                        var anyConsumedOnUp = false
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)

                        val downHit = hitIndexAt(startX, startY, controller.position)
                        val longPressJob = scope.launch {
                            delay(400L)
                            if (axis == 0 && downHit != null && downHit in currentTabs.indices) {
                                longPressTriggered = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPressTab(currentTabs[downHit])
                            }
                        }

                        var finished = false
                        while (!finished) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break

                            if (change.changedToUp()) {
                                anyConsumedOnUp = change.isConsumed
                                finished = true
                                break
                            }
                            if (!change.pressed) {
                                if (axis == 1) {
                                    controller.onDragCancel(currentReduceMotion)
                                    launchSpringLoop()
                                }
                                finished = true
                                break
                            }

                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val dxTotal = change.position.x - startX
                            val dyTotal = change.position.y - startY

                            if (axis == 0 && !longPressTriggered &&
                                (abs(dxTotal) > touchSlopPx || abs(dyTotal) > touchSlopPx)
                            ) {
                                longPressJob.cancel()
                                onScrollStarted()
                                axis = if (abs(dyTotal) >= abs(dxTotal) * controller.config.axisLockBias) {
                                    controller.onDragStart()
                                    1
                                } else {
                                    dismissTabId = downHit?.let { currentTabs.getOrNull(it)?.id }
                                    -1
                                }
                            }

                            when (axis) {
                                1 -> {
                                    controller.onDragDelta(
                                        totalDxPx = dyTotal,
                                        cardPitchPx = currentMetrics.cardPitchPx,
                                        containerWidthPx = containerHPx,
                                        rtl = false,
                                    )
                                    scrollPosState = controller.position
                                    focusedTabId = currentTabs.getOrNull(controller.focusedIndex)?.id
                                    change.consume()
                                }
                                -1 -> {
                                    dismissTabId?.let { id -> dismissOffsets[id] = dxTotal }
                                    change.consume()
                                }
                            }
                        }

                        longPressJob.cancel()
                        val velocity = velocityTracker.calculateVelocity()

                        when (axis) {
                            1 -> {
                                controller.onDragEnd(
                                    velocityXPxPerSec = velocity.y,
                                    cardPitchPx = currentMetrics.cardPitchPx,
                                    containerWidthPx = containerHPx,
                                    density = density.density,
                                    rtl = false,
                                    reduceMotion = currentReduceMotion,
                                )
                                launchSpringLoop()
                            }
                            -1 -> {
                                val tabId = dismissTabId
                                if (tabId != null) {
                                    val curOffset = dismissOffsets[tabId] ?: 0f
                                    if (VerticalCoverStackLayout.shouldDismissSideways(
                                            dxPx = curOffset,
                                            velocityXPxPerSec = velocity.x,
                                            thresholdPx = dismissThresholdPx,
                                            velocityThresholdPxPerSec = dismissVelocityThresholdPx,
                                        )
                                    ) {
                                        dismissJob?.cancel()
                                        dismissJob = scope.launch {
                                            val dir = if (curOffset != 0f) sign(curOffset) else sign(velocity.x)
                                            val targetX = (if (dir == 0f) 1f else dir) * containerWPx * 1.15f
                                            val startXOffset = curOffset
                                            val span = abs(targetX - startXOffset).coerceAtLeast(1f)
                                            val anim = Animatable(curOffset)
                                            anim.animateTo(
                                                targetX,
                                                tween(
                                                    durationMillis = if (currentReduceMotion) 0 else 180,
                                                    easing = FastOutSlowInEasing,
                                                ),
                                            ) {
                                                dismissOffsets[tabId] = value
                                                flyOffProgressMap[tabId] =
                                                    (abs(value - startXOffset) / span).coerceIn(0f, 1f)
                                            }
                                            onCloseTab(tabId)
                                            dismissOffsets.remove(tabId)
                                            flyOffProgressMap.remove(tabId)
                                        }
                                    } else {
                                        dismissJob?.cancel()
                                        dismissJob = scope.launch {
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
                                if (!longPressTriggered && !anyConsumedOnUp) {
                                    if (!controller.shouldOpenOnTap()) {
                                        controller.onTapUpWhileStopping(currentReduceMotion)
                                        launchSpringLoop()
                                    } else if (downHit != null && downHit in currentTabs.indices) {
                                        val tab = currentTabs[downHit]
                                        val nearest = CoverCarouselLayout.nearestIndex(
                                            controller.position,
                                            currentTabs.size,
                                        )
                                        if (downHit == nearest) {
                                            triggerOpenTab(tab.id)
                                        } else {
                                            controller.animateToIndex(
                                                downHit,
                                                currentTabs.size,
                                                currentReduceMotion,
                                            )
                                            launchSpringLoop()
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
        ) {
            val count = tabs.size
            val centerIdx = CoverCarouselLayout.nearestIndex(scrollPosState, count)
            val visibleRange = VerticalCoverStackLayout.visibleIndexRange(scrollPosState, count)

            for (index in visibleRange) {
                val tab = tabs.getOrNull(index) ?: continue
                val isFocused = index == centerIdx
                key(tab.id) {
                    val liveThumb = thumbnailProvider(tab.id)
                    val thumbnail = if (liveThumb != null && !liveThumb.isRecycled) {
                        cachedThumbnails[tab.id] = liveThumb
                        liveThumb
                    } else {
                        cachedThumbnails[tab.id]?.takeIf { !it.isRecycled }
                    }
                    VerticalCoverCard(
                        tab = tab,
                        index = index,
                        count = count,
                        isSelected = tab.id == selectedTabId,
                        isFocused = isFocused,
                        isOpening = openingTabId == tab.id,
                        anyOpening = openingTabId != null,
                        openProgressProvider = { openProgress.value },
                        scrollPosProvider = { scrollPosState },
                        dismissOffsetProvider = { dismissOffsets[tab.id] ?: 0f },
                        flyOffProgressProvider = { flyOffProgressMap[tab.id] ?: 0f },
                        metrics = metrics,
                        containerWidthPx = containerWPx,
                        containerHeightPx = containerHPx,
                        reduceMotion = reduceMotion,
                        config = controller.config,
                        cardWidth = cardW,
                        cardHeight = cardH,
                        headerHeight = headerH,
                        peekStripHeight = peekStripH,
                        thumbnail = thumbnail,
                        icon = faviconForTab(tab.url, tab.isPrivate),
                        pageColorArgb = if (tab.isPrivate) null else pageColorFor(tab.id),
                        hazeState = hazeState,
                        glassEnabled = glassEnabled,
                        onOpen = {
                            if (isFocused) {
                                triggerOpenTab(tab.id)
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

@Composable
private fun VerticalCoverCard(
    tab: TabRecord,
    index: Int,
    count: Int,
    isSelected: Boolean,
    isFocused: Boolean,
    isOpening: Boolean,
    anyOpening: Boolean,
    openProgressProvider: () -> Float,
    scrollPosProvider: () -> Float,
    dismissOffsetProvider: () -> Float,
    flyOffProgressProvider: () -> Float,
    metrics: VerticalCoverStackLayout.Metrics,
    containerWidthPx: Float,
    containerHeightPx: Float,
    reduceMotion: Boolean,
    config: CoverPagingConfig,
    cardWidth: Dp,
    cardHeight: Dp,
    headerHeight: Dp,
    peekStripHeight: Dp,
    thumbnail: Bitmap?,
    icon: Bitmap?,
    pageColorArgb: Int?,
    hazeState: HazeState?,
    glassEnabled: Boolean,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    val cornerDp = VerticalCoverStackLayout.CORNER_RADIUS_DP.dp
    val shape = RoundedCornerShape(cornerDp)
    val headerShape = RoundedCornerShape(topStart = cornerDp, topEnd = cornerDp)
    val titleText = tab.title.ifBlank { UrlParser.displayHost(tab.url).ifBlank { "New Tab" } }

    val layerPose = remember { VerticalCoverStackLayout.MutablePose() }
    val depth1Color = scheme.surfaceContainerHigh
    val depth2Color = scheme.surfaceContainer

    val surfaceArgb = remember(scheme.surface) { scheme.surface.toArgb() }
    val surfaceContainerHighArgb = remember(scheme.surfaceContainerHigh) { scheme.surfaceContainerHigh.toArgb() }
    val primaryContainerArgb = remember(scheme.primaryContainer) { scheme.primaryContainer.toArgb() }
    val onSurfaceArgb = remember(scheme.onSurface) { scheme.onSurface.toArgb() }
    val onPrimaryContainerArgb = remember(scheme.onPrimaryContainer) { scheme.onPrimaryContainer.toArgb() }

    val headerPalette = remember(
        pageColorArgb,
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
            pageColorArgb = pageColorArgb,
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

    Box(
        modifier = modifier
            .width(cardWidth)
            .height(cardHeight)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    val z = if (isOpening) 100f else -abs(index.toFloat() - scrollPosProvider())
                    placeable.place(0, 0, zIndex = z)
                }
            }
            .graphicsLayer {
                val pos = scrollPosProvider()
                val openP = openProgressProvider()
                VerticalCoverStackLayout.computePoseInto(
                    index = index,
                    scrollPosition = pos,
                    metrics = metrics,
                    reduceMotion = reduceMotion,
                    out = layerPose,
                    config = config,
                )
                val dismissOffsetPx = dismissOffsetProvider()
                val dismissDist = abs(dismissOffsetPx) / (containerWidthPx * 0.25f).coerceAtLeast(1f)
                val dismissScale = 1f - 0.06f * dismissDist.coerceIn(0f, 1f)
                val fly = flyOffProgressProvider().coerceIn(0f, 1f)
                val exitFade = if (fly <= config.exitFadeStartFraction) {
                    1f
                } else {
                    ((1f - fly) / (1f - config.exitFadeStartFraction)).coerceIn(0f, 1f)
                }

                if (isOpening) {
                    val targetScaleX = (containerWidthPx / metrics.cardWidthPx).coerceAtLeast(1f)
                    val targetScaleY = (containerHeightPx / metrics.cardHeightPx).coerceAtLeast(1f)
                    translationX = dismissOffsetPx * (1f - openP)
                    translationY = layerPose.translationYPx * (1f - openP)
                    scaleX = layerPose.scale + (targetScaleX - layerPose.scale) * openP
                    scaleY = layerPose.scale + (targetScaleY - layerPose.scale) * openP
                    transformOrigin = TransformOrigin.Center
                    alpha = 1f
                } else {
                    translationX = dismissOffsetPx
                    translationY = layerPose.translationYPx
                    scaleX = layerPose.scale * dismissScale
                    scaleY = layerPose.scale * dismissScale
                    transformOrigin = TransformOrigin.Center
                    val openDim = if (anyOpening) 1f - openP * 0.85f else 1f
                    alpha = layerPose.alpha * exitFade * openDim
                }
            }
            .etchedCachedSoftShadow(
                cornerRadius = cornerDp,
                elevation = if (isFocused) 12.dp else 6.dp,
                yOffset = if (isFocused) 4.dp else 2.dp,
            )
            .clip(shape)
            .background(scheme.surfaceContainerHigh)
            .semantics(mergeDescendants = true) {
                contentDescription = "$titleText, tab ${index + 1} of $count"
                stateDescription = when {
                    tab.isPrivate && isSelected -> "Private tab, current tab"
                    tab.isPrivate -> "Private tab"
                    isSelected -> "Current tab"
                    else -> ""
                }
                customActions = listOf(
                    CustomAccessibilityAction("Open tab") {
                        onOpen(); true
                    },
                    CustomAccessibilityAction("Close tab") {
                        onClose(); true
                    },
                )
            }
            .focusable(),
    ) {
        // Front card: full header + preview
        Column(modifier = Modifier.fillMaxSize()) {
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
                    .height(headerHeight)
                    .graphicsLayer {
                        val openFade = if (isOpening) (1f - openProgressProvider() * 1.8f).coerceIn(0f, 1f) else 1f
                        alpha = openFade
                    },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 12.dp, end = 4.dp)
                        .graphicsLayer {
                            alpha = VerticalCoverStackLayout.frontHeaderAlpha(index, scrollPosProvider())
                        },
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
                            .then(
                                if (isFocused) {
                                    Modifier.etchedClickable(CircleShape, onClickLabel = "Close tab") {
                                        onClose()
                                    }
                                } else {
                                    Modifier
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        SolarIcon(
                            icon = SolarIcons.CLOSE,
                            contentDescription = if (isFocused) "Close tab" else null,
                            tint = Color(headerPalette.iconArgb),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            TabPreviewContent(
                tab = tab,
                thumbnail = thumbnail,
                pageColorArgb = pageColorArgb,
                centerInVisibleArea = true,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }

        // Solid tonal depth cover: hides thumbnails on peeking cards without blur or dimming labels
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = VerticalCoverStackLayout.backCoverAlpha(index, scrollPosProvider())
                }
                .drawBehind {
                    val ad = abs(index.toFloat() - scrollPosProvider())
                    val stepT = (ad - 1f).coerceIn(0f, 1f)
                    drawRect(lerp(depth1Color, depth2Color, stepT))
                },
        )

        // Top peek strip for cards above the front card
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(peekStripHeight)
                .padding(horizontal = 14.dp)
                .graphicsLayer {
                    alpha = VerticalCoverStackLayout.topPeekLabelAlpha(index, scrollPosProvider())
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TabFaviconBadge(
                icon = icon,
                isPrivate = tab.isPrivate,
                sizeDp = 18,
                surfaceBackgroundColor = depth1Color,
            )
            Text(
                text = titleText,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Medium,
                ),
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }

        // Bottom peek strip for cards below the front card
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(peekStripHeight)
                .padding(horizontal = 14.dp)
                .graphicsLayer {
                    alpha = VerticalCoverStackLayout.bottomPeekLabelAlpha(index, scrollPosProvider())
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TabFaviconBadge(
                icon = icon,
                isPrivate = tab.isPrivate,
                sizeDp = 18,
                surfaceBackgroundColor = depth1Color,
            )
            Text(
                text = titleText,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Medium,
                ),
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
