// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale

sealed class SendTabException(message: String) : Exception(message) {
    object NotSignedIn : SendTabException("Sign in with your Mozilla account to send tabs.")
    object NoDevices : SendTabException(
        "No other device can receive tabs yet. Open Firefox or Etched on it once, then try again.",
    )
    object DeviceNeedsReconnect : SendTabException(
        "That device's keys can't be read. Open Firefox or Etched on it once, then try again.",
    )
    object Storage : SendTabException("Send Tab couldn't save its state on this device.")
    class Server(message: String) : SendTabException(message)
}

data class SendTabDevice(
    val id: String,
    val name: String,
    val type: String,
    val keysBlob: String,
)

data class ReceivedTab(
    val url: String,
    val title: String?,
    val fromDeviceName: String?,
    val index: Long,
    val isPrivate: Boolean = false,
)

internal data class SendTabKeys(val publicKey: ByteArray, val authSecret: ByteArray)
internal data class PayloadTab(val url: String, val title: String?, val isPrivate: Boolean = false)

internal data class CommandMessage(
    val index: Long,
    val command: String?,
    val encrypted: String?,
    val sender: String?,
)

internal data class MergeOutcome(val lastIndex: Long, val tabs: List<ReceivedTab>)

internal class SendTabState(
    var privateKey: ByteArray? = null,
    var publicKey: ByteArray? = null,
    var authSecret: ByteArray? = null,
    var deviceId: String? = null,
    var sessionHash: String? = null,
    var kidHex: String? = null,
    var registeredAtMillis: Long = 0,
    var lastIndex: Long = 0,
    val inbox: MutableList<ReceivedTab> = mutableListOf(),
) {
    fun toJSON(): JSONObject {
        val obj = JSONObject()
        privateKey?.let { obj.put("privateKey", base64url(it)) }
        publicKey?.let { obj.put("publicKey", base64url(it)) }
        authSecret?.let { obj.put("authSecret", base64url(it)) }
        deviceId?.let { obj.put("deviceId", it) }
        sessionHash?.let { obj.put("sessionHash", it) }
        kidHex?.let { obj.put("kidHex", it) }
        obj.put("registeredAt", registeredAtMillis)
        obj.put("lastIndex", lastIndex)
        val tabs = JSONArray()
        for (tab in inbox) {
            tabs.put(
                JSONObject()
                    .put("url", tab.url)
                    .put("title", tab.title ?: JSONObject.NULL)
                    .put("fromDeviceName", tab.fromDeviceName ?: JSONObject.NULL)
                    .put("index", tab.index)
                    .put("private", tab.isPrivate),
            )
        }
        obj.put("inbox", tabs)
        return obj
    }

    companion object {
        fun fromJSON(raw: String): SendTabState? = runCatching {
            val obj = JSONObject(raw)
            val inbox = mutableListOf<ReceivedTab>()
            val tabs = obj.optJSONArray("inbox") ?: JSONArray()
            for (i in 0 until tabs.length()) {
                val tab = tabs.optJSONObject(i) ?: continue
                val url = tab.optString("url").takeIf { it.isNotEmpty() } ?: continue
                inbox.add(
                    ReceivedTab(
                        url = url,
                        title = if (tab.isNull("title")) null else tab.optString("title"),
                        fromDeviceName = if (tab.isNull("fromDeviceName")) null else tab.optString("fromDeviceName"),
                        index = tab.optLong("index", 0),
                        isPrivate = tab.optBoolean("private", false),
                    ),
                )
            }
            SendTabState(
                privateKey = obj.optString("privateKey").takeIf { it.isNotEmpty() }?.let(::base64urlOrNull),
                publicKey = obj.optString("publicKey").takeIf { it.isNotEmpty() }?.let(::base64urlOrNull),
                authSecret = obj.optString("authSecret").takeIf { it.isNotEmpty() }?.let(::base64urlOrNull),
                deviceId = obj.optString("deviceId").takeIf { it.isNotEmpty() },
                sessionHash = obj.optString("sessionHash").takeIf { it.isNotEmpty() },
                kidHex = obj.optString("kidHex").takeIf { it.isNotEmpty() },
                registeredAtMillis = obj.optLong("registeredAt", 0),
                lastIndex = obj.optLong("lastIndex", 0),
                inbox = inbox,
            )
        }.getOrNull()
    }
}

object SendTabProtocol {
    const val COMMAND = "https://identity.mozilla.com/cmd/open-uri"

    fun kid(kB: ByteArray): String = FxACrypto.hex(FxACrypto.clientStateBytes(kB))

