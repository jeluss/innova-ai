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
- ✅ QA independent review: H1 + M1/M2/M4–M7 + L1/L2/L5/L10 fixed (see TEST_REPORT.md); M3 documented
- ✅ CI-only timeout test failures fixed (IPv6 localhost on GitHub runners)

Local: 453 unit tests, 0 failures; debug + release APK build.

## Phase 3 — keyless traffic, fewer key prompts (2026-12-09, backend agent worktree)
- 🟡 Traffic works with zero keys: "Trafiği Google Maps'te göster" (official Maps URL, `layer=traffic`) and
  "Eve/İşe trafik durumu" (Ev/İş saved on the phone, `google.navigation:` / car `ACTION_NAVIGATE geo:`); Google
  Maps shows live traffic + ETA. Phone home card, Ayarlar › Trafik, car template "Trafik" tile, car Compose
  weather-screen card. No "anahtar gerekli" state anywhere when no TomTom key exists.
- 🟡 TomTom only under Ayarlar › Gelişmiş › API anahtarları ("isteğe bağlı"); onboarding has no TomTom entry,
  Spotify Client ID collapsed behind "Gelişmiş", "Bu adımı atlayabilirsiniz, her şey anahtarsız çalışır".
- ❌ İBB traffic index: hosts unreachable from the build container (TLS reset) → not verified, not implemented.
  ❌ KGM: no official feed (only an undocumented web-app API) → not implemented. See docs/API_RESEARCH.md §12.
- Not tested on a real phone/car.
## Phase 3 — data layer for new features (merged)
- ✅ `:data:earthquake` — AFAD event service + Kandilli list, merged/de-duplicated; `EarthquakeAlertPoller` (WorkManager-ready). Post-event info, NOT early warning.
- ✅ `:data:pharmacy` — on-duty: İzmir (open data, CC BY 4.0) + Ankara (Eczacı Odası); other provinces `Unsupported` → OSM fallback "nöbet durumu bilinmiyor".
- ✅ `:data:speedlimit` — OSM maxspeed per tile via Overpass, TR implicit defaults from KTY md. 100 ("varsayılan"), OSM speed cameras.
- ⬜ UI wiring, app dependencies, WorkManager worker, settings fields for the earthquake threshold; decision on speed-camera display (KTY md. 101, see docs/API_RESEARCH.md §11.4).
## Keyless media (merged)
- ✅ TV: built-in "Türkiye ücretsiz kanallar" (iptv-org tr.m3u, FTA allowlist, daily refresh, offline cache, hideable)
- ✅ YouTube without key: RSS channel follows, share target + paste link (oEmbed), search hands off to YouTube app
- ✅ Spotify without client id: system media sessions via notification-listener access (now playing + controls)
- ✅ Turkish stream errors (403/404/TLS/network/format); spot check in docs/API_RESEARCH-tv.md (2026-12-09)
- ⬜ Not tested on a phone or in the car; geo-blocked (403) channels need a check from Turkey

Local: 507 unit tests, 0 failures; debug APK build.

## AA compatibility (merged)
- ✅ Root cause of "only media shows": sideloaded Car App Library apps are not shown on real cars even with
  Unknown sources (developer.android.com/training/cars/testing). Media is the only sideload-visible tier.
- ✅ Media: 4-tab root + "Diğer" overflow, group titles, info rows for empty states, local content:// artwork,
  ICY song titles, favourite (heart) custom action, Turkish voice matching, .pls/.m3u, live edge after pause,
  media-button resumption gated by the setting, session error messages
- ✅ Templates: Nöbetçi eczane (call/route), Depremler, Hız sınırı (no cameras, refresh-safe pane), home grid paging for host limits, tinted icons, CAR_SPEED per platform, asked once
- ✅ Copy trimmed per user feedback: no disclaimer/source/attribution rows in car templates or the media tree;
  empty states are a short title only; "Nöbetçi" only with real duty info; default speed limit is just the number
- ✅ Fixed string-name clashes between :car and :ui:car (e.g. car_trip_distance "Mesafe: %1$s" overrode ui:car's
  "Mesafe"); :car's copies renamed car_tpl_*
- ✅ Phone "Veri kaynakları" page (Ayarlar › Hakkında) carries all licence attributions
- ⬜ Not tested in DHU or a car

