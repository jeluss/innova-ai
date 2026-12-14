---
name: performance-optimization
description: Use when INNOVA Drive is slow or janky — car-screen stutter on the VirtualDisplay surface, Compose recomposition cost, slow "Yakınımda"/fuel/weather loads, app startup, memory/battery, or slow Gradle builds. Measure first, change one thing, measure again.
---
# Performance optimization

## Method (always)
1. Define the scenario and metric (frame time p90, recompositions/sec, cold load ms, startup ms, build s).
2. Baseline in a named environment (container JVM test, Robolectric, phone, DHU, car).
3. One change → re-measure the same way → keep or revert.
4. Report the table: scenario · metric · before · after · environment.

## Car surface (Tier 3) — known user report: "slight stutter" on the CN7
- VirtualDisplay size/dpi: rendering at an unnecessarily high resolution costs fill-rate; follow the dpi rule in
  ARCHITECTURE.md §5 and avoid recreating the display (only on ≥ 8 dpi change).
- Avoid full-screen recomposition from ticking state (clock, speed, progress): read in draw/layout lambdas or leaf composables.
- Images: Coil with target size; no `Palette` extraction on the main thread per frame.
- Check main-thread work in `SurfaceCallback` handlers (touch/scroll translation must be cheap).
- Tools: Compose compiler metrics/reports (`-P plugin:androidx.compose.compiler.plugins.kotlin:reportsDestination=…`,
  via build-logic owner), Layout Inspector recomposition counts, `adb shell dumpsys gfxinfo com.innova.drive framestats`,
  Perfetto/systrace on the phone.

## Data layer
- Prior results (PROGRESS 2026-12-11): Overpass hedged failover 12.8–27 s → 0.4–1.0 s; fuel cold 52.8 s → 6.0 s.
  Keep those patterns: hedging, per-source deadlines, stale-while-revalidate, shared in-flight requests, disk cache.
- Measure with MockWebServer delays in tests + real timings with curl from the container (state the network).

## Startup
- Avoid eager heavy singletons in `InnovaApplication`; lazy `Provider<>`/`Lazy<>` injection; WorkManager instead of
  startup work; Baseline Profiles are a possible follow-up (needs devops + instrumented run — not in CI today).

## Build speed (hand to devops-build-engineer)
- `--max-workers=2` in the container; consider configuration cache and `org.gradle.caching=true` after verifying
  plugin compatibility; never disable tests to speed up CI.

## Never
- "Optimize" the safety timings (30 s hold, 15 s staleness, speed thresholds).
- Trade correctness/no-fake-data for speed (e.g. showing stale prices without the cached flag).

## Validation checklist
- [ ] Before/after numbers in the same environment.
- [ ] Behaviour unchanged (module tests green).
- [ ] On-device claims only from on-device measurements.
