// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.SearchEngine
import com.etched.browser.engineapi.SearchSuggestionProvider
import com.etched.browser.engineapi.SuggestEndpoints
import com.etched.browser.engineapi.SuggestFormat
import com.etched.browser.engineapi.SuggestionPrivacy
import com.etched.browser.engineapi.SuggestionRequestGate
import com.etched.browser.engineapi.SuggestionSettings
import com.etched.browser.engineapi.SuggestionTransport
import com.etched.browser.engineapi.UserAgentPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger

/**
 * Defensive parsers for engine suggestion payloads.
 * Caps count/length, strips control characters and HTML, ignores malformed
 * entries, and never throws — malformed input yields an empty list.
 */
object SuggestionParsers {

    const val MAX_BODY_BYTES = 64 * 1024
    const val MAX_SUGGESTIONS = 10
    const val MAX_TEXT_CHARS = 200

    fun parse(body: ByteArray?, format: SuggestFormat): List<String> {
        if (body == null || body.isEmpty() || body.size > MAX_BODY_BYTES) return emptyList()
        val text = runCatching { String(body, Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        if (text.isBlank()) return emptyList()
        val raw = runCatching {
            when (format) {
                SuggestFormat.OPEN_SEARCH -> parseOpenSearch(text)
                SuggestFormat.DDG_AC -> parseDdgAc(text)
                SuggestFormat.SEARXNG_JSON -> parseSearxng(text)
            }
        }.getOrDefault(emptyList())
        return raw.mapNotNull { clean(it) }.distinctBy { it.lowercase() }.take(MAX_SUGGESTIONS)
    }

    fun clean(raw: String): String? {
        val noControls = raw.filter { !it.isISOControl() && it != '\uFFFE' && it != '\uFFFF' }
        val noHtml = Regex("<[^>]*>").replace(noControls, " ")
        val collapsed = noHtml.trim().replace(Regex("\\s+"), " ")
        if (collapsed.isBlank() || collapsed.length > MAX_TEXT_CHARS) return null
        return collapsed
    }

    private fun parseOpenSearch(text: String): List<String> {
        val root = JSONArray(text)
        if (root.length() < 2) return emptyList()
        val list = root.optJSONArray(1) ?: return emptyList()
        return (0 until list.length()).mapNotNull { i -> list.optString(i).takeIf { it.isNotBlank() } }
    }

    private fun parseDdgAc(text: String): List<String> {
        // type=list answers the OpenSearch array; plain /ac answers {"phrase":...} objects.
        return runCatching { parseOpenSearch(text) }.getOrDefault(emptyList())
            .filter { it.isNotEmpty() }
            .ifEmpty {
                val root = JSONArray(text)
                (0 until root.length()).mapNotNull { i ->
                    val item = root.opt(i)
                    when (item) {
                        is JSONObject -> item.optString("phrase").takeIf { it.isNotBlank() }
                        is String -> item.takeIf { it.isNotBlank() }
                        else -> null
                    }
                }
            }
    }

    private fun parseSearxng(text: String): List<String> {
        val trimmed = text.trim()
        if (trimmed.startsWith("[")) {
            // Array could be OpenSearch-shaped or a plain string/object list.
            return parseOpenSearch(trimmed).ifEmpty { parseDdgAc(trimmed) }
        }
        val root = JSONObject(trimmed)
        val suggestions = root.optJSONArray("suggestions")
        if (suggestions != null) {
            return (0 until suggestions.length()).mapNotNull { i ->
                when (val v = suggestions.opt(i)) {
                    is String -> v.takeIf { it.isNotBlank() }
                    is JSONObject -> (v.optString("suggestion").ifBlank { v.optString("title") })
                        .takeIf { it.isNotBlank() }
                    else -> null
                }
            }
        }
        val results = root.optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { i ->
            (results.optJSONObject(i)?.optString("title") ?: "").takeIf { it.isNotBlank() }
        }
    }
}

/**
 * Minimal HTTP fallback transport used only when no Gecko-backed transport is
 * available: HTTPS only, no redirects, no cookies, no referer, no auth headers.
 * Presents the live stock Firefox UA from [userAgentProvider] (see
 * UserAgentPolicy) and fails closed when none is available, instead of
 * sending a platform identity.
 */
class HttpSuggestionTransport(
    private val userAgentProvider: () -> String? = { null },
) : SuggestionTransport {
    override suspend fun fetchAnonymous(
        url: String,
        acceptLanguage: String?,
        timeoutMs: Long,
        isPrivateContext: Boolean,
    ): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val userAgent = userAgentProvider()
                ?.takeIf { UserAgentPolicy.isGenuineFirefoxUserAgent(it) }
                ?: return@runCatching null
            val timeout = timeoutMs.toInt().coerceIn(100, 5_000)
            val conn = com.etched.browser.engineapi.PublicNetworkPolicy.openPinnedConnection(
                rawUrl = url,
                requireHttps = true,
                connectTimeoutMs = timeout,
                readTimeoutMs = timeout,
            ) ?: return@runCatching null
            conn.setRequestProperty("User-Agent", userAgent)
            try {
                conn.setRequestProperty("Accept", "application/json, text/plain, */*")
                acceptLanguage?.takeIf { it.isNotBlank() }?.let { conn.setRequestProperty("Accept-Language", it) }
                if (conn.responseCode !in 200..299) return@runCatching null
                conn.inputStream.use {
                    com.etched.browser.engineapi.PublicNetworkPolicy.readBoundedBytes(
                        it,
                        SuggestionParsers.MAX_BODY_BYTES,
                    )
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }
}

/**
 * Remote search-suggestion provider behind [SearchSuggestionProvider].
 * Memory-only LRU cache (short TTL), anonymous transport, per-engine endpoint
 * registry, 1.5s timeout, cancellation via the caller's coroutine. Constructed
 * lazily on first omnibox focus — never at cold start.
 */
class RemoteSuggestionProvider(
    private val transport: SuggestionTransport,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val maxEntries: Int = 32,
    private val ttlMs: Long = 120_000L,
) : SearchSuggestionProvider {

    private data class CacheEntry(val suggestions: List<String>, val storedAtMs: Long)

    private val cache = object : LinkedHashMap<String, CacheEntry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>): Boolean =
            size > maxEntries
    }
    private val requestCounter = AtomicInteger(0)

    override val debugRequestCount: Int get() = requestCounter.get()

    override suspend fun suggestions(
        query: String,
        engine: SearchEngine,
        acceptLanguage: String?,
        isPrivateTab: Boolean,
        settings: SuggestionSettings,
    ): List<String> {
        if (!SuggestionPrivacy.allowsRemote(query, isPrivateTab, settings)) return emptyList()
        val (template, format) = SuggestEndpoints.forEngine(engine) ?: return emptyList()
        val key = engine.id + "\n" + query.trim().lowercase()
        synchronized(cache) {
            val hit = cache[key]
            if (hit != null && clock() - hit.storedAtMs <= ttlMs) return hit.suggestions
        }
        val url = SuggestEndpoints.buildUrl(template, query.trim())
        requestCounter.incrementAndGet()
        if (BuildConfig.DEBUG) {
            // Debug-only signal (engine only, never the query text) so device QA can
            // prove private tabs / URL input send nothing: absence of this line.
            android.util.Log.d("etched.suggestions", "fetch engine=${engine.id} private=$isPrivateTab")
        }
        val body = withTimeoutOrNull(SuggestionRequestGate.TIMEOUT_MS) {
            runCatching {
                transport.fetchAnonymous(url, acceptLanguage, SuggestionRequestGate.TIMEOUT_MS, isPrivateTab)
            }.getOrNull()
        } ?: return emptyList()
        val parsed = SuggestionParsers.parse(body, format)
        if (BuildConfig.DEBUG) {
            android.util.Log.d("etched.suggestions", "result engine=${engine.id} bytes=${body.size} parsed=${parsed.size}")
        }
        if (parsed.isNotEmpty() && !isPrivateTab) {
            synchronized(cache) { cache[key] = CacheEntry(parsed, clock()) }
        }
        return parsed
    }

    override fun clearCache() {
        synchronized(cache) { cache.clear() }
    }
}
