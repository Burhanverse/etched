# Etched Repository Rules (v4, GeckoView)

1. **RULE-01** Etched never builds Gecko from source. Engine = Mozilla's published `geckoview` artifact, pinned by version.
2. **RULE-02** `:core-ui`, `:app`, `:browser`, and `:engine-api` must not import `org.mozilla.*`. Only `:engine-gecko` may. `EtchedBoundaryTest` enforces this.
3. **RULE-03** Main thread is UI only. Disk, JSON, and bitmap work run on background executors. StrictMode is enabled in debug.
4. **RULE-04** No sponsored content, promos, or telemetry beyond opt-in crash reports. No AI wrappers. Use GeckoView **Lite** (no Glean).
5. **RULE-05** Material You + Material Design 3 Expressive + Haze glass: no hard-coded surface/text colors; every glass surface has a solid fallback.
6. **RULE-06** Solar icons (`BoldDuotone` variant from `saoudi-h/solar-icons`) only, typed registry.
7. **RULE-07** Never use Mozilla/Firefox names or logos for Etched's own branding. Say "Built on GeckoView".
8. **RULE-08** Never be more than 14 days behind GeckoView Stable's security releases.
9. **RULE-09** Accessibility: content descriptions, 48dp targets, ≥4.5:1 contrast.
10. **RULE-10** Record notable performance timings in `docs/perf-log.md` once tuning starts.
