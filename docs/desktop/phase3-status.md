# Phase 3 status

One section per step, in the order of [the briefs](phase3-briefs/README.md). Lane results are the local desktop lane
(`python scripts/quality/verify.py --lane desktop`); the full PR lane remains a separate gate.

## Step 1 Â· R3.15 Â· Queue: autoplay mark, Add to queue moves a queued song, Refresh suggestions

**Done 15 November 2026.**

### Files changed

- `desktop/src/main/kotlin/com/musicglass/desktop/WorkspaceModels.kt` - `QueueEntry.automatic: Boolean = false`, last field with a default.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/QueueEnqueue.kt` (new) - `EnqueueOutcome`, `sameRecording`, `enqueueOutcome`, `playNextIndex`, `enqueueNotice`. Recording matching is id-first, then `queueRecordingKey` for two `youtube:` songs, with blank-title guards; local files compare by id only.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/QueueCommands.kt` - `AddTrackToQueue` uses the outcome (add / "Already playing" / move to play next keeping its `queueId`, clearing the mark and calling `queueOrder.userAdded`); routes `RefreshSuggestions`.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/HostSnapshot.kt` - `data object RefreshSuggestions : Queue`.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/RadioContinuation.kt` - appended entries are `automatic = true`; `refresh()` removes the automatic entries after the current song, keeps the user's, excludes removed video ids, seeds the new request from the current song, reads up to three pages, and answers only for an unchanged account and `queueRevision`; exclusions clear when the current song's seed changes. A live song or a non-provider current song does nothing. Nothing found sets "No more playable recommendations right now" (the phone's wording).
- `desktop/src/main/kotlin/com/musicglass/desktop/catalog/RadioQueuePolicy.kt` - `radioCandidates(..., excluded: Set<String> = emptySet())`.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/HostContext.kt` - session JSON writes `"auto": true` only for automatic entries and reads it with `booleanOrNull ?: false`; old sessions stay readable.
- `desktop/src/main/kotlin/com/musicglass/desktop/InspectorPane.kt` - the refresh icon button in the queue header, shown only when an automatic entry follows the current one.
- `desktop/src/main/kotlin/com/musicglass/desktop/ui/theme/RiffIcons.kt` - a `Refresh` vector path, no icon library.

### Tests added

- `$T/QueueEnqueueTest.kt` (new): the four `EnqueueNoticeTest` cases (added, moved for an earlier and a later entry, playing), the exact `playNextIndex` targets, a different upload of one recording, two untitled songs, and local files with the same tags.
- `$T/QueueActionsHostTest.kt` (new): Add to queue moves a later queued song and clears `automatic`; the playing song says "Already playing" and nothing moves; refresh leaves `[A, C, E, F]` from `[A, auto B, C, auto D]` with a provider page of `[B, E, F]`, keeping `C` and seeding from `A`; a live song makes no request; a late answer after a queue change adds nothing; the mark survives a session save and restart.

### Existing tests adjusted for the owner's new rule

The new rule means Add to queue no longer adds a second occurrence of a song already queued. Three tests used that
as setup only, so their added song is now one the queue does not hold; their assertions are otherwise unchanged.

- `$T/QueueOrderTest.kt` - `hostAdditionsPatchAfterCurrentWithoutStartingPausedPlayback`.
- `$T/DjHostTest.kt` - `changedQueueIsRefusedAndFreshPreviewKeepsNewPlayNextOccurrencePinned` and `undoKeepsNewPinsInPlace` (the fresh song gets a seeded analysis record).
- `$T/ui/ShortcutRegistryTest.kt` - `SongActionsTest.addToQueuePreservesCurrentOccurrenceAndPausedPlayback`.

### Gallery

`Queue-refresh-1280x800-1.0.png` in `desktop/artifacts/desktop/gallery/r3.15-queue-actions/`: the queue pane with
`[user A (current), auto B, user C]` and the refresh icon in the header. Opened and checked; not blank.

### Lane

PASS_LOCAL (second run): compile PASS, unit PASS 1,189 tests / 234 suites with zero failures/skips, provider-jvm PASS.
The first run failed one test, `SongActionsTest.addToQueuePreservesCurrentOccurrenceAndPausedPlayback`, because its
setup added an already queued song; the test was adjusted as above and passed alone before the second run. The
source-drift advisory warning is unchanged (it needs `kyant-phase6` merged, which is Step 7's row).

### Held for the owner

- Owner screen check: "Queue refresh and Moved to play next notice" in [unfinished-acceptance.md](unfinished-acceptance.md).
- `docs/desktop/ported-files-pending-0.40.0.json` created with `QueueEnqueue.kt` â† `QueueCoordinator.kt`.

### Notes

The queue pane derives the refresh button from its `queueEntries` parameter rather than a new `host.state`
subscription; the parameter already changes only with the queue, so the pane still does not recompose on a clock
tick. The provider's recommendation page carries a continuation when YouTube sends one, so the three-page read is
possible; a provider that sends none gives one page per refresh.

## Step 2 · R3.16 · Queue time left

**Done 15 November 2026.**

### Files changed

- `desktop/src/main/kotlin/com/musicglass/desktop/host/QueueTime.kt` (new) - `QueueTimeLeft`, `queueTimeLeft` and `queueTimeLeftLabel`; desktop lengths come from `SongItem.durationMs` (`<= 0` or a live song is unknown), a live current song returns null, and the phone's strings and rounding are kept inline.
- `desktop/src/main/kotlin/com/musicglass/desktop/InspectorPane.kt` - `QueueView` takes `position: State<Long>?`; the label sits under the queue header in its own `QueueTimeLeftText` composable, so the minute read restarts only that composable and not the pane. The pane already received `position` for the lyrics view, so no `DesktopWorkspace.kt` change was needed.

### Tests added

- `$T/QueueTimeTest.kt` (new): the five `QueueTimeAndSeekLyricTest` time cases with their numbers, a live current song, and the label's 59 min / 1 h 0 min / 1 min rounding. The saved-queue case restores a session and checks the later song's saved length, the automatic flag and the same label; the current song's engine-reported length is left to the engine, as before.

### Gallery

`Queue-time-left-1280x800-1.0.png` in `desktop/artifacts/desktop/gallery/r3.16-queue-time-left/`: the queue pane showing "8 min left · autoplay on" for `[Cinnamon Girl (current), auto संगीत बहता है]`, with the refresh icon. Opened and checked; not blank.

### Lane

PASS_LOCAL: compile PASS, unit PASS 1,196 tests / 235 suites with zero failures/skips, provider-jvm PASS. `ShellRecompositionTest` passes with the queue inspector, so the label does not recompose the pane per tick.

### Held for the owner

- Owner screen check of the time left in [unfinished-acceptance.md](unfinished-acceptance.md).
- `docs/desktop/ported-files-pending-0.40.0.json` gains `QueueTime.kt` ← `QueueTime.kt`.

## Step 3 · R3.17 · Seek bar: loaded layer, and the lyric line while dragging

**Done 15 November 2026.** Part A was committed on its own; Part B follows.

### Part A: the lyric while dragging

- `desktop/src/main/kotlin/com/musicglass/desktop/ui/lyrics/SeekLyric.kt` (new) - `seekLyricLine(loaded, atMs)`: the line sung at the drag position plus the shared offset; null between lines, for a gap, blank text, untimed lyrics or no loaded lyrics.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopDock.kt` - `PlayerTimeline` takes `seekLyric: ((Long) -> String?)?` and shows one line above the bar while dragging, offset by `RiffDesktop.screenVerticalInset`, tagged `seek_lyric`; `DesktopDock` passes its own parameter through.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopWorkspace.kt` and `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/NowPlayingStage.kt` - pass a lambda that reads the current `lyricsState` only when `lyricsTrackId` matches the song; a pure read, so a drag requests nothing.
- `$T/SeekLyricTest.kt` (new): the phone's three timed cases, untimed lyrics, the offset case (1.5 s + 1.0 s), a gap, blank text and no load.
- `$T/SeekLyricUiTest.kt` (new): an offscreen drag shows one `seek_lyric` node with "Second line" and release hides it and seeks.

### Part B: the loaded layer

- `desktop/src/main/kotlin/com/musicglass/desktop/CachedByteSource.kt` - `loadedThroughByte()` and `byteLength()` on the base; `HttpRangeByteSource` tracks the last read and steps over the run of complete range blocks (its `complete` set is now a concurrent set so an in-flight fetch cannot stall the UI read); `GrowingMediaByteSource` reports its length only once the SABR stream has finished.
- `desktop/src/main/kotlin/com/musicglass/desktop/NativeAudio.kt`, `TempoDecoder.kt`, `BufferedAudioDeck.kt`, `WorkerMusicSessions.kt` - the decoder and deck expose the same two values, and the account wrapper delegates them.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopDualDeckMixer.kt` - `loadedLayerMs(duration, sourceKind, loadedBytes, totalBytes)` is the estimate (local full, live none); the mixer writes it into the existing `bufferedPositionMs` (falling back to the play position when unknown) and reports at most once a second, only when it moved by a duration percent, with `isBuffering` unchanged. The field's KDoc in `AudioContract.kt` says so. No new IPC frame and no protocol bump.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopAudioBridge.kt` - `loadedPositionMs: StateFlow<Long?>`, reset when the current entry changes.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopDock.kt` - `PlayerTimeline` takes `loadedMs: State<Long?>?`, falling back to the host's flow, and draws the layer between track and fill from a value read in the draw lambda; `RiffOpacity.loaded` (0.45) is the new token.
- `$T/LoadedLayerTest.kt` (new): half the bytes is half the length, local is full, live and unknown inputs have no layer, and an unfinished SABR stream has none.
- `$T/PhaseOneStorageAndRangeTest.kt` - a local HTTP range server: a hole at block 1 stops the layer at block 0, then blocks 1 and 2 complete and the run ends at block 2; the byte length is known.
- `$T/PhaseOneProtocolSafetyTest.kt` - `BufferingState` round-trips a loaded position distinct from the play position.

### Gallery

`Dock-seek-loaded-1280x160-1.0.png` in `desktop/artifacts/desktop/gallery/r3.17-seek-loaded/`: a fixed `State` of 120 s loaded and 60 s played on a 200 s song, so the layer is at 60 % and the fill at 30 %.

### Lane

PASS_LOCAL: compile PASS, unit PASS 1,208 tests / 238 suites with zero failures/skips, provider-jvm PASS. `ShellRecompositionTest`'s `dock-time` count is unchanged: the layer is read in the draw lambda. `:desktop:nativeCodecTest` was not run: Part B touches no native code or codec corpus.

### Held for the owner

- Owner screen check: "loaded layer on a real stream, lyric label while dragging" in [unfinished-acceptance.md](unfinished-acceptance.md).
- `docs/desktop/ported-files-pending-0.40.0.json` gains `SeekLyric.kt` from `PlayerLyricLine.kt`.

### Notes

The `bufferedPositionMs` field already crossed IPC, so no frame or protocol change was needed; its KDoc now states the new meaning. SABR streams have no total before they finish, so they show no layer until complete, as the brief allows.

## Step 5 · R3.19 · Dock status line, search keeps results, keyboard check

**Done 15 November 2026.** Three parts, each committed.

### 1. Dock status line

- `desktop/src/main/kotlin/com/musicglass/desktop/DockStatus.kt` (new) - `DockStatus` and `dockStatus(failure, buffering, wantsPlayback)`: a failure wins (failed, retry), buffering while wanted reads "Loading…", otherwise the artist. No notice branch: the desktop has no separate notice state, as the brief allows.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/HostSnapshot.kt` - `playbackFailure: String?`.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/HostContext.kt` - set in the fault branch that stops playback; cleared by confirmed playback, a new current entry and `SetPlaying(true)`.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopDock.kt`, `DesktopWorkspace.kt` - the second line shows the status (pink when failed, polite live region) and the play button becomes Retry with the refresh icon, still calling the existing play toggle.
- `$T/DockStatusTest.kt` and `$T/DockStatusHostTest.kt` (new): the four rule cases; a fault sets the failure and Play clears it.

### 2. Search keeps its rows

- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopSearchSuggestions.kt` - `hasStrongSongMatch` ported from the phone; `DesktopProvider.searchResults` skips the Songs-only request when All already shows the exact song (first, or behind an exactly named artist/album).
- `desktop/src/main/kotlin/com/musicglass/desktop/host/HostSnapshot.kt`, `ProviderCommands.kt`, `HostContext.kt` - `searchUpdating` and `searchOwner`; a new query keeps the previous rows, and they are cleared for a blank query, another owner's rows and a failed search; a late answer is still dropped by the generation guard.
- `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/SearchStage.kt`, `DesktopWorkspace.kt` - `SearchScreenState.updating`; the rows are drawn at `RiffOpacity.searchUpdating` (new 0.6 token) with a thin `search_updating` line over the filter row's bottom edge, so nothing moves.
- `$T/SearchBestSongTest.kt` and `$T/SearchRowsHostTest.kt` (new): the phone's `hasStrongSongMatch` cases; typing keeps the first rows until the answer, a blank query clears them and another owner's rows are not kept.

### 3. Keyboard check

- `desktop/src/main/kotlin/com/musicglass/desktop/app/ShortcutRegistry.kt` - Ctrl+F (also while typing) and `/` (not while typing) route to search; `helpRows()` groups combinations per action and `describe` renders `/`.
- `desktop/src/main/kotlin/com/musicglass/desktop/ui/kit/RiffShortcutHelp.kt`, `ui/screens/SettingsStage.kt` - the grouped help list ("Search Ctrl+K, Ctrl+F, /").
- `$T/ui/ShortcutRegistryTest.kt` - the aliases, the slash suppression, the grouped Search row, and the registry count of 30.

### Gallery

`Dock-failed`, `Dock-loading` and `Search-updating` in `desktop/artifacts/desktop/gallery/r3.19-dock-search/`.

### Lane

PASS_LOCAL: compile PASS, unit PASS 1,227 tests / 244 suites with zero failures/skips, provider-jvm PASS.

### Held for the owner

- Owner screen checks: dock failure and Retry, and the search dimming, in [unfinished-acceptance.md](unfinished-acceptance.md).
- `docs/desktop/ported-files-pending-0.40.0.json` gains `DockStatus.kt` ← `PlayerPresentation.kt` and `DesktopSearchSuggestions.kt` ← `SearchSuggestions.kt`.

## Step 6 · R3.20 · Correctness ports (Batches A, B, D6) and the dead glass rule

**Done 15 November 2026.** One commit per item that changed code, then this table.

| Item | Phone commit | Desktop file | Outcome | Test |
|---|---|---|---|---|
| A1 truncated stream and error-body cap | ee2c1ee | `$D/CachedByteSource.kt`, `$D/HttpLimits.kt`, `$D/DesktopProvider.kt` | **Ported**: a short range throws `EOFException` (an `IOException`, so recovery or the decode-fault path retries it, instead of an illegal state that read as fatal); `musicPayload` reads an error body through `readAtMost(64 KiB)` and keeps 4 MiB for success. `GrowingMediaByteSource` has no total to compare against, so a short SABR stream cannot be detected there (not applicable). | `$T/HttpLimitsTest.kt`; `$T/PhaseOneStorageAndRangeTest.kt` (truncated server now expects `EOFException`) |
| A2 listened-time tick containment | ee2c1ee | `$D/host/HostContext.kt` | **Already right**: every actor action, the anchor collector's listened/presented write included, runs inside `enqueue`'s `try/catch (Exception)`, so a failed write cannot escape the actor. | covered by the existing host suites (lane) |
| A3 queue flush latch on close | ee2c1ee | `$D/host/HostContext.kt` | **Ported**: the quit-time `persist` waits at most `QUIT_SAVE_MS = 1,500` ms; a timeout or failure is reported and Quit continues. Other saves still wait. | `$T/SessionWriteRateTest.kt` (the close still saves); no isolated stuck-writer test, which would need a blocking session repository |
| A4 Android Auto | — | — | **Not applicable**: no car on desktop. | — |
| A5 lyric offset at run time | da55d49 | `$D/ui/lyrics/LyricsPanel.kt` | **Already right**: `activeIndices` is a `derivedStateOf` over the position lambda, which adds `loaded.offsetMs` on every read, so a new offset moves the highlight without a new document. | `$T/LyricsOffsetUiTest.kt` (offscreen: the active line moves from first to second when only the offset changes) |
| A6 collection completeness | da55d49 | `$D/ui/screens/CollectionState.kt`, `$D/CatalogBrowserStage.kt`, `$D/host/PlaybackController.kt` | **Already right**: the desktop has no partial-collection cache keyed as complete. Local collections are read from the library by offset; provider pages are only played through the honestly named "Play loaded tracks", and playlists go through `PlayPlaylist`, which reads all entries up to 5,000. | the existing collection/playlist suites (lane) |
| A7 Sing serialisation | — | `$D/host/SingController.kt` | **Already right**: one `serial`/`expectedJob` guard and one work queue; a queued preparation is cancelled and its acquired input released. | `$T/SingHostTest.kt` (`queuedPreparationCancellationReleasesItsAlreadyAcquiredInput`, plus the owner-change cases) |
| A8 Cast | — | — | **Not applicable**: desktop has no Cast. | — |
| B1 batch Play next | 9f9e277 | `$D/host/QueuePlanner.kt`, `$D/catalog/RadioQueuePolicy.kt` | **Partly already right, partly ported**: `playNextSelection` already builds one `HashSet` of id keys, so it is linear and untitled songs differ by id. Radio suggestions still used the title-only key, so `queueRecordingKey(title, artist, videoId)` was ported and is used there. | `$T/QueueSelectionScaleTest.kt` (5,000 × 5,000 under 200 ms; two untitled picks added; two untitled suggestions kept apart) |
| B2, B3, Batch C, E3-E13 | — | — | **Not applicable**: Android main-thread and rendering internals; the desktop host is an actor off the UI thread. | — |
| D6 tapped song while loading | d0a8e95 | `$D/host/PlaybackController.kt` | **Already right**: `PlayTrack` selects or inserts the tapped song and commits it at once, with no wait for pages. The desktop does not append the rest of a paged collection, so the phone's drop rule has nothing to guard. | `$T/CollectionTapHostTest.kt` (100 of 300 loaded, still `Loading`; the tapped song is current) |
| D8 ONNX CPU arena | d0a8e95 | `$D/automix/DesktopBeatRuntime.kt` | **Finding for the Automix port (O7)**: `desktopCpuOrtSession` sets threads and optimisation but not `setCPUArenaAllocator(false)`. Not changed here; the phone measured about 750 MB down to 65 MB. | — |
| D12 4 s preload with crossfade off | — | `$D/DesktopDualDeckMixer.kt` | **Already covered by gapless preparation**: the next deck is opened and prepared ahead of the boundary. | `$T/PreparedNextTimingTest.kt` (its own task) |
| 5.8.4 updater SHA-256 | d0a8e95 | audit R3.12 row | **Recorded**: the R3.12 row now says the release's SHA-256 digest must be required. | — |
| f1d9aa9 heat and battery glass rule | f1d9aa9 | `$D/DesktopGlass.kt` | **Ported**: `glassQuality(sdk, solid, powerSave, thermalHeadroom)` had no callers and is deleted; `GlassQuality` stays. | compile (`:desktop:compileKotlin :desktop:compileTestKotlin`) |

### Lane

PASS_LOCAL: compile PASS, unit PASS 1,236 tests / 248 suites with zero failures/skips, provider-jvm PASS.

## Step 7 · R3.21 · Parity register and watched ports for 0.40.0

**Done 15 November 2026.**

- `docs/desktop/parity-register.md` - a "Pending 0.40.0 rows (kyant-phase6)" section with one row for each of the 19 phone files new in 0.40.0 (ported: QueueTime, KeyboardShortcuts adapted, CollectionKeys already right; ListenedWriteFailures, MeteredNetwork, Digests and SabrAcquisition mapped honestly; the four Automix files and the nine Kyant files "to do"). Eight changed rows that these steps ported from (QueueCoordinator, PlayerPresentation, HomeFeedPolicy, SearchSuggestions, ThinSlider, PlayerLyricLine, ProviderCatalog, ChunkedStreamDataSource) now name the ported logic and its commit.
- `scripts/desktop/README.md` - a "Pending 0.40.0 watches" paragraph: what the file is, why it stays apart, and the one-line merge procedure. The drift script is unchanged.
- `docs/desktop/ported-files.json` - the two `ArtworkMath.kt` pairs (DesignTokens.kt, RiffApp.kt) reviewed through 60786c9: the commits add Android layout tokens, haptics binding and Android sheet composition only, so both baselines advanced to 60786c9 with that reason.
- `docs/desktop/ported-files-pending-0.40.0.json` - checked to hold every port from Steps 1-6 (QueueEnqueue, QueueTime, SeekLyric, OfflineFailure, HomeStage, DockStatus, DesktopSearchSuggestions, HttpLimits, RadioQueuePolicy).

### Checks

- `python scripts/desktop/parity-register.py --coverage-only`: 290 Android files, zero missing rows; 70 unfinished parity rows.
- `python scripts/desktop/drift-report.py`: 0 drifted of 362 watched file pairs.
- `python -m unittest scripts/desktop/test_drift_report.py`: 7 tests OK.
- `python -m unittest discover -s scripts/quality -p "test_*.py"`: 247 tests OK (pytest is not installed in this environment; the repository's quality tests are unittest modules).

### Lane

PASS_LOCAL: compile PASS, unit PASS 1,236 tests / 248 suites with zero failures/skips, provider-jvm PASS, and the
source-drift advisory now reads PASS: no source drift, the two `ArtworkMath.kt` warnings having been resolved here.

## Step 8 · R3.4 · Glass defaults, tokens and accent colours

**Done 15 November 2026.**

### Glass settings

- `desktop/src/main/kotlin/com/musicglass/desktop/host/HostSnapshot.kt` - `glassIntensity` (1.5), `frostedGlass` (true), `frostIntensity` (0.10), plus the `SetGlassIntensity`, `SetFrostedGlass`, `SetFrostIntensity` commands.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/ShellCommands.kt` - the commands clamp through `checkedGlassIntensity` (0..1.5, non-finite becomes 1.5).
- `desktop/src/main/kotlin/com/musicglass/desktop/host/SettingsStore.kt` - all three persist like `glassQuality` (JSON, `from(snapshot)`, `withSettings`).
- `desktop/src/main/kotlin/com/musicglass/desktop/ui/theme/RiffTheme.kt` - `desktopGlassStyle(quality, intensity=1.5, frosted=true, frost=.10)`; `desktop/src/main/kotlin/com/musicglass/desktop/Main.kt` passes the snapshot values.
- Backup is unchanged: `AndroidBackupImporter` never mapped `glass_intensity` or `frosted_intensity`, and its `frosted_glass` entry keeps its historical mapping to `glassQuality`; reinterpreting existing backups was out of scope.

### Accent colours

- `desktop/build.gradle.kts` - `:desktop:generateAccentPresets` reads Riff+'s `Appearance.kt` and writes `AccentPresets.kt` (key and UI colour, Android's order, the build failing under eight entries); `-PriffAccentSource` can point it at another copy.
- `HostSnapshot.kt`, `SettingsStore.kt`, `ShellCommands.kt` - `accent` ("rose") and `accentTint` (true), persisted; `SetAccent(key, tint)` validates through `AccentPreset.of`.
- `RiffTheme.kt`, `Main.kt` - `LocalAccent`, provided as the preset's colour when tinting and Rose otherwise.
- `desktop/src/main/kotlin/com/musicglass/desktop/ui/kit/RiffSelection.kt` - the selection check draws in `LocalAccent`. Other screens keep `RiffColors.pink` until R3.1/R3.3.

### Tests

- `$T/ui/ThemeContractTest.kt` - `desktopGlassStyle()` gives 1.5 / true / 0.10, the Android constants still say so, and `glassSpec` stays finite, non-negative and inside its clamps at the corners of intensity, frost, frosted and quality for every role.
- `$T/ui/AccentPresetTest.kt` (new) - eight presets in Android's order, Rose = 0xFFFF5EAC, `of("unknown")` is Rose, and every accent gives at least `RiffContrast.text` on `RiffColors.ink` and `raised` (the surfaces the phone's KDoc says its UI colour is for; artwork backgrounds are excluded and the desktop never sets an accent as text on white).
- `$T/SettingsStoreTest.kt` - all five settings round-trip and survive a restart; the clamp and unknown-accent cases.

### Gallery

`Accent-Violet-800x600-1.0.png` (a violet selection check) and the re-rendered `Glass-*` images, in
`desktop/artifacts/desktop/gallery/r3.4-tokens/`; the glass reads stronger and less frosted than the old 125 % / 25 %.

### Lane

PASS_LOCAL: compile PASS, unit PASS 1,241 tests / 249 suites with zero failures/skips, provider-jvm PASS; source
drift PASS.

### Records

- PLAN 12.19 marked done for this part, naming the Settings rows (R3.2) and the kit/screens migration (R3.1/R3.3) as remaining.
- `docs/desktop/ported-files-pending-0.40.0.json` gains `RiffTheme.kt` from `AccessibilitySettings.kt` and the generator from `Appearance.kt`.

## Step 9 · R3.1 · The control kit

**Done 15 November 2026.** The kit is built; screens move onto it in Steps 10 and 11.

### Files

- `desktop/src/main/kotlin/com/musicglass/desktop/ui/kit/RiffButtons.kt` (new) - `ButtonEmphasis`, `RiffButton`, `RiffChip`, `RiffChipGroup`, `RiffTabs`, `RiffLink`, and the faces `ButtonFace`, `ChipFace`, `SwitchFace` (wraps `GlassSwitch`), `SliderFace`, `SegmentedFace` (wraps `GlassSegmented`). Controls keep every input and semantics; faces only draw, so R3.22-R3.26 can replace them.
- `desktop/src/main/kotlin/com/musicglass/desktop/ui/kit/RiffInputs.kt` (new) - `RiffSwitchRow` (the row is the one `Role.Switch`), `RiffSlider` (drag, click-to-set, arrows, Page Up/Down, Home/End, `progressBarRangeInfo` and `setProgress`), `RiffSegmentedRow`.
- `desktop/src/main/kotlin/com/musicglass/desktop/LibraryTools.kt` - `DataAction` is marked `@Deprecated` with a warning; its behaviour is unchanged so the 225 callers still compile and Step 11 can find them.
- The look uses existing tokens only: `RiffDesktop.iconTarget` height, `RiffRadius.card` for buttons and `RiffRadius.pill` for chips, `RiffOpacity.selectionWash`/`activeRim`/`quiet`, `LocalAccent` for primary fills, chips and links, and the shared `riffFocusRing`. No token was added.

### Tests

`$T/ui/ControlKitTest.kt` (new): a button clicks once and a disabled one does not (with `Disabled` semantics); a chip's selected state and checkbox role; the chip group has exactly one radio and Right chooses the next; the switch row is the only `Role.Switch` and a click toggles it; the slider reports its range, steps by the default step with Right, goes to the maximum with End and clamps an out-of-range step; the segmented row reports the chosen index.

**Harness deviation:** `compose-ui-test` (`runComposeUiTest`) is not a dependency here and adding a library needs the owner (README rule 4), so the tests use the same `ImageComposeScene` harness as the other UI tests (`sendPointerEvent`, `sendKeyEvent`, semantics traversal). Behaviour is the same; nothing new was added to the build.

### Gallery

`Kit-Controls-Full` and `Kit-Controls-Solid` (900x640) in `desktop/artifacts/desktop/gallery/r3.1-kit/`: every emphasis at rest and disabled, chosen and unchosen chips, a three-chip group, four tabs, a link, both switch states (one with a description), the slider at 30 % and a three-option segmented row.

Checking the Solid image exposed an existing bug: `GlassSegmented` painted its Solid glass surface over the labels, so the selected tab and segment had no visible text. The overlay now skips the glass itself under Solid (keeping the wash and rim), so its labels read; the kit's tabs and segmented row inherit the fix.


### Lane

PASS_LOCAL: compile PASS, unit PASS 1,247 tests / 250 suites with zero failures/skips, provider-jvm PASS; source
drift PASS.

## Step 10 · R3.2 · Settings rows

**Done 15 November 2026.**

### Files

- `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/SettingsStage.kt` - rewritten around the kit: sections are `RiffChip`s (a column when wide, a wrapping `FlowRow` when narrow); every on/off setting is a `RiffSwitchRow`; glass quality and the two network choices are `RiffSegmentedRow`s; glass intensity, frost intensity, boost level and stream cache are `RiffSlider`s (the cache slider indexes the six sizes, labelled "256 MB"/"1 GB"); output devices are `RiffChip`s; actions are `RiffButton`s and Scrobbling/Diagnostics are `RiffLink`s. `SettingsToggle` is deleted and `DataAction` no longer appears in the file. A new Appearance "Look & feel" card edits glass intensity, frosted glass, frost intensity (shown only while frosted) and quality; the "Accent" card has eight `AccentSwatch`es (radio semantics) and the tint switch, disabled while Rose is chosen.
- `desktop/src/main/kotlin/com/musicglass/desktop/ui/theme/RiffTheme.kt` - `RiffDesktop.sliderWidth` (240 dp, commented) so settings sliders line up.
- `$T/SettingsRowsTest.kt` (new) - Appearance has exactly six switches and clicks dispatch `SetReducedMotion`/`SetFrostedGlass`; the cache slider at index 3 asks for 512 MB; glass intensity at its maximum dispatches 1.5; Frost intensity is hidden while Frosted glass is off; a source guard rejects `": On"`, `": Off"` and `DataAction` in the stage.
- Updated `$T/AllSilenceSettingsTest.kt`, `$T/SilenceSettingsTest.kt` and `$T/StreamingSettingsTest.kt` to click the new rows and segments (by tag or `SetProgress`) instead of the removed text toggles. `NeverPlayUiTest` and `DataTransferStageTest` needed no change.

### Gallery

`Settings-Appearance`, `Settings-Sound`, `Settings-Playback`, `Settings-Privacy` and `Settings-Desktop` at 1280x800 in `desktop/artifacts/desktop/gallery/r3.2-settings/`.

### Lane

PASS_LOCAL: compile PASS, unit PASS 1,252 tests / 251 suites with zero failures/skips, provider-jvm PASS; source
drift PASS. The first run failed `RouteUiTest`, which still expected the old "Resume when the output comes back: Off"
text; it now checks the row labels and passed alone before this run.

## Step 11 · R3.3 · Move every screen to the kit

**Done 15 November 2026.** Six group commits, then `DataAction` deleted.

- **Shell and kit:** `TitleBar.kt` (Quiet suggestion rows), `InspectorPane.kt`, `ui/kit/RiffSelection.kt` (Secondary actions, Quiet Clear), `ui/UndoNotices.kt`, `PlaybackSpeedControls.kt` (speed presets as a chip group).
- **Library:** `LibraryTools.kt` (switch rows for history toggles, a retention chip group, Quiet Cancel / Primary Save in `NameDialog`, links for Import playlist and Account), `LibraryStage.kt`, `LibraryTable.kt`, `LibraryCollections.kt`, `CollectionState.kt`, `ImmersiveCollection.kt`.
- **Home and browsing:** `HomeStage.kt` (links for See all and Go to Downloads), `HomeMoods.kt` (chips, external pages as links), `SpeedDial.kt`, `CatalogBrowserStage.kt`, `PublicFeedStage.kt`, `RadioStage.kt`, `PodcastsStage.kt`, `SearchStage.kt` (search-mode chip group), `DownloadsStage.kt`.
- **Player and lyrics:** `NowPlayingStage.kt` (back icon button), `LyricsPanel.kt` (Quiet text actions, Retry/Refresh with the refresh icon), `LyricsTiming.kt` and `LyricsShare.kt` (Primary Done), `SingPanel.kt` (vocal switch row), `TransitionTile.kt` (switch row), `CanonicalEqualizerPanel.kt`, `HeadphoneProfileCard.kt`.
- **Encore and mixes:** `DesktopEncore.kt`, `DesktopEncoreStories.kt`, `DjOrderStage.kt` (Primary Apply, Quiet Close), `BlendStage.kt`, `SelectionHistoryStage.kt` (link back).
- **Account and data:** `AccountStage.kt`, `AccountLibraryStage.kt`, `SignInStage.kt`, `AccountWriteOverlay.kt`, `ScrobblingPanel.kt` (switch rows), `ImportStage.kt`, `DataTransferStage.kt`, `M4aExportOverlay.kt` (switch row), `DiagnosticsStage.kt`.
- **Then:** `DataAction` removed from `LibraryTools.kt`; `grep -rn "DataAction" desktop/src` finds nothing.

**Role unclear (for the owner's screen check):** none that needed a different decision, but these were judgement calls within the brief's rules: the title-bar suggestion rows and lyric-panel actions are Quiet; the sleep-timer presets stay Secondary buttons (they act immediately rather than showing a current choice); the Sing "Remove vocals" and M4A "Include plain lyrics" rows became switch rows, changing their labels from "…: On/Off"; data-transfer's Import backup and Sign-in's Continue are Primary.

**Tests updated:** `SingUiTest` (switch row label) and `M4aExportUiTest` (label without ": Off"); all other suites passed unchanged.

**Gallery:** per-group renders were consolidated into one final render, `desktop/artifacts/desktop/gallery/r3-3-final/`, checked on Home, Library, Search, Settings, FocusedPlayer, Encore and the overlays. `DesignLintTest` and `ShellRecompositionTest` pass.

### Lane

PASS_LOCAL: compile PASS, unit PASS 1,252 tests / 251 suites with zero failures/skips, provider-jvm PASS; source
drift PASS. Two earlier runs failed one test each: `SilenceSettingsTest` (the taller Playback section pushed its last
row below the 1000 px test scene; the scene is now 1600 px) and `CollectionGridTest.largeCollectionInventory…`, a
README-named flake that passed alone, so the lane was rerun and passed.








## Step 4 · R3.18 · Player and Home polish

**Done 15 November 2026.** Four parts, each committed. Part 4 needed no code change.

### 1. No NOW PLAYING headings

- `desktop/src/main/kotlin/com/musicglass/desktop/InspectorPane.kt` - the queue pane's `NOW PLAYING` text and its spacer are gone; the current-track row stays.
- `desktop/src/main/kotlin/com/musicglass/desktop/MiniPlayer.kt` - the expanded mini-player's header drops the title and right-aligns Pin/Compact.
- `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/NowPlayingStage.kt` - the full player says "Buffering…" only while buffering; the Back/menu row stays `SpaceBetween`.
- No test asserted the removed strings. The `FocusedPlayer` route label and accessibility descriptions are unchanged, as the brief says.

### 2. F5 refreshes Home

- `desktop/src/main/kotlin/com/musicglass/desktop/app/ShortcutRegistry.kt` - `Shortcut("refresh", KeyCombo(Key.F5), "Refresh")`, inactive while typing; `execute` dispatches `LoadHome` on the Home route and returns false elsewhere. `describe` already renders "F5".
- `$T/ui/ShortcutRegistryTest.kt` - the chord matches, does nothing while typing, describes as "F5", dispatches `LoadHome` on Home and refuses on Search; the registry count is 28.
- `DataAction` has no tooltip, so the Home Refresh button is unchanged; R3.1's kit brings tooltips.

### 3. Offline Home offers Go to Downloads

- `desktop/src/main/kotlin/com/musicglass/desktop/host/OfflineFailure.kt` (new) - `offlineDownloadsShortcut(error, offline)` and `isOfflineFailure` (UnknownHost, Connect, NoRouteToHost, HttpConnectTimeout, UnresolvedAddress, up to five causes).
- `desktop/src/main/kotlin/com/musicglass/desktop/host/HostSnapshot.kt` - `homeOffline: Boolean = false`, not the shared `PageState`.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/HomeFeedController.kt` - set from the caught exception on failure and cleared by every successful publish.
- `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/HomeStage.kt`, `DesktopWorkspace.kt` - `HomeScreenState.offline`; the error row adds "Go to Downloads" (to `WorkspaceRoute.Downloads`) after Retry only when the rule says so.
- `$T/OfflineFailureTest.kt` (new) and `$T/HomeOfflineUiTest.kt` (new): the phone's three rule cases, an UnknownHost, a wrapped ConnectException, an HTTP 500 and an unrelated IOException; the offline error shows both buttons and an online failure shows only Retry.

### 4. Speed-dial labels on one line

Already one line: `RiffText` defaults to `maxLines = 1` with an ellipsis, so both branches of `ProviderTile` truncate rather than wrap. Nothing changed, and the column count is left to R3.9.

### Gallery

`Home-offline-1280x800-1.0.png` in `desktop/artifacts/desktop/gallery/r3.18-player-home/`; the queue pane, `MiniExpanded` and `FocusedPlayer` images were re-checked and no longer show the heading, and `Home` still shows the speed dial.

### Lane

PASS_LOCAL (second run): compile PASS, unit PASS 1,215 tests / 240 suites with zero failures/skips, provider-jvm PASS.
The first run failed `AllSilenceMixerTest.repeatAndTrackSleepRetainOccurrenceBoundariesOnAllQuietSongs` under lane load;
the class then passed alone three times and the rerun passed. It is not one of the README's named flakes, so it is
recorded here rather than dismissed; no code in this step touches the mixer's end-of-queue or sleep paths.

## Step 12 – R3.5 – Sidebar

**Done 15 November 2026.** Groups, a playlist list, a pinned footer, and Diagnostics out of the sidebar (fixes F2).

### Groups, playlists and the footer

- `$D/NavigationSidebar.kt` – the signature gains `playlists: List<SidebarPlaylist>` and `onOpenPlaylist: (String) -> Unit`, with `internal data class SidebarPlaylist(id, title, account)`. The lazy list is now built from `SidebarRow` values instead of a flat route list: heading **Listen** (Home, Search, Discover, Radio, Podcasts), heading **Your music** (Library, Downloads, Encore), then heading **Playlists** with up to 50 rows and a `RiffLink("See all")` that navigates to Library. Headings are muted caps in `RiffText.subtitle`. Each row has a stable key (`heading:Listen`, `route:Home`, `playlist:<id>`, `see-all`). The account entry (icon, "Account", then the name or "Sign in") and Settings moved into a `Column` below the list, so they never scroll; Account, Settings and Diagnostics left the route rows. The compact rail draws the two groups as icon buttons with tooltips plus Account/Settings icons, with no headings and no playlists. `routeList` is still one `remember { LazyListState(...) }` and is not keyed on the route (R1.8).
- `$D/DesktopWorkspace.kt` – builds the rows so the sidebar stays a view: local `catalog.playlists` first in their existing order, then the account's `AccountLibraryKind.Playlists` page while it is `PageState.Ready`, remembered on both inputs. A local row dispatches `OpenPlaylistDetail`; an account row dispatches `BrowseProvider(browseId, accountScope)`, as `ProviderTile` does. No request is added: account rows appear once the account library has loaded.
- Diagnostics still opens from Settings > About (`SettingsStage.kt`); `grep -rn "WorkspaceRoute.Diagnostics" desktop/src` finds only that link, its route branch and the icon mapping.

Notes for the owner:

- No playlist glyph exists in `RiffIcons` and adding one needs an icon library, so playlist rows use `RiffIcons.Library`, as the brief allows.
- "See all" navigates to Library, which already opens on its Playlists tab, so no extra route argument was needed. If Step 13 adds an explicit tab argument, the link should pass it.
- The 50-row cap is enforced in the sidebar (one place), which is what lets "See all" appear when the caller supplies more.
- The "Search shortcut" hint moved above the footer so Account and Settings are the bottom-most elements.
- The existing 300 px `SidebarScrollTest` scene now fits only one route row (logo, pinned footer and hint take the rest), so its scene is 480 px tall. The overflow and offset intent is unchanged.

### Tests

- `$T/SidebarGroupsTest.kt` (new, six tests): the three headings are drawn and Diagnostics is absent by text and by description; the account and Settings bounds sit below every route row; clicking a playlist calls `onOpenPlaylist(id)` without changing the route; 60 playlists render 50 rows plus "See all"; the compact rail has route/Account/Settings icons but no playlist rows or headings; a rail icon navigates.
- `$T/SidebarScrollTest.kt` (extended): with 50 playlists the list scrolls into them, scrolls back to the top, and choosing a visible route keeps the LISTEN heading's offset.
- `$T/AccountScreenTest.kt` still passes: it finds Account by content description, which the footer keeps.

### Gallery

`artifacts/desktop/gallery/step12/`: `Sidebar-full-1280x800` (groups, pinned footer, hint above it), `Sidebar-short-1280x600` (the list scrolls; Account and Settings stay visible), `Sidebar-rail-900x720` (icons only, no headings or playlists) and `Sidebar-playlists-1280x800`, added because at 800 px the list viewport ends around Downloads; it starts at Encore so the Playlists heading, the local "Evening rotation" and the account "Mix" rows are visible. All four were opened and checked: no blank or black frame, zero windows.

### Lane

PASS_LOCAL: compile PASS, unit PASS 1,259 tests / 252 suites with zero failures/skips, provider-jvm PASS; source-drift
PASS (no drift). That is one more suite and seven more tests than Step 11 (the six `SidebarGroupsTest` cases and the new
`SidebarScrollTest` case). No window, provider, account or audio path was used.

## Step 13 – R3.6 – Library tabs

**Done 15 November 2026.** Persistent tabs under a fixed header (fixes F1).

### The header and the tabs

- `$D/ui/screens/LibraryStage.kt` – rewritten as a `Column`: a header row with the title "Library" on the left (plus
  the Playlists tab's "Blend with a friend" button and the signed-in "Copy a device playlist to YouTube Music" link),
  `LibraryTools()` on the right for the Playlists tab, then `RiffTabs(categories, …, tag = "library_tabs")`, then a
  `Box(Modifier.weight(1f))` holding the selected tab's content. Each branch is the old content without its Back button:
  playlist rows; the Songs table when a page source exists (the catalog list otherwise); the collection grid when
  collection pages exist (the catalog albums/artists otherwise); Downloads; and `AccountLibraryStage` for Account. The
  tab stays in `rememberSaveable`. A second `LaunchedEffect(state.accountAvailable)` sends a selected Account tab back to
  Playlists when the account goes away. "Local collections" and both "Back to collections" buttons are gone.
- The content `Box` keeps the `RiffTrackSelectionScope` with the same `selectedCategory == "Songs"` condition, as the
  brief asks, so the Songs table's own selection stays the inner one.
- `$D/LibraryTools.kt` – the tool row became a `FlowRow` aligned right so it wraps in the header instead of overflowing
  at a narrow width, and the function aligns its scan status under it. Nothing else changed; the "New local playlist"
  dialog and the folder chooser are the same code.
- `initialTab: String = "Playlists"` was added to `LibraryStage` for the gallery (it keys `rememberSaveable`), so a shot
  can open on a chosen tab; the app still opens on Playlists.

Notes for the owner:

- The header title is "Library"; the old stage said "Your Library". The old subtitle "Your collections, playlists, and
  offline music" was dropped: with the tab row naming the sections it only truncated beside the tools. Every control is
  unchanged.
- "See all" in the sidebar still dispatches `SetRoute(Library)`. `RouteArgs` has no free field for a tab, and Playlists
  is the default tab, which is the case the brief says needs nothing; so a fresh visit lands on Playlists, and a visit
  from another Library tab keeps that tab (`rememberSaveable` is the memory the brief asks for).
- `RiffTabs` draws six equal segments; the six-tab case is asserted at 900 px (one row, no overlap) and drawn at
  1280 px, so the brief's scrollable-tab fallback was not needed.
- The Downloads tab keeps its small "Downloads" section heading, as its old content had it.

### Tests

- `$T/LibraryTabsTest.kt` (new, six tests): five local tabs and no Account while signed out; six with an account; the
  Songs tab shows the table's "songs ·" count row with the tab row still visible and no Back control; every one of the
  six tabs keeps the tab row and shows no Back control; signing out on Account falls back to Playlists; and the six tabs
  share one non-overlapping row at 900 px.
- No existing test composed `LibraryStage` or clicked "Back to collections", so nothing else needed updating;
  `LibraryTableTest` and `CollectionGridTest` still cover the pieces the tabs host.
- `grep -rn "Back to collections" desktop/src` matches only this test's two absence assertions; no app code draws it.

### Gallery

`artifacts/desktop/gallery/step13/`: `Library-Playlists`, `Library-Songs` and `Library-Albums` (1280x800) and
`Library-Songs-narrow` (900x700, where the six tabs fit on one row). All four were opened and checked.

### Lane

PASS_LOCAL: compile PASS, unit PASS 1,265 tests / 253 suites with zero failures/skips, provider-jvm PASS; source-drift
PASS (no drift). That is one more suite and six more tests than Step 12 (`LibraryTabsTest`). No window, provider,
account or audio path was used.

## Step 14 – R3.7 – Songs table

**Done 15 November 2026.** A desktop table (fixes F3).

### Columns, covers, dates, hover

- `$D/ui/screens/LibraryTable.kt` – the header row is now plain sort cells instead of pills: muted `RiffText.subtitle`
  that turns white when sorted, an `ArrowUp`/`ArrowDown` icon carrying "Sorted ascending"/"Sorted descending", a
  `RiffClickable` hover wash, and a hairline under the row. Clicking a cell sorts by its `TrackSort`; clicking the sorted
  cell flips the direction. Each row starts with a reserved checkbox slot, then a 28 dp cover
  (`tableArtwork`, drawn with `trackArtwork(…, requestPixels = 96)`), the title, artist, album, time and the friendly
  date, then a fixed 64 dp end slot. A hovered row – or the row named by `hoveredKey`, which exists for the gallery –
  gets a `selectionWash` background and shows `RiffIconButton(Play, "Play <title>")` and `RiffIconButton(More, "More actions")`;
  More opens `RiffMenuPopup` with the row's own actions (Select, Play N selected, Add N selected to queue). The fixed slot
  means no column moves on hover. Paging is untouched: 128-row pages, at most eight kept, and only composited rows ask for
  artwork.
- `$D/ui/screens/FriendlyDate.kt` (new) – `friendlyDate(epochMs, now)`: Today, Yesterday, a weekday within 2–6 days,
  "3 Nov" this year, "12 Nov 2025" before. `LibraryTable` takes `now` once (`remember { ZonedDateTime.now() }`).
- `$D/ui/theme/RiffIcons.kt` – `ArrowUp` and `ArrowDown` (Material rounded `arrow_drop_up`/`down` path data, like the
  other icons here; no icon library).
- `$D/ui/theme/RiffTheme.kt` – `tableArtwork = 28.dp`, inside the 40 dp row.

Notes for the owner:

- A header's description says what a click will do ("Sort by Artist, ascending", and "Sort by Artist, descending" once it
  is sorted ascending); the arrow says what the order is now. The brief's example wording matches the unsorted case.
- The checkbox column is always reserved (32 dp), so the header lines up with the rows whether or not a selection is
  started. Before this, rows shifted when the first song was selected.
- The brief asks for `performMouseInput { moveTo/doubleClick }`; `compose-ui-test` is not a dependency (Step 9 decided
  that), so the tests send raw `PointerEventType.Move`/`Press`/`Release`. The double click passes explicit `timeMillis`
  inside the double-click window; a bare press/release pair was treated as two clicks and only selected the row.
- The gallery's Songs page source now returns stamps a few days back, so the "Added" column shows Yesterday, a weekday
  and a date rather than 1 Jan 1970.

### Tests

- `$T/FriendlyDateTest.kt` (new, five tests): today, yesterday at 23:00, three and six days back as weekdays ("Thursday",
  "Monday"), this year's "3 Nov"/"1 Jan", earlier "12 Nov 2025", and 31 Dec → 1 Jan reading "Yesterday".
- `$T/LibraryTableTest.kt` (three more tests, the 100,000-identity test unchanged and passing): clicking Artist sorts
  ascending then descending and the arrow's description follows, with a third click returning to ascending; hovering a
  row shows "Play Cinnamon Girl" and "More actions", Play dispatches `PlayTrack`, and moving away hides both; a double
  click dispatches `PlayTrack` for that song.

### Gallery

`artifacts/desktop/gallery/step14/`: `Library-Songs` and `Library-Songs-hover` (1280x800, the second row hovered through
`hoveredKey`), plus the re-rendered `Library-Playlists`, `Library-Albums` and `Library-Songs-narrow`. All were opened and
checked; covers draw as dominant-colour tiles because the fixture songs carry no artwork.

### Lane

PASS_LOCAL: compile PASS, unit PASS 1,273 tests / 254 suites with zero failures/skips, provider-jvm PASS; source-drift
PASS (no drift). That is one more suite and eight more tests than Step 13 (`FriendlyDateTest` and the three new table
tests). No window, provider, account or audio path was used.

## Step 15 – R3.8 – Full player layout

**Done 15 November 2026.** A fixed transport cluster, a centred title block and icon lyric tools (fixes V4).

### Transport, title and lyric tools

- `$D/ui/kit/RiffIconButton.kt` – `enabled: Boolean = true` (before `onClick`, so every existing trailing-lambda call is
  unchanged). Disabled: muted at `RiffOpacity.quiet`, `riffClickable(enabled = false)` so nothing fires, `disabled()`
  semantics, and the tooltip still shows.
- `$D/ui/screens/NowPlayingStage.kt` – Previous and Next are always drawn with `enabled = state.previous != null` /
  `state.next != null`, inside a `Row` centred in a full-width `Box`; `PlaybackSpeedChip()` moved to the Box's
  `Alignment.CenterEnd`, so the cluster is exactly centred and the play button never moves. The title is centred when it
  fits and start-aligned while the marquee scrolls (`textAlign = if (overflowing) Start else Center`); the artist is
  centred. The "Lyrics" heading already used `RiffText.sectionHeading` in both layouts, so nothing changed there.
- `$D/ui/lyrics/LyricsPanel.kt` – the five tool pills are `RiffIconButton`s: timing (`Timer`, "Lyrics timing: +0.2 s"),
  translation (`Translate`, "Translation: <language or Off>", selected when on), romanisation (`Romanize`,
  "Romanisation: <mode>", selected unless Original), line selection (`Check`/`Close`, "Select lines"/"Cancel selection",
  selected while sharing) and share (`Share`, "Share N lines"). Click behaviour is unchanged. `lyricsTimingLabel` builds
  the timing text (+/− and no trailing ".0").
- `$D/ui/theme/RiffText.kt` – `textAlign` on both overloads (null keeps the style's own).
- `$D/ui/theme/RiffIcons.kt` – `Timer`, `Romanize` and `Translate` (Material path data) and `Share`.
- `$D/LyricModels.kt` – `lyricWords` clamps each part's offsets into the line's text. The new player test found fixture
  lyrics whose part ranges run past the line ([15, 25) on a 23-character line) and crashed in `heldLyricWords`; a
  provider line with the same defect would crash the player, so the clamp is a correctness fix, not test appeasement.

Notes for the owner:

- The deck also draws "Previous track"/"Next track" over the side artwork previews; the transport buttons carry the same
  descriptions, so the tests pick the 32 dp controls by size rather than by description alone.
- Disabled semantics live on their own semantics node of the same layout node (as `RiffButton` already does), so the test
  matches the `disabled` flag by bounds. The unmerged semantics tree is needed to see it.
- `LyricsToolsTest`'s `tap` now matches content descriptions as well as text, since the tools' words moved to their
  tooltips.

### Tests

- `$T/ui/NowPlayingLayoutTest.kt` (new, five tests): the play button's bounds are identical with no previous, both
  neighbours and no next (each rendered fresh), it sits at the cluster's centre, and Previous/Next report disabled at the
  ends and not in the middle; a click on the disabled Previous dispatches nothing; a bare disabled `RiffIconButton`
  reports `Disabled` and does not click; the title and artist layouts carry `TextAlign.Center`; the lyric tools expose
  "Lyrics timing: +0.2 s", a "Romanisation:" value and "Select lines", and no "Timing ·" text remains.
- `$T/LyricsToolsTest.kt` – the mode cycle and timing taps use the tooltips, and the share assertion reads the
  "Share 3 lines" description.
- `$T/LyricsTranslationUiTest.kt` – its translation chip cycle finds "Translation: …" by content description (the lane's
  first run caught this test still looking for the old text pill; the chip itself is unchanged).

### Gallery

`artifacts/desktop/gallery/step15/`: `Player-first-song`, `Player-middle` and `Player-last-song` (1280x800, the same track
at the three queue positions) and `Player-lyrics-tools`; the `FocusedPlayer` route images were re-rendered too. All were
opened and checked.

### Lane

PASS_LOCAL (second run): compile PASS, unit PASS 1,278 tests / 255 suites with zero failures/skips, provider-jvm PASS;
source-drift PASS (no drift). That is one more suite and five more tests than Step 14 (`NowPlayingLayoutTest`). The
first run failed `LyricsTranslationUiTest.originalTranslationRomanizationOrderAndRealTranslationChipCycle`, which still
looked for the "Translation: Off" text pill; its lookup now reads the content description, the class passed alone, and
the rerun passed. No window, provider, account or audio path was used.

## Step 16 – R3.9 – Shelves

**Done 15 November 2026.** Mouse shelves (fixes F5).

### The shelf, the tiles and the wheel

- `$D/ui/kit/RiffShelf.kt` (new) – `RiffShelf(title, modifier, state, height, trailing) { content }`: a heading row with
  the title, the caller's `trailing` content (the existing "See all" link) and Previous/Next `RiffIconButton`s, then a
  `RiffLazyRow`. Paging moves by `layoutInfo.visibleItemsInfo.size` items (`animateScrollToItem`, or `scrollToItem`
  under reduced motion), the arrows carry "Previous page of <title>"/"Next page of <title>", are disabled through
  `canScrollBackward`/`canScrollForward` and are not drawn at all when neither can scroll. A `Scroll` event with Shift
  held scrolls the row and is consumed, so it cannot also scroll the page; a plain vertical wheel is left alone (the
  page keeps it). `state` and `height` have defaults (a test needs to read the row's index; every current shelf keeps
  `homeShelfHeight`), the rest of the signature matches the brief.
- `$D/ui/kit/ProviderTile.kt` – the non-compact tile is `hoverable`; hovered, a **song** tile shows
  `RiffPrimaryPlayButton` over the artwork's bottom-right with the description "Play <title>", and the button dispatches
  `PlayTrack` only. Collection tiles get no button: there is no command that plays a provider album or playlist by id
  without a request, so they keep opening their collection (the brief's named fallback). Compact tiles are unchanged.
  `forcedHover` exists for the gallery.
- `$D/ui/screens/HomeStage.kt`, `ArtistStage.kt`, `PublicFeedStage.kt`, `LibraryCollections.kt` (`ArtistAlbumShelf`) – each
  tile shelf now renders through `RiffShelf`, keeping its card keys and shelf height. Home's separate header and row
  items became one item keyed `shelf:<title>`, so the "See all" link moved into `trailing`. `CatalogBrowserStage`'s shelves
  are compact vertical tile rows rather than horizontal shelves, so they were left alone.
- `$D/ui/theme/RiffIcons.kt` – `ChevronLeft`/`ChevronRight` for the arrows (and `Forward`, which R3.10 uses).

Notes for the owner:

- A plain wheel over a shelf scrolls the page because a horizontal `LazyRow` does not consume a vertical delta; the
  Shift handler is what makes the row scroll.
- The hover Play button is the 56 dp primary button, as the brief's first choice; on a 160 dp tile it is large. If it
  feels heavy on screen, a smaller accent variant is the alternative the brief names.
- In the offscreen scene a second wheel event after a plain one did not reach the shelf, so the two wheel behaviours are
  each asserted from a fresh scene.

### Tests

- `$T/ui/ShelfPointerTest.kt` (new, eight tests): Next pages by one screenful and Previous returns to 0; Previous starts
  disabled and Next ends disabled; a three-tile shelf that fits has neither arrow; reduced motion lands a whole
  screenful after one frame; hovering a song tile shows "Play Cinnamon Girl", the click dispatches `PlayTrack` and no
  `BrowseProvider`; a collection tile shows no Play button; a plain wheel scrolls the page and leaves the shelf; Shift
  +wheel scrolls the shelf and leaves the page.

### Gallery

`artifacts/desktop/gallery/step16/`: `Home-shelves` (twelve tiles, so both arrows show) and `Home-tile-hover` (one tile
hovered through `forcedHover`); the Home and feed route images were re-rendered too. Both were opened and checked.

### Lane

PASS_LOCAL (second run): compile PASS, unit PASS 1,286 tests / 256 suites with zero failures/skips, provider-jvm PASS;
source-drift PASS (no drift). That is one more suite and eight more tests than Step 15 (`ShelfPointerTest`). The first
run failed `NeverPlayUiTest.librarySettingsShowsOnlyCurrentAccountAndUndoUsesItsCapturedToken` with Compose's
"LayoutNode not found in RectList", which is a semantics-tree race under lane load; the class passed alone three times
and the rerun passed. No window, provider, account or audio path was used.

## Step 17 – R3.10 – Title bar Back and Forward

**Done 15 November 2026.** Visible history controls (PLAN 5.13, fixes F6).

- `$D/ui/shell/TitleBar.kt` – `TitleBarState` gains `canGoBack`/`canGoForward`, `CaptionAction` gains `Back`/`Forward`,
  and the row starts with `RiffIconButton(RiffIcons.Back,"Back",shortcut="Alt+Left",enabled=state.canGoBack)` and the
  Forward twin, drawn only when `!state.mini` and **before** the drag area, so a click on them is never a window drag.
  The route label stays after them.
- `$D/Main.kt` – fills the two flags from `hostSnapshot.canNavigateBack`/`canNavigateForward` and handles the actions with
  `NavigateBack`/`NavigateForward`.
- `$D/WindowsChrome.kt` – no change: `chromeHitTest` already tests the rectangle reported through `onCaptionBounds`,
  which now begins after Forward; it does not assume the caption area starts at x = 0.
- PLAN.md 5.13's evidence line records the buttons and stays unticked for the Snap/Win+Z owner screen check.

### Tests

- `$T/TitleBarSearchTest.kt` (one more test): with no history both buttons are drawn and disabled and a click on Back
  sends nothing; with `canGoBack` Back is enabled and sends `CaptionAction.Back` while Forward stays disabled; with
  `canGoForward` Forward sends `CaptionAction.Forward`; mini mode draws neither; the drag area's reported left edge is at
  or right of Forward's right edge.

### Gallery

`artifacts/desktop/gallery/step17/TitleBar-back-forward-1280x80-1.0.png`: Back enabled, Forward dimmed.

### Lane

PASS_LOCAL: compile PASS, unit PASS 1,287 tests / 256 suites with zero failures/skips, provider-jvm PASS; source-drift
PASS (no drift). One more test than Step 16 (`TitleBarSearchTest`). No window, provider, account or audio path was used.

## Step 18 – R3.11 – Design lint

**Done 15 November 2026.** The lint covers the kit and `copy(alpha = …)` expressions, and the tree is clean (fixes V5).

### The lint

- `$T/DesignLintTest.kt` – `ui/kit/` is scanned now; only `ui/theme/` keeps literals. Two rules were added:
  `alphaExpression` (a float anywhere in a `copy(alpha = …)` argument, including a nested `if(x).16f else .08f`) and
  `positionalAlpha` (`copy(.5f)`). Exactly 0f, 0.0f, 1f and 1.0f are exempt through a trailing lookbehind. The brief's
  sample expression needed the argument pattern to allow one level of parentheses (`if(x)`), otherwise the first `)`
  stopped the match; `scanned(path)` is the one skip rule, so the self-test can assert that `ui/kit` is linted and
  `ui/theme` is not.
- The budget file is still `{}`.

### What it found and how it was cleared

108 literals in 11 files, all replaced with existing tokens or named ones:

| File | Count |
|---|---|
| `ui/kit/ScreenComponents.kt` | 69 |
| `ui/kit/RiffList.kt` | 11 |
| `ui/kit/RiffContextMenu.kt` | 8 |
| `ui/kit/RiffShortcutHelp.kt` | 6 |
| `ui/kit/RiffTooltip.kt` | 3 |
| `ui/kit/RiffDragAndDrop.kt` | 3 |
| `ui/kit/RiffGlassPanel.kt` | 2 |
| `ui/kit/RiffInteraction.kt` | 1 |
| `DesktopEncore.kt` | 2 |
| `DesktopGlass.kt` | 2 |
| `CanonicalEqualizerPanel.kt` | 1 |

New `RiffDesktop` tokens: `tileArtwork`, `artistTileWidth`, `artistTileArtwork`, `listArtworkGap`, `menuMinimumWidth`,
`menuMaximumWidth`, `shortcutHelpWidth`, `shortcutHelpMaxHeight`, `dropTargetMaximumWidth`, `scrollbarMinimumLength`,
`scrollbarThumbRadius`, `chipRadius`. New `RiffOpacity` tokens: `panelScrim=.38`, `equalizerGridOn=.55`,
`equalizerGridOff=.25`, `glassFrostTint=.10`, `glassTintFloor=.12`, `storyRingFade=.12`, `storyRingFloor=.20`.
Everything else reused `RiffSpace` (`item`, `tight`, `block`, `rowGap`, `rowPad`, `chipGap`, `touch`, `listRow`,
`section`), `RiffRadius` (`artwork`, `card`), and `RiffDesktop`/`RiffOpacity` values already there
(`shelfRowHeight`, `hairline`, `controlRadius`, `smallRadius`, `detailGap`, `card`, `hover`, `border`, `quiet`,
`photoScrim`, `loaded`, `strong`, `half`, `zero`).

Near-duplicates for the owner (one token per value, not merged):

- 0.12 is `selectionWash`, `glassTintFloor` and `storyRingFade`: the same number for a wash, a glass tint floor and a
  story-ring step. They could become one token if the owner prefers one name.
- 0.10 is `hover` and `glassFrostTint`: the frost's tint step happens to equal the icon hover wash.
- 0.55 is `equalizerGridOn` and `deckPeek`; 0.25 is `equalizerGridOff` and `frost`. Equalizer dot alphas got their own
  names so a future change to the deck's peek or the frost does not move the equalizer.
- 0.65f (`Stroke(.65f * density)` in `DesktopGlass`) stays a stroke-width multiplier, not an alpha, so the new rules do
  not apply and it was left as is.

### Gallery

Re-rendered to `artifacts/desktop/gallery/step18/` and compared with Step 17 by SHA-256: **265 of 265 PNGs identical**, so
no value moved. Spot-checked `Kit-Controls`, `Settings-Appearance`, `Library-Songs` and `Home-shelves`.

### Lane

PASS_LOCAL: compile PASS, unit PASS 1,287 tests / 256 suites with zero failures/skips, provider-jvm PASS; source-drift
PASS (no drift). The test count is unchanged from Step 17: this step changed rules and literals, not cases.

## Step 19 – R3.22 – Kyant Backdrop dependency and spike

**Owner gate passed 15 November 2026.** The owner approved the two Kyant artifacts after asking whether the online fetch
costs money, and separately approved `org.jetbrains:annotations` moving from 23.0.0 to 26.1.0 (it is backdrop's declared
dependency, previously reported per the brief's "new transitive" rule).

### Part 2 – pinned

- `desktop/build.gradle.kts` – `implementation("io.github.kyant0:backdrop-desktop:2.0.1")`.
- `gradle/verification-metadata.xml` – four components added from the dry run, then nine more once the test configuration
  showed it also verifies the versions backdrop *requests* (`1.12.0`/`skiko 0.150.1` module metadata). The resolved graph
  itself is unchanged: `:desktop:dependencies` shows `1.12.0 -> 1.12.2` and `skiko 0.150.2` in every configuration, and
  the main compile passed offline with only the first four. Thirteen components in total:

| Component | Files | SHA-256 |
|---|---|---|
| `io.github.kyant0:backdrop-desktop:2.0.1` | module, jar | jar `54722564bdf58ecf8e2c853e2a7ffd9673fae273fc7d62c6e5d1700087676bda` |
| `io.github.kyant0:shapes:1.2.1` | module | module `e3cc2888191cd50475b9347b7739ca3030d041e1d6bfd05bdc6bc48148e121da` |
| `io.github.kyant0:shapes-desktop:1.2.1` | module, jar | jar `167a6a13a3e6a5593dec05ab7c66accec516dce189ead3f974837cda7dfa672b` |
| `org.jetbrains:annotations:26.1.0` | module, jar | jar `ebc7aec252ed0c7d2d04c039d7f00e69f7b86b1f493c741d67b3ef31b986b054` |
| `org.jetbrains.compose.foundation:foundation` and `foundation-desktop` 1.12.0 | module metadata | from the dry run |
| `org.jetbrains.compose.ui:ui`, `ui-desktop`, `ui-graphics`, `ui-graphics-desktop`, `ui-unit`, `ui-unit-desktop` 1.12.0 | module metadata | from the dry run |
| `org.jetbrains.skiko:skiko:0.150.1` | module metadata | from the dry run |

- `:desktop:compileKotlin --offline` passes after the pin, so nothing else needs the network.
- The POM's Compose requirement is `1.12.0`; this project resolves `1.12.2`, so the requirement is satisfied and nothing
  is downgraded.
- `licenses/KYANT-BACKDROP-APACHE-2.0.txt` (the Apache-2.0 text, headed "Backdrop 2.0.1 and Shapes 1.2.1 … Copyright
  2025 Kyant", read from the library's LICENSE), added to `copyFontLicense` so it ships in `META-INF/licenses`.
- `docs/desktop/sbom.md` – one row each for Backdrop 2.0.1 and Shapes 1.2.1 with their hashes and licence.
- `docs/privacy.md` – a line saying the libraries run offline with no requests, accounts or telemetry.
- `PLAN.md` D18 and the R3.22 audit row record the owner's yes.

### Part 3 – the spike

- `$D/ui/glass/KyantGlass.kt` (new) – ported from `kyant-phase6` `RiffKyantGlass.kt`/`RiffKyantBackdrop.kt`: `KyantLook`
  (`HEIGHT_PER=16`, `AMOUNT_PER=32`, `BLUR_BASE=2`, `FROST_RANGE=24`, from the phone's `KyantProof`), `kyantGlassLook`
  and `kyantProofLens` unchanged, `Modifier.kyantBackdropSource`, `Modifier.kyantGlass` (vibrancy, blur, lens with the
  colour fringe unless the quality is Frost, `Highlight.Default`), and `LocalKyantGlass` (false; only the gallery sets
  it). Solid returns the untouched modifier so the caller keeps Riff's fallback. The phone's software-canvas probe is
  left out for the spike, as the brief says; Step 23 decides.
- `$D/DesktopGlass.kt` – `RiffBackdrop` gains `kyant: LayerBackdrop?` and `kyantReaders`; `rememberRiffBackdrop` creates
  Kyant's layer beside Riff's graphics layer.
- `$D/ui/theme/ShellBackdrop.kt` – the shell's source node records Kyant's layer too
  (`.kyantBackdropSource(backdrop)`), only while a Kyant piece reads it.
- `$D/DesktopDock.kt` – the dock's panel is `kyantGlass` when the gallery's `LocalKyantGlass` is on and the quality is
  not Solid, otherwise today's `riffGlassPanel()`. Nothing else in the app selects it.
- Gallery: `Shell` takes a `kyant` flag; `Dock-Kyant-Full`, `Dock-Kyant-Frost` and `Dock-Kyant-Solid` render at
  1280x800 over the Bright, Dark and White cover colours the `Cover-*` images use (Full over Bright for contrast, Frost
  over Dark for its veil, Solid over White for the fallback), with the Queue inspector as the `Cover-*` images have.

### Tests

- `$T/ui/KyantGlassLookTest.kt` (new, five tests): the phone's `KyantProofTest` and the glass-look test, ported –
  defaults (1.5, frosted, 0.10 → 24 dp height, 48 dp amount, 4.4 dp blur), the phone's 0 % case, NaN/infinity, clamping
  above 1.5 and below 0, and the lens clamped to a small piece (including by width).
- `$T/ui/KyantSpikeTimingTest.kt` (new, `@Ignore`d after recording): 120 frames of the dock at 1280x800 with each glass
  after 10 warm-up frames.

**Timings** (software raster in `ImageComposeScene`, dock only, one run on this laptop on 15 November 2026; not a gate):

| Glass | Median | p95 |
|---|---|---|
| Riff's own | 47.6 ms | 72.7 ms |
| Kyant | 49.7 ms | 68.4 ms |

- `docs/desktop/ported-files-pending-0.40.0.json` – two entries, `KyantGlass.kt` ← `RiffKyantGlass.kt` and
  `RiffKyantBackdrop.kt`, both at `840fe5dfe7e922f7c1800eddc75c2022620f8e4c`; the parity register's coverage run passes
  (290 Android files, zero missing rows).

### What the images show (1280x800, opened and compared)

- `Dock-Kyant-Full` (Full, Bright cover): the dock is visibly warmer and lighter than Riff's glass on the same cover –
  a patch inside the panel averages RGB 45/33/12 against 36/31/24 for `Cover-Bright-Full` – so Kyant's vibrancy is
  reading the page. The top edge is about twice as bright as the old panel's (average luminance 130.7 against 70.3 at
  y = 712), so the lens edge and Kyant's highlight draw in the software gallery. No colour fringe is resolvable at this
  scale; it is enabled, and Step 23 should check it at 150 % on screen.
- `Dock-Kyant-Frost` (Frost, Dark cover): a cooler, bluer veil than the old glass (RGB 22/25/37 against 30/29/34), with
  no lens, as designed for Frost.
- `Dock-Kyant-Solid` (Solid, White cover): Riff's own opaque dark panel, unchanged by the switch, which is what the
  brief asks for Solid.
- Nothing is blank or black: the offscreen path can draw Kyant's glass, so no GPU-surface problem to report.

### Lane

PASS_LOCAL: compile PASS, unit PASS 1,293 tests / 258 suites, zero failures and **one** skip (`KyantSpikeTimingTest`,
ignored by design after recording), provider-jvm PASS; source-drift PASS (no drift). Two more suites than Step 18
(`KyantGlassLookTest` and the ignored timing test). No window, provider, account or audio path was used.

### Held for the owner

The owner's look review is the gate before Step 20 (decision O2, "spike first"): see
[unfinished-acceptance.md](unfinished-acceptance.md) and the images named above. Nothing else is waiting.
















