// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.synconline

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores WebDAV URL, username, and Keystore-wrapped password in private SharedPreferences.
 * Excluded from backup via manifest allowBackup=false and backup extraction rules.
 */
class AndroidKeyStoreWebDavCredentialStore(context: Context) : WebDavCredentialStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): WebDavConfig? {
        val url = prefs.getString(KEY_URL, null)?.takeIf { it.isNotBlank() } ?: return null
        val user = prefs.getString(KEY_USERNAME, null).orEmpty()
        val wrapped = prefs.getString(KEY_WRAPPED_PASSWORD, null)
        val password = if (wrapped.isNullOrBlank()) {
            ""
        } else {
            decryptPassword(wrapped) ?: return null
        }
        return WebDavConfig(baseUrl = url, username = user, password = password)
    }

    override fun save(config: WebDavConfig) {
        val normalized = WebDavUrlRules.normalizeBaseUrl(config.baseUrl)
            ?: throw IllegalArgumentException("WebDAV URL must use https://")
        val edit = prefs.edit()
            .putString(KEY_URL, normalized)
            .putString(KEY_USERNAME, config.username.trim())
        if (config.password.isEmpty()) {
            edit.remove(KEY_WRAPPED_PASSWORD)
        } else {
            edit.putString(KEY_WRAPPED_PASSWORD, encryptPassword(config.password))
        }
        edit.apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(KEYSTORE_ALIAS)) ks.deleteEntry(KEYSTORE_ALIAS)
        }
    }

    private fun encryptPassword(password: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ct = cipher.doFinal(password.toByteArray(Charsets.UTF_8))
        val packed = ByteArray(12 + ct.size)
        System.arraycopy(cipher.iv, 0, packed, 0, 12)
        System.arraycopy(ct, 0, packed, 12, ct.size)
        return Base64.encodeToString(packed, Base64.NO_WRAP)
    }

    private fun decryptPassword(encoded: String): String? = runCatching {
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        if (packed.size <= 12 + 16) return null
        val key = loadExistingKey() ?: return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, packed.copyOfRange(0, 12)))
        cipher.doFinal(packed.copyOfRange(12, packed.size)).toString(Charsets.UTF_8)
    }.getOrNull()

    private fun loadExistingKey(): SecretKey? {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
    }

    private fun getOrCreateKey(): SecretKey {
        loadExistingKey()?.let { return it }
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
        const val PREFS_NAME = "etched_sync_webdav"
        const val KEY_URL = "webdav_url"
        const val KEY_USERNAME = "webdav_username"
        const val KEY_WRAPPED_PASSWORD = "webdav_password_wrapped"
        const val KEYSTORE_ALIAS = "EtchedSyncWebDavKey_v1"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
