// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalIntentSanitizerTest {

    @Test
    fun `rejects self package and self component overrides`() {
        val own = "com.etched.browser"
        assertFalse(
            ExternalIntentSanitizer.isAllowedParsedExternalIntent(
                action = Intent.ACTION_VIEW,
                targetPackage = own,
                componentPackage = null,
                dataScheme = "https",
                ownPackageName = own,
            ),
        )
        assertFalse(
            ExternalIntentSanitizer.isAllowedParsedExternalIntent(
                action = Intent.ACTION_VIEW,
                targetPackage = null,
                componentPackage = own,
                dataScheme = "https",
                ownPackageName = own,
            ),
        )
    }

    @Test
    fun `rejects non-view actions and dangerous schemes`() {
        val own = "com.etched.browser"
        assertFalse(
            ExternalIntentSanitizer.isAllowedParsedExternalIntent(
                action = Intent.ACTION_SEND,
                targetPackage = "com.other.app",
                componentPackage = null,
                dataScheme = "https",
                ownPackageName = own,
            ),
        )
        val forbidden = listOf(
            null, "", "file", "content", "javascript", "vbscript",
            "data", "blob", "about", "moz-extension", "chrome",
            "resource", "jar", "view-source", "intent",
        )
        for (scheme in forbidden) {
            assertFalse(
                "Expected scheme=$scheme to be rejected",
                ExternalIntentSanitizer.isAllowedExternalTargetScheme(scheme),
            )
            assertFalse(
                "Expected parsed intent scheme=$scheme to be rejected",
                ExternalIntentSanitizer.isAllowedParsedExternalIntent(
                    action = Intent.ACTION_VIEW,
                    targetPackage = "com.other.app",
                    componentPackage = "com.other.app",
                    dataScheme = scheme,
                    ownPackageName = own,
                ),
            )
        }
    }

    @Test
    fun `allows external app schemes and https targets`() {
        val own = "com.etched.browser"
        for (scheme in listOf("https", "http", "mailto", "tel", "geo", "market", "whatsapp")) {
            assertTrue(
                "Expected scheme=$scheme to be allowed",
                ExternalIntentSanitizer.isAllowedParsedExternalIntent(
                    action = null,
                    targetPackage = "com.other.app",
                    componentPackage = "com.other.app",
                    dataScheme = scheme,
                    ownPackageName = own,
                ),
            )
        }
    }
}
