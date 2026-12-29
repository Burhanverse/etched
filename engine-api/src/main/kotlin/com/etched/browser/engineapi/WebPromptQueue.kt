// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.engineapi

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Per-tab FIFO queue of active GeckoView prompts.
 * Shows only prompts for the currently selected tab and safely cancels prompts
 * when a session closes, navigates, or is dismissed by the engine.
 */
class WebPromptQueue {
    private val lock = Any()
    private val byTab = LinkedHashMap<String, ArrayDeque<WebPromptRequest>>()
    private var selectedTabId: String? = null

    private val _visiblePrompt = MutableStateFlow<WebPromptRequest?>(null)
    val visiblePrompt: StateFlow<WebPromptRequest?> = _visiblePrompt.asStateFlow()

    fun enqueue(request: WebPromptRequest) {
        val overflow = synchronized(lock) {
            val q = byTab.getOrPut(request.tabId) { ArrayDeque() }
            if (q.size >= MAX_PENDING_PER_TAB) {
                true
            } else {
                q.addLast(request)
                publishLocked()
                false
            }
        }
        if (overflow) {
            request.complete(WebPromptOutcome.Dismissed)
        }
    }

    fun setSelectedTab(tabId: String?) {
        synchronized(lock) {
            selectedTabId = tabId
            publishLocked()
        }
    }

    fun complete(promptId: String, outcome: WebPromptOutcome) {
        val target: WebPromptRequest? = synchronized(lock) {
            var found: WebPromptRequest? = null
            val iter = byTab.entries.iterator()
            while (iter.hasNext()) {
                val (_, q) = iter.next()
                val match = q.firstOrNull { it.id == promptId }
                if (match != null) {
                    q.remove(match)
                    if (q.isEmpty()) iter.remove()
                    found = match
                    break
                }
            }
            publishLocked()
            found
        }
        target?.complete(outcome)
    }

    fun dismissByEngine(promptId: String) {
        complete(promptId, WebPromptOutcome.Dismissed)
    }

    fun cancelForTab(tabId: String) {
        val toDismiss: List<WebPromptRequest> = synchronized(lock) {
            val q = byTab.remove(tabId)
            val list = q?.toList().orEmpty()
            publishLocked()
            list
        }
        toDismiss.forEach { it.complete(WebPromptOutcome.Dismissed) }
    }

    fun cancelAll() {
        val toDismiss: List<WebPromptRequest> = synchronized(lock) {
            val list = byTab.values.flatMap { it.toList() }
            byTab.clear()
            publishLocked()
            list
        }
        toDismiss.forEach { it.complete(WebPromptOutcome.Dismissed) }
    }

    fun tabIdsWithPrompts(): Set<String> = synchronized(lock) {
        byTab.keys.toSet()
    }

    private fun publishLocked() {
        val head = selectedTabId?.let { byTab[it]?.firstOrNull() }
        _visiblePrompt.value = head
    }

    companion object {
        const val MAX_PENDING_PER_TAB: Int = 10
    }
}
