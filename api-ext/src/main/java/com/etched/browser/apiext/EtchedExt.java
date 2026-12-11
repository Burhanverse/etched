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
}
