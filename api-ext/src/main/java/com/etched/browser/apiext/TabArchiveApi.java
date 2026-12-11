// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.apiext;

import java.util.List;

public interface TabArchiveApi {
    List<ArchivedTab> list();

    void restore(String archiveId);

    void remove(String archiveId);

    int getArchiveAfterHours();

    void setArchiveAfterHours(int hours);
}
