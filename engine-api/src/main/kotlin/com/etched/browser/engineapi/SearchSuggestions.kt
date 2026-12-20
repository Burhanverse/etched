// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.math.ln
import kotlin.math.max

/** Kinds of omnibox suggestion rows, in display-precedence order (primary first). */
enum class SuggestionKind {
    PRIMARY_SEARCH,
    PRIMARY_GOTO,
    REMOTE_SEARCH,
    HISTORY,
    BOOKMARK,
    OPEN_TAB,
    RECENT_SEARCH,
}

/**
 * One omnibox row. [text] is the primary display text; [detail] the secondary line
 * (URL/host/tab state/search engine name). [url] navigates on tap for URL rows;
 * [query] searches on tap for search rows. Exactly one of url/query/tabId acts.
 */
data class SuggestionRow(
    val kind: SuggestionKind,
    val text: String,
    val detail: String = "",
    val url: String? = null,
    val query: String? = null,
    val tabId: String? = null,
    val historyUrl: String? = null,
) {
    /** Stable LazyColumn key: kind + identity so remote merges never reshuffle rows. */
    val stableKey: String
        get() = kind.name + ":" + (tabId ?: historyUrl ?: url ?: query ?: text).lowercase()

    /** Text copied into the field by the fill arrow. */
    val fillText: String
        get() = query ?: url ?: text
}

/** Snapshot of the suggestion-related user settings consulted by the pure rules. */
data class SuggestionSettings(
    val remoteEnabled: Boolean = true,
    val historyEnabled: Boolean = true,
    val bookmarkEnabled: Boolean = true,
    val openTabEnabled: Boolean = true,
    val inlineAutocompleteEnabled: Boolean = true,
    val privateTabRemoteEnabled: Boolean = false,
)

/** Response format of an engine's suggest endpoint. */
enum class SuggestFormat {
    OPEN_SEARCH,
    DDG_AC,
    SEARXNG_JSON,
}

/**
 * Anonymous suggestion transport (engine-api contract; the Gecko implementation lives
 * in :engine-gecko and uses GeckoWebExecutor with FETCH_FLAGS_ANONYMOUS so network
 * settings apply with no cookies/referrer/auth). Returns the response body bytes,
 * or null on any failure — callers treat failure as "no remote suggestions".
 */
interface SuggestionTransport {
    suspend fun fetchAnonymous(
        url: String,
        acceptLanguage: String?,
        timeoutMs: Long,
        isPrivateContext: Boolean,
    ): ByteArray?
}

/**
 * Remote suggestion provider contract. Implementations must never be created or
 * touched before the omnibox is first focused (cold-start rule), must apply the
 * privacy rules internally as a second line of defence, and must be cancellable.
 */
interface SearchSuggestionProvider {
    suspend fun suggestions(
        query: String,
        engine: SearchEngine,
        acceptLanguage: String?,
        isPrivateTab: Boolean,
        settings: SuggestionSettings,
    ): List<String>

    /** Drops every cached entry (clear-data, private-tab close). Memory-only cache. */
    fun clearCache() {}

    /** Debug-only counter of real network requests issued (0 when disabled). */
    val debugRequestCount: Int
        get() = 0
}

/** Per-engine suggest endpoints. `{searchTerms}` is replaced with the encoded query. */
object SuggestEndpoints {
    fun forEngine(engine: SearchEngine): Pair<String, SuggestFormat>? =
        when (engine.id) {
            "google" -> "https://www.google.com/complete/search?client=firefox&q={searchTerms}" to SuggestFormat.OPEN_SEARCH
            // DuckDuckGo /ac answers the OpenSearch array when type=list is present and
            // the {"phrase":...} list otherwise; both shapes are parsed defensively.
            "ddg" -> "https://duckduckgo.com/ac/?q={searchTerms}&type=list" to SuggestFormat.DDG_AC
            "brave" -> "https://search.brave.com/api/suggest?q={searchTerms}" to SuggestFormat.OPEN_SEARCH
            "ecosia" -> "https://ac.ecosia.org/autocomplete?q={searchTerms}&type=list" to SuggestFormat.OPEN_SEARCH
            "kagi" -> "https://kagi.com/api/autosuggest?q={searchTerms}" to SuggestFormat.OPEN_SEARCH
            "custom" -> engine.customSuggestUrlTemplate
                .takeIf { it.contains("{searchTerms}") }
                ?.let { it to SEARCH_SUGGEST_FORMAT }
            else -> null
        }

