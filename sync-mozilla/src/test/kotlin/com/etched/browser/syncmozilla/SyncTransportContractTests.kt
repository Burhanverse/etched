// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.ArrayDeque
import java.util.Base64

internal class FakeHttpTransport : SyncHttpTransport {
    val requests = mutableListOf<SyncHttpRequest>()
    private val queue = ArrayDeque<SyncHttpResponse>()

    fun enqueue(vararg responses: SyncHttpResponse) {
        queue.addAll(responses)
    }

    override fun execute(request: SyncHttpRequest): SyncHttpResponse {
        requests.add(request)
        return queue.pollFirst()
            ?: error("No queued response for ${request.method} ${request.url}")
    }
}

class SyncTransportContractTests {
    private val creds = TokenServerCreds(
        uid = "uid-1",
        apiEndpoint = "https://sync.example.com",
        hawkID = "hawk-id",
        hawkKey = "hawk-key".toByteArray(Charsets.UTF_8),
        expiresAtMillis = Long.MAX_VALUE,
    )
    private val defaultKeys = SyncCrypto.KeyBundle(ByteArray(32) { 0x07 }, ByteArray(32) { 0x09 })
    private val syncKeys = SyncCrypto.syncKeyBundle(ByteArray(32))

    private fun client(transport: SyncHttpTransport): SyncClient =
        SyncClient(creds, defaultKeys, emptyMap(), transport)

    private fun bootstrappingClient(transport: SyncHttpTransport): SyncClient =
        SyncClient(creds, ByteArray(32), transport)

    private fun fixtureResponse(name: String, body: String? = null): SyncHttpResponse {
        val resp = ContractFixtureLoader.httpResponse(name)
        val headers = linkedMapOf<String, String>()
        val h = resp.optJSONObject("headers")
        if (h != null) {
            for (key in h.keys()) headers[key.lowercase()] = h.getString(key)
        }
        val payload = body ?: if (!resp.isNull("body")) resp.getJSONObject("body").toString() else ""
        return SyncHttpResponse(resp.getInt("status"), headers, payload.toByteArray(Charsets.UTF_8))
    }

    private fun keysRecordJson(
        defaultBundle: SyncCrypto.KeyBundle,
        collections: Map<String, SyncCrypto.KeyBundle>,
    ): String {
        fun arr(b: SyncCrypto.KeyBundle) = JSONArray()
            .put(Base64.getEncoder().encodeToString(b.encryptionKey))
            .put(Base64.getEncoder().encodeToString(b.hmacKey))
        val cols = JSONObject()
        for ((name, bundle) in collections) cols.put(name, arr(bundle))
        val cleartext = JSONObject()
            .put("default", arr(defaultBundle))
            .put("collections", cols)
            .toString()
        val envelope = SyncCrypto.encryptBSO(cleartext.toByteArray(Charsets.UTF_8), syncKeys)
        return JSONObject().put("id", "keys").put("payload", envelope).toString()
    }

    @Test
    fun allElevenHttpRecordingsLoad() {
        assertEquals(11, ContractFixtureLoader.allRecordingNames.size)
        for (name in ContractFixtureLoader.allRecordingNames) {
            val req = ContractFixtureLoader.httpRequest(name)
            assertTrue(req.has("method"))
            assertTrue(req.has("path"))
        }
    }

    @Test
    fun paginationFollowsNextOffsetAndGuardsStuckOffset() {
        val fake = FakeHttpTransport()
        fake.enqueue(
            fixtureResponse("http-get-pagination-page1", body = """[{"id":"a"},{"id":"b"}]"""),
            fixtureResponse("http-get-pagination-page2", body = """[{"id":"c"}]"""),
        )
        assertEquals(listOf("a", "b", "c"), client(fake).getRecords("spaces").map { it.getString("id") })
        assertEquals(
            ContractFixtureLoader.httpRequest("http-get-pagination-page2").getString("path"),
            fake.requests[1].url.file,
        )

        val stuck = FakeHttpTransport()
        stuck.enqueue(
            fixtureResponse("http-get-pagination-page1", body = """[{"id":"a"}]"""),
            fixtureResponse("http-get-stuck-offset", body = """[{"id":"b"}]"""),
            fixtureResponse("http-get-pagination-page1", body = """[{"id":"c"}]"""),
        )
        assertEquals(listOf("a", "b"), client(stuck).getRecords("spaces").map { it.getString("id") })
        assertEquals(2, stuck.requests.size)
    }

