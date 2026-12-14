---
paths:
  - "**/AndroidManifest.xml"
  - "**/network_security_config.xml"
  - "**/proguard-rules.pro"
  - "**/consumer-rules.pro"
  - "core/settings/**"
  - "core/network/**"
  - "data/spotify/**"
  - "data/youtube/**"
  - "**/*WebView*.kt"
  - "**/*Browser*.kt"
  - "app/build.gradle.kts"
  - ".github/workflows/**"
---
# Security-sensitive code rules

- Secrets: `SecretStore` only. Nothing secret in the APK, BuildConfig, resources, logs, crash text, screenshots or tests.
  The logger redacts `key=` / `token=` — don't bypass it with string concatenation into other sinks.
- Signing: release keys come from env/CI secrets (`INNOVA_KEYSTORE_*`). `config/debug.keystore` is a public debug key
  for in-place updates only — never describe it as a distribution key. Never print, copy or commit keystores.
- Exported components: every `android:exported="true"` needs a reason (launcher, AA media/car service, share target,
  notification listener) and, where possible, a permission or intent-filter narrowing. Review each new one with QA.
- PendingIntents: `FLAG_IMMUTABLE` unless mutability is required and justified.
- Network: system CAs only; cleartext exists solely for http-only radio/IPTV streams — APIs stay HTTPS.
- WebView (browser / YouTube kiosk / Waze embed): JavaScript only where needed, no `addJavascriptInterface` to
  untrusted pages, no file access (`allowFileAccess=false`), restrict navigation to the allowed hosts, park-only on car.
- Intents from outside (share target, deep links `innovadrive://`): validate/whitelist input; never load arbitrary URLs
  into privileged WebViews.
- Notification-listener / media-session access: read only what's needed for now-playing + controls; never log content.
- Location: request only when a feature needs it; no background location unless a shipped feature requires it.
- ProGuard/R8: add keep rules for reflection users; verify `:app:assembleRelease` after changes.
- CI: `permissions: contents: read` stays; secrets only in the signing step; never `echo` them.
