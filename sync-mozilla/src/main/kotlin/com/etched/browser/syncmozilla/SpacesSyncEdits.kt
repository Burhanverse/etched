// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class ZenAddTabOutcome(
    val recordId: String,
    val kind: ZenSaveKind,
    val fellBackToPinned: Boolean = false,
)

/**
 * Pure list rewrites and SPEC §7.2 / §7.5 conflict-safe conditional-POST writers for Zen's
 * `spaces` collection. Never sends unconditional writes; retries at most once on 412 or
 * partial per-record outcomes and preserves unknown top-level and `data` fields verbatim.
 */
object SpacesSyncEdits {
    fun removing(id: String, children: List<String>): List<String> = children.filter { it != id }

    fun union(existing: List<String>, additions: List<String>): List<String> {
        val out = existing.toMutableList()
        val seen = existing.toMutableSet()
        for (addition in additions) {
            if (addition.isNotEmpty() && seen.add(addition)) out.add(addition)
        }
        return out
    }

    fun replacing(oldId: String, replacements: List<String>, children: List<String>): List<String> {
        val out = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        for (child in children) {
            if (child == oldId) {
                for (replacement in replacements) {
                    if (replacement != oldId && seen.add(replacement)) out.add(replacement)
                }
            } else if (seen.add(child)) {
                out.add(child)
            }
        }
        return out
    }

    private data class IncomingCleartext(val id: String, val cleartext: JSONObject) {
        val kind: String get() = cleartext.optString("kind")
        val data: JSONObject get() = cleartext.optJSONObject("data") ?: JSONObject()
    }

    private class AddTarget(
        val spaceId: String,
        val space: JSONObject,
        val folderRecordId: String?,
        val folder: JSONObject?,
    ) {
        val containerGuid: String?
            get() {
                val data = space.optJSONObject("data") ?: return null
                if (data.isNull("containerGuid")) return null
                return data.optString("containerGuid").ifEmpty { null }
            }

        fun parentWrite(recordId: String): JSONObject {
            val (id, record) = if (folder != null && folderRecordId != null) {
                folderRecordId to folder
            } else {
                spaceId to space
            }
            val data = JSONObject((record.optJSONObject("data") ?: JSONObject()).toString())
            data.put("children", jsonArray(union(stringList(data.optJSONArray("children")), listOf(recordId))))
            return rewritten(record, id, data)
        }
    }

    private sealed class MovePlan {
        data object Missing : MovePlan()
        data object Unchanged : MovePlan()
        data class Writes(val records: List<JSONObject>) : MovePlan()
    }

    suspend fun addTabSafe(
        client: SyncClient,
        url: String,
        title: String,
        spaceId: String,
        folderId: String? = null,
        kind: ZenSaveKind = ZenSaveKind.PINNED,
        recordId: String = ZenSpaces.newTabRecordId(),
    ): ZenAddTabOutcome = withContext(Dispatchers.IO) {
        ensureWritable(client)
        var effectiveKind = kind
        var fellBackToPinned = false
        if (kind == ZenSaveKind.NORMAL) {
            val capability = try {
                SpacesSyncService.syncedPrefs(client).normalTabsCapability
            } catch (_: Exception) {
                ZenSpaces.NormalTabsCapability.ABSENT
            }
            if (capability != ZenSpaces.NormalTabsCapability.ENABLED) {
                effectiveKind = ZenSaveKind.PINNED
                fellBackToPinned = true
            }
        }
        val effectiveFolder = if (effectiveKind == ZenSaveKind.PINNED) folderId else null
        var lastFailure: PostOutcome = PostOutcome.Applied
        for (attempt in 0 until 2) {
            val read = client.getCollectionWithMetadata(SpacesSyncService.COLLECTION)
            val target = resolveAddTarget(client, read.records, spaceId, effectiveFolder, effectiveKind)
            val batch = listOf(
                tabCleartext(recordId, url, title, spaceId, target, effectiveFolder, effectiveKind),
                target.parentWrite(recordId),
            )
            when (val outcome = client.postRecords(SpacesSyncService.COLLECTION, batch, read.lastModified)) {
                is PostOutcome.Applied -> {
                    return@withContext ZenAddTabOutcome(
                        recordId = recordId,
                        kind = effectiveKind,
                        fellBackToPinned = fellBackToPinned,
                    )
                }
                else -> lastFailure = outcome
            }
        }
        throw SyncError.Conflict("add tab '$recordId': ${failureSummary(lastFailure)}")
    }

