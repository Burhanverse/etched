// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.apiext;

public final class ArchivedTab {
    public final String id;
    public final String url;
    public final String title;
    public final long archivedAtEpochMs;

    public ArchivedTab(String id, String url, String title, long archivedAtEpochMs) {
        this.id = id;
        this.url = url;
        this.title = title;
        this.archivedAtEpochMs = archivedAtEpochMs;
    }
}
