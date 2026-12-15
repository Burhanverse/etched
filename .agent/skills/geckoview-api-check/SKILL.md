---
name: geckoview-api-check
description: Use before calling or modifying any org.mozilla.geckoview API in :engine-gecko to verify exact signatures against the pinned AAR.
---

# GeckoView API Check

## Checklist
1. Locate the pinned `geckoview-arm64-v8a-*.aar` in `~/.gradle/caches` and extract/inspect `classes.jar`.
2. Run `javap` on the target class to confirm exact method name, parameter types, return type, and thread/UI constraints.
3. Never guess or copy signatures from memory; keep all `org.mozilla.*` imports strictly inside `:engine-gecko`.
4. Record verified signatures, deviations, and remaining unverified runtime paths in `docs/api-notes.md` with date.
5. Check [unverified-apis.md](references/unverified-apis.md) before assuming runtime behavior.

## Commands
```bash
AAR="$(find ~/.gradle/caches -name 'geckoview-arm64-v8a-*.aar' | head -n1)"
unzip -p "$AAR" classes.jar > /tmp/gv-classes.jar
javap -cp /tmp/gv-classes.jar 'org.mozilla.geckoview.<ClassName>'
```

## Done When
- Exact `javap` signature is confirmed and logged in `docs/api-notes.md`.
- `scripts/guard/check-structure.sh` (`STR-MOZILLA`) and `EtchedBoundaryTest` pass.
