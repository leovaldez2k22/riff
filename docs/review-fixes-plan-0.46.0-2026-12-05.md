# Plan: the owner's review of 0.46.0, 5 December 2026

How to build [the owner's review list](owner-review-0.46.0-2026-12-05.md) on the local branch `phone-0.46.0`. **This is a plan only. Nothing is built until the owner says to start.** Item numbers are the review list's numbers. 1.7 is dropped (the season stays 1 December to 31 January).

## Rules for every phase

- Shared code goes in `app/src/main`; Plus-only code goes in `app/src/plus`. Text goes in `strings.xml`. Sizes go in `DesignTokens.kt` / `PageTokens.kt`. No file may pass 700 lines.
- Write the test first where the behaviour can be tested: a failing Robolectric or Compose test, then the fix.
- Screenshot each changed screen at 393 × 873 (and 873 × 393 for the full-screen player). Run the focused tests on Riff and Riff+.
- Run `python scripts/quality/static_checks.py` before each commit. Make one commit per item, or per small group of items.
- Run focused checks only between phases. The full suites, the PR lane (`python scripts/quality/verify.py --lane pr`) and the emulator lanes run only after the owner has checked the debug app on the phone (Phase G).
- Use the debug app on the phone only (`com.musicglass.personal.debug`). Never touch the real Riff. Keep the volume guard off when the owner may be awake. Push, tag, sign and release only on the owner's word.
- Do not change the speed dial, and do not bring back rejected designs. Album and playlist pages change only as far as 7.1 asks.
- Log every item in section 9 of this file (what changed, what was checked, what was not).

## Phase A: quick fixes (one sitting)

| # | What | Where | Check |
|---|---|---|---|
| 1.2 | New card text. Proposed: "Your 2026, ready to play". The owner picks or rewrites it before the commit. | `strings.xml:1109` `toybox_card_text`, which also feeds the notification (`EncoreRecap.kt:90`) | Home and Encore card screenshots; the notification text in its unit test |
| 2.3 | Artist names and play counts in secondary grey (the theme's existing secondary text colour, no new colour) | Home shelves: `HomeShelves.kt` subtitle lines | Screenshot; contrast at least 4.5 : 1 on the dark glow |
| 4.4 | Drift 75 % slower: `DRIFT_SPEED` from 0.17 to 0.0425 | `RadioRoom.kt:177` | Unit test on the constant's use; the frame-time check from the overnight Radio speed test |
| 5.1 | A tap on an artist's name opens the artist page | Search results and recent cards (`SearchResults.kt`, `SearchBest.kt`, `SearchRecent.kt`); use the `artistId` the card already carries | Compose test: tap the name, the artist route opens; with no `artistId`, run a search for the name, as other pages do |
| 2.4 | A "Home" title at the top. The greeting and the moods button move down under it. | `HomePage.kt:159-160`; title style as the other pages' titles | Screenshot; 200 % text at 360 × 640 does not overlap; the moods button stays at least 48 dp |

## Phase B: bugs to reproduce first

| # | What | How |
|---|---|---|
| 1.1 | Placeholder numbers in Wrapped | First check whether the owner saw the **sample year** (debug build, switched on). Then sign in on the debug app (the owner's step) or use a recorded history fixture: the story must wait for the year to be built. Today the page is handed its data when it opens; if the data can arrive late, show the loading screen until it does, never the sample. Test: a fake slow provider, so no sample numbers reach the page. |
| 1.3 | Tap to advance fails on some cards | `assets/toybox/hand.js:3`: the pointerdown handler. Suspects: scenes whose objects catch the tap (drag toys), and `e.target.closest("button")`. Rule to build: a short tap (under 250 ms, under 10 px of travel) in the right two thirds goes forward, in the left third goes back, on every scene. Toys still get drags and holds. Test it in the page's own test harness over all 212 scenes. |
| 1.5 | Share before the assets have loaded | Today `share` runs once the page says it has drawn. Wait for `document.fonts.ready`, every `<img>`'s `decode()`, and two animation frames, then take the picture. Add a 3 s cap so Share never hangs. |
| 2.1 | Home background back to the dark glow | Remove the cover-tone colour from Home (`HomePage.kt` and `pageTone` use; the doc line 46 changes too). Keep cover colour only where a setting asks for it, or on pages built on one album's art. Moods keep their own colour if the owner confirms (question 3). |
| 5.3 | Search background back to the default | Same as 2.1, in `SearchPage.kt`. |

## Phase C: the full-screen video player (3.1, 4.2, with 3.4, 4.1, 4.3)

Build it as on [the agreed canvas](https://claude.ai/artifact/HSP5huBBEz9uj4ibN9DbCJ) and the spec under "Designs agreed" in the review list. One shared player for Podcasts and Radio.

1. **The screen.** A new `FullScreenPlayer.kt` (and helpers so each file stays under 700 lines), landscape, edge to edge, system bars hidden. It is opened by the existing Fullscreen buttons (`EpisodePlayer.kt:153`, `RoomControls.kt:88`). Leave by drag down, by the button, or by Back.
2. **Controls layer.** Tap to show; hide after 3 s of playing. Top: back, title and show, the output pill, volume and settings. Middle: −15 / play-pause / +30. Bottom: times, chapter, speed, chapters, lock, leave.
3. **Timeline.** In Riff pink: played #ff4f8b, loaded at 55 %, the rest at 28 %; chapters as gaps. Holding it shows a thicker bar, the film frame (reuse `EpisodeFilm.kt` / `PodcastFilm.kt`), the time and the chapter name, and gives a haptic tick at each chapter.
4. **Gestures.** Double tap on the left or right third adds 15 s / 30 s per tap, shown as a growing total. A single tap waits about 0.25 s. Drag down to leave; pinch to fill or fit. All gestures are off while locked and while TalkBack is on. Lock: a 3 px line, held to unlock.
5. **Settings panel.** Quality (Auto down to 144p, at most 480p on mobile data), speed, captions, sleep timer, and sound only (keeps the place).
6. **Output and volume on the player (3.4, 4.1).** Move them out of the "…" sheet onto the episode player and the radio room, reusing `AudioOutputControls.kt`. The full-screen player uses the same controls.
7. **Radio (4.2, 4.3).** A LIVE mark in deep pink (#d81b60). The timeline runs only as far back as the station keeps, and forward stops at live. When more than 30 s behind the live edge, beyond the 30 s the station plays behind on purpose (decision 53), show "−m:ss behind live" and a Go live button. Tests: behind by 20 s gives no button, 45 s gives the button, a tap returns to the normal offset.

Tests:
- Compose tests for show/hide, the double-tap totals, lock, quality on mobile data, and Go live.
- A device check on the phone in landscape: Watch for one episode and one station, at low volume.

## Phase D: motion

| # | What | How |
|---|---|---|
| 3.2, 4.5 | Draggable Listen / Watch pill in liquid glass | `ListenWatch` in `RoomControls.kt:99`. It pops out on drag (scale 1.08 with the Kyant glass lens), follows the finger with a spring, morphs its corner radius, and snaps back to its shape, size and colour on release. A drag past half the pill switches Listen/Watch. Android 11 gets solid glass, as elsewhere. It must stay usable with TalkBack (a plain toggle). |
| 3.3 | Shared-element move from the mini player to the episode player | The music player already does this (`NowPlaying.kt`, `RiffApp.kt`, `SharedTransition`). Give the episode's art and title the same keys, and let the mini player open the episode screen through the same shared scope. Check that the music player's transition still passes its tests. |
| 1.4 | Hold to pause the story | `hand.js`: holding for more than 200 ms without moving pauses the scene's timers and sound (`loop.js`, `sound.js`); release resumes it. A hold must not count as a tap (1.3). Toys that use holds keep them, so this pause applies only on empty space. |
| 6.3 | Large artist name crossfades into a sticky title | `ArtistPage.kt`, `ArtistBar` (line 148) already takes a `shown` value. Crossfade the large name out as the small title fades in, over a gradient from the page tone to transparent. |

## Phase E: Search and artist page

| # | What | How |
|---|---|---|
| 5.2 | Smaller search field and tags | `SearchDock.kt`; new token sizes in `PageTokens.kt`. Touch targets stay at least 48 dp. |
| 5.4 | A tag scrolls to its row | `SearchPage.kt`: the tags scroll the list to the row's key (`animateScrollToItem`), as the Radio building does. "See all" stays on the row itself. |
| 5.5 | Smaller recent artist cards | `SearchRecent.kt`; new token size. |
| 6.1 | Smooth colour bars | The top songs' colour bars (`ArtistSongs.kt`; confirm the exact drawing site first): draw them with anti-aliased `drawRoundRect` and a vertical gradient instead of the stepped fill. Screenshot at 3× zoom. |
| 6.2 | A video thumbnail plays the video | Artist page videos open the Watch player (the episode / room Watch path), not sound alone. A music video that is also a song keeps Play as a song in its "…" sheet. |
| 6.4 | Face-aware crop | Find faces in the artist picture with ML Kit face detection. It would add size to Riff, so ask first (question 4). The alternative without a library is Android's built-in `android.media.FaceDetector` (in the platform, no size cost). Crop to the box around all faces, plus a margin, and fall back to the top centre. Cache the crop per picture. Test: a group photo fixture keeps every face. |

## Phase F: everywhere

| # | What | How |
|---|---|---|
| 7.1 | Song length and plays on album and playlist pages | `ImmersiveCollection.kt` (`ImmersiveCollectionDetail`): add length and plays to each row, and nothing else on those pages. Lengths come from the track data. Plays are the user's own plays from Riff's history, or YouTube's view count (question 5). Check the file stays under 700 lines. |
| 2.2 | Fonts 10–15 % smaller | Type scale in `DesignTokens.kt` (`RiffText`, `RiffSearch` and others), scaled by 0.88. This touches every page, so it comes last: fresh screenshots of every page, the 200 % text sweep, and the update of every screenshot test's golden image. |
| 1.6 | The top song plays during the story | Plus a new owner check (question 1). Stream a 30–45 s part of the top song through the app's own player while the story is open, with audio focus. Toybox's own sound stays as the fallback when offline or on a failure. Sound-only stream; do not count it as a play in history. Stop it on leave, on pause (1.4) and on Share. |

## Phase G: finish

Order set by the owner, 5 December:

1. Install the debug build on the phone (Riff+ Debug, sample year on, as now). Send the owner a short list of what to look at. **Stop and wait for the owner's check.** Fix what the owner asks, with focused tests, and reinstall.
2. After the owner's check passes: the full unit test suites for both editions, the full PR lane, and the emulator lanes (Riff on API 30, 31 and 36, Riff+ on API 30 and 36).
3. Run the size check: Riff stays within +2 MiB of phase 0 (10.4 MiB) unless the owner says otherwise.
4. Do not push, tag or sign.

## Questions for the owner (before the phase that needs each one)

1. **1.6:** may the story stream the song on mobile data? Should it count as a play?
2. **1.2:** is "Your 2026, ready to play" the text, or another?
3. **2.1:** may moods still colour Home while one is chosen, or should Home always be the dark glow?
4. **6.4:** use the platform face finder (no size cost, less accurate), or ML Kit (better, larger Riff)?
5. **7.1:** "total plays": your own plays in Riff, or YouTube's play count?
6. **2.2:** scale every text style, or only body and titles (leaving the Toybox and Encore display type as it is)?

## Order and size

| Phase | Items | Estimate |
|---|---|---|
| A | 1.2, 2.3, 4.4, 5.1, 2.4 | a few hours |
| B | 1.1, 1.3, 1.5, 2.1, 5.3 | half a day |
| C | 3.1, 4.2, 3.4, 4.1, 4.3 | two days |
| D | 3.2, 4.5, 3.3, 1.4, 6.3 | a day |
| E | 5.2, 5.4, 5.5, 6.1, 6.2, 6.4 | a day |
| F | 7.1, 2.2, 1.6 | a day |
| G | lane, sizes, phone | half a day |

## 9. Log

- **1.2 (Recap card & notification text):** Updated `toybox_card_text` in `app/src/main/res/values/strings.xml` to `"Your %1$d, ready to play"`, wired year formatting in `ToyboxCard.kt` and `EncoreRecap.kt` (`EncoreRecap.toyboxText(year)`). Checked: `EncoreWeeklyTest.toyboxRecapTextMatchesApprovedCopy` on Riff and Riff+ (`testRiffDebugUnitTest`, `testPlusDebugUnitTest`) and `static_checks.py`. Not yet checked: phone visual check (Phase G).
- **4.4 (Radio Listen drift 75% slower):** Reduced `RADIO_DRIFT_SPEED` in `RadioRoom.kt` from `0.17f` to `0.0425f` and extracted `advanceDriftPhase(phase, elapsedNs)`. Checked: `RadioPageTest` (including `listenDriftRunsSeventyFivePercentSlower`) on Riff and Riff+ and `static_checks.py`. Not yet checked: phone visual/frame-time check (Phase G).
- **2.3 (Home shelf subtitle hierarchy):** Added `HOME_SUBTITLE_COLOR = Muted` (`#ADB0BF`, theme secondary grey) in `HomeShelves.kt` and applied it to Home shelf headers, song rows (`SearchSongRow` `subtitleColor`), tile subtitles (`SearchTile` `subtitleColor`), and `ForgottenTile`. Checked: `HomePageTest.homeSubtitleColorUsesThemeSecondaryGreyWithReadableContrast` and `ContrastTest` (verifying >= 4.5:1 on all dark glow palettes) on Riff and Riff+, and `static_checks.py`. Not yet checked: phone screenshot (Phase G).
- **2.4 (Home title above greeting & moods):** Restored the `"Home"` title (`RiffSearch.title`, `home_title`) at the top of `HomeTop` in `HomePage.kt` beside the settings button, and moved the greeting (`home_greeting`) and `MoodButton` (`home_moods`, >= 48 dp) into a wrapping `FlowRow` below it. Checked: `HomePageTest` (including `homeShowsTitleAboveGreetingAndMoodsButton` and `homeHeaderDoesNotOverlapAtLargeTextOnSmallPhone` at 360×640 200% font scale) on Riff and Riff+, and `static_checks.py`. Not yet checked: phone screenshot (Phase G).
- **5.1 (Tap artist name opens artist page in Search):** Added `openSearchArtist`, `splitArtistSegment`, and `ArtistSubtitleLine` in `SearchResults.kt`, wired `onArtist` through `SearchPage.kt`, `SearchBest.kt`, `SearchResults.kt` (`SearchSongRow`, `SearchTile`, `SearchTiles`, `LyricsHitRow`), and `SearchRecent.kt` (`SearchFinds`). Uses `card.artistId` (or `card.browseId` for artist cards) when present, falling back to an `"Artists"` search when absent. Added bottom padding on searchable `SearchSongRow`s so the 48 dp touch target never overlaps adjacent rows at 1.0×–2.0× text scales. Checked: `SearchPageTest.tappingArtistNameOpensArtistPageOrSearchesWithoutId` on Riff and Riff+, `AccessibilitySweepTest.searchResults` (1.0×–2.0× LTR/RTL), and `static_checks.py`. Not yet checked: phone check (Phase G).
- **1.1 (Wrapped loading & real data gate):** Confirmed `SampleYear.kt` (debug build toggle) supplies sample data when enabled and `ToyboxFacts.kt` emits no placeholders; updated `ToyboxActivity.kt` to show a loading view (`R.string.encore_loading`) until real facts resolve (never opening the WebView or showing sample numbers early) and added `factsLoaderForTest` seam. Checked: `ToyboxTest.toyboxWaitsForSlowProviderAndNeverShowsSampleNumbers` on Riff and Riff+, and `static_checks.py`. Not yet checked: signed-in phone check (Phase G).
- **1.3 (Wrapped tap-to-advance on all 212 scenes):** Updated `app/src/main/assets/toybox/hand.js` so any short tap (< 250 ms, < 10 px travel) in the right two-thirds (`p[2] >= 1/3`) advances and in the left third (`p[2] < 1/3`) goes back across every scene (including opening card, toys, letters, balls, harp, cut), while drags (>= 10 px), holds (>= 250 ms), buttons, and bulb lights-out still work. Added Node harness `scripts/quality/test_toybox.mjs`. Checked: `node scripts/quality/test_toybox.mjs` across all 212 scenes, `ToyboxTest` on Riff and Riff+, and `static_checks.py`. Not yet checked: phone touch check (Phase G).
- **1.5 (Wrapped Share waits for loaded assets):** Updated `app/src/main/assets/toybox/ui.js` (`shareReady`, `share`, `shotDone`) to wait for `document.fonts.ready`, every `<img>`'s load + `decode()`, capped at 3 s, followed by two animation frames before signalling `tell("share")`, with re-entrancy guard. Checked: `node scripts/quality/test_toybox.mjs` (asset gating + timeout cap), `ToyboxTest` on Riff and Riff+, and `static_checks.py`. Not yet checked: phone Share check (Phase G).
- **2.1 & 5.3 (Home and Search default dark glow background):** Removed cover-tone background fill from `HomePage.kt` (keeping mood tint only when a mood is chosen, per owner answer #3; updated `HomePage.kt` doc comment) and `SearchPage.kt` (replacing top scroll scrim with a dark fade), letting `ShellBackdrop` (default dark glow or explicit background setting) show through. Checked: `HomePageTest` (`homeUsesDefaultDarkGlowUnlessAMoodIsChosen`) and `SearchPageTest` (`searchUsesDefaultShellBackground`) on Riff and Riff+, and `static_checks.py`. Not yet checked: phone visual check (Phase G).
- **3.1, 4.2, 3.4, 4.1, 4.3 (Shared full-screen landscape video player, on-player output/volume, Radio Go live):** Added `FullScreenPlayerState.kt`, `FullScreenPlayer.kt`, `FullScreenPlayerParts.kt`, `RiffFullPlayer` tokens in `PageTokens.kt`, strings in `strings.xml`, `FullScreenAudioControls` in `AudioOutputControls.kt`, live offset / DVR window / `seekToLive()` in `PlaybackGateway.kt`, video quality + captions selection (capped at 480p on mobile data) in `PlaybackMode.kt`, and pinch fill/fit support in `NativeVideo.kt`. Shared by `EpisodePlayer.kt` and `RadioRoom.kt` (replacing single-tap `FullPicture`). Features Riff pink (`#FF4F8B`) timeline (55% loaded, 28% track, chapter gaps, film-frame scrub preview + haptic chapter ticks), auto-hide after 3 s, left/right double-tap (−15s/+30s) growing totals, drag-down exit, pinch fill/fit, lock with 3 px progress line and hold-to-unlock, Settings panel (quality/speed/captions/sleep/sound-only), deep-pink (`#D81B60`) LIVE badge + conditional `−m:ss behind live` and white Go live button (> 30 s past the 30 s normal offset). Moved `AudioOutputControls` out of `PlayerSheet` onto `EpisodePlayerHost` and `RoomControls`. Checked: `FullScreenPlayerTest`, `PodcastPageTest`, `RadioPageTest` on Riff and Riff+, and `static_checks.py`. Not yet checked: landscape phone check (Phase G).
- **3.2, 4.5 (Draggable Listen / Watch liquid glass pill):** Upgraded `ListenWatch` in `RoomControls.kt` (shared by Radio and Podcasts) with `LiquidDrag` (`LISTEN_WATCH_SCALE = 1.08f`), Kyant `drawBackdrop` + `lens` chromatic aberration pop-out, `listenWatchCornerPercent` corner radius morph, `listenWatchTarget` half-pill drag switch + snap-back on release, solid-glass fallback on Android 11 / Solid Controls, and plain two-tab toggle when TalkBack is active. Checked: `PhaseDMotionTest`, `PodcastPageTest`, `RadioPageTest` on Riff and Riff+, and `static_checks.py`. Not yet checked: phone touch/visual check (Phase G).
- **3.3 (Shared-element mini-to-episode player transition):** Updated `RiffApp.kt` and `EpisodePlayer.kt` to pass full `miniElementBounds` (`"art"`, `"title"`, `"artist"` — the exact keys `PlayerPresentation.kt` uses for the music player's gesture morph) into `EpisodePlayerHost`, added `interpolateSharedRect` and `EpisodeSharedTextOverlay` using `morphTravel`/`morphCopyAlpha`/`morphRestyle`/`morphHandoff`, and added `lyricsSharedBounds` (`LocalLyricsSharedScope`) on `episode_title` and `episode_show`. Plan note: Riff's mini-to-full transition is driven by `miniElementBounds` in `PlayerPresentation.kt` rather than Compose `SharedTransitionScope` alone; `EpisodePlayerHost` now participates in both. Checked: `PhaseDMotionTest`, `PodcastPageTest`, `PlayerFixesTest` on Riff and Riff+, and `static_checks.py`. Not yet checked: phone motion check (Phase G).
- **1.4 (Hold to pause the story in Toybox):** Updated `app/src/main/assets/toybox/hand.js`, `loop.js`, and `sound.js` so holding > 200 ms without moving (< 10 px) on empty space pauses scene timers (`storyPaused`) and WebAudio sound (`pauseSound`), notifies native (`tell("pause", ...)`), resumes on release, and never counts as a tap (1.3); drags (>= 10 px) and hold-using toys (`mins`, `eyes`, `harp`, `cut`, bulb, letters, balls) keep their own behaviour. Checked: `node scripts/quality/test_toybox.mjs` (all 212 scenes + share gate + hold-pause). Not yet checked: phone touch check (Phase G).
- **6.3 (Artist hero name crossfade into sticky title):** Updated `ArtistPage.kt` (`heroNameAlpha`, `stickyTitleAlpha`, `ArtistBar`) so the large hero name crossfades smoothly into the sticky bar title (`artist_bar_title`) with no blank gap, over a vertical gradient from `tone.value` to `Color.Transparent`. Checked: `PhaseDMotionTest`, `ArtistPageTest` on Riff and Riff+, and `static_checks.py`. Not yet checked: phone scroll check (Phase G).
- **5.2 (Smaller search field and tags):** Reduced `RiffSearch.field` to `48.dp` and `RiffSearch.input` to `16.sp` in `PageTokens.kt`, added `RiffSearch.tagVisual` (`34.dp`), `tagPadH` (`12.dp`), and `tagText` (`13.5.sp`), and updated `SearchDock.kt` (`SearchTagChip` + `BasicTextField` `decorationBox`) so the visual field and pills are sleeker while every touch target stays >= 48 dp. Checked: `PhaseESearchArtistTest`, `SearchPageTest`, `AccessibilitySweepTest.searchResults` (1.0×–2.0× LTR/RTL) on Riff and Riff+, and `static_checks.py`. Not yet checked: phone visual check (Phase G).
- **5.4 (Search category tag scrolls to its row):** Added `searchShelfItemIndex` and `pickFilter` in `SearchPage.kt` wired to `SearchDock.kt`. When `"All"` results are shown, tapping a category tag scrolls smoothly (`animateScrollToItem`) to that shelf's heading row without switching away from `"All"` (falling back to filter switch if that shelf is absent), while `"See all"` on each row still opens the full single-category list. Checked: `PhaseESearchArtistTest`, `SearchPageTest` on Riff and Riff+, and `static_checks.py`. Not yet checked: phone scroll check (Phase G).
- **5.5 (Smaller recent artist cards):** Added `RiffSearch.foundArtist` (`180.dp`) in `PageTokens.kt` and `recentFindCardSize` in `SearchRecent.kt` so recent Artist cards render smaller than recent album/song covers. Checked: `PhaseESearchArtistTest`, `SearchPageTest` on Riff and Riff+, and `static_checks.py`. Not yet checked: phone visual check (Phase G).
- **6.1 (Smooth colour bars on Artist top songs):** Replaced the stepped offscreen `TinyCover` + `DstIn` `drawRect` fill in `ArtistSongs.kt` with direct anti-aliased `drawRoundRect` and a 3-stop smooth vertical gradient (`artistSongBarWidth`, `artistSongBarColors`). Checked: `PhaseESearchArtistTest`, `ArtistPageTest` on Riff and Riff+, and `static_checks.py`. Not yet checked: phone 3× zoom check (Phase G).
- **6.2 (Artist video thumbnail opens Watch player, keeps Play as a song):** Updated `ArtistPage.kt` (`watchVideo`, `OnScreen`), `ScreenParts.kt` (`playRealTrack` preserves `PlaybackModes.watch = true` for `video = true`), `CardPeek.kt` (`songOpener` / `playAsSong`), `EpisodePlayer.kt` (`PlayerSheet`), and `strings.xml` (`play_as_a_song`). Tapping an artist video opens the Watch player (`isMusic = false`, `video = true`, `PlaybackModes.watch = true`), while `"Play as a song"` stays available in the options sheet. Checked: `PhaseESearchArtistTest`, `ArtistPageTest` on Riff and Riff+, and `static_checks.py`. Not yet checked: phone playback check (Phase G).
- **6.4 (Face-aware artist crop):** Added shared `FaceCrop.kt` (`NormalizedFaceBox`, `CropFocus`, `FACE_CROP_FALLBACK`, `computeFaceCropFocus`, `visibleCropRect`, `FaceCropCache`, `detectFacesPlatform`, `FaceAwareCatalogArtwork`) wired into `ArtistPage.kt` (hero and similar artist circles) via `EditionFeatures.detectFaces`. Per owner answer #4: Riff (`app/src/riff`) uses Android's built-in `android.media.FaceDetector` (zero APK size cost); Riff+ (`app/src/plus`, `MlKitFaceDetector.kt`) uses `com.google.mlkit:face-detection:16.1.7` (`plusImplementation` only, SHA-256 checksums appended to `gradle/verification-metadata.xml` without removing existing entries). Checked: `PhaseESearchArtistTest.faceCropKeepsEveryFaceInGroupPhotoAndFallsBackToTopCenter` and `ArtistPageTest` on Riff and Riff+, and `static_checks.py`. Not yet checked: phone check + Riff APK size check (Phase G).
- **7.1 (Song length and YouTube public play count on album & playlist pages):** Updated `ImmersiveCollection.kt` (`ImmersiveCollectionDetail`) to display each track's length (`trackLength(card.durationMs)`, `album_length_$index`) and YouTube public play count (`card.facts?.count`, per owner answer #5: under title as `album_plays_$index` on albums and beside artist on `playlist_artist_$index` on playlists), leaving everything else on album/playlist pages untouched. Checked: `PhaseFEverywhereTest` on Riff and Riff+, and `static_checks.py` (0 new raw measures). Not yet checked: phone visual check (Phase G).
- **2.2 (All text styles scaled 0.88×):** Added `RIFF_TYPE_SCALE = .88f` and `TextUnit.scaled()` in `DesignTokens.kt`, applied across every `.sp` token and `TextStyle` in `DesignTokens.kt`, `PageTokens.kt`, and `AmbientTheme.kt` (`GlassTypography`, per owner answer #6: "all text"). Updated `TypeScaleTest.kt` and recorded fresh `ScreenBaselineTest` golden images (all 9 screens). Checked: `PhaseFEverywhereTest`, `TypeScaleTest`, `ScreenBaselineTest` on Riff and Riff+, and `static_checks.py`. Not yet checked: full 200% accessibility sweep & phone visual check (Phase G).
- **1.6 (Wrapped category-specific top-song soundtrack):** Added `ToyboxAudio.kt` (`assignCategorySongs`, `toyboxClipWindow`, `ExoToyboxAudioEngine`, `ToyboxSoundtrackController`), included `"trackIds"` in `ToyboxFacts.kt`, emitted `tell("scene", category)` in `story.js` and `setExternalSound(v)` in `sound.js`, and wired `ToyboxActivity.kt`. Per owner answers #1 & #2: streams a 30–45 s audio-only clip (mobile data OK), gives each Wrapped category a different song from the user's top songs (`"song"` gets #1), never counts as a play in listening history (dedicated ExoPlayer separate from `MusicPlaybackService`/`EncoreTracker`), falls back seamlessly to Toybox's WebAudio synth when offline or on failure, pauses on hold-pause (`1.4`), and stops on Share (`1.5`), mute, and leave. Checked: `PhaseFEverywhereTest`, `ToyboxTest` on Riff and Riff+, `node scripts/quality/test_toybox.mjs`, and `static_checks.py`. Not yet checked: phone playback check (Phase G).
