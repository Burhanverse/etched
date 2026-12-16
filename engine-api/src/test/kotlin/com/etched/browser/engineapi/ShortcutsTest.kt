// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortcutsTest {

    private fun rec(url: String, pos: Int = 0, title: String = "T") =
        ShortcutRecord(id = "id-$url-$pos", title = title, url = url, position = pos, createdAtMs = pos.toLong())

    @Test
    fun `normalize accepts http https and bare hosts`() {
        assertEquals("https://example.com", ShortcutRules.normalizeUrl("example.com"))
        assertEquals("https://example.com/path", ShortcutRules.normalizeUrl("Example.COM/path/"))
        assertEquals("http://example.com:8080/a?x=1", ShortcutRules.normalizeUrl("http://example.com:8080/a?x=1#frag"))
        assertEquals("https://example.com", ShortcutRules.normalizeUrl("https://example.com:443/"))
        assertEquals("https://sub.example.co.uk", ShortcutRules.normalizeUrl("  https://sub.example.co.uk  "))
    }

    @Test
    fun `normalize rejects dangerous and non-web schemes`() {
        assertNull(ShortcutRules.normalizeUrl("javascript:alert(1)"))
        assertNull(ShortcutRules.normalizeUrl("data:text/html,hi"))
        assertNull(ShortcutRules.normalizeUrl("file:///sdcard/x"))
        assertNull(ShortcutRules.normalizeUrl("blob:https://example.com/1"))
        assertNull(ShortcutRules.normalizeUrl("about:blank"))
        assertNull(ShortcutRules.normalizeUrl("intent://x#Intent"))
        assertNull(ShortcutRules.normalizeUrl(""))
        assertNull(ShortcutRules.normalizeUrl("https://user:pass@example.com/"))
    }

    @Test
    fun `dedupe keeps first by normalized url`() {
        val items = listOf(
            rec("https://Example.com/"),
            rec("https://example.com/other"),
            rec("example.com"),
        )
        val out = ShortcutRules.dedupe(items)
        assertEquals(2, out.size)
        assertTrue(ShortcutRules.containsUrl(out, "HTTPS://example.COM"))
        assertFalse(ShortcutRules.containsUrl(out, "https://unrelated.example/"))
    }

    @Test
    fun `reorder moves and renumbers`() {
        val items = (0..3).map { rec("https://s$it.example/", pos = it) }
        val moved = ShortcutRules.reorder(items, fromIndex = 0, toIndex = 2)
        assertEquals(listOf(1, 2, 0, 3), moved.map { UrlParser.displayHost(it.url).substringBefore('.').removePrefix("s").toInt() })
        assertEquals(listOf(0, 1, 2, 3), moved.map { it.position })
        assertEquals(items.map { it.id }, ShortcutRules.reorder(items, 9, 0).map { it.id })
    }

    @Test
    fun `drop index follows drag distance`() {
        assertEquals(1, ShortcutRules.dropIndex(0, dxDp = 90f, dyDp = 0f, columns = 4, cellDp = 80f, count = 8))
        assertEquals(4, ShortcutRules.dropIndex(0, dxDp = 0f, dyDp = 85f, columns = 4, cellDp = 80f, count = 8))
        assertEquals(0, ShortcutRules.dropIndex(0, dxDp = -200f, dyDp = -200f, columns = 4, cellDp = 80f, count = 8))
        assertEquals(7, ShortcutRules.dropIndex(6, dxDp = 500f, dyDp = 500f, columns = 4, cellDp = 80f, count = 8))
    }

    @Test
    fun `fill uses frecency order and never overrides user shortcuts`() {
        val user = listOf(rec("https://a.example/", pos = 0), rec("https://b.example/x", pos = 1))
        val history = listOf(
            "https://a.example/other",      // same host as user -> skipped
            "https://c.example/",           // filled
            "https://b.example/y",          // same host -> skipped
            "https://d.example/path",       // filled
            "javascript:bad",               // invalid -> skipped
        )
        val filled = ShortcutRules.fillWithMostVisited(user, history, capacity = 4)
        assertEquals(4, filled.size)
        assertEquals(user.map { it.id }, filled.take(2).map { it.id })
        assertEquals("https://c.example", filled[2].url)
        assertEquals("https://d.example/path", filled[3].url)
        assertEquals(user, ShortcutRules.fillWithMostVisited(user, history, capacity = 2))
    }

    @Test
    fun `letter and host color index are stable`() {
        assertEquals("G", ShortcutRules.letterFor("GitHub", "https://github.com"))
        assertEquals("E", ShortcutRules.letterFor("", "https://example.com/x"))
        val a = ShortcutRules.hostColorIndex("https://example.com", 6)
        val b = ShortcutRules.hostColorIndex("https://example.com/other", 6)
        assertEquals(a, b)
        assertTrue(a in 0..5)
    }

    @Test
    fun `sorted respects position then creation time`() {
        val items = listOf(rec("https://b.example/", pos = 1), rec("https://a.example/", pos = 0))
        assertEquals(listOf("https://a.example/", "https://b.example/"), ShortcutRules.sorted(items).map { it.url })
    }
}
