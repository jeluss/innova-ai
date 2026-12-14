---
name: jetpack-compose-development
description: Use when implementing or reviewing Jetpack Compose UI in INNOVA Drive (:core:design components, :ui:car, :ui:phone) — state hoisting, state holders, recomposition performance, focus/D-pad handling, adaptive layouts, previews and Compose tests.
---
# Jetpack Compose development (INNOVA Drive)

Design rules: `.claude/rules/compose-ui.md` + docs/DESIGN.md **v4** (wins on conflict). Visual decisions → also load
`automotive-ux-design`. Compose API questions → Context7 ("jetpack compose", "compose material3").

## Structure
- Screen = `XScreen(state: XUiState, onAction: (XAction) -> Unit)` (stateless) + a route composable that collects state.
- Phone (`:ui:phone`): ViewModel + `collectAsStateWithLifecycle()`.
- Car (`:ui:car`): plain state-holder class from `CarUiEntryPoint` deps, created in `remember { }` with
  `rememberCoroutineScope()` — no `hiltViewModel()` (Presentation host).
- Shared visuals live in `:core:design`; local copies are tech debt (see PROGRESS "Share ui:car video players / phone icons").

## Performance
- Pass immutable models; mark UI models `@Immutable`/`@Stable` when the compiler can't infer stability.
- `LazyColumn(items, key = { it.id })`; `derivedStateOf` for scroll-derived flags.
- Fast-changing values (seek progress, speed, clock) read inside `Modifier.drawBehind {}` / `graphicsLayer {}` or a
  small leaf composable — not at screen level.
- Images via Coil with explicit size; no bitmap decoding in composition.

## Car specifics
- Size tiers from the available frame (compact < 380 dp tall → 56 dp targets, compact rail with "Tümü"); Home never scrolls.
- Focus: every interactive element focusable; visible 3 dp neutral ring; logical D-pad order (`focusProperties`), initial focus set.
- Safety-gated content (`video`, `browser`) observes SafetyController state and leaves composition on MOVING.

## Example: v4 list row with states
```kotlin
@Composable
fun StationRow(item: StationUi, selected: Boolean, onClick: () -> Unit) {
    ListRow(
        title = item.name,
        trailing = { PriceText(value = item.price, unit = stringResource(R.string.unit_tl)) },
        selected = selected,          // leading amber bar, no fill
        divider = true,               // hairline on car
        onClick = onClick,
    )
}
```

## Testing
- Robolectric + `createComposeRule()`: render each UiState; assert text from string resources.
- `CarTextOverflowTest` sizes: 914×411, 800×480, 700×480, 1280×720, 1920×720, 640×360 — add new screens there.
- D-pad focus tests for new car screens.
- `./gradlew :ui:car:testDebugUnitTest :ui:phone:testDebugUnitTest :core:design:testDebugUnitTest --max-workers=2`

## Validation checklist
- [ ] Stateless screen + previews for loading/content/empty/error.
- [ ] Only InnovaTheme tokens and `:core:design` components; one accent use per DESIGN v4 list.
- [ ] Touch ≥ `minTouch`; focus ring visible; no ellipsized labels at the test sizes.
- [ ] Strings in resources (Turkish); no disclaimer/meta copy.
- [ ] No unnecessary recomposition of whole screens on ticking values.
