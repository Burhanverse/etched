// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.security.SecureRandom

enum class BookmarkNodeKind(val storageValue: String) {
    FOLDER("folder"),
    BOOKMARK("bookmark"),
    SEPARATOR("separator"),
    ;

    companion object {
        fun fromStorage(value: String?): BookmarkNodeKind? =
            entries.firstOrNull { it.storageValue == value }
    }
}

data class BookmarkNode(
    val id: String,
    val kind: BookmarkNodeKind,
    val title: String,
    val url: String? = null,
    val children: List<BookmarkNode> = emptyList(),
    val isRoot: Boolean = false,
    val isAppended: Boolean = false,
    val isSynthetic: Boolean = false,
)

internal const val ZEN_BOOKMARKS_PLACES = "places"
internal const val ZEN_BOOKMARKS_MOBILE = "mobile"
internal const val ZEN_BOOKMARKS_UNFILED = "unfiled"

internal val ZEN_BOOKMARK_ROOT_TITLES: Map<String, String> = linkedMapOf(
    "toolbar" to "Bookmarks Toolbar",
    "menu" to "Bookmarks Menu",
    ZEN_BOOKMARKS_MOBILE to "Mobile Bookmarks",
    ZEN_BOOKMARKS_UNFILED to "Other Bookmarks",
)

internal val ZEN_BOOKMARK_VISIBLE_ROOT_IDS: List<String> = ZEN_BOOKMARK_ROOT_TITLES.keys.toList()
internal val ZEN_BOOKMARK_ROOT_IDS: Set<String> = ZEN_BOOKMARK_ROOT_TITLES.keys + ZEN_BOOKMARKS_PLACES

data class ZenBookmarkRecord(
    val id: String,
    val parentId: String?,
    val kind: BookmarkNodeKind,
    val title: String,
    val url: String?,
    val children: List<String>,
    val dateAdded: Long?,
    val cleartext: JSONObject,
) {
    val isRoot: Boolean get() = id in ZEN_BOOKMARK_ROOT_IDS
}

enum class BookmarkDropReason {
    TOMBSTONE,
    MISSING_ID,
    MISSING_PARENT_ID,
    MISSING_BMK_URI,
    UNSUPPORTED_TYPE,
}

sealed interface ZenBookmarkDecode {
    data class Kept(val record: ZenBookmarkRecord) : ZenBookmarkDecode
    data class Dropped(val reason: BookmarkDropReason) : ZenBookmarkDecode
}

object ZenBookmarksDecoder {
    fun decode(cleartext: JSONObject): ZenBookmarkDecode {
        if ((cleartext.opt("deleted") as? Boolean) == true) {
            return ZenBookmarkDecode.Dropped(BookmarkDropReason.TOMBSTONE)
        }
        val id = (cleartext.opt("id") as? String)?.takeIf { it.isNotEmpty() }
            ?: return ZenBookmarkDecode.Dropped(BookmarkDropReason.MISSING_ID)

        val rawParent = cleartext.opt("parentid")
        val parentId: String? = when {
            rawParent is String && rawParent.isNotEmpty() -> rawParent
            id == ZEN_BOOKMARKS_PLACES -> null
            else -> return ZenBookmarkDecode.Dropped(BookmarkDropReason.MISSING_PARENT_ID)
        }

        val kind: BookmarkNodeKind
        val url: String?
        val children: List<String>
        when (cleartext.opt("type") as? String) {
            "bookmark" -> {
                kind = BookmarkNodeKind.BOOKMARK
                url = (cleartext.opt("bmkUri") as? String)?.takeIf { it.isNotEmpty() }
                    ?: return ZenBookmarkDecode.Dropped(BookmarkDropReason.MISSING_BMK_URI)
                children = emptyList()
            }
            "folder" -> {
                kind = BookmarkNodeKind.FOLDER
                url = null
                children = stringEntries(cleartext.optJSONArray("children"))
            }
            "separator" -> {
                kind = BookmarkNodeKind.SEPARATOR
                url = null
                children = emptyList()
            }
            else -> return ZenBookmarkDecode.Dropped(BookmarkDropReason.UNSUPPORTED_TYPE)
        }
        return ZenBookmarkDecode.Kept(
            ZenBookmarkRecord(
                id = id,
                parentId = parentId,
                kind = kind,
                title = (cleartext.opt("title") as? String) ?: "",
                url = url,
                children = children,
                dateAdded = decodedDateAdded(cleartext.opt("dateAdded")),
                cleartext = cleartext,
            ),
        )
    }

