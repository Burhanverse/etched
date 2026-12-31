// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.overlays

import android.content.Context
import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.etched.browser.coreui.icons.SolarIcon
import com.etched.browser.coreui.icons.SolarIcons
import com.etched.browser.coreui.theme.EtchedMotion
import com.etched.browser.coreui.theme.EtchedUiTokens
import com.etched.browser.coreui.theme.GlassSurface
import com.etched.browser.coreui.theme.rememberAnimationsEnabled
import com.etched.browser.engineapi.DownloadItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class GlassToastKind {
    INFO,
    ERROR,
    ACTION,
    DOWNLOAD_STARTED,
    DOWNLOAD_COMPLETE,
    DOWNLOAD_FAILED,
}

data class GlassToastMessage(
    val id: Long,
    val message: String,
    val actionLabel: String? = null,
    val kind: GlassToastKind = GlassToastKind.INFO,
    val isError: Boolean = false,
    val leadingDownloadIcon: Boolean = false,
    val durationMs: Long = BASE_DURATION_MS,
    val onAction: (() -> Unit)? = null,
    val onDismiss: (() -> Unit)? = null,
) {
    companion object {
        const val BASE_DURATION_MS = 2_500L
        const val ACTION_DURATION_MS = 3_500L
        const val DEDUPE_WINDOW_MS = 2_000L
        const val COALESCE_WINDOW_MS = 2_000L
    }
}

/**
 * Pure single-slot controller for GlassToast: dedupes identical text within 2s,
 * drops non-error toasts in fullscreen video, and drops/clears toasts in background.
 */
class GlassToastController(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    var current by mutableStateOf<GlassToastMessage?>(null)
        private set

    var isInForeground: Boolean = true
        private set

    var isFullscreenVideo: Boolean = false
        private set

    private var nextId = 1L
    private var lastShownText: String? = null
    private var lastShownAtMs: Long = Long.MIN_VALUE

    fun setForeground(foreground: Boolean) {
        isInForeground = foreground
        if (!foreground) {
            current = null
        }
    }

    fun setFullscreenVideo(fullscreen: Boolean) {
        isFullscreenVideo = fullscreen
        if (fullscreen && current?.isError == false) {
            current = null
        }
    }

    fun show(
        message: String,
        actionLabel: String? = null,
        kind: GlassToastKind = if (actionLabel != null) GlassToastKind.ACTION else GlassToastKind.INFO,
        isError: Boolean = false,
        leadingDownloadIcon: Boolean = false,
        durationMs: Long? = null,
        onAction: (() -> Unit)? = null,
        onDismiss: (() -> Unit)? = null,
    ): GlassToastMessage? {
        val clean = message.trim()
        if (clean.isEmpty()) return null
        if (!isInForeground) return null
        if (isFullscreenVideo && !isError) return null

        val now = clockMs()
        if (current != null && lastShownText == clean && (now - lastShownAtMs) in 0 until GlassToastMessage.DEDUPE_WINDOW_MS) {
            return null
        }

        val hasAction = !actionLabel.isNullOrBlank() && onAction != null
        val duration = durationMs ?: if (hasAction) GlassToastMessage.ACTION_DURATION_MS else GlassToastMessage.BASE_DURATION_MS
        val spec = GlassToastMessage(
            id = nextId++,
            message = clean,
            actionLabel = actionLabel,
            kind = kind,
            isError = isError,
            leadingDownloadIcon = leadingDownloadIcon,
            durationMs = duration,
            onAction = onAction,
            onDismiss = onDismiss,
        )
        lastShownText = clean
        lastShownAtMs = now
        current = spec
        return spec
    }

    fun dismiss(id: Long? = null) {
        val active = current ?: return
        if (id != null && active.id != id) return
        current = null
        active.onDismiss?.invoke()
    }

    fun clearSilently() {
        current = null
    }
}

/**
 * Pure download-event formatter and completion burst coalescer.
 * Masks filenames in private tabs and suppresses non-foreground events.
 */
