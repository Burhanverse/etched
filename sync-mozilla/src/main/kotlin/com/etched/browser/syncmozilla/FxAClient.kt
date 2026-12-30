// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONTokener
import java.math.BigInteger
import java.net.URL
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.util.Base64

/** Mozilla Accounts auth server + Sync token server client (SPEC §7 & §7.1). */
class FxAClient(
    private val transport: SyncHttpTransport = UrlConnectionTransport(readTimeoutMs = 30_000),
) {
    class DeviceException(val errno: Int, message: String) : Exception(message) {
        companion object {
            const val UNKNOWN_DEVICE = 123
            const val DEVICE_SESSION_CONFLICT = 124
        }
    }

    class CompleteLoginResult(val uid: String, val session: String, val kB: ByteArray)

    suspend fun completeWebLogin(
        email: String,
        uid: String,
        sessionToken: String,
        keyFetchToken: String,
        unwrapBKeyHex: String,
    ): CompleteLoginResult {
        val unwrap = FxACrypto.unhex(unwrapBKeyHex)
        val kB = fetchKB(keyFetchToken, unwrap)
        return CompleteLoginResult(uid = uid, session = sessionToken, kB = kB)
    }

    @Throws(Exception::class)
    suspend fun syncCredentials(sessionToken: String, kB: ByteArray): TokenServerCreds {
        var last = "no token"
        var primaryError: Exception? = null
        try {
            val oauth = oauthAccessToken(sessionToken)
            val rotation = scopedKeyData(sessionToken)
            return tokenServerCreds("Bearer $oauth", kB, rotation)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is SyncError.TotpRequired) throw e
            primaryError = e
            last = e.message ?: e.toString()
        }
        try {
            val assertion = browserIDAssertion(sessionToken, audience = TOKEN_SERVER_AUDIENCE)
            return tokenServerCreds("BrowserID $assertion", kB, 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val invalid = (e as? SyncError)?.isSessionInvalid == true ||
                (primaryError as? SyncError)?.isSessionInvalid == true
            throw SyncError.Auth(
                "Sync sign-in failed. $last / ${e.message ?: e.toString()}",
                sessionInvalid = invalid,
            )
        }
    }

    private suspend fun scopedKeyData(sessionToken: String): Long {
        val token = FxACrypto.unhex(sessionToken)
        val url = URL("$authBase/account/scoped-key-data")
        val json = hawkJSON(
            url = url,
            method = "POST",
            token = token,
            tokenType = "sessionToken",
            json = JSONObject()
                .put("client_id", OAUTH_CLIENT_ID)
                .put("scope", OLD_SYNC_SCOPE),
        )
        val meta = json.optJSONObject(OLD_SYNC_SCOPE)
            ?: throw SyncError.Auth("missing keyRotationTimestamp")
        val ts = meta.optLong("keyRotationTimestamp", Long.MIN_VALUE)
        if (ts == Long.MIN_VALUE || !meta.has("keyRotationTimestamp")) {
            throw SyncError.Auth("missing keyRotationTimestamp")
        }
        return ts
    }

    private suspend fun oauthAccessToken(sessionToken: String): String {
        val token = FxACrypto.unhex(sessionToken)
        val body = JSONObject()
            .put("client_id", OAUTH_CLIENT_ID)
            .put("grant_type", "fxa-credentials")
            .put("scope", OLD_SYNC_SCOPE)
            .put("access_type", "online")
        val urls = listOf(
            URL("https://oauth.accounts.firefox.com/v1/token"),
            URL("$authBase/oauth/token"),
        )
        var last = "OAuth failed"
        var sessionInvalid = false
        for (url in urls) {
            try {
                val obj = hawkJSON(url = url, method = "POST", token = token, tokenType = "sessionToken", json = body)
                obj.optString("access_token").takeIf { it.isNotEmpty() }?.let { return it }
                last = "OAuth response without access_token"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if ((e as? SyncError)?.isSessionInvalid == true) sessionInvalid = true
                last = e.message ?: e.toString()
            }
        }
        throw SyncError.Auth(last, sessionInvalid = sessionInvalid)
    }

    suspend fun destroySession(sessionToken: String) {
        hawkJSON(
            url = URL("$authBase/session/destroy"),
            method = "POST",
            token = FxACrypto.unhex(sessionToken),
            tokenType = "sessionToken",
            json = JSONObject(),
        )
    }

    suspend fun deviceApi(
        path: String,
        method: String,
        json: JSONObject? = null,
        sessionTokenHex: String,
    ): Any? = hawkAny(
        url = URL("$authBase/${path.trimStart('/')}"),
        method = method,
        token = FxACrypto.unhex(sessionTokenHex),
        tokenType = "sessionToken",
        json = if (method == "GET") null else json,
        deviceContext = true,
    )

    private suspend fun hawkJSON(
        url: URL,
        method: String,
        token: ByteArray,
        tokenType: String,
        json: JSONObject?,
    ): JSONObject {
        val any = hawkAny(url, method, token, tokenType, json)
        return any as? JSONObject ?: JSONObject()
    }

    private suspend fun hawkAny(
        url: URL,
        method: String,
        token: ByteArray,
        tokenType: String,
        json: JSONObject?,
        deviceContext: Boolean = false,
    ): Any {
        val material = FxACrypto.tokenMaterial(token, tokenType)
        val body: ByteArray = json?.toString()?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
        val hash = if (body.isEmpty()) null else HawkAuth.payloadHash(body)
        val authorization = HawkAuth.authorization(
            method = method,
            url = url,
            id = material.first,
            key = material.second,
            payloadHash = hash,
        )
        val response = sendRequest(url, method, body, mapOf("Authorization" to authorization))
        return parseBodyOrThrow(response, sessionContext = true, deviceContext = deviceContext) ?: JSONObject()
    }

    private suspend fun tokenServerCreds(
        authorization: String,
        kB: ByteArray,
        keysChangedAt: Long,
    ): TokenServerCreds {
        val kid = "$keysChangedAt-" + base64url(FxACrypto.clientStateBytes(kB))
        val response = sendRequest(
            tokenServerURL,
            "GET",
            ByteArray(0),
            mapOf("Authorization" to authorization, "X-KeyID" to kid),
        )
        val text = String(response.body, Charsets.UTF_8)
        if (response.code !in 200..299) {
            throw SyncError.Auth("Token server rejected credentials (HTTP ${response.code}).")
        }
        val obj = runCatching { JSONObject(text) }.getOrElse {
            throw SyncError.Auth("Incomplete token server response.")
        }
        val uid = when (val u: Any? = obj.opt("uid")) {
            is String -> u
            is Int -> u.toString()
            is Long -> u.toString()
            else -> null
        }
        val endpoint = obj.optString("api_endpoint").ifEmpty { null }
        val id = obj.optString("id").ifEmpty { null }
        val key = obj.optString("key").ifEmpty { null }
        val duration = obj.optInt("duration", Int.MIN_VALUE)
        if (uid == null || endpoint == null || id == null || key == null || duration == Int.MIN_VALUE) {
            throw SyncError.Auth("Incomplete token server response.")
        }
        return TokenServerCreds(
            uid = uid,
            apiEndpoint = endpoint,
            hawkID = id,
            hawkKey = key.toByteArray(Charsets.UTF_8),
            expiresAtMillis = System.currentTimeMillis() + (duration - 60) * 1000L,
        )
    }

    private suspend fun fetchKB(keyFetchToken: String, unwrapBKey: ByteArray): ByteArray {
        val token = FxACrypto.unhex(keyFetchToken)
        val material = FxACrypto.tokenMaterial(token, "keyFetchToken")
        var lastError: Exception = SyncError.Auth("keys missing")
        repeat(40) { attempt ->
            try {
                val json = getJSON("/account/keys", bearer = "fxk_${material.first}")
                val bundleHex = json.optString("bundle").ifEmpty { throw SyncError.Auth("keys missing") }
                val bundle = FxACrypto.unhex(bundleHex)
                val raw = FxACrypto.unbundle(material.third, "account/keys", bundle)
                if (raw.size < 64) throw SyncError.Crypto("keys short")
                return FxACrypto.xor(raw.copyOfRange(32, 64), unwrapBKey)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SyncError.Auth) {
                lastError = e
                val message = e.message ?: ""
                if (!message.contains("Unconfirmed account") && !message.contains("\"errno\":104")) throw e
                if (attempt < 39) delay(3_000)
            }
        }
        throw lastError
    }

    private suspend fun browserIDAssertion(sessionToken: String, audience: String): String {
        val pair = RSAKeyPair.generate()
        val token = FxACrypto.unhex(sessionToken)
        val json = hawkJSON(
            url = URL("$authBase/certificate/sign"),
            method = "POST",
            token = token,
            tokenType = "sessionToken",
            json = JSONObject()
                .put(
                    "publicKey",
                    JSONObject()
                        .put("algorithm", "RS")
                        .put("n", pair.modulusB64URL)
                        .put("e", pair.exponentB64URL),
                )
                .put("duration", 60_000),
        )
        val cert = json.optString("cert").ifEmpty { throw SyncError.Auth("missing certificate") }
        val assertion = pair.signAssertion(audience, expiresInSecs = 60)
        return "$cert~$assertion"
    }

    private suspend fun getJSON(path: String, bearer: String): JSONObject {
        val response = sendRequest(URL(authBase + path), "GET", ByteArray(0), mapOf("Authorization" to "Bearer $bearer"))
        val any = parseBodyOrThrow(response)
        return any as? JSONObject ?: JSONObject()
    }

    internal class RawResponse(val code: Int, val body: ByteArray)

    private suspend fun sendRequest(url: URL, method: String, body: ByteArray, headers: Map<String, String>): RawResponse =
        withContext(Dispatchers.IO) {
            val requestHeaders = linkedMapOf<String, String>()
            requestHeaders["User-Agent"] = userAgent
            if (body.isNotEmpty()) requestHeaders["Content-Type"] = "application/json"
            requestHeaders["Accept"] = "application/json"
            requestHeaders.putAll(headers)
            val response = transport.execute(
                SyncHttpRequest(
                    method = method,
                    url = url,
                    headers = requestHeaders,
                    body = if (method == "GET") null else body,
                ),
            )
            RawResponse(response.statusCode, response.body)
        }

    internal fun parseBodyOrThrow(
        response: RawResponse,
        sessionContext: Boolean = false,
        deviceContext: Boolean = false,
    ): Any? {
        val text = String(response.body, Charsets.UTF_8)
        val parsed: Any? = runCatching { JSONTokener(text).nextValue() }.getOrNull()
        if (response.code !in 200..299) {
            val obj = parsed as? JSONObject
            val errno = obj?.optInt("errno", -1) ?: -1
            if (deviceContext && (
                    errno == DeviceException.UNKNOWN_DEVICE ||
                        errno == DeviceException.DEVICE_SESSION_CONFLICT
                    )
            ) {
                throw DeviceException(
                    errno,
                    obj?.optString("message")?.takeIf { it.isNotEmpty() } ?: "Device registration refused",
                )
            }
            if (errno == 103) throw SyncError.TotpRequired
            val message = obj?.optString("message")?.takeIf { it.isNotEmpty() }
                ?: obj?.optString("error")?.takeIf { it.isNotEmpty() }
                ?: "HTTP ${response.code}"
            val sessionInvalid = sessionContext && response.code == 401 && errno == 110
            throw SyncError.Auth(message, sessionInvalid = sessionInvalid)
        }
        return parsed ?: JSONObject()
    }

    companion object {
        const val authBase = "https://api.accounts.firefox.com/v1"
        val tokenServerURL = URL("https://token.services.mozilla.com/1.0/sync/1.5")
        const val TOKEN_SERVER_AUDIENCE = "https://token.services.mozilla.com"

        /** Firefox desktop client_id, fxa-credentials grant, oldsync scope. */
        const val OAUTH_CLIENT_ID = "5882386c6d801776"
        const val OLD_SYNC_SCOPE = "https://identity.mozilla.com/apps/oldsync"

        const val userAgent = "Etched-Sync/1.0 (Android)"
    }
}