    fun buildUrl(template: String, query: String): String =
        template.replace("{searchTerms}", URLEncoder.encode(query, StandardCharsets.UTF_8.name()))
}

/** Format assumed for a custom engine's suggestions URL (SearXNG-style JSON). */
private val SEARCH_SUGGEST_FORMAT: SuggestFormat = SuggestFormat.SEARXNG_JSON

object SuggestionPrivacy {

    const val MAX_QUERY_CHARS = 100

    val BLOCKED_PREFIXES = listOf(
        "about:", "file:", "content:", "javascript:", "data:", "blob:",
        "view-source:", "chrome:", "chrome-extension:", "moz-extension:",
        "intent:", "vbscript:",
    )

    /**
     * True when [input] must never leave the device as a remote suggestion query:
     * URL/secret-shaped, special-scheme, IP/localhost, path/query-bearing,
     * over-long, or blank input.
     */
    fun blocksRemote(input: String): Boolean {
        val q = input.trim()
        if (q.isBlank() || q.length > MAX_QUERY_CHARS) return true
        val lower = q.lowercase()
        if (lower.any { it.code < 0x20 || it.code == 0x7F }) return true
        if (lower.contains("://")) return true
        if (BLOCKED_PREFIXES.any { lower.startsWith(it) }) return true
        if (UrlParser.classify(q) !is UrlClassification.Search) return true
        // user:pass@ or a bare user@host authority
        if (Regex("^[^\\s/@:]+(/[^\\s/@]*)?@").containsMatchIn(q) && q.contains('@')) return true
        if (q.contains('@') && !q.contains(' ')) return true
        if (isIpv4OrLocalhost(q)) return true
        if (looksLikePastedUrlOrPath(q)) return true
        return false
    }

    /** Remote fetch gate: privacy shape + private-tab policy + remote toggle. */
    fun allowsRemote(
        input: String,
        isPrivateTab: Boolean,
        settings: SuggestionSettings,
    ): Boolean {
        if (!settings.remoteEnabled) return false
        if (isPrivateTab && !settings.privateTabRemoteEnabled) return false
        return !blocksRemote(input)
    }

    /**
     * True when [input] plausibly navigates as a host/URL instead of a search
     * (a dot-domain, localhost/IP, or host:port, with no spaces). Reused for the
     * primary "Go to" row and inline-autocomplete eligibility.
     */
    fun looksLikeUrl(input: String): Boolean {
        val q = input.trim()
        if (q.isEmpty() || q.contains(' ') || q.contains('\n')) return false
        return when (UrlParser.classify(q)) {
            is UrlClassification.Url, is UrlClassification.ExternalIntent -> true
            else -> false
        }
    }

    /**
     * True when input carries a path/query after a dot-domain, an authority, or a
     * scheme — the "typed a URL" shapes that must stay local (e.g. paste of a URL).
     * A plain multi-word search or a single dotted word without '/' stays eligible.
     */
    fun looksLikePastedUrlOrPath(q: String): Boolean {
        val trimmed = q.trim()
        if (trimmed.contains("://")) return true
        val firstToken = trimmed.substringBefore(' ')
        if (firstToken.contains('@')) return true
        // dot-domain followed by /path or ?query (but not a sentence like "brew.sh?" patterns
        // typed as a search term are rare; privacy wins)
        val tokenHasDotDomain = Regex("^[a-zA-Z0-9-]+\\.[a-zA-Z0-9-]+").containsMatchIn(firstToken)
        if (tokenHasDotDomain && (firstToken.contains('/') || firstToken.contains('?'))) return true
        // any '/' after a dot anywhere in single-token input (e.g. example.com/page)
        if (!trimmed.contains(' ') && trimmed.contains('/') &&
            Regex("[a-zA-Z0-9-]+\\.[a-zA-Z]{2,}").containsMatchIn(trimmed)
        ) return true
        return false
    }

