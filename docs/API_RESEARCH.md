# API research — verified external endpoints

All checks below were run from the project's Linux cloud container (outbound HTTPS through an egress
proxy) on **2026-12-08** (Europe/Istanbul evening, UTC+3), with an honest client identifier
`INNOVA-Drive/1.0 (Android; personal car media app)`. "Verified" means a real request returned the
shape shown. Nothing here was obtained by bypassing captchas, logins or bot protection; sources that
refused the connection are documented as **not verified** and have **no adapter**.

Sample responses used in unit tests are trimmed copies of the real responses, stored in each
module's `src/test/resources/fixtures/`.

---

## 1. Weather — Open-Meteo (no key)

| | |
|---|---|
| URL | `https://api.open-meteo.com/v1/forecast` |
| Auth | none |
| Limits / terms | Free for non-commercial use, < 10 000 calls/day, attribution "Weather data by Open-Meteo.com" (CC BY 4.0). Commercial use needs a paid plan. |
| Verified | ✅ 2026-12-08 (HTTP 200; invalid latitude → HTTP 400 `{"error":true,"reason":"Latitude must be in range of -90 to 90°. Given: 999.0."}`) |

Query used by `:data:weather` (`OpenMeteoApi`):
```
latitude, longitude, timezone=auto, timeformat=unixtime, past_hours=3, forecast_hours=12, forecast_days=1
current=temperature_2m,apparent_temperature,relative_humidity_2m,precipitation,rain,snowfall,weather_code,
        visibility,wind_speed_10m,wind_gusts_10m,is_day
hourly=temperature_2m,precipitation_probability,precipitation,snowfall,weather_code,visibility,relative_humidity_2m
daily=sunrise,sunset
```
Sample (Ankara, trimmed; full copy in `data/weather/src/test/resources/fixtures/open_meteo_ankara.json`):
```json
{"utc_offset_seconds":10800,"timezone":"Europe/Istanbul",
 "current":{"time":1796765400,"interval":900,"temperature_2m":-2.2,"apparent_temperature":-6.1,"relative_humidity_2m":78,
            "precipitation":0.00,"rain":0.00,"snowfall":0.00,"weather_code":0,"visibility":32700.00,
            "wind_speed_10m":7.5,"wind_gusts_10m":16.2,"is_day":0},
 "hourly":{"time":[1796752800,...],"temperature_2m":[-1.0,...],"precipitation_probability":[0,...],...},
 "daily":{"time":[1796763600],"sunrise":[1796792286],"sunset":[1796826188]}}
```
Notes: `past_hours=3` gives the last 3 hourly values → used as "recent precipitation" by the road-risk
estimator. Units: °C, %, mm, cm (snowfall), m (visibility), km/h (wind).

## 2. Reverse geocoding — Nominatim (OSM Foundation)

Open-Meteo geocoding (`https://geocoding-api.open-meteo.com/v1/search`) is **forward only** (verified: name
search works, no reverse endpoint), so reverse geocoding uses Nominatim.

| | |
|---|---|
| URL | `https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=..&lon=..&zoom=14&addressdetails=1&accept-language=tr` |
| Auth | none; **must** send an identifying User-Agent |
| Limits / terms | OSMF usage policy: max 1 request/second, no bulk/systematic queries, cache results, attribution "© OpenStreetMap contributors" (ODbL). |
| Verified | ✅ 2026-12-08 |

```json
{"name":"Osmanağa Mahallesi","display_name":"Osmanağa Mahallesi, Kadıköy, İstanbul, Marmara Bölgesi, 34714, Türkiye",
 "address":{"suburb":"Osmanağa Mahallesi","town":"Kadıköy","province":"İstanbul","ISO3166-2-lvl4":"TR-34",
            "region":"Marmara Bölgesi","postcode":"34714","country":"Türkiye","country_code":"tr"}}
```
In Turkey the **district (ilçe) is `address.town`** (sometimes `county`/`city_district`), the **province (il)
is `address.province`**, and `ISO3166-2-lvl4` = `TR-<plate code>`. `NominatimClient` (in `:core:network`)
enforces ≥ 1.1 s between requests process-wide; callers cache per ~1–2 km cell.

## 3. Radio Browser (no key)

| | |
|---|---|
| Discovery | DNS `all.api.radio-browser.info` (A/AAAA) → reverse lookup to host names; `GET /json/servers` on any mirror. |
| Auth | none; send a descriptive User-Agent |
| Licence | Data is public domain-like (community database); API is free. Etiquette: report clicks with `/json/url/{uuid}` when a station is played, use `hidebroken=true`. |
| Verified | ✅ 2026-12-08 (de1 only) |

Observed on 2026-12-08: `all.api.radio-browser.info` resolves to `91.98.4.78` (de1). HTTPS to the
`all.api…` host name itself returns **502** (no vhost) — it is a DNS-discovery name only. `/json/servers`
on `de1` and `de2` both list **only de1**. `fi1`, `nl1`, `at1` did not answer from this container. The
client therefore uses DNS discovery + `/json/servers` + a static bootstrap list (`de1`, `de2`, `fi1`) and fails
over in order.

Endpoints used (all verified):
```
GET /json/stations/bycountrycodeexact/TR?order=clickcount&reverse=true&hidebroken=true&limit=N   (POPULAR_TR)
GET /json/stations/search?language=turkish&order=clickcount&reverse=true&hidebroken=true&limit=N  (TURKISH)
GET /json/stations/topvote/N?hidebroken=true                                                      (FOREIGN)
GET /json/stations/search?tag=jazz&tagExact=true&order=clickcount&reverse=true&hidebroken=true&limit=N (tag categories)
GET /json/stations/search?name=kral&hidebroken=true&order=clickcount&reverse=true&limit=N          (search)
GET /json/url/{stationuuid}   → {"ok":true,"message":"retrieved station url","stationuuid":"…","name":"Power POP","url":"…"}
```
Station sample (trimmed):
```json
{"stationuuid":"fb1fd397-78fd-11ea-8a3b-52543be04c81","name":"Power POP",
 "url":"https://listen.powerapp.com.tr/powerpop/128/chunks.m3u8","url_resolved":"https://listen.powerapp.com.tr/powerpop/128/chunks.m3u8",
 "homepage":"https://www.powerapp.com.tr/powerpop/","favicon":"https://www.powerapp.com.tr/i/favicov2/apple-icon-120x120.png?v=817",
 "tags":"00s,70s,80s,90s,pop,rock","countrycode":"TR","language":"turkish","codec":"UNKNOWN","bitrate":0,"hls":1,
 "lastcheckok":1,"clickcount":472,"votes":11613}
```

## 4. Overpass API (OSM POIs, no key)

| | |
|---|---|
| Endpoints (preference order, re-ranked at runtime by health) | `https://overpass-api.de/api/interpreter`, `https://ovp.dresel.systems/api/interpreter` (Geofabrik "Europe" extract — used only for points inside 34–72 °N / 25 °W–45 °E), `https://maps.mail.ru/osm/tools/overpass/api/interpreter` |
| Auth | none |
| Limits / terms | overpass-api.de: ~10 000 queries/day and ≤ 2 concurrent slots per IP; HTTP 429 when slots are exhausted, 504 when overloaded; "usage in commercial apps … against the usage policy" (INNOVA is a personal app). ovp.dresel.systems: free, no key, commercial use allowed, ≤ 4 parallel queries per IP and region, fair use ("keep the search area small, realistic [timeout], cache results"), logs IP + query text 14 days, no SLA (FAQ read 2026-12-10). maps.mail.ru (wiki lists it as VK Maps): "no requests limitations". Data © OpenStreetMap contributors, ODbL — attribution required. |

Re-verification on **2026-12-10/11** (same container, same User-Agent; times include TLS through the egress proxy):
- `overpass-api.de` (`/api/status`): still **TLS reset** from this container (~3 s until the reset).
- `ovp.dresel.systems/api/interpreter`: ✅ HTTP 200 JSON, 0.8–1.7 s for 3–5 km POI queries. `/api/status`: "Rate limit: 4".
  Türkiye coverage checked with `amenity=pharmacy` (3 km): Ankara 245, Van 117, Hakkari 12, Edirne 55, Antakya 85,
  Trabzon 99 elements; Kadıköy result byte-identical in size to mail.ru's. Outside the extract it answers **HTTP 200 with
  an empty list** (Aleppo, Idlib, Yerevan, Nakhchivan, NW Iran: 0; Tbilisi 941, Nicosia 652, Zakho/Iraq 156). Therefore
  the client never trusts an empty answer from it while a global instance can still be asked. `/api-as/` (Asia) does
  **not** contain Türkiye (Kadıköy: 0 elements). No gzip (`Content-Encoding` absent).
- `maps.mail.ru`: ✅ but slow/overloaded: 6–14 s for successful answers; 504 either at once from nginx (~1 s) or after
  ~26 s of dispatcher queueing ("request_read_and_idx::timeout … too busy") — even with `[timeout:10]`.
  `maps.vk.com/osm/tools/overpass/api/interpreter` (wiki name of the same service): nginx 504 in 1.4 s.