class DownloadToastCoalescer(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private var lastCompletionMs: Long = Long.MIN_VALUE
    private var burstCount: Int = 0

    data class ToastPayload(
        val message: String,
        val actionLabel: String,
        val kind: GlassToastKind,
        val isError: Boolean = false,
        val openSingleItem: DownloadItem? = null,
        val retryItemId: String? = null,
    )

    fun onStarted(item: DownloadItem): ToastPayload {
        val text = if (item.isPrivate || item.filename.isBlank()) {
            "Download started"
        } else {
            "Downloading ${ellipsizeMiddle(item.filename, 26)}"
        }
        return ToastPayload(
            message = text,
            actionLabel = "View",
            kind = GlassToastKind.DOWNLOAD_STARTED,
        )
    }

    fun onCompleted(item: DownloadItem, activeCompletionToast: Boolean): ToastPayload {
        val now = clockMs()
        val withinBurst = activeCompletionToast ||
            (now - lastCompletionMs) in 0..GlassToastMessage.COALESCE_WINDOW_MS
        burstCount = if (withinBurst) burstCount + 1 else 1
        lastCompletionMs = now
        return if (burstCount <= 1) {
            ToastPayload(
                message = "Download complete",
                actionLabel = "Open",
                kind = GlassToastKind.DOWNLOAD_COMPLETE,
                openSingleItem = item,
            )
        } else {
            ToastPayload(
                message = "$burstCount downloads complete",
                actionLabel = "View",
                kind = GlassToastKind.DOWNLOAD_COMPLETE,
            )
        }
    }

    fun onFailed(item: DownloadItem): ToastPayload =
        ToastPayload(
            message = "Download failed",
            actionLabel = "Retry",
            kind = GlassToastKind.DOWNLOAD_FAILED,
            isError = true,
            retryItemId = item.id,
        )

    fun resetBurst() {
        burstCount = 0
        lastCompletionMs = Long.MIN_VALUE
    }

    companion object {
        fun ellipsizeMiddle(name: String, maxChars: Int): String {
            val clean = name.trim()
            if (clean.length <= maxChars || maxChars < 8) return clean
            val keep = (maxChars - 1) / 2
            return clean.take(keep) + "…" + clean.takeLast(maxChars - 1 - keep)
        }
    }
}

