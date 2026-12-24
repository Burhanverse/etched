// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.theme.BackdropContentKey
import com.etched.browser.coreui.theme.BackdropKey
import com.etched.browser.coreui.theme.BackdropSource
import com.etched.browser.engineapi.BackdropRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class BackdropSourceScrollTest {

    private val region = BackdropRegion(0, 0, 100, 50)
    private val key = BackdropKey(BackdropContentKey("tab", "https://example.org", 1), 100, 50)

    private fun awaitTrue(description: String, timeoutMs: Long = 3_000L, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        while (System.nanoTime() < deadline) {
            if (condition()) return
            Thread.sleep(5)
        }
        fail("Timed out waiting for: $description")
    }

    @Test
    fun scrollSettleDispatchesFinalCaptureAfterIdle() {
        val now = AtomicLong(0L)
        val pillCaptures = AtomicInteger(0)
        val results = AtomicInteger(0)
        val source = BackdropSource(
            capture = { _, maxDim ->
                if (maxDim == BackdropSource.PILL_MAX_DIMENSION_PX) pillCaptures.incrementAndGet()
                null
            },
            clock = { now.get() },
        )
        try {
            source.onPillResult = { results.incrementAndGet() }
            source.requestPill(region, key, force = true)
            awaitTrue("first pill capture completes") { results.get() >= 1 }
            assertEquals(1, pillCaptures.get())

            // Scroll burst, then a request inside the throttle window: it is
            // coalesced as pending and must not capture immediately.
            now.set(10L)
            source.onScrollEvent()
            source.requestPill(region, key, force = false)
            Thread.sleep(150)
            assertEquals(1, pillCaptures.get())

            // Scrolling goes idle: the watchdog dispatches one final forced
            // capture for the resting position.
            now.set(1_000L)
            awaitTrue("settle capture after scroll idle") { pillCaptures.get() >= 2 }
            Thread.sleep(200)
            assertEquals("no further captures once settled", 2, pillCaptures.get())
        } finally {
            source.destroy()
        }
    }

    @Test
    fun pendingRequestDuringCaptureIsReplayed() {
        val release = CountDownLatch(1)
        val pillCaptures = AtomicInteger(0)
        val source = BackdropSource(
            capture = { _, maxDim ->
                if (maxDim == BackdropSource.PILL_MAX_DIMENSION_PX) {
                    val call = pillCaptures.incrementAndGet()
                    if (call == 1) release.await(3, TimeUnit.SECONDS)
                }
                null
            },
        )
        try {
            source.onScrollEvent()
            source.requestPill(region, key, force = true)
            awaitTrue("first capture in flight") { pillCaptures.get() >= 1 }
            source.requestPill(region, key, force = false)
            release.countDown()
            awaitTrue("pending request replayed after first capture") { pillCaptures.get() >= 2 }
        } finally {
            release.countDown()
            source.destroy()
        }
    }

    @Test
    fun videoTickRefreshesPillButNotFullWhileFullConsumerInactive() {
        val pillCaptures = AtomicInteger(0)
        val fullCaptures = AtomicInteger(0)
        val source = BackdropSource(
            capture = { _, maxDim ->
                when (maxDim) {
                    BackdropSource.PILL_MAX_DIMENSION_PX -> pillCaptures.incrementAndGet()
                    else -> fullCaptures.incrementAndGet()
                }
                null
            },
        )
        try {
            source.requestPill(region, key, force = true)
            source.requestFull(region, key, force = true)
            awaitTrue("initial pill and full captures") {
                pillCaptures.get() >= 1 && fullCaptures.get() >= 1
            }

            source.setVideoPlaying(true)
            Thread.sleep(450)
            assertTrue("pill refreshes on video tick", pillCaptures.get() > 1)
            assertEquals("full stays idle without a consumer", 1, fullCaptures.get())

            source.setFullPeriodicActive(true)
            awaitTrue("full refreshes once its consumer is active") { fullCaptures.get() > 1 }
        } finally {
            source.setVideoPlaying(false)
            source.destroy()
        }
    }
}
