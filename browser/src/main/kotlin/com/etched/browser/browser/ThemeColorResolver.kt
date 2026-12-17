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

        val (resolvedAccent, accentSource) = resolveAccentSeedLocked(state, special)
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

    private fun resolveAccentSeedLocked(
        state: TabSignalState,
        special: Boolean,
    ): Pair<Int?, String> {
        if (!matchTabColorsEnabled) return null to "DISABLED"
        if (special) return null to "DEFAULT_INTERNAL"

        val candidates = ArrayList<SeedCandidate>(6)
        state.metaThemeColor?.let {
            if (ThemeSeedScorer.isBrandLikeSeed(it)) {
                candidates += SeedCandidate(it, TabThemeSource.META, weight = 1.4)
            }
        }
        state.manifestThemeColor?.let {
            if (ThemeSeedScorer.isBrandLikeSeed(it)) {
                candidates += SeedCandidate(it, TabThemeSource.MANIFEST, weight = 1.2)
            }
        }
        candidates += state.faviconCandidates.filter { ThemeSeedScorer.isBrandLikeSeed(it.argb) }

        state.domChromaticHeader?.let {
            if (ThemeSeedScorer.isBrandLikeSeed(it)) {
                candidates += SeedCandidate(it, TabThemeSource.FAVICON, weight = 0.8)
            }
        }
        state.renderedTopStrip?.let {
            if (ThemeSeedScorer.isBrandLikeSeed(it)) {
                candidates += SeedCandidate(it, TabThemeSource.FAVICON, weight = 0.75)
            }
        }

        val best = ThemeSeedScorer.pickBestSeed(candidates)
        if (best != null) {
            val normalized = ThemeSeedScorer.normalizeSeedArgb(best.argb)
            val current = state.activeAccentSeed
            val currentSrc = state.activeAccentSource
            if (ThemeSeedScorer.shouldSwitchSeed(current, currentSrc, normalized, best.source, state.isLoading)) {
                state.activeAccentSeed = normalized
                state.activeAccentSource = best.source
            }
            val finalSeed = state.activeAccentSeed ?: normalized
            val finalSrc = state.activeAccentSource ?: best.source
            return finalSeed to finalSrc.name
        }

        // Sticky per (tab, navigation generation): a null/neutral/loading
        // event must never downgrade a valid seed already chosen for this
        // generation (this was the "accent snaps back after load" bug).
        state.activeAccentSeed?.let { sticky ->
            return sticky to (state.activeAccentSource?.name ?: "STICKY")
        }

        // No seed yet this generation: a brand-like host-cache seed may
        // start one (and then sticks, loading or not).
        val cached = state.hostCachedAccent
        if (cached != null && ThemeSeedScorer.isBrandLikeSeed(cached)) {
            val normalized = ThemeSeedScorer.normalizeSeedArgb(cached)
            state.activeAccentSeed = normalized
            return normalized to "HOST_CACHE"
        }

        // Neutral site: tint a palette from the page's own hue at low chroma
        // instead of falling back to the system accent. System accent is
        // reserved for pages with truly no color information.
        val tintSources: List<Pair<Int?, TabThemeSource>> = listOf(
            state.metaThemeColor to TabThemeSource.META,
            state.manifestThemeColor to TabThemeSource.MANIFEST,
            state.domHeaderBg to TabThemeSource.FAVICON,
            state.renderedTopStrip to TabThemeSource.FAVICON,
            state.domRootBg to TabThemeSource.FAVICON,
            cached to TabThemeSource.FAVICON,
        )
        for ((color, source) in tintSources) {
            if (color == null) continue
            val tinted = ThemeSeedScorer.tintedSeedFromPageColor(color) ?: continue
            val normalized = ThemeSeedScorer.normalizeSeedArgb(tinted)
            state.activeAccentSeed = normalized
            state.activeAccentSource = source
            return normalized to source.name
        }

        return null to "NEUTRAL_FALLBACK"
    }

    private fun persistStableHostColorsLocked(state: TabSignalState, resolved: ResolvedTabTheme) {
        if (state.isPrivate || isSpecialOrInternalPage(state.url)) return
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
        private val persistentAccentSources = setOf("META", "MANIFEST", "FAVICON")

        fun normalizeHost(url: String): String =
            UrlParser.displayHost(url).lowercase().removePrefix("www.")

        fun isSpecialOrInternalPage(url: String): Boolean {
            val clean = url.trim().lowercase()
            if (clean.isEmpty()) return true
            if (clean.startsWith("about:") ||
                clean.startsWith("moz-extension:") ||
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
