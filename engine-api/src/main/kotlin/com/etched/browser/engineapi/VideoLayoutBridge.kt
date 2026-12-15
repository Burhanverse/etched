// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import java.util.UUID

data class VideoLayoutRequest(
    val requestId: Long,
    val nonce: String,
    val navigationGeneration: Long,
    val expected: Boolean,
)

data class VideoLayoutAck(
    val requestId: Long,
    val nonce: String,
    val navigationGeneration: Long,
    val expected: Boolean,
    val prepared: Boolean,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
)

/**
 * Tracks monotonic request IDs, per-session nonces, and navigation generation for the
 * `etched-media` content-script bridge so only the latest matching acknowledgement is accepted.
 */
class VideoLayoutProtocolTracker(
    initialNonce: String = UUID.randomUUID().toString(),
) {
    private var nextRequestId: Long = 1L

    var sessionNonce: String = initialNonce
        private set

    var latestRequest: VideoLayoutRequest? = null
        private set

    fun rotateSessionNonce(newNonce: String = UUID.randomUUID().toString()): String {
        sessionNonce = newNonce
        latestRequest = null
        return newNonce
    }

    fun issueRequest(navigationGeneration: Long, expected: Boolean): VideoLayoutRequest {
        val req = VideoLayoutRequest(
            requestId = nextRequestId++,
            nonce = sessionNonce,
            navigationGeneration = navigationGeneration,
            expected = expected,
        )
        latestRequest = req
        return req
    }

    fun acceptAck(ack: VideoLayoutAck, currentNavigationGeneration: Long): Boolean {
        val latest = latestRequest ?: return false
        if (ack.requestId != latest.requestId) return false
        if (ack.nonce.isBlank() || ack.nonce != latest.nonce) return false
        if (ack.navigationGeneration <= 0L) return false
        if (ack.navigationGeneration != latest.navigationGeneration) return false
        if (ack.navigationGeneration != currentNavigationGeneration) return false
        return ack.expected == latest.expected
    }
}
