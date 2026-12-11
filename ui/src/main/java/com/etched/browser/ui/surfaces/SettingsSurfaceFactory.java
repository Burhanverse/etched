// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.surfaces;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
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
import com.aeriumbrowser.android.api.OpenMode;
import com.aeriumbrowser.android.api.Slot;
import com.aeriumbrowser.android.api.SurfaceFactory;
import com.aeriumbrowser.android.api.SurfaceHost;
import com.aeriumbrowser.android.api.TabInfo;
import com.etched.browser.apiext.ArchivedTab;
import com.etched.browser.apiext.EtchedExt;
import com.etched.browser.apiext.ShareApi;
import com.etched.browser.apiext.TabArchiveApi;
import com.etched.browser.ui.R;
import com.etched.browser.ui.core.EtchedAppearanceState;
import com.etched.browser.ui.core.EtchedPalette;
import com.etched.browser.ui.core.EtchedTheme;
import com.etched.browser.ui.core.EtchedUiKit;
import com.etched.browser.ui.core.GlassSurface;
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
        ARCHIVE,
        SEARCH_ENGINE,
        DEFAULT_BROWSER,
        PRIVACY,
        ABOUT,
        LICENSES
    }

    private static final String[] SEARCH_ENGINES = {
        "DuckDuckGo", "Google", "Brave Search", "Startpage", "Kagi", "Ecosia", "Bing"
    };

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
                            context, theme, "Settings", null, "", null, "Done", host::close));
        } else {
            Page backTarget = page == Page.LICENSES ? Page.ABOUT : Page.MAIN;
            container.addView(
                    EtchedUiKit.headerBar(
                            context,
                            theme,
                            titleFor(page),
                            SolarIcons.BACK,
                            "Back",
                            () -> render(context, host, root, backTarget),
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
            case ARCHIVE:
                buildArchivePage(context, host, root, content, theme);
                break;
            case SEARCH_ENGINE:
                buildSearchEnginePage(context, host, root, content, theme);
                break;
            case DEFAULT_BROWSER:
                buildDefaultBrowserPage(context, content, theme);
                break;
            case PRIVACY:
                buildPrivacyPage(context, host, root, content, theme);
                break;
            case ABOUT:
                buildAboutPage(context, host, root, content, theme);
                break;
            case LICENSES:
                buildLicensesPage(context, content, theme);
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
        TabArchiveApi archiveApi = EtchedExt.tabArchive();
        int archivedCount = archiveApi != null ? archiveApi.list().size() : 0;

        // Top Archive pill button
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
        archTv.setText(archivedCount > 0 ? "Archive (" + archivedCount + ")" : "Archive");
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
        archivePill.setOnClickListener(v -> render(context, host, root, Page.ARCHIVE));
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
        generalCard.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.GLOBE,
                        0xFF4F88B8,
                        "Default Browser",
                        null,
                        () -> render(context, host, root, Page.DEFAULT_BROWSER)));
        generalCard.addView(EtchedUiKit.divider(context, theme));
        generalCard.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.SHARE,
                        0xFF3DA678,
                        "Open App Links In",
                        mAppearance.openAppLinksIn(),
                        () -> {
                            mAppearance.setOpenAppLinksIn(
                                    "Etched".equals(mAppearance.openAppLinksIn())
                                            ? "App"
                                            : "Etched");
                            render(context, host, root, Page.MAIN);
                        }));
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
        searchCard.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.SEARCH,
                        0xFF2882E6,
                        "Search Engine",
                        mAppearance.searchEngine(),
                        () -> render(context, host, root, Page.SEARCH_ENGINE)));
        searchCard.addView(EtchedUiKit.divider(context, theme));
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
        searchCard.addView(EtchedUiKit.divider(context, theme));
        searchCard.addView(
                EtchedUiKit.toggleRow(
                        context,
                        theme,
                        SolarIcons.FIND,
                        0xFFD99E32,
                        "Auto-Open Keyboard",
                        mAppearance.autoOpenKeyboard(),
                        mAppearance::setAutoOpenKeyboard));
        content.addView(searchCard);

        // Tabs
        content.addView(EtchedUiKit.sectionLabel(context, theme, "Tabs"));
        LinearLayout tabsCard = EtchedUiKit.cardGroup(context, theme);
        int hours =
                archiveApi != null
                        ? archiveApi.getArchiveAfterHours()
                        : mAppearance.archiveAfterHours();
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
        tabsCard.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.SHARE,
                        0xFF2882E6,
                        "Export Open Tabs",
                        null,
                        () -> exportOpenTabs(core)));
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
        privacyCard.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.LOCK,
                        0xFF7D838B,
                        "Privacy & Network",
                        null,
                        () -> render(context, host, root, Page.PRIVACY)));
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
        // Live glass/classic preview card
        GlassSurface preview = new GlassSurface(context, theme, 20);
        LinearLayout.LayoutParams prevLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, EtchedUiKit.dp(context, 56));
        prevLp.setMargins(
                EtchedUiKit.dp(context, 16),
                EtchedUiKit.dp(context, 8),
                EtchedUiKit.dp(context, 16),
                EtchedUiKit.dp(context, 8));
        TextView prevLabel = new TextView(context);
        prevLabel.setText(
                (mAppearance.glassEnabled() ? "Glass" : "Classic")
                        + " • "
                        + EtchedPalette.preset(mAppearance.accentIndex()).name);
        prevLabel.setTextColor(theme.onSurface);
        prevLabel.setGravity(Gravity.CENTER);
        prevLabel.setTypeface(Typeface.DEFAULT_BOLD);
        preview.addView(prevLabel);
        content.addView(preview, prevLp);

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
        LinearLayout storeCard = EtchedUiKit.cardGroup(context, theme);
        storeCard.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.EXTENSIONS,
                        theme.accent,
                        "Browse Chrome Web Store",
                        null,
                        () -> {
                            host.core()
                                    .tabs()
                                    .open("https://chromewebstore.google.com/", OpenMode.FOREGROUND);
                            host.close();
                        }));
        content.addView(storeCard);

        List<ExtensionInfo> exts = host.core().extensions().list();
        content.addView(EtchedUiKit.sectionLabel(context, theme, "Installed Extensions"));
        if (exts.isEmpty()) {
            LinearLayout card = EtchedUiKit.cardGroup(context, theme);
            TextView empty = new TextView(context);
            empty.setText("No extensions installed yet.");
            empty.setTextColor(theme.onSurfaceMuted);
            empty.setPadding(
                    EtchedUiKit.dp(context, 16),
                    EtchedUiKit.dp(context, 16),
                    EtchedUiKit.dp(context, 16),
                    EtchedUiKit.dp(context, 16));
            card.addView(empty);
            content.addView(card);
            return;
        }
        for (ExtensionInfo ext : exts) {
            LinearLayout card = EtchedUiKit.cardGroup(context, theme);
            card.addView(
                    EtchedUiKit.toggleRow(
                            context,
                            theme,
                            SolarIcons.EXTENSIONS,
                            0xFF3DA678,
                            ext.name + " (" + ext.version + ")",
                            ext.enabled,
                            checked -> host.core().extensions().setEnabled(ext.id, checked)));
            card.addView(EtchedUiKit.divider(context, theme));
            card.addView(
                    EtchedUiKit.toggleRow(
                            context,
                            theme,
                            SolarIcons.PRIVATE_EYE,
                            0xFF6B77BA,
                            "Allow in Private",
                            ext.allowedInAerogel,
                            checked -> host.core().extensions().setAllowedInAerogel(ext.id, checked)));
            card.addView(EtchedUiKit.divider(context, theme));
            card.addView(
                    EtchedUiKit.toggleRow(
                            context,
                            theme,
                            SolarIcons.BOOKMARK,
                            0xFFD99E32,
                            "Pin to Toolbar",
                            ext.pinned,
                            checked -> host.core().extensions().setPinned(ext.id, checked)));
            if (ext.hasOptions) {
                card.addView(EtchedUiKit.divider(context, theme));
                card.addView(
                        EtchedUiKit.navigationRow(
                                context,
                                theme,
                                SolarIcons.SETTINGS,
                                0xFF83898E,
                                "Options",
                                null,
                                () -> host.core().extensions().openOptions(ext.id)));
            }
            card.addView(EtchedUiKit.divider(context, theme));
            TextView removeBtn = new TextView(context);
            removeBtn.setText("Remove");
            removeBtn.setTextColor(theme.destructive);
            removeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            removeBtn.setMinimumHeight(EtchedUiKit.dp(context, 48));
            removeBtn.setPadding(
                    EtchedUiKit.dp(context, 16),
                    EtchedUiKit.dp(context, 12),
                    EtchedUiKit.dp(context, 16),
                    EtchedUiKit.dp(context, 12));
            removeBtn.setOnClickListener(
                    v -> {
                        host.core().extensions().remove(ext.id);
                        render(context, host, root, Page.EXTENSIONS);
                    });
            card.addView(removeBtn);
            content.addView(card);
        }
    }

    private void buildArchivePage(
            Context context,
            SurfaceHost host,
            FrameLayout root,
            LinearLayout content,
            EtchedTheme theme) {
        TabArchiveApi archiveApi = EtchedExt.tabArchive();
        List<ArchivedTab> items = archiveApi != null ? archiveApi.list() : java.util.Collections.emptyList();
        LinearLayout card = EtchedUiKit.cardGroup(context, theme);
        if (items.isEmpty()) {
            TextView empty = new TextView(context);
            empty.setText("No archived tabs yet.");
            empty.setTextColor(theme.onSurfaceMuted);
            empty.setPadding(
                    EtchedUiKit.dp(context, 16),
                    EtchedUiKit.dp(context, 16),
                    EtchedUiKit.dp(context, 16),
                    EtchedUiKit.dp(context, 16));
            card.addView(empty);
            content.addView(card);
            return;
        }
        for (int i = 0; i < items.size(); i++) {
            final ArchivedTab item = items.get(i);
            card.addView(
                    EtchedUiKit.navigationRow(
                            context,
                            theme,
                            SolarIcons.ARCHIVE,
                            0xFF8E5AD1,
                            item.title,
                            "Restore",
                            () -> {
                                host.core().tabs().open(item.url, OpenMode.FOREGROUND);
                                archiveApi.restore(item.id);
                                host.close();
                            }));
            if (i < items.size() - 1) card.addView(EtchedUiKit.divider(context, theme));
        }
        content.addView(card);

        LinearLayout clearCard = EtchedUiKit.cardGroup(context, theme);
        TextView clearAll = new TextView(context);
        clearAll.setText("Clear Archive");
        clearAll.setTextColor(theme.destructive);
        clearAll.setTypeface(Typeface.DEFAULT_BOLD);
        clearAll.setMinimumHeight(EtchedUiKit.dp(context, 48));
        clearAll.setPadding(
                EtchedUiKit.dp(context, 16),
                EtchedUiKit.dp(context, 14),
                EtchedUiKit.dp(context, 16),
                EtchedUiKit.dp(context, 14));
        clearAll.setOnClickListener(
                v -> {
                    archiveApi.clearAll();
                    render(context, host, root, Page.ARCHIVE);
                });
        clearCard.addView(clearAll);
        content.addView(clearCard);
    }

    private void buildSearchEnginePage(
            Context context,
            SurfaceHost host,
            FrameLayout root,
            LinearLayout content,
            EtchedTheme theme) {
        LinearLayout card = EtchedUiKit.cardGroup(context, theme);
        for (int i = 0; i < SEARCH_ENGINES.length; i++) {
            final String engine = SEARCH_ENGINES[i];
            card.addView(
                    choiceRow(
                            context,
                            theme,
                            engine,
                            engine.equals(mAppearance.searchEngine()),
                            () -> {
                                mAppearance.setSearchEngine(engine);
                                render(context, host, root, Page.SEARCH_ENGINE);
                            }));
            if (i < SEARCH_ENGINES.length - 1) card.addView(EtchedUiKit.divider(context, theme));
        }
        content.addView(card);
    }

    private void buildDefaultBrowserPage(
            Context context, LinearLayout content, EtchedTheme theme) {
        TextView heading = new TextView(context);
        heading.setText("Make Etched your default browser");
        heading.setTextColor(theme.onSurface);
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setGravity(Gravity.CENTER);
        heading.setPadding(
                EtchedUiKit.dp(context, 24),
                EtchedUiKit.dp(context, 24),
                EtchedUiKit.dp(context, 24),
                EtchedUiKit.dp(context, 16));
        content.addView(heading);

        LinearLayout card = EtchedUiKit.cardGroup(context, theme);
        card.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.GLOBE,
                        0xFF4F88B8,
                        "1. Tap \"Set as Default Browser\"",
                        null,
                        () -> openDefaultApps(context)));
        card.addView(EtchedUiKit.divider(context, theme));
        card.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.CHECK,
                        0xFF3DA678,
                        "2. Select Etched",
                        null,
                        () -> openDefaultApps(context)));
        content.addView(card);

        LinearLayout.LayoutParams btnLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btnLp.setMargins(
                EtchedUiKit.dp(context, 16),
                EtchedUiKit.dp(context, 16),
                EtchedUiKit.dp(context, 16),
                0);
        content.addView(
                EtchedUiKit.primaryButton(
                        context, theme, "Set as Default Browser", () -> openDefaultApps(context)),
                btnLp);
    }

    private void buildPrivacyPage(
            Context context,
            SurfaceHost host,
            FrameLayout root,
            LinearLayout content,
            EtchedTheme theme) {
        AeriumCore core = host.core();
        LinearLayout card = EtchedUiKit.cardGroup(context, theme);

        String refPolicy = core.settings().get(CoreSettings.REFERRER_POLICY);
        card.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.LOCK,
                        0xFF4F88B8,
                        "Referrer Policy",
                        refPolicy.isEmpty() ? CoreSettings.REFERRER_ORIGIN : refPolicy,
                        () -> {
                            String next =
                                    CoreSettings.REFERRER_ORIGIN.equals(refPolicy)
                                            ? CoreSettings.REFERRER_NONE
                                            : (CoreSettings.REFERRER_NONE.equals(refPolicy)
                                                    ? CoreSettings.REFERRER_FULL
                                                    : CoreSettings.REFERRER_ORIGIN);
                            core.settings().set(CoreSettings.REFERRER_POLICY, next);
                            render(context, host, root, Page.PRIVACY);
                        }));
        card.addView(EtchedUiKit.divider(context, theme));

        String webrtc = core.settings().get(CoreSettings.WEBRTC_POLICY);
        card.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        SolarIcons.SHIELD,
                        0xFF3DA678,
                        "WebRTC Policy",
                        webrtcLabel(webrtc),
                        () -> {
                            String next =
                                    CoreSettings.WEBRTC_PROXY_ONLY.equals(webrtc)
                                            ? CoreSettings.WEBRTC_PUBLIC_INTERFACE
                                            : CoreSettings.WEBRTC_PROXY_ONLY;
                            core.settings().set(CoreSettings.WEBRTC_POLICY, next);
                            render(context, host, root, Page.PRIVACY);
                        }));
        card.addView(EtchedUiKit.divider(context, theme));

        boolean extInPrivate = core.settings().get(CoreSettings.EXTERNAL_LINKS_IN_AEROGEL);
        card.addView(
                EtchedUiKit.toggleRow(
                        context,
                        theme,
                        SolarIcons.PRIVATE_EYE,
                        0xFF7D838B,
                        "Open External Links in Private",
                        extInPrivate,
                        checked ->
                                core.settings().set(CoreSettings.EXTERNAL_LINKS_IN_AEROGEL, checked)));
        content.addView(card);
    }

    private void buildAboutPage(
            Context context,
            SurfaceHost host,
            FrameLayout root,
            LinearLayout content,
            EtchedTheme theme) {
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
                        context,
                        theme,
                        SolarIcons.INFO,
                        0xFF4F88B8,
                        "Open Source Licenses",
                        "GPL-3.0-only",
                        () -> render(context, host, root, Page.LICENSES)));
        content.addView(infoCard);
    }

    private void buildLicensesPage(
            Context context, LinearLayout content, EtchedTheme theme) {
        LinearLayout card = EtchedUiKit.cardGroup(context, theme);
        String[] lines = {
            "Etched Browser — GPL-3.0-only",
            "Aerium core — GPL-3.0-only (name/logo/app-id excluded)",
            "Chromium 160.0.8195.35 — BSD 3-Clause",
            "Solar Icon Set (480 Design) — CC BY 4.0"
        };
        for (int i = 0; i < lines.length; i++) {
            TextView tv = new TextView(context);
            tv.setText(lines[i]);
            tv.setTextColor(theme.onSurface);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            tv.setPadding(
                    EtchedUiKit.dp(context, 16),
                    EtchedUiKit.dp(context, 14),
                    EtchedUiKit.dp(context, 16),
                    EtchedUiKit.dp(context, 14));
            card.addView(tv);
            if (i < lines.length - 1) card.addView(EtchedUiKit.divider(context, theme));
        }
        content.addView(card);
    }

    private static void exportOpenTabs(AeriumCore core) {
        ShareApi share = EtchedExt.share();
        if (share == null) return;
        StringBuilder sb = new StringBuilder();
        for (TabInfo t : core.tabs().list(false)) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(t.url);
        }
        if (sb.length() > 0) share.copyUrl(sb.toString());
    }

    private static void openDefaultApps(Context context) {
        Intent intent = new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (intent.resolveActivity(context.getPackageManager()) != null) {
            context.startActivity(intent);
        }
    }

    private static String titleFor(Page page) {
        switch (page) {
            case APPEARANCE:
                return "Appearance";
            case EXTENSIONS:
                return "Extensions";
            case ARCHIVE:
                return "Archive";
            case SEARCH_ENGINE:
                return "Search Engine";
            case DEFAULT_BROWSER:
                return "Default Browser";
            case PRIVACY:
                return "Privacy & Network";
            case ABOUT:
                return "About Etched";
            case LICENSES:
                return "Open Source Licenses";
            default:
                return "Settings";
        }
    }

    private static String webrtcLabel(String raw) {
        if (CoreSettings.WEBRTC_PROXY_ONLY.equals(raw)) return "Proxy only";
        if (CoreSettings.WEBRTC_PUBLIC_INTERFACE.equals(raw)) return "Public interface";
        return "Default";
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
