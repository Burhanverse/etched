// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser, commit 4f75150), GPL-3.0

package com.etched.browser.syncmozilla

import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Base64

data class CollectionRead(
    val records: List<JSONObject>,
    val lastModified: String?,
)

sealed class PutOutcome {
    object Applied : PutOutcome()
    data class PreconditionFailed(val lastModified: String?) : PutOutcome()
}

sealed class PostOutcome {
    object Applied : PostOutcome()
    data class PreconditionFailed(val lastModified: String?) : PostOutcome()

    data class PartialFailure(
        val success: Set<String>,
        val failed: Map<String, String>,
        val missingIds: List<String>,
    ) : PostOutcome()
}

/**
 * Firefox Sync 1.5 storage client with Hawk signing, percent-encoded BSO ids,
 * pagination, conditional writes, and `crypto/keys` bootstrap (SPEC §6–§7.2).
 * All network entry points block; callers must stay off the main thread.
 */
class SyncClient internal constructor(
    private val creds: TokenServerCreds,
    kB: ByteArray?,
    preloadedDefaultKeys: SyncCrypto.KeyBundle?,
    preloadedCollectionKeys: Map<String, SyncCrypto.KeyBundle>?,
    private val transport: SyncHttpTransport,
) {
    private val defaultKeys: SyncCrypto.KeyBundle
    private val collectionKeys: Map<String, SyncCrypto.KeyBundle>

    init {
        if (preloadedDefaultKeys != null && preloadedCollectionKeys != null) {
            defaultKeys = preloadedDefaultKeys
            collectionKeys = preloadedCollectionKeys
        } else {
            val syncKeys = SyncCrypto.syncKeyBundle(requireNotNull(kB) { "kB required when keys are not preloaded" })
            val loaded = fetchCollectionKeys(creds, syncKeys)
            defaultKeys = loaded.first
            collectionKeys = loaded.second
        }
    }

    constructor(
        creds: TokenServerCreds,
        kB: ByteArray,
        transport: SyncHttpTransport = UrlConnectionTransport(),
    ) : this(creds, kB, null, null, transport)

    internal constructor(
        creds: TokenServerCreds,
        defaultKeys: SyncCrypto.KeyBundle,
        collectionKeys: Map<String, SyncCrypto.KeyBundle>,
        transport: SyncHttpTransport = UrlConnectionTransport(),
    ) : this(creds, null, defaultKeys, collectionKeys, transport)

    fun keys(forCollection: String): SyncCrypto.KeyBundle =
        collectionKeys[forCollection] ?: defaultKeys

    fun infoCollections(): Map<String, Double> {
        val obj = requestJSONObject(method = "GET", path = "/info/collections")
        val out = linkedMapOf<String, Double>()
        for (key in obj.keys()) {
            when (val v = obj.opt(key)) {
                is Double -> out[key] = v
                is Int -> out[key] = v.toDouble()
                is Long -> out[key] = v.toDouble()
            }
        }
        return out
    }

    fun metaGlobalPayload(): String? {
        val record = requestJSONObject(method = "GET", path = "/storage/meta/global", allowMissing = true)
        return record.opt("payload") as? String
    }

    fun getRecords(collection: String): List<JSONObject> {
        val records = mutableListOf<JSONObject>()
        var offset: String? = null
        var pages = 0
        while (pages < 50) {
            var path = "/storage/$collection?full=1&limit=2500"
            if (!offset.isNullOrEmpty()) {
                path += "&offset=" + encodeUnreserved(offset)
            }
            val result = requestPage(path)
            records += result.page
            pages++
            if (result.nextOffset.isNullOrEmpty() || result.page.isEmpty() || result.nextOffset == offset) break
            offset = result.nextOffset
        }
        return records
    }

    fun getCollectionWithMetadata(collection: String): CollectionRead {
        var restarts = 0
        while (true) {
            val records = mutableListOf<JSONObject>()
            var offset: String? = null
            var pages = 0
            var lastModified: String? = null
            var preconditionFailed = false
            var complete = false
            while (pages < 50) {
                var path = "/storage/$collection?full=1&limit=2500"
                if (!offset.isNullOrEmpty()) {
                    path += "&offset=" + encodeUnreserved(offset)
                }
                val response = requestRaw(
                    creds = this.creds,
                    method = "GET",
                    path = path,
                    ifUnmodifiedSince = if (offset.isNullOrEmpty()) null else lastModified,
                    allowPreconditionFailed = true,
                )
                if (response.statusCode == 412) {
                    preconditionFailed = true
                    break
                }
                if (lastModified == null) lastModified = response.header("X-Last-Modified")
                val result = pageFrom(response, strict = true)
                records += result.page
                pages++
                if (result.nextOffset.isNullOrEmpty()) {
                    complete = true
                    break
                }
                if (result.nextOffset == offset) break
                offset = result.nextOffset
            }
            if (!preconditionFailed) {
                if (!complete) throw SyncError.IncompleteRead
                return CollectionRead(records, lastModified ?: "0")
            }
            if (restarts >= 1) throw SyncError.Conflict("collection '$collection' changed while reading")
            restarts++
        }
    }

    fun getRecentRecords(collection: String, limit: Int): List<JSONObject> =
        requestPage("/storage/$collection?full=1&limit=$limit&sort=newest").page

    fun decryptRecord(collection: String, record: JSONObject, requirePayload: Boolean = false): JSONObject {
        val payload = record.optString("payload")
        if (payload.isEmpty()) {
            if (requirePayload) throw SyncError.IncompleteRead
            return JSONObject()
        }
        val data = SyncCrypto.decryptBSO(payloadJSON = payload, keys = keys(collection))
        return JSONObject(String(data, Charsets.UTF_8))
    }

    fun putRecord(collection: String, id: String, obj: JSONObject) {
        val body = SyncCrypto.encryptBSO(obj.toString().toByteArray(Charsets.UTF_8), keys(collection))
        val bso = JSONObject().put("payload", body)
        requestJSONObject(
            method = "PUT",
            path = "/storage/$collection/${encodedBSOId(id)}",
            json = bso,
            allowMissing = false,
        )
    }

    fun putRecord(
        collection: String,
        id: String,
        obj: JSONObject,
        ifUnmodifiedSince: String?,
    ): PutOutcome {
        if (ifUnmodifiedSince == null) {
            putRecord(collection, id, obj)
            return PutOutcome.Applied
        }
        val body = SyncCrypto.encryptBSO(obj.toString().toByteArray(Charsets.UTF_8), keys(collection))
        val bso = JSONObject().put("payload", body)
        val response = requestRaw(
            creds = this.creds,
            method = "PUT",
            path = "/storage/$collection/${encodedBSOId(id)}",
            json = bso,
            allowMissing = false,
            ifUnmodifiedSince = ifUnmodifiedSince,
            allowPreconditionFailed = true,
        )
        if (response.statusCode == 412) {
            return PutOutcome.PreconditionFailed(response.header("X-Last-Modified"))
        }
        return PutOutcome.Applied
    }

    fun postRecords(
        collection: String,
        records: List<JSONObject>,
        ifUnmodifiedSince: String? = null,
    ): PostOutcome {
        val array = JSONArray()
        val requestedIds = mutableListOf<String>()
        for (record in records) {
            val id = record.optString("id")
            require(id.isNotEmpty()) { "postRecords: every record needs an id" }
            requestedIds += id
            val payload = SyncCrypto.encryptBSO(record.toString().toByteArray(Charsets.UTF_8), keys(collection))
            array.put(JSONObject().put("id", id).put("payload", payload))
        }
        val response = requestRaw(
            creds = this.creds,
            method = "POST",
            path = "/storage/$collection",
            json = array,
            allowMissing = false,
            ifUnmodifiedSince = ifUnmodifiedSince,
            allowPreconditionFailed = true,
        )
        if (response.statusCode == 412) {
            return PostOutcome.PreconditionFailed(response.header("X-Last-Modified"))
        }
        val parsed = runCatching { JSONObject(String(response.body, Charsets.UTF_8)) }.getOrNull()
            ?: JSONObject()
        val successArr = parsed.optJSONArray("success") ?: JSONArray()
        val success = buildSet {
            for (i in 0 until successArr.length()) {
                (successArr.opt(i) as? String)?.let { add(it) }
            }
        }
        val failedObj = parsed.optJSONObject("failed") ?: JSONObject()
        val failed = linkedMapOf<String, String>()
        for (key in failedObj.keys()) {
            failed[key] = failedObj.optString(key)
        }
        val missing = requestedIds.filter { !success.contains(it) }
        if (failed.isNotEmpty() || missing.isNotEmpty()) {
            return PostOutcome.PartialFailure(success = success, failed = failed, missingIds = missing)
        }
        return PostOutcome.Applied
    }

    fun putTombstone(collection: String, id: String) {
        putRecord(
            collection = collection,
            id = id,
            obj = JSONObject().put("id", id).put("deleted", true),
        )
    }

    private data class PageResult(val page: List<JSONObject>, val nextOffset: String?)

    private fun fetchCollectionKeys(
        creds: TokenServerCreds,
        syncKeys: SyncCrypto.KeyBundle,
    ): Pair<SyncCrypto.KeyBundle, Map<String, SyncCrypto.KeyBundle>> {
        val record = requestJSONObject(creds = creds, method = "GET", path = "/storage/crypto/keys", allowMissing = true)
        if (!record.has("payload")) {
            bootstrapCryptoKeys(creds, syncKeys)
            return fetchCollectionKeys(creds, syncKeys)
        }
        val payload = record.optString("payload")
        if (payload.isEmpty()) throw SyncError.Crypto("crypto/keys")
        val plain = SyncCrypto.decryptBSO(payloadJSON = payload, keys = syncKeys)
        val obj = JSONObject(String(plain, Charsets.UTF_8))

        fun bundle(array: Any?): SyncCrypto.KeyBundle {
            val arr = array as? JSONArray ?: throw SyncError.Crypto("collection key")
            val encB64 = arr.optString(0)
            val hmacB64 = arr.optString(1)
            if (arr.length() < 2) throw SyncError.Crypto("collection key")
            val enc = SyncCrypto.b64decode(encB64) ?: throw SyncError.Crypto("collection key")
            val hmac = SyncCrypto.b64decode(hmacB64) ?: throw SyncError.Crypto("collection key")
            if (enc.size != 32 || hmac.size != 32) throw SyncError.Crypto("collection key")
            return SyncCrypto.KeyBundle(enc, hmac)
        }

        val def = bundle(obj.opt("default"))
        val map = linkedMapOf<String, SyncCrypto.KeyBundle>()
        val cols = obj.optJSONObject("collections")
        if (cols != null) {
            for (name in cols.keys()) {
                map[name] = bundle(cols.opt(name))
            }
        }
        return def to map
    }

    private fun bootstrapCryptoKeys(creds: TokenServerCreds, syncKeys: SyncCrypto.KeyBundle) {
        val enc = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val hmac = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val objectJson = JSONObject()
            .put(
                "default",
                JSONArray()
                    .put(Base64.getEncoder().encodeToString(enc))
                    .put(Base64.getEncoder().encodeToString(hmac)),
            )
            .put("collections", JSONObject())
        val payload = SyncCrypto.encryptBSO(objectJson.toString().toByteArray(Charsets.UTF_8), syncKeys)
        requestRaw(
            creds = creds,
            method = "PUT",
            path = "/storage/crypto/keys",
            json = JSONObject().put("payload", payload),
            allowMissing = false,
            ifUnmodifiedSince = "0",
            allowPreconditionFailed = true,
        )
    }

    private fun requestJSONObject(
        creds: TokenServerCreds? = null,
        method: String,
        path: String,
        json: JSONObject? = null,
        allowMissing: Boolean = true,
    ): JSONObject {
        val raw = requestRaw(creds ?: this.creds, method, path, json, allowMissing)
        if (raw.body.isEmpty()) return JSONObject()
        val text = String(raw.body, Charsets.UTF_8)
        val trimmed = text.trim()
        if (trimmed.isNotEmpty() && (trimmed.first().isDigit() || trimmed.first() == '-')) {
            return JSONObject()
        }
        return runCatching { JSONTokener(text).nextValue() }.getOrNull() as? JSONObject ?: JSONObject()
    }

    private fun requestPage(path: String): PageResult =
        pageFrom(requestRaw(this.creds, "GET", path))

    private fun pageFrom(raw: SyncHttpResponse, strict: Boolean = false): PageResult {
        if (raw.statusCode == 404) return PageResult(emptyList(), null)
        if (raw.body.isEmpty()) {
            if (strict) throw SyncError.Network("malformed collection page")
            return PageResult(emptyList(), null)
        }
        val list = mutableListOf<JSONObject>()
        val arr = try {
            JSONArray(String(raw.body, Charsets.UTF_8))
        } catch (_: JSONException) {
            throw SyncError.Network("malformed collection page")
        }
        for (i in 0 until arr.length()) {
            val element = arr.opt(i)
            when {
                element is JSONObject -> list.add(element)
                strict -> throw SyncError.Network("malformed collection page")
            }
        }
        return PageResult(list, raw.header("X-Weave-Next-Offset"))
    }

    private fun requestRaw(
        creds: TokenServerCreds,
        method: String,
        path: String,
        json: Any? = null,
        allowMissing: Boolean = true,
        ifUnmodifiedSince: String? = null,
        allowPreconditionFailed: Boolean = false,
    ): SyncHttpResponse {
        val fullURLString = creds.apiEndpoint.trimEnd('/') + path
        val url = URL(fullURLString)
        if (url.protocol != "https") throw SyncError.Network("insecure sync endpoint")
        var resource = fullURLString
        val schemeEnd = resource.indexOf("://")
        if (schemeEnd >= 0) {
            val afterScheme = resource.substring(schemeEnd + 3)
            val slash = afterScheme.indexOf('/')
            resource = if (slash >= 0) afterScheme.substring(slash) else "/"
        }
        val body: ByteArray = json?.toString()?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
        val headers = linkedMapOf<String, String>()
        headers["User-Agent"] = FxAClient.userAgent
        if (json != null) headers["Content-Type"] = "application/json"
        ifUnmodifiedSince?.let { headers["X-If-Unmodified-Since"] = it }
        val hash = if (body.isEmpty()) null else HawkAuth.payloadHash(body)
        headers["Authorization"] = HawkAuth.authorization(
            method = method,
            url = url,
            id = creds.hawkID,
            key = creds.hawkKey,
            payloadHash = hash,
            resource = resource,
        )
        val response = transport.execute(
            SyncHttpRequest(
                method = method,
                url = url,
                headers = headers,
                body = if (json != null) body else null,
            ),
        )
        if (response.statusCode == 412 && allowPreconditionFailed) return response
        if (response.statusCode == 404 && allowMissing) return response
        if (response.statusCode == 401) throw SyncError.Unauthorized("HTTP 401 $method $path")
        if (response.statusCode !in 200..299) {
            var detail = "HTTP ${response.statusCode} $method $path"
            for (header in listOf("WWW-Authenticate", "X-Timestamp")) {
                response.header(header)?.let { detail += " | $header: $it" }
            }
            throw SyncError.Network(detail)
        }
        return response
    }

    companion object {
        fun encodedBSOId(id: String): String {
            val sb = StringBuilder()
            for (b in id.toByteArray(Charsets.UTF_8)) {
                val c = b.toInt() and 0xFF
                val unreserved =
                    c in 'A'.code..'Z'.code || c in 'a'.code..'z'.code ||
                        c in '0'.code..'9'.code || c == '-'.code || c == '.'.code ||
                        c == '_'.code || c == '~'.code
                if (unreserved) {
                    sb.append(c.toChar())
                } else {
                    sb.append('%').append("%02X".format(c))
                }
            }
            return sb.toString()
        }

        private fun encodeUnreserved(value: String): String =
            URLEncoder.encode(value, Charsets.UTF_8.name())
                .replace("+", "%20")
                .replace("%7E", "~")

        fun isCancellationError(e: Throwable): Boolean =
            e is CancellationException ||
                (e.message?.contains("canceled", ignoreCase = true) == true &&
                    (e is IOException || e.cause is IOException))
    }
}

data class TokenServerCreds(
    val uid: String,
    val apiEndpoint: String,
    val hawkID: String,
    val hawkKey: ByteArray,
    val expiresAtMillis: Long,
) {
    override fun equals(other: Any?): Boolean = other is TokenServerCreds &&
        other.uid == uid && other.apiEndpoint == apiEndpoint && other.hawkID == hawkID &&
        other.expiresAtMillis == expiresAtMillis

    override fun hashCode(): Int = uid.hashCode() * 31 + expiresAtMillis.hashCode()
}
