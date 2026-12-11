// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.surfaces;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.aeriumbrowser.android.api.AeriumCore;
import com.aeriumbrowser.android.api.CoreSettings;
import com.aeriumbrowser.android.api.ExtensionInfo;
import com.aeriumbrowser.android.api.Slot;
import com.aeriumbrowser.android.api.SurfaceFactory;
import com.aeriumbrowser.android.api.SurfaceHost;
import com.etched.browser.apiext.EtchedExt;
import com.etched.browser.apiext.TabArchiveApi;
import com.etched.browser.ui.R;
import com.etched.browser.ui.core.EtchedAppearanceState;
import com.etched.browser.ui.core.EtchedPalette;
import com.etched.browser.ui.core.EtchedTheme;
import com.etched.browser.ui.core.EtchedUiKit;
import com.etched.browser.ui.core.SolarIcons;

import java.util.List;

/**
 * Grouped Settings surface matching the concept mockups (Slot.SETTINGS).
 */
public final class SettingsSurfaceFactory implements SurfaceFactory {
    private enum Page {
        MAIN,
        APPEARANCE,
        EXTENSIONS,
        ABOUT
    }

    private final EtchedAppearanceState mAppearance;

    public SettingsSurfaceFactory(EtchedAppearanceState appearance) {
        mAppearance = appearance;
    }

    @Override
    public View create(Context context, SurfaceHost host) {
        FrameLayout root = new FrameLayout(context);
        render(context, host, root, Page.MAIN);
        return root;
    }

    private void render(Context context, SurfaceHost host, FrameLayout root, Page page) {
        root.removeAllViews();
        EtchedTheme theme = EtchedTheme.resolve(context, mAppearance);
        root.setBackgroundColor(theme.background);

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);

        if (page == Page.MAIN) {
            container.addView(
                    EtchedUiKit.headerBar(
                            context,
                            theme,
                            "Settings",
                            null,
                            "",
                            null,
                            "Done",
                            host::close));
        } else {
            String title =
                    page == Page.APPEARANCE
                            ? "Appearance"
                            : (page == Page.EXTENSIONS ? "Extensions" : "About Etched");
            container.addView(
                    EtchedUiKit.headerBar(
                            context,
                            theme,
                            title,
                            SolarIcons.BACK,
                            "Back",
                            () -> render(context, host, root, Page.MAIN),
                            null,
                            null));
        }

