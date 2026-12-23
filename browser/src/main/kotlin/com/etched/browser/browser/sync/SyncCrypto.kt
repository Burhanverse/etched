// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Petal (https://github.com/shreyagarwal72/petal), GPL-3.0-or-later

package com.etched.browser.browser.sync

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class SyncPayloadLimitException(message: String) : IllegalStateException(message)

enum class PassphraseStrength {
    TOO_SHORT,
    WEAK,
    FAIR,
    STRONG,
}

data class PassphraseCheck(
    val valid: Boolean,
    val strength: PassphraseStrength,
    val hint: String,
)

data class SyncAad(
    val format: String = SyncCrypto.FORMAT_MAGIC,
    val vaultId: String,
    val schemaVersion: Int,
    val collection: String,
    val deviceId: String,
    val seq: Long,
) {
    fun toBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        fun writePart(s: String) {
            val b = s.toByteArray(Charsets.UTF_8)
            out.write(ByteBuffer.allocate(4).putInt(b.size).array())
            out.write(b)
        }
        writePart(format)
        writePart(vaultId)
        writePart(schemaVersion.toString())
        writePart(collection)
        writePart(deviceId)
        writePart(seq.toString())
        return out.toByteArray()
    }
}

data class VaultMeta(
    val format: String,
    val vaultId: String,
    val schemaVersion: Int,
    val kdf: String,
    val iterations: Int,
    val saltBase64: String,
    val keyCheckBlobBase64: String,
    val createdAtMs: Long,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("format", format)
        .put("vaultId", vaultId)
        .put("schemaVersion", schemaVersion)
        .put("kdf", kdf)
        .put("iterations", iterations)
        .put("salt", saltBase64)
        .put("keyCheck", keyCheckBlobBase64)
        .put("createdAtMs", createdAtMs)

    companion object {
        fun fromJson(o: JSONObject): VaultMeta? {
            val format = o.optString("format", "")
            val vaultId = o.optString("vaultId", "")
            val schema = o.optInt("schemaVersion", 0)
            val kdf = o.optString("kdf", "")
            val iterations = o.optInt("iterations", 0)
            val salt = o.optString("salt", "")
            val keyCheck = o.optString("keyCheck", "")
            val created = o.optLong("createdAtMs", 0L)
            if (format != SyncCrypto.FORMAT_MAGIC || vaultId.isBlank() || schema <= 0) return null
            if (kdf != SyncCrypto.KDF_NAME || iterations < 100_000 || iterations > 5_000_000) return null
            if (salt.isBlank() || keyCheck.isBlank()) return null
            return VaultMeta(format, vaultId, schema, kdf, iterations, salt, keyCheck, created)
        }
    }
}

/**
 * End-to-end encryption for Etched Sync:
 * - PBKDF2-HMAC-SHA256 (600,000 iterations) master key derivation
 * - HKDF-SHA256 per-collection subkeys
 * - JSON -> GZIP -> AES-256-GCM with random 12-byte IV and full-context AAD
 */
object SyncCrypto {
    const val FORMAT_MAGIC = "ESYNC1"
    const val KDF_NAME = "PBKDF2-HMAC-SHA256"
    const val PBKDF2_ITERATIONS = 600_000
    const val SALT_LEN = 32
    const val IV_LEN = 12
    const val GCM_TAG_BITS = 128
    const val MAX_DECOMPRESSED_BYTES = 16 * 1024 * 1024
    const val MIN_PASSPHRASE_LENGTH = 8

    private val MAGIC_BYTES = FORMAT_MAGIC.toByteArray(Charsets.US_ASCII)
    private val rng = SecureRandom()

    fun evaluatePassphrase(passphrase: CharArray): PassphraseCheck {
        if (passphrase.size < MIN_PASSPHRASE_LENGTH) {
            return PassphraseCheck(
                valid = false,
                strength = PassphraseStrength.TOO_SHORT,
                hint = "Use at least $MIN_PASSPHRASE_LENGTH characters.",
            )
        }
        var classes = 0
        if (passphrase.any { it.isLowerCase() }) classes++
        if (passphrase.any { it.isUpperCase() }) classes++
        if (passphrase.any { it.isDigit() }) classes++
        if (passphrase.any { !it.isLetterOrDigit() }) classes++
        return when {
            passphrase.size >= 14 && classes >= 3 ->
                PassphraseCheck(true, PassphraseStrength.STRONG, "Strong passphrase.")
            passphrase.size >= 10 && classes >= 2 ->
                PassphraseCheck(true, PassphraseStrength.FAIR, "Fair passphrase; longer or more varied is stronger.")
            else ->
                PassphraseCheck(true, PassphraseStrength.WEAK, "Weak passphrase; consider mixing words, numbers, or symbols.")
        }
    }