    suspend fun deleteTabSafe(client: SyncClient, id: String): String? = withContext(Dispatchers.IO) {
        ensureWritable(client)
        var kind: String? = null
        var fallbackMembers = emptyList<String>()
        val collapsed = mutableMapOf<String, List<String>>()
        var lastFailure: PostOutcome = PostOutcome.Applied
        for (attempt in 0 until 2) {
            val read = client.getCollectionWithMetadata(SpacesSyncService.COLLECTION)
            val incoming = decryptedFrom(client, read.records)
            if (attempt == 0) {
                kind = incoming.firstOrNull { it.id == id }?.kind
                if (kind == "split") {
                    fallbackMembers = stringList(incoming.firstOrNull { it.id == id }?.data?.optJSONArray("tabs"))
                }
            }
            val batch = if (kind == "split") {
                unsplitBatch(id, fallbackMembers, incoming)
            } else {
                tombstoneBatch(id, incoming, collapsed)
            }
            when (val outcome = client.postRecords(SpacesSyncService.COLLECTION, batch, read.lastModified)) {
                is PostOutcome.Applied -> return@withContext kind
                else -> lastFailure = outcome
            }
        }
        throw SyncError.Conflict("delete '$id': ${failureSummary(lastFailure)}")
    }

    suspend fun renameTabSafe(client: SyncClient, id: String, rawLabel: String?) = withContext(Dispatchers.IO) {
        ensureWritable(client)
        val label = SpacesSyncService.normalizedStaticLabel(rawLabel)
        var read = client.getCollectionWithMetadata(SpacesSyncService.COLLECTION)
        var incoming = decryptedFrom(client, read.records)
        fun batchFor(list: List<IncomingCleartext>): List<JSONObject> {
            val rec = list.firstOrNull { it.id == id && it.kind == "tab" }
                ?: throw SyncError.Conflict("rename '$id': tab record not found")
            val data = JSONObject(rec.data.toString())
            if (label == null) data.put("staticLabel", JSONObject.NULL) else data.put("staticLabel", label)
            return listOf(rewritten(rec, data))
        }
        var outcome = client.postRecords(SpacesSyncService.COLLECTION, batchFor(incoming), read.lastModified)
        if (outcome is PostOutcome.PreconditionFailed || outcome is PostOutcome.PartialFailure) {
            read = client.getCollectionWithMetadata(SpacesSyncService.COLLECTION)
            incoming = decryptedFrom(client, read.records)
            outcome = client.postRecords(SpacesSyncService.COLLECTION, batchFor(incoming), read.lastModified)
        }
        when (outcome) {
            is PostOutcome.Applied -> Unit
            is PostOutcome.PreconditionFailed ->
                throw SyncError.Conflict("rename '$id': conditional write lost the race twice")
            is PostOutcome.PartialFailure ->
                throw SyncError.Conflict("rename '$id': ${failureSummary(outcome)}")
        }
    }

