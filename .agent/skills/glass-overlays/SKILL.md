---
name: glass-overlays
description: Use when adding or changing any dialog, popup, menu, sheet, toast, snackbar, tooltip, context menu, or GeckoView prompt in Etched.
---

# Glass Overlays

## Checklist
1. **Use the kit:** Host every overlay inside `EtchedOverlayHost` (`EtchedDialog`, `EtchedSheet`, `EtchedAnchoredMenu`, `EtchedSnackbar`, `EtchedTooltip`, `EtchedChoiceSheet`). Never use platform dialogs, `DropdownMenu`, `PopupMenu`, `Toast`, or `Snackbar.make`.
2. **Register & audit:** Add every overlay kind to `OverlayRegistry.kt`, add an entry to `GlassAuditScreen.kt`, and add a row to `docs/glass-audit.md`.
3. **GeckoView prompts:** Complete every `GeckoResult` **exactly once** on all paths (choice, dismiss, Back, scrim tap, tab close/switch, navigation, `onDestroy`); queue per tab via `WebPromptQueue` and safe-default unimplemented callbacks with `// PLACEHOLDER(RM-XX)`.
4. **Docs & checks:** Update `docs/manual-test.md`, `docs/FEATURES.md`, and `docs/ROADMAP.md` in the same commit. See `docs/ui/overlays.md`.

## Commands
```bash
bash scripts/guard/check-ui.sh
bash scripts/guard/check-all.sh
```

## Done When
- `UI-OVERLAY` and `UI-OVERLAY-STYLE` pass in `check-ui.sh` and `OverlayGuardTest`.
- `OverlayKitTest` and `WebPromptQueueTest` pass; `GlassAuditScreen` renders the overlay cleanly.
