// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CosmeticFiltersTest {

    @Test
    fun parsesGenericDomainNegatedAndExceptions() {
        val rules = listOf(
            "! comment",
            "##.ad-banner",
            "##.global-blocked",
            "#@#.global-blocked",
            "~good.example##.negated-ad",
            "news.example##.news-ad",
            "sub.news.example#@#.news-ad",
            "other.example##.other-ad",
        )
        val parsed = CosmeticFilters.parseLines(listOf(rules))

        // Global exception removes .global-blocked everywhere
        assertEquals(listOf(".ad-banner"), parsed.generic)

        // good.example is excluded from ~good.example##.negated-ad
        val good = parsed.rulesForHost("good.example")
        val goodCss = good.cssChunks.joinToString("\n")
        assertTrue(goodCss.contains(".ad-banner"))
        assertFalse(goodCss.contains(".negated-ad"))
        assertFalse(goodCss.contains(".other-ad"))

        // news.example gets .news-ad, sub.news.example cancels it via #@#
        val newsCss = parsed.rulesForHost("news.example").cssChunks.joinToString("\n")
        assertTrue(newsCss.contains(".news-ad"))
        val subNewsCss = parsed.rulesForHost("sub.news.example").cssChunks.joinToString("\n")
        assertFalse(subNewsCss.contains(".news-ad"))
        assertFalse(subNewsCss.contains(".other-ad"))
    }

    @Test
    fun skipsScriptletsAndRejectsMalformedSelectors() {
        val rules = listOf(
            "example.com##+js(nobab)",
            "example.com##div > > span",
            "example.com##div{color:red}",
            "example.com##.valid-ad",
            "example.com##div:xpath(//div)",
        )
        val parsed = CosmeticFilters.parseLines(listOf(rules))
        val res = parsed.rulesForHost("example.com")
        assertEquals(listOf(".valid-ad{\ndisplay:none!important}".replace("\n", "")), res.cssChunks)
        assertTrue(res.proceduralJson.isEmpty())
    }

    @Test
    fun proceduralRulesRespectExceptionsAndBound() {
        val rules = buildList {
            for (i in 1..50) {
                add("example.com##.item:has-text(Sponsored $i)")
            }
            add("example.com#@#.item:has-text(Sponsored 1)")
            add("example.com##.card:upward(2)")
            add("example.com##.box:style(opacity: 0)")
        }
        val parsed = CosmeticFilters.parseLines(listOf(rules))
        val proc = parsed.proceduralRules("www.example.com")
        assertEquals(CosmeticFilters.MAX_PROCEDURAL_PER_HOST, proc.size)
        assertFalse(proc.any { it.hasText == "Sponsored 1" })

        val hostPayload = parsed.rulesForHost("www.example.com")
        assertTrue(hostPayload.proceduralJson.contains("Sponsored 2"))
        // Unrelated domain receives nothing
        assertTrue(parsed.rulesForHost("unrelated.org").proceduralJson.isEmpty())
    }
}