- `overpass.kumi.systems` / `overpass.private.coffee`: HTTP 500 HTML on `/api/status`, HTML error page on queries → **removed**.
- `overpass.osm.jp` (Japan only): proxy 502 — not used.
- New failure mode recorded: an identical query sent while the previous one is (or just was) running is answered with
  HTTP 200 HTML `Dispatcher_Client::request_read_and_idx::duplicate_query` → the client shares identical in-flight queries.

Client policy (`OverpassClient`): at most 2 open requests per instance; identical queries in flight are shared; the
first instance gets 2 s, then the same query is also sent to the next one (hedge) and the first valid answer wins;
one instance attempt is capped at 12 s; failed instances cool down 60 s (doubling, Retry-After honoured) and move to
the back; instances that answered within 2 s are preferred. HTML bodies, JSON with `"remark": "runtime error…"` and
HTTP 429/5xx count as failures.

Measured end-to-end with the app's client from this container (2026-12-10, restaurant 5 km Kadıköy / fuel 5 km Ankara /
pharmacy 3 km İzmir): **before** (overpass-api.de → mail.ru → kumi, one request at a time, `[timeout:25]`)
18.6 s / 27.0 s / 12.8 s; **after** 3.9 s for the very first query (overpass-api.de reset + hedge + new TLS), then
0.4 s / 0.4 s / 1.0 s and 0.34–1.0 s for follow-up queries. Cached results are served without any request.

Verification on 2026-12-08:
- `overpass-api.de` (incl. `lz4.`/`z.`): **TLS handshake reset from this container** (connection reset by peer
  through the egress proxy) — could not be verified from here; it is the canonical public instance and is kept
  first in the list because phones will normally reach it.
- `maps.mail.ru/osm/tools/overpass/api/interpreter`: ✅ HTTP 200 JSON. Under load it answered **HTTP 504 with an
  HTML body** ("Dispatcher_Client::request_read_and_idx::timeout. The server is probably too busy").
- `overpass.kumi.systems` / `overpass.private.coffee`: ⚠ **HTTP 200 with an HTML error page**
  ("runtime error: open64: … osm3s_osm_base"). The client therefore treats any non-JSON body as a failed
  mirror, even on HTTP 200, and fails over.

Query shape (built by `OverpassQueryBuilder`; `[timeout:25]` and plain `out center tags` until 2026-12-10):
```
[out:json][timeout:10];
(nwr["amenity"="fuel"](around:3000,40.9909,29.0303););
out center tags qt;
```
`qt` (quadtile order) is the cheapest output order for the server. No output limit for normal queries: with `qt` a
limit returns an arbitrary spatial subset, not the nearest elements (dense categories keep a 1 500 safety cap; Kadıköy
5 km restaurants = 692 elements / 206 KB). Measured sizes, Kadıköy 5 km: restaurant+cafe+parking 1 991 elements /
525 KB; fuel+services+rest_area+supermarket+pharmacy+hospital+tyres+car_repair+charging_station 991 elements / 369 KB
(this combined query is what `PlacesRepository.prefetch` sends).
Sample element (16 fuel stations in 3 km around Kadıköy; fixture `overpass_fuel_kadikoy.json`):
```json
{"type":"node","id":772439779,"lat":41.0050371,"lon":29.0307907,
 "tags":{"amenity":"fuel","brand":"Shell","name":"Shell","operator":"Shell Türkiye","addr:city":"İstanbul"}}
```
`way`/`relation` elements carry `"center":{"lat":..,"lon":..}` instead of `lat/lon`.
Observed brand tags near Kadıköy: `Shell`, `Opet`, `Petrol Ofisi`, `Aytemiz`, `TotalEnergies` (name `Total`), and
an unbranded `Parkoil`. Note: one station had `brand=Petrol Ofisi` but `operator=Opet Petrolcülük A.Ş.` → brand
detection prefers `brand`, then `name`, then `operator`.

Place categories → tags: FUEL `amenity=fuel`; RESTAURANT `amenity=restaurant`; CAFE `amenity=cafe`;
REST_AREA `highway=services` + `highway=rest_area`; PARKING `amenity=parking`; SUPERMARKET `shop=supermarket`;
PHARMACY `amenity=pharmacy`; HOSPITAL `amenity=hospital`; TIRE_SHOP `shop=tyres`; CAR_REPAIR `shop=car_repair`;
EV_CHARGING `amenity=charging_station`.

## 5. Turkish fuel prices

Investigated 2026-12-08. **Adapters exist only for sources marked ✅.** Distributor prices are labelled
`PriceKind.BRAND_DISTRICT`, EPDK brand-per-province averages `PriceKind.REGIONAL_AVERAGE`. Nothing is ever
labelled `STATION`. A brand with no row in any verified source shows **no price**.

| Brand | Source | Granularity | Status |
|---|---|---|---|
| Petrol Ofisi (`po`) | `https://www.petrolofisi.com.tr/akaryakit-fiyatlari/{il}-akaryakit-fiyatlari` (HTML table) | district (ilçe) | ✅ BRAND_DISTRICT (gasoline, diesel, LPG "PO/gaz Otogaz") |
| Shell (`shell`) | `https://pompafiyat.turkiyeshell.com/api/Public/…` (JSON; the official price panel embedded on shell.com.tr) | district (county) | ✅ BRAND_DISTRICT (gasoline, diesel, LPG) |
| TP (`tp`) | `https://www.tppd.com.tr/{il}-akaryakit-fiyatlari` (HTML table) | district | ✅ BRAND_DISTRICT (gasoline, diesel; LPG column "GAZ" mostly "-") |
| Aytemiz (`aytemiz`) | `https://www.aytemiz.com.tr/akaryakit-fiyatlari/benzin-fiyatlari` (HTML table, all provinces) | province | ✅ BRAND_DISTRICT (gasoline, diesel). LPG page needs an ASP.NET postback per city → not implemented. |
| Opet (`opet`) | `https://api.opet.com.tr/api/fuelprices/…` (JSON used by opet.com.tr) | province/district | ❌ **not verified**: TLS connection reset from this container (3 attempts). No distributor adapter. EPDK fallback covers Opet. |
| BP (`bp`) | `bp.com/tr_tr/turkey/...pompa-fiyatlari` | — | ❌ page 404, Turkish site redirects to bp.com (BP Türkiye retail was taken over by Petrol Ofisi). No adapter, no price. |
| TotalEnergies (`totalenergies`) | `https://www.totalenergies.com.tr/pompa-fiyatlari` | — | ❌ TLS handshake failure from this container; `tr.totalenergies.com` is corporate only. No distributor adapter. EPDK fallback covers it. |
| **EPDK** (all brands) | SOAP `https://lisansws.epdk.gov.tr/services/bildirimPetrolAkaryakitFiyatlari…HttpSoap11Endpoint`, `sorguNo=72`, param = plate code | province, per brand ("Marka"), previous day | ✅ REGIONAL_AVERAGE (gasoline 95, diesel) |
| **EPDK LPG** | SOAP `https://lisansws.epdk.gov.tr/services/bildirimLPGTarife…HttpSoap11Endpoint`, `sorguNo=54`, params = `dd/MM/yyyy`, plate code | province, per LPG licensee | ✅ REGIONAL_AVERAGE (Otogaz) — mapped only where licensee = fuel brand: PETROL OFİSİ A.Ş. → po, AYTEMİZ → aytemiz, SHELL & TURCAS → shell |

### 5.1 Petrol Ofisi
robots.txt: `Allow: /`. Province slugs are listed on `/akaryakit-fiyatlari` (ASCII lower case; note `afyon`,
not `afyonkarahisar`). Each province page has one `<tr class="price-row" data-disctrict-name="KADIKOY">` per
district, plus `ISTANBUL (AVRUPA)` / `ISTANBUL (ANADOLU)` rows. Prices are in `<span class="with-tax">72.80</span>`
(VAT included); column order comes from `<th>`: `Şehir | V/Max Kurşunsuz 95 | V/Max Diesel | Gazyağı |
Kalorifer Yakıtı | Fuel Oil | PO/gaz Otogaz`. No date is printed → `updatedAt` = fetch time.
Sample 2026-12-08: KADIKOY 95 = 72.60, diesel 85.70, LPG 45.90 TL/L.

