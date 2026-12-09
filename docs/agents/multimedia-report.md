# Multimedia Engineer report: `:data:tv`, `:data:youtube`, `:data:spotify`, `:data:localmedia`

- **Branch:** `worktree-agent-multimedia`, based on `8f5de3a`.
- **Worktree:** `.claude/worktrees/agent-multimedia`. My original worktree was gone after the usage-limit pause, and the
  directory the session was given belonged to the Backend agent, who had live edits in it. I did not touch that one.

**Tests.** Verification command:
`./gradlew :data:tv:testDebugUnitTest :data:youtube:testDebugUnitTest :data:spotify:testDebugUnitTest :data:localmedia:testDebugUnitTest --max-workers=2 --rerun-tasks`.
It reports BUILD SUCCESSFUL with **93 tests, 0 failures, 0 skipped**. `:app` was not built.

| Module | Test class | Tests |
|---|---|---|
| data:tv | M3uParserTest | 14 |
| data:tv | TurkishTextTest | 5 |
| data:tv | XmltvParserTest (Robolectric) | 6 |
| data:tv | TvRepositoryImplTest (Robolectric + Room + MockWebServer) | 16 |
| data:youtube | YouTubeParsingTest | 3 |
| data:youtube | YouTubeRepositoryImplTest (Robolectric + Room + MockWebServer) | 15 |
| data:spotify | SpotifyControllerImplTest (fake adapter) | 15 |
| data:spotify | SpotifyMappingTest (real SDK value and exception classes) | 5 |
| data:localmedia | MediaScannerTest | 4 |
| data:localmedia | LocalMediaRepositoryImplTest (Robolectric + Room, fake SAF tree) | 10 |

## What is real and verified

### TV streams in the built-in list

Four TRT streams are verified. They were curl-checked from this container on **2026-12-09 at 13:05 and 13:33 UTC**:
master playlist, then variant playlist, then a media segment returning 206 `video/MP2T`.

- TRT 1: server-side ads (DAI) via tabii.com, TRT's own platform.
- TRT Haber: trthaber.com.
- TRT World: trtworld.com.
- TRT Arabi: trtarabi.com and trtworld.com.

All four are published by TRT itself, are not DRM-protected, and do not depend on client-side video ads.
Every candidate, rejected ones included, is recorded with its reason in `docs/API_RESEARCH-tv.md`. The rejected ones:

- **Geo-blocked, not verified:** TRT Spor and TRT Spor Yıldız.
- **Client-side IMA ads only:** TRT 2, TRT Belgesel, TRT Müzik and others.
- **Commercial channels:** IMA/VAST ads or player tokens.
- **Dead URL:** the legacy TRT Çocuk Akamai URL.

The container's egress is in the US, so Turkey-only streams could not be checked from here.

### Parsers and logic

These are verified by unit tests only:

- M3U parser
- XMLTV parser, including timezones and gzip
- Turkish search folding
- YouTube request and response handling, written against the documented response formats
- Spotify state machine, against a fake adapter
- SAF index logic, against a fake tree

None of it has been run against a real Spotify app, a real API key, or a real SAF provider.

## Public classes and entry points

### `:data:tv` (`com.innova.drive.data.tv`)

**`TvRepositoryImpl`** is bound to `TvRepository` by `TvModule`, with `TvDatabaseModule` providing the database.

- **Import.** Accepts `http(s)` URLs (OkHttp, 20 MB cap via both Content-Length and a streaming counter, 180 s call
  timeout) and `content://` URIs (ContentResolver).
  - Entries are streamed into Room in batches of 500.
  - A URL that turns out to be a single HLS stream is stored as a one-channel playlist.
- **Refresh.** Uses generation-based replacement. On failure it returns `Error(cached=old playlist)`.
- **Stable channel ids.** Ids are `<playlistId>:<sha1(url|name)>`, so favourites survive refreshes. They are removed
  when the playlist is deleted.
- **EPG.**
  - `refreshEpg` streams XMLTV (.xml or .xml.gz, detected by magic bytes, 80 MB cap).
  - Channels are matched by tvg-id first, then by normalized display-name. For example, `TRT 1 HD` matches `TRT 1`.
  - Only programmes in the window from now−6 h to now+7 d are stored.
  - Programmes that ended more than 6 h ago are deleted on refresh, and hourly from `nowNext`.
- **Search.** Turkish-aware: İ/ı/I/i and diacritics are folded, and LIKE wildcards are escaped.

