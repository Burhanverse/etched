// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import com.etched.browser.browser.BrowserSettings
import com.etched.browser.coreui.overlays.GlassToastKind
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.ShortcutRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacesViewModelTest {

    private class FakeSettingsStore : SettingsStorePort {
        override val state = MutableStateFlow(BrowserSettings())
        override fun update(transform: (BrowserSettings) -> BrowserSettings) {
            state.value = transform(state.value)
        }
    }

    private class FakeRepository : PlacesRepositoryPort {
        val bookmarks = LinkedHashMap<String, BookmarkRecord>()
        val history = LinkedHashMap<String, HistoryRecord>()
        val shortcuts = LinkedHashMap<String, ShortcutRecord>()
        val events = java.util.concurrent.CopyOnWriteArrayList<String>()

        override fun listBookmarksForProfile(profileId: String): List<BookmarkRecord> =
            bookmarks.values.toList()
        override fun listHistory(profileId: String, limit: Int): List<HistoryRecord> =
            history.values.take(limit)
        override fun listShortcuts(profileId: String): List<ShortcutRecord> =
            shortcuts.values.toList()
        override fun addBookmark(profileId: String, url: String, title: String) {
            events += "addBookmark:$url"
            bookmarks[url] = BookmarkRecord(url, title, 0L)
        }
        override fun removeBookmark(profileId: String, url: String) {
            events += "removeBookmark:$url"
            bookmarks.remove(url)
        }
        override fun updateBookmarkTitle(profileId: String, url: String, title: String) {
            events += "rename:$url:$title"
            bookmarks[url] = bookmarks[url]!!.copy(title = title)
        }
        override fun setBookmarkFolder(profileId: String, url: String, folder: String) {
            events += "folder:$url:$folder"
            bookmarks[url] = bookmarks[url]!!.copy(folder = folder)
        }
        override fun getHistoryEntry(profileId: String, url: String): HistoryRecord? = history[url]
        override fun deleteHistory(profileId: String, url: String) {
            events += "deleteHistory:$url"
            history.remove(url)
        }
        override fun restoreHistory(profileId: String, record: HistoryRecord) {
            events += "restoreHistory:${record.url}"
            history[record.url] = record
        }
        override fun clearHistory(profileId: String) {
            events += "clearHistory"
            history.clear()
        }
        override fun clearHistorySince(profileId: String, cutoffEpochMs: Long) {
            events += "clearHistorySince:$cutoffEpochMs"
            history.values.removeAll { it.visitedAtEpochMs >= cutoffEpochMs }
        }
        override fun clearSearchHistory(profileId: String): Int {
            events += "clearSearchHistory"
            val count = history.size
            history.clear()
            return count
        }
        override fun addShortcut(profileId: String, record: ShortcutRecord): Boolean {
            events += "addShortcut:${record.url}"
            if (shortcuts.values.any { it.url == record.url }) return false
            shortcuts[record.id] = record
            return true
        }
        override fun removeShortcut(profileId: String, id: String) {
            events += "removeShortcut:$id"
            shortcuts.remove(id)
        }
        override fun restoreShortcut(profileId: String, record: ShortcutRecord) {
            events += "restoreShortcut:${record.id}"
            shortcuts[record.id] = record
        }
        override fun updateShortcut(profileId: String, id: String, title: String, url: String, colorArgb: Int?) {
            events += "updateShortcut:$id:$url"
            shortcuts[id] = shortcuts[id]!!.copy(title = title, url = url, colorArgb = colorArgb)
        }
        override fun reorderShortcuts(profileId: String, orderedIds: List<String>) {
            events += "reorder:${orderedIds.joinToString(",")}"
        }
    }

    private fun awaitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 3000L
        while (!condition() && System.currentTimeMillis() < deadline) {
            Thread.sleep(10L)
        }
        assertTrue("condition not met", condition())
    }

    private fun create(repo: FakeRepository = FakeRepository(), settings: FakeSettingsStore = FakeSettingsStore()) =
        PlacesViewModel(repo, settings)

    @Test
    fun bridgeUpdatesRespectActiveProfile() {
        val settings = FakeSettingsStore()
        val vm = create(settings = settings)
        val hist = listOf(HistoryRecord("https://example.org", "Example", 100L))
        vm.onHistoryUpdated("default", hist)
        assertEquals(hist, vm.state.value.history)
        vm.onHistoryUpdated("other", emptyList())
        assertEquals(hist, vm.state.value.history)
        settings.state.value = settings.state.value.copy(activeProfileId = "other")
        vm.onProfilesAndPlacesRestored(emptyList(), emptyList(), emptyList())
        assertTrue(vm.state.value.history.isEmpty())
    }

    @Test
    fun bookmarkEventsPersistAndRefresh() {
        val repo = FakeRepository()
        val vm = create(repo)
        vm.onToggleBookmark("default", "https://example.org", "Example")
        awaitUntil { vm.state.value.bookmarks.size == 1 }
        assertEquals("Example", vm.state.value.bookmarks.first().title)
        vm.onRenameBookmark("default", "https://example.org", "New")
        awaitUntil { vm.state.value.bookmarks.firstOrNull()?.title == "New" }
        vm.onSetBookmarkFolder("default", "https://example.org", "Reading")
        awaitUntil { vm.state.value.bookmarks.firstOrNull()?.folder == "Reading" }
        vm.onToggleBookmark("default", "https://example.org", "New")
        awaitUntil { vm.state.value.bookmarks.isEmpty() }
    }

    @Test
    fun historyDeleteEmitsUndoSignalThatRestoresSilently() {
        val repo = FakeRepository()
        val record = HistoryRecord("https://example.org", "Example", 100L)
        repo.history[record.url] = record
        val vm = create(repo)
        vm.refreshForProfile("default")
        awaitUntil { vm.state.value.history.size == 1 }
        vm.onDeleteHistory("default", record.url)
        awaitUntil { vm.state.value.history.isEmpty() && vm.state.value.toast != null }
        val toast = vm.state.value.toast!!
        assertEquals("History item removed", toast.message)
        assertEquals("Undo", toast.actionLabel)
        assertEquals(GlassToastKind.ACTION, toast.kind)
        assertEquals(record, toast.undoHistory)
        vm.onUndoToast(toast)
        awaitUntil { vm.state.value.history.size == 1 }
        assertEquals(toast.nonce, vm.state.value.toast!!.nonce)
    }

    @Test
    fun shortcutValidationAndUndoSignals() {
        val repo = FakeRepository()
        val vm = create(repo)
        vm.onAddShortcut("T", "https://example.org", isPrivate = true)
        assertEquals("Shortcuts aren't available in private tabs", vm.state.value.toast!!.message)
        vm.onAddShortcut("T", "javascript:alert(1)", isPrivate = false)
        assertEquals("Invalid shortcut URL", vm.state.value.toast!!.message)
        assertEquals(GlassToastKind.ERROR, vm.state.value.toast!!.kind)
        vm.onAddShortcut("Example", "example.org", isPrivate = false)
        awaitUntil { vm.state.value.shortcuts.size == 1 && vm.state.value.toast!!.message == "Shortcut added" }
        val addedToast = vm.state.value.toast!!
        assertEquals("https://example.org", addedToast.undoShortcutRemove!!.url)
        vm.onUndoToast(addedToast)
        awaitUntil { vm.state.value.shortcuts.isEmpty() }
        assertEquals(addedToast.nonce, vm.state.value.toast!!.nonce)

        val rec = ShortcutRecord.create("Example", "https://example.org", 0L, id = "sc-1")
        repo.shortcuts[rec.id] = rec
        vm.onRemoveShortcutWithUndo(rec)
        awaitUntil { vm.state.value.shortcuts.isEmpty() && vm.state.value.toast!!.message == "Shortcut removed" }
        val removedToast = vm.state.value.toast!!
        vm.onUndoToast(removedToast)
        awaitUntil { vm.state.value.shortcuts.size == 1 }
        assertEquals(rec, vm.state.value.shortcuts.first())
    }

    @Test
    fun clearHistoryAndShortcutEditDelegate() {
        val repo = FakeRepository()
        val vm = create(repo)
        vm.onClearHistory("default", 1234L)
        vm.onClearSearchHistory("default")
        vm.onEditShortcut("default", "id", "Title", "https://example.org", null)
        vm.onReorderShortcuts("default", listOf("a", "b"))
        awaitUntil {
            repo.events.contains("clearHistorySince:1234") &&
                repo.events.contains("clearSearchHistory") &&
                repo.events.any { it.startsWith("updateShortcut:id:") } &&
                repo.events.contains("reorder:a,b")
        }
        assertTrue(repo.events.contains("clearHistorySince:1234"))
        assertTrue(repo.events.contains("clearSearchHistory"))
        assertNotNull(repo.events.firstOrNull { it.startsWith("updateShortcut:id:") })
        assertNull(vm.state.value.toast)
    }

    @Test
    fun toggleShortcutInPrivateTabNeverDeletesExistingNonPrivateShortcut() {
        val repo = FakeRepository()
        val rec = ShortcutRecord.create("Example", "https://example.org", 0L, id = "sc-priv-1")
        repo.shortcuts[rec.id] = rec
        val vm = create(repo)
        vm.onToggleShortcutForCurrent("Example", "https://example.org", isPrivate = true)
        assertEquals(1, repo.shortcuts.size)
        assertEquals("Shortcuts aren't available in private tabs", vm.state.value.toast?.message)
    }
}
