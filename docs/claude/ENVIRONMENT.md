# INNOVA Drive — Claude Code engineering environment

Audit date: 2026-12-13 · base commit `6db52b0` · branch `claude/engineering-environment`.
Scope: repository configuration only — **no application source code was changed**.

## 1. Audit — what existed

| Area | State before | Notes |
|---|---|---|
| `CLAUDE.md` | ✅ good, short | product constraints, commands, key decisions, short multi-agent note |
| `ARCHITECTURE.md` | ✅ binding | tiers, ownership table, code rules, safety policy, hosting contract |
| `.claude/agents/` | ✅ 6 agents | one-paragraph prompts; no deliverables/testing/ownership detail for some |
| `.claude/settings.json` | ❌ missing | no permissions, no hooks |
| `.claude/rules/` | ❌ missing | |
| `.claude/skills/` | ❌ missing | |
| Hooks | ❌ none | |
| MCP (`.mcp.json`) | ❌ none | GitHub access in cloud sessions comes from the session's git proxy / `gh`, not an MCP server |
| CI (`.github/workflows/android.yml`) | ✅ | debug + release APK, unit tests, `permissions: contents: read`, secrets only in signing step |
| Static analysis | ❌ | no ktlint/detekt/spotless; Android Lint `abortOnError = false`, `checkReleaseBuilds = false` |
| Ownership gaps | ⚠️ | `:ui:phone`, `:data:pharmacy/earthquake/speedlimit/toll` missing from the table; `:media` split between two agents without a file-level boundary; `:app` row described phone UI that now lives in `:ui:phone` |
| Agent drift | ⚠️ | automotive-ui-specialist still said "radii 8/12/16" and "800×480 and 1280×720" — superseded by DESIGN v4 and the "all head-unit sizes" decision |

Module graph (verified from build files): only `:app` wires `:data:*`; UI/car/media see data via `:core:model`.
Accepted cross edges: `:data:trip → :data:fuel`, `:ui:phone → :ui:car`, `:car → :media`.

## 2. What was added / changed

### Agents (`.claude/agents/`)
- Preserved and extended (original text kept; sections appended): `android-auto-specialist`, `automotive-ui-specialist`
  (stale radii/size rule corrected to DESIGN v4), `backend-api-engineer`, `devops-build-engineer`, `multimedia-engineer`,
  `qa-security-engineer`. Each now has ownership, skills to load, deliverables, required test commands and the shared
  workflow/report contract.
- New: `android-architecture-reviewer` (read-only gate), `kotlin-compose-engineer` (lease-only implementer),
  `performance-optimizer` (measure-first, lease-only edits), `release-auditor` (read-only GO/NO-GO).

Ownership (no overlaps): see ARCHITECTURE.md §2 — rows added for `:ui:phone` (UI/UX), the four newer data modules
(Backend), a file-level split of `:media` (Multimedia: `ResilientPlayer`, `StreamUrlResolver`, `IcyTitles`,
`PlaybackErrors`, `ArtworkProvider`; rest Android Auto), `:app` = orchestrator wiring. Cross-cutting agents own nothing;
the two that can edit do so only under a written **LEASE** from the orchestrator.

### Skills (`.claude/skills/<name>/SKILL.md`)
android-architecture · android-auto-development · kotlin-best-practices · jetpack-compose-development ·
automotive-ux-design · android-auto-compliance (+ `references/checklist.md`) · test-driven-development ·
systematic-debugging · api-integration · performance-optimization · release-audit (+ `references/manifest-review.md`).
Each: activation description, workflow, project references (pointing to sections of the binding docs instead of
copying them), example, validation checklist. Detailed checklists load only from `references/` when needed.

### Path-scoped rules (`.claude/rules/`)
`kotlin.md` (`**/*.kt`, `**/*.kts`) · `compose-ui.md` (design, ui, app UI, strings) · `android-auto.md` (car, media,
safety, ui/car, manifests) · `data-layer.md` (data, core network/settings/location/model) · `security.md` (manifests,
network config, R8, settings/network, Spotify/YouTube, WebView/browser, app build, CI) · `tests.md` (test sources).

