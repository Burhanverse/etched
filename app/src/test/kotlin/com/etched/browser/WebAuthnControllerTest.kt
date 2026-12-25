// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAuthnControllerTest {

    @Test
    fun `overlapping request is rejected and does not replace active request`() {
        var seq = 0
        val tracker = PasskeyResultTracker { "req-${++seq}" }
        val firstResults = mutableListOf<Intent?>()
        val secondResults = mutableListOf<Intent?>()

        val id = tracker.begin { firstResults += it }
        assertEquals("req-1", id)
        assertNull(tracker.begin { secondResults += it })
        assertEquals("req-1", tracker.activeId)

        assertTrue(tracker.complete("req-1", null))
        assertEquals(listOf<Intent?>(null), firstResults)
        assertTrue(secondResults.isEmpty())
    }

    @Test
    fun `cancellation releases slot for retry and late stale id is ignored`() {
        var seq = 0
        val tracker = PasskeyResultTracker { "req-${++seq}" }
        val results = mutableListOf<Intent?>()

        val firstId = tracker.begin { results += it }
        assertNotNull(firstId)
        assertTrue(tracker.complete(firstId!!, null))
        assertEquals(listOf<Intent?>(null), results)

        val secondId = tracker.begin { results += it }
        assertEquals("req-2", secondId)
        assertFalse(tracker.complete(firstId, Intent()))
        val okIntent = Intent()
        assertTrue(tracker.complete(secondId!!, okIntent))
        assertEquals(listOf<Intent?>(null, okIntent), results)
    }

    @Test
    fun `clear cancels active callback as null and frees slot`() {
        var seq = 0
        val tracker = PasskeyResultTracker { "req-${++seq}" }
        val results = mutableListOf<Intent?>()

        tracker.begin { results += it }
        tracker.clear()
        assertNull(tracker.activeId)
        assertEquals(listOf<Intent?>(null), results)

        assertNotNull(tracker.begin { results += it })
    }
}
