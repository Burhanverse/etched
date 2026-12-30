// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.syncmozilla

import com.etched.browser.browser.SpacesStore
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.TabRecord
import org.json.JSONArray
import org.json.JSONObject

/**
 * Strictly GET-only diagnostic audit comparing raw Firefox Sync records against Etched's
 * decoded snapshot, bookmark tree, and mapper summary. Emits counts and schema flags only —
 * never URLs, titles, emails, UIDs, tokens, or keys.
 */
object ZenSyncReadOnlyAudit {
    suspend fun run(
        client: SyncClient,
        spacesStore: SpacesStore? = null,
        existingTabs: List<TabRecord> = emptyList(),
    ): JSONObject {
        val collections = client.infoCollections()
        val metaRaw = runCatching { client.metaGlobalPayload() }.getOrNull()
        val metaObj = metaRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
        val enginesObj = metaObj?.optJSONObject("engines")
        val spacesMetaVersion = enginesObj?.optJSONObject("spaces")?.opt("version")
        val bookmarksMetaVersion = enginesObj?.optJSONObject("bookmarks")?.opt("version")

        val prefsRecords = runCatching { client.getRecords(SpacesSyncService.PREFS_COLLECTION) }.getOrElse { emptyList() }
        var prefNormalTabs: Boolean? = null
        var prefSeparateEssentials: Boolean? = null
        var zenPrefKeyCount = 0
        for (rec in prefsRecords) {
            val plain = runCatching { client.decryptRecord(SpacesSyncService.PREFS_COLLECTION, rec) }.getOrNull() ?: continue
            val values = plain.optJSONObject("value") ?: continue
            for (k in values.keys()) {
                if (k.startsWith("zen.")) zenPrefKeyCount++
                if (k == SpacesSyncService.NORMAL_TABS_PREF_KEY) {
                    prefNormalTabs = SpacesSyncService.parsePrefBool(values.opt(k))
                }
                if (k == SpacesSyncService.SEPARATE_ESSENTIALS_PREF_KEY) {
                    prefSeparateEssentials = SpacesSyncService.parsePrefBool(values.opt(k))
                }
            }
        }

        val rawSpaceRecords = client.getRecords(SpacesSyncService.COLLECTION)

        var spDecryptFail = 0
        var spDeleted = 0
        var spSpaces = 0
        var spTabs = 0
        var spTabsNormal = 0
        var spTabsEssential = 0
        var spTabsLocalUrl = 0
        var spFolders = 0
        var spLiveFolders = 0
        var spSplits2 = 0
        var spSplits3Plus = 0
        var spContainers = 0
        var spLayouts = 0
        var spUnknownKinds = 0
        var spLayoutEssentialIds = 0
        var spLayoutEssentialBuckets = 0

        for (rec in rawSpaceRecords) {
            val id = rec.optString("id")
            if (id.isEmpty()) continue
            val plain = try {
                client.decryptRecord(SpacesSyncService.COLLECTION, rec)
            } catch (_: Exception) {
                spDecryptFail++
                continue
            }
            if ((plain.opt("deleted") as? Boolean) == true) {
                spDeleted++
                continue
            }
            val kind = plain.optString("kind")
            val data = plain.optJSONObject("data")
            when (kind) {
                "space" -> spSpaces++
                "tab" -> {
                    spTabs++
                    if (data != null) {
                        if (ZenSpaces.parseFlag(data, "pinned") == false) spTabsNormal++
                        if (ZenSpaces.parseFlag(data, "essential") == true) spTabsEssential++
                        val u = ZenSpaces.optStringOrNull(data, "url").orEmpty()
                        if (u.isNotEmpty() && ZenSpaces.isLocalUrl(u)) spTabsLocalUrl++
                    }
                }
                "folder" -> {
                    spFolders++
                    if (data?.opt("live") is JSONObject) spLiveFolders++
                }
                "split" -> {
                    val count = data?.optJSONArray("tabs")?.length() ?: 0
                    if (count >= 3) spSplits3Plus++ else spSplits2++
                }
                "container" -> spContainers++
                "layout" -> {
                    spLayouts++
                    val ess = data?.optJSONObject("essentials")
                    if (ess != null) {
                        for (b in ess.keys()) {
                            spLayoutEssentialBuckets++
                            spLayoutEssentialIds += ess.optJSONArray(b)?.length() ?: 0
                        }
                    }
                }
                else -> spUnknownKinds++
            }
        }

        val snapshotLoad = SpacesSyncService.loadSnapshotWithStats(client)
        val snap = snapshotLoad.snapshot
        var decodedPinnedTabs = 0
        var decodedNormalTabs = 0
        var decodedFolders = 0
        var decodedLiveFolders = 0
        var decodedSplits = 0
        fun countFolders(list: List<ZenSpaces.ZenFolder>) {
            for (f in list) {
                decodedFolders++
                if (f.live != null) decodedLiveFolders++
                decodedPinnedTabs += f.tabs.size
                countFolders(f.subfolders.orEmpty())
            }
        }
        for (sp in snap.spaces) {
            for (item in sp.pinned) {
                when (item) {
                    is ZenSpaces.ZenItem.Tab -> decodedPinnedTabs++
                    is ZenSpaces.ZenItem.Folder -> countFolders(listOf(item.folder))
                    is ZenSpaces.ZenItem.Split -> decodedSplits++
                }
            }
            for (item in sp.tabs) {
                when (item) {
                    is ZenSpaces.ZenItem.Tab -> decodedNormalTabs++
                    is ZenSpaces.ZenItem.Folder -> countFolders(listOf(item.folder))
                    is ZenSpaces.ZenItem.Split -> decodedSplits++
                }
            }
        }

        val rawBookmarkRecords = client.getRecords(BookmarksSyncService.COLLECTION)
        var bmDecryptFail = 0
        var bmDeleted = 0
        val bmRawByType = linkedMapOf<String, Int>()
        val bmDroppedByReason = linkedMapOf<String, Int>()
        val bmKeptList = mutableListOf<ZenBookmarkRecord>()
        for (rec in rawBookmarkRecords) {
            val plain = try {
                client.decryptRecord(BookmarksSyncService.COLLECTION, rec, requirePayload = true)
            } catch (_: Exception) {
                bmDecryptFail++
                continue
            }
            if ((plain.opt("deleted") as? Boolean) == true) {
                bmDeleted++
                continue
            }
            val type = (plain.opt("type") as? String) ?: "<missing>"
            bmRawByType[type] = (bmRawByType[type] ?: 0) + 1
            when (val dec = ZenBookmarksDecoder.decode(plain)) {
                is ZenBookmarkDecode.Kept -> bmKeptList += dec.record
                is ZenBookmarkDecode.Dropped -> {
                    val key = dec.reason.name
                    bmDroppedByReason[key] = (bmDroppedByReason[key] ?: 0) + 1
                }
            }
        }
        val bmTree = ZenBookmarksTree.buildFrom(bmKeptList)
        var treeFolders = 0
        var treeBookmarks = 0
        var treeSeparators = 0
        fun walkTree(nodes: List<BookmarkNode>) {
            for (n in nodes) {
                when (n.kind) {
                    BookmarkNodeKind.FOLDER -> treeFolders++
                    BookmarkNodeKind.BOOKMARK -> treeBookmarks++
                    BookmarkNodeKind.SEPARATOR -> treeSeparators++
                }
                walkTree(n.children)
            }
        }
        walkTree(bmTree)

        val mapperSummary = spacesStore?.let { store ->
            ZenEtchedMapper.mergeNonDestructive(
                snapshot = snap,
                spacesStore = store,
                existingTabs = existingTabs,
                profileId = DEFAULT_PROFILE_ID,
            )
        }

        return JSONObject()
            .put("collectionNames", JSONArray(collections.keys.sorted()))
            .put("metaSpacesVersion", spacesMetaVersion ?: JSONObject.NULL)
            .put("metaBookmarksVersion", bookmarksMetaVersion ?: JSONObject.NULL)
            .put(
                "prefs",
                JSONObject()
                    .put("recordCount", prefsRecords.size)
                    .put("zenPrefKeyCount", zenPrefKeyCount)
                    .put("normalTabs", prefNormalTabs ?: JSONObject.NULL)
                    .put("separateEssentials", prefSeparateEssentials ?: JSONObject.NULL),
            )
            .put(
                "spacesRaw",
                JSONObject()
                    .put("totalRecords", rawSpaceRecords.size)
                    .put("decryptFail", spDecryptFail)
                    .put("deleted", spDeleted)
                    .put("spaces", spSpaces)
                    .put("tabs", spTabs)
                    .put("tabsNormal", spTabsNormal)
                    .put("tabsEssential", spTabsEssential)
                    .put("tabsLocalUrl", spTabsLocalUrl)
                    .put("folders", spFolders)
                    .put("liveFolders", spLiveFolders)
                    .put("splits2Pane", spSplits2)
                    .put("splits3PlusPane", spSplits3Plus)
                    .put("containers", spContainers)
                    .put("layouts", spLayouts)
                    .put("layoutEssentialBuckets", spLayoutEssentialBuckets)
                    .put("layoutEssentialIds", spLayoutEssentialIds)
                    .put("unknownKinds", spUnknownKinds),
            )
            .put(
                "spacesDecoded",
                JSONObject()
                    .put("spaces", snap.spaces.size)
                    .put("pinnedTabs", decodedPinnedTabs)
                    .put("normalTabs", decodedNormalTabs)
                    .put("folders", decodedFolders)
                    .put("liveFolders", decodedLiveFolders)
                    .put("splits", decodedSplits)
                    .put("essentialsBuckets", snap.essentials.size)
                    .put("essentialsTotal", snap.essentials.values.sumOf { it.size })
                    .put("skippedKinds", snapshotLoad.skippedKinds)
                    .put("gatedNormalItems", snapshotLoad.gatedNormalItems)
                    .put("normalTabsCapability", snap.normalTabsCapability.name),
            )
            .put(
                "bookmarksRaw",
                JSONObject()
                    .put("totalRecords", rawBookmarkRecords.size)
                    .put("decryptFail", bmDecryptFail)
                    .put("deleted", bmDeleted)
                    .put("byType", JSONObject(bmRawByType))
                    .put("droppedByReason", JSONObject(bmDroppedByReason))
                    .put("keptTotal", bmKeptList.size),
            )
            .put(
                "bookmarksTree",
                JSONObject()
                    .put("visibleRoots", bmTree.size)
                    .put("folders", treeFolders)
                    .put("bookmarks", treeBookmarks)
                    .put("separators", treeSeparators),
            )
            .apply {
                if (mapperSummary != null) {
                    put(
                        "mapperSummary",
                        JSONObject()
                            .put("spacesAdded", mapperSummary.spacesAdded)
                            .put("foldersAdded", mapperSummary.foldersAdded)
                            .put("essentialsAdded", mapperSummary.essentialsAdded)
                            .put("tabsToOpen", mapperSummary.tabsToOpen.size)
                            .put("skippedSplits", mapperSummary.skippedSplits)
                            .put("liveFoldersPreserved", mapperSummary.liveFoldersPreserved),
                    )
                }
            }
    }
}
