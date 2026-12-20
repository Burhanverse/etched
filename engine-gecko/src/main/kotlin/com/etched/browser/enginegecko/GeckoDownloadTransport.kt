// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from ClintGecko (c) jhaiian, GPL-3.0 — GeckoWebExecutor transport usage

package com.etched.browser.enginegecko

import com.etched.browser.engineapi.DownloadRequest
import com.etched.browser.engineapi.DownloadResponse
import com.etched.browser.engineapi.DownloadTransport
import com.etched.browser.engineapi.UserAgentPolicy
import org.mozilla.geckoview.GeckoSession
import kotlinx.coroutines.suspendCancellableCoroutine
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebResponse
import java.io.InputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Sole HTTP transport for downloads: GeckoWebExecutor (verified against pinned GV 162 AAR).
 * Cookies stay inside Gecko's normal/private jar selected by FETCH_FLAGS_PRIVATE;
 * Cookie/Authorization headers are never read or persisted.
 */
class GeckoDownloadTransport(
    private val runtimeProvider: () -> GeckoRuntime?,
) : DownloadTransport {

    @Volatile private var executor: GeckoWebExecutor? = null

    private fun executor(): GeckoWebExecutor {
        executor?.let { return it }
        val rt = checkNotNull(runtimeProvider()) { "GeckoRuntime not started" }
        return GeckoWebExecutor(rt).also { executor = it }
    }

    override suspend fun execute(request: DownloadRequest): DownloadResponse {
        val builder = WebRequest.Builder(request.url)
            .method(request.method)
            .header("Accept-Encoding", "identity")
        request.rangeHeaderValue()?.let { builder.header("Range", it) }
        request.headers["If-Range"]?.let { builder.header("If-Range", it) }
        // One identity for every transfer: a persisted UA from an older
        // build is kept only when it is a genuine Firefox UA, otherwise the
        // live stock UA replaces it. No header when none can be produced.
        UserAgentPolicy.sanitizeStoredUserAgent(
            storedUserAgent = request.userAgent,
            liveMobileUserAgent = GeckoSession.getDefaultUserAgent(),
        )?.let { builder.header("User-Agent", it) }
        request.referer?.let { builder.referrer(it) }
        for ((key, value) in request.headers) {
            if (key.equals("Cookie", true) || key.equals("Authorization", true) ||
                key.equals("Range", true) || key.equals("If-Range", true) ||
                key.equals("Accept-Encoding", true)
            ) continue
            builder.header(key, value)
        }
        builder.cacheMode(WebRequest.CACHE_MODE_NO_STORE)
        val flags = (if (request.isPrivate) GeckoWebExecutor.FETCH_FLAGS_PRIVATE else GeckoWebExecutor.FETCH_FLAGS_NONE) or
            if (request.allowRedirects) 0 else GeckoWebExecutor.FETCH_FLAGS_NO_REDIRECTS
        // Initiate fetch on the main thread: calling it from a bare IO thread crashed
        // the Gecko thread natively (SIGSEGV in libxul) on device (DL-02, round 2).
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
            executor().fetch(builder.build(), flags)
        }
        // DL-02: GeckoResult.accept() throws "Must have a Handler" when called from a
        // thread without a Looper (our IO dispatchers). Pin callbacks to the main handler.
        val handled = result.withHandler(android.os.Handler(android.os.Looper.getMainLooper()))
        val webResponse = suspendCancellableCoroutine<WebResponse> { cont ->
            handled.accept(
                { value ->
                    if (cont.isActive) {
                        if (value != null) cont.resume(value)
                        else cont.resumeWithException(IllegalStateException("empty Gecko response"))
                    } else {
                        runCatching { value?.body?.close() }
                    }
                },
                { error ->
                    if (cont.isActive) cont.resumeWithException(error ?: IllegalStateException("fetch failed"))
                },
            )
            cont.invokeOnCancellation { runCatching { result.cancel() } }
        }
        return GeckoDownloadResponse(webResponse, request.readTimeoutMs)
    }
}

private class GeckoDownloadResponse(
    private val response: WebResponse,
    readTimeoutMs: Long,
) : DownloadResponse {
    init {
        runCatching { response.setReadTimeoutMillis(readTimeoutMs) }
    }

    override val statusCode: Int get() = response.statusCode
    override val finalUri: String get() = response.uri
    override val headers: Map<String, String> get() = response.headers
    override val body: InputStream? get() = response.body

    override fun setReadTimeoutMillis(timeoutMs: Long) {
        runCatching { response.setReadTimeoutMillis(timeoutMs) }
    }

    override fun close() {
        runCatching { response.body?.close() }
    }
}
