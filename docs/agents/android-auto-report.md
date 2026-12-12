# Android Auto Specialist report — `:core:safety`, `:media`, `:car`

Branch `worktree-agent-ae9d52e8b49240489`. All code was written from scratch. Fermata (GPL-3.0) was used for
study only, and nothing was copied from it.

Verification command:
`./gradlew :core:safety:testDebugUnitTest :media:testDebugUnitTest :car:testDebugUnitTest :media:assembleDebug :car:assembleDebug --max-workers=2`.
It reports BUILD SUCCESSFUL with **87 unit tests, 0 failures**. :app was not built.

| Module | Test class | Tests |
|---|---|---|
| core:safety | SafetyControllerImplTest | 21 |
| media | MediaLibraryTreeTest | 20 |
| media | MediaIdsAndPolicyTest | 9 |
| media | ResilientPlayerTest | 5 |
| media | PlaybackHistoryStoreTest | 3 |
| car | CarScreensTest | 14 |
| car | CarInfrastructureTest | 11 |
| car | SurfaceHostTest (Robolectric) | 4 |

## 1. What was built

### `:core:safety`
- **`SafetyControllerImpl`** (`@Singleton`, bound through `SafetyModule`) implements ARCHITECTURE §4.
  - It injects `TimeSource`, `GpsSpeedSource` and `@ApplicationScope CoroutineScope`.
  - `PARKED` requires all of the following:
    - the car is connected;
    - car speed is available and has been exactly 0 for at least 30 s (was 5 s + a manual confirmation
      until 2026-12-12; the manual step was removed, `PARKED` is now automatic);
    - if a GPS fix younger than 10 s exists, its speed is below 3 km/h.
  - Car speed above 2 km/h or GPS speed above 8 km/h gives `MOVING` and restarts the hold.
  - The stationary episode also ends on any non-zero car speed, car speed becoming unavailable or NaN, and
    disconnect.
  - Car speed between 0 and 2 km/h after `MOVING` stays `MOVING`, so slow creep does not flicker the state.
  - `STOPPED` means the car speed is a trusted 0 and the hold is running. Every other case is
    `UNKNOWN`. GPS alone never gives `PARKED`.
  - Deadlines are re-evaluated by a timer: the 30 s hold and GPS fix expiry.
- **`GpsSpeedSource`** (internal interface) is backed by `LocationManagerGpsSpeedSource`.
  - It uses the GPS and passive providers at 1 s intervals through `callbackFlow`.
  - Without the FINE permission it returns an empty flow.
  - SecurityException and IllegalArgumentException are caught.
  - It is collected only while the car is connected.

### `:media`
- **`InnovaMediaService : MediaLibraryService`** (`@AndroidEntryPoint`).
  - **Player:** one ExoPlayer.
    - Audio attributes are set with `handleAudioFocus = true`, `handleAudioBecomingNoisy`, `WAKE_MODE_NETWORK`.
    - It reads through an OkHttp data source built from the app `OkHttpClient`. The stream copy has no
      cache, no call timeout and a 20 s read timeout.
    - HLS is supported.
  - **Bitmaps:** a `CacheBitmapLoader` over a `DataSourceBitmapLoader`.
  - **Errors:** non-fatal error replication (`LIBRARY_ERROR_REPLICATION_MODE_NON_FATAL`).
  - **Session activity:** the launch intent.
  - **Low-data mode:** turns artwork off.
  - **Restore on connect:** if `resumePlaybackOnConnect` is set, the last item is restored with
    `prepare()` and `playWhenReady=false`. It never autoplays.
  - `onPlaybackResumption` is implemented. Live items resume at the live edge (`TIME_UNSET`).
  - When playback starts, history is recorded and `markPlayed` / `reportClick` are called on IO.
    The position is saved on pause.