    fun deriveMasterKey(
        passphrase: CharArray,
        salt: ByteArray,
        iterations: Int = PBKDF2_ITERATIONS,
    ): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /**
     * RFC 5869 HKDF-SHA256 deriving a 32-byte collection subkey from [masterKey].
     */
    fun deriveSubkey(masterKey: ByteArray, vaultId: String, collection: String): ByteArray {
        require(masterKey.size == 32) { "Master key must be 32 bytes" }
        val salt = "etched-sync-hkdf-v1:$vaultId".toByteArray(Charsets.UTF_8)
        val info = "collection:$collection".toByteArray(Charsets.UTF_8)
        val extractMac = Mac.getInstance("HmacSHA256").apply {
            init(SecretKeySpec(salt, "HmacSHA256"))
        }
        val prk = extractMac.doFinal(masterKey)
        val expandMac = Mac.getInstance("HmacSHA256").apply {
            init(SecretKeySpec(prk, "HmacSHA256"))
        }
        expandMac.update(info)
        expandMac.update(0x01.toByte())
        return expandMac.doFinal().copyOf(32)
    }

    /**
     * Computes `HMAC-SHA256(subkey(masterKey, vaultId, "device_id"), rawDeviceId)` as lowercase hex.
     * Raw device identifiers are never stored, serialized, or logged.
     */
    fun computeDeviceIdHmac(masterKey: ByteArray, vaultId: String, rawDeviceId: String): String {
        val clean = rawDeviceId.trim()
        require(clean.isNotEmpty()) { "rawDeviceId must not be blank" }
        val key = deriveSubkey(masterKey, vaultId, "device_id")
        val mac = Mac.getInstance("HmacSHA256").apply {
            init(SecretKeySpec(key, "HmacSHA256"))
        }
        val digest = mac.doFinal(clean.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xff
            sb.append(HEX[v ushr 4]).append(HEX[v and 0x0f])
        }
        return sb.toString()
    }

    private const val HEX = "0123456789abcdef"

    fun createVaultMeta(
        passphrase: CharArray,
        vaultId: String,
        nowMs: Long,
        iterations: Int = PBKDF2_ITERATIONS,
    ): Pair<VaultMeta, ByteArray> {
        val salt = ByteArray(SALT_LEN).also { rng.nextBytes(it) }
        val masterKey = deriveMasterKey(passphrase, salt, iterations)
        val checkPayload = JSONObject()
            .put("vaultId", vaultId)
            .put("check", "etched-sync-key-check")
            .toString()
            .toByteArray(Charsets.UTF_8)
        val checkAad = SyncAad(
            vaultId = vaultId,
            schemaVersion = SyncConstants.SCHEMA_VERSION,
            collection = "vault_check",
            deviceId = "vault",
            seq = 0L,
        )
        val encryptedCheck = encryptBlob(checkPayload, masterKey, checkAad)
        val meta = VaultMeta(
            format = FORMAT_MAGIC,
            vaultId = vaultId,
            schemaVersion = SyncConstants.SCHEMA_VERSION,
            kdf = KDF_NAME,
            iterations = iterations,
            saltBase64 = Base64.getEncoder().encodeToString(salt),
            keyCheckBlobBase64 = Base64.getEncoder().encodeToString(encryptedCheck),
            createdAtMs = nowMs,
        )
        return meta to masterKey
    }

