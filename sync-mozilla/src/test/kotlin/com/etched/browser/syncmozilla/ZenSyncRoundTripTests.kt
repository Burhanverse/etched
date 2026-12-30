// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.syncmozilla

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Stateful fake Firefox Sync server enforcing `X-If-Unmodified-Since` and encrypted BSO
 * storage to verify pull -> edit in Etched -> push -> re-pull round trips without data loss.
 */
class ZenSyncRoundTripTests {
    private val creds = TokenServerCreds(
        uid = "uid-rt",
        apiEndpoint = "https://sync.example.com",
        hawkID = "hid",
        hawkKey = "hkey".toByteArray(Charsets.UTF_8),
        expiresAtMillis = Long.MAX_VALUE,
    )
    private val keys = SyncCrypto.KeyBundle(ByteArray(32) { 7 }, ByteArray(32) { 9 })

    private class FakeSyncServer(
        private val keys: SyncCrypto.KeyBundle,
        private val metaGlobalPayload: String,
    ) : SyncHttpTransport {
        val collections = linkedMapOf<String, LinkedHashMap<String, JSONObject>>()
        val lastModifiedByCol = linkedMapOf<String, Long>()
        val requests = mutableListOf<SyncHttpRequest>()
        private var clock = 170000000000L

        fun seed(collection: String, vararg records: JSONObject) {
            val map = collections.getOrPut(collection) { linkedMapOf() }
            for (rec in records) {
                val id = rec.getString("id")
                val payload = SyncCrypto.encryptBSO(rec.toString().toByteArray(Charsets.UTF_8), keys)
                map[id] = JSONObject().put("id", id).put("payload", payload)
            }
            lastModifiedByCol[collection] = ++clock
        }

        fun decrypted(collection: String, id: String): JSONObject {
            val bso = collections[collection]?.get(id) ?: error("Missing $collection/$id")
            val plain = SyncCrypto.decryptBSO(bso.getString("payload"), keys)
            return JSONObject(String(plain, Charsets.UTF_8))
        }

        override fun execute(request: SyncHttpRequest): SyncHttpResponse {
            requests += request
            val path = request.url.path.trimEnd('/')
            val query = request.url.query.orEmpty()
            return when {
                request.method == "GET" && path == "/storage/meta/global" -> {
                    SyncHttpResponse(
                        200,
                        emptyMap(),
                        JSONObject().put("payload", metaGlobalPayload).toString().toByteArray(Charsets.UTF_8),
                    )
                }
                request.method == "GET" && path == "/info/collections" -> {
                    val info = JSONObject()
                    lastModifiedByCol.forEach { (k, v) -> info.put(k, v / 100.0) }
                    SyncHttpResponse(200, emptyMap(), info.toString().toByteArray(Charsets.UTF_8))
                }
                request.method == "GET" && path.startsWith("/storage/") -> {
                    val col = path.removePrefix("/storage/")
                    val arr = JSONArray()
                    collections[col]?.values?.forEach { arr.put(it) }
                    val lm = formatTs(lastModifiedByCol[col] ?: 0L)
                    SyncHttpResponse(200, mapOf("x-last-modified" to lm), arr.toString().toByteArray(Charsets.UTF_8))
                }
                request.method == "POST" && path.startsWith("/storage/") -> {
                    val col = path.removePrefix("/storage/")
                    val currentLm = formatTs(lastModifiedByCol[col] ?: 0L)
                    val ifUnmod = request.headers["X-If-Unmodified-Since"]
                    if (ifUnmod != null && ifUnmod != currentLm) {
                        return SyncHttpResponse(412, mapOf("x-last-modified" to currentLm), ByteArray(0))
                    }
                    val map = collections.getOrPut(col) { linkedMapOf() }
                    val arr = JSONArray(String(request.body ?: ByteArray(0), Charsets.UTF_8))
                    val success = JSONArray()
                    for (i in 0 until arr.length()) {
                        val item = arr.getJSONObject(i)
                        val id = item.getString("id")
                        map[id] = JSONObject().put("id", id).put("payload", item.getString("payload"))
                        success.put(id)
                    }
                    lastModifiedByCol[col] = ++clock
                    val nextLm = formatTs(clock)
                    val body = JSONObject().put("success", success).put("failed", JSONObject())
                    SyncHttpResponse(200, mapOf("x-last-modified" to nextLm), body.toString().toByteArray(Charsets.UTF_8))
                }
                else -> SyncHttpResponse(404, emptyMap(), "unexpected $path?$query".toByteArray(Charsets.UTF_8))
            }
        }

        private fun formatTs(v: Long): String = "%.2f".format(v / 100.0)
    }

