// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.overlays

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.max
import com.etched.browser.coreui.components.EtchedTonalField
import com.etched.browser.coreui.components.etchedClickable
import com.etched.browser.coreui.components.etchedCombinedClickable
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.BackdropGlassSettings
import com.etched.browser.coreui.theme.BackdropLayerKind
import com.etched.browser.coreui.theme.BackdropLayerSource
import com.etched.browser.coreui.theme.BackdropLayerStack
import com.etched.browser.coreui.theme.EtchedMotion
import com.etched.browser.coreui.theme.EtchedThemeTokens
import com.etched.browser.coreui.theme.GlassBlurState
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.LocalBackdropGlassSettings
import com.etched.browser.coreui.theme.LocalBackdropLayerStack
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import com.etched.browser.coreui.theme.rememberBackdropLayer
import com.etched.browser.engineapi.WebChoiceItem
import com.etched.browser.engineapi.WebChoiceMode
import com.etched.browser.engineapi.WebPromptKind
import com.etched.browser.engineapi.WebPromptOutcome
import com.etched.browser.engineapi.WebPromptRequest
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

data class OverlayBackdropContext(
    val hazeState: HazeState? = null,
    val hasHazeSource: Boolean = false,
    val snapshot: Bitmap? = null,
    val backdropState: GlassBlurState = GlassBlurState.READY,
    val glassEnabled: Boolean = true,
    val glassIntensity: Float = 0.78f,
    val averageArgb: Int? = null,
)

val LocalOverlayStackDepth = compositionLocalOf { 0 }
val LocalOverlayBackdrop = compositionLocalOf { OverlayBackdropContext() }

data class PortalEntry(
    val id: String,
    val zOrder: Int,
    val sequence: Long,
    val content: @Composable BoxScope.() -> Unit,
)

class OverlayPortalState {
    private val entries = mutableStateListOf<PortalEntry>()

    fun upsert(entry: PortalEntry) {
        val idx = entries.indexOfFirst { it.id == entry.id }
        if (idx >= 0) {
            entries[idx] = entry
        } else {
            entries.add(entry)
        }
    }

    fun remove(id: String) {
        entries.removeAll { it.id == id }
    }

    fun sortedEntries(): List<PortalEntry> =
        entries.sortedWith(compareBy<PortalEntry>({ it.zOrder }, { it.sequence }))
}

val LocalOverlayPortal = compositionLocalOf<OverlayPortalState?> { null }

@Composable
fun resolveOverlayBackdrop(
    layerId: String,
    kind: BackdropLayerKind,
    zOrder: Int = kind.defaultZOrder,
    sequence: Long = Long.MAX_VALUE,
): OverlayBackdropContext {
    val stack = LocalBackdropLayerStack.current
    val glassSettings = LocalBackdropGlassSettings.current
    if (stack == null) {
        return LocalOverlayBackdrop.current
    }
    val resolved = stack.resolveBelow(
        layerId = layerId,
        kind = kind,
        zOrder = zOrder,
        sequence = sequence,
    )
    return OverlayBackdropContext(
        hazeState = resolved.hazeState,
        hasHazeSource = resolved.hasHazeSource,
        snapshot = resolved.snapshot,
        backdropState = resolved.backdropState,
        glassEnabled = glassSettings.glassEnabled,
        glassIntensity = glassSettings.glassIntensity,
        averageArgb = resolved.averageArgb,
    )
}

/**
 * Activity-root overlay host so every dialog, sheet, anchored menu, snackbar, and tooltip
 * shares one snapshot-blur pipeline, scrim, back handling, and accessibility isolation.
 */
@Composable
fun EtchedOverlayHost(
    hasActiveOverlay: Boolean,
    backdrop: OverlayBackdropContext,
    modifier: Modifier = Modifier,
    layerStack: BackdropLayerStack = remember { BackdropLayerStack() },
    toast: @Composable BoxScope.() -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
    overlays: @Composable BoxScope.() -> Unit,
) {
    val portalState = remember { OverlayPortalState() }
    CompositionLocalProvider(
        LocalBackdropLayerStack provides layerStack,
        LocalBackdropGlassSettings provides BackdropGlassSettings(
            glassEnabled = backdrop.glassEnabled,
            glassIntensity = backdrop.glassIntensity,
        ),
        LocalOverlayPortal provides portalState,
        LocalOverlayBackdrop provides backdrop,
        LocalOverlayStackDepth provides 0,
    ) {
        Box(modifier = modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (hasActiveOverlay) Modifier.clearAndSetSemantics {} else Modifier),
                content = content,
            )
            overlays()
            portalState.sortedEntries().forEach { portalEntry ->
                key(portalEntry.id) {
                    portalEntry.content(this)
                }
            }
            toast()
        }
    }
}

