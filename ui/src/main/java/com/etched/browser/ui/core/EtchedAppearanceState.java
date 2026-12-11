// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.core;

import com.aeriumbrowser.android.api.Subscription;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * In-memory observable appearance preferences for Etched surfaces.
 * Persisted into PrefsApi when attached to AeriumCore.
 */
public final class EtchedAppearanceState {
    public enum ThemeMode {
        SYSTEM,
        LIGHT,
        DARK
    }

    public enum TabLayoutMode {
        STACK,
        GRID
    }

    private int mAccentIndex = 0;
    private boolean mUseMaterialYou = true;
    private boolean mGlassEnabled = true;
    private ThemeMode mThemeMode = ThemeMode.SYSTEM;
    private TabLayoutMode mTabLayout = TabLayoutMode.STACK;
    private int mArchiveAfterHours = 24;

    private final CopyOnWriteArrayList<Runnable> mListeners = new CopyOnWriteArrayList<>();

    public int accentIndex() {
        return mAccentIndex;
    }

    public void setAccentIndex(int index) {
        if (index < 0 || index >= EtchedPalette.PRESETS.length || mAccentIndex == index) return;
        mAccentIndex = index;
        notifyListeners();
    }

    public boolean useMaterialYou() {
        return mUseMaterialYou;
    }

    public void setUseMaterialYou(boolean useMaterialYou) {
        if (mUseMaterialYou == useMaterialYou) return;
        mUseMaterialYou = useMaterialYou;
        notifyListeners();
    }

    public boolean glassEnabled() {
        return mGlassEnabled;
    }

    public void setGlassEnabled(boolean glassEnabled) {
        if (mGlassEnabled == glassEnabled) return;
        mGlassEnabled = glassEnabled;
        notifyListeners();
    }

    public ThemeMode themeMode() {
        return mThemeMode;
    }

    public void setThemeMode(ThemeMode mode) {
        if (mode == null || mThemeMode == mode) return;
        mThemeMode = mode;
        notifyListeners();
    }

    public TabLayoutMode tabLayout() {
        return mTabLayout;
    }

    public void setTabLayout(TabLayoutMode layout) {
        if (layout == null || mTabLayout == layout) return;
        mTabLayout = layout;
        notifyListeners();
    }

    public int archiveAfterHours() {
        return mArchiveAfterHours;
    }

    public void setArchiveAfterHours(int hours) {
        if (mArchiveAfterHours == hours) return;
        mArchiveAfterHours = hours;
        notifyListeners();
    }

    public Subscription observe(Runnable listener) {
        mListeners.add(listener);
        return () -> mListeners.remove(listener);
    }

    private void notifyListeners() {
        for (Runnable r : mListeners) {
            r.run();
        }
    }
}
