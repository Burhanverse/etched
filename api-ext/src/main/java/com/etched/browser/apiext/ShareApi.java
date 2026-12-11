// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.apiext;

public interface ShareApi {
    void sharePage(int tabId, String url, String title);

    void copyUrl(String url);
}
