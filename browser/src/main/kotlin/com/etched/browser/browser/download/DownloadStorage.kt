// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0 — DownloadPlacement / MediaStore destination handling

package com.etched.browser.browser.download

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * MediaStore.Downloads destination handling.
 *
 * Single-stream/unknown-size downloads stream straight into a pending item
 * (IS_PENDING=1, flipped to 0 on success, deleted on failure). Segmented
 * downloads write into an app-private `.part` file and are committed here at
 * FINALIZING time, unless the MediaStore fd proves seekable (probed lazily).
 */
class MediaStoreDownloadStorage(context: Context) {
    private val appContext = context.applicationContext

    fun downloadsDir(): File =
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)

    fun freeSpaceBytes(): Long = runCatching {
        val dir = downloadsDir().takeIf { it.exists() } ?: appContext.cacheDir
        val stat = StatFs(dir.path)
        stat.availableBytes
    }.getOrDefault(0L)

    fun hasFreeSpace(neededBytes: Long): Boolean {
        if (neededBytes <= 0L) return true
        val free = freeSpaceBytes()
        return free == 0L || free >= neededBytes // 0 = could not stat; let the fs decide
    }

    fun partDir(): File = File(appContext.filesDir, "downloads-parts").apply { mkdirs() }

    fun partFileFor(id: String): File = File(partDir(), "$id.part")

    fun responseStagingDir(isPrivate: Boolean = false): File =
        if (isPrivate) {
            File(appContext.cacheDir, "etched-private-download-response-staging").apply { mkdirs() }
        } else {
            File(appContext.filesDir, "download-response-staging").apply { mkdirs() }
        }

    /** Deletes stale transfer parts and unfinished response captures; returns swept count. */
    fun sweepStaleParts(
        maxAgeMs: Long = DEFAULT_STALE_PART_AGE_MS,
        activePaths: Set<String> = emptySet(),
    ): Int {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        var swept = 0
        partDir().listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff && file.delete()) swept++
        }
        responseStagingDir().listFiles()?.forEach { file ->
            if (file.isFile &&
                file.name.endsWith(".partial") &&
                file.lastModified() < cutoff &&
                file.absolutePath !in activePaths &&
                file.delete()
            ) {
                swept++
            }
        }
        responseStagingDir(isPrivate = true).listFiles()?.forEach { file ->
            if (file.isFile &&
                file.lastModified() < cutoff &&
                file.absolutePath !in activePaths &&
                file.delete()
            ) {
                swept++
            }
        }
        val drainDir = File(appContext.cacheDir, "etched-downloads")
        drainDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.startsWith("drain-") && file.lastModified() < cutoff && file.delete()) swept++
        }
        return swept
    }

    fun existingDisplayNames(): Set<String> {
        val names = LinkedHashSet<String>()
        runCatching {
            appContext.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Downloads.DISPLAY_NAME),
                null, null, null,
            )?.use { cursor ->
                val idx = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                while (cursor.moveToNext()) cursor.getString(idx)?.let { names += it }
            }
        }
        return names
    }

    internal fun resolvedPendingSpec(displayName: String): Pair<String, String> =
        displayName to DownloadFilenameResolver.mimeTypeForFilename(displayName)

    internal fun buildPendingValues(displayName: String, relativePath: String = "Download"): ContentValues {
        val (name, resolvedMime) = resolvedPendingSpec(displayName)
        return ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
            put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
    }

    internal fun buildRenameValues(displayName: String): ContentValues {
        val (name, resolvedMime) = resolvedPendingSpec(displayName)
        return ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
        }
    }

    fun queryDisplayName(uri: Uri): String? = runCatching {
        appContext.contentResolver.query(
            uri,
            arrayOf(MediaStore.Downloads.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(MediaStore.Downloads.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
            } else {
                null
            }
        }
    }.getOrNull()

    fun createPending(displayName: String, @Suppress("UNUSED_PARAMETER") mimeType: String?, relativePath: String = "Download"): Uri? {
        val values = buildPendingValues(displayName, relativePath)
        return runCatching {
            appContext.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        }.getOrNull()
    }

    fun openSink(uri: Uri): DownloadSink? = runCatching {
        val stream = appContext.contentResolver.openOutputStream(uri, "w")
            ?: return null
        StreamSink(stream)
    }.getOrNull()

    /** Opens a positional sink over a seekable MediaStore fd (resume without copying), or null. */
    fun openFdSink(uri: Uri): DownloadSink? {
        if (!probeSeekable(uri)) return null
        val pfd = runCatching { appContext.contentResolver.openFileDescriptor(uri, "rw") }.getOrNull()
            ?: return null
        val channel = runCatching { FileOutputStream(pfd.fileDescriptor).channel }.getOrNull()
            ?: run { runCatching { pfd.close() }; return null }
        return object : DownloadSink {
            @Volatile private var maxEnd: Long = runCatching { channel.size() }.getOrDefault(0L)
            override fun writeAt(offset: Long, buffer: ByteArray, length: Int) {
                val buf = java.nio.ByteBuffer.wrap(buffer, 0, length)
                var pos = offset
                while (buf.hasRemaining()) pos += channel.write(buf, pos).toLong()
                if (offset + length > maxEnd) maxEnd = offset + length
            }
            override fun flush() { runCatching { channel.force(false) } }
            override fun length(): Long = maxEnd
            override fun close() {
                runCatching { channel.close() }
                runCatching { pfd.close() }
            }
        }
    }

    fun rename(uri: Uri, displayName: String): String? {
        val values = buildRenameValues(displayName)
        runCatching { appContext.contentResolver.update(uri, values, null, null) }
        return queryDisplayName(uri)
    }

    fun publish(uri: Uri) {
        val values = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
        runCatching { appContext.contentResolver.update(uri, values, null, null) }
    }

    fun delete(uri: Uri) {
        runCatching { appContext.contentResolver.delete(uri, null, null) }
    }

    /** Probes whether a MediaStore fd can be positioned for random-access writes. */
    fun probeSeekable(uri: Uri): Boolean = runCatching {
        appContext.contentResolver.openFileDescriptor(uri, "rw")?.use { pfd ->
            val channel = FileOutputStream(pfd.fileDescriptor).channel
            channel.position(0L)
            true
        } ?: false
    }.getOrDefault(false)

    /**
     * Commits a completed `.part` file into a fresh pending MediaStore item and
     * publishes it. [onProgress] reports 0..100 for the FINALIZING state.
     */
    fun commitPartFile(
        part: File,
        displayName: String,
        @Suppress("UNUSED_PARAMETER") mimeType: String?,
        relativePath: String = "Download",
        onProgress: (Int) -> Unit = {},
    ): Uri? {
        val resolvedMime = DownloadFilenameResolver.mimeTypeForFilename(displayName)
        val uri = createPending(displayName, resolvedMime, relativePath) ?: return null
        val total = part.length()
        try {
            val out = appContext.contentResolver.openOutputStream(uri, "w") ?: run {
                delete(uri); return null
            }
            out.use { output ->
                FileInputStream(part).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        copied += read
                        if (total > 0L) onProgress(((copied * 100L) / total).toInt().coerceIn(0, 100))
                    }
                }
            }
            onProgress(100)
            publish(uri)
            return uri
        } catch (_: Throwable) {
            delete(uri)
            return null
        }
    }

    companion object {
        const val DEFAULT_STALE_PART_AGE_MS = 7L * 24 * 60 * 60 * 1000L
    }
}
