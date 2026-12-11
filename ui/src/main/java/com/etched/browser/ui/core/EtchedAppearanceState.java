// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.core;

import androidx.annotation.Nullable;

import com.aeriumbrowser.android.api.PrefsApi;
import com.aeriumbrowser.android.api.Subscription;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Observable appearance and browser-UI preferences for Etched surfaces.
 * Persisted into {@link PrefsApi} when bound to {@code AeriumCore}.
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

    private static final String KEY_ACCENT = "etched.accent_index";
    private static final String KEY_MATERIAL_YOU = "etched.material_you";
    private static final String KEY_GLASS = "etched.glass";
    private static final String KEY_THEME_MODE = "etched.theme_mode";
    private static final String KEY_TAB_LAYOUT = "etched.tab_layout";
    private static final String KEY_ARCHIVE_HOURS = "etched.archive_hours";
    private static final String KEY_SEARCH_ENGINE = "etched.search_engine";
    private static final String KEY_AUTO_KEYBOARD = "etched.auto_keyboard";
    private static final String KEY_COLLAPSE_BAR = "etched.collapse_bar";
    private static final String KEY_SWIPE_NAV = "etched.swipe_nav";
    private static final String KEY_APP_LINKS = "etched.app_links";

    private int mAccentIndex = 0;
    private boolean mUseMaterialYou = true;
    private boolean mGlassEnabled = true;
    private ThemeMode mThemeMode = ThemeMode.SYSTEM;
    private TabLayoutMode mTabLayout = TabLayoutMode.STACK;
    private int mArchiveAfterHours = 24;
    private String mSearchEngine = "DuckDuckGo";
    private boolean mAutoOpenKeyboard = true;
    private boolean mCollapseBottomBar = true;
    private boolean mSwipeToNavigate = true;
    private String mOpenAppLinksIn = "Etched";

    private @Nullable PrefsApi mPrefs;
    private final CopyOnWriteArrayList<Runnable> mListeners = new CopyOnWriteArrayList<>();

    public void bind(@Nullable PrefsApi prefs) {
        mPrefs = prefs;
        if (prefs == null) return;

        int savedAccent = prefs.getInteger(KEY_ACCENT);
        if (savedAccent >= 0 && savedAccent < EtchedPalette.PRESETS.length) {
            mAccentIndex = savedAccent;
        }
        String modeStr = prefs.getString(KEY_THEME_MODE);
        if (!modeStr.isEmpty()) {
            try {
                mThemeMode = ThemeMode.valueOf(modeStr);
            } catch (IllegalArgumentException ignored) {
            }
        }
        String layoutStr = prefs.getString(KEY_TAB_LAYOUT);
        if (!layoutStr.isEmpty()) {
            try {
                mTabLayout = TabLayoutMode.valueOf(layoutStr);
            } catch (IllegalArgumentException ignored) {
            }
        }
        String engine = prefs.getString(KEY_SEARCH_ENGINE);
        if (!engine.isEmpty()) mSearchEngine = engine;
        String appLinks = prefs.getString(KEY_APP_LINKS);
        if (!appLinks.isEmpty()) mOpenAppLinksIn = appLinks;

        int hours = prefs.getInteger(KEY_ARCHIVE_HOURS);
        if (hours > 0) mArchiveAfterHours = hours;

        // Boolean prefs default to false in PrefsApi if unset, so use string marker when stored
        String glassMarker = prefs.getString(KEY_GLASS);
        if (!glassMarker.isEmpty()) mGlassEnabled = "1".equals(glassMarker);
        String myMarker = prefs.getString(KEY_MATERIAL_YOU);
        if (!myMarker.isEmpty()) mUseMaterialYou = "1".equals(myMarker);
        String kbMarker = prefs.getString(KEY_AUTO_KEYBOARD);
        if (!kbMarker.isEmpty()) mAutoOpenKeyboard = "1".equals(kbMarker);
        String colMarker = prefs.getString(KEY_COLLAPSE_BAR);
        if (!colMarker.isEmpty()) mCollapseBottomBar = "1".equals(colMarker);
        String swMarker = prefs.getString(KEY_SWIPE_NAV);
        if (!swMarker.isEmpty()) mSwipeToNavigate = "1".equals(swMarker);

        notifyListeners();
    }

    public int accentIndex() {
        return mAccentIndex;
    }

    public void setAccentIndex(int index) {
        if (index < 0 || index >= EtchedPalette.PRESETS.length || mAccentIndex == index) return;
        mAccentIndex = index;
        if (mPrefs != null) mPrefs.setInteger(KEY_ACCENT, index);
        notifyListeners();
    }

    public boolean useMaterialYou() {
        return mUseMaterialYou;
    }

    public void setUseMaterialYou(boolean useMaterialYou) {
        if (mUseMaterialYou == useMaterialYou) return;
        mUseMaterialYou = useMaterialYou;
        if (mPrefs != null) mPrefs.setString(KEY_MATERIAL_YOU, useMaterialYou ? "1" : "0");
        notifyListeners();
    }

    public boolean glassEnabled() {
        return mGlassEnabled;
    }

    public void setGlassEnabled(boolean glassEnabled) {
        if (mGlassEnabled == glassEnabled) return;
        mGlassEnabled = glassEnabled;
        if (mPrefs != null) mPrefs.setString(KEY_GLASS, glassEnabled ? "1" : "0");
        notifyListeners();
    }

    public ThemeMode themeMode() {
        return mThemeMode;
    }

    public void setThemeMode(ThemeMode mode) {
        if (mode == null || mThemeMode == mode) return;
        mThemeMode = mode;
        if (mPrefs != null) mPrefs.setString(KEY_THEME_MODE, mode.name());
        notifyListeners();
    }

    public TabLayoutMode tabLayout() {
        return mTabLayout;
    }

    public void setTabLayout(TabLayoutMode layout) {
        if (layout == null || mTabLayout == layout) return;
        mTabLayout = layout;
        if (mPrefs != null) mPrefs.setString(KEY_TAB_LAYOUT, layout.name());
        notifyListeners();
    }

    public int archiveAfterHours() {
        return mArchiveAfterHours;
    }

    public void setArchiveAfterHours(int hours) {
        if (mArchiveAfterHours == hours) return;
        mArchiveAfterHours = hours;
        if (mPrefs != null) mPrefs.setInteger(KEY_ARCHIVE_HOURS, hours);
        notifyListeners();
    }

    public String searchEngine() {
        return mSearchEngine;
    }

    public void setSearchEngine(String engine) {
        if (engine == null || engine.isEmpty() || mSearchEngine.equals(engine)) return;
        mSearchEngine = engine;
        if (mPrefs != null) mPrefs.setString(KEY_SEARCH_ENGINE, engine);
        notifyListeners();
    }

    public boolean autoOpenKeyboard() {
        return mAutoOpenKeyboard;
    }

    public void setAutoOpenKeyboard(boolean enabled) {
        if (mAutoOpenKeyboard == enabled) return;
        mAutoOpenKeyboard = enabled;
        if (mPrefs != null) mPrefs.setString(KEY_AUTO_KEYBOARD, enabled ? "1" : "0");
        notifyListeners();
    }

    public boolean collapseBottomBar() {
        return mCollapseBottomBar;
    }

    public void setCollapseBottomBar(boolean enabled) {
        if (mCollapseBottomBar == enabled) return;
        mCollapseBottomBar = enabled;
        if (mPrefs != null) mPrefs.setString(KEY_COLLAPSE_BAR, enabled ? "1" : "0");
        notifyListeners();
    }

    public boolean swipeToNavigate() {
        return mSwipeToNavigate;
    }

    public void setSwipeToNavigate(boolean enabled) {
        if (mSwipeToNavigate == enabled) return;
        mSwipeToNavigate = enabled;
        if (mPrefs != null) mPrefs.setString(KEY_SWIPE_NAV, enabled ? "1" : "0");
        notifyListeners();
    }

    public String openAppLinksIn() {
        return mOpenAppLinksIn;
    }

    public void setOpenAppLinksIn(String target) {
        if (target == null || mOpenAppLinksIn.equals(target)) return;
        mOpenAppLinksIn = target;
        if (mPrefs != null) mPrefs.setString(KEY_APP_LINKS, target);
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
