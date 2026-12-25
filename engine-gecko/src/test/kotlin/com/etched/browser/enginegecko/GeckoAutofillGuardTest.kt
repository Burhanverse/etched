// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.enginegecko

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.geckoview.Autofill
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import java.lang.reflect.Proxy

class GeckoAutofillGuardTest {

    @Test
    fun `policy allows regular active session and blocks private or missing sessions`() {
        assertTrue(GeckoAutofillPolicy.isAutofillAllowed(hasSession = true, isPrivate = false))
        assertFalse(GeckoAutofillPolicy.isAutofillAllowed(hasSession = true, isPrivate = true))
        assertFalse(GeckoAutofillPolicy.isAutofillAllowed(hasSession = false, isPrivate = false))
        assertFalse(GeckoAutofillPolicy.isAutofillAllowed(hasSession = false, isPrivate = true))
    }

    @Test
    fun `policy cancels autofill on tab switch but preserves session on resume`() {
        val tabA = Any()
        val tabB = Any()
        assertFalse(GeckoAutofillPolicy.shouldCancelAutofillOnSwitch(null, tabA))
        assertFalse(GeckoAutofillPolicy.shouldCancelAutofillOnSwitch(tabA, tabA))
        assertTrue(GeckoAutofillPolicy.shouldCancelAutofillOnSwitch(tabA, tabB))
        assertTrue(GeckoAutofillPolicy.shouldCancelAutofillOnSwitch(tabA, null))
    }

    @Test
    fun `forwarding delegate forwards all eight callbacks when allowed and suppresses in private`() {
        val recorded = mutableListOf<String>()
        val inner = Proxy.newProxyInstance(
            Autofill.Delegate::class.java.classLoader,
            arrayOf(Autofill.Delegate::class.java),
        ) { _, method, _ ->
            recorded += method.name
            null
        } as Autofill.Delegate

        var allowed = true
        val unsafeField = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = unsafeField.get(null) as sun.misc.Unsafe
        val regular = unsafe.allocateInstance(GeckoSession::class.java) as GeckoSession
        val privateSession = unsafe.allocateInstance(GeckoSession::class.java) as GeckoSession
        val wrapper = ForwardingAutofillDelegate(
            delegate = inner,
            isPrivateSession = { it === privateSession },
            isAllowed = { allowed },
        )

        val node = unsafe.allocateInstance(Autofill.Node::class.java) as Autofill.Node
        val data = unsafe.allocateInstance(Autofill.NodeData::class.java) as Autofill.NodeData
        fun invokeAll(s: GeckoSession) {
            // Use reflection for Node/NodeData null-safe invocation matching GeckoView's interface.
            for (name in listOf(
                "onSessionStart",
                "onSessionCommit",
                "onSessionCancel",
                "onNodeAdd",
                "onNodeRemove",
                "onNodeUpdate",
                "onNodeFocus",
                "onNodeBlur",
            )) {
                val m = Autofill.Delegate::class.java.methods.first { it.name == name }
                if (m.parameterCount == 1) {
                    m.invoke(wrapper, s)
                } else {
                    m.invoke(wrapper, s, node, data)
                }
            }
        }

        invokeAll(regular)
        assertEquals(
            listOf(
                "onSessionStart",
                "onSessionCommit",
                "onSessionCancel",
                "onNodeAdd",
                "onNodeRemove",
                "onNodeUpdate",
                "onNodeFocus",
                "onNodeBlur",
            ),
            recorded,
        )

        recorded.clear()
        invokeAll(privateSession)
        assertTrue("Private session must never forward autofill callbacks", recorded.isEmpty())

        allowed = false
        invokeAll(regular)
        assertTrue("Disallowed boundary must suppress autofill callbacks", recorded.isEmpty())
    }
}
