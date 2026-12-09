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
| Endpoints (in failover order) | `https://overpass-api.de/api/interpreter`, `https://maps.mail.ru/osm/tools/overpass/api/interpreter`, `https://overpass.kumi.systems/api/interpreter` |
| Auth | none |
| Limits / terms | overpass-api.de: ~10 000 queries/day and ≤ 2 concurrent slots per IP; HTTP 429 when slots are exhausted, 504 when overloaded. Data © OpenStreetMap contributors, ODbL — attribution required. |

Verification on 2026-12-08:
- `overpass-api.de` (incl. `lz4.`/`z.`): **TLS handshake reset from this container** (connection reset by peer
  through the egress proxy) — could not be verified from here; it is the canonical public instance and is kept
  first in the list because phones will normally reach it.
- `maps.mail.ru/osm/tools/overpass/api/interpreter`: ✅ HTTP 200 JSON. Under load it answered **HTTP 504 with an
  HTML body** ("Dispatcher_Client::request_read_and_idx::timeout. The server is probably too busy").
- `overpass.kumi.systems` / `overpass.private.coffee`: ⚠ **HTTP 200 with an HTML error page**
  ("runtime error: open64: … osm3s_osm_base"). The client therefore treats any non-JSON body as a failed
  mirror, even on HTTP 200, and fails over.

Query shape (built by `OverpassQueryBuilder`):
```
[out:json][timeout:25];
(nwr["amenity"="fuel"](around:3000,40.9909,29.0303););
out center tags;
```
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

## 7. KGM (Karayolları Genel Müdürlüğü) road status

`https://www.kgm.gov.tr/Sayfalar/KGM/SiteTr/YolDanisma/CalismaYapilanYollar.aspx` and the "Trafiğe Kapalı
Yollar" / "Günlük Yol Durumu Bülteni" pages are SharePoint HTML pages per regional directorate; the site's
`rss.aspx` is an HTML page, not a feed. **No machine-readable public road-status feed was found** → not
implemented. Re-checked on 2026-12-09, see §9.3.

## 8. How the data modules use these sources

| Module | Source(s) | Cache (normal / low-data) | Stale copy on failure |
|---|---|---|---|
| `:data:weather` | Open-Meteo + Nominatim place name | 15 min / 60 min per ~1 km cell | ≤ 12 h |
| `:data:places` | Overpass (failover: overpass-api.de → maps.mail.ru → kumi) | 10 min / 30 min per ~500 m cell | ≤ 7 days |
| `:data:fuel` stations | Overpass `amenity=fuel` | 10 min / 30 min | ≤ 7 days |
| `:data:fuel` prices | distributors first (PO, Shell, TP, Aytemiz), then EPDK only for brand/fuel pairs still missing | 6 h / 12 h per source + region | ≤ 48 h |
| `:data:fuel` region | Nominatim → province/district, kept per ~1 km cell (no expiry) | — | — |
| `:data:traffic` | TomTom (optional user key); Ev/İş places in `files/innova-favorites.json` (no network) | 2 min / 5 min | ≤ 15 min |
| `:data:radio` | Radio Browser (DNS discovery + `/json/servers` daily + bootstrap list, failover) | 6 h / 12 h per category; search 30 min | ≤ 30 days |

Fuel price attachment rules: a station gets prices only if its OSM `brand`/`name`/`operator` maps to a brand
key and a verified source has a row for the query point's region; stations whose own `addr:province`/`addr:city`
names a different province get none. The region is resolved from the query centre (not per station), so near
district borders a BRAND_DISTRICT price may belong to the neighbouring district — the label says
"Marka il/ilçe fiyatı", never a pump price.

## 9. Keyless traffic (research 2026-12-09)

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

