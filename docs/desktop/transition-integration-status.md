# Transition eligibility and acquired analysis · R2.30 / PLAN 7.12

**Done headlessly, 14 November 2026.** Every R2.30 Done when item is verified; final post-approval desktop lane passes. Local commit follows this final documentation update. Owner assigned Step 30 after R2.29. No numbered brief exists after Step 28: PLAN 7.12 and the R2.10 integration ledger define scope/Done when. Read the shared briefs README, worktree AGENTS.md, PLAN, source audit, full Android Crossfade/AudioTransitionCoordinator/SmartTransition/TrackAnalysis/AnalysisStore and eligibility tests at e0cc3f603bf5cc81d49e5fe3f024c95b1ba47dd4; checked current desktop counterparts before implementation. No Android files changed; no R2.31 or Phase 3 started.

## Behavior

Android start/preparation predicates are copied: duration at least twice the selected fade plus 10 seconds; remaining time between min(1.5 seconds, half the fade) and the fade; preparation at most 30 seconds earlier. Repeat-one, every active sleep mode, live/video/episode/unsupported source flags suppress overlaps on either side. Repeat-one, sleep or newly ineligible source facts cancel an active overlap through existing 5 ms level ramps without resetting output or epoch. Cancelling replaces the consumed overlap deck with the ordinary next entry, so natural handoff/repeat/sleep semantics remain intact. Mode and length edits wait for handoff; a discovered mode-change renderer switch is fixed by deferring mode too. One shared-clock mixer replaces Android’s duplicate-outgoing AudioTrack alignment, which remains inapplicable.

Real album-page indices and bounded trackNumber metadata survive provider caches, SQLite schema 15/migration 14, scanner/probe, session, host and protocol 2.23. Playlist/queue ordinals never supply album order. Unknown refreshes preserve known facts. The approved native reader appends FFmpeg’s existing track tag after title/artist/album and keeps their existing format/stream fallback, UTF-8 and size validation. `07/12` becomes 7; absent/invalid/out-of-range numbers remain unknown. Decoder facts fill missing hints and survive later lyrics/genre refreshes without a number. Consecutive album tracks and classical music keep plain blending under existing Smart policy.

Sparse Smart reads only immutable acquired head/tail byte copies. Head coverage estimates 39.5 encoded seconds for 30 seconds of PCM, at least 256 KiB; tail retains a 3-second reserve, 10-second minimum and 45-second cap. Local-file tails remain 64 seconds. Missing ranges throw; analysis has no provider opener and cannot fetch holes. Disk hydration verifies already-stored blocks only. Copies and disk hydration use separate interruptible file channels, so cancellation cannot close playback’s channel. Tempo and worker/account wrappers preserve the snapshot APIs.

A single low-priority worker with eight queued optional jobs primes verified completed downloads, including recovery, when Smart/Automix or end-silence policy needs it and Windows battery saver is off. Policy/power are rechecked. Unstarted jobs acquire no leases; started jobs hold the existing deletion lease. Pair analysis supersedes optional queued work. Analysis never starts a download. Hash/attribute/duration/window bounds and cancellation/generation checks reject changed or late results.

Smart never loads the beat model, reads a beat-free light view and cannot overwrite learned envelopes. Automix opens the existing bundled model lazily and labels a result learned only when actual model beats were used, with light fallback otherwise. A kind-checked fingerprint invalidates older desktop entries that could label onset fallback as learned after a successful model call. RAN1 versions 1/light and 2/model remain unchanged; old files age out under the 3,000-part cap. Full-file key suffixes still support DJ tempo reuse. Host and worker publish bounded envelope files under a cross-process lock, unique atomic staging and cancellation checks.

Sparse intro repositioning runs off the render thread, with B excluded during seek. Late/superseded plans restore its ordinary start; worker completions cannot be dropped while exclusion is active. Retired/close-racing decks reject seeks immediately. The loaded lane also exposed a Sing completion/shutdown deadlock with an inline host executor; completion posting now crosses a nonblocking coroutine boundary. A held-actor regression proves the posting worker returns while the actor is blocked and rejects late delivery after close.

## Native approval and scope

Automatic approval review initially rejected the C++ edit because it required separate native-change approval; that command did not execute. The owner then explicitly approved the documented metadata-only change on 14 November. Applied exactly two changed C++ lines: array length 3→4; append `track` and iterate four keys. No native mixer/decoder algorithm, new SDK/library/host or download. [Approved proposal/decision](transition-native-metadata-proposal.md).

