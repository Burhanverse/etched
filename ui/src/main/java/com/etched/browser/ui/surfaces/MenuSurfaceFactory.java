// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.surfaces;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.aeriumbrowser.android.api.AeriumCore;
import com.aeriumbrowser.android.api.OpenMode;
import com.aeriumbrowser.android.api.Slot;
import com.aeriumbrowser.android.api.SurfaceFactory;
import com.aeriumbrowser.android.api.SurfaceHost;
import com.aeriumbrowser.android.api.TabInfo;
import com.etched.browser.apiext.BookmarkItem;
import com.etched.browser.apiext.BookmarksApi;
import com.etched.browser.apiext.DownloadItem;
import com.etched.browser.apiext.DownloadsApi;
import com.etched.browser.apiext.EtchedExt;
import com.etched.browser.apiext.FindApi;
import com.etched.browser.apiext.ForceDarkApi;
import com.etched.browser.apiext.HistoryApi;
import com.etched.browser.apiext.HistoryEntry;
import com.etched.browser.apiext.ShareApi;
import com.etched.browser.apiext.ZoomApi;
import com.etched.browser.ui.core.EtchedAppearanceState;
import com.etched.browser.ui.core.EtchedTheme;
import com.etched.browser.ui.core.EtchedUiKit;
import com.etched.browser.ui.core.GlassSurface;
import com.etched.browser.ui.core.SolarIcons;

/**
 * Bottom command sheet matching the concept mockup (Slot.MENU).
 * Includes inline sub-drawers for Bookmarks, History, and Downloads.
 */
public final class MenuSurfaceFactory implements SurfaceFactory {
    private enum Drawer {
        MAIN,
        BOOKMARKS,
        HISTORY,
        DOWNLOADS
    }

    private final EtchedAppearanceState mAppearance;

    public MenuSurfaceFactory(EtchedAppearanceState appearance) {
        mAppearance = appearance;
    }

    @Override
    public View create(Context context, SurfaceHost host) {
        FrameLayout container = new FrameLayout(context);
        render(context, host, container, Drawer.MAIN);
        return container;
    }

    private void render(
            Context context, SurfaceHost host, FrameLayout container, Drawer drawer) {
        container.removeAllViews();
        AeriumCore core = host.core();
        TabInfo current = core.tabs().current();
        int tabId = host.tabId() != SurfaceHost.NO_TAB
                ? host.tabId()
                : (current != null ? current.id : SurfaceHost.NO_TAB);
        boolean isPrivate = current != null && current.aerogel;
        EtchedTheme theme = EtchedTheme.resolve(context, mAppearance, isPrivate);

        GlassSurface sheet = new GlassSurface(context, theme, 26);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(
                EtchedUiKit.dp(context, 12),
                EtchedUiKit.dp(context, 10),
                EtchedUiKit.dp(context, 12),
                EtchedUiKit.dp(context, 16));

        if (drawer != Drawer.MAIN) {
            String title =
                    drawer == Drawer.BOOKMARKS
                            ? "Bookmarks"
                            : (drawer == Drawer.HISTORY ? "History" : "Downloads");
            root.addView(
                    EtchedUiKit.headerBar(
                            context,
                            theme,
                            title,
                            SolarIcons.BACK,
                            "Back",
                            () -> render(context, host, container, Drawer.MAIN),
                            "Close",
                            host::close));
            ScrollView scroll = new ScrollView(context);
            LinearLayout list = new LinearLayout(context);
            list.setOrientation(LinearLayout.VERTICAL);
            if (drawer == Drawer.BOOKMARKS) buildBookmarks(context, host, list, theme);
            else if (drawer == Drawer.HISTORY) buildHistory(context, host, list, theme);
            else buildDownloads(context, host, list, theme);
            scroll.addView(list);
            root.addView(scroll);
            sheet.addView(root);
            container.addView(sheet);
            return;
        }

        // Top nav row: < > title/domain reload
        LinearLayout navRow = new LinearLayout(context);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setGravity(Gravity.CENTER_VERTICAL);
        navRow.addView(
                EtchedUiKit.iconButton(
                        context,
                        SolarIcons.BACK,
                        "Back",
                        theme.onSurface,
                        () -> {
                            if (tabId != SurfaceHost.NO_TAB) core.navigation().back(tabId);
                            host.close();
                        }));
        navRow.addView(
                EtchedUiKit.iconButton(
                        context,
                        SolarIcons.FORWARD,
                        "Forward",
                        theme.onSurface,
                        () -> {
                            if (tabId != SurfaceHost.NO_TAB) core.navigation().forward(tabId);
                            host.close();
                        }));

        TextView titleView = new TextView(context);
        titleView.setText(current != null ? current.title : "Etched");
        titleView.setTextColor(theme.onSurface);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setGravity(Gravity.CENTER);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        navRow.addView(
                titleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        navRow.addView(
                EtchedUiKit.iconButton(
                        context,
                        SolarIcons.RELOAD,
                        "Reload",
                        theme.onSurface,
                        () -> {
                            if (tabId != SurfaceHost.NO_TAB) core.navigation().reload(tabId);
                            host.close();
                        }));
        root.addView(navRow);

        // 3 quick action pills: Extensions, Copy Link, Share
        LinearLayout quickRow = new LinearLayout(context);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);
        quickRow.setPadding(0, EtchedUiKit.dp(context, 6), 0, EtchedUiKit.dp(context, 10));
        quickRow.addView(
                quickPill(
                        context,
                        theme,
                        SolarIcons.EXTENSIONS,
                        "Extensions",
                        () -> host.open(Slot.SETTINGS)));
        quickRow.addView(
                quickPill(
                        context,
                        theme,
                        SolarIcons.COPY,
                        "Copy link",
                        () -> {
                            ShareApi share = EtchedExt.share();
                            if (share != null && current != null) share.copyUrl(current.url);
                            host.close();
                        }));
        quickRow.addView(
                quickPill(
                        context,
                        theme,
                        SolarIcons.SHARE,
                        "Share",
                        () -> {
                            ShareApi share = EtchedExt.share();
                            if (share != null && current != null) {
                                share.sharePage(tabId, current.url, current.title);
                            }
                            host.close();
                        }));
        root.addView(quickRow);

        ScrollView scroll = new ScrollView(context);
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);

