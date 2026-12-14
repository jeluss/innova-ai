# INNOVA navigation (TomTom Orbis) — 2026-12-14 (car screen + search added the same day)

## What exists
| Part | Where | Status |
|---|---|---|
| Route calculation (Routing API v3, live traffic, Turkish guidance, alternatives, speed-limit/traffic/toll sections) | `:data:traffic` `TomTomRoutingClient`, `NavigationRepositoryImpl` | ✅ unit-tested against a v3-shaped fixture (MockWebServer); 🟡 not verified with a real key |
| Monthly budget guard (stops at 90 % of the free monthly amount per product) | `:data:traffic` `TomTomQuota` | ✅ tested |
| In-app map (phone and car screen): MapLibre Native 13.7.1 (BSD-2-Clause) + TomTom Orbis style `basic_street-dark-driving` with `flow_relative-dark` traffic and `incidents_dark`, restyled to the INNOVA graphite palette at runtime; amber route | `:core:navigation` `InnovaMap` (TextureView mode, so it also draws inside the car VirtualDisplay) | 🟡 compiles; **not rendered on a device yet** (GL cannot run in Robolectric — screenshots use `RouteSketch`, which draws the same route data without tiles) |
| Guidance engine: snap to route (forward window), next maneuver, remaining distance/time, ETA, arrival, reroute after 3 off-route samples (≥ 40 m or 1.5 × accuracy, ≥ 20 s apart) | `:core:navigation` `NavigationEngine` | ✅ tested |
| Turkish voice (Android TextToSpeech, tr-TR): "300 metre sonra, …", "Şimdi …" | `VoiceGuide` | ✅ phrase tests; 🟡 TTS not heard on a device |
| Destinations: Ev/İş, park yeri, nearby places (fuel, parking, rest, café, restaurant, EV), long-press on the map | `NavigationViewModel` | ✅ |
| Route extras: arrival, traffic delay, delay sections, toll presence, fuel cost (active vehicle consumption × length × average listed nearby price), stations along the route (on demand, ≤ 4 queries) | `NavigationViewModel` | ✅ no value is shown without real inputs |
| Route speed limit during guidance (`sections.speedLimit[].speedRestrictions[type=maximum]`) | `Route.speedLimitAt` | ✅ |

| One app-wide guidance session (phone + car show the same; GPS high accuracy only while guiding; arrival holds 20 s; recent destinations, max 8) | `:core:navigation` `NavigationSessionImpl`, `RecentDestinations` | ✅ tested (Robolectric) |
| Address / place search (TomTom Orbis Search fuzzy, `countrySet=TR`, `tr-TR`, position bias, 700 ms debounce, ≥ 3 letters on the phone; on the car only on "Ara", keyboard locked while moving) | `:data:traffic` `TomTomPlaceSearchRepository` | ✅ MockWebServer tests; 🟡 not verified with a real key |
| Car screen (Tier 3): "Navigasyon" in the rail; destination pick (search, Ev/İş, recents), route preview with alternatives, guidance with map + maneuver + ETA + media controls side by side; narrow / split-screen windows stack the panel over the map; status-bar chip back to guidance from other screens | `:ui:car` `NavScreen`, `NavScreenState` | ✅ Robolectric tests + screenshots (1280×720, 800×480, 560×480 split); 🟡 not seen in a real car |
| "Yol tarifi" from fuel, pharmacy, Ev/İş (phone and car) opens the in-app navigation with that destination | `LocalInAppNavigate` (phone), `CarFrame` navigator (car) | ✅ tested |

