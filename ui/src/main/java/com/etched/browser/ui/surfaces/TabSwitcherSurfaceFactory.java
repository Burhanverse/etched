// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.surfaces;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;

import com.aeriumbrowser.android.api.AeriumCore;
import com.aeriumbrowser.android.api.OpenMode;
import com.aeriumbrowser.android.api.Slot;
import com.aeriumbrowser.android.api.SurfaceFactory;
import com.aeriumbrowser.android.api.SurfaceHost;
import com.aeriumbrowser.android.api.TabInfo;
import com.etched.browser.apiext.EtchedExt;
import com.etched.browser.apiext.TabThumbnailApi;
import com.etched.browser.ui.core.EtchedAppearanceState;
import com.etched.browser.ui.core.EtchedTheme;
import com.etched.browser.ui.core.EtchedUiKit;
import com.etched.browser.ui.core.GlassSurface;
import com.etched.browser.ui.core.SolarIcons;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Stack/Grid tab switcher with Private mode toggle, overflow menu, and live search dock (Slot.TAB_SWITCHER).
 * Maps Aerium core's aerogel tabs to "Private" per RULE-08.
 */
public final class TabSwitcherSurfaceFactory implements SurfaceFactory {
    private final EtchedAppearanceState mAppearance;

    public TabSwitcherSurfaceFactory(EtchedAppearanceState appearance) {
        mAppearance = appearance;
    }

    @Override
    public View create(Context context, SurfaceHost host) {
        FrameLayout root = new FrameLayout(context);
        final boolean[] privateMode = {false};
        final String[] query = {""};
        renderChrome(context, host, root, privateMode, query);
        return root;
    }

    private void renderChrome(
            Context context,
            SurfaceHost host,
            FrameLayout root,
            boolean[] privateMode,
            String[] query) {
        root.removeAllViews();
        AeriumCore core = host.core();
        EtchedTheme theme = EtchedTheme.resolve(context, mAppearance, privateMode[0]);
        root.setBackgroundColor(theme.background);

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);

        // Header: Close + Title + Overflow (...)
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(
                EtchedUiKit.dp(context, 12),
                EtchedUiKit.dp(context, 8),
                EtchedUiKit.dp(context, 12),
                EtchedUiKit.dp(context, 8));
        header.addView(
                EtchedUiKit.iconButton(
                        context, SolarIcons.CLOSE, "Close switcher", theme.onSurface, host::close));
        TextView title = new TextView(context);
        title.setText(privateMode[0] ? "Private Tabs" : "Tabs");
        title.setTextColor(theme.onSurface);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        header.addView(
                title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final ImageView overflowBtn =
                EtchedUiKit.iconButton(
                        context, SolarIcons.MENU, "Tab options", theme.onSurface, () -> {});
        overflowBtn.setOnClickListener(
                v -> showOverflow(context, host, root, overflowBtn, privateMode, query));
        header.addView(overflowBtn);
        container.addView(header);

        ScrollView scroll = new ScrollView(context);
        FrameLayout listHost = new FrameLayout(context);
        scroll.addView(listHost);
        container.addView(
                scroll,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        renderTabList(context, host, listHost, privateMode, query, theme);

        // Bottom dock kept stable across typing so EditText never loses focus
        LinearLayout dock = new LinearLayout(context);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setPadding(
                EtchedUiKit.dp(context, 12),
                EtchedUiKit.dp(context, 8),
                EtchedUiKit.dp(context, 12),
                EtchedUiKit.dp(context, 12));

        GlassSurface privBtn = new GlassSurface(context, theme, 24);
        privBtn.setLayoutParams(
                new LinearLayout.LayoutParams(
                        EtchedUiKit.dp(context, 48), EtchedUiKit.dp(context, 48)));
        privBtn.addView(
                EtchedUiKit.iconButton(
                        context,
                        SolarIcons.PRIVATE_EYE,
                        "Toggle Private Tabs",
                        privateMode[0] ? theme.accent : theme.onSurface,
                        () -> {
                            privateMode[0] = !privateMode[0];
                            renderChrome(context, host, root, privateMode, query);
                        }));
        dock.addView(privBtn);

        GlassSurface searchDock = new GlassSurface(context, theme, 24);
        LinearLayout.LayoutParams searchLp =
                new LinearLayout.LayoutParams(0, EtchedUiKit.dp(context, 48), 1f);
        searchLp.setMargins(EtchedUiKit.dp(context, 10), 0, EtchedUiKit.dp(context, 10), 0);
        searchDock.setLayoutParams(searchLp);

        EditText searchInput = new EditText(context);
        searchInput.setHint("Search Tabs");
        searchInput.setHintTextColor(theme.onSurfaceMuted);
        searchInput.setTextColor(theme.onSurface);
        searchInput.setText(query[0]);
        searchInput.setSingleLine(true);
        searchInput.setBackground(null);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        searchInput.setPadding(
                EtchedUiKit.dp(context, 16), 0, EtchedUiKit.dp(context, 16), 0);
        searchInput.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(
                            CharSequence s, int start, int before, int count) {
                        query[0] = s.toString();
                        renderTabList(context, host, listHost, privateMode, query, theme);
                    }

                    @Override
                    public void afterTextChanged(Editable s) {}
                });
        searchDock.addView(searchInput);
        dock.addView(searchDock);

