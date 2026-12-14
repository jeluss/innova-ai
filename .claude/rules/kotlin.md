---
paths:
  - "**/*.kt"
  - "**/*.kts"
---
# Kotlin source rules (INNOVA Drive)

Source of truth: ARCHITECTURE.md §3. This file only sharpens it for day-to-day edits.

- Kotlin 2.2, JVM target 17, coroutines + Flow, Hilt. No RxJava, no LiveData in new code, no Java files.
- In new or touched classes, inject dispatchers (`@IoDispatcher` etc. from `:core:common` `Dispatchers.kt`) instead of
  hard-coding `Dispatchers.IO`, so tests can use virtual time. Don't churn existing call sites just for this.
- Long-lived work uses `ApplicationScope` (`:core:common`); never `GlobalScope`; no `runBlocking` outside tests/`main()` tools.
- Each data module binds its implementation in its own `@Module @InstallIn(SingletonComponent::class) abstract class XModule { @Binds … }`.
- Public API of `:core:model` is a contract: additive changes only (new default methods, new sealed subtypes handled
  everywhere), coordinated by the orchestrator. Never rename/remove members there from a specialist branch.
- Errors: repositories return `DataResult<T>`; map with `toAppError()`; never throw to UI; never swallow
  `CancellationException` (rethrow it in `catch (e: Exception)` blocks).
- `!!` only with a comment proving non-null. Prefer `requireNotNull(x) { "why" }`.
- No reflection-based serialization additions without ProGuard rules (release is minified). kotlinx.serialization is preferred; Gson only where already used (Spotify).
- Keep files cohesive; a file over ~600 lines in `:ui:*` is a hint to split by component, not a rule to refactor unrelated code.
- Don't reformat code you are not changing (keeps diffs reviewable across parallel agents).
