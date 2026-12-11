// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.apiext;

import androidx.annotation.Nullable;

/**
 * Optional registry for additive Etched bridge capabilities not present in
 * AeriumCore (Blueprint §2.3).
 */
public final class EtchedExt {
    private static @Nullable ZoomApi sZoom;
    private static @Nullable FindApi sFind;
    private static @Nullable ForceDarkApi sForceDark;
    private static @Nullable ShareApi sShare;
    private static @Nullable TabArchiveApi sTabArchive;
    private static @Nullable BookmarksApi sBookmarks;
    private static @Nullable HistoryApi sHistory;
    private static @Nullable DownloadsApi sDownloads;
    private static @Nullable TabThumbnailApi sThumbnails;
    private static @Nullable PillSurfaceFactory sPillFactory;

    private EtchedExt() {}

    public static void register(
            @Nullable ZoomApi zoom,
            @Nullable FindApi find,
            @Nullable ForceDarkApi forceDark,
            @Nullable ShareApi share,
            @Nullable TabArchiveApi tabArchive) {
        sZoom = zoom;
        sFind = find;
        sForceDark = forceDark;
        sShare = share;
        sTabArchive = tabArchive;
    }

    public static void registerCollections(
            @Nullable BookmarksApi bookmarks,
            @Nullable HistoryApi history,
            @Nullable DownloadsApi downloads,
            @Nullable TabThumbnailApi thumbnails) {
        sBookmarks = bookmarks;
        sHistory = history;
        sDownloads = downloads;
        sThumbnails = thumbnails;
    }

    public static void setTabArchive(@Nullable TabArchiveApi tabArchive) {
        sTabArchive = tabArchive;
    }

    public static void setPillFactory(@Nullable PillSurfaceFactory pillFactory) {
        sPillFactory = pillFactory;
    }

    public static @Nullable ZoomApi zoom() {
        return sZoom;
    }

    public static @Nullable FindApi find() {
        return sFind;
    }

    public static @Nullable ForceDarkApi forceDark() {
        return sForceDark;
    }

    public static @Nullable ShareApi share() {
        return sShare;
    }

    public static @Nullable TabArchiveApi tabArchive() {
        return sTabArchive;
    }

    public static @Nullable BookmarksApi bookmarks() {
        return sBookmarks;
    }

    public static @Nullable HistoryApi history() {
        return sHistory;
    }

    public static @Nullable DownloadsApi downloads() {
        return sDownloads;
    }

    public static @Nullable TabThumbnailApi thumbnails() {
        return sThumbnails;
    }

    public static @Nullable PillSurfaceFactory pillFactory() {
        return sPillFactory;
    }
}