@Composable
fun GlassToastHost(
    toast: GlassToastMessage?,
    bottomGap: Dp,
    onDismiss: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val animationsEnabled = rememberAnimationsEnabled()
    val context = LocalContext.current
    var isTouched by remember(toast?.id) { mutableStateOf(false) }
    val touchedState by rememberUpdatedState(isTouched)

    LaunchedEffect(toast?.id) {
        val current = toast ?: return@LaunchedEffect
        var remaining = accessibilityAdjustedDurationMs(
            context = context,
            baseMs = current.durationMs,
            hasAction = !current.actionLabel.isNullOrBlank() && current.onAction != null,
        )
        while (remaining > 0L) {
            if (!touchedState) {
                val step = minOf(100L, remaining)
                delay(step)
                remaining -= step
            } else {
                delay(80L)
            }
        }
        onDismiss(current.id)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .displayCutoutPadding()
            .padding(
                start = EtchedUiTokens.ScreenMargin,
                end = EtchedUiTokens.ScreenMargin,
                bottom = bottomGap,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedContent(
            targetState = toast,
            transitionSpec = {
                if (!animationsEnabled) {
                    fadeIn(tween(EtchedMotion.DISMISS_EASE_MS)) togetherWith fadeOut(tween(EtchedMotion.DISMISS_EASE_MS))
                } else {
                    (fadeIn(tween(EtchedMotion.DISMISS_EASE_MS)) + slideInVertically(tween(EtchedMotion.DISMISS_EASE_MS)) { it / 3 }) togetherWith
                        (fadeOut(tween(EtchedMotion.DISMISS_EASE_MS)) + slideOutVertically(tween(EtchedMotion.DISMISS_EASE_MS)) { it / 3 })
                }
            },
            label = "glassToast",
        ) { active ->
            if (active != null) {
                GlassToast(
                    spec = active,
                    onTouchChanged = { isTouched = it },
                    onDismiss = { onDismiss(active.id) },
                )
            }
        }
    }
}

@Composable
fun GlassToast(
    spec: GlassToastMessage,
    onTouchChanged: (Boolean) -> Unit = {},
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val backdrop = resolveOverlayBackdrop("toast_${spec.id}", com.etched.browser.coreui.theme.BackdropLayerKind.TOAST)
    val animationsEnabled = rememberAnimationsEnabled()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 88.dp.toPx() }
    val dragOffsetX = remember(spec.id) { Animatable(0f) }
    val coroutineScope = rememberCoroutineScope()
    val windowInfo = com.etched.browser.coreui.theme.LocalEtchedWindowInfo.current
    val maxWidthDp = com.etched.browser.browser.EtchedAdaptiveLayout.toastMaxWidthDp(windowInfo.widthDp).dp
    val hasAction = !spec.actionLabel.isNullOrBlank() && spec.onAction != null

    // Pad slightly around GlassSurface so elevated soft shadow is never clipped.
    Box(
        modifier = modifier
            .padding(top = 6.dp, bottom = 10.dp)
            .graphicsLayer {
                val x = dragOffsetX.value
                translationX = x
                alpha = (1f - abs(x) / (dismissThresholdPx * 1.4f)).coerceIn(0.25f, 1f)
            },
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            hazeState = backdrop.hazeState,
            hasHazeSource = backdrop.hasHazeSource,
            backdropSnapshot = backdrop.snapshot,
            backdropState = backdrop.backdropState,
            isCroppedBackdrop = false,
            glassEnabled = backdrop.glassEnabled,
            glassIntensity = backdrop.glassIntensity,
            shape = CircleShape,
            elevated = true,
            modifier = Modifier
                .widthIn(max = maxWidthDp)
                .heightIn(min = EtchedUiTokens.ControlHeight)
                .semantics {
                    liveRegion = if (spec.isError) LiveRegionMode.Assertive else LiveRegionMode.Polite
                }
                .pointerInput(spec.id) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            when (event.type) {
                                PointerEventType.Press -> onTouchChanged(true)
                                PointerEventType.Release, PointerEventType.Exit -> onTouchChanged(false)
                            }
                        }
                    }
                }
                .pointerInput(spec.id) {
                    detectHorizontalDragGestures(
                        onDragStart = { onTouchChanged(true) },
                        onDragCancel = {
                            onTouchChanged(false)
                            coroutineScope.launch {
                                if (animationsEnabled) dragOffsetX.animateTo(0f) else dragOffsetX.snapTo(0f)
                            }
                        },
                        onDragEnd = {
                            onTouchChanged(false)
                            if (abs(dragOffsetX.value) >= dismissThresholdPx) {
                                onDismiss()
                            } else {
                                coroutineScope.launch {
                                    if (animationsEnabled) dragOffsetX.animateTo(0f) else dragOffsetX.snapTo(0f)
                                }
                            }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            coroutineScope.launch {
                                dragOffsetX.snapTo(dragOffsetX.value + dragAmount)
                            }
                        },
                    )
                },
        ) {
            Row(
                modifier = Modifier.padding(
                    start = 20.dp,
                    end = if (hasAction) 8.dp else 20.dp,
                    top = 6.dp,
                    bottom = 6.dp,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (spec.leadingDownloadIcon) {
                    SolarIcon(
                        icon = SolarIcons.DOWNLOAD,
                        contentDescription = null,
                        tint = if (spec.isError) scheme.error else scheme.primary,
                        modifier = Modifier.size(EtchedUiTokens.ControlIconSize),
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = spec.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (spec.isError) scheme.error else scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (hasAction) {
                    Spacer(Modifier.width(EtchedUiTokens.ControlGap))
                    com.etched.browser.coreui.components.EtchedActionPill(
                        label = spec.actionLabel.orEmpty(),
                        tier = com.etched.browser.coreui.theme.ControlTier.SMALL,
                        style = if (spec.isError) {
                            com.etched.browser.coreui.components.EtchedPillStyle.DESTRUCTIVE
                        } else {
                            com.etched.browser.coreui.components.EtchedPillStyle.TONAL
                        },
                        onClick = {
                            spec.onAction.invoke()
                            onDismiss()
                        },
                    )
                }
            }
        }
    }
}

private fun accessibilityAdjustedDurationMs(
    context: Context,
    baseMs: Long,
    hasAction: Boolean,
): Long {
    val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return baseMs
    if (!am.isEnabled) return baseMs
    if (Build.VERSION.SDK_INT >= 29) {
        val flags = AccessibilityManager.FLAG_CONTENT_TEXT or
            if (hasAction) AccessibilityManager.FLAG_CONTENT_CONTROLS else 0
        val recommended = am.getRecommendedTimeoutMillis(baseMs.toInt(), flags).toLong()
        return maxOf(baseMs, recommended)
    }
    return if (am.isTouchExplorationEnabled) maxOf(baseMs, 6_000L) else baseMs
}
