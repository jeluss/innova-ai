---
name: android-architecture
description: Use when deciding where code lives in INNOVA Drive, adding a module or repository interface, changing Gradle module dependencies, Hilt wiring, :core:model contracts, or the :ui:car ↔ :car hosting contract. Also for reviewing a diff for boundary/ownership violations.
---
# Android architecture (INNOVA Drive)

Binding sources — read the section you need, not the whole file:
- ARCHITECTURE.md §1 tiers · §2 module ownership · §3 code rules · §5 car UI hosting contract · §7 build.
- `settings.gradle.kts` (module list), `build-logic/convention/` (convention plugins: `innova.android.library`,
  `innova.android.compose`, `innova.hilt`, `innova.jvm.library`).

## Layering (actual graph)
```
:app ──wires──► :data:* (impl)       :ui:car ◄── :ui:phone      :car ──► :media
  │                │                     │
  └─► :ui:* / :car / :media ──► :core:common ──► :core:model  (interfaces + models = the contract)
                   :data:* ──► :core:network / :core:settings / :core:location ──► :core:common
```
UI and car code see data only through `:core:model` interfaces bound by Hilt. Accepted exceptions:
`:data:trip → :data:fuel`, `:ui:phone → :ui:car`, `:car → :media`. New cross edges need an orchestrator decision.

## Workflow: placing new functionality
1. Is it a domain model or repository interface? → `:core:model` (orchestrator, additive only: new default method,
   new sealed subtype handled in every `when`).
2. Data from an external source? → existing `:data:<feature>` module if the feature matches; otherwise propose a new
   module (`include` in settings + convention plugins + Hilt `XModule` + `:app` dependency) — orchestrator approves.
3. Car template screen? → `:car`. Car Compose UI? → `:ui:car`. Phone UI? → `:ui:phone`. Shared visual → `:core:design`.
4. Cross-cutting helper (dispatchers, backoff, connectivity, intents)? → `:core:common` (orchestrator).
5. Wire it: Hilt `@Binds` in the data module; `:app` adds `implementation(project(...))`.

## Example: new keyless data feature "X"
- `:core:model`: `data class XItem(...)`, `interface XRepository { suspend fun load(p: GeoPoint): DataResult<List<XItem>>;
  fun observe(p: GeoPoint): Flow<DataResult<List<XItem>>> = flow { emit(load(p)) } }`
- `:data:x`: `XClient` (adapter), `XRepositoryImpl` using `cacheFirst`, `@Module @InstallIn(SingletonComponent::class)
  abstract class XModule { @Binds abstract fun bind(impl: XRepositoryImpl): XRepository }`
- `:ui:car` state holder gets `XRepository` from `CarUiEntryPoint`; `:ui:phone` via its ViewModel.

## Validation checklist
- [ ] No new forbidden module edge (`./gradlew :<m>:dependencies --configuration debugRuntimeClasspath`).
- [ ] `:core:model` change is additive; every `when` over changed sealed types still exhaustive.
- [ ] One owner per touched path (ARCHITECTURE.md §2) or a LEASE; shared files changed only by the orchestrator.
- [ ] No `hiltViewModel()` in `:ui:car`; `InnovaCarRoot` signature unchanged unless §5 updated.
- [ ] Product scope respected: no OBD2/CAN, no voice assistant/AI chat, no fake data.
- [ ] `./gradlew :app:assembleDebug --max-workers=2` builds when the module graph changed.