Native source SHA-256: 79bdfe655d3e7c3182fe4eff4e47ccfffac0bf3bda81b70638482b69e73a9cf6. Rebuilt riff_audio.dll SHA-256: 4bd091eef6f4a7b836a2ccfb80e8e10a7c2f403254c21d17daa791780a849c74. Existing pinned FFmpeg/SoundTouch/JNA/ONNX components remain. No window, WASAPI output, speaker sound, credential/account operation or native audio/background/endpoint task was used.

## Verification and receipts

All receipts are ignored under artifacts/desktop/r2-30-transitions.

- **359 focused cases / 69 suites PASS**, zero failures/skips, combining broad runs and targeted reruns; focused-composite.json and approved-native-counts.json. Final post-approval selection and actual native rebuild: approved-native-focused.log.
- **13 decode-only codec tests / two suites PASS**, zero failures/errors/skips. Includes seven real FLAC track-tag variants, exact original metadata slots, actual worker probe/mixer album order after missing-tag refresh, 20 codec variants, damaged-source handling/export and actual SoundTouch pitch overlap. The old six-second pitch-pair fixture could no longer blend under the new short-track gate; it now uses eligible 20-second sources, starts near their end and requires a secondary-overlap anchor rather than merely a handoff. All native handles/tempo processors close; no output endpoint.
- **Two real sparse probes PASS**, both rerun after the kind-checked fingerprint change. Ready input is a faststart/audio-only packet copy of the owner’s AAC recording: 351,108 ms, 450 tail blocks starting at 306,108 ms and 300 head blocks. Original artwork-bearing M4A safely refuses sparse open because initialization needs missing bytes. No gap fill, model, provider/full-file analysis open, output/window or leaked handle. Source hashes: AAC copy c03308a61578461444b322494b724e24b62763c3997807d0c1d599cc5e4fc519; original 7d2315b843a7f287741fd57e557eb58b3e4f4ffe4a8e2acabe6f9706cb10f29f. These are actual audio packets, not synthesized/re-encoded samples.
- First full lane (artifacts/quality/lanes/desktop-20261114T124615Z): compile/provider-jvm PASS, unit FAIL 1,139/1,144. Five failures passed isolated but were not waived: three timer-dependent partial-write sink/EOF cases, sparse periodic-anchor sampling, and Sing inline-executor shutdown. Corrected deterministic fixtures and a held-actor regression resolve them.
- Pre-native-approval final-desktop-lane: **PASS_LOCAL, 1,146 tests / 229 suites**, zero failures/skips, compile/unit/provider-jvm PASS. Final post-approval lane: **PASS_LOCAL, 1,147 tests / 229 suites**, zero failures/skips; compile/unit/provider-jvm PASS. Receipts: approved-native-desktop-lane/lane-summary.json, desktop-unit.json and desktop-lane-approved.log. Both real sparse probes also pass against the rebuilt approved native DLL (approved-native-ready-probe.log, approved-native-refusal-probe.log). No README flake waiver used.
- Warmed renderer/span allocation counters pass with zero steady component allocations. This is not full-mixer JFR, recorded timing, an eight-hour soak or audible acceptance.

Old migration fixtures created the current schema then only lowered user_version. They now remove the new columns when simulating old schemas; real production migration remains strict. Dedicated schema-14→15, reopen and integrity coverage passes. Repeat-one expectations now assert cancellation. Mid-fade level/jump fixtures use eligible 40-second tracks for a 12-second fade, preserving exact PCM assertions. The short-track/end-silence case checks its exact entry frame and absence of overlap, not a periodic callback’s wall time. Database-backed presentation fixtures preserve valid source paths, and redundant sleep-Off replay no longer invalidates a restored incoming presentation. Envelope tests select `.env` files independently of the stable publication lock. Partial-write fixtures use controlled presentation progress instead of Windows timer-sensitive one-millisecond sleeps; EOF waits for the fully presented original duration. Sparse tests wait for seek exclusion to clear, advance in bounded hardware-clock steps and pause to sample the overlap, preserving exact incoming source offsets.

## Documents and held owner acceptance

Rule 9: PLAN 7.12, recovery row, four adapted parity rows, capability matrix, source audit, source watches, briefs README, documentation index, privacy, SBOM and unfinished acceptance agree. PLAN records Android’s actual short/late/preparation constants and corrects Task 2.4’s historical repeat-one deferral rule. Coverage: 290 Android files, zero missing; four R2.30 rows close, leaving 71 unfinished rows elsewhere. Source watches: 352 pairs, only the two pre-existing ArtworkMath/DesignTokens/RiffApp drift advisories.

