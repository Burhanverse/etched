// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.synconline

import at.bitfire.dav4jvm.ktor.DavResource
import at.bitfire.dav4jvm.ktor.MultiStatusItem
import at.bitfire.dav4jvm.ktor.Response
import at.bitfire.dav4jvm.ktor.exception.DavException
import at.bitfire.dav4jvm.ktor.exception.HttpException
import at.bitfire.dav4jvm.ktor.exception.ServiceUnavailableException
import at.bitfire.dav4jvm.property.webdav.GetContentLength
import at.bitfire.dav4jvm.property.webdav.GetETag
import at.bitfire.dav4jvm.property.webdav.GetLastModified
import at.bitfire.dav4jvm.property.webdav.ResourceType
import at.bitfire.dav4jvm.property.webdav.WebDAV
import com.etched.browser.browser.sync.SyncFileEntry
import com.etched.browser.browser.sync.SyncFolderBackend
import com.etched.browser.browser.sync.SyncIds
import com.etched.browser.browser.sync.SyncStorageException
import com.etched.browser.browser.sync.SyncVaultStorage
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.content.ByteArrayContent
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.runBlocking
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.logging.Level
import java.util.logging.Logger
import javax.net.ssl.SSLException

/**
 * WebDAV implementation of [SyncFolderBackend] backed by dav4jvm 5.0.0 and Ktor's OkHttp engine.
 * - System TLS certificates only (no trust overrides).
 * - Disables automatic redirects and enforces strict same-origin + HTTPS check in an OkHttp
 *   interceptor BEFORE any credentials leave the device (closing dav4jvm's cross-host redirect gap).
 * - Silences dav4jvm's Logger so URLs, usernames, tokens, and titles are never logged.
 */
