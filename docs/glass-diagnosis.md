# Glass Regression Diagnosis (`docs/glass-diagnosis.md`)

1. **`capturePixels()` null/failure/pre-clear — CONFIRMED**
   - `MainActivity.kt:712-715`: `overlaySnapshot = null` is cleared before `engine.captureVisiblePixels`; if `capturePixels()` returns `null` (tab switch, detached `SurfaceView`), no retry runs and the sheet opens without a backdrop.
   - `MainActivity.kt:438,679,684`: `pillBackdropSnapshot` is cleared on new-tab/blank and drops `null` captures with no retry.

2. **Bitmap lifecycle / recycling — CONFIRMED**
   - `MainActivity.kt:688-693`: source bitmap is recycled immediately after scaling while old snapshots are swapped without double-buffered delayed recycling or `recycledCount` tracking.

3. **RenderEffect / Haze layer loss on attach/detach/compositing — CONFIRMED**
   - `GlassSurface.kt:189-209`: `.hazeEffect()` is placed on a `Box` with no base `.background()` underneath; if the Haze source is detached/lost, the `Box` renders fully transparent.
   - `CommandSheet.kt:265-272`: `CompositingStrategy.Offscreen` toggles on/off during spring/drag animation over the blur layer.

4. **Tint alpha / reduce-transparency staleness — CONFIRMED**
   - `GlassSurface.kt:146-148`: `remember(glassEnabled)` caches `isReduceTransparencyOrPowerSave(context)` and never refreshes on power-saver or config changes.
   - `GlassSurface.kt:190-192,211-213`: tint alpha is clamped down to `0.58f`/`0.60f` (below 66–78%); `SnapshotBlurBackdrop` (`GlassSurface.kt:351-395`) draws nothing when `blurFullScreen = false` and `imageBitmap == null`.

5. **Pill blur delay & full-viewport blur cost — CONFIRMED**
   - `MainActivity.kt:674-699`: captures and scales the full viewport (1/4) instead of only the pill strip (1/8), triggered on touch-up (`180ms`) rather than scroll-idle (`150ms`) or pre-reveal.
   - `GlassSurface.kt:227-238`: each of the 4 pills renders and blurs a full-screen `Image` with `posInRoot` initially `Offset.Zero` on first frame.

6. **Config / `uiMode` / wallpaper staleness — CONFIRMED**
   - `MainActivity.kt:716-719`: `onConfigurationChanged` only bumps `themeRefreshTick` without invalidating or re-capturing backdrop bitmaps or re-evaluating power-saver state.
