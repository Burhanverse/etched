// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.apiext;

public interface PillHost {
    void onOpenTabSwitcher();

    void onOpenUrlBar();

    void onOpenMenu();

    void onNewTab();

    void onSwipeTab(int delta);
}
