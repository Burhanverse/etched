// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.apiext;

import java.util.List;

public interface DownloadsApi {
    List<DownloadItem> list();

    void open(String id);

    void remove(String id);
}