    fun kept(records: List<JSONObject>): List<ZenBookmarkRecord> =
        records.mapNotNull { (decode(it) as? ZenBookmarkDecode.Kept)?.record }
}

object ZenBookmarksTree {
    fun build(records: List<JSONObject>): List<BookmarkNode> =
        buildFrom(ZenBookmarksDecoder.kept(records))

    fun buildFrom(records: List<ZenBookmarkRecord>): List<BookmarkNode> {
        val byId = linkedMapOf<String, ZenBookmarkRecord>()
        for (record in records) byId.putIfAbsent(record.id, record)

        val byParent = HashMap<String, MutableList<ZenBookmarkRecord>>()
        for (record in byId.values) {
            val parentId = record.parentId ?: continue
            byParent.getOrPut(parentId) { mutableListOf() } += record
        }

        fun ordered(folder: ZenBookmarkRecord): List<ZenBookmarkRecord> {
            val listed = folder.children
                .mapNotNull { byId[it]?.takeIf { child -> child.id !in ZEN_BOOKMARK_ROOT_IDS } }
                .filter { it.id != folder.id }
            val listedIds = folder.children.toHashSet()
            val unlisted = byParent[folder.id].orEmpty()
                .filter { it.id !in listedIds && it.id !in ZEN_BOOKMARK_ROOT_IDS }
                .sortedWith(compareBy({ it.dateAdded ?: 0L }, { it.id }))
            return listed + unlisted
        }

        val orphans = byId.values
            .filter { it.id !in ZEN_BOOKMARK_ROOT_IDS }
            .filter { record ->
                val parentId = record.parentId ?: return@filter false
                byId[parentId]?.kind != BookmarkNodeKind.FOLDER
            }
            .sortedWith(compareBy({ it.dateAdded ?: 0L }, { it.id }))

        val visited = mutableSetOf<String>()
        val listedByUnfiled = byId[ZEN_BOOKMARKS_UNFILED]?.children?.toSet().orEmpty()
        val appendedOrphans = orphans.filter { it.id !in listedByUnfiled }

        fun node(record: ZenBookmarkRecord, extras: List<ZenBookmarkRecord> = emptyList()): BookmarkNode? {
            if (!visited.add(record.id)) return null
            val childRecords = if (record.kind == BookmarkNodeKind.FOLDER) {
                ordered(record) + extras
            } else {
                emptyList()
            }
            val appendedIds = extras.map { it.id }.toSet()
            return BookmarkNode(
                id = record.id,
                kind = record.kind,
                title = ZEN_BOOKMARK_ROOT_TITLES[record.id] ?: record.title,
                url = record.url,
                children = childRecords.mapNotNull { node(it) }
                    .map { if (it.id in appendedIds) it.copy(isAppended = true) else it },
                isRoot = record.isRoot,
            )
        }

        val top = mutableListOf<BookmarkNode>()
        for (rootId in ZEN_BOOKMARK_VISIBLE_ROOT_IDS) {
            val root = byId[rootId] ?: continue
            if (root.kind != BookmarkNodeKind.FOLDER) continue
            val extras = if (rootId == ZEN_BOOKMARKS_UNFILED) appendedOrphans else emptyList()
            val before = visited.toSet()
            val rebuilt = node(root, extras)
            if (rebuilt == null || rebuilt.children.isEmpty()) {
                visited.retainAll(before)
                continue
            }
            top += rebuilt
        }
        if (orphans.isNotEmpty() && byId[ZEN_BOOKMARKS_UNFILED]?.kind != BookmarkNodeKind.FOLDER) {
            val children = orphans.mapNotNull { node(it)?.copy(isAppended = true) }
            if (children.isNotEmpty()) {
                top += BookmarkNode(
                    id = ZEN_BOOKMARKS_UNFILED,
                    kind = BookmarkNodeKind.FOLDER,
                    title = ZEN_BOOKMARK_ROOT_TITLES.getValue(ZEN_BOOKMARKS_UNFILED),
                    children = children,
                    isRoot = true,
                    isSynthetic = true,
                )
            }
        }
        return top
    }
}

object ZenBookmarksCache {
    private const val VERSION = 4
    private const val APPENDED_VERSION = 3
    private const val OLDEST_VERSION = 2

