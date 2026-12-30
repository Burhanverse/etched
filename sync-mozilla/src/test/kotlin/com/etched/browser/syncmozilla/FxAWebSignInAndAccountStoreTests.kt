// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

private class InMemorySecretStore(var failWrites: Boolean = false) : AccountSecretStore {
    val map = linkedMapOf<String, String>()
    override fun read(key: String): String? = map[key]
    override fun write(key: String, value: String): Boolean {
        if (failWrites) return false
        map[key] = value
        return true
    }
    override fun remove(key: String) {
        map.remove(key)
    }
}

class FxAWebSignInAndAccountStoreTests {
    @Test
    fun authOriginAndSocialHostChecksAreStrict() {
        assertTrue(FxAWebSignInContract.isAuthOrigin("https://accounts.firefox.com/?service=sync"))
        assertTrue(FxAWebSignInContract.isAuthOrigin("https://accounts.firefox.com:443/signin"))
        assertFalse(FxAWebSignInContract.isAuthOrigin("http://accounts.firefox.com/"))
        assertFalse(FxAWebSignInContract.isAuthOrigin("https://accounts.firefox.com:8443/"))
        assertFalse(FxAWebSignInContract.isAuthOrigin("https://evil.accounts.firefox.com/"))
        assertFalse(FxAWebSignInContract.isAuthOrigin("https://accounts.firefox.com.evil.example/"))

        assertTrue(FxAWebSignInContract.isSocialAuthHost("accounts.google.com"))
        assertTrue(FxAWebSignInContract.isSocialAuthHost("sub.appleid.apple.com"))
        assertFalse(FxAWebSignInContract.isSocialAuthHost("accounts.firefox.com"))
        assertFalse(FxAWebSignInContract.isSocialAuthHost("notaccounts.google.com"))
    }

    @Test
    fun bridgeUsesWebMessagePortNotJavascriptInterfaceAndChecksNonce() {
        val js = FxAWebSignInContract.bridgeJS(FxAWebSignInContract.FIREFOX_DESKTOP_UA, "n-123")
        assertFalse(js.contains("AndroidBridge"))
        assertTrue(js.contains("window.addEventListener('message'"))
        assertTrue(js.contains("ev.ports"))

        val valid = JSONObject()
            .put("enonce", "n-123")
            .put("command", "etched:login")
            .put("email", "user@example.com")
            .put("uid", "u1")
            .put("sessionToken", "aa")
            .put("keyFetchToken", "bb")
            .put("unwrapBKey", "cc")
            .toString()
        assertNull(FxAWebSignInContract.parseBridgeMessage(valid, expectedNonce = "wrong"))
        val parsed = FxAWebSignInContract.parseBridgeMessage(valid, expectedNonce = "n-123")
        assertNotNull(parsed)
        assertEquals("user@example.com", parsed!!.email)
        assertEquals("u1", parsed.uid)

        val unverified = JSONObject().put("enonce", "n-123").put("command", "etched:unverified").toString()
        assertTrue(FxAWebSignInContract.isUnverifiedHint(unverified, "n-123"))
        assertFalse(FxAWebSignInContract.isUnverifiedHint(unverified, "other"))
        assertNull(FxAWebSignInContract.parseBridgeMessage(unverified, "n-123"))
    }

    @Test
    fun expiringCookieLinesExpireByNameOnly() {
        val lines = FxAWebSignInContract.expiringCookieLines("sid=secret1; __Host-x=secret2; sid=dup", listOf(".firefox.com"))
        assertTrue(lines.any { it == "sid=; Max-Age=0; Path=/; Secure" })
        assertTrue(lines.any { it == "sid=; Max-Age=0; Path=/; Secure; Domain=.firefox.com" })
        assertTrue(lines.any { it == "__Host-x=; Max-Age=0; Path=/; Secure" })
        assertFalse(lines.any { it.contains("secret") })
    }

    @Test
    fun accountStorePersistsWipesAndFailsClosedOnBrokenKeystore() {
        val backing = InMemorySecretStore()
        val store = MozillaAccountStore(backing)
        val snap = MozillaAccountSnapshot("user@example.com", "uid-1", "11".repeat(32), "22".repeat(32))
        store.save(snap)
        assertTrue(store.isSignedIn())
        assertEquals(snap, store.load())

        val genBefore = store.currentGeneration
        store.clear()
        assertFalse(store.isSignedIn())
        assertFalse(store.isCurrent(genBefore))
        assertTrue(backing.map.isEmpty())

        val broken = InMemorySecretStore(failWrites = true)
        val brokenStore = MozillaAccountStore(broken)
        try {
            brokenStore.save(snap)
            fail("expected StorageUnavailable")
        } catch (_: SyncError.StorageUnavailable) {
            assertTrue(broken.map.isEmpty())
        }
    }

    @Test
    fun onlyErrno110With401TriggersSessionExpired() = runBlocking {
        var expiredCalls = 0
        val backing = InMemorySecretStore()
        val kB = ByteArray(32) { 0x22 }
        val syncKeys = SyncCrypto.syncKeyBundle(kB)
        val keysArr = org.json.JSONArray()
            .put(java.util.Base64.getEncoder().encodeToString(ByteArray(32) { 7 }))
            .put(java.util.Base64.getEncoder().encodeToString(ByteArray(32) { 9 }))
        val keysPlain = JSONObject().put("default", keysArr).put("collections", JSONObject()).toString()
        val keysRecord = JSONObject()
            .put("id", "keys")
            .put("payload", SyncCrypto.encryptBSO(keysPlain.toByteArray(Charsets.UTF_8), syncKeys))
            .toString()

        val authFake = FakeHttpTransport().apply {
            enqueue(
                SyncHttpResponse(200, emptyMap(), """{"access_token":"tok"}""".toByteArray(Charsets.UTF_8)),
                SyncHttpResponse(
                    200,
                    emptyMap(),
                    JSONObject()
                        .put(FxAClient.OLD_SYNC_SCOPE, JSONObject().put("keyRotationTimestamp", 1L))
                        .toString()
                        .toByteArray(Charsets.UTF_8),
                ),
                SyncHttpResponse(
                    200,
                    emptyMap(),
                    JSONObject()
                        .put("uid", "uid-1")
                        .put("api_endpoint", "https://sync.example.com")
                        .put("id", "hid")
                        .put("key", "hkey")
                        .put("duration", 300)
                        .toString()
                        .toByteArray(Charsets.UTF_8),
                ),
            )
        }
        val syncFake = FakeHttpTransport().apply {
            enqueue(
                SyncHttpResponse(200, emptyMap(), keysRecord.toByteArray(Charsets.UTF_8)),
                SyncHttpResponse(200, emptyMap(), keysRecord.toByteArray(Charsets.UTF_8)),
            )
        }
        val store = MozillaAccountStore(
            secretStore = backing,
            authTransport = authFake,
            syncTransport = syncFake,
            onSessionExpired = { expiredCalls++ },
        )
        val snap = MozillaAccountSnapshot("user@example.com", "uid-1", "11".repeat(32), FxACrypto.hex(kB))
        store.save(snap)

        try {
            store.withClient<Unit> { throw SyncError.Auth("bad signature", sessionInvalid = false) }
        } catch (_: SyncError.Auth) {
        }
        assertEquals(0, expiredCalls)

        try {
            store.withClient<Unit> { throw SyncError.Auth("invalid token", sessionInvalid = true) }
        } catch (_: SyncError.Auth) {
        }
        assertEquals(1, expiredCalls)
    }
}
