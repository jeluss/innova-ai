---
name: systematic-debugging
description: Use when something in INNOVA Drive is broken or behaves unexpectedly — failing build/test, crash, ANR, car-screen layout or stutter issue, a data source returning nothing, or a user report from the real car/phone. Enforces reproduce → isolate → hypothesise → verify → fix → regression test, with no guess-fixes.
---
# Systematic debugging

Never change code before you can state the cause and point to evidence.

## Workflow
1. **Capture the report precisely**: what, where (phone / DHU / real car — which APK #), expected vs actual, frequency.
   User reports from the car (e.g. PROGRESS "did not fit, slight stutter") are evidence; don't reinterpret them.
2. **Reproduce** in the cheapest environment: unit/Robolectric test > `CarPreviewActivity` at the reported size >
   DHU. If not reproducible, list what differs from the user's environment.
3. **Isolate**: bisect by layer (data → state holder → UI), by module (`./gradlew :<m>:testDebugUnitTest`), by commit
   (`git log --oneline -- <path>`; fetch more history with `git fetch --depth=200 origin main` if shallow).
4. **Hypothesise** 1–3 causes, each with a test that would confirm/refute it. Check the cheapest first.
5. **Verify** with evidence: failing test, log line, stack trace, measurement.
6. **Fix** minimally in the owner's module (or request it from the owner).
7. **Regression test** that fails without the fix.
8. **Report**: cause · evidence · fix · test · environment verified · what remains unverified.

## Project-specific hotspots
| Symptom | Look at first |
|---|---|
| Gradle 429 / dependency download | settings.gradle.kts mirrors; rerun `--max-workers=2` |
| Test passes locally, fails on CI with timeout vs NoNetwork | IPv6 localhost (`preferIPv4Stack` in build-logic) |
| String shows wrong text | resource name clash between `:car` and `:ui:car` (`car_tpl_*` prefix) |
| Car UI cut off / scrolls | `SurfaceGeometry.kt` insets, dpi choice, size tier thresholds, `car_surface_metrics` prefs (phone Tanılama) |
| Car app not visible on real car | sideload vs Play install (COMPATIBILITY.md), Tier 2/3 enable state |
| Video stays visible while driving | `SafetyController` state flow, stale-sample rule, observer in the video composable |
| Data source empty | endpoint still valid? (`docs/API_RESEARCH.md` date), host reachability from container vs Turkey, cache state |
| Release-only crash | R8 keep rules (reflection: Gson/Spotify), compare with `:app:assembleDebug` |

## Validation checklist
- [ ] Root cause stated with evidence (not "probably").
- [ ] Regression test added and green; module tests green.
- [ ] Environment of verification stated; real-car claims only from the user.
- [ ] No unrelated changes bundled with the fix.
