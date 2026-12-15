// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltInExtensionsTest {

    @Test
    fun registryEntriesHaveUniqueIdsAndValidMetadata() {
        val ids = BuiltInExtensions.ALL.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        assertEquals(BuiltInExtensions.ALL.size, BuiltInExtensions.ALL_IDS.size)

        BuiltInExtensions.ALL.forEach { spec ->
            assertTrue("Expected non-blank id", spec.id.isNotBlank())
            assertTrue("Expected non-blank displayName", spec.displayName.isNotBlank())
            assertTrue("Expected non-blank description", spec.description.isNotBlank())
            assertTrue("Expected non-blank version", spec.version.isNotBlank())
            assertTrue(
                "Expected assetUri under extensions/: ${spec.assetUri}",
                spec.assetUri.startsWith("resource://android/assets/extensions/") && spec.assetUri.endsWith("/"),
            )
        }
    }

    @Test
    fun filterUserExtensionsRemovesBuiltInsByRegistryIdOrFlagWithoutDuplicates() {
        val shield = ExtensionInfo(
            id = BuiltInExtensions.ETCHED_SHIELD.id,
            name = "Etched Shield",
            version = "1.2.0",
            enabled = true,
            isBuiltIn = false,
        )
        val media = ExtensionInfo(
            id = BuiltInExtensions.ETCHED_MEDIA.id,
            name = "Etched Media Bridge",
            version = "1.5.0",
            enabled = true,
            isBuiltIn = true,
        )
        val otherBuiltIn = ExtensionInfo(
            id = "other-builtin@mozilla.org",
            name = "Other BuiltIn",
            version = "1.0.0",
            enabled = true,
            isBuiltIn = true,
        )
        val ublock = ExtensionInfo(
            id = "uBlock0@raymondhill.net",
            name = "uBlock Origin",
            version = "1.60.0",
            enabled = true,
            isBuiltIn = false,
        )

        val userList = BuiltInExtensions.filterUserExtensions(listOf(shield, media, otherBuiltIn, ublock))
        assertEquals(1, userList.size)
        assertEquals("uBlock0@raymondhill.net", userList.single().id)
        assertFalse(BuiltInExtensions.isBuiltIn(ublock))
    }

    @Test
    fun activeBuiltInCountCountsOnlyEnabledErrorFreeBuiltIns() {
        val list = listOf(
            ExtensionInfo(
                id = BuiltInExtensions.ETCHED_SHIELD.id,
                name = "Etched Shield",
                version = "1.2.0",
                enabled = true,
                installError = null,
            ),
            ExtensionInfo(
                id = BuiltInExtensions.ETCHED_MEDIA.id,
                name = "Etched Media Bridge",
                version = "1.5.0",
                enabled = false,
                installError = null,
            ),
        )
        assertEquals(1, BuiltInExtensions.activeBuiltInCount(list))

        val errored = listOf(
            list[0].copy(installError = "Signature error"),
            list[1].copy(enabled = true),
        )
        assertEquals(1, BuiltInExtensions.activeBuiltInCount(errored))
    }
}