    fun encode(nodes: List<BookmarkNode>, account: String?): String =
        JSONObject()
            .put("version", VERSION)
            .put("account", account ?: JSONObject.NULL)
            .put("nodes", encodeNodes(nodes))
            .toString()

    fun decode(text: String, account: String?): List<BookmarkNode>? = runCatching {
        val root = JSONObject(text)
        val version = root.optInt("version", -1)
        if (version < OLDEST_VERSION || version > VERSION) return null
        val cachedAccount = if (root.isNull("account")) null else root.optString("account")
        if (cachedAccount != account) return null
        val array = root.optJSONArray("nodes") ?: return null
        val nodes = decodeNodes(array)
        if (version == VERSION) nodes else migrate(nodes, version)
    }.getOrNull()

    private fun migrate(nodes: List<BookmarkNode>, fromVersion: Int): List<BookmarkNode> {
        var migrated = nodes
        if (fromVersion < APPENDED_VERSION) {
            migrated = migrated.map { node ->
                if (node.id == ZEN_BOOKMARKS_UNFILED) {
                    node.copy(children = node.children.map { it.copy(isAppended = true) })
                } else node
            }
        }
        return migrated.map { node ->
            if (node.id == ZEN_BOOKMARKS_UNFILED && node.children.isNotEmpty() && node.children.all { it.isAppended }) {
                node.copy(isSynthetic = true)
            } else node
        }
    }

    private fun encodeNodes(nodes: List<BookmarkNode>): JSONArray = JSONArray().apply {
        for (node in nodes) {
            put(
                JSONObject()
                    .put("id", node.id)
                    .put("kind", node.kind.storageValue)
                    .put("title", node.title)
                    .put("url", node.url ?: JSONObject.NULL)
                    .put("isRoot", node.isRoot)
                    .put("appended", node.isAppended)
                    .put("synthetic", node.isSynthetic)
                    .put("children", encodeNodes(node.children)),
            )
        }
    }

    private fun decodeNodes(array: JSONArray): List<BookmarkNode> {
        val nodes = mutableListOf<BookmarkNode>()
        for (index in 0 until array.length()) {
            val obj = array.optJSONObject(index) ?: continue
            val id = obj.optString("id").takeIf { it.isNotEmpty() } ?: continue
            val kind = BookmarkNodeKind.fromStorage(obj.optString("kind")) ?: continue
            nodes += BookmarkNode(
                id = id,
                kind = kind,
                title = obj.optString("title"),
                url = obj.optString("url").takeIf { it.isNotEmpty() },
                children = obj.optJSONArray("children")?.let(::decodeNodes) ?: emptyList(),
                isRoot = obj.optBoolean("isRoot", false),
                isAppended = obj.optBoolean("appended", false),
                isSynthetic = obj.optBoolean("synthetic", false),
            )
        }
        return nodes
    }
}

data class BookmarkPostResult(
    val success: Set<String>,
    val failed: Map<String, String>,
    val requested: Set<String>? = null,
) {
    fun isFailed(id: String): Boolean {
        if (requested != null && id !in requested) return false
        return id in failed || id !in success
    }
}

sealed interface BookmarkMovePlacement {
    data object Start : BookmarkMovePlacement
    data object End : BookmarkMovePlacement
    data class Before(val siblingId: String) : BookmarkMovePlacement
    data class After(val siblingId: String) : BookmarkMovePlacement

    val anchorId: String?
        get() = when (this) {
            Start, End -> null
            is Before -> siblingId
            is After -> siblingId
        }

    fun indexIn(siblings: List<String>): Int = when (this) {
        Start -> 0
        End -> siblings.size
        is Before -> siblings.indexOf(siblingId).takeIf { it >= 0 } ?: siblings.size
        is After -> siblings.indexOf(siblingId).let { if (it >= 0) it + 1 else siblings.size }
    }
}

sealed interface BookmarkWritePlan {
    data class Post(val records: List<JSONObject>) : BookmarkWritePlan
    object AlreadySaved : BookmarkWritePlan
    object Saved : BookmarkWritePlan
    object ReadOnly : BookmarkWritePlan
    object NotFound : BookmarkWritePlan
    object InvalidTarget : BookmarkWritePlan
    object Changed : BookmarkWritePlan
    object Restored : BookmarkWritePlan
    object MobileOccupied : BookmarkWritePlan
}

