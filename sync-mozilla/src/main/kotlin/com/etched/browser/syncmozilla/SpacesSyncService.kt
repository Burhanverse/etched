// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale

/**
 * Read path and contract helpers for Zen's `spaces` Sync collection (SPEC §2–§3, §7, §7.4, §7.5).
 * Writes are added in the opt-in conflict-safe write layer.
 */
object SpacesSyncService {
    const val COLLECTION = "spaces"
    const val PREFS_COLLECTION = "prefs"
    const val NORMAL_TABS_PREF_KEY = "zen.spaces-sync.normal-tabs"
    const val SEPARATE_ESSENTIALS_PREF_KEY = "zen.workspaces.separate-essentials"
    const val SUPPORTED_SPACES_ENGINE_VERSION = 3

    internal data class SyncedPrefs(
        val normalTabs: Boolean = true,
        val separateEssentials: Boolean? = null,
        val normalTabsCapability: ZenSpaces.NormalTabsCapability = ZenSpaces.NormalTabsCapability.ABSENT,
    )

    data class SnapshotLoadResult(
        val snapshot: ZenSpaces.ZenSnapshot,
        val recordCount: Int,
        val decryptFailures: Int,
        val skippedKinds: Int,
        val gatedNormalItems: Int,
    )

    suspend fun loadSnapshot(client: SyncClient): ZenSpaces.ZenSnapshot =
        loadSnapshotWithStats(client).snapshot

    suspend fun loadSnapshotWithStats(client: SyncClient): SnapshotLoadResult = withContext(Dispatchers.IO) {
        val prefs = syncedPrefs(client)
        val spaceRecords = client.getRecords(COLLECTION)

        val spacesById = linkedMapOf<String, ZenSpaces.ZenSpaceRecord>()
        val tabsById = linkedMapOf<String, ZenSpaces.ZenTabRecord>()
        val foldersById = linkedMapOf<String, ZenSpaces.ZenFolderRecord>()
        val splitsById = linkedMapOf<String, ZenSpaces.ZenSplitRecord>()
        var layout: ZenSpaces.ZenLayoutRecord? = null
        var decryptFailures = 0
        var skippedKinds = 0
        var gatedNormalItems = 0
        var observedNormalItems = 0

        for (record in spaceRecords) {
            val id = record.optString("id")
            if (id.isEmpty()) continue
            val cleartext = try {
                client.decryptRecord(COLLECTION, record)
            } catch (_: Exception) {
                decryptFailures++
                continue
            }
            if ((cleartext.opt("deleted") as? Boolean) == true) continue
            when (val decoded = ZenSpaces.decode(id, cleartext)) {
                is ZenSpaces.DecodedRecord.Space -> spacesById[decoded.record.uuid] = decoded.record
                is ZenSpaces.DecodedRecord.Tab -> {
                    val tabRecord = decoded.record
                    if (tabRecord.pinned == false) observedNormalItems++
                    if (prefs.normalTabs || tabRecord.pinned != false) {
                        tabsById[tabRecord.tabId] = tabRecord
                    } else {
                        gatedNormalItems++
                    }
                }
                is ZenSpaces.DecodedRecord.Folder -> foldersById[decoded.record.folderId] = decoded.record
                is ZenSpaces.DecodedRecord.Split -> {
                    val splitRecord = decoded.record
                    if (splitRecord.pinned == false) observedNormalItems++
                    if (prefs.normalTabs || splitRecord.pinned != false) {
                        splitsById[splitRecord.splitId] = splitRecord
                    } else {
                        gatedNormalItems++
                    }
                }
                is ZenSpaces.DecodedRecord.Layout -> layout = decoded.record
                null -> skippedKinds++
            }
        }

        val order = layout?.spaces ?: emptyList()
        val seen = mutableSetOf<String>()
        val orderedIds = order.filter { spacesById.containsKey(it) && seen.add(it) }
        val unorderedIds = spacesById.keys.sorted().filter { !seen.contains(it) }

        val spaces = (orderedIds + unorderedIds).map { id ->
            makeSpace(spacesById.getValue(id), allTabs = tabsById, folders = foldersById, splits = splitsById)
        }
        val essentials = assembleEssentials(layout, tabsById)

        if (spaces.isEmpty() && decryptFailures > 0) {
            throw SyncError.Crypto("spaces: $decryptFailures records failed to decrypt")
        }

        val capability = if (
            prefs.normalTabsCapability == ZenSpaces.NormalTabsCapability.ABSENT &&
            observedNormalItems > 0
        ) {
            ZenSpaces.NormalTabsCapability.DISABLED
        } else {
            prefs.normalTabsCapability
        }

        SnapshotLoadResult(
            snapshot = ZenSpaces.ZenSnapshot(
                spaces = spaces,
                essentials = essentials,
                fetchedAtMillis = System.currentTimeMillis(),
                separateEssentialsPref = prefs.separateEssentials,
                normalTabsCapability = capability,
            ),
            recordCount = spaceRecords.size,
            decryptFailures = decryptFailures,
            skippedKinds = skippedKinds,
            gatedNormalItems = gatedNormalItems,
        )
    }

