// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.core;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.Nullable;

/**
 * Pure-View UI building blocks matching the rounded-card + badge aesthetic
 * from the Etched concept mockups while enforcing 48dp+ touch targets (RULE-11).
 */
public final class EtchedUiKit {
    private EtchedUiKit() {}

    public static int dp(Context context, float dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable roundedRect(
            Context context, @ColorInt int fill, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(dp(context, radiusDp));
        d.setColor(fill);
        return d;
    }

    public static LinearLayout headerBar(
            Context context,
            EtchedTheme theme,
            String title,
            @Nullable SolarIcons leadingIcon,
            String leadingDesc,
            @Nullable Runnable onLeadingClick,
            @Nullable String trailingText,
            @Nullable Runnable onTrailingClick) {
        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8));

        if (leadingIcon != null && onLeadingClick != null) {
            bar.addView(iconButton(context, leadingIcon, leadingDesc, theme.onSurface, onLeadingClick));
        } else {
            View spacer = new View(context);
            bar.addView(spacer, new LinearLayout.LayoutParams(dp(context, 48), dp(context, 48)));
        }

        TextView tv = new TextView(context);
        tv.setText(title);
        tv.setTextColor(theme.onSurface);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bar.addView(tv, lp);

        if (trailingText != null && onTrailingClick != null) {
            TextView action = new TextView(context);
            action.setText(trailingText);
            action.setTextColor(theme.accent);
            action.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            action.setTypeface(Typeface.DEFAULT_BOLD);
            action.setGravity(Gravity.CENTER);
            action.setMinimumWidth(dp(context, 48));
            action.setMinimumHeight(dp(context, 48));
            action.setPadding(dp(context, 12), 0, dp(context, 12), 0);
            action.setOnClickListener(v -> onTrailingClick.run());
            bar.addView(action);
        } else {
            View spacer = new View(context);
            bar.addView(spacer, new LinearLayout.LayoutParams(dp(context, 48), dp(context, 48)));
        }

        return bar;
    }

    public static ImageView iconButton(
            Context context,
            SolarIcons icon,
            String contentDescription,
            @ColorInt int tint,
            Runnable onClick) {
        ImageView iv = new ImageView(context);
        iv.setImageDrawable(icon.tinted(context, tint));
        iv.setContentDescription(contentDescription);
        int size = dp(context, 48);
        int pad = dp(context, 13);
        iv.setPadding(pad, pad, pad, pad);
        iv.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        iv.setOnClickListener(v -> onClick.run());
        return iv;
    }

    public static TextView sectionLabel(Context context, EtchedTheme theme, String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextColor(theme.onSurfaceMuted);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(dp(context, 20), dp(context, 14), dp(context, 20), dp(context, 6));
        return tv;
    }

    public static LinearLayout cardGroup(Context context, EtchedTheme theme) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundedRect(context, theme.cardSurface, 20));
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(context, 16), dp(context, 4), dp(context, 16), dp(context, 8));
        card.setLayoutParams(lp);
        return card;
    }

    public static View divider(Context context, EtchedTheme theme) {
        View v = new View(context);
        v.setBackgroundColor(theme.dark ? 0x1AFFFFFF : 0x14000000);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.setMargins(dp(context, 58), 0, dp(context, 16), 0);
        v.setLayoutParams(lp);
        return v;
    }

    public static View iconBadge(
            Context context, SolarIcons icon, @ColorInt int badgeColor, String desc) {
        ImageView iv = new ImageView(context);
        iv.setImageDrawable(icon.tinted(context, 0xFFFFFFFF));
        iv.setContentDescription(desc);
        iv.setBackground(roundedRect(context, badgeColor, 9));
        int size = dp(context, 30);
        int pad = dp(context, 6);
        iv.setPadding(pad, pad, pad, pad);
        iv.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return iv;
    }

    public static LinearLayout navigationRow(
            Context context,
            EtchedTheme theme,
            @Nullable SolarIcons icon,
            @ColorInt int badgeColor,
            String title,
            @Nullable String value,
            Runnable onClick) {
        LinearLayout row = baseRow(context);
        if (icon != null) {
            row.addView(iconBadge(context, icon, badgeColor, title));
        }

        TextView titleTv = new TextView(context);
        titleTv.setText(title);
        titleTv.setTextColor(theme.onSurface);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (icon != null) titleLp.setMarginStart(dp(context, 12));
        row.addView(titleTv, titleLp);

        if (value != null && !value.isEmpty()) {
            TextView valueTv = new TextView(context);
            valueTv.setText(value);
            valueTv.setTextColor(theme.onSurfaceMuted);
            valueTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            valueTv.setPadding(dp(context, 8), 0, dp(context, 4), 0);
            row.addView(valueTv);
        }

        ImageView chevron = new ImageView(context);
        chevron.setImageDrawable(SolarIcons.CHEVRON_RIGHT.tinted(context, theme.onSurfaceMuted));
        chevron.setLayoutParams(new LinearLayout.LayoutParams(dp(context, 18), dp(context, 18)));
        row.addView(chevron);

        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    public static LinearLayout toggleRow(
            Context context,
            EtchedTheme theme,
            @Nullable SolarIcons icon,
            @ColorInt int badgeColor,
            String title,
            boolean initialChecked,
            ToggleListener onToggle) {
        LinearLayout row = baseRow(context);
        if (icon != null) {
            row.addView(iconBadge(context, icon, badgeColor, title));
        }

        TextView titleTv = new TextView(context);
        titleTv.setText(title);
        titleTv.setTextColor(theme.onSurface);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        LinearLayout.LayoutParams titleLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (icon != null) titleLp.setMarginStart(dp(context, 12));
        row.addView(titleTv, titleLp);

        Switch sw = new Switch(context);
        sw.setChecked(initialChecked);
        sw.setContentDescription(title);
        sw.setOnCheckedChangeListener((btn, checked) -> onToggle.onChanged(checked));
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    public static TextView primaryButton(
            Context context, EtchedTheme theme, String label, Runnable onClick) {
        TextView btn = new TextView(context);
        btn.setText(label);
        btn.setTextColor(0xFFFFFFFF);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(roundedRect(context, theme.primaryButton, 16));
        btn.setMinimumHeight(dp(context, 52));
        btn.setPadding(dp(context, 20), dp(context, 12), dp(context, 20), dp(context, 12));
        btn.setOnClickListener(v -> onClick.run());
        return btn;
    }

    private static LinearLayout baseRow(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 52));
        row.setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 10));
        return row;
    }

    public interface ToggleListener {
        void onChanged(boolean checked);
    }
}
