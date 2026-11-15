# Riff desktop: recovery audit and completion plan

11 November 2026. Audit of `desktop/foundation` (HEAD `c563917`, worktree `.claude/worktrees/desktop`) against Android `main` (0.30.0, `caef2e9`). No application code was changed.

Path shorthand, as in `PLAN.md`:

- `$D` = `desktop/src/main/kotlin/com/musicglass/desktop`
- `$T` = `desktop/src/test/kotlin/com/musicglass/desktop`
- `$DD` = `desktop-data/src/main/kotlin/com/musicglass/data`

How this was checked: every screen, host command and service file was read or grepped for its call sites; the 9 November offscreen gallery images were inspected; the status ledgers were cross-checked against the code. No window was opened and no audio was played (the screen and listening holds in `AGENTS.md` still apply).

Build check: the desktop unit lane (`:desktop:test :desktop-data:test`, offline) finished `BUILD SUCCESSFUL` with all 19 tasks up to date. Gradle only reports that when the inputs match the last successful run, so the source is unchanged since the 9 November pass (119 suites, 643 tests). The tests were not re-executed today.

## Headline

The port did not stall on missing code. It stalled on three things:

1. **Acceptance is held, so boxes stay unticked.** 54 of 146 `PLAN.md` tasks are ticked. Another 43 (Phase 4's eight open tasks, 5.13, and all of Phases 6, 7 and 8) have source and automated tests but wait for a visible-window, hardware or listening check that only the owner can release.
2. **The branch has drifted.** It is 62 commits ahead of `origin/desktop/foundation` (nothing since 6 November is pushed), 20 commits behind `main`, and `PLAN.md` carries 198 uncommitted lines (Phase 12) plus five untracked handoff files.
3. **The account is the real feature blocker.** Phases 9 to 12 (49 tasks) have not started. Signed-out YouTube Music refuses Home and Podcasts in this network's country, so two primary screens are empty until sign-in exists.

Meanwhile Android shipped 0.30.0: 50 new source files, and two features that desktop's Phase 12 still plans (Listen Together, new-release alerts) were dropped there.

## 1. True implementation status

"Wired" below means the UI dispatches a `DesktopCommand`, a host handler in `$D/host/` acts on it, and the result is stored in SQLite or sent to the audio worker. I found no `TODO`, stub or fixture data in `desktop/src/main`.

### Complete in source, wired end to end (acceptance held where noted)

| Feature | Evidence in code | Still held |
|---|---|---|
| Shell: sidebar, stage, inspector, dock, mini player | `$D/DesktopWorkspace.kt`, `$D/WorkspaceLayout.kt`, `$D/MiniPlayer.kt` | Snap, multi-monitor, DPI |
| Playback engine: separate worker process, two decks, WASAPI, FFmpeg decode, crossfade | `$D/DesktopDualDeckMixer.kt`, `$D/AudioIpcTransport.kt`, `native/riff-audio/riff_audio.cpp` | Eight-hour soak, listening (2.16) |
| Queue: occurrence IDs, live patching, reorder, undo, shuffle and restore | `$D/host/QueuePlanner.kt`, `$D/host/QueueCommands.kt`, `$D/InspectorPane.kt` | Queue-edit soak |
| Session restore after a kill | `desktop/src/main/sqldelight/.../Session.sq`, `$D/DesktopSessionRepository.kt` | None |
| Local library: scan, FTS search, paged table, album and artist grids | `$DD/SqliteLibraryRepository.kt`, `$D/ui/screens/LibraryTable.kt`, `LibraryCollections.kt` | 100k-row timing run alone |
| Local playlists: create, rename, sort, reorder, delete, undo | `$D/host/LibraryCommands.kt`, `$DD/Repositories.kt` | None |
| Search with suggestions and history, signed out | `$D/ui/screens/SearchStage.kt`, `$D/DesktopSearchSuggestions.kt` | Live re-run on provider 0.11.2 |
| Radio, with continuation | `$D/catalog/RadioCatalog.kt`, `$D/host/RadioContinuation.kt` | Same |
| Downloads: pause, resume, remove with undo, folder choice | `$D/DesktopDownloads.kt`, `$D/ui/screens/DownloadsStage.kt` | Native playback of a download |
| Lyrics: eight sources, word sweep, timing offset, romanisation, share cards | `$D/lyrics/LyricsSourceLadder.kt`, `$D/ui/lyrics/LyricsPanel.kt`, `LyricsShare.kt` | Heard timing, real clipboard paste |
| Encore statistics and stories | `$DD/encore/EncoreRepository.kt`, `$D/DesktopEncore.kt`, `DesktopEncoreStories.kt` | Visual check |
| Equalizer, boost, normalisation, speed, sleep timer, skip end silence | `$D/CanonicalEqualizerPanel.kt`, `$D/host/PlaybackController.kt`, `$D/audio/SilenceWatch.kt` | Listening |
| Automix: beat model, smart transitions | `$D/automix/` | Recorded-corpus timing, loopback (7.6, 7.7) |
| Output device choice | `$D/AudioEndpoints.kt`, `OutputDeviceControls` in `SettingsStage.kt` | Physical switch |
| Windows media overlay (SMTC), tray, single instance, power request | `$D/os/WindowsMediaSession.kt`, `$D/WindowsTray.kt`, `$D/os/SingleInstance.kt`, `native/riff-windows/riff_windows.cpp` | All physical checks (4.1 to 4.12) |
| Settings persistence, 18 fields | `$D/host/SettingsStore.kt` | None |
| Keyboard: 26 shortcuts in one registry, F1 help | `$D/app/ShortcutRegistry.kt` | None |
| Diagnostics with redacted export, What's New | `$D/ui/screens/DiagnosticsStage.kt`, `$D/ui/WhatsNew.kt` | Save dialog |

### Partial or disconnected

| Feature | What exists | What is missing or fake |
|---|---|---|
| **Sign-in** | `$D/DesktopAuthenticationCoordinator.kt` (Google OAuth with PKCE, DPAPI vault), `SignIn` and `SignOut` handled in `$D/host/ProviderCommands.kt` | **No screen dispatches `SignIn`.** It needs a hand-placed `desktop-oauth.json`. It grants YouTube Data API read-only, not a YouTube Music session; the success message itself says private-account integration is unavailable. `readOnlyLibrary()` has no caller |
| **Home** | `$D/ui/screens/HomeStage.kt`, cache, moods, speed dial | Signed-out Home is refused for this country (live receipt, 8 November). Without sign-in it shows only local tracks |
| **Podcasts** | `$D/ui/screens/PodcastsStage.kt` | Same country refusal; falls back to video search. Subscriptions need the account |
| **Updates** | Verifier, parser, freshness store, eligibility policy and `$D/DesktopUpdateClient.kt`, all tested | **Never constructed by the app.** No transport, install helper or rollback. The build identity prints `UPDATES_DISABLED` |
| **Song menu** | `$D/ui/SongActions.kt` | No share, no like on the account. (Corrected under R1.10: "Add to queue" already plays next, as on Android) |
| **Likes** | `ToggleSavedTrack` saves locally | Not the account's liked songs |
| **Provider** | InnerTubeX 0.11.2 compiles and passes unit tests | Every live journey on record ran on 0.7.2. Nothing proves streams resolve today |
| **Seeking in a stream** | Works | Cold seek is unmeasured and has no indexed path (Task 2.15, the only unimplemented task in Phases 1 to 3). Corrected under R1.11: indexed seek added, see the capability matrix |
| **Identity** | Runs as "Riff Desktop Preview" | No install identity, signing or installer acceptance (Phase 11) |
| **Parity audit** | 240-file register | 75 rows still `to do` (29 account, 19 shared-core, 16 audio, 8 release, 2 Phase 12, 1 lyrics). It predates 0.30.0's 50 new files |

### Missing on desktop, present on Android

- **Account:** YouTube Music sign-in, account library and playlists, likes, history sync, signed-in streams (Phase 9).
- **Data transfer:** Android backup import, export (9.7, 9.8).
- **All of 0.30.0:** lyric translations and source choice, lyric search, scrobbling, playlist import, song.link sharing, most-replayed jump, pause on mute, visualizer, AutoEq headphone profiles, pitch (Key), Mixes from Encore, About this song, accent colours, DJ order, M4A export, Sing, Blend by QR.
- **Excluded by the owner (D9):** Cast, voice search, video. **Not applicable:** ringtone, launcher icons, haptics, Android Auto.

## 2. Core architecture and plumbing gaps

The foundations are sound and are not what blocks the remaining screens.

- **Persistence:** SQLDelight over SQLite (WAL), seven migrations, scoped by account, FTS5. Solid.
- **State:** one actor-owned `HostSnapshot`, six command families, a separate `PlaybackClock` so position never recomposes the shell (tested by `$T/ShellRecompositionTest.kt`). Solid.
- **Threads:** UI process and audio worker process over framed IPC (`riff-audio/2.16`), with worker-loss recovery. Solid.

What does block work:

| # | Gap | Blocks |
|---|---|---|
| 1 | **No YouTube Music session.** The existing OAuth path is the wrong grant for Music. D7 selected WebView2 investigation on 12 November; implementation and compatibility remain unproven | Home, Podcasts, account library, likes, playlists on the account, 29 parity rows, most of Phase 12's value |
| 2 | **Branch is 20 commits behind `main`.** Android moved the beat model to `app/src/plus/assets/automix/`; `copyDesktopBeatModel` in `desktop/build.gradle.kts` reads the old path and will fail once merged (Task 12.1) | Every later task; porting 0.30.0 features from shipped code |
| 3 | **Provider version unverified live** (0.11.2) | Trust in streaming, search, downloads |
| 4 | **Update client is not connected** | Shipping a second release |
| 5 | **No shared core.** Lyrics, EQ maths, transitions and Encore rules are hand-ported copies. 0.30.0 widened the gap (Phase 10; decision D10) | Cost of every Phase 12 port |
| 6 | **Two very large files:** `$D/host/HostContext.kt` (78 KB) and `$D/DesktopDualDeckMixer.kt` (66 KB) | Not a blocker; each Phase 12 feature will add to them |
| 7 | **One timing test is load-sensitive:** `$T/LargeLibraryBenchmarkTest.kt` failed at 112 ms against 100 ms in a full lane, then passed at 35 ms alone | A reliably green lane |

## 3. Design translation audit

### What carried over well

- **Tokens are generated from Android** (Task 1.5), and `$T/ui/ThemeContractTest.kt` checks the colours match. Inter is bundled. The glass shader (`desktop/src/main/resources/shaders/riff-glass.sksl`) is Android's.
- **Signature pieces are real ports, not look-alikes:** the karaoke word sweep and glow (`$D/LyricsKaraoke.kt`), the artwork card deck (`$D/ui/screens/PlayerDeck.kt`), ambient artwork backdrop (`$D/AmbientBackdrop.kt`, `ui/theme/ShellBackdrop.kt`), Encore stories.
- **Desktop patterns exist:** resizable sidebar and inspector with a compact rail, an overlay inspector at narrow widths, right-click menus, hover and focus rings, tooltips with shortcut hints, auto-hiding scrollbars, file drop onto the window, a mini player window mode, title-bar search on Ctrl+K.

### Where it reads as generic or unfinished

Seen in the 9 November gallery images (`artifacts/desktop/gallery/phase8-verified/`):

| # | Finding | Where |
|---|---|---|
| V1 | **One pink pill does every job.** `DataAction` is the button, tab, toggle, sort header, cycler and link. Toggles read "Reduced motion: On". Stream quality changes by clicking a pill to cycle. A glass switch and slider already exist in `$D/GlassControls.kt` but Settings doesn't use them | `$D/LibraryTools.kt:46`, `$D/ui/screens/SettingsStage.kt` |
| V2 | **Edge fade paints black bands** over the ambient backdrop instead of fading the content's alpha. Visible above and below every scrolling stage | `riffEdgeFade` in `$D/ui/kit/RouteHost.kt:25` |
| V3 | **Glass defaults lag Android.** Desktop hardcodes intensity 1.25 and frost 0.25; 0.30.0's defaults are 150 % and 10 % | `desktopGlassStyle` in `$D/ui/theme/RiffTheme.kt:104` |
| V4 | **Full player is unbalanced:** title is left-aligned over a centred artist; Previous and Next disappear at the ends of the queue, so the play button shifts; lyric tools are a row of text pills | `$D/ui/screens/NowPlayingStage.kt` |
| V5 | **Literal sizes outside the tokens** (64, 48, 14 dp, raw alphas) in the card components. The design lint passes with an empty budget, so it doesn't look at these | `$D/ui/kit/ScreenComponents.kt`, `$T/DesignLintTest.kt` |

### Mobile layouts stretched rather than adapted

| # | Finding | Where |
|---|---|---|
| F1 | **Library is a drill-down.** Pick "Songs", then a "Back to collections" pill returns. On desktop this should be persistent tabs, with playlists listed in the sidebar | `$D/ui/screens/LibraryStage.kt` |
| F2 | **Sidebar is a flat list of ten routes**, Diagnostics among them. No grouping, no playlists, no account entry. It also rebuilds its scroll state on every navigation, so it jumps at window heights where the list overflows (at 800 px, Home scrolls out of view) | `$D/NavigationSidebar.kt:84` |
| F3 | **Songs table is plain text:** no artwork, pill-shaped headers, ISO dates, nothing on row hover | `$D/ui/screens/LibraryTable.kt` |
| F4 | **Settings is stacked cards of pills** in one column. No two-column rows (label left, control right) | `$D/ui/screens/SettingsStage.kt` |
| F5 | **Shelves are touch carousels:** horizontal scroll only, no paging arrows, no play button on tile hover | `$D/ui/kit/ProviderTile.kt`, `$D/ui/screens/HomeStage.kt` |
| F6 | **No Back and Forward buttons** in the title bar (Alt+Left and Alt+Right work, but nothing shows it). Task 5.13 is still open | `$D/ui/shell/TitleBar.kt` |
| F7 | **Multi-select only in the Songs table.** Queue, playlists, search and albums have none | `$D/ui/kit/RiffSelection.kt` callers |

## 4. Recovery and completion plan

One task per prompt. Each names its files and its `PLAN.md` task where one exists; tick that box when the task's check passes. Tasks marked **Owner** need the owner present or a decision first.

### Phase 1: stabilisation and broken wiring

| ID | Task | Files | Done when |
|---|---|---|---|
| R1.1 | Commit the Phase 12 plan edits and the five handoff notes (**Owner:** confirm; push is a separate yes) | `PLAN.md`, `docs/desktop/handoff-*.md`, `docs/desktop/handover-desktop-phase1.md` | `git status` clean |
| R1.2 | Merge `main` into `desktop/foundation`; point the beat-model copy at the Plus assets (PLAN 12.1) | `desktop/build.gradle.kts`, `PLAN.md` (Tasks 6.16, 10.4 paths) | Unit lane passes on the merged tree |
| R1.3 | Re-run the PR lane on the merged tree and record it | `docs/desktop/phase-8-status.md` | Nine gates pass |
| R1.4 | Make the 50k library timing test stable: run it in the standalone timing set, not the shared unit lane | `$T/LargeLibraryBenchmarkTest.kt`, `desktop/build.gradle.kts`, `scripts/quality/verify.py` | Three consecutive green unit lanes |
| R1.5 | Add the 50 new Android files to the parity register; strike Listen Together and new-release alerts, which Android dropped (PLAN 12.2, 12.17, 12.22; **Owner:** confirm the strike) | `docs/desktop/parity-register.md`, `scripts/desktop/parity-register.py`, `PLAN.md` | Coverage-only check passes |
| R1.6 | Rewrite the capability matrix, which is dated 2 November and describes Phase 1 | `docs/desktop/capability-matrix.md` | Matches section 1 above |
| R1.7 | **Done 11 November (seek not covered; see the capability matrix).** Live provider re-run on InnerTubeX 0.11.2: search, resolve, stream, seek, download (network only, no window) | `desktop/src/acceptance/kotlin/com/musicglass/desktop/PhaseSixCatalogProbe.kt`, `RemoteStreamDecodeAcceptance.kt`, `docs/desktop/capability-matrix.md` | Receipts list 0.11.2 |
| R1.8 | Fix the sidebar scroll jump | `$D/NavigationSidebar.kt`, `$T/ShellRecompositionTest.kt` | Offscreen test: navigating keeps the scroll offset |
| R1.9 | Edge fade as an alpha mask, as the lyrics panel already does | `$D/ui/kit/RouteHost.kt`, `$T/ui/OffscreenGallery.kt` | Gallery shows no dark band over the backdrop |
| R1.10 | ~~Add Play next~~ **Not needed (11 November).** `AddTrackToQueue` already inserts after the current song and earlier picks (`QueueOrder.nextSlot`, covered by `QueueOrderTest.additionsStayInUserOrderAndManualMovesEndTheInsertionRun`), which is what Android's single-song "Add to queue" does (`enqueueNext=true`). Android's separate "Play next" belongs to multi-select (R2.12). Only the SongActions comment changed | `$D/ui/SongActions.kt` | Done |
| R1.11 | **Done 11 November.** Cold seek to 3:00 on a range-request stream: 4.4 to 4.9 s before, 0.7 to 1.2 s after, sample-exact; SABR streams still fall back (PLAN 2.15 note). Measure cold seek, then add the indexed path (PLAN 2.15) | `native/riff-audio/riff_audio.cpp`, `$D/CachedByteSource.kt`, `$D/NativeAudio.kt` | Before and after latency recorded |
| R1.12 | **Owner screen session:** the eight Phase 4 checks, the title bar (5.13), then one pass over each Phase 6 and Phase 8 screen | `docs/desktop/unfinished-acceptance.md`, `PLAN.md` | Boxes ticked, or a defect list. Each defect becomes its own task |
| R1.13 | **Open, 14 November current session:** owner listening covers transitions, queue, DSP, Sing, keyboard/Windows media card and mute policies within the [session ledger’s limits](r1-13-listening-session-2026-11-14.md). Google speaker fails with Audio engine closed, then all playback stops; remaining reconnect/speaker checks blocked. Only the identified development app/worker were force-closed after a close dialog | [Recovery regression and correction](audio-recovery-retry-status.md), [earlier Bluetooth diagnostics](bluetooth-speaker-seek-status.md), PLAN 2.16 | Three automatic retries remain bounded; explicit Play recovery passes 31 injected-output/route tests, final desktop lane **PASS_LOCAL: 1,150 tests / 229 suites, zero failures/skips; compile/provider-jvm PASS**. Actual speaker/reconnect retest, deferred seek, remaining hardware/communications and recorded/loopback/JFR/queue-edit/eight-hour gates remain open; no phase acceptance |

**Current R1.13 session, 14 November:** owner selected Realtek and closed Riff. [Session ledger](r1-13-listening-session-2026-11-14.md): fresh 30/33 baseline, three obsolete short-track crossfade fixtures reproduced alone, corrected eligible real-recording fixtures and injection-watchdog ordering, final muted native **33/33 pass** with exact PCM/acceptance thresholds retained. No production audio repair; owner listening and distinct recorded/JFR/queue-edit/eight-hour gates remain pending. Later headless authorization completed Steps 27–30 without closing R1.13.

R1.12 and R1.13 are the two sessions that turn 43 "implemented" tasks into finished ones. Everything else in this phase can run without the owner at the screen.

### Phase 2: core feature parity

Account first, because it unblocks the most.

| ID | Task | Files | Done when |
|---|---|---|---|
| R2.1 | **Done 12 November 2026 (decision record).** Owner keeps sign-in mandatory and selects route (b), inside-Riff WebView2 sign-in, for investigation. D7 resolved; viability/live acceptance pending; no release scope reduction | [ADR-003 account session](adr-003-account-session.md), PLAN 9.1 / D7 | Owner choice recorded. Prior 11 November checks: focused 2 passed; desktop lane PASS_LOCAL, 120 suites / 644 tests, zero failures/skips, no flake rerun. Receipts: `artifacts/quality/lanes/r2-1-desktop/`. New-artifact/host, screen/account and D8 gates remain separate |
| R2.2 | **Done 13 November 2026.** Sealed Music sessions, visible restore/expiry, stable owner, stale-result fences and durable sign-out intent; OAuth retained disabled | PLAN 9.2; [status](session-store-status.md) | 28 focused tests; desktop lane PASS_LOCAL (168 suites / 875 tests, zero failures/skips). Browser acquisition/cleanup and real account acceptance remain Step 16; worker delivery Step 19 |
| R2.3 | **Implemented 13 November 2026.** Four account states, routed entry points, owned WebView2 acquisition/progress/cancel and confirmed session/browser cleanup | 9.3; [account screen status](account-screen-status.md), pinned SDK/loader with owner approval | 36 focused checks, 16 offscreen PNGs, packaged DLL/license checks; desktop lane PASS_LOCAL (169 suites / 885 tests, zero failures/skips). Two initial navigation/short-sidebar regressions fixed; real sign-in/Google compatibility/screen acceptance held |
| R2.4 | **Implemented 13 November 2026.** Isolated Music session clients and personalised Home/Podcasts, scoped raw/memory caches and lazy account-change reload | PLAN 9.4 part; [signed-in feeds status](signed-in-feeds-status.md) | Token/state/lease/late-result fences; 401 expiry→anonymous recovery and reconnect banner. 51 focused checks, 8 offscreen PNGs; desktop lane PASS_LOCAL (171 suites / 894 tests, zero failures/skips). Owner “Home matches the phone” held |
| R2.5 | **Implemented 13 November 2026.** Read-only account playlists/VLLM liked songs/albums/artists, first-page/background paging and saved-first owner cache | PLAN 9.4; [account library status](account-library-status.md); schema 13/migration 12 | Atomic full replacement, retained snapshot on failure/cancel, guest hiding, reconnect/restart and scoped collection actions. Focused 116/116 tests; offscreen 8 images/zero windows; desktop lane PASS_LOCAL (909/909); owner phone comparison held |
| R2.6 | **Implemented 13 November 2026.** Private-pipe worker sessions, scoped source/cache identities, ordered wipe, restart replay and refresh-once | PLAN 9.6; [signed-in streams status](signed-in-streams-status.md) | Focused 79/79, codec 4/4, desktop lane PASS_LOCAL (922/922). Owner account-only playback/listening and full token-backend audit remain held |
| R2.7 | **Implemented, 13 November 2026; real-account checks held.** D8-approved optimistic like/unlike, editable account playlist batches and per-use confirmed resumable copy; schema 14 crash-safe create/occurrence receipts | [Account writes status](account-writes-status.md), PLAN 9.5, host/library/selection/overlay | 135 focused + 20 final-subset checks pass; final 10-image gallery, zero windows. Desktop lane compile/provider-jvm pass; 951/952 tests pass, sole README-listed CollectionGrid flake passes alone (raw lane FAIL retained). Owner-approved like/unlike and each real playlist write remain held |
| R2.8 | **Implemented, real-file check pending — 12 November 2026.** Import an Android backup (PLAN 9.7); strict staged import, isolated owners and idempotent event/collection writes. Hidden items deferred by owner decision; never-play/phone playlists visibly not imported yet | [Import status](backup-import-status.md), `$DD/AndroidBackupImporter.kt`, `$D/DesktopBackupImport.kt`, `$D/ui/screens/DataTransferStage.kt`, Settings entry | Focused/gallery/desktop-lane receipts in status ledger. Owner: import a real phone backup, compare counts, import twice. No account login or write |
| R2.9 | **Implemented — 12 November 2026.** Export (PLAN 9.8); atomic schema-1 portable subset, original supported owners/events, explicit skipped counts | [Export status](backup-export-status.md), `$DD/DesktopBackupExporter.kt`, `$D/DesktopBackupExport.kt`, Data transfer Save/result flow | Included fields re-import identically; repeat import adds nothing. Automated receipts in status ledger; optional owner Android-debug restore and actual Save dialog remain open |
| R2.10 | **Done source review, 12 November 2026.** 18 current rows, correcting stale 20/17 counts: 11 close, seven have named remaining tasks. Outcomes: AnalysisStore→R2.30; AudioBoostSettings→R2.29/R2.21; AudioOutputControls adapted; AudioOutputPolicy not applicable; AudioSessionEffects adapted; AudioTransitionCoordinator/Crossfade→R2.30; EqualizerConfig ported; LyricsRepository→R2.31/R2.14; OriginalAudioEngine adapted; OriginalAudioPolicy ported; SettingsSound→R2.29/R2.21/R3.2/R3.4; SilenceWatch adapted; SmartTransition ported; TrackAnalysis→R2.30; BeatModel/EchoProcessor/OrtBeatLogits adapted | [Per-file rules/evidence/commits](audio-lyrics-source-audit-2026-11-12.md), parity register, port watches | Coverage passes; no generic Phase 7/8 to-do placeholder. 160 focused checks and final lane PASS_LOCAL (125 suites / 678 tests, zero failures/skips); receipts in ledger. R1.12/R1.13 and R2.29–31 remain open, not falsely called parity |
| R2.11 | **Done 11 November 2026.** Source drift report (PLAN 10.1); 35 registered pairs, 112 eligible rows skipped (82 nonspecific, 30 multi-file). Two drift warnings remain for source review, not reconciled parity | `scripts/desktop/drift-report.py`, `docs/desktop/ported-files.json`; usage and seed limits in `scripts/desktop/README.md` | Seven Git-fixture and 16 lane tests pass; 247 quality-script tests pass. Full desktop lane PASS_LOCAL (120 suites / 644 tests, zero failures/skips), with source-drift WARNING. Receipts: `artifacts/quality/lanes/r2-11-desktop/` |

Then 0.30.0's features, each already specified with files in `PLAN.md` Phase 12. Suggested order, cheapest and most visible first:

| ID | Feature | PLAN task | Main files |
|---|---|---|---|
| R2.12 | **Implemented, 12 November 2026.** Tap-ordered occurrence selection, keyboard and batch actions in song lists; account writes and Never play remain behind their later steps | 12.8; [selection status](selection-status.md) | `$D/ui/kit/RiffSelection.kt`, queue/library batch commands, paged SQLite; focused/offscreen/lane receipts and owner screen check in status ledger |
| R2.13 | **Implemented, 12 November 2026.** Local per-owner song/artist rules, bounded worker projection, skip-now/direct-once, menus/selection/Undo and backup integration | 12.7; [Never play status](never-play-status.md) | Automated receipts in status ledger; Native blocked-next-during-blend and owner screen checks held. Android’s newer YouTube feedback/dislike/Undo remains the separate named PLAN 9.5 follow-up; R2.7 covers D8-approved like/add/copy |
| R2.14 | **Implemented, 12 November 2026.** Bounded TTML/NetEase translations, opt-in language cycling/order, source-only requests, transient manual answers, fallback/misses and scoped generation/eight-song memory | 12.4; [translation/source status](lyrics-translations-status.md) | Model, adapters, host and shared panel; actual controls/fake HTTP/raw-cache compatibility tests, four offscreen PNGs. Desktop lane PASS_LOCAL: 140 suites / 758 tests, zero failures/skips. Owner translated-song/source-picker screen checks held; R2.31 lifecycle remains open |
| R2.15 | **Done, 13 November 2026.** Local normal/song.link clipboard actions and automatic anonymous most-replayed lookup, bounded HTTP/cache, guarded player pill/mark and Ctrl+Alt+R | 12.6; [sharing/replay status](sharing-replay-status.md) | Two commits; 46 focused tests and ten offscreen PNGs pass. Final desktop lane PASS_LOCAL: 150 suites / 804 tests, zero failures/skips. Paused-clamp fixture isolated and stress-verified after the first lane failure. ReplayPeak/ReplayPeaks rows adapted; real clipboard/screen/service/offline/heard jump checks held |
| R2.16 | **Done, 12 November 2026.** Local complete-download/cache Lyrics mode, Android matching and highlighted excerpts; no network/history/suggestions | 12.5; [search status](lyrics-search-status.md) | Memory-first 10k p95 49.8053 ms justified FTS candidates beside track_fts, with no relational migration; final p95 1.6992 ms. 86 focused + 16 script tests, standalone timing and six offscreen PNGs pass. Final desktop lane PASS_LOCAL: 144 suites / 775 tests, zero failures/skips. Owner screen checks and R2.31 lifecycle remain separate |
| R2.17 | **Done, 13 November 2026.** ListenBrainz and build-gated Last.fm; device DPAPI connections, presented-clock counting and durable owner outboxes | 12.10; [status and receipts](scrobbling-status.md) | 99 focused tests, twelve offscreen PNGs and desktop lane PASS_LOCAL (162 suites / 853 tests, zero failures/skips); real service connections/screen remain owner checks. Step 16 must call the provided owner-deletion hook |
| R2.18 | **Done, 13 November 2026.** CSV/Spotify JSON/M3U import, sequential preview/matching/retry, scoped occurrence playlists, durable draft/idempotent save and phone backup round trip | 12.9; [playlist import status](playlist-import-status.md) | Focused/control/owner batches, 51 script checks, 12 offscreen PNGs and final desktop lane PASS_LOCAL: 155 suites / 828 tests, zero failures/skips. Existing 100 ms prepared-Next gate passes separately (33 selections, max 36 ms); functional audio assertions remain in lane. Account copy is fake-tested, hidden until Steps 15/20/D8; owner picker/drop/DPI/phone checks held |
| R2.19 | **Done 13 November 2026.** Shared pinned 8,827-profile list, local fitting, Manual-only card and persisted original-curve Revert | 12.13; [status](autoeq-status.md) | 26 focused tests, four offscreen PNGs, integrity-negative and packaged-license checks; desktop lane PASS_LOCAL (167 suites / 866 tests, zero failures/skips). Hearing and real picker/screen remain held |
| R2.20 | **Implemented, 14 November 2026.** Session-only whole −6..+6 song pitch, reset/unsupported explanations, atomic source pairs and native deck/seek/blend processing; exact neutral bypass | PLAN 12.14; [pitch status and file changes](pitch-status.md) | PitchControl adapted; 79 focused tests, 11 decode-only codec tests and ten offscreen PNGs / zero windows pass. Six tone cases have exact frame counts, worst frequency error 0.17754 cents. Final desktop lane PASS_LOCAL: 210 suites / 1055 tests, zero failures/skips. Three fixture failures reproduced alone and fixed; no accepted flake. Owner authorized Step 26 headlessly after Step 25; R1.13 and real shifted-blend/screen/endpoint acceptance remain held |
| R2.21 | **Implemented, 14 November 2026.** Two default-off controls, same-ID ten-minute reconnect and unlimited unmute tickets, native endpoint/communications observation and protocol 2.18 | PLAN 12.11; [output-resume status and file changes](output-resume-status.md) | RouteWatch adapted; 109 focused tests, eight decode-only codec/ABI tests and four offscreen PNGs pass. Final desktop lane PASS_LOCAL: 207 suites / 1048 tests, zero failures/skips. Real UI-label, independent-switch and delayed-ack regressions fixed; no accepted flake. Owner waived only Step 25's headless start prerequisite; R1.13 and real headset/mixer/communications/screen/listening acceptance remain held |
| R2.22 | **Implemented, 14 November 2026.** Passive accepted post-mix mono ring, shared FFT/24 Android log bands, capped latest-only protocol 2.20, off-by-default preference and hidden/reduced-motion teardown | PLAN 12.12; [visualizer status and files](visualizer-status.md) | 34 focused tests / six suites, four offscreen PNGs / zero windows pass; exact PCM identity and zero warmed tap/component allocations. Final desktop lane **1065 tests / 212 suites PASS_LOCAL**, zero failures/skips. Visualizer row adapted, five watches added. Owner authorized remaining steps headlessly while R1.13 stays held; real screen/listening/JFR remain open |
| R2.23 | **Implemented, 13 November 2026.** Eight Encore mix kinds, read-only owner-scoped history, Never play, bounded daily/day-part cache and Home shelf below speed dial | PLAN 12.16; [Mix status and file-by-file changes](encore-mixes-status.md) | 56 focused tests pass; final 16-test guard/owner/UI recheck and three final UI checks pass; eight offscreen PNGs, zero windows. Final desktop lane PASS_LOCAL, 186 suites / 968 tests, zero failures/skips, no flake rerun. Two source rows adapted; owner screen/DPI/keyboard check held |
| R2.24 | **Implemented, 12 November 2026.** On-demand recording/work/artist background, preferred/English Wikipedia, attribution and bounded public cache; shared genre rate/cooldown | 12.18; [background status](song-background-status.md) | `$D/InspectorPane.kt`, `$D/catalog/SongBackground.kt`, SongBackgroundPanel, menu/host shell command and desktop-data cache. Both source rows close. Final desktop lane PASS_LOCAL: 136 suites / 730 tests, zero failures/skips; focused/regression/lifecycle and 14-image offscreen receipts in status. Owner screen/browser check held |
| R2.25 | **Implemented, 14 November 2026.** Model-free key/tempo, separate local-only analysis with playback yield, three-mode coverage/preview and revision-safe pinned Apply/Undo | PLAN 12.20; [DJ status and file changes](dj-order-status.md) | Four register rows close. 107 focused tests, seven decode-only codec tests and four offscreen PNGs / zero windows pass; 24/24 synthetic keys, MIREX 1.000. Final desktop lane PASS_LOCAL: 203 suites / 1030 tests, zero failures/skips. Initial settings/actor/design failures reproduced alone and fixed without relaxing contracts; no accepted flake. Owner screen/recording/coverage/listening acceptance held |
| R2.26 | **Implemented, 13 November 2026.** Leased download → AAC packet copy or warned Opus/Vorbis AAC-LC 256k conversion, Android tags, optional cached lyrics/cover and cancellable staged Save/Replace | PLAN 12.15; [M4A status and file changes](m4a-export-status.md) | 20 focused tests and 247 quality-script tests pass; full nativeCodecTest six pass, independent packet/tag/decode/cleanup evidence; eight offscreen PNGs, zero windows. Final desktop lane PASS_LOCAL: 192 suites / 982 tests, zero failures/skips, no flake rerun. Owner external-player/Save/screen/listening checks held |
| R2.27 | **Implemented headlessly, 14 November 2026:** bundled verified model; owner chose prepare-ahead after full-song measurements; exact DSP, scoped complete-source/cache ownership, persisted switch, Now Playing/Settings panel, worker integration and memory-output native checks pass. Real hearing/screen/R1.13 remain held | 12.21; [status and receipts](sing-status.md) | `$D/audio/Sing*.kt`, `$D/host/SingController.kt`, `$D/ui/SingPanel.kt` |
| R2.28 | **Implemented, 13 November 2026.** Android-compatible ordered-ID QR, bounded local pasted/dropped images, scoped taste, symmetric local save and six-wide late labels | PLAN 12.23; [Blend status and file changes](blend-qr-status.md) | Both register rows close. 47 focused tests pass; ten offscreen PNGs / zero windows, actual rendered 100-song QR round trip and packaged license bytes verified. Final desktop lane PASS_LOCAL: 197 suites / 1001 tests, zero failures/skips, no accepted flake. Owner phone/Windows clipboard/drop/screen/listening checks held |
| R2.29 | **Implemented headlessly, 14 November 2026:** default-off all-silence control; Media3 default rules/bytecode oracle, shared output shortening with both source clocks, durable/backup/recovery settings and mapped hardware heard time | PLAN 7.11; [status and receipts](all-silence-status.md) | 97 focused tests, four offscreen PNGs, final desktop lane PASS_LOCAL 1120 tests / 223 suites, zero failures/skips. R1.13/listening/screen remain held; no native edit |
| R2.30 | **Done headlessly, 14 November 2026.** Complete transition eligibility, real file/provider track facts, sparse Smart inputs and completed-download priming | [Implementation/receipts/file ledger](transition-integration-status.md), [approved native change](transition-native-metadata-proposal.md) | 359 focused cases, 13 decode-only codec tests and two sparse probes pass; final desktop lane PASS_LOCAL, 1,147 tests / 229 suites, zero failures/skips; compile/provider-jvm PASS. R1.13 screen/listening/endpoint/JFR/soak held |
| R2.31 | **Done headlessly, 15 November 2026.** Downloaded lyrics and cache lifecycle | PLAN 8.8; [R2.31 status](downloaded-lyrics-status.md) | Schema 16, content-bound offline persistence, cached upgrades, seven-day network expiry, independent preferences, explicit byte/count bounds, cross-scope/migration/cancellation regressions. 259 focused tests / 45 suites and final desktop lane PASS_LOCAL (1,179 tests / 232 suites), zero failures/skips. Owner acceptance deferred until after Phase 3. |

**R2.10 owner choices, 12 November:** new plain fades use six seconds, existing/legacy choices are preserved; all-silence gets R2.29; keep classical end-silence protection; R2.30 will align repeat-one/short-track/all-sleep eligibility with Android. R2.29–31 remain Phase 2 implementation prerequisites before release; this audit does not start them or change the existing numbered brief order.

D12 was decided on 11 November: the first desktop release waits for 0.30.0's features. R2.12 to R2.28 therefore stay here, ahead of Phase 3's release tasks (R3.12 to R3.14). `PLAN.md` still records the opposite recommendation; R1.5 corrects it.

#### Order of work (agreed with the owner, 11 November)

The tables above are grouped by subject. Work them in this order instead, so no task waits on the owner while unblocked work remains. Each step has a self-contained brief in [phase2-briefs/](phase2-briefs/README.md), with the shared rules, build commands and which steps suit a smaller model.

| Stage | Steps, in order | Waits for |
|---|---|---|
| **A. Groundwork** | 1 R2.11 drift report · 2 R2.1 sign-in spike | R2.1 ends waiting for the owner's D7 |
| **B. While D7 is open** | 3 R2.8 import · 4 R2.9 export · 5 R2.10 register rows · 6 R2.12 select several · 7 R2.13 never play · 8 R2.24 about this song · 9 R2.14 lyric translations · 10 R2.16 search by lyrics · 11 R2.15 song.link and most replayed · 12 R2.18 playlist import · 13 R2.17 scrobbling · 14 R2.19 AutoEq | Nothing from the owner |
| **C. After D7** | 15 R2.2 session store · 16 R2.3 account screen · 17 R2.4 signed-in Home · 18 R2.5 account library · 19 R2.6 signed-in streams · 20 R2.7 account writes | D7; R2.7 also D8 |
| **D. No listening needed** | 21 R2.23 mixes · 22 R2.26 M4A export · 23 R2.28 Blend by QR · 24 R2.25 DJ order | Nothing from the owner |
| **E. After the listening session (R1.13)** | 25 R2.21 pause on mute · 26 R2.20 pitch · 27 R2.22 visualizer · 28 R2.27 Sing | R1.13; R2.27 also two owner decisions in its brief |

Why this order: R2.11 first so every later port is watched for drift; R2.9 after R2.8 because export is verified by re-importing; R2.10 before new audio features build on the same files; R2.12 before Never play, playlist import and Blend, which use its selection or playlists; R2.14 before R2.16 so search indexes the final lyrics model; R2.25 before R2.27 because Sing builds on the same analysis code. If D7 is still open when Stage B ends, go on with Stage D; if R1.13 hasn't happened when Stage D ends, Stage E waits. **Owner exception, 14 November:** Step 25 alone may be implemented/tested headlessly before R1.13. Real screen, sound, headset/mixer and endpoint acceptance remain held; Steps 26–28 still wait for R1.13 unless separately authorized. **Subsequent owner authorization, 14 November:** after Step 25's commit, Step 26 may also proceed headlessly; shifted-blend listening, endpoint and real screen checks remain held. Steps 27–28 still wait for R1.13 unless separately authorized.

Corrections found while writing the briefs (each brief says what to change in `PLAN.md` when its task lands):

- R2.10 has **20** rows, not 17 (counted 11 November).
- R2.12: **corrected 12 November.** The owner chose **tap order** on 8 November; Play next follows the user’s added-next run. PLAN 12.8 now follows the shipped Android code rather than the old visible-order/immediate-insertion proposal.
- R2.16: Android shipped an in-memory index, not FTS5; FTS5 only if a 10,000-song measurement misses the 10 ms budget.
- R2.15: the most-replayed jump is a pill on the player, not a context-menu item.
- R2.21: **corrected 14 November.** PLAN 12.11 now follows the owner's 10 November answer: unmuting resumes a mute-caused pause without a time limit unless canceled. Reconnect remains a separate same-endpoint ten-minute ticket; both switches default off.
- R2.23: **eight** mixes, not two.
- R2.26: the vendored FFmpeg 8.1 already has the MP4 muxer and an AAC encoder, so no rebuild is needed.
- R2.27: Android bundles the Spleeter model rather than downloading it; whether desktop bundles it (about 79 MB) is for the owner.
- `PLAN.md` names `ui/shell/InspectorPane.kt` and `DesktopFFT.kt`; neither exists (the inspector is `$D/InspectorPane.kt`, the FFT is in `$D/automix/BeatTracker.kt`).

### Phase 3: design system, desktop ergonomics and the phone's 0.40.0 changes

**Rewritten 15 November 2026.** Phase 3 now also carries the phone changes already implemented for 0.40.0 on branch `kyant-phase6` (840fe5d). Those are Batches A to E, the owner's 13 November items and Kyant glass (Phases 6 to 9).

Three things are left out:

- **The Automix overhaul.** It is still in progress on the phone, and its desktop port waits (O7).
- **Cache reduction** and **Wi-Fi sync.** Neither is implemented yet.

Each step has a self-contained brief in [phase3-briefs/](phase3-briefs/README.md), written so a smaller model can carry it out.

The phone's 0.40.0 code is **not** in this worktree's `app/`, which matches `main` at 0.30.0. Read it with `git show kyant-phase6:<path>`. Never check that branch out or merge it here.

#### New tasks from the phone's 0.40.0 work

| ID | Task | Phone source (`kyant-phase6`) | Main desktop files | Done when |
|---|---|---|---|---|
| R3.15 | **Done 15 November 2026.** `QueueEntry.automatic` marks radio continuation songs and is saved as `"auto"` only when true, so old sessions still load. Add to queue on a queued song moves it after the current one with "Moved to play next", says "Already playing" for the song playing, keeps its `queueId` and clears the mark; the pure rule lives in `$D/host/QueueEnqueue.kt`. `DesktopCommand.RefreshSuggestions` and the queue header's refresh icon remove every automatic entry after the current song, keep the user's own entries, and fetch a fresh batch seeded by it (up to three pages, removed video ids excluded); it does nothing for a live song. Queue actions. Songs added by autoplay are marked as such, and the mark is saved with the queue. **Add to queue** on a song already queued moves it to play next ("Moved to play next", "Already playing"). **Refresh suggestions** replaces the autoplay songs after the current one | `QueueCoordinator.kt` (`enqueueOutcome`, `playNextIndex`, `refreshSuggestions`), a7d85de, 34c4923, 4b43db5 | `$D/WorkspaceModels.kt` (`QueueEntry`), `$D/host/QueueCommands.kt`, `$D/host/RadioContinuation.kt`, `$D/host/HostContext.kt` (session JSON) | The ported `EnqueueNoticeTest` cases pass, and a restart keeps the mark |
| R3.16 | **Done 15 November 2026.** `$D/host/QueueTime.kt` ports the phone's rule: the rest of the song playing (from its length or the engine's) plus every later song; an unknown length is the average of the known ones or 3.5 min and makes the text "About"; an automatic entry anywhere appends " · autoplay on"; a live current song shows nothing. `queueTimeLeftLabel` keeps the phone's rounding and wording. `QueueView` shows it under the header, read a minute at a time in its own composable, so a clock tick does not recompose the pane; the duration and `automatic` flag survive a session save and restart. Queue time left in the queue header ("12 min left", "About 1 h 5 min left", "· autoplay on"). Songs of unknown length count as the average | `QueueTime.kt`, `InlineQueue.kt`, 34c4923, 5dfd7f7 | `$D/InspectorPane.kt`, `$D/QueueInspectorProjection.kt`, new `$D/host/QueueTime.kt` | The ported time cases from `QueueTimeAndSeekLyricTest` pass; gallery image |
| R3.17 | **Done 15 November 2026.** Part A: `$D/ui/lyrics/SeekLyric.kt` ports `seekLyricLine` (the line at the drag position plus the shared offset; nothing between lines, for a gap, blank text or untimed lyrics), and `PlayerTimeline` shows it above the bar while dragging from a pure lambda the dock and full player pass. Part B: `CachedByteSource.loadedThroughByte()` returns the run of complete range blocks from the last read (SABR only once finished), the decks expose it, and the mixer sends it as the existing `bufferedPositionMs` at most once a second when it moved a percent, leaving the protocol and `riff_audio.cpp` untouched; `loadedLayerMs` turns bytes into content time (local = full, live = none) and the seek bar draws it under the fill from a `State` read only in the draw lambda. Seek bar: a loaded (buffered) layer, and the lyric line at the drag position while dragging | `ThinSlider.kt` (`loaded`), `PlayerLyricLine.kt` (`seekLyricLine`, `rememberSeekLyrics`), 34c4923 | `$D/DesktopDock.kt` (`PlayerTimeline`), `$D/DesktopAudioBridge.kt` (`bufferingState`), `$D/ui/lyrics/` | The ported seek-lyric cases pass, and dragging requests no lyrics |
| R3.18 | **Done 15 November 2026.** No "NOW PLAYING" heading in the queue pane, expanded mini-player or full player (the full player still says Buffering); F5 refreshes Home on that route and appears as Refresh F5 in the shortcut list; Home's error row offers Go to Downloads when the failure is a network failure (`$D/host/OfflineFailure.kt`, `HostSnapshot.homeOffline`), and only Retry otherwise; speed-dial labels were already one line (`RiffText` defaults to one line with an ellipsis), so nothing changed there. Player and Home polish: no "NOW PLAYING" headings; F5 refreshes Home; when Home can't load offline it offers **Go to Downloads**; speed-dial labels stay on one line | 5.7 owner answers (13 November), `HomeFeedPolicy.kt` (`offlineDownloadsShortcut`), 34c4923, bf98145 | `$D/InspectorPane.kt:189`, `$D/MiniPlayer.kt:145`, `$D/ui/screens/NowPlayingStage.kt:34`, `$D/ui/screens/HomeStage.kt`, `$D/app/ShortcutRegistry.kt`, `$D/ui/screens/SpeedDial.kt` | The ported `HomeOfflineTest` cases pass; gallery images |
| R3.19 | **Done 15 November 2026.** The dock's second line shows a lasting playback failure in pink (polite live region) with the play button becoming Retry, or "Loading…" while buffering and wanted; `DockStatus.kt` ports the phone's rule without its notice state (desktop has none) and `HostSnapshot.playbackFailure` clears on Play, a new entry or confirmed playback. Search keeps the previous query's rows dimmed under a thin progress line while the next runs, clearing them for a blank query, another account's rows, or a failure; the provider skips the second Songs request when All already shows the exact song (`hasStrongSongMatch`). Ctrl+F (also while typing) and `/` (not while typing) search, and the help list groups each action's combinations. Dock and search; the three parts share one desktop lane. Dock and search. The dock's second line shows a status instead of the artist when needed: the error with Retry, a notice, or "Loading…". Search keeps its old rows, dimmed, while a new search runs, and skips the extra Songs request when the answer already shows the song. The keyboard shortcuts are checked against the phone's set | `PlayerPresentation.kt` (`miniPlayerStatus`), `CatalogScreens.kt`, `SearchSuggestions.kt` (`hasStrongSongMatch`), bf98145 | `$D/DesktopDock.kt`, `$D/ui/screens/SearchStage.kt`, the search commands in `$D/host/`, `$D/app/ShortcutRegistry.kt` | The ported `SearchBestSongTest` cases pass; gallery images |
| R3.20 | **Done 15 November 2026.** Each item below has an outcome row in [phase3-status.md](phase3-status.md#step-6--r320--correctness-ports-batches-a-b-d6-and-the-dead-glass-rule). Ported: A1 (a truncated range is an `EOFException`, error bodies cap at 64 KiB), A3 (1.5 s bound on the quit save), B1's untitled-song key. Already right with new proof: A5, B1's linearity, D6. Recorded: A2, A6, A7, D8, D12, the not-applicable items. Also removed the dead heat/battery glass rule. Correctness fixes that have a desktop counterpart: truncated reads and the error-body cap (A1), the lyric offset cursor (A5), collection completeness (A6), one-batch Play next (B1), and starting the tapped song first (D6). Also remove the unused heat and battery-saver glass rule (f1d9aa9) | ee2c1ee, da55d49, 9f9e277, d0a8e95, f1d9aa9 | Listed per item in the brief; `$D/DesktopGlass.kt:137` | Each item is ported with a test, or recorded as not applicable with the reason |
| R3.21 | **Done 15 November 2026.** `parity-register.md` ends with a "Pending 0.40.0 rows (kyant-phase6)" table for the 19 phone files new in 0.40.0, and the eight changed rows that Steps 1-6 ported from now name the ported logic and commit. `scripts/desktop/README.md` explains `ported-files-pending-0.40.0.json` and its merge procedure. The two `ArtworkMath.kt` drift warnings are resolved: the reviewed commits (60786c9, 4504aac, e5dee1b) change Android layout tokens and app composition only, so both baselines advanced to 60786c9 with that reason. Checks: coverage 290 files / zero missing; drift 0 of 362 pairs; `test_drift_report.py` 7 tests OK; `scripts/quality` 247 tests OK. Parity register and watched ports for the phone's 0.40.0 files; the two R2.11 drift warnings resolved | The files above and the Kyant files | `docs/desktop/parity-register.md`, `docs/desktop/ported-files.json` | The coverage-only check and the drift report pass |
| R3.22 | **Owner gate.** Kyant Backdrop for desktop. The owner approves `io.github.kyant0:backdrop-desktop:2.0.1` and `shapes` 1.2.1, which are not in the offline cache; then pin and verify them. Spike on the dock in the offscreen gallery, with frame time measured | `RiffKyantBackdrop.kt`, `RiffKyantGlass.kt`, 0f1e034, 760bd33 | `desktop/build.gradle.kts`, `gradle/verification-metadata.xml`, new `$D/ui/glass/KyantGlass.kt` | The owner's yes is recorded; spike images and timings exist; the old glass is still the default |
| R3.23 | Kyant shell scene: one backdrop layer feeding the dock, sidebar, title-bar search and rail | `RiffKyantBackdrop.kt`, 546767c, 0cee646 | `$D/DesktopGlass.kt`, `$D/DesktopWorkspace.kt`, `$D/DesktopDock.kt`, `$D/NavigationSidebar.kt` | Gallery images at Full, Frost and Solid |
| R3.24 | Kyant liquid switch, slider, segmented pills and the tab-lens pop-out, all behind the R3.1 kit | `RiffLiquidToggle.kt`, `RiffLiquidSlider.kt`, `RiffKyantTabs.kt`, `KyantTabMotion.kt`, `RiffKyantBottomTabs.kt` (Apache-2.0, adapted from Kyant0/AndroidLiquidGlass 2.0.1) | `$D/GlassControls.kt`, `$D/GlassSegmented.kt`, `$D/TabLens.kt`, `$D/NavigationLens.kt` | The ported `RiffLiquidToggleTest` cases pass; NOTICE entry |
| R3.25 | Kyant menus, dialogs, sheets, the selection bar and notices | `RiffKyantPopup.kt`, b24a872 | `$D/ui/kit/RiffContextMenu.kt`, `$D/ui/kit/RiffSelection.kt`, the dialog and notice files | Gallery images |
| R3.26 | Kyant tuning, then retire the old glass. Use the phone's look constants, keep chromatic aberration always on, turn the highlight off on a software canvas, and keep the Solid and reduced-motion fallbacks. Remove the old shader path once nothing uses it | `RiffKyantGlass.kt` (`kyantGlassLook`, `kyantProofLens`), `DesignTokens.kt` (`KyantProof`), 760bd33 | `$D/DesktopGlass.kt`, `$D/ui/theme/RiffTheme.kt` | The old `GlassShaderProgram` has no callers or is deleted; the lane passes |

#### Existing design tasks (same scope, new order)

| ID | Task | Files | Done when |
|---|---|---|---|
| R3.4 | **Done 15 November 2026.** Real glass settings with the phone's 0.30.0 defaults (intensity 150 %, frosted on, frost 10 %), clamped and persisted like `glassQuality`, and the eight accent presets generated from Riff+'s `Appearance.kt` (the build fails under eight) with `accent`/`accentTint` settings, `SetAccent`, `LocalAccent` and the selection check drawing it. Settings rows and the wider kit migration remain R3.2/R3.3. Glass defaults and tokens from 0.30.0: 150 % intensity and 10 % frost (fixes V3); accent colours (PLAN 12.19) | `$D/ui/theme/RiffTheme.kt`, the token generation in `desktop/build.gradle.kts`, `$T/ui/ThemeContractTest.kt` | The contract test reads the 0.30.0 values |
| R3.1 | **Done 15 November 2026 (kit built; callers moved in R3.2-R3.3).** `RiffButtons.kt` and `RiffInputs.kt` add `RiffButton` (three emphases, disabled, tooltip), `RiffChip`, `RiffChipGroup` (radio semantics, arrows), `RiffTabs`, `RiffLink`, `RiffSwitchRow` (one switch per row), `RiffSlider` (pointer, arrows, Page keys, Home/End, semantics) and `RiffSegmentedRow`, each drawing through a replaceable face (`ButtonFace`, `ChipFace`, `SwitchFace`, `SliderFace`, `SegmentedFace`). `DataAction` is deprecated with a warning and unchanged. Gallery `Kit-Controls-Full` and `Kit-Controls-Solid`; `ControlKitTest` covers clicks, disabled semantics, chip selection, group arrows, one switch, slider steps/End/clamp and the segmented index. Split `DataAction` into roles: button, chip, tab and link. **Added 15 November:** the kit also wraps the switch, slider and segmented choice, so R3.24 can swap their insides without touching any screen | Create `$D/ui/kit/RiffButtons.kt` and `$D/ui/kit/RiffInputs.kt`; modify `$D/LibraryTools.kt` | The gallery shows each control distinctly |
| R3.2 | **Done 15 November 2026.** Settings is a page of rows: `RiffSwitchRow` for every on/off setting, `RiffSegmentedRow` for glass quality and the two network choices, `RiffSlider` for glass/frost intensity, boost level and the cache sizes, `RiffChip` for sections and output devices, `RiffButton` for actions and `RiffLink` for Scrobbling/Diagnostics. Look & feel adds glass intensity, frosted glass, frost intensity (hidden while off), glass quality and the eight accent swatches with the tint switch (disabled on Rose). `SettingsToggle` and `DataAction` are gone from the file; `SettingsRowsTest` proves single switches, the cache slider's 512 MB, glass intensity's maximum and the frost row's visibility, and a source guard rejects ": On"/": Off" and `DataAction`. Settings rows, with the label on the left and the control on the right; switches, segmented choices, and a slider for cache size (fixes V1, F4) | `$D/ui/screens/SettingsStage.kt` | No "On/Off" text toggles remain |
| R3.3 | **Done 15 November 2026.** All 43 files (about 215 call sites) moved to the kit in six group commits: shell/kit, library, home/browsing, player/lyrics, Encore/DJ/Blend and account/data. `DataAction` is deleted; nothing in `desktop/src` refers to it. Roles: Quiet for the title-bar suggestion rows, lyric-panel text actions and cancels; Secondary for act-now buttons and page arrows; Primary for dialog confirms (Save, Done, Apply, Import backup, Continue); links for See all, Go to Downloads, public-music searches, Back to Library, Account and external pages; switches for the On/Off rows (listening history, scrobbling, M4A lyrics, Sing vocals, transitions); chip groups for retention and search mode. Tests that read the old text toggles were updated. `DesignLintTest`, `ShellRecompositionTest` and the desktop lane pass; the final gallery is `r3-3-final`. Move the remaining screens to the kit, one group of screens per commit | `$D/ui/screens/*.kt`, `$D/ui/lyrics/LyricsPanel.kt` and the other `DataAction` callers (225 on 15 November) | No `DataAction` callers are left |
| R3.5 | **Done 15 November 2026.** Listen, Your music and Playlists groups with muted caps headings; local playlists first, then the account's Ready playlist page, 50 rows and "See all" to Library (which opens on Playlists); the account entry and Settings are pinned below the scrolling list, Diagnostics leaves the sidebar and stays under Settings > About; the compact rail keeps only route icons and the footer. The caller builds the rows so the sidebar stays a view. Local playlist icon from the icon set (no playlist glyph exists). | `$D/NavigationSidebar.kt`, `$D/DesktopWorkspace.kt` | Offscreen images at rail and full width; `SidebarGroupsTest` and `SidebarScrollTest` cover groups, footer bounds, playlist clicks, the 50 cap and the rail |
| R3.6 | **Done 15 November 2026.** A fixed header holds "Library" and its subtitle, the Playlists actions (Blend, Copy), `LibraryTools()` on the right (now a wrapping `FlowRow`) and a `RiffTabs` row; each tab's content sits in a weighted `Box` below: playlist rows, the real Songs table (or the catalog list when there is no page source), the collection grid (or the catalog albums/artists), Downloads and Account. The tab stays in `rememberSaveable`, the Account tab disappears on sign-out and falls back to Playlists, and neither "Back to collections" nor "Local collections" remains. | `$D/ui/screens/LibraryStage.kt`, `$D/LibraryTools.kt` | `grep -rn "Back to collections" desktop/src` finds nothing; `$T/LibraryTabsTest.kt` covers the tabs, the table, the gate and the fallback |
| R3.7 | **Done 15 November 2026.** The table has a header row of plain sort cells (muted text, white when sorted, an arrow on the sorted column, a hairline under the row), a 28 dp cover per row through `trackArtwork` (so only visible rows request artwork), a friendly "Added" date ("Today", "Yesterday", a weekday, "3 Nov", "12 Nov 2025"), and a hovered row washed white with Play and More in a fixed end slot; a double click still plays. Paging is unchanged. | `$D/ui/screens/LibraryTable.kt`, `$D/ui/screens/FriendlyDate.kt`, `$D/ui/theme/RiffIcons.kt` (`ArrowUp`/`ArrowDown`), `$D/ui/theme/RiffTheme.kt` (`tableArtwork`) | `$T/LibraryTableTest.kt` covers sorting both ways with the arrow, hover on/off and double-click; `$T/FriendlyDateTest.kt` covers every date form |
| R3.8 | **Done 15 November 2026.** Previous and Next stay in the transport row and are disabled (muted, no click, `disabled` semantics) at the ends of the queue; the cluster is centred in a full-width `Box` with the speed chip at the end, so the play button never moves; the title and artist are centred when they fit (the marquee still starts from the beginning when the title overflows); the lyric tool pills are icon buttons whose tooltips carry their value ("Lyrics timing: +0.2 s", "Romanisation: Romanized", the translation's language, "Share 3 lines"), with `selected` for the on states. `RiffIconButton` gained `enabled`, and `RiffText` gained `textAlign`. | `$D/ui/screens/NowPlayingStage.kt`, `$D/ui/lyrics/LyricsPanel.kt`, `$D/ui/kit/RiffIconButton.kt`, `$D/ui/theme/RiffText.kt`, `$D/ui/theme/RiffIcons.kt` | `$T/ui/NowPlayingLayoutTest.kt` compares the play button's bounds at all three queue positions and checks the tooltips; `$T/LyricsToolsTest.kt` finds the tools by content description |
| R3.9 | Shelves: paging arrows, and a play button when a tile is hovered (fixes F5) | `$D/ui/kit/ProviderTile.kt`, `$D/ui/screens/HomeStage.kt`, `$D/CatalogBrowserStage.kt` | Pointer test |
| R3.10 | Title bar: Back and Forward buttons, and the caption buttons finished (PLAN 5.13, fixes F6) | `$D/ui/shell/TitleBar.kt`, `$D/WindowsChrome.kt` | `$T/TitleBarSearchTest.kt` extended |
| R3.11 | Widen the design lint to literal `dp` and alpha values, then clear what it finds (fixes V5) | `$T/DesignLintTest.kt`, `$D/ui/kit/ScreenComponents.kt` | The lint passes with an empty budget |

#### Release tasks (0.40.0 joint gate; not briefed for this run)

| ID | Task | Files | Done when |
|---|---|---|---|
| R3.12 | Connect updates (PLAN 11.4, 11.5; **Owner:** hosts and keys, D11). Must require the release's SHA-256 digest, as the phone does since d0a8e95 | `$D/DesktopUpdateClient.kt`, `$D/host/HostContext.kt`, `$D/ui/screens/SettingsStage.kt` | A staged update against a test manifest |
| R3.13 | Install identity and Windows integration (PLAN 11.1, 11.2; **Owner**) | `desktop/build.gradle.kts`, `$D/DesktopBuildIdentity.kt` | Clean-VM install |
| R3.14 | Accessibility pass, final screen acceptance, final soak, release candidate (PLAN 11.6 to 11.9; **Owner**) | The ledgers in `docs/desktop/` | The owner decides to publish |

#### Order of work (15 November)

| Stage | Steps, in order | Waits for |
|---|---|---|
| **A. Phone 0.40.0 behaviour** | 1 R3.15 · 2 R3.16 · 3 R3.17 · 4 R3.18 · 5 R3.19 · 6 R3.20 · 7 R3.21 | Nothing from the owner |
| **B. Design system** | 8 R3.4 · 9 R3.1 · 10 R3.2 · 11 R3.3 · 12 R3.5 · 13 R3.6 · 14 R3.7 · 15 R3.8 · 16 R3.9 · 17 R3.10 · 18 R3.11 | Nothing from the owner |
| **C. Kyant glass** | 19 R3.22 · 20 R3.23 · 21 R3.24 · 22 R3.25 · 23 R3.26 | The owner's yes to the two Kyant artifacts (Step 19 asks for it) |
| **D. Release** | R3.12 · R3.13 · R3.14 | The 0.40.0 joint release gate, together with the phone and Wi-Fi sync |

Why this order:

- **Stage A goes first.** Its tasks are small and behavioural, and they can all be tested without a window.
- **In Stage B, tokens come before the kit, and the kit before the screens.** R3.4 lands first so the kit (R3.1) reads the final values, and the kit exists before any screen moves to it.
- **R3.3 comes before the per-screen redesigns.** It clears the remaining `DataAction` callers, so those redesigns don't have to.
- **Kyant comes last.** It swaps the insides of the kit's controls. Done first, it would restyle controls that R3.1 to R3.3 then replace.

If the owner hasn't answered Step 19 when Stage B ends, stop there: Stage C waits.

The shared core (`PLAN.md` Phase 10, decision D10) is left out of the numbered list on purpose; see the decision below.

## Owner decisions, 11 November 2026

| Question | Answer |
|---|---|
| Lift the screen hold (R1.12) and listening hold (R1.13)? | **Keep both.** Do the unattended Phase 1 tasks first and ask again when only the two sessions remain |
| D12: does the first desktop release wait for 0.30.0's features? | **Yes.** This reverses `PLAN.md`'s recommendation; all of R2.12 to R2.28 precede the release |
| Strike Listen Together and new-release alerts (PLAN 12.22, 12.17)? | **Strike both**, as Android did |
| D10: shared core before porting 0.30.0? | **Drift report now (R2.11), shared core after the first release.** `:app` stays untouched; 0.30.0 features are ported by hand |

**D7 resolved 12 November 2026:** the owner kept sign-in mandatory and selected inside-Riff WebView2 sign-in for investigation; see ADR-003. Concrete new-artifact/host approvals, screen/account compatibility and later implementation/acceptance remain open. No release exception was granted.

Because the 0.30.0 features are now ported by hand before release, R2.11 (drift report) should run before R2.12 rather than after the account work if the order is ever shuffled.

**Owner authorization, 14 November 2026:** continue Steps 27–28 headlessly while R1.13 remains held; this supersedes their start prerequisite only. No real window/speaker/hardware acceptance is waived. Owner chose bundling Android's verified Sing model and, after the full instrumental measurement, preparation ahead. Both full instrumental and vocal benchmarks are recorded in sing-status.md.

Current R1.13 baseline verification: final desktop lane **PASS_LOCAL, 1,147 tests / 229 suites**, zero failures/skips; compile/provider-jvm pass. This test-only checkpoint closes no listening or phase-exit gate. See [session ledger](r1-13-listening-session-2026-11-14.md).

## Repeated-failure recovery checkpoint · 14 November 2026

R1.13 owner testing found that the Google speaker error could leave every Play targeting a closed mixer after the three-auto-restarts-per-minute budget. A failing headless regression reproduces the host defect. Explicit Play now recreates the worker once without resetting the automatic budget, preserves the last checkpoint and lets Pause cancel the retry. **31 focused output/route cases pass**; final desktop lane **PASS_LOCAL: 1,150 tests / 229 suites, zero failures/skips; compile/provider-jvm PASS**. [Implementation, failures, receipts and file ledger](audio-recovery-retry-status.md). No native root cause or actual speaker pass is claimed. Owner manual checks are blocked pending a restart; R1.13 and phase-exit gates stay open.
