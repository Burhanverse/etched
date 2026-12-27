// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser

import android.app.UiModeManager
import android.content.res.Resources
import com.etched.browser.browser.ThemeMode
import com.etched.browser.engineapi.SplashDurationVariant

/**
 * Maps Etched's [ThemeMode] and [SplashDurationVariant] to platform splash theme
 * resources and Android 12+ persistent splash/night-mode overrides.
 */
internal object StartupSplashPolicy {

    fun splashThemeResFor(
        mode: ThemeMode,
        variant: SplashDurationVariant = SplashDurationVariant.MEDIUM,
        reduceMotion: Boolean = false,
        systemDark: Boolean = false,
    ): Int = if (reduceMotion) {
        when (mode) {
            ThemeMode.SYSTEM -> if (systemDark) R.style.Theme_Etched_Dark_Static else R.style.Theme_Etched_Light_Static
            ThemeMode.LIGHT -> R.style.Theme_Etched_Light_Static
            ThemeMode.DARK -> R.style.Theme_Etched_Dark_Static
            ThemeMode.BLACK -> R.style.Theme_Etched_Amoled_Static
        }
    } else {
        when (mode) {
            ThemeMode.SYSTEM -> when (variant) {
                SplashDurationVariant.FAST -> R.style.Theme_Etched_Fast
                SplashDurationVariant.MEDIUM -> R.style.Theme_Etched
                SplashDurationVariant.SLOW -> R.style.Theme_Etched_Slow
            }
            ThemeMode.LIGHT -> when (variant) {
                SplashDurationVariant.FAST -> R.style.Theme_Etched_Light_Fast
                SplashDurationVariant.MEDIUM -> R.style.Theme_Etched_Light
                SplashDurationVariant.SLOW -> R.style.Theme_Etched_Light_Slow
            }
            ThemeMode.DARK -> when (variant) {
                SplashDurationVariant.FAST -> R.style.Theme_Etched_Dark_Fast
                SplashDurationVariant.MEDIUM -> R.style.Theme_Etched_Dark
                SplashDurationVariant.SLOW -> R.style.Theme_Etched_Dark_Slow
            }
            ThemeMode.BLACK -> when (variant) {
                SplashDurationVariant.FAST -> R.style.Theme_Etched_Amoled_Fast
                SplashDurationVariant.MEDIUM -> R.style.Theme_Etched_Amoled
                SplashDurationVariant.SLOW -> R.style.Theme_Etched_Amoled_Slow
            }
        }
    }

    fun persistedSplashThemeResFor(
        mode: ThemeMode,
        variant: SplashDurationVariant = SplashDurationVariant.MEDIUM,
        reduceMotion: Boolean = false,
        systemDark: Boolean = false,
    ): Int = if (reduceMotion) {
        when (mode) {
            ThemeMode.SYSTEM -> if (systemDark) R.style.Theme_Etched_Dark_Static else R.style.Theme_Etched_Light_Static
            ThemeMode.LIGHT -> R.style.Theme_Etched_Light_Static
            ThemeMode.DARK -> R.style.Theme_Etched_Dark_Static
            ThemeMode.BLACK -> R.style.Theme_Etched_Amoled_Static
        }
    } else {
        when (mode) {
            ThemeMode.SYSTEM -> when (variant) {
                SplashDurationVariant.FAST -> R.style.Theme_Etched_Fast
                SplashDurationVariant.MEDIUM -> Resources.ID_NULL
                SplashDurationVariant.SLOW -> R.style.Theme_Etched_Slow
            }
            ThemeMode.LIGHT -> when (variant) {
                SplashDurationVariant.FAST -> R.style.Theme_Etched_Light_Fast
                SplashDurationVariant.MEDIUM -> R.style.Theme_Etched_Light
                SplashDurationVariant.SLOW -> R.style.Theme_Etched_Light_Slow
            }
            ThemeMode.DARK -> when (variant) {
                SplashDurationVariant.FAST -> R.style.Theme_Etched_Dark_Fast
                SplashDurationVariant.MEDIUM -> R.style.Theme_Etched_Dark
                SplashDurationVariant.SLOW -> R.style.Theme_Etched_Dark_Slow
            }
            ThemeMode.BLACK -> when (variant) {
                SplashDurationVariant.FAST -> R.style.Theme_Etched_Amoled_Fast
                SplashDurationVariant.MEDIUM -> R.style.Theme_Etched_Amoled
                SplashDurationVariant.SLOW -> R.style.Theme_Etched_Amoled_Slow
            }
        }
    }

    fun appNightModeFor(mode: ThemeMode): Int = when (mode) {
        ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
        ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
        ThemeMode.DARK,
        ThemeMode.BLACK,
        -> UiModeManager.MODE_NIGHT_YES
    }
}