    fun buildKeysBlob(publicKey: ByteArray, authSecret: ByteArray, kB: ByteArray): String {
        if (authSecret.size != 16) throw WebPushEce.Failure("bad auth secret")
        val plain = JSONObject()
            .put("publicKey", base64url(publicKey))
            .put("authSecret", base64url(authSecret))
            .toString()
            .toByteArray(Charsets.UTF_8)
        val sealed = SyncCrypto.encryptBSO(plain, SyncCrypto.syncKeyBundle(kB))
        return JSONObject(sealed).put("kid", kid(kB)).toString()
    }

    internal fun parseKeysBlob(blob: String, kB: ByteArray): SendTabKeys {
        val envelope = try {
            JSONObject(blob)
        } catch (_: Exception) {
            throw SendTabException.DeviceNeedsReconnect
        }
        if (envelope.optString("kid").lowercase(Locale.ROOT) != kid(kB)) throw SendTabException.DeviceNeedsReconnect
        val plain = try {
            SyncCrypto.decryptBSO(blob, SyncCrypto.syncKeyBundle(kB))
        } catch (_: Exception) {
            throw SendTabException.DeviceNeedsReconnect
        }
        val obj = try {
            JSONObject(String(plain, Charsets.UTF_8))
        } catch (_: Exception) {
            throw SendTabException.DeviceNeedsReconnect
        }
        val publicKey = base64urlOrNull(obj.optString("publicKey"))
        val authSecret = base64urlOrNull(obj.optString("authSecret"))
        if (publicKey == null || publicKey.size != 65 || authSecret == null || authSecret.size != 16) {
            throw SendTabException.DeviceNeedsReconnect
        }
        return SendTabKeys(publicKey, authSecret)
    }

    fun buildPayload(url: String, title: String, flowId: String, streamId: String): ByteArray {
        val entries = JSONArray().put(
            JSONObject()
                .put("title", title)
                .put("url", url)
                .put("private", false),
        )
        return JSONObject()
            .put("entries", entries)
            .put("flowID", flowId)
            .put("streamID", streamId)
            .toString()
            .toByteArray(Charsets.UTF_8)
    }

    internal fun parsePayload(plaintext: ByteArray): PayloadTab? {
        val obj = try {
            JSONObject(String(plaintext, Charsets.UTF_8))
        } catch (_: Exception) {
            return null
        }
        val entries = obj.optJSONArray("entries") ?: return null
        if (entries.length() == 0) return null
        val current = obj.optInt("current", -1)
        val index = if (current in 0 until entries.length()) current else entries.length() - 1
        val entry = entries.optJSONObject(index) ?: return null
        val url = entry.optString("url").takeIf { it.isNotEmpty() } ?: return null
        val scheme = runCatching { URI(url).scheme?.lowercase(Locale.ROOT) }.getOrNull()
        if (scheme != "http" && scheme != "https") return null
        return PayloadTab(
            url = url,
            title = entry.optString("title").takeIf { it.isNotEmpty() },
            isPrivate = entry.optBoolean("private", false),
        )
    }

    fun randomId(random: SecureRandom = SecureRandom()): String {
        val alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val out = StringBuilder(12)
        repeat(12) { out.append(alphabet[random.nextInt(alphabet.length)]) }
        return out.toString()
    }

    internal fun parseMessages(body: JSONObject): List<CommandMessage> {
        val array = body.optJSONArray("messages") ?: return emptyList()
        val messages = mutableListOf<CommandMessage>()
        for (i in 0 until array.length()) {
            val message = array.optJSONObject(i) ?: continue
            val data = message.optJSONObject("data")
            val payload = data?.optJSONObject("payload")
            messages.add(
                CommandMessage(
                    index = message.optLong("index", -1),
                    command = data?.optString("command")?.takeIf { it.isNotEmpty() },
                    encrypted = payload?.optString("encrypted")?.takeIf { it.isNotEmpty() },
                    sender = data?.optString("sender")?.takeIf { it.isNotEmpty() },
                ),
            )
        }
        return messages.filter { it.index >= 0 }
    }

    internal fun mergeMessages(
        lastIndex: Long,
        messages: List<CommandMessage>,
        decrypt: (ByteArray) -> ByteArray?,
        senderName: (String?) -> String?,
    ): MergeOutcome {
        var highest = lastIndex
        val tabs = mutableListOf<ReceivedTab>()
        for (message in messages.sortedBy { it.index }) {
            if (message.index <= highest) continue
            highest = message.index
            if (message.command != COMMAND) continue
            val encrypted = message.encrypted?.let(::base64urlOrNull) ?: continue
            val plaintext = decrypt(encrypted) ?: continue
            val tab = parsePayload(plaintext) ?: continue
            if (tab.isPrivate) continue
            tabs.add(ReceivedTab(tab.url, tab.title, senderName(message.sender), message.index))
        }
        return MergeOutcome(highest, tabs)
    }
}

internal fun base64urlOrNull(text: String): ByteArray? = try {
    Base64.getUrlDecoder().decode(text)
} catch (_: IllegalArgumentException) {
    null
}
