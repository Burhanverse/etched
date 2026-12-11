// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.harness;

import android.app.Activity;
import android.graphics.Bitmap;

import androidx.annotation.Nullable;

import com.aeriumbrowser.android.api.ActionsApi;
import com.aeriumbrowser.android.api.AeriumCore;
import com.aeriumbrowser.android.api.BrowsingDataApi;
import com.aeriumbrowser.android.api.CoreSettings;
import com.aeriumbrowser.android.api.ExtensionInfo;
import com.aeriumbrowser.android.api.ExtensionsApi;
import com.aeriumbrowser.android.api.NavigationApi;
import com.aeriumbrowser.android.api.OpenMode;
import com.aeriumbrowser.android.api.PrefsApi;
import com.aeriumbrowser.android.api.Setting;
import com.aeriumbrowser.android.api.SettingsApi;
import com.aeriumbrowser.android.api.SiteUsage;
import com.aeriumbrowser.android.api.SitesApi;
import com.aeriumbrowser.android.api.Subscription;
import com.aeriumbrowser.android.api.TabInfo;
import com.aeriumbrowser.android.api.TabsApi;
import com.aeriumbrowser.android.api.WebAppInfo;
import com.aeriumbrowser.android.api.WebAppsApi;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * In-memory fake implementation of {@link AeriumCore} for fast UI harness iteration.
 */
public final class FakeAeriumCore implements AeriumCore {
    private final FakeSettings mSettings = new FakeSettings();
    private final FakeTabs mTabs = new FakeTabs();
    private final FakeNavigation mNavigation = new FakeNavigation();
    private final FakeBrowsingData mBrowsingData = new FakeBrowsingData();
    private final FakeExtensions mExtensions = new FakeExtensions();
    private final FakeSites mSites = new FakeSites();
    private final FakePrefs mPrefs = new FakePrefs();
    private final FakeActions mActions = new FakeActions();
    private final FakeWebApps mWebApps = new FakeWebApps();

    public FakeAeriumCore() {
        mSettings.set(CoreSettings.SEARCH_SUGGESTIONS, true);
        mSettings.set(CoreSettings.CLOSE_TABS_ON_EXIT, false);
        mSettings.set(CoreSettings.EXTERNAL_LINKS_IN_AEROGEL, false);
        mSettings.set(CoreSettings.WEBRTC_POLICY, CoreSettings.WEBRTC_PUBLIC_INTERFACE);
        mSettings.set(CoreSettings.REFERRER_POLICY, CoreSettings.REFERRER_ORIGIN);
    }

    @Override
    public int apiVersion() {
        return VERSION;
    }

    @Override
    public SettingsApi settings() {
        return mSettings;
    }

    @Override
    public TabsApi tabs() {
        return mTabs;
    }

    @Override
    public NavigationApi navigation() {
        return mNavigation;
    }

    @Override
    public BrowsingDataApi browsingData() {
        return mBrowsingData;
    }

    @Override
    public ExtensionsApi extensions() {
        return mExtensions;
    }

    @Override
    public SitesApi sites() {
        return mSites;
    }

    @Override
    public PrefsApi prefs() {
        return mPrefs;
    }

    @Override
    public ActionsApi actions() {
        return mActions;
    }

    @Override
    public WebAppsApi webApps() {
        return mWebApps;
    }

    private static final class FakeSettings implements SettingsApi {
        private final Map<String, Object> mValues = new HashMap<>();

        @SuppressWarnings("unchecked")
        @Override
        public <T> T get(Setting<T> setting) {
            Object val = mValues.get(setting.key);
            if (val != null) return (T) val;
            if (setting.type == Boolean.class) return (T) Boolean.FALSE;
            if (setting.type == Integer.class) return (T) Integer.valueOf(0);
            if (setting.type == String.class) return (T) "";
            return null;
        }

        @Override
        public <T> void set(Setting<T> setting, T value) {
            mValues.put(setting.key, value);
        }

        @Override
        public Subscription observe(Setting<?> setting, Runnable onChange) {
            return () -> {};
        }
    }

    private final class FakeTabs implements TabsApi {
        private final List<TabInfo> mTabList = new ArrayList<>();
        private final List<Observer> mObservers = new CopyOnWriteArrayList<>();
        private int mNextId = 10;
        private int mCurrentId = 1;

