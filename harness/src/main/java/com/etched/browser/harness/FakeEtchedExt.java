// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.harness;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.widget.Toast;

import com.etched.browser.apiext.ArchivedTab;
import com.etched.browser.apiext.EtchedExt;
import com.etched.browser.apiext.FindApi;
import com.etched.browser.apiext.ForceDarkApi;
import com.etched.browser.apiext.ShareApi;
import com.etched.browser.apiext.TabArchiveApi;
import com.etched.browser.apiext.ZoomApi;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Registers fake implementations of Etched's additive api-ext interfaces for the harness.
 */
public final class FakeEtchedExt {
    private FakeEtchedExt() {}

    public static void install(Context context) {
        final Map<Integer, Integer> zoomMap = new HashMap<>();
        final Map<Integer, Boolean> darkMap = new HashMap<>();
        final List<ArchivedTab> archive = new ArrayList<>();
        archive.add(
                new ArchivedTab(
                        "arch-1",
                        "https://developer.android.com",
                        "Android Developers",
                        System.currentTimeMillis() - 86_400_000L));
        final int[] archiveHours = {24};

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

        TabArchiveApi tabArchive =
                new TabArchiveApi() {
                    @Override
                    public List<ArchivedTab> list() {
                        return new ArrayList<>(archive);
                    }

                    @Override
                    public void restore(String archiveId) {
                        archive.removeIf(a -> a.id.equals(archiveId));
                    }

                    @Override
                    public void remove(String archiveId) {
                        archive.removeIf(a -> a.id.equals(archiveId));
                    }

                    @Override
                    public int getArchiveAfterHours() {
                        return archiveHours[0];
                    }

                    @Override
                    public void setArchiveAfterHours(int hours) {
                        archiveHours[0] = hours;
                    }
                };

        EtchedExt.register(zoom, find, forceDark, share, tabArchive);
    }
}