object ZenBookmarksWriter {
    private const val BASE64URL = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private const val BOOKMARKS_ENGINE_VERSION = 2.0
    private const val STORAGE_VERSION = 5.0

    fun newBookmarkId(): String {
        val random = SecureRandom()
        val id = StringBuilder(12)
        repeat(12) { id.append(BASE64URL[random.nextInt(BASE64URL.length)]) }
        return id.toString()
    }

    fun isWritable(metaGlobal: String?): Boolean {
        val payload = metaGlobal ?: return false
        val meta = runCatching { JSONObject(payload) }.getOrNull() ?: return false
        fun number(raw: Any?): Double? = when (raw) {
            is Boolean -> null
            is Number -> raw.toDouble()
            else -> null
        }
        if (meta.has("storageVersion") && number(meta.opt("storageVersion")) != STORAGE_VERSION) return false
        val engines = meta.opt("engines") as? JSONObject ?: return false
        val bookmarks = engines.opt("bookmarks") as? JSONObject ?: return false
        return number(bookmarks.opt("version")) == BOOKMARKS_ENGINE_VERSION
    }

    fun planAdd(
        collection: List<JSONObject>,
        metaGlobal: String?,
        bmkUri: String,
        title: String,
        id: String = newBookmarkId(),
        now: Long = System.currentTimeMillis(),
        previous: BookmarkPostResult? = null,
        parentId: String? = null,
    ): BookmarkWritePlan {
        if (!isWritable(metaGlobal)) return BookmarkWritePlan.ReadOnly
        val kept = ZenBookmarksDecoder.kept(collection)
        if (!parentId.isNullOrEmpty() && parentId != ZEN_BOOKMARKS_MOBILE) {
            return planAddToFolder(kept, parentId, bmkUri, title, id, now, previous)
        }
        if (previous != null && id in previous.success && previous.isFailed(ZEN_BOOKMARKS_MOBILE)) {
            val own = kept.firstOrNull { it.id == id }
            when {
                own == null -> Unit
                own.parentId != ZEN_BOOKMARKS_MOBILE -> return BookmarkWritePlan.Saved
                else -> {
                    val mobile = kept.firstOrNull {
                        it.id == ZEN_BOOKMARKS_MOBILE && it.kind == BookmarkNodeKind.FOLDER
                    }
                    if (mobile != null) {
                        return if (id in mobile.children) {
                            BookmarkWritePlan.Saved
                        } else {
                            BookmarkWritePlan.Post(listOf(mobileWithChild(mobile, id)))
                        }
                    }
                    if (isMobileOccupied(collection)) return BookmarkWritePlan.MobileOccupied
                    return BookmarkWritePlan.Post(listOf(newMobileRecord(id, now)))
                }
            }
        }

        val duplicate = kept.firstOrNull { it.kind == BookmarkNodeKind.BOOKMARK && it.url == bmkUri }
        if (duplicate != null && duplicate.id != id) return BookmarkWritePlan.AlreadySaved

        val mobile = kept.firstOrNull {
            it.id == ZEN_BOOKMARKS_MOBILE && it.kind == BookmarkNodeKind.FOLDER
        }
        if (mobile == null && isMobileOccupied(collection)) return BookmarkWritePlan.MobileOccupied

        val bookmark = JSONObject()
            .put("id", id)
            .put("type", "bookmark")
            .put("parentid", ZEN_BOOKMARKS_MOBILE)
            .put("parentName", ZEN_BOOKMARKS_MOBILE)
            .put("title", title)
            .put("bmkUri", bmkUri)
            .put("dateAdded", now)
            .put("tags", JSONArray())

        val mobileRecord = if (mobile != null) mobileWithChild(mobile, id) else newMobileRecord(id, now)
        return BookmarkWritePlan.Post(listOf(bookmark, mobileRecord))
    }

