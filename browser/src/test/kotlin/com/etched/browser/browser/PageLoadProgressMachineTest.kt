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
        var now: Long = 1_000L
        val shows = mutableListOf<ScheduledTimer>()
        val finishes = mutableListOf<ScheduledTimer>()
        val cancels = mutableListOf<ScheduledTimer>()
        val watchdogs = mutableListOf<ScheduledTimer>()

        val machine = PageLoadProgressMachine(
            nowMs = { now },
            scheduleShow = { tabId, gen, delay -> shows += ScheduledTimer(tabId, gen, delay) },
            scheduleFinish = { tabId, gen, delay -> finishes += ScheduledTimer(tabId, gen, delay) },
            scheduleCancel = { tabId, gen, delay -> cancels += ScheduledTimer(tabId, gen, delay) },
            scheduleWatchdog = { tabId, gen, delay -> watchdogs += ScheduledTimer(tabId, gen, delay) },
        )

        fun fireLatestShow(tabId: String) =
            shows.lastOrNull { it.tabId == tabId }?.let { machine.onShowTimeout(it.tabId, it.generation) }

        fun fireLatestFinish(tabId: String) =
            finishes.lastOrNull { it.tabId == tabId }?.let { machine.onFinishTimeout(it.tabId, it.generation) }

        fun fireLatestCancel(tabId: String) =
            cancels.lastOrNull { it.tabId == tabId }?.let { machine.onCancelTimeout(it.tabId, it.generation) }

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
    }

    @Test
    fun `navigation start appears immediately at initial minimum and finishes with hold then idle`() {
        val h = Harness()
        val loading = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://example.com"))
        assertEquals(LoadProgressPhase.LOADING, loading.phase)
        assertTrue(loading.visible)
        assertEquals(PageLoadProgressMachine.INITIAL_PROGRESS, loading.progress)
        assertEquals(1_000L, loading.startedAtMs)

        h.now = 1_400L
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
        assertEquals(loading.generation, finishing.generation)
        assertFalse(finishing.isBriefFinish)
        assertTrue(h.finishes.last().delayMs >= 520L)

        val idle = h.fireLatestFinish("t1")
        assertNotNull(idle)
        assertEquals(LoadProgressPhase.IDLE, idle!!.phase)
        assertEquals(0, idle.progress)
        assertFalse(idle.visible)
    }

    @Test
    fun `bfcache or instant stop under threshold uses brief finish`() {
        val h = Harness()
        h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://cached.example"))
        h.now = 1_050L
        val finishing = h.machine.onEvent(
            "t1",
            PageLoadEvent(PageLoadEventKind.PAGE_STOP, url = "https://cached.example", success = true),
        )
        assertEquals(LoadProgressPhase.FINISHING, finishing.phase)
        assertTrue(finishing.isBriefFinish)
        assertEquals(PageLoadProgressMachine.BRIEF_FINISH_TOTAL_MS, h.finishes.last().delayMs)
    }

    @Test
    fun `main-frame redirect continues same generation and progress while new nav restarts`() {
        val h = Harness()
        val start = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://short.link"))
        val p45 = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PROGRESS_CHANGE, progress = 45))

        val redirected = h.machine.onEvent(
            "t1",
            PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://dest.example", isRedirect = true),
        )
        assertEquals(LoadProgressPhase.LOADING, redirected.phase)
        assertEquals(start.generation, redirected.generation)
        assertEquals(p45.progress, redirected.progress)
        assertEquals(start.startedAtMs, redirected.startedAtMs)

        // Explicit new navigation restarts cleanly with a new generation.
        val newNav = h.machine.onEvent(
            "t1",
            PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://other.example", isRedirect = false),
        )
        assertTrue(newNav.generation > start.generation)
        assertEquals(PageLoadProgressMachine.INITIAL_PROGRESS, newNav.progress)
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
    fun `same document hash and spa pushState do not start or replay loading`() {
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
    fun `real session restore delays indicator then reveals progress and finishes`() {
        val h = Harness()
        h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.SESSION_RESTORE_START, url = "https://example.com"))
        // Ignored initial blank callback must not consume pending restore delay.
        val blankStart = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "about:blank"))
        assertEquals(LoadProgressPhase.IDLE, blankStart.phase)
        assertFalse(blankStart.visible)

        val restoredStart = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://example.com"))
        assertEquals(LoadProgressPhase.LOADING, restoredStart.phase)
        assertFalse("Restore load must wait briefly before showing indicator", restoredStart.visible)
        assertEquals(PageLoadProgressMachine.RESTORE_SHOW_DELAY_MS, h.shows.last().delayMs)

        // Progress arriving during delay is accumulated monotonically.
        h.now += 80L
        val earlyProgress = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PROGRESS_CHANGE, progress = 28))
        assertFalse(earlyProgress.visible)
        assertEquals(28, earlyProgress.progress)

        // Redirect during delay keeps the same generation and stays hidden until timer fires.
        val redirected = h.machine.onEvent(
            "t1",
            PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://www.example.com", isRedirect = true),
        )
        assertEquals(restoredStart.generation, redirected.generation)
        assertFalse(redirected.visible)

        h.now += PageLoadProgressMachine.RESTORE_SHOW_DELAY_MS
        val shown = h.fireLatestShow("t1")
        assertNotNull(shown)
        assertEquals(LoadProgressPhase.LOADING, shown!!.phase)
        assertTrue(shown.visible)
        assertEquals(28, shown.progress)

        val laterProgress = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PROGRESS_CHANGE, progress = 80))
        assertTrue(laterProgress.visible)
        assertEquals(80, laterProgress.progress)

        val finishing = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_STOP, url = "https://www.example.com", success = true))
        assertEquals(LoadProgressPhase.FINISHING, finishing.phase)
        assertTrue(finishing.visible)
        assertEquals(100, finishing.progress)

        val idle = h.fireLatestFinish("t1")
        assertEquals(LoadProgressPhase.IDLE, idle?.phase)
        assertFalse(idle?.visible == true)

        // Subsequent normal navigation shows immediately.
        val nextStart = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://example.org"))
        assertEquals(LoadProgressPhase.LOADING, nextStart.phase)
        assertTrue(nextStart.visible)
    }

    @Test
    fun `instant cached session restore completes without flashing indicator`() {
        val h = Harness()
        h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.SESSION_RESTORE_START, url = "https://cached.example"))
        val start = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://cached.example"))
        assertEquals(LoadProgressPhase.LOADING, start.phase)
        assertFalse(start.visible)

        h.now += 60L
        val stopped = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_STOP, url = "https://cached.example", success = true))
        assertEquals(LoadProgressPhase.IDLE, stopped.phase)
        assertFalse(stopped.visible)
        assertEquals(0, stopped.progress)
        assertNull(h.fireLatestShow("t1"))
    }

    @Test
    fun `restore terminal events before show delay reset silently without flashing`() {
        val terminals = listOf(
            PageLoadEvent(PageLoadEventKind.LOAD_ERROR, success = false),
            PageLoadEvent(PageLoadEventKind.STOP_REQUESTED, success = false),
            PageLoadEvent(PageLoadEventKind.DOWNLOAD_HANDOFF, url = "https://example.com/file.pdf"),
            PageLoadEvent(PageLoadEventKind.CRASH_OR_KILL, success = false),
            PageLoadEvent(PageLoadEventKind.PAGE_STOP, success = false),
        )
        for (terminal in terminals) {
            val h = Harness()
            h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.SESSION_RESTORE_START, url = "https://example.com"))
            h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://example.com"))
            val result = h.machine.onEvent("t1", terminal)
            assertEquals("Expected IDLE for ${terminal.kind}", LoadProgressPhase.IDLE, result.phase)
            assertFalse(result.visible)
            assertNull(h.fireLatestShow("t1"))
        }
    }

    @Test
    fun `progress past restore show delay reveals immediately even before timer callback`() {
        val h = Harness()
        h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.SESSION_RESTORE_START, url = "https://example.com"))
        h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://example.com"))
        h.now += PageLoadProgressMachine.RESTORE_SHOW_DELAY_MS
        val progressed = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PROGRESS_CHANGE, progress = 40))
        assertEquals(LoadProgressPhase.LOADING, progressed.phase)
        assertTrue(progressed.visible)
        assertEquals(40, progressed.progress)
        assertNull(h.fireLatestShow("t1"))
    }

    @Test
    fun `fast switching between two unrestored tabs isolates show timers and progress`() {
        val h = Harness()
        h.machine.onEvent("a", PageLoadEvent(PageLoadEventKind.SESSION_RESTORE_START, url = "https://a.example"))
        val startA = h.machine.onEvent("a", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://a.example"))
        h.machine.onEvent("b", PageLoadEvent(PageLoadEventKind.SESSION_RESTORE_START, url = "https://b.example"))
        val startB = h.machine.onEvent("b", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://b.example"))
        h.machine.onEvent("a", PageLoadEvent(PageLoadEventKind.PROGRESS_CHANGE, progress = 55))
        h.machine.onEvent("b", PageLoadEvent(PageLoadEventKind.PROGRESS_CHANGE, progress = 18))

        val shownA = h.fireLatestShow("a")
        assertNotNull(shownA)
        assertTrue(shownA!!.visible)
        assertEquals(55, shownA.progress)
        assertEquals(startA.generation, shownA.generation)

        val currentB = h.machine.current("b")
        assertFalse(currentB.visible)
        assertEquals(18, currentB.progress)
        assertEquals(startB.generation, currentB.generation)

        // New navigation invalidates stale restore show timer.
        val freshA = h.machine.onEvent("a", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://new-a.example"))
        assertTrue(freshA.visible)
        assertNull(h.machine.onShowTimeout("a", startA.generation))
    }

    @Test
    fun `stale finish and cancel timers are ignored after new navigation`() {
        val h = Harness()
        h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://first.example"))
        h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_STOP, url = "https://first.example", success = true))
        val firstFinish = h.finishes.last()

        val second = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://second.example"))
        assertTrue(second.generation > firstFinish.generation)
        assertNull(h.machine.onFinishTimeout(firstFinish.tabId, firstFinish.generation))
        assertEquals(LoadProgressPhase.LOADING, h.machine.current("t1").phase)
    }

    @Test
    fun `stop error and offline cancel gracefully without pretending 100 percent`() {
        val terminals = listOf(
            PageLoadEvent(PageLoadEventKind.LOAD_ERROR, success = false),
            PageLoadEvent(PageLoadEventKind.STOP_REQUESTED, success = false),
            PageLoadEvent(PageLoadEventKind.DOWNLOAD_HANDOFF, url = "https://example.com/file.pdf"),
            PageLoadEvent(PageLoadEventKind.CRASH_OR_KILL, success = false),
            PageLoadEvent(PageLoadEventKind.PAGE_STOP, success = false),
        )
        for (terminal in terminals) {
            val h = Harness()
            val start = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://example.com"))
            h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PROGRESS_CHANGE, progress = 42))
            val cancelling = h.machine.onEvent("t1", terminal)
            assertEquals("Expected CANCELLING for ${terminal.kind}", LoadProgressPhase.CANCELLING, cancelling.phase)
            assertEquals(start.generation, cancelling.generation)
            assertEquals(42, cancelling.progress)
            assertTrue(cancelling.visible)

            // Subsequent data: error page load never revives or jumps to 100%.
            h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "data:text/html,error"))
            assertEquals(LoadProgressPhase.CANCELLING, h.machine.current("t1").phase)

            val idle = h.fireLatestCancel("t1")
            assertNotNull(idle)
            assertEquals(LoadProgressPhase.IDLE, idle!!.phase)
            assertFalse(idle.visible)
        }
    }

    @Test
    fun `stall watchdog cancels loading tab without pretending 100 percent`() {
        val h = Harness()
        h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://slow.example"))
        h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PROGRESS_CHANGE, progress = 33))
        val cancelling = h.fireLatestWatchdog("t1")
        assertNotNull(cancelling)
        assertEquals(LoadProgressPhase.CANCELLING, cancelling!!.phase)
        assertEquals(33, cancelling.progress)
        val idle = h.fireLatestCancel("t1")
        assertEquals(LoadProgressPhase.IDLE, idle?.phase)
    }

    @Test
    fun `per tab isolation and close cleanup`() {
        val h = Harness()
        h.machine.onEvent("a", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://a.example"))
        h.machine.onEvent("a", PageLoadEvent(PageLoadEventKind.PROGRESS_CHANGE, progress = 60))

        h.machine.onEvent("b", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://b.example"))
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
        h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_STOP, url = "https://example.com", success = true))
        h.fireLatestFinish("t1")

        val reload = h.machine.onEvent("t1", PageLoadEvent(PageLoadEventKind.PAGE_START, url = "https://example.com"))
        assertEquals(LoadProgressPhase.LOADING, reload.phase)
        assertEquals(PageLoadProgressMachine.INITIAL_PROGRESS, reload.progress)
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
