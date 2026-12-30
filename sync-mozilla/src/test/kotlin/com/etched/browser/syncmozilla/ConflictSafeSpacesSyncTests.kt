// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ConflictSafeSpacesSyncTests {
    private val creds = TokenServerCreds(
        uid = "uid-1",
        apiEndpoint = "https://sync.example.com",
        hawkID = "hid",
        hawkKey = "hkey".toByteArray(Charsets.UTF_8),
        expiresAtMillis = Long.MAX_VALUE,
    )
    private val keys = SyncCrypto.KeyBundle(ByteArray(32) { 3 }, ByteArray(32) { 5 })

    private fun bso(obj: JSONObject): JSONObject = JSONObject()
        .put("id", obj.getString("id"))
        .put("payload", SyncCrypto.encryptBSO(obj.toString().toByteArray(Charsets.UTF_8), keys))

    private fun collectionResponse(records: List<JSONObject>, modified: String = "1700000000.00"): SyncHttpResponse =
        SyncHttpResponse(
            200,
            mapOf("x-last-modified" to modified),
            JSONArray().apply { records.forEach { put(bso(it)) } }.toString().toByteArray(Charsets.UTF_8),
        )

    private fun metaGlobalResponse(payload: String?): SyncHttpResponse =
        if (payload == null) {
            SyncHttpResponse(404, emptyMap(), ByteArray(0))
        } else {
            SyncHttpResponse(200, emptyMap(), JSONObject().put("payload", payload).toString().toByteArray(Charsets.UTF_8))
        }

    private fun decryptPosted(req: SyncHttpRequest): List<JSONObject> {
        val arr = JSONArray(String(req.body!!, Charsets.UTF_8))
        return (0 until arr.length()).map { i ->
            val item = arr.getJSONObject(i)
            JSONObject(String(SyncCrypto.decryptBSO(item.getString("payload"), keys), Charsets.UTF_8))
        }
    }

    @Test
    fun unsupportedMetaGlobalVersionBlocksWrite() = runBlocking {
        val fake = FakeHttpTransport().apply {
            enqueue(metaGlobalResponse("""{"storageVersion":5,"engines":{"spaces":{"version":9}}}"""))
        }
        val client = SyncClient(creds, keys, emptyMap(), fake)
        try {
            SpacesSyncEdits.addTabSafe(client, "https://a.example", "A", "sp-1")
            fail("expected UnsupportedSyncVersion")
        } catch (_: SyncError.UnsupportedSyncVersion) {
            assertEquals(1, fake.requests.size)
        }
    }

    @Test
    fun addTabRetriesOnceOn412AndPreservesUnknownAndLiveFolderFields() = runBlocking {
        val folder = JSONObject()
            .put("id", "f-1")
            .put("kind", "folder")
            .put("extraTop", "keep-top")
            .put(
                "data",
                JSONObject()
                    .put("folderId", "f-1")
                    .put("workspaceUuid", "sp-1")
                    .put("name", "Feed")
                    .put("children", JSONArray().put("old-1").put(42))
                    .put("live", JSONObject().put("type", "rss").put("state", JSONObject().put("url", "https://feed.example/rss").put("maxItems", 10))),
            )
        val space = JSONObject()
            .put("id", "sp-1")
            .put("kind", "space")
            .put("data", JSONObject().put("uuid", "sp-1").put("name", "Work").put("children", JSONArray().put("f-1")))

        val fake = FakeHttpTransport().apply {
            enqueue(
                metaGlobalResponse("""{"storageVersion":5,"engines":{"spaces":{"version":3}}}"""),
                collectionResponse(listOf(space, folder), modified = "100.00"),
                SyncHttpResponse(412, mapOf("x-last-modified" to "101.00"), ByteArray(0)),
                collectionResponse(listOf(space, folder), modified = "101.00"),
                SyncHttpResponse(
                    200,
                    mapOf("x-last-modified" to "102.00"),
                    """{"success":["new-tab-1","f-1"],"failed":{}}""".toByteArray(Charsets.UTF_8),
                ),
            )
        }
        val client = SyncClient(creds, keys, emptyMap(), fake)
        val out = SpacesSyncEdits.addTabSafe(client, "https://new.example", "New", "sp-1", folderId = "f-1", recordId = "new-tab-1")
        assertEquals("new-tab-1", out.recordId)
        assertEquals(ZenSaveKind.PINNED, out.kind)
        assertFalse(out.fellBackToPinned)

        val retryPost = fake.requests[4]
        assertEquals("POST", retryPost.method)
        assertEquals("101.00", retryPost.headers["X-If-Unmodified-Since"])
        val posted = decryptPosted(retryPost)
        val rewrittenFolder = posted.first { it.getString("id") == "f-1" }
        assertEquals("keep-top", rewrittenFolder.getString("extraTop"))
        assertEquals(
            10,
            rewrittenFolder.getJSONObject("data").getJSONObject("live").getJSONObject("state").getInt("maxItems"),
        )
        val children = rewrittenFolder.getJSONObject("data").getJSONArray("children")
        assertEquals("old-1", children.getString(0))
        assertEquals("new-tab-1", children.getString(1))
        assertEquals(2, children.length())
    }

    @Test
    fun normalTabWriteFallsBackToPinnedWhenCapabilityAbsent() = runBlocking {
        val space = JSONObject()
            .put("id", "sp-1")
            .put("kind", "space")
            .put("data", JSONObject().put("uuid", "sp-1").put("name", "Work").put("children", JSONArray()))
        val fake = FakeHttpTransport().apply {
            enqueue(
                metaGlobalResponse("""{"storageVersion":5,"engines":{"spaces":{"version":3}}}"""),
                SyncHttpResponse(404, emptyMap(), ByteArray(0)),
                collectionResponse(listOf(space), modified = "10.00"),
                SyncHttpResponse(
                    200,
                    mapOf("x-last-modified" to "11.00"),
                    """{"success":["tab-x","sp-1"],"failed":{}}""".toByteArray(Charsets.UTF_8),
                ),
            )
        }
        val client = SyncClient(creds, keys, emptyMap(), fake)
        val out = SpacesSyncEdits.addTabSafe(client, "https://n.example", "N", "sp-1", kind = ZenSaveKind.NORMAL, recordId = "tab-x")
        assertEquals(ZenSaveKind.PINNED, out.kind)
        assertTrue(out.fellBackToPinned)
    }

    @Test
    fun deleteFailsClosedWhenAnyRecordIsUndecryptable() = runBlocking {
        val corrupt = JSONObject()
            .put("id", "bad")
            .put("payload", """{"ciphertext":"AAAA","IV":"AAAAAAAAAAAAAAAAAAAAAA==","hmac":"00"}""")
        val fake = FakeHttpTransport().apply {
            enqueue(
                metaGlobalResponse("""{"storageVersion":5,"engines":{"spaces":{"version":3}}}"""),
                SyncHttpResponse(200, mapOf("x-last-modified" to "5.00"), JSONArray().put(corrupt).toString().toByteArray(Charsets.UTF_8)),
            )
        }
        val client = SyncClient(creds, keys, emptyMap(), fake)
        try {
            SpacesSyncEdits.deleteTabSafe(client, "t-1")
            fail("expected IncompleteRead")
        } catch (_: SyncError.IncompleteRead) {
            assertEquals(2, fake.requests.size)
        }
    }
}
