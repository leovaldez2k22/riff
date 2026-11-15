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


