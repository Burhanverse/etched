// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.BottomBarReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/** User setting for the bottom bar presentation (Appearance). */
enum class BottomBarStyle(val label: String) {
    AUTO("Auto"),
    FLOATING("Floating"),
    DOCKED("Docked"),
}

/**
 * Latest geometry-only bottom-bar report per tab. In-memory only: nothing
 * is persisted (private tabs included) and closed tabs are dropped.
 */
class BottomBarProbeStore {
    private val _reports = MutableStateFlow<Map<String, BottomBarReport>>(emptyMap())
    val reports: StateFlow<Map<String, BottomBarReport>> = _reports.asStateFlow()

    @Synchronized
    fun onReport(tabId: String, report: BottomBarReport) {
        _reports.value = _reports.value + (tabId to report)
    }

    @Synchronized
    fun onTabClosed(tabId: String) {
        if (tabId in _reports.value) {
            _reports.value = _reports.value - tabId
        }
    }
}

/** Outcome of one decider evaluation. */
data class BottomConflictDecision(
    /** True when the conflict is confirmed and the bar should dock (Auto mode). */
    val docked: Boolean,
    /** True while a qualified conflict still needs its confirmation window. */
    val pendingEnter: Boolean,
    /** True once any DOM report arrived for the current generation. */
    val domAvailable: Boolean,
    val reason: String,
)

/**
 * Pure hysteresis state machine combining the DOM geometry signal with the
 * pixel fallback. No single report flips the bar:
 *
 * - Enter DOCKED only after a qualified conflict has been sustained for
 *   [ENTER_SUSTAIN_MS] (~300 ms).
 * - Leave only after the conflict has been continuously absent for
 *   [LEAVE_SUSTAIN_MS] (~1.2 s), or on a navigation-generation change.
 * - Once docked, brief absences (scroll, animation) never flap the bar.
 * - The pixel signal only counts while the DOM signal is unavailable for
 *   the current generation.
 *
 * Identity is the caller-supplied generation key (tab + navigation
 * generation); switching key resets all timers and stickiness. The clock
 * is injected so unit tests are deterministic.
 */
class BottomConflictDecider {

    private var generationKey: String? = null
    private var docked: Boolean = false
    private var domAvailable: Boolean = false
    private var firstQualifiedAtMs: Long = -1L
    private var firstAbsentAtMs: Long = -1L
    private var signalQualified: Boolean = false
    private var pixelConflict: Boolean = false

    val isDocked: Boolean get() = docked
    val hasDomSignal: Boolean get() = domAvailable
    val pendingEnter: Boolean get() = firstQualifiedAtMs >= 0L && !docked

    fun onReport(report: BottomBarReport, nowMs: Long, generationKey: String): BottomConflictDecision {
        resetIfGenerationChanged(generationKey)
        domAvailable = true
        signalQualified = qualifies(report) && !report.isFullscreen
        return advance(signalQualified, nowMs, "dom_${report.reason}")
    }

    /** Feed the pixel fallback; ignored once a DOM report exists. */
    fun onPixelConflict(conflict: Boolean, nowMs: Long, generationKey: String): BottomConflictDecision {
        resetIfGenerationChanged(generationKey)
        if (domAvailable) {
            return decision("pixel_ignored_dom_available")
        }
        pixelConflict = conflict
        signalQualified = conflict
        return advance(conflict, nowMs, "pixel_fallback")
    }

    /** Re-evaluate timers without a new signal (confirmation/leave deadlines). */
    fun onTick(nowMs: Long, generationKey: String): BottomConflictDecision {
        resetIfGenerationChanged(generationKey)
        return advance(signalQualified, nowMs, "tick")
    }

    fun reset(generationKey: String? = null) {
        this.generationKey = generationKey
        docked = false
        domAvailable = false
        firstQualifiedAtMs = -1L
        firstAbsentAtMs = -1L
        signalQualified = false
        pixelConflict = false
    }

    private fun resetIfGenerationChanged(key: String) {
        if (generationKey != key) {
            val keepKey = key
            reset(keepKey)
        }
    }

    private fun advance(qualified: Boolean, nowMs: Long, @Suppress("UNUSED_PARAMETER") reason: String): BottomConflictDecision {
        if (qualified) {
            if (firstQualifiedAtMs < 0L) firstQualifiedAtMs = nowMs
            firstAbsentAtMs = -1L
            if (!docked && nowMs - firstQualifiedAtMs >= ENTER_SUSTAIN_MS) {
                docked = true
                return decision("enter_docked_sustained")
            }
            return decision(if (docked) "docked_confirmed" else "enter_pending")
        }
        // Absent.
        firstQualifiedAtMs = -1L
        if (docked) {
            if (firstAbsentAtMs < 0L) firstAbsentAtMs = nowMs
            if (nowMs - firstAbsentAtMs >= LEAVE_SUSTAIN_MS) {
                docked = false
                firstAbsentAtMs = -1L
                return decision("leave_docked_absent")
            }
            return decision("docked_hysteresis_hold")
        }
        firstAbsentAtMs = -1L
        return decision("no_conflict")
    }

