// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.apiext;

import android.content.Context;
import android.view.View;

public interface PillSurfaceFactory {
    View create(Context context, PillHost host);
}
