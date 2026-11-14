# Riff Desktop Capability Matrix

Updated 14 November 2026 for R2.21 output resume/mute; based on the 11 November R1.6 rewrite of the 2 November Phase 1 version. Source: section 1 of the [recovery audit](recovery-audit-2026-11-11.md), checked against `desktop/foundation` after `main` (0.30.0) was merged in. "Wired" means a screen invokes a real host operation and its result is presented, stored locally or sent to the audio worker.

Path shorthand: `$D` = `desktop/src/main/kotlin/com/musicglass/desktop`, `$DD` = `desktop-data/src/main/kotlin/com/musicglass/data`.

## Wired end to end

| Area | Where | Acceptance still held |
|---|---|---|
| Account writes (R2.7/D8) | Scoped optimistic likes, account playlist picker and added/already counts, explicit confirmed/resumable private creation or existing-target copy; schema 14 copy journals. [Status](account-writes-status.md) | Owner-specific real like/unlike and playlist writes; screen/DPI/keyboard. All automated provider writes use fakes. |
| Signed-in worker sources (R2.6) | Protocol 2.17 private-pipe credential delivery, originating account scopes, owner-specific worker clients/cache identities, ordered wipe, restart replay and one refresh before Expired. Fake pipes/host tests and decode-only codec checks; [status](signed-in-streams-status.md) | Real upload/Premium-only compatibility, full attestation backend audit and listening/native endpoint checks remain owner-held. The pinned extractor defaults to UnavailableTokenProvider; QuackJS is its cipher engine, not Android’s WebView minter. |
| Shell: sidebar, stage, inspector, dock, mini player | `$D/DesktopWorkspace.kt`, `$D/WorkspaceLayout.kt`, `$D/MiniPlayer.kt` | Snap, multi-monitor, DPI |
| Playback: separate worker process, two decks, WASAPI, FFmpeg decode, crossfade | `$D/DesktopDualDeckMixer.kt`, `$D/AudioIpcTransport.kt`, `native/riff-audio/riff_audio.cpp` | Eight-hour soak, listening (2.16) |
| Queue: occurrence IDs, live patching, reorder, undo, shuffle and restore | `$D/host/QueuePlanner.kt`, `$D/host/QueueCommands.kt`, `$D/InspectorPane.kt` | Queue-edit soak |
| Session restore after a kill | `Session.sq`, `$D/DesktopSessionRepository.kt` | None |
| Local library: scan, FTS search, paged table, album and artist grids | `$DD/SqliteLibraryRepository.kt`, `LibraryTable.kt`, `LibraryCollections.kt` | 100k-row timing run alone |
| Song selection: tap-ordered occurrences, ranges, batch next/append/download/local playlist/Never play; Library, album, playlist, search and retained history | `$D/ui/kit/RiffSelection.kt`, queue/library commands; [selection status](selection-status.md) | Actual keyboard, checkbox and popup inspection; account additions are implemented under R2.7/D8; real writes held |
| Never play: owner-scoped song/channel IDs, skip-now, bounded next/direct-once, radio filter, menus/selection, Settings Undo and backup records | `$DD/NeverPlayRepository.kt`, `$D/host/NeverPlayCommands.kt`, queue projection; [status](never-play-status.md) | Native blocked-next-during-blend and actual screen checks; YouTube feedback/dislike/Undo remains the named 9.5 follow-up |
| About this song: on-demand recording/work/artist facts, preferred/English Wikipedia, attribution and bounded public cache | `$D/catalog/SongBackground.kt`, `SongBackgroundPanel.kt`, inspector/menu shell command; [status](song-background-status.md) | Actual screen/DPI and default-browser source-link check |
| Playlist import: CSV/Spotify JSON/M3U, sequential matching/choices/retry, owner-scoped occurrence playlists, durable preview/idempotent save and phone backup round trip | `$D/ui/screens/ImportStage.kt`, `$D/catalog/PlaylistImport.kt`, `$DD/PlaylistImports.kt`; [status](playlist-import-status.md) | Real picker/drop, paths and DPI; confirmed account copy implemented in R2.7; real writes held |
| Scrobbling: ListenBrainz and build-gated Last.fm, presented-clock thresholds, device DPAPI connections, private opt-ins and durable per-service retry outboxes | `$D/host/DesktopScrobbling.kt`, `ScrobbleCounter.kt`, `ScrobbleOutbox.kt`, `$DD/ScrobbleRepository.kt`; [status](scrobbling-status.md) | Owner real connection/play, screen/DPI and optional Last.fm build configuration; future explicit owner-data erasure caller; sign-out keeps history |
| AutoEq: 8,827 bundled headphone fits, local ParametricEQ/GraphicEQ import, source/error preview and persisted Revert on Manual | `$D/AutoEqLibrary.kt`, `AutoEq.kt`, `HeadphoneProfileCard.kt`; [status](autoeq-status.md) | Hear a profile; real file picker, keyboard and DPI; endpoint acceptance held |
| Account library: paged playlists, Liked songs (VLLM), albums/artists, saved-first scope/revision cache and owned collection actions | `$D/catalog/ProviderLibrary.kt`, `ProviderLibraryController.kt`, `$DD/ProviderLibraryCache.kt`; [status](account-library-status.md) | Phone comparison, real account/collection/DPI/keyboard checks; real account-only playback is held for the owner (R2.6) |
| Local playlists: create, rename, sort, reorder, delete, undo | `$D/host/LibraryCommands.kt`, `$DD/Repositories.kt` | None |
| Search with suggestions and history, signed out | `SearchStage.kt`, `$D/DesktopSearchSuggestions.kt` | None for the provider: live on 0.11.2, 11 November (R1.7) |
| Radio, with continuation | `$D/catalog/RadioCatalog.kt`, `$D/host/RadioContinuation.kt` | None for the provider: live on 0.11.2, 11 November (R1.7) |
| Downloads: pause, resume, remove with undo, folder choice | `$D/DesktopDownloads.kt`, `DownloadsStage.kt` | Native playback of a download |
| Lyrics: eight sources, word sweep, timing offset, romanisation, bounded translations, per-song source choice, share cards | `$D/lyrics/LyricsSourceLadder.kt`, `$D/ui/lyrics/LyricsPanel.kt`, `LyricsShare.kt` | Heard timing, real clipboard paste, translated-song/source-picker screen check; [R2.14 status](lyrics-translations-status.md) |
| Search by lyrics: local complete downloads, original excerpts and highlights | `$D/catalog/LyricsSearch.kt`, `DesktopLyricsSearch.kt`, `SearchStage.kt` | Real saved-download/narrow-wide/keyboard/DPI and owner-change screen check; [R2.16 status](lyrics-search-status.md); R2.31 retention remains separate |
| Most-replayed jump: automatic public heatmap, player pill/mark and Ctrl+Alt+R | `$D/catalog/ReplayPeak.kt`, `ReplayPeakController.kt`, dock/full player | Actual service/screen/heard-jump and physical offline checks held; [R2.15 status](sharing-replay-status.md) |
| Encore statistics and stories | `$DD/encore/EncoreRepository.kt`, `$D/DesktopEncore.kt`, `DesktopEncoreStories.kt` | Visual check |
| Mixes from Encore | Eight local mix kinds from read-only Encore history, 8–50 eligible songs, Never play and owner-fenced daily/day-part cache; Home shelf plays the actual ranked list | [Automated evidence and owner screen hold](encore-mixes-status.md) |
| Tagged M4A export | Downloaded public songs: AAC packet copy; warned Opus/Vorbis → AAC-LC 256 kbps, optional cached lyrics, bounded cover, cancellable staged Save/explicit replace | [Tests and held external-player/Save check](m4a-export-status.md) |
| Pause on Windows output mute / same-output reconnect | Both-off Sound switches; worker COM observer, protocol 2.18, cancelable tickets and Android-compatible backup booleans | [Headless implementation only; R1.13 headset/mixer/communications/screen checks held](output-resume-status.md) |
| DJ queue order | Steady/Build up/Wind down, scoped occurrence preview, local-only analysis with playback yielding, stale-safe Apply and pinned survivor Undo | [Real screen/keyboard/DPI, recordings and listening held](dj-order-status.md) |
| Blend by QR | Local ordered-ID code, bounded pasted/dropped image decode, symmetric raw merge, six-wide names and owner-scoped local playlist | [Phone interoperability and real clipboard/drop/DPI check held](blend-qr-status.md) |
| Session-only song pitch | −6..+6 semitones independently of speed, paired across decks; exact neutral bypass; episodes/live remain unshifted | [Headless tests; real shifted-blend/screen listening held](pitch-status.md) |
| Equalizer, boost, normalisation, speed, sleep timer, skip end silence | `$D/CanonicalEqualizerPanel.kt`, `$D/host/PlaybackController.kt`, `$D/audio/SilenceWatch.kt` | Listening |

