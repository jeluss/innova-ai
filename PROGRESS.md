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
- ✅ Android Auto: media service, car app services, safety controller (87 unit tests; merged)
- ⚠️ CI red until backend + UI wave-1 branches are merged (Hilt bindings for repositories missing in :app)
- ⏳ Backend: settings, location, fuel, weather, traffic, places, trip, radio
- ⏳ UI: design components, car UI, phone UI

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
3. Wave 2: multimedia (data:tv/youtube/spotify/localmedia), phone app UI, then QA review.
4. Tell the user when the first testable APK is on GitHub Actions → Artifacts.