    internal fun syncedPrefs(client: SyncClient): SyncedPrefs {
        var prefs = SyncedPrefs()
        val records = try {
            client.getRecords(PREFS_COLLECTION)
        } catch (_: Exception) {
            return prefs
        }
        for (record in records) {
            val cleartext = try {
                client.decryptRecord(PREFS_COLLECTION, record)
            } catch (_: Exception) {
                continue
            }
            val values = cleartext.optJSONObject("value") ?: continue
            val derived = deriveNormalTabsCapability(values)
            if (derived != ZenSpaces.NormalTabsCapability.ABSENT) {
                prefs = prefs.copy(normalTabsCapability = derived)
            }
            parsePrefBool(values.opt(NORMAL_TABS_PREF_KEY))?.let { prefs = prefs.copy(normalTabs = it) }
            separateEssentialsPref(values)?.let { prefs = prefs.copy(separateEssentials = it) }
        }
        return prefs
    }

    internal fun separateEssentialsPref(values: JSONObject?): Boolean? {
        if (values == null || !values.has(SEPARATE_ESSENTIALS_PREF_KEY)) return null
        return parsePrefBool(values.opt(SEPARATE_ESSENTIALS_PREF_KEY)) ?: true
    }

    internal fun deriveNormalTabsCapability(values: JSONObject?): ZenSpaces.NormalTabsCapability = when {
        values == null -> ZenSpaces.NormalTabsCapability.ABSENT
        !values.has(NORMAL_TABS_PREF_KEY) -> ZenSpaces.NormalTabsCapability.ABSENT
        parsePrefBool(values.opt(NORMAL_TABS_PREF_KEY)) == true -> ZenSpaces.NormalTabsCapability.ENABLED
        else -> ZenSpaces.NormalTabsCapability.DISABLED
    }

    internal fun isTargetFolder(folderId: String?, data: JSONObject): Boolean =
        !folderId.isNullOrEmpty() && ZenSpaces.optStringOrNull(data, "folderId") == folderId

    internal fun parsePrefBool(raw: Any?): Boolean? = when (raw) {
        is Boolean -> raw
        is Number -> raw.toInt() != 0
        is String -> when (raw.lowercase(Locale.ROOT)) {
            "true", "1" -> true
            "false", "0" -> false
            else -> null
        }
        else -> null
    }

    fun metaGlobalAllowsWrites(payload: String?): Boolean {
        if (payload == null) return true
        val meta = try {
            JSONObject(payload)
        } catch (_: org.json.JSONException) {
            return false
        }
        fun number(raw: Any?): Double? = when (raw) {
            is Boolean -> null
            is Number -> raw.toDouble()
            else -> null
        }
        if (meta.has("storageVersion") && number(meta.opt("storageVersion")) != 5.0) return false
        if (!meta.has("engines")) return true
        val engines = meta.opt("engines") as? JSONObject ?: return false
        if (!engines.has("spaces")) return true
        val spaces = engines.opt("spaces") as? JSONObject ?: return false
        val version = number(spaces.opt("version")) ?: return false
        return version <= SUPPORTED_SPACES_ENGINE_VERSION
    }

