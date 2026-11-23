# Miscellaneous fixes for 0.40.0

The "other miscellaneous updates" of 0.40.0's order (owner, 14 November): after the Automix overhaul, the cache reduction and Wi-Fi sync with desktop compatibility, and before the one full PR lane and the release. Each fix starts on the owner's word, like every phase.

**Closed, 23 November 2026 (owner: "that's all"):** M1 to M3 are the whole list; no further miscellaneous updates go into 0.40.0.

## M1. Explanatory texts out (owner, 20 November)

**Owner:** the app has "a lot of unnecessary explanatory texts that clutter up the space"; audit them all and remove them.

**Rule:** a screen says what a thing is and what happened; it does not explain how a thing works, why, or what it does not do. Setting rows keep their title and current value, with no description line under them. Confirmations keep one sentence: what will be lost, and "This cannot be undone" where that is true. Errors keep what failed and the one action that helps, without the reason.

**Audit (20 November, at d65c3ba):** every string of 45 characters or more in `app/src/main/res/values/strings.xml` (240 of 1,330), `app/src/plus/res/values/edition.xml` and `app/src/riff/res/values/edition.xml`, plus every shorter string whose name marks it as a description (`_detail`, `_help`, `_hint`, `_note`, `_body`, `_footnote`). No long user-visible text is hard-coded in Kotlin. Not yet checked: which of these strings are still referenced (an unreferenced one is deleted, not edited), and screens that build a description out of several short strings.

### Remove (the line and its space go)

- **Setting descriptions:** `open_links_in_riff_detail`, `speed_remembered_for_episodes`, `keep_encore_totals_detail`, `search_lyrics_hint`, `calm_transitions_detail`, `glass_gallery_detail`, `diagnostics_detail`, `analyse_ahead_detail`, `skip_end_silence_detail`, `skip_all_silence_detail`, `smart_crossfade_detail` (both editions), `blend_plain_detail`, `blend_automix_detail`, `encore_recap_detail`, `encore_goal_detail`, `switch_plus_detail`, `switch_riff_detail`, `scrobble_now_playing_help`, `scrobble_phone_files_help`, `lower_bitrate_audio_and_up_to_360p`, `turns_down_louder_songs_from_youtube_music`, `song_quality_note`, `for_every_account_on_this_phone_riff`, `for_every_account_on_this_phone_turning`, `what_riff_keeps_on_this_phone_nothing`, `settings_saved_tracks_searches_and_listening`, `the_backup_stays_when_riff_is_deleted`, `blur_other_lyric_lines_detail`, `settings_privacy_help`, `moods_detail`, `show_stats_for_nerds_detail`, `downloading_highest_available_audio_artwork`.
- **Riff+ descriptions:** `appearance_visualizer_help`, `appearance_tint_help`, `appearance_launcher_note`, `eq_caption`, `eq_broad_body`, `eq_focused_body`, `eq_tone_help`, `eq_phone_note`, `pitch_help`, `dj_order_help`, `sing_help`, `sing_vocals_off_detail`, `sing_prepare_detail`, `autoeq_help`, `autoeq_preview_help`, `autoeq_preview_help_bundled`, `m4a_copy_note`, `blend_code_help`, `blend_scan_help`, `blend_saved_detail`, `blend_preview`, the eight `mix_*_detail` subtitles.
- **Tips and how-tos:** `tip_links_body`, `tip_car_body`, `touch_and_hold_your_home_screen_choose`, `share_lyrics_hint`, `encore_heat_hint`, `adjust_the_highlight_if_this_recording_is`, `ringtone_kept_note`.
- **Footnotes and page intros:** `encore_footnote`, `encore_artists_footnote`, `encore_estimated`, `never_play_explained`, `phone_playlists_detail`, `import_kinds`, `new_playlists_are_private`, `riff_hides_these_from_home_and_autoplay`, `youtube_music_keeps_its_own_record_of`, `signin_bring_music_body`, `encore_subtitle`, `encore_on_this_day_detail`, `encore_forgotten_detail`.

