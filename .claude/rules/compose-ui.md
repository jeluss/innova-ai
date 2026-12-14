---
paths:
  - "core/design/**"
  - "ui/**"
  - "app/src/main/**/*.kt"
  - "**/res/values*/strings.xml"
---
# Compose UI rules — v4 design system (binding: docs/DESIGN.md "v4", wins over v3)

- Colours / radii / spacing / type only from `InnovaTheme`. `Tokens.kt` is the only place with `Color(0x…)`.
- v4 look: neutral graphite, ONE accent (signal amber) used only where DESIGN.md v4 lists it; grouping by spacing,
  alignment and 1 dp hairlines; at most one raised surface per screen; no glows, gradients, blur, shadows,
  tinted icon circles, pill chips or "box soup". Radii: 8 dp (`shapes.small`).
- Reuse `:core:design` components (`ListRow`, `NavRail`, `SegmentedTabs`, `InnovaChip`, `PrimaryButton`, `Seekbar`, …)
  before writing a new one. A new shared component goes into `:core:design` via its owner.
- Touch targets via `InnovaTheme.sizes.minTouch` (car 76 dp / compact 56 dp / phone 48 dp); visuals may be smaller.
- Every interactive element: pressed / focused (3 dp neutral ring) / disabled (38 %) / loading / error states.
- Layout follows window size classes and the car size tier — never CN7 pixel values. Must work at 800×480, 914×411,
  1280×720, 1920×720, 640×360 and portrait; Home never scrolls; no ellipsized labels where `CarTextOverflowTest` forbids it.
- Copy: short, product-like Turkish in the owning module's `res/values/strings.xml`. No disclaimers/meta text
  ("tahmini", "gerçek veri", source footers, "isteğe bağlı" explainers). Attributions only in Ayarlar → Hakkında → Veri kaynakları.
- Render `UiState`/`DataResult` states (loading / content / empty / error / missing key) — never fake content.
- `:ui:car`: no `hiltViewModel()`; dependencies via `CarUiEntryPoint` + `remember { }` state holders (ARCHITECTURE.md §5).
- Stability: pass immutable UI models, hoist state, `remember`/`derivedStateOf` for derived values, stable `key`s in lazy
  lists, read fast-changing state (progress, speed) in draw/layout lambdas, not composition.
- Motion: 120–220 ms fades only; respect `reduceAnimations`; no infinite transitions/shimmer.