    fun isIpv4OrLocalhost(q: String): Boolean {
        val trimmed = q.trim()
        val host = if (trimmed.startsWith("[")) {
            trimmed.substringBefore(']').removePrefix("[")
        } else {
            trimmed.substringBefore('/').substringBefore('?').substringBefore(':')
                .substringBefore(' ')
        }
        if (host.equals("localhost", ignoreCase = true)) return true
        return isIpLiteral(host)
    }

    fun isIpLiteral(host: String): Boolean {
        val h = host.removeSurrounding("[", "]")
        if (h.contains(':')) return Regex("^[0-9a-fA-F:]+$").matches(h) // IPv6-ish
        val parts = h.split('.')
        if (parts.size != 4) return false
        return parts.all { p -> p.length in 1..3 && p.all { it.isDigit() } && p.toInt() <= 255 }
    }
}

/** Frecency: visit count (log-scaled) decayed by age. Pure and monotonic in both. */
object Frecency {
    fun score(visitCount: Int, visitedAtMs: Long, nowMs: Long): Double {
        val count = max(1, visitCount)
        val ageHours = max(0.0, (nowMs - visitedAtMs).toDouble() / 3_600_000.0)
        val recency = 1.0 / (1.0 + ln(1.0 + ageHours))
        return ln(1.0 + count.toDouble()) * recency
    }

    fun <T> rank(
        items: List<T>,
        visitCount: (T) -> Int,
        visitedAt: (T) -> Long,
        nowMs: Long,
    ): List<T> = items.sortedWith(
        compareByDescending<T> { score(visitCount(it), visitedAt(it), nowMs) }
            .thenByDescending { visitedAt(it) },
    )
}

/**
 * Inline URL autocomplete: completes only when the typed text is a strict prefix
 * of a frequently-visited host/URL (no spaces, host-shaped), yielding the full
 * candidate so the UI can select the remainder.
 */
object InlineAutocomplete {

    fun completion(
        typed: String,
        candidates: List<String>,
        enabled: Boolean,
    ): String? {
        if (!enabled) return null
        val q = typed.trim()
        if (q.length < 2 || q.contains(' ') || q.contains('\n')) return null
        if (SuggestionPrivacy.BLOCKED_PREFIXES.any { q.lowercase().startsWith(it) }) return null
        val hostPart = q.substringBefore('/').substringBefore('?').substringBefore('#')
        if (!Regex("^[a-zA-Z0-9.-]+(:\\d{1,5})?$").matches(hostPart)) return null
        if (hostPart.equals("localhost", ignoreCase = true) || SuggestionPrivacy.isIpLiteral(hostPart)) return null
        val lowerQ = hostPart.lowercase()
        return candidates.firstOrNull { candidate ->
            val cLower = candidate.lowercase()
            cLower.length > lowerQ.length && cLower.startsWith(lowerQ) && !cLower.contains(' ')
        }
    }

    /** Hosts of [urls], www-stripped, de-duplicated, preserving input (frecency) order. */
    fun hostsOf(urls: List<String>): List<String> =
        urls.filterNot { UrlParser.isExcludedFromHistory(it) }
            .mapNotNull { url ->
                val withoutScheme = url.substringAfter("://", url)
                val hostPort = withoutScheme.substringBefore('/').substringBefore('?').substringBefore('#')
                hostPort.removePrefix("www.").takeIf { it.isNotBlank() }
            }.distinct()
}

/**
 * Merge/dedupe/limit rules. Order: primary row, remote (<=5), then local mixed by
 * frecency (history/bookmarks/tabs, <=3 slots when remote present, more otherwise),
 * total <=8. Duplicates by normalized text or URL appear once (tab > bookmark >
 * history for the same URL; remote text drops when it equals the typed query or a
 * local search text).
 */
object SuggestionMerger {

    const val MAX_ROWS = 8
    const val MAX_REMOTE = 5

