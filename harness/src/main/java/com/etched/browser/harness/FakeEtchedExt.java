// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.harness;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.widget.Toast;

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
import com.etched.browser.apiext.TabThumbnailApi;
import com.etched.browser.apiext.ZoomApi;
import com.etched.browser.ui.data.TabArchiveDatabase;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Registers real SQLite TabArchiveDatabase + fake implementations of api-ext for the harness.
 */
public final class FakeEtchedExt {
    private FakeEtchedExt() {}

    public static void install(Context context) {
        final Map<Integer, Integer> zoomMap = new HashMap<>();
        final Map<Integer, Boolean> darkMap = new HashMap<>();
        TabArchiveDatabase archiveDb = new TabArchiveDatabase(context);
        if (archiveDb.list().isEmpty()) {
            archiveDb.archive(
                    "https://developer.android.com",
                    "Android Developers",
                    null,
                    0,
                    null);
        }

        final List<BookmarkItem> bookmarksList = new ArrayList<>();
        bookmarksList.add(
                new BookmarkItem(
                        "https://duckduckgo.com/?q=etched+browser",
                        "Etched Search",
                        System.currentTimeMillis()));

        final List<HistoryEntry> historyList = new ArrayList<>();
        historyList.add(
                new HistoryEntry(
                        "https://github.com/aerium-browser/aerium-browser-core",
                        "aerium-browser-core",
                        System.currentTimeMillis() - 3_600_000L));

        final List<DownloadItem> downloadsList = new ArrayList<>();
        downloadsList.add(
                new DownloadItem(
                        "dl-1",
                        "uBlock0_1.61.2.chromium.zip",
                        "https://github.com/gorhill/uBlock/releases",
                        3_145_728L,
                        true));

        ZoomApi zoom =
                new ZoomApi() {
                    @Override
                    public int getZoomPercent(int tabId) {
                        Integer v = zoomMap.get(tabId);
                        return v == null ? 100 : v;
                    }

                    @Override
                    public void setZoomPercent(int tabId, int percent) {
                        zoomMap.put(tabId, percent);
                    }
                };

        FindApi find =
                tabId ->
                        Toast.makeText(context, "Find in page (tab " + tabId + ")", Toast.LENGTH_SHORT)
                                .show();

        ForceDarkApi forceDark =
                new ForceDarkApi() {
                    @Override
                    public boolean isNightShadeEnabled(int tabId) {
                        Boolean v = darkMap.get(tabId);
                        return v != null && v;
                    }

                    @Override
                    public void setNightShadeEnabled(int tabId, boolean enabled) {
                        darkMap.put(tabId, enabled);
                    }
                };

        ShareApi share =
                new ShareApi() {
                    @Override
                    public void sharePage(int tabId, String url, String title) {
                        Toast.makeText(context, "Share: " + url, Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void copyUrl(String url) {
                        ClipboardManager cm =
                                (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText("URL", url));
                        }
                        Toast.makeText(context, "Copied URL", Toast.LENGTH_SHORT).show();
                    }
                };

        BookmarksApi bookmarks =
                new BookmarksApi() {
                    @Override
                    public List<BookmarkItem> list() {
                        return new ArrayList<>(bookmarksList);
                    }

                    @Override
                    public void add(String url, String title) {
                        if (!isBookmarked(url)) {
                            bookmarksList.add(new BookmarkItem(url, title, System.currentTimeMillis()));
                        }
                    }

                    @Override
                    public void remove(String url) {
                        bookmarksList.removeIf(b -> b.url.equals(url));
                    }

                    @Override
                    public boolean isBookmarked(String url) {
                        for (BookmarkItem b : bookmarksList) {
                            if (b.url.equals(url)) return true;
                        }
                        return false;
                    }
                };

        HistoryApi history =
                new HistoryApi() {
                    @Override
                    public List<HistoryEntry> recent(int limit) {
                        return new ArrayList<>(
                                historyList.subList(0, Math.min(limit, historyList.size())));
                    }

                    @Override
                    public List<HistoryEntry> search(String query) {
                        String q = query.toLowerCase(Locale.ROOT);
                        List<HistoryEntry> out = new ArrayList<>();
                        for (HistoryEntry h : historyList) {
                            if (h.title.toLowerCase(Locale.ROOT).contains(q)
                                    || h.url.toLowerCase(Locale.ROOT).contains(q)) {
                                out.add(h);
                            }
                        }
                        return out;
                    }

                    @Override
                    public void deleteEntry(String url) {
                        historyList.removeIf(h -> h.url.equals(url));
                    }
                };

        DownloadsApi downloads =
                new DownloadsApi() {
                    @Override
                    public List<DownloadItem> list() {
                        return new ArrayList<>(downloadsList);
                    }

                    @Override
                    public void open(String id) {
                        Toast.makeText(context, "Open download " + id, Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void remove(String id) {
                        downloadsList.removeIf(d -> d.id.equals(id));
                    }
                };

        TabThumbnailApi thumbnails = (tabId, callback) -> callback.accept(null);

        EtchedExt.register(zoom, find, forceDark, share, archiveDb);
        EtchedExt.registerCollections(bookmarks, history, downloads, thumbnails);
    }
}
