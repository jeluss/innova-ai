# INNOVA Design Language

## v5 — cam kokpit (2026-12-13) — car screen, dark theme; supersedes v4 where they conflict

The user asked for a more premium, modern car UI. Phone and light theme stay v4.
- **Backdrop**: every car screen sits on `CarBackdrop` (deep graphite gradient, soft light top-left, faint accent bloom
  bottom-right). The **Weather tab** instead shows `WeatherScene` — the sky of the current weather (clear day with sun
  glow, partly cloudy, cloudy, fog bands, rain, snow, storm, clear/cloudy night with moon and stars), chosen by
  `sceneFor(condition, isDay)`. Scenes are static (drawn once, no animation) and end in a dark scrim for legibility.
- **Glass**: raised surfaces are translucent graphite (`GlassTokens.fill`) with a 1 dp light edge and 20 dp corners
  (`Modifier.glassPanel()`, `Panel(elevated)`, mini player). Home's media hero and glance column are glass cards.
- **Rail**: a floating glass column (24 dp corners, 8 dp margins); the selected section is an accent-tinted 16 dp tile
  with a soft accent glow behind the icon (no edge bar).
- **Lists**: each `ListRow` is its own soft tile (white 7 %, 16 dp corners, 6 dp apart) instead of hairlines;
  selected = accent tint + bar. **Tabs**: selected tab is a soft pill with a short accent underline.
  **Dock / launcher**: `ShortcutItem`s are glass pills.
- **Transitions**: new section fades in, rises 1/40 of its height and settles from 96 % scale (280 ms, decelerate);
  the old one fades out in 140 ms. Reduced motion snaps, and the backdrop then switches without a crossfade.
- Implementation: `InnovaGlass(enabled)` (car frame, dark theme only) swaps surface tokens; components check `LocalGlass`.

**v5.1 "gece mavisi" (same day, user reference image).** Night-blue instead of graphite: backdrop #0C172B → #03060C
with a cool light top-left and a signature **accent light wave** along the bottom (bright 1.5 dp line over wide faint
glows); navy glass (`GlassTokens.fill` #0B1424 @ 72 %) with a cool #9DB8E8 edge; default accent **Mavi** (users keep
their choice). Play/pause = glowing accent ring on dark glass with an accent glyph. Selected list row = accent border +
12 % accent fill. Selected rail tile = 18 % accent + accent edge + glow. Home dock = one glass bar. Tümü = a grid of
glass tiles (icon over label). Missing artwork = accent light waves on navy instead of a grey glyph tile.

**Accent = whole theme (v5.2).** The car backdrop, glass panels and their edge light follow the accent
(`GlassStyles` in Tokens.kt): Mavi night blue, Mor deep violet, Kırmızı bordeaux, Sarı dark amber, Yeşil emerald,
Turuncu dark copper. `GlassContrastTest` keeps text and accent ≥ 4.5:1 on every backdrop, panel and row.


**Home v5.3 (user reference, 2026-12-14).** Behind the Home header the current weather's sky with two mountain ridges
(`HomeSkyBackdrop`), fading into the theme backdrop; golden hour (±1 h around sunset / sunrise, clear or partly cloudy)
shows a sunset sky. Header: big clock + long Turkish date (+ speed limit when known) on the left; an illustrated
`WeatherGlyph`, temperature, condition, today's high/low and place on the right (taps to Weather). Below: the media
card (left, 54 %) and a column with the navigation card (Eve git → Google Maps when a home favourite exists, else
Yakınımda) over a 2×2 grid: best fuel price, Trafik Durumu, Yakınımda, Tüm Uygulamalar. Short head units (CN7):
the header gets one line for weather and navigation becomes a tile; below ~540×290 dp content the card layout stays.

## v4 — open, engineered (2026-12-12) — supersedes every conflicting rule further down

User feedback: "arayüzü biraz daha modern ve teknolojik bi hale getirebilir miyiz, fazla box kullanmamaya çalış"; the
previous UI read as "box soup" and as "made by an AI". v4 is designed like a restrained OEM head unit (Porsche Taycan,
Polestar 2, BMW iDrive 9, Volvo): neutral, flat, engineered, typography does the work. Car and phone follow the same
text. Hard constraints are unchanged (CN7 compact tier, Home never scrolls, rail "Tümü", 56 dp targets in the compact
tier, no ellipsized labels where `CarTextOverflowTest` forbids it, safety UI behaviour, short Turkish copy).

