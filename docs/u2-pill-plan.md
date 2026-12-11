# U2 Research: Floating Pill Overlay on Chromium 160.0.8195.35

All Chromium paths and symbols below are **verified** at tag `160.0.8195.35` (`chromium.googlesource.com`). Fork patches are **verified** on `burhancodes/aerium-browser-core` (`etched-ci`).

## 1. Verified Layout, Controls & Viewport Sizing

- `chrome/android/java/res_app/layout/main.xml`:
  - `@+id/coordinator` (`CoordinatorLayoutForPointer`, L24–28) hosts `compositor_view_holder` (L30), `control_container_stub` (L143), `actor_overlay_stub` (L151), `floating_pill_container_stub` (L163, existing floating-pill layer in Chromium sitting above controls and below snackbars/hub), `bottom_container` (L171), `bottom_app_bar_container_stub` (L177), and `tab_switcher_view_holder_stub` (L185).
- `chrome/android/java/src/org/chromium/chrome/browser/compositor/CompositorViewHolder.java`:
  - `updateWebContentsSize(@Nullable Tab)` (L1306–1471) computes `webContentsHeight = height - (controlsInsets + webContentsHeightInset)` (L1348–1365), where `controlsInsets` comes from `mBrowserControlsManager.getTopControlsHeight()/MinHeight()` and `getBottomControlsHeight()/MinHeight()`, then calls `webContents.setSize(webContentsWidth, webContentsHeight)` (L1445, L1467).
  - Invoked by `onBottomControlsHeightChanged(int, int)` (L1649) and `onTopControlsHeightChanged(int, int)` (L1658).
- `chrome/android/java/src/org/chromium/chrome/browser/fullscreen/BrowserControlsManager.java`:
  - `setBottomControlsHeight(int, int)` (L516), `setTopControlsHeight(int, int)` (L585), and `setControlsPosition(...)` (L759) update `mTopControlsHeight` / `mBottomControlsHeight` and notify `mControlsObservers`.
- `chrome/android/java/src/org/chromium/chrome/browser/toolbar/ToolbarManager.java`:
  - Owns `mControlContainer` (`ToolbarControlContainer`, L344), `mBottomControlsStacker` (L431), and `mToolbarPositionController` (L548).
- `chrome/browser/ui/android/toolbar/java/src/org/chromium/chrome/browser/toolbar/top/ToolbarControlContainer.java`:
  - Extends `OptimizedFrameLayout` (L98); exposes `getView()` (L226), `mutateLayoutParams()` (L370), and `onTouchEvent(MotionEvent)` (L1285).
- `chrome/browser/ui/android/toolbar/java/src/org/chromium/chrome/browser/toolbar/ToolbarPositionController.java`:
  - `updateCurrentPosition(boolean)` (L577) sets `mControlContainer.getView().setVisibility(...)` (L653), pushes `mBrowserControlsSizer.setControlsPosition(...)` (L656), and mutates `mControlContainer` layout params (L685).
- `chrome/android/java/src/org/chromium/chrome/browser/tabbed_mode/TabbedRootUiCoordinator.java`:
  - Binds `mCoordinator = mActivity.findViewById(R.id.coordinator)` (L1325) and wires `mBottomControlsStacker` / `CompositorViewHolder`.

### Fork Patches (`burhancodes/aerium-browser-core` @ `etched-ci`)
- `patches/0014-Keep-the-phone-layout-for-the-omnibox-and-accessibil.patch`: updates accessibility checks in `TabStateBrowserControlsVisibilityDelegate.java` and `SnackbarManager.java`, disables magic stack default in `HomeModulesConfigManager.java`, and sets `is_desktop_android = false` in omnibox C++; does **not** alter toolbar layout or viewport sizing.
- `patches/0020-Host-the-Aerium-menu.patch`: intercepts `AppMenuHandlerImpl.java` via `AppMenuSheet.Presenter` and attaches `MenuSurface` in `TabbedAppMenuPropertiesDelegate.java`. Pill menu taps can trigger `AppMenuHandler` directly.
- `patches/0033-Open-the-tab-switcher-when-its-animation-falls-back.patch`: defers `mHubContainerView.removeView(...)` in `ShrinkExpandHubLayoutAnimatorProvider.java` when `isInLayout()`; does **not** touch browser controls.

