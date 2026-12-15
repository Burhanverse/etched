// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.components.EtchedMarkdownParser
import com.etched.browser.coreui.components.MarkdownBlock
import com.etched.browser.coreui.components.MarkdownInlineToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun `groups markdown by h2 sections and preserves bullets and numbers`() {
        val md = """
            # Top Title

            ## 0.3.0 (2026-12-15)
            - Redesigned **Cover Flow** and **Grid** tabs.
            - High-resolution `1080px` thumbnails.

            ## 0.2.0 (2026-12-14)
            1. First item
            2. Second item
            Wrapped paragraph line one
            line two.
        """.trimIndent()

        val sections = EtchedMarkdownParser.parseSections(md)
        assertEquals(2, sections.size)
        assertEquals("0.3.0 (2026-12-15)", sections[0].title)
        assertEquals(2, sections[0].blocks.size)
        assertTrue(sections[0].blocks[0] is MarkdownBlock.Bullet)

        assertEquals("0.2.0 (2026-12-14)", sections[1].title)
        assertEquals(3, sections[1].blocks.size)
        assertEquals(MarkdownBlock.Numbered(1, "First item"), sections[1].blocks[0])
        assertEquals(MarkdownBlock.Numbered(2, "Second item"), sections[1].blocks[1])
        assertEquals(MarkdownBlock.Paragraph("Wrapped paragraph line one line two."), sections[1].blocks[2])
    }

    @Test
    fun `tokenizes bold italic code and links inline`() {
        val tokens = EtchedMarkdownParser.tokenizeInline(
            "Use **Etched** (`GPL-3.0-only`) from [GitHub](https://github.com/Burhanverse/etched) *now*.",
        )
        assertTrue(tokens.any { it == MarkdownInlineToken.Bold("Etched") })
        assertTrue(tokens.any { it == MarkdownInlineToken.Code("GPL-3.0-only") })
        assertTrue(tokens.any { it == MarkdownInlineToken.Link("GitHub", "https://github.com/Burhanverse/etched") })
        assertTrue(tokens.any { it == MarkdownInlineToken.Italic("now") })
    }

    @Test
    fun `strips h2 backticks and preserves code spans nested inside bold`() {
        val sections = EtchedMarkdownParser.parseSections("## Solar (`Bold`)")
        assertEquals(1, sections.size)
        assertEquals("Solar (Bold)", sections[0].title)

        val nested = EtchedMarkdownParser.tokenizeInline("**Guard (`UI-OUTLINE`)**")
        assertEquals(1, nested.size)
        val bold = nested[0] as MarkdownInlineToken.Bold
        val inner = EtchedMarkdownParser.tokenizeInline(bold.text)
        assertEquals(
            listOf(
                MarkdownInlineToken.Plain("Guard ("),
                MarkdownInlineToken.Code("UI-OUTLINE"),
                MarkdownInlineToken.Plain(")"),
            ),
            inner,
        )
    }
}