        BookmarksApi bookmarks = EtchedExt.bookmarks();
        if (bookmarks != null && current != null) {
            boolean saved = bookmarks.isBookmarked(current.url);
            list.addView(
                    EtchedUiKit.navigationRow(
                            context,
                            theme,
                            SolarIcons.BOOKMARK,
                            saved ? theme.accent : 0xFFD99E32,
                            saved ? "Bookmarked" : "Bookmark Page",
                            null,
                            () -> {
                                if (saved) bookmarks.remove(current.url);
                                else bookmarks.add(current.url, current.title);
                                render(context, host, container, Drawer.MAIN);
                            }));
        }

        list.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.FIND,
                        0xFF4F88B8,
                        "Find on Page",
                        null,
                        () -> {
                            FindApi find = EtchedExt.find();
                            if (find != null && tabId != SurfaceHost.NO_TAB) {
                                find.startFindInPage(tabId);
                            }
                            host.close();
                        }));

        list.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.BOOKMARK,
                        0xFFD99E32,
                        "Bookmarks",
                        null,
                        () -> render(context, host, container, Drawer.BOOKMARKS)));
        list.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.HISTORY,
                        0xFF4F88B8,
                        "History",
                        null,
                        () -> render(context, host, container, Drawer.HISTORY)));
        list.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.DOWNLOAD,
                        0xFF3DA678,
                        "Downloads",
                        null,
                        () -> render(context, host, container, Drawer.DOWNLOADS)));

        ForceDarkApi forceDark = EtchedExt.forceDark();
        boolean nightShade =
                forceDark != null && tabId != SurfaceHost.NO_TAB && forceDark.isNightShadeEnabled(tabId);
        list.addView(
                EtchedUiKit.toggleRow(
                        context,
                        theme,
                        SolarIcons.MOON,
                        0xFF6B77BA,
                        "Night Shade",
                        nightShade,
                        checked -> {
                            if (forceDark != null && tabId != SurfaceHost.NO_TAB) {
                                forceDark.setNightShadeEnabled(tabId, checked);
                            }
                        }));

        ZoomApi zoomApi = EtchedExt.zoom();
        final int[] zoom = {
            zoomApi != null && tabId != SurfaceHost.NO_TAB ? zoomApi.getZoomPercent(tabId) : 100
        };
        LinearLayout zoomRow = new LinearLayout(context);
        zoomRow.setOrientation(LinearLayout.HORIZONTAL);
        zoomRow.setGravity(Gravity.CENTER_VERTICAL);
        zoomRow.setMinimumHeight(EtchedUiKit.dp(context, 52));
        zoomRow.setPadding(EtchedUiKit.dp(context, 16), 0, EtchedUiKit.dp(context, 16), 0);
        TextView zoomTitle = new TextView(context);
        zoomTitle.setText("Page Zoom");
        zoomTitle.setTextColor(theme.onSurface);
        zoomTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        zoomRow.addView(
                zoomTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView zoomValue = new TextView(context);
        zoomValue.setText(zoom[0] + "%");
        zoomValue.setTextColor(theme.onSurface);
        zoomValue.setPadding(EtchedUiKit.dp(context, 8), 0, EtchedUiKit.dp(context, 8), 0);
        zoomRow.addView(smallChip(context, theme, "−", () -> {
            zoom[0] = Math.max(50, zoom[0] - 10);
            zoomValue.setText(zoom[0] + "%");
            if (zoomApi != null && tabId != SurfaceHost.NO_TAB) zoomApi.setZoomPercent(tabId, zoom[0]);
        }));
        zoomRow.addView(zoomValue);
        zoomRow.addView(smallChip(context, theme, "+", () -> {
            zoom[0] = Math.min(200, zoom[0] + 10);
            zoomValue.setText(zoom[0] + "%");
            if (zoomApi != null && tabId != SurfaceHost.NO_TAB) zoomApi.setZoomPercent(tabId, zoom[0]);
        }));
        list.addView(zoomRow);

        boolean desktop = current != null && current.desktopSite;
        list.addView(
                EtchedUiKit.toggleRow(
                        context,
                        theme,
                        SolarIcons.DESKTOP,
                        0xFF3DA678,
                        "Desktop Site",
                        desktop,
                        checked -> {
                            if (tabId != SurfaceHost.NO_TAB) core.tabs().setDesktopSite(tabId, checked);
                        }));

        list.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.SHIELD,
                        0xFFE05260,
                        "Site Settings",
                        null,
                        () -> host.open(Slot.SITE_PANEL)));

        list.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.SETTINGS,
                        0xFF83898E,
                        "Settings",
                        null,
                        () -> host.open(Slot.SETTINGS)));

        scroll.addView(list);
        root.addView(scroll);
        sheet.addView(root);
        container.addView(sheet);
    }

    private static void buildBookmarks(
            Context context, SurfaceHost host, LinearLayout list, EtchedTheme theme) {
        BookmarksApi api = EtchedExt.bookmarks();
        if (api == null || api.list().isEmpty()) {
            list.addView(emptyLabel(context, theme, "No bookmarks yet."));
            return;
        }
        for (BookmarkItem b : api.list()) {
            list.addView(
                    EtchedUiKit.navigationRow(
                            context,
                            theme,
                            SolarIcons.BOOKMARK,
                            0xFFD99E32,
                            b.title,
                            null,
                            () -> {
                                host.core().tabs().open(b.url, OpenMode.FOREGROUND);
                                host.close();
                            }));
        }
    }

    private static void buildHistory(
            Context context, SurfaceHost host, LinearLayout list, EtchedTheme theme) {
        HistoryApi api = EtchedExt.history();
        if (api == null || api.recent(25).isEmpty()) {
            list.addView(emptyLabel(context, theme, "No history yet."));
            return;
        }
        for (HistoryEntry h : api.recent(25)) {
            list.addView(
                    EtchedUiKit.navigationRow(
                            context,
                            theme,
                            SolarIcons.HISTORY,
                            0xFF4F88B8,
                            h.title,
                            null,
                            () -> {
                                host.core().tabs().open(h.url, OpenMode.FOREGROUND);
                                host.close();
                            }));
        }
    }

    private static void buildDownloads(
            Context context, SurfaceHost host, LinearLayout list, EtchedTheme theme) {
        DownloadsApi api = EtchedExt.downloads();
        if (api == null || api.list().isEmpty()) {
            list.addView(emptyLabel(context, theme, "No downloads yet."));
            return;
        }
        for (DownloadItem d : api.list()) {
            list.addView(
                    EtchedUiKit.navigationRow(
                            context,
                            theme,
                            SolarIcons.DOWNLOAD,
                            0xFF3DA678,
                            d.fileName,
                            (d.bytesTotal / 1024) + " KB",
                            () -> {
                                api.open(d.id);
                                host.close();
                            }));
        }
    }

    private static TextView emptyLabel(Context context, EtchedTheme theme, String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextColor(theme.onSurfaceMuted);
        tv.setPadding(
                EtchedUiKit.dp(context, 16),
                EtchedUiKit.dp(context, 24),
                EtchedUiKit.dp(context, 16),
                EtchedUiKit.dp(context, 24));
        return tv;
    }

    private static View quickPill(
            Context context,
            EtchedTheme theme,
            SolarIcons icon,
            String desc,
            Runnable onClick) {
        LinearLayout pill = new LinearLayout(context);
        pill.setGravity(Gravity.CENTER);
        pill.setBackground(EtchedUiKit.roundedRect(context, theme.cardSurface, 16));
        pill.setMinimumHeight(EtchedUiKit.dp(context, 48));
        pill.setContentDescription(desc);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, EtchedUiKit.dp(context, 48), 1f);
        lp.setMargins(EtchedUiKit.dp(context, 4), 0, EtchedUiKit.dp(context, 4), 0);
        pill.setLayoutParams(lp);
        pill.addView(EtchedUiKit.iconButton(context, icon, desc, theme.onSurface, onClick));
        pill.setOnClickListener(v -> onClick.run());
        return pill;
    }

    private static TextView smallChip(
            Context context, EtchedTheme theme, String text, Runnable onClick) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextColor(theme.onSurface);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tv.setGravity(Gravity.CENTER);
        tv.setMinimumWidth(EtchedUiKit.dp(context, 48));
        tv.setMinimumHeight(EtchedUiKit.dp(context, 40));
        tv.setBackground(EtchedUiKit.roundedRect(context, theme.cardSurface, 12));
        tv.setOnClickListener(v -> onClick.run());
        return tv;
    }
}
