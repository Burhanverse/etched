// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Petal (https://github.com/shreyagarwal72/petal), GPL-3.0-or-later

package com.etched.browser.browser.sync

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.ByteArrayOutputStream

sealed class SyncStorageException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class PermissionLost(message: String, cause: Throwable? = null) : SyncStorageException(message, cause)
    class AuthFailed(message: String, cause: Throwable? = null) : SyncStorageException(message, cause)
    class FolderUnavailable(message: String, cause: Throwable? = null) : SyncStorageException(message, cause)
    class StillSyncing(message: String) : SyncStorageException(message)
    class WriteFailed(message: String, cause: Throwable? = null) : SyncStorageException(message, cause)
    class VaultCorrupt(message: String) : SyncStorageException(message)
    class RateLimited(message: String, val retryAfterSeconds: Long? = null, cause: Throwable? = null) :
        SyncStorageException(message, cause)
    class StorageFull(message: String, cause: Throwable? = null) : SyncStorageException(message, cause)
    class PreconditionFailed(message: String, cause: Throwable? = null) : SyncStorageException(message, cause)
}

data class SyncFileEntry(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val etag: String? = null,
)

/**
 * Abstraction over SAF document trees, WebDAV servers, and test/simulator backends.
 * Paths are relative to the root sync folder (e.g. "EtchedSync/vault.meta.esync").
 */
interface SyncFolderBackend {
    val requiresNetwork: Boolean get() = false
    suspend fun folderDisplayName(): String?
    /**
     * Lightweight wake-up ping executed before syncing remote backends that may hibernate
     * or sleep between syncs. Local folder backends do nothing.
     */
    suspend fun ping() {}
    suspend fun list(dirPath: String): List<SyncFileEntry>
    suspend fun stat(filePath: String): SyncFileEntry?
    suspend fun readBytes(filePath: String, maxBytes: Int = MAX_READ_BYTES): ByteArray?
    suspend fun writeBytes(filePath: String, bytes: ByteArray)
    suspend fun writeBytesIfAbsent(filePath: String, bytes: ByteArray): Boolean {
        if (stat(filePath) != null) return false
        writeBytes(filePath, bytes)
        return true
    }
    suspend fun rename(filePath: String, newName: String): Boolean
    suspend fun delete(filePath: String): Boolean
    suspend fun mkdirs(dirPath: String)

    companion object {
        const val MAX_READ_BYTES = 32 * 1024 * 1024
    }
}

/**
 * Storage Access Framework (DocumentsContract) implementation for user-chosen folders
 * (Syncthing, Nextcloud, Google Drive, SD card, USB).
 */
