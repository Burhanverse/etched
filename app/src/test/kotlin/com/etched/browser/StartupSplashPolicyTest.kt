// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.app.UiModeManager
import android.content.res.Resources
import com.etched.browser.browser.ThemeMode
import com.etched.browser.engineapi.SplashDurationVariant
import org.junit.Assert.assertEquals
import org.junit.Test

class StartupSplashPolicyTest {

    @Test
    fun `maps all theme modes and adaptive duration variants`() {
        assertEquals(R.style.Theme_Etched_Fast, StartupSplashPolicy.splashThemeResFor(ThemeMode.SYSTEM, SplashDurationVariant.FAST))
        assertEquals(R.style.Theme_Etched, StartupSplashPolicy.splashThemeResFor(ThemeMode.SYSTEM, SplashDurationVariant.MEDIUM))
        assertEquals(R.style.Theme_Etched_Slow, StartupSplashPolicy.splashThemeResFor(ThemeMode.SYSTEM, SplashDurationVariant.SLOW))

        assertEquals(R.style.Theme_Etched_Light_Fast, StartupSplashPolicy.splashThemeResFor(ThemeMode.LIGHT, SplashDurationVariant.FAST))
        assertEquals(R.style.Theme_Etched_Light, StartupSplashPolicy.splashThemeResFor(ThemeMode.LIGHT, SplashDurationVariant.MEDIUM))
        assertEquals(R.style.Theme_Etched_Light_Slow, StartupSplashPolicy.splashThemeResFor(ThemeMode.LIGHT, SplashDurationVariant.SLOW))

        assertEquals(R.style.Theme_Etched_Dark_Fast, StartupSplashPolicy.splashThemeResFor(ThemeMode.DARK, SplashDurationVariant.FAST))
        assertEquals(R.style.Theme_Etched_Dark, StartupSplashPolicy.splashThemeResFor(ThemeMode.DARK, SplashDurationVariant.MEDIUM))
        assertEquals(R.style.Theme_Etched_Dark_Slow, StartupSplashPolicy.splashThemeResFor(ThemeMode.DARK, SplashDurationVariant.SLOW))

        assertEquals(R.style.Theme_Etched_Amoled_Fast, StartupSplashPolicy.splashThemeResFor(ThemeMode.BLACK, SplashDurationVariant.FAST))
        assertEquals(R.style.Theme_Etched_Amoled, StartupSplashPolicy.splashThemeResFor(ThemeMode.BLACK, SplashDurationVariant.MEDIUM))
        assertEquals(R.style.Theme_Etched_Amoled_Slow, StartupSplashPolicy.splashThemeResFor(ThemeMode.BLACK, SplashDurationVariant.SLOW))

        assertEquals(R.style.Theme_Etched_Fast, StartupSplashPolicy.persistedSplashThemeResFor(ThemeMode.SYSTEM, SplashDurationVariant.FAST))
        assertEquals(Resources.ID_NULL, StartupSplashPolicy.persistedSplashThemeResFor(ThemeMode.SYSTEM, SplashDurationVariant.MEDIUM))
        assertEquals(R.style.Theme_Etched_Slow, StartupSplashPolicy.persistedSplashThemeResFor(ThemeMode.SYSTEM, SplashDurationVariant.SLOW))
        assertEquals(R.style.Theme_Etched_Light_Slow, StartupSplashPolicy.persistedSplashThemeResFor(ThemeMode.LIGHT, SplashDurationVariant.SLOW))
        assertEquals(R.style.Theme_Etched_Dark_Fast, StartupSplashPolicy.persistedSplashThemeResFor(ThemeMode.DARK, SplashDurationVariant.FAST))
        assertEquals(R.style.Theme_Etched_Amoled_Slow, StartupSplashPolicy.persistedSplashThemeResFor(ThemeMode.BLACK, SplashDurationVariant.SLOW))

        assertEquals(UiModeManager.MODE_NIGHT_AUTO, StartupSplashPolicy.appNightModeFor(ThemeMode.SYSTEM))
        assertEquals(UiModeManager.MODE_NIGHT_NO, StartupSplashPolicy.appNightModeFor(ThemeMode.LIGHT))
        assertEquals(UiModeManager.MODE_NIGHT_YES, StartupSplashPolicy.appNightModeFor(ThemeMode.DARK))
        assertEquals(UiModeManager.MODE_NIGHT_YES, StartupSplashPolicy.appNightModeFor(ThemeMode.BLACK))
    }

    @Test
    fun `uses static splash theme resources when animations are off regardless of variant`() {
        assertEquals(
            R.style.Theme_Etched_Light_Static,
            StartupSplashPolicy.splashThemeResFor(ThemeMode.SYSTEM, SplashDurationVariant.SLOW, reduceMotion = true, systemDark = false),
        )
        assertEquals(
            R.style.Theme_Etched_Dark_Static,
            StartupSplashPolicy.splashThemeResFor(ThemeMode.SYSTEM, SplashDurationVariant.FAST, reduceMotion = true, systemDark = true),
        )
        assertEquals(
            R.style.Theme_Etched_Amoled_Static,
            StartupSplashPolicy.splashThemeResFor(ThemeMode.BLACK, SplashDurationVariant.SLOW, reduceMotion = true, systemDark = true),
        )
        assertEquals(
            R.style.Theme_Etched_Dark_Static,
            StartupSplashPolicy.persistedSplashThemeResFor(ThemeMode.DARK, SplashDurationVariant.FAST, reduceMotion = true),
        )
    }
}
