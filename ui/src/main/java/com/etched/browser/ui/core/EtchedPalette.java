// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.core;

import android.content.Context;
import android.os.Build;

import androidx.annotation.ColorInt;

/**
 * Accent presets inspired by the UI concept sheets plus Material You dynamic
 * color resolution on Android 12+ (API 31+).
 */
public final class EtchedPalette {
    public static final class Preset {
        public final String name;
        public final @ColorInt int accent;
        public final @ColorInt int lightCanvas;
        public final @ColorInt int darkCanvas;

        public Preset(
                String name,
                @ColorInt int accent,
                @ColorInt int lightCanvas,
                @ColorInt int darkCanvas) {
            this.name = name;
            this.accent = accent;
            this.lightCanvas = lightCanvas;
            this.darkCanvas = darkCanvas;
        }
    }

    public static final Preset[] PRESETS = {
        new Preset("Rose", 0xFFB86B7E, 0xFFF3E6EA, 0xFF1D171A),
        new Preset("Ocean", 0xFF4F88B8, 0xFFE9F0F6, 0xFF151B21),
        new Preset("Indigo", 0xFF6B77BA, 0xFFECEEF7, 0xFF171822),
        new Preset("Coral", 0xFFC77185, 0xFFF6EAED, 0xFF20171A),
        new Preset("Crimson", 0xFFBA5151, 0xFFF5E9E9, 0xFF211616),
        new Preset("Terracotta", 0xFFCC6E4B, 0xFFF6ECE8, 0xFF211815),
        new Preset("Amber", 0xFFD99E32, 0xFFF6F1E5, 0xFF201C14),
        new Preset("Emerald", 0xFF3DA678, 0xFFE8F4EE, 0xFF141E19),
        new Preset("Slate", 0xFF83898E, 0xFFEDF0F2, 0xFF17191B),
    };

    private EtchedPalette() {}

    public static Preset preset(int index) {
        if (index < 0 || index >= PRESETS.length) return PRESETS[0];
        return PRESETS[index];
    }

    public static @ColorInt int resolveAccent(Context context, EtchedAppearanceState state) {
        if (state.useMaterialYou() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return context.getColor(android.R.color.system_accent1_600);
        }
        return preset(state.accentIndex()).accent;
    }

    public static @ColorInt int resolveCanvas(
            Context context, EtchedAppearanceState state, boolean dark) {
        if (state.useMaterialYou() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return context.getColor(
                    dark ? android.R.color.system_neutral1_900 : android.R.color.system_accent1_50);
        }
        Preset p = preset(state.accentIndex());
        return dark ? p.darkCanvas : p.lightCanvas;
    }
}