    suspend fun moveTabSafe(
        client: SyncClient,
        id: String,
        spaceId: String,
        folderId: String?,
    ): Boolean = withContext(Dispatchers.IO) {
        ensureWritable(client)
        val target = folderId?.takeIf { it.isNotEmpty() }
        var read = client.getCollectionWithMetadata(SpacesSyncService.COLLECTION)
        var incoming = decryptedFrom(client, read.records)
        var attempted = false
        var repairs = false
        fun batchFor(list: List<IncomingCleartext>): List<JSONObject> =
            when (val plan = movePlan(id, target, spaceId, list, repairs)) {
                MovePlan.Missing -> throw SyncError.Conflict("move '$id': tab record not found")
                MovePlan.Unchanged -> emptyList()
                is MovePlan.Writes -> plan.records
            }
        var batch = batchFor(incoming)
        if (batch.isEmpty()) return@withContext false
        attempted = true
        var outcome = client.postRecords(SpacesSyncService.COLLECTION, batch, read.lastModified)
        if (outcome is PostOutcome.PreconditionFailed || outcome is PostOutcome.PartialFailure) {
            repairs = outcome is PostOutcome.PartialFailure
            read = client.getCollectionWithMetadata(SpacesSyncService.COLLECTION)
            incoming = decryptedFrom(client, read.records)
            batch = batchFor(incoming)
            outcome = if (batch.isEmpty()) return@withContext attempted else {
                client.postRecords(SpacesSyncService.COLLECTION, batch, read.lastModified)
            }
        }
        when (outcome) {
            is PostOutcome.Applied -> true
            is PostOutcome.PreconditionFailed ->
                throw SyncError.Conflict("move '$id': conditional write lost the race twice")
            is PostOutcome.PartialFailure ->
                throw SyncError.Conflict("move '$id': ${failureSummary(outcome)}")
        }
    }

    suspend fun pinTabSafe(client: SyncClient, id: String, spaceId: String): Boolean = withContext(Dispatchers.IO) {
        ensureWritable(client)
        var read = client.getCollectionWithMetadata(SpacesSyncService.COLLECTION)
        var incoming = decryptedFrom(client, read.records)
        var attempted = false
        var repairs = false
        fun batchFor(list: List<IncomingCleartext>): List<JSONObject> =
            when (val plan = pinPlan(id, spaceId, list, repairs)) {
                MovePlan.Missing -> throw SyncError.Conflict("pin '$id': tab record not found")
                MovePlan.Unchanged -> emptyList()
                is MovePlan.Writes -> plan.records
            }
        var batch = batchFor(incoming)
        if (batch.isEmpty()) return@withContext false
        attempted = true
        var outcome = client.postRecords(SpacesSyncService.COLLECTION, batch, read.lastModified)
        if (outcome is PostOutcome.PreconditionFailed || outcome is PostOutcome.PartialFailure) {
            repairs = outcome is PostOutcome.PartialFailure
            read = client.getCollectionWithMetadata(SpacesSyncService.COLLECTION)
            incoming = decryptedFrom(client, read.records)
            batch = batchFor(incoming)
            outcome = if (batch.isEmpty()) return@withContext attempted else {
                client.postRecords(SpacesSyncService.COLLECTION, batch, read.lastModified)
            }
        }
        when (outcome) {
            is PostOutcome.Applied -> true
            is PostOutcome.PreconditionFailed ->
                throw SyncError.Conflict("pin '$id': conditional write lost the race twice")
            is PostOutcome.PartialFailure ->
                throw SyncError.Conflict("pin '$id': ${failureSummary(outcome)}")
        }
    }