Supporting classes:

- **`m3u.M3uParser`** handles:
  - BOM, and CRLF or CR-only line endings
  - quoted attributes with commas, single-quoted and unquoted attributes
  - `#EXTGRP`
  - `#EXTVLCOPT` user-agent, referrer and origin; `#EXTHTTP` (whitelisted headers)
  - relative URLs
  - lazy `Sequence` output (tested with 100k generated entries)

  It skips DRM entries (`#KODIPROP license_*`) and unsupported schemes.
- **`epg.XmltvParser`, `epg.XmltvTime`**: the XMLTV parser and its `yyyyMMddHHmmss ±HHMM` time format.
- **`TurkishText`, `ChannelGroupMapper`**: text folding, and group-title mapping (haber/news, spor/sports, müzik/music,
  çocuk/kids, belgesel/documentary, genel/ulusal → GENERAL, otherwise OTHER).
- **`BuiltInSources`**: `OFFICIAL_URI = "innova-builtin://resmi-yayinlar"`, `OFFICIAL_NAME_RES` ("Resmî yayınlar"),
  and `official` (the 4 channels). The UI adds the list with one tap by calling
  `importPlaylist(getString(OFFICIAL_NAME_RES), OFFICIAL_URI)`. It is never added automatically.
- **`source.SourceFetcher` / `DefaultSourceFetcher`**: an internal seam, also bound in `TvModule`.

### `:data:youtube` (`com.innova.drive.data.youtube`)

**`YouTubeRepositoryImpl`** is bound by `YouTubeModule`.

- **Calls.**
  - `search.list` with type=video or channel, plus eventType=live for `liveOnly`, regionCode=TR, relevanceLanguage=tr,
    safeSearch=moderate.
  - `videos.list` with part=snippet,contentDetails,statistics,liveStreamingDetails.
  - Channel uploads go through `channels.list` → uploads playlist → `playlistItems.list` → `videos.list`. Private or
    deleted uploads are dropped.
- **Field mapping.** Duration comes from `IsoDuration`. Live videos get a null duration, and so does any field the API
  did not return. Nothing is guessed.
- **Cache.** Responses are cached in Room for 30 min, or 2 h in `lowDataMode`, keyed without the API key. A stale entry
  is returned as `Error.cached` when the call fails.
- **Errors.**
  - Missing or blank key → `MissingApiKey(YOUTUBE_DATA)`.
  - Quota reasons → `RateLimited`.
  - keyInvalid, API_KEY_INVALID, keyExpired, accessNotConfigured, Android-blocked, other 403/401 → `InvalidApiKey`.
  - Resource-level reasons such as `playlistItemsNotAccessible` → `NoData`.
- **Storage.** Recents (with last position, newest first, trimmed to 200) and favourites are kept in Room.
- **`AndroidKeyRestrictionInterceptor`** adds `X-Android-Package` and `X-Android-Cert` (signing-cert SHA-1) to
  googleapis requests. Without these, the "Android apps" key restriction that `API_SETUP.md` recommends rejects every
  call. The key itself is never logged.

### `:data:spotify` (`com.innova.drive.data.spotify`)

**`SpotifyControllerImpl`** is bound by `SpotifyModule`.

- **Before connecting.** No client id → `NOT_CONFIGURED`. Spotify missing → `SPOTIFY_NOT_INSTALLED`. In both cases the
  SDK is never touched.
- **Failure classification** (`SpotifyFailure.classify`):

  | SDK exception | Result |
  |---|---|
  | NotLoggedIn, UserNotAuthorized, AuthenticationFailed | `AUTH_REQUIRED` |
  | CouldNotFindSpotifyApp | `SPOTIFY_NOT_INSTALLED` |
  | OfflineMode, SpotifyDisconnected, ConnectionTerminated | `DISCONNECTED` (reconnectable) |
  | UnsupportedFeatureVersion, other | `ERROR` |

- **Auto-reconnect.**
  - Uses `Backoff(2 s…60 s)` and at most 5 attempts.
  - It only runs while `connectionState` or `playerState` has collectors.
  - It never opens the auth view; only an explicit `connect()` passes `showAuthView(true)`.
  - It stops on auth errors.
