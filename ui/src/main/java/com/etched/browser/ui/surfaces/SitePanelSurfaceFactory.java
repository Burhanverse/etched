// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.surfaces;

import android.content.Context;
import android.graphics.Typeface;
import android.net.Uri;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.aeriumbrowser.android.api.AeriumCore;
import com.aeriumbrowser.android.api.SitesApi;
import com.aeriumbrowser.android.api.SurfaceFactory;
import com.aeriumbrowser.android.api.SurfaceHost;
import com.aeriumbrowser.android.api.TabInfo;
import com.etched.browser.ui.core.EtchedAppearanceState;
import com.etched.browser.ui.core.EtchedTheme;
import com.etched.browser.ui.core.EtchedUiKit;
import com.etched.browser.ui.core.SolarIcons;

/**
 * Per-site permissions & storage panel (Slot.SITE_PANEL).
 */
public final class SitePanelSurfaceFactory implements SurfaceFactory {
    private final EtchedAppearanceState mAppearance;

    public SitePanelSurfaceFactory(EtchedAppearanceState appearance) {
        mAppearance = appearance;
    }

    @Override
    public View create(Context context, SurfaceHost host) {
        AeriumCore core = host.core();
        TabInfo current = core.tabs().current();
        int tabId = host.tabId() != SurfaceHost.NO_TAB
                ? host.tabId()
                : (current != null ? current.id : SurfaceHost.NO_TAB);
        boolean isPrivate = current != null && current.aerogel;
        EtchedTheme theme = EtchedTheme.resolve(context, mAppearance, isPrivate);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.background);

        root.addView(
                EtchedUiKit.headerBar(
                        context,
                        theme,
                        "Site Settings",
                        SolarIcons.BACK,
                        "Back",
                        host::close,
                        null,
                        null));

        ScrollView scroll = new ScrollView(context);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);

        // Domain summary card
        LinearLayout siteCard = EtchedUiKit.cardGroup(context, theme);
        boolean secure = tabId != SurfaceHost.NO_TAB && core.sites().isSecure(tabId);
        String rawUrl = current != null ? current.url : "about:blank";
        String hostName = Uri.parse(rawUrl).getHost();
        String displayDomain = hostName != null ? core.sites().registrableDomain(hostName) : rawUrl;
        if (displayDomain == null || displayDomain.isEmpty()) displayDomain = rawUrl;
        siteCard.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        secure ? SolarIcons.LOCK : SolarIcons.GLOBE,
                        secure ? 0xFF3DA678 : 0xFFE05260,
                        displayDomain,
                        secure ? "Secure" : "Not secure",
                        () -> {}));
        content.addView(siteCard);

        // Usage summary
        TextView usageView = new TextView(context);
        usageView.setText("Loading site usage…");
        usageView.setTextColor(theme.onSurfaceMuted);
        usageView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        usageView.setPadding(
                EtchedUiKit.dp(context, 20),
                EtchedUiKit.dp(context, 4),
                EtchedUiKit.dp(context, 20),
                EtchedUiKit.dp(context, 8));
        content.addView(usageView);
        if (tabId != SurfaceHost.NO_TAB) {
            core.sites()
                    .usage(
                            tabId,
                            usage ->
                                    usageView.setText(
                                            usage.cookies
                                                    + " cookies • "
                                                    + (usage.bytes / 1024)
                                                    + " KB stored"));
        }

        // Permissions
        content.addView(EtchedUiKit.sectionLabel(context, theme, "Permissions"));
        LinearLayout permsCard = EtchedUiKit.cardGroup(context, theme);
        SitesApi.Permission[] perms = SitesApi.Permission.values();
        for (int i = 0; i < perms.length; i++) {
            final SitesApi.Permission perm = perms[i];
            boolean allowed = tabId != SurfaceHost.NO_TAB && core.sites().isAllowed(tabId, perm);
            permsCard.addView(
                    EtchedUiKit.toggleRow(
                            context,
                            theme,
                            SolarIcons.SHIELD,
                            0xFF4F88B8,
                            capitalize(perm.name()),
                            allowed,
                            checked -> {
                                if (tabId != SurfaceHost.NO_TAB) {
                                    core.sites().setAllowed(tabId, perm, checked);
                                }
                            }));
            if (i < perms.length - 1) permsCard.addView(EtchedUiKit.divider(context, theme));
        }
        content.addView(permsCard);

        if (tabId != SurfaceHost.NO_TAB) {
            LinearLayout allCard = EtchedUiKit.cardGroup(context, theme);
            allCard.addView(
                    EtchedUiKit.navigationRow(
                            context,
                            theme,
                            SolarIcons.SETTINGS,
                            0xFF83898E,
                            "All Site Settings",
                            null,
                            () -> core.sites().openSettings(tabId)));
            content.addView(allCard);
        }

        // Clear Site Data button
        LinearLayout clearCard = EtchedUiKit.cardGroup(context, theme);
        TextView clearBtn = new TextView(context);
        clearBtn.setText("Clear Site Data");
        clearBtn.setTextColor(theme.destructive);
        clearBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        clearBtn.setTypeface(Typeface.DEFAULT_BOLD);
        clearBtn.setMinimumHeight(EtchedUiKit.dp(context, 52));
        clearBtn.setPadding(
                EtchedUiKit.dp(context, 16),
                EtchedUiKit.dp(context, 14),
                EtchedUiKit.dp(context, 16),
                EtchedUiKit.dp(context, 14));
        clearBtn.setOnClickListener(
                v -> {
                    if (tabId != SurfaceHost.NO_TAB) {
                        core.sites().clearData(tabId, host::close);
                    } else {
                        host.close();
                    }
                });
        clearCard.addView(clearBtn);
        content.addView(clearCard);

        scroll.addView(content);
        root.addView(
                scroll,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return "";
        return s.substring(0, 1).toUpperCase() + s.substring(1).toLowerCase();
    }
}
