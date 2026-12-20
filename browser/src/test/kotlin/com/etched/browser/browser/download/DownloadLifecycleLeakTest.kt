// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.download

import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadRequest
import com.etched.browser.engineapi.DownloadResponse
import com.etched.browser.engineapi.DownloadTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger

class DownloadLifecycleLeakTest {

    @Test
    fun `segmented failure cancels sibling part coroutines`() {
        val activeReads = AtomicInteger(0)
        val closedStreams = AtomicInteger(0)
        val transport = object : DownloadTransport {
            override suspend fun execute(request: DownloadRequest): DownloadResponse {
                if ((request.rangeStart ?: 0L) == 0L) {
                    throw IOException("part 0 failed")
                }
                val stream = object : InputStream() {
                    override fun read(): Int = 0
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        activeReads.incrementAndGet()
                        Thread.sleep(10L)
                        return 1
                    }

                    override fun close() {
                        closedStreams.incrementAndGet()
                    }
                }
                return object : DownloadResponse {
                    override val statusCode: Int = 206
                    override val finalUri: String = request.url
                    override val headers: Map<String, String> =
                        mapOf("Content-Range" to "bytes ${request.rangeStart}-${request.rangeEnd}/2097152")
                    override val body: InputStream = stream
                    override fun close() {
                        stream.close()
                    }
                }
            }
        }
        val tmp = File.createTempFile("dl_leak_test", ".part")
        try {
            val engine = DownloadTransferEngine(transport)
            val sink = FilePartSink(tmp)
            val parts = mutableListOf(
                PartRange(0L, 1_048_575L),
                PartRange(1_048_576L, 2_097_151L),
            )
            var threw = false
            try {
                runBlocking {
                    engine.downloadSegmented(
                        request = DownloadRequest("https://example.com/a.bin"),
                        parts = parts,
                        totalBytes = 2_097_152L,
                        validator = null,
                        sink = sink,
                        control = TransferControl(),
                    )
                }
            } catch (_: IOException) {
                threw = true
            } finally {
                sink.close()
            }
            assertTrue(threw)
            Thread.sleep(80L)
            assertTrue("Sibling part stream should be closed on failure", closedStreams.get() >= 1)
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun `DownloadHub manager clears on shutdown`() {
        val prev = DownloadHub.manager
        val store = InMemoryDownloadItemStore()
        var closed = false
        val trackingStore = object : DownloadItemStore by store {
            override fun close() {
                closed = true
                store.close()
            }
        }
        val mgr = DownloadManager(
            transportProvider = { throw UnsupportedOperationException() },
            storage = MediaStoreDownloadStorage(android.app.Application()),
            store = trackingStore,
            settingsProvider = { DownloadManagerSettings() },
            notificationSink = object : DownloadNotificationSink {
                override fun onItem(item: DownloadItem) = Unit
                override fun remove(id: String) = Unit
                override fun clearStale() = Unit
            },
            serviceController = object : DownloadServiceController {
                override fun update(activeCount: Int, hasSegmented: Boolean) = Unit
            },
            networkProvider = { NetworkState() },
        )
        DownloadHub.manager = mgr
        mgr.shutdown()
        assertNull(DownloadHub.manager)
        assertTrue(closed)
        DownloadHub.manager = prev
    }
}
