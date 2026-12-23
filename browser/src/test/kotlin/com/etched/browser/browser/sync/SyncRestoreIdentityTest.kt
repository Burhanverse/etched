// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncRestoreIdentityTest {

    @Test
    fun deviceIdHmacIsDeterministicPerVaultAndHidesRawId() {
        val (_, key1) = SyncCrypto.createVaultMeta("Pass-One-99!".toCharArray(), "vault-1", 1000L, iterations = 100_000)
        val (_, key2) = SyncCrypto.createVaultMeta("Pass-Two-99!".toCharArray(), "vault-2", 1000L, iterations = 100_000)
        val raw = "a1b2c3d4e5f60718"
        val h1a = SyncCrypto.computeDeviceIdHmac(key1, "vault-1", raw)
        val h1b = SyncCrypto.computeDeviceIdHmac(key1, "vault-1", raw)
        val h2 = SyncCrypto.computeDeviceIdHmac(key2, "vault-2", raw)
        val hOther = SyncCrypto.computeDeviceIdHmac(key1, "vault-1", "deadbeefcafebabe")

        assertEquals(64, h1a.length)
        assertEquals(h1a, h1b)
        assertNotEquals(h1a, h2)
        assertNotEquals(h1a, hOther)
        assertFalse(h1a.contains(raw))
    }

    @Test
    fun manifestRoundTripsNewFieldsAndDecodesLegacyManifests() {
        val manifest = DeviceManifest(
            schemaVersion = 1,
            vaultId = "v1",
            deviceId = "dev1",
            deviceName = "Pixel Test",
            seq = 7L,
            updatedAtMs = 5_000L,
            files = listOf(ManifestCollectionEntry("bookmarks.7.esync", "bookmarks", 100L, "a".repeat(64))),
            deviceIdHash = "b".repeat(64),
            installId = "inst-123",
            syncToggles = SyncToggles(bookmarks = true, shortcuts = true, settings = true, history = true, openTabs = true, autoSync = false),
            lastTabs = listOf(
                SyncOpenTab("https://example.com/a", "A", 4000L),
                SyncOpenTab("javascript:alert(1)", "Bad", 4000L),
            ),
            extensions = listOf(
                SyncExtensionEntry("uBlock0@raymondhill.net", "uBlock Origin", "https://addons.mozilla.org/en-US/firefox/addon/ublock-origin/"),
                SyncExtensionEntry("bad@evil", "Evil", "https://evil.example/addon/bad/"),
            ),
        )
        val encoded = SyncSerializer.encodeManifest(manifest)
        val decoded = SyncSerializer.decodeManifest(encoded)
        assertNotNull(decoded)
        assertEquals("b".repeat(64), decoded!!.deviceIdHash)
        assertEquals("inst-123", decoded.installId)
        assertEquals(true, decoded.syncToggles?.history)
        assertEquals(true, decoded.syncToggles?.openTabs)
        assertEquals(false, decoded.syncToggles?.autoSync)
        assertEquals(1, decoded.lastTabs.size)
        assertEquals("https://example.com/a", decoded.lastTabs[0].url)
        assertEquals(1, decoded.extensions.size)
        assertEquals("uBlock0@raymondhill.net", decoded.extensions[0].id)

        // Legacy manifest without any new optional fields still decodes cleanly.
        val legacyJson = """{"schemaVersion":1,"vaultId":"v1","deviceId":"dev0","deviceName":"Old","seq":1,"updatedAtMs":100,"files":[]}"""
        val legacy = SyncSerializer.decodeManifest(legacyJson.toByteArray(Charsets.UTF_8))
        assertNotNull(legacy)
        assertNull(legacy!!.deviceIdHash)
        assertNull(legacy.installId)
        assertNull(legacy.syncToggles)
        assertTrue(legacy.lastTabs.isEmpty())
        assertTrue(legacy.extensions.isEmpty())
    }

    @Test
    fun amoPolicyAcceptsOnlyValidHttpsAmoListingUrls() {
        assertTrue(SyncAmoPolicy.isAllowedAmoListingUrl("https://addons.mozilla.org/en-US/firefox/addon/ublock-origin/"))
        assertTrue(SyncAmoPolicy.isAllowedAmoListingUrl("https://addons.mozilla.org/firefox/addon/darkreader/"))
        assertEquals(
            "https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi",
            SyncAmoPolicy.deriveAmoInstallUrl("https://addons.mozilla.org/en-US/firefox/addon/ublock-origin/"),
        )
        assertFalse(SyncAmoPolicy.isAllowedAmoListingUrl("http://addons.mozilla.org/firefox/addon/ublock-origin/"))
        assertFalse(SyncAmoPolicy.isAllowedAmoListingUrl("https://addons.mozilla.org.evil.com/firefox/addon/ublock-origin/"))
        assertFalse(SyncAmoPolicy.isAllowedAmoListingUrl("https://addons.mozilla.org/firefox/addon/u?x=1"))
        assertFalse(SyncAmoPolicy.isAllowedAmoListingUrl("https://example.com/test.xpi"))
        assertNull(SyncAmoPolicy.deriveAmoInstallUrl("https://example.com/test.xpi"))
    }
}
