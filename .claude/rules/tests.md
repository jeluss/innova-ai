---
paths:
  - "**/src/test/**"
  - "**/src/androidTest/**"
---
# Test rules

- Stack: JUnit4, Robolectric (Android framework / Car App testing), MockWebServer (HTTP), Turbine (Flow),
  kotlinx-coroutines-test (`runTest`, virtual time), MockK sparingly (prefer fakes of `:core:model` interfaces).
- Fakes live in tests; production code never ships fake data.
- Repository tests: success, HTTP error, timeout, malformed JSON, offline-with-cache. Safety tests: every state
  transition in ARCHITECTURE.md §4 including stale samples, creeping and disconnect.
- Compose: layout/overflow tests at the documented sizes (`CarTextOverflowTest`: 914×411, 800×480, 700×480, 1280×720,
  1920×720, 640×360); D-pad focus tests for car screens.
- Deterministic: no real network (MockWebServer on IPv4 — `java.net.preferIPv4Stack` is set by build-logic), no wall-clock
  sleeps (use virtual time), no order dependence, Locale fixed when formatting numbers (Turkish `43,48`).
- Never delete or `@Ignore` a failing test to go green; fix the cause or report it with a reason in PROGRESS.md.
- Run the owning module's tests before reporting: `./gradlew :<module>:testDebugUnitTest --max-workers=2`.
