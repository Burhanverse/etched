// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.ExtensionInstallPrompt
import com.etched.browser.engineapi.ExtensionsController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionsViewModelTest {
    private class FakeExtensionsController : ExtensionsController {
        override val extensions: StateFlow<List<ExtensionInfo>> = MutableStateFlow(emptyList())
        override val pendingPrompt: StateFlow<ExtensionInstallPrompt?> = MutableStateFlow(null)
        override val activePopupTitle: StateFlow<String?> = MutableStateFlow(null)
        val calls = mutableListOf<String>()

        override fun refresh() { calls += "refresh" }
        override fun clearInstallEvent() { calls += "clearEvent" }
        override fun restartExtensionProcess() { calls += "restart" }
        override fun installFromUrl(xpiUrl: String, onComplete: (Result<ExtensionInfo>) -> Unit) {
            calls += "install:$xpiUrl"
        }
        override fun installUBlockOrigin(onComplete: (Result<ExtensionInfo>) -> Unit) {
            calls += "ublock"
        }
        override fun setEnabled(id: String, enabled: Boolean) { calls += "enabled:$id=$enabled" }
        override fun setAllowedInPrivate(id: String, allowed: Boolean) { calls += "private:$id=$allowed" }
        override fun setPinned(id: String, pinned: Boolean) { calls += "pinned:$id=$pinned" }
        override fun uninstall(id: String) { calls += "uninstall:$id" }
        override fun update(id: String) { calls += "update:$id" }
        override fun openOptions(id: String) { calls += "options:$id" }
        override fun triggerAction(id: String) { calls += "trigger:$id" }
        override fun triggerAction(id: String, tabId: String?) { calls += "trigger:$id@$tabId" }
        override fun dismissPopup() { calls += "dismissPopup" }
    }

    @Test
    fun forwardsExtensionActionsAndExposesControllerFlows() {
        val fake = FakeExtensionsController()
        val vm = ExtensionsViewModel(fake)
        assertEquals(emptyList<ExtensionInfo>(), vm.extensions.value)

        vm.refresh()
        vm.clearInstallEvent()
        vm.restartExtensionProcess()
        vm.installFromUrl("https://addons.mozilla.org/test.xpi") { }
        vm.installUBlockOrigin { }
        vm.setEnabled("ext1", false)
        vm.setAllowedInPrivate("ext1", true)
        vm.setPinned("ext1", true)
        vm.uninstall("ext1")
        vm.update("ext1")
        vm.openOptions("ext1")
        vm.triggerAction("ext1", "tab-7")
        vm.dismissPopup()

        assertTrue("refresh" in fake.calls)
        assertTrue("clearEvent" in fake.calls)
        assertTrue("restart" in fake.calls)
        assertTrue("install:https://addons.mozilla.org/test.xpi" in fake.calls)
        assertTrue("ublock" in fake.calls)
        assertTrue("enabled:ext1=false" in fake.calls)
        assertTrue("private:ext1=true" in fake.calls)
        assertTrue("pinned:ext1=true" in fake.calls)
        assertTrue("uninstall:ext1" in fake.calls)
        assertTrue("update:ext1" in fake.calls)
        assertTrue("options:ext1" in fake.calls)
        assertTrue("trigger:ext1@tab-7" in fake.calls)
        assertTrue("dismissPopup" in fake.calls)
    }
}
