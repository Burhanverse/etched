// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import com.etched.browser.engineapi.DownloadResponseCapture
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.URL
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicReference

class DownloadResponseStagerTest {
    @Test fun stagesFinalRedirectResponseForAuthenticatedPostWithMissingMime() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val postSeen = AtomicReference<String?>()
        val cookieSeen = AtomicReference<String?>()
        val image = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 1, 2, 3)
        server.createContext("/start") { exchange ->
            postSeen.set(String(exchange.requestBody.readBytes(), StandardCharsets.UTF_8))
            cookieSeen.set(exchange.requestHeaders.getFirst("Cookie"))
            exchange.responseHeaders.add("Location", "/protected-file")
            exchange.sendResponseHeaders(307, -1)
            exchange.close()
        }
        server.createContext("/protected-file") { exchange ->
            if (exchange.requestMethod != "POST" ||
                postSeen.get() != "download=1" ||
                cookieSeen.get() != "session=valid"
            ) {
                exchange.sendResponseHeaders(403, -1)
            } else {
                exchange.responseHeaders.add(
                    "Content-Disposition",
                    "attachment; filename*=UTF-8''gitdiagram%20image.png",
                )
                exchange.sendResponseHeaders(200, image.size.toLong())
                exchange.responseBody.use { it.write(image) }
            }
            exchange.close()
        }
        server.start()
        val directory = Files.createTempDirectory("etched-response-stager").toFile()
        try {
            val connection = URL("http://127.0.0.1:${server.address.port}/start").openConnection()
                as java.net.HttpURLConnection
            connection.instanceFollowRedirects = true
            connection.requestMethod = "POST"
            connection.setRequestProperty("Cookie", "session=valid")
            connection.doOutput = true
            connection.outputStream.use { it.write("download=1".toByteArray(StandardCharsets.UTF_8)) }
            assertEquals(200, connection.responseCode)
            assertEquals("/protected-file", connection.url.path)
            assertEquals("session=valid", cookieSeen.get())
            assertEquals("download=1", postSeen.get())
            assertNotNull(connection.getHeaderField("Content-Disposition"))
            assertFalse(connection.getHeaderField("Content-Type") != null)

            val capture = DownloadResponseCapture(image.size.toLong())
            capture.markPersisted()
            val staged = DownloadResponseStager(directory).stage(
                "test-request-1",
                connection.inputStream,
                beforeRead = capture::beforeRead,
                onBytesCopied = capture::reportBytes,
            )
            capture.complete()
            assertArrayEquals(image, staged.readBytes())
            assertEquals(image.size.toLong(), capture.bytesCopied)
            assertTrue(capture.isFinished)
            assertTrue(staged.canonicalPath.startsWith(directory.canonicalPath + java.io.File.separator))
            connection.disconnect()
        } finally {
            server.stop(0)
            directory.listFiles()?.forEach { it.delete() }
            directory.delete()
        }
    }

    @Test fun alwaysClosesStreamAndEnforcesSizeAndDiskLimits() {
        val directory = Files.createTempDirectory("etched-response-stager-limits").toFile()
        try {
            var closed = false
            val badIdStream = object : java.io.ByteArrayInputStream(byteArrayOf(1, 2, 3)) {
                override fun close() {
                    closed = true
                    super.close()
                }
            }
            var threw = false
            try {
                DownloadResponseStager(directory).stage("!!!", badIdStream)
            } catch (_: java.io.IOException) {
                threw = true
            }
            assertTrue(threw)
            assertTrue("stream must close on invalid requestId", closed)

            var capClosed = false
            val bigStream = object : java.io.ByteArrayInputStream(ByteArray(32)) {
                override fun close() {
                    capClosed = true
                    super.close()
                }
            }
            threw = false
            try {
                DownloadResponseStager(directory, maxBytes = 16L).stage("too-big", bigStream)
            } catch (_: java.io.IOException) {
                threw = true
            }
            assertTrue(threw)
            assertTrue("stream must close when exceeding maxBytes", capClosed)
            assertEquals(0, directory.listFiles()?.size ?: 0)

            var spaceClosed = false
            val spaceStream = object : java.io.ByteArrayInputStream(ByteArray(16)) {
                override fun close() {
                    spaceClosed = true
                    super.close()
                }
            }
            threw = false
            try {
                DownloadResponseStager(
                    directory,
                    minFreeSpaceBytes = 100L,
                    availableBytesProvider = { 50L },
                ).stage("no-space", spaceStream)
            } catch (_: java.io.IOException) {
                threw = true
            }
            assertTrue(threw)
            assertTrue("stream must close on low disk space", spaceClosed)
            assertEquals(0, directory.listFiles()?.size ?: 0)
        } finally {
            directory.listFiles()?.forEach { it.delete() }
            directory.delete()
        }
    }

    @Test fun captureDoesNotBlockBeforeMarkPersisted() {
        val capture = DownloadResponseCapture(4L)
        capture.beforeRead()
        capture.reportBytes(4L)
        capture.complete()
        assertEquals(4L, capture.bytesCopied)
        assertTrue(capture.isFinished)
    }
}
