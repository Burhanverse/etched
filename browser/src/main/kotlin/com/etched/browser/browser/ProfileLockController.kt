// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser.browser

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ProfileLockState(
    val lockedProfileIds: Set<String> = emptySet(),
    val unlockedProfileIds: Set<String> = emptySet(),
    val appLocked: Boolean = false,
    val lockGeneration: Int = 0,
    val authenticating: Boolean = false,
    val inFront: Boolean = true,
    val authUnavailableMessage: String? = null,
) {
    fun isLocked(profileId: String?): Boolean =
        appLocked || (profileId != null && profileId in lockedProfileIds && profileId !in unlockedProfileIds)
}

/**
 * Coordinates locking and unlocking profiles behind device biometrics / screen lock.
 * Leaving a profile (switching profiles or backgrounding the app) immediately locks it again.
 */
class ProfileLockController {
    private val _state = MutableStateFlow(ProfileLockState())
    val state: StateFlow<ProfileLockState> = _state.asStateFlow()

    @Volatile var onCancelUnlockPrompt: (() -> Unit)? = null
    @Volatile var onLock: (() -> Unit)? = null

    fun syncLockedProfiles(lockedIds: Set<String>) {
        val current = _state.value
        val nextUnlocked = current.unlockedProfileIds.intersect(lockedIds)
        if (current.lockedProfileIds == lockedIds && current.unlockedProfileIds == nextUnlocked) return
        _state.value = current.copy(
            lockedProfileIds = lockedIds,
            unlockedProfileIds = nextUnlocked,
        )
    }

    fun setInFront(inFront: Boolean) {
        val current = _state.value
        if (current.inFront != inFront) {
            _state.value = current.copy(inFront = inFront)
        }
    }

    fun onProfileChanged(newProfileId: String) {
        onCancelUnlockPrompt?.invoke()
        val current = _state.value
        val staying = if (newProfileId in current.unlockedProfileIds) setOf(newProfileId) else emptySet()
        val droppedAny = current.unlockedProfileIds.size != staying.size
        val shouldBumpGen = droppedAny || current.authenticating
        if (droppedAny || current.authUnavailableMessage != null || current.authenticating) {
            _state.value = current.copy(
                unlockedProfileIds = staying,
                authenticating = false,
                authUnavailableMessage = null,
                lockGeneration = if (shouldBumpGen) current.lockGeneration + 1 else current.lockGeneration,
            )
            if (droppedAny) onLock?.invoke()
        }
    }

    fun lockAll(left: Boolean = false, preserveActiveUnlock: Boolean = false) {
        val current = _state.value
        if (current.lockedProfileIds.isEmpty() || (current.authenticating && !left)) return
        // When unlocking from a locked cover (nothing unlocked), keep the prompt alive across
        // onStop() so OEM skins launching a separate DEVICE_CREDENTIAL Activity don't abort it.
        if (preserveActiveUnlock && current.authenticating && current.unlockedProfileIds.isEmpty()) return
        onCancelUnlockPrompt?.invoke()
        _state.value = current.copy(
            unlockedProfileIds = emptySet(),
            authenticating = if (left) false else current.authenticating,
            lockGeneration = current.lockGeneration + 1,
        )
        onLock?.invoke()
    }

    fun cancelStaleAuth(generation: Int) {
        val current = _state.value
        if (current.authenticating && current.lockGeneration == generation) {
            _state.value = current.copy(authenticating = false)
        }
    }

    fun beginAuth(): Int? {
        val current = _state.value
        if (current.authenticating) return null
        _state.value = current.copy(authenticating = true, authUnavailableMessage = null)
        return current.lockGeneration
    }

    fun lockApp() {
        val current = _state.value
        if (current.appLocked && current.unlockedProfileIds.isEmpty()) return
        onCancelUnlockPrompt?.invoke()
        _state.value = current.copy(
            appLocked = true,
            unlockedProfileIds = emptySet(),
            authenticating = false,
            lockGeneration = current.lockGeneration + 1,
        )
        onLock?.invoke()
    }

    fun setAppLockDisabled() {
        val current = _state.value
        if (!current.appLocked) return
        _state.value = current.copy(
            appLocked = false,
            authenticating = false,
            authUnavailableMessage = null,
            lockGeneration = current.lockGeneration + 1,
        )
    }

    fun finishUnlock(
        profileId: String,
        generation: Int,
        succeeded: Boolean,
        errorMessage: String? = null,
    ): Boolean {
        val current = _state.value
        if (current.lockGeneration != generation) return false
        if (!succeeded) {
            _state.value = current.copy(
                authenticating = false,
                authUnavailableMessage = errorMessage,
            )
            return false
        }
        _state.value = current.copy(
            appLocked = false,
            authenticating = false,
            unlockedProfileIds = setOf(profileId),
            authUnavailableMessage = null,
        )
        return true
    }

    fun finishSetProfileLocked(
        profileId: String,
        targetLocked: Boolean,
        generation: Int,
        succeeded: Boolean,
    ): Boolean {
        val current = _state.value
        if (current.lockGeneration != generation) return false
        if (!succeeded) {
            _state.value = current.copy(authenticating = false)
            return false
        }
        val nextLocked = if (targetLocked) {
            current.lockedProfileIds + profileId
        } else {
            current.lockedProfileIds - profileId
        }
        val nextUnlocked = current.unlockedProfileIds - profileId
        _state.value = current.copy(
            authenticating = false,
            lockedProfileIds = nextLocked,
            unlockedProfileIds = nextUnlocked,
            lockGeneration = current.lockGeneration + 1,
            authUnavailableMessage = null,
        )
        if (targetLocked) onLock?.invoke()
        return true
    }

    fun finishAuthAction(generation: Int, succeeded: Boolean): Boolean {
        val current = _state.value
        if (current.lockGeneration != generation) return false
        _state.value = current.copy(authenticating = false)
        return succeeded
    }

    fun reportDeviceLockUnavailable() {
        _state.value = _state.value.copy(
            authenticating = false,
            authUnavailableMessage = NO_DEVICE_LOCK_MESSAGE,
        )
    }

    companion object {
        const val NO_DEVICE_LOCK_MESSAGE =
            "No screen lock is set up. This profile stays locked until you set a PIN, pattern, password, or biometric in device Settings."
    }
}
