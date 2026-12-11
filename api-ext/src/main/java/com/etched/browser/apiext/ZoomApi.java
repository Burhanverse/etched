// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.apiext;

public interface ZoomApi {
    int getZoomPercent(int tabId);

    void setZoomPercent(int tabId, int percent);
}
