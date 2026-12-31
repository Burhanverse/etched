// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSuggestionsTest {

    private val settings = SuggestionSettings()

    @Test
    fun `plain queries are remote eligible`() {
        assertTrue(SuggestionPrivacy.allowsRemote("etched browser", false, settings))
        assertTrue(SuggestionPrivacy.allowsRemote("café au lait", false, settings))
        assertTrue(SuggestionPrivacy.allowsRemote("検索 エンジン", false, settings))
        assertTrue(SuggestionPrivacy.allowsRemote("😀 emoji query", false, settings))
    }

    @Test
    fun `url and secret shaped input never goes remote`() {
        val blocked = listOf(
            "https://example.com/page",
            "http://192.168.1.1/admin",
            "example.com/path?x=1",
            "user:pass@example.com",
            "admin@bank.desk",
            "about:config",
            "file:///sdcard/secret",
            "javascript:alert(1)",
            "data:text/html,hi",
            "blob:https://x/1",
            "view-source:https://example.com",
            "chrome://settings",
            "content://com.example/1",
            "localhost:8080/debug",
            "127.0.0.1",
            "[::1]:3000",
            "   ",
            "a".repeat(101),
        )
        blocked.forEach { input ->
            assertTrue("expected blocked: $input", SuggestionPrivacy.blocksRemote(input))
        }
    }

    @Test
    fun `private tab and toggle gate remote even for plain queries`() {
        assertFalse(SuggestionPrivacy.allowsRemote("etched", true, settings))
        assertTrue(SuggestionPrivacy.allowsRemote("etched", true, settings.copy(privateTabRemoteEnabled = true)))
        assertFalse(SuggestionPrivacy.allowsRemote("etched", false, settings.copy(remoteEnabled = false)))
    }

    @Test
    fun `dot domain is url-like but spaced search is not`() {
        assertTrue(SuggestionPrivacy.looksLikeUrl("example.com"))
        assertTrue(SuggestionPrivacy.looksLikeUrl("sub.example.co.uk/path"))
        assertTrue(SuggestionPrivacy.looksLikeUrl("localhost:3000"))
        assertFalse(SuggestionPrivacy.looksLikeUrl("example com"))
        assertFalse(SuggestionPrivacy.looksLikeUrl("etched browser"))
        assertTrue(SuggestionPrivacy.looksLikeUrl("about:config"))
    }

    @Test
    fun `frecency prefers frequent and recent`() {
        val now = 10_000_000_000L
        val frequentOld = Frecency.score(50, now - 30L * 86_400_000, now)
        val rareNew = Frecency.score(1, now - 3_600_000, now)
        val frequentNew = Frecency.score(50, now - 3_600_000, now)
        assertTrue(frequentNew > frequentOld)
        assertTrue(frequentNew > rareNew)
        assertTrue(Frecency.score(5, now, now) > Frecency.score(1, now, now))
    }

    @Test
    fun `merge orders primary remote then local with dedupe and limit`() {
        val rows = SuggestionMerger.build(
            input = "etched",
            remote = listOf("etched", "etched browser", "etched glass", "etched meaning"),
            history = listOf(
                HistoryRecord("https://etched.example/", "Etched site", 100L, visitCount = 9),
                HistoryRecord("https://other.example/etched", "Other", 200L, visitCount = 1),
            ),
            bookmarks = listOf(
                BookmarkRecord("https://etched.example/", "Etched bookmark", 0L),
                BookmarkRecord("https://unrelated.example/", "Etched unrelated", 0L),
            ),
            openTabs = listOf(
                TabRecord("t1", "https://etched.example/tab", "Etched tab", 0L),
                TabRecord("t-cur", "https://etched.example/current", "Etched current", 0L),
            ),
            currentTabId = "t-cur",
            searchEngineName = "DuckDuckGo",
            settings = settings,
            nowMs = 1_000L,
        )
        assertEquals(SuggestionKind.PRIMARY_SEARCH, rows[0].kind)
        assertEquals("etched", rows[0].query)
        // remote excludes exact typed query, keeps order
        assertEquals(
            listOf("etched browser", "etched glass", "etched meaning"),
            rows.filter { it.kind == SuggestionKind.REMOTE_SEARCH }.map { it.text },
        )
        // current tab never suggested; etched.example appears once (tab > bookmark > history)
        val etchedUrls = rows.filter { it.url == "https://etched.example/" }
        assertEquals(1, etchedUrls.size)
        assertEquals(SuggestionKind.BOOKMARK, etchedUrls[0].kind)
        assertTrue(rows.none { it.tabId == "t-cur" })
        assertTrue(rows.any { it.kind == SuggestionKind.OPEN_TAB && it.tabId == "t1" })
        assertTrue(rows.size <= SuggestionMerger.MAX_ROWS)
    }

    @Test
    fun `url input gets goto primary and no remote rows`() {
        val rows = SuggestionMerger.build(
            input = "example.com",
            remote = listOf("example.com xyz"),
            history = emptyList(),
            bookmarks = emptyList(),
            openTabs = emptyList(),
            currentTabId = null,
            searchEngineName = "DuckDuckGo",
            settings = settings,
            nowMs = 0L,
        )
        assertEquals(SuggestionKind.PRIMARY_GOTO, rows[0].kind)
        assertEquals("https://example.com", rows[0].url)
        assertTrue(rows.none { it.kind == SuggestionKind.REMOTE_SEARCH })
    }

    @Test
    fun `empty input shows recent searches only`() {
        val rows = SuggestionMerger.build(
            input = "  ",
            remote = listOf("should not appear"),
            history = listOf(HistoryRecord("https://a.example/", "A", 5L, 3)),
            bookmarks = emptyList(),
            openTabs = emptyList(),
            currentTabId = null,
            searchEngineName = "DuckDuckGo",
            settings = settings,
            nowMs = 10L,
        )
        assertEquals(1, rows.size)
        assertEquals(SuggestionKind.RECENT_SEARCH, rows[0].kind)
    }

    @Test
    fun `disabled local sources are omitted`() {
        val rows = SuggestionMerger.build(
            input = "etched",
            remote = emptyList(),
            history = listOf(HistoryRecord("https://a.example/etched", "Etched", 5L)),
            bookmarks = listOf(BookmarkRecord("https://b.example/etched", "Etched B", 0L)),
            openTabs = listOf(TabRecord("t1", "https://c.example/etched", "Etched T", 0L)),
            currentTabId = null,
            searchEngineName = "DuckDuckGo",
            settings = settings.copy(historyEnabled = false, bookmarkEnabled = false, openTabEnabled = false),
            nowMs = 10L,
        )
        assertEquals(1, rows.size)
        assertEquals(SuggestionKind.PRIMARY_SEARCH, rows[0].kind)
    }

    @Test
    fun `inline autocomplete completes host prefixes only`() {
        val candidates = listOf("github.com", "gitlab.com", "google.com")
        assertEquals("github.com", InlineAutocomplete.completion("git", candidates, enabled = true))
        assertEquals("github.com", InlineAutocomplete.completion("gith", candidates, enabled = true))
        assertNull(InlineAutocomplete.completion("github.com", candidates, enabled = true))
        assertNull(InlineAutocomplete.completion("git hub", candidates, enabled = true))
        assertNull(InlineAutocomplete.completion("g", candidates, enabled = true))
        assertNull(InlineAutocomplete.completion("git", candidates, enabled = false))
        assertNull(InlineAutocomplete.completion("localhost", listOf("localhost:3000"), enabled = true))
        assertEquals(listOf("github.com", "example.org"), InlineAutocomplete.hostsOf(listOf("https://www.github.com/x", "http://example.org/y", "https://github.com/z")))
    }

    @Test
    fun `generation guard rejects stale results`() {
        val gate = SuggestionRequestGate()
        val first = gate.next()
        val second = gate.next()
        assertFalse(gate.isCurrent(first))
        assertTrue(gate.isCurrent(second))
        assertFalse(gate.allowsFetch("etched", composing = true, isPrivateTab = false, settings))
        assertTrue(gate.allowsFetch("etched", composing = false, isPrivateTab = false, settings))
        assertFalse(gate.allowsFetch("https://example.com", composing = false, isPrivateTab = false, settings))
    }

    @Test
    fun `endpoint registry covers built ins and custom`() {
        assertEquals(
            "https://www.google.com/complete/search?client=firefox&q={searchTerms}",
            SuggestEndpoints.forEngine(SearchEngine.byId("google"))?.first,
        )
        assertEquals(SuggestFormat.DDG_AC, SuggestEndpoints.forEngine(SearchEngine.byId("ddg"))?.second)
        assertEquals(SuggestFormat.OPEN_SEARCH, SuggestEndpoints.forEngine(SearchEngine.byId("brave"))?.second)
        assertNull(SuggestEndpoints.forEngine(SearchEngine.byId("startpage")))
        val custom = SearchEngine.resolve(
            "custom", "SearXNG", "https://search.example/?q={q}",
            customSuggestUrlTemplate = "https://search.example/suggest?q={searchTerms}",
        )
        assertEquals(SuggestFormat.SEARXNG_JSON, SuggestEndpoints.forEngine(custom)?.second)
        val customNoSuggest = SearchEngine.resolve("custom", "C", "https://c.example/?q={q}")
        assertNull(SuggestEndpoints.forEngine(customNoSuggest))
        assertEquals(
            "https://search.example/suggest?q=etched+browser",
            SuggestEndpoints.buildUrl("https://search.example/suggest?q={searchTerms}", "etched browser"),
        )
    }

    @Test
    fun `resolveForTab selects private engine only in private tabs with safe fallbacks`() {
        val customTpl = "https://search.example/?q={q}"
        val customSuggest = "https://search.example/suggest?q={searchTerms}"
        // Empty privateId follows normal engine
        assertEquals(
            "google",
            SearchEngine.resolveForTab(true, "google", "", "My", customTpl, customSuggest).id,
        )
        // Distinct private engine used only when isPrivate = true
        assertEquals(
            "google",
            SearchEngine.resolveForTab(false, "google", "brave", "My", customTpl, customSuggest).id,
        )
        val priv = SearchEngine.resolveForTab(true, "google", "brave", "My", customTpl, customSuggest)
        assertEquals("brave", priv.id)
        assertEquals(
            "https://search.brave.com/api/suggest?q={searchTerms}",
            SuggestEndpoints.forEngine(priv)?.first,
        )
        // Custom engine allowed in private tabs when valid
        assertEquals(
            "custom",
            SearchEngine.resolveForTab(true, "google", "custom", "SearXNG", customTpl, customSuggest).id,
        )
        // Missing or invalid custom engine falls back safely to default built-in (ddg), never leaking to normal google
        assertEquals(
            "ddg",
            SearchEngine.resolveForTab(true, "google", "custom", "Broken", "https://search.example/no-placeholder").id,
        )
        assertEquals(
            "ddg",
            SearchEngine.resolveForTab(true, "google", "unknown_id", "", "").id,
        )
    }

    @Test
    fun `engine override applies per session then reverts`() {
        val state = EngineOverrideState()
        val ddg = SearchEngine.byId("ddg")
        val google = SearchEngine.byId("google")
        assertEquals(ddg, state.effective(ddg))
        state.select(google)
        assertEquals(google, state.effective(ddg))
        // Default changed underneath (set-as-default): override still wins this session.
        assertEquals(google, state.effective(SearchEngine.byId("brave")))
        state.clear()
        assertEquals(SearchEngine.byId("brave"), state.effective(SearchEngine.byId("brave")))
    }

    @Test
    fun `engine keyword prefix parsing`() {
        val engines = SearchEngine.BUILT_IN
        val g = SearchEngineKeywords.parsePrefix("g etched browser", engines)
        assertEquals("google", g?.engine?.id)
        assertEquals("etched browser", g?.remainder)
        assertEquals(2, g?.prefixLength)
        assertEquals("ddg", SearchEngineKeywords.parsePrefix("ddg x", engines)?.engine?.id)
        assertEquals("google", SearchEngineKeywords.parsePrefix("@google x", engines)?.engine?.id)
        assertEquals("google", SearchEngineKeywords.parsePrefix("@Google x", engines)?.engine?.id)
        assertEquals("brave", SearchEngineKeywords.parsePrefix("brave x", engines)?.engine?.id)
        assertEquals("brave", SearchEngineKeywords.parsePrefix("b x", engines)?.engine?.id)
        assertEquals("ecosia", SearchEngineKeywords.parsePrefix("@ecosia x", engines)?.engine?.id)
        // No false positives.
        assertNull(SearchEngineKeywords.parsePrefix("etched browser", engines))
        assertNull(SearchEngineKeywords.parsePrefix("g", engines))
        assertNull(SearchEngineKeywords.parsePrefix("gmail login", engines))
        assertNull(SearchEngineKeywords.parsePrefix("@someone hello", engines))
        assertNull(SearchEngineKeywords.parsePrefix("", engines))
    }

    @Test
    fun `search result url detection`() {
        assertTrue(isSearchResultUrl("https://duckduckgo.com/?q=etched"))
        assertTrue(isSearchResultUrl("https://www.google.com/search?q=etched"))
        assertFalse(isSearchResultUrl("https://example.com/search?q=etched"))
        assertFalse(isSearchResultUrl("https://etched.example/"))
    }

    @Test
    fun `extension and scheme urls never trigger remote suggestions or appear in autocomplete`() {
        val extUrl = "moz-extension://12345678-1234-1234-1234-123456789abc/dashboard.html"
        listOf(
            extUrl,
            "about:addons",
            "view-source:https://example.com",
            "mailto:user@example.com",
            "unknown://foo/bar",
            "file:///sdcard/test.html",
            "example.com",
        ).forEach { input ->
            assertTrue("Expected blocksRemote for $input", SuggestionPrivacy.blocksRemote(input))
            assertFalse("Expected allowsRemote=false for $input", SuggestionPrivacy.allowsRemote(input, false, settings))
        }

        val rows = SuggestionMerger.build(
            input = extUrl,
            remote = listOf("should never appear"),
            history = listOf(HistoryRecord(extUrl, "uBlock Dashboard", 100L)),
            bookmarks = listOf(BookmarkRecord(extUrl, "uBlock Bookmark", 100L)),
            openTabs = listOf(TabRecord("t2", extUrl, "uBlock Tab", 100L)),
            currentTabId = "t1",
            searchEngineName = "DuckDuckGo",
            settings = settings,
            nowMs = 1_000L,
        )
        assertEquals(SuggestionKind.PRIMARY_GOTO, rows.first().kind)
        assertEquals("Extension page", rows.first().detail)
        assertTrue(rows.none { it.kind == SuggestionKind.REMOTE_SEARCH })
        assertTrue(rows.none { it.kind == SuggestionKind.HISTORY || it.kind == SuggestionKind.BOOKMARK || it.kind == SuggestionKind.OPEN_TAB })

        val hosts = InlineAutocomplete.hostsOf(listOf(extUrl, "about:config", "https://example.com/docs"))
        assertEquals(listOf("example.com"), hosts)
    }
}
