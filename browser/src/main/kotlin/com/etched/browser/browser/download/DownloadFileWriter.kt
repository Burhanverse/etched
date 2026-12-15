// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0 — DownloadFileWriter

package com.etched.browser.browser.download

import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

/** Random-access destination for downloaded bytes (segmented writes land at offsets). */
interface DownloadSink : AutoCloseable {
    /** Writes [length] bytes from [buffer] at absolute [offset]. Thread-safe for file sinks. */
    fun writeAt(offset: Long, buffer: ByteArray, length: Int)

    fun flush()

    /** Current logical length (max written end), or -1 when unknown (stream sinks). */
    fun length(): Long = -1L
}

/** App-private `.part` file sink backed by a positional [FileChannel] writer. */
class FilePartSink(file: File) : DownloadSink {
    private val channel: FileChannel = FileChannel.open(
        file.toPath(),
        StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.READ,
    )
    @Volatile private var maxEnd: Long = runCatching { channel.size() }.getOrDefault(0L)

    override fun writeAt(offset: Long, buffer: ByteArray, length: Int) {
        if (length <= 0) return
        val toWrite = ByteBuffer.wrap(buffer, 0, length)
        var pos = offset
        while (toWrite.hasRemaining()) {
            pos += channel.write(toWrite, pos).toLong()
        }
        val end = offset + length
        if (end > maxEnd) maxEnd = end
    }

    override fun flush() {
        runCatching { channel.force(false) }
    }

    override fun length(): Long = maxEnd

    override fun close() {
        runCatching { channel.force(false) }
        runCatching { channel.close() }
    }
}

/** Sequential sink over an OutputStream (MediaStore pending item). Rejects non-sequential offsets. */
class StreamSink(private val out: OutputStream) : DownloadSink {
    private var position: Long = 0L

    @Synchronized
    override fun writeAt(offset: Long, buffer: ByteArray, length: Int) {
        require(offset == position) { "StreamSink requires sequential writes (offset=$offset position=$position)" }
        out.write(buffer, 0, length)
        position += length
    }

    override fun flush() = out.flush()

    override fun length(): Long = position

    override fun close() = out.close()
}

/** Preallocates [size] bytes (sparse where the filesystem allows) for segmented `.part` files. */
fun preallocate(file: File, size: Long) {
    if (size <= 0L) return
    FileChannel.open(
        file.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE,
    ).use { channel ->
        if (channel.size() < size) {
            // Writing a single zero byte at the last offset extends the file without
            // materializing every block on filesystems that support sparse files.
            val buf = ByteBuffer.wrap(byteArrayOf(0))
            channel.write(buf, size - 1L)
            channel.force(false)
        }
    }
}