    private fun seedRichSpaces(server: FakeSyncServer) {
        server.seed(
            "prefs",
            JSONObject()
                .put("id", "prefs")
                .put(
                    "value",
                    JSONObject()
                        .put(SpacesSyncService.NORMAL_TABS_PREF_KEY, true)
                        .put(SpacesSyncService.SEPARATE_ESSENTIALS_PREF_KEY, true),
                ),
        )

        val multiStopTheme = JSONObject()
            .put("type", "gradient")
            .put("opacity", 0.72)
            .put("rotation", 135.0)
            .put("texture", 0.25)
            .put("unknownThemeField", "keep-theme")
            .put(
                "gradientColors",
                JSONArray()
                    .put(JSONObject().put("c", JSONArray().put(12).put(34).put(56)).put("isCustom", true).put("algorithm", "analogous"))
                    .put(JSONObject().put("c", JSONArray().put(78).put(90).put(112)).put("isCustom", false))
                    .put(JSONObject().put("c", JSONArray().put(200).put(210).put(220)).put("stop", 0.9)),
            )

        val containerRec = JSONObject()
            .put("id", "cont-work")
            .put("kind", "container")
            .put("unknownTop", "cont-top")
            .put("data", JSONObject().put("name", "Work").put("color", "blue").put("icon", "briefcase").put("userContextId", 7))

        val spaceWork = JSONObject()
            .put("id", "sp-work")
            .put("kind", "space")
            .put("unknownTop", "sp-top")
            .put(
                "data",
                JSONObject()
                    .put("uuid", "sp-work")
                    .put("name", "Work")
                    .put("icon", "briefcase")
                    .put("containerGuid", "cont-work")
                    .put("theme", multiStopTheme)
                    .put("unknownSpaceField", 99)
                    .put("children", JSONArray().put("f-normal").put("f-live").put("split-3").put("t-pinned").put("t-normal")),
            )

        val normalFolder = JSONObject()
            .put("id", "f-normal")
            .put("kind", "folder")
            .put("unknownTop", "fn-top")
            .put(
                "data",
                JSONObject()
                    .put("folderId", "f-normal")
                    .put("name", "Docs")
                    .put("workspaceUuid", "sp-work")
                    .put("unknownFolderField", "keep-fn")
                    .put("children", JSONArray().put("t-in-folder")),
            )

        val liveFolder = JSONObject()
            .put("id", "f-live")
            .put("kind", "folder")
            .put("unknownTop", "fl-top")
            .put(
                "data",
                JSONObject()
                    .put("folderId", "f-live")
                    .put("name", "Releases")
                    .put("workspaceUuid", "sp-work")
                    .put("live", JSONObject().put("type", "github").put("state", JSONObject().put("url", "https://github.com/a/b").put("limit", 15)))
                    .put("children", JSONArray().put("live-item-1")),
            )

        val split3 = JSONObject()
            .put("id", "split-3")
            .put("kind", "split")
            .put("unknownTop", "split-top")
            .put(
                "data",
                JSONObject()
                    .put("splitId", "split-3")
                    .put("gridType", "3-pane-grid")
                    .put("workspaceUuid", "sp-work")
                    .put("pinned", true)
                    .put("unknownSplitField", "preserve-me")
                    .put("tabs", JSONArray().put("t-s1").put("t-s2").put("t-s3")),
            )

        fun tab(id: String, url: String, title: String, pinned: Boolean, essential: Boolean = false, folderId: String? = null, container: String? = "cont-work"): JSONObject =
            JSONObject()
                .put("id", id)
                .put("kind", "tab")
                .put("unknownTop", "top-$id")
                .put(
                    "data",
                    JSONObject()
                        .put("tabId", id)
                        .put("url", url)
                        .put("title", title)
                        .put("pinned", pinned)
                        .put("essential", essential)
                        .put("workspaceUuid", "sp-work")
                        .put("folderId", folderId ?: JSONObject.NULL)
                        .put("containerGuid", container ?: JSONObject.NULL)
                        .put("defaultContainer", container == null)
                        .put("unknownTabField", "u-$id"),
                )

        val layout = JSONObject()
            .put("id", "layout")
            .put("kind", "layout")
            .put("unknownTop", "lay-top")
            .put(
                "data",
                JSONObject()
                    .put("spaces", JSONArray().put("sp-work"))
                    .put(
                        "essentials",
                        JSONObject()
                            .put("default", JSONArray().put("t-ess-def"))
                            .put("cont-work", JSONArray().put("t-ess-work")),
                    )
                    .put("unknownLayoutField", true),
            )

        server.seed(
            "spaces",
            containerRec,
            spaceWork,
            normalFolder,
            liveFolder,
            split3,
            tab("t-pinned", "https://pinned.example", "Pinned", pinned = true),
            tab("t-in-folder", "https://folder.example", "InFolder", pinned = true, folderId = "f-normal"),
            tab("t-normal", "https://normal.example", "Normal", pinned = false),
            tab("t-s1", "https://s1.example", "S1", pinned = true),
            tab("t-s2", "https://s2.example", "S2", pinned = true),
            tab("t-s3", "https://s3.example", "S3", pinned = true),
            tab("t-ess-def", "https://ess-def.example", "EssDef", pinned = true, essential = true, container = null),
            tab("t-ess-work", "https://ess-work.example", "EssWork", pinned = true, essential = true, container = "cont-work"),
            layout,
        )
    }

