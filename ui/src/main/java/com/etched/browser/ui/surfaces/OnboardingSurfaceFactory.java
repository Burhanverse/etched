// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.surfaces;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.aeriumbrowser.android.api.Slot;
import com.aeriumbrowser.android.api.SurfaceFactory;
import com.aeriumbrowser.android.api.SurfaceHost;
import com.etched.browser.ui.R;
import com.etched.browser.ui.core.EtchedAppearanceState;
import com.etched.browser.ui.core.EtchedTheme;
import com.etched.browser.ui.core.EtchedUiKit;
import com.etched.browser.ui.core.SolarIcons;

/**
 * 4-step Onboarding flow inspired by the concept mockups (Slot.ONBOARDING).
 * Excludes telemetry toggles per RULE-04.
 */
public final class OnboardingSurfaceFactory implements SurfaceFactory {
    private final EtchedAppearanceState mAppearance;

    public OnboardingSurfaceFactory(EtchedAppearanceState appearance) {
        mAppearance = appearance;
    }

    @Override
    public View create(Context context, SurfaceHost host) {
        FrameLayout root = new FrameLayout(context);
        final int[] step = {0};
        render(context, host, root, step);
        return root;
    }

    private void render(Context context, SurfaceHost host, FrameLayout root, int[] step) {
        root.removeAllViews();
        EtchedTheme theme = EtchedTheme.resolve(context, mAppearance);
        root.setBackgroundColor(theme.background);

        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(
                EtchedUiKit.dp(context, 20),
                EtchedUiKit.dp(context, 32),
                EtchedUiKit.dp(context, 20),
                EtchedUiKit.dp(context, 24));

        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER);

        switch (step[0]) {
            case 0: {
                ImageView logo = new ImageView(context);
                logo.setImageResource(R.drawable.ic_etched_logo);
                logo.setContentDescription("Etched logo");
                body.addView(
                        logo,
                        new LinearLayout.LayoutParams(
                                EtchedUiKit.dp(context, 84), EtchedUiKit.dp(context, 84)));
                body.addView(headline(context, theme, "Meet your new\nfavorite browser"));
                body.addView(subtitle(context, theme, "Fast, frosted-glass Android browsing with extensions."));
                break;
            }
            case 1: {
                LinearLayout card = EtchedUiKit.cardGroup(context, theme);
                card.addView(
                        EtchedUiKit.navigationRow(
                                context,
                                theme,
                                SolarIcons.SHIELD,
                                0xFF3DA678,
                                "Core Privacy Presets Active",
                                null,
                                () -> {}));
                card.addView(EtchedUiKit.divider(context, theme));
                card.addView(
                        EtchedUiKit.navigationRow(
                                context,
                                theme,
                                SolarIcons.EXTENSIONS,
                                0xFF4F88B8,
                                "Extensions Ready (uBlock Origin)",
                                null,
                                () -> host.open(Slot.SETTINGS)));
                body.addView(card);
                body.addView(headline(context, theme, "Built for privacy\nand extensions"));
                body.addView(
                        subtitle(
                                context,
                                theme,
                                "Install uBlock Origin or Chrome Web Store extensions directly."));
                break;
            }
            case 2: {
                body.addView(headline(context, theme, "Make Etched your\ndefault browser"));
                body.addView(subtitle(context, theme, "Open links from other apps in Etched."));
                LinearLayout card = EtchedUiKit.cardGroup(context, theme);
                card.addView(
                        EtchedUiKit.navigationRow(
                                context,
                                theme,
                                SolarIcons.GLOBE,
                                0xFF4F88B8,
                                "1. Tap \"Set as Default Browser\"",
                                null,
                                () -> openDefaultBrowserSettings(context)));
                card.addView(EtchedUiKit.divider(context, theme));
                card.addView(
                        EtchedUiKit.navigationRow(
                                context,
                                theme,
                                SolarIcons.CHECK,
                                0xFF3DA678,
                                "2. Select Etched",
                                null,
                                () -> openDefaultBrowserSettings(context)));
                body.addView(card);
                break;
            }
            default: {
                LinearLayout card = EtchedUiKit.cardGroup(context, theme);
                String[] tips = {
                    "Tap + to open a new tab.",
                    "Swipe the pill left or right to switch tabs.",
                    "Swipe up on the pill to open Tabs.",
                    "Old tabs archive automatically."
                };
                for (int i = 0; i < tips.length; i++) {
                    card.addView(
                            EtchedUiKit.navigationRow(
                                    context, theme, SolarIcons.INFO, 0xFF6B77BA, tips[i], null, () -> {}));
                    if (i < tips.length - 1) card.addView(EtchedUiKit.divider(context, theme));
                }
                body.addView(card);
                body.addView(headline(context, theme, "You're all set!"));
                body.addView(subtitle(context, theme, "Happy browsing."));
                break;
            }
        }

        layout.addView(
                body,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        String btnText =
                step[0] == 0
                        ? "Get Started"
                        : (step[0] < 3 ? "Continue" : "Start Browsing");
        layout.addView(
                EtchedUiKit.primaryButton(
                        context,
                        theme,
                        btnText,
                        () -> {
                            if (step[0] < 3) {
                                step[0]++;
                                render(context, host, root, step);
                            } else {
                                host.close();
                            }
                        }));

        if (step[0] == 2) {
            TextView skip = new TextView(context);
            skip.setText("Maybe Later");
            skip.setTextColor(theme.onSurfaceMuted);
            skip.setGravity(Gravity.CENTER);
            skip.setMinimumHeight(EtchedUiKit.dp(context, 48));
            skip.setOnClickListener(
                    v -> {
                        step[0]++;
                        render(context, host, root, step);
                    });
            layout.addView(skip);
        }

        root.addView(layout);
    }

    private static void openDefaultBrowserSettings(Context context) {
        Intent intent = new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (intent.resolveActivity(context.getPackageManager()) != null) {
            context.startActivity(intent);
        }
    }

    private static TextView headline(Context context, EtchedTheme theme, String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextColor(theme.onSurface);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, EtchedUiKit.dp(context, 20), 0, EtchedUiKit.dp(context, 8));
        return tv;
    }

    private static TextView subtitle(Context context, EtchedTheme theme, String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextColor(theme.onSurfaceMuted);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, 0, 0, EtchedUiKit.dp(context, 16));
        return tv;
    }
}
