// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface AccountSecretStore {
    fun read(key: String): String?
    fun write(key: String, value: String): Boolean
    fun remove(key: String)
}

/**
 * Encrypts secrets using a non-exportable Android Keystore AES-256-GCM key and persists only
 * the ciphertext + IV in MODE_PRIVATE SharedPreferences (excluded from backup).
 * Zero plaintext fallback: if Keystore fails after one reset attempt, writes return false.
 */
class AndroidKeyStoreSecretStore(
    context: Context,
    private val prefsName: String,
    private val keyAlias: String,
) : AccountSecretStore {
    private val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    override fun read(key: String): String? {
        val encoded = prefs.getString(key, null) ?: return null
        return decrypt(encoded)
    }

    override fun write(key: String, value: String): Boolean {
        val encrypted = encrypt(value) ?: run {
            resetKeyAndPrefs()
            encrypt(value)
        } ?: return false
        return prefs.edit().putString(key, encrypted).commit()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).commit()
        deleteKeyAlias()
    }

    private fun encrypt(plaintext: String): String? = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ct = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val packed = ByteArray(12 + ct.size)
        System.arraycopy(cipher.iv, 0, packed, 0, 12)
        System.arraycopy(ct, 0, packed, 12, ct.size)
        Base64.getEncoder().encodeToString(packed)
    }.getOrNull()

    private fun decrypt(encoded: String): String? = runCatching {
        val packed = Base64.getDecoder().decode(encoded)
        if (packed.size <= 12 + 16) return null
        val key = loadExistingKey() ?: return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, packed.copyOfRange(0, 12)))
        cipher.doFinal(packed.copyOfRange(12, packed.size)).toString(Charsets.UTF_8)
    }.getOrNull()

    private fun resetKeyAndPrefs() {
        runCatching { prefs.edit().clear().commit() }
        deleteKeyAlias()
    }

    private fun deleteKeyAlias() {
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(keyAlias)) ks.deleteEntry(keyAlias)
        }
    }

    private fun loadExistingKey(): SecretKey? {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return ks.getKey(keyAlias, null) as? SecretKey
    }

    private fun getOrCreateKey(): SecretKey {
        loadExistingKey()?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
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
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

data class MozillaAccountSnapshot(
    val email: String,
    val uid: String,
    val sessionTokenHex: String,
    val kBHex: String,
) {
    fun toJSON(): JSONObject = JSONObject()
        .put("email", email)
        .put("uid", uid)
        .put("sessionTokenHex", sessionTokenHex)
        .put("kBHex", kBHex)

    companion object {
        fun fromJSON(obj: JSONObject): MozillaAccountSnapshot? = runCatching {
            val email = obj.getString("email").takeIf { it.isNotEmpty() } ?: return null
            val uid = obj.getString("uid").takeIf { it.isNotEmpty() } ?: return null
            val session = obj.getString("sessionTokenHex").takeIf { it.isNotEmpty() } ?: return null
            val kB = obj.getString("kBHex").takeIf { it.isNotEmpty() } ?: return null
            MozillaAccountSnapshot(email, uid, session, kB)
        }.getOrNull()
    }
}

/**
 * Holds Mozilla account session secrets exclusively inside an Android Keystore-backed
 * [AccountSecretStore] and keeps token-server credentials memory-only (refreshed 45s early).
 */
class MozillaAccountStore(
    private val secretStore: AccountSecretStore,
    private val authTransport: SyncHttpTransport = UrlConnectionTransport(readTimeoutMs = 30_000),
    private val syncTransport: SyncHttpTransport = UrlConnectionTransport(),
    private val onSessionExpired: () -> Unit = {},
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    constructor(
        context: Context,
        onSessionExpired: () -> Unit = {},
    ) : this(
        secretStore = AndroidKeyStoreSecretStore(context, PREFS_NAME, KEYSTORE_ALIAS),
        onSessionExpired = onSessionExpired,
    )

    @Volatile private var cachedSnapshot: MozillaAccountSnapshot? = null
    @Volatile private var cachedCreds: TokenServerCreds? = null
    private var generation = 0
    private val loadLock = Any()
    private val credsMutex = Mutex()

    val currentGeneration: Int
        get() = synchronized(this) { generation }

    fun isCurrent(gen: Int): Boolean = currentGeneration == gen

    fun save(snapshot: MozillaAccountSnapshot) {
        val persisted = runCatching {
            secretStore.write(KEY_ACCOUNT, snapshot.toJSON().toString())
        }.getOrDefault(false)
        if (!persisted) throw SyncError.StorageUnavailable
        synchronized(this) {
            generation++
            cachedCreds = null
            cachedSnapshot = snapshot
        }
    }

    fun load(): MozillaAccountSnapshot? {
        cachedSnapshot?.let { return it }
        return synchronized(loadLock) { cachedSnapshot ?: read(strict = false) }
    }

    fun loadStrict(): MozillaAccountSnapshot? {
        cachedSnapshot?.let { return it }
        return synchronized(loadLock) { cachedSnapshot ?: read(strict = true) }
    }

    private fun read(strict: Boolean): MozillaAccountSnapshot? {
        val started = synchronized(this) { generation }
        val raw = try {
            secretStore.read(KEY_ACCOUNT)
        } catch (_: Exception) {
            if (strict) throw SyncError.StorageUnavailable
            return null
        } ?: return null
        val snapshot = runCatching { MozillaAccountSnapshot.fromJSON(JSONObject(raw)) }.getOrNull()
            ?: run {
                if (strict) throw SyncError.StorageUnavailable
                return null
            }
        val accepted = synchronized(this) {
            (generation == started).also { if (it) cachedSnapshot = snapshot }
        }
        return if (accepted) snapshot else null
    }

    fun clear() {
        synchronized(this) {
            generation++
            cachedSnapshot = null
            cachedCreds = null
            runCatching { secretStore.remove(KEY_ACCOUNT) }
        }
    }

    fun isSignedIn(): Boolean = load() != null

    fun invalidateCreds() {
        synchronized(this) { cachedCreds = null }
    }

    suspend fun connect(): SyncClient = withContext(Dispatchers.IO) {
        val started = currentGeneration
        val account = load() ?: throw SyncError.NotSignedIn
        val kB = FxACrypto.unhex(account.kBHex)
        val existing = credsMutex.withLock {
            cachedCreds?.takeIf { it.expiresAtMillis > nowMs() + 45_000L }
        }
        if (existing != null) {
            return@withContext SyncClient(creds = existing, kB = kB, transport = syncTransport)
        }
        val fxa = FxAClient(transport = authTransport)
        val creds = fxa.syncCredentials(sessionToken = account.sessionTokenHex, kB = kB)
        val published = credsMutex.withLock {
            synchronized(this@MozillaAccountStore) {
                (generation == started).also { if (it) cachedCreds = creds }
            }
        }
        if (!published) throw SyncError.NotSignedIn
        SyncClient(creds = creds, kB = kB, transport = syncTransport)
    }

    suspend fun <T> withClient(operation: suspend (SyncClient) -> T): T {
        val gen = currentGeneration
        return try {
            try {
                operation(connect())
            } catch (e: SyncError.Unauthorized) {
                if (!isCurrent(gen)) throw e
                invalidateCreds()
                operation(connect())
            }
        } catch (e: Throwable) {
            reportIfSessionInvalid(e, gen)
            throw e
        }
    }

    suspend fun <T> withRenewingClient(
        operation: suspend (client: SyncClient, renew: suspend () -> SyncClient) -> T,
    ): T {
        val gen = currentGeneration
        return try {
            val renew: suspend () -> SyncClient = {
                if (!isCurrent(gen)) throw SyncError.NotSignedIn
                invalidateCreds()
                connect()
            }
            operation(connect(), renew)
        } catch (e: Throwable) {
            reportIfSessionInvalid(e, gen)
            throw e
        }
    }

    private fun reportIfSessionInvalid(error: Throwable, gen: Int) {
        if ((error as? SyncError)?.isSessionInvalid != true || !isCurrent(gen)) return
        onSessionExpired()
    }

    companion object {
        const val PREFS_NAME = "etched_mozilla_account"
        const val KEY_ACCOUNT = "fxa_snapshot"
        const val KEYSTORE_ALIAS = "EtchedMozillaAccountKey_v1"
    }
}
