---
name: kotlin-best-practices
description: Use when writing or reviewing Kotlin in INNOVA Drive — coroutines/Flow, error handling with DataResult/AppError, Hilt modules, null-safety, sealed state, serialization, and R8-safe code. Not for Compose layout specifics (see jetpack-compose-development).
---
# Kotlin best practices (INNOVA Drive)

Project rules: `.claude/rules/kotlin.md` (auto-loaded for *.kt) and ARCHITECTURE.md §3. This skill adds patterns.

## Coroutines & Flow
- Inject dispatchers (`@IoDispatcher` from `:core:common` `Dispatchers.kt`); long-lived jobs on `ApplicationScope`.
- `stateIn(scope, SharingStarted.WhileSubscribed(5_000), initial)` for UI streams; `shareIn` for shared hot streams.
- Never catch `CancellationException` silently:
  ```kotlin
  try { api.load() } catch (e: CancellationException) { throw e } catch (e: Exception) { DataResult.Error(e.toAppError()) }
  ```
- Timeouts: `withTimeout` per request + OkHttp timeouts; backoff via `:core:common` `Retry.kt`.
- Combine/parallel: `coroutineScope { val a = async { … }; val b = async { … }; a.await() to b.await() }` with
  per-source deadlines (pattern used by fuel prices).

## Errors & results
- Repositories return `DataResult<T>`; `DataResult.Error(AppError.NoData | MissingApiKey | Unsupported | …, cached = last)`.
- Model absence explicitly (nullable fields, `Unsupported`), never with placeholder values.

## Types
- UI state: `sealed interface XUiState { data object Loading; data class Content(...); data class Error(val error: AppError) }`.
- Immutable `data class`es; `List` not `MutableList` in public API; value classes for units where clarity helps.
- `when` over sealed types without `else` so new subtypes fail compilation.

## Hilt
- `@Module @InstallIn(SingletonComponent::class) abstract class XModule { @Binds abstract fun bind(i: XImpl): XRepository }`.
- Constructor injection; `@Singleton` only for real shared state (caches, clients).

## Serialization / R8
- kotlinx.serialization with `ignoreUnknownKeys = true` for third-party JSON; nullable/default fields for optional data.
- Reflection (Gson) only where already used; add keep rules in the module's `consumer-rules.pro`.

## Example review comments
- "`catch (e: Exception)` swallows cancellation → rethrow `CancellationException`."
- "`GlobalScope.launch` → inject `ApplicationScope`."
- "`price ?: 0.0` invents data → return `AppError.NoData`."

## Validation checklist
- [ ] No GlobalScope / runBlocking / Thread.sleep in main code; cancellation respected.
- [ ] DataResult everywhere at repository boundaries; no exceptions to UI.
- [ ] No placeholder/fake values; no secrets in logs.
- [ ] Sealed `when`s exhaustive without `else`.
- [ ] Module tests pass: `./gradlew :<module>:testDebugUnitTest --max-workers=2`.
