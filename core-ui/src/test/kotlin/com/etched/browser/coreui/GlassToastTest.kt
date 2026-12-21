// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.overlays.DownloadToastCoalescer
import com.etched.browser.coreui.overlays.GlassToastController
import com.etched.browser.coreui.overlays.GlassToastKind
import com.etched.browser.coreui.overlays.GlassToastMessage
import com.etched.browser.engineapi.DownloadItem
import com.etched.browser.engineapi.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassToastTest {

    @Test
    fun `single slot replaces previous toast and dedupes identical text within 2s`() {
        var now = 1_000L
        val controller = GlassToastController(clockMs = { now })

        val first = controller.show("Shortcut added", actionLabel = "Undo", onAction = {})
        assertNotNull(first)
        assertEquals(GlassToastMessage.ACTION_DURATION_MS, first!!.durationMs)

        // Identical text within 2s is dropped while active
        now += 1_000L
        assertNull(controller.show("Shortcut added", actionLabel = "Undo", onAction = {}))

        // Different text replaces single slot
        val second = controller.show("Import failed", isError = true)
        assertNotNull(second)
        assertEquals("Import failed", controller.current?.message)
        assertEquals(GlassToastMessage.BASE_DURATION_MS, second!!.durationMs)

        // Same text after 2s window is allowed again
        now += 2_500L
        assertNotNull(controller.show("Import failed", isError = true))
    }

    @Test
    fun `background drops queued toasts and clears active toast`() {
        val controller = GlassToastController(clockMs = { 5_000L })
        controller.show("Shortcut removed", actionLabel = "Undo", onAction = {})
        assertNotNull(controller.current)

        controller.setForeground(false)
        assertNull(controller.current)
        assertNull(controller.show("Download complete", actionLabel = "Open", onAction = {}))

        controller.setForeground(true)
        assertNull(controller.current) // dropped, not queued
    }

    @Test
    fun `fullscreen video suppresses non-error toasts but allows errors`() {
        val controller = GlassToastController(clockMs = { 5_000L })
        controller.setFullscreenVideo(true)

        assertNull(controller.show("Shortcut added", actionLabel = "Undo", onAction = {}))
        val err = controller.show("Download failed", isError = true)
        assertNotNull(err)
        assertTrue(controller.current?.isError == true)
    }

    @Test
    fun `download coalescer masks private files and coalesces burst completions`() {
        var now = 10_000L
        val coalescer = DownloadToastCoalescer(clockMs = { now })

        val regular = DownloadItem(
            id = "1", url = "https://example.org/archive.zip",
            filename = "very-long-release-archive-name-2026.zip",
            status = DownloadStatus.DOWNLOADING, isPrivate = false,
        )
        val priv = regular.copy(id = "2", filename = "secret-doc.pdf", isPrivate = true)

        val startedReg = coalescer.onStarted(regular)
        assertTrue(startedReg.message.startsWith("Downloading "))
        assertEquals("View", startedReg.actionLabel)

        val startedPriv = coalescer.onStarted(priv)
        assertEquals("Download started", startedPriv.message)
        assertFalse(startedPriv.message.contains("secret"))

        val comp1 = coalescer.onCompleted(regular.copy(status = DownloadStatus.COMPLETE), activeCompletionToast = false)
        assertEquals("Download complete", comp1.message)
        assertEquals("Open", comp1.actionLabel)
        assertNotNull(comp1.openSingleItem)

        now += 900L
        val comp2 = coalescer.onCompleted(priv.copy(status = DownloadStatus.COMPLETE), activeCompletionToast = true)
        assertEquals("2 downloads complete", comp2.message)
        assertEquals("View", comp2.actionLabel)
        assertNull(comp2.openSingleItem)

        now += 3_000L
        val compAfterWindow = coalescer.onCompleted(regular.copy(status = DownloadStatus.COMPLETE), activeCompletionToast = false)
        assertEquals("Download complete", compAfterWindow.message)

        val failed = coalescer.onFailed(priv.copy(status = DownloadStatus.FAILED))
        assertEquals("Download failed", failed.message)
        assertEquals("Retry", failed.actionLabel)
        assertTrue(failed.isError)
        assertEquals("2", failed.retryItemId)
        assertEquals(GlassToastKind.DOWNLOAD_FAILED, failed.kind)
    }

    @Test
    fun `custom duration and dismiss callback are honored`() {
        val controller = GlassToastController(clockMs = { 5_000L })
        var dismissed = false
        val msg = controller.show(
            message = "Update available: 0.6.0",
            actionLabel = "Update",
            durationMs = 8_000L,
            onAction = {},
            onDismiss = { dismissed = true },
        )
        assertNotNull(msg)
        assertEquals(8_000L, msg!!.durationMs)
        controller.dismiss(msg.id)
        assertTrue(dismissed)
        assertNull(controller.current)
    }
}
