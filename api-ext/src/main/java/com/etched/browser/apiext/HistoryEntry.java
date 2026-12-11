// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.apiext;

public final class HistoryEntry {
    public final String url;
    public final String title;
    public final long visitedAtEpochMs;

    public HistoryEntry(String url, String title, long visitedAtEpochMs) {
        this.url = url;
        this.title = title;
        this.visitedAtEpochMs = visitedAtEpochMs;
    }
}
