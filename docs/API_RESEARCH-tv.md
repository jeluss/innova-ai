# Live TV: research on official stream sources

This file records the candidates for the optional built-in playlist **"Resmî yayınlar"** (`BuiltInSources` in `:data:tv`).
The playlist is never added on its own. The user adds it with one tap.

## Acceptance rules

A stream is shipped only if every one of these holds:

1. **Publisher.** The broadcaster publishes the stream itself, on its own website or platform, or the stream is clearly
   intended for public embedding.
2. **No DRM.** The official player marks it `drmSchema: clear`, or it is a plain HLS player.
3. **Ads.** The official player attaches no client-side video ads (IMA/VAST prerolls). Playing such a URL directly
   would skip the broadcaster's ads, which this project does not do. Server-side ad insertion (DAI) is acceptable
   because the ads are part of the stream.
4. **Verified from this container with `curl`.** The check covers three steps:
   - the master playlist returns `#EXTM3U` with `#EXT-X-STREAM-INF`;
   - the first variant playlist contains `#EXTINF` segments and no `#EXT-X-KEY`;
   - the first media segment returns HTTP 200/206 `video/MP2T`.

   The requests use the app's own User-Agent (`INNOVA-Drive/1.0 ...`) and send **no** Referer/Origin spoofing.

These rules apply to **"Resmî yayınlar"**. The second built-in list, **"Türkiye ücretsiz kanallar"**, is a filtered
community list (iptv-org) with its own, looser rules; see the section of that name below. The user can still import
any M3U URL themselves.

**Environment caveat:** the container's egress IP geolocates to the **US**. Streams that are geo-restricted to
Turkey therefore fail the segment check here, even though they may work in Turkey. They are listed as
"not verified", not as broken.

## Verified and shipped

These were verified on 2026-12-09 at 13:05 UTC and re-verified at 13:33 UTC.

