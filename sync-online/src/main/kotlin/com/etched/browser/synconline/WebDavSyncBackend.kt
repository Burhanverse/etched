// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.synconline

import com.etched.browser.browser.sync.SyncFileEntry
import com.etched.browser.browser.sync.SyncFolderBackend
import com.etched.browser.browser.sync.SyncIds
import com.etched.browser.browser.sync.SyncStorageException
import com.etched.browser.browser.sync.SyncVaultStorage
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

/**
 * WebDAV implementation of [SyncFolderBackend] using OkHttp with system TLS certificates only.
 * Never logs URLs, usernames, passwords, tokens, or response bodies.
 */
class WebDavSyncBackend(
    config: WebDavConfig,
    allowLoopbackHttpForTests: Boolean = false,
    private val client: OkHttpClient = defaultClient(),
) : SyncFolderBackend {

    override val requiresNetwork: Boolean = true

    private val baseUrlStr: String = WebDavUrlRules.normalizeBaseUrl(config.baseUrl, allowLoopbackHttpForTests)
        ?: throw SyncStorageException.FolderUnavailable("WebDAV URL must use https:// without embedded credentials or query parameters.")
    private val baseUrl: HttpUrl = baseUrlStr.toHttpUrl()
    private val authHeader: String? = if (config.username.isNotEmpty() || config.password.isNotEmpty()) {
        Credentials.basic(config.username, config.password, Charsets.UTF_8)
    } else {
        null
    }

    private data class CachedSmallFile(val etag: String?, val sizeBytes: Long, val bytes: ByteArray)

    // Small bounded cache strictly for metadata files (vault.meta / manifest) to leverage ETag / 304.
    private val cacheLock = Any()
    private val smallFileCache = object : LinkedHashMap<String, CachedSmallFile>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedSmallFile>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    override fun folderDisplayName(): String = WebDavUrlRules.displayNameFor(baseUrlStr)

    fun testConnection(): WebDavTestResult {
        return try {
            val url = WebDavUrlRules.resolveChildUrl(baseUrl, "", asCollection = true)
                ?: return WebDavTestResult(false, message = "Invalid WebDAV server URL.")
            executeWithSameOriginRedirects("PROPFIND", url, headers = mapOf("Depth" to "0"), body = PROPFIND_BODY.toRequestBody(XML_MEDIA_TYPE)) { resp ->
                when (resp.code) {
                    200, 207 -> {
                        val resolved = runCatching { SyncVaultStorage.resolveFolder(this) }.getOrNull()
                        if (resolved?.error != null) {
                            WebDavTestResult(false, message = resolved.error.orEmpty())
                        } else if (resolved?.hasExistingVault == true) {
                            WebDavTestResult(true, hasExistingVault = true, message = "Existing sync data found: enter passphrase")
                        } else {
                            WebDavTestResult(true, hasExistingVault = false, message = "Connected — ready to create sync vault")
                        }
                    }
                    401 -> WebDavTestResult(false, message = "Wrong username or password.")
                    403 -> WebDavTestResult(false, message = "Access denied by server.")
                    404 -> WebDavTestResult(false, message = "Folder not found on server.")
                    429 -> WebDavTestResult(false, message = "Server is busy. Try again shortly.")
                    else -> WebDavTestResult(false, message = "Server returned HTTP ${resp.code}.")
                }
            }
        } catch (e: SyncStorageException.AuthFailed) {
            WebDavTestResult(false, message = e.message ?: "Wrong username or password.")
        } catch (e: SyncStorageException.RateLimited) {
            WebDavTestResult(false, message = e.message ?: "Server is busy. Try again shortly.")
        } catch (e: SyncStorageException) {
            WebDavTestResult(false, message = e.message ?: "Could not connect to WebDAV server.")
        } catch (_: Exception) {
            WebDavTestResult(false, message = "Could not connect to WebDAV server.")
        }
    }

    override fun list(dirPath: String): List<SyncFileEntry> {
        val url = resolveUrl(dirPath, asCollection = true)
        val selfKey = WebDavUrlRules.normalizedPathKey(url.encodedPath)
        return executeWithSameOriginRedirects(
            method = "PROPFIND",
            url = url,
            headers = mapOf("Depth" to "1"),
            body = PROPFIND_BODY.toRequestBody(XML_MEDIA_TYPE),
        ) { resp ->
            when (resp.code) {
                200, 207 -> {
                    val xml = readBoundedBody(resp, WebDavXmlParser.MAX_XML_BYTES)
                    val resources = try {
                        WebDavXmlParser.parseMultistatus(xml)
                    } catch (_: Exception) {
                        throw SyncStorageException.VaultCorrupt("Server returned an invalid directory listing.")
                    }
                    resources.filter { it.hrefPath != selfKey && it.name.isNotEmpty() }.map {
                        SyncFileEntry(
                            name = it.name,
                            isDirectory = it.isCollection,
                            sizeBytes = it.sizeBytes,
                            lastModifiedMs = it.lastModifiedMs,
                            etag = it.etag,
                        )
                    }
                }
                404 -> emptyList()
                else -> throw mapErrorStatus(resp)
            }
        }
    }

    override fun stat(filePath: String): SyncFileEntry? {
        val clean = filePath.trim().trim('/')
        val url = resolveUrl(clean, asCollection = false)
        val targetKey = WebDavUrlRules.normalizedPathKey(url.encodedPath)
        return executeWithSameOriginRedirects(
            method = "PROPFIND",
            url = url,
            headers = mapOf("Depth" to "0"),
            body = PROPFIND_BODY.toRequestBody(XML_MEDIA_TYPE),
        ) { resp ->
            when (resp.code) {
                200, 207 -> {
                    val xml = readBoundedBody(resp, WebDavXmlParser.MAX_XML_BYTES)
                    val resources = try {
                        WebDavXmlParser.parseMultistatus(xml)
                    } catch (_: Exception) {
                        throw SyncStorageException.VaultCorrupt("Server returned invalid file metadata.")
                    }
                    val match = resources.firstOrNull { it.hrefPath == targetKey } ?: resources.firstOrNull() ?: return@executeWithSameOriginRedirects null
                    val name = match.name.ifBlank { clean.substringAfterLast('/') }
                    SyncFileEntry(
                        name = name,
                        isDirectory = match.isCollection,
                        sizeBytes = match.sizeBytes,
                        lastModifiedMs = match.lastModifiedMs,
                        etag = match.etag,
                    )
                }
                404 -> null
                else -> throw mapErrorStatus(resp)
            }
        }
    }

    override fun readBytes(filePath: String, maxBytes: Int): ByteArray? {
        val clean = filePath.trim().trim('/')
        val url = resolveUrl(clean, asCollection = false)
        val cached = synchronized(cacheLock) { smallFileCache[clean] }
        val headers = if (cached?.etag != null) mapOf("If-None-Match" to cached.etag) else emptyMap()
        return executeWithSameOriginRedirects("GET", url, headers = headers) { resp ->
            when (resp.code) {
                304 -> cached?.bytes?.copyOf()
                200 -> {
                    val bytes = readBoundedBody(resp, maxBytes)
                    val etag = WebDavUrlRules.normalizeEtag(resp.header("ETag"))
                    if (bytes.size <= MAX_CACHED_FILE_BYTES && isCacheableMetadataPath(clean)) {
                        synchronized(cacheLock) {
                            smallFileCache[clean] = CachedSmallFile(etag, bytes.size.toLong(), bytes.copyOf())
                        }
                    }
                    bytes
                }
                404 -> {
                    synchronized(cacheLock) { smallFileCache.remove(clean) }
                    null
                }
                else -> throw mapErrorStatus(resp)
            }
        }
    }

    override fun writeBytes(filePath: String, bytes: ByteArray) {
        val clean = filePath.trim().trim('/')
        ensureParentDirs(clean)
        val url = resolveUrl(clean, asCollection = false)
        val reqBody = bytes.toRequestBody(OCTET_STREAM)
        executeWithSameOriginRedirects("PUT", url, body = reqBody) { resp ->
            when (resp.code) {
                200, 201, 204 -> {
                    val etag = WebDavUrlRules.normalizeEtag(resp.header("ETag"))
                    if (bytes.size <= MAX_CACHED_FILE_BYTES && isCacheableMetadataPath(clean)) {
                        synchronized(cacheLock) {
                            smallFileCache[clean] = CachedSmallFile(etag, bytes.size.toLong(), bytes.copyOf())
                        }
                    } else {
                        synchronized(cacheLock) { smallFileCache.remove(clean) }
                    }
                }
                else -> throw mapErrorStatus(resp, isWrite = true)
            }
        }
    }

    override fun writeBytesIfAbsent(filePath: String, bytes: ByteArray): Boolean {
        val clean = filePath.trim().trim('/')
        if (stat(clean) != null) return false
        ensureParentDirs(clean)
        val url = resolveUrl(clean, asCollection = false)
        val expectedSha = SyncIds.sha256Hex(bytes)
        val result = executeWithSameOriginRedirects(
            method = "PUT",
            url = url,
            headers = mapOf("If-None-Match" to "*"),
            body = bytes.toRequestBody(OCTET_STREAM),
        ) { resp ->
            when (resp.code) {
                412 -> false
                201, 204 -> true
                200 -> {
                    // Server answered 200 (may have overwritten without honouring If-None-Match: *).
                    // Verify bytes match before claiming ownership.
                    true
                }
                else -> throw mapErrorStatus(resp, isWrite = true)
            }
        }
        if (!result) return false
        synchronized(cacheLock) { smallFileCache.remove(clean) }
        val readBack = readBytes(clean, maxBytes = (bytes.size + 4096).coerceAtLeast(65_536)) ?: return false
        return readBack.size == bytes.size && SyncIds.sha256Hex(readBack) == expectedSha
    }

    override fun rename(filePath: String, newName: String): Boolean {
        val clean = filePath.trim().trim('/')
        if (newName.isBlank() || newName.contains('/') || newName.contains('\\') || newName == ".." || newName == ".") {
            return false
        }
        val parent = clean.substringBeforeLast('/', missingDelimiterValue = "")
        val destRel = if (parent.isEmpty()) newName else "$parent/$newName"
        val srcUrl = resolveUrl(clean, asCollection = false)
        val destUrl = resolveUrl(destRel, asCollection = false)
        return try {
            executeWithSameOriginRedirects(
                method = "MOVE",
                url = srcUrl,
                headers = mapOf(
                    "Destination" to destUrl.toString(),
                    "Overwrite" to "T",
                ),
            ) { resp ->
                when (resp.code) {
                    200, 201, 204 -> {
                        synchronized(cacheLock) {
                            smallFileCache.remove(clean)
                            smallFileCache.remove(destRel)
                        }
                        true
                    }
                    404, 412 -> false
                    else -> throw mapErrorStatus(resp, isWrite = true)
                }
            }
        } catch (e: SyncStorageException.StorageFull) {
            throw e
        } catch (e: SyncStorageException.AuthFailed) {
            throw e
        } catch (e: SyncStorageException.RateLimited) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    override fun delete(filePath: String): Boolean {
        val clean = filePath.trim().trim('/')
        val url = resolveUrl(clean, asCollection = false)
        return try {
            executeWithSameOriginRedirects("DELETE", url) { resp ->
                synchronized(cacheLock) { smallFileCache.remove(clean) }
                when (resp.code) {
                    200, 202, 204, 404 -> true
                    else -> throw mapErrorStatus(resp)
                }
            }
        } catch (e: SyncStorageException.AuthFailed) {
            throw e
        } catch (e: SyncStorageException.RateLimited) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    override fun mkdirs(dirPath: String) {
        val clean = dirPath.trim().trim('/')
        if (clean.isEmpty()) return
        val segments = clean.split('/').filter { it.isNotEmpty() }
        var current = ""
        for (seg in segments) {
            current = if (current.isEmpty()) seg else "$current/$seg"
            val url = resolveUrl(current, asCollection = true)
            executeWithSameOriginRedirects("MKCOL", url) { resp ->
                when (resp.code) {
                    201, 405 -> Unit // 405 means collection already exists on Nextcloud/Apache/dufs
                    409 -> {
                        // Either parent missing or collection conflict; confirm via stat.
                        if (stat(current)?.isDirectory != true) {
                            throw mapErrorStatus(resp, isWrite = true)
                        }
                    }
                    301, 302 -> {
                        if (stat(current)?.isDirectory != true) {
                            throw mapErrorStatus(resp, isWrite = true)
                        }
                    }
                    else -> throw mapErrorStatus(resp, isWrite = true)
                }
            }
        }
    }

    private fun ensureParentDirs(cleanFilePath: String) {
        val parent = cleanFilePath.substringBeforeLast('/', missingDelimiterValue = "")
        if (parent.isNotEmpty()) mkdirs(parent)
    }

    private fun resolveUrl(relPath: String, asCollection: Boolean): HttpUrl =
        WebDavUrlRules.resolveChildUrl(baseUrl, relPath, asCollection)
            ?: throw SyncStorageException.FolderUnavailable("Invalid sync path.")

    private fun <T> executeWithSameOriginRedirects(
        method: String,
        url: HttpUrl,
        headers: Map<String, String> = emptyMap(),
        body: okhttp3.RequestBody? = null,
        handler: (Response) -> T,
    ): T {
        var currentUrl = url
        var hops = 0
        while (true) {
            val reqBuilder = Request.Builder()
                .url(currentUrl)
                .method(method, body)
                .header("Accept", "*/*")
            if (authHeader != null) {
                reqBuilder.header("Authorization", authHeader)
            }
            for ((k, v) in headers) {
                reqBuilder.header(k, v)
            }
            val resp = try {
                client.newCall(reqBuilder.build()).execute()
            } catch (e: SocketTimeoutException) {
                throw SyncStorageException.FolderUnavailable("WebDAV connection timed out.", e)
            } catch (e: SSLException) {
                throw SyncStorageException.FolderUnavailable("Secure HTTPS connection failed.", e)
            } catch (e: IOException) {
                throw SyncStorageException.FolderUnavailable("Could not reach the WebDAV server.", e)
            }
            resp.use { r ->
                if (r.code in REDIRECT_CODES) {
                    val loc = r.header("Location") ?: return handler(r)
                    val target = currentUrl.resolve(loc)
                        ?: throw SyncStorageException.FolderUnavailable("Server returned an invalid redirect.")
                    if (!WebDavUrlRules.isSameOrigin(currentUrl, target)) {
                        throw SyncStorageException.FolderUnavailable("Blocked redirect to a different server.")
                    }
                    if (++hops > MAX_REDIRECTS) {
                        throw SyncStorageException.FolderUnavailable("Too many redirects from WebDAV server.")
                    }
                    currentUrl = target
                } else {
                    return handler(r)
                }
            }
        }
    }

    private fun readBoundedBody(resp: Response, maxBytes: Int): ByteArray {
        val declared = resp.body?.contentLength() ?: -1L
        if (declared > maxBytes) {
            throw SyncStorageException.VaultCorrupt("Remote sync file exceeds size limit.")
        }
        val stream = resp.body?.byteStream() ?: return ByteArray(0)
        stream.use { s ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val n = s.read(buf)
                if (n < 0) break
                total += n
                if (total > maxBytes) {
                    throw SyncStorageException.VaultCorrupt("Remote sync file exceeds size limit.")
                }
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }

    private fun mapErrorStatus(resp: Response, isWrite: Boolean = false): SyncStorageException = when (resp.code) {
        401 -> SyncStorageException.AuthFailed("Wrong username or password.")
        403 -> SyncStorageException.PermissionLost("Server denied access to the sync folder.")
        404 -> SyncStorageException.FolderUnavailable("Sync folder not found on server.")
        409 -> if (isWrite) SyncStorageException.WriteFailed("Server reported a conflict while saving.") else SyncStorageException.FolderUnavailable("Sync folder conflict on server.")
        412 -> SyncStorageException.PreconditionFailed("Remote file changed while syncing.")
        429 -> {
            val retryAfter = WebDavUrlRules.parseRetryAfterSeconds(resp.header("Retry-After"))
            val suffix = if (retryAfter != null) " Retry in ${retryAfter}s." else ""
            SyncStorageException.RateLimited("Server is rate-limiting requests.$suffix", retryAfter)
        }
        507 -> SyncStorageException.StorageFull("WebDAV server storage is full.")
        else -> if (isWrite) {
            SyncStorageException.WriteFailed("Upload failed (HTTP ${resp.code}).")
        } else {
            SyncStorageException.FolderUnavailable("WebDAV request failed (HTTP ${resp.code}).")
        }
    }

    private fun isCacheableMetadataPath(cleanPath: String): Boolean {
        val name = cleanPath.substringAfterLast('/')
        return name == SyncVaultStorage.VAULT_META_NAME || name.startsWith("manifest.")
    }

    companion object {
        private val XML_MEDIA_TYPE = "application/xml; charset=utf-8".toMediaType()
        private val OCTET_STREAM = "application/octet-stream".toMediaType()
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private const val MAX_REDIRECTS = 3
        private const val MAX_CACHE_ENTRIES = 64
        private const val MAX_CACHED_FILE_BYTES = 64 * 1024
        private const val PROPFIND_BODY = """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/><d:getlastmodified/><d:getetag/></d:prop></d:propfind>"""

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }
}
