// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.harness;

import android.app.Activity;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.aeriumbrowser.android.api.AeriumCore;
import com.aeriumbrowser.android.api.OpenMode;
import com.aeriumbrowser.android.api.Slot;
import com.aeriumbrowser.android.api.SurfaceFactory;
import com.aeriumbrowser.android.api.SurfaceHost;
import com.aeriumbrowser.android.api.TabInfo;
import com.etched.browser.ui.EtchedUiProvider;
import com.etched.browser.ui.core.EtchedAppearanceState;
import com.etched.browser.ui.core.EtchedTheme;
import com.etched.browser.ui.core.EtchedUiKit;
import com.etched.browser.ui.core.FloatingPillBar;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Interactive standalone UI harness for testing all 7 Etched slots + FloatingPillBar
 * against FakeAeriumCore without waiting on Chromium builds.
 */
public final class HarnessActivity extends Activity implements SurfaceHost {
    private EtchedUiProvider mProvider;
    private FakeAeriumCore mCore;
    private FrameLayout mSurfaceContainer;
    private final Deque<Slot> mBackStack = new ArrayDeque<>();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mCore = new FakeAeriumCore();
        FakeEtchedExt.install(this);

        mProvider = new EtchedUiProvider();
        mProvider.attachContext(this);
        mProvider.attach(mCore);
        mProvider.appearance().observe(this::renderCurrent);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        // Developer slot & theme switcher bar
        HorizontalScrollView devStrip = new HorizontalScrollView(this);
        devStrip.setHorizontalScrollBarEnabled(false);
        LinearLayout devRow = new LinearLayout(this);
        devRow.setOrientation(LinearLayout.HORIZONTAL);
        devRow.setPadding(
                EtchedUiKit.dp(this, 8),
                EtchedUiKit.dp(this, 8),
                EtchedUiKit.dp(this, 8),
                EtchedUiKit.dp(this, 8));
        devRow.addView(devChip("Browser", () -> {
            mBackStack.clear();
            renderCurrent();
        }));
        devRow.addView(devChip("Dark", () -> {
            EtchedAppearanceState st = mProvider.appearance();
            st.setThemeMode(
                    st.themeMode() == EtchedAppearanceState.ThemeMode.DARK
                            ? EtchedAppearanceState.ThemeMode.LIGHT
                            : EtchedAppearanceState.ThemeMode.DARK);
        }));
        devRow.addView(devChip("Glass", () -> {
            EtchedAppearanceState st = mProvider.appearance();
            st.setGlassEnabled(!st.glassEnabled());
        }));
        for (Slot slot : Slot.values()) {
            devRow.addView(devChip(slot.name(), () -> open(slot)));
        }
        devStrip.addView(devRow);
        root.addView(devStrip);

        mSurfaceContainer = new FrameLayout(this);
        root.addView(
                mSurfaceContainer,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        renderCurrent();
    }

    private void renderCurrent() {
        mSurfaceContainer.removeAllViews();
        if (mBackStack.isEmpty()) {
            mSurfaceContainer.addView(buildBrowserPreview());
            return;
        }
        Slot active = mBackStack.peek();
        SurfaceFactory factory = mProvider.surface(active);
        View view = factory == null ? null : factory.create(this, this);
        if (view != null) {
            mSurfaceContainer.addView(
                    view,
                    new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    private View buildBrowserPreview() {
        EtchedTheme theme = EtchedTheme.resolve(this, mProvider.appearance());
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(theme.background);

        TabInfo current = mCore.tabs().current();
        TextView pageSim = new TextView(this);
        pageSim.setText(
                current != null
                        ? current.title + "\n\n" + current.url
                        : "Etched Browser Preview");
        pageSim.setTextColor(theme.onSurface);
        pageSim.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        pageSim.setGravity(Gravity.CENTER);
        pageSim.setPadding(
                EtchedUiKit.dp(this, 24),
                EtchedUiKit.dp(this, 24),
                EtchedUiKit.dp(this, 24),
                EtchedUiKit.dp(this, 96));
        frame.addView(pageSim);

        FloatingPillBar pill =
                new FloatingPillBar(
                        this,
                        theme,
                        new FloatingPillBar.Listener() {
                            @Override
                            public void onOpenTabSwitcher() {
                                open(Slot.TAB_SWITCHER);
                            }

                            @Override
                            public void onOpenUrlBar() {
                                open(Slot.NEW_TAB);
                            }

                            @Override
                            public void onOpenMenu() {
                                open(Slot.MENU);
                            }

                            @Override
                            public void onNewTab() {
                                mCore.tabs().open("https://duckduckgo.com", OpenMode.FOREGROUND);
                                renderCurrent();
                            }

                            @Override
                            public void onSwipeTab(int delta) {
                                List<TabInfo> list = mCore.tabs().list(false);
                                if (list.size() <= 1 || current == null) return;
                                int idx = 0;
                                for (int i = 0; i < list.size(); i++) {
                                    if (list.get(i).id == current.id) {
                                        idx = i;
                                        break;
                                    }
                                }
                                int next = (idx + delta + list.size()) % list.size();
                                mCore.tabs().select(list.get(next).id);
                                renderCurrent();
                            }
                        });
        int count = mCore.tabs().list(false).size();
        pill.updateState(current != null ? current.url : "duckduckgo.com", count, true);
        pill.updateProgress(current != null && current.loading, current != null ? current.progress : 1f);

        FrameLayout.LayoutParams lp =
                new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM);
        frame.addView(pill, lp);
        return frame;
    }

    private TextView devChip(String label, Runnable onClick) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTextColor(0xFF19181C);
        tv.setBackground(EtchedUiKit.roundedRect(this, 0xFFEAE6EC, 12));
        tv.setPadding(
                EtchedUiKit.dp(this, 10),
                EtchedUiKit.dp(this, 8),
                EtchedUiKit.dp(this, 10),
                EtchedUiKit.dp(this, 8));
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(EtchedUiKit.dp(this, 6));
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> onClick.run());
        return tv;
    }

    @Override
    public AeriumCore core() {
        return mCore;
    }

    @Override
    public int tabId() {
        TabInfo current = mCore.tabs().current();
        return current != null ? current.id : NO_TAB;
    }

    @Override
    public void close() {
        if (!mBackStack.isEmpty()) mBackStack.pop();
        renderCurrent();
    }

    @Override
    public void open(Slot slot) {
        mBackStack.push(slot);
        renderCurrent();
    }

    @Override
    public void showDefault() {
        Toast.makeText(this, "showDefault()", Toast.LENGTH_SHORT).show();
        close();
    }

    @Override
    public void onBackPressed() {
        if (!mBackStack.isEmpty()) {
            close();
        } else {
            super.onBackPressed();
        }
    }
}
