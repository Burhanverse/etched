// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.DomThemeReport
import com.etched.browser.engineapi.SeedCandidate
import com.etched.browser.engineapi.StatusBarColorDecision
import com.etched.browser.engineapi.StatusBarColorRules
import com.etched.browser.engineapi.TabThemeSource
import com.etched.browser.engineapi.ThemeSeedScorer
import com.etched.browser.engineapi.UrlParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

data class ResolvedTabTheme(
    val tabId: String,
    val statusBarColor: Int?,
    val useDarkStatusIcons: Boolean?,
    val statusBarSource: String,
    val accentSeed: Int?,
    val accentSource: String,
    val confidence: Float,
    val reason: String,
    /** Accent-seed confidence (identity/chrome high, favicon low). */
    val accentConfidence: Float = 0f,
)

/**
 * Unified per-tab source of truth for both "Status bar follows page color"
 * and "Match active tab colors". Shares one extraction pipeline and host cache
 * while allowing either toggle to turn on/off instantaneously without reload.
 */
class ThemeColorResolver(
    private val hostCache: HostThemeColorCache,
    private val debugLogger: ((String) -> Unit)? = null,
) {
    private data class TabSignalState(
        val tabId: String,
        var url: String = "about:blank",
        var host: String = "",
        var isPrivate: Boolean = false,
        var isLoading: Boolean = false,
        var metaThemeColor: Int? = null,
        var metaHasTag: Boolean = false,
        var manifestThemeColor: Int? = null,
        var domHeaderBg: Int? = null,
        var domRootBg: Int? = null,
        var domChromaticHeader: Int? = null,
        var renderedTopStrip: Int? = null,
        var renderedTopStripStableCount: Int = 0,
        var lastRawStripSample: Int? = null,
        var faviconCandidates: List<SeedCandidate> = emptyList(),
        var hostCachedStatusBar: Int? = null,
        var hostCachedAccent: Int? = null,
        var activeAccentSeed: Int? = null,
        var activeAccentSource: TabThemeSource? = null,
        /** Last prefers-color-scheme reported by the page observer. */
        var lastPrefersDark: Boolean? = null,
        /** Bumped on host-changing navigation; accent stickiness is scoped to it. */
        var navigationGeneration: Long = 0L,
    )

    private val tabs = ConcurrentHashMap<String, TabSignalState>()
    private val _resolved = MutableStateFlow<Map<String, ResolvedTabTheme>>(emptyMap())
    val resolved: StateFlow<Map<String, ResolvedTabTheme>> = _resolved.asStateFlow()

    @Volatile
    private var statusBarEnabled: Boolean = true

    @Volatile
    private var matchTabColorsEnabled: Boolean = true

    @Synchronized
    fun setFeatureToggles(statusBarFollowsPage: Boolean, matchActiveTabColors: Boolean) {
        if (this.statusBarEnabled == statusBarFollowsPage &&
            this.matchTabColorsEnabled == matchActiveTabColors
        ) {
            return
        }
        this.statusBarEnabled = statusBarFollowsPage
        this.matchTabColorsEnabled = matchActiveTabColors
        recomputeAllLocked("toggle_changed")
    }

    @Synchronized
    fun ensureTabTracked(tabId: String, url: String, isPrivate: Boolean) {
        val state = tabs[tabId]
        if (state == null) {
            val created = TabSignalState(tabId = tabId, url = url, isPrivate = isPrivate)
            applyUrlAndHostCacheLocked(created, url, resetPageSignals = true)
            tabs[tabId] = created
            publishTabLocked(created, "tab_tracked")
        }
    }

    @Synchronized
    fun onNavigationStarted(tabId: String, url: String, isPrivate: Boolean) {
        val state = tabs.getOrPut(tabId) { TabSignalState(tabId, url, isPrivate = isPrivate) }
        state.isPrivate = isPrivate
        state.isLoading = !isSpecialOrInternalPage(url)
        val sameHost = normalizeHost(url) == state.host && !isSpecialOrInternalPage(url)
        applyUrlAndHostCacheLocked(state, url, resetPageSignals = !sameHost || isSpecialOrInternalPage(url))
        if (sameHost) {
            // Reset transient strip probes on same-host nav while keeping meta/manifest fallback until refreshed
            state.renderedTopStripStableCount = 0
            state.lastRawStripSample = null
        }
        publishTabLocked(state, "nav_start")
    }

    @Synchronized
    fun onNavigationCommitted(tabId: String, url: String, isPrivate: Boolean) {
        val state = tabs.getOrPut(tabId) { TabSignalState(tabId, url, isPrivate = isPrivate) }
        state.isPrivate = isPrivate
        val nextHost = normalizeHost(url)
        val hostChanged = nextHost != state.host || isSpecialOrInternalPage(url) != isSpecialOrInternalPage(state.url)
        applyUrlAndHostCacheLocked(state, url, resetPageSignals = hostChanged)
        if (!hostChanged) {
            // SPA route change on same host: force fresh strip verification without losing meta until probed
            state.renderedTopStripStableCount = 0
            state.lastRawStripSample = null
        }
        publishTabLocked(state, "nav_commit")
    }

    @Synchronized
    fun onFirstContentfulPaint(tabId: String, url: String, isPrivate: Boolean) {
        val state = tabs.getOrPut(tabId) { TabSignalState(tabId, url, isPrivate = isPrivate) }
        state.isPrivate = isPrivate
        if (state.url != url && url.isNotBlank()) {
            val hostChanged = normalizeHost(url) != state.host
            applyUrlAndHostCacheLocked(state, url, resetPageSignals = hostChanged)
        }
        publishTabLocked(state, "fcp")
    }

    @Synchronized
    fun onLoadFinished(tabId: String, url: String, success: Boolean, isPrivate: Boolean) {
        val state = tabs.getOrPut(tabId) { TabSignalState(tabId, url, isPrivate = isPrivate) }
        state.isPrivate = isPrivate
        state.isLoading = false
        if (url.isNotBlank() && state.url != url) {
            val hostChanged = normalizeHost(url) != state.host
            applyUrlAndHostCacheLocked(state, url, resetPageSignals = hostChanged)
        }
        val out = publishTabLocked(state, if (success) "load_finished" else "load_stopped")
        persistStableHostColorsLocked(state, out)
    }

    @Synchronized
    fun onDomThemeExtracted(tabId: String, isPrivate: Boolean, report: DomThemeReport) {
        val state = tabs.getOrPut(tabId) { TabSignalState(tabId, report.url, isPrivate = isPrivate) }
        state.isPrivate = isPrivate
        if (report.url.isNotBlank() && normalizeHost(report.url) != state.host) {
            applyUrlAndHostCacheLocked(state, report.url, resetPageSignals = true)
        } else if (report.url.isNotBlank()) {
            state.url = report.url
        }
        // Explicit meta removal invalidates a meta-sourced sticky seed (the
        // source is gone, not merely silent this cycle).
        if (!report.hasMetaThemeTag && state.metaHasTag &&
            state.activeAccentSource == TabThemeSource.META
        ) {
            state.activeAccentSeed = null
            state.activeAccentSource = null
        }
        state.metaHasTag = report.hasMetaThemeTag
        state.metaThemeColor = if (report.hasMetaThemeTag) report.metaThemeColor else null
        state.domHeaderBg = report.headerBgColor
        state.domRootBg = report.rootBgColor
        state.domChromaticHeader = report.chromaticHeaderColor
        // Color-scheme flip (OS dark-mode change or site theme toggle seen
        // by the observer): drop the sticky seed and stale strip once so
        // the accent re-resolves under the new scheme, then sticks again.
        if (state.lastPrefersDark != null && state.lastPrefersDark != report.prefersDark) {
            state.activeAccentSeed = null
            state.activeAccentSource = null
            state.renderedTopStrip = null
            state.renderedTopStripStableCount = 0
            state.lastRawStripSample = null
        }
        state.lastPrefersDark = report.prefersDark
        val out = publishTabLocked(state, "dom_${report.reason}")
        if (!state.isLoading) {
            persistStableHostColorsLocked(state, out)
        }
    }

    @Synchronized
    fun onManifestThemeColor(tabId: String, isPrivate: Boolean, argb: Int) {
        val state = tabs.getOrPut(tabId) { TabSignalState(tabId, isPrivate = isPrivate) }
        state.isPrivate = isPrivate
        state.manifestThemeColor = argb
        val out = publishTabLocked(state, "manifest")
        if (!state.isLoading) {
            persistStableHostColorsLocked(state, out)
        }
    }

    @Synchronized
    fun onRenderedTopStripSampled(tabId: String, url: String, isPrivate: Boolean, argbOrNull: Int?) {
        val state = tabs.getOrPut(tabId) { TabSignalState(tabId, url, isPrivate = isPrivate) }
        state.isPrivate = isPrivate
        if (url.isNotBlank() && normalizeHost(url) != state.host) {
            applyUrlAndHostCacheLocked(state, url, resetPageSignals = true)
        }
        if (argbOrNull == null) {
            // Non-uniform header (gradient/image): clear stale rendered strip so fallback triggers cleanly.
            state.renderedTopStrip = null
            state.renderedTopStripStableCount = 0
            state.lastRawStripSample = null
        } else {
            if (state.lastRawStripSample == argbOrNull) {
                state.renderedTopStripStableCount = (state.renderedTopStripStableCount + 1).coerceAtMost(4)
            } else {
                state.lastRawStripSample = argbOrNull
                state.renderedTopStripStableCount = 1
            }
            if (!StatusBarColorDecision.isTransientFlashColor(argbOrNull) ||
                state.renderedTopStripStableCount >= 2 ||
                !state.isLoading
            ) {
                state.renderedTopStrip = argbOrNull
            }
        }
        val out = publishTabLocked(state, "top_strip")
        if (!state.isLoading) {
            persistStableHostColorsLocked(state, out)
        }
    }

    @Synchronized
    fun onFaviconCandidates(tabId: String, isPrivate: Boolean, candidates: List<SeedCandidate>) {
        val state = tabs.getOrPut(tabId) { TabSignalState(tabId, isPrivate = isPrivate) }
        state.isPrivate = isPrivate
        state.faviconCandidates = candidates
        val out = publishTabLocked(state, "favicon")
        if (!state.isLoading) {
            persistStableHostColorsLocked(state, out)
        }
    }

    @Synchronized
    fun onTabClosed(tabId: String) {
        tabs.remove(tabId)
        _resolved.value = _resolved.value - tabId
    }

    @Synchronized
    fun clearPersistedHostCache() {
        hostCache.clear()
        for (state in tabs.values) {
            state.hostCachedStatusBar = null
            state.hostCachedAccent = null
        }
        recomputeAllLocked("clear_site_data")
    }

    fun snapshotForTab(tabId: String): ResolvedTabTheme? = _resolved.value[tabId]

    private fun recomputeAllLocked(trigger: String) {
        for (state in tabs.values) {
            publishTabLocked(state, trigger)
        }
    }

    private fun applyUrlAndHostCacheLocked(
        state: TabSignalState,
        newUrl: String,
        resetPageSignals: Boolean,
    ) {
        state.url = newUrl
        val host = normalizeHost(newUrl)
        state.host = host
        val special = isSpecialOrInternalPage(newUrl)
        if (resetPageSignals) {
            state.navigationGeneration++
            state.metaThemeColor = null
            state.metaHasTag = false
            state.manifestThemeColor = null
            state.domHeaderBg = null
            state.domRootBg = null
            state.domChromaticHeader = null
            state.renderedTopStrip = null
            state.renderedTopStripStableCount = 0
            state.lastRawStripSample = null
            state.faviconCandidates = emptyList()
            state.activeAccentSeed = null
            state.activeAccentSource = null
            state.lastPrefersDark = null
            state.hostCachedStatusBar = null
            state.hostCachedAccent = null
        }
        if (!special && !state.isPrivate && host.isNotEmpty()) {
            val cached = hostCache.get(host)
            state.hostCachedStatusBar = cached?.statusBarColor
            state.hostCachedAccent = cached?.accentSeed
        } else {
            state.hostCachedStatusBar = null
            state.hostCachedAccent = null
        }
    }

    private fun publishTabLocked(state: TabSignalState, trigger: String): ResolvedTabTheme {
        val special = isSpecialOrInternalPage(state.url)

        val statusOut = if (!statusBarEnabled) {
            StatusBarColorDecision.Output(null, "DISABLED", 1f, "status bar toggle off")
        } else {
            StatusBarColorDecision.resolve(
                StatusBarColorDecision.Inputs(
                    metaThemeColor = state.metaThemeColor,
                    manifestThemeColor = state.manifestThemeColor,
                    renderedTopStrip = state.renderedTopStrip,
                    renderedTopStripStableCount = state.renderedTopStripStableCount,
                    domHeaderBg = state.domHeaderBg,
                    domRootBg = state.domRootBg,
                    hostCachedColor = state.hostCachedStatusBar,
                    isLoading = state.isLoading,
                    isInternalOrSpecialPage = special,
                ),
            )
        }

        val (resolvedAccent, accentSource, accentConfidence) = resolveAccentSeedLocked(state, special)
        val statusArgb = statusOut.colorArgb
        val darkIcons = statusArgb?.let { StatusBarColorRules.useDarkIcons(it) }

        val resolved = ResolvedTabTheme(
            tabId = state.tabId,
            statusBarColor = statusArgb,
            useDarkStatusIcons = darkIcons,
            statusBarSource = statusOut.sourceLabel,
            accentSeed = resolvedAccent,
            accentSource = accentSource,
            confidence = statusOut.confidence,
            reason = "$trigger: ${statusOut.reason}",
            accentConfidence = accentConfidence,
        )

        val prev = _resolved.value[state.tabId]
        if (prev != resolved) {
            _resolved.value = _resolved.value + (state.tabId to resolved)
            debugLogger?.invoke(
                "tab=${state.tabId.take(8)} host=${state.host.ifEmpty { "-" }} private=${state.isPrivate} " +
                    "trigger=$trigger status=${statusArgb?.let { Integer.toHexString(it) } ?: "default"}(${statusOut.sourceLabel}) " +
                    "accent=${resolvedAccent?.let { Integer.toHexString(it) } ?: "default"}($accentSource) " +
                    "conf=${statusOut.confidence} reason=${statusOut.reason}",
            )
        }
        return resolved
    }

    /**
     * Accept [argb] as the sticky seed when its trust level wins or ties
     * with hysteresis; a lower-trust source never replaces the current
     * seed. Returns the effective (possibly unchanged) seed/source.
     */
    private fun acceptSeedLocked(
        state: TabSignalState,
        argb: Int,
        source: TabThemeSource,
    ): Pair<Int, TabThemeSource> {
        val normalized = ThemeSeedScorer.normalizeSeedArgb(argb)
        val current = state.activeAccentSeed
        val currentSrc = state.activeAccentSource
        // Higher trust always corrects (including neutral tints, which
        // may not pass the brand-like gate in shouldSwitchSeed); equal
        // trust switches only past the hysteresis distance; lower never.
        val shouldAccept = when {
            current == null || currentSrc == null -> true
            ThemeSeedScorer.trustLevel(source) > ThemeSeedScorer.trustLevel(currentSrc) -> true
            ThemeSeedScorer.trustLevel(source) == ThemeSeedScorer.trustLevel(currentSrc) -> {
                val dist = com.etched.browser.engineapi.ColorPerception.hctDistance(current, normalized)
                dist >= if (state.isLoading) ThemeSeedScorer.HYSTERESIS_DISTANCE else 4.0
            }
            else -> false
        }
        if (shouldAccept) {
            state.activeAccentSeed = normalized
            state.activeAccentSource = source
        }
        return (state.activeAccentSeed ?: normalized) to (state.activeAccentSource ?: source)
    }

    private fun debugCandidateDump(
        state: TabSignalState,
        considered: List<SeedCandidate>,
        decision: String,
    ) {
        val logger = debugLogger ?: return
        val lines = considered.joinToString(" | ") { c ->
            val hct = com.etched.browser.engineapi.ColorPerception.toHct(c.argb)
            val score = ThemeSeedScorer.scoreCandidate(c)
            "${c.source} #${Integer.toHexString(c.argb).takeLast(6)} " +
                "chroma=${hct.chroma.toInt()} tone=${hct.tone.toInt()} " +
                "weight=${"%.2f".format(c.weight)} score=${if (score.isInfinite()) "inf" else "%.1f".format(score)}"
        }
        logger(
            "accent tab=${state.tabId.take(8)} host=${state.host.ifEmpty { "-" }} " +
                "decision=$decision candidates=[$lines] " +
                "chromaticHeader=${state.domChromaticHeader?.let { Integer.toHexString(it) } ?: "-"}",
        )
    }

    /**
     * Trust-ordered seed selection: identity (meta/manifest) > chrome
     * (majority header, stable top strip, root bg) > favicon. A valid
     * higher level always wins, and a neutral higher level tints from
     * its own hue instead of promoting saturated content colors. The
     * viewport-top chromatic probe is deliberately not a candidate:
     * when scrolled it samples content (badges, graphs), not chrome.
     */
    private fun resolveAccentSeedLocked(
        state: TabSignalState,
        special: Boolean,
    ): Triple<Int?, String, Float> {
        if (!matchTabColorsEnabled) return Triple(null, "DISABLED", 0f)
        if (special) return Triple(null, "DEFAULT_INTERNAL", 0f)

        val identity = ArrayList<SeedCandidate>(2)
        state.metaThemeColor?.let { identity += SeedCandidate(it, TabThemeSource.META, weight = 1.0) }
        state.manifestThemeColor?.let { identity += SeedCandidate(it, TabThemeSource.MANIFEST, weight = 0.9) }
        val chrome = ArrayList<SeedCandidate>(3)
        state.domHeaderBg?.let { chrome += SeedCandidate(it, TabThemeSource.CHROME, weight = 0.9) }
        state.renderedTopStrip?.let {
            chrome += SeedCandidate(
                it,
                TabThemeSource.CHROME,
                weight = 0.5 + 0.1 * state.renderedTopStripStableCount,
            )
        }
        state.domRootBg?.let { chrome += SeedCandidate(it, TabThemeSource.CHROME, weight = 0.7) }

        // Level A: explicit page identity.
        if (identity.isNotEmpty()) {
            val best = ThemeSeedScorer.pickBestSeed(identity)
            if (best != null) {
                debugCandidateDump(state, identity + chrome, "identity_brand:${best.source}")
                val (seed, src) = acceptSeedLocked(state, best.argb, best.source)
                return Triple(seed, src.name, ThemeSeedScorer.confidenceFor(src))
            }
            // Neutral identity: tint from the identity hue at capped
            // chroma; never look below for a saturated accent.
            val neutral = identity.first().argb
            val tinted = ThemeSeedScorer.neutralTintSeedFromChrome(neutral)
            if (tinted != null) {
                debugCandidateDump(state, identity + chrome, "identity_neutral_tint:${identity.first().source}")
                val (seed, src) = acceptSeedLocked(state, tinted, identity.first().source)
                return Triple(seed, src.name, ThemeSeedScorer.confidenceFor(src))
            }
            state.activeAccentSeed?.let { sticky ->
                val src = state.activeAccentSource ?: TabThemeSource.META
                return Triple(sticky, src.name, ThemeSeedScorer.confidenceFor(src))
            }
            return Triple(null, "NEUTRAL_FALLBACK", 0.3f)
        }

        // Level B: page chrome.
        if (chrome.isNotEmpty()) {
            val best = ThemeSeedScorer.pickBestSeed(chrome)
            if (best != null) {
                debugCandidateDump(state, chrome + state.faviconCandidates, "chrome_brand")
                val (seed, src) = acceptSeedLocked(state, best.argb, TabThemeSource.CHROME)
                return Triple(seed, src.name, ThemeSeedScorer.confidenceFor(src))
            }
            val neutral = chrome.first().argb
            val tinted = ThemeSeedScorer.neutralTintSeedFromChrome(neutral)
            if (tinted != null) {
                debugCandidateDump(state, chrome + state.faviconCandidates, "chrome_neutral_tint")
                val (seed, src) = acceptSeedLocked(state, tinted, TabThemeSource.CHROME)
                return Triple(seed, src.name, ThemeSeedScorer.confidenceFor(src))
            }
            state.activeAccentSeed?.let { sticky ->
                val src = state.activeAccentSource ?: TabThemeSource.CHROME
                return Triple(sticky, src.name, ThemeSeedScorer.confidenceFor(src))
            }
            return Triple(null, "NEUTRAL_FALLBACK", 0.3f)
        }

        // Level C: favicon (low trust). Below the confidence floor, use a
        // capped-chroma tint of the favicon hue rather than the raw color.
        val faviconBest = ThemeSeedScorer.pickBestSeed(state.faviconCandidates)
        if (faviconBest != null) {
            debugCandidateDump(state, state.faviconCandidates, "favicon")
            val confidence = ThemeSeedScorer.confidenceFor(TabThemeSource.FAVICON)
            val chosen = if (confidence < ThemeSeedScorer.MIN_ACCEPT_CONFIDENCE) {
                ThemeSeedScorer.neutralTintSeedFromChrome(faviconBest.argb) ?: faviconBest.argb
            } else {
                faviconBest.argb
            }
            val (seed, src) = acceptSeedLocked(state, chosen, TabThemeSource.FAVICON)
            return Triple(seed, src.name, confidence)
        }

        // No signals yet this generation: sticky seed (if any) holds, then
        // a brand-like host-cache seed may start one (low trust, replaced
        // as soon as any identity/chrome signal arrives).
        state.activeAccentSeed?.let { sticky ->
            val src = state.activeAccentSource ?: TabThemeSource.FAVICON
            return Triple(sticky, src.name, ThemeSeedScorer.confidenceFor(src))
        }
        val cached = state.hostCachedAccent
        if (cached != null && ThemeSeedScorer.isBrandLikeSeed(cached)) {
            val normalized = ThemeSeedScorer.normalizeSeedArgb(cached)
            state.activeAccentSeed = normalized
            state.activeAccentSource = TabThemeSource.FAVICON
            debugCandidateDump(state, state.faviconCandidates, "host_cache")
            return Triple(normalized, "HOST_CACHE", ThemeSeedScorer.confidenceFor(TabThemeSource.FAVICON))
        }
        // Last resort: neutral-tinted palette from any page color we have.
        val anyColor = state.domRootBg ?: cached
        if (anyColor != null) {
            val tinted = ThemeSeedScorer.neutralTintSeedFromChrome(anyColor)
            if (tinted != null) {
                val (seed, src) = acceptSeedLocked(state, tinted, TabThemeSource.CHROME)
                return Triple(seed, src.name, ThemeSeedScorer.confidenceFor(src))
            }
        }
        return Triple(null, "NEUTRAL_FALLBACK", 0f)
    }

    private fun persistStableHostColorsLocked(state: TabSignalState, resolved: ResolvedTabTheme) {
        if (!shouldPersistHostColor(state.url, state.isPrivate) || isSpecialOrInternalPage(state.url)) return
        val host = HostThemeColorCache.normalizeHost(state.host) ?: return
        val statusToSave = resolved.statusBarColor.takeIf {
            resolved.statusBarSource in persistentStatusSources
        }
        val accentToSave = resolved.accentSeed.takeIf {
            resolved.accentSource in persistentAccentSources
        }
        if (statusToSave != null || accentToSave != null) {
            hostCache.put(host, statusToSave, accentToSave)
        }
    }

    companion object {
        private val persistentStatusSources = setOf(
            "META",
            "MANIFEST",
            "TOP_STRIP",
            "TOP_STRIP_SEAM_OVERRIDE",
            "DOM_HEADER_BG",
            "DOM_ROOT_BG",
        )
        private val persistentAccentSources = setOf("META", "MANIFEST", "CHROME", "FAVICON")

        fun normalizeHost(url: String): String =
            if (UrlParser.isExtensionPage(url)) "" else UrlParser.displayHost(url).lowercase().removePrefix("www.")

        fun shouldPersistHostColor(url: String, isPrivate: Boolean): Boolean =
            !isPrivate && !UrlParser.isExtensionPage(url)

        fun isSpecialOrInternalPage(url: String): Boolean {
            val clean = url.trim().lowercase()
            if (clean.isEmpty()) return true
            if (clean.startsWith("about:") ||
                clean.startsWith("etched:") ||
                clean.startsWith("file:") ||
                clean.startsWith("data:")
            ) {
                return true
            }
            val withoutQuery = clean.substringBefore('?').substringBefore('#')
            return withoutQuery.endsWith(".pdf")
        }
    }
}
