# Etched Overlay Kit (`overlays.md`)

All content-overlaying surfaces in Etched MUST be hosted inside `EtchedOverlayHost` (`core-ui/.../overlays/EtchedOverlayKit.kt`) so they share one snapshot-blur pipeline, scrim, `BackHandler`, and accessibility isolation.

## Primitives & When to Use
- `EtchedDialog`: Centered modal confirmations, site permissions, download prompts, JS alerts/confirms/prompts/auth.
- `EtchedSheet`: Bottom frosted sheets (drag-to-dismiss, single `navigationBarsPadding()`), extension popup frame, extension install prompt.
- `EtchedAnchoredMenu`: Popup menus & long-press context menus inside the activity root (never `DropdownMenu` / `PopupMenu`).
- `EtchedSnackbar`: Transient bottom feedback & Undo/Manage actions (replaces `Toast` and `Snackbar`).
- `EtchedTooltip`: Compact frosted tooltip pill.
- `EtchedChoiceSheet`: Single/multi-select glass bottom sheet (also backs `EtchedPickerSheet`).
- `WebPromptOverlay`: Routes `WebPromptRequest` (`WebPromptQueue`) to `EtchedDialog` / `EtchedChoiceSheet`.

## Rules & Stacking
- Depth 0 uses the shared `OverlayBackdropContext` snapshot blur; stacked overlays (`depth >= 1`) use elevated stronger role tint (`surfaceContainerHigh`) + shadow instead of blurring a blur.
- Register every overlay in `OverlayRegistry` (`core-ui/.../overlays/OverlayRegistry.kt`) and add a preview to `GlassAuditScreen.kt`.
- **Runtime watcher scope:** Etched uses a pure Compose `ComponentActivity` (no `FragmentManager`), so arbitrary `Window`/`Dialog` creation cannot be intercepted reliably without reflection; `scripts/guard/check-ui.sh`, `OverlayGuardTest`, and `GlassAuditScreen` are the primary safety net.
