// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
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

    fun writeBytes(target: File, writer: (OutputStream) -> Unit) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        try {
            FileOutputStream(tmp).use { output ->
                writer(output)
                output.flush()
                output.fd.sync()
            }
            Files.move(
                tmp.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (e: IOException) {
            try {
                Files.deleteIfExists(tmp.toPath())
            } catch (cleanupError: IOException) {
                e.addSuppressed(cleanupError)
            }
            throw e
        }
    }
}
