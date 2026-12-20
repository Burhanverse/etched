// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocketFactory

/**
 * SSRF & DNS-rebinding guard for browser-initiated background fetches
 * (favicons, search suggestions, remote filter lists).
 */
object PublicNetworkPolicy {

    fun isBlockedHostname(host: String): Boolean {
        val clean = host.trim().trimEnd('.').lowercase()
        if (clean.isEmpty()) return true
        if (clean == "localhost" ||
            clean.endsWith(".localhost") ||
            clean.endsWith(".local") ||
            clean.endsWith(".internal") ||
            clean.endsWith(".localdomain") ||
            clean.endsWith(".home.arpa")
        ) {
            return true
        }
        // Reject single-label hostnames (e.g. "intranet", "router") unless IPv6 literal.
        if (!clean.contains('.') && !clean.contains(':')) return true
        return false
    }

    fun isPublicIpAddress(addr: InetAddress): Boolean {
        if (addr.isAnyLocalAddress ||
            addr.isLoopbackAddress ||
            addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress ||
            addr.isMulticastAddress
        ) {
            return false
        }
        return when (addr) {
            is Inet4Address -> isPublicIpv4Bytes(addr.address)
            is Inet6Address -> isPublicIpv6Bytes(addr.address)
            else -> false
        }
    }

    private fun isPublicIpv4Bytes(b: ByteArray): Boolean {
        if (b.size != 4) return false
        val b0 = b[0].toInt() and 0xFF
        val b1 = b[1].toInt() and 0xFF
        val b2 = b[2].toInt() and 0xFF
        return when {
            b0 == 0 -> false // 0.0.0.0/8
            b0 == 10 -> false // RFC1918 10.0.0.0/8
            b0 == 100 && (b1 and 0xC0) == 64 -> false // CGNAT 100.64.0.0/10
            b0 == 127 -> false // Loopback 127.0.0.0/8
            b0 == 169 && b1 == 254 -> false // Link-local & cloud metadata 169.254.0.0/16
            b0 == 172 && b1 in 16..31 -> false // RFC1918 172.16.0.0/12
            b0 == 192 && b1 == 0 && b2 == 0 -> false // IETF protocol assignments 192.0.0.0/24
            b0 == 192 && b1 == 0 && b2 == 2 -> false // TEST-NET-1 192.0.2.0/24
            b0 == 192 && b1 == 168 -> false // RFC1918 192.168.0.0/16
            b0 == 198 && (b1 == 18 || b1 == 19) -> false // Benchmarking 198.18.0.0/15
            b0 == 198 && b1 == 51 && b2 == 100 -> false // TEST-NET-2
            b0 == 203 && b1 == 0 && b2 == 113 -> false // TEST-NET-3
            b0 >= 224 -> false // Multicast + reserved 224.0.0.0/4+
            else -> true
        }
    }

    private fun isPublicIpv6Bytes(b: ByteArray): Boolean {
        if (b.size != 16) return false
        val b0 = b[0].toInt() and 0xFF
        val b1 = b[1].toInt() and 0xFF
        if ((b0 and 0xFE) == 0xFC) return false // ULA fc00::/7
        if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return false // Link-local fe80::/10
        if (b0 == 0xFF) return false // Multicast ff00::/8
        // ::ffff:0:0/96 (IPv4-mapped) or ::/96 (IPv4-compatible)
        val first10Zero = (0 until 10).all { b[it] == 0.toByte() }
        if (first10Zero) {
            val isMapped = b[10] == 0xFF.toByte() && b[11] == 0xFF.toByte()
            val isCompat = b[10] == 0.toByte() && b[11] == 0.toByte()
            if (isMapped || isCompat) {
                return isPublicIpv4Bytes(b.copyOfRange(12, 16))
            }
        }
        return true
    }

    fun resolvePublicAddress(
        rawUrl: String,
        requireHttps: Boolean = true,
        resolver: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) },
    ): InetAddress? {
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (requireHttps) {
            if (scheme != "https") return null
        } else if (scheme != "https" && scheme != "http") {
            return null
        }
        if (!uri.userInfo.isNullOrEmpty()) return null
        val host = uri.host?.trim()?.removePrefix("[")?.removeSuffix("]") ?: return null
        if (isBlockedHostname(host)) return null
        val addrs = runCatching { resolver(host) }.getOrNull() ?: return null
        if (addrs.isEmpty()) return null
        if (!addrs.all { isPublicIpAddress(it) }) return null
        return addrs.first()
    }

    fun openPinnedConnection(
        rawUrl: String,
        requireHttps: Boolean = true,
        connectTimeoutMs: Int = 5_000,
        readTimeoutMs: Int = 5_000,
    ): HttpURLConnection? {
        val pinnedIp = resolvePublicAddress(rawUrl, requireHttps = requireHttps) ?: return null
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val url = runCatching { uri.toURL() }.getOrNull() ?: return null
        val conn = (if (scheme == "https") {
            (url.openConnection() as HttpsURLConnection).apply {
                sslSocketFactory = PinnedIpSslSocketFactory(
                    delegate = HttpsURLConnection.getDefaultSSLSocketFactory(),
                    pinnedIp = pinnedIp,
                    connectTimeoutMs = connectTimeoutMs,
                )
            }
        } else {
            // Re-pin HTTP connections via literal IP + explicit Host header to prevent TOCTOU DNS rebinding.
            val port = if (uri.port > 0) uri.port else 80
            val ipHost = if (pinnedIp is Inet6Address) "[${pinnedIp.hostAddress}]" else pinnedIp.hostAddress
            val pinnedUrl = URL(scheme, ipHost, port, uri.rawPath.orEmpty() + (uri.rawQuery?.let { "?$it" } ?: ""))
            (pinnedUrl.openConnection() as HttpURLConnection).apply {
                val hostHeader = if (uri.port > 0) "${uri.host}:${uri.port}" else uri.host
                setRequestProperty("Host", hostHeader)
            }
        })
        conn.instanceFollowRedirects = false
        conn.connectTimeout = connectTimeoutMs
        conn.readTimeout = readTimeoutMs
        return conn
    }

    fun readBoundedBytes(stream: InputStream, maxBytes: Int): ByteArray? {
        val buf = ByteArray(8 * 1024)
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private class PinnedIpSslSocketFactory(
        private val delegate: SSLSocketFactory,
        private val pinnedIp: InetAddress,
        private val connectTimeoutMs: Int,
    ) : SSLSocketFactory() {
        override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites
        override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

        override fun createSocket(s: Socket?, host: String?, port: Int, autoClose: Boolean): Socket =
            delegate.createSocket(s, host, port, autoClose)

        override fun createSocket(host: String?, port: Int): Socket {
            val raw = Socket()
            try {
                raw.connect(InetSocketAddress(pinnedIp, port), connectTimeoutMs)
                return delegate.createSocket(raw, host, port, true)
            } catch (e: IOException) {
                runCatching { raw.close() }
                throw e
            }
        }

        override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket {
            val raw = Socket()
            try {
                raw.bind(InetSocketAddress(localHost, localPort))
                raw.connect(InetSocketAddress(pinnedIp, port), connectTimeoutMs)
                return delegate.createSocket(raw, host, port, true)
            } catch (e: IOException) {
                runCatching { raw.close() }
                throw e
            }
        }

        override fun createSocket(host: InetAddress?, port: Int): Socket =
            throw SecurityException("Unpinned InetAddress connection blocked")

        override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
            throw SecurityException("Unpinned InetAddress connection blocked")
    }
}
