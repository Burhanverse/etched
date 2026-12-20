// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui

import com.etched.browser.coreui.theme.BackdropSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.isActive
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class BackdropSourceDestroyTest {

    @Test
    fun `BackdropSource destroy cancels scope and clears callbacks`() {
        val source = BackdropSource(capture = { _, _ -> null })
        source.onPillResult = { }
        source.onFullResult = { }
        source.onFullAverage = { }
        source.destroy()

        val scopeField = BackdropSource::class.java.getDeclaredField("scope").apply { isAccessible = true }
        val scope = scopeField.get(source) as CoroutineScope
        assertFalse(scope.isActive)
        assertNull(source.onPillResult)
        assertNull(source.onFullResult)
        assertNull(source.onFullAverage)
    }
}
