# INNOVA Drive — Architecture (binding for all contributors / agents)

Priority order for every decision: **Android Auto compatibility > stability > functionality > premium design > performance.**

## 1. Android Auto integration strategy (decided after Fermata analysis)

Fermata Auto (GPL-3.0) draws custom UI on Android Auto in two ways:
1. `CATEGORY_PROJECTION` services built on `aauto.aar` — an unofficial, reverse-engineered GMS car SDK
   (unclear license, Xposed hooks). **Rejected**: licensing risk and breaks with AA updates.
2. `MirrorServiceFS`: an **official Car App Library `CarAppService` in the NAVIGATION category**,
   which receives a drawing `Surface` (`AppManager.setSurfaceCallback`) and renders arbitrary content
   through a `VirtualDisplay`. **Adopted** (re-implemented from scratch, no GPL code copied).

Fermata performs no parking detection at all. We do (see §4).

INNOVA therefore ships three tiers in one APK:

| Tier | Component | API | Status |
|---|---|---|---|
| 1 | `InnovaMediaService` (`:media`) — Media3 `MediaLibraryService` | Official media app API | Always on. Appears in AA media launcher, works in Coolwalk split-screen next to Google Maps, steering-wheel keys. Radio, local music, favourites. |
| 2 | `InnovaPoiCarAppService` (`:car`) — Car App Library, category **POI** | Official templates | **Disabled since 2026-12-17** (kept as code fallback; user chose the full car screen permanently). Fuel, nearby places, weather, trip as list/pane/grid templates; navigation handed to the car's navigation app via `CarContext.startCarApp(ACTION_NAVIGATE)` (templates cannot host a map). Does not compete with Maps. |
| 3 | `InnovaSurfaceCarAppService` (`:car`) — Car App Library, category **NAVIGATION** + `ACCESS_SURFACE` | Official library, non-standard use | **Always on since 2026-12-17** (`android:enabled="true"`, user decision; no phone setting). `CarComponentSwitcher` re-applies surface-on / POI-off at start-up because component states stored by older builds survive updates (never both enabled). Renders the full INNOVA Compose UI (`:ui:car`) into a `VirtualDisplay` + `Presentation`; touch from `SurfaceCallback.onClick/onScroll/onFling/onScale`. Required for video/TV on the car screen. Risk: AA may treat it as the active map app; must be verified on the real car. |

Sideloaded builds: AA "Unknown sources" enables the media tier only; it does not apply to Car App Library apps
(developer.android.com/training/cars/testing). Tiers 2/3 appear on a real car only when installed from Google Play
(internal test track / internal app sharing). Documented in COMPATIBILITY.md.

Navigation (user decision 2026-12-14: "google maps kullanmıcaz"): INNOVA has its own navigation on TomTom Orbis
(user key, MapLibre map, address search; docs/NAVIGATION.md). One app-wide `NavigationSession` (`:core:navigation`)
guides; the phone screen and the Tier-3 car screen show the same session, and every "Yol tarifi" in the phone app and
in the car Compose UI opens it. Without a TomTom key those screens show the missing-key state (no silent fallback).
Voice address search uses RECORD_AUDIO, requested only from the phone (Ayarlar › Navigasyon) and only for speech
recognition while the user taps the microphone. Google Maps is never controlled and its route never read. Remaining Google Maps hand-offs: Tier-2 POI templates
(`CarContext.ACTION_NAVIGATE` + `geo:` — a POI template app may not draw a map), walking to the parked car, and the
"Gelişmiş" keyless traffic screen's map link when no in-app navigator exists (isolated tests only).

## 2. Modules and ownership

