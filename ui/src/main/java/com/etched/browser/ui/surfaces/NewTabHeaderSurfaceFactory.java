// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.surfaces;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.aeriumbrowser.android.api.OpenMode;
import com.aeriumbrowser.android.api.Slot;
import com.aeriumbrowser.android.api.SurfaceFactory;
import com.aeriumbrowser.android.api.SurfaceHost;
import com.etched.browser.ui.R;
import com.etched.browser.ui.core.EtchedAppearanceState;
import com.etched.browser.ui.core.EtchedTheme;
import com.etched.browser.ui.core.EtchedUiKit;
import com.etched.browser.ui.core.GlassSurface;
import com.etched.browser.ui.core.SolarIcons;

/**
 * Minimal New Tab header & quick-action dock matching the concept mockup (Slot.NEW_TAB).
 */
public final class NewTabHeaderSurfaceFactory implements SurfaceFactory {
    private final EtchedAppearanceState mAppearance;

    public NewTabHeaderSurfaceFactory(EtchedAppearanceState appearance) {
        mAppearance = appearance;
    }

    @Override
    public View create(Context context, SurfaceHost host) {
        EtchedTheme theme = EtchedTheme.resolve(context, mAppearance);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.background);

        LinearLayout center = new LinearLayout(context);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER);
        ImageView logo = new ImageView(context);
        logo.setImageResource(R.drawable.ic_etched_logo);
        logo.setContentDescription("Etched");
        center.addView(
                logo,
                new LinearLayout.LayoutParams(
                        EtchedUiKit.dp(context, 76), EtchedUiKit.dp(context, 76)));

        // Quick Chrome Web Store chip
        LinearLayout storeChip = new LinearLayout(context);
        storeChip.setOrientation(LinearLayout.HORIZONTAL);
        storeChip.setGravity(Gravity.CENTER_VERTICAL);
        storeChip.setBackground(EtchedUiKit.roundedRect(context, theme.cardSurface, 18));
        storeChip.setPadding(
                EtchedUiKit.dp(context, 14),
                EtchedUiKit.dp(context, 10),
                EtchedUiKit.dp(context, 14),
                EtchedUiKit.dp(context, 10));
        ImageView extIv = new ImageView(context);
        extIv.setImageDrawable(SolarIcons.EXTENSIONS.tinted(context, theme.accent));
        storeChip.addView(
                extIv,
                new LinearLayout.LayoutParams(
                        EtchedUiKit.dp(context, 16), EtchedUiKit.dp(context, 16)));
        TextView extTv = new TextView(context);
        extTv.setText("Extensions & Web Store");
        extTv.setTextColor(theme.onSurface);
        extTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        extTv.setPadding(EtchedUiKit.dp(context, 8), 0, 0, 0);
        storeChip.addView(extTv);
        LinearLayout.LayoutParams chipLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipLp.setMargins(0, EtchedUiKit.dp(context, 20), 0, 0);
        storeChip.setOnClickListener(
                v -> host.core().tabs().open("https://chromewebstore.google.com/", OpenMode.FOREGROUND));
        center.addView(storeChip, chipLp);

        root.addView(
                center,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Bottom dock: [Archive]  [+]  [Settings]
        LinearLayout dock = new LinearLayout(context);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER);
        dock.setPadding(
                EtchedUiKit.dp(context, 24),
                EtchedUiKit.dp(context, 12),
                EtchedUiKit.dp(context, 24),
                EtchedUiKit.dp(context, 24));

        dock.addView(
                dockCircle(
                        context,
                        theme,
                        SolarIcons.ARCHIVE,
                        "Tabs & Archive",
                        () -> host.open(Slot.TAB_SWITCHER)));

        View spacer1 = new View(context);
        dock.addView(spacer1, new LinearLayout.LayoutParams(0, 1, 1f));

        dock.addView(
                dockCircle(
                        context,
                        theme,
                        SolarIcons.ADD,
                        "Search or enter URL",
                        () -> host.core().tabs().open("https://duckduckgo.com", OpenMode.FOREGROUND)));

        View spacer2 = new View(context);
        dock.addView(spacer2, new LinearLayout.LayoutParams(0, 1, 1f));

        dock.addView(
                dockCircle(
                        context,
                        theme,
                        SolarIcons.SETTINGS,
                        "Settings",
                        () -> host.open(Slot.SETTINGS)));

        root.addView(dock);
        return root;
    }

    private static View dockCircle(
            Context context,
            EtchedTheme theme,
            SolarIcons icon,
            String desc,
            Runnable onClick) {
        GlassSurface pill = new GlassSurface(context, theme, 26);
        int size = EtchedUiKit.dp(context, 52);
        pill.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        pill.addView(EtchedUiKit.iconButton(context, icon, desc, theme.onSurface, onClick));
        return pill;
    }
}
