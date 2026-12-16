// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackStackTest {

    @Test
    fun `highest priority wins regardless of registration order`() {
        val stack = BackStack()
        val hits = mutableListOf<String>()
        stack.register(BackPriority.PAGE, { true }) { hits += "page" }
        stack.register(BackPriority.POPUP, { true }) { hits += "popup" }
        stack.register(BackPriority.ADDRESS_EDITING, { true }) { hits += "address" }
        assertTrue(stack.dispatch())
        assertEquals(listOf("address"), hits)
    }

    @Test
    fun `latest registration wins within one priority`() {
        val stack = BackStack()
        val hits = mutableListOf<String>()
        stack.register(BackPriority.POPUP, { true }) { hits += "first" }
        stack.register(BackPriority.POPUP, { true }) { hits += "second" }
        assertTrue(stack.dispatch())
        assertEquals(listOf("second"), hits)
    }

    @Test
    fun `disabled entries are skipped and enabled is recomputed at dispatch`() {
        val stack = BackStack()
        var enabled = false
        val hits = mutableListOf<String>()
        stack.register(BackPriority.POPUP, { enabled }) { hits += "popup" }
        stack.register(BackPriority.PAGE, { true }) { hits += "page" }
        assertTrue(stack.dispatch())
        assertEquals(listOf("page"), hits)
        enabled = true
        assertTrue(stack.dispatch())
        assertEquals(listOf("page", "popup"), hits)
    }

    @Test
    fun `unregister removes the handler`() {
        val stack = BackStack()
        val hits = mutableListOf<String>()
        val entry = stack.register(BackPriority.POPUP, { true }) { hits += "x" }
        assertTrue(stack.dispatch())
        stack.unregister(entry)
        assertFalse(stack.dispatch())
        assertEquals(listOf("x"), hits)
        assertNull(stack.peek())
    }

    @Test
    fun `empty stack is unhandled`() {
        val stack = BackStack()
        assertFalse(stack.dispatch())
        assertFalse(stack.hasEnabled())
        assertEquals(0, stack.size())
    }

    @Test
    fun `throwing enabled supplier is treated as disabled`() {
        val stack = BackStack()
        stack.register(BackPriority.POPUP, { throw IllegalStateException("boom") }) { }
        assertFalse(stack.hasEnabled())
        assertFalse(stack.dispatch())
    }
}
