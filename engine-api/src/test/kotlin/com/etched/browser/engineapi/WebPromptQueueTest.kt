// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebPromptQueueTest {

    @Test
    fun guaranteesExactOnceCompletionAcrossDoubleCallsAndDismiss() {
        var calls = 0
        var lastOutcome: WebPromptOutcome? = null
        val req = WebPromptRequest("p1", "tab1", "Alert", WebPromptKind.Alert("Hi")) {
            calls++
            lastOutcome = it
        }
        assertTrue(req.complete(WebPromptOutcome.Confirmed))
        assertTrue(!req.complete(WebPromptOutcome.Dismissed))
        assertEquals(1, calls)
        assertEquals(WebPromptOutcome.Confirmed, lastOutcome)
    }

    @Test
    fun showsOnlySelectedTabPromptsAndCancelsClosedTabPrompts() {
        val queue = WebPromptQueue()
        val outcomes = mutableListOf<Pair<String, WebPromptOutcome>>()
        val p1 = WebPromptRequest("p1", "t1", "A1", WebPromptKind.Alert("One")) { outcomes += "p1" to it }
        val p2 = WebPromptRequest("p2", "t1", "A2", WebPromptKind.Confirm("Two")) { outcomes += "p2" to it }
        val p3 = WebPromptRequest("p3", "t2", "A3", WebPromptKind.Text("Three")) { outcomes += "p3" to it }

        queue.setSelectedTab("t1")
        queue.enqueue(p1)
        queue.enqueue(p2)
        queue.enqueue(p3)

        assertEquals("p1", queue.visiblePrompt.value?.id)

        // Switching to tab 2 hides tab 1's prompt and shows tab 2's prompt without completing tab 1
        queue.setSelectedTab("t2")
        assertEquals("p3", queue.visiblePrompt.value?.id)
        assertTrue(outcomes.isEmpty())

        // Closing tab 1 cancels all queued prompts for t1 with Dismissed
        queue.cancelForTab("t1")
        assertEquals(
            listOf("p1" to WebPromptOutcome.Dismissed, "p2" to WebPromptOutcome.Dismissed),
            outcomes,
        )

        // Completing p3 advances tab 2 to null
        queue.complete("p3", WebPromptOutcome.TextValue("hello"))
        assertNull(queue.visiblePrompt.value)
        assertEquals("p3" to WebPromptOutcome.TextValue("hello"), outcomes.last())
    }

    @Test
    fun capsQueuedPromptsPerTabAndDismissesOverflow() {
        val queue = WebPromptQueue()
        val outcomes = mutableListOf<Pair<String, WebPromptOutcome>>()
        queue.setSelectedTab("t1")
        repeat(WebPromptQueue.MAX_PENDING_PER_TAB) { i ->
            queue.enqueue(WebPromptRequest("p$i", "t1", "A", WebPromptKind.Alert("$i")) { outcomes += "p$i" to it })
        }
        assertTrue(outcomes.isEmpty())
        queue.enqueue(WebPromptRequest("overflow", "t1", "A", WebPromptKind.Alert("x")) { outcomes += "overflow" to it })
        assertEquals(listOf("overflow" to WebPromptOutcome.Dismissed), outcomes)
        assertEquals(setOf("t1"), queue.tabIdsWithPrompts())
        queue.cancelForTab("t1")
        assertTrue(queue.tabIdsWithPrompts().isEmpty())
    }
}
