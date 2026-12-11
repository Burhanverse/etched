// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.apiext;

import android.graphics.Bitmap;

import java.util.function.Consumer;

public interface TabThumbnailApi {
    void getThumbnail(int tabId, Consumer<Bitmap> callback);
}
