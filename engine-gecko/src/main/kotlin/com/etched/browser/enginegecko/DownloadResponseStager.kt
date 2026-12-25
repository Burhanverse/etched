// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Petal (GPL-3.0-or-later)

package com.etched.browser.enginegecko

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream

internal class DownloadResponseStager(private val directory: File) {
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
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create response staging directory")
        }
        val target = stagingFile(requestId)
        val partial = File(target.parentFile, "${target.name}.partial")
        if (target.exists()) throw IOException("Response staging file already exists")
        try {
            var copied = 0L
            body.use { input ->
                FileOutputStream(partial).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        beforeRead()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        copied += count
                        onBytesCopied(copied)
                    }
                }
            }
            if (expectedBytes > 0L && copied != expectedBytes) {
                throw IOException("The browser response ended before all expected bytes were saved")
            }
            if (!partial.renameTo(target)) {
                throw IOException("Could not finalize the staged response")
            }
            return target
        } catch (error: Throwable) {
            partial.delete()
            target.delete()
            throw error
        }
    }
}
