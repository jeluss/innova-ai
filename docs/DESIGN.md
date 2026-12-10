# INNOVA Design Language (derived from the 6 reference boards)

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
Design at 800×480 first, then check every size class (all rendered in `CarScreenshotTest`):

| Class | Rule | Examples |
|---|---|---|
| compact | width < 900 dp | 800×480, 640×360 dp (1280×720 px at 320 dpi) |
| short | height < 400 dp | 640×360 dp: dashboard fills the first viewport, shortcuts one scroll below |
| tall | height ≥ 600 dp | 1024×600, 1280×720 |
| ultraWide | aspect ≥ 2.2 | 1920×720: three columns (player / info / 2-column shortcut grid) |
| portraitish | aspect < 1.45 | 1440×1080: dashboard row + 4-column shortcut grid |

Grow content, never stretch controls. `visibleInsets` are honoured and clamped (≤ 40 % per axis, negatives → 0)
so a bad host value can never collapse the UI. Densities 120–320 dpi are covered by the dp metrics.

## Colour and surfaces (dark = default; light when the car or ThemeMode asks for it)
- Dark: `background` #080C12, `surface` #111821, `surfaceElevated` #19222E, `surfacePressed` #243041,
  `primary` #8AB4FF, `textPrimary` #F2F5F9, `textSecondary` #A9B6C7, `textTertiary` #8794A8.
  Light: `background` #EEF1F5, `surface` #FFFFFF, `primary` #2A5BC8, `textSecondary` #3F4C5E.
- Every text colour passes WCAG AA (≥ 4.5:1) on background, surface and elevated surface in both palettes;
  `focus` ≥ 3:1; speed-sign ink ≥ 7:1 (`TokensContrastTest`).
- Panels: `surface`, 1 dp `outline`, radius 12, a 1 dp `surfaceHighlight` top line for depth. Radii 8/12/16 only.
- The car's day/night flag (`carDarkMode`) wins over ThemeMode on the car screen; default is dark.

## Frame (every car screen)
1. **Nav rail** (left, 92 dp): 76 dp items, 26 dp outline icons, selected = `primaryMuted` fill + 4 dp leading
   indicator. Adaptive: `navRailCapacity()` decides how many sections fit; sections leave the rail by
   `railPriority` (Ana ekran, Medya, Yakıt, Ayarlar, Hava, Yakındaki yerler, Yolculuk, Nöbetçi eczane,
   Depremler). Sections not in the rail are reached from Home tiles and get a back arrow to Home. Re-tapping
   the selected item pops to the section root.
2. **Status bar** (top, 56 dp on car): wordmark on Home, section title + back chevron elsewhere; park chip,
   network, clock, outside temperature.
3. **Content**: 16 dp outer padding, 12 dp gutters.
4. **Mini player** on non-media screens when something is playing.

## Touch, focus and input (rotary / D-pad / touchpad)
- Car touch targets ≥ 76 dp (`CarSizes`); phone ≥ 48 dp. Exception: the status-bar back chevron is 56 dp.
- Every clickable is focusable (`CarFocusTest` checks all sections). Focus ring: 3 dp `focus` colour with a gap,
  plus `focusFill` background. Rail is a focus group with focus restore.
- Keys: first D-pad / Tab with nothing focused → selected rail item; rotary rotate → next/previous focus;
  Enter / D-pad centre activates; Back/Escape goes one level up, then Home (key-up consumed so a hosting
  Presentation is not dismissed); Seekbar left/right = ±10 s. Nothing needs multi-touch.

## Typography (car scale)
caption 13, label 15, body 17, titleSmall 18, title 21, headline 28, display 46 sp; numerics tabular.
Nothing under 13 sp on the car.

## Components
- **Tile**: compact = horizontal row (icon in tinted 40 dp square + title + one-line subtitle); large =
  vertical, min 112 dp. Optional semantic `accent`.
- **List row**: 76 dp on car (`sizes.listRow`), 56 dp phone.
- **Primary button**: filled `primary`, `onPrimary` text, 76 dp on car, radius 12. Secondary = outline.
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
- **Home**: Now Playing card + info column (speed sign when known, weather mini with road-risk pill, best
  fuel) + shortcuts (Medya, Yakıt, Hava, Trafik, Yolculuk, Yakındakiler, Eczane, Deprem).
- **Media hub**: Radyo / Spotify / Yerel / TV / YouTube / Tarayıcı; TV, YouTube and Tarayıcı show a lock badge
  when not parked.
- **YouTube**: primary "YouTube ana sayfa" opens m.youtube.com in the park-only browser; followed channels and
  shared videos below.
- **Tarayıcı** (park only, behind the same `VideoGate` as video): back, forward, reload, home, address/search
  with the car keyboard, bookmarks (YouTube, Google, tabii by default; user can add/remove). The WebView leaves
  composition as soon as the gate closes.
- **Fuel**: fuel tabs, sort chips, station list (time for station prices, kind pill for averages), detail pane
  and "Google Maps ile rota".
- **Weather & road**: current, road-risk card, traffic card, hourly strip, sun, trip summary.
- **Nöbetçi eczane**: "İl • gün" header for the duty roster; otherwise "Yakındaki eczaneler" from OSM without
  a duty badge. Row tap → route.
- **Depremler**: chips (Son 24 saat / N km içinde / M x ve üzeri), rows with magnitude badge, place, relative
  time, distance; both agencies' magnitudes when they differ; "İlksel" pill for Kandilli preliminary solutions.
- **Locked video state**: lock icon, "Video yalnızca park halindeyken" and a one-line reason.

## Phone app
Not a copy of the car UI. Portrait, settings-centric. Same tokens, phone sizes. "Araç ekranı önizleme" hosts the
car root. Data-source licences: Ayarlar › Hakkında › Veri kaynakları.

## Motion
120–220 ms, standard easing, opacity/translate and colour only (`innovaTween`, `animatedStateColor`, section
cross-fade, mini player / toast slide). `reduceAnimations` → every transition snaps.
