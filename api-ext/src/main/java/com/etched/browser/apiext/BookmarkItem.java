// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.apiext;

public final class BookmarkItem {
    public final String url;
    public final String title;
    public final long createdAtEpochMs;

    public BookmarkItem(String url, String title, long createdAtEpochMs) {
        this.url = url;
        this.title = title;
        this.createdAtEpochMs = createdAtEpochMs;
    }
}