    @Test
    fun collection404AndServer500HawkHeaders() {
        val fake404 = FakeHttpTransport()
        fake404.enqueue(fixtureResponse("http-get-404"))
        assertTrue(client(fake404).getRecords("spaces").isEmpty())

        val fake500 = FakeHttpTransport()
        fake500.enqueue(fixtureResponse("http-get-500-hawk"))
        try {
            client(fake500).getRecords("spaces")
            fail("expected SyncError.Network")
        } catch (e: SyncError.Network) {
            val msg = e.message.orEmpty()
            assertTrue(msg.contains("HTTP 500 GET /storage/spaces"))
            assertTrue(msg.contains("WWW-Authenticate"))
            assertTrue(msg.contains("X-Timestamp"))
        }
    }

    @Test
    fun insecureEndpointRejectedBeforeTransport() {
        val insecure = creds.copy(apiEndpoint = "http://sync.example.com")
        val fake = FakeHttpTransport()
        try {
            SyncClient(insecure, defaultKeys, emptyMap(), fake).getRecords("spaces")
            fail("expected insecure sync endpoint")
        } catch (e: SyncError.Network) {
            assertEquals("insecure sync endpoint", e.message)
        }
        assertTrue(fake.requests.isEmpty())
    }

    @Test
    fun keysBootstrapAndPerCollectionKeys() {
        val fake = FakeHttpTransport()
        fake.enqueue(
            fixtureResponse("http-keys-missing"),
            SyncHttpResponse(200, emptyMap(), "1700000300".toByteArray(Charsets.UTF_8)),
            fixtureResponse("http-keys-present-default", body = keysRecordJson(defaultKeys, emptyMap())),
        )
        val c = bootstrappingClient(fake)
        assertArrayEquals(defaultKeys.encryptionKey, c.keys("spaces").encryptionKey)
        assertEquals("0", fake.requests[1].headers["X-If-Unmodified-Since"])

        val spacesBundle = SyncCrypto.KeyBundle(ByteArray(32) { 0x11 }, ByteArray(32) { 0x22 })
        val fakePerCol = FakeHttpTransport()
        fakePerCol.enqueue(
            fixtureResponse(
                "http-keys-present-per-collection",
                body = keysRecordJson(defaultKeys, mapOf("spaces" to spacesBundle)),
            ),
        )
        val c2 = bootstrappingClient(fakePerCol)
        assertArrayEquals(spacesBundle.encryptionKey, c2.keys("spaces").encryptionKey)
        assertArrayEquals(defaultKeys.encryptionKey, c2.keys("bookmarks").encryptionKey)
    }

    @Test
    fun conditionalPutAndPartialPostOutcomeMatchRecordings() {
        val fakePut = FakeHttpTransport()
        fakePut.enqueue(fixtureResponse("http-put-200"), fixtureResponse("http-put-412"))
        val c = client(fakePut)
        assertEquals(PutOutcome.Applied, c.putRecord("spaces", "{a}", JSONObject().put("id", "{a}"), "1700000000.00"))
        assertEquals(
            PutOutcome.PreconditionFailed("1700000100.12"),
            c.putRecord("spaces", "{a}", JSONObject().put("id", "{a}"), "1700000000.00"),
        )
        assertEquals("/storage/spaces/%7Ba%7D", fakePut.requests[0].url.path)

        val fakePost = FakeHttpTransport()
        fakePost.enqueue(
            fixtureResponse("http-post-200-success-failed"),
            SyncHttpResponse(
                200,
                emptyMap(),
                """{"modified":1700000201.00,"success":["tab-1"],"failed":{"space-1":"conflict"}}""".toByteArray(Charsets.UTF_8),
            ),
        )
        val postClient = cPost(fakePost)
        val applied = postClient.postRecords(
            "spaces",
            listOf(JSONObject().put("id", "tab-1"), JSONObject().put("id", "space-1")),
            "1700000000.00",
        )
        assertEquals(PostOutcome.Applied, applied)
        val outcome = postClient.postRecords(
            "spaces",
            listOf(JSONObject().put("id", "tab-1"), JSONObject().put("id", "space-1")),
            "1700000200.00",
        )
        assertTrue(outcome is PostOutcome.PartialFailure)
        val partial = outcome as PostOutcome.PartialFailure
        assertEquals(setOf("tab-1"), partial.success)
        assertTrue(partial.failed.containsKey("space-1"))
        assertFalse(partial.missingIds.isEmpty())
    }

    private fun cPost(transport: SyncHttpTransport): SyncClient = client(transport)
}
