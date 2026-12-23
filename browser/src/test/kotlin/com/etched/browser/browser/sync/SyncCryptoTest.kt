// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.sync

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncCryptoTest {

    @Test
    fun pbkdf2Uses600kIterationsAndRejectsWrongPassphraseBeforePeerReads() {
        assertEquals(600_000, SyncCrypto.PBKDF2_ITERATIONS)
        val pass = "correct-horse-battery-staple".toCharArray()
        val (meta, masterKey) = SyncCrypto.createVaultMeta(
            passphrase = pass,
            vaultId = "vault-600k",
            nowMs = 1_700_000_000_000L,
        )
        assertEquals(600_000, meta.iterations)
        val verified = SyncCrypto.verifyPassphrase(meta, "correct-horse-battery-staple".toCharArray())
        assertNotNull(verified)
        assertArrayEquals(masterKey, verified)

        val wrong = SyncCrypto.verifyPassphrase(meta, "wrong-passphrase".toCharArray())
        assertNull(wrong)
    }

    @Test
    fun hkdfSubkeysDifferPerCollectionAndVault() {
        val mk = ByteArray(32) { it.toByte() }
        val bmKey = SyncCrypto.deriveSubkey(mk, "v1", "bookmarks")
        val histKey = SyncCrypto.deriveSubkey(mk, "v1", "history-2026-12")
        val otherVault = SyncCrypto.deriveSubkey(mk, "v2", "bookmarks")
        assertFalse(bmKey.contentEquals(histKey))
        assertFalse(bmKey.contentEquals(otherVault))
    }

    @Test
    fun encryptDecryptEnforcesRandomIvAndFullAad() {
        val mk = ByteArray(32) { (it + 1).toByte() }
        val aad = SyncAad(
            format = SyncCrypto.FORMAT_MAGIC,
            vaultId = "vault-1",
            schemaVersion = 1,
            collection = "bookmarks",
            deviceId = "dev-a",
            seq = 7L,
        )
        val plain = """{"items":[1,2,3]}""".toByteArray(Charsets.UTF_8)
        val blob1 = SyncCrypto.encryptBlob(plain, mk, aad)
        val blob2 = SyncCrypto.encryptBlob(plain, mk, aad)
        assertFalse(blob1.contentEquals(blob2)) // random IV

        assertArrayEquals(plain, SyncCrypto.decryptBlob(blob1, mk, aad))

        // Mutating any AAD field must fail authentication.
        assertNull(SyncCrypto.decryptBlob(blob1, mk, aad.copy(format = "OTHER1")))
        assertNull(SyncCrypto.decryptBlob(blob1, mk, aad.copy(vaultId = "vault-2")))
        assertNull(SyncCrypto.decryptBlob(blob1, mk, aad.copy(schemaVersion = 2)))
        assertNull(SyncCrypto.decryptBlob(blob1, mk, aad.copy(collection = "settings")))
        assertNull(SyncCrypto.decryptBlob(blob1, mk, aad.copy(deviceId = "dev-b")))
        assertNull(SyncCrypto.decryptBlob(blob1, mk, aad.copy(seq = 8L)))

        // Tampering ciphertext fails authentication.
        val tampered = blob1.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 0x01).toByte() }
        assertNull(SyncCrypto.decryptBlob(tampered, mk, aad))
    }

    @Test(expected = SyncPayloadLimitException::class)
    fun gunzipCapStopsDecompressionBombs() {
        val mk = ByteArray(32) { 7 }
        val aad = SyncAad(vaultId = "v1", schemaVersion = 1, collection = "bookmarks", deviceId = "d1", seq = 1L)
        val large = ByteArray(128 * 1024) { 'A'.code.toByte() }
        val blob = SyncCrypto.encryptBlob(large, mk, aad)
        SyncCrypto.decryptBlob(blob, mk, aad, maxDecompressedBytes = 16 * 1024)
    }

    @Test
    fun passphraseStrengthAndKeyLostVaultRecovery() {
        assertFalse(SyncCrypto.evaluatePassphrase("short".toCharArray()).valid)
        assertEquals(PassphraseStrength.WEAK, SyncCrypto.evaluatePassphrase("abcdefgh".toCharArray()).strength)
        assertEquals(PassphraseStrength.STRONG, SyncCrypto.evaluatePassphrase("Correct-Horse-99!".toCharArray()).strength)

        // Simulate key lost after phone restore.
        var keyLost = false
        val vault = object : MasterKeyVault {
            private var stored: Pair<String, ByteArray>? = null
            override fun hasStoredKey(): Boolean = stored != null
            override fun saveMasterKey(vaultId: String, masterKey: ByteArray) {
                stored = vaultId to masterKey.copyOf()
            }
            override fun loadMasterKey(): LoadedMasterKey {
                val s = stored ?: return LoadedMasterKey(KeyVaultLoadResult.NOT_CONFIGURED)
                if (keyLost) {
                    stored = null
                    return LoadedMasterKey(KeyVaultLoadResult.KEY_LOST_REENTER_PASSPHRASE, vaultId = s.first)
                }
                return LoadedMasterKey(KeyVaultLoadResult.OK, vaultId = s.first, masterKey = s.second)
            }
            override fun clear() { stored = null }
        }
        vault.saveMasterKey("v1", ByteArray(32) { 9 })
        assertEquals(KeyVaultLoadResult.OK, vault.loadMasterKey().status)
        keyLost = true
        assertEquals(KeyVaultLoadResult.KEY_LOST_REENTER_PASSPHRASE, vault.loadMasterKey().status)
        assertFalse(vault.hasStoredKey())
    }

    @Test
    fun verifyMasterKeyChecksWithoutKdfCost() {
        val (meta, mk) = SyncCrypto.createVaultMeta("correct-horse-99".toCharArray(), "vault-check", 1000L, iterations = 100_000)
        assertTrue(SyncCrypto.verifyMasterKey(meta, mk))
        val wrongKey = mk.copyOf().also { it[0] = (it[0].toInt() xor 0xFF).toByte() }
        assertFalse(SyncCrypto.verifyMasterKey(meta, wrongKey))
        val wrongVault = meta.copy(vaultId = "other-vault")
        assertFalse(SyncCrypto.verifyMasterKey(wrongVault, mk))
    }
}
