// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.LoadProgressPhase
import com.etched.browser.engineapi.PageLoadEvent
import com.etched.browser.engineapi.PageLoadEventKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PageLoadProgressMachineTest {

    private data class ScheduledTimer(
        val tabId: String,
        val generation: Long,
        val delayMs: Long,
    )

    private class Harness {
        val debounces = mutableListOf<ScheduledTimer>()
        val finishes = mutableListOf<ScheduledTimer>()
        val watchdogs = mutableListOf<ScheduledTimer>()

        val machine = PageLoadProgressMachine(
            scheduleDebounce = { tabId, gen, delay -> debounces += ScheduledTimer(tabId, gen, delay) },
            scheduleFinish = { tabId, gen, delay -> finishes += ScheduledTimer(tabId, gen, delay) },
            scheduleWatchdog = { tabId, gen, delay -> watchdogs += ScheduledTimer(tabId, gen, delay) },
        )

        fun fireLatestDebounce(tabId: String) =
            debounces.lastOrNull { it.tabId == tabId }?.let { machine.onDebounceTimeout(it.tabId, it.generation) }

        fun fireLatestFinish(tabId: String) =
            finishes.lastOrNull { it.tabId == tabId }?.let { machine.onFinishTimeout(it.tabId, it.generation) }

        fun fireLatestWatchdog(tabId: String) =
            watchdogs.lastOrNull { it.tabId == tabId }?.let { machine.onWatchdogTimeout(it.tabId, it.generation) }
    }

    @Test
    fun `about blank empty data and javascript urls stay idle`() {
        val h = Harness()
        for (url in listOf("", "about:blank", "about:empty", "data:text/html,hi", "javascript:void(0)")) {
            val state = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = url))
            assertEquals("Expected IDLE for $url", LoadProgressPhase.IDLE, state.phase)
            assertFalse(state.visible)
            assertEquals(0, state.progress)
        }
        assertTrue(h.debounces.isEmpty())
    }

    @Test
    fun `instant or bfcache load finishing before debounce never shows bar`() {
        val h = Harness()
        val pending = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://example.com"))
        assertEquals(LoadProgressPhase.PENDING, pending.phase)
        assertFalse(pending.visible)

        val stopped = h.machine.onEvent(
            "t1",
            PageLoadEvent(PageLoadEventKind.PAGE_STOP, url = "https://example.com", success = true),
        )
        assertEquals(LoadProgressPhase.IDLE, stopped.phase)
        assertFalse(stopped.visible)
        assertNull(h.fireLatestDebounce("t1"))
    }

    @Test
    fun `real navigation is monotonic and finishes cleanly`() {
        val h = Harness()
        val pending = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://example.com"))
        assertEquals(LoadProgressPhase.PENDING, pending.phase)

        val loading = h.fireLatestDebounce("t1")
        assertNotNull(loading)
        assertEquals(LoadProgressPhase.LOADING, loading!!.phase)
        assertTrue(loading.visible)
        assertEquals(PageLoadProgressMachine.INITIAL_HEAD_START, loading.progress)

        val p35 = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PROGRESS_CHANGE, progress = 35))
        assertEquals(35, p35.progress)

        // Out-of-order lower progress is ignored monotonically.
        val p20 = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PROGRESS_CHANGE, progress = 20))
        assertEquals(35, p20.progress)

        val p80 = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PROGRESS_CHANGE, progress = 80))
        assertEquals(80, p80.progress)

        val finishing = h.machine.onEvent(
            "t1",
            PageLoadEvent(PageLoadEventKind.PAGE_STOP, url = "https://example.com", success = true),
        )
        assertEquals(LoadProgressPhase.FINISHING, finishing.phase)
        assertEquals(100, finishing.progress)
        assertTrue(finishing.visible)

        val idle = h.fireLatestFinish("t1")
        assertNotNull(idle)
        assertEquals(LoadProgressPhase.IDLE, idle!!.phase)
        assertEquals(0, idle.progress)
        assertFalse(idle.visible)
    }

    @Test
    fun `background xhr and subframe progress while idle are ignored`() {
        val h = Harness()
        val state = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PROGRESS_CHANGE, progress = 42))
        assertEquals(LoadProgressPhase.IDLE, state.phase)
        assertFalse(state.visible)
        assertEquals(0, state.progress)
    }

    @Test
    fun `same document hash and spa pushState do not start loading`() {
        val h = Harness()
        val state = h.machine.onEvent(
            "t1",
            PageLoadEvent(
                PageLoadEventKind.LOCATION_CHANGE,
                url = "https://example.com/#section",
                isSameDocument = true,
            ),
        )
        assertEquals(LoadProgressPhase.IDLE, state.phase)
        assertFalse(state.visible)
    }

    @Test
    fun `session restore suppresses initial page start then allows subsequent navigation`() {
        val h = Harness()
        h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.SESSION_RESTORE_START, url = "https://example.com"))
        val restoredStart = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://example.com"))
        assertEquals(LoadProgressPhase.IDLE, restoredStart.phase)
        assertFalse(restoredStart.visible)

        val nextStart = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://example.org"))
        assertEquals(LoadProgressPhase.PENDING, nextStart.phase)
        val loading = h.fireLatestDebounce("t1")
        assertEquals(LoadProgressPhase.LOADING, loading?.phase)
    }

    @Test
    fun `stale generation timers are ignored after new navigation`() {
        val h = Harness()
        h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://first.example"))
        val firstDebounce = h.debounces.last()

        val second = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://second.example"))
        assertTrue(second.generation > firstDebounce.generation)

        assertNull(h.machine.onDebounceTimeout(firstDebounce.tabId, firstDebounce.generation))
        val secondLoading = h.fireLatestDebounce("t1")
        assertEquals(LoadProgressPhase.LOADING, secondLoading?.phase)
    }

    @Test
    fun `terminal events reset loading immediately`() {
        val terminals = listOf(
            PageLoadEvent(PageLoadEventKind.LOAD_ERROR, success = false),
            PageLoadEvent(PageLoadEventKind.STOP_REQUESTED, success = false),
            PageLoadEvent(PageLoadEventKind.DOWNLOAD_HANDOFF, url = "https://example.com/file.pdf"),
            PageLoadEvent(PageLoadEventKind.CRASH_OR_KILL, success = false),
            PageLoadEvent(PageLoadEventKind.PAGE_STOP, success = false),
        )
        for (terminal in terminals) {
            val h = Harness()
            h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://example.com"))
            h.fireLatestDebounce("t1")
            val result = h.machine.onEvent("t1", terminal)
            assertEquals("Expected IDLE for ${terminal.kind}", LoadProgressPhase.IDLE, result.phase)
            assertFalse(result.visible)
            assertEquals(0, result.progress)
        }
    }

    @Test
    fun `stall watchdog resets pending or loading tab to idle`() {
        val h = Harness()
        h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://slow.example"))
        h.fireLatestDebounce("t1")
        val reset = h.fireLatestWatchdog("t1")
        assertNotNull(reset)
        assertEquals(LoadProgressPhase.IDLE, reset!!.phase)
        assertFalse(reset.visible)
    }

    @Test
    fun `per tab isolation and close cleanup`() {
        val h = Harness()
        h.machine.onEvent("a", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://a.example"))
        h.fireLatestDebounce("a")
        h.machine.onEvent("a", PageLoadEvent(PageLoadEventKind.PROGRESS_CHANGE, progress = 60))

        h.machine.onEvent("b", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://b.example"))
        h.fireLatestDebounce("b")
        h.machine.onEvent("b", PageLoadEvent(PageLoadEventKind.PROGRESS_CHANGE, progress = 25))

        assertEquals(60, h.machine.current("a").progress)
        assertEquals(25, h.machine.current("b").progress)

        h.machine.onTabClosed("a")
        assertEquals(LoadProgressPhase.IDLE, h.machine.current("a").phase)
        assertEquals(25, h.machine.current("b").progress)
    }

    @Test
    fun `reload of same url starts fresh generation`() {
        val h = Harness()
        h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://example.com"))
        h.fireLatestDebounce("t1")
        h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_STOP, url = "https://example.com", success = true))
        h.fireLatestFinish("t1")

        val reload = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://example.com"))
        assertEquals(LoadProgressPhase.PENDING, reload.phase)
        val loading = h.fireLatestDebounce("t1")
        assertEquals(LoadProgressPhase.LOADING, loading?.phase)
    }

    @Test
    fun `debug progress recorder exists only in debug source set`() {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        while (dir != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile
        }
        val root = dir ?: error("Could not locate repo root")
        assertTrue(
            File(root, "app/src/debug/kotlin/com/etched/browser/progress/ProgressDebugRecorder.kt").isFile,
        )
        assertFalse(
            File(root, "app/src/main/kotlin/com/etched/browser/progress/ProgressDebugRecorder.kt").exists(),
        )
        assertFalse(
            File(root, "app/src/release/kotlin/com/etched/browser/progress/ProgressDebugRecorder.kt").exists(),
        )
        val containerSrc = File(root, "app/src/main/kotlin/com/etched/browser/EtchedAppContainer.kt").readText()
        val mainActivity = File(root, "app/src/main/kotlin/com/etched/browser/MainActivity.kt").readText()
        val hostSrc = if (containerSrc.contains("ProgressDebugRecorder")) containerSrc else mainActivity
        val idx = hostSrc.indexOf("ProgressDebugRecorder")
        assertTrue("Host should reference ProgressDebugRecorder only under BuildConfig.DEBUG", idx >= 0)
        val preceding = hostSrc.substring(maxOf(0, idx - 200), idx)
        assertTrue(preceding.contains("BuildConfig.DEBUG"))
    }
}
