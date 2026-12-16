// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.SearchEngine
import com.etched.browser.engineapi.SuggestFormat
import com.etched.browser.engineapi.SuggestionSettings
import com.etched.browser.engineapi.SuggestionTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteSuggestionProviderTest {

    private class FakeTransport(var body: ByteArray?) : SuggestionTransport {
        val urls = mutableListOf<String>()
        var acceptLanguage: String? = null
        var privateContext: Boolean? = null

        override suspend fun fetchAnonymous(
            url: String,
            acceptLanguage: String?,
            timeoutMs: Long,
            isPrivateContext: Boolean,
        ): ByteArray? {
            urls += url
            this.acceptLanguage = acceptLanguage
            privateContext = isPrivateContext
            return body
        }
    }

    @Test
    fun `open search parser`() {
        val body = """["etched",["etched browser","etched glass"],{"google:suggestsubtypes":[[22]]}]"""
            .toByteArray()
        assertEquals(listOf("etched browser", "etched glass"), SuggestionParsers.parse(body, SuggestFormat.OPEN_SEARCH))
    }

    @Test
    fun `ddg phrase parser and list form`() {
        val phrases = """[{"phrase":"etched meaning"},{"phrase":"etched ai"}]""".toByteArray()
        assertEquals(listOf("etched meaning", "etched ai"), SuggestionParsers.parse(phrases, SuggestFormat.DDG_AC))
        val listForm = """["etched",["etched","etched stock"]]""".toByteArray()
        assertEquals(listOf("etched", "etched stock"), SuggestionParsers.parse(listForm, SuggestFormat.DDG_AC))
    }

    @Test
    fun `searxng parser`() {
        val body = """{"suggestions":["etched a","etched b"]}""".toByteArray()
        assertEquals(listOf("etched a", "etched b"), SuggestionParsers.parse(body, SuggestFormat.SEARXNG_JSON))
        val results = """{"results":[{"title":"Etched result"}]}""".toByteArray()
        assertEquals(listOf("Etched result"), SuggestionParsers.parse(results, SuggestFormat.SEARXNG_JSON))
    }

    @Test
    fun `malformed and hostile payloads are sanitized`() {
        assertTrue(SuggestionParsers.parse("not json".toByteArray(), SuggestFormat.OPEN_SEARCH).isEmpty())
        assertTrue(SuggestionParsers.parse(null, SuggestFormat.OPEN_SEARCH).isEmpty())
        assertTrue(SuggestionParsers.parse(ByteArray(0), SuggestFormat.DDG_AC).isEmpty())
        val hostile = """["q",["<b>etched</b>  browser","bad\u0001word","  ","etched browser"]]"""
            .toByteArray()
        assertEquals(listOf("etched browser", "badword"), SuggestionParsers.parse(hostile, SuggestFormat.OPEN_SEARCH))
        val long = """["q",["${"x".repeat(250)}","ok"]]""".toByteArray()
        assertEquals(listOf("ok"), SuggestionParsers.parse(long, SuggestFormat.OPEN_SEARCH))
        val nonUtf8 = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x00, 0x01)
        assertTrue(SuggestionParsers.parse(nonUtf8, SuggestFormat.SEARXNG_JSON).isEmpty())
    }

    @Test
    fun `provider fetches once then serves cache until cleared`() = runBlocking {
        val transport = FakeTransport("""["etched",["etched browser"]]""".toByteArray())
        val provider = RemoteSuggestionProvider(transport)
        val engine = SearchEngine.byId("google")
        val first = provider.suggestions("etched", engine, "en-US", false, SuggestionSettings())
        val second = provider.suggestions("etched", engine, "en-US", false, SuggestionSettings())
        assertEquals(listOf("etched browser"), first)
        assertEquals(first, second)
        assertEquals(1, transport.urls.size)
        assertEquals(1, provider.debugRequestCount)
        assertTrue(transport.urls[0].contains("client=firefox"))
        provider.clearCache()
        provider.suggestions("etched", engine, "en-US", false, SuggestionSettings())
        assertEquals(2, transport.urls.size)
    }

    @Test
    fun `provider sends nothing for private url-like or toggle-off queries`() = runBlocking {
        val transport = FakeTransport("""["x",["y"]]""".toByteArray())
        val provider = RemoteSuggestionProvider(transport)
        val engine = SearchEngine.byId("ddg")
        assertTrue(provider.suggestions("etched", engine, null, isPrivateTab = true, SuggestionSettings()).isEmpty())
        assertTrue(provider.suggestions("example.com/path", engine, null, false, SuggestionSettings()).isEmpty())
        assertTrue(provider.suggestions("etched", engine, null, false, SuggestionSettings(remoteEnabled = false)).isEmpty())
        assertEquals(0, transport.urls.size)
        assertEquals(0, provider.debugRequestCount)
    }

    @Test
    fun `provider is local only when engine has no suggest endpoint`() = runBlocking {
        val transport = FakeTransport("""["x",["y"]]""".toByteArray())
        val provider = RemoteSuggestionProvider(transport)
        val result = provider.suggestions("etched", SearchEngine.byId("startpage"), null, false, SuggestionSettings())
        assertTrue(result.isEmpty())
        assertEquals(0, transport.urls.size)
    }

    @Test
    fun `provider forwards accept language`() = runBlocking {
        val transport = FakeTransport("""["x",["y"]]""".toByteArray())
        val provider = RemoteSuggestionProvider(transport)
        provider.suggestions("etched", SearchEngine.byId("ddg"), "fr-FR,fr;q=0.9", false, SuggestionSettings())
        assertEquals("fr-FR,fr;q=0.9", transport.acceptLanguage)
    }
}