- **Manifest:**
  - The exported service declares both `MediaLibraryService` and `MediaBrowserService` intent filters
    and `foregroundServiceType="mediaPlayback"`.
  - Permissions: INTERNET, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, WAKE_LOCK,
    POST_NOTIFICATIONS.
  - `com.google.android.gms.car.application` points to `@xml/automotive_app_desc` (`<uses name="media"/>`).
- **`MediaLibraryTree`** builds the §6 browse tree from `RadioRepository` / `LocalMediaRepository`:
  - Radyo (Favoriler, Son dinlenenler, categories)
  - Yerel müzik (folders)
  - Son çalınanlar
  - Lists of stations use the grid content style. Folders use the list style.
  - Search is supported, and so is voice "play X". An empty query plays the last item or the first favourite.
  - Repository `AppError`s become `SessionError`s with Turkish messages.
  - Ids are defined in `MediaIds.kt` (`innova:root`, `radio:station:<id>`, `local:item:<uri>`, …).
- **`InnovaLibraryCallback`**:
  - `onAddMediaItems` and `onSetMediaItems` resolve media ids to playable URIs.
  - A station expands to the list it was browsed from. A local file expands to its folder queue.
  - Items with a raw URI are accepted only from our own package.
  - If nothing resolves, the callback raises a Turkish error.
- **`ResilientPlayer`** (`ForwardingSimpleBasePlayer`) handles live stream retries:
  - A failed live stream is retried with `Backoff` (1 s to 15 s) up to `RetryPolicy.MAX_LIVE_ATTEMPTS = 5`.
  - While retrying, controllers see BUFFERING.
  - A stream that buffers for 30 s with no progress counts as a failure.
  - When the attempts run out, the player shows a Turkish `PlaybackException`: "Radyo yayınına 5 denemede
    bağlanılamadı. …". It never loads forever.
  - If the stream drops while paused, the player goes quietly idle and reconnects on the next play.
  - `BEHIND_LIVE_WINDOW` causes an immediate seek to the live edge.
  - The attempt counter resets only after 30 s of stable playback.
  - Local files fail immediately with a Turkish message.
- **`PlaybackHistoryStore`**: up to 30 entries, stored as JSON in SharedPreferences.
- **`MediaControllerProvider`** (`@Singleton`): `suspend fun get(): MediaBrowser` and `release()`, for UI modules.
- **Turkish strings** are in `media/src/main/res/values/strings.xml`.

### `:car`
- **`InnovaPoiCarAppService`**: category POI, enabled.
- **`InnovaSurfaceCarAppService`**: category NAVIGATION, `android:enabled="false"`.
  - Manifest permissions: `ACCESS_SURFACE`, `NAVIGATION_TEMPLATES`, `CAR_SPEED`, location.
  - Meta-data: `androidx.car.app.minCarApiLevel = 1`.
  - `automotive_app_desc.xml` in `:car` (media + template) overrides the media-only one in `:media`.
    Both manifests declare the same `com.google.android.gms.car.application` entry, so the merge is clean.
- **Host validation** (`CarHostValidators`): debuggable builds use `ALLOW_ALL_HOSTS_VALIDATOR`. Other
  builds use `R.array.hosts_allowlist_sample`.
- **`CarComponentSwitcher`**:
  - `plan()` and `apply()` disable the old component before enabling the new one, and use `DONT_KILL_APP`.
    The two are never enabled at the same time.
  - `isAdvancedActive()` reports which component is active.
  - `bind(scope, settings)` follows the setting.
- **Template screens**:
  - Home grid with 5 tiles.
  - Fuel list:
    - The fuel type cycles from the action strip.
    - Each row shows distance • price and PriceKind • "Güncelleme hh:mm".
    - Stale data is labelled.
  - Fuel detail pane, with "Google Maps ile rota" using `ACTION_NAVIGATE` and a `geo:` URI.
  - Places: category grid → list → detail.
  - Weather pane: current weather, road risk "(tahmini)", hourly rows.
  - Trip/Parking panes: save the parking spot and navigate to it.
  - All lists respect `ConstraintManager` limits and use `setLoading(true)` until data arrives.
  - Errors use a `MessageTemplate` with "Tekrar dene", plus "İzin ver" when permission is missing.
  - The API level is read defensively (`safeApiLevel()`). `FLAG_PRIMARY` is used only when the API level is 4 or higher.
