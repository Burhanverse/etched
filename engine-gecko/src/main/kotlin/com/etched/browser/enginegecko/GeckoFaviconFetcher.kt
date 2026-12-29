// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import android.os.Handler
import com.etched.browser.engineapi.FaviconCandidateSelector
import com.etched.browser.engineapi.FaviconFetchResult
import com.etched.browser.engineapi.FaviconUrlPolicy
import com.etched.browser.engineapi.PublicNetworkPolicy
import com.etched.browser.engineapi.UserAgentPolicy
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebResponse
import java.io.ByteArrayOutputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

internal class GeckoFaviconFetcher(
    private val runtimeProvider: () -> GeckoRuntime?,
    private val isDesktopModeProvider: () -> Boolean,
    private val mainHandler: Handler,
    private val downloadDrainExecutor: ExecutorService,
) {
    @Volatile
    private var faviconExecutor: GeckoWebExecutor? = null

    fun clear() {
        faviconExecutor = null
    }

    fun fetchFavicon(
        url: String,
        originUrl: String,
        isPrivate: Boolean,
    ): FaviconFetchResult? {
        val rt = runtimeProvider() ?: return null
        val exec = faviconExecutor ?: GeckoWebExecutor(rt).also {
            faviconExecutor = it
        }
        val isDesktop = isDesktopModeProvider()
        val userAgent = UserAgentPolicy.wireUserAgent(isDesktop, GeckoSession.getDefaultUserAgent())
            ?.takeIf { UserAgentPolicy.isGenuineFirefoxUserAgent(it) }
            ?: return null

        var currentUrl = url
        var redirects = 0
        while (true) {
            if (!FaviconUrlPolicy.isSameSiteRedirect(originUrl, currentUrl)) {
                return null
            }
            if (PublicNetworkPolicy.resolvePublicAddress(currentUrl, requireHttps = false) == null) {
                return null
            }
            val stepResult = fetchSingleFaviconHop(exec, currentUrl, userAgent, isPrivate) ?: return null
            if (stepResult.redirectLocation != null) {
                if (redirects >= 2) return null
                val nextUrl = FaviconUrlPolicy.resolveCandidateUrl(
                    stepResult.redirectLocation,
                    currentUrl,
                ) ?: return null
                currentUrl = nextUrl
                redirects++
                continue
            }
            val bytes = stepResult.bytes ?: return null
            return FaviconFetchResult(
                bytes = bytes,
                contentType = stepResult.contentType,
                finalUrl = currentUrl,
            )
        }
    }

    private data class FaviconHopResult(
        val bytes: ByteArray? = null,
        val contentType: String? = null,
        val redirectLocation: String? = null,
    )

    private fun fetchSingleFaviconHop(
        exec: GeckoWebExecutor,
        url: String,
        userAgent: String,
        isPrivate: Boolean,
    ): FaviconHopResult? {
        val future = CompletableFuture<FaviconHopResult?>()
        val geckoResultRef = AtomicReference<GeckoResult<WebResponse>?>(null)
        mainHandler.post {
            runCatching {
                val req = WebRequest.Builder(url)
                    .method("GET")
                    .referrer(null)
                    .header("Accept", "image/png,image/webp,image/jpeg,image/x-icon,image/vnd.microsoft.icon,image/*;q=0.5")
                    .header("User-Agent", userAgent)
                    .cacheMode(
                        if (isPrivate) WebRequest.CACHE_MODE_NO_STORE
                        else WebRequest.CACHE_MODE_DEFAULT,
                    )
                    .build()
                val flags = GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS or
                    GeckoWebExecutor.FETCH_FLAGS_NO_REDIRECTS or
                    (if (isPrivate) GeckoWebExecutor.FETCH_FLAGS_PRIVATE else 0)
                val res = exec.fetch(req, flags)
                geckoResultRef.set(res)
                res.withHandler(mainHandler)
                    .accept(
                        { resp ->
                            if (resp == null) {
                                future.complete(null)
                                return@accept
                            }
                            if (resp.statusCode in 300..399) {
                                val loc = resp.headers.entries.firstOrNull {
                                    it.key.equals("Location", ignoreCase = true)
                                }?.value?.trim()
                                runCatching { resp.body?.close() }
                                future.complete(if (!loc.isNullOrBlank()) FaviconHopResult(redirectLocation = loc) else null)
                                return@accept
                            }
                            if (resp.statusCode !in 200..299 || resp.body == null) {
                                runCatching { resp.body?.close() }
                                future.complete(null)
                                return@accept
                            }
                            val contentType = resp.headers.entries.firstOrNull {
                                it.key.equals("Content-Type", ignoreCase = true)
                            }?.value
                            if (!FaviconCandidateSelector.isAllowedContentType(contentType, url)) {
                                runCatching { resp.body?.close() }
                                future.complete(null)
                                return@accept
                            }
                            downloadDrainExecutor.execute {
                                val bytes = runCatching {
                                    resp.setReadTimeoutMillis(5_000L)
                                    resp.body?.use { stream ->
                                        val buf = ByteArray(8 * 1024)
                                        val out = ByteArrayOutputStream()
                                        var total = 0
                                        while (true) {
                                            val n = stream.read(buf)
                                            if (n < 0) break
                                            total += n
                                            if (total > FaviconCandidateSelector.MAX_ICON_BYTES) {
                                                return@runCatching null
                                            }
                                            out.write(buf, 0, n)
                                        }
                                        out.toByteArray()
                                    }
                                }.getOrNull()
                                future.complete(
                                    if (bytes != null) FaviconHopResult(bytes = bytes, contentType = contentType)
                                    else null,
                                )
                            }
                        },
                        { future.complete(null) },
                    )
            }.onFailure { future.complete(null) }
        }
        return runCatching { future.get(5_500L, TimeUnit.MILLISECONDS) }
            .onFailure { runCatching { geckoResultRef.get()?.cancel() } }
            .getOrNull()
    }
}
