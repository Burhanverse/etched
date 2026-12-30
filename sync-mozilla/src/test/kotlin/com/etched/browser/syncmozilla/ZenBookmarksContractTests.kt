// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ZenBookmarksContractTests {
    private fun objects(array: JSONArray): List<JSONObject> =
        (0 until array.length()).map { array.getJSONObject(it) }

    private fun strings(array: JSONArray): List<String> =
        (0 until array.length()).map { array.getString(it) }

    private fun normalize(value: Any?): Any? = when {
        value == null || value === JSONObject.NULL -> null
        value is JSONObject -> value.keys().asSequence().sorted().associateWith { normalize(value.opt(it)) }
        value is JSONArray -> (0 until value.length()).map { normalize(value.opt(it)) }
        value is Number -> value.toDouble()
        else -> value
    }

    private fun nodeJson(node: BookmarkNode): JSONObject = JSONObject()
        .put("id", node.id)
        .put("title", node.title)
        .put("kind", node.kind.storageValue)
        .put("children", JSONArray(node.children.map(::nodeJson)))

    private fun dropReason(raw: String): BookmarkDropReason = when (raw) {
        "tombstone" -> BookmarkDropReason.TOMBSTONE
        "missingId" -> BookmarkDropReason.MISSING_ID
        "missingParentid" -> BookmarkDropReason.MISSING_PARENT_ID
        "missingBmkUri" -> BookmarkDropReason.MISSING_BMK_URI
        "unsupportedType" -> BookmarkDropReason.UNSUPPORTED_TYPE
        else -> fail("unknown reason '$raw'").let { throw AssertionError() }
    }

    @Test
    fun decodeTableMatchesEveryCase() {
        val cases = ContractFixtureLoader.cases("bookmarks-decode-table")
        assertTrue(cases.length() > 0)
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val label = "bookmarks-decode-table/${case.getString("id")}"
            val expect = case.getJSONObject("expect")
            val decoded = ZenBookmarksDecoder.decode(case.getJSONObject("input"))

            if (expect.getBoolean("dropped")) {
                val dropped = decoded as? ZenBookmarkDecode.Dropped ?: throw AssertionError("$label must be dropped")
                assertEquals(label, dropReason(expect.getString("reason")), dropped.reason)
                continue
            }
            val record = (decoded as? ZenBookmarkDecode.Kept)?.record ?: throw AssertionError("$label must decode")
            assertEquals(label, expect.getString("kind"), record.kind.storageValue)
            assertEquals(label, expect.getString("id"), record.id)
            val expectedParent = if (expect.isNull("parentid")) null else expect.getString("parentid")
            if (expectedParent == null) assertNull(label, record.parentId) else assertEquals(label, expectedParent, record.parentId)
            assertEquals(label, expect.optString("title", ""), record.title)
            val expectedUrl = if (expect.has("bmkUri")) expect.getString("bmkUri") else null
            if (expectedUrl == null) assertNull(label, record.url) else assertEquals(label, expectedUrl, record.url)
            if (expect.has("children")) assertEquals(label, strings(expect.getJSONArray("children")), record.children)
            if (!expect.has("dateAdded") || expect.isNull("dateAdded")) {
                assertNull(label, record.dateAdded)
            } else {
                assertEquals(label, expect.getLong("dateAdded"), record.dateAdded)
            }
            if (expect.has("preserved")) {
                val preserved = expect.getJSONObject("preserved")
                for (key in preserved.keys()) {
                    assertEquals(
                        "$label preserved '$key'",
                        normalize(preserved.opt(key)),
                        normalize(record.cleartext.opt(key)),
                    )
                }
            }
        }
    }

    @Test
    fun treeMatchesEveryCase() {
        val cases = ContractFixtureLoader.cases("bookmarks-tree")
        assertTrue(cases.length() > 0)
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val label = "bookmarks-tree/${case.getString("id")}"
            val records = objects(case.getJSONObject("input").getJSONArray("records"))
            val tree = ZenBookmarksTree.build(records)
            val expected = case.getJSONObject("expect").getJSONArray("top")
            assertEquals(label, normalize(expected), normalize(JSONArray(tree.map(::nodeJson))))
            val synthetic = case.getJSONObject("expect").optJSONArray("synthetic")
                ?.let { arr -> (0 until arr.length()).mapNotNull { arr.optString(it) }.toSet() }
                ?: continue
            for (node in tree) {
                assertEquals("$label[${node.id}] synthetic", node.id in synthetic, node.isSynthetic)
            }
        }
    }

    private fun previousOf(input: JSONObject): BookmarkPostResult? {
        if (!input.has("previous") || input.isNull("previous")) return null
        val previous = input.getJSONObject("previous")
        val failedObject = previous.getJSONObject("failed")
        val failed = linkedMapOf<String, String>()
        for (key in failedObject.keys()) failed[key] = failedObject.optString(key)
        return BookmarkPostResult(success = strings(previous.getJSONArray("success")).toSet(), failed = failed)
    }

    private fun placementOf(action: JSONObject): BookmarkMovePlacement {
        if (!action.has("placement") || action.isNull("placement")) return BookmarkMovePlacement.End
        val placement = action.getJSONObject("placement")
        if (placement.optBoolean("start", false)) return BookmarkMovePlacement.Start
        if (placement.has("before")) return BookmarkMovePlacement.Before(placement.getString("before"))
        if (placement.has("after")) return BookmarkMovePlacement.After(placement.getString("after"))
        return BookmarkMovePlacement.End
    }

    private fun planOf(input: JSONObject): BookmarkWritePlan {
        val collection = objects(input.getJSONArray("collection"))
        val meta = if (input.isNull("metaGlobal")) null else input.getJSONObject("metaGlobal").toString()
        val action = input.getJSONObject("action")
        val previous = previousOf(input)
        return when (action.getString("type")) {
            "add" -> ZenBookmarksWriter.planAdd(
                collection, meta, action.getString("bmkUri"), action.getString("title"),
                action.getString("id"), action.getLong("dateAdded"), previous,
                if (action.has("parentid")) action.getString("parentid") else null,
            )
            "move" -> ZenBookmarksWriter.planMove(
                collection, meta, action.getString("id"), action.getString("parentid"),
                placementOf(action),
                if (action.has("from")) action.getString("from") else null,
                if (action.has("expectedBmkUri")) action.getString("expectedBmkUri") else null,
            )
            "rename" -> ZenBookmarksWriter.planRename(collection, meta, action.getString("id"), action.getString("title"))
            "delete" -> ZenBookmarksWriter.planDelete(
                collection, meta, action.getString("id"),
                if (action.has("expectedBmkUri")) action.getString("expectedBmkUri") else null,
                previous,
            )
            else -> throw AssertionError("unknown action '${action.getString("type")}'")
        }
    }

    private fun assertWrite(name: String, input: JSONObject, expect: JSONObject) {
        val plan = planOf(input)
        val expected = if (expect.isNull("post")) null else expect.getJSONArray("post")
        when (expect.getString("outcome")) {
            "readOnly" -> assertSame(name, BookmarkWritePlan.ReadOnly, plan)
            "alreadySaved" -> assertSame(name, BookmarkWritePlan.AlreadySaved, plan)
            "changed" -> assertSame(name, BookmarkWritePlan.Changed, plan)
            "restored" -> assertSame(name, BookmarkWritePlan.Restored, plan)
            "notFound" -> assertSame(name, BookmarkWritePlan.NotFound, plan)
            "mobileOccupied" -> assertSame(name, BookmarkWritePlan.MobileOccupied, plan)
            "invalidTarget" -> assertSame(name, BookmarkWritePlan.InvalidTarget, plan)
            "saved", "moved" -> if (expected == null) {
                assertSame(name, BookmarkWritePlan.Saved, plan)
            } else {
                val post = plan as? BookmarkWritePlan.Post ?: throw AssertionError("$name expected POST, got $plan")
                assertEquals(name, normalize(expected), normalize(JSONArray(post.records)))
            }
            else -> {
                assertNotNull(name, expected)
                val post = plan as? BookmarkWritePlan.Post ?: throw AssertionError("$name expected POST, got $plan")
                assertEquals(name, normalize(expected!!), normalize(JSONArray(post.records)))
            }
        }
    }

    private fun assertWriteFixture(name: String) {
        val fixture = ContractFixtureLoader.json(name)
        assertWrite(name, fixture.getJSONObject("input"), fixture.getJSONObject("expect"))
    }

    private fun assertWriteCases(name: String) {
        val cases = ContractFixtureLoader.cases(name)
        assertTrue(cases.length() > 0)
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            assertWrite("$name/${c.getString("id")}", c.getJSONObject("input"), c.getJSONObject("expect"))
        }
    }

    @Test
    fun allBookmarkWriteFixturesMatch() {
        assertWriteFixture("bookmarks-write-add")
        assertWriteFixture("bookmarks-write-add-no-mobile")
        assertWriteFixture("bookmarks-write-add-duplicate")
        assertWriteFixture("bookmarks-write-add-mobile-occupied")
        assertWriteCases("bookmarks-write-add-recovery")
        assertWriteCases("bookmarks-write-add-folder")
        assertWriteCases("bookmarks-write-move")
        assertWriteFixture("bookmarks-write-rename")
        assertWriteFixture("bookmarks-write-delete")
        assertWriteFixture("bookmarks-write-delete-parent-only")
        assertWriteFixture("bookmarks-write-delete-parent-unlisted")
        assertWriteFixture("bookmarks-write-delete-url-changed")
        assertWriteCases("bookmarks-write-delete-reserved")
        assertWriteCases("bookmarks-write-delete-recovery")
        assertWriteCases("bookmarks-write-readonly")
    }

    @Test
    fun bookmarksServiceRetriesOnceOn412AndEnforcesReadOnly() = runBlocking {
        val creds = TokenServerCreds("u", "https://sync.example.com", "h", "k".toByteArray(), Long.MAX_VALUE)
        val keys = SyncCrypto.KeyBundle(ByteArray(32) { 7 }, ByteArray(32) { 9 })
        val mobile = JSONObject()
            .put("id", "mobile")
            .put("type", "folder")
            .put("parentid", "places")
            .put("parentName", "")
            .put("title", "mobile")
            .put("children", JSONArray())
        fun bso(obj: JSONObject) = JSONObject()
            .put("id", obj.getString("id"))
            .put("payload", SyncCrypto.encryptBSO(obj.toString().toByteArray(Charsets.UTF_8), keys))

        val readOnlyFake = FakeHttpTransport().apply {
            enqueue(
                SyncHttpResponse(200, mapOf("x-last-modified" to "1.00"), JSONArray().put(bso(mobile)).toString().toByteArray()),
                SyncHttpResponse(404, emptyMap(), ByteArray(0)),
            )
        }
        try {
            BookmarksSyncService.add(SyncClient(creds, keys, emptyMap(), readOnlyFake), "https://x.example", "X")
            fail("expected BookmarksReadOnlyException")
        } catch (_: BookmarksReadOnlyException) {
        }

        val retryFake = FakeHttpTransport().apply {
            enqueue(
                SyncHttpResponse(200, mapOf("x-last-modified" to "10.00"), JSONArray().put(bso(mobile)).toString().toByteArray()),
                SyncHttpResponse(200, emptyMap(), """{"payload":"{\"storageVersion\":5,\"engines\":{\"bookmarks\":{\"version\":2}}}"}""".toByteArray()),
                SyncHttpResponse(412, mapOf("x-last-modified" to "11.00"), ByteArray(0)),
                SyncHttpResponse(200, mapOf("x-last-modified" to "11.00"), JSONArray().put(bso(mobile)).toString().toByteArray()),
                SyncHttpResponse(200, emptyMap(), """{"payload":"{\"storageVersion\":5,\"engines\":{\"bookmarks\":{\"version\":2}}}"}""".toByteArray()),
                SyncHttpResponse(200, mapOf("x-last-modified" to "12.00"), """{"success":["bmk1","mobile"],"failed":{}}""".toByteArray()),
            )
        }
        val res = BookmarksSyncService.add(
            client = SyncClient(creds, keys, emptyMap(), retryFake),
            url = "https://new.example",
            title = "New",
            id = "bmk1",
            now = 1_700_000_000_000L,
        )
        assertEquals(BookmarkSaveResult.SAVED, res)
        assertEquals("10.00", retryFake.requests[2].headers["X-If-Unmodified-Since"])
        assertEquals("11.00", retryFake.requests[5].headers["X-If-Unmodified-Since"])
    }
}
