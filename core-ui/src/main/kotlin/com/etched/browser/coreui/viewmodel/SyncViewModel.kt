// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import androidx.lifecycle.ViewModel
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
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

interface SyncManagerPort {
    val uiState: StateFlow<SyncUiState>
    fun syncNow()
    fun setBackendKind(kind: SyncBackendKind)
    fun setToggle(key: String, enabled: Boolean)
    fun setDeviceName(name: String)
    fun sendTabToDevice(deviceId: String, url: String, title: String)
    fun consumeIncomingTab(id: String): SyncSentTab?
    fun dismissIncomingTab(id: String)
    fun clearRestoreSummary()
    fun clearNoticeMessage()
    fun clearExtensionRestorePrompt()
    fun clearShortcutRestorePrompt()
    fun cancelDifferentVault()
    fun cancelRestoreJoin()
    fun unlockWithPassphrase(passphrase: String, onDone: (Result<Unit>) -> Unit)
    fun unlockDifferentVault(passphrase: String, onDone: (Result<Unit>) -> Unit)
    fun confirmMergeDifferentVault(onDone: (Result<Unit>) -> Unit)
    fun removeDevice(deviceId: String, onDone: (Result<Unit>) -> Unit)
    fun disconnectBackend(kind: SyncBackendKind, deleteRemote: Boolean, onDone: (Result<Unit>) -> Unit)
    fun changePassphrase(oldPassphrase: String, newPassphrase: String, onDone: (Result<Unit>) -> Unit)
    fun turnOff(deleteRemote: Boolean, onDone: (Result<Unit>) -> Unit)
    fun backupNow(onDone: ((Result<List<AvailableBackupItem>>) -> Unit)? = null) {}
    fun backupBackendNow(kind: SyncBackendKind, onDone: ((Result<List<AvailableBackupItem>>) -> Unit)? = null) {}
    fun refreshAvailableBackups() {}
    fun setBackupSchedule(schedule: BackupSchedule) {}
    fun setKeepLastN(count: Int) {}
    fun validateBackupForPreview(item: AvailableBackupItem, onDone: (Result<ValidatedBackupPreview>) -> Unit) {}
    fun confirmApplyValidatedRestore(
        mode: RestoreMode,
        linkDestinationIfUnconfigured: Boolean = false,
        onDone: (Result<RestoreSummary>) -> Unit,
    ) {}
    fun cancelValidatedRestore() {}
}

data class SyncPendingFolderState(
    val uriString: String? = null,
    val inspect: SyncFolderInspectResult? = null,
)

/**
 * Owns sync UI state and pending folder-inspection state without holding Activity, Context,
 * or Android `Uri` instances. SAF folder picking remains in `:app`.
 */
class SyncViewModel(
    private val syncPort: SyncManagerPort,
) : ViewModel() {

    val uiState: StateFlow<SyncUiState> = syncPort.uiState

    private val _pendingFolder = MutableStateFlow(SyncPendingFolderState())
    val pendingFolder: StateFlow<SyncPendingFolderState> = _pendingFolder.asStateFlow()

    fun onFolderSelected(uriString: String) {
        _pendingFolder.update { it.copy(uriString = uriString, inspect = null) }
    }

    fun onFolderInspected(result: SyncFolderInspectResult?) {
        _pendingFolder.update { it.copy(inspect = result) }
    }

    fun clearPendingFolder() {
        _pendingFolder.value = SyncPendingFolderState()
    }

    fun syncNow() = syncPort.syncNow()

    fun setBackendKind(kind: SyncBackendKind) {
        clearPendingFolder()
        syncPort.setBackendKind(kind)
    }

    fun setToggle(key: String, enabled: Boolean) = syncPort.setToggle(key, enabled)

    fun setDeviceName(name: String) = syncPort.setDeviceName(name)

    fun sendTabToDevice(deviceId: String, url: String, title: String) =
        syncPort.sendTabToDevice(deviceId, url, title)

    fun consumeIncomingTab(id: String): SyncSentTab? = syncPort.consumeIncomingTab(id)

    fun dismissIncomingTab(id: String) = syncPort.dismissIncomingTab(id)

    fun clearRestoreSummary() = syncPort.clearRestoreSummary()

    fun clearNoticeMessage() = syncPort.clearNoticeMessage()

    fun clearExtensionRestorePrompt() = syncPort.clearExtensionRestorePrompt()

    fun clearShortcutRestorePrompt() = syncPort.clearShortcutRestorePrompt()

    fun cancelDifferentVault() {
        clearPendingFolder()
        syncPort.cancelDifferentVault()
    }

    fun cancelRestoreJoin() {
        clearPendingFolder()
        syncPort.cancelRestoreJoin()
    }

    fun unlockWithPassphrase(passphrase: String, onDone: (Result<Unit>) -> Unit) =
        syncPort.unlockWithPassphrase(passphrase, onDone)

    fun unlockDifferentVault(passphrase: String, onDone: (Result<Unit>) -> Unit) =
        syncPort.unlockDifferentVault(passphrase, onDone)

    fun confirmMergeDifferentVault(onDone: (Result<Unit>) -> Unit) =
        syncPort.confirmMergeDifferentVault(onDone)

    fun removeDevice(deviceId: String, onDone: (Result<Unit>) -> Unit) =
        syncPort.removeDevice(deviceId, onDone)

    fun disconnectBackend(kind: SyncBackendKind, deleteRemote: Boolean, onDone: (Result<Unit>) -> Unit) {
        syncPort.disconnectBackend(kind, deleteRemote) { res ->
            if (kind == SyncBackendKind.FOLDER) {
                clearPendingFolder()
            }
            onDone(res)
        }
    }

    fun changePassphrase(oldPassphrase: String, newPassphrase: String, onDone: (Result<Unit>) -> Unit) =
        syncPort.changePassphrase(oldPassphrase, newPassphrase, onDone)

    fun turnOff(deleteRemote: Boolean, onDone: (Result<Unit>) -> Unit) {
        syncPort.turnOff(deleteRemote) { res ->
            clearPendingFolder()
            onDone(res)
        }
    }

    fun backupNow(onDone: ((Result<List<AvailableBackupItem>>) -> Unit)? = null) =
        syncPort.backupNow(onDone)

    fun backupBackendNow(kind: SyncBackendKind, onDone: ((Result<List<AvailableBackupItem>>) -> Unit)? = null) =
        syncPort.backupBackendNow(kind, onDone)

    fun refreshAvailableBackups() = syncPort.refreshAvailableBackups()

    fun setBackupSchedule(schedule: BackupSchedule) = syncPort.setBackupSchedule(schedule)

    fun setKeepLastN(count: Int) = syncPort.setKeepLastN(count)

    fun validateBackupForPreview(item: AvailableBackupItem, onDone: (Result<ValidatedBackupPreview>) -> Unit) =
        syncPort.validateBackupForPreview(item, onDone)

    fun confirmApplyValidatedRestore(
        mode: RestoreMode,
        linkDestinationIfUnconfigured: Boolean = false,
        onDone: (Result<RestoreSummary>) -> Unit,
    ) = syncPort.confirmApplyValidatedRestore(mode, linkDestinationIfUnconfigured, onDone)

    fun cancelValidatedRestore() = syncPort.cancelValidatedRestore()
}
