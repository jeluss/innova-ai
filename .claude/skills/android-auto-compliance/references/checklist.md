# Android Auto compliance checklist — INNOVA Drive

Verify each item against the current official guideline text before relying on it (guidelines evolve). Mark
pass / fail / n.a. with evidence (file:line, command output, screenshot environment).

## A. Manifest & declaration
- [ ] `automotive_app_desc.xml` declares only the uses we implement (media / template).
- [ ] Car App services: exported, `androidx.car.app.CarAppService` intent filter, correct category per service.
- [ ] `androidx.car.app.minCarApiLevel` meta-data present; features above it gated by `carAppApiLevel`.
- [ ] Tier 3 service `android:enabled="false"`; toggle code enables exactly one of POI / NAVIGATION.
- [ ] Media service exported with `MediaLibraryService` + legacy `MediaBrowserService` actions as Media3 requires.
- [ ] Permissions: each one maps to a shipped feature; `ACCESS_SURFACE`/`NAVIGATION_TEMPLATES` only for Tier 3.

## B. Driver distraction & safety
- [ ] No video, animation-heavy content, web content or keyboard on the car screen unless `SafetyController` = PARKED.
- [ ] MOVING hides & pauses immediately; no manual park override; speed-unavailable ⇒ never PARKED.
- [ ] Template text short; no long scrolling text; no ads; no games.
- [ ] Phone UI does not encourage interaction while the car is MOVING and projected.

## C. Templates (Tier 2)
- [ ] Item counts within `ConstraintManager` limits; paging instead of silent truncation.
- [ ] Refresh via `invalidate()`; no push loops that exhaust the template quota.
- [ ] Every screen has a back/exit path; loading state shown with `setLoading(true)` where supported.
- [ ] Navigation handed to the default nav app with `ACTION_NAVIGATE` (`geo:` URI).
- [ ] Works in light and dark car themes; icons tinted/legible.

## D. Media (Tier 1)
- [ ] Browse tree depth/children reasonable for the host; root tabs ≤ host tab limit with "Diğer" overflow.
- [ ] Playable items have title (+ subtitle/artwork where available); no fabricated metadata.
- [ ] Errors reported through the session with short Turkish messages; retry possible.
- [ ] Audio focus via Media3; ducking for navigation prompts; calls pause playback.
- [ ] Voice search (`onSearch` / play-from-search) returns real results or a clear error.
- [ ] Spotify not proxied; no video items in the media tree.

## E. Distribution reality
- [ ] Sideloaded builds: media tier only (documented); Tier 2/3 need Play internal track or a Play-recorded install.
- [ ] Play submission content matches declared categories (Tier 3 risk noted to the user).

## F. Evidence labels
Robolectric/unit · DHU · emulator · phone only · real car (which car, which AA version). Never upgrade a label.