@Composable
private fun OverlayBackdropTint(depth: Int): Color? {
    val scheme = MaterialTheme.colorScheme
    val tokens = EtchedThemeTokens.colors
    // Stacked overlays (depth >= 1) use a stronger role-colored tint instead of re-blurring a blur.
    return if (depth >= 1) scheme.surfaceContainerHigh.copy(alpha = 0.94f) else null
}

@Composable
fun EtchedDialog(
    title: String,
    message: String? = null,
    icon: SolarIcons? = null,
    confirmLabel: String = "OK",
    dismissLabel: String? = "Cancel",
    confirmEnabled: Boolean = true,
    showActions: Boolean = true,
    isDestructive: Boolean = false,
    dismissOnScrim: Boolean = true,
    onConfirm: () -> Unit = {},
    onDismiss: () -> Unit,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val windowInfo = com.etched.browser.coreui.theme.LocalEtchedWindowInfo.current
    val foldable = com.etched.browser.coreui.theme.LocalEtchedFoldableState.current
    val hingeStartPadDp = com.etched.browser.browser.FoldableLayoutRules.hingeAvoidanceStartOffsetDp(
        containerWidthDp = windowInfo.widthDp,
        foldable = foldable,
    )?.dp ?: 0.dp
    val maxDialogHeight = com.etched.browser.browser.EtchedAdaptiveLayout.maxOverlayHeightDp(
        windowHeightDp = windowInfo.heightDp,
        defaultFraction = 0.82f,
        isShortHeight = windowInfo.isShortHeight,
    ).dp
    val depth = LocalOverlayStackDepth.current
    val layerId = remember { "dialog_${UUID.randomUUID()}" }
    val dialogHaze = rememberHazeState()
    val entry = rememberBackdropLayer(
        id = layerId,
        kind = BackdropLayerKind.DIALOG,
        source = BackdropLayerSource.LiveHaze(dialogHaze),
    )
    val backdrop = resolveOverlayBackdrop(layerId, BackdropLayerKind.DIALOG, entry.zOrder, entry.sequence)
    val animationsEnabled = rememberAnimationsEnabled()
    val scale = remember { Animatable(if (animationsEnabled) 0.92f else 1f) }
    val alpha = remember { Animatable(if (animationsEnabled) 0f else 1f) }

    LaunchedEffect(Unit) {
        if (animationsEnabled) {
            launch { alpha.animateTo(1f, tween(EtchedMotion.BACKDROP_FADE_MS)) }
            launch { scale.animateTo(1f, EtchedMotion.SheetOpenSpring) }
        }
    }

    com.etched.browser.coreui.theme.RegisterBackHandler(
        com.etched.browser.browser.BackPriority.POPUP,
    ) { onDismiss() }

    val portal = LocalOverlayPortal.current
    val overlayBody: @Composable BoxScope.() -> Unit = {
        CompositionLocalProvider(LocalOverlayStackDepth provides (depth + 1)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(dialogHaze)
                .semantics { paneTitle = title },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(scheme.scrim, alpha = EtchedMotion.SCRIM_ALPHA * alpha.value)
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { if (dismissOnScrim) onDismiss() },
                    ),
            )

            GlassSurface(
                hazeState = backdrop.hazeState,
                hasHazeSource = backdrop.hasHazeSource,
                backdropSnapshot = backdrop.snapshot,
                backdropState = backdrop.backdropState,
                glassEnabled = backdrop.glassEnabled,
                glassIntensity = backdrop.glassIntensity,
                tintOverride = OverlayBackdropTint(depth),
                shape = RoundedCornerShape(com.etched.browser.coreui.theme.EtchedUiTokens.SheetCornerRadius),
                elevated = true,
                modifier = Modifier
                    .padding(start = hingeStartPadDp)
                    .padding(horizontal = com.etched.browser.coreui.theme.EtchedUiTokens.ScreenMargin)
                    .imePadding()
                    .widthIn(max = 420.dp)
                    .heightIn(max = maxDialogHeight)
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                        this.alpha = alpha.value
                    },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(com.etched.browser.coreui.theme.EtchedUiTokens.ScreenMargin),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (icon != null) {
                            Box(
                                modifier = Modifier
                                    .size(com.etched.browser.coreui.theme.EtchedUiTokens.ControlHeight)
                                    .clip(CircleShape)
                                    .background(if (isDestructive) scheme.errorContainer else scheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                SolarIcon(
                                    icon = icon,
                                    contentDescription = null,
                                    tint = if (isDestructive) scheme.onErrorContainer else scheme.onPrimaryContainer,
                                    modifier = Modifier.size(com.etched.browser.coreui.theme.EtchedUiTokens.ControlIconSize),
                                )
                            }
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (!message.isNullOrBlank()) {
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                            )
                        }

                        content?.invoke(this)
                    }

                    if (showActions) {
                        com.etched.browser.coreui.components.EtchedControlRow(
                            tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(com.etched.browser.coreui.theme.EtchedUiTokens.ControlGap),
                        ) {
                            if (dismissLabel != null) {
                                com.etched.browser.coreui.components.EtchedActionPill(
                                    label = dismissLabel,
                                    style = com.etched.browser.coreui.components.EtchedPillStyle.SECONDARY,
                                    modifier = Modifier.weight(1f),
                                    onClick = onDismiss,
                                )
                            }
                            com.etched.browser.coreui.components.EtchedActionPill(
                                label = confirmLabel,
                                style = if (isDestructive) {
                                    com.etched.browser.coreui.components.EtchedPillStyle.DESTRUCTIVE
                                } else {
                                    com.etched.browser.coreui.components.EtchedPillStyle.PRIMARY
                                },
                                enabled = confirmEnabled,
                                modifier = Modifier.weight(1f),
                                onClick = onConfirm,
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
fun EtchedSheet(
    title: String,
    subtitle: String? = null,
    icon: SolarIcons? = null,
    trailingHeader: (@Composable () -> Unit)? = null,
    dismissOnScrim: Boolean = true,
    maxHeightFraction: Float = 0.78f,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val depth = LocalOverlayStackDepth.current
    val animationsEnabled = rememberAnimationsEnabled()
    val scope = rememberCoroutineScope()
    var sheetHeightPx by remember { mutableIntStateOf(0) }
    var isDismissing by remember { mutableStateOf(false) }
    val layerId = remember { "sheet_${UUID.randomUUID()}" }
    val sheetHaze = rememberHazeState()
    val entry = rememberBackdropLayer(
        id = layerId,
        kind = BackdropLayerKind.SHEET,
        source = BackdropLayerSource.LiveHaze(sheetHaze),
        active = !isDismissing,
    )
    val backdrop = resolveOverlayBackdrop(layerId, BackdropLayerKind.SHEET, entry.zOrder, entry.sequence)
    val sheetOffsetY = remember { Animatable(if (animationsEnabled) 900f else 0f) }
    val scrimAlpha = remember { Animatable(if (animationsEnabled) 0f else EtchedMotion.SCRIM_ALPHA) }

    fun dismissAnimated() {
        if (isDismissing) return
        isDismissing = true
        if (!animationsEnabled) {
            onDismiss()
            return
        }
        scope.launch {
            val target = if (sheetHeightPx > 0) sheetHeightPx.toFloat() else 900f
            launch {
                scrimAlpha.animateTo(0f, tween(EtchedMotion.DISMISS_EASE_MS, easing = FastOutLinearInEasing))
            }
            sheetOffsetY.animateTo(target, tween(EtchedMotion.DISMISS_EASE_MS, easing = FastOutLinearInEasing))
            onDismiss()
        }
    }

    LaunchedEffect(Unit) {
        if (animationsEnabled) {
            val measured = snapshotFlow { sheetHeightPx }.first { it > 0 }
            sheetOffsetY.snapTo(measured.toFloat())
            launch { scrimAlpha.animateTo(EtchedMotion.SCRIM_ALPHA, tween(EtchedMotion.SCRIM_FADE_MS)) }
            launch { sheetOffsetY.animateTo(0f, EtchedMotion.SheetOpenSpring) }
        }
    }

    com.etched.browser.coreui.theme.RegisterBackHandler(
        com.etched.browser.browser.BackPriority.POPUP,
    ) { dismissAnimated() }

    val sheetShape = RoundedCornerShape(
        topStart = com.etched.browser.coreui.theme.EtchedUiTokens.SheetCornerRadius,
        topEnd = com.etched.browser.coreui.theme.EtchedUiTokens.SheetCornerRadius,
    )
    val windowInfo = com.etched.browser.coreui.theme.LocalEtchedWindowInfo.current
    val foldable = com.etched.browser.coreui.theme.LocalEtchedFoldableState.current
    val hingeStartPadDp = com.etched.browser.browser.FoldableLayoutRules.hingeAvoidanceStartOffsetDp(
        containerWidthDp = windowInfo.widthDp,
        foldable = foldable,
    )?.dp ?: 0.dp
    val maxH = com.etched.browser.browser.EtchedAdaptiveLayout.maxOverlayHeightDp(
        windowHeightDp = windowInfo.heightDp,
        defaultFraction = maxHeightFraction,
        isShortHeight = windowInfo.isShortHeight,
    ).dp

    val portal = LocalOverlayPortal.current
    val overlayBody: @Composable BoxScope.() -> Unit = {
        CompositionLocalProvider(LocalOverlayStackDepth provides (depth + 1)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(sheetHaze)
                .semantics { paneTitle = title },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val a = scrimAlpha.value
                        if (a > 0f) drawRect(scheme.scrim, alpha = a)
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { if (dismissOnScrim) dismissAnimated() },
                    ),
            )

            GlassSurface(
                hazeState = backdrop.hazeState,
                hasHazeSource = backdrop.hasHazeSource,
                backdropSnapshot = backdrop.snapshot,
                backdropState = backdrop.backdropState,
                glassEnabled = backdrop.glassEnabled,
                glassIntensity = backdrop.glassIntensity,
                tintOverride = null,
                includeBackdropGrain = true,
                shape = sheetShape,
                elevated = true,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = hingeStartPadDp)
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    .widthIn(max = com.etched.browser.coreui.theme.EtchedAdaptiveDimens.MaxContentWidth)
                    .fillMaxWidth()
                    .heightIn(max = maxH)
                    .imePadding()
                    .onSizeChanged { sheetHeightPx = it.height }
                    .graphicsLayer {
                        translationY = sheetOffsetY.value
                        compositingStrategy = if (sheetOffsetY.isRunning || isDismissing) {
                            CompositingStrategy.Offscreen
                        } else {
                            CompositingStrategy.Auto
                        }
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                val threshold = (sheetHeightPx * 0.25f).coerceAtLeast(120f)
                                if (sheetOffsetY.value > threshold) {
                                    dismissAnimated()
                                } else {
                                    scope.launch { sheetOffsetY.animateTo(0f, EtchedMotion.SheetOpenSpring) }
                                }
                            },
                            onDragCancel = {
                                scope.launch { sheetOffsetY.animateTo(0f, EtchedMotion.SheetOpenSpring) }
                            },
                        ) { _, dragAmount ->
                            val next = (sheetOffsetY.value + dragAmount).coerceAtLeast(0f)
                            scope.launch { sheetOffsetY.snapTo(next) }
                        }
                    },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = com.etched.browser.coreui.theme.EtchedUiTokens.ScreenMargin, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(
                                width = com.etched.browser.coreui.theme.EtchedUiTokens.DragHandleWidth,
                                height = com.etched.browser.coreui.theme.EtchedUiTokens.DragHandleHeight,
                            )
                            .clip(CircleShape)
                            .background(scheme.onSurfaceVariant.copy(alpha = 0.36f))
                            .align(Alignment.CenterHorizontally),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (icon != null) {
                            Box(
                                modifier = Modifier
                                    .size(com.etched.browser.coreui.theme.EtchedUiTokens.ControlHeight)
                                    .clip(CircleShape)
                                    .background(scheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                SolarIcon(
                                    icon = icon,
                                    contentDescription = null,
                                    tint = scheme.onPrimaryContainer,
                                    modifier = Modifier.size(com.etched.browser.coreui.theme.EtchedUiTokens.ControlIconSize),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = scheme.onSurface,
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }
                        trailingHeader?.invoke()
                    }
                    content()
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

data class EtchedMenuOption(
    val id: String,
    val label: String,
    val icon: SolarIcons? = null,
    val isDestructive: Boolean = false,
    /** Shows a Solar check trailing the label and marks the row selected for TalkBack. */
    val selected: Boolean = false,
    /** Optional custom leading visual shown instead of [leadingLetter] and [icon]. */
    val leadingContent: (@Composable () -> Unit)? = null,
    /** Letter tile shown instead of [icon] (e.g. custom search engine fallback). */
    val leadingLetter: String? = null,
    /** Optional trailing control (e.g. "Set default"); consumes its own taps. */
    val trailing: (@Composable () -> Unit)? = null,
    val onLongClickLabel: String? = null,
    val onLongClick: (() -> Unit)? = null,
    val onClick: () -> Unit,
)

@Composable
fun EtchedAnchoredMenu(
    expanded: Boolean,
    items: List<EtchedMenuOption>,
    alignment: Alignment = Alignment.TopEnd,
    onDismiss: () -> Unit,
    topPadding: androidx.compose.ui.unit.Dp = 56.dp,
    anchorBounds: AnchoredRectPx? = null,
    preferAbove: Boolean = false,
) {
    if (!expanded) return
    val scheme = MaterialTheme.colorScheme
    val depth = LocalOverlayStackDepth.current
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val layerId = remember { "menu_${UUID.randomUUID()}" }
    val entry = rememberBackdropLayer(
        id = layerId,
        kind = BackdropLayerKind.POPUP,
        source = BackdropLayerSource.SolidFallback,
    )
    val backdrop = resolveOverlayBackdrop(layerId, BackdropLayerKind.POPUP, entry.zOrder, entry.sequence)

    com.etched.browser.coreui.theme.RegisterBackHandler(
        com.etched.browser.browser.BackPriority.POPUP,
    ) { onDismiss() }

    val portal = LocalOverlayPortal.current
    val overlayBody: @Composable BoxScope.() -> Unit = {
        CompositionLocalProvider(LocalOverlayStackDepth provides (depth + 1)) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .semantics { paneTitle = "Menu" },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
            val vpW = constraints.maxWidth.toFloat()
            val vpH = constraints.maxHeight.toFloat()
            val placement = anchorBounds?.let { anchor ->
                val marginPx = with(density) { 16.dp.toPx() }
                val gapPx = with(density) { 8.dp.toPx() }
                val topInsetPx = max(
                    WindowInsets.statusBars.getTop(density),
                    WindowInsets.displayCutout.getTop(density),
                ).toFloat()
                val bottomInsetPx = max(
                    WindowInsets.ime.getBottom(density),
                    WindowInsets.navigationBars.getBottom(density),
                ).toFloat()
                val maxCapHeightPx = with(density) { 360.dp.toPx() }
                val estHeightPx = (items.size * with(density) { 50.dp.toPx() } + with(density) { 14.dp.toPx() })
                    .coerceAtMost(maxCapHeightPx)
                AnchoredMenuGeometry.computePlacement(
                    anchor = anchor,
                    menuWidthPx = with(density) { 248.dp.toPx() },
                    estimatedMenuHeightPx = estHeightPx,
                    viewportWidthPx = vpW,
                    viewportHeightPx = vpH,
                    preferAbove = preferAbove,
                    alignEndOfAnchor = alignment == Alignment.TopEnd || alignment == Alignment.BottomEnd,
                    isRtl = isRtl,
                    marginPx = marginPx,
                    gapPx = gapPx,
                    topInsetPx = topInsetPx,
                    bottomInsetPx = bottomInsetPx,
                    maxCapHeightPx = maxCapHeightPx,
                )
            }
            val glassModifier = if (placement != null) {
                Modifier
                    .offset { IntOffset(placement.xPx, placement.yPx) }
                    .widthIn(min = 210.dp, max = 280.dp)
            } else {
                Modifier
                    .align(alignment)
                    .statusBarsPadding()
                    .padding(top = topPadding, start = 16.dp, end = 16.dp)
                    .widthIn(min = 210.dp, max = 280.dp)
            }
            val maxMenuHeight = if (placement != null) {
                with(density) { placement.maxHeightPx.toDp() }
            } else {
                360.dp
            }
            GlassSurface(
                hazeState = backdrop.hazeState,
                hasHazeSource = backdrop.hasHazeSource,
                backdropSnapshot = backdrop.snapshot,
                backdropState = backdrop.backdropState,
                glassEnabled = backdrop.glassEnabled,
                glassIntensity = backdrop.glassIntensity,
                tintOverride = null,
                shape = RoundedCornerShape(com.etched.browser.coreui.theme.EtchedUiTokens.CardCornerRadius),
                elevated = true,
                modifier = glassModifier,
            ) {
                Column(
                    modifier = Modifier
                        .heightIn(max = maxMenuHeight)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = com.etched.browser.coreui.theme.EtchedUiTokens.MenuInnerPadding),
                ) {
                    val rowShape = RoundedCornerShape(com.etched.browser.coreui.theme.EtchedUiTokens.MenuRowCornerRadius)
                    items.forEach { item ->
                        val rowClickModifier = if (item.onLongClick != null) {
                            Modifier.etchedCombinedClickable(
                                shape = rowShape,
                                onClickLabel = item.label,
                                onLongClickLabel = item.onLongClickLabel,
                                onLongClick = item.onLongClick,
                                onClick = {
                                    onDismiss()
                                    item.onClick()
                                },
                            )
                        } else {
                            Modifier.etchedClickable(
                                shape = rowShape,
                                onClickLabel = item.label,
                                onClick = {
                                    onDismiss()
                                    item.onClick()
                                },
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = com.etched.browser.coreui.theme.EtchedUiTokens.ControlHeight)
                                .padding(horizontal = com.etched.browser.coreui.theme.EtchedUiTokens.MenuInnerPadding)
                                .then(rowClickModifier)
                                .semantics { selected = item.selected }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (item.leadingContent != null) {
                                item.leadingContent.invoke()
                            } else if (item.leadingLetter != null) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(scheme.primaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = item.leadingLetter.take(1).uppercase(),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = scheme.onPrimaryContainer,
                                        maxLines = 1,
                                    )
                                }
                            } else if (item.icon != null) {
                                SolarIcon(
                                    icon = item.icon,
                                    contentDescription = null,
                                    tint = if (item.isDestructive) scheme.error else scheme.primary,
                                    modifier = Modifier.size(com.etched.browser.coreui.theme.EtchedUiTokens.ControlIconSize),
                                )
                            }
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (item.isDestructive) scheme.error else scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            item.trailing?.invoke()
                            if (item.selected) {
                                SolarIcon(
                                    icon = SolarIcons.CHECK,
                                    contentDescription = "Selected",
                                    tint = scheme.primary,
                                    modifier = Modifier.size(com.etched.browser.coreui.theme.EtchedUiTokens.ControlIconSize),
                                )
                            }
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
fun EtchedTooltip(
    text: String,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val backdrop = resolveOverlayBackdrop("tooltip", BackdropLayerKind.POPUP)
    GlassSurface(
        hazeState = backdrop.hazeState,
        hasHazeSource = backdrop.hasHazeSource,
        backdropSnapshot = backdrop.snapshot,
        backdropState = backdrop.backdropState,
        glassEnabled = backdrop.glassEnabled,
        glassIntensity = backdrop.glassIntensity,
        shape = RoundedCornerShape(12.dp),
        elevated = true,
        modifier = modifier,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurface,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
fun <T> EtchedChoiceSheet(
    title: String,
    options: List<Pair<T, String>>,
    selectedIds: Set<T>,
    multiSelect: Boolean = false,
    leadingContent: ((T) -> (@Composable () -> Unit))? = null,
    onConfirm: (List<T>) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var currentSelection by remember(selectedIds) { mutableStateOf(selectedIds) }

    EtchedDialog(
        title = title,
        confirmLabel = "Done",
        dismissLabel = if (multiSelect) "Cancel" else null,
        showActions = multiSelect,
        onConfirm = {
            onConfirm(currentSelection.toList())
            onDismiss()
        },
        onDismiss = onDismiss,
    ) {
        options.forEach { (value, label) ->
            val isSelected = value in currentSelection
            val rowShape = RoundedCornerShape(com.etched.browser.coreui.theme.EtchedUiTokens.SheetCardCornerRadius)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = com.etched.browser.coreui.theme.EtchedUiTokens.ControlHeight)
                    .clip(rowShape)
                    .etchedClickable(
                        shape = rowShape,
                        onClickLabel = label,
                        onClick = {
                            if (multiSelect) {
                                currentSelection = if (isSelected) currentSelection - value else currentSelection + value
                            } else {
                                onConfirm(listOf(value))
                                onDismiss()
                            }
                        },
                    )
                    .background(
                        if (isSelected) scheme.primaryContainer
                        else scheme.surfaceContainerHighest.copy(alpha = 0.56f),
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (multiSelect) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = null,
                    )
                    Spacer(Modifier.width(10.dp))
                }
                if (leadingContent != null) {
                    leadingContent(value)()
                    Spacer(Modifier.width(12.dp))
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (!multiSelect && isSelected) {
                    SolarIcon(
                        icon = SolarIcons.CHECK,
                        contentDescription = "Selected",
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(com.etched.browser.coreui.theme.EtchedUiTokens.ControlIconSize),
                    )
                }
            }
        }
    }
}

@Composable
fun WebPromptOverlay(
    prompt: WebPromptRequest,
    onComplete: (WebPromptOutcome) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    when (val kind = prompt.kind) {
        is WebPromptKind.Alert -> EtchedDialog(
            title = prompt.title.ifBlank { "Page says" },
            message = kind.message,
            icon = SolarIcons.INFO,
            confirmLabel = "OK",
            dismissLabel = null,
            onConfirm = { onComplete(WebPromptOutcome.Confirmed) },
            onDismiss = { onComplete(WebPromptOutcome.Dismissed) },
        )
        is WebPromptKind.Confirm -> EtchedDialog(
            title = prompt.title.ifBlank { "Confirm" },
            message = kind.message,
            icon = SolarIcons.INFO,
            confirmLabel = "OK",
            dismissLabel = "Cancel",
            onConfirm = { onComplete(WebPromptOutcome.Button(positive = true)) },
            onDismiss = { onComplete(WebPromptOutcome.Button(positive = false)) },
        )
        is WebPromptKind.Text -> {
            var input by remember(prompt.id) { mutableStateOf(kind.defaultValue) }
            EtchedDialog(
                title = prompt.title.ifBlank { "Prompt" },
                message = kind.message,
                icon = SolarIcons.OUTLINE_EDIT,
                confirmLabel = "OK",
                dismissLabel = "Cancel",
                onConfirm = { onComplete(WebPromptOutcome.TextValue(input)) },
                onDismiss = { onComplete(WebPromptOutcome.Dismissed) },
            ) {
                EtchedTonalField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = "Enter text",
                )
            }
        }
        is WebPromptKind.Choice -> {
            val enabledItems = remember(kind.items) {
                kind.items.filter { !it.isSeparator && !it.disabled }
            }
            val initialSelected = remember(enabledItems) {
                enabledItems.filter { it.selected }.map { it.id }.toSet()
            }
            EtchedChoiceSheet(
                title = prompt.title.ifBlank { kind.message.ifBlank { "Choose" } },
                options = enabledItems.map { it.id to it.label },
                selectedIds = initialSelected,
                multiSelect = kind.mode == WebChoiceMode.MULTIPLE,
                onConfirm = { selected -> onComplete(WebPromptOutcome.Choices(selected)) },
                onDismiss = { onComplete(WebPromptOutcome.Dismissed) },
            )
        }
        is WebPromptKind.Auth -> {
            var user by remember(prompt.id) { mutableStateOf(kind.usernameDefault) }
            val passState = key(prompt.id) { rememberTextFieldState(initialText = "") }
            EtchedDialog(
                title = prompt.title.ifBlank { "Sign in required" },
                message = kind.message,
                icon = SolarIcons.LOCK,
                confirmLabel = "Sign in",
                dismissLabel = "Cancel",
                onConfirm = {
                    onComplete(
                        WebPromptOutcome.AuthCredentials(
                            username = if (kind.passwordOnly) null else user,
                            password = passState.text.toString(),
                        ),
                    )
                },
                onDismiss = { onComplete(WebPromptOutcome.Dismissed) },
            ) {
                if (!kind.passwordOnly) {
                    EtchedTonalField(
                        value = user,
                        onValueChange = { user = it },
                        placeholder = "Username",
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(scheme.surfaceContainerHighest.copy(alpha = 0.72f))
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                ) {
                    BasicSecureTextField(
                        state = passState,
                        textObfuscationMode = TextObfuscationMode.Hidden,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                        cursorBrush = SolidColor(scheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                        decorator = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (passState.text.isEmpty()) {
                                    Text(
                                        text = "Password",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                                inner()
                            }
                        },
                    )
                }
            }
        }
        is WebPromptKind.BeforeUnload -> EtchedDialog(
            title = prompt.title.ifBlank { "Leave page?" },
            message = "Changes you made may not be saved.",
            icon = SolarIcons.INFO,
            confirmLabel = "Leave",
            dismissLabel = "Stay",
            isDestructive = true,
            onConfirm = { onComplete(WebPromptOutcome.Allow(true)) },
            onDismiss = { onComplete(WebPromptOutcome.Allow(false)) },
        )
        is WebPromptKind.RepostConfirm -> EtchedDialog(
            title = prompt.title.ifBlank { "Resend form?" },
            message = "Reloading this page may repeat your previous submission.",
            icon = SolarIcons.RELOAD,
            confirmLabel = "Resend",
            dismissLabel = "Cancel",
            onConfirm = { onComplete(WebPromptOutcome.Allow(true)) },
            onDismiss = { onComplete(WebPromptOutcome.Allow(false)) },
        )
        is WebPromptKind.Popup -> EtchedDialog(
            title = "Allow pop-up?",
            message = kind.targetUri,
            icon = SolarIcons.GLOBE,
            confirmLabel = "Allow",
            dismissLabel = "Block",
            onConfirm = { onComplete(WebPromptOutcome.Allow(true)) },
            onDismiss = { onComplete(WebPromptOutcome.Allow(false)) },
        )
    }
}

@Composable
fun AppLinkPromptSheet(
    appName: String?,
    appIcon: Bitmap?,
    hostSubtitle: String?,
    rememberHost: String?,
    isPrivate: Boolean,
    onConfirm: (remember: Boolean) -> Unit,
    onDismiss: (remember: Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var rememberChoice by remember(appName, hostSubtitle, rememberHost, isPrivate) {
        mutableStateOf(false)
    }
    val resolvedName = appName?.takeIf { it.isNotBlank() } ?: "External app"
    EtchedDialog(
        title = "Open in $resolvedName?",
        icon = SolarIcons.SHARE,
        confirmLabel = "Open",
        dismissLabel = "Stay",
        onConfirm = { onConfirm(rememberChoice) },
        onDismiss = { onDismiss(rememberChoice) },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(com.etched.browser.coreui.theme.EtchedUiTokens.SheetCardCornerRadius))
                .background(scheme.surfaceContainerHigh)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (appIcon != null) {
                Image(
                    bitmap = appIcon.asImageBitmap(),
                    contentDescription = resolvedName,
                    modifier = Modifier
                        .size(com.etched.browser.coreui.theme.EtchedUiTokens.AppIconTileSize)
                        .clip(RoundedCornerShape(com.etched.browser.coreui.theme.EtchedUiTokens.AppIconCornerRadius)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(com.etched.browser.coreui.theme.EtchedUiTokens.AppIconTileSize)
                        .clip(RoundedCornerShape(com.etched.browser.coreui.theme.EtchedUiTokens.AppIconCornerRadius))
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    SolarIcon(
                        icon = SolarIcons.SHARE,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(com.etched.browser.coreui.theme.EtchedUiTokens.ControlIconSize),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = resolvedName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!hostSubtitle.isNullOrBlank()) {
                    Text(
                        text = hostSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (!isPrivate && !rememberHost.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .etchedClickable(shape = RoundedCornerShape(14.dp)) {
                        rememberChoice = !rememberChoice
                    }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = rememberChoice,
                    onCheckedChange = { rememberChoice = it },
                )
                Text(
                    text = "Remember for this site ($rememberHost)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface,
                )
            }
        } else if (isPrivate) {
            Text(
                text = "Private tab — choice won't be saved.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}
