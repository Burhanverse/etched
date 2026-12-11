// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.bridge;

import com.aeriumbrowser.android.api.AeriumCore;
import com.aeriumbrowser.android.api.UiProvider;
import com.etched.browser.ui.EtchedUiProvider;

import org.chromium.build.annotations.ServiceImpl;

/**
 * Chromium ServiceLoader registration shim for {@link EtchedUiProvider}.
 * Lives in engine/bridge so ui/ remains free of org.chromium.* imports (RULE-03).
 */
@ServiceImpl(UiProvider.class)
public final class EtchedUiService extends EtchedUiProvider {
    @Override
    public void attach(AeriumCore core) {
        super.attach(core);
        EtchedBridgeExt.bindCore(core, this);
    }
}
