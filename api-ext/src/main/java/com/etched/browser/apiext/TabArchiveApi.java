// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.apiext;

import androidx.annotation.Nullable;

import java.util.List;

public interface TabArchiveApi {
    List<ArchivedTab> list();

    void archive(
            String url,
            String title,
            @Nullable byte[] faviconPng,
            int scrollY,
            @Nullable byte[] thumbnailPng);

    void restore(String archiveId);

    void remove(String archiveId);

    void clearAll();

    int getArchiveAfterHours();

    void setArchiveAfterHours(int hours);
}
