# PROGRESS

Legend: ✅ done & verified by build/tests · 🟡 implemented, not verified on real car · ⏳ in progress · ⬜ not started

## Phase 0 — Environment & foundation
- ✅ Linux cloud env: JDK 21, Android SDK (platform 36, build-tools 36.0.0), Gradle 8.14.3 wrapper
- ✅ Fermata / FermataFS / Spotify SDK analysis → ARCHITECTURE.md §1
- ✅ Multi-module skeleton, version catalog, convention plugins
- ✅ `:core:model` contracts, `:core:common`, `:core:design` tokens, `:core:network` base
- ✅ First debug APK builds locally
- ✅ GitHub Actions workflow (tests + debug + release APK artifacts)

## Phase 1 — agents wave 1 (merged)
- ✅ Android Auto: media service, car app services, safety controller
- ✅ Backend: settings, location, fuel, weather, traffic, places, trip, radio
- ✅ UI: design components, car UI (800×480 / 1280×720)

## Phase 2 — agents wave 2
- ✅ Multimedia: IPTV/M3U/XMLTV (4 verified TRT streams), YouTube Data API, Spotify App Remote, SAF local media (merged)
- ✅ Phone app (:ui:phone): 9-step onboarding, home, media sources, trip, settings, API keys; wired into MainActivity
- ⏳ QA independent review of merged code (fix CRITICAL/HIGH findings)
- ⚠️ CI: two timeout tests fail only on GitHub Actions (Timeout reported as NoNetwork); APK artifacts still upload

Local: 448 unit tests, 0 failures; debug + release APK build.

## Open follow-ups
- SpotifyController.canPlayOnDemand; subtitles for LocalMediaItem.subtitleUri in :media
- Turkish text for AppError reasons; attribution strings (OSM, Open-Meteo, TomTom, Radio Browser) in UI
- CarUiLocationSource → core:location LocationProvider; auto-start trip on AA connect
- onboardingStep in AppSettings (phone uses its own SharedPreferences now); English translations
- Share ui:car video players / phone icons via core:design (currently duplicated)

## Real-device verification (requires the user + car) — none done yet
- ⬜ App appears in AA launcher (media) on CN7
- ⬜ Media card next to Google Maps in split screen
- ⬜ Steering-wheel next/prev
- ⬜ POI car app visible (AA developer settings → Unknown sources)
- ⬜ Experimental surface screen; does Maps keep guiding?
- ⬜ Car speed signal availability (decides car-screen video)

## Resume instructions (if the session is interrupted by usage limits)
1. `git log --oneline -5`; `git worktree list` — agent worktrees under `.claude/worktrees/agent-*` hold wave-1 work
   (Android Auto: :media/:car/:core:safety · Backend: core:network/settings/location + data:fuel/weather/traffic/places/trip/radio ·
   UI: core:design + ui:car). Check each with `git -C <wt> log --oneline -3` and `git -C <wt> status`.
2. Merge finished worktree branches into `ccr-8edd0bca-hu7qgn`, wire Hilt adapters (CarUiLocationSource → core:location,
   car surface content → InnovaCarRoot, CarComponentSwitcher ← settings), build `:app:assembleDebug`, push.
3. Wave 2 merged. Remaining: QA findings, open follow-ups above, CI timeout-test diagnosis.
4. Test APKs: GitHub Actions → latest run on this branch → Artifacts → INNOVA-Drive-apk-<run>.
