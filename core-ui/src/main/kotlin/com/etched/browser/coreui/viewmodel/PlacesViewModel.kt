// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.etched.browser.coreui.overlays.GlassToastKind
import com.etched.browser.engineapi.BookmarkRecord
import com.etched.browser.engineapi.HistoryRecord
import com.etched.browser.engineapi.ShortcutRecord
import com.etched.browser.engineapi.ShortcutRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

interface PlacesRepositoryPort {
    fun listBookmarksForProfile(profileId: String): List<BookmarkRecord>
    fun listHistory(profileId: String, limit: Int = 2_000): List<HistoryRecord>
    fun listShortcuts(profileId: String): List<ShortcutRecord>
    fun addBookmark(profileId: String, url: String, title: String)
    fun removeBookmark(profileId: String, url: String)
    fun updateBookmarkTitle(profileId: String, url: String, title: String)
    fun setBookmarkFolder(profileId: String, url: String, folder: String)
    fun getHistoryEntry(profileId: String, url: String): HistoryRecord?
    fun deleteHistory(profileId: String, url: String)
    fun restoreHistory(profileId: String, record: HistoryRecord)
    fun clearHistory(profileId: String)
    fun clearHistorySince(profileId: String, cutoffEpochMs: Long)
    fun clearSearchHistory(profileId: String): Int
    fun addShortcut(profileId: String, record: ShortcutRecord): Boolean
    fun removeShortcut(profileId: String, id: String)
    fun restoreShortcut(profileId: String, record: ShortcutRecord)
    fun updateShortcut(profileId: String, id: String, title: String, url: String, colorArgb: Int?)
    fun reorderShortcuts(profileId: String, orderedIds: List<String>)
}

data class PlacesToastSignal(
    val nonce: Long,
    val message: String,
    val actionLabel: String? = null,
    val kind: GlassToastKind = GlassToastKind.INFO,
    val isError: Boolean = false,
    val profileId: String = "",
    val undoShortcutRemove: ShortcutRecord? = null,
    val undoShortcutAdd: ShortcutRecord? = null,
    val undoHistory: HistoryRecord? = null,
)

data class PlacesUiState(
    val bookmarks: List<BookmarkRecord> = emptyList(),
    val history: List<HistoryRecord> = emptyList(),
    val shortcuts: List<ShortcutRecord> = emptyList(),
    val toast: PlacesToastSignal? = null,
)

/**
 * Owns bookmarks, history, and shortcuts UI state plus their undoable actions. Repository calls
 * run off the main thread; host-side effects (toasts) are exposed as immutable state signals.
 */
