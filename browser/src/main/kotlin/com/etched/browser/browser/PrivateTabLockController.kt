// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PrivateTabLockState(
    val enabled: Boolean = false,
    val manualUnlock: Boolean = false,
    val unlockedTabIds: Set<String> = emptySet(),
    val lockGeneration: Int = 0,
    val authenticating: Boolean = false,
    val inFront: Boolean = true,
) {
    fun isLocked(tabId: String?, isPrivate: Boolean): Boolean =
        enabled && isPrivate && tabId != null && tabId !in unlockedTabIds
}

/**
 * Coordinates locking and unlocking private tabs behind device biometrics / screen lock.
 * Leaving a private tab (switching tabs, opening the tab switcher, or backgrounding the app)
 * immediately locks it again.
 */
class PrivateTabLockController {
    private val _state = MutableStateFlow(PrivateTabLockState())
    val state: StateFlow<PrivateTabLockState> = _state.asStateFlow()

    @Volatile var onCancelUnlockPrompt: (() -> Unit)? = null
    @Volatile var onLock: (() -> Unit)? = null

    fun syncSettings(enabled: Boolean, manualUnlock: Boolean) {
        val current = _state.value
        if (current.enabled == enabled && current.manualUnlock == manualUnlock) return
        _state.value = current.copy(
            enabled = enabled,
            manualUnlock = manualUnlock,
            unlockedTabIds = if (enabled) current.unlockedTabIds else emptySet(),
        )
    }

    fun setInFront(inFront: Boolean) {
        val current = _state.value
        if (current.inFront != inFront) {
            _state.value = current.copy(inFront = inFront)
        }
    }

    fun didOpenPrivateTab(tabId: String, openerTabId: String? = null) {
        val current = _state.value
        if (!current.enabled) return
        if (openerTabId != null && current.isLocked(openerTabId, isPrivate = true)) return
        _state.value = current.copy(unlockedTabIds = current.unlockedTabIds + tabId)
    }

    fun frontTabChanged(tabId: String?, isPrivate: Boolean) {
        onCancelUnlockPrompt?.invoke()
        val current = _state.value
        if (!current.enabled || current.unlockedTabIds.isEmpty()) return
        if (isPrivate && tabId != null && tabId in current.unlockedTabIds) {
            val staying = setOf(tabId)
            val droppedAny = current.unlockedTabIds.size > 1
            _state.value = current.copy(unlockedTabIds = staying)
            if (droppedAny) onLock?.invoke()
        } else {
            lock(left = false)
        }
    }

    fun lock(left: Boolean = false) {
        val current = _state.value
        if (!current.enabled || (current.authenticating && !left)) return
        onCancelUnlockPrompt?.invoke()
        _state.value = current.copy(
            unlockedTabIds = emptySet(),
            lockGeneration = current.lockGeneration + 1,
        )
        onLock?.invoke()
    }

    fun beginAuth(): Int? {
        val current = _state.value
        if (current.authenticating) return null
        _state.value = current.copy(authenticating = true)
        return current.lockGeneration
    }

    fun finishUnlock(tabId: String, generation: Int, succeeded: Boolean): Boolean {
        val current = _state.value
        _state.value = current.copy(authenticating = false)
        if (!succeeded || current.lockGeneration != generation) return false
        _state.value = _state.value.copy(unlockedTabIds = setOf(tabId))
        return true
    }

    fun finishToggleEnabled(targetEnabled: Boolean, succeeded: Boolean): Boolean {
        val current = _state.value
        _state.value = current.copy(authenticating = false)
        if (!succeeded) return false
        _state.value = _state.value.copy(
            enabled = targetEnabled,
            unlockedTabIds = emptySet(),
            lockGeneration = current.lockGeneration + 1,
        )
        if (targetEnabled) {
            onLock?.invoke()
        }
        return true
    }
}
