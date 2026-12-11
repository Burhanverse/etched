// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.bridge;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;

import androidx.annotation.Nullable;

import com.aeriumbrowser.android.api.AeriumCore;
import com.aeriumbrowser.android.api.OpenMode;
import com.aeriumbrowser.android.api.TabInfo;
import com.etched.browser.apiext.EtchedExt;
import com.etched.browser.apiext.PillHost;
import com.etched.browser.apiext.PillSurfaceFactory;
import com.etched.browser.ui.core.FloatingPillBar;

import java.util.List;

/**
 * Bridge host for the Tier B floating pill overlay (R.id.etched_pill_host).
 * Receives framework types + Runnable hooks from TabbedRootUiCoordinator so
 * engine/bridge/ never depends on //chrome/android:chrome_java.
 */
public final class EtchedPillHost {
    private static boolean sActive;

    private EtchedPillHost() {}

    public static boolean isActive() {
        return sActive;
    }

    public static boolean shouldHideStockToolbar() {
        return sActive;
    }

    public static void attach(
            Activity activity,
            @Nullable ViewGroup hostContainer,
            Runnable openUrlBar,
            Runnable openMenu,
            Runnable openTabSwitcher) {
        if (hostContainer == null) return;
        EtchedBridgeExt.bindContext(activity);
        AeriumCore core = EtchedBridgeExt.core();
        PillSurfaceFactory factory = EtchedExt.pillFactory();
        if (core == null || factory == null) return;

        View pillView =
                factory.create(
                        activity,
                        new PillHost() {
                            @Override
                            public void onOpenTabSwitcher() {
                                openTabSwitcher.run();
                            }

                            @Override
                            public void onOpenUrlBar() {
                                openUrlBar.run();
                            }

                            @Override
                            public void onOpenMenu() {
                                openMenu.run();
                            }

                            @Override
                            public void onNewTab() {
                                core.tabs().open("about:blank", OpenMode.FOREGROUND);
                            }

                            @Override
                            public void onSwipeTab(int delta) {
                                TabInfo cur = core.tabs().current();
                                List<TabInfo> list = core.tabs().list(cur != null && cur.aerogel);
                                if (list.size() <= 1 || cur == null) return;
                                int idx = 0;
                                for (int i = 0; i < list.size(); i++) {
                                    if (list.get(i).id == cur.id) {
                                        idx = i;
                                        break;
                                    }
                                }
                                int next = (idx + delta + list.size()) % list.size();
                                core.tabs().select(list.get(next).id);
                            }
                        });

        hostContainer.removeAllViews();
        hostContainer.addView(pillView);
        hostContainer.setOnApplyWindowInsetsListener(
                (v, insets) -> {
                    int bottom = insets.getInsets(WindowInsets.Type.systemBars()).bottom;
                    v.setPadding(0, 0, 0, bottom);
                    return insets;
                });
        hostContainer.requestApplyInsets();
        sActive = true;

        if (pillView instanceof FloatingPillBar) {
            FloatingPillBar bar = (FloatingPillBar) pillView;
            Runnable sync =
                    () -> {
                        TabInfo cur = core.tabs().current();
                        boolean priv = cur != null && cur.aerogel;
                        int count = core.tabs().list(priv).size();
                        boolean sec = cur != null && core.sites().isSecure(cur.id);
                        bar.updateState(cur != null ? cur.url : "", count, sec);
                        if (cur != null) bar.updateProgress(cur.loading, cur.progress);
                    };
            sync.run();
            core.tabs()
                    .observe(
                            new com.aeriumbrowser.android.api.TabsApi.Observer() {
                                @Override
                                public void onTabUpdated(TabInfo tab) {
                                    sync.run();
                                }

                                @Override
                                public void onCurrentTabChanged(@Nullable TabInfo tab) {
                                    sync.run();
                                }

                                @Override
                                public void onTabListChanged() {
                                    sync.run();
                                }
                            });
        }
    }
}