    private fun decision(reason: String): BottomConflictDecision =
        BottomConflictDecision(
            docked = docked,
            pendingEnter = pendingEnter,
            domAvailable = domAvailable,
            reason = reason,
        )

    companion object {
        const val ENTER_SUSTAIN_MS = 300L
        const val LEAVE_SUSTAIN_MS = 1_200L

        /** Bottom edge within ~24dp of the viewport bottom. */
        const val MAX_BOTTOM_GAP_CSS_PX = 24f

        /** Candidate width at least ~60% of the viewport. */
        const val MIN_WIDTH_RATIO = 0.60f

        /** Candidate height between ~40dp and ~120dp (CSS px ~ dp). */
        const val MIN_HEIGHT_CSS_PX = 40f
        const val MAX_HEIGHT_CSS_PX = 120f

        /**
         * Re-validates reported geometry on the Kotlin side so thresholds
         * live in one tested place even if a page-observer build differs.
         */
        fun qualifies(report: BottomBarReport): Boolean =
            report.conflict &&
                report.viewportWidthCssPx > 0f &&
                report.widthRatio >= MIN_WIDTH_RATIO &&
                report.heightCssPx in MIN_HEIGHT_CSS_PX..MAX_HEIGHT_CSS_PX &&
                report.bottomGapCssPx in 0f..MAX_BOTTOM_GAP_CSS_PX &&
                (report.positionKind == "fixed" || report.positionKind == "sticky")
    }
}

/**
 * Resolves the effective docked target from the user style, the Auto
 * decision, and Shell-side suppression. Suppression covers states that
 * must never trigger docking in Auto mode: start/internal pages, top
 * toolbar, fullscreen/PiP chrome, and an open keyboard. A forced Docked
 * style still applies on ordinary pages (including the start page) but
 * never while the chrome itself is hidden.
 */
object DockedBarRules {
    fun resolveTarget(
        style: BottomBarStyle,
        autoDocked: Boolean,
        suppressed: Boolean,
        chromeHidden: Boolean,
    ): Boolean = when (style) {
        BottomBarStyle.FLOATING -> false
        BottomBarStyle.DOCKED -> !chromeHidden
        BottomBarStyle.AUTO -> autoDocked && !suppressed && !chromeHidden
    }

    /**
     * Morph deferral: a target change is only applied while the UI is
     * idle (no editor/menu/sheet/popup and no pill drag in progress).
     */
    fun shouldApplyTarget(busy: Boolean): Boolean = !busy
}

/**
 * Pixel fallback for pages where the DOM signal is unavailable (canvas,
 * odd pages, observer channel dead): looks for a strong horizontal
 * boundary across most of the width in the upper third of the pill-zone
 * strip — the top edge of a page-owned bar sitting inside the strip.
 * Pure function over packed ARGB pixels so it is unit-testable without a
 * Bitmap; callers pass a previously captured backdrop strip.
 */
object BottomBarPixelSignal {

    /** Mean per-column luminance+chroma jump that counts as a boundary. */
    const val EDGE_THRESHOLD = 30f

    /** Fraction of columns that must agree on the boundary row. */
    const val MIN_EDGE_FRACTION = 0.60f

    fun evaluate(width: Int, height: Int, pixels: IntArray): Boolean {
        if (width < 8 || height < 12 || pixels.size < width * height) return false
        val scanEnd = (height / 3).coerceAtLeast(3)
        var y = 2
        while (y < scanEnd) {
            var edgeColumns = 0
            var x = 0
            while (x < width) {
                val above = pixels[y * width + x]
                val below = pixels[(y - 1) * width + x]
                if (discontinuity(above, below) >= EDGE_THRESHOLD) edgeColumns++
                x++
            }
            if (edgeColumns.toFloat() / width.toFloat() >= MIN_EDGE_FRACTION) {
                return true
            }
            y++
        }
        return false
    }

    private fun discontinuity(aArgb: Int, bArgb: Int): Float {
        val dr = abs(((aArgb shr 16) and 0xFF) - ((bArgb shr 16) and 0xFF)).toFloat()
        val dg = abs(((aArgb shr 8) and 0xFF) - ((bArgb shr 8) and 0xFF)).toFloat()
        val db = abs((aArgb and 0xFF) - (bArgb and 0xFF)).toFloat()
        // Luminance-weighted jump plus chroma spread change.
        val lumA = 0.299f * ((aArgb shr 16) and 0xFF) + 0.587f * ((aArgb shr 8) and 0xFF) + 0.114f * (aArgb and 0xFF)
        val lumB = 0.299f * ((bArgb shr 16) and 0xFF) + 0.587f * ((bArgb shr 8) and 0xFF) + 0.114f * (bArgb and 0xFF)
        return abs(lumA - lumB) + 0.25f * (dr + dg + db) / 3f
    }
}
