---
name: android-auto-compliance
description: Use before merging any change to car/media manifests, AA app categories, permissions, exported car/media services, minCarApiLevel, safety gating, or before a Play internal-track upload — checks INNOVA Drive against Android Auto category requirements, car app quality guidelines and the project safety policy.
---
# Android Auto compliance

Goal: stay inside what Android Auto allows for our declared categories, and never weaken the safety policy.
Primary references (fetch the current version with WebFetch/Context7 when a rule matters — they change):
- Car app quality guidelines: https://developer.android.com/docs/quality-guidelines/car-app-quality
- Car App Library categories & templates: https://developer.android.com/training/cars/apps
- Media apps for cars: https://developer.android.com/training/cars/media
- Testing / sideloading: https://developer.android.com/training/cars/testing
Detailed checklist: `references/checklist.md` (load it when auditing).

## INNOVA category map
| Component | Category | Allowed purpose |
|---|---|---|
| `InnovaMediaService` | media (`MediaLibraryService`) | audio only: radio, local music, favourites |
| `InnovaPoiCarAppService` | `androidx.car.app.category.POI` | finding places (fuel, pharmacy, parking, …) via templates |
| `InnovaSurfaceCarAppService` | `androidx.car.app.category.NAVIGATION` + `ACCESS_SURFACE` | experimental, default disabled |

Known risk (documented): Tier 3 uses the NAVIGATION category to obtain a surface for non-navigation content. It must stay
opt-in, off by default, never enabled together with Tier 2, and is a likely Play review rejection reason — keep it out
of Play submissions unless the user decides otherwise.

## Workflow
1. Diff manifests: `git diff <base> -- '**/AndroidManifest.xml' '**/automotive_app_desc.xml'` and the merged manifest
   (`app/build/intermediates/merged_manifests/…` after `:app:processDebugMainManifest`).
2. Walk `references/checklist.md` sections relevant to the diff.
3. Safety: run `:core:safety` tests; confirm no new code path shows video/browser/keyboard on the car without PARKED.
4. Driver distraction: no video, scrolling text walls, games or text input while driving; templates only for Tier 2.
5. Record result in the report: item · pass/fail · evidence.

## Validation checklist (short form)
- [ ] Categories unchanged or justified; Tier 3 disabled by default; Tier 2/3 mutually exclusive.
- [ ] `minCarApiLevel` set and code gated on `carAppApiLevel`.
- [ ] Media service: no video; browse tree within host limits; errors user-readable.
- [ ] POI screens: only POI-appropriate content; navigation handed to Maps.
- [ ] Safety policy (ARCHITECTURE.md §4) intact; tests green.
- [ ] New permissions justified (location fine/coarse only where used; no background location without a feature).
- [ ] Results labelled by environment (Robolectric / DHU / real car).