### Shorten to one sentence

- **Confirmations:** `stop_saving_listening_history_body`, `start_saving_listening_history_body`, `keep_history_until_cleared_body`, `keep_history_for_x_body`, `keep_a_backup_body`, `back_up_now_body`, `restore_from_a_backup_body`, `delete_playlist_body`, `if_you_used_riff_on_this_phone_before_x`, `removes_everything_riff_keeps_on_this_phone` (the longest, about 600 characters), `removes_the_downloaded_songs_artwork_and_lyr`, `removes_the_history_of_audio_stored_on`, `removes_the_listening_history_of_x_from`, `removes_the_recent_searches_of_x_from`, `importing_adds_to_what_is_on_this`, `it_replaces_the_queue_you_have_now`, the three `they_are_added_to_*`, `the_unassigned_copy_is_removed_from_this`, `sign_out_all_body`, `the_backup_files_riff_made_in_x_are_removed`, `update_install_body`, `update_install_access_body`, `ringtone_access_needed`, `phone_playlist_copy_detail`, `m4a_convert_warning`, `clear_sing_storage_prompt`.
- **Messages with a reason attached:** `got_it_disliked_on_youtube_music_too` ("Disliked"), the three `riff_can_suggest_this_again_*` / `riff_and_youtube_music_can_suggest_this_again`, `added_to_saved_on_this_phone`, `app_saved_online_tracks_stay_on_this`, `couldn_t_load_recommendations_your_current_s`, `cast_song_refused`, `sing_loading_song`, `sing_busy`, `dj_nothing`, `the_earlier_queue_is_saved_and_loads`, `saved_before_riff_kept_history_and_queues`, `x_x_full_contributor_credits_are_unavailable`, `update_install_no_space`, `update_install_access_denied`, `blend_camera_denied`.

### For the owner to decide: privacy and data notices

These say what leaves the phone or who can read a file. Removing them is the owner's call; the default here is one short line each.
- `search_suggestions_detail` (what you type goes to YouTube Music as you type)
- `check_for_updates_detail`
- `encore_find_genres_detail` (artist names go to MusicBrainz)
- `scrobbling_detail`
- `the_file_is_not_encrypted_it_contains` and the unencrypted-backup clause of `keep_a_backup_body`
- `diagnostics_report_detail`
- `blend_privacy`
- `blend_camera_why`
- `scrobble_listenbrainz_token_help`, `scrobble_lastfm_finish_help`: steps the connection needs, so these become one line each.

### Keep

