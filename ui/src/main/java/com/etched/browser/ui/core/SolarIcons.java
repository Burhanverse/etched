// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.core;

import android.content.Context;
import android.graphics.drawable.Drawable;

import androidx.annotation.DrawableRes;

import com.etched.browser.ui.R;

/**
 * Typed registry of Solar icon assets (RULE-06).
 */
public enum SolarIcons {
    TABS(R.drawable.ic_solar_tabs),
    ADD(R.drawable.ic_solar_add),
    SETTINGS(R.drawable.ic_solar_settings),
    ARCHIVE(R.drawable.ic_solar_archive),
    SHIELD(R.drawable.ic_solar_shield),
    SEARCH(R.drawable.ic_solar_search),
    MENU(R.drawable.ic_solar_menu),
    BACK(R.drawable.ic_solar_back),
    FORWARD(R.drawable.ic_solar_forward),
    RELOAD(R.drawable.ic_solar_reload),
    SHARE(R.drawable.ic_solar_share),
    COPY(R.drawable.ic_solar_copy),
    BOOKMARK(R.drawable.ic_solar_bookmark),
    HISTORY(R.drawable.ic_solar_history),
    DOWNLOAD(R.drawable.ic_solar_download),
    EXTENSIONS(R.drawable.ic_solar_extensions),
    MOON(R.drawable.ic_solar_moon),
    DESKTOP(R.drawable.ic_solar_desktop),
    PRIVATE_EYE(R.drawable.ic_solar_private_eye),
    CLOSE(R.drawable.ic_solar_close),
    CHEVRON_RIGHT(R.drawable.ic_solar_chevron_right),
    CHECK(R.drawable.ic_solar_check),
    FIND(R.drawable.ic_solar_find),
    GLOBE(R.drawable.ic_solar_globe),
    TRASH(R.drawable.ic_solar_trash),
    LOCK(R.drawable.ic_solar_lock),
    INFO(R.drawable.ic_solar_info);

    private final @DrawableRes int mResId;

    SolarIcons(@DrawableRes int resId) {
        mResId = resId;
    }

    public @DrawableRes int resId() {
        return mResId;
    }

    public Drawable tinted(Context context, int color) {
        Drawable d = context.getDrawable(mResId);
        if (d != null) {
            d = d.mutate();
            d.setTint(color);
        }
        return d;
    }
}
