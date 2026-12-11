// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.apiext;

public final class DownloadItem {
    public final String id;
    public final String fileName;
    public final String url;
    public final long bytesTotal;
    public final boolean completed;

    public DownloadItem(
            String id, String fileName, String url, long bytesTotal, boolean completed) {
        this.id = id;
        this.fileName = fileName;
        this.url = url;
        this.bytesTotal = bytesTotal;
        this.completed = completed;
    }
}
