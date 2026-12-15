# Etched Repository Rules

## 1. Architecture and Boundaries
- Five active Gradle modules: `:engine-api`, `:engine-gecko`, `:browser`, `:core-ui`, `:app`. **Never build, install, or use `:harness`** — always build and test `:app` directly.
- Only `:engine-gecko` may import `org.mozilla.*`; `EtchedBoundaryTest` enforces this across all other modules.
- `:core-ui` owns UI only and consumes `:engine-api` + `:browser` contracts without engine-specific types.

## 2. Engine
- Never build Gecko from source. Consume Mozilla's published `org.mozilla.geckoview:geckoview-arm64-v8a` **Lite** AAR pinned by exact version in `engine-gecko/build.gradle.kts`.
- Bump on Firefox Stable releases; never fall more than 14 days behind GeckoView Stable security updates.
- Never use Mozilla/Firefox names or logos for Etched branding; state "Built on GeckoView".

## 3. UI
- **Colors:** Use Material You dynamic role names from `EtchedTheme.kt` only (`system_accent1..3`, `system_neutral1..2`); zero hex literals, `Color.White`/`Color.Black`, or per-icon colors outside `EtchedTheme.kt`. `ContrastTest` (text >= 4.5:1, icons >= 3.0:1 across Rose/Teal/Violet light & dark) must pass.
- **Glass:** Every overlay surface stays translucent frosted glass (66–78% tint, soft shadow and tonal contrast, solid `surfaceContainerHigh` fallback for Classic / Battery Saver / `animator_duration_scale == 0`). **All content-overlaying surfaces are Etched overlay-kit overlays (`EtchedOverlayKit`); platform dialogs, popups, toasts, and snackbars are forbidden; any exception requires an `allowlist.txt` entry with a reason, `RM-XX` ID, and user approval.** **Never use outlines or borders (`Modifier.border` or `1dp` rims) on cards, pills, sheets, tiles, docks, or buttons.** Target `SurfaceView` + off-thread downscaled `RenderEffect` snapshot blur.
- **GeckoView Prompts:** Every `GeckoSession.PromptDelegate` `GeckoResult` MUST be completed **exactly once** on every path (user action, dismissal, Back, scrim tap, tab switch/close, navigation, `onDestroy`).
- **Icons:** Solar icons only (`saoudi-h/solar-icons`, CC BY 4.0) — `BoldDuotone` for primary/tile icons, `Outline` for bar/dock controls, and `Broken` for expressive accents, registered in `SolarIcons.kt`.
- **Motion & A11y:** Transform/alpha springs only (`EtchedMotion`); never animate layout or `GeckoView` size; pre-warm/pre-inflate heavy pages; respect `animator_duration_scale == 0`; 48dp minimum touch targets, content descriptions, and TalkBack state semantics on every control.

## 4. Performance
- Shell paints first; start `GeckoEngine` after the first frame (`OnPreDrawListener`).
- Lazy tab restore: open only the selected tab on cold start; restore others on selection.
- Main thread is UI only: disk, SQLite, JSON, asset loading, and bitmap scaling run on `BgExecutors.io` (`StrictMode` active in debug).
- Keep `Trace` sections (`etched.shell`, `etched.engine`, `etched.tab.restore`, `etched.tab.reopen`) and judge smoothness strictly on **release** builds.

## 5. Features and Honesty
- No feature may ship as a visible placeholder without a `ROADMAP.md` ID and an inline `// PLACEHOLDER(RM-XX)` marker.
- Update `docs/FEATURES.md` and `docs/ROADMAP.md` in the same commit as any feature change.
- Never mark an item `Working` without observed code/device evidence; mark unverified runtime paths `unverified on device`.

## 6. Privacy
- Zero telemetry, analytics, sponsored content, or AI wrappers; opt-in crash reports only. Use GeckoView Lite (no Glean).

## 7. Licensing
- License is `GPL-3.0-only` unless explicitly noted in `LICENSES.md`.
- Update `LICENSES.md` and bundled `core-ui/src/main/assets/LICENSES.txt` for every new asset or library; keep Solar Icons (`CC BY 4.0` by 480 Design) and GeckoView (`MPL-2.0`) attributions in the About screen.

## 8. Workflow for Agents
- **Required skills:** Load `.agent/skills/regression-guard/SKILL.md` before touching existing code, `.agent/skills/add-feature/SKILL.md` before adding new features, and `.agent/skills/media-pip/SKILL.md` when touching fullscreen/PiP/background-media, `.agent/skills/downloads/SKILL.md` when touching downloads.
- **Pre-commit gate:** Run `bash scripts/guard/check-all.sh` before every commit; never weaken guard scripts, unit tests, or `scripts/guard/allowlist.txt` without explicit user approval.
- Branch per task; one commit per numbered task (`"<area>: <what>"`). Never push or trigger CI unless told.
- Read only what each task needs; keep final answers concise.
- Build/test command (resource-capped): `nice -n 15 ionice -c 3 ./gradlew <tasks> --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"`.
- Always build, install, and verify `:app` directly (`:app:assembleRelease` / `:app:assembleDebug`). Never build or use `:harness`.
- Record any GeckoView API signature deviations in `docs/api-notes.md`. Ask the user only when blocked.

## 9. Definition of Done
- `:engine-api:test`, `:browser:testDebugUnitTest`, `:core-ui:testDebugUnitTest` (including `ContrastTest` and `EtchedBoundaryTest`), and `:app:assembleRelease` pass.
- `docs/FEATURES.md`, `docs/ROADMAP.md`, and `docs/manual-test.md` are updated and consistent with code.