**Palette (`Tokens.kt`).** Neutral graphite with no blue cast: dark `background` #0B0B0C, `surface` #151516,
`surfaceElevated` #1D1D1F, `surfacePressed` #2A2A2D; light #F2F2F1 / #FFFFFF / #E9E9E8 / #DCDCDB. Text is white (dark) /
near-black (light) in three steps (`textPrimary` #F2F2F2, `textSecondary` #A3A3A3, `textTertiary` #888888 on dark).
ONE accent: **signal amber** (`primary` #FF9E2C dark, #9A5200 light). Why amber: it is the colour of instrument-cluster
illumination, reads instantly in sunlight on a dark panel, is easy on night vision, and never collides with the blue
of Google Maps running beside us in Android Auto split screen. Red (`warning` #FF6B5E, `danger` #FF4A4A) is for warnings
only; `success` green only for true positives (on-duty pharmacy, open place). `AlertTone.INFO` is neutral grey.
The focus ring is neutral white (dark) / near-black (light), never the accent.

**User accent (2026-12-13).** Mavi is the default since v5.1 (was amber); the user can pick another accent in Ayarlar → Görünüm ve dil →
Vurgu rengi (phone) or Ayarlar → Vurgu rengi (car): Mor #B794FF/#6A3FC0, Mavi #5AAEFF/#0B5CB0, Kırmızı #FF6B7D/#B4243A,
Sarı #FFD23F/#735A00, Yeşil #4FD27F/#1B7339 (dark/light). Only `primary` / `primaryMuted` change (`withAccent` in
Tokens.kt); greys, warning/danger red, success green and the neutral focus ring stay the same, and every accent passes
the same WCAG AA checks (`TokensContrastTest`). The rules below about *where* the accent appears apply to every accent.
Note: with Kırmızı the accent is close to the warning red; with Yeşil close to `success`.

**Where the accent may appear** (and nowhere else): the selection bar of the rail / tabs / list row, the selected
filter's label, active icons (selected rail icon, shuffle/repeat on, favourite star), progress and seek lines, the one
call-to-action button of a screen (`PrimaryButton`: "Rota", "Radyoyu aç", "Park yerini kaydet"), the compass needle.
Decorative icons, section icons, weather icons and per-row actions are neutral.

**Surfaces.** Content sits on the canvas. Grouping is done with spacing, alignment, typography and 1 dp hairlines
(`outline` ≈ 11 % white / 12 % black; `Hairline`, `VerticalHairline`, `Modifier.hairlineEdge`). At most one raised
surface per screen (`Panel(elevated = true)`: `surface` tone + hairline, flat, never a gradient) — e.g. the mini player.
`Panel()` without `elevated` draws nothing. No glows, no radial/ambient gradients, no blur, no shadows, no tinted icon
circles, no pastel accent washes. Labels over video or thumbnails get a small `background`-at-82 % backing (legibility,
not decoration).

**Radii.** 8 dp (`shapes.small`) for controls, rows, artwork and the one raised surface; square ends for lines and
bars. `shapes.medium` / `large` stay in the token set for source compatibility but are not used by v4 components.

**Typography.** Numbers are the hero: large numerals (`display`, `numericLarge`, `numericHero`) are Light, tabular
(`tnum`) and tightly tracked (−1 … −2 sp); units are smaller and dimmer than the value (`43,48` + small grey `₺`, one
text). Text uses Normal / Medium only. Small labels are sentence case (`overline` is Normal, 0.2 sp) — no decorative
uppercase captions. Keep to 3–4 visible size steps per screen: hero numeral, title, body, caption. Status-bar clock and
temperature in Light tabular digits.

**Selection, press, focus.** Selected = accent text/icon + a thin accent bar (rail: 3 dp on the rail's leading edge;
tabs: 3 dp under the label on the row's hairline baseline; list rows: 3 dp on the leading edge; filters: 2 dp under the
label). Pressed = brief neutral `surfacePressed` tone. Focused (rotary / D-pad) = 3 dp neutral ring with a background
gap + `focusFill` (white 8 %), always clearly visible. Disabled = 38 % alpha. Visuals may be lighter than the hit area:
every target keeps `minTouch` (76 dp car / 56 dp compact / 48 dp phone) through invisible padding.

**Components (core:design).**
- `NavRail` / `NavRailItem`: icons on the canvas, hairline on the rail's end edge, selected = amber icon + edge bar.
- `SegmentedTabs`: text tabs at natural width, left-aligned, over one hairline baseline; scroll when they do not fit.
- `InnovaChip`: text (+ icon) toggle, no pill; selected = amber label + 2 dp underline.
- `ListRow`: no fill ever; hairline under each row on the car (`divider` param); selected = leading amber bar.
- `RowIcon`, `Tile`, `TintedIconCircle`: icons stand alone (no wells, no circles). `ShortcutItem` (new): inline icon +
  one-word label (Home dock, Tümü menu, any launcher list); `shortcutItemWidth()` for fitting.
- `Monogram`: two letters in a hairline square. `InfoPill`: hairline tag, no fill. `LiveBadge`: red dot + "CANLI".
- `PrimaryButton`: the one amber CTA (label wraps to two lines before it would ellipsize). `SecondaryButton`: hairline
  outline, no fill. `GhostButton`: amber text. `InnovaIconButton(filled = true)`: hairline ring, not a filled circle.
- `PlayPauseButton`: neutral white (dark) / black (light) disc; prev/next are plain icons.
- `ThinProgressBar` / `Seekbar`: 2 dp square line, hairline track, amber fill; tabular times.
- `Modifier.selectionBar(...)`, `Modifier.hairlineEdge(...)`, `VerticalHairline()`: draw-phase lines (no layout, no
  recomposition while they fade).

**Layout.** Strict grid with deliberate asymmetry and one dominant element per screen. Home: media hero left
(artwork + title + transport on the canvas, amber progress line along its bottom edge) | vertical hairline | glance
column (speed sign, Light temperature numeral, Light fuel price); a hairline, then a left-aligned dock of inline
shortcuts ending in "Tümü". Tümü / Yakındaki yerler: a menu in columns (icon + label over hairlines), not a tile grid.
Fuel: text tabs + sort toggle; station rows over hairlines; 800×390 / CN7: the selected station opens in place with
prices left and "Rota" right (kind shown once, on the row); wide: list | hairline | detail column with the selected
fuel's price as the dominant numeral and kind/time shown once. Weather: Light hero temperature, hourly strip as an
open band between hairlines. Depremler: the magnitude is the row's Light numeral (red only from M 4), no box.

**Motion.** 120–220 ms colour/opacity fades of indicators and press tones only; `reduceAnimations` snaps. No infinite
transitions, no shimmer.

---

## v3 (2026-11, derived from the 6 reference boards) — kept for history; v4 above wins on conflict

**Premium OEM HMI, not box soup.** Flat dark background; content is grouped by spacing, not borders. At most one
or two filled surfaces per screen (the media hero, a detail pane, the hourly strip) and none of them stroked. Lists
are rows, not cards. Big numerals, two font weights (Normal / Medium), one accent (`primary`). A label is never
ellipsized: if it does not fit, show fewer items (Home dock → "Tümü") or wrap to a second line
(`CarTextOverflowTest` checks Home, the dock and the all-apps page at every target canvas).

The six reference boards agree on one layout grammar. This document turns it into rules. Tokens live in
`core/design/.../theme/Tokens.kt` and `Type.kt`; this file explains how to use them. Rendered references:
`docs/screenshots/car/` (Robolectric, test fakes only).

## Copy
Short, confident, product-like Turkish: a title and at most a one-line subtitle. No disclaimer or meta text on
car screens ("tahmini", "erken uyarı değildir", "doğrulayın", source/licence footers, "isteğe bağlı"
explainers). Licence attributions live only in phone Ayarlar › Hakkında › Veri kaynakları. Truth comes from
what is shown: an OSM pharmacy has no "Nöbetçi" badge; a legal-default speed limit is just the number; a regional
fuel average carries a two-word kind pill; a station price shows its update time. Time stamps only where a
driver can use them (fuel "Güncellendi 14:05", stale data "Son güncelleme 14:26"). Errors are one short line.

## Canvas and size classes
Design at 800×480 and the CN7 surface (~700×480 dp under Android Auto's own rail) first, then check 914×411
(S21 Ultra preview), 1280×720 and 1920×720 — all rendered by `CarScreenshotTest` into `docs/screenshots/car/`:

| Class | Rule | Examples |
|---|---|---|
| compact | width < 900 dp | 800×480, 640×360 dp (1280×720 px at 320 dpi) |
| compact tier | frame height < 380 dp (after the host's insets) | 800×314, 640×360, 520×300 dp (CN7 under Android Auto): `CompactCarSizes` (56 dp targets, 48 dp status bar, 72 dp rail, 68 dp launcher tiles) + `compactCarTypography` (nothing under 16 sp, primary ≥ 20 sp), 16 dp sides, 12 dp group gap |
| short | height < 400 dp | 914×411, 800×390 dp: regular tier, Home still one screen |
| tall | height ≥ 600 dp | 1024×600, 1280×720 |
| ultraWide | aspect ≥ 2.2 | 1920×720: wider hero and glance; groups keep a readable width, centred |
| portraitish | aspect < 1.45 | 1440×1080: same grammar, more rows |

Home never scrolls at any size ≥ 520×300 dp: the hero shrinks (64–72 dp art, 56 dp controls in the compact tier),
the glance column drops lines by priority (`PriorityColumn`: temperature, then fuel price; road risk, condition, "En
uygun …", station and stale captions go first) and on the compact tier the speed-limit sign moves into the status
row. `CarTextOverflowTest` asserts no text overflows and that Home has no scrollable node and nothing outside its
viewport, at 520×300, 600×340, 640×360, 640×400, 800×314, 800×390, CN7 700×480, 800×480 … 1920×720.
Grow content, never stretch controls. `visibleInsets` are honoured and clamped (≤ 40 % per axis, negatives → 0)
so a bad host value can never collapse the UI. Densities 120–320 dpi are covered by the dp metrics.

## Colour and surfaces (dark = default; light when the car or ThemeMode asks for it)
- Dark: `background` #080C12, `surface` #111821, `surfaceElevated` #19222E, `surfacePressed` #243041,
  `primary` #8AB4FF, `textPrimary` #F2F5F9, `textSecondary` #A9B6C7, `textTertiary` #8794A8.
  Light: `background` #EEF1F5, `surface` #FFFFFF, `primary` #2A5BC8, `textSecondary` #3F4C5E.
- Every text colour passes WCAG AA (≥ 4.5:1) on background, surface and elevated surface in both palettes;
  `focus` ≥ 3:1; speed-sign ink ≥ 7:1 (`TokensContrastTest`).
- Surfaces are fills only (`surface`, `surfaceElevated` when selected / tonal) — no strokes, no highlight lines.
  Secondary buttons are tonal, chips and tabs are flat pills. Radii 8/12/16 only.
- The car's day/night flag (`carDarkMode`) wins over ThemeMode on the car screen; default is dark.

## Frame (every car screen)
1. **Nav rail** (left, 96 dp; 72 dp compact): 76 dp items (56 dp compact), 26 dp outline icons, selected =
   `primaryMuted` fill + 4 dp leading indicator. Adaptive: `navRailCapacity()` decides how many slots fit; when not
   every section fits, the last slot is "Tümü" (all-apps page) and sections leave the rail by `railPriority`
   (Ana ekran, Medya, Yakıt, Ayarlar, Hava, Yakındaki yerler, Yolculuk, Nöbetçi eczane, Depremler). "Tümü" is
   selected while a section outside the rail is shown; such sections also get a back arrow to Home. Re-tapping
   the selected item pops to the section root.
2. **Status bar** (top, 60 dp on car, 48 dp compact): wordmark on Home, section title + back chevron elsewhere; park
   chip, network, clock, outside temperature (not on Home / Weather, which show it large — never twice on a screen).
   Under Android Auto the host draws its own clock (`showStatusClock = false`), and its "Menü" pill covers a
   top-end box (`topEndReserved`, CN7 ≈ 228×76 dp): the status row ends before it, immersive screens start below
   it. Nothing interactive goes in the top-right corner.
3. **Content**: 24 dp sides, 8 dp top, 16 dp bottom; 24 dp between groups.
4. **Mini player** on non-media screens when something is playing and the panel is ≥ 560 dp tall. Short panels
   (800×480, CN7) give that height to content; playback stays on the Home hero, media list rows and wheel keys.
5. **Immersive** (YouTube kiosk, TV full screen): no rail, no status bar, no mini player.

## Touch, focus and input (rotary / D-pad / touchpad)
- Car touch targets ≥ 76 dp (`CarSizes`), ≥ 56 dp in the compact tier (`CompactCarSizes`); phone ≥ 48 dp. Exception: the status-bar back chevron (60 dp bar).
- Every clickable is focusable (`CarFocusTest` checks all sections). Focus ring: 3 dp `focus` colour with a gap,
  plus `focusFill` background. Rail is a focus group with focus restore; when a screen swap drops focus (not in
  touch mode) it returns to the selected rail item.
- Keys: first D-pad / Tab with nothing focused → selected rail item; rotary rotate → next/previous focus;
  Enter / D-pad centre activates; Back/Escape goes one level up, then Home (key-up consumed so a hosting
  Presentation is not dismissed); Seekbar left/right = ±10 s. Nothing needs multi-touch.

## Typography (car scale, `carTypography`; the phone keeps `phoneTypography`)
caption 16, bodySmall 18, body 20, label 20, titleSmall 24, title 26, headline 32, display 56, numericHero 80 sp;
numerics tabular. Primary text ≥ 24 sp, secondary ≥ 18 sp, nothing under 16 sp on the car.

## Components
- **Tile** (launcher): 56 dp `surfaceElevated` icon well (radius 16) over a one-word label, no subtitle, no
  card; 104 dp tall on car, width from the measured label (`launcherTileWidth`). Compact = flat row.
- **List row**: 84 dp on car (`sizes.listRow`), 56 dp phone; title up to two lines; selected = filled, no border.
- **Primary button**: filled `primary`, `onPrimary` text, 76 dp on car, radius 12. Secondary = tonal fill.
- **Segmented tabs**: flat pills; equal widths when every label fits, otherwise natural widths that scroll.
- **Transport**: play/pause is a filled `primary` disc; prev/next in 76 dp boxes.
- **Speed limit sign**: regulatory roundel (red ring, white face, black numerals), only when a limit is known.
  Speed cameras are never shown (KTY md. 101).
- **Brand marks**: never fuel-company logos; 2-letter monogram chip.
- **Live badge**: "CANLI" on `danger` pill.

## States (mandatory for every interactive element)
pressed (`surfacePressed`), focused (focus ring + fill), disabled (38 % alpha, not focusable), loading (inline /
skeleton), error (one short Turkish line from `appErrorText` + "Tekrar dene"), stale ("Son güncelleme 14:26").
Media errors are mapped by `StreamErrors` to one line per failure kind; raw Media3 codes and HTTP codes never
reach the screen.

## Screens (car)
- **Home**: media hero (artwork, title / artist, big transport; our player while it plays, else what another app
  such as Spotify reports through the system media session, with its app name and controls; idle = "Çalan bir şey
  yok" + "Radyoyu aç", plus a one-line pointer to notification access on the phone when missing and it fits), a
  glance column (speed sign when known, temperature + condition + road risk, best fuel price with station) and
  one dock row of 3–6 single-word shortcuts (Medya, Yakıt, Hava, Trafik, YouTube, …) ending in "Tümü", which
  opens the all-apps grid (adds Yolculuk, Yakınımda, Eczane, Deprem, Ayarlar). No loading placeholder card.
- **Media hub**: Radyo / Spotify / Yerel / TV / YouTube / Tarayıcı; TV, YouTube and Tarayıcı show a lock badge
  when not parked.
- **YouTube**: the Home shortcut, the media tab and "YouTube'u aç" open m.youtube.com directly in a full-screen
  **kiosk** (no address bar, no URL text; small floating close / back / reload). Park only through the same
  `VideoGate`; it closes the moment the car moves. Followed channels and shared videos stay on the tab.
- **TV**: channel list + 16:9 player + now / next. Full-screen button → chrome-less player; a tap shows a minimal
  overlay (exit, channel down / play-pause / channel up) that hides after 4 s. Back leaves full screen first;
  the gate closing stops the stream and leaves full screen.
- **Tarayıcı** (park only, behind the same `VideoGate` as video): starts on Google; back, forward, reload, home
  (Google), address/search with the car keyboard, bookmarks (Google, YouTube, tabii by default; user can
  add/remove). The WebView leaves composition as soon as the gate closes.
- **Trafik** (Home dock / Tümü; not in the rail): Waze Live Map embed (no key) as the main content in a radius-16
  pane, centred on the position and re-centred only after > 1 km (and ≥ 60 s); side column Ev / İş / Konumum.
  Visible while driving: read-only map, no keyboard (WebView never takes focus), only embed.waze.com pages.
  States: loading chip, "Harita yüklenemedi" + "Tekrar dene", location error + retry.
- **Fuel**: fuel tabs, one cycling sort chip, station list (time for station prices, kind pill for averages).
  Wide panels: detail pane with "Rota"; 800×480 / CN7: the selected station opens in place (all prices + "Rota").
- **Weather & road**: current, road-risk card, traffic card, hourly strip, sun, trip summary.
- **Nöbetçi eczane**: "İl • gün" header for the duty roster; otherwise "Yakındaki eczaneler" from OSM without
  a duty badge. Row tap → route.
- **Depremler**: chips (Son 24 saat / N km içinde / M x ve üzeri), rows with magnitude badge, place, relative
  time, distance; both agencies' magnitudes when they differ; "İlksel" pill for Kandilli preliminary solutions.
- **Locked video state**: lock icon, "Video yalnızca park halindeyken" and a one-line reason.

## Phone app
Not a copy of the car UI. Portrait, settings-centric. Same tokens, phone sizes. "Araç ekranı önizleme" hosts the
car root. Data-source licences: Ayarlar › Hakkında › Veri kaynakları.

### Phone v5 (2026-12-14, user reference "alttaki telefon ekranları")
- Dark theme = glass: `InnovaGlass(isDark)` + `CarBackdrop(wave = false)` behind every screen; screens and the top
  bar are transparent, content sits on `phoneCard()` (18 dp, glass fill + stroke; selected = accent border).
  Light theme keeps the flat v4 look.
- Bottom nav: Ana Sayfa · Araç · Yolculuk · Ayarlar (Medya opens from the home tile).
- Ana Sayfa: brand header, sky weather card (`WeatherScene` + `WeatherGlyph`, Y/D from the next 24 h),
  3×2 `GlassTileGrid` Medya · Navigasyon · Yakıt · Hava · Yolculuk · Tümü, then car status, parked car, now playing,
  fuel card, traffic. "Tümü" holds every other feature (Araçlarım, Bakım, HGS/OGS, YouTube, TV, Eczane, Deprem…).
- Araç: vehicle cards (active = accent border + check), add/edit dialog, Bakım summary row → Bakım list
  ("5.000 km kaldı", "122 gün kaldı", "Gecikti"), add/edit with kind defaults, "Bugün yapıldı". Stored on the phone
  (`:data:vehicle`, JSON file); nothing is invented — without odometer/interval the row says so.
- Yolculuk: Özet (ring = this month vs last month, Sürüş Süresi, Ort. Hız, Mon–Sun bars) · Geçmiş · İstatistik.
- Yakıt: average price for the active vehicle's fuel type (from nearby stations that list a price), En Yakın /
  En Ucuz lists (tap → Maps), Yakıt Maliyeti Hesapla (vehicle consumption + average price prefilled).
  No route-station list (no data source for it).
- Hava: sky card, feels-like/humidity/wind, hourly strip.

### Navigation (phone, 2026-12-14)
- Full-screen map, graphite canvas `#14161A`, water `#1B2633`, roads grey by class (motorway lightest), labels
  `#C9CDD3` with graphite halo; TomTom's own traffic-flow colours are kept (green/orange/red read at a glance).
- Route: amber `#FFB020` 7 dp over a dark amber casing; alternatives neutral grey; start white, destination amber,
  car = white dot with amber ring. No gradients or glows over the map; panels are solid graphite (95 %) with a hairline.
- Top: maneuver banner (icon, big distance, TomTom's Turkish text, "Ardından …") and the route speed-limit sign.
  Bottom: one panel per phase — Nereye? (chips + nearby list), route options, ETA bar with mute and Bitir.
- The home dashboard keeps the graphite/glass look; weather imagery stays on the weather screen.

## Performance (car)
- Nothing per frame recomposes a screen. Ticking values are read where they are drawn: the progress line reads the
  position in its draw pass (`ThinProgressBar(progress: () -> Float)`), other apps' session position advances at
  most once a second into a state only that line reads. Screens collect `rememberPlaybackMeta()` (no position),
  `rememberVideoLock()` (not the raw `SafetyState`, which carries live speeds) and `carNow()` (minute clock, read
  only by the status clock and relative times).
- Other apps' artwork is decoded once per artwork key, downsampled to ≤ 384 px off the main thread and reused.
- No shadows or blur; motion is opacity / translate / colour only. `CarCompactTierTest` counts recompositions of
  the frame, Home and the hero while the position and speed tick.

## Motion
120–220 ms, standard easing, opacity/translate and colour only (`innovaTween`, `animatedStateColor`, section
cross-fade, mini player / toast slide). `reduceAnimations` → every transition snaps.
