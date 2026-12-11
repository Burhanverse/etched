// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.apiext;

import androidx.annotation.Nullable;

public final class ArchivedTab {
    public final String id;
    public final String url;
    public final String title;
    public final @Nullable byte[] faviconPng;
    public final int scrollY;
    public final @Nullable byte[] thumbnailPng;
    public final long archivedAtEpochMs;

    public ArchivedTab(String id, String url, String title, long archivedAtEpochMs) {
        this(id, url, title, null, 0, null, archivedAtEpochMs);
    }

    public ArchivedTab(
            String id,
            String url,
            String title,
            @Nullable byte[] faviconPng,
            int scrollY,
            @Nullable byte[] thumbnailPng,
            long archivedAtEpochMs) {
        this.id = id;
        this.url = url;
        this.title = title;
        this.faviconPng = faviconPng;
        this.scrollY = scrollY;
        this.thumbnailPng = thumbnailPng;
        this.archivedAtEpochMs = archivedAtEpochMs;
    }
}