    /**
     * Derives the master key from [passphrase] + [meta] salt and verifies the encrypted key check.
     * Returns null when the passphrase is wrong or vault.meta was tampered with.
     */
    fun verifyPassphrase(meta: VaultMeta, passphrase: CharArray): ByteArray? {
        val salt = runCatching { Base64.getDecoder().decode(meta.saltBase64) }.getOrNull() ?: return null
        if (salt.size != SALT_LEN) return null
        val masterKey = deriveMasterKey(passphrase, salt, meta.iterations)
        return if (verifyMasterKey(meta, masterKey)) masterKey else null
    }

    /**
     * Verifies an already-derived [masterKey] against [meta]'s encrypted key check without running PBKDF2.
     */
    fun verifyMasterKey(meta: VaultMeta, masterKey: ByteArray): Boolean {
        if (masterKey.size != 32) return false
        val checkBlob = runCatching { Base64.getDecoder().decode(meta.keyCheckBlobBase64) }.getOrNull() ?: return false
        val checkAad = SyncAad(
            vaultId = meta.vaultId,
            schemaVersion = meta.schemaVersion,
            collection = "vault_check",
            deviceId = "vault",
            seq = 0L,
        )
        val plain = runCatching { decryptBlob(checkBlob, masterKey, checkAad, maxDecompressedBytes = 4096) }.getOrNull()
            ?: return false
        return try {
            val obj = JSONObject(plain.toString(Charsets.UTF_8))
            obj.optString("vaultId") == meta.vaultId &&
                obj.optString("check") == "etched-sync-key-check"
        } catch (_: Exception) {
            false
        }
    }

    fun encryptBlob(
        plainJsonUtf8: ByteArray,
        masterKey: ByteArray,
        aad: SyncAad,
    ): ByteArray {
        val subkey = deriveSubkey(masterKey, aad.vaultId, aad.collection)
        val compressed = gzip(plainJsonUtf8)
        val iv = ByteArray(IV_LEN).also { rng.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(subkey, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(aad.toBytes())
        val ct = cipher.doFinal(compressed)
        return ByteArray(MAGIC_BYTES.size + IV_LEN + ct.size).apply {
            System.arraycopy(MAGIC_BYTES, 0, this, 0, MAGIC_BYTES.size)
            System.arraycopy(iv, 0, this, MAGIC_BYTES.size, IV_LEN)
            System.arraycopy(ct, 0, this, MAGIC_BYTES.size + IV_LEN, ct.size)
        }
    }

    /**
     * Decrypts and gunzips [blob], authenticating [expectedAad] and bounding decompressed output
     * to [maxDecompressedBytes]. Returns null on magic/AEAD/AAD mismatch; throws
     * [SyncPayloadLimitException] if decompressed output exceeds [maxDecompressedBytes].
     */
    fun decryptBlob(
        blob: ByteArray,
        masterKey: ByteArray,
        expectedAad: SyncAad,
        maxDecompressedBytes: Int = MAX_DECOMPRESSED_BYTES,
    ): ByteArray? {
        val headerLen = MAGIC_BYTES.size + IV_LEN
        if (blob.size <= headerLen + 16) return null
        for (i in MAGIC_BYTES.indices) {
            if (blob[i] != MAGIC_BYTES[i]) return null
        }
        val iv = blob.copyOfRange(MAGIC_BYTES.size, headerLen)
        val ct = blob.copyOfRange(headerLen, blob.size)
        val subkey = deriveSubkey(masterKey, expectedAad.vaultId, expectedAad.collection)
        val compressed = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(subkey, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(expectedAad.toBytes())
            cipher.doFinal(ct)
        } catch (_: AEADBadTagException) {
            return null
        } catch (_: BadPaddingException) {
            return null
        } catch (_: Exception) {
            return null
        }
        return gunzipBounded(compressed, maxDecompressedBytes)
    }

    private fun gzip(raw: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(raw.size.coerceAtLeast(64))
        GZIPOutputStream(out).use { it.write(raw) }
        return out.toByteArray()
    }

    private fun gunzipBounded(compressed: ByteArray, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0
        try {
            GZIPInputStream(ByteArrayInputStream(compressed)).use { gz ->
                while (true) {
                    val n = gz.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > maxBytes) {
                        throw SyncPayloadLimitException("Decompressed sync payload exceeds $maxBytes bytes")
                    }
                    out.write(buf, 0, n)
                }
            }
        } catch (e: SyncPayloadLimitException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        return out.toByteArray()
    }
}