### 5.2 Shell
robots.txt of shell.com.tr has no relevant disallow. The price page's AEM model
(`…/akaryakit-pompa-satis-fiyatlari.model.json`) embeds `https://pompafiyat.turkiyeshell.com/prices`, whose
public JSON endpoints (no auth) are:
```
GET /api/Public/cities                     → [{"cityCode":"034","cityName":"ISTANBUL",...}]
GET /api/Public/counties?citycode=034      → [{"countyCode":"034022","countyName":"KADIKOY"},...]
GET /api/Public/prices?citycode=034&countycode=034022
    → {"products":[{"fepProductCode":"37  ","fepProductName":"KURSUZ 97","webProductName":"K.Benzin 95 Oktan … Shell V-Power",...},
                   {"fepProductCode":"34  ","fepProductName":"VP DIESEL",...},{"fepProductCode":"5   ","fepProductName":"LPG",...}],
       "groups":[{"cityCode":"034","counties":[{"countyCode":"034022","countyName":"KADIKOY",
                  "prices":{"34  ":85.6,"37  ":72.5,"5   ":46.14,...}}]}]}
GET /api/Public/sources → {"EFFECTIVE_DATE":{"content":"08.12.2026"}, "MAIN_HEADER":{"content":"Akaryakıt Pompa Satış İl Tavan Tavsiye Fiyatları …"}}
```
Shell publishes "il tavan tavsiye" (recommended ceiling) prices — still a brand/district price, labelled
BRAND_DISTRICT. `updatedAt` = `EFFECTIVE_DATE` (start of day, Europe/Istanbul).

### 5.3 TP (Türkiye Petrolleri)
robots.txt: `Allow: /`. Province page `/{il}-akaryakit-fiyatlari` (e.g. `afyonkarahisar`, `istanbul`).
Columns: `İLÇE | KURŞUNSUZ BENZİN (TL/LT) | GAZ YAĞI | MOTORİN | MOTORİN | KALORİFER | FUEL OIL | Y.K. FUEL OIL | GAZ`,
decimal comma, `-` for missing. Istanbul has `ISTANBUL - ANADOLU` / `ISTANBUL - AVRUPA` rows and some
districts appear twice with different prices (one per side); the adapter treats conflicting duplicates as
ambiguous and uses the side row instead. Sample 2026-12-08 ANKARA: 95 = 73.57, diesel 86.74.

### 5.4 Aytemiz
robots.txt allows. `/akaryakit-fiyatlari/benzin-fiyatlari` holds a table of all 81 provinces
(`İstanbul / Anadolu`, `İstanbul / Avrupa` separate) with gasoline 95 and two diesel columns, decimal comma.
Sample 2026-12-08 Ankara: 95 = 73.68, diesel 86.89.

### 5.5 EPDK (Enerji Piyasası Düzenleme Kurumu) — official, all brands
Documented on `https://www.epdk.gov.tr/Detay/Icerik/3-0-226/web-servisler` ("İllere Göre Akaryakıt Bayi
Fiyatlarına İlişkin XML Web Servisi"; Word guides downloaded from that page).
- The newer REST gateway `https://apigateway.epdk.gov.tr/petrolPiyasasiIllereGoreAkaryakitFiyatlari/` works
  (verified) but requires **GET with a JSON body** (`{"ilPlakaKodu":6}`), and has a documented limit of
  **1 request/minute**. OkHttp (and HttpURLConnection) cannot send a GET body, query parameters are rejected
  (`400 ilPlakaKodu alanı zorunludur`) and POST returns `404 Method not found or disabled` → not usable.
- The SOAP service (POST) is used instead and was verified:
```xml
<soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/" xmlns:gen="http://genel.service.ws.epvys.g222.tubitak.gov.tr/">
 <soapenv:Body><gen:genelSorgu><sorguNo>72</sorguNo><parametreler>342</parametreler></gen:genelSorgu></soapenv:Body></soapenv:Envelope>
```
Response: `<return>` holds escaped XML records
`<Tarih>2026-12-07 00:00:00.0</Tarih><YakitTipi>Kurşunsuz Benzin 95 Oktan</YakitTipi><Il>İSTANBUL (AVRUPA)</Il><FirmaMarkasi>OPET</FirmaMarkasi><Fiyat>72.64</Fiyat>`.
Istanbul uses plate code **341 (Anadolu) / 342 (Avrupa)**. The response also contains stale rows of brands that
stopped reporting (e.g. `ALFOİL` dated 2016) → only rows within 3 days of the newest date are used.
Brand names seen: `OPET`, `SHELL`, `PO`, `T` (= TP; values identical to tppd.com.tr for Ankara: 73.57/86.74),
`TOTALENERGİES`, `AYTEMİZ`, `LUKOIL`, `SOCAR`, `GO`, `ALPET`, `MOİL`, `SUNPET`, … `BP` does not appear.
- LPG SOAP: `sorguNo=54`, params `08/12/2026` and plate code → rows `<c1>Otogaz</c1><c2>PETROL OFİSİ ANONİM ŞİRKETİ</c2><c3>46.59</c3>`.
  The LPG licensee is often not the station's fuel brand (e.g. Opet stations sell another company's autogas),
  so only identical-company licensees are mapped.

## 6. TomTom Traffic (optional user key — "Gelişmiş")

Since 2026-12-09 TomTom is an optional extra only. Without a key `TrafficRepository` returns
`AppError.MissingApiKey` **without any request**, and every UI (phone home card, Ayarlar › Trafik, car template
"Trafik", car Compose weather screen) renders that case as the keyless traffic view of §9 — never as an error
or a key prompt. The key is entered only under Ayarlar › Gelişmiş › API anahtarları.

| | |
|---|---|
| Flow | `GET https://api.tomtom.com/traffic/services/4/flowSegmentData/absolute/10/json?point={lat},{lon}&unit=KMPH&key=…` |
| Incidents | `GET https://api.tomtom.com/traffic/services/5/incidentDetails?bbox={minLon},{minLat},{maxLon},{maxLat}&fields={…}&language=tr-TR&timeValidityFilter=present&key=…` |
| Auth | `key` query parameter, stored only in `SecretStore` (`SecretKey.TOMTOM_API_KEY`), redacted from logs. |
| Limits / terms | Free tier 2 500 non-tile requests/day; bbox area ≤ 10 000 km². Caching beyond a short TTL and redistribution are restricted by TomTom's terms. |
| Verified | ⚠ Reachability only: without/with an invalid key both endpoints answer **HTTP 401** `{"detailedError":{"code":"Unauthorized","message":"You are missing valid authentication credentials"}}`. Success shapes are taken from TomTom's public documentation and covered by MockWebServer tests; **not verified with a real key**. |

Documented success shapes (used in tests):
```json
{"flowSegmentData":{"frc":"FRC2","currentSpeed":41,"freeFlowSpeed":70,"currentTravelTime":326,"freeFlowTravelTime":191,
  "confidence":0.98,"roadClosure":false,"coordinates":{"coordinate":[{"latitude":52.40,"longitude":4.84}]}}}
{"incidents":[{"type":"Feature","geometry":{"type":"LineString","coordinates":[[4.84,52.40],[4.85,52.41]]},
  "properties":{"id":"…","iconCategory":6,"magnitudeOfDelay":2,"events":[{"description":"Duran trafik","code":101,"iconCategory":6}],
   "startTime":"2026-12-08T18:10:00Z","endTime":null,"from":"…","to":"…","length":1200.5,"delay":240,"roadNumbers":["D100"]}}]}
```
iconCategory: 1 accident, 2 fog, 3 dangerous conditions, 4 rain, 5 ice, 6 jam, 7 lane closed, 8 road closed,
9 road works, 10 wind, 11 flooding, 14 broken-down vehicle.

#
### 6c. TomTom Orbis — verified with a real key (2026-12-16)
All requests from the dev container with a real user key (header `TomTom-Api-Key`), HTTP 200:
- Style `/maps/orbis/assets/styles/0.*/style.json?apiVersion=1&map=basic_street-dark&trafficFlow=flow_relative-dark&trafficIncidents=incidents_dark`
  → MapLibre v8 style, 145 layers; sources `vectorTiles` (`/maps/orbis/map-display/tile/{z}/{x}/{y}.pbf`), `vectorTilesFlow`,
  `vectorTilesIncidents`; sprite + glyphs under `/maps/orbis/assets/…`. Tiles, sprite, glyphs: 200.
- 3D: layer `3D - Building` (fill-extrusion, source-layer `buildings`, minzoom 15, height `height` else 4 m, base
  `ground_height`) ships **disabled twice**: `visibility: none` and a literal `false` in its `all` filter. The app now
  replaces the filter when 3D is on (`buildings3dFilter()` in InnovaMap.kt).
- Search `/maps/orbis/places/search/{q}.json?apiVersion=1&countrySet=TR&language=tr-TR&typeahead=true&lat&lon`: shape as
  documented (`results[].type/poi.name/address.freeformAddress/position{lat,lon}/dist/id`).
- Routing v3 `POST /maps/orbis/routing/routes/calculate` (headers as §6b, body `routePlanningLocations`): 200. Differences
  from the documentation-based fixture, fixed in the parser and pinned by `TomTomRouteRealShapeTest`
  (fixture `tomtom_route_v3_real.json`, trimmed, no key):
  `instructions[].maneuverPoint` is a GeoJSON Point `{type, coordinates:[lon,lat]}` (old parser dropped every instruction),
  street name in `nextRoadInformation.roadNames[].identifier.text`, road numbers like `O_1` (→ `O-1`),
  `sections.traffic[].iconCategory` / `delayMagnitude` are strings (`jam`, `minor`/`moderate`/`major`).