- Licence credits: `autoeq_credit`, `background_wikipedia_fallback` (MIT and CC BY-SA attribution).
- Widget descriptions (Android's widget picker).
- `settings_keywords_*`: these are never shown; they feed settings search.
- Errors already of the form "what failed. What to do" (the `could_not_*`, `youtube_music_*`, `voice_recognition_*` and `update_*` failures).
- Short empty states (`never_play_empty`, `encore_history_none`, `no_playlists_yet_make_one`).

**Done when:** every string above is removed, shortened or kept as listed, with unreferenced strings deleted. Both editions build. A screenshot pass covers Settings, Encore, Library, the full player, the equalizer and Sing, so that no empty space is left where a line was. Checks: `assembleRiffDebug` and `assemblePlusDebug`, and the string and screenshot tests that name these texts. Expect each removed string to show up there and in the static checks.

**Status:** done and approved on the phone, 23 November 2026 (`ShellLookDeviceTest` 31/31 shots, 0 misses; owner reviewed and approved `artifacts/device/night-2026-11-22/look/`). Every listed string was removed, shortened or kept; 81 strings no longer referenced were deleted. The privacy and data notices took the default, one short line each. Where a removed line left a control without its text, the control went too or now shows a short title (widget rows are hidden when pinning is not supported; the lyrics search shows no hint). Six tests that quoted the old texts now quote the new ones, and the Q18-102 checks that prompts name "every account on this phone" and say YouTube Music is unchanged were dropped with those words. Both editions build; both unit suites pass (1,893 and 2,039 tests).

## M2. Background choice: Artwork wash and Gradients (owner, 22 November)

**Owner:** the desktop's artwork wash "looks extremely pretty"; the phone app gets the same background choice, with the Gradients the desktop now has.

**Today on the phone:** one background only, the time-of-day glow (`AmbientBackdrop` in `AmbientTheme.kt`, drawn by `ShellScene.kt`). There is no setting for it.

**What the desktop has (branch `desktop/foundation`, 22 November):** Look & feel → Background, three choices:

- **Artwork wash:** the playing song's 6×6 artwork colour mesh stretched over the whole window, darkened just enough that its average sits at or under 0.08 relative luminance (`washScrim`, at least 25 %).
- **Dark glow:** today's phone glow.
- **Gradient:** nine fixed 6×6 meshes, drawn as the wash is, shown as swatches with their names. Nightshade is an artwork wash the owner liked, sampled from their screenshot; Aurora, Ember, Lagoon, Orchid, Sunset, Forest, Wine and Glacier keep its layout in other colours. The colours are in `ShellBackground` (`desktop/src/main/kotlin/com/musicglass/desktop/ui/theme/ShellBackdrop.kt`); copy them as they are, so the two apps match.

**Phone version:**

- Settings → Look & feel: a Background row with Artwork wash, Dark glow (the default, as today) and Gradient. Picking Gradient shows the nine swatches; the last one chosen is kept.
- The wash follows the song and crossfades with the artwork, as the desktop's does. It reads the song's artwork mesh, which the phone already makes for the player.
- The glass that reads the page backdrop (`LocalPageBackdrop`) must bend whichever background is shown, not only the glow.
- Wi-Fi sync copies settings once ("copy settings once", 14 November): the background key (`wash`, `glow`, `nightshade`, …) uses the desktop's names so a copied setting means the same thing on both.

**Done when:** all three choices draw on the phone, text keeps its contrast over every gradient and over a light cover in the wash, and both editions build. Checks: `assembleRiffDebug` and `assemblePlusDebug`, a unit test of the nine meshes and the setting's key, and a screenshot pass of Home, Library, the player and Settings on the wash, the glow and two gradients.

**Status:** done and approved on the phone, 23 November 2026 (`ShellLookDeviceTest` 31/31 shots across glow, artwork wash over *Echoes*, Nightshade and Glacier; owner reviewed and approved).

- `ShellBackground.kt`: the eleven choices with the desktop's keys and meshes, `washScrim` (the desktop's rule), `ShellBackdrop` (it replaces `AmbientBackdrop` in `ShellScene.kt`, inside the page glass's backdrop source) and the Look & feel tile. The wash reads the player's cached cover mesh (`PlayerBackdropImages.wash` is its darkening) and shows the glow while nothing plays, for videos and live streams, and until the mesh is ready.
- The setting lives in `AccessibilitySettings` (`shell_background`, `last_gradient`); Dark glow stays the default.
- Three chips did not fit at 360 dp, so the choice is the app's segmented control; the gradients are swatches under it.
- Checks: `ShellBackgroundTest` 3/3 (keys, meshes, every gradient at or under 0.08 mean luminance with no darkening, a white cover darkened to the limit, the choice kept); `ShellBackgroundPictureTest` draws Look & feel over the glow, Nightshade, Lagoon and the wash with nothing playing (`app/build/reports/backgrounds`); both editions assemble. Not yet seen: the wash over a real cover, and Home, Library and the player on the phone (tonight).


## M3. Bug survey (owner, 22 November)

**Source:** an outside code survey of `app/src/main`, `app/src/plus` and `app/src/riff`, made at `0258ae56` (20 November) and cross-checked against `codex/desktop`. The report is kept as [docs/quality/mobile-bug-survey-2026-11-20.md](quality/mobile-bug-survey-2026-11-20.md); its links point to the surveyor's worktree, so line numbers can be off. It lists 1 critical, 16 high, 27 medium and 18 low items, plus the ones it disproved itself (not listed here).

**Rule for every item:** confirm it in the current code first. Write a test that fails on today's code, then fix it, and keep the test. An item that does not reproduce is marked "not a bug" here with the reason. A fix that changes what the user sees or hears, beyond removing the fault, is asked first. The IDs below are the report's (C critical, H high, M medium, L low).

**Kept apart:**
- Automix engine items (H2, M1, M3, M4, M5, M7, M8): check them against the open phases of the [Automix overhaul plan](automix-audit-and-improvement-plan-2026-11-13.md) first. Fix the fault only, and leave transition design to the overhaul.
- Kyant files (M26's `RiffKyantBottomTabs`/`RiffLiquidSlider`, L18's `KyantTabMotion`): fix them on the Kyant branch as well, if they live there.
- Phone-only checks: H1 (Cast), H9 (wide-window rail), M22 and the doubtful `MediaKeyHold` item need a device to confirm the fix. The code and JVM tests can be done without one.

### Critical
- **C1** Adding a selection with no music items to a playlist crashes: `PlaylistPicker` runs `tracks.first()` on an empty list (`SongSelection.kt`, `PlaylistEditing.kt`).

### High
- **H1** A queue edit while casting truncates the Cast queue: `CastSync` calls `topUp()` before the async `removeMediaItems` lands (`CastSupport.kt`).
- **H2** `echoOut` mutes the incoming song's whole first bar when its first downbeat is earlier than one bar (`SmartTransition.kt`, `BlendLanes.kt`, `Crossfade.kt`).
- **H3** The song-count sleep timer never counts down under Crossfade, Automix or Skip end silence, because those advance by seek. Its "Close" button also cancels it (`MusicPlaybackService.kt`, `SleepTimer.kt`).
- **H4** Encore records every song ended by Crossfade, Automix or Skip end silence as skipped, for the same reason (`encoreEndedBy`, `EncoreRepository.summary`).
- **H5** A PO-token `TimeoutCancellationException` escapes `ProviderStreamResolver.resolve()` as a cancellation (`AndroidTokenRuntime.kt`, `AndroidStreamTokenProvider.kt`, `ProviderStreamResolver.kt`).
- **H6** A failed export of one account deletes that account's last good backup file (`LocalBackup.backUp`).
- **H7** Riff+: `BlendCamera` binds the camera after it is disposed, leaving it open and using a shut-down executor (`BlendScreen.kt`).
- **H8** Riff+: `SingDialog` checks once after 2 s and then stays on "Loading" (`SingDialog.kt`).
- **H9** On a wide window, taps on the `GlassRail` tabs do nothing: `NavItem` has no click handler there (`ShellRail.kt`, `ShellChrome.kt`).
- **H10** `InlineYouTubeVideo` destroys the WebView still on screen when the id changes, and the fading video passes the new song's id (`InlineYouTubeVideo.kt`, `NowPlaying.kt`).
- **H11** Download and Remove from a menu, and Download from the selection bar, run on the menu's own scope. Closing the menu cancels them before the coordinator, undo notice and snackbar run (`DownloadsScreen.kt`, `SongSelection.kt` and the three callers).
- **H12** Lyrics share selection throws when the lyrics are replaced by a shorter document. The anchor is not clamped (`LyricsPanel.kt`, `LyricsShare.kt`).
- **H13** `parseTtml` drops the last word's timing when a span ends in a space (`LyricsModels.kt`).
- **H14** Scrobbling: a replay after the song ends is never scrobbled. A song whose length or scope is not ready on the first tick is skipped. A non-JSON HTTP 200 deletes the queued scrobbles, and the ids cover more rows than were sent (`Scrobble.kt`, `MusicPlaybackService.kt`).
- **H15** Encore's record, listened-time and ended writes run unordered on IO, and `onDestroy` cancels the final "stopped" write (`MusicPlaybackService.kt`, `EncoreStore.kt`).
- **H16** Four flows break:
  - Bar-chart scrubbing is swallowed by the TalkBack overlay (`EncoreCharts.kt`).
  - `SaveTracksPlaylistDialog` stays busy after an account change (`PlaylistEditing.kt`).
  - Search "Load more" stays disabled after the query changes mid-load (`CatalogScreens.kt`).
  - `parseYouTubeLink` keeps trailing punctuation and rejects Riff's own song.link shares (`SharedLinks.kt`).

### Medium
- **M1** Crossfader uses the old next song's `SmartPlan` when the next song changes mid-blend (`Crossfade.kt`).
- **M2** `QueueCoordinator.providerItem()`: unsynchronized `autoEntries` read from the player thread (worst case a wrong `automatic` flag).
- **M3** A cancelled shape C blend: `DeckOutput.abandon()` spins the feeder and writes up to about 2 s of silence (`DeckMix.kt`).
- **M4** `Crossfader.blend()`'s `finally` clears the shared deck, lanes and echo unconditionally.
- **M5** Riff+: switching from Smart to Automix lets in-flight Smart analyses write beat-less envelopes into the Automix cache (`AudioTransitionCoordinator.kt`).
- **M6** `AudioSessionEffects.apply()` leaves `LoudnessEnhancer` on when it switches to the PCM fallback (a possible double boost).
- **M7** Riff+: a race between the 30 s watchdog and close on `OrtSession.RunOptions` (`OrtBeatLogits.kt`).
- **M8** Riff+: `SongStructureReader.read()` holds about 200 MB for a 12-minute 48 kHz song while resampling, and does not catch OOM.
- **M9** Riff+: `SingProcessor.prepare()` leaves a song bypassed after a store generation change, until the next flush (`Sing.kt`).
- **M10** Riff+: `PcmEcho` collapses its delay line to one frame when the cue clears while it still rings (`EchoProcessor.kt`).
- **M11** Riff+: `PitchSteps` does not follow an outside pitch change (`PitchControl.kt`).
- **M12** Riff+: the launcher `<activity-alias>` labels hardcode `@string/app_name`, so preview and debug builds all show "Riff+" (`plus/AndroidManifest.xml`).
- **M13** Riff+: TonePad's vertical padding pushes the bottom row and the puck out of reach (`EqualizerScreen.kt`).
- **M14** `RemoteCipherClient.connect()` counts a caller's cancellation as the solver being unavailable.
- **M15** `OfflineDownloadEngine.plan()` enqueues without a scope, so a smart download can land in another account during a switch.
- **M16** Bounded-range downloads use 1 MB chunks, past the 512 KB cap for `ANDROID_VR` and `TVHTML5_SIMPLY` (HTTP 403).
- **M17** A manual download during a Smart Downloads pass gives up on `tryLock()` and waits for JobScheduler backoff (`OfflineDownloadService.kt`).
- **M18** `RingtoneDialog` leaks the `MediaPlayer` on error, works on the main thread, and `cutAudio` sends Vorbis WebM to an MP4 muxer (`Ringtone.kt`).
- **M19** `UpdateInstaller`: the commit broadcast races saving the session id, and Cancel just after verification can still launch the installer.
- **M20** Gap dots flash back to full after fading out (`LyricGapDots.kt`).
- **M21** `PlayerLyricLine` stays on the old line when scrubbing while paused.
- **M22** `LyricsPanel`'s first auto-scroll runs with a zero viewport height (needs a phone to confirm).
- **M23** Encore:
  - The calendar's `pointerInput(daily)` keeps a stale period and cell.
  - The longest session counts instant skips as up to 3 minutes.
  - `firstHeard` and `summary` use different artist keys (`EncoreCharts.kt`, `EncoreRepository.kt`).
- **M24** Home, voice search and saved collections:
  - Home adds "No recommendations available" to mood feeds that have only album and playlist shelves.
  - Voice search's cancel is not wired, and its status is hidden in lyrics search mode.
  - `LocalCollections.saveProvider` races the scope merge and the legacy import.
- **M25** Widgets keep stale blurred artwork and stale accent filters on reapply (`RiffWidgets.kt`).
- **M26** Right-to-left layouts:
  - Library's glass chips swap their hitboxes (`offset` instead of `absoluteOffset`).
  - Player morphs, thin and liquid sliders, selection checks, double-tap seek and the Kyant tab glow use physical left.
- **M27** Predictive back on wide windows always drops the docked player pane. Configuration changes keep stale `remember` and `pointerInput` keys (`RiffApp.kt`, `CardPeek.kt`, `RiffLiquidToggle.kt`, `PrivacyDataScreen.kt`, `GlassSegmented.kt`, `ShellChrome.kt`).

### Low
- **L1** `RouteWatch` checks `mainPlayer` instead of `session.player`, so its local-playback guard is always true while casting.
- **L2** `QueueCoordinator.restore()` does not restore `collectionTitle`.
- **L3** `QueueCoordinator.carQueue()` does not call `audio.cancelBlend()` before resetting.
- **L4** Riff+: `SingModel` and `OrtBeatLogits` leak `SessionOptions`.
- **L5** Riff+: `SingProcessor` never cancels its loader scope.
- **L6** Riff+: a double tap on "Analyse" in `DjOrderDialog` starts a second job, whose `finally` clears the first one's progress.
- **L7** Riff+: `M4aExport` re-queues end-of-stream on clips under 1 s, and does not frame-align odd channel counts.
- **L8** `ChromaBuilder` and `OnsetBuilder` downsample with `if` instead of `while` (only below 11,025 Hz).
- **L9** `DownloadRepack` does not update the cached byte sizes.
- **L10** Auth and WebView hygiene:
  - `refreshAccount` installs changed cookies before detaching.
  - `signInOutsideLink` checks `scheme == "https"` instead of using `WebBoundaries`.
  - `dispose()` and `getPoToken()` race.
- **L11** Lyric and Encore story cards encode their PNGs on the main thread.
- **L12** Three small faults:
  - `InlineQueue` multi-touch drag overwrites `autoScroll`.
  - `PlayerTitleMarquee` fades the physical right edge in right-to-left layouts.
  - A `\r` in a mood name corrupts the saved moods.
- **L13** The song-count timer's last-song deadline drifts on pause, seek or skip (it heals within 5 s).
- **L14** `SabrSpool.append()` doubles memory when `spillFile()` returns null.
- **L15** The weekly recap skips a week when opened on a Monday in Monday-first locales.
- **L16** `EqualizerSettings.parseManual` passes NaN through (hand-edited backup only).
- **L17** Unlocked reads of `best` and `shownAt` in `LyricsRepository.lyrics()`.
- **L18** The tab lens divides by zero at zero width. `ACTION_BLUETOOTH_SETTINGS` is not guarded on API 31–33.

**Order:** C1, then the report's top six (H1, H3, H4, H6, H9, H11), then the remaining highs, mediums and lows.

**Done when:** every item is fixed with a test, or marked "not a bug" with the reason. Both editions build. The focused tests pass, plus both unit suites once at the end. Phone checks are listed for the next phone night.

**Status:** done and verified on the phone, 23 November 2026 (all 62 items fixed with tests; both full unit suites passing; all five device checks cleared).
- Fixed with tests (Batch 1 — C1 + top six): C1 (`PlaylistPicker` empty guard + disabled non-music selection), H1 (`CastSync` async `removeMediaItems` wait + `remoteListener.onTimelineChanged`), H3 & H4 (Crossfade/Automix/Skip-silence automatic seeks marked for `encoreEndedBy` and `SleepSongs`; `sleepSongsLeft` published so `SleepTimerDialog` shows Cancel timer / Close does not cancel), H6 (`LocalBackup.backUp` preserves last good backup on export failure), H9 (`GlassRail` touch tap handler), H11 (`DownloadSongAction` detached from menu Job + callers pass outer scope; `SongSelectionBar` uses host scope).
- Fixed with tests (Batch 2 — remaining highs): H2 (`echoOut` uses `minOf(bar, entry)` pre-roll so early first downbeats are not muted), H5 (`TimeoutCancellationException` caught as failure in `AndroidTokenRuntime`, `AndroidStreamTokenProvider`, `ProviderStreamResolver`), H7 (`BlendCamera` disposal guard before CameraX bind), H8 (`SingDialog` loops 2 s polling while `Loading`), H10 (`InlineYouTubeVideo` keys `AndroidView` on `web`; `NowPlaying` passes `itemId`), H12 (`lyricShareSelection` clamps anchor + `LyricsPanel` guards shrinking lyrics), H13 (`parseTtml` clamps trailing-space `LyricPart` bounds instead of dropping last words), H14 (Scrobble restarts on `STATE_ENDED`, keeps `fresh` until ready, retries non-JSON HTTP 200, matches sent IDs to `SCROBBLE_BATCH`), H15 (`EncoreWriter` single-thread FIFO queue surviving `serviceScope.cancel()`), H16 (`EncoreBarChart` TalkBack semantics `onClick` so drag scrub works, `SaveTracksPlaylistDialog` clears `busy` on auth change, Search resets `loading` on query/filter/auth change, `parseYouTubeLink` strips trailing punctuation and unwraps `song.link`).
- Fixed with tests (Batch 3 — mediums M1–M13): M1 (`Crossfader.blend` abandons if next item changes mid-blend), M2 (`QueueCoordinator.autoEntries` uses `ConcurrentHashMap.newKeySet`), M3 (`DeckOutput.abandon` stops `deck-feeder` and clears pending silence), M4 (`Crossfader.blend` `finally` guards shared deck/lanes/echo cleanup by sequence), M5 (`AudioTransitionCoordinator` gates in-flight analyses by `analysisEpoch` on mode switch), M6 (`AudioSessionEffects` disables `LoudnessEnhancer` when falling back to PCM boost), M7 (`OrtBeatLogits` synchronizes 30 s watchdog with `RunOptions.close`), M8 (`SongStructureReader` streaming-downsamples to `MODEL_RATE` and catches OOM), M9 (`SingProcessor.prepare` cancels/clears in-flight loads on generation change), M10 (`PcmEcho` retains `lastDelayMs` while ringing after cue clears), M11 (`PitchSteps` keys remembered steps on `state.pitch`), M12 (removed hardcoded `android:label="@string/app_name"` from Riff+ launcher aliases), M13 (`TonePad` applies vertical padding before `aspectRatio(1f)`).
- Fixed with tests (Batch 4 — mediums M14–M27): M14 (`RemoteCipherClient.connect` rethrows non-timeout `CancellationException`), M15 (`OfflineDownloadEngine.plan` passes `scope` to `store.enqueue`), M16 (`OfflineDownloadEngine` respects `streamRangeBytes` 512 KB cap for `ANDROID_VR`/`TVHTML5_SIMPLY`), M17 (manual downloads wait on `gate.lock()` while automatic runs yield to `manualWaiting`), M18 (`Ringtone.cutAudio` uses `MUXER_OUTPUT_WEBM` for non-Opus WebM; preview prepares off-main-thread and releases on error), M19 (`UpdateInstaller` synchronizes `commitLock`, persists metadata before commit, and guards `KEY_SESSION`), M20 (`LyricGapDots` clamps `leaving` to `0f..1f`), M21 (`PlayerLyricLine` observes `playback.positionMs` while paused), M22 (`LyricsPanel` waits for `viewportSize.height > 0` before initial auto-scroll), M23 (`EncoreCalendar` pointerInput keys, `encoreLongestSession` zero-ms skip guard, `firstHeard` lowercase title key), M24 (`HomeFeed` empty check across `orderedShelves`, `CatalogScreens` wires `voice.cancel()` and shows `voice.message` above `lyricsMode`, `LocalCollections.flush` drains pending async saves before merge/add/legacy import), M25 (`RiffWidgets` resets `widget_backdrop_idle` and clears color filters on reapply), M26 (RTL `absoluteOffset` in `GlassCategoryLabels`/`PlayerMorphHost`, RTL fills in `ThinSlider`/`RiffLiquidSlider`, RTL gutter in `SongSelection`, RTL `DoubleTapSeek`, RTL `barLeft`/`searchLeft` glow in `RiffKyantBottomTabs` — mirror on Kyant branch if those files live there), M27 (`RiffApp` skips `playerBackPreview` when `paned`, `PrivacyDataScreen` keys `keepTotals`/`suggestOn` on `refresh`, updated `pointerInput`/`remember`/`LaunchedEffect` keys in `GlassSegmented`, `RiffLiquidToggle`, `CardPeek`, `ShellChrome`, `RiffKyantBottomTabs`).
- Fixed with tests (Batch 5 — lows L1–L18): L1 (`RouteWatch` resolves `{ session?.player ?: mainPlayer }` dynamically so Cast is not treated as local), L2 (`QueueCoordinator.restore` restores `collectionTitle`), L3 (`QueueCoordinator.carQueue` calls `audio.cancelBlend()`), L4 (`SingModel` closes `OrtSession.SessionOptions` with `.use`; `OrtBeatLogits` fixed in Batch 3), L5 (`SingProcessor` cancels loading jobs on `onReset()` and exposes `release()` called from `PlusAudioEffects`), L6 (`DjOrderDialog.analyse` ignores duplicate tap while active and guards `finally` by job identity), L7 (`M4aExport.convertToAac` aligns writes to `2 * channels` frame bytes and `m4aVerified` guards duplicate EOS with `eosQueued`), L8 (`ChromaBuilder` and `OnsetBuilder` downsample with `while`), L9 (`DownloadRepack` updates SQLite `bytes`/`total` after `replaceAudio`), L10 (`ProviderSessionManager.refreshAccount` withholds changed cookies from `innerTube.replaceSession`, `signInOutsideLink` validates via `httpsAddress`, `AndroidStreamTokenProvider` uses `@Volatile closed` and mutex-guarded `dispose()`), L11 (Lyric and Encore story card PNG encoding moved onto `Dispatchers.IO`), L12 (`InlineQueue` cancels prior `autoScroll`, `PlayerTitleMarquee` mirrors fade in RTL, `Moods` strips `\r`), L13 (`MusicPlaybackService.rearmSleepSong` closes deadline while paused and rearms on play/pause/seek discontinuity), L14 (`SabrSpool.append` grows `memory` only when `needed > memory.size`), L15 (`encoreRecapDay` shifts only on Sunday in Sunday-first locales and `EncoreRecap.schedule` checks `weekKey` against upcoming Sunday), L16 (`EqualizerSettings.parseManual` filters non-finite floats), L17 (`LyricsRepository.lyrics` stores `(best, shownAt)` in an `AtomicReference`), L18 (`TabLensMotion` and `KyantTabMotion` clamp slot/spacing to `>= 1f` to avoid zero-width NaN — mirror `KyantTabMotion` on Kyant branch if it lives there; `AudioOutputControls` wraps `ACTION_BLUETOOTH_SETTINGS` in `runCatching`).
- **Phone checks (all cleared 23 November 2026):** H1 (Cast queue edit — owner verified on Riff+ debug), H9 (wide-window `GlassRail` tab taps — owner verified), M22 (`LyricsPanel` initial auto-scroll — owner verified), M12 (side-by-side labels verified via `aapt2`: `Riff Debug`, `Riff+ Debug`, `Riff+ Preview`), and doubtful `MediaKeyHold` (cold `MEDIA_BUTTON` broadcast left zero stranded notifications).

## Desktop (23 November 2026)

Riff for Windows takes M1's rule as desktop `PLAN.md` Task 13.7, and checks each M3 item against its own code as Task 13.8. M2 came from the desktop, so it needs nothing there; the background keys already match for Wi-Fi sync's Copy settings.
