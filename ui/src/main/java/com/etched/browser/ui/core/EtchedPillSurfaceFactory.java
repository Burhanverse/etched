// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.core;

import android.content.Context;
import android.view.View;

import com.etched.browser.apiext.PillHost;
import com.etched.browser.apiext.PillSurfaceFactory;

/**
 * Exposes {@link FloatingPillBar} across the api-ext boundary for Chromium's pill overlay host.
 */
public final class EtchedPillSurfaceFactory implements PillSurfaceFactory {
    private final EtchedAppearanceState mAppearance;

    public EtchedPillSurfaceFactory(EtchedAppearanceState appearance) {
        mAppearance = appearance;
    }

    @Override
    public View create(Context context, PillHost host) {
        EtchedTheme theme = EtchedTheme.resolve(context, mAppearance);
        return new FloatingPillBar(
                context,
                theme,
                new FloatingPillBar.Listener() {
                    @Override
                    public void onOpenTabSwitcher() {
                        host.onOpenTabSwitcher();
                    }

                    @Override
                    public void onOpenUrlBar() {
                        host.onOpenUrlBar();
                    }

                    @Override
                    public void onOpenMenu() {
                        host.onOpenMenu();
                    }

                    @Override
                    public void onNewTab() {
                        host.onNewTab();
                    }

                    @Override
                    public void onSwipeTab(int delta) {
                        host.onSwipeTab(delta);
                    }
                });
    }
}