        FakeTabs() {
            mTabList.add(
                    new TabInfo(
                            1,
                            "https://duckduckgo.com/?q=etched+browser",
                            "Etched Browser — DuckDuckGo",
                            false,
                            false,
                            1f,
                            true,
                            false,
                            false));
            mTabList.add(
                    new TabInfo(
                            2,
                            "https://github.com/aerium-browser/aerium-browser-core",
                            "aerium-browser-core",
                            false,
                            false,
                            1f,
                            false,
                            false,
                            false));
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public List<TabInfo> list(boolean aerogel) {
            List<TabInfo> out = new ArrayList<>();
            for (TabInfo t : mTabList) {
                if (t.aerogel == aerogel) out.add(t);
            }
            return out;
        }

        @Override
        public List<TabInfo> listAll(boolean aerogel) {
            return list(aerogel);
        }

        @Override
        public List<TabInfo> list(Activity window) {
            return new ArrayList<>(mTabList);
        }

        @Override
        public @Nullable TabInfo current() {
            return get(mCurrentId);
        }

        @Override
        public @Nullable TabInfo current(Activity window) {
            return current();
        }

        @Override
        public @Nullable TabInfo get(int tabId) {
            for (TabInfo t : mTabList) {
                if (t.id == tabId) return t;
            }
            return mTabList.isEmpty() ? null : mTabList.get(0);
        }

        @Override
        public int open(String url, OpenMode mode) {
            int id = mNextId++;
            boolean priv = mode == OpenMode.AEROGEL;
            TabInfo created =
                    new TabInfo(id, url, url, priv, false, 1f, false, false, false);
            mTabList.add(created);
            if (mode != OpenMode.BACKGROUND) mCurrentId = id;
            for (Observer o : mObservers) o.onTabAdded(created);
            return id;
        }

        @Override
        public void launch(String url) {
            open(url, OpenMode.FOREGROUND);
        }

        @Override
        public void select(int tabId) {
            mCurrentId = tabId;
            TabInfo cur = current();
            for (Observer o : mObservers) o.onCurrentTabChanged(cur);
        }

        @Override
        public void close(int tabId, boolean remember) {
            mTabList.removeIf(t -> t.id == tabId);
            if (mCurrentId == tabId && !mTabList.isEmpty()) {
                mCurrentId = mTabList.get(0).id;
            }
            for (Observer o : mObservers) o.onTabRemoved(tabId);
        }

        @Override
        public void closeAll(boolean aerogel, boolean remember) {
            mTabList.removeIf(t -> t.aerogel == aerogel);
            for (Observer o : mObservers) o.onTabListChanged();
        }

        @Override
        public void move(Activity window, int tabId, int index) {}

        @Override
        public void setDesktopSite(int tabId, boolean desktopSite) {
            for (int i = 0; i < mTabList.size(); i++) {
                TabInfo t = mTabList.get(i);
                if (t.id == tabId) {
                    mTabList.set(
                            i,
                            new TabInfo(
                                    t.id,
                                    t.url,
                                    t.title,
                                    t.aerogel,
                                    t.loading,
                                    t.progress,
                                    t.canGoBack,
                                    t.canGoForward,
                                    desktopSite));
                    break;
                }
            }
        }

        @Override
        public @Nullable Bitmap favicon(int tabId) {
            return null;
        }

        @Override
        public Subscription observe(Observer observer) {
            mObservers.add(observer);
            return () -> mObservers.remove(observer);
        }

        @Override
        public Subscription observe(Activity window, Observer observer) {
            return observe(observer);
        }
    }

    private final class FakeNavigation implements NavigationApi {
        @Override
        public void load(int tabId, String url) {}

        @Override
        public void back(int tabId) {}

        @Override
        public void forward(int tabId) {}

        @Override
        public void reload(int tabId) {}

        @Override
        public void stop(int tabId) {}
    }

    private static final class FakeBrowsingData implements BrowsingDataApi {
        @Override
        public void clear(
                Set<Kind> kinds, Period period, Set<String> keepDomains, Runnable done) {
            if (done != null) done.run();
        }
    }

    private static final class FakeExtensions implements ExtensionsApi {
        private final List<ExtensionInfo> mList = new ArrayList<>();

