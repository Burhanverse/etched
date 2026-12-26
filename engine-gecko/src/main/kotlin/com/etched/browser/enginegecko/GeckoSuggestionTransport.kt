// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import com.etched.browser.engineapi.SuggestionTransport
import com.etched.browser.engineapi.UserAgentPolicy
import org.mozilla.geckoview.GeckoSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Anonymous suggestion fetch via GeckoWebExecutor (javap-verified against the
 * pinned GV 162 AAR: FETCH_FLAGS_ANONYMOUS=1, FETCH_FLAGS_PRIVATE=8 exist).
 * Anonymous fetches send no cookies and never store them, so DoH/proxy/VPN
 * routing applies while no credential, referer, or cookie ever leaves.
 * Lazy: the executor is created on first fetch (first omnibox focus), never
 * during cold start. Returns null on any failure.
 */
class GeckoSuggestionTransport(
    private val runtimeProvider: () -> GeckoRuntime?,
) : SuggestionTransport {

    @Volatile private var executor: GeckoWebExecutor? = null

    private fun executor(): GeckoWebExecutor {
        executor?.let { return it }
        val rt = checkNotNull(runtimeProvider()) { "GeckoRuntime not started" }
        return GeckoWebExecutor(rt).also { executor = it }
    }

    override suspend fun fetchAnonymous(
        url: String,
        acceptLanguage: String?,
        timeoutMs: Long,
        isPrivateContext: Boolean,
    ): ByteArray? {
        val allowed = withContext(Dispatchers.IO) {
            com.etched.browser.engineapi.PublicNetworkPolicy.resolvePublicAddress(url, requireHttps = true) != null
        }
        if (!allowed) return null
        val builder = WebRequest.Builder(url)
            .method("GET")
            .header("Accept", "application/json, text/plain, */*")
            .cacheMode(WebRequest.CACHE_MODE_NO_STORE)
        UserAgentPolicy.wireUserAgent(false, GeckoSession.getDefaultUserAgent())
            ?.let { builder.header("User-Agent", it) }
        acceptLanguage?.takeIf { it.isNotBlank() }?.let { builder.header("Accept-Language", it) }
        var flags = GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS
        if (isPrivateContext) flags = flags or GeckoWebExecutor.FETCH_FLAGS_PRIVATE
        // Initiate on main thread (bare IO thread crashed Gecko natively for downloads).
        val result = withContext(Dispatchers.Main.immediate) {
            runCatching { executor().fetch(builder.build(), flags) }.getOrNull() ?: return@withContext null
        } ?: return null
        val handled = result.withHandler(android.os.Handler(android.os.Looper.getMainLooper()))
        val webResponse = try {
            suspendCancellableCoroutine<org.mozilla.geckoview.WebResponse> { cont ->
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
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                runCatching { webResponse.setReadTimeoutMillis(timeoutMs) }
                if (webResponse.statusCode !in 200..299) {
                    runCatching { webResponse.body?.close() }
                    return@runCatching null
                }
                val input = webResponse.body ?: return@runCatching null
                input.use { stream ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8 * 1024)
                    var total = 0
                    while (true) {
                        val read = stream.read(buf)
                        if (read < 0) break
                        total += read
                        if (total > 64 * 1024) return@runCatching null
                        out.write(buf, 0, read)
                    }
                    out.toByteArray()
                }
            }.getOrNull()
        }
    }
}