- **Timeouts and stale callbacks.** `connect` times out after 90 s. Generation counters make stale SDK callbacks no-ops.
- **Player state.** `playerState` is null whenever there is no connection.
  - `isSaved` comes from `getLibraryState`, re-read after `setSaved`, and is null when unknown.
  - Unknown restrictions map to "cannot skip".
- **Premium.**
  - When `canPlayOnDemand == false`, `play("spotify:track:…")` sets `PREMIUM_REQUIRED` and does not send the command.
  - Context URIs (playlist, album) are passed through, and Spotify shuffles them for Free users. A successful play
    returns the state to `CONNECTED`.
  - pause, resume, skip and seek keep working in `PREMIUM_REQUIRED`.
- **Browsing.** `recommendedRoot` uses `ContentType.AUTOMOTIVE`, and `children` pages 50 items. `loadImage` returns
  JPEG bytes through a small LRU cache.

Supporting classes:

- **`SpotifyRemote` / `SpotifySession`** form the thin adapter seam.
- **`SdkSpotifyRemote`** is the only class that calls SDK connection APIs (App Remote 0.8.0, APIs checked with `javap`):
  - every call runs on `Dispatchers.Main`;
  - `CallResult` is wrapped as a cancellable suspend function;
  - `Subscription` is wrapped in `callbackFlow` and cancelled in `awaitClose`;
  - a connection that arrives after the caller gave up is disconnected immediately, so it does not leak.
- **`consumer-rules.pro`** keeps the SDK protocol types and Gson mapper, the error classes, and the Gson TypeToken and
  attribute rules.

### `:data:localmedia` (`com.innova.drive.data.localmedia`)

**`LocalMediaRepositoryImpl`** is bound by `LocalMediaModule`.

- **Adding a folder.** `takePersistableUriPermission` (READ). If it fails, the result is `PermissionDenied(treeUri)`
  and nothing is stored.
- **Scan** (`scan.MediaScanner`):
  - recursive BFS, one `DocumentsContract` child query per directory;
  - hidden folders skipped, depth ≤ 12, at most 20k items;
  - extensions: mp3, flac, aac, m4a, ogg/oga, opus, wav, mp4, m4v, mkv, webm, 3gp;
  - files without a known extension are classified by a whitelist of known MIME types;
  - playlists and wma are excluded.
- **Subtitles.** Video files get a sidecar subtitle. Preference order: `Name.srt/.vtt`, then `Name.tr.srt`, then any
  other `Name.<lang>.srt`, with srt before vtt on ties.
- **Index and metadata.**
  - The index is cached in Room.
  - Tags are read lazily in the background after a scan, with 2 concurrent `MediaMetadataRetriever`s in batches of 64.
    Until then, or if there is no tag, the title is the file name.
  - Unchanged files (same size and mtime) keep their tags on rescan.
- **Revoked permission.** The folder is marked unavailable but stays listed, and `items` / `rescan` return
  `PermissionDenied`. Adding the folder again restores it.
- **`folderOf`.** Looks the item up in the index, or falls back to the `<treeUri>/document/` prefix.
- **Positions.** Stored in Room and removed together with the folder.

Supporting classes:

- **`scan.DocumentTree` / `SafDocumentTree`**: SAF access through ContentResolver and DocumentsContract.
- **`scan.MetadataReader` / `RetrieverMetadataReader`**: tag reading.

## What needs user accounts or keys

| Feature | Requirement | State without it |
|---|---|---|
| YouTube search, channels | A YouTube Data API v3 key from the user, in `SecretStore.YOUTUBE_API_KEY`. If the key is restricted to Android apps, register package `com.innova.drive` and the SHA-1 of the APK signing key. | `MissingApiKey(YOUTUBE_DATA)`. Recents and favourites still work offline. |
| Spotify | A Spotify Developer app client id in `SecretStore.SPOTIFY_CLIENT_ID`. The app must register redirect URI `innovadrive://spotify-callback`, Android package `com.innova.drive` and the signing SHA-1, and add the user under User Management (development mode). The Spotify app must be installed and logged in. Premium is needed for on-demand track playback. | `NOT_CONFIGURED`, `SPOTIFY_NOT_INSTALLED` or `AUTH_REQUIRED` |
| TV | None for the built-in TRT list. Other lists come from user-supplied M3U URLs or files. | Empty list |

## Needs real-device checks (cannot be done in this container)