class PlacesViewModel(
    private val repository: PlacesRepositoryPort,
    private val settingsStore: SettingsStorePort,
) : ViewModel() {

    private val _state = MutableStateFlow(PlacesUiState())
    val state: StateFlow<PlacesUiState> = _state.asStateFlow()

    private var toastNonce = 0L

    private fun activeProfileId(): String = settingsStore.state.value.activeProfileId

    private fun isActive(profileId: String): Boolean = activeProfileId() == profileId

    private fun io(block: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) { block() }
    }

    private fun refreshBookmarks(profileId: String) {
        val updated = repository.listBookmarksForProfile(profileId)
        if (isActive(profileId)) _state.value = _state.value.copy(bookmarks = updated)
    }

    private fun refreshHistory(profileId: String) {
        val updated = repository.listHistory(profileId, 2_000)
        if (isActive(profileId)) _state.value = _state.value.copy(history = updated)
    }

    private fun refreshShortcuts(profileId: String) {
        val updated = repository.listShortcuts(profileId)
        if (isActive(profileId)) _state.value = _state.value.copy(shortcuts = updated)
    }

    private fun emitToast(
        message: String,
        actionLabel: String? = null,
        kind: GlassToastKind = GlassToastKind.INFO,
        isError: Boolean = false,
        profileId: String = "",
        undoShortcutRemove: ShortcutRecord? = null,
        undoShortcutAdd: ShortcutRecord? = null,
        undoHistory: HistoryRecord? = null,
    ) {
        _state.value = _state.value.copy(
            toast = PlacesToastSignal(
                nonce = ++toastNonce,
                message = message,
                actionLabel = actionLabel,
                kind = kind,
                isError = isError,
                profileId = profileId,
                undoShortcutRemove = undoShortcutRemove,
                undoShortcutAdd = undoShortcutAdd,
                undoHistory = undoHistory,
            ),
        )
    }

    fun onHistoryUpdated(profileId: String, items: List<HistoryRecord>) {
        if (isActive(profileId)) _state.value = _state.value.copy(history = items)
    }

    fun onPlacesUpdated(
        profileId: String,
        bookmarks: List<BookmarkRecord>,
        history: List<HistoryRecord>,
        shortcuts: List<ShortcutRecord>,
    ) {
        if (isActive(profileId)) {
            _state.value = _state.value.copy(
                bookmarks = bookmarks,
                history = history,
                shortcuts = shortcuts,
            )
        }
    }

    fun onProfilesAndPlacesRestored(
        bookmarks: List<BookmarkRecord>,
        history: List<HistoryRecord>,
        shortcuts: List<ShortcutRecord>,
    ) {
        _state.value = _state.value.copy(
            bookmarks = bookmarks,
            history = history,
            shortcuts = shortcuts,
        )
    }

    fun clearPlaces() {
        _state.value = PlacesUiState()
    }

    fun refreshForProfile(profileId: String) {
        io {
            val b = repository.listBookmarksForProfile(profileId)
            val h = repository.listHistory(profileId, 2_000)
            val s = repository.listShortcuts(profileId)
            if (isActive(profileId)) {
                _state.value = _state.value.copy(bookmarks = b, history = h, shortcuts = s)
            }
        }
    }

    fun onToggleBookmark(profileId: String, url: String, title: String) {
        io {
            if (_state.value.bookmarks.any { it.url == url }) {
                repository.removeBookmark(profileId, url)
            } else {
                repository.addBookmark(profileId, url, title)
            }
            refreshBookmarks(profileId)
        }
    }

    fun onDeleteBookmark(profileId: String, url: String) {
        io {
            repository.removeBookmark(profileId, url)
            refreshBookmarks(profileId)
        }
    }

    fun onRenameBookmark(profileId: String, url: String, newTitle: String) {
        io {
            repository.updateBookmarkTitle(profileId, url, newTitle)
            refreshBookmarks(profileId)
        }
    }

    fun onSetBookmarkFolder(profileId: String, url: String, folder: String) {
        io {
            repository.setBookmarkFolder(profileId, url, folder)
            refreshBookmarks(profileId)
        }
    }

    fun onDeleteHistory(profileId: String, url: String) {
        io {
            val deleted = repository.getHistoryEntry(profileId, url)
            repository.deleteHistory(profileId, url)
            refreshHistory(profileId)
            if (deleted != null && isActive(profileId)) {
                emitToast(
                    message = "History item removed",
                    actionLabel = "Undo",
                    kind = GlassToastKind.ACTION,
                    profileId = profileId,
                    undoHistory = deleted,
                )
            }
        }
    }

    fun onClearHistory(profileId: String, cutoffEpochMs: Long?) {
        io {
            if (cutoffEpochMs == null) {
                repository.clearHistory(profileId)
            } else {
                repository.clearHistorySince(profileId, cutoffEpochMs)
            }
            refreshHistory(profileId)
        }
    }

    fun onClearSearchHistory(profileId: String) {
        io {
            repository.clearSearchHistory(profileId)
            refreshHistory(profileId)
        }
    }

    fun onAddShortcut(title: String, rawUrl: String, isPrivate: Boolean, profileId: String = activeProfileId()) {
        if (isPrivate) {
            emitToast("Shortcuts aren't available in private tabs")
            return
        }
        val normalized = ShortcutRules.normalizeUrl(rawUrl)
        if (normalized == null) {
            emitToast(
                message = "Invalid shortcut URL",
                kind = GlassToastKind.ERROR,
                isError = true,
            )
            return
        }
        val record = ShortcutRecord.create(
            title = title,
            url = normalized,
            nowMs = System.currentTimeMillis(),
        )
        io {
            val added = repository.addShortcut(profileId, record)
            if (added) {
                refreshShortcuts(profileId)
                if (isActive(profileId)) {
                    emitToast(
                        message = "Shortcut added",
                        actionLabel = "Undo",
                        kind = GlassToastKind.ACTION,
                        profileId = profileId,
                        undoShortcutRemove = record,
                    )
                }
            }
        }
    }

    private fun removeShortcut(profileId: String, id: String) {
        repository.removeShortcut(profileId, id)
        refreshShortcuts(profileId)
    }

    private fun restoreShortcut(profileId: String, record: ShortcutRecord) {
        repository.restoreShortcut(profileId, record)
        refreshShortcuts(profileId)
    }

    fun onRemoveShortcutWithUndo(record: ShortcutRecord, profileId: String = activeProfileId()) {
        io {
            removeShortcut(profileId, record.id)
            if (isActive(profileId)) {
                emitToast(
                    message = "Shortcut removed",
                    actionLabel = "Undo",
                    kind = GlassToastKind.ACTION,
                    profileId = profileId,
                    undoShortcutAdd = record,
                )
            }
        }
    }

    fun onToggleShortcutForCurrent(
        title: String,
        rawUrl: String,
        isPrivate: Boolean,
        profileId: String = activeProfileId(),
    ) {
        if (isPrivate) {
            emitToast("Shortcuts aren't available in private tabs")
            return
        }
        val normalized = ShortcutRules.normalizeUrl(rawUrl)
        if (normalized == null) {
            emitToast(
                message = "Invalid shortcut URL",
                kind = GlassToastKind.ERROR,
                isError = true,
            )
            return
        }
        io {
            val existing = repository.listShortcuts(profileId).firstOrNull {
                ShortcutRules.normalizeUrl(it.url) == normalized
            }
            if (existing != null) {
                removeShortcut(profileId, existing.id)
                if (isActive(profileId)) {
                    emitToast(
                        message = "Shortcut removed",
                        actionLabel = "Undo",
                        kind = GlassToastKind.ACTION,
                        profileId = profileId,
                        undoShortcutAdd = existing,
                    )
                }
            } else {
                val record = ShortcutRecord.create(
                    title = title,
                    url = normalized,
                    nowMs = System.currentTimeMillis(),
                )
                if (repository.addShortcut(profileId, record)) {
                    refreshShortcuts(profileId)
                    if (isActive(profileId)) {
                        emitToast(
                            message = "Shortcut added",
                            actionLabel = "Undo",
                            kind = GlassToastKind.ACTION,
                            profileId = profileId,
                            undoShortcutRemove = record,
                        )
                    }
                }
            }
        }
    }

    fun onEditShortcut(profileId: String, id: String, title: String, url: String, color: Int?) {
        val normalized = ShortcutRules.normalizeUrl(url)
        if (normalized == null) {
            emitToast(
                message = "Invalid shortcut URL",
                kind = GlassToastKind.ERROR,
                isError = true,
            )
            return
        }
        io {
            repository.updateShortcut(profileId, id, title, normalized, color)
            refreshShortcuts(profileId)
        }
    }

    fun onReorderShortcuts(profileId: String, orderedIds: List<String>) {
        io {
            repository.reorderShortcuts(profileId, orderedIds)
            refreshShortcuts(profileId)
        }
    }

    fun onUndoToast(toast: PlacesToastSignal) {
        when {
            toast.undoShortcutRemove != null -> io {
                removeShortcut(toast.profileId, toast.undoShortcutRemove.id)
            }
            toast.undoShortcutAdd != null -> io {
                restoreShortcut(toast.profileId, toast.undoShortcutAdd)
            }
            toast.undoHistory != null -> io {
                repository.restoreHistory(toast.profileId, toast.undoHistory)
                refreshHistory(toast.profileId)
            }
        }
    }
}