    suspend fun reorderItemSafe(
        client: SyncClient,
        spaceId: String,
        folderId: String?,
        itemId: String,
        targetIndex: Int,
    ): Boolean = withContext(Dispatchers.IO) {
        ensureWritable(client)
        val targetFolder = folderId?.takeIf { it.isNotEmpty() }
        var read = client.getCollectionWithMetadata(SpacesSyncService.COLLECTION)
        var incoming = decryptedFrom(client, read.records)
        fun batchFor(list: List<IncomingCleartext>): List<JSONObject> =
            when (val plan = reorderPlan(spaceId, targetFolder, itemId, targetIndex, list)) {
                MovePlan.Missing -> throw SyncError.Conflict("reorder '$itemId': parent or item not found")
                MovePlan.Unchanged -> emptyList()
                is MovePlan.Writes -> plan.records
            }
        var batch = batchFor(incoming)
        if (batch.isEmpty()) return@withContext false
        var outcome = client.postRecords(SpacesSyncService.COLLECTION, batch, read.lastModified)
        if (outcome is PostOutcome.PreconditionFailed || outcome is PostOutcome.PartialFailure) {
            read = client.getCollectionWithMetadata(SpacesSyncService.COLLECTION)
            incoming = decryptedFrom(client, read.records)
            batch = batchFor(incoming)
            outcome = if (batch.isEmpty()) return@withContext true else {
                client.postRecords(SpacesSyncService.COLLECTION, batch, read.lastModified)
            }
        }
        when (outcome) {
            is PostOutcome.Applied -> true
            is PostOutcome.PreconditionFailed ->
                throw SyncError.Conflict("reorder '$itemId': conditional write lost the race twice")
            is PostOutcome.PartialFailure ->
                throw SyncError.Conflict("reorder '$itemId': ${failureSummary(outcome)}")
        }
    }

    private fun ensureWritable(client: SyncClient) {
        if (!SpacesSyncService.metaGlobalAllowsWrites(client.metaGlobalPayload())) {
            throw SyncError.UnsupportedSyncVersion
        }
    }

    private fun resolveAddTarget(
        client: SyncClient,
        records: List<JSONObject>,
        spaceId: String,
        folderId: String?,
        kind: ZenSaveKind,
    ): AddTarget {
        var space: JSONObject? = null
        var spaceUndecryptable = false
        var folder: JSONObject? = null
        var folderRecordId: String? = null
        for (record in records) {
            val id = record.optString("id")
            if (id.isEmpty()) continue
            val cleartext = try {
                client.decryptRecord(SpacesSyncService.COLLECTION, record)
            } catch (_: Exception) {
                if (id == spaceId) spaceUndecryptable = true
                continue
            }
            if ((cleartext.opt("deleted") as? Boolean) == true) continue
            val data = cleartext.optJSONObject("data") ?: continue
            when (cleartext.optString("kind")) {
                "space" -> if (id == spaceId) space = cleartext
                "folder" -> if (kind == ZenSaveKind.PINNED && SpacesSyncService.isTargetFolder(folderId, data)) {
                    folder = cleartext
                    folderRecordId = id
                }
            }
        }
        val resolvedSpace = space
            ?: throw if (spaceUndecryptable) SyncError.IncompleteRead else SyncError.TargetMissing
        if (folder != null && folder.optJSONObject("data")?.optString("workspaceUuid") != spaceId) {
            folder = null
            folderRecordId = null
        }
        return AddTarget(spaceId, resolvedSpace, folderRecordId, folder)
    }

    private fun tabCleartext(
        recordId: String,
        url: String,
        title: String,
        spaceId: String,
        target: AddTarget,
        folderId: String?,
        kind: ZenSaveKind,
    ): JSONObject {
        val tabData = JSONObject()
            .put("tabId", recordId)
            .put("url", url)
            .put("title", title)
            .put("icon", JSONObject.NULL)
            .put("essential", false)
            .put("pinned", kind == ZenSaveKind.PINNED)
            .put("workspaceUuid", spaceId)
            .put("hasStaticIcon", false)
            .put(
                "folderId",
                if (kind == ZenSaveKind.PINNED && target.folder != null && !folderId.isNullOrEmpty()) {
                    folderId
                } else {
                    JSONObject.NULL
                },
            )
            .put("staticLabel", JSONObject.NULL)
        val containerGuid = target.containerGuid
        if (containerGuid != null) {
            tabData.put("containerGuid", containerGuid).put("defaultContainer", false)
        } else {
            tabData.put("containerGuid", JSONObject.NULL).put("defaultContainer", true)
        }
        return JSONObject().put("id", recordId).put("kind", "tab").put("data", tabData)
    }

