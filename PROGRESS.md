# PROGRESS

Legend: ✅ done & verified by build/tests · 🟡 implemented, not verified on real car · ⏳ in progress · ⬜ not started

## Phase 0 — Environment & foundation
- ✅ Linux cloud env: JDK 21, Android SDK (platform 36, build-tools 36.0.0), Gradle 8.14.3 wrapper
- ✅ Fermata / FermataFS / Spotify SDK analysis → ARCHITECTURE.md §1
- ✅ Multi-module skeleton, version catalog, convention plugins
- ✅ `:core:model` contracts, `:core:common`, `:core:design` tokens, `:core:network` base
- ✅ First debug APK builds locally
- ✅ GitHub Actions workflow (tests + debug + release APK artifacts)

## Phase 1 — agents wave 1
- ⏳ Android Auto: media service, car app services, safety controller
- ⏳ Backend: settings, location, fuel, weather, traffic, places, trip, radio
- ⏳ UI: design components, car UI, phone UI

## Real-device verification (requires the user + car) — none done yet
- ⬜ App appears in AA launcher (media) on CN7
- ⬜ Media card next to Google Maps in split screen
- ⬜ Steering-wheel next/prev
- ⬜ POI car app visible (AA developer settings → Unknown sources)
- ⬜ Experimental surface screen; does Maps keep guiding?
- ⬜ Car speed signal availability (decides car-screen video)