    private fun planAddToFolder(
        kept: List<ZenBookmarkRecord>,
        folderId: String,
        bmkUri: String,
        title: String,
        id: String,
        now: Long,
        previous: BookmarkPostResult?,
    ): BookmarkWritePlan {
        val byId = keptById(kept)
        val own = byId[id]
        if (previous != null && id in previous.success && previous.isFailed(folderId) && own != null) {
            if (own.kind != BookmarkNodeKind.BOOKMARK || own.parentId != folderId) return BookmarkWritePlan.Saved
            val folder = byId[folderId] ?: return BookmarkWritePlan.NotFound
            if (folder.kind != BookmarkNodeKind.FOLDER) return BookmarkWritePlan.InvalidTarget
            if (id in folder.children) return BookmarkWritePlan.Saved
            return BookmarkWritePlan.Post(listOf(mobileWithChild(folder, id)))
        }

        if (folderId == ZEN_BOOKMARKS_PLACES) return BookmarkWritePlan.InvalidTarget
        val folder = byId[folderId] ?: return BookmarkWritePlan.NotFound
        if (folder.kind != BookmarkNodeKind.FOLDER) return BookmarkWritePlan.InvalidTarget
        if (kept.any { it.kind == BookmarkNodeKind.BOOKMARK && it.url == bmkUri }) {
            return BookmarkWritePlan.AlreadySaved
        }

        val bookmark = JSONObject()
            .put("id", id)
            .put("type", "bookmark")
            .put("parentid", folderId)
            .put("parentName", parentName(folder))
            .put("title", title)
            .put("bmkUri", bmkUri)
            .put("dateAdded", now)
            .put("tags", JSONArray())
        return BookmarkWritePlan.Post(listOf(bookmark, mobileWithChild(folder, id)))
    }

    fun planMove(
        collection: List<JSONObject>,
        metaGlobal: String?,
        id: String,
        parentId: String,
        placement: BookmarkMovePlacement = BookmarkMovePlacement.End,
        from: String? = null,
        expectedBmkUri: String? = null,
    ): BookmarkWritePlan {
        if (!isWritable(metaGlobal)) return BookmarkWritePlan.ReadOnly
        if (id in ZEN_BOOKMARK_ROOT_IDS) return BookmarkWritePlan.InvalidTarget
        if (parentId == ZEN_BOOKMARKS_PLACES || parentId == id) return BookmarkWritePlan.InvalidTarget
        val byId = keptById(ZenBookmarksDecoder.kept(collection))
        val target = byId[id] ?: return BookmarkWritePlan.NotFound
        if (expectedBmkUri != null && target.url != expectedBmkUri) return BookmarkWritePlan.Changed
        val destination = byId[parentId] ?: return BookmarkWritePlan.NotFound
        if (destination.kind != BookmarkNodeKind.FOLDER) return BookmarkWritePlan.InvalidTarget
        if (target.kind == BookmarkNodeKind.FOLDER &&
            parentId in descendantIds(id, byId, childIndex(byId))
        ) {
            return BookmarkWritePlan.InvalidTarget
        }
        val anchor = placement.anchorId
        if (anchor != null &&
            anchor !in visibleChildIds(destination, byId) &&
            appendedUnder(anchor, parentId, byId)
        ) {
            return BookmarkWritePlan.InvalidTarget
        }

        val writes = mutableListOf<JSONObject>()
        val selfListed = target.kind == BookmarkNodeKind.FOLDER && id in target.children
        if (target.parentId != parentId || selfListed) {
            val record = JSONObject(target.cleartext.toString())
            if (target.parentId != parentId) {
                record.put("parentid", parentId).put("parentName", parentName(destination))
            }
            if (selfListed) {
                record.put("children", stringArray(target.children.filter { it != id }))
            }
            writes += record
        }

        for (sourceId in sourceIds(id, target, from, parentId, byId)) {
            if (sourceId == id) continue
            val source = byId[sourceId] ?: continue
            if (source.kind != BookmarkNodeKind.FOLDER || id !in source.children) continue
            writes += JSONObject(source.cleartext.toString())
                .put("children", stringArray(source.children.filter { it != id }))
        }

        val children = movedChildren(id, destination, placement, byId)
        if (children != destination.children) {
            writes += JSONObject(destination.cleartext.toString()).put("children", stringArray(children))
        }
        return if (writes.isEmpty()) BookmarkWritePlan.Saved else BookmarkWritePlan.Post(writes)
    }

    fun planRename(
        collection: List<JSONObject>,
        metaGlobal: String?,
        id: String,
        title: String,
    ): BookmarkWritePlan {
        if (!isWritable(metaGlobal)) return BookmarkWritePlan.ReadOnly
        val record = ZenBookmarksDecoder.kept(collection)
            .firstOrNull { it.id == id && it.kind == BookmarkNodeKind.BOOKMARK }
            ?: return BookmarkWritePlan.NotFound
        return BookmarkWritePlan.Post(listOf(JSONObject(record.cleartext.toString()).put("title", title)))
    }

