// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import com.etched.browser.engineapi.ArchivedTabRecord
import com.etched.browser.engineapi.ClosedTabRecord
import com.etched.browser.engineapi.TabRecord
import com.etched.browser.engineapi.TabRuntimeState
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabsViewModelTest {
    private class FakeTabsRepository : TabsRepositoryPort {
        override val tabs = MutableStateFlow(emptyList<TabRecord>())
        override val selectedTabId = MutableStateFlow<String?>(null)
        override val runtimeStates = MutableStateFlow(emptyMap<String, TabRuntimeState>())
        override val closedTabs = MutableStateFlow(emptyList<ClosedTabRecord>())
        override val archivedTabs = MutableStateFlow(emptyList<ArchivedTabRecord>())
        override val undoBannerTab = MutableStateFlow<TabRecord?>(null)
        val calls = mutableListOf<String>()

        override fun selectTab(tabId: String) {
            selectedTabId.value = tabId
            calls += "select:$tabId"
        }
        override fun closeTab(tabId: String) { calls += "close:$tabId" }
        override fun togglePinTab(tabId: String) { calls += "pin:$tabId" }
        override fun toggleKeepTabOpen(tabId: String) { calls += "keepOpen:$tabId" }
        override fun reopenClosedTab(closedId: String?) { calls += "reopen:$closedId" }
        override fun restoreArchivedTab(archiveId: String) { calls += "restore:$archiveId" }
        override fun setTabDesktopMode(tabId: String, enabled: Boolean): Boolean {
            calls += "desktop:$tabId=$enabled"
            return true
        }
        override fun dismissUndoBanner() { calls += "dismissUndo" }
        override fun undoCloseLast() { calls += "undo" }
    }

    @Test
    fun forwardsTabActionsAndPublishesSelectionState() {
        val repo = FakeTabsRepository()
        val vm = TabsViewModel(repo)

        vm.selectTab("t1")
        assertEquals("t1", vm.selectedTabId.value)
        assertTrue(vm.setTabDesktopMode("t1", true))
        vm.togglePinTab("t1")
        vm.closeTab("t1")
        vm.undoCloseLast()
        vm.dismissUndoBanner()
        vm.reopenClosedTab("c1")
        vm.restoreArchivedTab("a1")

        assertTrue("select:t1" in repo.calls)
        assertTrue("desktop:t1=true" in repo.calls)
        assertTrue("pin:t1" in repo.calls)
        assertTrue("close:t1" in repo.calls)
        assertTrue("undo" in repo.calls)
        assertTrue("dismissUndo" in repo.calls)
        assertTrue("reopen:c1" in repo.calls)
        assertTrue("restore:a1" in repo.calls)
    }
}