    private fun isSplitMember(id: String, incoming: List<IncomingCleartext>): Boolean =
        incoming.any { rec ->
            rec.kind == "split" && stringList(rec.data.optJSONArray("tabs")).contains(id)
        }

    private fun isEssentialTab(tab: IncomingCleartext, incoming: List<IncomingCleartext>): Boolean {
        if (ZenSpaces.parseFlag(tab.data, "essential") == true) return true
        return incoming.any { rec ->
            if (rec.kind != "layout") return@any false
            val essentials = rec.data.optJSONObject("essentials") ?: return@any false
            essentials.keys().asSequence().any { bucket ->
                stringList(essentials.optJSONArray(bucket)).contains(tab.id)
            }
        }
    }

    private fun isLiveFolder(record: IncomingCleartext): Boolean =
        record.kind == "folder" && record.data.opt("live") is JSONObject

    private fun pinPlan(
        id: String,
        spaceId: String,
        incoming: List<IncomingCleartext>,
        repair: Boolean,
    ): MovePlan {
        val tab = incoming.firstOrNull { it.id == id && it.kind == "tab" } ?: return MovePlan.Missing
        if (isSplitMember(id, incoming)) {
            throw SyncError.Conflict("pin '$id': split member cannot be pinned independently")
        }
        if (isEssentialTab(tab, incoming)) {
            throw SyncError.Conflict("pin '$id': essential tab cannot be reparented")
        }
        val owner = ZenSpaces.optStringOrNull(tab.data, "workspaceUuid")
        if (owner != null && owner != spaceId) return MovePlan.Unchanged
        val newParent = incoming.firstOrNull { it.id == spaceId && it.kind == "space" }
        val alreadyPinned = ZenSpaces.parseFlag(tab.data, "pinned") != false
        if (alreadyPinned && !repair) return MovePlan.Unchanged

        val writes = mutableListOf<JSONObject>()
        if (!alreadyPinned) {
            val tabData = JSONObject(tab.data.toString())
                .put("pinned", true)
                .put("folderId", JSONObject.NULL)
            writes.add(rewritten(tab, tabData))
        }
        incoming.filter { it.id != newParent?.id }.forEach { parent ->
            childrenWrite(parent) { removing(id, it) }?.let(writes::add)
        }
        newParent?.let { parent ->
            childrenWrite(parent) { union(it, listOf(id)) }?.let(writes::add)
        }
        return if (writes.isEmpty()) MovePlan.Unchanged else MovePlan.Writes(writes)
    }

