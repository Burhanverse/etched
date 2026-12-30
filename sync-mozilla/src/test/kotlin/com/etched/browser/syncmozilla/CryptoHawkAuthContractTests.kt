// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.net.URL
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class CryptoHawkAuthContractTests {
    @Test
    fun everyGoldenFixtureLoadsWithContractVersion1() {
        assertEquals(50, ContractFixtureLoader.allFixtureNames.size)
        for (name in ContractFixtureLoader.allFixtureNames) {
            ContractFixtureLoader.json(name)
        }
    }

    @Test
    fun bsoEnvelopeVectorsMatch() {
        val valid = ContractFixtureLoader.json("crypto-bso-envelope-valid")
        val validInput = valid.getJSONObject("input")
        val validExpect = valid.getJSONObject("expect")
        val keys = SyncCrypto.KeyBundle(
            encryptionKey = FxACrypto.unhex(validInput.getString("encryptionKeyHex")),
            hmacKey = FxACrypto.unhex(validInput.getString("hmacKeyHex")),
        )
        val envelope = validInput.getJSONObject("envelope")
        val plaintext = SyncCrypto.decryptBSO(envelope.toString(), keys)
        assertEquals(validExpect.getString("plaintextUtf8"), String(plaintext, Charsets.UTF_8))
        assertEquals(
            envelope.getString("hmac"),
            FxACrypto.hex(
                FxACrypto.hmacSHA256(
                    keys.hmacKey,
                    envelope.getString("ciphertext").toByteArray(Charsets.UTF_8),
                ),
            ).lowercase(),
        )
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(keys.encryptionKey, "AES"),
            IvParameterSpec(Base64.getDecoder().decode(envelope.getString("IV"))),
        )
        assertEquals(
            validExpect.getString("recomputedCiphertext"),
            Base64.getEncoder().encodeToString(
                cipher.doFinal(validExpect.getString("plaintextUtf8").toByteArray(Charsets.UTF_8)),
            ),
        )

        val tampered = ContractFixtureLoader.json("crypto-bso-envelope-tampered-hmac")
        val tamperedExpect = tampered.getJSONObject("expect")
        try {
            SyncCrypto.decryptBSO(tampered.getJSONObject("input").getJSONObject("envelope").toString(), keys)
            fail("expected ${tamperedExpect.getString("error")}")
        } catch (e: SyncError.Crypto) {
            assertEquals(tamperedExpect.getString("error"), e.message)
        }
    }

    @Test
    fun bsoEnvelopeRejectsBadGeometryAndBase64() {
        val keys = SyncCrypto.KeyBundle(ByteArray(32) { 1 }, ByteArray(32) { 2 })
        fun envelope(ct: String, iv: String): String {
            val mac = FxACrypto.hex(FxACrypto.hmacSHA256(keys.hmacKey, ct.toByteArray(Charsets.UTF_8)))
            return """{"ciphertext":"$ct","IV":"$iv","hmac":"$mac"}"""
        }
        val validCt = Base64.getEncoder().encodeToString(ByteArray(16))
        val validIv = Base64.getEncoder().encodeToString(ByteArray(16))
        try {
            SyncCrypto.decryptBSO(envelope(validCt, Base64.getEncoder().encodeToString(ByteArray(8))), keys)
            fail("expected bso iv length")
        } catch (e: SyncError.Crypto) {
            assertEquals("bso iv length", e.message)
        }
        try {
            SyncCrypto.decryptBSO(envelope(Base64.getEncoder().encodeToString(ByteArray(15)), validIv), keys)
            fail("expected bso ciphertext length")
        } catch (e: SyncError.Crypto) {
            assertEquals("bso ciphertext length", e.message)
        }
        try {
            SyncCrypto.decryptBSO(envelope("!!!not-base64!!!", validIv), keys)
            fail("expected bso base64")
        } catch (e: SyncError.Crypto) {
            assertEquals("bso base64", e.message)
        }
    }

    @Test
    fun cryptoDerivationVectorsMatch() {
        val hkdf = ContractFixtureLoader.json("crypto-hkdf-rfc5869-case1")
        assertEquals(
            hkdf.getJSONObject("expect").getString("okmHex"),
            FxACrypto.hex(
                FxACrypto.hkdf(
                    secret = FxACrypto.unhex(hkdf.getJSONObject("input").getString("ikmHex")),
                    info = FxACrypto.unhex(hkdf.getJSONObject("input").getString("infoHex")),
                    length = hkdf.getJSONObject("input").getInt("length"),
                    salt = FxACrypto.unhex(hkdf.getJSONObject("input").getString("saltHex")),
                ),
            ),
        )

        val bundle = ContractFixtureLoader.json("crypto-sync-key-bundle-kb-zero")
        val bundleExpect = bundle.getJSONObject("expect")
        val syncBundle = SyncCrypto.syncKeyBundle(FxACrypto.unhex(bundle.getJSONObject("input").getString("kbHex")))
        assertEquals(bundleExpect.getString("encryptionKeyHex"), FxACrypto.hex(syncBundle.encryptionKey))
        assertEquals(bundleExpect.getString("hmacKeyHex"), FxACrypto.hex(syncBundle.hmacKey))

        val token = ContractFixtureLoader.json("crypto-token-material-session-token")
        val tokenExpect = token.getJSONObject("expect")
        val (idHex, authKey, bundleKey) = FxACrypto.tokenMaterial(
            FxACrypto.unhex(token.getJSONObject("input").getString("tokenHex")),
            token.getJSONObject("input").getString("type"),
        )
        assertEquals(tokenExpect.getString("idHex"), idHex)
        assertEquals(tokenExpect.getString("authKeyHex"), FxACrypto.hex(authKey))
        assertEquals(tokenExpect.getString("bundleKeyHex"), FxACrypto.hex(bundleKey))

        val state = ContractFixtureLoader.json("crypto-client-state-bytes-kb-zero").getJSONObject("expect")
        assertEquals(state.getString("stateHex"), FxACrypto.hex(FxACrypto.clientStateBytes(ByteArray(32))))

        val unbundle = ContractFixtureLoader.json("crypto-unbundle-account-keys")
        val unbundleInput = unbundle.getJSONObject("input")
        val plain = FxACrypto.unbundle(
            FxACrypto.unhex(unbundleInput.getString("bundleKeyHex")),
            unbundleInput.getString("namespace"),
            FxACrypto.unhex(unbundleInput.getString("payloadHex")),
        )
        assertEquals(unbundle.getJSONObject("expect").getString("plaintextUtf8"), String(plain, Charsets.UTF_8))
    }

    @Test
    fun hawkVectorsMatch() {
        val auth = ContractFixtureLoader.json("hawk-authorization-resource")
        val authInput = auth.getJSONObject("input")
        val authExpect = auth.getJSONObject("expect")
        val key = FxACrypto.unhex(authInput.getString("keyHex"))
        val lines = authExpect.getJSONArray("normalizedLines")
        val normalized = (0 until lines.length()).joinToString("\n") { lines.getString(it) }
        assertEquals(authExpect.getString("normalized"), normalized)
        assertEquals(authExpect.getString("macBase64"), HawkAuth.macFor(normalized, key))
        assertEquals(
            authExpect.getString("authorization"),
            HawkAuth.authorization(
                method = authInput.getString("method"),
                url = URL(authInput.getString("url")),
                id = authInput.getString("id"),
                key = key,
                payloadHash = if (authInput.isNull("payloadHash")) null else authInput.getString("payloadHash"),
                resource = authInput.getString("resource"),
                fixedTimestamp = authInput.getLong("fixedTimestamp"),
                fixedNonce = authInput.getString("fixedNonce"),
            ),
        )

        val hash = ContractFixtureLoader.json("hawk-payload-hash")
        assertEquals(
            hash.getJSONObject("expect").getString("hashBase64"),
            HawkAuth.payloadHash(
                hash.getJSONObject("input").getString("bodyUtf8").toByteArray(Charsets.UTF_8),
                hash.getJSONObject("input").getString("contentType"),
            ),
        )
    }

    @Test
    fun authErrnoFixtureMapsErrorKinds() {
        val client = FxAClient()
        val cases = ContractFixtureLoader.cases("auth-errno-103")
        for (i in 0 until cases.length()) {
            val fixtureCase = cases.getJSONObject(i)
            val input = fixtureCase.getJSONObject("input")
            val expect = fixtureCase.getJSONObject("expect")
            val body = input.getJSONObject("body").toString().toByteArray(Charsets.UTF_8)
            try {
                client.parseBodyOrThrow(
                    FxAClient.RawResponse(input.getInt("httpStatus"), body),
                    sessionContext = true,
                )
                fail("case ${fixtureCase.optString("id")}: expected an error")
            } catch (_: SyncError.TotpRequired) {
                assertEquals(fixtureCase.optString("id"), "totpRequired", expect.getString("errorKind"))
            } catch (e: SyncError.Auth) {
                assertEquals(fixtureCase.optString("id"), "auth", expect.getString("errorKind"))
                if (!expect.isNull("message")) {
                    assertEquals(fixtureCase.optString("id"), expect.getString("message"), e.message)
                }
                assertEquals(
                    fixtureCase.optString("id"),
                    expect.optBoolean("sessionInvalid", false),
                    e.isSessionInvalid,
                )
            }
        }
    }

    @Test
    fun bsoIdEncodingMatchesFixture() {
        val cases = ContractFixtureLoader.cases("bso-ids-percent-encoding")
        for (i in 0 until cases.length()) {
            val case = cases.getJSONObject(i)
            assertEquals(
                case.getJSONObject("expect").getString("encoded"),
                SyncClient.encodedBSOId(case.getJSONObject("input").getString("id")),
            )
        }
    }
}
