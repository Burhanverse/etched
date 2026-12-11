// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.apiext;

import java.util.List;

public interface BookmarksApi {
    List<BookmarkItem> list();

    void add(String url, String title);

    void remove(String url);

    boolean isBookmarked(String url);
}
