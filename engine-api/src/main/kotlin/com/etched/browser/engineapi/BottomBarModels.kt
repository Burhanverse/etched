// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

/**
 * Geometry-only report from the built-in page observer about a possible
 * page-owned fixed/sticky bottom bar. Numbers only: no page text, selectors,
 * or content ever crosses this channel.
 *
 * Sizes are CSS pixels, which match dp on mobile `device-width` viewports.
 */
data class BottomBarReport(
    val url: String = "",
    /** True when a qualifying bottom bar candidate was found. */
    val conflict: Boolean = false,
    /** Candidate width as a fraction of the CSS viewport width (0..1). */
    val widthRatio: Float = 0f,
    /** Candidate height in CSS px (~dp), 0 when no candidate. */
    val heightCssPx: Float = 0f,
    /** Gap between candidate bottom edge and viewport bottom, CSS px. */
    val bottomGapCssPx: Float = Float.MAX_VALUE,
    val viewportWidthCssPx: Float = 0f,
    val viewportHeightCssPx: Float = 0f,
    /** "fixed" or "sticky" for the candidate, empty when none. */
    val positionKind: String = "",
    /** True in DOM/media fullscreen, where detection must stay silent. */
    val isFullscreen: Boolean = false,
    val reason: String = "probe",
    /** Visible interactive descendants (links/buttons/tabs), structural count only. */
    val interactiveChildren: Int = 0,
    /** Computed opacity of the candidate (0..1). */
    val opacity: Float = 1f,
    /** ARIA role or implicit role of the candidate tag, "" when none. */
    val role: String = "",
    /** Candidate tag name (structural only, e.g. "NAV"). */
    val tagName: String = "",
    /** Stable structural identity (tag path + role + geometry bucket). */
    val candidateId: String = "",
    /** "nav" for navigation-like bars, "cta" for other action bars. */
    val candidateKind: String = "",
    /** True while the candidate has running animations/transitions. */
    val isAnimating: Boolean = false,
    /** True when the candidate element is an iframe element itself. */
    val inIframe: Boolean = false,
    /** Flag-gated debug dump (only set when the observer debug flag is on). */
    val debugLog: String = "",
)
