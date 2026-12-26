// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
//
// Adapted from Koan (https://github.com/Nerzouille/Koan), PR #17
// Copyright (c) 2026 Nerzouille — MIT License

package com.etched.browser.enginegecko

import org.mozilla.geckoview.Autofill
import org.mozilla.geckoview.GeckoSession

/**
 * Pure policy helpers for system autofill isolation across regular/private tabs and tab switches.
 */
internal object GeckoAutofillPolicy {
    fun isAutofillAllowed(hasSession: Boolean, isPrivate: Boolean): Boolean =
        hasSession && !isPrivate

    fun shouldCancelAutofillOnSwitch(previousSession: Any?, nextSession: Any?): Boolean =
        previousSession != null && previousSession !== nextSession
}

/**
 * Wraps GeckoView's own [Autofill.Delegate] (`GeckoView$AndroidAutofillDelegate`) and forwards
 * all eight callbacks when autofill is permitted for the currently bound non-private session.
 *
 * Every method is implemented explicitly because Kotlin interface delegation (`by`) does not
 * forward Java interface `default` methods.
 */
internal class ForwardingAutofillDelegate(
    private val delegate: Autofill.Delegate,
    private val isPrivateSession: (GeckoSession) -> Boolean = { it.settings.usePrivateMode },
    private val isAllowed: () -> Boolean,
) : Autofill.Delegate {

    private fun canForward(session: GeckoSession): Boolean =
        isAllowed() && !isPrivateSession(session)

    override fun onSessionStart(session: GeckoSession) {
        if (!canForward(session)) return
        delegate.onSessionStart(session)
    }

    override fun onSessionCommit(session: GeckoSession, node: Autofill.Node, data: Autofill.NodeData) {
        if (!canForward(session)) return
        delegate.onSessionCommit(session, node, data)
    }

    override fun onSessionCancel(session: GeckoSession) {
        if (!canForward(session)) return
        delegate.onSessionCancel(session)
    }

    override fun onNodeAdd(session: GeckoSession, node: Autofill.Node, data: Autofill.NodeData) {
        if (!canForward(session)) return
        delegate.onNodeAdd(session, node, data)
    }

    override fun onNodeRemove(session: GeckoSession, node: Autofill.Node, data: Autofill.NodeData) {
        if (!canForward(session)) return
        delegate.onNodeRemove(session, node, data)
    }

    override fun onNodeUpdate(session: GeckoSession, node: Autofill.Node, data: Autofill.NodeData) {
        if (!canForward(session)) return
        delegate.onNodeUpdate(session, node, data)
    }

    override fun onNodeFocus(session: GeckoSession, node: Autofill.Node, data: Autofill.NodeData) {
        if (!canForward(session)) return
        delegate.onNodeFocus(session, node, data)
    }

    override fun onNodeBlur(session: GeckoSession, node: Autofill.Node, data: Autofill.NodeData) {
        if (!canForward(session)) return
        delegate.onNodeBlur(session, node, data)
    }
}
