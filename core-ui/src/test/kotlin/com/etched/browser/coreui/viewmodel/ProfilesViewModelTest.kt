// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import com.etched.browser.browser.BrowserSettings
import com.etched.browser.engineapi.DEFAULT_PROFILE_ID
import com.etched.browser.engineapi.ProfileInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilesViewModelTest {

    private class FakeSettingsStore : SettingsStorePort {
        override val state = MutableStateFlow(BrowserSettings())
        override fun update(transform: (BrowserSettings) -> BrowserSettings) {
            state.value = transform(state.value)
        }
    }

    private class FakeRepository : ProfilesRepositoryPort {
        val profiles = mutableListOf(ProfileInfo(DEFAULT_PROFILE_ID, "Default", DEFAULT_PROFILE_ID, isDefault = true))
        var events = mutableListOf<String>()
        override fun listProfiles(): List<ProfileInfo> = profiles.toList()
        override fun createProfile(name: String, colorIndex: Int, icon: String, emoji: String): ProfileInfo {
            events += "create:$name"
            val p = ProfileInfo("prof_1", name, "ctx_1", colorIndex, icon, emoji)
            profiles += p
            return p
        }
        override fun updateProfile(
            profileId: String,
            name: String,
            colorIndex: Int,
            icon: String?,
            emoji: String?,
        ) {
            events += "update:$profileId:$name"
            val i = profiles.indexOfFirst { it.id == profileId }
            if (i >= 0) {
                profiles[i] = profiles[i].copy(name = name, colorIndex = colorIndex, icon = icon ?: "", emoji = emoji ?: "")
            }
        }
        override fun setProfileLocked(profileId: String, locked: Boolean) {
            events += "lock:$profileId:$locked"
            val i = profiles.indexOfFirst { it.id == profileId }
            if (i >= 0) profiles[i] = profiles[i].copy(locked = locked)
        }
    }

    private fun awaitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 3000L
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(10L)
        assertTrue("condition not met", condition())
    }

    @Test
    fun initialStateDefaultsToSingleDefaultProfile() {
        val vm = ProfilesViewModel(FakeRepository(), FakeSettingsStore(), Dispatchers.Unconfined)
        assertEquals(1, vm.state.value.profiles.size)
        assertEquals(DEFAULT_PROFILE_ID, vm.state.value.activeProfileId)
        assertEquals(BrowserSettings().singleProfileMode, vm.state.value.singleProfileMode)
        assertEquals("missing", vm.getActiveProfileContextId("missing"))
    }

    @Test
    fun bridgeUpdatesAndActiveProfileFlowStayInSync() {
        val settings = FakeSettingsStore()
        val vm = ProfilesViewModel(FakeRepository(), settings, Dispatchers.Unconfined)
        val list = listOf(
            ProfileInfo(DEFAULT_PROFILE_ID, "Default", DEFAULT_PROFILE_ID, isDefault = true),
            ProfileInfo("prof_2", "Work", "ctx_2"),
        )
        vm.onProfilesUpdated(list)
        assertEquals(list, vm.state.value.profiles)
        assertEquals("ctx_2", vm.getActiveProfileContextId("prof_2"))
        assertEquals("prof_2", vm.profileById("prof_2")?.id)
        vm.onActiveProfileChanged("prof_2")
        assertEquals("prof_2", settings.state.value.activeProfileId)
        assertEquals("prof_2", vm.state.value.activeProfileId)
        vm.onSetSingleProfileMode(true)
        assertTrue(vm.state.value.singleProfileMode)
        assertTrue(settings.state.value.singleProfileMode)
    }

    @Test
    fun createProfileRefreshesListAndSignalsSwitch() {
        val settings = FakeSettingsStore().apply {
            state.value = state.value.copy(singleProfileMode = true)
        }
        val vm = ProfilesViewModel(FakeRepository(), settings, Dispatchers.Unconfined)
        vm.onCreateProfile("Work", 2, "briefcase", "")
        awaitUntil { vm.state.value.createdProfileNonce == 1 }
        assertEquals("prof_1", vm.state.value.createdProfileId)
        assertEquals(2, vm.state.value.profiles.size)
        assertFalse(vm.state.value.singleProfileMode)
        assertFalse(settings.state.value.singleProfileMode)
    }

    @Test
    fun renameProfileUpdatesRepositoryAndState() {
        val repo = FakeRepository()
        val vm = ProfilesViewModel(repo, FakeSettingsStore(), Dispatchers.Unconfined)
        vm.onRenameProfile(DEFAULT_PROFILE_ID, "Personal", 3, "user", "")
        awaitUntil { vm.state.value.profiles.first().name == "Personal" }
        assertEquals(3, vm.state.value.profiles.first().colorIndex)
        assertNull(vm.state.value.createdProfileId)
    }
}