    private fun movePlan(
        id: String,
        folderId: String?,
        spaceId: String,
        incoming: List<IncomingCleartext>,
        repair: Boolean,
    ): MovePlan {
        val tab = incoming.firstOrNull { it.id == id && it.kind == "tab" } ?: return MovePlan.Missing
        if (isSplitMember(id, incoming)) {
            throw SyncError.Conflict("move '$id': split member cannot be moved independently")
        }
        if (isEssentialTab(tab, incoming)) {
            throw SyncError.Conflict("move '$id': essential tab cannot be moved")
        }
        if (ZenSpaces.parseFlag(tab.data, "pinned") == false) return MovePlan.Unchanged
        val owner = ZenSpaces.optStringOrNull(tab.data, "workspaceUuid")
        if (owner != null && owner != spaceId) return MovePlan.Unchanged

        val current = ZenSpaces.optStringOrNull(tab.data, "folderId")?.takeIf { it.isNotEmpty() }
        val targetFolderRec = folderId?.let { requested ->
            incoming.firstOrNull { rec ->
                rec.kind == "folder" &&
                    SpacesSyncService.isTargetFolder(requested, rec.data) &&
                    rec.data.optString("workspaceUuid") == spaceId
            }
        }
        if (targetFolderRec != null && isLiveFolder(targetFolderRec)) {
            throw SyncError.Conflict("move '$id': cannot move into a live folder")
        }
        val targetFolderId = targetFolderRec?.let { ZenSpaces.optStringOrNull(it.data, "folderId")?.takeIf(String::isNotEmpty) }
        val newParent = targetFolderRec ?: incoming.firstOrNull { it.id == spaceId && it.kind == "space" }
        val completing = current == targetFolderId
        if (completing && !repair) return MovePlan.Unchanged

        val writes = mutableListOf<JSONObject>()
        if (!completing) {
            val tabData = JSONObject(tab.data.toString()).put("folderId", targetFolderId ?: JSONObject.NULL)
            writes.add(rewritten(tab, tabData))
        }
        incoming.filter { it.id != newParent?.id }.forEach { parent ->
            childrenWrite(parent) { removing(id, it) }?.let(writes::add)
        }
        newParent?.let { parent ->
            childrenWrite(parent) { union(removing(id, it), listOf(id)) }?.let(writes::add)
        }
        return if (writes.isEmpty()) MovePlan.Unchanged else MovePlan.Writes(writes)
    }

    private fun reorderPlan(
        spaceId: String,
        folderId: String?,
        itemId: String,
        targetIndex: Int,
        incoming: List<IncomingCleartext>,
    ): MovePlan {
        if (isSplitMember(itemId, incoming)) {
            throw SyncError.Conflict("reorder '$itemId': split member cannot be reordered independently")
        }
        val tab = incoming.firstOrNull { it.id == itemId && it.kind == "tab" }
        if (tab != null && isEssentialTab(tab, incoming)) {
            throw SyncError.Conflict("reorder '$itemId': essential tab cannot be reordered")
        }
        val parent = if (folderId != null) {
            incoming.firstOrNull { rec ->
                rec.kind == "folder" &&
                    SpacesSyncService.isTargetFolder(folderId, rec.data) &&
                    rec.data.optString("workspaceUuid") == spaceId
            } ?: return MovePlan.Missing
        } else {
            incoming.firstOrNull { it.id == spaceId && it.kind == "space" } ?: return MovePlan.Missing
        }
        if (isLiveFolder(parent)) {
            throw SyncError.Conflict("reorder '$itemId': live folder children cannot be reordered")
        }
        val children = stringList(parent.data.optJSONArray("children"))
        if (!children.contains(itemId)) return MovePlan.Missing
        val remaining = children.filter { it != itemId }.toMutableList()
        val boundedIndex = targetIndex.coerceIn(0, remaining.size)
        remaining.add(boundedIndex, itemId)
        if (remaining == children) return MovePlan.Unchanged
        return MovePlan.Writes(listOf(rewritten(parent, JSONObject(parent.data.toString()).put("children", jsonArray(remaining)))))
    }

