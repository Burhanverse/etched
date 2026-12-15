# Etched Guard Baseline (`guard-baseline.md`)

Baseline run of `scripts/guard/check-ui.sh`, `check-structure.sh`, and `check-docs.sh` with an empty allowlist on branch `repo-guardrails` (commit `aa2cd15`).

## Summary Counts by Rule
| Script / Rule ID | Count | Disposition |
|---|---:|---|
| `UI-COLOR` | 1 | Tracked (`RM-24`) — decision needed: OLED `Color.Black` vs `colorScheme.scrim` |
| `UI-OUTLINE` | 10 | Tracked (`RM-23`) — replace 8 `OutlinedTextField`s (+ 2 imports) with borderless tonal `BasicTextField` |
| `UI-ICON` | 4 | Allowlisted (`PERM-LOGO`) — Etched app brand mark `R.drawable.ic_etched_logo` |
| `UI-LAYOUT-ANIM` | 0 | Clean |
| `UI-HOT-ALLOC` | 0 | Clean |
| `UI-TEXTURE-VIEW` | 0 | Clean |
| `UI-OVERLAY` | 0 | Clean (`glass-overlays` — all offenders migrated; system-exempt documented in `docs/glass-audit.md`) |
| `UI-OVERLAY-STYLE` | 0 | Clean |
| `STR-*` | 0 | Clean |
| `DOC-*` | 0 | Clean |
| **Total** | **15** | **0 auto-fixed · 11 tracked in `ROADMAP.md` · 4 permanent brand-mark allowlist** |

## Violation Table
| Rule ID | File:Line | Severity | Proposed Fix | Roadmap ID |
|---|---|---|---|---|
| `UI-COLOR` | `core-ui/.../components/PipVideoOverlay.kt:39` | Low | Replace `Color.Black` with `MaterialTheme.colorScheme.scrim` or keep as intentional video letterbox | `RM-24` |
| `UI-OUTLINE` | `core-ui/.../screens/CommandSheet.kt:40,381,490,499,538,798` | Medium | Replace 5 `OutlinedTextField`s (+ import) with borderless tonal `BasicTextField` | `RM-23` |
| `UI-OUTLINE` | `core-ui/.../screens/SettingsScreen.kt:29,910,1140,1148` | Medium | Replace 3 `OutlinedTextField`s (+ import) with borderless tonal `BasicTextField` | `RM-23` |
| `UI-ICON` | `core-ui/.../screens/AboutScreen.kt:115` | Info | Intentional Etched brand logo (`R.drawable.ic_etched_logo`) | `PERM-LOGO` |
| `UI-ICON` | `core-ui/.../screens/SecondaryScreens.kt:152,575` | Info | Intentional Etched brand logo (`R.drawable.ic_etched_logo`) | `PERM-LOGO` |
| `UI-ICON` | `core-ui/.../screens/SettingsScreen.kt:444` | Info | Intentional Etched brand logo (`R.drawable.ic_etched_logo`) | `PERM-LOGO` |
