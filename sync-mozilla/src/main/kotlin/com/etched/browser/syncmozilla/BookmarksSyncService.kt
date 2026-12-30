// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import com.etched.browser.browser.AtomicFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicLong

enum class BookmarkSaveResult { SAVED, ALREADY_SAVED }

enum class BookmarkDeleteResult { DELETED, CHANGED, RESTORED }

const val ZEN_BOOKMARKS_READ_ONLY_MESSAGE = "Synced bookmarks are read-only for this account."

class BookmarksReadOnlyException : Exception(ZEN_BOOKMARKS_READ_ONLY_MESSAGE)

data class BookmarksFetchResult(
    val tree: List<BookmarkNode>,
    val writable: Boolean,
    val lastModified: String?,
)

/**
 * Firefox Sync `bookmarks` collection service (SPEC §7.6): strict version-2 `meta/global` gate,
 * conditional POST, single retry on 412 or partial per-record outcomes, and atomic per-account cache.
 */
object BookmarksSyncService {
    const val COLLECTION = "bookmarks"
    private const val CACHE_FILE = "zen-bookmarks-cache.json"

    private val cacheGeneration = AtomicLong(0L)
    private val readSequence = AtomicLong(0L)
    private val cachedReadId = AtomicLong(0L)
    private var cachedVersion: Double? = null
    private val cacheLock = Any()

    suspend fun fetchTree(
        client: SyncClient,
        filesDir: File? = null,
        accountUid: String? = null,
        capturedGeneration: Long? = null,
    ): BookmarksFetchResult = withContext(Dispatchers.IO) {
        val gen = capturedGeneration ?: cacheGeneration.get()
        val readId = readSequence.incrementAndGet()
        val read = client.getCollectionWithMetadata(COLLECTION)
        val writable = ZenBookmarksWriter.isWritable(runCatching { client.metaGlobalPayload() }.getOrNull())
        val cleartexts = read.records.mapNotNull { record ->
            runCatching { client.decryptRecord(COLLECTION, record) }.getOrNull()
        }
        val tree = ZenBookmarksTree.build(cleartexts)
        if (filesDir != null) {
            cache(filesDir, tree, gen, accountUid, readId, cacheVersion(read.lastModified))
        }
        BookmarksFetchResult(tree = tree, writable = writable, lastModified = read.lastModified)
    }

    fun currentCacheGeneration(): Long = cacheGeneration.get()

    fun cachedTree(filesDir: File, accountUid: String?): List<BookmarkNode>? {
        val file = File(filesDir, CACHE_FILE)
        val text = runCatching { if (file.isFile) file.readText(Charsets.UTF_8) else null }.getOrNull()
        if (text.isNullOrBlank()) return null
        return ZenBookmarksCache.decode(text, accountUid)
    }

    fun clearCache(filesDir: File) {
        synchronized(cacheLock) {
            cacheGeneration.incrementAndGet()
            runCatching { File(filesDir, CACHE_FILE).delete() }
            cachedReadId.set(0L)
            cachedVersion = null
        }
    }

    suspend fun add(
        client: SyncClient,
        url: String,
        title: String,
        id: String = ZenBookmarksWriter.newBookmarkId(),
        now: Long = System.currentTimeMillis(),
        parentId: String? = null,
        renew: (suspend () -> SyncClient)? = null,
    ): BookmarkSaveResult = write(
        session = EditSession(client, renew),
        detail = "add bookmark '$id'",
        plan = { records, meta, previous ->
            ZenBookmarksWriter.planAdd(records, meta, url, title, id, now, previous, parentId)
        },
        onSaved = { BookmarkSaveResult.SAVED },
        onAlreadySaved = { BookmarkSaveResult.ALREADY_SAVED },
    )

    suspend fun move(
        client: SyncClient,
        id: String,
        parentId: String,
        placement: BookmarkMovePlacement = BookmarkMovePlacement.End,
        from: String? = null,
        renew: (suspend () -> SyncClient)? = null,
        expectedBmkUri: String? = null,
    ) = write(
        session = EditSession(client, renew),
        detail = "move bookmark '$id'",
        plan = { records, meta, _ ->
            ZenBookmarksWriter.planMove(records, meta, id, parentId, placement, from, expectedBmkUri)
        },
        onSaved = { Unit },
        onAlreadySaved = { Unit },
    )

    suspend fun rename(
        client: SyncClient,
        id: String,
        title: String,
        renew: (suspend () -> SyncClient)? = null,
    ) = write(
        session = EditSession(client, renew),
        detail = "rename bookmark '$id'",
        plan = { records, meta, _ -> ZenBookmarksWriter.planRename(records, meta, id, title) },
        onSaved = { Unit },
        onAlreadySaved = { Unit },
    )