    fun planDelete(
        collection: List<JSONObject>,
        metaGlobal: String?,
        id: String,
        expectedBmkUri: String? = null,
        previous: BookmarkPostResult? = null,
    ): BookmarkWritePlan {
        if (!isWritable(metaGlobal)) return BookmarkWritePlan.ReadOnly
        if (id in ZEN_BOOKMARK_ROOT_IDS) return BookmarkWritePlan.InvalidTarget
        val kept = ZenBookmarksDecoder.kept(collection)
        if (previous != null && id in previous.success) {
            return planDeleteRecovery(kept, id, expectedBmkUri, previous)
        }
        val record = kept.firstOrNull { it.id == id } ?: return BookmarkWritePlan.NotFound
        if (record.kind != BookmarkNodeKind.BOOKMARK && record.kind != BookmarkNodeKind.SEPARATOR) {
            return BookmarkWritePlan.InvalidTarget
        }
        if (expectedBmkUri != null && record.url != expectedBmkUri) return BookmarkWritePlan.Changed

        val records = mutableListOf(JSONObject().put("id", id).put("deleted", true))
        val parent = record.parentId?.let { parentId ->
            kept.firstOrNull { it.id == parentId && it.kind == BookmarkNodeKind.FOLDER }
        }
        if (parent != null && id in parent.children) {
            records += JSONObject(parent.cleartext.toString())
                .put("children", stringArray(parent.children.filter { it != id }))
        }
        return BookmarkWritePlan.Post(records)
    }

    private fun planDeleteRecovery(
        kept: List<ZenBookmarkRecord>,
        id: String,
        expectedBmkUri: String?,
        previous: BookmarkPostResult,
    ): BookmarkWritePlan {
        val restored = kept.firstOrNull { it.id == id }
        if (restored != null) {
            return if (expectedBmkUri != null && restored.url != expectedBmkUri) {
                BookmarkWritePlan.Changed
            } else {
                BookmarkWritePlan.Restored
            }
        }
        val records = kept
            .filter { it.kind == BookmarkNodeKind.FOLDER && id in it.children && previous.isFailed(it.id) }
            .sortedBy { it.id }
            .map { folder ->
                JSONObject(folder.cleartext.toString())
                    .put("children", stringArray(folder.children.filter { it != id }))
            }
        return if (records.isEmpty()) BookmarkWritePlan.Saved else BookmarkWritePlan.Post(records)
    }

    private fun sourceIds(
        id: String,
        target: ZenBookmarkRecord,
        from: String?,
        destinationId: String,
        byId: Map<String, ZenBookmarkRecord>,
    ): List<String> {
        val sources = mutableListOf<String>()
        for (candidate in listOfNotNull(target.parentId, from)) {
            if (candidate != destinationId && candidate !in sources) sources += candidate
        }
        val listing = byId.values
            .filter { it.kind == BookmarkNodeKind.FOLDER && id in it.children }
            .map { it.id }
            .sorted()
        for (candidate in listing) {
            if (candidate != destinationId && candidate !in sources) sources += candidate
        }
        return sources
    }

    private fun movedChildren(
        id: String,
        destination: ZenBookmarkRecord,
        placement: BookmarkMovePlacement,
        byId: Map<String, ZenBookmarkRecord>,
    ): List<String> {
        val children = visibleChildIds(destination, byId).filter { it != id }.toMutableList()
        children.add(placement.indexIn(children), id)
        val placed = children.toSet()
        return children + destination.children.filter { it !in placed && it != id }
    }

    private fun visibleChildIds(
        folder: ZenBookmarkRecord,
        byId: Map<String, ZenBookmarkRecord>,
    ): List<String> {
        val ids = mutableListOf<String>()
        val listed = mutableSetOf<String>()
        for (childId in folder.children) {
            if (childId in ZEN_BOOKMARK_ROOT_IDS) continue
            if (childId !in byId) continue
            if (listed.add(childId)) ids += childId
        }
        val unlisted = byId.values
            .filter { it.parentId == folder.id && it.id !in ZEN_BOOKMARK_ROOT_IDS && it.id !in listed }
            .sortedWith(compareBy({ it.dateAdded ?: 0L }, { it.id }))
            .map { it.id }
        return ids + unlisted
    }