**Owner checks still held:** R1.13; real screen/keyboard/DPI; hear eligible Plain/Smart/Automix, album-in-order/classical behavior, cancellation, mode/length edits, cache/download transitions and lyric/history continuity. nativeAudioTest, nativeBackgroundTest, endpoint tasks, recorded/loopback timing, full-mixer JFR and soak remain separate. No owner decision remains for this step. Stop after R2.30; do not start R2.31 or Phase 3.

## File ledger

One line per changed file relative to this worktree; generated evidence/audio is ignored. The local commit is reported in the completion response.

- `PLAN.md` â€” Record exact Android predicates, active-plan policy and full R2.30 implementation/verification.
- `desktop-data/src/main/kotlin/com/musicglass/data/Models.kt` â€” Add track number/live/video fields to durable TrackRecord.
- `desktop-data/src/main/kotlin/com/musicglass/data/SqliteLibraryRepository.kt` â€” Migrate to schema 15 and preserve known bounded track/eligibility facts on refresh.
- `desktop-data/src/main/sqldelight/com/musicglass/data/14.sqm` â€” Migrate schema 14 track rows to safe unknown/default transition facts.
- `desktop-data/src/main/sqldelight/com/musicglass/data/Library.sq` â€” Add constrained nullable track number and live/video columns.
- `desktop-data/src/test/kotlin/com/musicglass/data/AccountPlaylistCopyTest.kt` â€” Keep migration/current-version assertions accurate at schema 15; remove new facts only in simulated legacy fixtures.
- `desktop-data/src/test/kotlin/com/musicglass/data/AndroidBackupImporterTest.kt` â€” Keep migration/current-version assertions accurate at schema 15; remove new facts only in simulated legacy fixtures.
- `desktop-data/src/test/kotlin/com/musicglass/data/DownloadRepositoryTest.kt` â€” Keep migration/current-version assertions accurate at schema 15; remove new facts only in simulated legacy fixtures.
- `desktop-data/src/test/kotlin/com/musicglass/data/HistoryAuthorityTest.kt` â€” Keep migration/current-version assertions accurate at schema 15; remove new facts only in simulated legacy fixtures.
- `desktop-data/src/test/kotlin/com/musicglass/data/LibraryIntegrationTest.kt` â€” Keep migration/current-version assertions accurate at schema 15; remove new facts only in simulated legacy fixtures.
- `desktop-data/src/test/kotlin/com/musicglass/data/NeverPlayRepositoryTest.kt` â€” Keep migration/current-version assertions accurate at schema 15; remove new facts only in simulated legacy fixtures.
- `desktop-data/src/test/kotlin/com/musicglass/data/PlaylistImportsTest.kt` â€” Keep migration/current-version assertions accurate at schema 15; remove new facts only in simulated legacy fixtures.
- `desktop-data/src/test/kotlin/com/musicglass/data/ProviderLibraryCacheTest.kt` â€” Keep migration/current-version assertions accurate at schema 15; remove new facts only in simulated legacy fixtures.
- `desktop-data/src/test/kotlin/com/musicglass/data/ScrobbleRepositoryTest.kt` â€” Keep migration/current-version assertions accurate at schema 15; remove new facts only in simulated legacy fixtures.
- `desktop-data/src/test/kotlin/com/musicglass/data/TransitionFactsMigrationTest.kt` â€” Verify real schema-14 migration, metadata persistence, reopen and database integrity.
- `desktop-data/src/test/kotlin/com/musicglass/data/TransitionLegacyFixture.kt` â€” Remove new columns only when tests deliberately recreate an older schema.
- `desktop/build.gradle.kts` â€” Add the explicit local decode-only sparse transition probe task.
- `desktop/src/main/kotlin/com/musicglass/desktop/AudioContract.kt` â€” Advance protocol to 2.23 for bounded live/video/source eligibility facts.
- `desktop/src/main/kotlin/com/musicglass/desktop/AudioIpcTransport.kt` â€” Round-trip the added source eligibility flags after vocal ranges.
- `desktop/src/main/kotlin/com/musicglass/desktop/BufferedAudioDeck.kt` â€” Expose acquired head snapshots and reject close-racing seeks without waiting on a retired worker.
- `desktop/src/main/kotlin/com/musicglass/desktop/CachedByteSource.kt` â€” Acquire immutable head/tail snapshots and hydrate only verified disk blocks with independent cancellable file channels.
- `desktop/src/main/kotlin/com/musicglass/desktop/CatalogBrowserStage.kt` â€” Carry provider music-video and album track facts into SongItem.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopAudioRuntime.kt` â€” Include reported optional track number in the local media probe result.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopCatalogParser.kt` â€” Read explicit track facts and use renderer indices only in known album context.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopDownloads.kt` â€” Notify verified completion/recovery through a lazy existing deletion-lease factory.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopDualDeckMixer.kt` â€” Apply Android eligibility, preserve active mode/length, cancel prohibited overlaps smoothly and install sparse plans off the render path.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopLibraryController.kt` â€” Preserve track/live/video facts through library model adapters.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopProvider.kt` â€” Identify actual album pages when parsing album-order metadata.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopSessionRepository.kt` â€” Persist and validate optional track numbers and video flags.
- `desktop/src/main/kotlin/com/musicglass/desktop/LibraryScanner.kt` â€” Carry reported bounded track number from probe into local library records.
- `desktop/src/main/kotlin/com/musicglass/desktop/NativeAudio.kt` â€” Expose acquired heads and parse the approved fourth native metadata slot with bounded optional track numbers.
- `desktop/src/main/kotlin/com/musicglass/desktop/TempoDecoder.kt` â€” Preserve analysis snapshot APIs and track metadata through tempo processing.
- `desktop/src/main/kotlin/com/musicglass/desktop/WorkerMusicSessions.kt` â€” Fence acquired head snapshots with the current worker account token.
- `desktop/src/main/kotlin/com/musicglass/desktop/WorkspaceModels.kt` â€” Add optional track number/video fields to song identity and copies.
- `desktop/src/main/kotlin/com/musicglass/desktop/audio/CachedTailByteSource.kt` â€” Bound acquired head/tail coverage, immutable copies and content fingerprints; reject holes.
- `desktop/src/main/kotlin/com/musicglass/desktop/automix/AnalysisFileLease.kt` â€” Release a borrowed download deletion lease after the last retained reference closes.
- `desktop/src/main/kotlin/com/musicglass/desktop/automix/AnalysisStore.kt` â€” Preserve learned envelopes during light writes and serialize atomic publication across host/worker processes.
- `desktop/src/main/kotlin/com/musicglass/desktop/automix/DesktopAutomixAnalysis.kt` â€” Analyse acquired sparse/local inputs, prime completed downloads and fence model/light/cache/cancellation/source changes.
- `desktop/src/main/kotlin/com/musicglass/desktop/automix/DownloadAnalysis.kt` â€” Gate optional post-download priming on policy and Windows battery saver.
- `desktop/src/main/kotlin/com/musicglass/desktop/automix/SmartTransition.kt` â€” Expose whether the envelope actually used model beats without changing planner arithmetic.
- `desktop/src/main/kotlin/com/musicglass/desktop/automix/TransitionHints.kt` â€” Define copied Android start/preparation predicates and complete bounded eligibility facts.
- `desktop/src/main/kotlin/com/musicglass/desktop/catalog/HomeFeedPolicy.kt` â€” Preserve video and track metadata through public feed/pin cache serialization.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/HostContext.kt` â€” Pass production facts to prepared sources and own policy-gated download priming lifecycle.
- `desktop/src/test/kotlin/com/musicglass/desktop/AcquiredSmartAnalysisTest.kt` â€” Verify strict sparse analysis, priming reuse/power policy, model/light preservation, cancellation and changed-source refusal.
- `desktop/src/test/kotlin/com/musicglass/desktop/AllSilenceMixerTest.kt` â€” Use an eligible overlap fixture, await final stopped anchors and reject protocol 2.22.
- `desktop/src/test/kotlin/com/musicglass/desktop/AnalysisSnapshotContractTest.kt` â€” Check no-fetch acquired head/tail coverage, persistent block hydration and cancellation safety.
- `desktop/src/test/kotlin/com/musicglass/desktop/DjAnalysisTest.kt` â€” Select the actual envelope alongside the stable publication lock file.
- `desktop/src/test/kotlin/com/musicglass/desktop/DownloadExportLeaseTest.kt` â€” Check recovered completion notification, no provider open and analysis lease protection during removal.
- `desktop/src/test/kotlin/com/musicglass/desktop/PhaseOneProtocolSafetyTest.kt` â€” Update exact current/previous protocol handshake expectations.
- `desktop/src/test/kotlin/com/musicglass/desktop/PresentedPlaybackHostTest.kt` â€” Use valid stored source paths and align repeat-one expectations while retaining presentation/restart/lyrics assertions.
- `desktop/src/test/kotlin/com/musicglass/desktop/QueuePatchContractTest.kt` â€” Align repeat-one cancellation and use eligible long tracks for exact mid-blend level/jump coverage.
- `desktop/src/test/kotlin/com/musicglass/desktop/RouteContractTest.kt` â€” Update exact current protocol identity.
- `desktop/src/test/kotlin/com/musicglass/desktop/SilenceMixerContractTest.kt` â€” Exercise short-track gapless audible-cut behavior and eligible immutable plain fades.
- `desktop/src/test/kotlin/com/musicglass/desktop/SingIntegrationTest.kt` â€” Update exact current protocol identity.
- `desktop/src/test/kotlin/com/musicglass/desktop/TransitionAnalysisProbe.kt` â€” Decode owner-supplied local AAC snapshots without output and assert real sparse success/refusal plus zero handles.
- `desktop/src/test/kotlin/com/musicglass/desktop/TransitionEligibilityTest.kt` â€” Copy Android start/preparation cases and exercise the complete eligibility matrix.
- `desktop/src/test/kotlin/com/musicglass/desktop/TransitionFactsContractTest.kt` â€” Round-trip all new eligibility booleans through the real worker wire format.
- `desktop/src/test/kotlin/com/musicglass/desktop/TransitionMixerPolicyTest.kt` â€” Exercise real mixer eligibility, active sleep cancellation and immutable mode/length with memory output.
- `desktop/src/test/kotlin/com/musicglass/desktop/TransitionSourceFactsTest.kt` â€” Verify provider/session/SQLite/host/wire album facts and the fake native probe contract.
- `desktop/src/test/kotlin/com/musicglass/desktop/automix/AnalysisCacheValidationTest.kt` â€” Select envelope files independently of the new stable cache lock.
- `docs/desktop/audio-lyrics-source-audit-2026-11-12.md` â€” Close the transition/analysis source gaps while retaining R1.13 acceptance.
- `docs/desktop/capability-matrix.md` â€” Describe completed transition capability and retained owner acceptance gates.
- `docs/desktop/parity-register.md` â€” Close four transition/analysis implementation rows with source and headless evidence.
- `docs/desktop/phase2-briefs/README.md` â€” Document schema 15 and the assigned R2.30 scope/gates.
- `docs/desktop/ported-files.json` â€” Watch new/reviewed Android-to-desktop transition ports at the source commit read.
- `docs/desktop/recovery-audit-2026-11-11.md` â€” Record R2.30 implementation, verification and remaining owner acceptance.
- `docs/desktop/sbom.md` â€” Record reuse of existing components and the approved metadata-only native source/binary hashes.
- `docs/desktop/transition-integration-status.md` â€” Record scope, behavior, failures/corrections, native approval, receipts and the complete file ledger.
- `docs/desktop/transition-native-metadata-proposal.md` â€” Record the exact approved C++ track-tag change and decode-only verification scope.
- `docs/desktop/unfinished-acceptance.md` â€” Record resolved native approval and still-held owner screen/listening/hardware checks.
- `docs/privacy.md` â€” Document local acquired-only analysis, optional priming and metadata storage without new transfers.

- `desktop/src/test/kotlin/com/musicglass/desktop/TransitionSparseMixerTest.kt` — Exercise actual sparse-plan intro seeking and superseded-plan restoration through the mixer with a held memory output; reject seeks on retired decks immediately.

- `docs/README.md` — Index transition integration progress and the pending native metadata proposal.

- `desktop/src/main/kotlin/com/musicglass/desktop/host/SingController.kt` — Post worker completions without waiting on an inline host actor, preventing shutdown/guard deadlock exposed by the full lane.

- `native/riff-audio/riff_audio.cpp` — Append FFmpeg’s existing track tag as slot four, preserving title/artist/album slots and validation.
- `desktop/src/test/kotlin/com/musicglass/desktop/CodecAcceptanceTest.kt` — Verify seven real tag variants, probe/mixer album facts across refresh, and an eligible actual native-pitch overlap in memory.
