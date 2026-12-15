// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoLayoutBridgeTest {

    @Test
    fun onlyLatestMatchingRequestIdNonceAndNavigationGenerationAckIsAccepted() {
        val tracker = VideoLayoutProtocolTracker(initialNonce = "nonce-a")
        val req1 = tracker.issueRequest(navigationGeneration = 2L, expected = true)
        val req2 = tracker.issueRequest(navigationGeneration = 2L, expected = false)

        // Old request ID is rejected
        assertFalse(
            tracker.acceptAck(
                VideoLayoutAck(
                    requestId = req1.requestId,
                    nonce = "nonce-a",
                    navigationGeneration = 2L,
                    expected = true,
                    prepared = true,
                ),
                currentNavigationGeneration = 2L,
            ),
        )

        // Wrong nonce is rejected
        assertFalse(
            tracker.acceptAck(
                VideoLayoutAck(
                    requestId = req2.requestId,
                    nonce = "nonce-wrong",
                    navigationGeneration = 2L,
                    expected = false,
                    prepared = false,
                ),
                currentNavigationGeneration = 2L,
            ),
        )

        // Navigated forward -> stale generation ack is rejected
        assertFalse(
            tracker.acceptAck(
                VideoLayoutAck(
                    requestId = req2.requestId,
                    nonce = "nonce-a",
                    navigationGeneration = 2L,
                    expected = false,
                    prepared = false,
                ),
                currentNavigationGeneration = 3L,
            ),
        )

        // Exact latest match passes
        assertTrue(
            tracker.acceptAck(
                VideoLayoutAck(
                    requestId = req2.requestId,
                    nonce = "nonce-a",
                    navigationGeneration = 2L,
                    expected = false,
                    prepared = false,
                    videoWidth = 1920,
                    videoHeight = 1080,
                ),
                currentNavigationGeneration = 2L,
            ),
        )

        // Session nonce rotation invalidates previous requests
        tracker.rotateSessionNonce("nonce-b")
        assertFalse(
            tracker.acceptAck(
                VideoLayoutAck(
                    requestId = req2.requestId,
                    nonce = "nonce-a",
                    navigationGeneration = 2L,
                    expected = false,
                    prepared = false,
                ),
                currentNavigationGeneration = 2L,
            ),
        )
    }
}
