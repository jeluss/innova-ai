# CLAUDE.md — INNOVA Drive

Android Auto multimedia + driving assistant for any Android Auto car (every head-unit size: short/wide 800×480,
1280×720, ultra-wide 1920/2560×720, portrait) and any Android 10+ phone. Test car: Hyundai Elantra CN7 (8") + Galaxy
S21 Ultra (Android 15) — a test device, never a layout target: layouts follow window size classes.
Turkish UI by default. No OBD2/CAN. No root. No fake data.

## Read first
- `ARCHITECTURE.md` — binding decisions: AA tiers, module ownership, code rules, safety policy, car UI hosting contract.
- `docs/DESIGN.md` — design language (reference boards in `docs/reference/`).
- `PROGRESS.md` — current status; update it at the end of every work session.
- `docs/API_RESEARCH.md` — verified external endpoints.

## UI copy (user requirement)
Professional, short, product-like Turkish. No disclaimer/meta text in screens or notifications ("tahmini", "gerçek veri",
"erken uyarı değildir", data-source footers, "isteğe bağlı" explainers, car trivia like Elantra consumption). Licence
attributions live only in phone Ayarlar → Hakkında → Veri kaynakları. Data stays truthful by what is shown, not by narration.

## Commands
```
export ANDROID_HOME=/opt/android-sdk          # cloud container; CI uses setup-java + preinstalled SDK
./gradlew :app:assembleDebug                  # debug APK → app/build/outputs/apk/debug/
./gradlew testDebugUnitTest                   # all unit tests
./gradlew :data:fuel:testDebugUnitTest        # one module
./gradlew :app:assembleRelease                # minified, signed (user key or repo debug key)
```
Maven Central rate-limits this container (HTTP 429); settings use Google's Central mirror first. If 429
still appears, rerun with `--max-workers=2`.

## Key decisions (short)
- Tier 1 Media3 `MediaLibraryService` (radio/local) — official, always on.
- Tier 2 Car App POI templates (fuel/places/weather/trip) — enabled by default.
- Tier 3 Car App NAVIGATION + surface → full Compose car UI incl. park-only video — experimental, off by default,
  toggled in phone settings (component enable/disable).
- Spotify via App Remote SDK (`data/spotify/libs/*.aar`, Apache-2.0); not proxied into our media session.
- Park detection: AA gives no parking brake → PARKED requires car speed 0 ≥30 s + GPS agree (automatic, no tap).
- Versions: AGP 8.13.2, Kotlin 2.2.21, Gradle 8.14.3, compileSdk 36, targetSdk 35, minSdk 29.

## Multi-agent workflow
Agent definitions: `.claude/agents/`. Orchestrator owns `:core:model`, `:core:common`, settings.gradle.kts,
and merges. Agents work in separate worktrees on disjoint modules (see ownership table in ARCHITECTURE.md)
and must leave their modules compiling with tests passing. QA reviews every merged module independently.

Steps: (1) orchestrator analyses the task and loads the matching skill(s) · (2) splits it into module-disjoint work
items, each with owner or LEASE, branch `claude/<agent>-<topic>` and acceptance tests · (3) specialists work in separate
worktrees · (4) each runs its own module tests · (5) `qa-security-engineer` (+ `android-architecture-reviewer` for
contract/graph changes) reviews independently · (6) orchestrator merges one branch at a time and resolves integration ·
(7) `./gradlew :app:assembleDebug testDebugUnitTest --max-workers=2` (+ `release-auditor` before a distributed APK) ·
(8) PROGRESS.md updated. Shared architecture files (`:core:model`, `:core:common`, Gradle/build-logic, manifests,
ARCHITECTURE/CLAUDE/DESIGN docs) are never edited by two branches at once — the orchestrator serialises them.

## Claude Code environment
- Skills: `.claude/skills/` (architecture, AA development/compliance, Kotlin, Compose, automotive UX, TDD, debugging,
  API integration, performance, release audit). Path-scoped rules: `.claude/rules/`.
- Hooks (`.claude/hooks/`, wired in `.claude/settings.json`): protected/secret file guard, release/secret/force-push
  command guard, per-file Kotlin rule check (no Gradle), one end-of-task reminder for module tests + PROGRESS.md.
  Opt-ins: `INNOVA_HOOK_AUTOTEST=1`, `INNOVA_ALLOW_SHARED_EDITS=1` (orchestrator session).
- Current library docs: Context7 MCP (user-scope, see `docs/claude/ENVIRONMENT.md`). Setup, plugins and security notes:
  `docs/claude/ENVIRONMENT.md`.