    private fun parentName(folder: ZenBookmarkRecord): String =
        if (folder.id in ZEN_BOOKMARK_ROOT_IDS) folder.id else folder.title

    private fun childIndex(byId: Map<String, ZenBookmarkRecord>): Map<String, List<String>> {
        val index = HashMap<String, MutableList<String>>()
        for (record in byId.values) {
            val parentId = record.parentId ?: continue
            if (record.id in ZEN_BOOKMARK_ROOT_IDS) continue
            index.getOrPut(parentId) { mutableListOf() } += record.id
        }
        return index
    }

    private fun appendedUnder(id: String, destinationId: String, byId: Map<String, ZenBookmarkRecord>): Boolean {
        if (destinationId != ZEN_BOOKMARKS_UNFILED) return false
        val record = byId[id] ?: return false
        val parentId = record.parentId ?: return false
        return byId[parentId]?.kind != BookmarkNodeKind.FOLDER
    }

    private fun descendantIds(
        id: String,
        byId: Map<String, ZenBookmarkRecord>,
        children: Map<String, List<String>>,
    ): Set<String> {
        val result = mutableSetOf<String>()
        val pending = ArrayDeque(listOf(id))
        while (pending.isNotEmpty()) {
            val folder = byId[pending.removeLast()] ?: continue
            if (folder.kind != BookmarkNodeKind.FOLDER) continue
            val edges = folder.children.asSequence() + children[folder.id].orEmpty().asSequence()
            for (child in edges) {
                if (child in ZEN_BOOKMARK_ROOT_IDS) continue
                if (child !in byId) continue
                if (result.add(child)) pending.addLast(child)
            }
        }
        return result
    }

    private fun keptById(kept: List<ZenBookmarkRecord>): Map<String, ZenBookmarkRecord> {
        val byId = LinkedHashMap<String, ZenBookmarkRecord>()
        for (record in kept) byId.putIfAbsent(record.id, record)
        return byId
    }

    private fun isMobileOccupied(collection: List<JSONObject>): Boolean = collection.any { raw ->
        if ((raw.opt("deleted") as? Boolean) == true) return@any false
        if ((raw.opt("id") as? String) != ZEN_BOOKMARKS_MOBILE) return@any false
        val kind = (ZenBookmarksDecoder.decode(raw) as? ZenBookmarkDecode.Kept)?.record?.kind
        kind != BookmarkNodeKind.FOLDER
    }

    private fun mobileWithChild(folder: ZenBookmarkRecord, id: String): JSONObject {
        val children = if (id in folder.children) folder.children else folder.children + id
        return JSONObject(folder.cleartext.toString()).put("children", stringArray(children))
    }

    private fun newMobileRecord(childId: String, dateAdded: Long): JSONObject = JSONObject()
        .put("id", ZEN_BOOKMARKS_MOBILE)
        .put("type", "folder")
        .put("parentid", ZEN_BOOKMARKS_PLACES)
        .put("parentName", "")
        .put("title", ZEN_BOOKMARKS_MOBILE)
        .put("children", stringArray(listOf(childId)))
        .put("dateAdded", dateAdded)
}

internal fun decodedDateAdded(raw: Any?): Long? = when (raw) {
    is Int -> raw.toLong()
    is Long -> raw
    is Short -> raw.toLong()
    is Byte -> raw.toLong()
    is Number -> {
        val value = raw.toDouble()
        if (!value.isFinite() || value < -LONG_LIMIT_AS_DOUBLE || value >= LONG_LIMIT_AS_DOUBLE) null else value.toLong()
    }
    else -> null
}

private const val LONG_LIMIT_AS_DOUBLE = 9_223_372_036_854_775_808.0

object BookmarkUrl {
    fun same(a: String?, b: String?): Boolean =
        a != null && b != null && (a == b || key(a) == key(b))

    fun key(url: String): String {
        if (!url.endsWith("/")) return url
        val parts = runCatching { URI(url) }.getOrNull() ?: return url
        if (parts.host == null || parts.path != "/" || parts.query != null || parts.fragment != null) return url
        return url.dropLast(1)
    }
}

private fun stringEntries(array: JSONArray?): List<String> {
    if (array == null) return emptyList()
    val values = mutableListOf<String>()
    for (index in 0 until array.length()) {
        (array.opt(index) as? String)?.let(values::add)
    }
    return values
}

private fun stringArray(values: List<String>): JSONArray =
    JSONArray().apply { values.forEach(::put) }