| Output device choice | `$D/AudioEndpoints.kt`, `SettingsStage.kt` | Owner post-reconnect Bluetooth playback/seek check passed (warning absent, playback working fine), plus two fresh muted tests / 12 seeks; broader physical-switch/mixer/communications acceptance remains open; [earlier intermittent failure and current evidence](bluetooth-speaker-seek-status.md) |
| Windows media overlay (SMTC), tray, single instance, power request | `$D/os/WindowsMediaSession.kt`, `$D/WindowsTray.kt`, `$D/os/SingleInstance.kt`, `native/riff-windows/riff_windows.cpp` | All physical checks (4.1 to 4.12) |
| Visualizer | Opt-in Now Playing bars from accepted post-mix audio; passive ring, off-thread FFT, capped frames, hidden/minimized teardown and reduced-motion still; [status](visualizer-status.md) | Owner real screen/keyboard/DPI and playback/listening acceptance remain held |
| Settings persistence, 33 fields | `$D/host/SettingsStore.kt` | None |
| Keyboard: 26 shortcuts in one registry, F1 help | `$D/app/ShortcutRegistry.kt` | None |
| Diagnostics with redacted export, What's New | `DiagnosticsStage.kt`, `$D/ui/WhatsNew.kt` | Save dialog |

## Partial or not connected