- **`CarLocationSource`**: an interface plus a `LocationManager` implementation. It uses the last fix if
  it is under 2 min old, otherwise `getCurrentLocation` with a 10 s timeout on API 30+.
- **Car speed** (`CarSpeedBridge`):
  - It feeds `CarHardwareManager.getCarInfo().addSpeedListener` into `SafetyController`.
  - Every call is guarded: API < 3, SecurityException, HostException, IllegalStateException and
    IllegalArgumentException all report "unavailable".
  - On `stop()` it reports unavailable.
- **`CarConnectionMonitor`** turns the `CarConnection` type into `SafetyController.onCarConnectionChanged`.
- **Surface host**:
  - **`SurfaceScreen`** shows a `NavigationTemplate` with a single "Menü" action, which pushes the
    template HomeScreen. It adds a PAN map action strip when the API level is 2 or higher.
  - **`CarSurfaceHost`** (`SurfaceCallback`) renders the content:
    - It creates a VirtualDisplay (`OWN_CONTENT_ONLY`) and a `Presentation` holding a `ComposeView`.
    - It provides its own Lifecycle, ViewModelStore and SavedStateRegistry owner.
    - Visible-area insets are passed in as `PaddingValues`.
    - It re-creates everything when the surface or its size changes.
    - On `onSurfaceDestroyed` / screen destroy it releases the Presentation, VirtualDisplay, owners and
      the ViewModelStore.
  - **`TouchInjector`** turns `onClick` / `onScroll` / `onFling` into synthetic MotionEvent gestures.
  - **Content** comes through a Hilt `@BindsOptionalOf CarSurfaceContent`. If nothing is bound, the
    NAVIGATION service shows the template HomeScreen.

## 2. Android Auto behaviour to verify on the real car

1. **Coolwalk:** does the media card for `InnovaMediaService` appear in split-screen next to Google Maps,
   and do steering-wheel keys and next/previous work?
2. **Unknown sources (corrected 2026-12-10):** the official testing guide says the AA "Unknown sources"
   developer option "applies to media, messaging notifications, and parked apps but doesn't apply to apps
   built using the Android for Cars App Library" (developer.android.com/training/cars/testing). A sideloaded
   build therefore shows only the media app on a real car; the POI and NAVIGATION car apps need a Google Play
   install (internal test track or internal app sharing). Details and sources: COMPATIBILITY.md.
3. **Debug versus release host validation:** a release build only accepts hosts in
   `hosts_allowlist_sample`, so check that the real AA host signature is on that list.
4. **CAR_SPEED:**
   - Does the head unit report `CarHardwareManager` speed (`CarValue.STATUS_SUCCESS`)?
   - Do we get `rawSpeedMetersPerSecond` or only the display speed?
   - Is the CAR_SPEED permission granted to a sideloaded POI app?
   - If speed is unavailable, `PARKED` can never be reached and video on the car screen stays locked.
     This is intended.
5. **NAVIGATION category:** when `InnovaSurfaceCarAppService` is enabled, does AA treat INNOVA as the
   active navigation app?
   - Does it displace Google Maps from the Coolwalk map slot?
   - Does `ACTION_NAVIGATE` from INNOVA still start Maps?
   - Does switching back with `CarComponentSwitcher` need an AA restart, or does the launcher refresh
     by itself?
6. **Surface rendering:**
   - Frame pacing of the `VirtualDisplay` when the phone screen is off or locked.
   - Touch coordinates on the real surface.
   - Whether the host sends `onFling` / `onScale` for our app. Pinch (`onScale`) is ignored for now.
