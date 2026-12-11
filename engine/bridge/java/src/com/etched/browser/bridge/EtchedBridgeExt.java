// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.bridge;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;

import androidx.annotation.Nullable;

import com.aeriumbrowser.android.api.AeriumCore;
import com.etched.browser.apiext.EtchedExt;
import com.etched.browser.apiext.ShareApi;
import com.etched.browser.ui.EtchedUiProvider;

/**
 * Wires Android platform capabilities into {@link EtchedExt} when running inside Aerium core.
 */
public final class EtchedBridgeExt {
    private static @Nullable AeriumCore sCore;
    private static @Nullable EtchedUiProvider sProvider;

    private EtchedBridgeExt() {}

    public static void bindCore(AeriumCore core, EtchedUiProvider provider) {
        sCore = core;
        sProvider = provider;
        EtchedExt.setPillFactory(provider.pillFactory());
    }

    public static void bindContext(Context context) {
        if (sProvider != null) {
            sProvider.attachContext(context);
        }
        Context app = context.getApplicationContext();
        if (EtchedExt.share() == null) {
            ShareApi share =
                    new ShareApi() {
                        @Override
                        public void sharePage(int tabId, String url, String title) {
                            Intent send = new Intent(Intent.ACTION_SEND);
                            send.setType("text/plain");
                            send.putExtra(Intent.EXTRA_SUBJECT, title);
                            send.putExtra(Intent.EXTRA_TEXT, url);
                            Intent chooser = Intent.createChooser(send, title);
                            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            app.startActivity(chooser);
                        }

                        @Override
                        public void copyUrl(String url) {
                            ClipboardManager cm =
                                    (ClipboardManager)
                                            app.getSystemService(Context.CLIPBOARD_SERVICE);
                            if (cm != null) {
                                cm.setPrimaryClip(ClipData.newPlainText("URL", url));
                            }
                        }
                    };
            EtchedExt.register(null, null, null, share, EtchedExt.tabArchive());
        }
    }

    public static @Nullable AeriumCore core() {
        return sCore;
    }

    public static @Nullable EtchedUiProvider provider() {
        return sProvider;
    }
}