## 2. Can an Overlay Float Without Resizing the Viewport?

- **YES (verified from `CompositorViewHolder.java` & `main.xml`):** `CompositorViewHolder.updateWebContentsSize` only subtracts `BrowserControlsManager` top/bottom heights and `mApplicationBottomInsetSupplier` insets — it does **not** measure arbitrary children of `R.id.coordinator`. Mounting a `bottom|center_horizontal` `FrameLayout` inside `R.id.coordinator` (same z-band as `floating_pill_container_stub`, before `bottom_container` and `tab_switcher_view_holder_stub`) floats over web content without changing `webContents.setSize(...)`.

## 3. Smallest Patch Design (Tier B Floating Pill)

- **Chromium files touched (~25 lines total):**
  1. `chrome/android/java/res_app/layout/main.xml` (+6 lines): add `<FrameLayout android:id="@+id/etched_pill_host" android:layout_width="match_parent" android:layout_height="wrap_content" android:layout_gravity="bottom|center_horizontal" />` after `floating_pill_container_stub`, before `bottom_container`.
  2. `chrome/android/java/src/org/chromium/chrome/browser/tabbed_mode/TabbedRootUiCoordinator.java` (+10 lines): after toolbar init, invoke `EtchedPillHost.attach(...)` passing `mActivity`, `mCoordinator`, `mToolbarManager`, `mBrowserControlsManager`, and `mLayoutStateProviderOneShotSupplier`.
  3. `chrome/browser/ui/android/toolbar/java/src/org/chromium/chrome/browser/toolbar/ToolbarPositionController.java` (+8 lines): when Etched pill mode is active and omnibox/find-in-page are unfocused, keep `mControlContainer` hidden (`View.INVISIBLE` or `GONE`) and pass `0` for top/bottom control heights in `setControlsPosition(...)`.
- **Etched bridge file (in `engine/bridge/`, 0 Chromium rebase surface):**
  - `EtchedPillHost.java`: resolves `UiProvider` via `AeriumUi.get()`, builds the pill `View` (via an additive `api-ext` pill factory), mounts it in `etched_pill_host`, hides it in Hub/TabSwitcher/fullscreen/omnibox-focus, and routes taps to `ToolbarManager.setUrlBarFocus`, `AppMenuHandler`, and Hub.
- **Rebase risk per Chromium bump:**
  - `main.xml` & `TabbedRootUiCoordinator.java`: **Low** (additive 1-block hooks).
  - `ToolbarPositionController.java`: **Medium** (active upstream churn around bottom-toolbar & edge-to-edge animations).

## 4. Remaining `[UNVERIFIED]` Items

- `[UNVERIFIED]` Whether `ToolbarControlContainer` bitmap capture (`setReadyForBitmapCapture`) or `BrowserControlsManager` asserts/blanks when both top and bottom control heights are `0` at startup.
- `[UNVERIFIED]` Whether `BottomContainer` snackbars/messages need extra bottom margin to clear `etched_pill_host`.
- `[UNVERIFIED]` Edge-to-edge system navigation bar + IME inset behavior (`WindowInsetsCompat`) on `etched_pill_host`.
- `[UNVERIFIED]` Visual transition when tapping the pill to focus Chromium's stock omnibox (`ToolbarManager.setUrlBarFocus`) without flicker or viewport jump.
- `[UNVERIFIED]` Interaction with `TabStateBrowserControlsVisibilityDelegate` (patch `0014`) under accessibility services and fullscreen video.
