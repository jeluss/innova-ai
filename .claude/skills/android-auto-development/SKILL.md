---
name: android-auto-development
description: Use when building or changing anything that runs on the Android Auto head unit — Car App Library POI template screens, the experimental NAVIGATION surface host (VirtualDisplay/Presentation), Media3 MediaLibraryService browse tree/session, SafetyController/park detection, car input (touch, rotary, touchpad), or testing on DHU/real car.
---
# Android Auto development (INNOVA Drive)

Read first (only the needed part): ARCHITECTURE.md §1 tiers, §4 safety, §5 hosting contract, §6 media;
COMPATIBILITY.md for host/sideload behaviour; `docs/agents/android-auto-report.md` for prior decisions.
For API details use Context7 (`resolve-library-id` "androidx car app" / "media3", then query the exact class).

## Tiers (do not change the model)
| Tier | Where | Notes |
|---|---|---|
| 1 Media | `:media` `InnovaMediaService` | always on; only tier visible for sideloaded builds |
| 2 POI templates | `:car` `InnovaPoiCarAppService` | default; Maps handles navigation |
| 3 NAVIGATION surface | `:car` `InnovaSurfaceCarAppService` | `enabled=false` by default; swapped with Tier 2 |

## Workflow — template screen (Tier 2)
1. Data via `:core:model` repository; screen state = loading / content / empty / error (no fake rows).
2. Build the template (`ListTemplate`, `PaneTemplate`, `GridTemplate`, `PlaceListMapTemplate` where allowed for POI).
3. Clamp item counts with `carContext.getCarService(ConstraintManager::class.java).getContentLimit(...)`; page instead
   of truncating silently (see home grid paging).
4. Respect the template step quota: refresh with `invalidate()` on the same screen instead of pushing new screens
   for data updates.
5. Navigation actions: `carContext.startCarApp(Intent(CarContext.ACTION_NAVIGATE, Uri.parse("geo:$lat,$lng")))`.
6. Gate newer APIs on `carContext.carAppApiLevel`.
7. Strings: `car_tpl_*` names in `:car` (avoid clashes with `:ui:car`).

## Workflow — surface host (Tier 3)
- Never change `InnovaCarRoot(modifier, visibleInsets, onRequestExit, carDarkMode)` or the `CarSurfaceContent` glue
  without updating ARCHITECTURE.md §5 (orchestrator).
- Geometry from stable area (`SurfaceGeometry.kt`); dpi rule: usable ≥ ~400×640 dp where possible; recreate only on ≥ 8 dpi change.
- Input: touch → synthetic events; pan-mode rotary/touchpad → D-pad focus keys; "Seç" → DPAD_CENTER; back → content
  `BackHandler` first. Every focusable element must be reachable by D-pad.
- Video/browser views observe `SafetyController` state and disappear on MOVING within the same frame.

## Workflow — media (Tier 1)
- One `ExoPlayer` (`ResilientPlayer`), `handleAudioFocus = true`; browse root tabs + "Diğer" overflow; `onSearch`;
  errors → session error with short Turkish text (`PlaybackErrors`). Spotify never proxied. No video in the session.

## Example: speed-limit pane refresh
```kotlin
override fun onGetTemplate(): Template {
    val state = holder.state.value
    return PaneTemplate.Builder(state.toPane(carContext)).setHeaderAction(Action.BACK).build()
}
init { lifecycleScope.launch { holder.state.collect { invalidate() } } } // same screen, no quota use
```

## Testing
- Unit: `car-app-testing` (`TestCarContext`, `ScreenController`) + Robolectric; SafetyController transition tests.
- `./gradlew :car:testDebugUnitTest :media:testDebugUnitTest :core:safety:testDebugUnitTest --max-workers=2`
- Manual: DHU (desktop head unit) for templates/surface; real car (CN7) only by the user. Report each result with its
  environment — DHU ≠ real car; sideloaded ≠ Play install (Tier 2/3 visibility).

## Validation checklist
- [ ] Safety rules of §4 untouched or re-tested; no bypass flag.
- [ ] Item limits via ConstraintManager; no screen-push loops for refresh.
- [ ] Works when car speed is unavailable; works in light/dark (`carContext.isDarkMode`).
- [ ] Layout by size tier, not CN7 pixels; tested at the documented sizes.
- [ ] Manifest/category/permission changes → `android-auto-compliance` skill run.
- [ ] Turkish strings, short, no disclaimer text.