class WebDavSyncBackend(
    config: WebDavConfig,
    allowLoopbackHttpForTests: Boolean = false,
    private val connectTimeoutMs: Long = 15_000L,
    private val readTimeoutMs: Long = 30_000L,
    private val writeTimeoutMs: Long = 30_000L,
    private val callTimeoutMs: Long = 60_000L,
    private val pingMaxAttempts: Int = DEFAULT_PING_MAX_ATTEMPTS,
    private val pingRetryDelayMs: Long = DEFAULT_PING_RETRY_DELAY_MS,
    private val isMainThread: () -> Boolean = ::defaultIsMainThread,
) : SyncFolderBackend, AutoCloseable {

    override val requiresNetwork: Boolean = true

    private val baseUrlStr: String = WebDavUrlRules.normalizeBaseUrl(config.baseUrl, allowLoopbackHttpForTests)
        ?: throw SyncStorageException.FolderUnavailable("WebDAV URL must use https:// without embedded credentials or query parameters.")
    private val baseHttpUrl = baseUrlStr.toHttpUrl()
    private val baseKtorUrl: Url = Url(baseUrlStr)
    private val authHeader: String? = if (config.username.isNotEmpty() || config.password.isNotEmpty()) {
        Credentials.basic(config.username, config.password, Charsets.UTF_8)
    } else {
        null
    }

    private val lastRetryAfter = AtomicReference<String?>(null)
    private val silentLogger: Logger = Logger.getAnonymousLogger().apply {
        useParentHandlers = false
        level = Level.OFF
    }

    private val httpClient: HttpClient = HttpClient(OkHttp) {
        followRedirects = false
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = connectTimeoutMs
            requestTimeoutMillis = callTimeoutMs
            socketTimeoutMillis = readTimeoutMs
        }
        engine {
            config {
                followRedirects(false)
                followSslRedirects(false)
                retryOnConnectionFailure(false)
                connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
                readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
                writeTimeout(writeTimeoutMs, TimeUnit.MILLISECONDS)
                callTimeout(callTimeoutMs, TimeUnit.MILLISECONDS)
                // Enforce same-origin and HTTPS BEFORE sending credentials on any request or redirect.
                addInterceptor { chain ->
                    val req = chain.request()
                    val isSameOrigin = WebDavUrlRules.isSameOrigin(baseHttpUrl, req.url)
                    val isAllowedScheme = req.url.scheme == "https" ||
                        (allowLoopbackHttpForTests && req.url.scheme == "http" &&
                            (req.url.host == "127.0.0.1" || req.url.host == "localhost" || req.url.host == "::1"))
                    if (!isSameOrigin || !isAllowedScheme) {
                        throw IOException("Blocked redirect to a different or insecure server.")
                    }
                    val finalReq = if (authHeader != null && req.header("Authorization") == null) {
                        req.newBuilder().header("Authorization", authHeader).build()
                    } else if (!isSameOrigin) {
                        req.newBuilder().removeHeader("Authorization").build()
                    } else {
                        req
                    }
                    val resp = chain.proceed(finalReq)
                    if (resp.code == 429) {
                        lastRetryAfter.set(resp.header("Retry-After"))
                    }
                    resp
                }
            }
        }
    }

    private data class CachedSmallFile(val etag: String?, val sizeBytes: Long, val bytes: ByteArray)

    // Bounded cache strictly for small metadata files (vault.meta / manifest) to leverage ETag / 304.
    private val cacheLock = Any()
    private val smallFileCache = object : LinkedHashMap<String, CachedSmallFile>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedSmallFile>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    override fun folderDisplayName(): String = WebDavUrlRules.displayNameFor(baseUrlStr)

    override fun close() {
        runCatching { httpClient.close() }
    }

    override fun ping() {
        val attempts = pingMaxAttempts.coerceAtLeast(1)
        val res = davResource("", asCollection = true)
        var lastError: SyncStorageException? = null
        for (attempt in 1..attempts) {
            try {
                runBlocking {
                    res.propfind(0, WebDAV.ResourceType).collect { }
                }
                return
            } catch (e: Throwable) {
                val mapped = mapThrowable(e, isWrite = false)
                lastError = mapped
                if (attempt >= attempts || !isTransientPingFailure(e)) {
                    throw mapped
                }
                val retryAfterSec = (e as? ServiceUnavailableException)
                    ?.retryAfter
                    ?.let(WebDavUrlRules::parseRetryAfterSeconds)
                if (retryAfterSec != null && retryAfterSec > MAX_PING_RETRY_AFTER_SEC) {
                    throw SyncStorageException.FolderUnavailable(
                        "Server is waking up. Retry in ${retryAfterSec}s.",
                        e,
                    )
                }
                val delayMs = maxOf(
                    pingRetryDelayMs * attempt,
                    (retryAfterSec ?: 0L) * 1000L,
                )
                if (delayMs > 0L) {
                    try {
                        Thread.sleep(delayMs)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw SyncStorageException.FolderUnavailable("Sync ping interrupted.")
                    }
                }
            }
        }
        throw lastError ?: SyncStorageException.FolderUnavailable("Could not reach the WebDAV server.")
    }

    private fun isTransientPingFailure(t: Throwable): Boolean = when (t) {
        is HttpException -> t.statusCode == 502 || t.statusCode == 503 || t.statusCode == 504
        is SSLException -> false
        is SocketTimeoutException -> true
        is IOException -> t.message?.contains("redirect", ignoreCase = true) != true
        else -> t.javaClass.simpleName.contains("Timeout", ignoreCase = true)
    }

    fun testConnection(): WebDavTestResult {
        val res = davResource("", asCollection = true)
        return try {
            runBlocking {
                res.propfind(0, WebDAV.ResourceType).collect { }
            }
            val resolved = SyncVaultStorage.resolveFolder(this)
            when {
                resolved.error != null -> WebDavTestResult(false, message = resolved.error.orEmpty())
                resolved.hasExistingVault -> WebDavTestResult(true, hasExistingVault = true, message = "Existing sync data found: enter passphrase")
                else -> WebDavTestResult(true, hasExistingVault = false, message = "Connected — ready to create sync vault")
            }
        } catch (e: SyncStorageException.AuthFailed) {
            WebDavTestResult(false, message = e.message ?: "Wrong username or password.")
        } catch (e: SyncStorageException.RateLimited) {
            WebDavTestResult(false, message = e.message ?: "Server is busy. Try again shortly.")
        } catch (e: SyncStorageException) {
            WebDavTestResult(false, message = e.message ?: "Could not connect to WebDAV server.")
        } catch (e: Throwable) {
            val mapped = mapThrowable(e, isWrite = false)
            WebDavTestResult(false, message = mapped.message ?: "Could not connect to WebDAV server.")
        }
    }

    override fun list(dirPath: String): List<SyncFileEntry> {
        val clean = dirPath.trim().trim('/')
        val res = davResource(clean, asCollection = true)
        return try {
            val out = ArrayList<SyncFileEntry>()
            runBlocking {
                res.propfind(
                    depth = 1,
                    WebDAV.ResourceType,
                    WebDAV.GetContentLength,
                    WebDAV.GetLastModified,
                    WebDAV.GetETag,
                ).collect { item ->
                    if (item is MultiStatusItem.Response && item.relation == Response.HrefRelation.MEMBER) {
                        val r = item.response
                        val name = r.hrefName().takeIf { it.isNotEmpty() } ?: return@collect
                        val rt = r[ResourceType::class.java]
                        val isDir = rt?.types?.contains(WebDAV.Collection) == true
                        val len = r[GetContentLength::class.java]?.contentLength?.coerceAtLeast(0L) ?: 0L
                        val modMs = r[GetLastModified::class.java]?.lastModified?.toEpochMilli() ?: 0L
                        val etag = r[GetETag::class.java]?.rawETag?.let(WebDavUrlRules::normalizeEtag)
                        out.add(SyncFileEntry(name = name, isDirectory = isDir, sizeBytes = len, lastModifiedMs = modMs, etag = etag))
                    }
                }
            }
            out
        } catch (e: HttpException) {
            if (e.statusCode == 404) emptyList() else throw mapHttpException(e, isWrite = false)
        } catch (e: Throwable) {
            throw mapThrowable(e, isWrite = false)
        }
    }

    override fun stat(filePath: String): SyncFileEntry? {
        val clean = filePath.trim().trim('/')
        if (clean.isEmpty()) return null
        val res = davResource(clean, asCollection = false)
        return try {
            var found: SyncFileEntry? = null
            runBlocking {
                res.propfind(
                    depth = 0,
                    WebDAV.ResourceType,
                    WebDAV.GetContentLength,
                    WebDAV.GetLastModified,
                    WebDAV.GetETag,
                ).collect { item ->
                    if (found == null && item is MultiStatusItem.Response) {
                        val r = item.response
                        val name = r.hrefName().ifBlank { clean.substringAfterLast('/') }
                        val rt = r[ResourceType::class.java]
                        val isDir = rt?.types?.contains(WebDAV.Collection) == true
                        val len = r[GetContentLength::class.java]?.contentLength?.coerceAtLeast(0L) ?: 0L
                        val modMs = r[GetLastModified::class.java]?.lastModified?.toEpochMilli() ?: 0L
                        val etag = r[GetETag::class.java]?.rawETag?.let(WebDavUrlRules::normalizeEtag)
                        found = SyncFileEntry(name = name, isDirectory = isDir, sizeBytes = len, lastModifiedMs = modMs, etag = etag)
                    }
                }
            }
            found
        } catch (e: HttpException) {
            if (e.statusCode == 404) null else throw mapHttpException(e, isWrite = false)
        } catch (e: Throwable) {
            throw mapThrowable(e, isWrite = false)
        }
    }

    override fun readBytes(filePath: String, maxBytes: Int): ByteArray? {
        val clean = filePath.trim().trim('/')
        val cached = synchronized(cacheLock) { smallFileCache[clean] }
        val extraHeaders = if (cached?.etag != null) {
            Headers.build { append(HttpHeaders.IfNoneMatch, cached.etag) }
        } else {
            null
        }
        val res = davResource(clean, asCollection = false)
        return try {
            runBlocking {
                res.get(additionalHeaders = extraHeaders, disableCompression = true) { response ->
                    when (response.status) {
                        HttpStatusCode.NotModified -> cached?.bytes?.copyOf()
                        HttpStatusCode.NotFound -> {
                            synchronized(cacheLock) { smallFileCache.remove(clean) }
                            null
                        }
                        else -> {
                            val declared = response.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: -1L
                            if (declared > maxBytes) {
                                throw SyncStorageException.VaultCorrupt("Remote sync file exceeds size limit.")
                            }
                            val channel = response.bodyAsChannel()
                            val out = ByteArrayOutputStream()
                            val buf = ByteArray(16 * 1024)
                            var total = 0
                            while (true) {
                                val n = channel.readAvailable(buf, 0, buf.size)
                                if (n < 0) break
                                if (n == 0) continue
                                total += n
                                if (total > maxBytes) {
                                    throw SyncStorageException.VaultCorrupt("Remote sync file exceeds size limit.")
                                }
                                out.write(buf, 0, n)
                            }
                            val bytes = out.toByteArray()
                            val etag = WebDavUrlRules.normalizeEtag(response.headers[HttpHeaders.ETag])
                            if (bytes.size <= MAX_CACHED_FILE_BYTES && isCacheableMetadataPath(clean)) {
                                synchronized(cacheLock) {
                                    smallFileCache[clean] = CachedSmallFile(etag, bytes.size.toLong(), bytes.copyOf())
                                }
                            }
                            bytes
                        }
                    }
                }
            }
        } catch (e: SyncStorageException) {
            throw e
        } catch (e: HttpException) {
            if (e.statusCode == 404) {
                synchronized(cacheLock) { smallFileCache.remove(clean) }
                null
            } else if (e.statusCode == 304) {
                cached?.bytes?.copyOf()
            } else {
                throw mapHttpException(e, isWrite = false)
            }
        } catch (e: Throwable) {
            throw mapThrowable(e, isWrite = false)
        }
    }

    override fun writeBytes(filePath: String, bytes: ByteArray) {
        val clean = filePath.trim().trim('/')
        ensureParentDirs(clean)
        val res = davResource(clean, asCollection = false)
        try {
            runBlocking {
                res.put(ByteArrayContent(bytes, ContentType.Application.OctetStream)) { response ->
                    val etag = WebDavUrlRules.normalizeEtag(response.headers[HttpHeaders.ETag])
                    if (bytes.size <= MAX_CACHED_FILE_BYTES && isCacheableMetadataPath(clean)) {
                        synchronized(cacheLock) {
                            smallFileCache[clean] = CachedSmallFile(etag, bytes.size.toLong(), bytes.copyOf())
                        }
                    } else {
                        synchronized(cacheLock) { smallFileCache.remove(clean) }
                    }
                }
            }
        } catch (e: Throwable) {
            throw mapThrowable(e, isWrite = true)
        }
    }

    override fun writeBytesIfAbsent(filePath: String, bytes: ByteArray): Boolean {
        val clean = filePath.trim().trim('/')
        if (stat(clean) != null) return false
        ensureParentDirs(clean)
        val res = davResource(clean, asCollection = false)
        val expectedSha = SyncIds.sha256Hex(bytes)
        val created = try {
            runBlocking {
                val headers = Headers.build { append(HttpHeaders.IfNoneMatch, "*") }
                res.put(ByteArrayContent(bytes, ContentType.Application.OctetStream), additionalHeaders = headers) { _ ->
                    true
                }
            }
        } catch (e: HttpException) {
            if (e.statusCode == 412) return false
            throw mapHttpException(e, isWrite = true)
        } catch (e: Throwable) {
            throw mapThrowable(e, isWrite = true)
        }
        if (!created) return false
        synchronized(cacheLock) { smallFileCache.remove(clean) }
        // Verify written bytes match (guards against servers that ignore If-None-Match: *).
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
        val res = davResource(clean, asCollection = false)
        val destUrl = resolveKtorUrl(destRel, asCollection = false)
        return try {
            runBlocking {
                res.move(destUrl, overwrite = true) { _ -> }
            }
            synchronized(cacheLock) {
                smallFileCache.remove(clean)
                smallFileCache.remove(destRel)
            }
            true
        } catch (e: HttpException) {
            when (e.statusCode) {
                404, 412 -> false
                401, 429, 507 -> throw mapHttpException(e, isWrite = true)
                else -> false
            }
        } catch (e: SyncStorageException.AuthFailed) {
            throw e
        } catch (e: SyncStorageException.RateLimited) {
            throw e
        } catch (e: SyncStorageException.StorageFull) {
            throw e
        } catch (_: Throwable) {
            false
        }
    }

    override fun delete(filePath: String): Boolean {
        val clean = filePath.trim().trim('/')
        val res = davResource(clean, asCollection = false)
        return try {
            runBlocking {
                res.delete { _ -> }
            }
            synchronized(cacheLock) { smallFileCache.remove(clean) }
            true
        } catch (e: HttpException) {
            synchronized(cacheLock) { smallFileCache.remove(clean) }
            when (e.statusCode) {
                404 -> true
                401, 429 -> throw mapHttpException(e, isWrite = false)
                else -> false
            }
        } catch (_: Throwable) {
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
            val res = davResource(current, asCollection = true)
            try {
                runBlocking {
                    res.mkCol(null) { _ -> }
                }
            } catch (e: HttpException) {
                when (e.statusCode) {
                    405 -> Unit // Collection already exists on Nextcloud/Apache/dufs
                    409, 301, 302 -> {
                        if (stat(current)?.isDirectory != true) {
                            throw mapHttpException(e, isWrite = true)
                        }
                    }
                    else -> throw mapHttpException(e, isWrite = true)
                }
            } catch (e: Throwable) {
                throw mapThrowable(e, isWrite = true)
            }
        }
    }

    private fun ensureParentDirs(cleanFilePath: String) {
        val parent = cleanFilePath.substringBeforeLast('/', missingDelimiterValue = "")
        if (parent.isNotEmpty()) mkdirs(parent)
    }

    private fun assertOffMainThread() {
        check(!isMainThread()) {
            "WebDavSyncBackend must not run on the main thread"
        }
    }

    private fun davResource(relPath: String, asCollection: Boolean): DavResource {
        assertOffMainThread()
        return DavResource(httpClient, resolveKtorUrl(relPath, asCollection), silentLogger)
    }

    private fun resolveKtorUrl(relPath: String, asCollection: Boolean): Url {
        val resolved = WebDavUrlRules.resolveChildUrl(baseHttpUrl, relPath, asCollection)
            ?: throw SyncStorageException.FolderUnavailable("Invalid sync path.")
        return Url(resolved.toString())
    }

    private fun mapThrowable(t: Throwable, isWrite: Boolean): SyncStorageException = when (t) {
        is SyncStorageException -> t
        is HttpException -> mapHttpException(t, isWrite)
        is DavException -> SyncStorageException.FolderUnavailable("Server returned an invalid WebDAV response.", t)
        is SocketTimeoutException -> SyncStorageException.FolderUnavailable("WebDAV connection timed out.", t)
        is SSLException -> SyncStorageException.FolderUnavailable("Secure HTTPS connection failed.", t)
        is IOException -> SyncStorageException.FolderUnavailable(
            if (t.message?.contains("redirect", ignoreCase = true) == true) {
                "Blocked redirect to a different or insecure server."
            } else {
                "Could not reach the WebDAV server."
            },
            t,
        )
        else -> if (isWrite) {
            SyncStorageException.WriteFailed("Could not save sync data.")
        } else {
            SyncStorageException.FolderUnavailable("Could not reach the WebDAV server.")
        }
    }

    private fun mapHttpException(e: HttpException, isWrite: Boolean): SyncStorageException = when (e.statusCode) {
        401 -> SyncStorageException.AuthFailed("Wrong username or password.")
        403 -> SyncStorageException.PermissionLost("Server denied access to the sync folder.")
        404 -> SyncStorageException.FolderUnavailable("Sync folder not found on server.")
        405 -> SyncStorageException.WriteFailed("Server does not allow this WebDAV operation.")
        409 -> if (isWrite) {
            SyncStorageException.WriteFailed("Server reported a conflict while saving.")
        } else {
            SyncStorageException.FolderUnavailable("Sync folder conflict on server.")
        }
        412 -> SyncStorageException.PreconditionFailed("Remote file changed while syncing.")
        429 -> {
            val rawRetry = (e as? ServiceUnavailableException)?.retryAfter ?: lastRetryAfter.getAndSet(null)
            val retryAfter = WebDavUrlRules.parseRetryAfterSeconds(rawRetry)
            val suffix = if (retryAfter != null) " Retry in ${retryAfter}s." else ""
            SyncStorageException.RateLimited("Server is rate-limiting requests.$suffix", retryAfter, e)
        }
        507 -> SyncStorageException.StorageFull("WebDAV server storage is full.")
        else -> if (isWrite) {
            SyncStorageException.WriteFailed("Upload failed (HTTP ${e.statusCode}).", e)
        } else {
            SyncStorageException.FolderUnavailable("WebDAV request failed (HTTP ${e.statusCode}).", e)
        }
    }

    private fun isCacheableMetadataPath(cleanPath: String): Boolean {
        val name = cleanPath.substringAfterLast('/')
        return name == SyncVaultStorage.VAULT_META_NAME || name.startsWith("manifest.")
    }

    companion object {
        private const val MAX_CACHE_ENTRIES = 64
        private const val MAX_CACHED_FILE_BYTES = 64 * 1024
        private const val DEFAULT_PING_MAX_ATTEMPTS = 3
        private const val DEFAULT_PING_RETRY_DELAY_MS = 1_500L
        private const val MAX_PING_RETRY_AFTER_SEC = 15L

        private fun defaultIsMainThread(): Boolean =
            runCatching { android.os.Looper.getMainLooper()?.thread === Thread.currentThread() }
                .getOrDefault(false)
    }
}
