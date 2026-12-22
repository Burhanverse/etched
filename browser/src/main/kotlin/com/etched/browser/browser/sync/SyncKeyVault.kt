// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Petal (https://github.com/shreyagarwal72/petal), GPL-3.0-or-later

package com.etched.browser.browser.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class KeyVaultLoadResult {
    OK,
    NOT_CONFIGURED,
    KEY_LOST_REENTER_PASSPHRASE,
}

data class LoadedMasterKey(
    val status: KeyVaultLoadResult,
    val vaultId: String? = null,
    val masterKey: ByteArray? = null,
)

interface MasterKeyVault {
    fun hasStoredKey(): Boolean
    fun saveMasterKey(vaultId: String, masterKey: ByteArray)
    fun loadMasterKey(): LoadedMasterKey
    fun clear()
}

/**
 * Wraps the derived 256-bit master key using a non-exportable AndroidKeyStore AES-256-GCM key,
 * so PBKDF2 never needs to re-run on routine syncs and the raw passphrase is never stored.
 */
class AndroidKeyStoreMasterKeyVault(context: Context) : MasterKeyVault {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun hasStoredKey(): Boolean =
        prefs.contains(KEY_WRAPPED_MASTER) && prefs.contains(KEY_VAULT_ID)

    override fun saveMasterKey(vaultId: String, masterKey: ByteArray) {
        require(masterKey.size == 32) { "Master key must be 32 bytes" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKeystoreKey())
        val ct = cipher.doFinal(masterKey)
        val packed = ByteArray(12 + ct.size)
        System.arraycopy(cipher.iv, 0, packed, 0, 12)
        System.arraycopy(ct, 0, packed, 12, ct.size)
        prefs.edit()
            .putString(KEY_VAULT_ID, vaultId)
            .putString(KEY_WRAPPED_MASTER, Base64.encodeToString(packed, Base64.NO_WRAP))
            .apply()
    }

    override fun loadMasterKey(): LoadedMasterKey {
        val vaultId = prefs.getString(KEY_VAULT_ID, null)
        val stored = prefs.getString(KEY_WRAPPED_MASTER, null)
        if (vaultId.isNullOrBlank() || stored.isNullOrBlank()) {
            return LoadedMasterKey(KeyVaultLoadResult.NOT_CONFIGURED)
        }
        return try {
            val packed = Base64.decode(stored, Base64.NO_WRAP)
            if (packed.size <= 12 + 16) {
                clear()
                return LoadedMasterKey(KeyVaultLoadResult.KEY_LOST_REENTER_PASSPHRASE, vaultId = vaultId)
            }
            val iv = packed.copyOfRange(0, 12)
            val ct = packed.copyOfRange(12, packed.size)
            val ksKey = loadExistingKeystoreKey()
            if (ksKey == null) {
                // Phone restore / Keystore wiped: drop stale wrapped blob and ask user for passphrase again.
                clear()
                return LoadedMasterKey(KeyVaultLoadResult.KEY_LOST_REENTER_PASSPHRASE, vaultId = vaultId)
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, ksKey, GCMParameterSpec(128, iv))
            val masterKey = cipher.doFinal(ct)
            if (masterKey.size != 32) {
                clear()
                return LoadedMasterKey(KeyVaultLoadResult.KEY_LOST_REENTER_PASSPHRASE, vaultId = vaultId)
            }
            LoadedMasterKey(KeyVaultLoadResult.OK, vaultId = vaultId, masterKey = masterKey)
        } catch (_: Exception) {
            clear()
            LoadedMasterKey(KeyVaultLoadResult.KEY_LOST_REENTER_PASSPHRASE, vaultId = vaultId)
        }
    }

    override fun clear() {
        prefs.edit().clear().apply()
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(KEYSTORE_ALIAS)) ks.deleteEntry(KEYSTORE_ALIAS)
        }
    }

    private fun loadExistingKeystoreKey(): SecretKey? {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
    }

    private fun getOrCreateKeystoreKey(): SecretKey {
        loadExistingKeystoreKey()?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private companion object {
        const val PREFS_NAME = "etched_sync_vault"
        const val KEY_VAULT_ID = "vault_id"
        const val KEY_WRAPPED_MASTER = "wrapped_master"
        const val KEYSTORE_ALIAS = "EtchedSyncMasterKey_v1"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }
}
