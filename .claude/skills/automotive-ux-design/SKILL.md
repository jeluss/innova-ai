---
name: automotive-ux-design
description: Use for visual and interaction design decisions on the car screen or phone in INNOVA Drive — layout across head-unit sizes, glanceability, the v4 design system (graphite + signal amber, hairlines, typography-first), Turkish UI copy, and driver-distraction constraints.
---
# Automotive UX design (INNOVA Drive v4)

Source of truth: docs/DESIGN.md section "v4" (read it before any visual change; older v3 text loses on conflict).
Reference boards: `docs/reference/`. Screenshots of the current state: `docs/screenshots/`.

## Principles
1. Glance in < 2 s: one dominant element per screen; numbers are the hero (Light, tabular, units smaller and dimmer).
2. Restraint: neutral graphite, ONE accent (signal amber) only for selection bars, active icons, progress, the screen's
   single CTA, compass needle. Red = warnings only; green = true positives only.
3. Open layout: grouping by spacing, alignment, 1 dp hairlines. ≤ 1 raised surface per screen. No boxes, glows,
   gradients, shadows, tinted icon circles, pills.
4. Reach & safety: car targets 76 dp (56 dp compact tier), phone 48 dp; no keyboard on the car; video/browser park-only.
5. Every size: 800×480, 914×411 (CN7 frame — test only), 1280×720, 1920/2560×720 ultra-wide, portrait units, phones.

## Copy (Turkish, product-like)
- Short labels, sentence case, one word where possible ("Yakıt", "Hava", "Tümü", "Rota").
- No meta text: no "tahmini", "gerçek veri", "isteğe bağlı" explanations, data-source footers, car trivia.
- Empty state = a short title ("İstasyon bulunamadı"); missing key = "Anahtar gerekli" only where a key is truly required.
- Attributions only in Ayarlar → Hakkında → Veri kaynakları.

## Workflow
1. Identify the dominant element and the one CTA.
2. Sketch for compact (800×390 usable) first, then wide (1280/1920×720): wide gets list | hairline | detail.
3. Map every element to an existing `:core:design` component (NavRail, SegmentedTabs, ListRow, InnovaChip,
   PrimaryButton/SecondaryButton/GhostButton, Seekbar, ShortcutItem, Monogram, InfoPill, LiveBadge).
4. Define states: loading, content, empty, error, missing key; pressed/focused/disabled.
5. Check accent usage against the allowed list; count raised surfaces (≤ 1).
6. Verify text fits (no ellipsis on labels) at all test sizes.

## Example decision
"Show fuel price per station on the car" → row: station name (title) + distance (secondary) + price as Light tabular
numeral with small grey `₺`; selected row gets the 3 dp amber leading bar; detail opens in place on compact, in the
right column on wide; "Rota" is the single PrimaryButton.

## Validation checklist
- [ ] One dominant element; ≤ 3–4 type sizes visible.
- [ ] Accent only in the allowed places; no new colours outside Tokens.kt.
- [ ] Targets ≥ minTouch; focus ring visible on rotary/D-pad.
- [ ] Fits all test sizes without truncation; Home never scrolls.
- [ ] Copy short Turkish, no disclaimers; attributions only in Veri kaynakları.
- [ ] Park-only content gated; nothing requires typing while driving.
