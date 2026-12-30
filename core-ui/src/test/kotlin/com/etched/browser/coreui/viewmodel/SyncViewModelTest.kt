// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import com.etched.browser.browser.sync.AvailableBackupItem
import com.etched.browser.browser.sync.BackupSchedule
import com.etched.browser.browser.sync.RestoreMode
import com.etched.browser.browser.sync.RestoreSummary
import com.etched.browser.browser.sync.SyncBackendKind
import com.etched.browser.browser.sync.SyncFolderInspectResult
import com.etched.browser.browser.sync.SyncSentTab
import com.etched.browser.browser.sync.SyncUiState
import com.etched.browser.browser.sync.ValidatedBackupPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncViewModelTest {
    private class FakeSyncPort : SyncManagerPort {
        override val uiState: StateFlow<SyncUiState> = MutableStateFlow(SyncUiState())
        val calls = mutableListOf<String>()

        override fun syncNow() { calls += "syncNow" }
        override fun setBackendKind(kind: SyncBackendKind) { calls += "setBackend:$kind" }
        override fun setToggle(key: String, enabled: Boolean) { calls += "toggle:$key=$enabled" }
        override fun setDeviceName(name: String) { calls += "name:$name" }
        override fun sendTabToDevice(deviceId: String, url: String, title: String) { calls += "send:$deviceId:$url" }
        override fun consumeIncomingTab(id: String): SyncSentTab? { calls += "consume:$id"; return null }
        override fun dismissIncomingTab(id: String) { calls += "dismiss:$id" }
        override fun clearRestoreSummary() { calls += "clearSummary" }
        override fun clearNoticeMessage() { calls += "clearNotice" }
        override fun clearExtensionRestorePrompt() { calls += "clearExt" }
        override fun clearShortcutRestorePrompt() { calls += "clearShortcut" }
        override fun cancelDifferentVault() { calls += "cancelDiff" }
        override fun cancelRestoreJoin() { calls += "cancelRestore" }
        override fun unlockWithPassphrase(passphrase: String, onDone: (Result<Unit>) -> Unit) {
            calls += "unlock"
            onDone(Result.success(Unit))
        }
        override fun unlockDifferentVault(passphrase: String, onDone: (Result<Unit>) -> Unit) {
            calls += "unlockDiff"
            onDone(Result.success(Unit))
        }
        override fun confirmMergeDifferentVault(onDone: (Result<Unit>) -> Unit) {
            calls += "mergeDiff"
            onDone(Result.success(Unit))
        }
        override fun removeDevice(deviceId: String, onDone: (Result<Unit>) -> Unit) {
            calls += "remove:$deviceId"
            onDone(Result.success(Unit))
        }
        override fun disconnectBackend(kind: SyncBackendKind, deleteRemote: Boolean, onDone: (Result<Unit>) -> Unit) {
            calls += "disconnect:$kind:$deleteRemote"
            onDone(Result.success(Unit))
        }
        override fun changePassphrase(oldPassphrase: String, newPassphrase: String, onDone: (Result<Unit>) -> Unit) {
            calls += "passphrase"
            onDone(Result.success(Unit))
        }
        override fun turnOff(deleteRemote: Boolean, onDone: (Result<Unit>) -> Unit) {
            calls += "turnOff:$deleteRemote"
            onDone(Result.success(Unit))
        }
        override fun backupNow(onDone: ((Result<List<AvailableBackupItem>>) -> Unit)?) {
            calls += "backupNow"
            onDone?.invoke(Result.success(emptyList()))
        }
        override fun refreshAvailableBackups() { calls += "refreshBackups" }
        override fun setBackupSchedule(schedule: BackupSchedule) { calls += "schedule:$schedule" }
        override fun setKeepLastN(count: Int) { calls += "keep:$count" }
        override fun confirmApplyValidatedRestore(
            mode: RestoreMode,
            linkDestinationIfUnconfigured: Boolean,
            onDone: (Result<RestoreSummary>) -> Unit,
        ) {
            calls += "applyRestore:$mode:$linkDestinationIfUnconfigured"
            onDone(Result.success(RestoreSummary(true, emptyList(), emptyList())))
        }
        override fun cancelValidatedRestore() { calls += "cancelValidatedRestore" }
    }

    @Test
    fun managesPendingFolderStateAndClearsOnCancelOrDisconnect() {
        val port = FakeSyncPort()
        val vm = SyncViewModel(port)

        vm.onFolderSelected("content://tree/etched")
        assertEquals("content://tree/etched", vm.pendingFolder.value.uriString)
        assertNull(vm.pendingFolder.value.inspect)

        val inspect = SyncFolderInspectResult(
            folderName = "EtchedSync",
            hasExistingVault = true,
        )
        vm.onFolderInspected(inspect)
        assertEquals(inspect, vm.pendingFolder.value.inspect)

        vm.cancelDifferentVault()
        assertNull(vm.pendingFolder.value.uriString)
        assertNull(vm.pendingFolder.value.inspect)
        assertTrue("cancelDiff" in port.calls)

        vm.onFolderSelected("content://tree/etched2")
        var done = false
        vm.disconnectBackend(SyncBackendKind.FOLDER, deleteRemote = false) { done = true }
        assertTrue(done)
        assertNull(vm.pendingFolder.value.uriString)

        vm.onFolderSelected("content://tree/etched3")
        vm.turnOff(deleteRemote = false) { }
        assertNull(vm.pendingFolder.value.uriString)
    }

    @Test
    fun forwardsSyncActionsToPort() {
        val port = FakeSyncPort()
        val vm = SyncViewModel(port)
        vm.syncNow()
        vm.setToggle("history", true)
        vm.setDeviceName("Phone")
        vm.sendTabToDevice("d1", "https://example.com", "Example")
        vm.consumeIncomingTab("in1")
        vm.dismissIncomingTab("in2")
        vm.clearRestoreSummary()
        vm.clearNoticeMessage()
        vm.clearExtensionRestorePrompt()
        vm.clearShortcutRestorePrompt()
        vm.cancelRestoreJoin()
        vm.setBackendKind(SyncBackendKind.WEBDAV)
        vm.removeDevice("d2") { }
        vm.changePassphrase("a", "b") { }
        vm.backupNow()
        vm.refreshAvailableBackups()
        vm.setBackupSchedule(BackupSchedule.DAILY)
        vm.setKeepLastN(10)
        vm.confirmApplyValidatedRestore(RestoreMode.MERGE, true) { }
        vm.cancelValidatedRestore()

        assertTrue("syncNow" in port.calls)
        assertTrue("toggle:history=true" in port.calls)
        assertTrue("name:Phone" in port.calls)
        assertTrue("send:d1:https://example.com" in port.calls)
        assertTrue("setBackend:WEBDAV" in port.calls)
        assertTrue("remove:d2" in port.calls)
        assertTrue("passphrase" in port.calls)
        assertTrue("backupNow" in port.calls)
        assertTrue("refreshBackups" in port.calls)
        assertTrue("schedule:DAILY" in port.calls)
        assertTrue("keep:10" in port.calls)
        assertTrue("applyRestore:MERGE:true" in port.calls)
        assertTrue("cancelValidatedRestore" in port.calls)
    }
}