| Channel | Stream URL | Published at | Ads / DRM | Result |
|---|---|---|---|---|
| TRT 1 | `https://trt.daioncdn.net/trt-1/master.m3u8?app=clean` | tabii.com (TRT's platform; `trtizle.com/canli/tv/trt-1` redirects there). It is the priority-1 media entry, `adServerType: erstream_dai`, `drmSchema: clear`. | Server-side ad insertion, no DRM | 5 variants (360p–1080p), segments 206 `video/MP2T` |
| TRT Haber | `https://tv-trthaber.medya.trt.com.tr/master.m3u8` | `https://www.trthaber.com/canli-yayin-izle.html`, which plays it directly in a plain `hola_player` with no ad configuration (0 IMA/VAST references) | none / none | 5 variants, segments OK |
| TRT World | `https://tv-trtworld.medya.trt.com.tr/master.m3u8` | `https://www.trtworld.com/live`: the channel config `streamUrl`. No IMA/VAST in the page or its 20 script bundles. | none / none | 5 variants up to 1080p, segments OK |
| TRT Arabi | `https://tv-trtarabi.medya.trt.com.tr/master.m3u8` | `https://www.trtarabi.com/live` and the trtworld.com channel config | none / none | 5 variants up to 1080p, segments OK |

## Rejected

| Candidate | Where seen | Reason |
|---|---|---|
| TRT Spor `trt.daioncdn.net/trtspor/master.m3u8?app=web` and TRT Spor Yıldız `.../trtspor-yildiz/...` | trtspor.com.tr live pages (DAI) | **Not verified.** Playlists load, but every segment returns CloudFront 403 from this US container, which is consistent with a Turkey-only geo-restriction for sports rights. Candidate to add after an on-device check in Turkey. |
| TRT 2, TRT Belgesel, TRT Müzik, TRT Türk, TRT Kurdî, TRT Avaz, TRT Genç, TRT Diyanet Çocuk, TRT EBA, TRT Çocuk (`tv-<channel>.medya.trt.com.tr/master.m3u8`) | tabii.com channel config | The only official player (tabii) attaches **client-side Google IMA ads** (`adServerType: google_ima`), so direct playback would bypass them. In addition, TRT 2 and TRT Belgesel return 403 from this US container (geo-restricted). trt2.com.tr and trtbelgesel.com.tr redirect to tabii. trtturk.com, trtmuzik.net.tr, trtgenc.com.tr and trtdiyanetcocuk.net.tr embed no stream in their HTML. |
| TRT Çocuk `trtcanlitv-lh.akamaihd.net/i/TRTCOCUK_1@181844/master.m3u8` | trtcocuk.net.tr/canli-yayin | Dead legacy Akamai HD URL: HTTP 400 "Invalid URL". |
| tabii Spor 1–8, tabii TV, tabii Çocuk | tabii.com | Platform content with sports/streaming rights. These are FairPlay/Widevine DRM variants, plus "clear" variants on randomized hostnames with IMA ads. |
| CNN Türk `live.duhnet.tv/S2/HLS_LIVE/cnnturknp/playlist.m3u8` | cnnturk.com/canli-yayin | Commercial broadcaster. The player bundle loads IMA and requests Prebid VAST prerolls. |
| TGRT Haber `canli.tgrthaber.com/tgrt.m3u8` | tgrthaber.com/canli-yayin | Player loads `ima3.js` and `video_ad.js` (client-side video ads). |
| Show TV, Kanal D, teve2, TV8 (`*.daioncdn.net/...?app=<id>&ce=3`, Show TV also `st=`/`e=` token) | broadcasters' sites | Commercial streams. The URLs carry the broadcaster web player's app id or a signed, expiring token, so they are not intended for third-party embedding. Ad integrations (`adTagUrl`, GPT) are present. |
| NTV, Ekol TV | ntv.com.tr, ekoltv.com.tr | Live stream is a YouTube embed, which is reachable through the YouTube feature instead. |
| Halk TV, TV100, Haber Global, Sözcü TV | their `/canli-yayin` pages | Pages returned 403/404 to the container, so nothing could be verified. |
| TBMM TV | tbmmtv.tbmm.gov.tr | Proxy CONNECT 502 from the container, so it could not be checked. Worth re-checking from Turkey. |

## Türkiye ücretsiz kanallar (community list, default on)

Source: `https://iptv-org.github.io/iptv/countries/tr.m3u` (iptv-org, community-maintained). Implemented in
`data/tv/.../community/TurkishFreeChannels.kt` and `TvRepositoryImpl.ensureDefaultSources()`.

- **Fetched at runtime**, never bundled. It is stored as a normal playlist (Room) and refreshed at most once per 24 h.
  Failed refreshes are retried at most every 15 min, and the cached copy keeps working offline. It is shown by
  default; the user can hide it in Medya kaynakları › IPTV / M3U listeleri ("Türkiye ücretsiz kanalları göster" switch), which deletes the rows and
  stops downloads. A first download while offline leaves no playlist and shows "Ücretsiz kanal listesi indirilemedi"
  with a retry button.
- **Honest label** in the phone and car UI: "Topluluk listesi: iptv-org · yayınlar kanalların kendi sunucularından ·
  bazıları çalışmayabilir".
- **Allowlist by tvg-id**: a free-to-air national, news, public, kids, music, religion, education or local Turkish
  channel. The channel name is used only when the entry has no tvg-id. Every other entry is dropped, including
  unknown channels.
- **Pay or platform channels are always dropped**, even when they reuse an allowlisted id. The name and id are
  checked at word start for beIN, S Sport, Eurosport, BBC, Disney, Cartoon, BabyTV, Nat Geo, Discovery, Tivibu, TOD,
  Exxen, Digiturk, D-Smart, MovieSmart, Viasat, FX, Sinema TV, FilmBox, Cinemax and HBO (`PAY_NAME_MARKERS`).
- **Excluded despite the allowlist** (previously rejected for signed tokens or web-player app ids): Show TV,
  Kanal D, teve2, TV8.
- **URL rules** (the stream must come from the broadcaster's own server):
  - http(s) only, with a named host; no IP literals and no localhost;
  - no query string, fragment or user-info, which rules out tokens and app ids;
  - no relay or re-streaming hosts (githubusercontent, github.io, workers.dev, onrender, vavoo.to, alwaysdata,
    siteyaptim.live, ensonhaber.com and similar);
  - entries that need `#EXTVLCOPT` User-Agent or Referer headers are rejected;
  - DRM entries were already dropped by the M3U parser.
- **Hints kept as labels**: `[Geo-blocked]` becomes "Bölge kısıtlı" and `[Not 24/7]` becomes "7/24 değil". They are
  shown in the channel subtitle next to the category.
- **Ads (policy note).** Some allowlisted channels were rejected for "Resmî yayınlar" only because their own web
  player adds client-side ads: TGRT Haber, CNN Türk, and TRT 2/Belgesel/Müzik/Çocuk etc. on tabii. They are included
  here because the user asked for the community list. INNOVA does no ad blocking, and the streams play exactly as the
  broadcasters' servers deliver them. Remove these ids from `ALLOWLIST` if this is not acceptable.
- **Player errors** are classified (`ui/car/.../StreamErrors.kt`) and shown in Turkish:
  - 401/403/451: "erişimi reddetti … yalnızca Türkiye'den …";
  - 404/410: address no longer works;
  - TLS: certificate error, never bypassed;
  - network, format, and other HTTP errors.

  Permanent errors stop the retry loop immediately.
- **EPG.** iptv-org's guides are produced by a scraper you run yourself; there is no published keyless Turkish
  XMLTV URL that could be verified. EPG is therefore **not** provided for this list. The "Şimdi/Sonra" panel shows
  "Yayın akışı bilgisi yok" for these channels.

### Spot check: 2026-12-09 18:34 UTC

Snapshot: `data/tv/src/test/resources/m3u/iptv_org_tr_20261209.m3u`. After filtering, 79 channels were accepted.
Each one was requested from this container (**US egress**, through the agent HTTPS proxy) with the app User-Agent,
following master → first variant → first segment, and with no Referer/Origin.

The 403 and TLS results below are **inconclusive** from the US. Many are probably Turkey-only geo-blocks, or the
proxy's own TLS interception, and they may play in Turkey.

**OK: 28 channels.** The segment returned 200/206 unless noted.
- TRT Türk, TRT Avaz, TRT Kurdî, TRT Genç, CNBC-e
- TRT Haber, A Haber, Halk TV, Flash Haber, A Para, Ekotürk, TBMM TV
- TRT Diyanet Çocuk, Minika Çocuk, Minika GO, TRT Müzik, Dream Türk, Number1 TV, Diyanet TV, TRT EBA
- ATV Alanya (200 `video/mp4`), Haber61 TV, Kanal 23, Kanal V (`video/m2ts`), TV 42, TV 264

**403 (probably geo, inconclusive):**
- at the master: TRT 1, TRT 2, Bloomberg HT, TRT Belgesel, TRT Çocuk;
- at the variant: Kral Pop TV, Power TV, PowerTürk TV, Aksu TV, Anadolu Net TV, ETV Kayseri, Kanal 12, Kanal 15,
  Kanal 26, Kanal 58, Kanal Fırat, Kent Türk, Kocaeli TV, Konya Olay TV, Mavi Karadeniz TV, Tivi 6, Van 65 TV.

**404 (dead at check time):**
- at the master: TV4, 24 TV, 360, Tele1, tvnet, Kanal 3;
- at the segment: TGRT Haber, TRT EBA İlkokul, TRT EBA Lise;
- at the variant: TGRT Belgesel.

**502:** ATV (master), A2 (variant), A Spor (variant).

**TLS certificate name mismatch seen through the proxy (inconclusive):**
- Kanal 7 (`kanal7.blutv.com`);
- the `edge1.socialsmart.tv` channels: Altaş, Çay, ETV Manisa, Güneydoğu, İçel, Kanal 32, Kanal 33, MTürk, On4, TV 1, TV 52;
- Çekmeköy TV.

**Other failures:**
- proxy CONNECT 502: Alanya Posta TV, Bursa TV;
- timeout: NOW;
- HTTP/2 PROTOCOL_ERROR: Beyaz TV;
- connection refused on port 1935: TV 41.

Failing channels are not removed by hand: the list is refreshed daily from iptv-org, and the player shows the
Turkish error for that channel. Nothing was tested from Turkey or on a real phone or car.

## YouTube without a key (verified 2026-12-09)

- **Channel uploads.** `https://www.youtube.com/feeds/videos.xml?channel_id=UC…` is the public Atom feed, with no
  key. The 7 suggested channel IDs in `data/youtube/.../SuggestedChannels.kt` were checked at 18:29 UTC; each feed
  returned 200 and the feed `<title>` matched the channel:
  - TRT Haber, NTV, CNN TÜRK, Habertürk TV, SÖZCÜ Televizyonu, TV100, A Haber.
- **Shared and pasted links.** Title and channel come from `https://www.youtube.com/oembed?url=…&format=json`, which
  needs no key. A public video returned 200; a 401/403 means the video is private or not embeddable.
- **@handle → channel ID.** There is no keyless, ToS-compatible endpoint. oEmbed returns 404 for channel URLs. The
  legacy `feeds/videos.xml?user=` resolves "ahaber" to a different channel, so it was rejected. A handle therefore
  needs the optional API key (`channels?forHandle=`). Without the key the UI accepts `UC…` IDs and `/channel/UC…`
  links and explains how to copy the ID on the desktop site.
- **Search without a key** hands the query to the YouTube app (`ACTION_SEARCH`, package
  `com.google.android.youtube`). If the app is missing, it opens `https://www.youtube.com/results?search_query=…`.

## How to re-verify

Use this check for each URL:

```
curl -sS -A "INNOVA-Drive/1.0 (Android; personal car media app)" <master.m3u8>   # expect #EXTM3U + #EXT-X-STREAM-INF
curl -sS -A "..." <first variant>                                                # expect #EXTINF lines, no #EXT-X-KEY
curl -sS -A "..." -r 0-65535 -o /dev/null -w '%{http_code} %{content_type}' <first segment>  # 200/206 video/MP2T
```

If TRT changes hosts, update `BuiltInSources.official` and this table together. Never ship an unverified URL.
