// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.ui.core;

import android.content.Context;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Tier B floating glass bottom pill matching the concept mockups:
 * [Tab Count]  [ (Shield) domain.com  (...) ]  [+]
 * Includes tap equivalents for all swipe gestures (Blueprint §5.1).
 */
public final class FloatingPillBar extends LinearLayout {
    public interface Listener {
        void onOpenTabSwitcher();

        void onOpenUrlBar();

        void onOpenMenu();

        void onNewTab();

        void onSwipeTab(int delta);
    }

    private final TextView mTabCountBadge;
    private final TextView mDomainView;
    private final ImageView mShieldIcon;
    private final View mProgressBar;
    private final FrameLayout mPillFrame;
    private float mDownX;
    private float mDownY;

    public FloatingPillBar(Context context, EtchedTheme theme, Listener listener) {
        super(context);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        int hPad = EtchedUiKit.dp(context, 12);
        int vPad = EtchedUiKit.dp(context, 10);
        setPadding(hPad, vPad, hPad, vPad);

        // Left: Tab switcher button
        GlassSurface tabsBtn = new GlassSurface(context, theme, 16);
        int side = EtchedUiKit.dp(context, 48);
        LinearLayout.LayoutParams tabsLp = new LinearLayout.LayoutParams(side, side);
        tabsBtn.setLayoutParams(tabsLp);
        tabsBtn.setContentDescription("Tabs");
        tabsBtn.setOnClickListener(v -> listener.onOpenTabSwitcher());

        mTabCountBadge = new TextView(context);
        mTabCountBadge.setText("1");
        mTabCountBadge.setTextColor(theme.onSurface);
        mTabCountBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        mTabCountBadge.setTypeface(Typeface.DEFAULT_BOLD);
        mTabCountBadge.setGravity(Gravity.CENTER);
        tabsBtn.addView(mTabCountBadge);
        addView(tabsBtn);

        // Center: Floating glass pill with top progress indicator
        GlassSurface pill = new GlassSurface(context, theme, 24);
        LinearLayout.LayoutParams pillLp =
                new LinearLayout.LayoutParams(0, EtchedUiKit.dp(context, 48), 1f);
        pillLp.setMargins(EtchedUiKit.dp(context, 10), 0, EtchedUiKit.dp(context, 10), 0);
        pill.setLayoutParams(pillLp);
        mPillFrame = pill;

        mProgressBar = new View(context);
        mProgressBar.setBackgroundColor(theme.accent);
        mProgressBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams progLp =
                new FrameLayout.LayoutParams(0, EtchedUiKit.dp(context, 2), Gravity.TOP | Gravity.START);
        pill.addView(mProgressBar, progLp);

        LinearLayout pillInner = new LinearLayout(context);
        pillInner.setOrientation(HORIZONTAL);
        pillInner.setGravity(Gravity.CENTER_VERTICAL);
        pillInner.setPadding(EtchedUiKit.dp(context, 14), 0, EtchedUiKit.dp(context, 4), 0);

        mShieldIcon = new ImageView(context);
        mShieldIcon.setImageDrawable(SolarIcons.SHIELD.tinted(context, theme.accent));
        mShieldIcon.setContentDescription("Privacy protection active");
        int iconSize = EtchedUiKit.dp(context, 18);
        pillInner.addView(mShieldIcon, new LinearLayout.LayoutParams(iconSize, iconSize));

        mDomainView = new TextView(context);
        mDomainView.setText("Search or enter URL");
        mDomainView.setTextColor(theme.onSurface);
        mDomainView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        mDomainView.setSingleLine(true);
        mDomainView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams domainLp =
                new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        domainLp.setMargins(EtchedUiKit.dp(context, 8), 0, EtchedUiKit.dp(context, 4), 0);
        pillInner.addView(mDomainView, domainLp);
        pillInner.setOnClickListener(v -> listener.onOpenUrlBar());

        ImageView menuBtn =
                EtchedUiKit.iconButton(
                        context, SolarIcons.MENU, "More options", theme.onSurface, listener::onOpenMenu);
        pillInner.addView(menuBtn);

        pill.addView(pillInner);
        pill.setOnTouchListener((v, event) -> handlePillTouch(event, listener));
        addView(pill);

        // Right: New Tab button
        GlassSurface addBtn = new GlassSurface(context, theme, 24);
        addBtn.setLayoutParams(new LinearLayout.LayoutParams(side, side));
        addBtn.setContentDescription("New Tab");
        ImageView addIcon = new ImageView(context);
        addIcon.setImageDrawable(SolarIcons.ADD.tinted(context, theme.onSurface));
        int addPad = EtchedUiKit.dp(context, 13);
        addIcon.setPadding(addPad, addPad, addPad, addPad);
        addBtn.addView(addIcon);
        addBtn.setOnClickListener(v -> listener.onNewTab());
        addView(addBtn);
    }

    public void updateState(String urlOrDomain, int tabCount, boolean secure) {
        mDomainView.setText(extractDisplayDomain(urlOrDomain));
        mTabCountBadge.setText(String.valueOf(Math.max(1, tabCount)));
        mShieldIcon.setAlpha(secure ? 1.0f : 0.45f);
    }

    public void updateProgress(boolean loading, float progress) {
        if (!loading || progress >= 1.0f) {
            mProgressBar.setVisibility(View.GONE);
            return;
        }
        mProgressBar.setVisibility(View.VISIBLE);
        int width = mPillFrame.getWidth();
        if (width > 0) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) mProgressBar.getLayoutParams();
            lp.width = Math.max(EtchedUiKit.dp(getContext(), 16), Math.round(width * Math.max(0.05f, progress)));
            mProgressBar.setLayoutParams(lp);
        }
    }

    public static String extractDisplayDomain(String raw) {
        if (raw == null || raw.isEmpty() || "about:blank".equals(raw)) {
            return "Search or enter URL";
        }
        try {
            Uri uri = Uri.parse(raw);
            String host = uri.getHost();
            if (host != null && !host.isEmpty()) {
                return host.startsWith("www.") ? host.substring(4) : host;
            }
        } catch (RuntimeException ignored) {
        }
        return raw;
    }

    private boolean handlePillTouch(MotionEvent event, Listener listener) {
        float threshold = EtchedUiKit.dp(getContext(), 44);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = event.getRawX();
                mDownY = event.getRawY();
                return false;
            case MotionEvent.ACTION_UP:
                float dx = event.getRawX() - mDownX;
                float dy = event.getRawY() - mDownY;
                if (Math.abs(dx) > threshold && Math.abs(dx) > Math.abs(dy)) {
                    listener.onSwipeTab(dx < 0 ? 1 : -1);
                    return true;
                }
                if (dy < -threshold) {
                    listener.onOpenTabSwitcher();
                    return true;
                }
                if (dy > threshold) {
                    listener.onOpenMenu();
                    return true;
                }
                return false;
            default:
                return false;
        }
    }
}
