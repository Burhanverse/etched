// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

interface SendTabProvider {
    suspend fun registerIfNeeded()
    suspend fun devices(): List<SendTabDevice>
    suspend fun send(url: String, title: String, to: SendTabDevice)
    suspend fun receive()
    suspend fun drainInbox(sessionHash: String?): List<ReceivedTab>
    suspend fun currentSessionHash(): String?
    suspend fun reset(sessionHash: String?)
}

fun sendTabSessionHash(sessionTokenHex: String): String =
    FxACrypto.hex(FxACrypto.sha256(sessionTokenHex.toByteArray(Charsets.UTF_8)))

internal data class SendTabAccount(val sessionTokenHex: String, val kBHex: String)

internal interface SendTabStateStore {
    fun load(): String?
    fun save(json: String)
    fun clear()
}

internal class KeyStoreSendTabStateStore(
    private val secretStore: AccountSecretStore,
) : SendTabStateStore {
    override fun load(): String? = runCatching { secretStore.read(KEY_STATE) }.getOrNull()

    override fun save(json: String) {
        if (!secretStore.write(KEY_STATE, json)) throw SendTabException.Storage
    }

    override fun clear() {
        runCatching { secretStore.remove(KEY_STATE) }
    }

    companion object {
        const val PREFS_NAME = "etched_mozilla_send_tab"
        const val KEYSTORE_ALIAS = "EtchedSendTabStateKey_v1"
        private const val KEY_STATE = "state"

        fun open(context: Context): SendTabStateStore =
            KeyStoreSendTabStateStore(AndroidKeyStoreSecretStore(context, PREFS_NAME, KEYSTORE_ALIAS))
    }
}

/**
 * Mozilla Accounts Send Tab client (device registration, `open-uri` ECE encryption, command polling).
 * Drops incoming private tabs before inbox and stores state encrypted with Android Keystore.
 */