internal class RSAKeyPair private constructor(
    private val privateKey: PrivateKey,
    val modulusB64URL: String,
    val exponentB64URL: String,
) {
    fun signAssertion(audience: String, expiresInSecs: Long): String {
        val header = base64url(JSONObject().put("alg", "RS256").toString().toByteArray(Charsets.UTF_8))
        val expMs = System.currentTimeMillis() + expiresInSecs * 1000
        val payloadJson = JSONObject().put("aud", audience).put("exp", expMs)
        val payload = base64url(payloadJson.toString().toByteArray(Charsets.UTF_8))
        val signingInput = "$header.$payload".toByteArray(Charsets.UTF_8)
        val signature = Signature.getInstance("SHA256withRSA").run {
            initSign(privateKey)
            update(signingInput)
            sign()
        }
        return "$header.$payload.${base64url(signature)}"
    }

    companion object {
        fun generate(): RSAKeyPair {
            val generator = KeyPairGenerator.getInstance("RSA")
            generator.initialize(2048, SecureRandom())
            val pair = generator.generateKeyPair()
            val pub = pair.public as RSAPublicKey
            var modulusBytes = pub.modulus.toByteArray()
            if (modulusBytes.size > 1 && modulusBytes.first() == 0.toByte()) {
                modulusBytes = modulusBytes.copyOfRange(1, modulusBytes.size)
            }
            var exponentBytes = pub.publicExponent.toByteArray()
            if (exponentBytes.size > 1 && exponentBytes.first() == 0.toByte()) {
                exponentBytes = exponentBytes.copyOfRange(1, exponentBytes.size)
            }
            return RSAKeyPair(
                privateKey = pair.private,
                modulusB64URL = base64url(modulusBytes),
                exponentB64URL = base64url(exponentBytes),
            )
        }

        internal fun bigIntegerFrom(bytes: ByteArray): BigInteger = BigInteger(1, bytes)
    }
}

internal fun base64url(data: ByteArray): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(data)
