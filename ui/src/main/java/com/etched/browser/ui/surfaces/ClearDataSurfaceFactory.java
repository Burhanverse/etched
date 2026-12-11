// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.surfaces;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.aeriumbrowser.android.api.BrowsingDataApi;
import com.aeriumbrowser.android.api.SurfaceFactory;
import com.aeriumbrowser.android.api.SurfaceHost;
import com.etched.browser.ui.core.EtchedAppearanceState;
import com.etched.browser.ui.core.EtchedTheme;
import com.etched.browser.ui.core.EtchedUiKit;
import com.etched.browser.ui.core.SolarIcons;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Clear Browsing Data surface matching the concept mockup (Slot.CLEAR_DATA).
 */
public final class ClearDataSurfaceFactory implements SurfaceFactory {
    private final EtchedAppearanceState mAppearance;

    public ClearDataSurfaceFactory(EtchedAppearanceState appearance) {
        mAppearance = appearance;
    }

    @Override
    public View create(Context context, SurfaceHost host) {
        FrameLayout root = new FrameLayout(context);
        final BrowsingDataApi.Period[] period = {BrowsingDataApi.Period.LAST_DAY};
        final Set<BrowsingDataApi.Kind> selected =
                EnumSet.of(BrowsingDataApi.Kind.HISTORY, BrowsingDataApi.Kind.CACHE);
        render(context, host, root, period, selected);
        return root;
    }

    private void render(
            Context context,
            SurfaceHost host,
            FrameLayout root,
            BrowsingDataApi.Period[] period,
            Set<BrowsingDataApi.Kind> selected) {
        root.removeAllViews();
        EtchedTheme theme = EtchedTheme.resolve(context, mAppearance);
        root.setBackgroundColor(theme.background);

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);

        container.addView(
                EtchedUiKit.headerBar(
                        context,
                        theme,
                        "Clear Browsing Data",
                        SolarIcons.BACK,
                        "Back",
                        host::close,
                        null,
                        null));

        ScrollView scroll = new ScrollView(context);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);

        // Time Range
        LinearLayout rangeCard = EtchedUiKit.cardGroup(context, theme);
        rangeCard.addView(
                EtchedUiKit.navigationRow(
                        context,
                        theme,
                        null,
                        0,
                        "Time Range",
                        formatPeriod(period[0]),
                        () -> {
                            BrowsingDataApi.Period[] all = BrowsingDataApi.Period.values();
                            period[0] = all[(period[0].ordinal() + 1) % all.length];
                            render(context, host, root, period, selected);
                        }));
        content.addView(rangeCard);

        // Clear toggles
        content.addView(EtchedUiKit.sectionLabel(context, theme, "Clear"));
        LinearLayout clearCard = EtchedUiKit.cardGroup(context, theme);
        clearCard.addView(
                EtchedUiKit.toggleRow(
                        context,
                        theme,
                        null,
                        0,
                        "History",
                        selected.contains(BrowsingDataApi.Kind.HISTORY),
                        checked -> toggleKind(selected, BrowsingDataApi.Kind.HISTORY, checked)));
        clearCard.addView(EtchedUiKit.divider(context, theme));
        clearCard.addView(
                EtchedUiKit.toggleRow(
                        context,
                        theme,
                        null,
                        0,
                        "Cache",
                        selected.contains(BrowsingDataApi.Kind.CACHE),
                        checked -> toggleKind(selected, BrowsingDataApi.Kind.CACHE, checked)));
        clearCard.addView(EtchedUiKit.divider(context, theme));
        clearCard.addView(
                EtchedUiKit.toggleRow(
                        context,
                        theme,
                        null,
                        0,
                        "Cookies and Site Data",
                        selected.contains(BrowsingDataApi.Kind.SITE_DATA),
                        checked -> toggleKind(selected, BrowsingDataApi.Kind.SITE_DATA, checked)));
        content.addView(clearCard);

        TextView note = new TextView(context);
        note.setText(
                "History clears from this phone. Cookies remain untouched unless selected.");
        note.setTextColor(theme.onSurfaceMuted);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        note.setPadding(
                EtchedUiKit.dp(context, 20),
                EtchedUiKit.dp(context, 4),
                EtchedUiKit.dp(context, 20),
                EtchedUiKit.dp(context, 12));
        content.addView(note);

        // Destructive action card
        LinearLayout actionCard = EtchedUiKit.cardGroup(context, theme);
        TextView clearBtn = new TextView(context);
        clearBtn.setText("Clear Data…");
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
                v ->
                        host.core()
                                .browsingData()
                                .clear(
                                        selected,
                                        period[0],
                                        Collections.emptySet(),
                                        host::close));
        actionCard.addView(clearBtn);
        content.addView(actionCard);

        scroll.addView(content);
        container.addView(
                scroll,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(container);
    }

    private static void toggleKind(
            Set<BrowsingDataApi.Kind> selected, BrowsingDataApi.Kind kind, boolean checked) {
        if (checked) selected.add(kind);
        else selected.remove(kind);
    }

    private static String formatPeriod(BrowsingDataApi.Period period) {
        switch (period) {
            case LAST_15_MINUTES:
                return "Last 15 minutes";
            case LAST_HOUR:
                return "Last hour";
            case LAST_DAY:
                return "Today";
            case LAST_WEEK:
                return "Last 7 days";
            case FOUR_WEEKS:
                return "Last 4 weeks";
            case ALL_TIME:
                return "All time";
            default:
                return period.name();
        }
    }
}
