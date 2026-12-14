---
name: api-integration
description: Use when adding, fixing or replacing an external data source in INNOVA Drive (fuel prices, weather, places/Overpass, pharmacy, earthquakes, speed limits, tolls, radio, IPTV, YouTube, Spotify) — endpoint verification, adapter + repository + cache design, keyless-first policy, licence attribution and MockWebServer tests.
---
# API integration

Rules: `.claude/rules/data-layer.md`. Prior research: `docs/API_RESEARCH.md` (§ per source), `docs/API_RESEARCH-tv.md`,
`API_SETUP.md` (user-facing key setup). Library docs (OkHttp, Retrofit, kotlinx.serialization, Room) → Context7.

## Workflow
1. **Choose the source**: official/open & keyless first (Open-Meteo, Radio Browser, OSM/Overpass, AFAD, KGM PDFs,
   distributor price pages). Keyed services only as optional extras. Check terms: rate limits, User-Agent, licence.
2. **Verify for real** from this environment: `curl -sS -m 20 -A "INNOVA-Drive/1.0" '<url>' | head -c 2000`.
   Record in API_RESEARCH: date, URL, HTTP status, latency, sample fields, licence. Unreachable (TLS reset, geo-block)
   → record as unverified; do not code against a guessed schema.
3. **Model**: map to `:core:model` types (request additive changes from the orchestrator). Represent freshness/kind
   (e.g. price kind, timestamp) in the model.
4. **Adapter**: one client class per provider in the data module; parsing isolated & tested with saved fixtures.
5. **Repository**: `cacheFirst` / `cacheFirstFlow` (`:core:network/CacheFirst.kt`), last-good cache (Room or file),
   `lowDataMode` TTL, failover/hedging for flaky public instances (see Overpass client), per-source deadlines.
6. **Errors**: `toAppError()`; `MissingApiKey` only if a key is truly required; `Unsupported` for uncovered regions
   (e.g. pharmacy outside İzmir/Ankara).
7. **Hilt** binding in the module; `:app` dependency (orchestrator).
8. **Attribution**: request a "Veri kaynakları" entry from the UI owner; THIRD_PARTY_NOTICES if code/data is bundled.

## Example adapter skeleton
```kotlin
class OpenMeteoClient @Inject constructor(private val http: OkHttpClient, private val json: Json) {
    suspend fun forecast(p: GeoPoint): Forecast = withContext(io) {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${p.lat}&longitude=${p.lng}&hourly=temperature_2m"
        http.newCall(Request.Builder().url(url).build()).await().use { r ->
            if (!r.isSuccessful) throw HttpException(r.code)
            json.decodeFromString(ForecastDto.serializer(), r.body!!.string()).toDomain()
        }
    }
}
```
(Use the module's existing HTTP helpers if present — this is a shape, not a mandated API.)

## Tests (MockWebServer)
success · HTTP 500 · timeout (`setBodyDelay`) · malformed JSON · offline-with-cache · (keyed) missing key.

## Validation checklist
- [ ] Endpoint verified with a real request; API_RESEARCH updated with date and result.
- [ ] HTTPS; User-Agent/rate limits respected; no key in code/resources/logs.
- [ ] No fabricated fallbacks; Unsupported/NoData used honestly.
- [ ] Cache + offline path tested; lowDataMode respected.
- [ ] Attribution requested; licence compatible with redistribution where data is bundled.