    private fun tombstoneBatch(
        tabId: String,
        incoming: List<IncomingCleartext>,
        collapsed: MutableMap<String, List<String>>,
    ): List<JSONObject> {
        val batch = mutableListOf(JSONObject().put("id", tabId).put("deleted", true))
        for (rec in incoming) {
            if (rec.id == tabId || rec.kind != "split") continue
            collapsed.remove(rec.id)
            val tabs = stringList(rec.data.optJSONArray("tabs"))
            if (!tabs.contains(tabId)) continue
            val remaining = tabs.filter { it != tabId }
            if (remaining.size < 2) {
                collapsed[rec.id] = remaining
                batch += JSONObject().put("id", rec.id).put("deleted", true)
            } else {
                val data = JSONObject(rec.data.toString()).put("tabs", jsonArray(remaining))
                batch += rewritten(rec, data)
            }
        }
        for (rec in incoming) {
            if (rec.id == tabId) continue
            when (rec.kind) {
                "space", "folder" -> {
                    var children = stringList(rec.data.optJSONArray("children"))
                    var changed = false
                    if (children.contains(tabId)) {
                        children = removing(tabId, children)
                        changed = true
                    }
                    for ((splitId, remaining) in collapsed) {
                        if (children.contains(splitId)) {
                            children = replacing(splitId, remaining, children)
                            changed = true
                        }
                    }
                    if (changed) {
                        batch += rewritten(rec, JSONObject(rec.data.toString()).put("children", jsonArray(children)))
                    }
                }
                "layout" -> {
                    val data = JSONObject(rec.data.toString())
                    val essentials = data.optJSONObject("essentials") ?: continue
                    var changed = false
                    for (bucket in essentials.keys().asSequence().toList()) {
                        val ids = stringList(essentials.optJSONArray(bucket))
                        if (!ids.contains(tabId)) continue
                        essentials.put(bucket, jsonArray(ids.filter { it != tabId }))
                        changed = true
                    }
                    if (changed) {
                        batch += rewritten(rec, data.put("essentials", essentials))
                    }
                }
            }
        }
        return batch
    }

    private fun unsplitBatch(
        splitId: String,
        fallbackMembers: List<String>,
        incoming: List<IncomingCleartext>,
    ): List<JSONObject> {
        val members = incoming.firstOrNull { it.id == splitId }
            ?.let { stringList(it.data.optJSONArray("tabs")) }
            ?: fallbackMembers
        val batch = mutableListOf(JSONObject().put("id", splitId).put("deleted", true))
        for (rec in incoming) {
            if (rec.id == splitId) continue
            if (rec.kind != "space" && rec.kind != "folder") continue
            val children = stringList(rec.data.optJSONArray("children"))
            if (!children.contains(splitId)) continue
            batch += rewritten(rec, JSONObject(rec.data.toString()).put("children", jsonArray(replacing(splitId, members, children))))
        }
        return batch
    }

    private fun decryptedFrom(client: SyncClient, records: List<JSONObject>): List<IncomingCleartext> {
        val out = mutableListOf<IncomingCleartext>()
        for (rec in records) {
            val recId = rec.optString("id")
            if (recId.isEmpty()) continue
            val cleartext = try {
                client.decryptRecord(SpacesSyncService.COLLECTION, rec)
            } catch (_: Exception) {
                throw SyncError.IncompleteRead
            }
            if ((cleartext.opt("deleted") as? Boolean) == true) continue
            out.add(IncomingCleartext(recId, cleartext))
        }
        return out
    }

    private fun childrenWrite(
        record: IncomingCleartext,
        transform: (List<String>) -> List<String>,
    ): JSONObject? {
        if (record.kind != "space" && record.kind != "folder") return null
        val children = stringList(record.data.optJSONArray("children"))
        val next = transform(children)
        if (next == children) return null
        return rewritten(record, JSONObject(record.data.toString()).put("children", jsonArray(next)))
    }

    private fun rewritten(rec: IncomingCleartext, data: JSONObject): JSONObject =
        rewritten(rec.cleartext, rec.id, data)

    private fun rewritten(cleartext: JSONObject, id: String, data: JSONObject): JSONObject =
        JSONObject(cleartext.toString()).put("id", id).put("data", data)

    private fun failureSummary(outcome: PostOutcome): String = when (outcome) {
        is PostOutcome.PreconditionFailed -> "conditional write lost the race twice"
        is PostOutcome.PartialFailure -> "batch rejected (failed=${outcome.failed.keys}, missing=${outcome.missingIds})"
        is PostOutcome.Applied -> "applied"
    }

    private fun stringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            (arr.opt(i) as? String)?.let(out::add)
        }
        return out
    }

    private fun jsonArray(values: List<String>): JSONArray =
        JSONArray().apply { values.forEach(::put) }
}
