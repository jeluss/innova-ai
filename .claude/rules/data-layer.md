---
paths:
  - "data/**"
  - "core/network/**"
  - "core/settings/**"
  - "core/location/**"
  - "core/model/**"
---
# Repository & API layer rules (binding: ARCHITECTURE.md §3, docs/API_RESEARCH*.md)

- Free / keyless services first. A keyed service is optional: missing key → that feature's clear state, everything else works.
- Verify every endpoint with a real request before coding against it; record URL, date, status and sample shape in
  `docs/API_RESEARCH.md` (or `-tv.md`). If a host is unreachable from the container, say so — don't guess the schema.
- No fabricated data: no placeholder prices, stations, songs, channels, URLs. Missing → `DataResult.Error(AppError.NoData |
  MissingApiKey | Unsupported)`. Price kinds and data freshness are represented in the model, not narrated in UI copy.
- Adapter per provider; OkHttp/Retrofit from `:core:network`; redacting logger; HTTPS for APIs (cleartext only for
  legitimate http-only radio/IPTV streams, already allowed by network_security_config).
- Caching: keep last good result (Room or file); offline → `DataResult.Error(cached = …)`; use the existing
  `cacheFirst` / `cacheFirstFlow` stale-while-revalidate helpers; respect `AppSettings.lowDataMode`.
- Backoff via `:core:common` `Backoff`; bounded timeouts; share identical in-flight requests (see Overpass client).
- Secrets only via `SecretStore` (Keystore-backed). Never in BuildConfig, resources, logs, test fixtures or docs.
- Respect provider terms: User-Agent where required (Nominatim/Overpass), rate limits, licence attribution in
  "Veri kaynakları" only.
- `:core:model` repository interfaces: additive only, orchestrator-coordinated (default methods for new streams).
- Tests per repository: success, HTTP error, timeout, malformed JSON, offline-with-cache (MockWebServer + Turbine).
