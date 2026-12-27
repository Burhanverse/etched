// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.content.Intent
import com.etched.browser.engineapi.AppLinkPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalIntentSanitizerTest {

    private class FakeMutableParsedIntent(
        override var action: String? = null,
        override val targetPackage: String? = "com.vendor.pay",
        override val componentPackage: String? = "com.vendor.pay",
        override val dataScheme: String? = "upi",
        override var flags: Int = 0,
        var hasComponent: Boolean = true,
        var hasSelector: Boolean = true,
        var hasClipData: Boolean = true,
        var hasBrowsableCategory: Boolean = false,
        val extras: MutableMap<String, Any> = linkedMapOf(
            "txn_id" to "t-123",
            "amount" to 499,
            "browser_fallback_url" to "https://pay.example/fallback",
        ),
    ) : ExternalIntentSanitizer.MutableParsedIntent {
        override fun addBrowsableCategory() {
            hasBrowsableCategory = true
        }

        override fun clearComponent() {
            hasComponent = false
        }

        override fun clearSelector() {
            hasSelector = false
        }

        override fun clearClipData() {
            hasClipData = false
        }
    }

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

    @Test
    fun `preserves ordinary extras while clearing component selector clipData and grant flags`() {
        val grantFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
            Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
        val fake = FakeMutableParsedIntent(
            action = null,
            flags = grantFlags or Intent.FLAG_ACTIVITY_CLEAR_TOP,
        )

        val allowed = ExternalIntentSanitizer.sanitizeParsedIntent(
            target = fake,
            ownPackageName = "com.etched.browser",
            addNewTask = true,
        )

        assertTrue(allowed)
        assertEquals(Intent.ACTION_VIEW, fake.action)
        assertTrue(fake.hasBrowsableCategory)
        assertFalse(fake.hasComponent)
        assertFalse(fake.hasSelector)
        assertFalse(fake.hasClipData)
        assertEquals(0, fake.flags and grantFlags)
        assertEquals(
            Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK,
            fake.flags,
        )
        assertEquals("t-123", fake.extras["txn_id"])
        assertEquals(499, fake.extras["amount"])
        assertEquals("https://pay.example/fallback", fake.extras["browser_fallback_url"])
    }

    @Test
    fun `sanitizeParsedIntent blocks self target non-view action and dangerous schemes`() {
        val own = "com.etched.browser"
        assertFalse(
            ExternalIntentSanitizer.sanitizeParsedIntent(
                FakeMutableParsedIntent(targetPackage = own),
                ownPackageName = own,
                addNewTask = false,
            ),
        )
        assertFalse(
            ExternalIntentSanitizer.sanitizeParsedIntent(
                FakeMutableParsedIntent(componentPackage = own),
                ownPackageName = own,
                addNewTask = false,
            ),
        )
        assertFalse(
            ExternalIntentSanitizer.sanitizeParsedIntent(
                FakeMutableParsedIntent(action = Intent.ACTION_SEND),
                ownPackageName = own,
                addNewTask = false,
            ),
        )
        assertFalse(
            ExternalIntentSanitizer.sanitizeParsedIntent(
                FakeMutableParsedIntent(dataScheme = "javascript"),
                ownPackageName = own,
                addNewTask = false,
            ),
        )
    }

    @Test
    fun `browser_fallback_url remains supported for intent URIs`() {
        val uri = "intent://pay?pa=shop@upi#Intent;scheme=upi;package=com.vendor.pay;S.txn_ref=9876;S.browser_fallback_url=https%3A%2F%2Fpay.example%2Ffallback;end"
        assertEquals(
            "https://pay.example/fallback",
            AppLinkPolicy.parseSafeIntentFallbackUrl(uri),
        )
        assertNull(
            AppLinkPolicy.parseSafeIntentFallbackUrl(
                "intent://x#Intent;scheme=upi;S.browser_fallback_url=javascript%3Aalert(1);end",
            ),
        )
        assertNull(
            AppLinkPolicy.parseSafeIntentFallbackUrl(
                "intent://x#Intent;scheme=upi;S.browser_fallback_url=file%3A%2F%2F%2Fetc%2Fpasswd;end",
            ),
        )
    }
}