7. **`ACTION_NAVIGATE` with a `geo:lat,lng` URI** opens Google Maps navigation on the head unit.
8. **Audio:** check that navigation prompts duck the radio (Media3 focus handling) and that a phone call pauses it.
9. **Live streams:** check the retry and stall timings in a real tunnel or dead zone, and that the Turkish
   error is shown on the AA media screen.

## 3. Integration work for the orchestrator (outside my modules)

- **Bind `CarSurfaceContent` in `:app`** so it hosts `InnovaCarRoot` from `:ui:car`:
  ```kotlin
  @Module @InstallIn(SingletonComponent::class)
  object CarSurfaceBindingModule {
      @Provides fun content(): CarSurfaceContent = object : CarSurfaceContent {
          @Composable override fun Content(visibleInsets: PaddingValues, onRequestExit: () -> Unit) =
              InnovaCarRoot(Modifier.fillMaxSize(), visibleInsets, onRequestExit)
      }
  }
  ```
  `:car` does not depend on `:ui:car`, which keeps the module graph acyclic and lets `:car` build on its own.
- **App startup** (`Application.onCreate`):
  - Call `CarConnectionMonitor.start()` (main thread), so `SafetyController` knows the connection state
    even when no car-app session is open.
  - Call `CarComponentSwitcher.bind(appScope, settings)`, so the "Gelişmiş araç ekranı" setting turns
    tier 2 or tier 3 on.
- **Hilt bindings the app graph must provide:**
  - `RadioRepository`, `LocalMediaRepository`, `SettingsRepository`
  - `FuelRepository`, `PlacesRepository`, `WeatherRepository`, `TripRepository`
    (the interfaces in core:model, from the data modules)
  - `TimeSource`, the `OkHttpClient` (core:network) and `@ApplicationScope CoroutineScope`
- **Dependencies removed:** `:media`, `:car` and `:core:safety` no longer depend on `data:*`, `ui:car`,
  `core:location`, `core:design` or `core:settings`. They only use interfaces, so `:app` must depend on
  the implementations, which it already does.
- `androidx.car.app.R.array.hosts_allowlist_sample` comes from the Car App Library. Before release,
  check it, or replace it with a reviewed allowlist.

## 4. Contract change requests

1. **`SafetyController`:** add `val carSpeedAvailable: StateFlow<Boolean>`, or put the reason in the
   state, so the UI can explain *why* video is locked ("Araç hız bilgisi alınamıyor"). For now the UI can
   only infer it from `UNKNOWN`.
2. **`RadioStation`:** an optional `codec` / `hls` hint would let the player pick `MimeTypes.APPLICATION_M3U8`
   for HLS streams whose URL does not end in `.m3u8`. Today the MIME type is not set, and ExoPlayer's
   `DefaultMediaSourceFactory` infers HLS from the URI extension only.
3. **`LocalMediaRepository`:** a `folderOf(uri)` lookup would let a cold `onPlaybackResumption` rebuild
   the folder queue without browsing. Today the folder URI is stored in the playback history.
4. **ICY metadata:** the "now playing" title from the stream is not shown, because the station metadata
   takes priority. This needs a product decision.

## 5. Known limitations

- Car speed is fed only while a car-app session (POI or NAVIGATION) is open. With only the media app in
  use, `SafetyController` receives the connection state but no speed, so the state stays `UNKNOWN`. This
  is safe.
- On Android 10+, GPS speed while the app is in the background may need ACCESS_BACKGROUND_LOCATION or
  the media foreground service to be running.
- Robolectric renders the `Presentation` and taps reach Compose. Recomposition inside the Presentation
  is not observable there, so the insets test checks the host-level value. Real rendering is untested.
- Nothing was tested on a device or on the Desktop Head Unit (DHU). Section 2 lists what to check.
