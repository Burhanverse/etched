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
        synchronized(lock) {
            val q = byTab.getOrPut(request.tabId) { ArrayDeque() }
            q.addLast(request)
            publishLocked()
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

    private fun publishLocked() {
        val head = selectedTabId?.let { byTab[it]?.firstOrNull() }
        _visiblePrompt.value = head
    }
}
