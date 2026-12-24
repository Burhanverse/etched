// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import com.etched.browser.browser.download.DuplicatePrompt
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadStatus
import com.etched.browser.engineapi.ExternalDownloadRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadsViewModelTest {
    private fun item(id: String, url: String, name: String, status: DownloadStatus = DownloadStatus.COMPLETE, uri: String? = null) =
        DownloadItem(
            id = id,
            url = url,
            filename = name,
            totalBytes = 100L,
            bytesDownloaded = 100L,
            status = status,
            contentUri = uri,
        )

    @Test
    fun mergesLegacyAndManagerItemsWithoutDuplicates() {
        val vm = DownloadsViewModel()
        vm.onLegacyDownloadsLoaded(
            listOf(
                item("l1", "https://example.com/a.zip", "a.zip"),
                item("l2", "https://example.com/b.zip", "b.zip"),
            ),
        )
        assertEquals(listOf("l1", "l2"), vm.state.value.downloads.map { it.id })

        vm.onManagerDownloadsUpdated(
            listOf(
                item("m1", "https://example.com/a.zip", "a.zip"),
                item("m2", "https://example.com/c.zip", "c.zip"),
            ),
        )
        assertEquals(listOf("m1", "m2", "l2"), vm.state.value.downloads.map { it.id })
    }

    @Test
    fun tracksPromptsAndOpenNonceAndDuplicateLookup() {
        val vm = DownloadsViewModel()
        assertFalse(vm.state.value.hasActivePrompt)

        val completed = item("d1", "https://example.com/f.pdf", "f.pdf", uri = "content://downloads/1")
        vm.onManagerDownloadsUpdated(listOf(completed))

        val req = ExternalDownloadRequest("r1", "t1", "https://example.com/f.pdf", "f.pdf", totalBytes = 10L, isPrivate = false)
        vm.onPendingConfirmChanged(req)
        assertTrue(vm.state.value.hasActivePrompt)
        assertEquals(req, vm.state.value.pendingConfirm)

        val prompt = DuplicatePrompt(
            request = req,
            existingName = "f.pdf",
            existingUri = "content://downloads/1",
        )
        vm.onDuplicatePromptChanged(prompt)
        assertEquals(completed, vm.findExistingForDuplicate(prompt))

        vm.onPendingConfirmChanged(null)
        vm.onDuplicatePromptChanged(null)
        assertFalse(vm.state.value.hasActivePrompt)

        vm.requestApkOpen(completed, "content://downloads/1")
        assertTrue(vm.state.value.hasActivePrompt)
        assertEquals("content://downloads/1", vm.state.value.pendingApkOpen?.contentUri)
        vm.dismissApkOpen()
        assertNull(vm.state.value.pendingApkOpen)

        assertEquals(0, vm.state.value.openDownloadsNonce)
        vm.requestOpenDownloads()
        vm.requestOpenDownloads()
        assertEquals(2, vm.state.value.openDownloadsNonce)
    }
}
