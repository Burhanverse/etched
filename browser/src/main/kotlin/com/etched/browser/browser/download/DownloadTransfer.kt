// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0 — DownloadWorker, ParallelDownloader

package com.etched.browser.browser.download

import com.etched.browser.engineapi.DownloadFailure
import com.etched.browser.engineapi.DownloadRequest
import com.etched.browser.engineapi.DownloadResponse
import com.etched.browser.engineapi.DownloadTransport
import com.etched.browser.engineapi.FailureKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class DownloadCancelledException : CancellationException("download cancelled")

/** Ranged request was answered as unordinal (200/mismatched Content-Range): the validator changed mid-resume. */
class ValidatorMismatchException(message: String) : IOException(message)

data class ProbeResult(
    val statusCode: Int,
    val totalBytes: Long,
    val etag: String?,
    val lastModified: String?,
    val acceptsRanges: Boolean,
    val contentEncoding: String?,
    val finalUri: String,
    val contentDisposition: String? = null,
    val contentType: String? = null,
)

data class TransferOutcome(
    val bytesWritten: Long,
    val totalBytes: Long,
    val etag: String?,
    val lastModified: String?,
    val encoded: Boolean,
)

/** Cancellation handle: closing registered response bodies unblocks GeckoInputStream reads. */
class TransferControl {
    private val cancelled = AtomicBoolean(false)
    private val openResponses: MutableSet<DownloadResponse> =
        Collections.synchronizedSet(Collections.newSetFromMap(ConcurrentHashMap()))

    val isCancelled: Boolean get() = cancelled.get()

    fun cancel() {
        if (cancelled.compareAndSet(false, true)) {
            synchronized(openResponses) { openResponses.toList() }.forEach { runCatching { it.close() } }
        }
    }

    fun checkActive() {
        if (isCancelled) throw DownloadCancelledException()
    }

    internal fun register(response: DownloadResponse) {
        openResponses.add(response)
        if (isCancelled) runCatching { response.close() }
    }

    internal fun unregister(response: DownloadResponse) {
        openResponses.remove(response)
    }
}

/** Bounds concurrent fetches per host (the transport's own pool is smaller
 * than our part count; queueing inside it times out invisibly). */
fun interface ConnectionGate {
    suspend fun acquire(): () -> Unit
    companion object {
        val Unbounded: ConnectionGate = ConnectionGate { { } }
    }
}

/**
 * Single-stream + segmented transfer engine over a [DownloadTransport]
 * (GeckoWebExecutor in production). Range probe with `Accept-Encoding: identity`,
 * If-Range validator checks on resume, split-on-demand parallelism, length
 * verification on unencoded responses.
 */
