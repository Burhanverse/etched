# Etched Performance Log (`perf-log.md`)

Release-build `gfxinfo` measurements (`com.etched.browser`).
Gate enforced by `scripts/guard/perf.sh`: **fail if janky frames % exceeds `1.5x` the latest recorded baseline.**

| Date | Version | Device | Janky % | p90 (ms) | p99 (ms) | Notes |
|---|---|---|---:|---:|---:|---|
| 2026-12-14 | 0.2.0 | 00323662L001973 | 4.60 | 20 | 32 | Baseline after ui-polish (`docs/ui-diagnosis.md`) |
| 2026-12-15 | local | 00323662L001973 | 4.88 | 20 | 129 | Automated perf.sh run |
