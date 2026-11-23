# Riff Engineering and Product Audit

Date: 10 November 2026  
Source revision observed during the audit: `caef2e9`  
Scope: Android 12 / API 31+, Riff and Riff+, performance, playback reliability, state management, and UI/UX.

This report packages the read-only codebase audit. No application code was changed. No new builds, tests, device benchmarks, account mutations, or playback experiments were run for the audit. Creating this report is the only requested repository change.

References identify the lines inspected during the audit and may move in later commits. Links are relative to the repository root for portability.

## Evidence and priority conventions

- **Code finding:** implementation/data flow visible in source; the symptom was not necessarily reproduced on a device.
- **Performance candidate:** avoidable work or retention is identifiable, but its contribution has not been measured in this audit.
- **Existing measurement:** a result from earlier repository verification, with its own source and limitations.
- **P0:** recommended first engineering batch, not a claim that every item is a reproduced crash or release blocker.
- **P1:** rendering, interaction, and further performance work after the first correctness/playback fixes.

The active implementation/edition plans remain authoritative. This does not reopen Android 11, the reverted codec experiment, or Automix beat-matching beyond its timing gate. Publication, pushes, and real-account writes retain their owner gates.

## 1. Executive health summary

Riff has a solid foundation. The service owns playback; queue commands carry ordering and account-generation checks; recovery is bounded; stream addresses refresh below the byte cache. Position updates are separated from metadata state in [PlaybackGateway.kt:301](app/src/main/java/com/musicglass/personal/PlaybackGateway.kt#L301), avoiding the obvious whole-shell recomposition every 500 ms.

The three strongest systemic bottlenecks are:

1. **Playback events trigger excessive secondary work.** Crossfade gain changes can drive snapshot saves and queue reconstruction at animation frequency.
2. **Time-sensitive audio paths perform avoidable computation/file access.** EQ headroom calculation, instrumental mapping, and download validation compete with playback.
3. **Cache contracts are inconsistent.** Some lack completeness, ownership, or release semantics, causing partial collections to appear complete, stale account data, and retained stream resources.

The verification log records approximately **13-16% missed frame deadlines** on the reference phone. These are historical measurements, not results from this audit; the findings do not establish each path's contribution. The same log records a cold-start rerun with profile p95 of 2,012 ms against 2,000 ms, after explaining earlier approximately 30-second stalls as a harness/launcher interaction. The owner accepted the benchmark limitations. [Verification log:453](docs/feature-implementation-plan-0.30.0-2026-11-07.md#L453)

### Reconnaissance and ownership map

The repository has Android application/benchmark modules, not a desktop target. Desktop-oriented observations concern keyboards, tablets, and resizable Android windows.

| Area | Inspected architecture |
| --- | --- |
| Build/dependencies | `settings.gradle.kts`, `app/build.gradle.kts`, `gradle/libs.versions.toml`: one app plus `:benchmark`; Kotlin/Compose, Media3, Coil, Ktor/OkHttp, InnerTube extraction. Riff+ owns optional DSP/model implementations/dependencies. |
| Entry | `MainActivity.onCreate`: state preparation, Home prefetch, artwork configuration, Compose shell. [MainActivity.kt:10](app/src/main/java/com/musicglass/personal/MainActivity.kt#L10) |
| Process | `AppContainer`: runtime dependencies, provider, sessions, history, snapshots, process background state work. [AppContainer.kt:123](app/src/main/java/com/musicglass/personal/AppContainer.kt#L123) |
| UI | `RiffApp`: activity playback gateway/presentation; controller closes on disposal. Separate navigation, scenes, mini/full player, screen effects. [RiffApp.kt:105](app/src/main/java/com/musicglass/personal/RiffApp.kt#L105) |
| Service | ExoPlayer, MediaSession, queue, recovery, persistence, transitions, route handling, listening history. [MusicPlaybackService.kt:28](app/src/main/java/com/musicglass/personal/MusicPlaybackService.kt#L28) |
| Playback pipeline | Queue -> deferred source -> download/cache or resolution -> direct/SABR transport -> decoder -> edition DSP -> output. [PlaybackSources.kt:123](app/src/main/java/com/musicglass/personal/PlaybackSources.kt#L123) |
| Prefetch/transitions | Next-track lookup, Media3 preload configuration, separate outgoing-tail player. [PlaybackSources.kt:67](app/src/main/java/com/musicglass/personal/PlaybackSources.kt#L67), [Crossfade.kt:268](app/src/main/java/com/musicglass/personal/Crossfade.kt#L268) |
| Provider | Session/catalog/library/stream parts behind `YouTubeMusicProvider`; cipher work isolated in solver process. [ProviderStreamResolver.kt:48](app/src/main/java/com/musicglass/personal/ProviderStreamResolver.kt#L48) |
| Storage | SQLite history/snapshots with epochs/WAL, offline DB, per-owner bundles, byte cache/index, bounded memory caches. [LibraryState.kt:27](app/src/main/java/com/musicglass/personal/LibraryState.kt#L27), [OfflineMusicStore.kt:37](app/src/main/java/com/musicglass/personal/OfflineMusicStore.kt#L37), [MusicDiskCache.kt:9](app/src/main/java/com/musicglass/personal/MusicDiskCache.kt#L9) |
| Remote surfaces | Android Auto: `CarLibrary`/`CarBrowse`; Cast: `CastSync`/remote player. Additional ownership boundaries. |

### Strengths to preserve

- URL refresh below cache avoids lookups for cached bytes and checks representation before continuing offsets. [StreamUrlDataSource.kt:43](app/src/main/java/com/musicglass/personal/StreamUrlDataSource.kt#L43)
- Selected/next lookup, deduplication, and warmup exist. [PlaybackSources.kt:67](app/src/main/java/com/musicglass/personal/PlaybackSources.kt#L67), [ProviderStreamResolver.kt:122](app/src/main/java/com/musicglass/personal/ProviderStreamResolver.kt#L122)
- Network wake mode, audio focus, and becoming-noisy handling exist. [MusicPlaybackService.kt:224](app/src/main/java/com/musicglass/personal/MusicPlaybackService.kt#L224)
- Tail cleanup mutes/stops/releases effects and player. Retention findings concern auxiliary resources and obsolete work. [Crossfade.kt:492](app/src/main/java/com/musicglass/personal/Crossfade.kt#L492)
- Skeletons, deterministic catalog fallback, player morph, reduced motion, and large-screen panes exist.
- Automatic focus ducking on supported Android versions applies to active players of the app. No tail-specific focus request alone is not proof of a defect. [Android audio focus](https://developer.android.com/media/optimize/audio-focus)

## 2. Critical performance and playback fixes - P0

### P0.1 - Crossfade volume events fan out into persistence and queue work

**Evidence:** Code finding; performance magnitude unmeasured.

**Location:** `MusicPlaybackService.onEvents`, `MusicPlaybackGateway.listener/refresh`, `Crossfader.blend`.

- [Crossfade.kt:457](app/src/main/java/com/musicglass/personal/Crossfade.kt#L457) updates player volumes approximately every 16 ms during blends.
- [MusicPlaybackService.kt:241](app/src/main/java/com/musicglass/personal/MusicPlaybackService.kt#L241) handles every player event with `persistence.save`, widget updates, and lookahead checks.
- [PlaybackGateway.kt:141](app/src/main/java/com/musicglass/personal/PlaybackGateway.kt#L141) calls `refresh()` for every controller event; [line 295](app/src/main/java/com/musicglass/personal/PlaybackGateway.kt#L295) reconstructs the complete queue list.

**The problem:** Volume changes are player events. This can repeatedly capture snapshots and allocate queue lists during a blend despite unchanged queue contents. The writer skips superseded saves only when newer work overtakes them; it does not impose a write-rate limit.

**The fix:** Dispatch work by event category. Rebuild queues only for structural timeline changes. Save meaningful queue, seek, and transport changes plus the periodic checkpoint; exclude volume-only events. Keep gain envelopes independent of repository/UI metadata work.

**Expected impact:** Less main-thread allocation/database work while two decoders and DSP chains are active.

**Focused verification:** Compare snapshot writes and queue allocations during identical blends with small/large queues. Confirm edits, seeks, pause intent, and restoration still persist correctly.

### P0.2 - Remove expensive preparation from audio callbacks

**Evidence:** Code finding; underrun reduction requires device measurement.

**Location:** `PcmEqualizer.process`, `SingProcessor.usable`, deferred source preparation.

**The problem:**

- [EqualizerProcessor.kt:73](app/src/plus/java/com/musicglass/personal/EqualizerProcessor.kt#L73) builds lists and recalculates `preampFor()` every PCM buffer. This evaluates a 64-frequency response through [EqualizerCurve.kt:68](app/src/plus/java/com/musicglass/personal/EqualizerCurve.kt#L68), with transcendental calculations and temporary lists. Coefficients are recalculated after settings settle.
- [Sing.kt:363](app/src/plus/java/com/musicglass/personal/Sing.kt#L363) calls `SingStore.open()` from the processor. [Line 111](app/src/plus/java/com/musicglass/personal/Sing.kt#L111) opens a file, reads a header, maps PCM, and updates modification time.
- Deferred preparation runs on the playback looper at [DeferredProviderSource.kt:27](app/src/main/java/com/musicglass/personal/DeferredProviderSource.kt#L27). The download branch performs synchronous checks/reads at [PlaybackSources.kt:134](app/src/main/java/com/musicglass/personal/PlaybackSources.kt#L134), including marker/container validation.

**The fix:** Publish prepared immutable audio configuration/instrumental handles from workers. Compute EQ sections/headroom on configuration or sample-rate changes. Recalculate interpolated coefficients only while smoothing is active. Validate downloads on IO and return prepared results to the playback looper.

Preserve gain smoothing, format checks, and final validation.

**Expected impact:** Less avoidable time-sensitive work during EQ interaction, Sing activation, transitions, and storage contention.

**Focused verification:** Preserve numerical output/ramps; compare processing duration/allocations with settled EQ, dragged controls, crossfade, and cold instrumental files.

### P0.3 - A failed range read can masquerade as a completed song

**Evidence:** Error-path defect; final symptom depends on container/extractor behavior.

**Location:** `ChunkedStreamDataSource.read` and HTTP error capture.

[ChunkedStreamDataSource.kt:75](app/src/main/java/com/musicglass/personal/ChunkedStreamDataSource.kt#L75) retries empty ranges three times, then returns `RESULT_END_OF_INPUT` even with `left > 0`.

**The problem:** The source knows bytes remain but reports successful EOF. Playback can end early or produce a misleading parser failure rather than network recovery.

**The fix:** Throw `EOFException` or classified IO failure after bounded attempts, with no sensitive URL. Reserve normal EOF for exhausted requested content.

The existing test expects premature EOF; change that expectation. [ChunkedStreamDataSourceTest.kt:115](app/src/test/java/com/musicglass/personal/ChunkedStreamDataSourceTest.kt#L115)

Also bound [OkHttpStreamDataSource.kt:67](app/src/main/java/com/musicglass/personal/OkHttpStreamDataSource.kt#L67): `readBytes()` allocates until the server finishes sending its error body.

**Expected impact:** Reliable truncated-response recovery and bounded HTTP-error memory.

**Focused verification:** Distinguish real EOF from empty/truncated mid-song responses; preserve recovery position. Exercise oversized error bodies.

### P0.4 - A first-page cache entry can be mistaken for a complete playlist

**Evidence:** Cache-contract defect.

**Location:** `ProviderCatalogRepository.browseCatalog/completeCollection` and consumers.

[ProviderCatalogRepository.kt:175](app/src/main/java/com/musicglass/personal/ProviderCatalogRepository.kt#L175) caches one browse page under `collection:<id>`. [Line 187](app/src/main/java/com/musicglass/personal/ProviderCatalogRepository.kt#L187) uses the same key for fully paginated collections.

**The problem:** Android Auto can populate this cache through [CarBrowse.kt:39](app/src/main/java/com/musicglass/personal/CarBrowse.kt#L39). Phone `completeCollection()` can then return page one without following continuations.

The phone treats `page != null` as complete at [CatalogScreens.kt:221](app/src/main/java/com/musicglass/personal/CatalogScreens.kt#L221), enabling whole-collection actions on a partial list. Membership checking can miss a later-page song before adding it again. [PlaylistEditing.kt:53](app/src/main/java/com/musicglass/personal/PlaylistEditing.kt#L53)

**The fix:** Separate first-page/complete keys or cache typed completeness. Complete must explicitly mean pagination finished without truncation; non-null is insufficient.

**Expected impact:** Correct full-playlist queues, downloads, and membership checks.

**Focused verification:** Browse page one in the car, then open/play/download/check membership on the phone for the same multi-page playlist.

### P0.5 - Account switching does not invalidate every playback surface

**Evidence:** Ownership-boundary finding; receiver behavior needs a controlled Cast trial.

**Location:** `CarLibrary.folderOf`, service account-switch quiescence, `CastSync`.

[CarLibrary.kt:97](app/src/main/java/com/musicglass/personal/CarLibrary.kt#L97) caches folders solely by ID. Entries remain valid for five minutes; failed reloads fall back to old folders without an age limit.

**The problem:** The service survives account changes but the car cache has no owner key/invalidation hook. Account B can receive account A's cached library/download/recent results.

Separately, [MusicPlaybackService.kt:535](app/src/main/java/com/musicglass/personal/MusicPlaybackService.kt#L535) quiesces `mainPlayer`, while Cast lives on the remote player managed by [CastSupport.kt:111](app/src/main/java/com/musicglass/personal/CastSupport.kt#L111). This path does not explicitly stop the receiver or invalidate in-flight Cast resolution during switching.

**The fix:** Make car/Cast state session participants. Clear owner-specific folders, reject late responses using captured session tokens, and apply account-switch stopping to the active destination. Never fall back across owners.

**Expected impact:** Account isolation and consistent stopping across phone/car/speaker.

**Focused verification:** Use synthetic owners and delayed requests to switch during browsing/resolution. Real-account/receiver trials retain applicable owner gates.

### P0.6 - Cast startup waits for future tracks

**Evidence:** Startup serialization; savings depend on resolver/cache state.

**Location:** `CastSync.send`.

[CastSupport.kt:164](app/src/main/java/com/musicglass/personal/CastSupport.kt#L164) resolves the current song and up to three following songs sequentially before `speaker.setMediaItems()` and `prepare()`.

**The problem:** Slow/failing future tracks delay an already playable selection. Refused tracks can cause scanning farther through the queue while playback remains withheld.

**The fix:** Resolve/start the selected playable item immediately; fill the receiver queue with bounded background work afterward. Check queue revision, ownership, and receiver identity before applying results.

**Expected impact:** Future-track extraction leaves the Cast startup critical path, with supported formats unchanged.

**Focused verification:** Resolve the selected item quickly and delay/fail the next; selected playback should not wait for the future result.

### P0.7 - Listening updates invalidate complete download and lyric indexes

**Evidence:** Overbroad invalidation; cost grows with library size/active consumers.

**Location:** `OfflineMusicStore.listened`, download/library consumers, `LyricsSearchIndex`.

[OfflineMusicStore.kt:379](app/src/main/java/com/musicglass/personal/OfflineMusicStore.kt#L379) updates listening data each service tick. `remember()` and the listening update both publish the shared revision.

Consumers include:

- Full download validation, file/artwork checks, and storage enumeration: [DownloadsScreen.kt:193](app/src/main/java/com/musicglass/personal/DownloadsScreen.kt#L193).
- Complete download-summary reconstruction: [LibraryShortcuts.kt:47](app/src/main/java/com/musicglass/personal/LibraryShortcuts.kt#L47).
- Lyric phrase-index rebuilding, including downloaded lyric reads: [LyricsSearch.kt:53](app/src/main/java/com/musicglass/personal/LyricsSearch.kt#L53).

**The problem:** Listening time changes neither download validity nor lyric text. Transfer progress publishes the same revision and multiplies unrelated work.

**The fix:** Split revisions for listening statistics, download membership/status, progress, artwork, and lyrics. Use summary SQL projections instead of decoding all song JSON via [OfflineMusicStore.kt:90](app/src/main/java/com/musicglass/personal/OfflineMusicStore.kt#L90). Introduce filtered queries and matching indexes. Keep filesystem reconciliation outside routine progress refreshes.

**Expected impact:** Less disk work, allocation, battery use, and cancelled/restarted work as libraries grow.

**Focused verification:** During playback with a large library and Downloads/Library/lyric search visible, listening-only changes must not rebuild file indexes; actual file/lyric changes must refresh them.

### P0.8 - Final-save timeout does not provide a hard main-thread bound

**Evidence:** Blocking risk; contention duration unmeasured.

**Location:** `PlaybackPersistence.flushAndClose` and snapshot writer.

[PlaybackPersistence.kt:103](app/src/main/java/com/musicglass/personal/PlaybackPersistence.kt#L103) uses `runBlocking`, a 1.5-second timeout, and an IO block containing a monitor and synchronous SQLite work.

**The problem:** Cancellation cannot forcibly terminate a monitor wait or synchronous database operation. The lifecycle callback can exceed the apparent deadline. [Kotlin cooperative timeout behavior](https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines/with-timeout-or-null.html)

Routine persistence discards write outcomes at [PlaybackPersistence.kt:53](app/src/main/java/com/musicglass/personal/PlaybackPersistence.kt#L53), leaving failed saves invisible.

**The fix:** Use a coalescing writer with acknowledgements and last-successful checkpoints. Capture on main; let the writer finish independently. Bound acknowledgement waits without structurally waiting for blocking DB work to terminate. Record failed outcomes.

**Expected impact:** Responsive teardown and trustworthy restoration under storage contention.

**Focused verification:** Hold the writer beyond the deadline. Teardown must return within its intended bound, retain the last successful checkpoint, and report incomplete/failed saving.

### P0.9 - Sing cancellation can overlap heavy jobs and clear newer progress

**Evidence:** Job-identity race; overlap duration depends on native cancellation latency.

**Location:** `SingWork.start/cancel`, `SingModel.mask`.

[Sing.kt:326](app/src/plus/java/com/musicglass/personal/Sing.kt#L326) cancels and immediately nulls the job, permitting another preparation. [Line 75](app/src/plus/java/com/musicglass/personal/Sing.kt#L75) runs synchronous inference; cancellation checks surround processing rather than continuously interrupting `session.run()`. A second preparation can start while the old model runs. The old completion handler unconditionally clears shared state at [line 323](app/src/plus/java/com/musicglass/personal/Sing.kt#L323), potentially erasing new progress.

**The fix:** Serialize preparations, retain a cancelling state until cleanup finishes, and guard every update by identity/generation. Request native termination where supported before awaiting cleanup.

**Expected impact:** Prevent overlapping model memory/CPU demand and disappearing progress after Stop -> Prepare.

**Focused verification:** Delay native work, cancel, request another song; old updates must not overwrite the new request and model work must remain serialized.

### P0.10 - Stream resources outlive requests and sources

**Evidence:** Retention/lifetime pattern; magnitude unmeasured.

**Location:** `QueueCoordinator` maps, resolver flights.

[QueueCoordinator.kt:80](app/src/main/java/com/musicglass/personal/QueueCoordinator.kt#L80) retains resolved items, headers, and SABR bootstraps until queue reset. [Line 124](app/src/main/java/com/musicglass/personal/QueueCoordinator.kt#L124) creates fresh SABR identifiers, including crossfade copies. Repeated SABR blends/recovery accumulate resources; source release does not remove them. Equivalent direct-stream items need not create distinct entries.

[ProviderStreamResolver.kt:177](app/src/main/java/com/musicglass/personal/ProviderStreamResolver.kt#L177) launches extraction in process scope: cancelling a source waiter does not cancel extraction. Rapid skips leave obsolete work until deadlines.

**The fix:** Reference-count resources through source release; retain current/next/active-tail data. Track resolver subscribers and cancel obsolete flights when no selected/preload consumer remains. Preserve deliberate lookahead and deduplication.

**Expected impact:** Bounded retention and less obsolete extraction during rapid switching/long sessions.

**Focused verification:** Repeat SABR blends/recovery without queue replacement; measure resource counts/memory. Delay extraction and rapidly skip; abandoned work must remain bounded.

## 3. UI/UX and visual polish upgrades - P1

Existing skeletons, player morph, long-title handling, and stable artwork geometry are useful foundations.

| Component | Finding and improvement |
| --- | --- |
| Glass | [RiffGlass.kt:200](app/src/main/java/com/musicglass/personal/RiffGlass.kt#L200) records each piece in pre-draw; [line 224](app/src/main/java/com/musicglass/personal/RiffGlass.kt#L224) records again while drawing. [Line 242](app/src/main/java/com/musicglass/personal/RiffGlass.kt#L242) recreates effects. Coalesce by frame/geometry generation and cache unchanged effects. Preserve fresh scrolling backdrops; stale caching reintroduces a documented regression. Profile rather than assume causation for existing frame misses. |
| Lyrics | [LyricsPanel.kt:110](app/src/main/java/com/musicglass/personal/LyricsPanel.kt#L110) remembers calculations by song document while capturing plain `shownOffsetMs`; backing/gap logic repeats this at line 175. Add offset dependencies/updated state reads so words, highlighting, gaps, and scrolling move together. |
| Mini-player | [PlayerPresentation.kt:165](app/src/main/java/com/musicglass/personal/PlayerPresentation.kt#L165) lacks resolving/buffering/recovering/failure status. Use the secondary line for concise status and accessible retry, preserving transport cancellation. |
| Search | [CatalogScreens.kt:115](app/src/main/java/com/musicglass/personal/CatalogScreens.kt#L115) clears cards before debounce. Retain previous results with an updating indication and distinguish them from new answers. Line 122 always adds a Songs search after All; gate it on whether All already has a strong song match, preserving best-song behavior. |
| Home | [HomeFeed.kt:218](app/src/main/java/com/musicglass/personal/HomeFeed.kt#L218) always uses three columns with one-line 11 sp titles. Adapt to width/font scale; permit two columns and readable labels when constrained. |
| Library | [LibraryShortcuts.kt:90](app/src/main/java/com/musicglass/personal/LibraryShortcuts.kt#L90) fixes two-line tiles at 58 dp. Use minimum height and stack when scaled text cannot fit. |
| Artwork | [InlineQueue.kt:182](app/src/main/java/com/musicglass/personal/InlineQueue.kt#L182) uses bare AsyncImage. Apply the shared fallback from [ArtworkFallback.kt:22](app/src/main/java/com/musicglass/personal/ArtworkFallback.kt#L22) to queue/mini-player, with genuine local-media placeholders. |
| Keyboard/tablet | Activation is concentrated in [ShellChrome.kt:300](app/src/main/java/com/musicglass/personal/ShellChrome.kt#L300). Add shell search/player shortcuts and queue actions; suppress transport shortcuts during text entry and preserve hardware media-session handling. |

### Further performance and architecture work

- **Invisible polling:** [PlaybackGateway.kt:143](app/src/main/java/com/musicglass/personal/PlaybackGateway.kt#L143) schedules 500 ms ticks; backgrounding only changes a flag. Suspend UI ticks while stopped, retain controller events, refresh on return.
- **Playback RAM:** [VolumeBoostProcessor.kt:122](app/src/main/java/com/musicglass/personal/VolumeBoostProcessor.kt#L122) allows 15 minutes ahead, a 48 MiB target, and five-minute back buffer. This is bounded, not an unbounded leak or fixed RSS. Measure with the tail allocator/artwork. Preserve whole-song caching while evaluating bounded playback RAM plus disk prefetch; avoid degrading seeks/weak-network playback.
- **Artwork overfetch:** [ArtworkImageLoader.kt:21](app/src/main/java/com/musicglass/personal/ArtworkImageLoader.kt#L21) upgrades small requests to 1024-pixel URLs. Smaller decoding does not remove network overfetch. Evaluate rendition buckets while preserving full-quality player artwork and considering cache sharing. Normal Coil caches are not proven unbounded.
- **Main-thread JSON:** [RiffApp.kt:146](app/src/main/java/com/musicglass/personal/RiffApp.kt#L146) refreshes collections on media/playing changes; [LocalCollections.kt:182](app/src/main/java/com/musicglass/personal/LocalCollections.kt#L182) reparses preferences and line 197 serializes recents. This is bounded and smaller impact. Prefer observable process-owned data and change-driven refreshes; preserve service history versus UI recents semantics.

### High-value listening workflow opportunities

1. **Offline Home:** show downloads/resume immediately when disconnected, independently of fresh online recommendations. Extend [HomeFeed.kt:105](app/src/main/java/com/musicglass/personal/HomeFeed.kt#L105), preserving the owner's fresh-feed policy.
2. **Lyric seek previews:** show the nearest lyric line and cached availability during dragging in [NowPlaying.kt:158](app/src/main/java/com/musicglass/personal/NowPlaying.kt#L158), without requiring waveform analysis.
3. **Queue provenance/duration:** distinguish manually added songs from recommendations and show remaining time. Expose automatic-entry information from [QueueCoordinator.kt:79](app/src/main/java/com/musicglass/personal/QueueCoordinator.kt#L79).
4. **Recovery in place:** expand mini-player status into detailed actions already implemented at [NowPlaying.kt:539](app/src/main/java/com/musicglass/personal/NowPlaying.kt#L539), so users can understand silence without opening the full player.

## 4. Quick wins - under 30 minutes each

Estimates cover small changes, not the full verification lane. No fixes have been implemented.

| Change | Estimate | Location |
| --- | --- | --- |
| Correct lyrics offset dependencies, including backing/gap states | 20-30 min | [LyricsPanel.kt:110](app/src/main/java/com/musicglass/personal/LyricsPanel.kt#L110) |
| Stop/restart gateway ticker with lifecycle | 15-25 min | [PlaybackGateway.kt:143](app/src/main/java/com/musicglass/personal/PlaybackGateway.kt#L143) |
| Bound HTTP error-body capture, e.g. 64 KiB | 10-20 min | [OkHttpStreamDataSource.kt:67](app/src/main/java/com/musicglass/personal/OkHttpStreamDataSource.kt#L67) |
| Memoize download transforms by entries/query/filter/sort | 15-25 min | [DownloadsScreen.kt:207](app/src/main/java/com/musicglass/personal/DownloadsScreen.kt#L207) |
| Skip queue reconstruction for volume-only events | 20-30 min | [PlaybackGateway.kt:141](app/src/main/java/com/musicglass/personal/PlaybackGateway.kt#L141) |
| Shared queue fallback artwork | 10-20 min | [InlineQueue.kt:182](app/src/main/java/com/musicglass/personal/InlineQueue.kt#L182) |

## 5. Recommended execution roadmap

1. **Establish trustworthy measurement.** Use [StartupAudioListener](app/src/main/java/com/musicglass/personal/StartupDiagnostics.kt#L199) for audio advancement. UI `playing` also represents waiting for connectivity, so [RiffApp.kt:153](app/src/main/java/com/musicglass/personal/RiffApp.kt#L153) is insufficient as an audible-start endpoint. Separate UI response from audio start.
2. **Fix deterministic defects:** premature EOF, collection completeness, lyric-offset capture, and Sing job identity. Exercise their specific failure sequences.
3. **Close owner boundaries:** car invalidation, stale car requests, and Cast switching.
4. **Filter events/coalesce persistence.** Compare snapshot writes/queue allocations during blends before changing the engine.
5. **Move preparation off audio callbacks.** EQ configuration/headroom, then instrumental mapping and download validation. Preserve sound equivalence and ramps.
6. **Start Cast immediately, prefetch afterward.** Retain receiver, queue-generation, and ownership checks.
7. **Split invalidations/shorten lifetimes.** Verify large libraries, repeated SABR blends, and rapid skips without queue replacement.
8. **Optimize glass from traces, then layouts.** Compare frame deadlines, GPU work, and allocations while preserving live backdrops. Follow with mini-player status, search stability, and large-font ergonomics.
9. **Verify both editions before declaring implementation complete:** `python scripts/quality/verify.py --lane pr`. Follow with API 31+ device checks for continuity, seeks after long pauses, background recovery, and retained memory. Keep Automix beat-matching behind its timing gate.

### Measurement matrix

| Journey | Evidence | Success criterion |
| --- | --- | --- |
| Tap to audio, fresh/warm | Startup stages/audio advancement; separate resolver/cache state | Lower audio latency without counting waiting UI as sound |
| Crossfade, small/large queue | Snapshot writes, allocations, queue rebuilding, underruns, frames | Volume changes do not drive persistence/structural work |
| EQ/Sing under load | PCM duration, allocation, storage reads, underruns | Stable settings do not repeat preparation |
| Cast with slow next track | Selected readiness versus receiver start | Future extraction does not block current playback |
| Large downloads during playback | Queries, file enumeration, lyric-index rebuilds, frames | Updates refresh relevant consumers only |
| Rapid skips/long SABR sessions | Extraction/resource counts, retained heap/native memory | Obsolete work/resources return to steady state |
| Account switch across surfaces | Fixture owners/generations and delayed responses | No stale content/results cross owners |
| Glass scroll/player morph | CPU/GPU traces, frame misses at consistent refresh | Less redundant work with live backdrops preserved |
| Stop/resume/storage contention | Callback duration, acknowledged sequence, restored position | Responsive teardown, known successful restore checkpoint |

## 6. Expected performance benefit and limits

The highest-impact fixes should improve responsiveness, but benefits differ:

- **Less stuttering:** prevent volume events from triggering snapshot saves and queue rebuilding.
- **More reliable audio:** move repeated EQ/file preparation away from time-sensitive paths; classify truncated reads correctly.
- **Lower background load:** stop invisible polling and unrelated download/lyrics rebuilds.
- **Faster Cast:** start the selected song before resolving future tracks.
- **Smoother scrolling/transitions:** reduce redundant glass work, subject to profiling.
- **Memory stability:** release obsolete resources and prevent overlapping Sing preparations.

Other fixes primarily improve correctness: complete playlists, ownership isolation, and lyric timing.

These are code problems/performance candidates, not a measured speedup. No percentage improvement is promised. Implement and measure small batches, protecting sound quality, whole-song caching, recovery, and queue behavior.

## References and project constraints

- [Repository instructions](AGENTS.md)
- [README and verification lanes](README.md)
- [Active implementation/verification plan](docs/feature-implementation-plan-0.30.0-2026-11-07.md)
- [Riff/Riff+ split plan](docs/riff-plus-split-plan-2026-11-07.md)
- [Architecture](docs/quality/architecture.md)
- [Performance protocol](docs/quality/performance.md)
- [Shipped features and Automix gates](docs/feasibility-glass-font-lyrics-artwork-2026-10-27.md)
- [Automix design reference](docs/automix-engine-report-2026-10-28.md)
- [Kotlin cooperative timeouts](https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines/with-timeout-or-null.html)
- [Android audio focus](https://developer.android.com/media/optimize/audio-focus)
