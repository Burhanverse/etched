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
 * [debugLogger] (debug builds only) receives every evaluation dump.
 */
class BottomBarProbeStore(
    private val debugLogger: ((String) -> Unit)? = null,
) {
    private val _reports = MutableStateFlow<Map<String, BottomBarReport>>(emptyMap())
    val reports: StateFlow<Map<String, BottomBarReport>> = _reports.asStateFlow()

    @Synchronized
    fun onReport(tabId: String, report: BottomBarReport) {
        _reports.value = _reports.value + (tabId to report)
        debugLogger?.invoke(
            "probe tab=${tabId.take(8)} reason=${report.reason} conflict=${report.conflict} " +
                "kind=${report.candidateKind} id=${report.candidateId} role=${report.role} " +
                "tag=${report.tagName} pos=${report.positionKind} w=${report.widthRatio} " +
                "h=${report.heightCssPx} gap=${report.bottomGapCssPx} opacity=${report.opacity} " +
                "interactive=${report.interactiveChildren} animating=${report.isAnimating} " +
                "iframe=${report.inIframe} qualified=${BottomConflictDecider.qualifies(report)}" +
                (report.debugLog.takeIf { it.isNotBlank() }?.let { " debug=[$it]" } ?: ""),
        )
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

/** Single named configuration for bottom-bar classification thresholds. */
object BottomBarConfig {
    /** Bottom edge within this many dp of the layout-viewport bottom. */
    const val MAX_BOTTOM_GAP_DP = 8f

    /** True bars span edge to edge. */
    const val MIN_WIDTH_RATIO = 0.90f

    /** Candidate height window in dp (CSS px ~ dp). */
    const val MIN_HEIGHT_DP = 40f
    const val MAX_HEIGHT_DP = 96f

    /** Candidate height must also fit within this share of viewport height. */
    const val MAX_HEIGHT_FRACTION = 0.15f

    const val MIN_OPACITY = 0.5f
    const val MIN_INTERACTIVE_CHILDREN = 2

    /** Weighted score required in addition to every mandatory rule. */
    const val SCORE_THRESHOLD = 80

    /** Consecutive idle confirmations of the same candidate to enter. */
    const val ENTER_CONFIRMATIONS = 2
    const val ENTER_MIN_SPAN_MS = 400L

    /** Non-navigation kinds (cookie/CTA) must persist this long first. */
    const val NONNAV_SUSTAIN_MS = 1_500L

    /** Pixel fallback (DOM unavailable only): stricter, slower. */
    const val PIXEL_CONFIRMATIONS = 3
    const val PIXEL_MIN_SPAN_MS = 900L

    /** Release: absent this long across at least this many idle evaluations. */
    const val RELEASE_ABSENT_MS = 3_000L
    const val RELEASE_CONFIRMATIONS = 2

    /** Minimum dwell in each mode (navigation/setting changes exempt). */
    const val MIN_DWELL_MS = 5_000L

    /** Identity match tolerance for recreated nodes (height dp). */
    const val IDENTITY_HEIGHT_TOLERANCE_DP = 12f
}

/**
 * Pure precision-first state machine. Default is FLOATING when unsure.
 *
 * - Enter DOCKED only after the same candidate passes in
 *   [BottomBarConfig.ENTER_CONFIRMATIONS] consecutive idle evaluations
 *   spanning ≥400ms (non-nav/pixel kinds need longer spans). Evaluations
 *   fed while the UI is busy (scroll/morph/edit) are deferred, never
 *   counted — measurement must be invariant to our own bar state.
 * - DOCKED is sticky per (tab, navigation generation): scroll, our bar
 *   hide/show, resizes, transient page hiding and node recreation do not
 *   release it. Candidate identity is tracked across recreation.
 * - Release only after ≥3s absent across ≥2 idle evaluations with no
 *   other candidate, or on generation/setting change. Minimum dwell 5s.
 * - The pixel fallback counts only while DOM is unavailable for the
 *   generation, with its own stricter confirmation.
 *
 * The clock and idle flag are injected for deterministic tests. No
 * threads or timers live here; the Shell drives evaluations from events.
 */
class BottomConflictDecider {

    private var generationKey: String? = null
    private var docked: Boolean = false
    private var domAvailable: Boolean = false
    private var confirmCount: Int = 0
    private var confirmFirstAtMs: Long = -1L
    private var confirmCandidateId: String = ""
    private var confirmKind: String = ""
    private var confirmHeightCssPx: Float = 0f
    private var absentCount: Int = 0
    private var absentFirstAtMs: Long = -1L
    private var lastSwitchAtMs: Long = -1L
    private var modeEnteredAtMs: Long = -1L
    private var lastQualified: Boolean = false
    private var lastCandidateId: String = ""
    private var lastKind: String = ""
    private var lastHeightCssPx: Float = 0f

    val isDocked: Boolean get() = docked
    val hasDomSignal: Boolean get() = domAvailable
    val pendingEnter: Boolean get() = !docked && confirmCount > 0

    fun onReport(
        report: BottomBarReport,
        nowMs: Long,
        generationKey: String,
        idle: Boolean = true,
    ): BottomConflictDecision {
        resetIfGenerationChanged(generationKey)
        domAvailable = true
        val qualified = qualifies(report) && !report.isFullscreen
        lastQualified = qualified
        lastCandidateId = report.candidateId
        lastKind = report.candidateKind
        lastHeightCssPx = report.heightCssPx
        return advance(qualified, report.candidateId, report.candidateKind, report.heightCssPx, nowMs, idle)
    }

    /** Feed the pixel fallback; ignored once a DOM report exists. */
    fun onPixelConflict(
        conflict: Boolean,
        nowMs: Long,
        generationKey: String,
        idle: Boolean = true,
    ): BottomConflictDecision {
        resetIfGenerationChanged(generationKey)
        if (domAvailable) {
            return decision("pixel_ignored_dom_available")
        }
        lastQualified = conflict
        lastCandidateId = "pixel"
        lastKind = "pixel"
        lastHeightCssPx = 0f
        return advance(conflict, "pixel", "pixel", 0f, nowMs, idle)
    }

    /** Re-evaluate the last signal (release/confirmation deadlines). */
    fun onTick(
        nowMs: Long,
        generationKey: String,
        idle: Boolean = true,
    ): BottomConflictDecision {
        resetIfGenerationChanged(generationKey)
        return advance(lastQualified, lastCandidateId, lastKind, lastHeightCssPx, nowMs, idle)
    }

    fun reset(generationKey: String? = null) {
        this.generationKey = generationKey
        docked = false
        domAvailable = false
        confirmCount = 0
        confirmFirstAtMs = -1L
        confirmCandidateId = ""
        confirmKind = ""
        confirmHeightCssPx = 0f
        absentCount = 0
        absentFirstAtMs = -1L
        lastSwitchAtMs = -1L
        modeEnteredAtMs = -1L
        lastQualified = false
        lastCandidateId = ""
        lastKind = ""
        lastHeightCssPx = 0f
    }

    private fun resetIfGenerationChanged(key: String) {
        if (generationKey != key) {
            reset(key)
        }
    }

    private fun canSwitch(nowMs: Long): Boolean =
        lastSwitchAtMs < 0L || nowMs - lastSwitchAtMs >= BottomBarConfig.MIN_DWELL_MS

    private fun sameCandidate(id: String, kind: String, heightCssPx: Float): Boolean =
        when {
            id.isNotEmpty() && confirmCandidateId.isNotEmpty() -> id == confirmCandidateId
            confirmKind.isNotEmpty() && kind == confirmKind &&
                abs(heightCssPx - confirmHeightCssPx) <= BottomBarConfig.IDENTITY_HEIGHT_TOLERANCE_DP -> true
            else -> confirmCount == 0
        }

    private fun advance(
        qualified: Boolean,
        candidateId: String,
        kind: String,
        heightCssPx: Float,
        nowMs: Long,
        idle: Boolean,
    ): BottomConflictDecision {
        if (!idle) return decision("deferred_not_idle")
        if (!docked) {
            if (!qualified) {
                confirmCount = 0
                confirmFirstAtMs = -1L
                confirmCandidateId = ""
                return decision("no_conflict")
            }
            if (!sameCandidate(candidateId, kind, heightCssPx) || confirmCount == 0) {
                confirmCount = 1
                confirmFirstAtMs = nowMs
                confirmCandidateId = candidateId
                confirmKind = kind
                confirmHeightCssPx = heightCssPx
            } else {
                confirmCount++
            }
            absentCount = 0
            absentFirstAtMs = -1L
            val required = if (kind == "pixel") BottomBarConfig.PIXEL_CONFIRMATIONS else BottomBarConfig.ENTER_CONFIRMATIONS
            val minSpan = when (kind) {
                "pixel" -> BottomBarConfig.PIXEL_MIN_SPAN_MS
                "nav" -> BottomBarConfig.ENTER_MIN_SPAN_MS
                else -> BottomBarConfig.NONNAV_SUSTAIN_MS
            }
            return if (confirmCount >= required &&
                nowMs - confirmFirstAtMs >= minSpan &&
                canSwitch(nowMs)
            ) {
                docked = true
                lastSwitchAtMs = nowMs
                modeEnteredAtMs = nowMs
                confirmCount = 0
                decision("enter_docked_confirmed")
            } else {
                decision("enter_pending")
            }
        }
        // Docked and sticky: any qualified candidate holds the dock.
        if (qualified) {
            absentCount = 0
            absentFirstAtMs = -1L
            return decision("docked_sticky")
        }
        absentCount++
        if (absentFirstAtMs < 0L) absentFirstAtMs = nowMs
        return if (absentCount >= BottomBarConfig.RELEASE_CONFIRMATIONS &&
            nowMs - absentFirstAtMs >= BottomBarConfig.RELEASE_ABSENT_MS &&
            canSwitch(nowMs)
        ) {
            docked = false
            lastSwitchAtMs = nowMs
            absentCount = 0
            absentFirstAtMs = -1L
            confirmCount = 0
            decision("leave_docked_released")
        } else {
            decision("docked_hysteresis_hold")
        }
    }

    private fun decision(reason: String): BottomConflictDecision =
        BottomConflictDecision(
            docked = docked,
            pendingEnter = pendingEnter,
            domAvailable = domAvailable,
            reason = reason,
        )

    companion object {
        // Legacy names kept for callers; values now live in BottomBarConfig.
        const val ENTER_SUSTAIN_MS = BottomBarConfig.ENTER_MIN_SPAN_MS
        const val LEAVE_SUSTAIN_MS = BottomBarConfig.RELEASE_ABSENT_MS
        const val MAX_BOTTOM_GAP_CSS_PX = BottomBarConfig.MAX_BOTTOM_GAP_DP
        const val MIN_WIDTH_RATIO = BottomBarConfig.MIN_WIDTH_RATIO
        const val MIN_HEIGHT_CSS_PX = BottomBarConfig.MIN_HEIGHT_DP
        const val MAX_HEIGHT_CSS_PX = BottomBarConfig.MAX_HEIGHT_DP

        private val NAV_ROLES = setOf("navigation", "tablist", "toolbar")

        fun isNavLike(report: BottomBarReport): Boolean =
            report.role.lowercase() in NAV_ROLES ||
                report.tagName.equals("NAV", ignoreCase = true) ||
                report.tagName.equals("FOOTER", ignoreCase = true)

        /**
         * Weighted score. Mandatory rules gate in [qualifies]; the score
         * additionally requires a high total so marginal candidates
         * (barely-wide, barely-anchored, no nav identity) stay floating.
         */
        fun score(report: BottomBarReport): Int {
            var score = 0
            if (report.widthRatio >= BottomBarConfig.MIN_WIDTH_RATIO) score += 30
            if (report.bottomGapCssPx in 0f..BottomBarConfig.MAX_BOTTOM_GAP_DP) score += 25
            if (report.heightCssPx in BottomBarConfig.MIN_HEIGHT_DP..BottomBarConfig.MAX_HEIGHT_DP) score += 10
            if (report.viewportHeightCssPx > 0f &&
                report.heightCssPx <= BottomBarConfig.MAX_HEIGHT_FRACTION * report.viewportHeightCssPx
            ) score += 5
            if (report.interactiveChildren >= BottomBarConfig.MIN_INTERACTIVE_CHILDREN) score += 25
            if (isNavLike(report)) score += 15
            if (report.opacity >= BottomBarConfig.MIN_OPACITY) score += 5
            if (report.positionKind == "fixed") score += 5
            return score
        }

        /**
         * Precision-first classification: every mandatory rule must hold,
         * then the weighted score must clear the threshold. Re-validated
         * here so thresholds live in one tested config even if a
         * page-observer build differs. Default on any doubt: false.
         */
        fun qualifies(report: BottomBarReport): Boolean {
            if (!report.conflict || report.isFullscreen || report.isAnimating || report.inIframe) return false
            if (report.viewportWidthCssPx <= 0f || report.viewportHeightCssPx <= 0f) return false
            if (report.positionKind != "fixed" && report.positionKind != "sticky") return false
            if (report.widthRatio < BottomBarConfig.MIN_WIDTH_RATIO) return false
            if (report.heightCssPx !in BottomBarConfig.MIN_HEIGHT_DP..BottomBarConfig.MAX_HEIGHT_DP) return false
            if (report.heightCssPx > BottomBarConfig.MAX_HEIGHT_FRACTION * report.viewportHeightCssPx) return false
            if (report.bottomGapCssPx !in -2f..BottomBarConfig.MAX_BOTTOM_GAP_DP) return false
            if (report.opacity < BottomBarConfig.MIN_OPACITY) return false
            val navIdentity = report.interactiveChildren >= BottomBarConfig.MIN_INTERACTIVE_CHILDREN || isNavLike(report)
            if (!navIdentity) return false
            return score(report) >= BottomBarConfig.SCORE_THRESHOLD
        }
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
        isTopToolbar: Boolean = false,
    ): Boolean = when (style) {
        BottomBarStyle.FLOATING -> false
        BottomBarStyle.DOCKED -> !isTopToolbar && !chromeHidden
        BottomBarStyle.AUTO -> autoDocked && !suppressed && !isTopToolbar && !chromeHidden
    }

    /**
     * Morph deferral: only Auto mode defers target changes while the UI is
     * busy (editor/menu/sheet/popup or pill drag in progress); explicit
     * Floating or Docked choices always apply immediately.
     */
    fun shouldApplyTarget(style: BottomBarStyle, busy: Boolean): Boolean =
        style != BottomBarStyle.AUTO || !busy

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
    const val EDGE_THRESHOLD = 45f

    /** Fraction of columns that must agree on the boundary row (full width). */
    const val MIN_EDGE_FRACTION = 0.90f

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
