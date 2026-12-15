---
name: ui-consistency
description: Use whenever creating or modifying Compose UI, themes, glass surfaces, icons, animations, or settings screens in Etched.
---

# UI Consistency

## Checklist
1. **Colors:** Material You role names from `EtchedTheme.kt` only (`MaterialTheme.colorScheme.*`); zero hex literals or `Color.White`/`Color.Black` outside `EtchedTheme.kt`.
2. **Glass:** Keep 66–78% base tint + `surfaceContainerHigh` (~92%) solid fallback via `GlassSurface`; never render fully transparent.
3. **Zero Outlines:** Never use `Modifier.border`, `BorderStroke`, `1dp` rims, `OutlinedTextField`, or `OutlinedButton`; separate with soft shadow or nothing.
4. **Icons:** Solar icons only (`SolarIcons.kt`: `BoldDuotone` primary, `Outline` bar/dock, `Broken` accents).
5. **Settings Scaffold:** Use `SettingsPageScaffold` (no top banner/search bar icon on subpages; Live Preview only on Appearance).
6. **Motion & A11y:** Transform/alpha springs only (`EtchedMotion`), respect `animator_duration_scale == 0`, 48dp touch targets, content descriptions. See [tokens-and-components.md](references/tokens-and-components.md).

## Commands
```bash
bash scripts/guard/check-ui.sh
JAVA_HOME=/home/aqua/.sdkman/candidates/java/21.0.6-tem nice -n 15 ionice -c 3 ./gradlew :core-ui:testDebugUnitTest --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"
```

## Done When
- `check-ui.sh` and `ContrastTest` pass with 0 violations.
- Verified in `:app` across light/dark and accent seeds (`docs/screens/`).