    fun build(
        input: String,
        remote: List<String>,
        history: List<HistoryRecord>,
        bookmarks: List<BookmarkRecord>,
        openTabs: List<TabRecord>,
        currentTabId: String?,
        searchEngineName: String,
        settings: SuggestionSettings,
        nowMs: Long,
    ): List<SuggestionRow> {
        val q = input.trim()
        val rows = mutableListOf<SuggestionRow>()
        if (q.isEmpty()) {
            if (settings.historyEnabled) {
                Frecency.rank(
                    history.filterNot { UrlParser.isExcludedFromHistory(it.url) },
                    { it.visitCount },
                    { it.visitedAtEpochMs },
                    nowMs,
                )
                    .take(3)
                    .forEach { h ->
                        rows += SuggestionRow(
                            kind = SuggestionKind.RECENT_SEARCH,
                            text = h.title.ifBlank { h.url },
                            detail = UrlParser.displayHost(h.url),
                            url = h.url,
                            historyUrl = h.url,
                        )
                    }
            }
            return rows.take(MAX_ROWS)
        }

        val classification = UrlParser.classify(q)
        val isNonSearch = classification !is UrlClassification.Search
        val primary = when (classification) {
            is UrlClassification.Url -> SuggestionRow(
                kind = SuggestionKind.PRIMARY_GOTO,
                text = q,
                detail = UrlParser.displayHost(classification.url),
                url = classification.url,
            )
            is UrlClassification.ExternalIntent -> SuggestionRow(
                kind = SuggestionKind.PRIMARY_GOTO,
                text = q,
                detail = "Open external link",
                url = classification.uri,
            )
            is UrlClassification.Blocked, is UrlClassification.UnknownScheme -> SuggestionRow(
                kind = SuggestionKind.PRIMARY_GOTO,
                text = q,
                detail = "Unsupported address",
                url = q,
            )
            is UrlClassification.Search -> SuggestionRow(
                kind = SuggestionKind.PRIMARY_SEARCH,
                text = q,
                detail = "Search $searchEngineName",
                query = q,
            )
        }
        rows += primary

        val seenText = mutableSetOf(normalize(q))
        val seenUrl = mutableSetOf<String>()
        if (isNonSearch) seenUrl += normalizeUrl(primary.url.orEmpty())

        if (!isNonSearch) {
            remote.take(MAX_REMOTE).forEach { text ->
                val key = normalize(text)
                if (key.isBlank() || !seenText.add(key)) return@forEach
                rows += SuggestionRow(
                    kind = SuggestionKind.REMOTE_SEARCH,
                    text = text,
                    detail = searchEngineName,
                    query = text,
                )
            }
        }

        val localBudget = (MAX_ROWS - rows.size).coerceAtLeast(0)
        val local = mutableListOf<SuggestionRow>()

        if (settings.openTabEnabled) {
            openTabs.filter { it.id != currentTabId && !UrlParser.isExtensionPage(it.url) }
                .filter { matches(it.title, it.url, q) }
                .take(2)
                .forEach { tab ->
                    local += SuggestionRow(
                        kind = SuggestionKind.OPEN_TAB,
                        text = tab.title.ifBlank { tab.url },
                        detail = UrlParser.displayHost(tab.url),
                        url = tab.url,
                        tabId = tab.id,
                    )
                }
        }
        if (settings.bookmarkEnabled) {
            bookmarks.filter { !UrlParser.isExtensionPage(it.url) && matches(it.title, it.url, q) }
                .take(3)
                .forEach { b ->
                    local += SuggestionRow(
                        kind = SuggestionKind.BOOKMARK,
                        text = b.title.ifBlank { b.url },
                        detail = UrlParser.displayHost(b.url),
                        url = b.url,
                    )
                }
        }
        if (settings.historyEnabled) {
            Frecency.rank(
                history.filter { !UrlParser.isExcludedFromHistory(it.url) && matches(it.title, it.url, q) },
                { it.visitCount },
                { it.visitedAtEpochMs },
                nowMs,
            ).take(3).forEach { h ->
                local += SuggestionRow(
                    kind = SuggestionKind.HISTORY,
                    text = h.title.ifBlank { h.url },
                    detail = UrlParser.displayHost(h.url),
                    url = h.url,
                    historyUrl = h.url,
                )
            }
        }
        // Local order: open tabs first (actionable), then bookmarks/history interleaved
        // by their own ranking — keep insertion order (tabs, bookmarks, history) which
        // already encodes precedence; dedupe by URL/text keeping the earliest.
        for (row in local) {
            if (rows.size >= MAX_ROWS) break
            val urlKey = row.url?.let { normalizeUrl(it) }
            val textKey = normalize(row.text)
            if (urlKey != null && urlKey.isNotBlank() && !seenUrl.add(urlKey)) continue
            if (row.kind != SuggestionKind.PRIMARY_GOTO && row.kind != SuggestionKind.OPEN_TAB && !seenText.add(textKey)) continue
            rows += row
        }
        return rows.take(MAX_ROWS)
    }

