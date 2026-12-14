# INNOVA navigation (TomTom Orbis) — 2026-12-14

## What exists
| Part | Where | Status |
|---|---|---|
| Route calculation (Routing API v3, live traffic, Turkish guidance, alternatives, speed-limit/traffic/toll sections) | `:data:traffic` `TomTomRoutingClient`, `NavigationRepositoryImpl` | ✅ unit-tested against a v3-shaped fixture (MockWebServer); 🟡 not verified with a real key |
| Monthly budget guard (stops at 90 % of the free monthly amount per product) | `:data:traffic` `TomTomQuota` | ✅ tested |
| In-app map: MapLibre Native 13.7.1 (BSD-2-Clause) + TomTom Orbis style `basic_street-dark-driving` with `flow_relative-dark` traffic and `incidents_dark`, restyled to the INNOVA graphite palette at runtime; amber route | `:ui:phone` `InnovaMap` | 🟡 compiles; **not rendered on a device yet** (GL cannot run in Robolectric — screenshots use `RouteSketch`, which draws the same route data without tiles) |
| Guidance engine: snap to route (forward window), next maneuver, remaining distance/time, ETA, arrival, reroute after 3 off-route samples (≥ 40 m or 1.5 × accuracy, ≥ 20 s apart) | `:ui:phone` `NavigationEngine` | ✅ tested |
| Turkish voice (Android TextToSpeech, tr-TR): "300 metre sonra, …", "Şimdi …" | `VoiceGuide` | ✅ phrase tests; 🟡 TTS not heard on a device |
| Destinations: Ev/İş, park yeri, nearby places (fuel, parking, rest, café, restaurant, EV), long-press on the map | `NavigationViewModel` | ✅ |
| Route extras: arrival, traffic delay, delay sections, toll presence, fuel cost (active vehicle consumption × length × average listed nearby price), stations along the route (on demand, ≤ 4 queries) | `NavigationViewModel` | ✅ no value is shown without real inputs |
| Route speed limit during guidance (`sections.speedLimit[].speedRestrictions[type=maximum]`) | `Route.speedLimitAt` | ✅ |

Not done: free-text address search (no supported search source in INNOVA; TomTom Search would be a new paid
product — not enabled). Toll **amounts** on a route (TomTom only marks toll sections; KGM tariffs need entry/exit
stations, which a route does not give) — the preview says "Ücretli yol" and the HGS/OGS calculator stays separate.

## Endpoints and key
- `POST https://api.tomtom.com/maps/orbis/routing/routes/calculate` — headers `TomTom-Api-Key`, `TomTom-Api-Version: 3`,
  `Attributes: routes`, `Accept-Language: tr-TR`; body `traffic: live`, `guidance: instructions`,
  `instructionPhonetics: ipa` (mandatory with guidance), `maxPathAlternativeRoutes: 2` (0 on reroute).
- Map style: `GET https://api.tomtom.com/maps/orbis/assets/styles/0.*/style?apiVersion=1&map=basic_street-dark-driving&trafficFlow=flow_relative-dark&trafficIncidents=incidents_dark`;
  tiles `…/maps/orbis/display/vector/tile/{z}/{x}/{y}` and traffic tiles as referenced by the style.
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
- **Blocker:** reliable map rendering into the car Surface (MapLibre → Surface) without the VirtualDisplay path, plus
  real-vehicle verification. Until then the car keeps the Google Maps navigation intents (unchanged), and INNOVA's own
  navigation runs on the phone.
