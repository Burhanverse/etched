// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.ProfileInfo
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

interface ProfilesRepositoryPort {
    fun listProfiles(): List<ProfileInfo>
    fun createProfile(
        name: String,
        colorIndex: Int = 1,
        icon: String = "user",
        emoji: String = "",
    ): ProfileInfo
    fun updateProfile(
        profileId: String,
        name: String,
        colorIndex: Int,
        icon: String? = null,
        emoji: String? = null,
    )
    fun setProfileLocked(profileId: String, locked: Boolean) {}
}

data class ProfilesUiState(
    val profiles: List<ProfileInfo> = listOf(
        ProfileInfo(
            id = DEFAULT_PROFILE_ID,
            name = "Default",
            contextId = DEFAULT_PROFILE_ID,
            isDefault = true,
        ),
    ),
    val activeProfileId: String = DEFAULT_PROFILE_ID,
    val singleProfileMode: Boolean = false,
    val createdProfileId: String? = null,
    val createdProfileNonce: Int = 0,
)

/**
 * Owns the profile list, active profile selection, and profile CRUD state. Engine context teardown
 * and platform shortcuts remain in the process-scoped container and Activity.
 */
class ProfilesViewModel(
    private val repository: ProfilesRepositoryPort,
    private val settingsStore: SettingsStorePort,
    collectorDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : ViewModel() {

    private val _profiles = MutableStateFlow(ProfilesUiState().profiles)
    private var createdProfileNonce = 0

    private val _state = MutableStateFlow(
        ProfilesUiState(
            profiles = _profiles.value,
            activeProfileId = settingsStore.state.value.activeProfileId,
            singleProfileMode = settingsStore.state.value.singleProfileMode,
        ),
    )
    val state: StateFlow<ProfilesUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch(collectorDispatcher) {
            settingsStore.state
                .map { it.activeProfileId to it.singleProfileMode }
                .distinctUntilChanged()
                .collect { (activeProfileId, singleProfileMode) ->
                    _state.value = _state.value.copy(
                        activeProfileId = activeProfileId,
                        singleProfileMode = singleProfileMode,
                    )
                }
        }
    }

    private fun publish(profiles: List<ProfileInfo> = _profiles.value) {
        _profiles.value = profiles
        _state.value = _state.value.copy(
            profiles = profiles,
            activeProfileId = settingsStore.state.value.activeProfileId,
            singleProfileMode = settingsStore.state.value.singleProfileMode,
            createdProfileId = _state.value.createdProfileId,
            createdProfileNonce = createdProfileNonce,
        )
    }

    fun onProfilesUpdated(profiles: List<ProfileInfo>) = publish(profiles)

    fun onActiveProfileChanged(profileId: String) {
        settingsStore.update { it.copy(activeProfileId = profileId) }
        publish()
    }

    fun getActiveProfileContextId(profileId: String): String =
        _profiles.value.firstOrNull { it.id == profileId }?.contextId ?: profileId

    fun profileById(profileId: String): ProfileInfo? =
        _profiles.value.firstOrNull { it.id == profileId }

    fun onSetSingleProfileMode(enabled: Boolean) {
        settingsStore.update { it.copy(singleProfileMode = enabled) }
        publish()
    }

    fun onCreateProfile(name: String, colorIndex: Int, icon: String, emoji: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val created = repository.createProfile(name, colorIndex, icon, emoji)
            val all = repository.listProfiles()
            if (settingsStore.state.value.singleProfileMode) {
                settingsStore.update { it.copy(singleProfileMode = false) }
            }
            createdProfileNonce++
            _state.value = _state.value.copy(
                profiles = all,
                singleProfileMode = settingsStore.state.value.singleProfileMode,
                createdProfileId = created.id,
                createdProfileNonce = createdProfileNonce,
            )
            _profiles.value = all
        }
    }

    fun onRenameProfile(profileId: String, name: String, colorIndex: Int, icon: String, emoji: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateProfile(profileId, name, colorIndex, icon, emoji)
            publish(repository.listProfiles())
        }
    }

    fun onSetProfileLocked(profileId: String, locked: Boolean) {
        val prev = settingsStore.state.value.lockedProfileIds
        val next = if (locked) prev + profileId else prev - profileId
        settingsStore.update { it.copy(lockedProfileIds = next) }
        viewModelScope.launch(Dispatchers.IO) {
            repository.setProfileLocked(profileId, locked)
            publish(repository.listProfiles())
        }
    }
}
