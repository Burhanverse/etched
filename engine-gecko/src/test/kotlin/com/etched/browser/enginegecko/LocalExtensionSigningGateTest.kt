// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalExtensionSigningGateTest {

    @Test
    fun signedExtensionsAllowedRegardlessOfLocalToggle() {
        assertTrue(
            GeckoExtensionsManager.isUnsignedInstallAllowed(
                localToggleEnabled = false,
                localFileInstallInFlight = false,
                signedState = 2,
                extensionId = "ext@amo",
                expectedLocalId = null,
            ),
        )
    }

    @Test
    fun unsignedExtensionsBlockedWhenToggleOffOrNotFromLocalFilePicker() {
        assertFalse(
            GeckoExtensionsManager.isUnsignedInstallAllowed(
                localToggleEnabled = false,
                localFileInstallInFlight = true,
                signedState = 0,
                extensionId = "local@test",
                expectedLocalId = "local@test",
            ),
        )
        // Web-initiated install while toggle is ON must still be blocked.
        assertFalse(
            GeckoExtensionsManager.isUnsignedInstallAllowed(
                localToggleEnabled = true,
                localFileInstallInFlight = false,
                signedState = 0,
                extensionId = "web@evil",
                expectedLocalId = null,
            ),
        )
        // Mismatched ID during local file install must be blocked.
        assertFalse(
            GeckoExtensionsManager.isUnsignedInstallAllowed(
                localToggleEnabled = true,
                localFileInstallInFlight = true,
                signedState = 0,
                extensionId = "other@id",
                expectedLocalId = "local@test",
            ),
        )
    }

    @Test
    fun unsignedExtensionAllowedOnlyWhenToggleOnAndLocalFileInstallMatchesId() {
        assertTrue(
            GeckoExtensionsManager.isUnsignedInstallAllowed(
                localToggleEnabled = true,
                localFileInstallInFlight = true,
                signedState = 0,
                extensionId = "local@test",
                expectedLocalId = "local@test",
            ),
        )
    }
}