    @Test
    fun spacesRoundTripPreservesMultiPaneSplitsGradientsContainersEssentialsLiveFoldersAndUnknownFields() = runBlocking {
        val server = FakeSyncServer(keys, """{"storageVersion":5,"engines":{"spaces":{"version":3},"bookmarks":{"version":2}}}""")
        seedRichSpaces(server)
        val client = SyncClient(creds, keys, emptyMap(), server)

        // 1. Pull
        val initial = SpacesSyncService.loadSnapshotWithStats(client)
        assertEquals(1, initial.snapshot.spaces.size)
        assertEquals(1, initial.skippedKinds) // container record
        assertTrue(initial.snapshot.isContainerSpecific)
        assertEquals(1, initial.snapshot.essentialsFor(initial.snapshot.spaces[0]).size)

        // 2. Rename pinned tab, split tab, essential tab; Move pinned tab into folder; Reorder inside space; Pin normal tab
        SpacesSyncService.renameTab(client, "t-pinned", "Renamed Pinned")
        SpacesSyncService.renameTab(client, "t-s2", "Renamed Split 2")
        SpacesSyncService.renameTab(client, "t-ess-work", "Renamed Ess")
        assertTrue(SpacesSyncService.moveTab(client, "t-pinned", "sp-work", "f-normal"))
        assertTrue(SpacesSyncService.reorderItem(client, "sp-work", null, "split-3", 0))
        assertTrue(SpacesSyncService.pinTab(client, "t-normal", "sp-work"))

        // 3. Re-pull and verify zero loss of complex/unmapped structures
        val after = SpacesSyncService.loadSnapshot(client)
        val sp = after.spaces[0]
        assertEquals(3, sp.themeColors.size)
        assertEquals("cont-work", sp.containerGuid)
        assertTrue(after.isContainerSpecific)
        assertEquals("Renamed Ess", after.essentials["cont-work"]?.single()?.staticLabel)
        assertEquals("EssDef", after.essentials["default"]?.single()?.displayTitle)

        // Raw server record assertions for unknown & unmapped fields
        val rawSpace = server.decrypted("spaces", "sp-work")
        assertEquals("sp-top", rawSpace.getString("unknownTop"))
        val rawSpaceData = rawSpace.getJSONObject("data")
        assertEquals(99, rawSpaceData.getInt("unknownSpaceField"))
        val rawTheme = rawTheme(rawSpaceData)
        assertEquals("keep-theme", rawTheme.getString("unknownThemeField"))
        assertEquals(3, rawTheme.getJSONArray("gradientColors").length())
        assertEquals("split-3", rawSpaceData.getJSONArray("children").getString(0))

        val rawSplit = server.decrypted("spaces", "split-3")
        assertEquals("split-top", rawSplit.getString("unknownTop"))
        assertEquals("3-pane-grid", rawSplit.getJSONObject("data").getString("gridType"))
        assertEquals("preserve-me", rawSplit.getJSONObject("data").getString("unknownSplitField"))
        assertEquals(3, rawSplit.getJSONObject("data").getJSONArray("tabs").length())

        val rawLive = server.decrypted("spaces", "f-live")
        assertEquals("fl-top", rawLive.getString("unknownTop"))
        assertEquals(15, rawLive.getJSONObject("data").getJSONObject("live").getJSONObject("state").getInt("limit"))
        assertEquals("live-item-1", rawLive.getJSONObject("data").getJSONArray("children").getString(0))

        val rawContainer = server.decrypted("spaces", "cont-work")
        assertEquals("cont-top", rawContainer.getString("unknownTop"))
        assertEquals(7, rawContainer.getJSONObject("data").getInt("userContextId"))

        val rawLayout = server.decrypted("spaces", "layout")
        assertTrue(rawLayout.getJSONObject("data").getBoolean("unknownLayoutField"))
        assertEquals("t-ess-work", rawLayout.getJSONObject("data").getJSONObject("essentials").getJSONArray("cont-work").getString(0))

        val rawRenamedSplitTab = server.decrypted("spaces", "t-s2")
        assertEquals("top-t-s2", rawRenamedSplitTab.getString("unknownTop"))
        assertEquals("u-t-s2", rawRenamedSplitTab.getJSONObject("data").getString("unknownTabField"))
        assertEquals("Renamed Split 2", rawRenamedSplitTab.getJSONObject("data").getString("staticLabel"))
    }

