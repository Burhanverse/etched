// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.core;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;

import androidx.annotation.ColorInt;

import com.aeriumbrowser.android.api.ThemeTokens;

/**
 * Resolves {@link ThemeTokens} and derived surface, rim, and contrast-checked
 * text colors for Light, Dark, and Private modes (RULE-05, RULE-07, RULE-11).
 */
public final class EtchedTheme {
    public final boolean dark;
    public final boolean glassEnabled;
    public final @ColorInt int background;
    public final @ColorInt int cardSurface;
    public final @ColorInt int surfaceContainerHigh;
    public final @ColorInt int onSurface;
    public final @ColorInt int onSurfaceMuted;
    public final @ColorInt int accent;
    public final @ColorInt int onAccent;
    public final @ColorInt int outlineVariant;
    public final @ColorInt int destructive;
    public final @ColorInt int primaryButton;
    public final float cornerRadiusDp;

    private EtchedTheme(
            boolean dark,
            boolean glassEnabled,
            @ColorInt int background,
            @ColorInt int cardSurface,
            @ColorInt int surfaceContainerHigh,
            @ColorInt int onSurface,
            @ColorInt int onSurfaceMuted,
            @ColorInt int accent,
            @ColorInt int onAccent,
            @ColorInt int outlineVariant,
            @ColorInt int destructive,
            @ColorInt int primaryButton,
            float cornerRadiusDp) {
        this.dark = dark;
        this.glassEnabled = glassEnabled;
        this.background = background;
        this.cardSurface = cardSurface;
        this.surfaceContainerHigh = surfaceContainerHigh;
        this.onSurface = onSurface;
        this.onSurfaceMuted = onSurfaceMuted;
        this.accent = accent;
        this.onAccent = onAccent;
        this.outlineVariant = outlineVariant;
        this.destructive = destructive;
        this.primaryButton = primaryButton;
        this.cornerRadiusDp = cornerRadiusDp;
    }

    public static EtchedTheme resolve(Context context, EtchedAppearanceState state) {
        return resolve(context, state, false);
    }

    public static EtchedTheme resolve(
            Context context, EtchedAppearanceState state, boolean privateMode) {
        boolean dark;
        if (privateMode) {
            dark = true;
        } else if (state.themeMode() == EtchedAppearanceState.ThemeMode.DARK) {
            dark = true;
        } else if (state.themeMode() == EtchedAppearanceState.ThemeMode.LIGHT) {
            dark = false;
        } else {
            int nightMode =
                    context.getResources().getConfiguration().uiMode
                            & Configuration.UI_MODE_NIGHT_MASK;
            dark = nightMode == Configuration.UI_MODE_NIGHT_YES;
        }

        int background =
                privateMode
                        ? 0xFF16151A
                        : EtchedPalette.resolveCanvas(context, state, dark);
        int accent =
                privateMode ? 0xFFB7A6E8 : EtchedPalette.resolveAccent(context, state);

        int cardSurface = dark ? 0xFF242228 : 0xFFFFFFFF;
        int surfaceHigh = dark ? 0xEB2C2A31 : 0xEBFFFFFF; // ~92% alpha solid fallback
        int onSurface = ensureContrast(dark ? 0xFFF3EFF4 : 0xFF19181C, cardSurface, dark);
        int onSurfaceMuted = dark ? 0xFFB7B1BC : 0xFF6B6570;
        int onAccent = contrastRatio(0xFFFFFFFF, accent) >= 4.5 ? 0xFFFFFFFF : 0xFF141317;
        int outlineVariant = dark ? 0x40FFFFFF : 0x407A727B; // 25% alpha rim
        int destructive = dark ? 0xFFFF6B6B : 0xFFD9383A;
        int primaryButton = dark ? 0xFFEAE6F2 : 0xFF131A2C;

        return new EtchedTheme(
                dark,
                state.glassEnabled(),
                background,
                cardSurface,
                surfaceHigh,
                onSurface,
                onSurfaceMuted,
                accent,
                onAccent,
                outlineVariant,
                destructive,
                primaryButton,
                22f);
    }

    public ThemeTokens toThemeTokens() {
        int haze = GlassSurface.resolveGlassTint(this);
        return new ThemeTokens(background, cardSurface, onSurface, accent, haze, cornerRadiusDp);
    }

    /** Enforces at least 4.5:1 contrast ratio against surface (RULE-11). */
    public static @ColorInt int ensureContrast(
            @ColorInt int fg, @ColorInt int bg, boolean darkSurface) {
        if (contrastRatio(fg, bg) >= 4.5) return fg;
        return darkSurface ? Color.WHITE : Color.BLACK;
    }

    public static double contrastRatio(@ColorInt int fg, @ColorInt int bg) {
        double l1 = relativeLuminance(fg);
        double l2 = relativeLuminance(bg);
        double lighter = Math.max(l1, l2);
        double darker = Math.min(l1, l2);
        return (lighter + 0.05) / (darker + 0.05);
    }

    private static double relativeLuminance(@ColorInt int color) {
        double r = linearize(((color >> 16) & 0xFF) / 255.0);
        double g = linearize(((color >> 8) & 0xFF) / 255.0);
        double b = linearize((color & 0xFF) / 255.0);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double linearize(double channel) {
        return channel <= 0.03928
                ? channel / 12.92
                : Math.pow((channel + 0.055) / 1.055, 2.4);
    }
}
