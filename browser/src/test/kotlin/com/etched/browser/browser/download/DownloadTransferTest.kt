// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.download

import com.etched.browser.engineapi.DownloadRequest
import com.etched.browser.engineapi.DownloadResponse
import com.etched.browser.engineapi.DownloadTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

class DownloadTransferTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val data = ByteArray(300_000) { (it % 251).toByte() }

    private class FakeResponse(
        override val statusCode: Int,
        override val headers: Map<String, String>,
        bodyBytes: ByteArray,
        private val truncateTo: Int = -1,
    ) : DownloadResponse {
        override val finalUri: String = "https://example.org/file.bin"
        override val body: InputStream =
            ByteArrayInputStream(if (truncateTo >= 0) bodyBytes.copyOf(truncateTo) else bodyBytes)
        override fun close() = body.close()
    }

    private class FakeTransport(
        private val bytes: ByteArray,
        private val supportsRanges: Boolean = true,
        private val truncateSlices: Boolean = false,
        private val ignoreRange: Boolean = false,
    ) : DownloadTransport {
        var lastRequest: DownloadRequest? = null
        var requestCount = 0
        var bytesServed = 0L

        override suspend fun execute(request: DownloadRequest): DownloadResponse {
            requestCount++
            bytesServed += (request.rangeEnd ?: (bytes.size - 1).toLong()) - (request.rangeStart ?: 0L) + 1
            lastRequest = request
            val start = request.rangeStart ?: 0L
            val end = request.rangeEnd ?: (bytes.size - 1).toLong()
            if (!supportsRanges || ignoreRange || request.rangeStart == null) {
                val slice = bytes.copyOfRange(0, if (truncateSlices) bytes.size - 10 else bytes.size)
                return FakeResponse(200, mapOf("ETag" to "\"v1\"", "Accept-Ranges" to "bytes"), slice)
            }
            val from = start.toInt().coerceIn(0, bytes.size)
            val toExclusive = (end + 1).toInt().coerceIn(from, bytes.size)
            val slice = bytes.copyOfRange(from, toExclusive)
            return FakeResponse(
                206,
                mapOf(
                    "Content-Range" to "bytes $from-${toExclusive - 1}/${bytes.size}",
                    "ETag" to "\"v1\"",
                    "Accept-Ranges" to "bytes",
                    "Content-Disposition" to "attachment; filename=\"file.bin\"",
                    "Content-Type" to "application/octet-stream",
                ),
                slice,
            )
        }
    }

    private fun request() = DownloadRequest(url = "https://example.org/file.bin", userAgent = "EtchedTest")

    @Test fun singleStreamWritesAndVerifiesLength() = runBlocking {
        val engine = DownloadTransferEngine(FakeTransport(data))
        val file = tempFolder.newFile("single.bin")
        FilePartSink(file).use { sink ->
            val outcome = engine.downloadSingle(request(), sink, control = TransferControl())
            assertEquals(data.size.toLong(), outcome.bytesWritten)
        }
        assertArrayEquals(data, file.readBytes())
    }

    @Test fun singleStreamRejectsTruncatedBody() = runBlocking {
        val engine = DownloadTransferEngine(FakeTransport(data, truncateSlices = true))
        val file = tempFolder.newFile("truncated.bin")
        try {
            FilePartSink(file).use { sink ->
                engine.downloadSingle(request(), sink, expectedTotal = data.size.toLong(), control = TransferControl())
            }
            fail("expected length mismatch")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("length mismatch"))
        }
    }

    @Test fun segmentedDownloadReassemblesFile() = runBlocking {
        val engine = DownloadTransferEngine(FakeTransport(data))
        val file = tempFolder.newFile("segmented.bin")
        preallocate(file, data.size.toLong())
        val parts = PartMap.equal(data.size.toLong(), 4)
        FilePartSink(file).use { sink ->
            engine.downloadSegmented(
                request(), sink, parts, data.size.toLong(), validator = "\"v1\"",
                control = TransferControl(), minSplitBytes = 10_000L,
            )
        }
        assertArrayEquals(data, file.readBytes())
        assertTrue(parts.all { it.complete })
    }

    @Test fun segmentedNeverSplitsActiveParts() = runBlocking {
        // Regression: split-on-demand used to split in-flight parts, duplicating
        // in-flight ranges (~10% wasted bytes on a 300 MB download).
        val transport = FakeTransport(data)
        val engine = DownloadTransferEngine(transport)
        val file = tempFolder.newFile("nosplit.bin")
        preallocate(file, data.size.toLong())
        val parts = PartMap.equal(data.size.toLong(), 4)
        FilePartSink(file).use { sink ->
            engine.downloadSegmented(
                request(), sink, parts, data.size.toLong(), validator = "\"v1\"",
                control = TransferControl(), minSplitBytes = 1_000L,
            )
        }
        assertArrayEquals(data, file.readBytes())
        // No range may be served twice: total served bytes == file size even
        // though a not-yet-started part may have been split safely.
        assertEquals(data.size.toLong(), transport.bytesServed)
        assertTrue(parts.size <= DownloadTransferEngine.MAX_PARTS)
    }

    @Test fun cancelledControlStopsSegmentedDownload() = runBlocking {
        val engine = DownloadTransferEngine(FakeTransport(data))
        val file = tempFolder.newFile("cancelled.bin")
        preallocate(file, data.size.toLong())
        val parts = PartMap.equal(data.size.toLong(), 4)
        val control = TransferControl()
        var threw = false
        try {
            FilePartSink(file).use { sink ->
                engine.downloadSegmented(
                    request(), sink, parts, data.size.toLong(), validator = "\"v1\"",
                    control = control, minSplitBytes = 10_000L,
                    onProgress = { control.cancel() },
                )
            }
        } catch (e: DownloadCancelledException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test fun probeReportsRangesAndValidator() = runBlocking {
        val engine = DownloadTransferEngine(FakeTransport(data))
        val probe = engine.probe(request())
        assertEquals(206, probe.statusCode)
        assertEquals(data.size.toLong(), probe.totalBytes)
        assertTrue(probe.acceptsRanges)
        assertEquals("\"v1\"", probe.etag)
        assertTrue(probe.contentDisposition!!.contains("file.bin"))
        assertEquals("application/octet-stream", probe.contentType)
    }

    @Test fun resumeWithRangeIgnoredFails() = runBlocking {
        val engine = DownloadTransferEngine(FakeTransport(data, ignoreRange = true))
        val file = tempFolder.newFile("resume.bin")
        try {
            FilePartSink(file).use { sink ->
                engine.downloadSingle(
                    request(), sink, startOffset = 1000L, expectedTotal = data.size.toLong(),
                    control = TransferControl(),
                )
            }
            fail("expected resume failure")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("ignored Range"))
        }
    }

    @Test fun validatorMismatchOnRangedPartThrows() = runBlocking {
        // DL-11: server answers 200 to If-Range requests (file changed) → engine must
        // signal ValidatorMismatchException so the manager can restart cleanly.
        val transport = object : DownloadTransport {
            override suspend fun execute(request: DownloadRequest): DownloadResponse {
                if (request.headers["If-Range"] != null) {
                    return FakeResponse(200, mapOf("ETag" to "\"other\""), data)
                }
                val from = (request.rangeStart ?: 0L).toInt()
                val toExclusive = ((request.rangeEnd ?: (data.size - 1).toLong()) + 1).toInt()
                return FakeResponse(
                    206,
                    mapOf("Content-Range" to "bytes $from-${toExclusive - 1}/${data.size}"),
                    data.copyOfRange(from, toExclusive),
                )
            }
        }
        val engine = DownloadTransferEngine(transport)
        val file = tempFolder.newFile("mismatch.bin")
        preallocate(file, data.size.toLong())
        val parts = PartMap.equal(data.size.toLong(), 2)
        parts[1].done.addAndGet(1000L) // resumed part → If-Range sent
        try {
            FilePartSink(file).use { sink ->
                engine.downloadSegmented(
                    request(), sink, parts, data.size.toLong(), validator = "\"v1\"",
                    control = TransferControl(),
                )
            }
            fail("expected ValidatorMismatchException")
        } catch (e: ValidatorMismatchException) {
            // expected
        }
    }

    @Test fun hungFetchTimesOutInsteadOfStalling() = runBlocking {
        // DL-10: a transport whose fetch never returns must fail fast into retry, not stall.
        val hanging = object : DownloadTransport {
            override suspend fun execute(request: DownloadRequest): DownloadResponse {
                kotlinx.coroutines.awaitCancellation()
            }
        }
        val engine = DownloadTransferEngine(hanging)
        val start = System.currentTimeMillis()
        try {
            engine.probe(request(), timeoutMs = 300L)
            fail("expected probe timeout")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("timed out"))
        }
        assertTrue(System.currentTimeMillis() - start < 5_000L)
    }

    @Test fun probeRejectionFallsBackToSingleStream() = runBlocking {
        // Real-site pattern: the range probe is rejected (403) but a plain
        // full GET succeeds. The manager falls back to single-stream on probe
        // failure; this pins both halves of that contract at the engine level.
        val transport = object : DownloadTransport {
            override suspend fun execute(request: DownloadRequest): DownloadResponse {
                return if (request.rangeStart != null) {
                    FakeResponse(403, mapOf("Content-Type" to "text/html"), "<html>blocked</html>".toByteArray())
                } else {
                    FakeResponse(200, mapOf("ETag" to "\"v1\""), data)
                }
            }
        }
        val engine = DownloadTransferEngine(transport)
        // Probe reports the rejection as data (no throw): total unknown and
        // ranges refused, which routes the manager to the single-stream path.
        val probe = engine.probe(request())
        assertEquals(403, probe.statusCode)
        assertEquals(-1L, probe.totalBytes)
        assertFalse(probe.acceptsRanges)
        val file = tempFolder.newFile("fallback.bin")
        FilePartSink(file).use { sink ->
            val outcome = engine.downloadSingle(request(), sink, control = TransferControl())
            assertEquals(data.size.toLong(), outcome.bytesWritten)
        }
        assertArrayEquals(data, file.readBytes())
    }

    @Test fun cancellationStopsTransfer() = runBlocking {
        val engine = DownloadTransferEngine(FakeTransport(data))
        val file = tempFolder.newFile("cancelled.bin")
        val control = TransferControl()
        control.cancel()
        try {
            FilePartSink(file).use { sink ->
                engine.downloadSingle(request(), sink, control = control)
            }
            fail("expected cancellation")
        } catch (e: DownloadCancelledException) {
            // expected
        }
        assertTrue(control.isCancelled)
    }
}
