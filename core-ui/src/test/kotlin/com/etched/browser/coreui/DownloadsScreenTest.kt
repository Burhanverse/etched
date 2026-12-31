// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import androidx.compose.runtime.mutableStateOf
import com.etched.browser.coreui.screens.SettingsDestination
import com.etched.browser.coreui.screens.filterAndSortDownloads
import com.etched.browser.coreui.screens.hasFinishedDownloads
import com.etched.browser.coreui.screens.shouldShowDownloadProgress
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadsScreenTest {
    private val downloads = listOf(
        DownloadItem(id = "a", url = "https://alpha.example/z.png", filename = "report.pdf", host = "alpha.example", totalBytes = 10L, createdAt = 1L),
        DownloadItem(id = "b", url = "https://beta.example/a.png", filename = "archive.zip", host = "beta.example", totalBytes = 50L, createdAt = 2L),
        DownloadItem(id = "c", url = "https://gamma.example/u.png", filename = "notes.txt", host = "gamma.example", totalBytes = -1L, createdAt = 3L),
    )

    @Test
    fun alwaysSortsNewestFirstAndFiltersByFilenameOrHost() {
        assertEquals(listOf("c", "b", "a"), filterAndSortDownloads(downloads, "").map { it.id })
        assertEquals(listOf("c", "b", "a"), filterAndSortDownloads(downloads, "   ").map { it.id })
        assertEquals(listOf("b"), filterAndSortDownloads(downloads, "ZIP").map { it.id })
        assertEquals(listOf("a"), filterAndSortDownloads(downloads, "alpha.example").map { it.id })
        assertTrue(filterAndSortDownloads(downloads, "missing").isEmpty())
    }

    @Test
    fun showsProgressBarOnlyWhileUnfinished() {
        val base = DownloadItem(
            id = "x",
            url = "https://example.org/file.bin",
            filename = "file.bin",
            bytesDownloaded = 50L,
            totalBytes = 100L,
        )
        assertTrue(shouldShowDownloadProgress(base.copy(status = DownloadStatus.DOWNLOADING)))
        assertTrue(shouldShowDownloadProgress(base.copy(status = DownloadStatus.PAUSED)))
        assertTrue(shouldShowDownloadProgress(base.copy(status = DownloadStatus.FINALIZING, totalBytes = -1L)))
        assertTrue(shouldShowDownloadProgress(base.copy(status = DownloadStatus.QUEUED)))
        assertFalse(shouldShowDownloadProgress(base.copy(status = DownloadStatus.DOWNLOADING, totalBytes = -1L)))
        assertFalse(shouldShowDownloadProgress(base.copy(status = DownloadStatus.COMPLETE)))
        assertFalse(shouldShowDownloadProgress(base.copy(status = DownloadStatus.FAILED)))
        assertFalse(shouldShowDownloadProgress(base.copy(status = DownloadStatus.CANCELLED)))
    }

    @Test
    fun detectsFinishedItemsMatchingClearAction() {
        assertFalse(hasFinishedDownloads(listOf(downloads[0].copy(status = DownloadStatus.DOWNLOADING))))
        assertFalse(hasFinishedDownloads(listOf(downloads[0].copy(status = DownloadStatus.PAUSED))))
        assertFalse(hasFinishedDownloads(listOf(downloads[0].copy(status = DownloadStatus.CANCELLED))))
        assertTrue(hasFinishedDownloads(listOf(downloads[0].copy(status = DownloadStatus.COMPLETE))))
        assertTrue(hasFinishedDownloads(listOf(downloads[0].copy(status = DownloadStatus.FAILED))))
    }

    @Test
    fun downloadSettingsBackReturnsToDownloadsAndClearsReturnTarget() {
        val ui = ShellUiState(
            overlayState = mutableStateOf(EtchedOverlay.DOWNLOADS),
            settingsPageOverrideState = mutableStateOf(SettingsDestination.MAIN),
        )
        ui.openSettingsPage(SettingsDestination.DOWNLOADS, returnTo = EtchedOverlay.DOWNLOADS)
        assertEquals(EtchedOverlay.SETTINGS, ui.overlay)
        assertEquals(SettingsDestination.DOWNLOADS, ui.settingsPageOverride)
        ui.closeSettingsOverlay()
        assertEquals(EtchedOverlay.DOWNLOADS, ui.overlay)
        assertEquals(SettingsDestination.MAIN, ui.settingsPageOverride)
        assertEquals(null, ui.settingsReturnOverlay)

        // Subsequent normal Settings open closes to NONE
        ui.openSettingsPage(SettingsDestination.MAIN)
        ui.closeSettingsOverlay()
        assertEquals(EtchedOverlay.NONE, ui.overlay)
    }
}
