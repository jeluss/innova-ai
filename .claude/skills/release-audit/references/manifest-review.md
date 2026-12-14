# Manifest & permission review (release-audit reference)

Current exported components (baseline 2026-12-13, `grep -rn 'exported="true"' --include=AndroidManifest.xml .`):

| Module | Component | Why exported |
|---|---|---|
| `:app` | `MainActivity` | app launcher |
| `:car` | `InnovaPoiCarAppService` (POI) | Android Auto host binds it |
| `:car` | `InnovaSurfaceCarAppService` (NAVIGATION, disabled by default) | Android Auto host binds it |
| `:media` | `InnovaMediaService` | AA / system media controllers (Media3 + legacy MediaBrowserService actions) |
| `:media` | `androidx.media3.session.MediaButtonReceiver` | media-button resumption (gated by setting) |
| `:media` | `ArtworkProvider` (ContentProvider) | `content://` artwork for the AA host — check it serves only artwork, read-only, no path traversal |
| `:ui:phone` | `YouTubeShareActivity` (SEND text/plain) | "Paylaş → INNOVA Drive" — validate shared text is a YouTube URL |
| `:data:spotify` | `MediaSessionListenerService` (NotificationListenerService) | now playing + controls of external sessions; protected by the bind permission |
| Spotify SDK (merged) | auth redirect activity | `innovadrive://spotify-callback` (manifest placeholders in `:app`) |

Re-generate this table on every audit and diff it against the previous one; any new row needs a reason.

## Per-component questions
1. Does it need `exported="true"`? Could an explicit intent / permission narrow it?
2. Intent filters: do they accept arbitrary data (URLs, text)? Is input validated before use (WebView loads, file access)?
3. Does it run work on behalf of callers without checking caller identity where it matters?

## Permissions
- List: `apkanalyzer manifest permissions <apk>` or merged manifest.
- For each: feature using it · runtime request point · behaviour when denied.
- Location: foreground only unless a shipped feature needs background (parking auto-save? check `ParkingAutoSaver`).
- Notification listener access: only for now-playing/controls of external sessions; explained in onboarding.
- `POST_NOTIFICATIONS` (Android 13+): requested in context (earthquake alerts).

## Network
- `network_security_config.xml`: cleartext allowed for http-only radio/IPTV streams; system CAs only. Any new cleartext
  API host is a finding.
