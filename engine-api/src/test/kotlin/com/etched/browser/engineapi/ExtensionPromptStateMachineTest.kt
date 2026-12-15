// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionPromptStateMachineTest {

    @Test
    fun promptTransitionsThroughShownAcceptedDeniedDismissedAndError() {
        var result: Pair<Boolean, Boolean>? = null
        val prompt = ExtensionInstallPrompt(
            extensionId = "uBlock0@raymondhill.net",
            name = "uBlock Origin",
            version = "1.60.0",
            permissions = listOf("<all_urls>", "webRequestBlocking"),
            origins = listOf("https://*/*"),
            kind = ExtensionPromptKind.INSTALL,
            creatorName = "Raymond Hill",
            dataCollectionPermissions = listOf("technicalAndInteraction"),
            onResult = { allow, allowInPrivate -> result = allow to allowInPrivate },
        )

        val sm = ExtensionPromptStateMachine()
        assertEquals(ExtensionPromptPhase.IDLE, sm.state.phase)

        val shown = sm.show(prompt)
        assertEquals(ExtensionPromptPhase.SHOWN, shown.phase)
        assertFalse(shown.allowInPrivate)

        val accepted = sm.accept(allowInPrivate = true)
        assertEquals(ExtensionPromptPhase.ACCEPTED, accepted.phase)
        assertEquals(true to true, result)

        sm.show(prompt)
        val denied = sm.deny()
        assertEquals(ExtensionPromptPhase.DENIED, denied.phase)
        assertEquals(false to false, result)

        sm.show(prompt)
        val dismissed = sm.dismiss()
        assertEquals(ExtensionPromptPhase.DISMISSED, dismissed.phase)
        assertEquals(false to false, result)

        val errored = sm.fail("Blocked for your security")
        assertEquals(ExtensionPromptPhase.ERROR, errored.phase)
        assertEquals("Blocked for your security", errored.errorMessage)

        val cleared = sm.clear()
        assertEquals(ExtensionPromptPhase.IDLE, cleared.phase)
        assertNull(cleared.prompt)
    }

    @Test
    fun permissionLabelsTranslateKnownKeysAndHostPatterns() {
        assertEquals(
            "Access your data for all websites",
            ExtensionPermissionLabels.describe("<all_urls>"),
        )
        assertEquals(
            "Access your data on https://*.example.com/*",
            ExtensionPermissionLabels.describe("https://*.example.com/*"),
        )
        assertEquals(
            "Technical and interaction data",
            ExtensionPermissionLabels.describeDataCollection("technicalAndInteraction"),
        )
    }
}
