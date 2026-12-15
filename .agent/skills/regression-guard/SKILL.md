---
name: regression-guard
description: Use before modifying any existing Etched code or shared component to prevent regressions and preserve existing features.
---

# Regression Guard

## Checklist
1. Identify every feature touched in `docs/FEATURES.md`.
2. Confirm each touched feature has a unit/characterization test or a `docs/manual-test.md` entry; write the characterization test **first** if missing.
3. For shared components, inspect every consumer listed in [blast-radius.md](references/blast-radius.md) and verify them in `:app`.
4. Never remove or silently alter existing behavior without a `docs/ROADMAP.md` ID and explicit user approval.
5. Make the smallest edit; update `docs/manual-test.md` if user-facing behavior changed.

## Commands
```bash
bash scripts/guard/check-all.sh
# Optional with connected device:
bash scripts/guard/check-all.sh --device
```

## Done When
- Characterization/existing tests pass before and after the edit.
- `scripts/guard/check-all.sh` exits 0 with all checks PASS.
- Every shared-component consumer was checked in `:app` (never `:harness`).
