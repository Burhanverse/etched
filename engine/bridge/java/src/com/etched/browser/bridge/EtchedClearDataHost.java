// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.bridge;

import android.content.Context;
import android.view.View;

import androidx.annotation.Nullable;

import com.aeriumbrowser.android.api.AeriumCore;
import com.aeriumbrowser.android.api.Slot;
import com.aeriumbrowser.android.api.SurfaceFactory;
import com.aeriumbrowser.android.api.SurfaceHost;
import com.etched.browser.ui.EtchedUiProvider;

/**
 * Bridge host for {@link Slot#CLEAR_DATA} inside Chromium's ClearBrowsingDataFragment.
 */
public final class EtchedClearDataHost {
    private EtchedClearDataHost() {}

    public static @Nullable View createView(Context context, Runnable onClose) {
        EtchedBridgeExt.bindContext(context);
        AeriumCore core = EtchedBridgeExt.core();
        EtchedUiProvider provider = EtchedBridgeExt.provider();
        if (core == null || provider == null) return null;

        SurfaceFactory factory = provider.surface(Slot.CLEAR_DATA);
        if (factory == null) return null;

        return factory.create(
                context,
                new SurfaceHost() {
                    @Override
                    public AeriumCore core() {
                        return core;
                    }

                    @Override
                    public int tabId() {
                        return NO_TAB;
                    }

                    @Override
                    public void close() {
                        onClose.run();
                    }

                    @Override
                    public void open(Slot slot) {}

                    @Override
                    public void showDefault() {
                        onClose.run();
                    }
                });
    }
}
