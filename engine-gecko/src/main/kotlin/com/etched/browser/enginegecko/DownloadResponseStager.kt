// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Petal (GPL-3.0-or-later)

package com.etched.browser.enginegecko

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal class DownloadResponseStager(
    private val directory: File,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val minFreeSpaceBytes: Long = DEFAULT_MIN_FREE_SPACE_BYTES,
    private val availableBytesProvider: () -> Long = { runCatching { directory.usableSpace }.getOrDefault(0L) },
) {
    fun stagingFile(requestId: String): File {
        val safeId = requestId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
            .takeIf { it.isNotBlank() }
            ?: throw IOException("Invalid response staging identifier")
        return File(directory, "response-$safeId.tmp")
    }

    fun stage(
        requestId: String,
        body: InputStream,
        beforeRead: () -> Unit = {},
        onBytesCopied: (Long) -> Unit = {},
        expectedBytes: Long = -1L,
    ): File {
        val normalizedExpected = if (expectedBytes > 0L) expectedBytes else -1L
        var target: File? = null
        var partial: File? = null
        try {
            body.use { input ->
                if (!directory.exists() && !directory.mkdirs()) {
                    throw IOException("Could not create response staging directory")
                }
                if (normalizedExpected > maxBytes) {
                    throw IOException("The browser response exceeds the staging size limit")
                }
                val initialFree = availableBytesProvider()
                if (initialFree > 0L) {
                    val needed = if (normalizedExpected > 0L) {
                        normalizedExpected + minFreeSpaceBytes
                    } else {
                        minFreeSpaceBytes
                    }
                    if (initialFree < needed) {
                        throw IOException("Not enough free storage to save this download")
                    }
                }
                val resolvedTarget = stagingFile(requestId)
                val resolvedPartial = File(resolvedTarget.parentFile, "${resolvedTarget.name}.partial")
                target = resolvedTarget
                partial = resolvedPartial
                if (resolvedTarget.exists()) throw IOException("Response staging file already exists")
                var copied = 0L
                var nextSpaceCheckBytes = SPACE_CHECK_INTERVAL_BYTES
                FileOutputStream(resolvedPartial).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        beforeRead()
                        val count = input.read(buffer)
                        if (count < 0) break
                        copied += count
                        if (copied > maxBytes) {
                            throw IOException("The browser response exceeds the staging size limit")
                        }
                        if (copied >= nextSpaceCheckBytes) {
                            val free = availableBytesProvider()
                            if (free > 0L && free <= minFreeSpaceBytes) {
                                throw IOException("Not enough free storage to save this download")
                            }
                            nextSpaceCheckBytes = copied + SPACE_CHECK_INTERVAL_BYTES
                        }
                        output.write(buffer, 0, count)
                        onBytesCopied(copied)
                    }
                    output.flush()
                    runCatching { output.fd.sync() }
                }
                if (normalizedExpected > 0L && copied != normalizedExpected) {
                    throw IOException("The browser response ended before all expected bytes were saved")
                }
                try {
                    Files.move(
                        resolvedPartial.toPath(),
                        resolvedTarget.toPath(),
                        StandardCopyOption.ATOMIC_MOVE,
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(
                        resolvedPartial.toPath(),
                        resolvedTarget.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                }
                return resolvedTarget
            }
        } catch (error: Throwable) {
            partial?.delete()
            target?.delete()
            throw error
        }
    }

    companion object {
        const val DEFAULT_MAX_BYTES: Long = 2L * 1024L * 1024L * 1024L // 2 GiB
        const val PRIVATE_MAX_BYTES: Long = 256L * 1024L * 1024L // 256 MiB cache cap
        const val DEFAULT_MIN_FREE_SPACE_BYTES: Long = 32L * 1024L * 1024L // 32 MiB reserve
        private const val SPACE_CHECK_INTERVAL_BYTES: Long = 1024L * 1024L
    }
}