    suspend fun delete(
        client: SyncClient,
        id: String,
        expectedBmkUri: String? = null,
        renew: (suspend () -> SyncClient)? = null,
    ): BookmarkDeleteResult = withContext(Dispatchers.IO) {
        val session = EditSession(client, renew)
        var previous: BookmarkPostResult? = null
        var lastFailure: PostOutcome = PostOutcome.Applied
        for (attempt in 0 until 2) {
            val (read, meta) = session.request { active ->
                active.getCollectionWithMetadata(COLLECTION) to active.metaGlobalPayload()
            }
            when (
                val plan = ZenBookmarksWriter.planDelete(
                    collection = cleartexts(session.current, read.records),
                    metaGlobal = meta,
                    id = id,
                    expectedBmkUri = expectedBmkUri,
                    previous = previous,
                )
            ) {
                is BookmarkWritePlan.Post -> {
                    when (val outcome = session.request { it.postRecords(COLLECTION, plan.records, read.lastModified) }) {
                        is PostOutcome.Applied -> return@withContext BookmarkDeleteResult.DELETED
                        is PostOutcome.PartialFailure -> {
                            previous = previousOf(outcome)
                            lastFailure = outcome
                        }
                        is PostOutcome.PreconditionFailed -> {
                            previous = null
                            lastFailure = outcome
                        }
                    }
                }
                BookmarkWritePlan.Saved -> return@withContext BookmarkDeleteResult.DELETED
                BookmarkWritePlan.Changed -> return@withContext BookmarkDeleteResult.CHANGED
                BookmarkWritePlan.Restored -> return@withContext BookmarkDeleteResult.RESTORED
                BookmarkWritePlan.ReadOnly -> throw BookmarksReadOnlyException()
                BookmarkWritePlan.InvalidTarget,
                BookmarkWritePlan.NotFound,
                -> throw SyncError.TargetMissing
                BookmarkWritePlan.AlreadySaved,
                BookmarkWritePlan.MobileOccupied,
                -> throw SyncError.Conflict("delete bookmark '$id': invalid plan")
            }
        }
        throw SyncError.Conflict("delete bookmark '$id': ${failureSummary(lastFailure)}")
    }

    private suspend fun <T> write(
        session: EditSession,
        detail: String,
        plan: (List<JSONObject>, String?, BookmarkPostResult?) -> BookmarkWritePlan,
        onSaved: () -> T,
        onAlreadySaved: () -> T,
    ): T = withContext(Dispatchers.IO) {
        var previous: BookmarkPostResult? = null
        var lastFailure: PostOutcome = PostOutcome.Applied
        for (attempt in 0 until 2) {
            val (read, meta) = session.request { active ->
                active.getCollectionWithMetadata(COLLECTION) to active.metaGlobalPayload()
            }
            val records = cleartexts(session.current, read.records)
            when (val planned = plan(records, meta, previous)) {
                is BookmarkWritePlan.Post -> {
                    when (val outcome = session.request { it.postRecords(COLLECTION, planned.records, read.lastModified) }) {
                        is PostOutcome.Applied -> return@withContext onSaved()
                        is PostOutcome.PartialFailure -> {
                            previous = previousOf(outcome)
                            lastFailure = outcome
                        }
                        is PostOutcome.PreconditionFailed -> {
                            previous = null
                            lastFailure = outcome
                        }
                    }
                }
                BookmarkWritePlan.AlreadySaved -> return@withContext onAlreadySaved()
                BookmarkWritePlan.Saved -> return@withContext onSaved()
                BookmarkWritePlan.ReadOnly -> throw BookmarksReadOnlyException()
                BookmarkWritePlan.MobileOccupied -> throw SyncError.Conflict("$detail: the mobile id is not a folder")
                BookmarkWritePlan.NotFound,
                BookmarkWritePlan.InvalidTarget,
                BookmarkWritePlan.Changed,
                BookmarkWritePlan.Restored,
                -> throw SyncError.TargetMissing
            }
        }
        throw SyncError.Conflict("$detail: ${failureSummary(lastFailure)}")
    }

    private fun previousOf(outcome: PostOutcome.PartialFailure): BookmarkPostResult {
        val failed = linkedMapOf<String, String>()
        failed.putAll(outcome.failed)
        for (id in outcome.missingIds) failed.putIfAbsent(id, "missing")
        return BookmarkPostResult(
            success = outcome.success,
            failed = failed,
            requested = outcome.success + failed.keys,
        )
    }

    private fun cleartexts(client: SyncClient, records: List<JSONObject>): List<JSONObject> =
        records.map { record ->
            try {
                client.decryptRecord(COLLECTION, record, requirePayload = true)
            } catch (_: Exception) {
                throw SyncError.IncompleteRead
            }
        }

    private fun failureSummary(outcome: PostOutcome): String = when (outcome) {
        is PostOutcome.PreconditionFailed -> "conditional write lost the race twice"
        is PostOutcome.PartialFailure -> "batch rejected (failed=${outcome.failed.keys}, missing=${outcome.missingIds})"
        is PostOutcome.Applied -> "applied"
    }

    private class EditSession(
        private var client: SyncClient,
        private val renew: (suspend () -> SyncClient)?,
    ) {
        val current: SyncClient get() = client

        suspend fun <T> request(block: suspend (SyncClient) -> T): T =
            try {
                block(client)
            } catch (unauthorized: SyncError.Unauthorized) {
                client = renew?.invoke() ?: throw unauthorized
                block(client)
            }
    }

    internal fun cacheVersion(lastModified: String?): Double? =
        lastModified?.toDoubleOrNull()?.takeIf { it > 0 }

    internal fun supersedesCache(
        version: Double?,
        readId: Long,
        cachedVer: Double?,
        cachedId: Long,
    ): Boolean {
        if (version != null && cachedVer != null) {
            if (version < cachedVer) return false
            if (version > cachedVer) return true
        }
        return readId > cachedId
    }

    private fun cache(
        filesDir: File,
        tree: List<BookmarkNode>,
        generation: Long,
        accountUid: String?,
        readId: Long,
        version: Double?,
    ) {
        synchronized(cacheLock) {
            if (generation != cacheGeneration.get()) return
            if (!supersedesCache(version, readId, cachedVersion, cachedReadId.get())) return
            val written = runCatching {
                filesDir.mkdirs()
                AtomicFiles.writeUtf8(File(filesDir, CACHE_FILE), ZenBookmarksCache.encode(tree, accountUid))
                true
            }.getOrDefault(false)
            if (!written) return
            cachedReadId.set(readId)
            cachedVersion = version
        }
    }
}