| Module | Owner (agent) | Content |
|---|---|---|
| `:core:model` | Orchestrator only | Domain models + repository interfaces. **The contract.** Changes only via orchestrator. |
| `:core:common` | Orchestrator | Dispatchers, `ApplicationScope`, `Backoff`, `ConnectivityMonitor`, `NavigationIntents`. |
| `:core:design` | UI/UX | Tokens (`Tokens.kt` is the only colour source), theme, components. |
| `:core:network` | Backend | OkHttp/Retrofit/Json, `toAppError()`, redacting logger. |
| `:core:settings` | Backend | DataStore `SettingsRepository`, Keystore-backed `SecretStore`. |
| `:core:location` | Backend | Location provider (fused, fallback LocationManager), permission state. |
| `:core:safety` | Android Auto | `SafetyController` implementation. |
| `:core:navigation` | UI/UX (map, maneuver icons) / Backend (session, engine) | App-wide `NavigationSession` (GPS only while guiding, reroute, arrival), `NavigationEngine`, Turkish `VoiceGuide`, recent destinations, MapLibre `InnovaMap` shared by phone and car. |
| `:data:fuel/weather/traffic/places/trip/radio` | Backend | Repositories + Room/cache. |
| `:data:vehicle` | Backend | User's vehicles + maintenance records (JSON file on the phone). |
| `:data:pharmacy/earthquake/speedlimit/toll` | Backend | Repositories + cache; `tools/toll/` generates `toll_tariffs.json`. |
| `:data:tv/youtube/spotify/localmedia` | Multimedia | IPTV/M3U/XMLTV, YouTube Data API, Spotify App Remote, SAF media. |
| `:media` | Android Auto (service) / Multimedia (player details) | Media3 `MediaLibraryService`, ExoPlayer, browse tree. File split: Multimedia owns `ResilientPlayer`, `StreamUrlResolver`, `IcyTitles`, `PlaybackErrors`, `ArtworkProvider`; everything else is Android Auto's. |
| `:car` | Android Auto | Car App services, template screens, surface host. |
| `:ui:car` | UI/UX | Car-screen Compose UI (landscape 800×480 … 1280×720), state holders. |
| `:ui:phone` | UI/UX | Phone Compose UI: onboarding, home, settings, media sources, Veri kaynakları. |
| `:app` | Orchestrator (wiring) / UI/UX (app-level resources) | `MainActivity`, Hilt app, DI integration, workers. Phone screens live in `:ui:phone`. |

Never edit a module you do not own; ask the orchestrator (write the request in your report).

Cross-cutting specialists (`.claude/agents/`): `android-architecture-reviewer`, `release-auditor` and `qa-security-engineer`
are read-only. `kotlin-compose-engineer` and `performance-optimizer` own no module; they edit only paths named in a
written **LEASE** from the orchestrator while the owner is not editing those paths. Workflow: CLAUDE.md "Multi-agent workflow".

## 3. Code rules

- Kotlin, coroutines/Flow, Hilt. Each data module binds its own implementation with
  `@Module @InstallIn(SingletonComponent::class) abstract class XModule { @Binds ... }`.
- Repositories return `DataResult<T>`; never throw to UI. Map exceptions with `toAppError()`.
- **No fabricated data.** No placeholder prices, fake songs, fake channels or invented URLs. If data is
  missing return `DataResult.Error(AppError.NoData | MissingApiKey | Unsupported)`. Demo mode, if ever added,
  is a separate explicit setting and visibly labelled.
- Every user-visible string in `res/values/strings.xml` (Turkish, default) of the owning module.
  English in `values-en` is optional.
- Colours/radii/spacing only from `InnovaTheme`. No raw `Color(0x...)` outside `Tokens.kt`.
- Touch targets ≥ 48dp phone, ≥ 56dp car (`InnovaTheme.sizes.minTouch`).
- Secrets: only through `SecretStore`. Never log keys/tokens (logger redacts `key=`, `token=`).
- Caching: every network repository keeps last good result (Room or file) and returns it as
  `DataResult.Error(cached=…)` when offline. Respect `AppSettings.lowDataMode` (longer TTL, no images).
- Free services first: Open-Meteo, Radio Browser, Overpass/OSM, distributor price pages.
  Keyed services (TomTom, YouTube Data API, Spotify client id) are optional; missing key → that feature
  shows a clear "Anahtar gerekli" state, everything else works.
- Tests: JUnit4 + Robolectric + MockWebServer + Turbine. Each repository: success, HTTP error, timeout,
  malformed JSON, offline-with-cache.

## 4. Safety policy (`SafetyController`, `:core:safety`)

Android Auto does not give third-party apps parking-brake or gear state. Inputs available:
- Car speed from Car App Library `CarHardwareManager.getCarInfo().addSpeedListener` (may be unavailable).
- Phone GPS speed.
- Car connection (`CarConnection`).

Rules (no debug flag may bypass them; there is no manual "park" input):
- `PARKED` automatically, only if: car connected AND car speed available AND car speed == 0 continuously for
  ≥ 30 s AND GPS speed (if a fix < 10 s old exists) < 3 km/h. The 30 s hold keeps traffic stops out.
