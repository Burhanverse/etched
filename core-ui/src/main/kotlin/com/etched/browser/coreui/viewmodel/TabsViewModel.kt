// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import androidx.lifecycle.ViewModel
import com.etched.browser.engineapi.ArchivedTabRecord
import com.etched.browser.engineapi.ClosedTabRecord
import com.etched.browser.engineapi.TabRecord
import com.etched.browser.engineapi.TabRuntimeState
import kotlinx.coroutines.flow.StateFlow

interface TabsRepositoryPort {
    val tabs: StateFlow<List<TabRecord>>
    val selectedTabId: StateFlow<String?>
    val runtimeStates: StateFlow<Map<String, TabRuntimeState>>
    val closedTabs: StateFlow<List<ClosedTabRecord>>
    val archivedTabs: StateFlow<List<ArchivedTabRecord>>
    val undoBannerTab: StateFlow<TabRecord?>

    fun selectTab(tabId: String)
    fun closeTab(tabId: String)
    fun togglePinTab(tabId: String)
    fun toggleKeepTabOpen(tabId: String)
    fun reopenClosedTab(closedId: String? = null)
    fun restoreArchivedTab(archiveId: String)
    fun setTabDesktopMode(tabId: String, enabled: Boolean): Boolean
    fun dismissUndoBanner()
    fun undoCloseLast()
}

/**
 * Exposes tab list, selection, runtime state, closed/archived tabs, and undo banner state.
 * Live `GeckoSession` and `GeckoView` instances stay inside `TabManager` / `:engine-gecko`.
 */
class TabsViewModel(
    private val repository: TabsRepositoryPort,
) : ViewModel() {

    val tabs: StateFlow<List<TabRecord>> = repository.tabs
    val selectedTabId: StateFlow<String?> = repository.selectedTabId
    val runtimeStates: StateFlow<Map<String, TabRuntimeState>> = repository.runtimeStates
    val closedTabs: StateFlow<List<ClosedTabRecord>> = repository.closedTabs
    val archivedTabs: StateFlow<List<ArchivedTabRecord>> = repository.archivedTabs
    val undoBannerTab: StateFlow<TabRecord?> = repository.undoBannerTab

    fun selectTab(tabId: String) = repository.selectTab(tabId)
    fun closeTab(tabId: String) = repository.closeTab(tabId)
    fun togglePinTab(tabId: String) = repository.togglePinTab(tabId)
    fun toggleKeepTabOpen(tabId: String) = repository.toggleKeepTabOpen(tabId)
    fun reopenClosedTab(closedId: String? = null) = repository.reopenClosedTab(closedId)
    fun restoreArchivedTab(archiveId: String) = repository.restoreArchivedTab(archiveId)
    fun setTabDesktopMode(tabId: String, enabled: Boolean): Boolean =
        repository.setTabDesktopMode(tabId, enabled)
    fun dismissUndoBanner() = repository.dismissUndoBanner()
    fun undoCloseLast() = repository.undoCloseLast()
}
