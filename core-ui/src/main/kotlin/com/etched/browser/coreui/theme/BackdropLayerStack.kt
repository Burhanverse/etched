// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

enum class BackdropLayerKind(val defaultZOrder: Int) {
    BROWSER_PAGE(0),
    FULLSCREEN_SCREEN(100),
    BANNER(150),
    SHEET(200),
    DIALOG(300),
    POPUP(400),
    TOAST(500),
}

sealed interface BackdropLayerSource {
    data class LiveHaze(val hazeState: HazeState) : BackdropLayerSource
    data class Snapshot(
        val bitmap: Bitmap?,
        val state: GlassBlurState,
        val averageArgb: Int? = null,
    ) : BackdropLayerSource
    data object SolidFallback : BackdropLayerSource
}

data class BackdropLayerEntry(
    val id: String,
    val kind: BackdropLayerKind,
    val zOrder: Int = kind.defaultZOrder,
    val sequence: Long = 0L,
    val source: BackdropLayerSource,
    val active: Boolean = true,
)

data class ResolvedBackdrop(
    val sourceLayerId: String?,
    val sourceLayerKind: BackdropLayerKind?,
    val hazeState: HazeState? = null,
    val hasHazeSource: Boolean = false,
    val snapshot: Bitmap? = null,
    val backdropState: GlassBlurState = GlassBlurState.NONE,
    val averageArgb: Int? = null,
) {
    val isSolidFallback: Boolean
        get() = !hasHazeSource && (snapshot == null || backdropState == GlassBlurState.FAILED)

    companion object {
        val SOLID_FALLBACK = ResolvedBackdrop(
            sourceLayerId = null,
            sourceLayerKind = null,
        )
    }
}

/**
 * Pure deterministic layer resolver. Selects the single highest active layer
 * strictly beneath `(zOrder, sequence)` — never falling through past a higher
 * screen or sheet to the browser page.
 */
class BackdropLayerResolver {

    private val entries = LinkedHashMap<String, BackdropLayerEntry>()
    private var nextSeq = 0L

    fun registerOrUpdate(
        id: String,
        kind: BackdropLayerKind,
        source: BackdropLayerSource,
        active: Boolean = true,
        zOrder: Int = kind.defaultZOrder,
    ): Pair<BackdropLayerEntry, Boolean> {
        val existing = entries[id]
        val seq = existing?.sequence ?: ++nextSeq
        val next = BackdropLayerEntry(
            id = id,
            kind = kind,
            zOrder = zOrder,
            sequence = seq,
            source = source,
            active = active,
        )
        val changed = existing != next
        if (changed) {
            entries[id] = next
        }
        return next to changed
    }

    fun setActive(id: String, active: Boolean): Boolean {
        val existing = entries[id] ?: return false
        if (existing.active == active) return false
        entries[id] = existing.copy(active = active)
        return true
    }

    fun unregister(id: String): Boolean = entries.remove(id) != null

    fun resolveBelow(
        layerId: String?,
        zOrder: Int,
        sequence: Long = Long.MAX_VALUE,
    ): ResolvedBackdrop {
        var best: BackdropLayerEntry? = null
        for (entry in entries.values) {
            if (!entry.active) continue
            if (entry.id == layerId) continue
            val isBelow = entry.zOrder < zOrder ||
                (entry.zOrder == zOrder && entry.sequence < sequence)
            if (!isBelow) continue
            if (best == null ||
                entry.zOrder > best.zOrder ||
                (entry.zOrder == best.zOrder && entry.sequence > best.sequence)
            ) {
                best = entry
            }
        }
        val target = best ?: return ResolvedBackdrop.SOLID_FALLBACK
        return when (val src = target.source) {
            is BackdropLayerSource.LiveHaze -> ResolvedBackdrop(
                sourceLayerId = target.id,
                sourceLayerKind = target.kind,
                hazeState = src.hazeState,
                hasHazeSource = true,
                backdropState = GlassBlurState.READY,
            )
            is BackdropLayerSource.Snapshot -> ResolvedBackdrop(
                sourceLayerId = target.id,
                sourceLayerKind = target.kind,
                snapshot = src.bitmap,
                backdropState = src.state,
                averageArgb = src.averageArgb,
            )
            BackdropLayerSource.SolidFallback -> ResolvedBackdrop(
                sourceLayerId = target.id,
                sourceLayerKind = target.kind,
                backdropState = GlassBlurState.NONE,
            )
        }
    }

    fun entriesSnapshot(): List<BackdropLayerEntry> = entries.values.toList()
}

@Stable
class BackdropLayerStack {
    private val resolver = BackdropLayerResolver()
    private var version by mutableIntStateOf(0)

    internal fun registerInitial(
        id: String,
        kind: BackdropLayerKind,
        source: BackdropLayerSource,
        active: Boolean = true,
        zOrder: Int = kind.defaultZOrder,
    ): BackdropLayerEntry = resolver.registerOrUpdate(id, kind, source, active, zOrder).first

    fun registerOrUpdate(
        id: String,
        kind: BackdropLayerKind,
        source: BackdropLayerSource,
        active: Boolean = true,
        zOrder: Int = kind.defaultZOrder,
    ): BackdropLayerEntry {
        val (entry, changed) = resolver.registerOrUpdate(id, kind, source, active, zOrder)
        if (changed) version++
        return entry
    }

    fun unregister(id: String) {
        if (resolver.unregister(id)) version++
    }

    fun resolveBelow(
        layerId: String?,
        kind: BackdropLayerKind,
        zOrder: Int = kind.defaultZOrder,
        sequence: Long = Long.MAX_VALUE,
    ): ResolvedBackdrop {
        @Suppress("UNUSED_VARIABLE")
        val v = version
        return resolver.resolveBelow(layerId, zOrder, sequence)
    }
}

data class BackdropGlassSettings(
    val glassEnabled: Boolean = true,
    val glassIntensity: Float = 0.78f,
)

val LocalBackdropLayerStack = compositionLocalOf<BackdropLayerStack?> { null }
val LocalBackdropGlassSettings = compositionLocalOf { BackdropGlassSettings() }

@Composable
fun rememberBackdropLayer(
    id: String,
    kind: BackdropLayerKind,
    source: BackdropLayerSource,
    active: Boolean = true,
    zOrder: Int = kind.defaultZOrder,
): BackdropLayerEntry {
    val stack = LocalBackdropLayerStack.current
    val initial = remember(stack, id) {
        stack?.registerInitial(id, kind, source, active, zOrder)
            ?: BackdropLayerEntry(id = id, kind = kind, zOrder = zOrder, source = source, active = active)
    }
    SideEffect {
        stack?.registerOrUpdate(id, kind, source, active, zOrder)
    }
    DisposableEffect(stack, id) {
        onDispose { stack?.unregister(id) }
    }
    return initial
}

@Composable
fun BackdropLayerHost(
    id: String,
    kind: BackdropLayerKind,
    active: Boolean = true,
    zOrder: Int = kind.defaultZOrder,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(HazeState) -> Unit,
) {
    val layerHaze = rememberHazeState()
    rememberBackdropLayer(
        id = id,
        kind = kind,
        source = BackdropLayerSource.LiveHaze(layerHaze),
        active = active,
        zOrder = zOrder,
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .hazeSource(layerHaze),
    ) {
        content(layerHaze)
    }
}
