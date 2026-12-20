// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AmoOriginPolicyTest {

    @Test
    fun acceptsValidHttpsAddonsMozillaOrgUrls() {
        assertTrue(AmoOriginPolicy.isAmoOrigin("https://addons.mozilla.org/android/"))
        assertTrue(AmoOriginPolicy.isAmoOrigin("https://addons.mozilla.org/en-US/android/addon/ublock-origin/"))
        assertTrue(AmoOriginPolicy.isAmoOrigin("https://addons.mozilla.org:443/android/"))
        assertTrue(AmoOriginPolicy.isAmoXpiUrl("https://addons.mozilla.org/android/downloads/file/12345/ublock.xpi"))
    }

    @Test
    fun rejectsNonHttpsSubdomainSuffixUserinfoAndMalformedUrls() {
        assertFalse(AmoOriginPolicy.isAmoOrigin("http://addons.mozilla.org/android/"))
        assertFalse(AmoOriginPolicy.isAmoOrigin("https://evil.addons.mozilla.org/android/"))
        assertFalse(AmoOriginPolicy.isAmoOrigin("https://addons.mozilla.org.evil.com/android/"))
        assertFalse(AmoOriginPolicy.isAmoOrigin("https://addons.mozilla.org@evil.com/android/"))
        assertFalse(AmoOriginPolicy.isAmoOrigin("https://addons.mozilla.org:8443/android/"))
        assertFalse(AmoOriginPolicy.isAmoOrigin(""))
        assertFalse(AmoOriginPolicy.isAmoOrigin("not a url"))
        assertFalse(AmoOriginPolicy.isAmoXpiUrl("https://evil.example.com/addon.xpi"))
        assertFalse(AmoOriginPolicy.isAmoXpiUrl("https://addons.mozilla.org/android/addon/ublock-origin/"))
    }

    @Test
    fun downloadRoutingEnforcesAmoOriginForExtensionInstalls() {
        val amoReq = ExternalDownloadRequest(
            requestId = "1",
            tabId = "tab-1",
            url = "https://addons.mozilla.org/android/downloads/file/12345/ublock.xpi",
            filename = "ublock.xpi",
            mimeType = "application/x-xpinstall",
        )
        assertTrue(DownloadRouting.route(amoReq) == DownloadRoute.EXTENSION_INSTALL)

        val thirdPartyReq = ExternalDownloadRequest(
            requestId = "2",
            tabId = "tab-1",
            url = "https://evil.example.com/addon.xpi",
            filename = "addon.xpi",
            mimeType = "application/x-xpinstall",
        )
        assertTrue(DownloadRouting.route(thirdPartyReq) == DownloadRoute.IGNORE)
    }
}