### Hooks (`.claude/hooks/`, wired in `.claude/settings.json`)
| Hook | Event | Behaviour |
|---|---|---|
| `guard-files.sh` | PreToolUse Edit/Write/MultiEdit/NotebookEdit | **deny** edits to keystores, `release-signing.properties`, `local.properties`, `.env*`, `config/debug.keystore`, vendored Spotify `.aar`; **ask** for shared files (`:core:model`, `:core:common`, Gradle/build-logic, ARCHITECTURE/CLAUDE/DESIGN, `Tokens.kt`, workflows, manifests, network config, R8 rules, `.claude/settings.json`/hooks, generated toll JSON). Worktree paths handled. |
| `guard-bash.sh` | PreToolUse Bash | **deny** `env`/`printenv` dumps, commands referencing `INNOVA_KEYSTORE_*`/`INNOVA_KEY_*`, reading/copying `.jks`/`.env`/signing properties, force-push; **ask** for `git push`, hard reset/clean/`--no-verify`, `gh pr merge`/release/secret, release Gradle tasks (with the release checklist), recursive deletes outside build outputs |
| `kotlin-check.sh` | PostToolUse Edit/Write/MultiEdit | on the one edited `.kt` file, no Gradle: **error** → raw `Color(0x…)` outside Tokens.kt, secret-looking log output, `hiltViewModel` in `:ui:car`, fake/placeholder data names; **warning** → GlobalScope, runBlocking, Thread.sleep, hard-coded UI text, cleartext http in API modules, sleeps/@Ignore in tests; runs `ktlint` in check mode only if it is installed. Never modifies files. |
| `session-end.sh` | Stop, SubagentStop | once per change-set: lists changed Gradle modules with the exact `testDebugUnitTest` command and reminds to update PROGRESS.md; never blocks twice for the same tree (`.claude/state/`, git-ignored). `INNOVA_HOOK_AUTOTEST=1` runs the affected modules' tests (never a full build). |

Opt-ins (set in the environment that starts Claude Code, not by Claude): `INNOVA_ALLOW_SHARED_EDITS=1` (orchestrator
session: skips "ask" for shared files; secrets stay denied), `INNOVA_HOOK_AUTOTEST=1`.
Portability: bash only; JSON via `jq` → `python3` → `sed` fallback, so it also runs in Git Bash on Windows.

### Permissions (`.claude/settings.json`)
Allow: module unit tests, debug assemble, dependency/help tasks, read-only git. Ask: push, release builds, PR merge,
releases. Deny: reading keystores/signing properties/`local.properties`/`.env`, editing the debug keystore, force push,
`printenv`. Personal overrides go to `.claude/settings.local.json` (git-ignored).

### Docs
CLAUDE.md: 8-step workflow + environment pointer. ARCHITECTURE.md §2: missing ownership rows + lease note. `.gitignore`:
`.claude/settings.local.json`, `.claude/state/`.

## 3. Multi-agent workflow
1. Orchestrator (main session) analyses the task, loads the matching skill(s).
2. Splits into module-disjoint work items: owner or LEASE, branch `claude/<agent>-<topic>`, acceptance tests.
3. Specialists run in separate worktrees (Agent tool `isolation: worktree`).
4. Each specialist runs its module tests (SubagentStop hook reminds once).
5. `qa-security-engineer` reviews every branch; `android-architecture-reviewer` when contracts/graph/manifests change.
6. Orchestrator merges one branch at a time, resolves integration, serialises shared-file edits.
7. `./gradlew :app:assembleDebug testDebugUnitTest --max-workers=2`; `release-auditor` before any distributed APK.
8. PROGRESS.md updated (✅ verified by build/tests · 🟡 not verified on the real car).

## 4. Plugins — evaluation (nothing installed)