    private fun rawTheme(spaceData: JSONObject): JSONObject = spaceData.getJSONObject("theme")

    @Test
    fun unsafeMovesPinsAndReordersAreBlockedWithoutPosting() = runBlocking {
        val server = FakeSyncServer(keys, """{"storageVersion":5,"engines":{"spaces":{"version":3}}}""")
        seedRichSpaces(server)
        val client = SyncClient(creds, keys, emptyMap(), server)
        val beforePosts = server.requests.count { it.method == "POST" }
        assertEquals(0, beforePosts)

        suspend fun expectBlocked(block: suspend () -> Unit) {
            try {
                block()
                fail("expected SyncError.Conflict")
            } catch (_: SyncError.Conflict) {
                // expected
            }
        }

        expectBlocked { SpacesSyncService.moveTab(client, "t-s1", "sp-work", "f-normal") }
        expectBlocked { SpacesSyncService.pinTab(client, "t-s1", "sp-work") }
        expectBlocked { SpacesSyncService.reorderItem(client, "sp-work", null, "t-s1", 0) }
        expectBlocked { SpacesSyncService.moveTab(client, "t-ess-work", "sp-work", "f-normal") }
        expectBlocked { SpacesSyncService.pinTab(client, "t-ess-work", "sp-work") }
        expectBlocked { SpacesSyncService.reorderItem(client, "sp-work", null, "t-ess-work", 0) }
        expectBlocked { SpacesSyncService.moveTab(client, "t-pinned", "sp-work", "f-live") }
        expectBlocked { SpacesSyncService.reorderItem(client, "sp-work", "f-live", "live-item-1", 0) }

        assertEquals(0, server.requests.count { it.method == "POST" })
    }

