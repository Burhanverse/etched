// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui;

import android.content.Context;

import androidx.annotation.Nullable;

import com.aeriumbrowser.android.api.AeriumCore;
import com.aeriumbrowser.android.api.Branding;
import com.aeriumbrowser.android.api.Slot;
import com.aeriumbrowser.android.api.SurfaceFactory;
import com.aeriumbrowser.android.api.ThemeTokens;
import com.aeriumbrowser.android.api.ToolbarSpec;
import com.aeriumbrowser.android.api.UiProvider;
import com.etched.browser.apiext.EtchedExt;
import com.etched.browser.apiext.PillSurfaceFactory;
import com.etched.browser.ui.core.EtchedAppearanceState;
import com.etched.browser.ui.core.EtchedPillSurfaceFactory;
import com.etched.browser.ui.core.EtchedTheme;
import com.etched.browser.ui.data.TabArchiveDatabase;
import com.etched.browser.ui.surfaces.ClearDataSurfaceFactory;
import com.etched.browser.ui.surfaces.MenuSurfaceFactory;
import com.etched.browser.ui.surfaces.NewTabHeaderSurfaceFactory;
import com.etched.browser.ui.surfaces.OnboardingSurfaceFactory;
import com.etched.browser.ui.surfaces.SettingsSurfaceFactory;
import com.etched.browser.ui.surfaces.SitePanelSurfaceFactory;
import com.etched.browser.ui.surfaces.TabSwitcherSurfaceFactory;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

/**
 * Pure UI implementation of {@link UiProvider} for Etched.
 * Discovered by Chromium via {@code EtchedUiService} in engine/bridge/.
 */
public class EtchedUiProvider implements UiProvider {
    private final EtchedAppearanceState mAppearance = new EtchedAppearanceState();
    private final Map<Slot, SurfaceFactory> mSurfaces = new EnumMap<>(Slot.class);
    private final PillSurfaceFactory mPillFactory;
    private @Nullable AeriumCore mCore;
    private @Nullable Context mAppContext;

    public EtchedUiProvider() {
        mPillFactory = new EtchedPillSurfaceFactory(mAppearance);
        mSurfaces.put(Slot.SETTINGS, new SettingsSurfaceFactory(mAppearance));
        mSurfaces.put(Slot.ONBOARDING, new OnboardingSurfaceFactory(mAppearance));
        mSurfaces.put(Slot.MENU, new MenuSurfaceFactory(mAppearance));
        mSurfaces.put(Slot.SITE_PANEL, new SitePanelSurfaceFactory(mAppearance));
        mSurfaces.put(Slot.NEW_TAB, new NewTabHeaderSurfaceFactory(mAppearance));
        mSurfaces.put(Slot.TAB_SWITCHER, new TabSwitcherSurfaceFactory(mAppearance));
        mSurfaces.put(Slot.CLEAR_DATA, new ClearDataSurfaceFactory(mAppearance));
    }

    public EtchedAppearanceState appearance() {
        return mAppearance;
    }

    public PillSurfaceFactory pillFactory() {
        return mPillFactory;
    }

    public void attachContext(Context context) {
        mAppContext = context.getApplicationContext();
        if (EtchedExt.tabArchive() == null) {
            EtchedExt.setTabArchive(new TabArchiveDatabase(mAppContext));
        }
    }

    @Override
    public void attach(AeriumCore core) {
        mCore = core;
        mAppearance.bind(core.prefs());
        EtchedExt.setPillFactory(mPillFactory);
    }

    public @Nullable AeriumCore core() {
        return mCore;
    }

    @Override
    public @Nullable SurfaceFactory surface(Slot slot) {
        return mSurfaces.get(slot);
    }

    @Override
    public Branding branding() {
        return new Branding() {
            @Override
            public String appName() {
                return "Etched";
            }

            @Override
            public int logo() {
                return R.drawable.ic_etched_logo;
            }
        };
    }

    @Override
    public ToolbarSpec toolbar() {
        return new ToolbarSpec(
                ToolbarSpec.Position.BOTTOM,
                Arrays.asList(
                        ToolbarSpec.Button.TABS,
                        ToolbarSpec.Button.EXTENSIONS,
                        ToolbarSpec.Button.NEW_TAB,
                        ToolbarSpec.Button.MENU));
    }

    @Override
    public ThemeTokens theme() {
        if (mAppContext != null) {
            return EtchedTheme.resolve(mAppContext, mAppearance).toThemeTokens();
        }
        return new ThemeTokens(0xFFF3E6EA, 0xFFFFFFFF, 0xFF19181C, 0xFFB86B7E, 0xBDFFFFFF, 22f);
    }
}