| Area | What exists | What is missing |
|---|---|---|
| Automix / transitions | Shared-clock mixer, model/planner, source hints, fresh six-second default; existing saved choices preserved | R2.30: eligibility/source facts, sparse Smart analysis/download priming; recorded timing/JFR/loopback/listening still held. See [source audit](audio-lyrics-source-audit-2026-11-12.md) |
| Lyrics repository parity | Automatic eight-source ladder, local sidecars, scoped SQLite preferences, ranking/retry/version protection; bounded translations and transient manual-source previews; Better Lyrics 401 cache miss fixed | R2.31 downloaded lyrics/cache expiry/upgrade/schema integration. R2.14 closes source choice/translations, with raw-cache compatibility tests; this does not close R2.31 |
| Sound control parity | Boost, normalization, EQ and both end-silence paths; owner retains classical protection | R2.29 all-silence control/engine, R2.21 reconnect/mute; listening remains held |
| Android backup import | Settings → Data transfer, bounded schema-1 preview, staged SQLite import and retained backup; supported device data merged, isolated accounts, duplicate-safe history/collections | Real phone-backup check and owned file picker pending. Hidden items and phone playlists not imported yet; Never play is supported by R2.13; export is implemented with portable-subset limits. See [import status](backup-import-status.md) |
| Desktop backup export | Settings → Data transfer → Export backup; atomic schema-1 file, counts/skips, isolated known owners and shared settings | Portable subset: no Windows paths/audio, measured heard time, general desktop playlists or unlinked native accounts. Optional Android-debug restore and real Save dialog pending. See [export status](backup-export-status.md) |
| Sign-in/session | DPAPI sealed Music-cookie store, isolated account-menu probe, Restoring/SignedIn/Expired state, stable Music scope, stale-result fences and sign-out cleanup; old OAuth retained disabled (owner 13 November); [session status](session-store-status.md) | Account/sidebar, owned WebView2 acquisition, progress/cancel and confirmed cleanup implemented in R2.3; [screen status](account-screen-status.md). Real window/account compatibility remains pending; tests use fake credentials |
| Home | Anonymous or verified-account Music shelves, scope-isolated memory/raw caches, moods/speed dial and expiry recovery; [status](signed-in-feeds-status.md) | Historical anonymous run was region-refused (8 November); successful current Home/account journey and phone comparison remain owner checks |
| Podcasts | Anonymous or verified-account Music recommendations, scope-isolated caches, 401 reconnect recovery; `PodcastsStage.kt`; [status](signed-in-feeds-status.md) | Real account/phone comparison held; fake tests do not prove provider acceptance |
| Updates | Verifier, parser, freshness store, eligibility policy, `$D/DesktopUpdateClient.kt`, all tested | Never constructed by the app. No transport, install helper or rollback; the build prints `UPDATES_DISABLED` (R3.12) |
| Song menu | `$D/ui/SongActions.kt`; normal/song.link clipboard sharing for public IDs (R2.15 Part 1) | Real clipboard acceptance; no account like. "Add to queue" plays next, as on Android |
| Likes | `ToggleSavedTrack` saves locally | Not the account's liked songs |
| Provider | InnerTubeX 0.11.2 with QuackJS JVM 0.1.2 and Ktor 3.6.0, checked by `:desktop:verifyProviderJvm`. Live on 11 November (R1.7): search, radio, continuation, resolve, whole-stream capture and a full decode pass | Live seek measured by `:desktop:remoteSeekTimingAcceptance` (R1.11), with no audio output. The first capture was cut by the server at 1.72 of 3.43 MB on a non-SABR profile; the retry chose SABR and completed. Download-to-playback needs the listening hold lifted |
| Seeking in a stream | Indexed seek on range-request streams since 11 November (R1.11): cold seek to 3:00 takes 0.7 to 1.2 s, down from 4.4 to 4.9 s, and matches the linear decode sample for sample | SABR streams fall back to decoding from the start and say so in `primarySeekPath`; they need SABR's own start-position request |
| Identity and installer | Runs as "Riff Desktop Preview"; packaged image with bundled JRE and worker launcher | Install identity, signing, installer and clean-VM acceptance (Phase 11) |
| Parity | 290-file register, including 0.30.0's files since R1.5 | 79 unfinished source/feature rows |

## Not on desktop yet

- **Account:** real-account acceptance and later Not interested/history-sync/token-backend/source audits. Sign-in/store/account UI and personalised feeds are implemented with real-account acceptance held.
- **Data transfer:** import and portable-subset export are implemented (9.7/R2.8 and 9.8/R2.9); real-phone/Save dialog acceptance and deferred record types remain explicit above.
- **0.30.0 features** (Phase 12, before the first release under D12): accent colours, Sing.
- **Excluded by the owner (D9):** Cast, voice search, video. **Dropped on Android and struck here:** Listen Together, new-release alerts. **Not applicable:** ringtone, launcher icons, haptics, Android Auto, edition switch (D13).

Evidence has separate scopes: component tests, native, HTTPS and loopback tests, packaged journeys, and the repository lanes. A pass in one scope never stands in for another. The dependency inventory is the [SBOM](sbom.md). Held acceptance is listed in [unfinished acceptance](unfinished-acceptance.md).

R2.4: Home uses the verified account’s Music session, scoped response caches and anonymous recovery after confirmed refusal. Cached pages are identified without claiming offline status. Owner Home/phone comparison remains held; read-only Library is implemented in Step 18 with real phone comparison held.
