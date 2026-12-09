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

Third-party aggregated lists, such as iptv-org, are not used as built-ins. The user can import any M3U URL themselves.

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

## How to re-verify

Use this check for each URL:

```
curl -sS -A "INNOVA-Drive/1.0 (Android; personal car media app)" <master.m3u8>   # expect #EXTM3U + #EXT-X-STREAM-INF
curl -sS -A "..." <first variant>                                                # expect #EXTINF lines, no #EXT-X-KEY
curl -sS -A "..." -r 0-65535 -o /dev/null -w '%{http_code} %{content_type}' <first segment>  # 200/206 video/MP2T
```

If TRT changes hosts, update `BuiltInSources.official` and this table together. Never ship an unverified URL.