- `STOPPED` = car speed is a trusted 0 and the hold is running; video stays locked ("Araç durduktan kısa süre
  sonra açılır").
- Any car speed > 2 km/h or GPS speed > 8 km/h → `MOVING`, video/TV/browser on car screen paused and hidden
  immediately; the stationary episode restarts (a new full 30 s hold is required). Creeping (0–2 km/h) also
  ends the episode; a fresh GPS fix ≥ 3 km/h while the car says 0 restarts the hold.
- A car speed sample older than 15 s is only trusted as 0 while a fresh GPS fix agrees.
- Car speed unavailable → never `PARKED` on car screen; video only on phone. Disconnect resets everything.
- Phone (not projected) use: allowed unless connected to car and `MOVING`.
- GPS alone is never sufficient to mark parked.

## 5. Car UI hosting contract (`:ui:car` ↔ `:car`)

- `:ui:car` exposes `@Composable fun InnovaCarRoot(modifier, visibleInsets: PaddingValues, onRequestExit, carDarkMode: Boolean? = null)`;
  route actions go through the `LocalCarNavigator` CompositionLocal.
- It obtains dependencies with `EntryPointAccessors.fromApplication(...)` (`CarUiEntryPoint`), creates
  plain state-holder classes in `remember { }` bound to `rememberCoroutineScope()`. No `hiltViewModel()`
  inside `:ui:car` (a `Presentation` is not a `ComponentActivity`).
- `:car` hosts it in a `Presentation` on a `VirtualDisplay` sized to the AA surface, setting ViewTree
  Lifecycle/ViewModelStore/SavedStateRegistry/OnBackPressedDispatcher owners on the `ComposeView`.
  `:car` → app glue contract: `CarSurfaceContent.Content(visibleInsets, carDarkMode, navigator, onRequestExit, chrome)`
  with `chrome = CarSurfaceChrome(hostShowsClock, topEndReserved)` and `handlesTopEndReserved = true`.
  Geometry (`SurfaceGeometry.kt`): insets from the stable area, thin visible-area bars respected; the top band of the
  NavigationTemplate action strip is handed back as height and only a top-end box (AA's "Menü" pill) stays reserved —
  InnovaCarRoot keeps it free. Density: the VirtualDisplay dpi is chosen by us so the usable area is ≥ ~400 dp tall /
  640 dp wide where possible (floor max(120, ⅔·hostDpi)); recreated only on ≥ 8 dpi change. AA draws its own clock,
  so the car UI hides its status clock. Last metrics are saved to prefs `car_surface_metrics` (phone Tanılama).
  `carDarkMode` = `CarContext.isDarkMode`. The navigator launches `startCarApp(ACTION_NAVIGATE, geo:lat,lng)`.
  Short frames (< 380 dp tall) use the compact size tier (56 dp targets, compact rail with "Tümü"); Home never scrolls.
- Input: touch → synthetic touch events. Car apps never receive raw keys; in pan mode, rotary nudge / touchpad
  `onScroll` is translated into D-pad focus keys, `onScale` into Tab/Shift+Tab (undocumented, best effort) and a
  "Seç" action sends DPAD_CENTER. Car back goes to the content's `BackHandler` first (CarFrame: up, then Home),
  then the screen stack; at Home the app stays open.
- The phone app hosts the same root in `CarPreviewActivity` (landscape) for testing and screenshots.

## 6. Media

- Single Media3 `MediaLibraryService` (`InnovaMediaService`), one `ExoPlayer`, audio focus handled by
  Media3 (`handleAudioFocus = true`) → navigation prompts duck, calls pause.
- Browse tree root: `Radyo` (Favoriler, Son dinlenenler, categories), `Yerel müzik` (folders),
  `Son çalınanlar`. Search supported (`onSearch`).
- Spotify is **not** proxied through our session (Spotify owns its own AA media session). Spotify is
  controlled via App Remote in the phone UI and in `:ui:car`; INNOVA never shows fake Spotify data.
- Video (TV/YouTube/local video) never goes through the AA media session.

## 7. Build

- AGP 8.13.2 · Kotlin 2.2.21 · Gradle 8.14.3 · compileSdk 36 · targetSdk 35 · minSdk 29 · JDK 21 (bytecode 17).
- `./gradlew :app:assembleDebug`, `./gradlew testDebugUnitTest`.
- Release is minified; signed with the user's key from CI secrets, else the repo debug key (`config/debug.keystore`)
  so that it updates in place.