class SendTabService internal constructor(
    private val store: SendTabStateStore,
    private val account: () -> SendTabAccount?,
    private val liveAccount: () -> SendTabAccount? = account,
    transport: SyncHttpTransport = UrlConnectionTransport(readTimeoutMs = 30_000),
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: SecureRandom = SecureRandom(),
) : SendTabProvider {
    private val client = FxAClient(transport)
    private val mutex = Mutex()

    override suspend fun registerIfNeeded() = mutex.withLock {
        registerLocked(requireAccount())
    }

    override suspend fun devices(): List<SendTabDevice> = mutex.withLock {
        val acc = requireAccount()
        try {
            registerLocked(acc)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        fetchDevices(acc)
    }

    override suspend fun send(url: String, title: String, to: SendTabDevice) = mutex.withLock {
        val acc = requireAccount()
        registerLocked(acc)
        val kB = FxACrypto.unhex(acc.kBHex)
        val keys = SendTabProtocol.parseKeysBlob(to.keysBlob, kB)
        val payload = SendTabProtocol.buildPayload(
            url = url,
            title = title,
            flowId = SendTabProtocol.randomId(random),
            streamId = SendTabProtocol.randomId(random),
        )
        val encrypted = WebPushEce.encrypt(payload, keys.publicKey, keys.authSecret)
        val body = JSONObject()
            .put("command", SendTabProtocol.COMMAND)
            .put("target", to.id)
            .put("payload", JSONObject().put("encrypted", base64url(encrypted)))
        client.deviceApi("account/devices/invoke_command", "POST", body, acc.sessionTokenHex)
        Unit
    }

    override suspend fun receive() = mutex.withLock {
        val acc = requireAccount()
        val session = sendTabSessionHash(acc.sessionTokenHex)
        registerLocked(acc)
        pollCommands(acc, session)
    }

    override suspend fun drainInbox(sessionHash: String?): List<ReceivedTab> = mutex.withLock {
        val state = loadState() ?: return@withLock emptyList()
        val live = try {
            liveAccount()?.let { sendTabSessionHash(it.sessionTokenHex) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return@withLock emptyList()
        }
        if (sessionHash == null) {
            if (live == null && state.inbox.isNotEmpty()) {
                state.inbox.clear()
                saveState(state)
            }
            return@withLock emptyList()
        }
        if (live != sessionHash) return@withLock emptyList()
        if (state.sessionHash != sessionHash) {
            if (state.inbox.isNotEmpty()) {
                state.inbox.clear()
                saveState(state)
            }
            return@withLock emptyList()
        }
        if (state.inbox.isEmpty()) return@withLock emptyList()
        val drained = state.inbox.toList()
        state.inbox.clear()
        saveState(state)
        drained
    }

    override suspend fun currentSessionHash(): String? = mutex.withLock {
        account()?.let { sendTabSessionHash(it.sessionTokenHex) }
    }

    override suspend fun reset(sessionHash: String?) = mutex.withLock {
        if (sessionHash != null) {
            val owner = loadState()?.sessionHash
            if (owner != null && owner != sessionHash) return@withLock
        }
        store.clear()
    }

    private suspend fun registerLocked(acc: SendTabAccount) {
        val kB = FxACrypto.unhex(acc.kBHex)
        val kid = SendTabProtocol.kid(kB)
        val sessionHash = sendTabSessionHash(acc.sessionTokenHex)

        val stored = loadState()
        val state = stored ?: SendTabState()
        val newSession = state.sessionHash != sessionHash
        if (newSession) {
            state.deviceId = null
            state.lastIndex = 0
            state.inbox.clear()
        }
        val missingKeys = state.privateKey == null || state.publicKey == null || state.authSecret == null
        if (missingKeys) {
            val (privateKey, publicKey) = WebPushEce.generateKeyPair()
            state.privateKey = privateKey
            state.publicKey = publicKey
            state.authSecret = ByteArray(16).also { random.nextBytes(it) }
        }
        val upToDate = stored != null && !newSession && !missingKeys &&
            state.deviceId != null &&
            state.kidHex == kid &&
            clock() - state.registeredAtMillis < REGISTER_INTERVAL_MS
        if (upToDate) return
        if (missingKeys) state.registeredAtMillis = 0
        if (stored == null || missingKeys) saveState(state)

        val publicKey = state.publicKey ?: return
        val authSecret = state.authSecret ?: return
        val blob = SendTabProtocol.buildKeysBlob(publicKey, authSecret, kB)
        val body = JSONObject()
            .put("name", DEVICE_NAME)
            .put("type", "mobile")
            .put("availableCommands", JSONObject().put(SendTabProtocol.COMMAND, blob))
        state.deviceId?.let { body.put("id", it) }

        val response = try {
            client.deviceApi("account/device", "POST", body, acc.sessionTokenHex)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FxAClient.DeviceException) {
            when (e.errno) {
                FxAClient.DeviceException.UNKNOWN_DEVICE -> {
                    val current = currentDeviceId(acc)
                    if (current != null) body.put("id", current) else body.remove("id")
                    client.deviceApi("account/device", "POST", body, acc.sessionTokenHex)
                }
                FxAClient.DeviceException.DEVICE_SESSION_CONFLICT -> {
                    val current = currentDeviceId(acc) ?: throw e
                    body.put("id", current)
                    client.deviceApi("account/device", "POST", body, acc.sessionTokenHex)
                }
                else -> throw e
            }
        }
        val id = (response as? JSONObject)?.optString("id")?.takeIf { it.isNotEmpty() }
            ?: throw SendTabException.Server("The account didn't accept this device.")

        val live = account() ?: return
        if (sendTabSessionHash(live.sessionTokenHex) != sessionHash) return
        val merged = loadState() ?: state
        if (merged.sessionHash != sessionHash) {
            merged.lastIndex = 0
            merged.inbox.clear()
        }
        if (missingKeys) {
            merged.privateKey = state.privateKey
            merged.publicKey = state.publicKey
            merged.authSecret = state.authSecret
        }
        val previousDeviceId = merged.deviceId
        merged.deviceId = id
        merged.sessionHash = sessionHash
        merged.kidHex = kid
        merged.registeredAtMillis = clock()
        if (previousDeviceId != id) merged.lastIndex = 0
        saveState(merged)
    }

    private suspend fun currentDeviceId(acc: SendTabAccount): String? {
        val list = client.deviceApi("account/devices", "GET", null, acc.sessionTokenHex) as? JSONArray
            ?: throw SendTabException.Server("The account's device list couldn't be read.")
        for (i in 0 until list.length()) {
            val device = list.optJSONObject(i) ?: continue
            if (device.optBoolean("isCurrentDevice", false)) {
                val id = device.opt("id") as? String
                return id?.takeIf { it.isNotEmpty() }
                    ?: throw SendTabException.Server("The account's device list couldn't be read.")
            }
        }
        return null
    }

    private suspend fun fetchDevices(acc: SendTabAccount): List<SendTabDevice> {
        val list = client.deviceApi("account/devices", "GET", null, acc.sessionTokenHex) as? JSONArray
            ?: return emptyList()
        val devices = mutableListOf<Pair<Long, SendTabDevice>>()
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            if (item.optBoolean("isCurrentDevice", false)) continue
            val id = item.optString("id").takeIf { it.isNotEmpty() } ?: continue
            val commands = item.optJSONObject("availableCommands") ?: continue
            val blob = commands.optString(SendTabProtocol.COMMAND).takeIf { it.isNotEmpty() } ?: continue
            devices.add(
                item.optLong("lastAccessTime", 0) to SendTabDevice(
                    id = id,
                    name = item.optString("name").takeIf { it.isNotEmpty() } ?: "Device",
                    type = item.optString("type"),
                    keysBlob = blob,
                ),
            )
        }
        return devices.sortedByDescending { it.first }.map { it.second }
    }

    private suspend fun pollCommands(acc: SendTabAccount, sessionHash: String) {
        var pages = 0
        var names: Map<String, String>? = null
        while (pages < MAX_POLL_PAGES) {
            var state = loadState() ?: return
            if (state.sessionHash != sessionHash) return
            if (state.privateKey == null || state.publicKey == null || state.authSecret == null) return
            val polledForDevice = state.deviceId
            val response = client.deviceApi(
                "account/device/commands?index=${state.lastIndex + 1}",
                "GET",
                null,
                acc.sessionTokenHex,
            )
            val body = response as? JSONObject ?: return
            val messages = SendTabProtocol.parseMessages(body)
            if (messages.isNotEmpty()) {
                val senderNames = names ?: deviceNames(acc).also { names = it }
                state = loadState() ?: return
                if (state.sessionHash != sessionHash || state.deviceId != polledForDevice) return
                if (account()?.let { sendTabSessionHash(it.sessionTokenHex) } != sessionHash) return
                val privateKey = state.privateKey ?: return
                val publicKey = state.publicKey ?: return
                val authSecret = state.authSecret ?: return
                val outcome = SendTabProtocol.mergeMessages(
                    lastIndex = state.lastIndex,
                    messages = messages,
                    decrypt = { encrypted ->
                        runCatching { WebPushEce.decrypt(encrypted, privateKey, publicKey, authSecret) }.getOrNull()
                    },
                    senderName = { sender -> sender?.let { senderNames[it] } },
                )
                state.lastIndex = outcome.lastIndex
                state.inbox.addAll(outcome.tabs)
                saveState(state)
            }
            if (body.optBoolean("last", true)) return
            pages++
        }
    }

    private suspend fun deviceNames(acc: SendTabAccount): Map<String, String> {
        val list = try {
            client.deviceApi("account/devices", "GET", null, acc.sessionTokenHex) as? JSONArray
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return emptyMap()
        val names = mutableMapOf<String, String>()
        for (i in 0 until list.length()) {
            val device = list.optJSONObject(i) ?: continue
            val id = device.optString("id").takeIf { it.isNotEmpty() } ?: continue
            val name = device.optString("name").takeIf { it.isNotEmpty() } ?: continue
            names[id] = name
        }
        return names
    }

    private fun requireAccount(): SendTabAccount = account() ?: throw SendTabException.NotSignedIn
    private fun loadState(): SendTabState? = store.load()?.let(SendTabState::fromJSON)
    private fun saveState(state: SendTabState) = store.save(state.toJSON().toString())

    companion object {
        const val DEVICE_NAME = "Etched on Android"
        private const val REGISTER_INTERVAL_MS = 24L * 60 * 60 * 1000
        private const val MAX_POLL_PAGES = 10

        fun create(context: Context, accountStore: MozillaAccountStore): SendTabProvider {
            val app = context.applicationContext
            return SendTabService(
                store = KeyStoreSendTabStateStore.open(app),
                account = { accountStore.load()?.let { SendTabAccount(it.sessionTokenHex, it.kBHex) } },
                liveAccount = { accountStore.loadStrict()?.let { SendTabAccount(it.sessionTokenHex, it.kBHex) } },
            )
        }
    }
}