## Geçiş ücreti (merged 2026-12-10)
- ✅ `:data:toll` — official class-1 tariffs: 5 bridges (15 Temmuz, FSM, Osmangazi, YSS, 1915 Çanakkale) + Avrasya
  Tüneli + 17 motorway matrices (all 20 KGM PDFs, effective 01.01 / 01.07 / 19.10.2026) bundled as
  `assets/toll_tariffs.json` by `tools/toll/build_toll_tariffs.py`; KGM-run tables cross-checked 21/21 with KGM's fare
  form. Avrasya refreshed at runtime from the operator. Calculator handles "bridge included / paid separately".
  Saved routes (Ev → İş) in `files/toll_routes.json`. See docs/API_RESEARCH.md §13.
- ✅ Car template "Geçiş ücreti" (home grid, behind "Diğer" on 6-tile hosts): saved-route totals, bridges/tunnels,
  "Tarife: 01.07.2026" line.
- ✅ App depends on `:data:toll`.
- ✅ Phone "Geçiş ücreti": bridges/tunnels, saved routes, route builder (otoyol → giriş → çıkış), toll sources in Veri kaynakları.
- ⬜ SGS free-flow tables of the Kuzey Marmara / Kuzey Çevre PDFs not imported; 2027 tariffs → rerun the tool.

## Wave 3 UI (merged 2026-12-10)
- ✅ Car UI premium redesign (core/design tokens WCAG AA, 76 dp targets, focus ring, adaptive 800×480 … 1920×720),
  pharmacy / earthquakes / speed-limit sections, park-only WebView browser with "YouTube ana sayfa", D-pad focus tests.
- ✅ Phone UI: 5-step onboarding, "Arabam nerede?" card, YouTube tile → YouTube app, Veri kaynakları page, new toggles,
  disclaimer/meta copy removed (CLAUDE.md UI copy rule). Unknown-sources card: media only; other car screens need a
  Play or UnknownAuto install.
- ✅ Sideload research: Car App Library screens need an install recorded as from Play. Phone-only route without root:
  UnknownAuto (Shizuku + system package installer) — unverified on the CN7; fallback Play internal test track.
- Local: 801 unit tests, 0 failures; `:app:assembleDebug` OK.

## Redesign after user feedback (merged 2026-12-10)
- ✅ Car UI: flat HMI (no bordered cards), car type ≥16 sp (primary ≥24), single-word shortcuts + "Tümü" page,
  media hero + glance column on Home, no truncation (`CarTextOverflowTest` at 914×411, 800×480, 700×480, 1280×720,
  1920×720, 640×360). YouTube kiosk (m.youtube.com, no URL bar, park-only), TV full screen (park-only).
- ✅ Phone UI: flat content-first layout (local PhoneDesign layer), 4×2 one-word shortcut grid, TV full screen
  (landscape immersive, gate always wins).
- ⬜ Not verified on the S21 or the CN7.

## Spotify on Home, Waze traffic map, browser → Google (UI agent, 2026-12-10)
- ✅ Car Home hero / phone "Şu an çalıyor": our player while it plays, else the system media session (Spotify …)
  with working controls (`homeMediaSource`, shared `ExternalMediaState`); idle points to notification access.
- ✅ Car Trafik section (Home dock / Tümü) + phone Ayarlar › Trafik: Waze Live Map embed (no key, checked
  2026-12-10, API_RESEARCH §14), only embed.waze.com pages, no keyboard on the car, re-centre > 1 km / ≥ 60 s.
  Not gated by park state (read-only map).
- ✅ Tarayıcı starts on / home button → Google; YouTube kiosk unchanged.
- ⬜ Waze embed inside a WebView, Spotify session on Home: not verified on the S21 or the CN7.