        FakeExtensions() {
            mList.add(
                    new ExtensionInfo(
                            "cjpalhdlnbpafiamejdnhcphjbkeiagm",
                            "uBlock Origin",
                            "1.61.2",
                            true,
                            true,
                            true,
                            true));
            mList.add(
                    new ExtensionInfo(
                            "eimadpbcbfnmbkopoojfekhnkhdbieeh",
                            "Dark Reader",
                            "4.9.96",
                            false,
                            false,
                            false,
                            true));
        }

        @Override
        public List<ExtensionInfo> list() {
            return new ArrayList<>(mList);
        }

        @Override
        public void setEnabled(String id, boolean enabled) {
            for (int i = 0; i < mList.size(); i++) {
                ExtensionInfo e = mList.get(i);
                if (e.id.equals(id)) {
                    mList.set(
                            i,
                            new ExtensionInfo(
                                    e.id,
                                    e.name,
                                    e.version,
                                    enabled,
                                    e.allowedInAerogel,
                                    e.pinned,
                                    e.hasOptions));
                }
            }
        }

        @Override
        public void setAllowedInAerogel(String id, boolean allowed) {}

        @Override
        public void setPinned(String id, boolean pinned) {}

        @Override
        public void remove(String id) {
            mList.removeIf(e -> e.id.equals(id));
        }

        @Override
        public void openOptions(String id) {}

        @Override
        public boolean openPopup(Activity activity, String id) {
            return false;
        }

        @Override
        public void install(Activity activity, File file, Consumer<Integer> done) {
            if (done != null) done.accept(INSTALLED);
        }

        @Override
        public Subscription observe(Runnable onChange) {
            return () -> {};
        }
    }

    private static final class FakeSites implements SitesApi {
        private final Map<Permission, Boolean> mPerms = new EnumMap<>(Permission.class);

        FakeSites() {
            mPerms.put(Permission.JAVASCRIPT, true);
            mPerms.put(Permission.COOKIES, true);
            mPerms.put(Permission.POPUPS, false);
            mPerms.put(Permission.SOUND, true);
        }

        @Override
        public boolean isSecure(int tabId) {
            return true;
        }

        @Override
        public @Nullable String registrableDomain(String host) {
            return host;
        }

        @Override
        public void usage(int tabId, Consumer<SiteUsage> result) {
            if (result != null) result.accept(new SiteUsage(4, 184_320L, 2));
        }

        @Override
        public void clearData(int tabId, Runnable done) {
            if (done != null) done.run();
        }

        @Override
        public boolean isAllowed(int tabId, Permission permission) {
            Boolean v = mPerms.get(permission);
            return v != null && v;
        }

        @Override
        public void setAllowed(int tabId, Permission permission, boolean allowed) {
            mPerms.put(permission, allowed);
        }

        @Override
        public void icon(int tabId, int sizePx, Consumer<Bitmap> result) {
            if (result != null) result.accept(null);
        }

        @Override
        public void openSettings(int tabId) {}
    }

    private static final class FakePrefs implements PrefsApi {
        private final Map<String, Object> mMap = new HashMap<>();

        @Override
        public boolean getBoolean(String name) {
            Object v = mMap.get(name);
            return v instanceof Boolean && (Boolean) v;
        }

        @Override
        public void setBoolean(String name, boolean value) {
            mMap.put(name, value);
        }

        @Override
        public int getInteger(String name) {
            Object v = mMap.get(name);
            return v instanceof Integer ? (Integer) v : 0;
        }

        @Override
        public void setInteger(String name, int value) {
            mMap.put(name, value);
        }

        @Override
        public String getString(String name) {
            Object v = mMap.get(name);
            return v instanceof String ? (String) v : "";
        }

        @Override
        public void setString(String name, String value) {
            mMap.put(name, value);
        }

        @Override
        public Subscription observe(String name, Runnable onChange) {
            return () -> {};
        }
    }

    private static final class FakeActions implements ActionsApi {
        @Override
        public boolean run(Activity activity, int actionId) {
            return true;
        }
    }

    private static final class FakeWebApps implements WebAppsApi {
        @Override
        public List<WebAppInfo> list() {
            return Collections.emptyList();
        }

        @Override
        public boolean launch(String id) {
            return false;
        }

        @Override
        public @Nullable String findForUrl(String url) {
            return null;
        }

        @Override
        public boolean open(String id, String url) {
            return false;
        }

        @Override
        public void remove(String id) {}
    }
}