    internal fun assembleEssentials(
        layout: ZenSpaces.ZenLayoutRecord?,
        allTabs: Map<String, ZenSpaces.ZenTabRecord>,
    ): Map<String, List<ZenSpaces.ZenTab>> {
        val byBucket = linkedMapOf<String, MutableList<ZenSpaces.ZenTab>>()
        val placed = mutableSetOf<String>()
        for ((bucket, ids) in layout?.essentials ?: emptyMap()) {
            val tabs = ids.mapNotNull { id ->
                val record = allTabs[id] ?: return@mapNotNull null
                if (record.essential != true) return@mapNotNull null
                makeTab(record)
            }
            if (tabs.isNotEmpty()) {
                byBucket.getOrPut(bucket) { mutableListOf() }.addAll(tabs)
                placed.addAll(tabs.map { it.id })
            }
        }
        val orphans = allTabs.values
            .filter { it.essential == true && !placed.contains(it.tabId) }
            .mapNotNull { makeTab(it) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        if (orphans.isNotEmpty()) {
            byBucket.getOrPut("default") { mutableListOf() }.addAll(orphans)
        }
        return byBucket
    }

    internal fun compareByStableTitle(a: ZenSpaces.ZenTab, b: ZenSpaces.ZenTab): Int {
        val la = a.title.lowercase(Locale.ROOT)
        val lb = b.title.lowercase(Locale.ROOT)
        if (la != lb) return la.compareTo(lb)
        return a.id.compareTo(b.id)
    }

    internal fun makeSpace(
        record: ZenSpaces.ZenSpaceRecord,
        allTabs: Map<String, ZenSpaces.ZenTabRecord>,
        folders: Map<String, ZenSpaces.ZenFolderRecord>,
        splits: Map<String, ZenSpaces.ZenSplitRecord> = emptyMap(),
    ): ZenSpaces.ZenSpace {
        val items = buildItems(
            ids = record.children ?: emptyList(),
            allTabs = allTabs,
            folders = folders,
            splits = splits,
            topLevel = true,
            depth = 0,
        )
        val pinnedItems = mutableListOf<ZenSpaces.ZenItem>()
        val normalItems = mutableListOf<ZenSpaces.ZenItem>()
        for (item in items) {
            val isNormal = when (item) {
                is ZenSpaces.ZenItem.Tab -> allTabs[item.tab.id]?.isNormalTab == true
                is ZenSpaces.ZenItem.Split -> splits[item.split.id]?.isNormalSplit == true
                else -> false
            }
            if (isNormal) normalItems.add(item) else pinnedItems.add(item)
        }
        val placedTabIds = buildSet {
            for (item in items) {
                when (item) {
                    is ZenSpaces.ZenItem.Tab -> add(item.tab.id)
                    is ZenSpaces.ZenItem.Folder -> item.folder.tabs.forEach { add(it.id) }
                    is ZenSpaces.ZenItem.Split -> item.split.tabs.forEach { add(it.id) }
                }
            }
        }
        val unplacedRecords = allTabs.values.filter {
            it.workspaceUuid == record.uuid && it.essential != true &&
                (it.folderId == null || !folders.containsKey(it.folderId)) &&
                !placedTabIds.contains(it.tabId) &&
                !ZenSpaces.isLocalUrl(it.url)
        }
        fun sortedTabItems(records: List<ZenSpaces.ZenTabRecord>): List<ZenSpaces.ZenItem> =
            records.mapNotNull(::makeTab)
                .sortedWith(::compareByStableTitle)
                .map(ZenSpaces.ZenItem::Tab)
        pinnedItems.addAll(sortedTabItems(unplacedRecords.filter { !it.isNormalTab }))
        normalItems.addAll(sortedTabItems(unplacedRecords.filter { it.isNormalTab }))

        return ZenSpaces.ZenSpace(
            id = record.uuid,
            name = record.name ?: "",
            icon = record.icon?.takeIf { it.isNotEmpty() },
            containerGuid = record.containerGuid,
            theme = record.theme,
            pinned = pinnedItems,
            tabs = normalItems,
        )
    }

    internal fun buildItems(
        ids: List<String>,
        allTabs: Map<String, ZenSpaces.ZenTabRecord>,
        folders: Map<String, ZenSpaces.ZenFolderRecord>,
        splits: Map<String, ZenSpaces.ZenSplitRecord> = emptyMap(),
        topLevel: Boolean,
        depth: Int,
    ): List<ZenSpaces.ZenItem> {
        if (depth >= 4) return emptyList()
        val items = mutableListOf<ZenSpaces.ZenItem>()
        for (id in ids) {
            val tabRecord = allTabs[id]
            if (tabRecord != null) {
                if (topLevel && tabRecord.folderId != null && folders.containsKey(tabRecord.folderId)) continue
                makeTab(tabRecord)?.let { items.add(ZenSpaces.ZenItem.Tab(it)) }
            } else {
                val folderRecord = folders[id]
                if (folderRecord != null) {
                    if (topLevel) {
                        val parent = folderRecord.parentFolderId
                        if (!parent.isNullOrEmpty() && folders.containsKey(parent)) continue
                    }
                    items.add(ZenSpaces.ZenItem.Folder(makeFolderTree(folderRecord, allTabs, folders, splits, depth)))
                } else {
                    val splitRecord = splits[id]
                    if (splitRecord != null) {
                        val members = (splitRecord.tabs ?: emptyList())
                            .mapNotNull { allTabs[it] }
                            .mapNotNull(::makeTab)
                        if (members.size >= 2) {
                            items.add(
                                ZenSpaces.ZenItem.Split(
                                    ZenSpaces.ZenSplit(
                                        id = splitRecord.splitId,
                                        gridType = splitRecord.gridType,
                                        tabs = members,
                                    ),
                                ),
                            )
                        }
                    }
                }
            }
        }
        return items
    }

    private fun makeFolderTree(
        folder: ZenSpaces.ZenFolderRecord,
        allTabs: Map<String, ZenSpaces.ZenTabRecord>,
        folders: Map<String, ZenSpaces.ZenFolderRecord>,
        splits: Map<String, ZenSpaces.ZenSplitRecord>,
        depth: Int,
    ): ZenSpaces.ZenFolder {
        val tabs = mutableListOf<ZenSpaces.ZenTab>()
        val subfolders = mutableListOf<ZenSpaces.ZenFolder>()
        val placed = mutableSetOf<String>()

        if (depth < 4) {
            for (childId in folder.children ?: emptyList()) {
                val tabRecord = allTabs[childId]
                val splitRecord = splits[childId]
                if (tabRecord != null) {
                    makeTab(tabRecord)?.let {
                        tabs.add(it)
                        placed.add(childId)
                    }
                } else if (splitRecord != null) {
                    for (memberId in splitRecord.tabs ?: emptyList()) {
                        if (placed.contains(memberId)) continue
                        val member = allTabs[memberId]?.let(::makeTab) ?: continue
                        tabs.add(member)
                        placed.add(memberId)
                    }
                } else {
                    val childFolder = folders[childId]
                    if (childFolder != null && childFolder.folderId != folder.folderId) {
                        subfolders.add(makeFolderTree(childFolder, allTabs, folders, splits, depth + 1))
                        placed.add(childId)
                    }
                }
            }
            folders.values
                .filter { it.parentFolderId == folder.folderId && !placed.contains(it.folderId) }
                .sortedBy { it.folderId }
                .forEach { subfolders.add(makeFolderTree(it, allTabs, folders, splits, depth + 1)) }
            allTabs.values
                .filter { it.folderId == folder.folderId && !placed.contains(it.tabId) }
                .mapNotNull(::makeTab)
                .sortedWith(::compareByStableTitle)
                .forEach(tabs::add)
        }

        return ZenSpaces.ZenFolder(
            id = folder.folderId,
            name = folder.name ?: "",
            icon = folder.icon?.takeIf { it.isNotEmpty() },
            tabs = tabs,
            subfolders = subfolders.takeIf { it.isNotEmpty() },
            live = folder.live,
        )
    }

    internal fun makeTab(record: ZenSpaces.ZenTabRecord): ZenSpaces.ZenTab? {
        val rawURL = record.url.trim()
        if (rawURL.isEmpty()) return null
        if (!hasScheme(rawURL)) return null
        return ZenSpaces.ZenTab(
            id = record.tabId,
            url = rawURL,
            title = record.title ?: "",
            iconURL = null,
            icon = record.icon,
            hasStaticIcon = record.hasStaticIcon,
            staticLabel = normalizedStaticLabel(record.staticLabel),
        )
    }

    internal fun hasScheme(urlString: String): Boolean = runCatching {
        val uri = URI(urlString)
        !uri.scheme.isNullOrEmpty()
    }.getOrDefault(false)

    internal fun normalizedStaticLabel(raw: String?): String? =
        raw?.trim()?.ifEmpty { null }

    suspend fun addTab(
        client: SyncClient,
        url: String,
        title: String,
        spaceId: String,
        folderId: String? = null,
        kind: ZenSaveKind = ZenSaveKind.PINNED,
    ): ZenAddTabOutcome = SpacesSyncEdits.addTabSafe(client, url, title, spaceId, folderId, kind)

    suspend fun deleteTab(client: SyncClient, id: String): String? =
        SpacesSyncEdits.deleteTabSafe(client, id)

    suspend fun renameTab(client: SyncClient, id: String, label: String?) =
        SpacesSyncEdits.renameTabSafe(client, id, label)

    suspend fun moveTab(client: SyncClient, id: String, spaceId: String, folderId: String?): Boolean =
        SpacesSyncEdits.moveTabSafe(client, id, spaceId, folderId)

    suspend fun pinTab(client: SyncClient, id: String, spaceId: String): Boolean =
        SpacesSyncEdits.pinTabSafe(client, id, spaceId)

    suspend fun reorderItem(
        client: SyncClient,
        spaceId: String,
        folderId: String?,
        itemId: String,
        targetIndex: Int,
    ): Boolean = SpacesSyncEdits.reorderItemSafe(client, spaceId, folderId, itemId, targetIndex)
}
