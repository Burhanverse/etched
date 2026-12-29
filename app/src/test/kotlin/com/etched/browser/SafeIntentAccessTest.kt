// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SafeIntentAccessTest {

    @Test
    fun `safeRead returns null when reading malformed intent throws`() {
        val result = SafeIntentAccess.safeRead<String> {
            throw RuntimeException("bad parcelable")
        }
        assertNull(result)
    }

    @Test
    fun `null intent returns safe defaults`() {
        assertNull(SafeIntentAccess.action(null))
        assertNull(SafeIntentAccess.dataString(null))
        assertFalse(SafeIntentAccess.hasExtra(null, "k"))
        assertNull(SafeIntentAccess.getStringExtra(null, "k"))
        assertEquals(true, SafeIntentAccess.getBooleanExtra(null, "k", true))
    }
}
