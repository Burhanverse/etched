// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionContextPolicyTest {

    @Test
    fun defaultProfileAndPrivateSessionsUseNativeDefaultContext() {
        assertNull(SessionContextPolicy.geckoSessionContextId(DEFAULT_PROFILE_ID, isPrivate = false))
        assertNull(SessionContextPolicy.geckoSessionContextId(null, isPrivate = false))
        assertNull(SessionContextPolicy.geckoSessionContextId("", isPrivate = false))
        assertNull(SessionContextPolicy.geckoSessionContextId("   ", isPrivate = false))
        assertNull(SessionContextPolicy.geckoSessionContextId(DEFAULT_PROFILE_ID, isPrivate = true))
        assertNull(SessionContextPolicy.geckoSessionContextId("prof_abc123", isPrivate = true))
    }

    @Test
    fun secondaryProfilesUseTrimmedContextId() {
        assertEquals(
            "prof_abc123",
            SessionContextPolicy.geckoSessionContextId("prof_abc123", isPrivate = false),
        )
        assertEquals(
            "prof_abc123",
            SessionContextPolicy.geckoSessionContextId("  prof_abc123  ", isPrivate = false),
        )
    }
}
