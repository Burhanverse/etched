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

    @Test
    fun `delete cancels active capture and pauseAllForTimeout fails unfinished blob capture`() {
        val store = InMemoryDownloadItemStore()
        val mgr = DownloadManager(
            transportProvider = { throw UnsupportedOperationException() },
            storage = MediaStoreDownloadStorage(android.app.Application()),
            store = store,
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
        try {
            var deletedCancelCount = 0
            val deleteCapture = com.etched.browser.engineapi.DownloadResponseCapture(1024L).apply {
                setCancelAction { deletedCancelCount++ }
            }
            val deleteReq = com.etched.browser.engineapi.ExternalDownloadRequest(
                requestId = "req-del",
                tabId = "tab-1",
                url = "blob:https://example.com/1",
                filename = "export.png",
                mimeType = "image/png",
                totalBytes = 1024L,
                statusCode = 0,
                isPrivate = true,
                userAgent = "ua",
                referer = null,
                etag = null,
                lastModified = null,
                headers = emptyMap(),
                source = com.etched.browser.engineapi.ExternalDownloadSource.INLINE_DRAIN,
                captureState = deleteCapture,
            )
            mgr.handleExternal(deleteReq)
            var deleteItemId: String? = null
            repeat(100) {
                deleteItemId = mgr.downloads.value.firstOrNull { it.filename == "export.png" }?.id
                if (deleteItemId != null) return@repeat
                Thread.sleep(10L)
            }
            assertTrue("Expected queued/active capture item", deleteItemId != null)
            mgr.delete(deleteItemId!!)
            assertTrue("Expected delete() to cancel active capture", deletedCancelCount >= 1)

            var timeoutCancelCount = 0
            val timeoutCapture = com.etched.browser.engineapi.DownloadResponseCapture(2048L).apply {
                setCancelAction { timeoutCancelCount++ }
            }
            val timeoutReq = deleteReq.copy(
                requestId = "req-timeout",
                url = "blob:https://example.com/2",
                filename = "export2.png",
                totalBytes = 2048L,
                isPrivate = false,
                captureState = timeoutCapture,
            )
            mgr.handleExternal(timeoutReq)
            var timeoutItemId: String? = null
            repeat(100) {
                timeoutItemId = mgr.downloads.value.firstOrNull { it.filename == "export2.png" }?.id
                if (timeoutItemId != null) return@repeat
                Thread.sleep(10L)
            }
            assertTrue("Expected second capture item", timeoutItemId != null)
            mgr.pauseAllForTimeout()
            val afterTimeout = mgr.downloads.value.firstOrNull { it.id == timeoutItemId }
            assertTrue("Expected timeout to cancel unfinished blob capture", timeoutCancelCount >= 1)
            assertTrue(
                "Expected FAILED status for unfinished blob capture on timeout, got ${afterTimeout?.status}",
                afterTimeout?.status == com.etched.browser.engineapi.DownloadStatus.FAILED,
            )
        } finally {
            mgr.shutdown()
        }
    }
}