    fun normalize(text: String): String =
        text.trim().lowercase().replace(Regex("\\s+"), " ")

    fun normalizeUrl(url: String): String {
        val u = url.trim().lowercase().removeSuffix("/")
        return u.removePrefix("www.").substringAfter("://", u).removePrefix("www.")
    }

    private fun matches(title: String, url: String, q: String): Boolean {
        val needle = q.lowercase()
        return title.lowercase().contains(needle) || url.lowercase().contains(needle) ||
            UrlParser.displayHost(url).lowercase().contains(needle)
    }
}

/**
 * Debounce/stale-result guard. Each new keystroke bumps [generation]; a remote
 * result is accepted only for the current generation and only once the input has
 * been stable (and, during IME composition, settled) for [DEBOUNCE_MS].
 */
class SuggestionRequestGate {
    var generation: Int = 0
        private set

    fun next(): Int {
        generation++
        return generation
    }

    fun isCurrent(candidate: Int): Boolean = candidate == generation

    /** Remote fetch is allowed only for non-composing, eligible input. */
    fun allowsFetch(input: String, composing: Boolean, isPrivateTab: Boolean, settings: SuggestionSettings): Boolean =
        !composing && SuggestionPrivacy.allowsRemote(input, isPrivateTab, settings)

    companion object {
        const val DEBOUNCE_MS = 120L
        const val TIMEOUT_MS = 1_500L
        const val COMPOSITION_SETTLE_MS = 150L
    }
}

/**
 * One-off engine selection for a single omnibox session. The override lives only
 * in the editor composition: when the editor closes it is gone and the default
 * engine applies again. Pure state holder so the rules are unit-testable.
 */
class EngineOverrideState {
    var override: SearchEngine? = null
        private set

    fun effective(default: SearchEngine): SearchEngine = override ?: default

    fun select(engine: SearchEngine) {
        override = engine
    }

    fun clear() {
        override = null
    }
}

/** Quick keywords that select an engine for the current search ("g ", "@google "). */
object SearchEngineKeywords {

    val KEYWORDS: Map<String, String> = mapOf(
        "google" to "g",
        "ddg" to "ddg",
        "brave" to "b",
        "ecosia" to "e",
        "startpage" to "sp",
        "kagi" to "k",
    )

    data class Parsed(val engine: SearchEngine, val remainder: String, val prefixLength: Int)

    /**
     * Parses a leading "<keyword> " or "@<id-or-name> " prefix. Returns null when
     * the input does not start with a known keyword/name followed by a space.
     */
    fun parsePrefix(input: String, engines: List<SearchEngine>): Parsed? {
        val space = input.indexOf(' ')
        if (space <= 0) return null
        val token = input.substring(0, space)
        val remainder = input.substring(space + 1)
        val engine = engines.firstOrNull { matches(it, token) } ?: return null
        return Parsed(engine, remainder, prefixLength = space + 1)
    }

    fun matches(engine: SearchEngine, tokenRaw: String): Boolean {
        val token = tokenRaw.removePrefix("@").lowercase()
        if (token.isEmpty() || token.contains(' ') || token.contains('@')) return false
        if (token == engine.id.lowercase()) return true
        KEYWORDS[engine.id]?.let { if (token == it) return true }
        val name = engine.name.lowercase()
        if (token == name || token == name.substringBefore(' ')) return true
        return false
    }
}

/** True when [url] is a built-in engine search-results URL (for "clear search history"). */
fun isSearchResultUrl(url: String): Boolean {
    val u = url.lowercase()
    return SEARCH_RESULT_HOSTS.any { (host, marker) -> u.contains(host) && u.contains(marker) }
}

private val SEARCH_RESULT_HOSTS: List<Pair<String, String>> = listOf(
    "google." to "/search",
    "duckduckgo.com" to "q=",
    "search.brave.com" to "/search",
    "startpage.com" to "/sp/search",
    "ecosia.org" to "/search",
    "bing.com" to "/search",
    "kagi.com" to "/search",
)
