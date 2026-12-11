// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import com.aeriumbrowser.android.api.PrefsApi;
import com.aeriumbrowser.android.api.Subscription;
import com.etched.browser.ui.core.EtchedAppearanceState;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

public class EtchedPrefsTest {
    private static final class MapPrefs implements PrefsApi {
        private final Map<String, Object> mMap = new HashMap<>();

        @Override
        public boolean getBoolean(String name) {
            Object v = mMap.get(name);
            return v instanceof Boolean && (Boolean) v;
        }

        @Override
        public void setBoolean(String name, boolean value) {
            mMap.put(name, value);
        }

        @Override
        public int getInteger(String name) {
            Object v = mMap.get(name);
            return v instanceof Integer ? (Integer) v : 0;
        }

        @Override
        public void setInteger(String name, int value) {
            mMap.put(name, value);
        }

        @Override
        public String getString(String name) {
            Object v = mMap.get(name);
            return v instanceof String ? (String) v : "";
        }

        @Override
        public void setString(String name, String value) {
            mMap.put(name, value);
        }

        @Override
        public Subscription observe(String name, Runnable onChange) {
            return () -> {};
        }
    }

    @Test
    public void appearanceStatePersistsAndRestoresViaPrefsApi() {
        MapPrefs prefs = new MapPrefs();
        EtchedAppearanceState first = new EtchedAppearanceState();
        first.bind(prefs);
        first.setAccentIndex(4);
        first.setUseMaterialYou(false);
        first.setGlassEnabled(false);
        first.setThemeMode(EtchedAppearanceState.ThemeMode.DARK);
        first.setTabLayout(EtchedAppearanceState.TabLayoutMode.GRID);
        first.setArchiveAfterHours(72);
        first.setSearchEngine("Startpage");

        EtchedAppearanceState restored = new EtchedAppearanceState();
        restored.bind(prefs);
        assertEquals(4, restored.accentIndex());
        assertFalse(restored.useMaterialYou());
        assertFalse(restored.glassEnabled());
        assertEquals(EtchedAppearanceState.ThemeMode.DARK, restored.themeMode());
        assertEquals(EtchedAppearanceState.TabLayoutMode.GRID, restored.tabLayout());
        assertEquals(72, restored.archiveAfterHours());
        assertEquals("Startpage", restored.searchEngine());
    }
}
