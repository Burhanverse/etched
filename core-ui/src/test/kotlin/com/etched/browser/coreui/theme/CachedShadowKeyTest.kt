// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CachedShadowKeyTest {

    @Test
    fun distinctParametersProduceDistinctKeys() {
        val base = CachedShadowKey(
            widthPx = 900,
            heightPx = 1200,
            cornerPx = 78,
            blurPx = 30,
            dyPx = 9,
            colorArgb = 0x4D000000,
        )
        assertEquals(base, base.copy())
        assertNotEquals(base, base.copy(widthPx = 901))
        assertNotEquals(base, base.copy(heightPx = 1100))
        assertNotEquals(base, base.copy(cornerPx = 66))
        assertNotEquals(base, base.copy(blurPx = 18))
        assertNotEquals(base, base.copy(dyPx = 6))
        assertNotEquals(base, base.copy(colorArgb = 0x21000000))
    }
}
