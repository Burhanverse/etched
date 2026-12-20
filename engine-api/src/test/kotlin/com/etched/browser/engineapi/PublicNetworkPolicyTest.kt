// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class PublicNetworkPolicyTest {

    @Test
    fun `blocks loopback, private, cgnat, link-local, metadata, ula, and ipv4-mapped private ips`() {
        val blockedIps = listOf(
            "127.0.0.1",
            "127.1.2.3",
            "0.0.0.0",
            "10.0.0.1",
            "172.16.0.1",
            "172.31.255.254",
            "192.168.1.1",
            "100.64.0.1",
            "169.254.169.254",
            "224.0.0.1",
            "::1",
            "fc00::1",
            "fd12:3456::1",
            "fe80::1",
            "::ffff:127.0.0.1",
            "::ffff:10.0.0.5",
            "::ffff:169.254.169.254",
        )
        for (ip in blockedIps) {
            val addr = InetAddress.getByName(ip)
            assertFalse("Expected blocked IP: $ip", PublicNetworkPolicy.isPublicIpAddress(addr))
        }
        assertTrue(PublicNetworkPolicy.isPublicIpAddress(InetAddress.getByName("93.184.216.34")))
        assertTrue(PublicNetworkPolicy.isPublicIpAddress(InetAddress.getByName("172.32.0.1")))
    }

    @Test
    fun `resolvePublicAddress blocks local hostnames, userinfo, and private dns answers`() {
        val publicResolver: (String) -> Array<InetAddress> = {
            arrayOf(InetAddress.getByName("93.184.216.34"))
        }
        val mixedResolver: (String) -> Array<InetAddress> = {
            arrayOf(InetAddress.getByName("93.184.216.34"), InetAddress.getByName("192.168.1.10"))
        }
        assertNotNull(PublicNetworkPolicy.resolvePublicAddress("https://example.com/icon.png", resolver = publicResolver))
        assertNull(PublicNetworkPolicy.resolvePublicAddress("https://localhost/icon.png", resolver = publicResolver))
        assertNull(PublicNetworkPolicy.resolvePublicAddress("https://printer.local/icon.png", resolver = publicResolver))
        assertNull(PublicNetworkPolicy.resolvePublicAddress("https://metadata.internal/latest", resolver = publicResolver))
        assertNull(PublicNetworkPolicy.resolvePublicAddress("https://intranet/icon.png", resolver = publicResolver))
        assertNull(PublicNetworkPolicy.resolvePublicAddress("https://user@example.com/icon.png", resolver = publicResolver))
        assertNull(PublicNetworkPolicy.resolvePublicAddress("http://example.com/icon.png", requireHttps = true, resolver = publicResolver))
        assertNull(PublicNetworkPolicy.resolvePublicAddress("https://rebind.example.com/", resolver = mixedResolver))
    }
}
