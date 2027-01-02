// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import androidx.lifecycle.ViewModel
import com.etched.browser.engineapi.ExtensionActionState
import com.etched.browser.engineapi.ExtensionInfo
import com.etched.browser.engineapi.ExtensionInstallEvent
import com.etched.browser.engineapi.ExtensionInstallPrompt
import com.etched.browser.engineapi.ExtensionsController
import kotlinx.coroutines.flow.StateFlow

/**
 * Exposes WebExtension state and forwards user actions to the process-scoped [ExtensionsController].
 * Holds no Activity, View, Context, or GeckoView references.
 */
class ExtensionsViewModel(
    private val controller: ExtensionsController,
) : ViewModel() {

    val extensions: StateFlow<List<ExtensionInfo>> = controller.extensions
    val pendingPrompt: StateFlow<ExtensionInstallPrompt?> = controller.pendingPrompt
    val activePopupTitle: StateFlow<String?> = controller.activePopupTitle
    val installEvents: StateFlow<ExtensionInstallEvent?> = controller.installEvents
    val tabActions: StateFlow<Map<String, Map<String, ExtensionActionState>>> = controller.tabActions
    val extensionProcessDisabled: StateFlow<Boolean> = controller.extensionProcessDisabled

    fun refresh() = controller.refresh()
    fun clearInstallEvent() = controller.clearInstallEvent()
    fun restartExtensionProcess() = controller.restartExtensionProcess()
    fun installFromUrl(xpiUrl: String, onComplete: (Result<ExtensionInfo>) -> Unit) =
        controller.installFromUrl(xpiUrl, onComplete)
    fun installFromFile(
        fileUri: String,
        expectedId: String? = null,
        onComplete: (Result<ExtensionInfo>) -> Unit,
    ) = controller.installFromFile(fileUri, expectedId, onComplete)
    fun installUBlockOrigin(onComplete: (Result<ExtensionInfo>) -> Unit) =
        controller.installUBlockOrigin(onComplete)
    fun setEnabled(id: String, enabled: Boolean) = controller.setEnabled(id, enabled)
    fun setAllowedInPrivate(id: String, allowed: Boolean) = controller.setAllowedInPrivate(id, allowed)
    fun setPinned(id: String, pinned: Boolean) = controller.setPinned(id, pinned)
    fun uninstall(id: String) = controller.uninstall(id)
    fun update(id: String) = controller.update(id)
    fun triggerAction(id: String, tabId: String?) = controller.triggerAction(id, tabId)
    fun openOptions(id: String) = controller.openOptions(id)
    fun dismissPopup() = controller.dismissPopup()
}
