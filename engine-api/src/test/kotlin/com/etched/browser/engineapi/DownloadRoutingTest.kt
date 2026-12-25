// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadRoutingTest {
    private fun request(
        url: String,
        path: String? = null,
        error: String? = null,
        mime: String? = null,
        status: Int = 200,
    ) = ExternalDownloadRequest(
        requestId = "request",
        tabId = "tab",
        url = url,
        filename = "download",
        mimeType = mime,
        statusCode = status,
        drainedTempPath = path,
        captureError = error,
    )

    @Test fun capturedHttpResponsesDoNotRouteToUrlRefetch() {
        assertEquals(
            DownloadRoute.CAPTURE_HTTP_RESPONSE,
            DownloadRouting.route(request("https://example.test/one-time")),
        )
        assertEquals(
            DownloadRoute.CAPTURED_RESPONSE,
            DownloadRouting.route(request("https://example.test/one-time", path = "/stage/body")),
        )
        assertEquals(
            DownloadRoute.CAPTURE_ERROR,
            DownloadRouting.route(request("https://example.test/protected", error = "response body unavailable")),
        )
    }

    @Test fun inlineSchemesRouteToBodyDrainWithoutMimeType() {
        assertEquals(DownloadRoute.DRAIN_INLINE, DownloadRouting.route(request("blob:https://example.test/id", status = 0)))
        assertEquals(DownloadRoute.DRAIN_INLINE, DownloadRouting.route(request("data:application/octet-stream;base64,AA==", status = 0)))
    }

    @Test fun redirectsUseTheFinalBrowserResponseUrl() {
        val finalResponse = request(
            "https://cdn.example.test/final-image",
            path = "/stage/final",
            mime = null,
        )
        assertEquals("https://cdn.example.test/final-image", finalResponse.url)
        assertEquals(DownloadRoute.CAPTURED_RESPONSE, DownloadRouting.route(finalResponse))
    }
}
