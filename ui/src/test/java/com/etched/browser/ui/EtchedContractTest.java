// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import com.aeriumbrowser.android.api.Slot;
import com.aeriumbrowser.android.api.ToolbarSpec;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Stream;

public class EtchedContractTest {
    @Test
    public void providesAllSevenSlotSurfacesAndPillFactory() {
        EtchedUiProvider provider = new EtchedUiProvider();
        for (Slot slot : Slot.values()) {
            assertNotNull("Missing SurfaceFactory for " + slot, provider.surface(slot));
        }
        assertNotNull("Missing PillSurfaceFactory", provider.pillFactory());
    }

    @Test
    public void brandingUsesEtchedNameNeverAerium() {
        EtchedUiProvider provider = new EtchedUiProvider();
        String name = provider.branding().appName();
        assertEquals("Etched", name);
        assertFalse(name.toLowerCase().contains("aerium"));
        assertEquals(ToolbarSpec.Position.BOTTOM, provider.toolbar().position);
    }

    @Test
    public void uiBoundaryHasNoChromiumImports() throws IOException {
        Path uiSrc = Paths.get("src/main/java");
        if (!Files.exists(uiSrc)) {
            uiSrc = Paths.get("ui/src/main/java");
        }
        try (Stream<Path> walk = Files.walk(uiSrc)) {
            for (Path file : walk.filter(p -> p.toString().endsWith(".java")).toList()) {
                String content = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                assertFalse(
                        "RULE-03 violation in " + file,
                        content.contains("import org.chromium."));
            }
        }
    }

    @Test
    public void surfacesNeverExposeAerogelInUiStrings() throws IOException {
        Path surfacesDir = Paths.get("src/main/java/com/etched/browser/ui/surfaces");
        if (!Files.exists(surfacesDir)) {
            surfacesDir = Paths.get("ui/src/main/java/com/etched/browser/ui/surfaces");
        }
        try (Stream<Path> walk = Files.walk(surfacesDir)) {
            for (Path file : walk.filter(p -> p.toString().endsWith(".java")).toList()) {
                String content = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                assertFalse(
                        "RULE-08 violation (Aerogel string literal) in " + file,
                        content.contains("\"Aerogel\"") || content.contains("\"aerogel\""));
            }
        }
    }
}
