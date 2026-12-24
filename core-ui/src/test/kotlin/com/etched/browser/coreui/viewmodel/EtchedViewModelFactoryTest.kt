// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.coreui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

class EtchedViewModelFactoryTest {
    private class SampleVm(val value: Int) : ViewModel()
    private class OtherVm : ViewModel()

    @Test
    fun createsAndCachesExpectedViewModel() {
        val store = ViewModelStore()
        var creations = 0
        val factory = etchedViewModelFactory {
            creations++
            SampleVm(42)
        }
        val provider = ViewModelProvider(store, factory)
        val first = provider[SampleVm::class.java]
        val second = provider[SampleVm::class.java]
        assertSame(first, second)
        assertSame(42, first.value)
        assertSame(1, creations)
        store.clear()
    }

    @Test
    fun rejectsUnexpectedViewModelClass() {
        val factory = etchedViewModelFactory { SampleVm(1) }
        try {
            factory.create(OtherVm::class.java)
            fail("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }
}
