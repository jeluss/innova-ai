---
paths:
  - "car/**"
  - "media/**"
  - "core/safety/**"
  - "ui/car/**"
  - "**/AndroidManifest.xml"
  - "**/automotive_app_desc.xml"
---
# Android Auto rules (binding: ARCHITECTURE.md §1, §4, §5, §6)

- Tier model is fixed: Tier 1 Media3 `MediaLibraryService` (always on) · Tier 2 Car App POI templates (disabled fallback) ·
  Tier 3 NAVIGATION + surface (always on since 2026-12-17; Tier 2 POI disabled fallback; never both enabled).
- No unofficial SDKs (`aauto.aar`, projection hacks, Xposed). Fermata is study material only — never copy GPL code.
- Safety (`SafetyController`) is non-negotiable: PARKED only with car speed available AND 0 for ≥ 30 s AND GPS agrees;
  no debug flag, preference or manual "park" input may bypass it. Video/TV/browser on the car screen only when PARKED;
  MOVING hides and pauses immediately. GPS alone never marks parked. Any change here needs new SafetyController tests.
- Templates: respect host limits via `ConstraintManager` (list/grid item limits) and the template step quota; handle
  `CarHardwareManager` speed being unavailable; check `carContext.carAppApiLevel` before newer APIs.
- Navigation is INNOVA's own TomTom navigation (`:core:navigation` session, ARCHITECTURE.md §1); Tier-2 templates hand
  off with `startCarApp(ACTION_NAVIGATE, geo:…)`. Never control Google Maps or claim to read its route.
- Media: one ExoPlayer, Media3 handles audio focus; browse tree root tabs as documented; errors surface as session errors
  with short Turkish messages; Spotify is never proxied into our session; video never goes through the AA media session.
- Layout targets are size classes / tiers, not the Hyundai CN7 (test car only).
- Results from DHU / emulator / Robolectric are reported as such — never as real-car verification.
- Sideload reality: only the media tier shows for sideloaded builds; Car App Library tiers need a Play (internal track)
  install or an install recorded as from Play. Don't "fix" visibility with manifest hacks.
- New permissions, categories, exported services or `minCarApiLevel` changes → run the `android-auto-compliance` skill.
