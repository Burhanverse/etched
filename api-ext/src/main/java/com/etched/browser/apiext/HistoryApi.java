// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.apiext;

import java.util.List;

public interface HistoryApi {
    List<HistoryEntry> recent(int limit);

    List<HistoryEntry> search(String query);

    void deleteEntry(String url);
}
