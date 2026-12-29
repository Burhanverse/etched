// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GeckoExtensionsPopupContextTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir.parentFile != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile
        }
        return dir
    }

    @Test
    fun `default profile popup uses non-private null contextId`() {
        val spec = GeckoExtensionsManager.resolvePopupSessionSpec(
            isPrivate = false,
            sessionContextId = null,
            activeContextIdProvider = { null },
        )
        assertFalse(spec.usePrivateMode)
        assertNull(spec.contextId)
    }

    @Test
    fun `secondary profile popup prefers triggering session contextId`() {
        val spec = GeckoExtensionsManager.resolvePopupSessionSpec(
            isPrivate = false,
            sessionContextId = "prof_work_1",
            activeContextIdProvider = { "prof_other" },
        )
        assertFalse(spec.usePrivateMode)
        assertEquals("prof_work_1", spec.contextId)
    }

    @Test
    fun `secondary profile popup falls back to activeContextIdProvider when session contextId is null`() {
        val spec = GeckoExtensionsManager.resolvePopupSessionSpec(
            isPrivate = false,
            sessionContextId = "  ",
            activeContextIdProvider = { "prof_work_2" },
        )
        assertFalse(spec.usePrivateMode)
        assertEquals("prof_work_2", spec.contextId)
    }

    @Test
    fun `private tab popup forces private mode and strips contextId`() {
        val spec = GeckoExtensionsManager.resolvePopupSessionSpec(
            isPrivate = true,
            sessionContextId = "prof_work_1",
            activeContextIdProvider = { "prof_work_2" },
        )
        assertTrue(spec.usePrivateMode)
        assertNull(spec.contextId)
    }

    @Test
    fun `GeckoExtensionsManager never creates bare GeckoSession without settings`() {
        val src = File(
            repoRoot(),
            "engine-gecko/src/main/kotlin/com/etched/browser/enginegecko/GeckoExtensionsManager.kt",
        ).readText()
        assertFalse(
            "All extension GeckoSession instances must use GeckoSessionSettings",
            src.contains("GeckoSession()"),
        )
    }
}