## Open follow-ups
- Orchestrator: ARCHITECTURE.md §3 ("missing key → 'Anahtar gerekli'") and DESIGN.md weather screen ("TomTom
  anahtarı gerekli" state) are outdated for traffic — traffic now renders the keyless view.
- ✅ Tier 3 surface host: `LocalCarNavigator` → `CarContext.startCarApp(ACTION_NAVIGATE, geo:)`, `carDarkMode` from
  `CarContext.isDarkMode` (session config changes), stable-area insets, back routed (content BackHandler → KEYCODE_BACK
  → screen stack; Presentation never dismissed), rotary/touchpad only via pan mode (onScroll → D-pad focus keys,
  onScale → next/previous, "Seç" map action → DPAD_CENTER). Robolectric only; not verified in DHU or a car.
- ✅ ui/car `BackHandler` in CarFrame (touch-screen back: up, then Home; free at Home); ARCHITECTURE §5 updated.
- Re-check the İBB "Trafik İndeksi Web Servisi" from a Turkish network before any adapter.
- SpotifyController.canPlayOnDemand; subtitles for LocalMediaItem.subtitleUri in :media
- Turkish text for AppError reasons; attribution strings (OSM, Open-Meteo, TomTom, Radio Browser) in UI
- CarUiLocationSource → core:location LocationProvider; auto-start trip on AA connect
- onboardingStep in AppSettings (phone uses its own SharedPreferences now); English translations
- Share ui:car video players / phone icons via core:design (currently duplicated)

## Real-device verification (requires the user + car) — none done yet
- ⬜ App appears in AA launcher (media) on CN7
- ⬜ Media card next to Google Maps in split screen
- ⬜ Steering-wheel next/prev
- ✅ 2026-12-12 (user, CN7 + S21): POI car app visible on the real head unit after installing APK #36 with
  UnknownAuto (Shizuku). Home grid shows all 9 tiles; Spotify in the AA media bar. Screens inside not yet reported.
- ✅ 2026-12-12 (user, CN7): experimental surface screen renders on the head unit (APK #36); reported: did not fit
  (scrolling, menus cut off), slight stutter. Fixes below in APK #38, not yet re-tested. Maps-guidance question open.
- ℹ️ Coolwalk: a NAVIGATION-category app takes the main area; side cards hold media apps only, so the custom screen
  cannot sit next to Maps. INNOVA's own radio/local playback shows in the media card.
- ⬜ Car speed signal availability (decides car-screen video)
- ⬜ Keyless media: notification access + "Kısıtlanmış ayarlara izin ver" on the S21 (sideloaded), Paylaş → INNOVA Drive from the YouTube app, free TV channels from Turkey

## Data layer speed-up — "Yakınımda" etc. (2026-12-11, backend agent worktree)
- ✅ Overpass: hedged failover (2 s) across overpass-api.de / ovp.dresel.systems (TR+Europe extract, verified) / maps.mail.ru,
  health ranking + cooldown, ≤ 2 requests per instance, identical in-flight queries shared, `[timeout:10]` + `qt`,
  12 s per-instance cap. Measured from the container: 12.8–27 s → 0.4–1.0 s (first query 3.9 s).
- ✅ Stale-while-revalidate (`cacheFirst` / `cacheFirstFlow`) for places, pharmacy, fuel stations+prices, weather,
  speed-limit tiles; new default `observe…()` stream methods on the repository interfaces (core:model, additive).
- ✅ Fuel prices in parallel with per-source deadlines (52.8 s → 6.0 s cold; EPDK slow, keeps filling the cache).
- ✅ Nominatim reverse results on disk (30 days); weather forecast + place name in parallel.
- ✅ `NearbyPrefetcher.prefetch(point)` (core:network) + `LocationProvider.quickLocation()` (core:location).
- ✅ App wiring: prefetch on app start, MainActivity.onStart and every car connect; `quickLocation()` first in
  `CarUiLocationAdapter`.

## Tier-3 surface fit + stutter, after first CN7 test (2026-12-12, Android Auto agent worktree)
- 🟡 Own VirtualDisplay density: `clamp(min(hostDpi, usableH·160/400, usableW·160/640), max(120, ⌈hostDpi·2/3⌉), hostDpi)`,
  decided 300 ms after the area callbacks settle, remembered per surface (no re-creation on reconnect).
  CN7-like numbers (800×480, 240 dpi, 76 px "Menü" band, 90 px dock): usable 533×209 dp → 800×314 dp;
  800×390 dp once `:ui:car` keeps the action-strip box free (`CarSurfaceChrome.topEndReserved`, opt-in flag).
- 🟡 `CarSurfaceContent.Content(..., chrome: CarSurfaceChrome)`: `hostShowsClock` (AA's dock clock) + `topEndReserved`.
- 🟡 Perf: same-size new Surface swapped into the display (no UI rebuild), insets/chrome state written only on change,
  fling keeps the host's velocity, 250 ms drag idle, host Surfaces released; HW acceleration explicit (was already on).
- 🟡 Diagnostics prefs `car_surface_metrics` (width, height, host_dpi, used_dpi, stable, visible, content, updated_at).
- ⬜ Not verified on the car. Next drive: read Tanılama metrics (real stable/visible areas, host dpi).

## Car UI fit + stutter, after first CN7 test (2026-12-12, UI/UX agent worktree)
- 🟡 Compact tier (`CompactCarSizes` + `compactCarTypography`) for frames < 380 dp tall: 56 dp targets, 48 dp status
  bar, 72 dp rail. Home is one non-scrolling screen down to 520×300 dp (hero 64–72 dp art / 56 dp controls, glance
  drops lines by priority via `PriorityColumn`, speed sign moves to the status row, dock 4–5 + "Tümü").
- 🟡 Rail: when not every section fits, the last slot is "Tümü" (all apps); no section is unreachable from the rail.
- 🟡 `InnovaCarRoot(showStatusClock, topEndReserved: DpSize)`: no duplicate clock under AA; status row ends before the
  "Menü" box, immersive screens start below it. Wired in IntegrationModule (`handlesTopEndReserved = true`). CI #38 ✅.
- 🟡 Fuel kind pills: "Dağıtıcı" / "İstasyon" / "Bölge" (never ellipsized; pill wraps under the price).
- 🟡 Recomposition: frame/Home/hero no longer recompose on position ticks (500 ms), live speeds or the minute clock;
  progress line reads position in its draw pass; external artwork decoded once per key, downsampled ≤ 384 px.
- 🟡 Phone Tanılama › "Araç ekranı" from `car_surface_metrics` (hidden when absent).
- ✅ Screenshots at 520×300 … 1920×720 incl. 800×314 / 800×390 (+ "Menü" box); overflow + no-scroll tests.
- ⬜ Not verified on the car.

## Battery pass after user report "çok şarj yiyor" (2026-12-12, orchestrator)
- ✅ Trip recording (high-accuracy GPS every 2 s) stops when Android Auto disconnects; before, a trip started in the
  car kept GPS on until stopped by hand.
- ✅ No nearby prefetch on process start (system starts the process in the background for workers / listener binding);
  only on car connect and MainActivity.onStart.
- ✅ Earthquake worker never turns on GPS once a coarse area is known: `LocationProvider.lastKnownLocation()` (new,
  default null) → stored area → one network-level fix only before the first area.
- ✅ Car media position tick 500 ms → 1 s; other apps' artwork scaled to ≤ 384 px JPEG and cached per bitmap.
- ⬜ Not measured on the S21. Ask the user for Ayarlar › Pil › kullanım to see INNOVA's real share.

## Park modu removed: automatic PARKED (2026-12-12, Android Auto agent)
- ✅ No manual "Araç park halinde" step. `PARKED` is automatic: car connected + car speed 0 for ≥ 30 s (was 5 s +
  tap) + fresh GPS < 3 km/h. New `MotionState.STOPPED` = hold running; the confirm API and the "user confirmed"
  state field are gone from `:core:model`. Moving rules, stale-speed handling and "no speed → never PARKED" unchanged;
  GPS 3–8 km/h while the car says 0 now restarts the hold; zero samples before connect do not count.
- ✅ Car UI: locked video/YouTube panels show title + reason only ("Araç durduktan kısa süre sonra açılır");
  "Park modu" status chip removed. Phone Tanılama: "Park onayı" row removed, motion "Durdu".
- ✅ `SafetyControllerImplTest` rewritten for the 30 s policy; ui/car, ui/phone, car fakes/tests updated.
- ⬜ Not verified on the car (whether the CN7 host keeps sending 0 km/h samples while standing still matters:
  without fresh samples or a fresh GPS fix the stale-zero rule keeps it out of PARKED).

## Car UI v4 "open, engineered" design after user report "fazla box" / "AI yapmış gibi" (2026-12-12, UI/UX agent)
- 🟡 Tokens: neutral graphite palette (no blue cast), one accent = signal amber (#FF9E2C / light #9A5200), red only
  for warnings, neutral white focus ring; large numerals Light + tabular + tight tracking. Contrast test green.
- 🟡 core:design without boxes: text tabs over a hairline with an amber underline, text filter toggles, rail = amber
  icon + edge bar (no fill), list rows on the canvas with hairlines and a leading selection bar, icons without
  wells/circles, hairline monogram/tag, outlined secondary button, neutral play disc, 2 dp amber progress line,
  `Panel()` flat by default (elevated = surface + hairline), radii 8 dp. New: `ShortcutItem`, `shortcutItemWidth`,
  `VerticalHairline`, `Modifier.selectionBar`, `Modifier.hairlineEdge`, `LineEdge`, `ListRow(divider)`.
- 🟡 Car screens: Home hero on the canvas | hairline | glance (Light °/price numerals, small grey ₺), inline dock under a
  hairline; Tümü and Yakındaki yerler as menus in columns; Now Playing without ambient wash; fuel kind shown once
  (inline detail no longer repeats "Dağıtıcı"; wide detail shows kind/time once), "Rota" beside the prices so it stays on
  screen at 800×390 / CN7; weather hourly band between hairlines; quake magnitude as a numeral; underlined search field.
- ✅ `testDebugUnitTest` + `:app:assembleDebug` green; screenshots regenerated (`docs/screenshots/car/`, new trip /
  places / settings / pharmacy / earthquakes / day at 800×390).
- ⬜ Not verified on the car (night glare of the white play disc and amber CTA, hairline visibility on the CN7 panel).

## Phone UI v4 (2026-12-12)
User: "arayüzü biraz daha modern ve teknolojik … fazla box kullanmamaya çalış", then "must not look AI-generated".
Only `:ui:phone` changed (no core:design / ui:car edits).
- ✅ Phone design layer (`ui/phone/.../components/`): neutral hairlines / pressed tone derived from `textPrimary`
  alpha; one radius (8 dp token); 4 type steps (28 / 20 / 17 / 13–15 sp), big Light tabular figures with tight tracking
  (`HeroFigure`, unit smaller and dimmer, steps down to fit at font 1.3); sentence-case section labels (no uppercase
  captions). Text tabs with a 2 dp accent underline (settings, filters, TV) instead of filled segments/pills; toggle
  chips are outlines; `SecondaryButton` = 1 dp outline, new `QuietButton` (neutral text) and `TextActions` (text
  actions aligned to the text edge, wrap at large fonts); underline text fields; square-ish toggle; numbered steps
  without discs; `SoftIcon` is now a bare glyph; `InfoPill` / `ValueBadge` are plain coloured text; no gradients/glows.
- ✅ Home is a dashboard: wordmark + network dot, vehicle status line as the lead ("Araç bağlı" 28 sp, dot + motion,
  quiet "Araç ekranı" / "Uyumluluk"), "Arabam nerede?" as a hairline-bounded block with a text action, now playing as
  the screen's single surface (neutral `textPrimary` play disc, 2 dp progress rule), fuel price | temperature as hero
  numbers, then a two-column icon + label destination list (no tiles, no greeting/date).
- ✅ Button pairs removed: pharmacy (Ara / Yol tarifi), trip (park yeri, geçmişi sil), API keys, media sources, toll
  builder, traffic, compat. One filled button per screen; onboarding "Şimdilik atla" is outlined while the step's own
  action is open. Monograms are outlined, not filled. No screen mentions "park onayı".
- ✅ 35 phone screenshots regenerated (`PhoneScreenshotTest`) → `docs/screenshots/phone/`; 180 `:ui:phone` tests green.
- ✅ Re-rendered after merging the car palette (graphite + amber); full suite 1146 tests green.

## Accent colour (2026-12-13)
- ✅ `AppSettings.accentColor` (`AccentColor`: AMBER default, PURPLE, BLUE, RED, YELLOW, GREEN) persisted as
  `accent_color` in DataStore; unknown values fall back to amber.
- ✅ `:core:design`: `AccentPalettes` + `InnovaColors.withAccent()` (only primary/primaryMuted change), `InnovaTheme(accent=)`,
  shared `AccentPicker` (round swatches, check mark, `minTouch` hit boxes, focusable, radio semantics).
- ✅ Picker in phone Ayarlar → Görünüm ve dil → "Vurgu rengi" and car Ayarlar → "Vurgu rengi"; phone app and car UI
  follow the choice live. (YouTube share activity still uses amber.)
- ✅ Tests: every accent × dark/light passes WCAG AA (`TokensContrastTest`), settings round-trip, phone picker
  write-through; `:core:design` 17, `:core:settings` 12, `:ui:car` 334, `:ui:phone` 189 green.
- ✅ Screenshots: `docs/screenshots/car/*accent*`, `docs/screenshots/phone/*accent*`, settings re-rendered.
- 🟡 Not verified on a real phone / car.

## Design v5 "cam kokpit" — car screen (2026-12-13)
- ✅ Chosen by the user from three directions (design canvas). Weather-adaptive sky only on the Weather tab.
- ✅ `:core:design`: `WeatherScene` + `sceneFor()`, `CarBackdrop`, `GlassTokens` / `SceneTokens`, `InnovaGlass` /
  `LocalGlass` / `glassPanel()`, `ProvideInnovaColors`; glass variants of NavRail, ListRow, SegmentedTabs, ShortcutItem, Panel.
- ✅ `:ui:car`: frame backdrop (crossfade to the weather scene on the Weather tab), new section transition, glass
  Home cards and dock, glass Weather cards with a larger temperature.
- ✅ Tests green: `:ui:car` 334, `:ui:phone` 189, `:core:design` 17. Car screenshots re-rendered (`docs/screenshots/car/`).
- ✅ v5.1 "gece mavisi" after the user's reference image: night-blue backdrop with accent light wave, navy glass,
  default accent Mavi, glowing ring play button, accent-bordered selected rows, glass dock bar, Tümü tile grid,
  wave artwork fallback. Tests: `:ui:car` 334, `:ui:phone` 189, `:core:design` 17, `:core:settings` 12.
- ✅ Accent picks the whole car theme (backdrop, glass, edge light) — `GlassStyles`, `GlassContrastTest`.
- ✅ Home v5.3 after the user's reference: weather sky with mountains behind a big clock/date and illustrated weather,
  media card, navigation card (home favourite → Maps), tiles with best fuel price; sunset sky at golden hour; fits
  every tested size incl. CN7 (914×411, 700×480). Tests: `:ui:car` 343, `:ui:phone` 189, `:core:design` 19.
- 🟡 Not verified on the real car (watch for stutter on the CN7; backdrop and scene are static to keep it cheap).

## Phone v5 redesign (2026-12-14)
- ✅ Glass phone theme after the user's reference (dark), new bottom nav (Ana Sayfa · Araç · Yolculuk · Ayarlar),
  brand splash, home sky weather card + 3×2 tiles, "Tümü" screen.
- ✅ New `:data:vehicle` (Backend): vehicles + maintenance in a JSON file on the phone (`VehicleStore`, 6 tests).
- ✅ New phone screens: Araçlarım, Bakım, Yakıt (average / nearest / cheapest / cost calculator), Hava, Yolculuk tabs.
- 🟡 Not verified on a real phone yet.

## Repository sync (2026-12-14)
- ✅ Merged the PR base into the v5 branch; kept both data-module ownership rows in `ARCHITECTURE.md`.

## Speed limit, parked video, TomTom navigation (2026-12-14)
- ✅ Speed limit no longer flickers on the same road: `SpeedLimitStabilizer` (hold ≤ 60 s / 1 km, 2-sample hysteresis
  for road changes, "—" for roads without data). 12 new tests. 🟡 not driven on a real road yet.
- ✅ Parked-video lock: fixed session overlap wiping the speed signal, zero sample before the connection report,
  reconnect without a new speed sample (listener re-registered), GPS multipath noise (speed accuracy). Safety policy
  unchanged (car speed 0 for 30 s, movement relocks at once). Tanılama shows why video is locked. 6 new tests.
  🟡 not verified in the car.
- ✅ TomTom Orbis Routing v3 + quota guard + map HTTP client (`:data:traffic`), incidents moved to Orbis v2.
- ✅/🟡 Phone navigation (`:ui:phone` navigation/): MapLibre map, destinations, route preview with alternatives,
  guidance engine, Turkish TTS, rerouting, error states — logic and UI tested; **the GL map and TTS were not run on a
  device**, no request with a real key was made. See docs/NAVIGATION.md.
- ⬜ Android Auto navigation: assessed (see the next section for the car-screen implementation).

## Car navigation, split screen, auto trips (2026-12-14, branch claude/car-nav-split)
- ✅ Speed limit, 2nd round: one shared lookup per car UI (screen switches no longer restart it → no blank sign);
  fix age measured from the start of the lookup (slow tile downloads made fresh fixes look stale). 🟡 not driven.
- ✅ Car rail: "Navigasyon" added, "Yolculuk" back (priority after Medya; short screens get "Tümü" for the rest).
- ✅ Own navigation on the car screen (user: no Google Maps): `:core:navigation` (shared session, engine, voice,
  MapLibre map), TomTom Search address search (phone + car), car pick / preview / guidance screens with map + media side by
  side, stacked layout for narrow/split windows, guidance chip on other screens. Every "Yol tarifi" (phone + car)
  opens it. 🟡 map inside the car VirtualDisplay, TTS and a real TomTom key not verified on a device.
- ✅ Trips record automatically: start when the car moves (AA connected), end after 3 min standing or on disconnect;
  manual start/stop removed from the car screen. 🟡 not driven.
- ✅ Media controls: one media bar for INNOVA's player and external sessions (Spotify) on every screen, also on short
  screens. Split screen: car UI state survives surface recreation (`CarUiRetainer`).
- ✅ YouTube / browser fit: 16:9 boxes fit narrow windows (`fitAspect`), wide viewport, HTML5 full-screen video,
  kiosk controls in a side column instead of over the page. 🟡 not seen on the CN7.
- Tests: CarNavTest (behaviour + screenshots), TomTomSearchTest, NavigationSessionImplTest, AutoTripRecorderTest,
  NavigationViewModelTest.

## Navigation design, stops, preferences, voice, trip history (2026-12-15)
- ✅ Map redesign + junction glyphs + signposts + speed readout; car map takes drags/pinches directly; no mid-word line
  breaks anywhere (WordFitText, CarWordBreakTest at 8 sizes). APK a28f1d3 sent.
- ✅ Stops on the route (car + phone), route preferences and Ayarlar › Navigasyon (phone), saved places (car list),
  voice address search (car SpeechRecognizer, phone system dialog; new RECORD_AUDIO permission, asked only on the phone).
- ✅ Car trip screen: "Şimdi / Geçmiş", live speed, total km, past trips with the recorded path; phone trip detail
  with the path on the map and a speed chart.
- 🟡 None of this seen in the car yet; TomTom key not used in a real request from here.

## Navigation map-first + 3D map look + search fixes (2026-12-16, UI/UX worktree)
- ⬜ not verified on the car (Robolectric layout tests + MapLibre GL JS harness renders only).
- Car Navigasyon is map-first (Android Auto split-view grammar): no status row, the map fills the content area in
  pick (wide), preview and guidance; maneuver card top-start, ETA strip bottom-start, compact media card (art, title,
  play/pause, next; tap → Now Playing / Spotify tab) bottom-end. Narrow / split / portrait: cards stack along top and
  bottom; AA's "Menü" box (`topEndReserved`) is kept free (`LocalTopEndBox`, `navOverlay`). Camera keeps the car in
  the free area right of the card column. Sizes tested: 800×314/390/480, 700×480, 1024×600, 1280×720, 1920×720,
  2560×720, 560×480 split, 540×960 portrait (`CarNavTest.guidanceLayout_*`, `NavOverlayTest`).
- Map: route drawn above roads + traffic-flow lines (it was under TomTom's traffic lines: the first symbol layer of
  the Orbis style is a road-arrow layer), under 3D buildings; junction arrow above buildings, larger; 3D buildings
  shaded by height + vertical gradient + style light (both themes); POI icons, house numbers, neighbourhood names and
  jam pills hidden while guiding; tilt 58°, guidance zoom ≥ 15.5. Harness renders: docs/screenshots/map/.
- Fixed: whole car frame content (incl. the map) was disposed and recreated whenever a sub-level opened/closed
  (search results, preview, stop picker) — memoized back lambdas in conditional branches of CarFrame.
- Search (car): results belong to the text (editing drops them), late answers for older queries dropped, clear cancels,
  1-letter "Ara" keeps the keyboard, whitespace normalised, duplicate ids once, search errors no longer read "Rota
  alınamadı". Phone: loading at once on new text (no stale list), same text = no request, error lines by kind.
- Guidance on a real TomTom route (296 points, 26 instructions incl. U-turn + roundabout): instructions advance in
  order, announced, arrival, reroute after 3 off-route fixes (`RealRouteGuidanceTest`).
- Open (data owner): TomTom Search names Street results by the neighbourhood ("Kocatepe" for İstiklal Caddesi) —
  real Orbis free-form addresses start with the neighbourhood; patch + real fixture prepared, not applied here.
- Local: 1369 unit tests, 0 failures; `:app:assembleDebug` OK.

## Resume instructions (if the session is interrupted by usage limits)
1. `git log --oneline -5`; `git worktree list` — agent worktrees under `.claude/worktrees/agent-*` hold wave-1 work
   (Android Auto: :media/:car/:core:safety · Backend: core:network/settings/location + data:fuel/weather/traffic/places/trip/radio ·
   UI: core:design + ui:car). Check each with `git -C <wt> log --oneline -3` and `git -C <wt> status`.
2. Merge finished worktree branches into `ccr-8edd0bca-hu7qgn`, wire Hilt adapters (CarUiLocationSource → core:location,
   car surface content → InnovaCarRoot, CarComponentSwitcher ← settings), build `:app:assembleDebug`, push.
3. Wave 2 merged. Remaining: QA findings, open follow-ups above, CI timeout-test diagnosis.
4. Test APKs: GitHub Actions → latest run on this branch → Artifacts → INNOVA-Drive-apk-<run>.

## 2026-12-16 — real-car feedback round (search, keyboard, nav, media full screen)
- 🟡 Place search: `CompositePlaceSearchRepository` — TomTom first; weak answer → keyless Nominatim (≤1 req/s, 10 min cache, retry without "sitesi/konutları…") + Yandex Geocoder (user key, optional). "Şenser sitesi" → Şenser Konutları, Yenimahalle. Yandex parser fixture-only (no real key yet).
- 🟡 Ayarlar › API anahtarları: Yandex Geocoder key card.
- 🟡 Car keyboard: synthetic drags end with CANCEL (phantom key presses from wobbly taps), full-cell hit areas, layer consumes touches, keys ≥56 dp, back closes it, atomic query append.
- 🟡 Home while guiding: map pane ~60–65 % + media/glance (wide), guidance card (split/portrait); corner media card folds (default folded when the host shows a dock).
- 🟡 Nav: route preview while guiding; stale reroute / arrival-hold race fixed; route drawn above 3D buildings, driven part trimmed; 52 dp nav arrow; map icon density fix (markers were ~3.5× too small on the car display).
- 🟡 Media full screen: TV/YouTube/browser full screen on a black canvas at the stream's real aspect, fit/fill toggle, runs under the host top-end band (CarFrame `LocalImmersiveRequests`, `fillsTop`); browser chrome one 56 dp row + page full screen; YouTube kiosk own search panel (car keyboard).
- ⬜ Real-car check of all of the above on CN7. ✅ YouTube keyboard atomic append (Browser/Kiosk/Radio already read live Compose state).
- 🟡 (2026-12-17) Tap latency: section switch no longer waits for an enter animation (composed in the tap frame); media bar never clipped (compact controls on short bars, Trip grid shrinks at 800×314); fuel price removed from Home.
- 🟡 Nav: ETA/km from TomTom-scaled route metrics (traffic-weighted time, arrival hysteresis), junction diagram + "Sonra" row, traffic bar "+n dk", green/blue signposts, own Turkish voice phrases, Google TTS best tr voice + ducking (TTS_SERVICE query in manifest).
- 🟡 Speed cameras (OSM via Overpass, tile cache 7 d): badge + "500 metre sonra hız kamerası" + average-speed corridor; **opt-in** Ayarlar › Navigasyon › Hız kamerası uyarıları, off by default (KTY md. 101).
- 🟡 Tunnel mode: dead reckoning along the route (no fix >2 s / accuracy >50 m, cap 3 km / 3 min), no reroute while estimating, smooth recovery; "Tünel" pill.
- 🟡 (2026-12-17) Phone Ayarlar redesign: 7 groups of value/switch/chevron rows, no footers or explainer subtitles (`SettingsGroup` has no `footer`), new Sürüş yardımı + Yakıt sub-screens, API anahtarları list + per-key sheet, Veri kaynakları plain list. `:ui:phone` 265/265.
- 🟡 (2026-12-17) Phone setup wizard redesigned: 5 steps, thin progress bar, one title + one line, live-state rows, Geri/İleri/Atla/Başla fixed; Mikrofon in İzinler; Spotify Client ID via shared key sheet; no explainer subtitles/hero cards. `:ui:phone` 280/280.
- 🟡 (2026-12-17) Navigation offline: guidance continues without internet; failed/offline reroute keeps the old route ("Çevrimdışı · yeni rota bekleniyor"), Backoff retries (≥10 s … 5 min, max 8), no request while offline, immediate retry on reconnect; MapLibre ambient cache 150 MB, local fallback style, live traffic hidden offline (no corridor prefetch: TomTom terms); on-device TTS voice offline; "İnternet yok" + retry + saved/recent places. ✅ Offline TomTom attempts (routing + map tiles, transport failures) are refunded from the local budget.
- 🟡 (2026-12-17) Home while guiding: no MapLibre map any more — Canvas route preview (heading-up, driven part dropped, traffic colours, car arrow), redrawn only when moved ≥15 m / turned ≥20° and at most every 2 s. Nav map already disposed when leaving NAV (now tested). Device battery/gfxinfo check pending.
- ✅ (2026-12-17) Full car screen (Tier 3 surface) always on, user decision: manifest enables the surface service and disables POI; CarComponentSwitcher re-applies it at start-up (overrides states stored by older builds); "Gelişmiş araç ekranı" setting and dialog removed. Safety gating unchanged.
