// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import androidx.lifecycle.ViewModel
import com.etched.browser.browser.download.DuplicatePrompt
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadStatus
import com.etched.browser.engineapi.ExternalDownloadRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class PendingApkOpen(
    val item: DownloadItem,
    val contentUri: String,
)

data class DownloadsUiState(
    val downloads: List<DownloadItem> = emptyList(),
    val pendingConfirm: ExternalDownloadRequest? = null,
    val duplicatePrompt: DuplicatePrompt? = null,
    val pendingApkOpen: PendingApkOpen? = null,
    val openDownloadsNonce: Int = 0,
) {
    val hasActivePrompt: Boolean
        get() = pendingConfirm != null || duplicatePrompt != null || pendingApkOpen != null
}

/**
 * Owns downloads UI state (merged manager + legacy rows, confirm/duplicate/APK prompts, and
 * drawer-open nonce). Android `Uri` parsing, `Intent` launching, and notifications stay in `:app`.
 */
class DownloadsViewModel : ViewModel() {
    private var legacyItems: List<DownloadItem> = emptyList()
    private var managerItems: List<DownloadItem> = emptyList()

    private val _state = MutableStateFlow(DownloadsUiState())
    val state: StateFlow<DownloadsUiState> = _state.asStateFlow()

    fun onLegacyDownloadsLoaded(items: List<DownloadItem>) {
        legacyItems = items
        publishMerged()
    }

    fun onManagerDownloadsUpdated(items: List<DownloadItem>) {
        managerItems = items
        publishMerged()
    }

    private fun publishMerged() {
        val merged = managerItems + legacyItems.filter { legacy ->
            managerItems.none { it.url == legacy.url && it.filename == legacy.filename }
        }
        _state.update { it.copy(downloads = merged) }
    }

    fun onPendingConfirmChanged(request: ExternalDownloadRequest?) {
        _state.update { it.copy(pendingConfirm = request) }
    }

    fun onDuplicatePromptChanged(prompt: DuplicatePrompt?) {
        _state.update { it.copy(duplicatePrompt = prompt) }
    }

    fun requestOpenDownloads() {
        _state.update { it.copy(openDownloadsNonce = it.openDownloadsNonce + 1) }
    }

    fun requestApkOpen(item: DownloadItem, contentUri: String) {
        _state.update { it.copy(pendingApkOpen = PendingApkOpen(item = item, contentUri = contentUri)) }
    }

    fun dismissApkOpen() {
        _state.update { it.copy(pendingApkOpen = null) }
    }

    fun findExistingForDuplicate(prompt: DuplicatePrompt?): DownloadItem? {
        if (prompt == null) return null
        val list = _state.value.downloads
        prompt.existingUri?.let { uriStr ->
            list.firstOrNull { it.contentUri == uriStr }?.let { return it }
        }
        return list.firstOrNull {
            it.status == DownloadStatus.COMPLETE &&
                it.filename.equals(prompt.existingName, ignoreCase = true)
        }
    }
}
