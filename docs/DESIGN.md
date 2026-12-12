# INNOVA Design Language (derived from the 6 reference boards)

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
