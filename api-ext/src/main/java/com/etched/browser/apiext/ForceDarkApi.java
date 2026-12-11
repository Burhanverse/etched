// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.apiext;

public interface ForceDarkApi {
    boolean isNightShadeEnabled(int tabId);

    void setNightShadeEnabled(int tabId, boolean enabled);
}
