---
name: test-driven-development
description: Use when implementing a feature or bug fix in INNOVA Drive — write the failing JVM/Robolectric test first, then the minimal code, then refactor. Covers which test tool to use per layer (MockWebServer, Turbine, runTest, Robolectric, car-app-testing, Compose rule) and how to run only the affected module.
---
# Test-driven development (INNOVA Drive)

Rules: `.claude/rules/tests.md`. All tests are local JVM tests (`testDebugUnitTest`); there are no instrumented tests in CI.

## Cycle
1. **Red** — write one test that states the behaviour in Turkish-domain terms (e.g. `offlineReturnsCachedPrices`).
   Run it and see it fail for the right reason.
2. **Green** — smallest change that passes. No speculative code.
3. **Refactor** — clean up with tests green. Don't touch unrelated files.
4. Repeat; finish with the whole module's tests.

## Tool per layer
| Layer | Tooling | Pattern |
|---|---|---|
| Repository / client | MockWebServer + `runTest` | enqueue JSON from `src/test/resources`; assert `DataResult` |
| Flow streams | Turbine | `repo.observe(p).test { assertIs<Loading>(awaitItem()) … }` |
| Time-based logic (Safety, backoff) | `runTest` virtual time | `advanceTimeBy(30_000)`; never `Thread.sleep` |
| Android framework | Robolectric | `@RunWith(RobolectricTestRunner::class)` |
| Car templates | `androidx.car.app.testing` | `TestCarContext`, `ScreenController` |
| Compose | `createComposeRule()` (Robolectric) | render state, assert `stringResource` text, sizes via `@Config(qualifiers=…)` |

## Required cases
- Repository: success · HTTP error · timeout · malformed JSON · offline-with-cache.
- SafetyController: each transition of ARCHITECTURE.md §4 (30 s hold, creeping, stale sample, GPS disagreement, disconnect,
  speed unavailable).
- UI: each UiState; text overflow at the documented sizes for car screens.

## Example
```kotlin
@Test fun offlineReturnsCachedPrices() = runTest {
    server.enqueue(MockResponse().setBody(fixture("prices.json")))
    repo.prices(point)                                   // warms cache
    server.shutdown()                                    // offline
    val result = repo.prices(point)
    assertIs<DataResult.Error>(result)
    assertEquals(expectedPrices, result.cached)
}
```

## Commands
- One class: `./gradlew :data:fuel:testDebugUnitTest --tests '*FuelRepositoryImplTest*' --max-workers=2`
- Module: `./gradlew :data:fuel:testDebugUnitTest --max-workers=2`
- Everything (orchestrator, before merge): `./gradlew testDebugUnitTest --max-workers=2`

## Validation checklist
- [ ] A test failed before the change and passes after (state it in the report).
- [ ] Required cases for the layer exist.
- [ ] Deterministic: no network, no sleeps, fixed Locale/time zone where formatting matters.
- [ ] No deleted/ignored tests; counts reported from the real run.
