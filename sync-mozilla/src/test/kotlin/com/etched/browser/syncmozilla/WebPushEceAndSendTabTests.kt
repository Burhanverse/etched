// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.SecureRandom

private class MemorySendTabStateStore : SendTabStateStore {
    var data: String? = null
    override fun load(): String? = data
    override fun save(json: String) { data = json }
    override fun clear() { data = null }
}

class WebPushEceAndSendTabTests {
    @Test
    fun webPushEceRoundTripsAndRejectsTampering() {
        val (priv, pub) = WebPushEce.generateKeyPair()
        val authSecret = ByteArray(16) { (it + 1).toByte() }
        val plain = "hello send tab".toByteArray(Charsets.UTF_8)
        val encrypted = WebPushEce.encrypt(plain, pub, authSecret)
        val decrypted = WebPushEce.decrypt(encrypted, priv, pub, authSecret)
        assertArrayEquals(plain, decrypted)

        val tampered = encrypted.copyOf()
        tampered[tampered.size - 1] = (tampered[tampered.size - 1].toInt() xor 0xFF).toByte()
        try {
            WebPushEce.decrypt(tampered, priv, pub, authSecret)
            fail("expected WebPushEce.Failure")
        } catch (_: WebPushEce.Failure) {
        }
    }

    @Test
    fun sendTabProtocolDropsPrivateAndNonHttpAndDedupesByIndex() {
        val kB = ByteArray(32) { 0x42 }
        val (_, pub) = WebPushEce.generateKeyPair()
        val auth = ByteArray(16) { 0x11 }
        val blob = SendTabProtocol.buildKeysBlob(pub, auth, kB)
        val opened = SendTabProtocol.parseKeysBlob(blob, kB)
        assertArrayEquals(pub, opened.publicKey)
        assertArrayEquals(auth, opened.authSecret)

        assertNull(SendTabProtocol.parsePayload("""{"entries":[{"url":"javascript:alert(1)","title":"Bad"}]}""".toByteArray()))
        val parsed = SendTabProtocol.parsePayload(
            """{"entries":[{"url":"https://first.example","title":"F"},{"url":"https://second.example","title":"S"}],"current":0}""".toByteArray(),
        )
        assertEquals("https://first.example", parsed?.url)
        assertFalse(parsed!!.isPrivate)

        val msgs = listOf(
            CommandMessage(1L, SendTabProtocol.COMMAND, base64url("old".toByteArray()), "d1"),
            CommandMessage(2L, SendTabProtocol.COMMAND, base64url("priv".toByteArray()), "d1"),
            CommandMessage(3L, SendTabProtocol.COMMAND, base64url("ok".toByteArray()), "d1"),
        )
        val out = SendTabProtocol.mergeMessages(
            lastIndex = 1L,
            messages = msgs,
            decrypt = { bytes ->
                when (String(bytes, Charsets.UTF_8)) {
                    "priv" -> """{"entries":[{"url":"https://secret.example","private":true}]}""".toByteArray()
                    "ok" -> """{"entries":[{"url":"https://ok.example","title":"OK"}]}""".toByteArray()
                    else -> null
                }
            },
            senderName = { "Desktop" },
        )
        assertEquals(3L, out.lastIndex)
        assertEquals(1, out.tabs.size)
        assertEquals("https://ok.example", out.tabs[0].url)
        assertEquals("Desktop", out.tabs[0].fromDeviceName)
    }

    @Test
    fun sendTabServiceRegistersSendsPollsAndDrainsPerSession() = runBlocking {
        val kB = ByteArray(32) { 0x24 }
        val kBHex = FxACrypto.hex(kB)
        val tokenA = "aa".repeat(32)
        val (peerPriv, peerPub) = WebPushEce.generateKeyPair()
        val peerAuth = ByteArray(16) { 0x33 }
        val peerBlob = SendTabProtocol.buildKeysBlob(peerPub, peerAuth, kB)

        val fakeStore = MemorySendTabStateStore()
        val fakeHttp = FakeHttpTransport()
        var currentAcc: SendTabAccount? = SendTabAccount(tokenA, kBHex)
        val service = SendTabService(
            store = fakeStore,
            account = { currentAcc },
            liveAccount = { currentAcc },
            transport = fakeHttp,
            random = SecureRandom(),
        )

        fakeHttp.enqueue(
            SyncHttpResponse(200, emptyMap(), """{"id":"dev-self"}""".toByteArray()),
            SyncHttpResponse(
                200,
                emptyMap(),
                JSONArray().put(
                    JSONObject()
                        .put("id", "dev-peer")
                        .put("name", "Desktop")
                        .put("type", "desktop")
                        .put("isCurrentDevice", false)
                        .put("availableCommands", JSONObject().put(SendTabProtocol.COMMAND, peerBlob)),
                ).toString().toByteArray(),
            ),
        )
        val devices = service.devices()
        assertEquals(1, devices.size)
        assertEquals("dev-peer", devices[0].id)

        val sentBody = JSONObject(String(fakeHttp.requests[0].body!!, Charsets.UTF_8))
        assertEquals("Etched on Android", sentBody.getString("name"))

        fakeHttp.enqueue(SyncHttpResponse(200, emptyMap(), "{}".toByteArray()))
        service.send("https://share.example", "Shared", devices[0])
        val invokePayload = JSONObject(String(fakeHttp.requests[2].body!!, Charsets.UTF_8))
        val cipherB64 = invokePayload.getJSONObject("payload").getString("encrypted")
        val decryptedSent = WebPushEce.decrypt(base64urlOrNull(cipherB64)!!, peerPriv, peerPub, peerAuth)
        assertTrue(String(decryptedSent, Charsets.UTF_8).contains("https://share.example"))

        val sessionHash = service.currentSessionHash()!!
        val savedState = SendTabState.fromJSON(fakeStore.data!!)!!
        val incomingCipher = WebPushEce.encrypt(
            SendTabProtocol.buildPayload("https://from-desktop.example", "Desk", "f1", "s1"),
            savedState.publicKey!!,
            savedState.authSecret!!,
        )
        fakeHttp.enqueue(
            SyncHttpResponse(
                200,
                emptyMap(),
                JSONObject()
                    .put(
                        "messages",
                        JSONArray().put(
                            JSONObject().put("index", 1L).put(
                                "data",
                                JSONObject()
                                    .put("command", SendTabProtocol.COMMAND)
                                    .put("sender", "dev-peer")
                                    .put("payload", JSONObject().put("encrypted", base64url(incomingCipher))),
                            ),
                        ),
                    )
                    .put("last", true)
                    .toString()
                    .toByteArray(),
            ),
            SyncHttpResponse(
                200,
                emptyMap(),
                JSONArray().put(JSONObject().put("id", "dev-peer").put("name", "Desktop")).toString().toByteArray(),
            ),
        )
        service.receive()
        assertTrue(service.drainInbox("other-session").isEmpty())
        val drained = service.drainInbox(sessionHash)
        assertEquals(1, drained.size)
        assertEquals("https://from-desktop.example", drained[0].url)
        assertTrue(service.drainInbox(sessionHash).isEmpty())

        service.reset(sessionHash)
        assertNull(fakeStore.data)
    }
}