1. **Spotify App Remote end to end.**
   - Auth view flow.
   - Callbacks arriving on the main thread.
   - Reconnect after killing Spotify.
   - Behaviour with Spotify Free.
   - `getRecommendedContentItems(AUTOMOTIVE)` content.
   - Image loading.
   - Whether `RemoteClientException` reasons for Free-account play need extra mapping.
2. **SAF on Samsung (One UI 7, Android 15).**
   - Persisted permission survives a reboot.
   - SD-card and USB OTG trees.
   - Scan speed on large music folders.
   - `MediaMetadataRetriever` on FLAC, Opus and MKV.
   - Sidecar subtitle URIs are readable by ExoPlayer (the subtitle file shares the tree grant).
3. **TV.**
   - The four TRT streams play in ExoPlayer from Turkey.
   - Check TRT Spor and TRT Spor Yıldız from a Turkish IP; they are documented as candidates.
   - A real large IPTV list (20 MB) imports without excessive memory or time.
   - A real XMLTV .gz of about 50 MB refreshes within acceptable time.
4. **YouTube.**
   - A real key, including one restricted to Android apps, to confirm the `X-Android-Cert` header on the release
     signing key.
   - Quota behaviour.

## Open issues and limitations

- **EPG is not fetched automatically on import.** After `importPlaylist`, the UI should call
  `refreshEpg(playlist.id)` when `playlist.epgUrl != null`. EPG files can be tens of MB, so the import does not wait
  for them.
- **XMLTV ordering.** `<programme>` elements that appear before their `<channel>` element can only match by tvg-id,
  not by display-name. The XMLTV DTD requires channels first, so this matters only for non-conforming files.
- **No paging in `channels()`.** The Flow returns all matching channels, because the contract has no paging. Lists
  with 50k channels should be filtered by group or query in the UI.
- **Built-in list maintenance.** TRT may change hosts; re-verify per `docs/API_RESEARCH-tv.md`.
- **SAF subtitle permission.** Subtitle URIs are document URIs inside the granted tree. `:media` must pass them to
  ExoPlayer as `SubtitleConfiguration`; that is the Android Auto agent's player code.
- **Spotify `connectionState` when idle.** It reflects NOT_CONFIGURED or SPOTIFY_NOT_INSTALLED when a collector
  starts, via `onStart`. It does not live-observe `SecretStore` changes while idle; `connect()` always re-checks.
- **Charsets.** M3U files are decoded as UTF-8. Legacy Windows-1254 lists show replacement characters.

## Requested contract or other-module changes (for the orchestrator)

1. **`:core:model` (optional).** Add `TvRepository.addBuiltInPlaylist()` or expose the built-in URI in the model.
   Right now `:ui:car` cannot reference `BuiltInSources`, because it does not depend on `:data:tv`. `:app` can.
2. **`:core:model` (optional).** Add `SpotifyController.canPlayOnDemand: Flow<Boolean?>`, so the UI can show a
   "Premium" hint before the user taps play.
3. **UI mapping.** Map these `AppError` reason strings to Turkish text. Turkish texts for most of them are provided
   as `tv_error_*` and `spotify_state_*` in each module's `strings.xml`.

   | Feature | Reason strings |
   |---|---|
   | Spotify | `Unsupported("spotify_not_installed")`, `Unsupported("spotify_version")`, `Unsupported("spotify_not_connected")`, `PermissionDenied("spotify_auth")`, `Unknown("spotify_disconnected")`, `Unknown("spotify_error")` |
   | TV | `Unsupported("source_too_large")`, `Parse("no_channels")`, `Parse("hls_stream_not_playlist")`, `Unsupported("unsupported_scheme:<s>")` |

4. **`:app`.** `app/proguard-rules.pro` Spotify rules are now covered by `data/spotify/consumer-rules.pro` and can be
   removed or kept. The app must keep packaging the App Remote AAR and Gson; this is already the case.
5. **`:core:settings` (Backend).** `YouTubeRepositoryImpl` injects `SecretStore` and `SettingsRepository` (for
   `lowDataMode`), and `SpotifyControllerImpl` injects `SecretStore`. These need their Hilt bindings. My modules no
   longer depend on `:core:settings` directly; they use only the `:core:model` interfaces.
6. **`PROGRESS.md`.** Not edited by me, because it is orchestrator-owned. Please add this module status there.
7. **`:media`.** When building a local video `MediaItem`, attach `LocalMediaItem.subtitleUri` as a subtitle
   configuration. MIME is `application/x-subrip` for .srt and `text/vtt` for .vtt.
