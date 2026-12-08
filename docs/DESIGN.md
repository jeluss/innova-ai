# INNOVA Design Language (derived from the 6 reference boards)

The six reference boards agree on one layout grammar. This document turns it into rules. Tokens live in
`core/design/.../theme/Tokens.kt` and `Type.kt`; this file explains how to use them.

## Canvas
- Landscape car canvas: 800×480 dp-equivalent (CN7 8" panel) and 1280×720. Design at 800×480 first; at
  1280×720 grow content, never stretch controls.
- Background `background` (#0B1017) full-bleed. Content panels are `surface` (#141C27) with a 1 dp `outline`
  border, radius `medium` (12 dp). Elevated/selected rows use `surfaceElevated` (#202B39). No gradients except
  the album-art ambient wash (≤ 12 % alpha, top-left radial) on the Now Playing screen.

## Frame (every car screen)
1. **Nav rail** (left, 72 dp): vertical outline icons 26 dp, 56 dp hit boxes, 8 dp gaps. Selected item:
   12 dp rounded square filled `primaryMuted`, icon `primary`. Order: Ana ekran, Medya, Yakıt, Yolculuk,
   Hava, Yakındaki yerler, Ayarlar.
2. **Status bar** (top, 48 dp): left "**INNOVA** Drive" wordmark (INNOVA semibold, Drive regular,
   `textPrimary`) shown only on Home; on other screens the section title (`titleSmall`) with an optional
   back chevron. Right: park chip (only when `PARKED`: "P  Park modu", outline `primary`), network icon,
   clock (`numeric`), outside temperature. All `textSecondary` except clock (`textPrimary`).
3. **Content** with 16 dp outer padding and 12 dp gutters.
4. **Mini player** (bottom, 64 dp) on non-media screens when something is playing: 48 dp art, title/artist,
   prev/play/next.

## Components
- **Tile** (home shortcuts): surface panel, 28 dp outline icon `primary` top-left, title `titleSmall`
  `textPrimary`, subtitle `caption` `textSecondary` ("YouTube • TV • Video"). Equal widths in a row.
- **List row**: 64 dp (car) / 56 dp (phone). Leading 48 dp thumbnail (radius 8) or monogram chip, title
  `body` medium, subtitle `caption` secondary, trailing value (`numeric`) and/or chevron 20 dp
  `textTertiary`. Selected/playing row: `surfaceElevated` + 1 dp `primary` at 40 % alpha + equalizer glyph.
- **Segmented tabs**: 44 dp pills inside a `surface` track; selected = `primaryMuted` fill + `primary` text.
- **Primary button**: filled `primary`, text `onPrimary`, 56 dp, radius 12, leading icon. Secondary = outline.
- **Transport controls**: prev/next 32 dp icons in 56 dp boxes; play/pause 64 dp circle with 2 dp `primary`
  ring (or filled `primary` when focused). Shuffle/repeat 24 dp, active = `primary`.
- **Progress bar**: 3 dp track `outlineStrong`, fill `primary`, 10 dp thumb only while dragging.
- **Status/alert card**: icon in tinted 40 dp circle (`warning`/`danger`/`success` at 16 % alpha),
  title in the semantic colour, body `bodySmall`.
- **Big numerics**: temperature `numericLarge`, prices `numeric` with "₺" suffix and 2 decimals, always
  right-aligned with tabular figures.
- **Brand marks**: do NOT use fuel-company logos (trademarks, and not available offline). Use a 40 dp
  rounded monogram chip (2 letters, `surfaceElevated`, `textPrimary`).
- **Live badge**: "CANLI" `caption` bold on `danger` pill.

## States (mandatory for every interactive element)
pressed (`surfacePressed`), focused (2 dp `primary` ring — rotary/keyboard), disabled (38 % alpha),
loading (inline 20 dp progress, never full-screen spinner > 300 ms without skeleton), error (inline
message + "Tekrar dene"), stale data ("Son güncelleme 14:26 • çevrimdışı" caption in `warning`).

## Screens (car)
- **Home**: left 58 %: Now Playing card (art 120 dp, title, artist, progress, controls). Right 42 %: stacked
  Weather mini (temp + condition + risk chip) and Best fuel price (cheapest nearby of default fuel). Bottom:
  row of 5–6 tiles (Medya, Yakıt, Hava, Trafik, Yolculuk, Yakındaki yerler).
- **Media hub**: tabs Radyo / Spotify / Yerel / TV / YouTube (TV/YouTube show lock state when not parked).
- **Now Playing**: art left (square, max 240 dp), metadata right, controls below, queue button.
- **Fuel**: tabs Benzin/Motorin/LPG, sort chip row, station list; detail pane with 3 prices, price kind label,
  update time and "Google Maps ile rota".
- **Weather & road**: current, hourly strip (5–8), winter/icing estimate card (labelled "tahmini"), traffic
  card (or "TomTom anahtarı gerekli" state), trip summary.
- **TV**: channel list 35 % left, player 65 % right, now/next EPG under the player.
- **Locked video state**: when not parked, video area shows a calm panel: lock icon, "Video yalnızca park
  halindeyken" and the reason (e.g. "Araç hız bilgisi alınamıyor").

## Phone app
Not a copy of the car UI. Portrait, settings-centric: onboarding wizard, connections (Spotify, Android Auto test),
API keys, fuel preferences, media sources (M3U import, folders), trip history, diagnostics. Same tokens,
phone sizes. Plus "Araç ekranı önizleme" (landscape) hosting the car root.

## Motion
120–220 ms, standard easing, opacity/translate only. `reduceAnimations` or low-power profile → no animation.
