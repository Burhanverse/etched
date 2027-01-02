// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.screens.displayHistoryUrl
import com.etched.browser.coreui.screens.groupHistoryByDay
import com.etched.browser.engineapi.HistoryRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class HistoryGroupingTest {

    private val zone = ZoneId.of("Asia/Karachi")
    private val today = LocalDate.of(2027, 1, 1)

    @Test
    fun groupsByLocalDayWithTodayAndFormattedOlderDates() {
        val todayNoon = ZonedDateTime.of(2027, 1, 1, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        val dec31Late = ZonedDateTime.of(2026, 12, 31, 23, 59, 59, 0, zone).toInstant().toEpochMilli()
        val dec31Early = ZonedDateTime.of(2026, 12, 31, 0, 0, 1, 0, zone).toInstant().toEpochMilli()
        val dec27 = ZonedDateTime.of(2026, 12, 27, 15, 30, 0, 0, zone).toInstant().toEpochMilli()

        val history = listOf(
            HistoryRecord("https://a.example/", "A", dec31Early),
            HistoryRecord("https://b.example/", "B", todayNoon),
            HistoryRecord("https://c.example/", "C", dec27),
            HistoryRecord("https://d.example/", "D", dec31Late),
        )

        val groups = groupHistoryByDay(history, query = "", today = today, zoneId = zone, locale = Locale.US)
        assertEquals(3, groups.size)
        assertEquals("Today", groups[0].label)
        assertTrue(groups[0].isToday)
        assertEquals(listOf("https://b.example/"), groups[0].entries.map { it.url })

        assertEquals("31 Dec 2026", groups[1].label)
        assertFalse(groups[1].isToday)
        assertEquals(listOf("https://d.example/", "https://a.example/"), groups[1].entries.map { it.url })

        assertEquals("27 Dec 2026", groups[2].label)
        assertFalse(groups[2].isToday)
    }

    @Test
    fun searchMatchesAcrossAllDaysAndLargeHistoryGroupsQuickly() {
        val baseMs = ZonedDateTime.of(2027, 1, 1, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
        val entries = (0 until 3_000).map { i ->
            val dayOffset = i / 50L
            HistoryRecord(
                url = "https://site$i.example/page",
                title = if (i % 700 == 0) "Target Match $i" else "Site $i",
                visitedAtEpochMs = baseMs - dayOffset * 86_400_000L - (i % 50) * 1_000L,
            )
        }
        val allGroups = groupHistoryByDay(entries, query = "", today = today, zoneId = zone, locale = Locale.US)
        assertEquals(60, allGroups.size)

        val matches = groupHistoryByDay(entries, query = "Target Match", today = today, zoneId = zone, locale = Locale.US)
        assertEquals(5, matches.sumOf { it.entries.size })
        assertTrue(matches.size >= 4)

        assertEquals("github.com/anomalyco/blood", displayHistoryUrl("https://github.com/anomalyco/blood/"))
    }
}