        ScrollView scroll = new ScrollView(context);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, EtchedUiKit.dp(context, 32));

        switch (page) {
            case MAIN:
                buildMainPage(context, host, root, content, theme);
                break;
            case APPEARANCE:
                buildAppearancePage(context, host, root, content, theme);
                break;
            case EXTENSIONS:
                buildExtensionsPage(context, host, root, content, theme);
                break;
            case ABOUT:
                buildAboutPage(context, theme, content);
                break;
        }

        scroll.addView(content);
        container.addView(
                scroll,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(container);
    }

    private void buildMainPage(
            Context context,
            SurfaceHost host,
            FrameLayout root,
            LinearLayout content,
            EtchedTheme theme) {
        AeriumCore core = host.core();

        // Top Archive pill button (matches concept mockup)
        LinearLayout archivePill = new LinearLayout(context);
        archivePill.setOrientation(LinearLayout.HORIZONTAL);
        archivePill.setGravity(Gravity.CENTER);
        archivePill.setBackground(EtchedUiKit.roundedRect(context, theme.cardSurface, 20));
        archivePill.setMinimumHeight(EtchedUiKit.dp(context, 48));
        ImageView archIv = new ImageView(context);
        archIv.setImageDrawable(SolarIcons.ARCHIVE.tinted(context, theme.onSurface));
        archivePill.addView(
                archIv,
                new LinearLayout.LayoutParams(
                        EtchedUiKit.dp(context, 18), EtchedUiKit.dp(context, 18)));
        TextView archTv = new TextView(context);
        archTv.setText("Archive");
        archTv.setTextColor(theme.onSurface);
        archTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        archTv.setTypeface(Typeface.DEFAULT_BOLD);
        archTv.setPadding(EtchedUiKit.dp(context, 8), 0, 0, 0);
        archivePill.addView(archTv);
        LinearLayout.LayoutParams archLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        archLp.setMargins(
                EtchedUiKit.dp(context, 16),
                EtchedUiKit.dp(context, 4),
                EtchedUiKit.dp(context, 16),
                EtchedUiKit.dp(context, 10));
        archivePill.setOnClickListener(v -> host.open(Slot.TAB_SWITCHER));
        content.addView(archivePill, archLp);

        // General
        content.addView(EtchedUiKit.sectionLabel(context, theme, "General"));
        LinearLayout generalCard = EtchedUiKit.cardGroup(context, theme);
        String appearanceSummary =
                (mAppearance.glassEnabled() ? "Glass" : "Classic")
                        + ", "
                        + capitalize(mAppearance.themeMode().name());
        generalCard.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.SETTINGS,
                        0xFFC77185,
                        "Appearance",
                        appearanceSummary,
                        () -> render(context, host, root, Page.APPEARANCE)));
        generalCard.addView(EtchedUiKit.divider(context, theme));
        generalCard.addView(
                EtchedUiKit.toggleRow(
                        context,
                        theme,
                        SolarIcons.GLOBE,
                        0xFF6B77BA,
                        "Material You",
                        mAppearance.useMaterialYou(),
                        checked -> {
                            mAppearance.setUseMaterialYou(checked);
                            render(context, host, root, Page.MAIN);
                        }));
        generalCard.addView(EtchedUiKit.divider(context, theme));
        generalCard.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.SHIELD,
                        0xFF83898E,
                        "Site Settings",
                        null,
                        () -> host.open(Slot.SITE_PANEL)));
        generalCard.addView(EtchedUiKit.divider(context, theme));
        int extCount = core.extensions().list().size();
        generalCard.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.EXTENSIONS,
                        0xFF3DA678,
                        "Extensions",
                        extCount + " installed",
                        () -> render(context, host, root, Page.EXTENSIONS)));
        content.addView(generalCard);

        // Search
        content.addView(EtchedUiKit.sectionLabel(context, theme, "Search"));
        LinearLayout searchCard = EtchedUiKit.cardGroup(context, theme);
        boolean suggestions = core.settings().get(CoreSettings.SEARCH_SUGGESTIONS);
        searchCard.addView(
                EtchedUiKit.toggleRow(
                        context,
                        theme,
                        SolarIcons.SEARCH,
                        0xFF4F88B8,
                        "Search Suggestions",
                        suggestions,
                        checked -> core.settings().set(CoreSettings.SEARCH_SUGGESTIONS, checked)));
        content.addView(searchCard);

        // Tabs
        content.addView(EtchedUiKit.sectionLabel(context, theme, "Tabs"));
        LinearLayout tabsCard = EtchedUiKit.cardGroup(context, theme);
        TabArchiveApi archiveApi = EtchedExt.tabArchive();
        int hours = archiveApi != null ? archiveApi.getArchiveAfterHours() : mAppearance.archiveAfterHours();
        tabsCard.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.ARCHIVE,
                        0xFF8E5AD1,
                        "Archive Inactive Tabs",
                        formatArchiveHours(hours),
                        () -> {
                            int next = cycleArchiveHours(hours);
                            mAppearance.setArchiveAfterHours(next);
                            if (archiveApi != null) archiveApi.setArchiveAfterHours(next);
                            render(context, host, root, Page.MAIN);
                        }));
        tabsCard.addView(EtchedUiKit.divider(context, theme));
        boolean closeOnExit = core.settings().get(CoreSettings.CLOSE_TABS_ON_EXIT);
        tabsCard.addView(
                EtchedUiKit.toggleRow(
                        context,
                        theme,
                        SolarIcons.TABS,
                        0xFF2882E6,
                        "Close Tabs on Exit",
                        closeOnExit,
                        checked -> core.settings().set(CoreSettings.CLOSE_TABS_ON_EXIT, checked)));
        content.addView(tabsCard);

        // Privacy
        content.addView(EtchedUiKit.sectionLabel(context, theme, "Privacy"));
        LinearLayout privacyCard = EtchedUiKit.cardGroup(context, theme);
        privacyCard.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.TRASH,
                        0xFFE05260,
                        "Clear Browsing Data",
                        null,
                        () -> host.open(Slot.CLEAR_DATA)));
        privacyCard.addView(EtchedUiKit.divider(context, theme));
        boolean extInPrivate = core.settings().get(CoreSettings.EXTERNAL_LINKS_IN_AEROGEL);
        privacyCard.addView(
                EtchedUiKit.toggleRow(
                        context,
                        theme,
                        SolarIcons.PRIVATE_EYE,
                        0xFF7D838B,
                        "Open External Links in Private",
                        extInPrivate,
                        checked ->
                                core.settings().set(CoreSettings.EXTERNAL_LINKS_IN_AEROGEL, checked)));
        content.addView(privacyCard);

        // About
        content.addView(EtchedUiKit.sectionLabel(context, theme, "About"));
        LinearLayout aboutCard = EtchedUiKit.cardGroup(context, theme);
        aboutCard.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.ARCHIVE,
                        0xFFF09638,
                        "Show Onboarding",
                        null,
                        () -> host.open(Slot.ONBOARDING)));
        aboutCard.addView(EtchedUiKit.divider(context, theme));
        aboutCard.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.INFO,
                        0xFF8C929A,
                        "About Etched",
                        null,
                        () -> render(context, host, root, Page.ABOUT)));
        content.addView(aboutCard);

        TextView footer = new TextView(context);
        footer.setText("Etched 0.1.0 • Based on Aerium core");
        footer.setTextColor(theme.onSurfaceMuted);
        footer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, EtchedUiKit.dp(context, 12), 0, 0);
        content.addView(footer);
    }

    private void buildAppearancePage(
            Context context,
            SurfaceHost host,
            FrameLayout root,
            LinearLayout content,
            EtchedTheme theme) {
        // Color Swatches
        LinearLayout colorCard = EtchedUiKit.cardGroup(context, theme);
        TextView colorLabel = new TextView(context);
        colorLabel.setText("Color");
        colorLabel.setTextColor(theme.onSurface);
        colorLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        colorLabel.setTypeface(Typeface.DEFAULT_BOLD);
        colorLabel.setPadding(
                EtchedUiKit.dp(context, 16),
                EtchedUiKit.dp(context, 14),
                EtchedUiKit.dp(context, 16),
                EtchedUiKit.dp(context, 8));
        colorCard.addView(colorLabel);

        LinearLayout swatches = new LinearLayout(context);
        swatches.setOrientation(LinearLayout.HORIZONTAL);
        swatches.setGravity(Gravity.CENTER_VERTICAL);
        swatches.setPadding(
                EtchedUiKit.dp(context, 12),
                EtchedUiKit.dp(context, 4),
                EtchedUiKit.dp(context, 12),
                EtchedUiKit.dp(context, 16));
        for (int i = 0; i < EtchedPalette.PRESETS.length; i++) {
            final int idx = i;
            EtchedPalette.Preset preset = EtchedPalette.PRESETS[i];
            View dot = new View(context);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(preset.accent);
            if (!mAppearance.useMaterialYou() && mAppearance.accentIndex() == i) {
                d.setStroke(EtchedUiKit.dp(context, 3), theme.onSurface);
            }
            dot.setBackground(d);
            dot.setContentDescription(preset.name);
            int size = EtchedUiKit.dp(context, 28);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMargins(EtchedUiKit.dp(context, 4), 0, EtchedUiKit.dp(context, 4), 0);
            dot.setOnClickListener(
                    v -> {
                        mAppearance.setUseMaterialYou(false);
                        mAppearance.setAccentIndex(idx);
                        render(context, host, root, Page.APPEARANCE);
                    });
            swatches.addView(dot, lp);
        }
        colorCard.addView(swatches);
        content.addView(colorCard);

        // Interface Style
        content.addView(EtchedUiKit.sectionLabel(context, theme, "Interface Style"));
        LinearLayout styleCard = EtchedUiKit.cardGroup(context, theme);
        styleCard.addView(
                choiceRow(
                        context,
                        theme,
                        "Glass",
                        mAppearance.glassEnabled(),
                        () -> {
                            mAppearance.setGlassEnabled(true);
                            render(context, host, root, Page.APPEARANCE);
                        }));
        styleCard.addView(EtchedUiKit.divider(context, theme));
        styleCard.addView(
                choiceRow(
                        context,
                        theme,
                        "Classic",
                        !mAppearance.glassEnabled(),
                        () -> {
                            mAppearance.setGlassEnabled(false);
                            render(context, host, root, Page.APPEARANCE);
                        }));
        content.addView(styleCard);

        // Light or Dark
        content.addView(EtchedUiKit.sectionLabel(context, theme, "Light or Dark"));
        LinearLayout modeCard = EtchedUiKit.cardGroup(context, theme);
        EtchedAppearanceState.ThemeMode[] modes = EtchedAppearanceState.ThemeMode.values();
        for (int i = 0; i < modes.length; i++) {
            final EtchedAppearanceState.ThemeMode mode = modes[i];
            modeCard.addView(
                    choiceRow(
                            context,
                            theme,
                            capitalize(mode.name()),
                            mAppearance.themeMode() == mode,
                            () -> {
                                mAppearance.setThemeMode(mode);
                                render(context, host, root, Page.APPEARANCE);
                            }));
            if (i < modes.length - 1) modeCard.addView(EtchedUiKit.divider(context, theme));
        }
        content.addView(modeCard);

        // Tabs Layout
        content.addView(EtchedUiKit.sectionLabel(context, theme, "Tabs"));
        LinearLayout tabCard = EtchedUiKit.cardGroup(context, theme);
        tabCard.addView(
                choiceRow(
                        context,
                        theme,
                        "Stack",
                        mAppearance.tabLayout() == EtchedAppearanceState.TabLayoutMode.STACK,
                        () -> {
                            mAppearance.setTabLayout(EtchedAppearanceState.TabLayoutMode.STACK);
                            render(context, host, root, Page.APPEARANCE);
                        }));
        tabCard.addView(EtchedUiKit.divider(context, theme));
        tabCard.addView(
                choiceRow(
                        context,
                        theme,
                        "Grid",
                        mAppearance.tabLayout() == EtchedAppearanceState.TabLayoutMode.GRID,
                        () -> {
                            mAppearance.setTabLayout(EtchedAppearanceState.TabLayoutMode.GRID);
                            render(context, host, root, Page.APPEARANCE);
                        }));
        content.addView(tabCard);
    }

    private void buildExtensionsPage(
            Context context,
            SurfaceHost host,
            FrameLayout root,
            LinearLayout content,
            EtchedTheme theme) {
        List<ExtensionInfo> exts = host.core().extensions().list();
        content.addView(EtchedUiKit.sectionLabel(context, theme, "Installed Extensions"));
        LinearLayout card = EtchedUiKit.cardGroup(context, theme);
        if (exts.isEmpty()) {
            TextView empty = new TextView(context);
            empty.setText("No extensions installed yet. Install uBlock Origin from the Chrome Web Store.");
            empty.setTextColor(theme.onSurfaceMuted);
            empty.setPadding(
                    EtchedUiKit.dp(context, 16),
                    EtchedUiKit.dp(context, 16),
                    EtchedUiKit.dp(context, 16),
                    EtchedUiKit.dp(context, 16));
            card.addView(empty);
        } else {
            for (int i = 0; i < exts.size(); i++) {
                ExtensionInfo ext = exts.get(i);
                card.addView(
                        EtchedUiKit.toggleRow(
                                context,
                                theme,
                                SolarIcons.EXTENSIONS,
                                0xFF3DA678,
                                ext.name + " (" + ext.version + ")",
                                ext.enabled,
                                checked -> {
                                    host.core().extensions().setEnabled(ext.id, checked);
                                    render(context, host, root, Page.EXTENSIONS);
                                }));
                if (i < exts.size() - 1) card.addView(EtchedUiKit.divider(context, theme));
            }
        }
        content.addView(card);
    }

    private void buildAboutPage(Context context, EtchedTheme theme, LinearLayout content) {
        LinearLayout hero = new LinearLayout(context);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(0, EtchedUiKit.dp(context, 16), 0, EtchedUiKit.dp(context, 16));

        ImageView logo = new ImageView(context);
        logo.setImageResource(R.drawable.ic_etched_logo);
        logo.setContentDescription("Etched logo");
        hero.addView(
                logo,
                new LinearLayout.LayoutParams(
                        EtchedUiKit.dp(context, 72), EtchedUiKit.dp(context, 72)));

        TextView name = new TextView(context);
        name.setText("Etched");
        name.setTextColor(theme.onSurface);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setPadding(0, EtchedUiKit.dp(context, 10), 0, EtchedUiKit.dp(context, 2));
        hero.addView(name);

        TextView ver = new TextView(context);
        ver.setText("0.1.0 • Based on Aerium core (Chromium 160)");
        ver.setTextColor(theme.onSurfaceMuted);
        ver.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hero.addView(ver);
        content.addView(hero);

        LinearLayout infoCard = EtchedUiKit.cardGroup(context, theme);
        infoCard.addView(
                EtchedUiKit.navigationRow(
                        context, theme, SolarIcons.INFO, 0xFF4F88B8, "License: GPL-3.0-only", null, () -> {}));
        infoCard.addView(EtchedUiKit.divider(context, theme));
        infoCard.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.SHIELD,
                        0xFF3DA678,
                        "Icons: Solar Icon Set (480 Design, CC BY 4.0)",
                        null,
                        () -> {}));
        content.addView(infoCard);
    }

    private static LinearLayout choiceRow(
            Context context,
            EtchedTheme theme,
            String label,
            boolean selected,
            Runnable onClick) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(EtchedUiKit.dp(context, 52));
        row.setPadding(
                EtchedUiKit.dp(context, 16),
                EtchedUiKit.dp(context, 10),
                EtchedUiKit.dp(context, 16),
                EtchedUiKit.dp(context, 10));

        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setTextColor(theme.onSurface);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (selected) {
            ImageView check = new ImageView(context);
            check.setImageDrawable(SolarIcons.CHECK.tinted(context, theme.accent));
            check.setContentDescription("Selected");
            row.addView(
                    check,
                    new LinearLayout.LayoutParams(
                            EtchedUiKit.dp(context, 20), EtchedUiKit.dp(context, 20)));
        }
        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return "";
        return s.substring(0, 1).toUpperCase() + s.substring(1).toLowerCase();
    }

    private static String formatArchiveHours(int hours) {
        if (hours <= 0) return "Never";
        if (hours < 24) return "After " + hours + "h";
        int days = hours / 24;
        return days == 1 ? "After 1 day" : "After " + days + " days";
    }

    private static int cycleArchiveHours(int current) {
        int[] options = {1, 4, 12, 24, 72, 168, 0};
        for (int i = 0; i < options.length; i++) {
            if (options[i] == current) return options[(i + 1) % options.length];
        }
        return 24;
    }
}
