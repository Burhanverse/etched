// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Atomic file writer that fsyncs the temporary file before replacing the target.
 */
object AtomicFiles {

    fun writeUtf8(target: File, content: String) {
        writeBytes(target) { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
        }
    }

    /**
     * Preserves the previous [target] as `<name>.bak` before atomically replacing [target].
     */
    fun writeUtf8WithBackup(target: File, content: String) {
        if (target.isFile && target.length() > 0L) {
            val backup = File(target.parentFile, "${target.name}.bak")
            val backupTmp = File(target.parentFile, "${target.name}.bak.tmp")
            runCatching {
                Files.copy(
                    target.toPath(),
                    backupTmp.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
                moveReplacing(backupTmp, backup)
            }.onFailure {
                runCatching { Files.deleteIfExists(backupTmp.toPath()) }
            }
        }
        writeUtf8(target, content)
    }

    fun writeBytes(target: File, writer: (OutputStream) -> Unit) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        try {
            FileOutputStream(tmp).use { output ->
                writer(output)
                output.flush()
                output.fd.sync()
            }
            moveReplacing(tmp, target)
        } catch (e: IOException) {
            try {
                Files.deleteIfExists(tmp.toPath())
            } catch (cleanupError: IOException) {
                e.addSuppressed(cleanupError)
            }
            throw e
        }
    }

    internal fun moveReplacing(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}