class SafSyncFolderBackend(
    context: Context,
    private val treeUri: Uri,
) : SyncFolderBackend {

    private val appContext = context.applicationContext
    private val cr = appContext.contentResolver

    override suspend fun folderDisplayName(): String? = runCatching {
        val doc = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        cr.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    override suspend fun list(dirPath: String): List<SyncFileEntry> {
        val dirDocId = resolveDocId(dirPath, createDirs = false) ?: return emptyList()
        return listChildrenByDocId(dirDocId)
    }

    override suspend fun stat(filePath: String): SyncFileEntry? {
        val parts = splitPath(filePath)
        if (parts.isEmpty()) return null
        val parentDocId = resolveDocId(parts.dropLast(1), createDirs = false) ?: return null
        val name = parts.last()
        return listChildrenByDocId(parentDocId).firstOrNull { it.name == name }
    }

    override suspend fun readBytes(filePath: String, maxBytes: Int): ByteArray? {
        val docId = resolveDocId(filePath, createDirs = false) ?: return null
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        return try {
            cr.openInputStream(uri)?.use { stream ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(64 * 1024)
                var total = 0
                while (true) {
                    val n = stream.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > maxBytes) {
                        throw SyncStorageException.VaultCorrupt("Sync file exceeds $maxBytes byte limit")
                    }
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        } catch (e: SecurityException) {
            throw SyncStorageException.PermissionLost("Etched lost access to the sync folder. Choose the folder again.", e)
        } catch (e: SyncStorageException) {
            throw e
        } catch (e: IllegalArgumentException) {
            throw SyncStorageException.FolderUnavailable("Sync folder is unavailable. Choose the folder again.", e)
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun writeBytes(filePath: String, bytes: ByteArray) {
        val parts = splitPath(filePath)
        if (parts.isEmpty()) throw SyncStorageException.WriteFailed("Invalid sync file path")
        val parentDocId = resolveDocId(parts.dropLast(1), createDirs = true)
            ?: throw SyncStorageException.WriteFailed("Couldn't create sync directory")
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        val name = parts.last()
        try {
            val existing = findChildDocId(parentDocId, name)
            var targetUri = existing?.let { DocumentsContract.buildDocumentUriUsingTree(treeUri, it) }
                ?: DocumentsContract.createDocument(cr, parentUri, MIME_BINARY, name)
                ?: throw SyncStorageException.WriteFailed("Couldn't create $name in sync folder")

            var stream = runCatching { cr.openOutputStream(targetUri, "wt") }.getOrNull()
            if (stream == null) {
                runCatching { DocumentsContract.deleteDocument(cr, targetUri) }
                targetUri = DocumentsContract.createDocument(cr, parentUri, MIME_BINARY, name)
                    ?: throw SyncStorageException.WriteFailed("Couldn't recreate $name in sync folder")
                stream = cr.openOutputStream(targetUri, "w")
                    ?: throw SyncStorageException.WriteFailed("Couldn't open $name for writing")
            }
            stream.use { s ->
                s.write(bytes)
                s.flush()
            }
        } catch (e: SecurityException) {
            throw SyncStorageException.PermissionLost("Etched lost write access to the sync folder.", e)
        } catch (e: SyncStorageException) {
            throw e
        } catch (e: Exception) {
            throw SyncStorageException.WriteFailed("Failed writing $name: ${e.message ?: e.javaClass.simpleName}", e)
        }
    }

    override suspend fun rename(filePath: String, newName: String): Boolean {
        val docId = resolveDocId(filePath, createDirs = false) ?: return false
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        return try {
            DocumentsContract.renameDocument(cr, uri, newName) != null
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun delete(filePath: String): Boolean {
        val docId = resolveDocId(filePath, createDirs = false) ?: return false
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        return try {
            DocumentsContract.deleteDocument(cr, uri)
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun mkdirs(dirPath: String) {
        resolveDocId(dirPath, createDirs = true)
            ?: throw SyncStorageException.WriteFailed("Couldn't create directory $dirPath")
    }

    private fun splitPath(path: String): List<String> =
        path.split('/').filter { it.isNotBlank() }

    private fun resolveDocId(path: String, createDirs: Boolean): String? =
        resolveDocId(splitPath(path), createDirs)

    private fun resolveDocId(segments: List<String>, createDirs: Boolean): String? {
        var curDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (e: Exception) {
            throw SyncStorageException.FolderUnavailable("Sync folder is unavailable.", e)
        }
        for (seg in segments) {
            val childId = findChildDocId(curDocId, seg)
            if (childId != null) {
                curDocId = childId
            } else if (createDirs) {
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, curDocId)
                val created = try {
                    DocumentsContract.createDocument(cr, parentUri, DocumentsContract.Document.MIME_TYPE_DIR, seg)
                } catch (e: SecurityException) {
                    throw SyncStorageException.PermissionLost("Etched lost access to the sync folder.", e)
                } catch (e: Exception) {
                    throw SyncStorageException.WriteFailed("Couldn't create directory $seg", e)
                } ?: return null
                curDocId = DocumentsContract.getDocumentId(created)
            } else {
                return null
            }
        }
        return curDocId
    }

    private fun findChildDocId(parentDocId: String, name: String): String? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        )
        try {
            cr.query(childrenUri, cols, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    if (c.getString(1) == name) return c.getString(0)
                }
            }
        } catch (e: SecurityException) {
            throw SyncStorageException.PermissionLost("Etched lost access to the sync folder.", e)
        } catch (e: IllegalArgumentException) {
            throw SyncStorageException.FolderUnavailable("Sync folder is no longer available.", e)
        }
        return null
    }

    private fun listChildrenByDocId(parentDocId: String): List<SyncFileEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val out = ArrayList<SyncFileEntry>()
        try {
            cr.query(childrenUri, cols, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0) ?: continue
                    val mime = c.getString(1) ?: ""
                    val size = if (c.isNull(2)) 0L else c.getLong(2)
                    val mod = if (c.isNull(3)) 0L else c.getLong(3)
                    out.add(
                        SyncFileEntry(
                            name = name,
                            isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                            sizeBytes = size,
                            lastModifiedMs = mod,
                        ),
                    )
                }
            }
        } catch (e: SecurityException) {
            throw SyncStorageException.PermissionLost("Etched lost access to the sync folder.", e)
        } catch (e: IllegalArgumentException) {
            throw SyncStorageException.FolderUnavailable("Sync folder is no longer available.", e)
        }
        return out
    }

    private companion object {
        const val MIME_BINARY = "application/octet-stream"
    }
}