| Map design: road-like route (casing, traffic colours from `sections.traffic`, driven part grey, direction chevrons), white junction arrow, 3D buildings (only footprints with a height attribute; TomTom's own extrusion layers when the style has them), tilted follow camera with speed-based zoom, car marker gliding between 1 Hz fixes, recenter after a manual pan (15 s), light/dark style | `:core:navigation` `InnovaMap`, `RouteColors`, `CameraFollower`, `MapIcons` | ✅ logic tested (bands, zoom, angles); 🟡 GL rendering, building heights in Orbis tiles and the light style not seen on a device |
| Guidance panels: junction sketch from `maneuverView` (taken road highlighted, other roads dim), motorway signpost (`signpost.exitNumber/towardName`) and road number (`roadShields`), "Ardından" row, GPS speed vs limit, progress bar | `ManeuverGlyph`, `GuidanceParts` | ✅ |
| Car screen gestures: Android Auto drags/pinches go straight to the guidance/preview map (`SurfaceGestures`), not to synthetic touches | `:core:common` `SurfaceGestures`, `:car` `CarSurfaceHost` | ✅ unit test; 🟡 not tried on the head unit |
| Stops ("Durak ekle"): categories near the route ~2 km ahead (or around the car), waypoints in the TomTom request, stop dropped within 60 m; phone stations-along-route add as stops | session `addStop/removeStop`, car `StopPickerView`, phone `StopPickerPanel` | ✅ |
| Route preferences (Ayarlar › Navigasyon): avoid toll roads / motorways / ferries / unpaved / tunnels, route type fast / short / efficient, voice on/off, 3D buildings, map theme | `AppSettings.nav*`, `withPreferences` | ✅ |
| Saved places (besides Ev/İş): save from recents or a previewed destination, rename, delete; listed on the car screen | `SavedPlacesStore` (`innova-nav-saved.json`) | ✅ |
| Voice address search: car — SpeechRecognizer tr-TR (needs RECORD_AUDIO, granted on the phone in Ayarlar › Navigasyon); phone — system speech dialog | `VoiceSearch` | 🟡 recogniser not run in tests; whether the phone microphone works while projecting to the car is unverified |

Not available: lane guidance — TomTom Orbis Routing v3 documents no lane data. Toll **amounts** on a route (TomTom only marks toll sections; KGM tariffs need entry/exit
stations, which a route does not give) — the preview says "Ücretli yol" and the HGS/OGS calculator stays separate.

## Endpoints and key
- `POST https://api.tomtom.com/maps/orbis/routing/routes/calculate` — headers `TomTom-Api-Key`, `TomTom-Api-Version: 3`,
  `Attributes: routes`, `Accept-Language: tr-TR`; body `traffic: live`, `guidance: instructions`,
  `instructionPhonetics: ipa` (mandatory with guidance), `maxPathAlternativeRoutes: 2` (0 on reroute).
- Map style: `GET https://api.tomtom.com/maps/orbis/assets/styles/0.*/style?apiVersion=1&map=basic_street-dark-driving&trafficFlow=flow_relative-dark&trafficIncidents=incidents_dark`;
  tiles `…/maps/orbis/display/vector/tile/{z}/{x}/{y}` and traffic tiles as referenced by the style.
- Waypoints / preferences (same POST): `routePlanningLocations.waypoints` = GeoJSON `MultiPoint` (in order, one leg each;
  no alternatives with waypoints), `avoids: [tollRoads, motorways, ferries, unpavedRoads, tunnels]`, `routeType: fast|short|efficient`.
- Search: `GET https://api.tomtom.com/maps/orbis/places/search/{query}.json?apiVersion=1&countrySet=TR&language=tr-TR&typeahead=true&limit=10&lat=…&lon=…`.
  The documentation shows the key only as the `key` query parameter, so the search client has no HTTP disk cache and
  its errors never carry the URL; the redacting logger strips `key=`. Budget: 2 500 / month locally (no free amount
  for Orbis Search found on the pricing page). Same query + area is answered from memory.
- Incidents (existing traffic card): `GET https://api.tomtom.com/maps/orbis/traffic/incidents/details?apiVersion=2&bbox=…&timeValidity=present`
  with `TomTom-Api-Key`, `Accept-Language: tr-TR`, `Attributes`. Flow segment data stays on classic v4 (no Orbis
  replacement is documented); that endpoint only accepts the `key` query parameter.
- Key: only from Ayarlar › API anahtarları › TomTom (`SecretStore`, `SecretKey.TOMTOM_API_KEY`). Never in source,
  Gradle, BuildConfig, docs or logs. The map's OkHttp interceptor adds it as a header, so it is not in the style URL.
- A key on the phone can always be extracted by someone with the device/APK; encrypted storage does not change that.
  Limit damage in the TomTom dashboard: give the key only the products used (Routing, Map Display, Assets, Traffic),
  and rotate it if it was ever shared (the key pasted in chat on 2026-12-14 must be treated as compromised).
  TomTom's dashboard documents key-level product selection; per-Android-app restrictions were not confirmed in the docs.

## Freemium / quota safeguards (docs.tomtom.com/pricing, read 2026-12-14)
Free monthly amounts: Routing 20 K, Map vector tiles 200 K, Traffic tiles 200 K, Traffic Incidents 2.5 K, Flow segment
20 K. `TomTomQuota` counts locally and refuses at 90 %; the map interceptor answers locally with 429 then. Routes:
one calculation per destination, identical in-flight requests shared, same request reused for 20 s, reroutes ≥ 20 s
apart and only after sustained deviation — never per GPS update. GPS high-accuracy updates run only during guidance.

## Android Auto — assessment (not production)
- The existing Tier-3 `InnovaSurfaceCarAppService` (NAVIGATION category, experimental, off by default) draws Compose
  into the host `Surface` through a VirtualDisplay. MapLibre has no API to render directly into an arbitrary
  `Surface`; putting a `MapView` into that VirtualDisplay is technically possible but GL-in-VirtualDisplay behaviour on
  head units is unverified, and the VirtualDisplay path itself is not approved for production.
- A proper AA navigation app needs `NavigationTemplate` + `SurfaceCallback` (visible/stable areas, pan/zoom via
  `onScroll`/`onScale`), `NavigationManager.updateTrip()` with maneuver/remaining distance/ETA, navigation
  notifications, and the `androidx.car.app.category.NAVIGATION` category reviewed by Google Play.
- Since 2026-12-14 (user decision) the Tier-3 car screen shows INNOVA navigation in that VirtualDisplay, with the
  MapLibre map in TextureView mode. 🟡 GL inside the VirtualDisplay on a head unit is still unverified; if the map
  fails, the screen keeps guidance (maneuver, distance, ETA, voice) and shows a short map error. Tier-2 templates keep
  the `ACTION_NAVIGATE` hand-off.
- Split screen (Coolwalk): the surface is resized → `CarUiRetainer` keeps the state holders, media controller and
  navigation state across the surface recreation (60 s grace), so the screen no longer resets.