| Plugin | Source / licence | What it adds | Permissions / side effects | Fit for INNOVA | Verdict |
|---|---|---|---|---|---|
| **Code Review** | `code-review@claude-plugins-official` (Anthropic) | `/code-review`: parallel review agents (CLAUDE.md compliance, bugs, git history, prior PR comments, code comments), confidence-filtered | needs `gh` authenticated; reads PR via `gh pr view/diff`; **posts a PR comment only with `--comment`** | Good complement to `qa-security-engineer` on GitHub PRs; uses our CLAUDE.md | **Recommended** |
| **Superpowers** | obra/superpowers (MIT), community; also listed in the official marketplace | skills: brainstorming, writing/executing plans, TDD, systematic debugging, worktrees, subagent-driven development; a SessionStart hook | injects its own process at session start; overlaps our `test-driven-development` / `systematic-debugging` and multi-agent workflow | duplicate process may conflict with the project workflow and ownership rules | **Optional, user scope only** — not project-wide |
| **Frontend Design** | `frontend-design@claude-plugins-official` (Anthropic) | skill for distinctive web UIs (HTML/CSS/React) | none beyond the skill | targets web, pushes bold aesthetics — conflicts with the restrained v4 HMI; no Compose guidance | **Not recommended** |

Install instructions (run in Claude Code, only after you approve):
```
/plugin install code-review@claude-plugins-official        # official marketplace is pre-registered
/reload-plugins
# usage on a PR branch:  /code-review   (terminal only)   ·   /code-review --comment   (posts to the PR)
```
Optional, personal scope:
```
/plugin install superpowers@claude-plugins-official
# or: /plugin marketplace add obra/superpowers-marketplace  then  /plugin install superpowers@superpowers-marketplace
```
To make Code Review team-wide later, add to `.claude/settings.json` (after approval):
`"enabledPlugins": { "code-review@claude-plugins-official": true }`.

## 5. MCP

**Context7 — recommended, user scope (keeps keys out of the repo).**
```
# keyless (rate-limited):
claude mcp add --scope user --transport http context7 https://mcp.context7.com/mcp
# with a key from your shell environment (never commit it):
claude mcp add --scope user --transport http context7 https://mcp.context7.com/mcp --header "CONTEXT7_API_KEY: $CONTEXT7_API_KEY"
# alternative: /plugin install context7@claude-plugins-official
```
Use for: Kotlin, Android SDK, Jetpack Compose, AndroidX, Android for Cars App Library, Media3, Gradle/AGP — resolve the
library ID first, then query the specific class/topic and the version in `gradle/libs.versions.toml`.
Note: agents with an explicit `tools:` list don't receive MCP tools automatically; after installing Context7, add its
tool names to the agents that should use it (android-auto-specialist, multimedia-engineer, devops-build-engineer).
A project `.mcp.json` was deliberately **not** added (would prompt every developer and invites key commits). If the team
wants it, the only acceptable form is keyless: `{"mcpServers":{"context7":{"type":"http","url":"https://mcp.context7.com/mcp"}}}`.

**GitHub** — no GitHub MCP server is configured and none is added: `gh` CLI (local) and the cloud session's GitHub
integration already cover PRs/issues/CI; a second GitHub server would be redundant and widen token scope.

## 6. Security implications
- Hooks run locally with the developer's permissions; they only read the hook JSON and the edited file, run `git status/diff`,
  and write `.claude/state/last-reminder`. No network access, no secret output, no file modification.
- Deny rules cover secret files and env dumps but are a guard rail, not a sandbox: a determined command could still read
  secrets — keep CI secrets in GitHub and release keys off developer machines where possible.
- `config/debug.keystore` (password `android`) is intentionally public; APKs signed with it must not be distributed as
  trusted releases — the release hook and `release-audit` say so.
- `INNOVA_ALLOW_SHARED_EDITS=1` relaxes only the "ask" tier; use it only in the orchestrator session.
- Plugins/MCP servers execute third-party code or receive repository context; install only the recommended ones, prefer
  user scope, review plugin hooks before enabling.

## 7. Recommended follow-ups (not done — need decisions)
1. Static analysis: add ktlint (or detekt) via build-logic with a **baseline**, non-blocking in CI first (devops).
2. Android Lint: enable `checkReleaseBuilds` with a baseline; keep `abortOnError=false` until the baseline is clean.
3. `.editorconfig` with Kotlin official style to make IDE/ktlint formatting consistent.
4. ARCHITECTURE.md §3 still says missing key → "Anahtar gerekli" for traffic (already listed in PROGRESS open follow-ups).
