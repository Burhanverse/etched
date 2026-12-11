// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.core;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.widget.FrameLayout;

import androidx.annotation.ColorInt;

/**
 * Translucent glass surface with automatic solid-tint fallback (RULE-05, RULE-07).
 * Uses 66-78% tint alpha + 1dp outlineVariant rim at 25% alpha in Glass mode,
 * and falls back to 92% surfaceContainerHigh in Classic mode or when blur is unsafe.
 */
public class GlassSurface extends FrameLayout {
    public GlassSurface(Context context, EtchedTheme theme, float cornerRadiusDp) {
        super(context);
        apply(theme, cornerRadiusDp);
    }

    public final void apply(EtchedTheme theme, float cornerRadiusDp) {
        setBackground(createGlassDrawable(getContext(), theme, cornerRadiusDp));
        setClipToOutline(true);
        setElevation(dp(getContext(), 4));
    }

    public static GradientDrawable createGlassDrawable(
            Context context, EtchedTheme theme, float cornerRadiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(dp(context, cornerRadiusDp));
        drawable.setColor(resolveGlassTint(theme));
        int strokePx = Math.max(1, Math.round(dp(context, 1)));
        drawable.setStroke(strokePx, theme.outlineVariant);
        return drawable;
    }

    /** Returns 74% translucent tint when Glass is enabled, or 92% solid fallback otherwise. */
    public static @ColorInt int resolveGlassTint(EtchedTheme theme) {
        if (!theme.glassEnabled) {
            return theme.surfaceContainerHigh;
        }
        int base = theme.dark ? 0xFF26242C : 0xFFFFFFFF;
        int alpha = theme.dark ? 0xC4 : 0xBD; // ~77% dark / ~74% light (within 66-78%)
        return Color.argb(alpha, Color.red(base), Color.green(base), Color.blue(base));
    }

    private static float dp(Context context, float value) {
        return value * context.getResources().getDisplayMetrics().density;
    }
}
