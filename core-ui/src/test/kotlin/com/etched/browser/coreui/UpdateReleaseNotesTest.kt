// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.parseReleaseNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateReleaseNotesTest {

    @Test
    fun `drops orphaned empty headings and groups items under sections`() {
        val raw = """
            ## New
            - Layered backdrop resolver
            - Smooth progress ring

            ## Fixed
        """.trimIndent()
        val sections = parseReleaseNotes(raw)
        assertEquals(1, sections.size)
        assertEquals("New", sections[0].heading)
        assertEquals(listOf("• Layered backdrop resolver", "• Smooth progress ring"), sections[0].items)
    }

    @Test
    fun `preserves plain text and multiple populated sections in order`() {
        val raw = """
            Summary line
            ## Improved
            - Faster startup
            ## Fixed
            - Sheet blur source
        """.trimIndent()
        val sections = parseReleaseNotes(raw)
        assertEquals(3, sections.size)
        assertNull(sections[0].heading)
        assertEquals(listOf("Summary line"), sections[0].items)
        assertEquals("Improved", sections[1].heading)
        assertEquals(listOf("• Faster startup"), sections[1].items)
        assertEquals("Fixed", sections[2].heading)
        assertEquals(listOf("• Sheet blur source"), sections[2].items)
    }

    @Test
    fun `blank notes return empty list`() {
        assertTrue(parseReleaseNotes("   \n  ").isEmpty())
    }
}
