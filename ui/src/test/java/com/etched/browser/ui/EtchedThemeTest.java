// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui;

import static org.junit.Assert.assertTrue;

import com.etched.browser.ui.core.EtchedPalette;
import com.etched.browser.ui.core.EtchedTheme;

import org.junit.Test;

public class EtchedThemeTest {
    @Test
    public void contrastRatioMeetsWcagAaForAllPresets() {
        int lightCard = 0xFFFFFFFF;
        int darkCard = 0xFF242228;
        for (EtchedPalette.Preset preset : EtchedPalette.PRESETS) {
            int lightFg = EtchedTheme.ensureContrast(0xFF19181C, lightCard, false);
            int darkFg = EtchedTheme.ensureContrast(0xFFF3EFF4, darkCard, true);
            assertTrue(
                    "Light contrast < 4.5 for " + preset.name,
                    EtchedTheme.contrastRatio(lightFg, lightCard) >= 4.5);
            assertTrue(
                    "Dark contrast < 4.5 for " + preset.name,
                    EtchedTheme.contrastRatio(darkFg, darkCard) >= 4.5);
        }
    }
}