## 6b. TomTom Orbis — routing, map, incidents (2026-12-14)
Details, quota safeguards and the Android Auto assessment: `docs/NAVIGATION.md`.
| | |
|---|---|
| Routing | `POST /maps/orbis/routing/routes/calculate` (v3, header `TomTom-Api-Version: 3`), headers `TomTom-Api-Key`, `Attributes: routes`, `Accept-Language: tr-TR`; body `traffic: live`, `guidance: instructions`, `instructionPhonetics: ipa`, `maxPathAlternativeRoutes`. Response `routes[].summary` (`lengthInMeters`, `travelDurationInSeconds`, `trafficDelayDurationInSeconds`, `arrivalDateTime`), `legs[].path` (GeoJSON), `instructions[]` (`maneuver`, `instructionMessage`/`message`, `routeOffsetInMeters`, `maneuverPoint`), `sections.speedLimit[].speedRestrictions[type=maximum].inKilometersPerHour`, `sections.traffic[]` (`delayMagnitude`, `delayDurationInSeconds`), `sections.toll[]`. |
| Map | Assets API v1 style `…/maps/orbis/assets/styles/0.*/style?map=basic_street-dark-driving&trafficFlow=flow_relative-dark&trafficIncidents=incidents_dark` (MapLibre style spec); vector tiles `…/maps/orbis/display/vector/tile/{z}/{x}/{y}` (v2). Key via header from the map OkHttp client. |
| Search | `GET /maps/orbis/places/search/{query}.json?apiVersion=1` + `key`, `countrySet=TR`, `language=tr-TR`, `typeahead`, `limit`, `lat`/`lon` bias. Response `results[]`: `type` (POI/Street/Point Address/…), `id`, `dist`, `poi.name`, `address.freeformAddress`, `position{lat,lon}`. Shapes from TomTom documentation; ⚠ not verified with a real key (MockWebServer tests). |
| Incidents | `GET /maps/orbis/traffic/incidents/details?apiVersion=2&bbox=…&timeValidity=present`, headers `TomTom-Api-Key`, `Accept-Language`, `Attributes`; fields `delayInSeconds`, `lengthInMeters`. Replaces classic v5. |
| Free monthly (docs.tomtom.com/pricing) | Routing 20 K · vector tiles 200 K · traffic tiles 200 K · incidents 2.5 K · flow segment 20 K. Guard stops at 90 %. |
| Verified | ⚠ Shapes from the official docs (read 2026-12-14) + MockWebServer tests; **no request with a real key was made from here** (container network is allow-listed). Two doc inconsistencies handled leniently: instruction text `message` vs `instructionMessage`. |

