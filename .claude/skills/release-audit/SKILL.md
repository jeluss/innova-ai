---
name: release-audit
description: Use before distributing an INNOVA Drive APK (GitHub Actions artifact handed to users, Play internal track, UnknownAuto install) or after changes to signing, R8/ProGuard, manifests, permissions, dependencies, versioning or CI. Produces a GO/NO-GO with evidence.
---
# Release audit

Read-only. Never sign, upload, tag, push or publish — report and let the user decide. Release builds need approval
(the Bash hook asks). Detailed manifest/permission review → `references/manifest-review.md`.

## Checklist
### 1. Build & tests
- [ ] `./gradlew :app:assembleDebug testDebugUnitTest --max-workers=2` green; record test count (last known: 801+).
- [ ] `./gradlew :app:assembleRelease --max-workers=2` green (approved); `isMinifyEnabled = true`,
      `isShrinkResources = true`; `app/build/outputs/mapping/release/mapping.txt` exists.
- [ ] Release-only smoke: no R8 crashes in reflection users (Gson/Spotify App Remote, kotlinx.serialization).

### 2. Signing & secrets
- [ ] Signing source stated: user key from `INNOVA_KEYSTORE_*` env/CI, or repo debug key (`config/debug.keystore`,
      public — fine for personal sideload, NOT for distribution to others/Play).
- [ ] No secrets in BuildConfig, resources, assets, logs: `unzip -p app-release.apk resources.arsc | strings | grep -iE 'api[_-]?key|secret|token'`
      and `grep -rn "buildConfigField" --include=*.kts .`
- [ ] CI prints no secrets; workflow `permissions: contents: read`.

### 3. Manifest & components
- [ ] Merged manifest permissions vs previous release (diff); each new one justified.
- [ ] Exported components reviewed; PendingIntents immutable.
- [ ] AA: Tier 3 disabled by default; POI/NAVIGATION never both enabled; `minCarApiLevel` unchanged or justified.
      Run `android-auto-compliance` if any of these changed.

### 4. Versioning & docs
- [ ] `versionCode` = CI run number (`INNOVA_VERSION_CODE`), `versionName` `1.0.0-alpha+N`; monotonic for updates.
- [ ] CHANGELOG.md and PROGRESS.md describe this build honestly (✅ vs 🟡 unverified on car).
- [ ] THIRD_PARTY_NOTICES.md covers new libraries/data; "Veri kaynakları" covers new sources.

### 5. Product rules
- [ ] No fake data / demo content; Turkish strings complete (no missing resources, no English fallbacks in tr UI).
- [ ] Safety tests green; no debug toggles that weaken safety in release.
- [ ] Out-of-scope features absent (OBD2/CAN, voice assistant, AI chat).

## Useful commands
```
aapt2 dump badging app/build/outputs/apk/release/app-release.apk | head -40     # if build-tools on PATH
apkanalyzer manifest print app/build/outputs/apk/release/app-release.apk          # if cmdline-tools present
apkanalyzer manifest permissions app/build/outputs/apk/release/app-release.apk
```

## Output
`RELEASE AUDIT <versionName> (<commit>) — GO | NO-GO`, then the checklist with evidence, blocking issues, non-blocking
issues, unverified items (real car, Play review).
