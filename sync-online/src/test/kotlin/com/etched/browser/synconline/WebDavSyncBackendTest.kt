// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.synconline

import com.etched.browser.browser.sync.SyncCrypto
import com.etched.browser.browser.sync.SyncLocalSnapshot
import com.etched.browser.browser.sync.SyncBookmark
import com.etched.browser.browser.sync.SyncBookmarkFolder
import com.etched.browser.browser.sync.SyncStorageException
import com.etched.browser.browser.sync.SyncVaultStorage
import com.etched.browser.browser.sync.HlcTimestamp
import com.etched.browser.browser.sync.PeerReadStatus
import com.etched.browser.browser.sync.VaultFolderKind
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.Base64
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class FakeWebDavServer(
    val requiredUser: String = "alice",
    val requiredPass: String = "secret-pass",
) {
    val dirs = ConcurrentHashMap.newKeySet<String>().apply { add("/dav") }
    val files = ConcurrentHashMap<String, ByteArray>()
    val etags = ConcurrentHashMap<String, String>()
    val requestLog = mutableListOf<String>()

    @Volatile var honourIfNoneMatch = true
    @Volatile var omitEtags = false
    @Volatile var forceStatusOnce: Pair<String, Int>? = null
    @Volatile var forceStatusQueue: java.util.concurrent.ConcurrentLinkedQueue<Int> = java.util.concurrent.ConcurrentLinkedQueue()
    @Volatile var forceRetryAfterHeader: String? = null
    @Volatile var redirectCrossHostPath: String? = null
    @Volatile var delayMs: Long = 0L
    @Volatile var truncatePutBytes: Int? = null
    @Volatile var failOnMethodAndSuffix: Pair<String, String>? = null
    val getCount = AtomicInteger(0)
    val notModifiedCount = AtomicInteger(0)
    val authHeaderSeenOnCrossHost = AtomicInteger(0)

    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val crossServer: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    val baseUrl: String get() = "http://127.0.0.1:${server.address.port}/dav/"
    val crossHostUrl: String get() = "http://127.0.0.1:${crossServer.address.port}/evil"

    fun start() {
        crossServer.createContext("/") { ex ->
            if (ex.requestHeaders.getFirst("Authorization") != null) {
                authHeaderSeenOnCrossHost.incrementAndGet()
            }
            ex.sendResponseHeaders(200, 2)
            ex.responseBody.use { it.write("ok".toByteArray()) }
        }
        crossServer.start()

        server.createContext("/") { ex ->
            try {
                handle(ex)
            } catch (_: Throwable) {
                runCatching { ex.sendResponseHeaders(500, -1) }
                ex.close()
            }
        }
        server.start()
    }

    fun stop() {
        server.stop(0)
        crossServer.stop(0)
    }

    private fun normalize(rawPath: String): String {
        val decoded = URLDecoder.decode(rawPath, "UTF-8")
        val trimmed = decoded.trimEnd('/')
        return if (trimmed.isEmpty()) "/" else trimmed
    }

    private fun parentOf(path: String): String {
        val idx = path.lastIndexOf('/')
        return if (idx <= 0) "/" else path.substring(0, idx)
    }

    private fun newEtag(): String = "\"${UUID.randomUUID().toString().take(12)}\""

    private fun sendText(ex: HttpExchange, status: Int, body: String, contentType: String = "text/plain") {
        val bytes = body.toByteArray(Charsets.UTF_8)
        ex.responseHeaders.set("Content-Type", contentType)
        ex.sendResponseHeaders(status, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    private fun handle(ex: HttpExchange) {
        if (delayMs > 0L) Thread.sleep(delayMs)
        val method = ex.requestMethod.uppercase()
        val path = normalize(ex.requestURI.rawPath)
        synchronized(requestLog) { requestLog.add("$method $path") }

        val redirectPath = redirectCrossHostPath
        if (redirectPath != null && path.endsWith(redirectPath)) {
            ex.responseHeaders.set("Location", crossHostUrl)
            ex.sendResponseHeaders(302, -1)
            ex.close()
            return
        }

        // Auth check
        val auth = ex.requestHeaders.getFirst("Authorization")
        val expected = "Basic " + Base64.getEncoder().encodeToString("$requiredUser:$requiredPass".toByteArray(Charsets.UTF_8))
        if (auth != expected) {
            ex.sendResponseHeaders(401, -1)
            ex.close()
            return
        }

        val queuedStatus = forceStatusQueue.poll()
        if (queuedStatus != null) {
            forceRetryAfterHeader?.let { ex.responseHeaders.set("Retry-After", it) }
            ex.sendResponseHeaders(queuedStatus, -1)
            ex.close()
            return
        }

        val forced = forceStatusOnce
        if (forced != null && (forced.first == "*" || path.endsWith(forced.first))) {
            forceStatusOnce = null
            forceRetryAfterHeader?.let { ex.responseHeaders.set("Retry-After", it) }
            ex.sendResponseHeaders(forced.second, -1)
            ex.close()
            return
        }

        val failRule = failOnMethodAndSuffix
        if (failRule != null && method == failRule.first && path.endsWith(failRule.second)) {
            ex.sendResponseHeaders(500, -1)
            ex.close()
            return
        }

        when (method) {
            "PROPFIND" -> handlePropfind(ex, path)
            "MKCOL" -> handleMkcol(ex, path)
            "GET" -> handleGet(ex, path)
            "PUT" -> handlePut(ex, path)
            "MOVE" -> handleMove(ex, path)
            "DELETE" -> handleDelete(ex, path)
            else -> {
                ex.sendResponseHeaders(405, -1)
                ex.close()
            }
        }
    }

    private fun handlePropfind(ex: HttpExchange, path: String) {
        val depth = ex.requestHeaders.getFirst("Depth") ?: "1"
        val isDir = path in dirs
        val fileBytes = files[path]
        if (!isDir && fileBytes == null) {
            ex.sendResponseHeaders(404, -1)
            ex.close()
            return
        }
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="utf-8"?><d:multistatus xmlns:d="DAV:">""")
        fun appendResp(p: String, dir: Boolean, len: Long) {
            val href = if (dir) "$p/" else p
            val etag = if (omitEtags || dir) null else etags[p]
            sb.append("<d:response><d:href>").append(href).append("</d:href>")
            sb.append("<d:propstat><d:prop>")
            if (dir) {
                sb.append("<d:resourcetype><d:collection/></d:resourcetype>")
            } else {
                sb.append("<d:resourcetype/>")
                sb.append("<d:getcontentlength>").append(len).append("</d:getcontentlength>")
                if (etag != null) sb.append("<d:getetag>").append(etag).append("</d:getetag>")
            }
            sb.append("<d:getlastmodified>Tue, 22 Dec 2026 10:00:00 GMT</d:getlastmodified>")
            sb.append("</d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>")
        }
        appendResp(path, isDir, fileBytes?.size?.toLong() ?: 0L)
        if (isDir && depth != "0") {
            val prefix = "$path/"
            for (d in dirs) {
                if (d.startsWith(prefix) && !d.removePrefix(prefix).contains('/')) {
                    appendResp(d, true, 0L)
                }
            }
            for ((f, bytes) in files) {
                if (f.startsWith(prefix) && !f.removePrefix(prefix).contains('/')) {
                    appendResp(f, false, bytes.size.toLong())
                }
            }
        }
        sb.append("</d:multistatus>")
        sendText(ex, 207, sb.toString(), "application/xml; charset=utf-8")
    }

    private fun handleMkcol(ex: HttpExchange, path: String) {
        if (path in dirs) {
            ex.sendResponseHeaders(405, -1)
            ex.close()
            return
        }
        if (parentOf(path) !in dirs) {
            ex.sendResponseHeaders(409, -1)
            ex.close()
            return
        }
        dirs.add(path)
        ex.sendResponseHeaders(201, -1)
        ex.close()
    }

    private fun handleGet(ex: HttpExchange, path: String) {
        val data = files[path]
        if (data == null) {
            ex.sendResponseHeaders(404, -1)
            ex.close()
            return
        }
        val tag = if (omitEtags) null else etags[path]
        val ifNoneMatch = ex.requestHeaders.getFirst("If-None-Match")
        if (tag != null && ifNoneMatch == tag) {
            notModifiedCount.incrementAndGet()
            ex.sendResponseHeaders(304, -1)
            ex.close()
            return
        }
        getCount.incrementAndGet()
        if (tag != null) ex.responseHeaders.set("ETag", tag)
        ex.sendResponseHeaders(200, data.size.toLong())
        ex.responseBody.use { it.write(data) }
    }

    private fun handlePut(ex: HttpExchange, path: String) {
        if (parentOf(path) !in dirs) {
            ex.sendResponseHeaders(409, -1)
            ex.close()
            return
        }
        val raw = ex.requestBody.use { it.readBytes() }
        val exists = files.containsKey(path)
        val ifNoneMatch = ex.requestHeaders.getFirst("If-None-Match")
        if (ifNoneMatch == "*" && exists && honourIfNoneMatch) {
            ex.sendResponseHeaders(412, -1)
            ex.close()
            return
        }
        val trunc = truncatePutBytes
        val stored = if (trunc != null && raw.size > trunc) {
            truncatePutBytes = null
            raw.copyOf(trunc)
        } else {
            raw
        }
        files[path] = stored
        val tag = newEtag()
        etags[path] = tag
        if (!omitEtags) ex.responseHeaders.set("ETag", tag)
        ex.sendResponseHeaders(if (exists) 204 else 201, -1)
        ex.close()
    }

    private fun handleMove(ex: HttpExchange, path: String) {
        val destHeader = ex.requestHeaders.getFirst("Destination")
        if (destHeader == null) {
            ex.sendResponseHeaders(400, -1)
            ex.close()
            return
        }
        val destPath = normalize(java.net.URI(destHeader).rawPath)
        val data = files[path]
        if (data == null) {
            ex.sendResponseHeaders(404, -1)
            ex.close()
            return
        }
        val existed = files.containsKey(destPath)
        files[destPath] = data
        etags[destPath] = etags[path] ?: newEtag()
        files.remove(path)
        etags.remove(path)
        ex.sendResponseHeaders(if (existed) 204 else 201, -1)
        ex.close()
    }

    private fun handleDelete(ex: HttpExchange, path: String) {
        val removedFile = files.remove(path) != null
        etags.remove(path)
        val removedDir = dirs.remove(path)
        if (!removedFile && !removedDir) {
            ex.sendResponseHeaders(404, -1)
            ex.close()
            return
        }
        ex.sendResponseHeaders(204, -1)
        ex.close()
    }
}

class WebDavSyncBackendTest {
    private lateinit var server: FakeWebDavServer
    private lateinit var backend: WebDavSyncBackend

    @Before
    fun setUp() {
        server = FakeWebDavServer()
        server.start()
        backend = WebDavSyncBackend(
            config = WebDavConfig(server.baseUrl, "alice", "secret-pass"),
            allowLoopbackHttpForTests = true,
        )
    }

    @After
    fun tearDown() {
        server.stop()
    }

    @Test
    fun urlRulesEnforceHttpsAndRejectTraversalOrEmbeddedCredentials() {
        assertNull(WebDavUrlRules.normalizeBaseUrl("http://example.com/dav"))
        assertNull(WebDavUrlRules.normalizeBaseUrl("https://user:pass@example.com/dav"))
        assertNull(WebDavUrlRules.normalizeBaseUrl("https://example.com/dav?token=1"))
        assertNull(WebDavUrlRules.normalizeBaseUrl("https://example.com/dav#frag"))
        assertEquals("https://example.com/dav/", WebDavUrlRules.normalizeBaseUrl("https://example.com/dav"))
        assertEquals("https://example.com/dav/", WebDavUrlRules.normalizeBaseUrl("https://example.com/dav/"))
        val base = okhttp3.HttpUrl.Builder().scheme("https").host("example.com").addPathSegment("dav").addPathSegment("").build()
        assertNull(WebDavUrlRules.resolveChildUrl(base, "../etc/passwd"))
        assertNull(WebDavUrlRules.resolveChildUrl(base, "a\\b"))
    }

    @Test
    fun xmlParserRejectsDoctypeAndExternalEntities() = kotlinx.coroutines.runBlocking {
        server.forceStatusOnce = "vault.meta.esync" to 207
        // Inject raw XXE PROPFIND response via a tiny dedicated server
        val xxeServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val xxeBody = """<?xml version="1.0"?><!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><d:multistatus xmlns:d="DAV:"><d:response><d:href>&xxe;</d:href></d:response></d:multistatus>""".toByteArray()
        xxeServer.createContext("/") { ex ->
            ex.responseHeaders.set("Content-Type", "application/xml; charset=utf-8")
            ex.sendResponseHeaders(207, xxeBody.size.toLong())
            ex.responseBody.use { it.write(xxeBody) }
        }
        xxeServer.start()
        try {
            val xxeBackend = WebDavSyncBackend(
                WebDavConfig("http://127.0.0.1:${xxeServer.address.port}/dav/", "alice", "secret-pass"),
                allowLoopbackHttpForTests = true,
            )
            xxeBackend.use {
                try {
                    it.list("")
                    fail("Expected rejection of XXE/DOCTYPE response")
                } catch (_: SyncStorageException) {}
            }
        } finally {
            xxeServer.stop(0)
        }
    }

    @Test
    fun crossHostRedirectBlockedWithoutForwardingCredentials() = kotlinx.coroutines.runBlocking {
        server.redirectCrossHostPath = "vault.meta.esync"
        try {
            backend.stat("EtchedSync/vault.meta.esync")
            fail("Expected FolderUnavailable for cross-host redirect")
        } catch (_: SyncStorageException.FolderUnavailable) {}
        assertEquals(0, server.authHeaderSeenOnCrossHost.get())
    }

    @Test
    fun errorCodesMapToExpectedPlainExceptions() = kotlinx.coroutines.runBlocking {
        val badAuth = WebDavSyncBackend(WebDavConfig(server.baseUrl, "alice", "wrong"), allowLoopbackHttpForTests = true)
        assertFalse(badAuth.testConnection().ok)
        try {
            badAuth.list("")
            fail("Expected AuthFailed")
        } catch (_: SyncStorageException.AuthFailed) {}

        server.forceStatusOnce = "*" to 429
        server.forceRetryAfterHeader = "17"
        try {
            backend.list("")
            fail("Expected RateLimited")
        } catch (e: SyncStorageException.RateLimited) {
            assertEquals(17L, e.retryAfterSeconds)
        }

        server.forceStatusOnce = "*" to 507
        try {
            backend.writeBytes("EtchedSync/test.bin", "abc".toByteArray())
            fail("Expected StorageFull")
        } catch (_: SyncStorageException.StorageFull) {}

        server.forceStatusOnce = "*" to 409
        try {
            backend.writeBytes("EtchedSync/conflict.bin", "abc".toByteArray())
            fail("Expected WriteFailed on 409")
        } catch (_: SyncStorageException.WriteFailed) {}

        server.forceStatusOnce = "*" to 412
        try {
            backend.stat("EtchedSync/x")
            fail("Expected PreconditionFailed on 412")
        } catch (_: SyncStorageException.PreconditionFailed) {}

        assertNull(backend.stat("EtchedSync/missing.bin"))
        assertNull(backend.readBytes("EtchedSync/missing.bin"))
    }

    @Test
    fun timeoutAndPartialUploadAreHandledSafely() = kotlinx.coroutines.runBlocking {
        val slowBackend = WebDavSyncBackend(
            config = WebDavConfig(server.baseUrl, "alice", "secret-pass"),
            allowLoopbackHttpForTests = true,
            connectTimeoutMs = 200,
            readTimeoutMs = 200,
            writeTimeoutMs = 200,
            callTimeoutMs = 300,
        )
        server.delayMs = 600
        try {
            slowBackend.list("")
            fail("Expected timeout")
        } catch (_: SyncStorageException.FolderUnavailable) {}
        slowBackend.close()
        server.delayMs = 0

        // Partial upload: temp write truncated -> SHA-256 verification catches it before rename!
        val storage = SyncVaultStorage(backend)
        val (meta, key) = storage.openOrCreateVault("Strong-Pass-99!".toCharArray(), 1000L, iterations = 100_000)!!
        val snap1 = SyncLocalSnapshot(
            folders = listOf(SyncBookmarkFolder("fld_1", "Work", null, "a0", HlcTimestamp(1000L, 0, "d1"))),
            bookmarks = listOf(SyncBookmark("bm_1", "https://one.example/", "One", "fld_1", "a0", 1000L, HlcTimestamp(1000L, 0, "d1"))),
        )
        storage.writeDeviceCommit(meta.vaultId, key, "d1", "Phone 1", 1L, 1000L, snap1, false, false)

        server.truncatePutBytes = 10
        val snap2 = snap1.copy(bookmarks = snap1.bookmarks + SyncBookmark("bm_2", "https://two.example/", "Two", null, "a1", 2000L, HlcTimestamp(2000L, 0, "d1")))
        try {
            storage.writeDeviceCommit(meta.vaultId, key, "d1", "Phone 1", 2L, 2000L, snap2, false, false)
            fail("Expected WriteFailed on truncated upload")
        } catch (_: SyncStorageException.WriteFailed) {}
        val peers = storage.readPeers(meta.vaultId, key, "d2", emptyMap())
        assertEquals(1, peers.size)
        assertEquals(PeerReadStatus.OK, peers[0].status)
        assertEquals(1L, peers[0].data!!.seq)
    }

    @Test
    fun vaultMetaCreateIfAbsentNeverOverwritesConcurrentVault() = kotlinx.coroutines.runBlocking {
        val path = "EtchedSync/vault.meta.esync"
        val first = "{\"first\":true}".toByteArray()
        val second = "{\"second\":true}".toByteArray()
        assertTrue(backend.writeBytesIfAbsent(path, first))
        // 1. Server honours If-None-Match: *
        server.honourIfNoneMatch = true
        assertFalse(backend.writeBytesIfAbsent(path, second))
        assertArrayEquals(first, backend.readBytes(path))

        // 2. Server ignores If-None-Match: * -> stat check still prevents overwrite
        server.honourIfNoneMatch = false
        assertFalse(backend.writeBytesIfAbsent(path, second))
        assertArrayEquals(first, backend.readBytes(path))
    }

    @Test
    fun etagCachingSkipsRedownloadAndMissingEtagsStillWork() = kotlinx.coroutines.runBlocking {
        val path = "EtchedSync/vault.meta.esync"
        val payload = """{"format":"ESYNC1"}""".toByteArray()
        backend.writeBytes(path, payload)
        val first = backend.readBytes(path)!!
        assertArrayEquals(payload, first)
        val notModBefore = server.notModifiedCount.get()
        val second = backend.readBytes(path)!!
        assertArrayEquals(payload, second)
        assertTrue(server.notModifiedCount.get() > notModBefore)

        // Works cleanly when server omits ETags and handles weak ETags
        server.omitEtags = true
        val noEtagBackend = WebDavSyncBackend(WebDavConfig(server.baseUrl, "alice", "secret-pass"), allowLoopbackHttpForTests = true)
        assertArrayEquals(payload, noEtagBackend.readBytes(path))
        assertNotNull(noEtagBackend.stat(path))
        noEtagBackend.close()
        server.omitEtags = false
        server.etags["/dav/$path"] = "W/\"weak-etag-1\""
        val weakBackend = WebDavSyncBackend(WebDavConfig(server.baseUrl, "alice", "secret-pass"), allowLoopbackHttpForTests = true)
        assertEquals("W/\"weak-etag-1\"", weakBackend.stat(path)?.etag)
        assertArrayEquals(payload, weakBackend.readBytes(path))
        weakBackend.close()
    }

    @Test
    fun levelByLevelMkdirAndExistingVaultDetectionWork() = kotlinx.coroutines.runBlocking {
        backend.mkdirs("EtchedSync/devices/dev1")
        backend.mkdirs("EtchedSync/devices/dev1") // idempotent with 405
        assertEquals(VaultFolderKind.NEW_IN_PARENT, SyncVaultStorage.resolveFolder(backend).kind)
        val storage = SyncVaultStorage(backend)
        storage.openOrCreateVault("Strong-Pass-99!".toCharArray(), 1000L, iterations = 100_000)
        val testRes = backend.testConnection()
        assertTrue(testRes.ok)
        assertTrue(testRes.hasExistingVault)
        assertTrue(testRes.message.contains("Existing encrypted backup vault found"))
    }

    @Test
    fun pingWakesHealthyAndHibernatingServerWithRetries() = kotlinx.coroutines.runBlocking {
        val fastBackend = WebDavSyncBackend(
            WebDavConfig(server.baseUrl, "alice", "secret-pass"),
            allowLoopbackHttpForTests = true,
            pingMaxAttempts = 3,
            pingRetryDelayMs = 1L,
        )
        try {
            // Healthy server: single PROPFIND depth 0
            synchronized(server.requestLog) { server.requestLog.clear() }
            fastBackend.ping()
            val healthyReqs = synchronized(server.requestLog) { server.requestLog.toList() }
            assertEquals(1, healthyReqs.size)
            assertEquals("PROPFIND /dav", healthyReqs.first())

            // Hibernating server returns 503 then 502 then succeeds on 3rd attempt
            synchronized(server.requestLog) { server.requestLog.clear() }
            server.forceStatusQueue.add(503)
            server.forceStatusQueue.add(502)
            fastBackend.ping()
            val wakeReqs = synchronized(server.requestLog) { server.requestLog.toList() }
            assertEquals(3, wakeReqs.size)

            // Persistent 503 fails after pingMaxAttempts
            synchronized(server.requestLog) { server.requestLog.clear() }
            server.forceStatusQueue.addAll(listOf(503, 503, 503, 503))
            assertTrue(runCatching { fastBackend.ping() }.exceptionOrNull() is SyncStorageException.FolderUnavailable)
            assertEquals(3, synchronized(server.requestLog) { server.requestLog.size })
            server.forceStatusQueue.clear()

            // Non-transient 401 fails fast without retrying
            val badAuth = WebDavSyncBackend(
                WebDavConfig(server.baseUrl, "alice", "wrong-pass"),
                allowLoopbackHttpForTests = true,
                pingMaxAttempts = 3,
                pingRetryDelayMs = 1L,
            )
            try {
                synchronized(server.requestLog) { server.requestLog.clear() }
                assertTrue(runCatching { badAuth.ping() }.exceptionOrNull() is SyncStorageException.AuthFailed)
                assertEquals(1, synchronized(server.requestLog) { server.requestLog.size })
            } finally {
                badAuth.close()
            }

            // Rate limit 429 fails fast without retrying
            synchronized(server.requestLog) { server.requestLog.clear() }
            server.forceStatusOnce = "*" to 429
            assertTrue(runCatching { fastBackend.ping() }.exceptionOrNull() is SyncStorageException.RateLimited)
            assertEquals(1, synchronized(server.requestLog) { server.requestLog.size })

            // Cross-host redirect is blocked and never retried
            synchronized(server.requestLog) { server.requestLog.clear() }
            server.redirectCrossHostPath = "/dav"
            assertTrue(runCatching { fastBackend.ping() }.exceptionOrNull() is SyncStorageException.FolderUnavailable)
            assertEquals(1, synchronized(server.requestLog) { server.requestLog.size })
            assertEquals(0, server.authHeaderSeenOnCrossHost.get())
            server.redirectCrossHostPath = null
        } finally {
            fastBackend.close()
        }
    }

    @Test
    fun mainThreadGuardRejectsAllNetworkOperationsAndAllowsIoThread() = kotlinx.coroutines.runBlocking {
        val mainThreadBackend = WebDavSyncBackend(
            config = WebDavConfig(server.baseUrl, "alice", "secret-pass"),
            allowLoopbackHttpForTests = true,
            isMainThread = { true },
        )
        try {
            // Non-network metadata/cleanup methods must remain safe.
            assertTrue(mainThreadBackend.folderDisplayName().isNotBlank())

            val guardedCalls: List<Pair<String, suspend () -> Any?>> = listOf(
                "ping" to { mainThreadBackend.ping() },
                "testConnection" to { mainThreadBackend.testConnection() },
                "list" to { mainThreadBackend.list("") },
                "stat" to { mainThreadBackend.stat("x") },
                "readBytes" to { mainThreadBackend.readBytes("x", 1024) },
                "writeBytes" to { mainThreadBackend.writeBytes("x", byteArrayOf(1)) },
                "writeBytesIfAbsent" to { mainThreadBackend.writeBytesIfAbsent("x", byteArrayOf(1)) },
                "rename" to { mainThreadBackend.rename("x", "y") },
                "delete" to { mainThreadBackend.delete("x") },
                "mkdirs" to { mainThreadBackend.mkdirs("dir") },
            )
            for ((name, call) in guardedCalls) {
                val err = runCatching { call() }.exceptionOrNull()
                assertTrue(
                    "Expected IllegalStateException for $name on main thread, got $err",
                    err is IllegalStateException && err.message?.contains("main thread") == true,
                )
            }
        } finally {
            mainThreadBackend.close()
        }

        // Verify execution on an IO/worker thread succeeds when not on main thread.
        val ioExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
            val result = ioExecutor.submit<WebDavTestResult> {
                kotlinx.coroutines.runBlocking {
                    WebDavSyncBackend(
                        config = WebDavConfig(server.baseUrl, "alice", "secret-pass"),
                        allowLoopbackHttpForTests = true,
                        isMainThread = { false },
                    ).use { it.testConnection() }
                }
            }.get()
            assertTrue(result.ok)
        } finally {
            ioExecutor.shutdownNow()
        }
    }

    @Test
    fun pingBackoffCancelsCooperativelyWithoutBlocking() {
        server.forceStatusOnce = "*" to 503
        val backend = WebDavSyncBackend(
            config = WebDavConfig(server.baseUrl, "alice", "secret-pass"),
            allowLoopbackHttpForTests = true,
            pingMaxAttempts = 3,
            pingRetryDelayMs = 10_000L,
        )
        try {
            val startMs = System.currentTimeMillis()
            kotlinx.coroutines.runBlocking<Unit> {
                val job = launch(kotlinx.coroutines.Dispatchers.IO) {
                    backend.ping()
                }
                kotlinx.coroutines.delay(150L)
                job.cancel()
                job.join()
            }
            val elapsed = System.currentTimeMillis() - startMs
            assertTrue("Expected fast cancellation, took ${elapsed}ms", elapsed < 2_000L)
        } finally {
            backend.close()
        }
    }
}