class DownloadTransferEngine(
    private val transport: DownloadTransport,
    private val stallMonitor: DownloadStallMonitor = DownloadStallMonitor(),
    private val connectionGate: ConnectionGate = ConnectionGate.Unbounded,
) {
    private val bufferSize = 64 * 1024

    // DL-10: GeckoWebExecutor.fetch() can hang before headers arrive (observed after
    // process restart while GeckoThread was still initializing) with no error and no
    // read-timeout covering the fetch itself. Bound every execute() so a hung fetch
    // fails into the retry path instead of stalling the item forever.
    private suspend fun executeBounded(request: DownloadRequest, timeoutMs: Long): com.etched.browser.engineapi.DownloadResponse =
        kotlinx.coroutines.withTimeoutOrNull(timeoutMs) { transport.execute(request) }
            ?: throw IOException("fetch timed out after ${timeoutMs}ms")

    suspend fun probe(
        base: DownloadRequest,
        timeoutMs: Long = PROBE_TIMEOUT_MS + 5_000L,
        control: TransferControl? = null,
    ): ProbeResult = withContext(Dispatchers.IO) {
        control?.checkActive()
        val request = base.copy(rangeStart = 0L, rangeEnd = 0L, readTimeoutMs = PROBE_TIMEOUT_MS)
        val release = connectionGate.acquire()
        try {
        val response = executeBounded(request, timeoutMs)
        control?.register(response)
        try {
            response.use { resp ->
                val body = resp.body
                body?.skipBytesCapped(1L)
                val contentRange = ContentRangeInfo.parse(resp.header("Content-Range"))
                val total = contentRange?.total
                    ?: resp.header("Content-Length")?.toLongOrNull()
                    ?: -1L
                ProbeResult(
                    statusCode = resp.statusCode,
                    totalBytes = if (resp.statusCode == 206) total else -1L,
                    etag = resp.header("ETag"),
                    lastModified = resp.header("Last-Modified"),
                    acceptsRanges = resp.statusCode == 206 &&
                        resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true,
                    contentEncoding = resp.header("Content-Encoding"),
                    finalUri = resp.finalUri,
                    contentDisposition = resp.header("Content-Disposition"),
                    contentType = resp.header("Content-Type")?.substringBefore(';')?.trim(),
                )
            }
        } finally {
            control?.unregister(response)
        }
        } finally {
            release()
        }
    }

    /**
     * Downloads [request] into [sink] starting at [startOffset] (0 = fresh).
     * [expectedTotal] < 0 means unknown length. Verifies received length when the
     * response is unencoded and the total is known. Throws [DownloadCancelledException]
     * on cancel, [IOException] on transport/length failures.
     */
    suspend fun downloadSingle(
        request: DownloadRequest,
        sink: DownloadSink,
        startOffset: Long = 0L,
        expectedTotal: Long = -1L,
        control: TransferControl,
        meter: TransferMeter? = null,
        transferId: String = "",
        onProgress: (Long) -> Long = { it },
    ): TransferOutcome = withContext(Dispatchers.IO) {
        control.checkActive()
        val resumeRequest = if (startOffset > 0L) {
            request.copy(rangeStart = startOffset, rangeEnd = null)
        } else {
            request.copy(rangeStart = null, rangeEnd = null)
        }
        val release = connectionGate.acquire()
        try {
        val response = executeBounded(resumeRequest, FETCH_TIMEOUT_MS)
        control.register(response)
        try {
            val body = requireNotNull(response.body) { "empty response body" }
            val encoded = response.header("Content-Encoding")
                ?.let { it.isNotBlank() && !it.equals("identity", ignoreCase = true) } == true
            val isRangeResponse = response.statusCode == 206
            if (startOffset > 0L && !isRangeResponse) {
                throw ValidatorMismatchException("server ignored Range resume (status ${response.statusCode})")
            }
            if (expectedTotal > 0L && isRangeResponse) {
                val cr = ContentRangeInfo.parse(response.header("Content-Range"))
                if (cr != null && (cr.start != startOffset || (cr.total ?: expectedTotal) != expectedTotal)) {
                    throw ValidatorMismatchException("Content-Range mismatch on resume")
                }
                val ifRangeValidator = request.headers["If-Range"]
                if (ifRangeValidator != null && cr == null) {
                    throw ValidatorMismatchException("missing Content-Range on resume")
                }
            }
            if (response.statusCode !in 200..299) {
                throw HttpStatusException(response.statusCode, response.header("Retry-After"))
            }
            var written = 0L
            val buffer = ByteArray(bufferSize)
            while (true) {
                control.checkActive()
                currentCoroutineContext().ensureActive()
                val capacity = meter?.batch(bufferSize) ?: bufferSize
                val read = body.read(buffer, 0, capacity)
                if (read < 0) break
                if (read == 0) continue
                sink.writeAt(startOffset + written, buffer, read)
                written += read
                if (transferId.isNotEmpty()) stallMonitor.recordActivity(transferId)
                meter?.record(read)
                onProgress(startOffset + written)
            }
            sink.flush()
            if (!encoded && expectedTotal > 0L && startOffset + written != expectedTotal) {
                throw IOException("length mismatch: expected $expectedTotal got ${startOffset + written}")
            }
            TransferOutcome(
                bytesWritten = written,
                totalBytes = if (expectedTotal > 0L) expectedTotal else startOffset + written,
                etag = response.header("ETag"),
                lastModified = response.header("Last-Modified"),
                encoded = encoded,
            )
        } finally {
            control.unregister(response)
            runCatching { response.close() }
        }
        } finally {
            release()
        }
    }

    /**
     * Segmented download into a seekable [sink]. [parts] are mutated in place
     * (done counters) so callers can checkpoint via [PartMap.encode] ~1/sec through [onProgress].
     */
    suspend fun downloadSegmented(
        request: DownloadRequest,
        sink: DownloadSink,
        parts: MutableList<PartRange>,
        totalBytes: Long,
        validator: String?,
        control: TransferControl,
        meter: TransferMeter? = null,
        transferId: String = "",
        minSplitBytes: Long = 1024L * 1024L,
        onProgress: (Long) -> Unit = {},
    ) {
        val downloaded = AtomicLong(parts.sumOf { it.done.get() })
        val failures = Collections.synchronizedList(mutableListOf<Throwable>())
        val partsLock = Any()
        val groupJob = kotlinx.coroutines.Job(currentCoroutineContext()[kotlinx.coroutines.Job])
        val scope = CoroutineScope(currentCoroutineContext() + groupJob + Dispatchers.IO)

        suspend fun runPart(part: PartRange) {
            part.active = true
            try {
                while (!part.complete) {
                    control.checkActive()
                    val start = part.position
                    val headers = if (validator != null && start > 0L) {
                        request.headers + ("If-Range" to validator)
                    } else {
                        request.headers
                    }
                    val requestedEnd = part.end
                    val partRequest = request.copy(
                        headers = headers, rangeStart = start, rangeEnd = requestedEnd,
                    )
                    val release = connectionGate.acquire()
                    val response = try {
                        executeBounded(partRequest, FETCH_TIMEOUT_MS)
                    } catch (t: Throwable) {
                        release()
                        throw t
                    }
                    control.register(response)
                    try {
                        if (response.statusCode != 206) {
                            // DL-11: a 200 to a ranged request means the validator changed
                            // (or ranges were dropped); signal a clean restart upstream.
                            if (response.statusCode == 200) {
                                throw ValidatorMismatchException("ranged request answered 200 (validator changed)")
                            }
                            throw HttpStatusException(response.statusCode, response.header("Retry-After"))
                        }
                        val cr = ContentRangeInfo.parse(response.header("Content-Range"))
                        if (cr != null && (cr.start != start || cr.end != requestedEnd ||
                                (cr.total ?: totalBytes) != totalBytes)
                        ) {
                            throw ValidatorMismatchException("Content-Range mismatch part=${part.start}-${part.end}")
                        }
                        val body = requireNotNull(response.body) { "empty segment body" }
                        val buffer = ByteArray(bufferSize)
                        while (!part.complete) {
                            control.checkActive()
                            val capacity = meter?.batch(bufferSize) ?: bufferSize
                            val read = body.read(buffer, 0, capacity)
                            if (read < 0) break
                            if (read == 0) continue
                            val allowed = minOf(read.toLong(), part.remaining).toInt()
                            sink.writeAt(part.position, buffer, allowed)
                            part.done.addAndGet(allowed.toLong())
                            downloaded.addAndGet(allowed.toLong())
                            part.lastDataAt = System.currentTimeMillis()
                            if (transferId.isNotEmpty()) stallMonitor.recordActivity(transferId)
                            meter?.record(allowed)
                            onProgress(downloaded.get())
                        }
                    } finally {
                        control.unregister(response)
                        runCatching { response.close() }
                        release()
                    }
                }
            } finally {
                part.active = false
            }
        }

        fun launchPart(part: PartRange) {
            scope.launch {
                try {
                    runPart(part)
                    synchronized(partsLock) {
                        if (!control.isCancelled && failures.isEmpty() && parts.size < MAX_PARTS) {
                            val victim = parts.filter { !it.complete && it !== part && !it.active }
                                .maxByOrNull { it.remaining }
                            if (victim != null) {
                                val split = PartMap.splitInHalf(victim, minSplitBytes)
                                if (split != null) {
                                    parts.add(split)
                                    launchPart(split)
                                }
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    // cancellation is observed through control by the caller
                } catch (t: Throwable) {
                    failures.add(t)
                }
            }
        }

        val initial = synchronized(partsLock) { parts.filter { !it.complete } }
        if (initial.isEmpty()) {
            groupJob.cancel()
            return
        }
        try {
            initial.forEach { launchPart(it) }
            while (true) {
                control.checkActive()
                val allComplete = synchronized(partsLock) { parts.all { it.complete } }
                if (allComplete) break
                if (failures.isNotEmpty()) break
                kotlinx.coroutines.delay(CHECK_INTERVAL_MS)
            }
            if (control.isCancelled) throw DownloadCancelledException()
            failures.firstOrNull()?.let { throw it }
            sink.flush()
        } finally {
            control.cancel()
            groupJob.cancel()
        }
    }

    class HttpStatusException(
        val code: Int,
        val retryAfter: String?,
    ) : IOException("HTTP $code") {
        val failure: DownloadFailure get() = DownloadRetryPolicy.httpFailure(code)
        val retryAfterSeconds: Long? get() = parseRetryAfterSeconds(retryAfter)
    }

    companion object {
        const val PROBE_TIMEOUT_MS = 15_000L
        const val FETCH_TIMEOUT_MS = 30_000L
        const val CHECK_INTERVAL_MS = 50L
        const val MAX_PARTS = 16
    }
}

private fun <T> DownloadResponse.use(block: (DownloadResponse) -> T): T {
    try {
        return block(this)
    } finally {
        close()
    }
}

private fun InputStream.skipBytesCapped(max: Long) {
    // Probe bodies are tiny (0-0 range); never drain more than a byte.
    runCatching { read() }
}

internal fun Throwable.toDownloadFailure(): DownloadFailure = when (this) {
    is DownloadTransferEngine.HttpStatusException -> failure
    is IOException -> DownloadFailure(
        DownloadRetryPolicy.kindOfMessage(message.orEmpty()), null,
        message?.takeIf { it.isNotBlank() } ?: "Transfer failed",
    )
    else -> DownloadFailure(FailureKind.TRANSIENT, null, message?.takeIf { it.isNotBlank() } ?: "Transfer failed")
}
