// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.bridge;

import android.app.Activity;
import android.graphics.Color;
import android.view.Window;
import android.view.WindowInsetsController;

import com.aeriumbrowser.android.api.ThemeTokens;
import com.etched.browser.ui.EtchedUiProvider;

/**
 * Applies Etched's {@link ThemeTokens} to the Android system bars.
 */
public final class EtchedThemeBridge {
    private EtchedThemeBridge() {}

    public static void applyWindowTheme(Activity activity) {
        EtchedUiProvider provider = EtchedBridgeExt.provider();
        if (provider == null || activity == null) return;
        ThemeTokens tokens = provider.theme();
        Window window = activity.getWindow();
        if (window == null) return;
        window.setStatusBarColor(tokens.background);
        window.setNavigationBarColor(tokens.background);

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            WindowInsetsController ctrl = window.getInsetsController();
            if (ctrl != null) {
                boolean lightBg = Color.luminance(tokens.background) > 0.5f;
                int mask =
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                ctrl.setSystemBarsAppearance(lightBg ? mask : 0, mask);
            }
        }
    }
}
