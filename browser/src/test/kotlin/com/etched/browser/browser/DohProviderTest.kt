// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser

import com.etched.browser.engineapi.DohProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DohProviderTest {
    @Test
    fun builtInPresetsHaveValidHttpsUrls() {
        DohProvider.entries
            .filter { it != DohProvider.CUSTOM }
            .forEach { preset ->
                assertTrue(
                    "${preset.name} URL must be valid https://",
                    DohProvider.isValidCustomUrl(preset.url),
                )
                assertEquals(preset.url, preset.resolveUri("https://ignored.example/dns-query"))
            }
    }

    @Test
    fun customUrlValidationRejectsNonHttpsOrBlankHost() {
        assertTrue(DohProvider.isValidCustomUrl("https://dns.example.org/dns-query"))
        assertFalse(DohProvider.isValidCustomUrl("http://dns.example.org/dns-query"))
        assertFalse(DohProvider.isValidCustomUrl("https://"))
        assertFalse(DohProvider.isValidCustomUrl("https://dns.example.org/with space"))
        assertEquals("https://custom.dns/dns-query", DohProvider.CUSTOM.resolveUri("  https://custom.dns/dns-query  "))
    }
}