### 6d. Place search fallback — Nominatim forward search (keyless) ✅ verified 2026-12-16
Why: TomTom Orbis search answers "Şenser sitesi" (Ankara) only with unrelated "Şener …" places; OSM knows the site as
"Şenser Konutları". `CompositePlaceSearchRepository` (`:data:traffic`, bound as `PlaceSearchRepository`) asks TomTom
first (if keyed); when the answer is weak (empty, or no name contains the query's distinctive word, Turkish-insensitive),
Nominatim and (user key) Yandex are asked in parallel and merged, de-duplicated by name within 100 m. No TomTom key →
keyless search through Nominatim.

| | |
|---|---|
| URL | `https://nominatim.openstreetmap.org/search?q=..&format=jsonv2&countrycodes=tr&addressdetails=1&accept-language=tr&limit=8&viewbox=<lon-0.25>,<lat+0.25>,<lon+0.25>,<lat-0.25>&bounded=0` |
| Auth | none; User-Agent `INNOVA-Drive/<versionName> (Android)` (no personal data) |
| Verified | ✅ 2026-12-16 from the container: `q=Şenser` → HTTP 200, 0.51 s, 1 hit; `q=Şenser Sitesi` → HTTP 200 `[]`; `q=Atakule` → 200, 3 hits; unknown word → 200 `[]`. |
| Policy (OSMF) | ≤ 1 req/s (shared `MinIntervalGate` with reverse geocoding, 1.1 s); no autocomplete — only the car's submitted query or the phone's 700 ms-debounced query of ≥ 3 letters, and only when TomTom is weak; answers kept 10 min in memory per query and ~10 km area; empty answer retried once without generic words (sitesi, konutları, evleri, apartmanı, …). |
| Licence | Data © OpenStreetMap contributors, ODbL 1.0 — already listed in Ayarlar › Hakkında › Veri kaynakları ("OpenStreetMap"). |

```json
[{"place_id":205378545,"osm_type":"way","osm_id":494859078,"lat":"39.9998302","lon":"32.6040428","category":"landuse",
  "type":"residential","name":"Şenser Konutları",
  "display_name":"Şenser Konutları, Ata Mahallesi, Yenimahalle, Ankara, İç Anadolu Bölgesi, Türkiye",
  "address":{"residential":"Şenser Konutları","suburb":"Ata Mahallesi","town":"Yenimahalle","province":"Ankara",
             "ISO3166-2-lvl4":"TR-06","country":"Türkiye","country_code":"tr"}}]
```
Fixtures (real, unmodified): `data/traffic/src/test/resources/fixtures/nominatim_senser_real.json`,
`nominatim_atakule_real.json`; `core/network/src/test/resources/fixtures/nominatim_senser_real.json`.
Photon (komoot) was not usable: blocked by the container proxy.

### 6e. Place search fallback — Yandex HTTP Geocoder 1.x (user key) ⚠ NOT yet verified with a real key
| | |
|---|---|
| URL | `https://geocode-maps.yandex.ru/1.x/?apikey=<user key>&format=json&geocode=..&lang=tr_TR&results=8&ll=<lon>,<lat>&spn=0.5,0.5` (bias only) |
| Auth | user's key (`SecretKey.YANDEX_API_KEY`, Ayarlar › API anahtarları; developer.tech.yandex.ru, "JavaScript API and HTTP Geocoder"). Query parameter → client without HTTP disk cache; logger redacts `apikey=`. |
| Verified | Only the keyless call (2026-12-16): HTTP 400 `{"statusCode":400,"error":"Bad Request","message":"Missing apikey"}`. Success shape taken from the Yandex documentation: `response.GeoObjectCollection.featureMember[].GeoObject{name, description, Point.pos:"lon lat", metaDataProperty.GeocoderMetaData.kind}`; parser tested with the hand-written fixture `yandex_geocode_doc_shape.json`. |
| Terms ⚠ | Yandex's free licence for the HTTP Geocoder restricts how results may be used (historically: shown on a Yandex map, request limits per day). Review the current terms before recommending the key; the feature is off unless the user enters a key. |
| Errors | Any Yandex failure (invalid key 403, quota 429, timeout) is ignored by the composite; it never hides TomTom/Nominatim results. |

## 7. KGM (Karayolları Genel Müdürlüğü) road status

`https://www.kgm.gov.tr/Sayfalar/KGM/SiteTr/YolDanisma/CalismaYapilanYollar.aspx` and the "Trafiğe Kapalı
Yollar" / "Günlük Yol Durumu Bülteni" pages are SharePoint HTML pages per regional directorate; the site's
`rss.aspx` is an HTML page, not a feed. **No machine-readable public road-status feed was found** → not
implemented. Re-checked on 2026-12-09, see §9.3.

## 8. How the data modules use these sources

| Module | Source(s) | Cache (normal / low-data) | Stale copy on failure |
|---|---|---|---|
| `:data:weather` | Open-Meteo + Nominatim place name (in parallel) | 15 min / 60 min per ~1 km cell; ≤ 45 min shown at once while refreshing | ≤ 12 h |
| `:data:places` | Overpass (overpass-api.de, dresel.systems for Türkiye/Europe, maps.mail.ru; hedged failover) | 10 min / 30 min per ~500 m cell; ≤ 24 h shown at once while refreshing | ≤ 7 days |
| `:data:fuel` stations | Overpass `amenity=fuel` (region lookup in parallel) | 10 min / 30 min; ≤ 24 h shown at once while refreshing | ≤ 7 days |
| `:data:fuel` prices | distributors (PO, Shell, TP, Aytemiz) and EPDK for brands no distributor covers, all in parallel; EPDK again for pairs a failed distributor left open; the list waits ≤ 6 s per source (distributor deadline 10 s, EPDK 20 s — EPDK took > 45 s on 2026-12-10), late answers fill the cache | 6 h / 12 h per source + region; ≤ 12 h shown at once while refreshing (each price shows its own `updatedAt`) | ≤ 48 h |
| `:data:fuel` region | Nominatim → province/district, kept per ~1 km cell (no expiry) | — | — |
| `:data:traffic` | TomTom (optional user key); Ev/İş places in `files/innova-favorites.json` (no network) | 2 min / 5 min | ≤ 15 min |
| `:data:radio` | Radio Browser (DNS discovery + `/json/servers` daily + bootstrap list, failover) | 6 h / 12 h per category; search 30 min | ≤ 30 days |
| `:data:earthquake` | AFAD event service (primary) + Kandilli list (secondary), merged | 2 min / 5 min per source | ≤ 6 h |
| `:data:pharmacy` on duty | İzmir open data (35), Ankara Eczacı Odası (6); province via Nominatim | 30 min / 2 h per province **and day**; same-day copy ≤ 2 h shown at once while refreshing | same day only (≤ 24 h, key contains the date) |
| `:data:pharmacy` fallback | Overpass `amenity=pharmacy` (duty status UNKNOWN) | 6 h per ~500 m cell; ≤ 7 days shown at once while refreshing | ≤ 30 days |
| `:data:speedlimit` | Overpass ways + `out geom` (`[timeout:15]`), per 0.01° tile (+55 m margin); the tile ~45 s ahead is loaded in the background while moving | 7 days / 30 days per tile; expired tile used if the refresh takes > 1 s | ≤ 90 days |
| Nominatim reverse (shared) | `nominatim.openstreetmap.org`, ≤ 1 req/s | per ~1 km cell in memory **and on disk for 30 days** | — |
| Place search (`:data:traffic`) | TomTom Orbis search; when weak also Nominatim `/search` (same ≤ 1 req/s gate) + Yandex (user key) | TomTom: last query; Nominatim / Yandex: 10 min in memory per query and ~10 km area | — |

"Shown at once while refreshing" = stale-while-revalidate: the copy is returned immediately with its real `fetchedAt`
(`DataProvenance.fromCache = true`) and the refresh completes in the background; single-shot calls give the network
1 s to beat the copy. `observe…()` streams emit the copy first and then the network result.
`NearbyPrefetcher.prefetch(point)` warms places (one combined query), pharmacy, speed limit tile, weather and fuel in
parallel, at most once per ~1 km cell per 5 min; places/OSM-pharmacy warming is skipped in low-data mode.
Socket timeouts (shared OkHttp client): connect 6 s, read 15 s, call 30 s (was 10/20/45 s); Overpass connect 5 s,
Nominatim read 8 s.
| `:data:toll` tariffs | bundled `assets/toll_tariffs.json` built from the KGM PDFs (§13) — no network | — | — |
| `:data:toll` Avrasya | Avrasya Tüneli `api/toll/priceHtml` (§13.3) | 24 h / 72 h | ≤ 180 days, then the bundled value |
| `:data:toll` new-tariff check | KGM tariff index page, list of linked PDFs (§13.1) | 7 days | — |

Fuel price attachment rules: a station gets prices only if its OSM `brand`/`name`/`operator` maps to a brand
key and a verified source has a row for the query point's region; stations whose own `addr:province`/`addr:city`
names a different province get none. The region is resolved from the query centre (not per station), so near
district borders a BRAND_DISTRICT price may belong to the neighbouring district — the label says
"Marka il/ilçe fiyatı", never a pump price.

## 12. Keyless traffic (research 2026-12-09)

Goal: traffic that is useful with **zero** API keys. Checked from the same container on **2026-12-09
(~18:30 UTC)**, same honest User-Agent. Result: the only verified keyless traffic source is Google Maps itself,
used through its official intents/URLs (Google Maps is never re-implemented, no traffic data is copied into the
app). No Turkish public traffic API could be verified, so none is implemented.

### 9.1 Google Maps (no key) — ✅ implemented

| | |
|---|---|
| Docs | `https://developers.google.com/maps/documentation/urls/get-started` (HTTP 200, fetched 2026-12-09) and `https://developers.google.com/maps/documentation/urls/android-intents` (HTTP 200) |
| Traffic map | `https://www.google.com/maps/@?api=1&map_action=map&center={lat}%2C{lon}&zoom=13&layer=traffic`. Documented parameters: `map_action=map` (required), `center` (optional; without it Maps centres on the user), `zoom` 0–21, `layer` = `none` \| `transit` \| `traffic` \| `bicycling`. Opened as `ACTION_VIEW` with package `com.google.android.apps.maps`, falling back to any handler (browser). Built by `core.model.GoogleMapsUrls.trafficMap`. |
| Ev / İş traffic | `google.navigation:q={lat},{lon}&mode=d` (`core.common.NavigationIntents`) — documented: "q … latitude and longitude coordinates or a query-formatted address", "mode … d for driving". Maps then shows live traffic on the route and the ETA. |
| Car (Car App Library) | `CarContext.startCarApp` accepts only `ACTION_NAVIGATE` with `geo:{lat},{lon}`, `geo:0,0?q={address}` or `geo:0,0?q={place}` (verified in the `CarContext` reference, HTTP 200, 2026-12-09). There is **no** Car-App intent to open a map view with a traffic layer, so the car screens offer only "Eve git" / "İşe git"; "Haritada trafik" exists on the phone and in the phone's car preview only. |
| Data | None stored or shown by INNOVA; the user sees Google's own traffic in Google Maps. Ev/İş coordinates stay in an app-private file and go to Maps only when the user taps a route. |

### 9.2 İstanbul (İBB Açık Veri) — ❌ not verifiable, not implemented

- `https://data.ibb.gov.tr/api/3/action/package_search?q=trafik…`, `https://data.ibb.gov.tr/`,
  `https://api.ibb.gov.tr/`, `https://data.istanbul/…`, `https://www.data.istanbul/…`: **TLS handshake reset**
  (`curl: (35) Recv failure: Connection reset by peer`) on every attempt from this container (3+ tries,
  2026-12-09 18:27–18:30 UTC). The web fetcher got HTTP 503 for the dataset pages.
- What public search results say (not verified by a request from here): the portal lists a dataset
  "Trafik İndeksi Web Servisi" (`/dataset/trafik-indeks-degeri-web-servisi`) with a `…/TrafficIndexHistory/{n}/{unit}`
  history call, and a CSV dataset "İstanbul Trafik İndeksi" with **daily** min/max/average values whose
  listing shows last update April 2024, licence "İBB Açık Veri Lisansı". A third-party tool describes a live
  index, but its exact URL, scale (0–100 vs 1–99), refresh rate and terms could not be checked.
- Decision: per the project rules (no unverified endpoints, no invented URLs) **no İBB adapter and no
  "İstanbul trafik yoğunluğu: %NN" line**. Re-test from a phone on a Turkish network; if the web service
  answers without a key and the licence allows app use, add an adapter with a recorded fixture.

### 9.3 KGM — ❌ no official feed, not implemented

- `https://www.kgm.gov.tr/` (HTTP 200), `…/YolDanisma/CalismaYapilanYollar.aspx` (200),
  `…/YolDanisma/TrafigeKapaliYollar.aspx` (200): SharePoint HTML, no feed; `robots.txt` → 404.
- The home page now links `https://yol.kgm.gov.tr/kapaliyollar` (HTTP 200): a single-page web app (MapLibre)
  whose bundle calls relative, **undocumented** internal paths (`api/enums`, `api/workings/search`). These are
  not a published/official data feed, have no stated terms, and were not called; using them would be scraping a
  private web-app API → **rejected**.
- `https://yol.kgm.gov.tr/robots.txt` → 404. No RSS/JSON/GeoJSON road-works feed found.

---

The sections below were checked on **2026-12-09** (Europe/Istanbul evening, UTC+3) from the same container with
the same User-Agent. Fixtures in `data/{earthquake,pharmacy,speedlimit}/src/test/resources/fixtures/` are trimmed
copies of those real responses (pharmacy rows are public business listings published by the sources; no personal
data).

## 9. Earthquakes — post-event information only (NOT early warning)

Both agencies publish an event **after** it happened (AFAD's docs: "new earthquakes and updates appear in the
service within a few seconds" of their solution; in practice minutes after the origin time). `:data:earthquake`
polls every 5–15 min. **This is not an early-warning system**; every UI must say so
(`earthquake_disclaimer`: "Bu bir erken uyarı sistemi değildir …").

### 9.1 AFAD Deprem Dairesi — event web service ✅ (primary)

| | |
|---|---|
| URL | `GET https://servisnet.afad.gov.tr/apigateway/deprem/apiv2/event/filter` |
| Old URL | `https://deprem.afad.gov.tr/apiv2/event/filter?…` → **HTTP 302** to the URL above (the docs page says to update apps to the new address) |
| Docs | `https://deprem.afad.gov.tr/event-service` (Angular page; text read from its bundle `37-es2015.*.js`) |
| Auth | none |
| Terms | "Verileri kullanırken … AFAD Deprem Dairesi Başkanlığı'nı kaynak olarak belirtiniz." → attribution required. Service holds only the latest 1000 events; "querying more often than every 10 seconds does not return newer data". |
| Verified | ✅ 2026-12-09: HTTP 200 `application/json;charset=utf-8`; `lat=abc` → HTTP 400 `{"status":400,"error":"Parameter Exception","exception":"FormatException",…}`; empty window → `[]` |

Documented parameters: `start`, `end` (UTC, `yyyy-MM-ddTHH:mm:ss`), box (`minlat,maxlat,minlon,maxlon`) **or**
radial (`lat,lon,maxrad,minrad` in metres), `mindepth/maxdepth`, `minmag/maxmag/magtype`, `limit/offset`,
`orderby=timedesc|time|magnitudedesc|magnitude`, `format=json|xml|csv|kml|geojson`, `eventid`.
INNOVA uses only `start,end,orderby=timedesc,limit=500,format=json[,minmag]` — **the user's position is never sent**;
distances are computed on the device.

```
GET …/event/filter?start=2026-12-02T00:00:00&end=2026-12-09T23:59:59&minmag=3&orderby=timedesc&limit=100&format=json
[{"rms":"0.41","eventID":"736719","location":"Göksun (Kahramanmaraş)","latitude":"37.9885","longitude":"36.54767",
  "depth":"10.51","type":"ML","magnitude":"3.2","country":"Türkiye","province":"Kahramanmaraş","district":"Göksun",
  "neighborhood":"Aslanbeyçiftliği","date":"2026-12-09T16:38:05","isEventUpdate":false,"lastUpdateDate":null}, …]
```
All values are **strings**; `date` is **UTC without offset** (docs: "All times are UTC"; confirmed against Kandilli:
the same Ovacık event is AFAD 16:50:24 and Kandilli 19:50:23 local). `type` seen: `ML`, `MW`. Events outside Türkiye
are included (`country` "İran", "Bulgaristan", …). `isEventUpdate=true` marks revised solutions (e.g. the M5.5 İskilip
event of 2026-12-03).

### 9.2 Kandilli Rasathanesi (KRDAE-BDTİM) — "Son 500 deprem" ✅ (secondary)

| | |
|---|---|
| URL | `GET http://www.koeri.boun.edu.tr/scripts/lst0.asp` (HTTP only; **HTTPS: connection reset** from this container) |
| Format | HTML page, `<pre>` fixed-width table, **windows-1254**, newest first, last 500 events |
| Auth | none; robots.txt → 404 (none) |
| Terms (printed on the page) | Copyright Boğaziçi Üniversitesi Rektörlüğü; may be used **with source attribution** ("Boğaziçi Üniversitesi Kandilli Rasathanesi ve Deprem Araştırma Enstitüsü Bölgesel Deprem-Tsunami İzleme ve Değerlendirme Merkezi"); **no commercial use without written permission**. INNOVA is a personal, non-commercial app → used with attribution. If the app is ever distributed commercially, disable it (`EarthquakeSourcesConfig(kandilliEnabled = false)`). Page also states "YAPAY SARSINTI ANALİZİ YAPILMAMIŞTIR" (quarry blasts not filtered) and that values are quick solutions. |
| Verified | ✅ 2026-12-09 HTTP 200 `text/html` (72 KB) |

```
Tarih      Saat      Enlem(N)  Boylam(E) Derinlik(km)  MD   ML   Mw    Yer                                             Çözüm Niteliği
2026.12.09 19:38:04  38.0148   36.5522        2.1      -.-  3.1  3.1   YANTEPE-GOKSUN (KAHRAMANMARAS)                    İlksel
2026.12.09 14:48:57  37.9588   28.8225        5.5      -.-  3.1  3.1   KIZILDERE-BUHARKENT (AYDIN)                       REVIZE01   (2026.12.09 14:48:57)
```
Times are **Türkiye local (UTC+3)**. `-.-` = magnitude not computed; we prefer Mw, then ML, then MD. The app's
network security config already permits cleartext, which this source needs.

### 9.3 De-duplication
Same event ⇔ |Δt| ≤ 60 s, epicentres ≤ 50 km, |ΔM| ≤ 1.0. Observed pairs: Göksun AFAD 16:38:05Z 37.9885/36.5477 M3.2
↔ Kandilli 16:38:04Z 38.0148/36.5522 M3.1 (≈ 3 km); Buharkent/Sarayköy AFAD 11:48:57Z ↔ Kandilli 14:48:57 local.
AFAD is the headline (official authority); both reports are kept in `Earthquake.reports`.

### 9.4 Rejected
- AFAD radial search (`lat/lon/maxrad`) works but would send the user's position → not used.
- No other keyless Turkish source verified. EMSC/USGS were not needed (AFAD+Kandilli cover Türkiye) and were not checked.

## 10. On-duty pharmacies (nöbetçi eczane)

Coverage is **İzmir (35) and Ankara (6) only**. All other provinces return `AppError.Unsupported("pharmacy-duty:<plate>")`
and the UI shows OSM pharmacies labelled **"Eczane (nöbet durumu bilinmiyor)"** — an OSM pharmacy is never shown as
on duty. The duty sources are fetched per province, never with the user's position; the province comes from the
existing Nominatim reverse geocoder (≤ 1 req/s, cached per ~1 km cell). Pharmacy addresses are **not** geocoded:
both sources ship coordinates, and the existing Nominatim client is reverse-only (bulk forward geocoding would also
break the OSMF usage policy).

### 10.1 İzmir Büyükşehir Belediyesi open data ✅ (official, documented)

| | |
|---|---|
| URL | `GET https://openapi.izmir.bel.tr/api/ibb/nobetcieczaneler` |
| Catalogue | CKAN `https://acikveri.bizizmir.com/api/3/action/package_search?q=eczane` → dataset `nobetci-eczaneler-ve-eczane-listesi` |
| Licence | "Izmir Metropolitan Municipality Open Data License" = **CC BY 4.0** (`acikveri.bizizmir.com/tr/license`): commercial and non-commercial use allowed with attribution |
| Auth | none |
| Verified | ✅ 2026-12-09 HTTP 200 `application/json; charset=utf-8`, 73 rows, all with coordinates |

```json
{"Tarih":"2026-12-09T08:00:00","LokasyonY":"27.195370","LokasyonX":"38.422834","BolgeAciklama":"24:00DEN SONRA- ÇAMDİBİ",
 "Adi":"ECZANE EVREN ECZANESİ","Telefon":"02324691762","Adres":"SERİNTEPE MH. 4321 SK. NO:2/C","BolgeId":4,"Bolge":"ALTINDAĞ",
 "UzaklikMetre":null,"EczaneId":-1,"IlceId":0}
```
`LokasyonX` = **latitude**, `LokasyonY` = longitude. `Tarih` = duty start as given (08:00); no end time is published.
`BolgeAciklama` (15/73 rows) is a free-text region hint, shown verbatim.

### 10.2 Ankara Eczacı Odası ✅ (official chamber, undocumented endpoint)

| | |
|---|---|
| URL | `GET https://www.aeo.org.tr/getPharmacies/{yyyy-MM-dd}` — the call made by the chamber's own public page `https://www.aeo.org.tr/nobetci-eczaneler` |
| Response | `{"status":"success","html":"<div class=\"petition-list\">…"}` — an HTML fragment, one `div.inline-box` per pharmacy |
| Auth / access | none: no token, no cookie, no captcha; robots.txt `User-agent: * Allow:/`; no terms of use found (only a KVKK page) |
| Verified | ✅ 2026-12-09 HTTP 200, 52 rows (Ankara districts + Kırıkkale, Yahşihan, Delice, Keskin, Karakeçili; one "Ilcesi Belirlenmemis") |

Per box: `data-district`, `<h4>NAME ECZANESİ</h4>`, `<p>address <br>directions <span>phone</span></p>`,
Google Maps link `…query=39.93230224791,32.823012471199`. **No duty hours** are published → `PharmacyDuty.startsAt = null`;
the app requests the current calendar date, exactly like the chamber's page. Undocumented → any unparseable layout
is a `Parse` error (cache/OSM fallback), never invented rows. Kırıkkale (71) is **not** declared as covered: the list
contains only a few Kırıkkale rows and the chamber's coverage of that province was not verified.

### 10.3 Sources rejected / not verified
| Source | Result |
|---|---|
| İstanbul Eczacı Odası `istanbuleczaciodasi.org.tr/nobetci-eczane/` (İstanbul 34, Yalova 77) | ❌ Data only through a private "web gate" (`/api/nobetci-eczane-web/`) that needs a signed per-session token (`X-Web-Token`, issued in the page shell, refreshed via a session call). That is an access-control mechanism for their own site/app → **not used** (would be bypassing an access restriction). |
| İBB open data `data.ibb.gov.tr` (CKAN) | ❌ Not verifiable: TLS connection reset from this container (3 attempts); WebFetch got HTTP 503. No adapter. |
| e-Devlet "Nöbetçi Eczane Sorgulama" (`turkiye.gov.tr/saglik-titck-nobetci-eczane-sorgulama`, nationwide) | ❌ HTML form POST with a session `token`; e-Devlet is not an API and automated querying is not offered → not used. |
| Türk Eczacıları Birliği `teb.org.tr` | ❌ Homepage has no on-duty link or feed (searched for "nobet"); nothing to verify. |
| Municipal CKAN portals: Konya (`acikveri.konya.bel.tr`), Gaziantep, Bursa (`acikyesil.bursa.bel.tr`) | ⚠ Reachable; Konya has only a static pharmacy list (2021, not on-duty), Gaziantep/Bursa nothing. Ankara, Kocaeli, Antalya, Kayseri, Mersin, Sakarya, Samsun, Balıkesir, Eskişehir, Denizli portals: proxy 502 / connection reset → not verified. |
| İzmir Eczacı Odası `izmireczaciodasi.org.tr/nobetci-eczaneler` | HTTP 403 to our client → not used; the municipality feed covers İzmir. |
| Bursa / Antalya / Kocaeli chambers | proxy 502 from this container → not verified. |
| Third-party aggregators (nobetcieczane.org, eczaneler.org, collectapi, Apify actors) | ❌ Need API keys and/or republish scraped chamber data → not used. |

### 10.4 OSM fallback
Overpass `nwr["amenity"="pharmacy"](around:R,lat,lon)` via the shared client; only elements tagged
`amenity=pharmacy` are kept (one recorded response also contained a `shop=tyres` node).

## 11. Speed limits and speed cameras — OSM via Overpass

### 11.1 Query (verified ✅ 2026-12-09 on maps.mail.ru; overpass-api.de still resets TLS from this container)
```
[out:json][timeout:25][bbox:41.0195,28.9095,41.0305,28.9205];
way["highway"~"^(living_street|motorway|motorway_link|primary|primary_link|residential|road|secondary|secondary_link|service|tertiary|tertiary_link|trunk|trunk_link|unclassified)$"];out tags geom qt;
(node["highway"="speed_camera"];relation["type"="enforcement"]["enforcement"~"^(maxspeed|average_speed)$"];);out tags center qt;
```
Tiles are 0.01° × 0.01° (≈ 1.1 × 0.85 km) plus a 0.0005° margin; only the tile box is sent, never the position.
`out geom` returns the **full, unclipped** way geometry (verified: 240 of 1334 points lay outside the box).
Recorded tile 41.02–41.03 N / 28.91–28.92 E (İstanbul, O-1/Davutpaşa): 183 elements, 110 KB; trimmed fixture keeps 73.
mail.ru answered **504 HTML** on 4 of 5 attempts before succeeding → tiles are cached for 7 days and failed tiles
back off (30 s … 10 min).

```json
{"type":"way","id":985644285,"geometry":[{"lat":41.02…,"lon":28.91…},…],"tags":{"highway":"primary","lanes":"3","maxspeed":"30","name":"Davutpaşa Caddesi","oneway":"yes"}}
{"type":"node","id":251296313,"lat":41.0215597,"lon":28.9192564,"tags":{"direction":"230","highway":"speed_camera","maxspeed":"80"}}
```
Observed Overpass failure modes handled: HTTP 504 with HTML body, HTTP 200 HTML error pages, and JSON with
`"remark":"runtime error: …"` (treated as a failure, not as "no roads").

### 11.2 Turkish implicit values — taginfo (2026-12-09)
`taginfo.openstreetmap.org/api/4/tag/stats`: `maxspeed=TR:*` is **not used** (0); the zone codes live in
`maxspeed:type` (`TR:urban` 5 848, `TR:rural` 80, `TR:trunk` 24, `TR:motorway` 1) and `source:maxspeed`
(`TR:urban` 15, `TR:rural` 47, `TR:trunk` 92, `TR:motorway` 23). The parser reads all three keys.

### 11.3 Legal defaults — Karayolları Trafik Yönetmeliği md. 100 ✅
Source: consolidated text on **mevzuat.gov.tr**, MevzuatNo **8182** (RG 18.07.1997/23053 mük.), fetched 2026-12-09 via
`https://www.mevzuat.gov.tr/anasayfa/MevzuatFihristDetayIframe?MevzuatTur=7&MevzuatNo=8182&MevzuatTertip=5`.
Md. 100 (Değişik: RG-1/9/2010-27689) table, row "Otomobil (M1), (M1G)":
**yerleşim yeri içinde 50 · şehirlerarası çift yönlü karayolu 90 · bölünmüş yol 110 · otoyol 120 km/s.**
Mapping used: `TR:urban`→50, `TR:rural`→90, `TR:trunk`→110 (OSM "rural dual carriageway"), `TR:motorway`→120,
labelled **"varsayılan"** (`SpeedLimitKind.LEGAL_DEFAULT` / `OSM_TAGGED_LEGAL_DEFAULT`). The same article lets the
İçişleri Bakanlığı raise car limits by up to 20 km/s and local commissions by up to 32/20 km/s on certain divided
roads, so the defaults can differ from the signs. A way without any maxspeed information yields **no value** — the
highway class (e.g. motorway) is never turned into a limit.

### 11.4 Speed cameras — legal note ⚠
Md. 101 of the same regulation: *"Hız sınırlarını ölçen cihazların yerini tesbit veya sürücüleri ikaz edici her türlü
cihazın imal ve ithali ile araçlarda bulundurulması yasaktır."* The data layer returns OSM `highway=speed_camera`
nodes and `type=enforcement` relations (label "OSM verisi, eksik olabilir"), but whether displaying/announcing them is
permissible is a decision for the user; the UI should keep camera display/announcements **off by default** (explicit
opt-in) until the user decides.
**2026-12-17:** camera badge + voice warnings shipped behind `AppSettings.navSpeedCameras` (phone Ayarlar › Navigasyon ›
"Hız kamerası uyarıları"), **off by default**; when off nothing is downloaded, shown or spoken.

### 11.5 Route speed cameras — tile query (verified ✅ 2026-12-16, `SpeedCameraRepository`)
Query per 0.2° tile (≈ 22 × 17 km), sent through the shared `OverpassClient` (same instances, User-Agent, slots, hedging):
```
[out:json][timeout:25][bbox:40.6000,29.8000,40.8000,30.0000];node["highway"="speed_camera"];out qt;
rel["type"="enforcement"]["enforcement"~"^(maxspeed|average_speed|traffic_signals)$"];out body qt;node(r);out qt;
```
Results from this container (data `timestamp_osm_base` 2026-12-15T21:21:14Z):
- `ovp.dresel.systems`: HTTP 200 in 1.1–2.9 s. `maps.mail.ru`: HTTP 200 in 13–24 s, same element ids. `overpass-api.de`:
  **no answer within 40 s** (still unreachable from this container).
- İstanbul bbox 40.95,28.85,41.10,29.15: 87 `highway=speed_camera` nodes (66 with `direction`, 65 with `maxspeed`), 1 relation
  (`enforcement=maxspeed`, 2 device nodes), 15.9 KB. Tile 41.0–41.2 N / 28.8–29.0 E: 74 nodes, 13.5 KB
  (fixture `data/speedlimit/src/test/resources/fixtures/overpass_cameras_istanbul_tile.json`).
- Ankara tile 39.8–40.0 N / 32.6–32.8 E: 21 nodes, 0 relations; bbox 39.80,32.60,40.05,33.00: 41 nodes + 1
  `enforcement=traffic_signals` relation (`device` + `from`).
- Tile 40.6–40.8 N / 29.8–30.0 E (D-100 Kuruçeşme, İzmit): 23 cameras + 2 `average_speed` relations
  "Kuruçeşme Ortalama Hız Uygulaması - Ankara/İstanbul Yönü" (`from`/`to`/`device` nodes, `section` ways, `maxspeed=70`),
  4.8 KB (fixture `overpass_cameras_kurucesme_tile.json`).
- Whole Türkiye (bbox 35.8,25.6,42.2,44.9) `type=enforcement`: 45 relations — average_speed 20, maxspeed 7,
  traffic_signals 1, other/untagged 17. Section relations mix roles: some have `from`/`to`, some only two `device`
  nodes, Malatya "OHTS" uses `street` way members with `from`/`to`. `camera:direction` was not seen on Turkish nodes.
- `direction` semantics: OSM wiki (Tag:highway=speed_camera) — "the way the speed camera faces". Measured on one-way
  roads in 40.8–41.3 N / 28.5–29.5 E: 107 of 120 cameras face **against** the travel direction, 12 along, 1 other.
  Therefore a camera applies to a route segment when the segment bearing is within ±60° of `direction + 180°`;
  cameras without a numeric/cardinal direction (incl. `forward`/`backward`, `90;270`) are kept. Negative values occur
  (`-113`) and are normalised.
Caching: per tile on disk 7 days (30 days low-data), expired tiles ≤ 90 days used when the refresh fails, failed tiles
back off 30 s … 10 min, ≤ 2 tile downloads in parallel. Only tile boxes are sent. Licence: © OpenStreetMap
contributors, ODbL (already listed in Ayarlar → Hakkında → Veri kaynakları as "OpenStreetMap").

## 13. Toll tariffs — otoyol ve köprü geçiş ücretleri (research 2026-12-10)

Scope: **vehicle class 1** only (otomobil: two axles, wheelbase < 3.20 m — the Elantra). Prices include VAT as
published. Only official publishers were used: KGM and the operator's own site (Avrasya Tüneli). Nothing is
interpolated; a station pair the document does not print has no fare.

### 13.1 KGM index (official list of all tariff documents)

| | |
|---|---|
| Entry page | `https://www.kgm.gov.tr/Sayfalar/KGM/SiteTr/Otoyollar/UcretlerAna.aspx` → "Otoyol ve Köprü Geçiş Ücretleri" |
| Index | `https://www.kgm.gov.tr/Sayfalar/KGM/SiteTr/Otoyollar/UcretlerYeni.aspx` (SharePoint HTML, 200, ~100 KB) |
| Documents | 20 PDFs under `https://www.kgm.gov.tr/SiteCollectionDocuments/KGMdocuments/Otoyollar/OtoyolKopruUcret/2026Gecis_Ucret/` |
| Auth / format | none; one-page PDF tables (no JSON/CSV published). `Last-Modified: Mon, 02 Nov 2026` on all files |
| Verified | ✅ 2026-12-10 (all 20 PDFs downloaded; the server resets ~1 in 5 connections — the build tool retries) |
| Old URL | `…/Otoyollar/OtoyolveKopruUcretleri.aspx` → 404 |

The PDF folder name contains the year, so a new tariff period means new URLs. The app therefore **does not parse PDFs
at runtime**: `tools/toll/build_toll_tariffs.py` (pdfplumber) converts them at development time into
`data/toll/src/main/assets/toll_tariffs.json` (schema 1, prices in kuruş, each document's URL, SHA-256 and effective
date). At runtime `TollRepository.checkPublishedTariffs()` only fetches the index page (7-day cache) and reports
whether KGM links a different set of PDFs than the bundled one (→ rebuild the asset).

| Document | Operator | Effective ("… itibaren geçerlidir") | Class 1 |
|---|---|---|---|
| 1-15Temmuz-FSM.pdf (15 Temmuz Şehitler + FSM, both directions charged) | KGM | 01.01.2026 | 59,00 TL each |
| 2-Osmangazi.pdf | YİD | 01.07.2026 | 1.170,00 TL |
| 3-YSSKoprusu.pdf (both directions charged) | YİD | 01.07.2026 | 110,00 TL |
| 4-1915Canakkale.pdf | YİD | 01.07.2026 | 1.170,00 TL |
| 5 Anadolu Otoyolu (Çamlıca–Akıncı), 37 stations | KGM | 01.01.2026 | matrix |
| 6 İzmir–Çeşme, 7 İzmir–Aydın, 8/9/10 Çukurova (3 sections), 11 Avrupa (Mahmutbey–Edirne) | KGM | 01.01.2026 | matrix |
| 12 Gebze–Orhangazi–İzmir (two tables: Gebze–Bursa, Bursa–İzmir) | YİD | 01.07.2026 | matrix |
| 13 YSS Köprüsü ve Kuzey Çevre Otoyolu ("Köprü Geçiş Ücreti İçermektedir") | YİD | 01.07.2026 | matrix |
| 14 Kuzey Marmara (Kınalı–Odayeri), 15 Kuzey Marmara (Kurtköy–Akyazı) | YİD | 01.07.2026 | matrix |
| 16 Menemen–Aliağa–Çandarlı, 17 Ankara–Niğde, 18 Malkara–Çanakkale (1915 Köprüsü dahil), 19 Aydın–Denizli | YİD | 01.07.2026 | matrix |
| 20 Çeşmeli–Kızkalesi | YİD | 19.10.2026 | matrix |

Shapes (what the parser relies on, and fails loudly on if it changes):
- **KGM motorways** (5–11): lower-triangular, symmetric. Each station row has 6 class lines; class 1 lists the fares to
  the stations *before* it, then its own U-turn cell (skipped). Some stations are entry/exit in one direction only
  (e.g. Anadolu "Gebze Org. San. Bölgeleri", "Batı İzmit", "Batı Hereke" are rows only; "Doğu Hereke",
  Çukurova "Niğde Güney", "Pozantı (Güney)" are columns only), so the column list is given explicitly where it differs.
- **YİD motorways** (12–20): full entry (GİRİŞ) × exit (ÇIKIŞ) matrices, directional (e.g. Kınalı→Silivri 65 TL,
  Silivri→Kınalı 105 TL). Diagonal (same station = U-turn) skipped. 13/14/15 continue with "SGS" free-flow tables
  (per-direction single passages, classes as columns) — **not imported** (open issue).
- Bridge rules taken from the documents' notes:
  Gebze–Bursa: İstanbul→İzmir pays the bridge at the bridge gate and the motorway part at the exit
  (`separateCrossingIds = osmangazi` on fares from "Osmangazi Köprüsü (İzmir Yönü)"), İzmir→İstanbul pays both at the
  bridge gate (`includedCrossingIds` on fares to "Osmangazi Köprüsü (İstanbul Yönü)", e.g. Bursa Kuzey → 1.540 TL =
  1.170 + 370). Malkara–Çanakkale: every fare to/from "1915 Çanakkale Köprüsü G-5" includes the bridge (G-4→G-5 equals
  the bridge tariff in all classes). YSS Kuzey Çevre: fares between the European (Fenertepe, Işıklar, Ağaçlı,
  Odayeri, Uskumruköy) and Asian stations include the bridge.
- Source typos normalised to the KGM form / column header spelling: "KÜÇÜKILIÇLI"→Küçükkılıçlı,
  "YUMURTALIK SERBEST B."→Yumurtalık Serbest Bölge, "MERMECİLER"→Mermerciler, row "KURNAKÖY"→Kurnaköy 2.

### 13.2 Cross-check with KGM's own fare query (KGM-operated motorways only)

`https://vatandas.kgm.gov.tr/Toll` (linked from the KGM page as "Otoyol Ücret Sorgulama"): `POST /Toll/GetTolls`
(`highwayId`) → JSON array of station names; the fare itself is an HTML form post with an anti-forgery token
(`HighwayId, EntranceTollId, ExitTollId, SinifId`), answering e.g. *"URLA ile ÇEŞME arasındaki ücret 1. sınıf araçlar
için 53 TL'dir. Bu iki gişe arası mesafe 46,9 km'dir."* It covers only the 7 KGM highways (ids 10, 20, 31, 36, 40, 50,
60) and is a form, not an API → **used only as a build-time check**, never by the app. `--check-kgm 3` on 2026-12-10:
**21/21 random pairs equal to the parsed table** (e.g. Abant→Doğu Hereke 242, Edirne→Çatalca 168, Çamtepe→Pozantı
(Güney) 45, Kömürler→Toprakkale 65 TL).

### 13.3 Avrasya Tüneli (operator; not on KGM's list)

| | |
|---|---|
| Page | `https://www.avrasyatuneli.com/ucretlendirme/` (table filled by the page's script) |
| Data | `GET https://www.avrasyatuneli.com/api/toll/priceHtml` with header `X-Bone-Language: TR` (without it: HTTP 500 `{"Message":"An error has occurred."}`; `EN` gives English labels) |
| Shape | `{"EuropeToAsia":"<table>…</table>","IsTabForm":false}` — header row Otomobil / Minibüs / Motosiklet, rows "Gündüz 05:00 - 23:59" and "Gece 00:00 - 04:59" |
| Verified | ✅ 2026-12-10: Otomobil **330,00 TL** (05:00–23:59), **165,00 TL** (00:00–04:59) |
| Effective date | **not stated** by the operator → stored as `effectiveDate = null`, `retrievedOn = 2026-12-10` |

Runtime: refreshed by `AvrasyaClient` (24 h TTL, 72 h low-data, last good ≤ 180 days, then the bundled value inside
`DataResult.Error.cached`). If the operator ever shows different prices per direction (`IsTabForm` with two different
tables) the response is rejected and the last good value is kept.

### 13.4 Not used
- **OSRM public demo** (`router.project-osrm.org`) for "tolls on my route": its wiki limits it to reasonable,
  non-commercial use, ≤ 1 request/s, no uptime/data guarantees; and mapping OSM `toll=yes` ways to tariff stations
  would be guesswork. Skipped — routes are built by the user from the official station lists.
- Third-party toll calculators / news sites: not official publishers, not used.

## 14. Waze Live Map embed — live traffic map without a key (checked 2026-12-10)

| | |
|---|---|
| Docs | `https://developers.google.com/waze/iframe` (HTTP 200, 2026-12-10): `https://embed.waze.com/iframe?zoom=…&lat=…&lon=…`, `zoom` 3–17 (required), `lat`/`lon` (required), `pin=1` / `desc=1` optional; language as path prefix (`/fr/iframe`). |
| URL used | `https://embed.waze.com/tr/iframe?zoom=13&lat={lat}&lon={lon}` (5 decimals, no pin) — `ui.car.state.WazeEmbed.url` |
| Check | `curl` from the container, 2026-12-10 ~23:40 UTC: **HTTP 200** `text/html`, ~65 KB, `lang="tr"`; the page is a JS app loading from `web-assets.waze.com`. Re-checked with lat 41 / lon 29: 200. Not verified inside a WebView on a device. |
| Guidelines | "Do not associate Waze with use of a non-Waze map in any way." / "Do not use Waze-branded materials (logo, icons, etc) with non-Waze maps." — INNOVA shows the embed as delivered, adds no Waze branding, and keeps Google Maps actions separate. |
| App use | Car Trafik section and phone Ayarlar › Trafik. WebView only ever shows `https://embed.waze.com` top-level pages; links out of the embed (e.g. to waze.com / the Waze app) are refused. No data is read from or stored about the map. |