    @Test
    fun bookmarksRoundTripPreservesSeparatorsQueriesAndUnknownFields() = runBlocking {
        val server = FakeSyncServer(keys, """{"storageVersion":5,"engines":{"bookmarks":{"version":2}}}""")
        server.seed(
            "bookmarks",
            JSONObject()
                .put("id", "places")
                .put("type", "folder")
                .put("title", "")
                .put("children", JSONArray().put("toolbar").put("menu").put("mobile").put("unfiled")),
            JSONObject()
                .put("id", "toolbar")
                .put("type", "folder")
                .put("parentid", "places")
                .put("parentName", "")
                .put("title", "toolbar")
                .put("extraFolderField", "keep-tb")
                .put("children", JSONArray().put("b1").put("sep1").put("q1").put("b2")),
            JSONObject()
                .put("id", "mobile")
                .put("type", "folder")
                .put("parentid", "places")
                .put("parentName", "")
                .put("title", "mobile")
                .put("children", JSONArray().put("f-dest")),
            JSONObject()
                .put("id", "f-dest")
                .put("type", "folder")
                .put("parentid", "mobile")
                .put("parentName", "mobile")
                .put("title", "Saved")
                .put("children", JSONArray()),
            JSONObject()
                .put("id", "b1")
                .put("type", "bookmark")
                .put("parentid", "toolbar")
                .put("parentName", "toolbar")
                .put("title", "One")
                .put("bmkUri", "https://one.example")
                .put("tags", JSONArray().put("t1"))
                .put("keyword", "kw1")
                .put("loadInSidebar", false)
                .put("charset", "UTF-8")
                .put("extraBmk", "keep-b1"),
            JSONObject()
                .put("id", "sep1")
                .put("type", "separator")
                .put("parentid", "toolbar")
                .put("parentName", "toolbar")
                .put("pos", 1),
            JSONObject()
                .put("id", "q1")
                .put("type", "query")
                .put("parentid", "toolbar")
                .put("parentName", "toolbar")
                .put("title", "Recent")
                .put("bmkUri", "place:sort=8"),
            JSONObject()
                .put("id", "b2")
                .put("type", "bookmark")
                .put("parentid", "toolbar")
                .put("parentName", "toolbar")
                .put("title", "Two")
                .put("bmkUri", "https://two.example"),
        )
        val client = SyncClient(creds, keys, emptyMap(), server)

        BookmarksSyncService.rename(client, "b1", "One Renamed")
        BookmarksSyncService.move(client, "b2", "toolbar", BookmarkMovePlacement.Before("b1"))
        BookmarksSyncService.move(client, "b1", "f-dest", BookmarkMovePlacement.End)

        val fetched = BookmarksSyncService.fetchTree(client)
        assertTrue(fetched.writable)

        val rawToolbar = server.decrypted("bookmarks", "toolbar")
        assertEquals("keep-tb", rawToolbar.getString("extraFolderField"))
        val tbChildren = (0 until rawToolbar.getJSONArray("children").length()).map { rawToolbar.getJSONArray("children").getString(it) }
        assertEquals(listOf("b2", "sep1", "q1"), tbChildren)

        val rawB1 = server.decrypted("bookmarks", "b1")
        assertEquals("One Renamed", rawB1.getString("title"))
        assertEquals("f-dest", rawB1.getString("parentid"))
        assertEquals("keep-b1", rawB1.getString("extraBmk"))
        assertEquals("kw1", rawB1.getString("keyword"))
        assertEquals("UTF-8", rawB1.getString("charset"))
        assertFalse(rawB1.getBoolean("loadInSidebar"))
        assertEquals("t1", rawB1.getJSONArray("tags").getString(0))

        val rawSep = server.decrypted("bookmarks", "sep1")
        assertEquals("separator", rawSep.getString("type"))
        assertEquals(1, rawSep.getInt("pos"))

        val rawQuery = server.decrypted("bookmarks", "q1")
        assertEquals("query", rawQuery.getString("type"))
    }

    @Test
    fun readOnlyAuditIsGetOnlyAndContainsNoUrlsOrSecrets() = runBlocking {
        val server = FakeSyncServer(keys, """{"storageVersion":5,"engines":{"spaces":{"version":3},"bookmarks":{"version":2}}}""")
        seedRichSpaces(server)
        val client = SyncClient(creds, keys, emptyMap(), server)

        val audit = ZenSyncReadOnlyAudit.run(client)
        assertTrue(server.requests.all { it.method == "GET" })
        assertEquals(1, audit.getJSONObject("spacesRaw").getInt("spaces"))
        assertEquals(1, audit.getJSONObject("spacesRaw").getInt("splits3PlusPane"))
        assertEquals(1, audit.getJSONObject("spacesDecoded").getInt("spaces"))
        assertEquals(1, audit.getJSONObject("spacesDecoded").getInt("splits"))

        val text = audit.toString()
        assertFalse(text.contains("https://"))
        assertFalse(text.contains("example"))
        assertFalse(text.contains("uid-rt"))
    }
}