        GlassSurface newTabBtn = new GlassSurface(context, theme, 24);
        newTabBtn.setLayoutParams(
                new LinearLayout.LayoutParams(
                        EtchedUiKit.dp(context, 48), EtchedUiKit.dp(context, 48)));
        newTabBtn.addView(
                EtchedUiKit.iconButton(
                        context,
                        SolarIcons.ADD,
                        privateMode[0] ? "New Private Tab" : "New Tab",
                        theme.onSurface,
                        () -> {
                            core.tabs()
                                    .open(
                                            "about:blank",
                                            privateMode[0]
                                                    ? OpenMode.AEROGEL
                                                    : OpenMode.FOREGROUND);
                            host.close();
                        }));
        dock.addView(newTabBtn);

        container.addView(dock);
        root.addView(container);
    }

    private void renderTabList(
            Context context,
            SurfaceHost host,
            FrameLayout listHost,
            boolean[] privateMode,
            String[] query,
            EtchedTheme theme) {
        listHost.removeAllViews();
        AeriumCore core = host.core();
        TabInfo current = core.tabs().current();
        int currentId = current != null ? current.id : SurfaceHost.NO_TAB;

        List<TabInfo> all = core.tabs().list(privateMode[0]);
        List<TabInfo> filtered = new ArrayList<>();
        String q = query[0].trim().toLowerCase(Locale.ROOT);
        for (TabInfo t : all) {
            if (q.isEmpty()
                    || t.title.toLowerCase(Locale.ROOT).contains(q)
                    || t.url.toLowerCase(Locale.ROOT).contains(q)) {
                filtered.add(t);
            }
        }

        if (filtered.isEmpty()) {
            LinearLayout emptyBox = new LinearLayout(context);
            emptyBox.setOrientation(LinearLayout.VERTICAL);
            emptyBox.setGravity(Gravity.CENTER);
            emptyBox.setPadding(
                    EtchedUiKit.dp(context, 32),
                    EtchedUiKit.dp(context, 64),
                    EtchedUiKit.dp(context, 32),
                    EtchedUiKit.dp(context, 64));

            TextView title = new TextView(context);
            title.setText(privateMode[0] ? "No Private Tabs" : "No Open Tabs");
            title.setTextColor(theme.onSurface);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setGravity(Gravity.CENTER);
            emptyBox.addView(title);

            if (privateMode[0]) {
                TextView sub = new TextView(context);
                sub.setText("Private tabs aren't saved to your history or the Archive.");
                sub.setTextColor(theme.onSurfaceMuted);
                sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                sub.setGravity(Gravity.CENTER);
                sub.setPadding(0, EtchedUiKit.dp(context, 8), 0, 0);
                emptyBox.addView(sub);
            }
            listHost.addView(emptyBox);
            return;
        }

        if (mAppearance.tabLayout() == EtchedAppearanceState.TabLayoutMode.GRID) {
            GridLayout grid = new GridLayout(context);
            grid.setColumnCount(2);
            grid.setPadding(
                    EtchedUiKit.dp(context, 12),
                    EtchedUiKit.dp(context, 8),
                    EtchedUiKit.dp(context, 12),
                    EtchedUiKit.dp(context, 16));
            for (TabInfo tab : filtered) {
                GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
                glp.width = 0;
                glp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
                glp.setMargins(
                        EtchedUiKit.dp(context, 6),
                        EtchedUiKit.dp(context, 6),
                        EtchedUiKit.dp(context, 6),
                        EtchedUiKit.dp(context, 6));
                grid.addView(
                        tabCard(
                                context,
                                host,
                                listHost,
                                privateMode,
                                query,
                                theme,
                                tab,
                                tab.id == currentId),
                        glp);
            }
            listHost.addView(grid);
        } else {
            LinearLayout stack = new LinearLayout(context);
            stack.setOrientation(LinearLayout.VERTICAL);
            stack.setPadding(
                    EtchedUiKit.dp(context, 16),
                    EtchedUiKit.dp(context, 8),
                    EtchedUiKit.dp(context, 16),
                    EtchedUiKit.dp(context, 16));
            for (TabInfo tab : filtered) {
                LinearLayout.LayoutParams lp =
                        new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMargins(0, 0, 0, EtchedUiKit.dp(context, 10));
                stack.addView(
                        tabCard(
                                context,
                                host,
                                listHost,
                                privateMode,
                                query,
                                theme,
                                tab,
                                tab.id == currentId),
                        lp);
            }
            listHost.addView(stack);
        }
    }

    private void showOverflow(
            Context context,
            SurfaceHost host,
            FrameLayout root,
            View anchor,
            boolean[] privateMode,
            String[] query) {
        PopupMenu menu = new PopupMenu(context, anchor);
        menu.getMenu().add(Menu.NONE, 1, 1, "Archive");
        menu.getMenu().add(Menu.NONE, 2, 2, "New Private Tab");
        menu.getMenu().add(Menu.NONE, 3, 3, "Close All Tabs");
        menu.getMenu().add(Menu.NONE, 4, 4, "Settings");
        menu.setOnMenuItemClickListener(
                item -> {
                    switch (item.getItemId()) {
                        case 1:
                        case 4:
                            host.open(Slot.SETTINGS);
                            return true;
                        case 2:
                            host.core().tabs().open("about:blank", OpenMode.AEROGEL);
                            host.close();
                            return true;
                        case 3:
                            host.core().tabs().closeAll(privateMode[0], true);
                            renderChrome(context, host, root, privateMode, query);
                            return true;
                        default:
                            return false;
                    }
                });
        menu.show();
    }

    private View tabCard(
            Context context,
            SurfaceHost host,
            FrameLayout listHost,
            boolean[] privateMode,
            String[] query,
            EtchedTheme theme,
            TabInfo tab,
            boolean isActive) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = EtchedUiKit.roundedRect(context, theme.cardSurface, 20);
        if (isActive) {
            bg.setStroke(EtchedUiKit.dp(context, 2), theme.accent);
        }
        card.setBackground(bg);
        card.setPadding(
                EtchedUiKit.dp(context, 14),
                EtchedUiKit.dp(context, 12),
                EtchedUiKit.dp(context, 8),
                EtchedUiKit.dp(context, 14));

        LinearLayout top = new LinearLayout(context);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        Bitmap fav = host.core().tabs().favicon(tab.id);
        ImageView favIv = new ImageView(context);
        if (fav != null) favIv.setImageBitmap(fav);
        else favIv.setImageDrawable(SolarIcons.GLOBE.tinted(context, theme.onSurfaceMuted));
        LinearLayout.LayoutParams favLp =
                new LinearLayout.LayoutParams(
                        EtchedUiKit.dp(context, 18), EtchedUiKit.dp(context, 18));
        favLp.setMarginEnd(EtchedUiKit.dp(context, 8));
        top.addView(favIv, favLp);

        TextView title = new TextView(context);
        title.setText(tab.title.isEmpty() ? "New Tab" : tab.title);
        title.setTextColor(theme.onSurface);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        top.addView(
                EtchedUiKit.iconButton(
                        context,
                        SolarIcons.CLOSE,
                        "Close tab " + tab.title,
                        theme.onSurfaceMuted,
                        () -> {
                            host.core().tabs().close(tab.id, true);
                            renderTabList(context, host, listHost, privateMode, query, theme);
                        }));
        card.addView(top);

        TabThumbnailApi thumbApi = EtchedExt.thumbnails();
        if (thumbApi != null) {
            ImageView thumbView = new ImageView(context);
            thumbView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbView.setVisibility(View.GONE);
            LinearLayout.LayoutParams tlp =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, EtchedUiKit.dp(context, 96));
            tlp.setMargins(0, EtchedUiKit.dp(context, 6), EtchedUiKit.dp(context, 6), 0);
            card.addView(thumbView, tlp);
            thumbApi.getThumbnail(
                    tab.id,
                    bmp -> {
                        if (bmp != null) {
                            thumbView.setImageBitmap(bmp);
                            thumbView.setVisibility(View.VISIBLE);
                        }
                    });
        }

        TextView url = new TextView(context);
        url.setText(tab.url);
        url.setTextColor(theme.onSurfaceMuted);
        url.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        url.setSingleLine(true);
        url.setEllipsize(TextUtils.TruncateAt.END);
        url.setPadding(0, EtchedUiKit.dp(context, 4), EtchedUiKit.dp(context, 8), 0);
        card.addView(url);

        card.setOnClickListener(
                v -> {
                    host.core().tabs().select(tab.id);
                    host.close();
                });
        return card;
    }
}
