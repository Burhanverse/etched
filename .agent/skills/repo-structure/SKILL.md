---
name: repo-structure
description: Use when adding modules, moving files, creating packages, or updating registries in Etched.
---

# Repo Structure

## Checklist
1. Follow module boundaries and package conventions in `docs/STRUCTURE.md` (`:engine-gecko` is the sole owner of `org.mozilla.*`; `:harness` is deprecated — never build or use it).
2. Place files in the package matching their module directory path.
3. Register every new top-level directory in `docs/STRUCTURE.md` (`ALLOW_TOP_DIR: <dir>`).
4. Register every new settings page (`SettingsDestination` + `SETTINGS_INDEX`), menu tile (`COMMAND_SHEET_TILES`), overlay (`EtchedOverlay`), and built-in extension (`BuiltInExtensions.ALL`).
5. Deprecate or move code by updating all callers and `docs/FEATURES.md` in the same commit; one commit per numbered task (`"<area>: <what>"`).

## Commands
```bash
bash scripts/guard/check-structure.sh
```

## Done When
- `check-structure.sh` and `EtchedBoundaryTest` pass with 0 violations.
- `docs/STRUCTURE.md` reflects any new directory or registry.
