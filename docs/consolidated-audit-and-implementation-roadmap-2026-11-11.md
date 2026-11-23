# Riff consolidated audit and phased implementation report

**Date: 11 November 2026**  
**Target: 0.40.0 (37), the version after the published 0.30.0 (36); Android 12 / API 31+, Riff and Riff+. Renamed to 0.35.0 by the owner on 13 November and back to 0.40.0 on 14 November, when the owner added more features; it now also carries the Wi-Fi sync plan and ships together with the desktop app.**  
**Status: consolidated findings and proposed work; no application implementation claimed.**

**Owner decisions, 11 November 2026 (supersede the gate wording below where they differ):**

- **Kyant glass ships in 0.40.0, on every glass surface in the app.** This answers 0.3's migrate/selective/none question and supersedes the earlier decision to keep Riff's custom renderer. Phases 6–8 are committed work, not conditional; 8.3's "optional" surfaces are in scope.
- **E1 is cut down** to the effect/path/rim cache key only (see 5.1). The single-read-per-frame work and 5.9.2 are dropped, because Phase 7 replaces that recording.
- **Comparative performance tolerance is set after implementation**, from the E2 baseline and Phase 9 measurements; it does not block Phases 6–8.
- **Navigation lens:** still to confirm on the device. Kyant's demo tab bar pops out on press (see 7.3), so the owner expects its look to be acceptable in place of the outward-reading lens; the diagnostic and navigation reviews in 6.3 and 7.3 confirm it.

**Revised 11 November 2026:** a code review (source R) was folded in. It re-read the code behind eleven roadmap items, added new findings with concrete fixes, moved two crash/ANR fixes into Phase 1, made the Kyant decision wait for a re-measurement after 5.1, and added the [executable plan](#executable-plan), which is the order of work.

**Revised again 11 November 2026:** a second performance run (source S2) was folded in. It looked only for what E, S, K and R do not contain and added fourteen findings: 3.4.3, 3.4.4, 4.6, 5.3.3, 5.4.1, 5.4.2, 5.5.1 and 5.9, with tasks C8–C9, D9–D12 and E9–E13 in the [executable plan](#executable-plan). It changed no existing item.

**Revised 12 November 2026:** every engineering subphase in Phases 1–5 now carries its fix method: what is wrong in the code (file and lines at `caef2e9`), numbered steps, before/after code and tests. Sections that already had code (1.1, 1.5.1, 1.6, 1.7, 2.2, 3.1, 3.3.3, 5.1) are unchanged. The code in these blocks is a guide written from reading the source; none of it has been compiled or run, and names it introduces (`PreparedQueue`, `MeteredWatch`, `SabrAcquisition`, `appendToCollection` and so on) are proposals. A review on 12 November then corrected eight of these fix blocks (1.2, 2.1, 2.3, 3.3.2, 3.4.1, 3.4.2, 4.1.2, 5.6.5); each says so in place. A second review the same day finished 2.1 (today's branch copied line for line, today's validation kept), repaired two code lines in 2.3 and 3.3.2 that a comment had swallowed, made 5.6.5's Escape branch compile, marked 1.4 steps 3–4 as already in the code, kept 5.4.1's `focus < 0` guard, and added owner gates to 4.3.2 (D6) and 5.5 (E6). Re-reading the code corrected four earlier statements: 5.4.1's per-frame composition claim (withdrawn; the item is P1 until measured), 5.9.1's "colour per bar" allocation (there is none), 5.9.3's "label in minutes" (the player's countdown shows seconds), and 4.6.2's SharedPreferences cost (only the binder call matters). Phases 6–9 are untouched.

This report merges five sources into one phased execution structure, combining overlapping fixes and retaining their distinct evidence, dependencies, decisions and acceptance requirements. The three original reports remain unchanged as detailed technical evidence:

| Key | Source | Coverage |
|---|---|---|
| E | [Engineering and product audit](../AUDIT_REPORT.md), 10 November | Playback reliability, account ownership, persistence, resources, UI and listening workflows |
| S | [Performance and UI smoothness audit](performance-ui-smoothness-audit-2026-11-11.md), 11 November | Retained measurements, queue stalls, rendering, invalidation and allocation |
| K | [Kyant Liquid Glass analysis](kyant-liquid-glass-integration-analysis-2026-11-11.md), 11 November | Renderer compatibility, capture architecture, component rollout and validation |

| R | Code review, 11 November (recorded in this report only) | Playback service, queue, persistence, stream sources, offline store, updater, web boundaries, manifest, build script, glass renderer, Plus equalizer and Sing processors |
| S2 | Second performance run, 11 November (recorded in this report only) | Playback state fan-out, lyrics screens, player polling, artwork decodes, Plus visualizer, stream lookup and the first-play path. Code reading at `caef2e9`; nothing built or measured, so its P0/P1/P2 ranks are by mechanism. IDs are S2-P0-n, S2-P1-n, S2-P2-n |

This is the combined planning entry point. The active feature/edition plans and owner decisions remain authoritative. Source IDs use E/S prefixes because their P0/P1 definitions differ; R IDs are R-C (critical), R-M (major) and R-m (minor). Findings are code observations or performance candidates unless explicitly identified as retained measurements. The R review read code at `caef2e9`; it built, ran and measured nothing, and did not read most UI screens, lyrics, provider parsing, Cast or SABR. No dependency research, build, device test or benchmark was performed for this consolidation. All implementation work below starts **Not started**.

**What R re-read and confirmed in code:** 1.1, 1.5.1, 2.2, 2.3, 3.1, 3.2.3, 3.3, 4.1.1, 4.1.2, 4.2 and 5.1. **Not re-read by R (recheck the symbol before starting):** 1.2, 1.3, 1.4, 1.5.2, 4.1.3, 4.3, 4.4 and all of 5.2–5.6.

## Scope, constraints and phase order

Follow [AGENTS.md](../AGENTS.md), [README](../README.md), the [active implementation plan and latest verification log](feature-implementation-plan-0.30.0-2026-11-07.md), and the [Riff/Riff+ prerequisite](riff-plus-split-plan-2026-11-07.md). Keep API 31 as the floor. Android 11, the reverted codec experiment and dropped features remain excluded. Automix beat-matching remains behind its timing gate; consult the [shipped-feature record](feasibility-glass-font-lyrics-artwork-2026-10-27.md) and [Automix reference](automix-engine-report-2026-10-28.md) before related work.

Shared code stays in `app/src/main`; Plus-only implementations, models, libraries and rules stay in `app/src/plus`, with neutral Riff seams in `app/src/riff`. Preserve package, version, signing identity, account epochs, sound quality, whole-song caching and recovery. Continuous implementation authorization persists within its existing scope. This merge does not authorize reversing the renderer decision, publication, pushes or real-account writes. Use synthetic account fixtures. Run `python scripts/quality/verify.py --lane pr` before declaring an implementation stage done; this documentation merge is not an implemented stage.

The source audits observed `caef2e9`; K records full HEAD `caef2e947ec485988ac01a7cd01f434f9a494b0e`. Source line references and library versions are dated observations. Recheck symbols and current artifacts before implementation. Ordinary `git status --short` again reported that the environment was not operating as a worktree during consolidation; do not certify a clean tree or assume checkpoint safety until resolved.

| Phase | Purpose | Dependency / exit |
|---|---|---|
| 0 | Establish trustworthy evidence and decisions | Baseline, metrics and scope recorded |
| 1 | Correctness and account isolation | Failure paths and owner boundaries verified |
| 2 | Main-thread queue and initialization stalls | Prepared queues, linear batching and asynchronous readiness |
| 3 | Events, persistence and precise invalidation | No redundant structural work; durable nonblocking saving |
| 4 | Audio, startup and resource lifetimes | Prepared inputs, prompt selected playback, bounded resources |
| 5 | Existing rendering, artwork and UI improvements | Measured work reductions with behavior preserved |
| 6 | Conditional Kyant compatibility and diagnostic proof | Scope decision, coherent dependencies, one GPU-proven button |
| 7 | Progressive production glass integration | Capture domains and component contracts verified |
| 8 | Cross-window and optional glass coverage | Alignment, freshness and native recursion checks |
| 9 | Final validation, retirement and handoff | Both editions' gates and documented device evidence |

Phases 1–5 form the engineering track. Phases 6–8 depend on the Kyant decisions in 0.3 and do not block unrelated authorized fixes. Complete 5.1 and re-measure before the 0.3 decision is put to the owner; avoid speculative renderer rewrites an approved migration would discard. Phase 9 applies to each completed track.

## Executable plan

Work the tasks in this order. Each task is one change with its own focused check (`:app:testRiffDebugUnitTest`, and `:app:testPlusDebugUnitTest` for Plus or shared code); each batch ends with `python scripts/quality/verify.py --lane pr`. Details, fixes and verification cases are in the subphase named in the second column. Status for every task: **Not started**.

**Batch A — correctness and isolation (Phase 1). No owner decision needed.**

| Task | Subphase | Files | Change |
|---|---|---|---|
| A1 | 1.1 | `ChunkedStreamDataSource.kt`, `OkHttpStreamDataSource.kt`, `ChunkedStreamDataSourceTest.kt` | Throw `EOFException` when bytes remain; cap the error body at 64 KiB; update the test that expects early EOF **Done 12 Nov:** focused tests and PR lane (PASS_LOCAL) pass; committed on branch batch-a-correctness |
| A2 | 1.6 | `MusicPlaybackService.kt`, `OfflineMusicStore.kt` | Contain storage failures in the 5-second tick; give `serviceScope` an exception handler **Done 12 Nov:** focused tests and PR lane (PASS_LOCAL) pass; committed on branch batch-a-correctness |
| A3 | 1.7 | `PlaybackPersistence.kt` | Replace the `runBlocking` flush with a latch wait that really times out **Done 12 Nov:** focused tests and PR lane (PASS_LOCAL) pass; committed on branch batch-a-correctness |
| A4 | 1.5.1 | `CarLibrary.kt`, `CarBrowse.kt`, `MusicPlaybackService.kt` | Key car folders by owner; clear on switch; drop late loads **Done 12 Nov:** focused tests and PR lane (PASS_LOCAL) pass; committed on branch batch-a-correctness |
| A5 | 1.3 | `LyricsPanel.kt` | Recheck, then fix lyric-offset dependencies (bug confirmed; active line and scroll moved into `rememberLyricCursor`, tested in `LyricsOffsetCursorTest`) **Done 12 Nov:** focused tests and PR lane (PASS_LOCAL) pass; committed on branch batch-a-correctness |
| A6 | 1.2 | `ProviderCatalogRepository.kt`, `CarBrowse.kt`, `CatalogScreens.kt`, `PlaylistEditing.kt` | Typed completeness for collections (two keys, `collectionNeedsAll`, `dropCollection`; see the 1.2 note) **Done 12 Nov:** focused tests and PR lane (PASS_LOCAL) pass; committed on branch batch-a-correctness |
| A7 | 1.4 | Plus `Sing.kt` | Serialize preparation; guard by job identity (tested in Plus `SingWorkTest`) **Done 12 Nov:** focused tests and PR lane (PASS_LOCAL) pass; committed on branch batch-a-correctness |
| A8 | 1.5.2 | `MusicPlaybackService.kt`, `CastSupport.kt` | Cast joins the account switch (tested in `CastOwnerChangeTest`) **Done 12 Nov:** focused tests and PR lane (PASS_LOCAL) pass; committed on branch batch-a-correctness |

**Batch B — main-thread stalls (Phase 2).**

| Task | Subphase | Files | Change |
|---|---|---|---|
| B1 | 2.2 | `QueueCoordinator.kt`, `ProviderCatalog.kt`, `QueueOrder.kt` | Linear batch Play next, hoisted regexes, one `addMediaItems`, null-title fix **Done 12 Nov:** focused tests and PR lane (PASS_LOCAL) pass; committed on branch batch-a-correctness |
| B2 | 2.1 | `QueueCoordinator.kt`, `MusicPlaybackService.kt` | Build queues off main; main only validates and mutates **Done 12 Nov:** focused tests and PR lane (PASS_LOCAL) pass; committed on branch batch-a-correctness |
| B3 | 2.3 | `OfflineMusicStore.kt` and its consumers | Light constructor; one shared asynchronous initialization **Done 12 Nov:** focused tests and PR lane (PASS_LOCAL) pass; committed on branch batch-a-correctness |

**Batch C — events, persistence, invalidation (Phase 3).**

| Task | Subphase | Files | Change |
|---|---|---|---|
| C1 | 3.1.1 | `MusicPlaybackService.kt` | Save and widget work only on structural events **Done 12 Nov:** focused tests and PR lane pass; committed on branch batch-a-correctness |
| C2 | 3.1.2 | `PlaybackGateway.kt` | Rebuild queue rows only on timeline or metadata events **Done 12 Nov:** focused tests and PR lane pass; committed on branch batch-a-correctness |
| C3 | 3.4.1 | `PlaybackGateway.kt` | Stop the ticker in background and while paused **Done 12 Nov:** focused tests and PR lane pass; committed on branch batch-a-correctness |
| C4 | 3.3.3 | `OfflineMusicStore.kt` | One transaction and one notification per download batch **Done 12 Nov:** focused tests and PR lane pass; committed on branch batch-a-correctness |
| C5 | 3.3.1–3.3.2 | `OfflineMusicStore.kt`, `DownloadsScreen.kt`, `LibraryShortcuts.kt`, `LyricsSearch.kt` | Separate revisions; narrow queries **Done 12 Nov:** focused tests and PR lane pass; committed on branch batch-a-correctness |
| C6 | 3.2.1–3.2.2 | `PlaybackPersistence.kt`, `LibraryState.kt` | Queue body by revision, O(1) checkpoints, acknowledged writer (A3's latch moves onto this writer) **Done 12 Nov:** focused tests and PR lane pass; committed on branch batch-a-correctness |
| C7 | 3.4.2 | `RiffApp.kt`, `LocalCollections.kt` | Process-owned observable collections **Done 12 Nov:** focused tests and PR lane pass; committed on branch batch-a-correctness |
| C8 | 3.4.3 | `PlaybackGateway.kt`, `RiffApp.kt`, `NowPlaying.kt` | Narrow playback-state reads; no full rebuild on an idle tick; seek labels from whole seconds (with C2, C3) **Done 12 Nov:** steps 1, 2 and 4 committed earlier; step 3 landed with C2, focused tests and PR lane pass |
| C9 | 3.4.4 | `AudioOutputControls.kt`, `RouteWatch.kt` | Volume and route from callbacks, not a 500 ms poll **Done 12 Nov:** focused tests and PR lane pass; committed on branch batch-a-correctness |

**Batch D — audio, startup, resources (Phase 4).**

| Task | Subphase | Files | Change |
|---|---|---|---|
| D1 | 4.1.1 | Plus `EqualizerProcessor.kt`, `EqualizerCurve.kt` | Precompute sections and preamp off the audio thread **Done 12 Nov:** focused tests and PR lane pass; committed on branch batch-a-correctness |
| D2 | 4.1.2 | Plus `Sing.kt` | Open instrumentals on I/O; callbacks read a published reference **Done 12 Nov:** focused tests and PR lane pass; committed on branch batch-a-correctness |
| D3 | 4.1.3 | `PlaybackSources.kt`, `DeferredProviderSource.kt` | Download validation off the playback looper **Done 12 Nov:** focused tests and PR lane pass; committed on branch batch-a-correctness |
| D4 | 4.2 | `QueueCoordinator.kt`, `ProviderStreamResolver.kt` | Key by entry id; release on replace and tail release **Done 12 Nov:** focused tests and PR lane pass; committed on branch batch-a-correctness |
| D5 | 4.3.1 | `CastSupport.kt` | Selected item first, queue fill in background **Done 12 Nov:** focused tests and PR lane pass; committed on branch batch-a-correctness |
| D6 | 4.3.2 | `CatalogScreens.kt`, `QueueCoordinator.kt` | Start the tapped song; append pages after (needs A6, B2). **Owner gate:** changes visible behaviour, ask first **Done 12 Nov:** approved by the owner on 12 November; focused tests and PR lane (PASS_LOCAL) pass; committed with Batch E |
| D7 | 4.4 | `SabrPlaybackTransport.kt` | Share acquired bytes across reopenings **Done 12 Nov:** focused tests and PR lane pass; committed on branch batch-a-correctness |
| D8 | 4.5 | — | Measure playback RAM; no policy change without numbers **Done 13 Nov:** measured on the phone (docs/quality/performance.md, "D8"). Riff+ held about 750 MB of native heap after the first beat-model run, in the ONNX Runtime CPU arena. Arena off in `OrtBeatLogits`: 65-67 MB, a chunk 1.5 s instead of 1.3 s. No other policy change |
| D9 | 4.6.2 | `ProviderStreamResolver.kt`, `PlaybackSources.kt` | Metered state and quality preference from listeners; hoist the id regex **Done 12 Nov:** focused tests and PR lane pass; committed on branch batch-a-correctness |
| D10 | 4.6.3 | `MusicDiskCache.kt`, `ProviderStreamResolver.kt` | Open the disk cache in the delayed prewarm **Done 12 Nov:** focused tests and PR lane pass; committed on branch batch-a-correctness |
| D11 | 4.6.4 | `PlaybackGateway.kt`, `MusicPlaybackService.kt` | Small queues travel in the command, not a file (needs B2) **Done 12 Nov:** focused tests and PR lane pass; committed on branch batch-a-correctness |
| D12 | 4.6.1 | `Crossfade.kt` | Small next-song preload when crossfade is off (needs D8's numbers) **Done 13 Nov:** 4 s of the next song with crossfade off, none under Data Saver, on a metered network or on a low-RAM phone (`nextSongPreloadUs`, `NextSongPreloadTest`). D8's numbers: 65-67 MB native heap during playback; 4 s of a 160 kbit/s stream is about 80 kB, read through the same cache as the song. Installed on the phone 13 Nov; no skip timing taken (the cached songs on the phone start at once either way) |

**Batch E — rendering and UI (Phase 5).**

| Task | Subphase | Files | Change |
|---|---|---|---|
| E1 | 5.1 | `RiffGlass.kt` | Cache path, rim, effect by key only (cut down, owner 11 Nov) **Done 12 Nov:** focused tests (`GlassKeyTest`) and PR lane (PASS_LOCAL) pass; committed on branch batch-a-correctness |
| E2 | 0.2, 9.1 | benchmark lanes | Measure on the phone before Phase 6: no glass and current glass after E1. This is the baseline Kyant is compared with **Done 12 Nov:** measured on the phone with the new `glass` feed switch (`-e riff.glass off`); table in docs/quality/performance.md |
| ~~Owner gate~~ | 0.3 | — | Decided 11 Nov: migrate the whole app to Kyant |
| E3 | 5.2 | `PlayerPresentation.kt` | Player morph in layout/draw, not composition **Done 12 Nov (no phone):** focused tests and PR lane (PASS_LOCAL) pass; committed with Batch E; phone check overnight |
| E4 | 5.3 | `CollectionTools.kt`, `HomeFeed.kt`, `ArtistShelfScreen.kt`, `DownloadsScreen.kt` | Retained projections; stable keys; content types **Done 12 Nov (no phone):** focused tests and PR lane (PASS_LOCAL) pass; committed with Batch E; phone check overnight |
| E5 | 5.4 | `LyricsKaraoke.kt` | Reuse scratch paths; cache static clips **Done 12 Nov (no phone):** focused tests and PR lane (PASS_LOCAL) pass; committed with Batch E; phone check overnight |
| E6 | 5.5 | `ArtworkImageLoader.kt`, `ProviderArtwork.kt`, `ArtworkColor.kt`, `InlineQueue.kt` | Artwork size by role; shared fallback. **Owner gate** for the size-by-role half: it reverses the deliberate one-1024-px-file design; the shared fallback needs no gate **Owner 12 Nov: keep 1024 px everywhere**, so the size-by-role half is not done. **Fallback done 12 Nov** for queue rows only; mini player, queue header and hero share one morphing layer and wait for a phone comparison |
| E7 | 5.6 | see 5.6 table | Mini-player status, search, Home/Library tiles, keyboard **Done 13 Nov:** 5.6.1-5.6.5 built with focused tests; before/after screenshots on the phone in `artifacts/quality/e7-2026-11-13` (default font only; the font scale is a phone setting). The mini-player status was not provoked on the phone. The owner rejected the two-line speed-dial labels (13 Nov): they are back to one line at 11 sp; two columns on narrow windows and large text stay |
| E8 | 5.8.1–5.8.5 | see 5.8 | Code-health cleanups (small, mechanical) **Done 12 Nov:** 5.8.1–5.8.5 (5.8.5 was already in Batch B); focused tests on both editions and PR lane (PASS_LOCAL) pass; committed with Batch E |
| E9 | 5.4.1 | `LyricsPanel.kt` | Measure with lyrics blur on and off first; if it is the cost, blur only the two nearest lines and stop animating the radius (owner sees it first; after A5, same file) **Done 13 Nov (measured, no change):** on the phone, blur on P95 21 ms / P99 26, blur off P95 19–20 / P99 25–28, within run-to-run spread; the blur is not the cost, so nothing changes (docs/quality/performance.md, "E9") |
| E10 | 5.4.2 | `PlayerLyricLine.kt` | Remember the gap-filled lines; cache word bounds and brushes; one sweep draw **Done 12 Nov (no phone):** focused tests and PR lane (PASS_LOCAL) pass; committed with Batch E; phone check overnight |
| E11 | 5.5.1 | `ArtworkColor.kt`, `StatusBarTone.kt`, `PlayerBackdrop.kt`, `ProviderArtwork.kt` | One shared small decode per cover; hoist the URL regexes (with E6) **Done 13 Nov:** one 128 px software decode per cover, shared by the status bar tone and the backdrop (6-entry cache); regexes hoisted; focused tests pass |
| E12 | 5.3.3 | `InlineQueue.kt` | Remember the visible queue rows **Done 12 Nov (no phone):** focused tests and PR lane (PASS_LOCAL) pass; committed with Batch E; phone check overnight |
| E13 | 5.9 | Plus `Visualizer.kt`, `SleepTimer.kt` | Visualizer in the draw phase; countdown ticks at its display step (5.9.2 dropped: Phase 7 replaces the backdrop recording) **Done 12 Nov (no phone):** focused tests and PR lane (PASS_LOCAL) pass; committed with Batch E; phone check overnight |
| **Owner gate** | 5.8.6–5.8.7 | every source file | Package split and service extraction: ask before starting, the diff touches most files |

**Batch F — Kyant migration (committed, owner 11 Nov).** Phases 6–8 after E2's baseline, every glass surface in the app. Phase 9 closes each finished track. The 5.7 proposals were decided and built on 13 November (see 5.7).

## Phase 0 — Preparation and reliable measurements

### 0.1 Record baseline, strengths and limitations

Record source identity, working changes, fixtures, edition, device/API, refresh rate, sample count, glass settings, thermal/power state and trace artifacts. Resolve worktree visibility before implementation checkpoints and preserve existing changes.

#### 0.1.1 Preserve existing architecture

Keep service-owned playback; Player calls on the application thread; queue/account generations; bounded recovery; URL refresh below the byte cache with representation checks; deliberate current/next deduplication/preloading; audio focus, wake mode and becoming-noisy handling. Tail cleanup already exists. Absence of a separate tail focus request alone is not a demonstrated defect.

Preserve position/metadata separation, lifecycle-gated lyrics, off-main palette/background generation, navigation saved state, skeletons, stable artwork geometry, reduced motion and wide layouts. The audits did not demonstrate a retained-Activity leak or unbounded normal Coil caches. Kotlin strong skipping makes blanket claims about List/lambda instability inappropriate; diagnose actual work and identity changes.

#### 0.1.2 Retained evidence, not new results

| Measurement | Riff | Riff+ | Existing target/meaning |
|---|---:|---:|---|
| Home missed deadlines, 60 Hz | 15.1% | 16.0% | Tier R budget 2% |
| Collection missed deadlines, 60 Hz | 14.5% | 13.0% | Existing failure |
| Player/queue missed deadlines, 60 Hz | 15.0% | 14.8% | Cause shares unmeasured |
| Queue main p95, 2,000 tracks | 218.6 ms | 224.0 ms | About 13 nominal 60 Hz frames |
| Cold-start p95 recorded by K | 2,012 ms | 1,982 ms | 2,000 ms target |

Evidence: [Riff summary](../artifacts/quality/lanes/benchmark-20261109T064256Z/benchmark-summary.log), [Plus summary](../artifacts/quality/lanes/benchmark-20261109T074137Z/benchmark-summary.log), and [active log](feature-implementation-plan-0.30.0-2026-11-07.md#L453). K describes 10 November log results; S links 9 November artifact directories. Preserve run-specific provenance rather than assuming one new run. Earlier approximately 30-second startup stalls were explained as harness/launcher interaction. Prior owner acceptance of limitations does not accept new regressions.

### 0.2 Correct audio-start instrumentation

**Sources: E roadmap; S-P2-8. Files: `RiffApp.kt`, `PerfTrace.kt`, `StartupDiagnostics.kt`, `ActionBenchmark.kt`.**

Keep the existing frame-commit endpoint as **playing UI visible**. Add a separate tap-to-audio-advancement endpoint using `StartupAudioListener`, correlated with selected entry and playback generation. A playing/waiting UI is not proof of sound; use loopback capture for audible-output validation when needed.

Trace queue construction separately from Media3 installation, glass effect creation, download listing, Sing opening and writer acknowledgements. Extend the current 200-track Home/collection/player journeys to full lyrics, active downloads, Sing activation, glass presses/drags and source attach/detach. Physical-device evidence is required for phone performance conclusions; emulators establish correctness/compatibility.

### 0.3 Resolve Kyant decisions before dependent work

**Resolved by the owner on 11 November 2026:** migrate every glass surface to Kyant in 0.40.0; set the performance tolerance after implementation; the navigation look is confirmed on the device in 6.3/7.3. The remaining engineering items below (compatible Compose BOM, resolved graph, safe source baseline) still apply. The original wording is kept for the record.

- **Timing (R-M9):** put this decision to the owner only after 5.1 is done and re-measured (tasks E1, E2). The retained numbers show about 15% missed deadlines on Home, collection and player alike with cause shares unmeasured, and `riffGlass` currently rebuilds its effect, path and gradient on every draw and records the page twice per frame. Until that is removed, the cost of the current renderer is not known, so neither is what Kyant would save. Kyant also needs a Compose generation bump for the whole app and has no outward-lens or zoom parameter.
- Select no migration, selective migration or eventual replacement, and record supersession of the prior custom-renderer decision if one is chosen.
- Decide whether Kyant may differ from the approved outward-reading navigation lens.
- Inspect actual artifacts and select a compatible stable Compose BOM; engineering must prove the resolved graph.
- Agree comparative performance tolerance before sign-off measurements.
- Establish a safe, reviewable source baseline.

Dispersion, continuous-corner shapes, repeated cards, device-specific fallback, the need for a screen-coordinate bridge and source vendoring can wait for evidence. Unresolved migration decisions hold affected migration work, not authorized engineering fixes.

## Phase 1 — Correctness and account isolation

### 1.1 Correct truncated reads and bound HTTP errors

**E-P0.3; R-C1, R-M11.** In `ChunkedStreamDataSource.kt`, after bounded empty-range retries, throw `EOFException` or classified I/O failure when bytes remain. Normal EOF means requested content is exhausted. Update `ChunkedStreamDataSourceTest.kt`, whose current expectation accepts premature EOF. Bound error-body capture in `OkHttpStreamDataSource.kt` (the audit proposes 64 KiB); avoid sensitive URLs in diagnostics.

R confirmed both: `read()` falls out of `repeat(MAX_EMPTY_RANGES)` and returns `C.RESULT_END_OF_INPUT` while `left > 0`, which Media3 takes as a clean end, so the song is cut short and recovery never runs; and `open()` calls `stream?.readBytes()` on any non-2xx answer.

```kotlin
// ChunkedStreamDataSource.read(), after the repeat block
throw java.io.EOFException("Stream ended $left bytes early at $position")

// OkHttpStreamDataSource.open(), non-2xx branch
val body = try { answer.peekBody(64L * 1024).bytes() } catch (_: IOException) { ByteArray(0) }
```

**Verify:** genuine EOF, repeated empty ranges, mid-song truncation, oversized errors and recovery position.

### 1.2 Make collection completeness explicit

**E-P0.4.** In `ProviderCatalogRepository.kt`, separate page-one and complete cache keys or use typed completeness. Complete means pagination ended without truncation; non-null is insufficient. Update `CarBrowse.kt`, `CatalogScreens.kt` and `PlaylistEditing.kt` consumers so full-play/download/membership checks cannot use a partial list.

**What is wrong in the code.** `browseCatalog(id, token)` stores page one under `feedKey("collection:$id")` and `completeCollection(id)` reads and writes the **same** key (`ProviderCatalogRepository.kt` 175–215). `cachedCollection(id)` (line 56) peeks that key. So after the car asks for page one (`CarBrowse.kt:39`), the phone's `CatalogScreens.kt:212` starts with `page = cachedCollection(id)` non-null, passes `complete = page != null` at line 221, and `completeCollection` can be answered from the cache with page one instead of loading the rest.

**Fix, step by step:**

1. Give the two contracts two keys, and make `cachedCollection` read the one the screen will ask for:

```kotlin
// ProviderCatalogRepository.kt
private fun needsAll(id: String) = id.startsWith("VL") || id.startsWith("MPRE")
private fun pageKey(id: String) = feedKey("collection:$id")
private fun completeKey(id: String) = feedKey("collection-all:$id")

fun cachedCollection(id: String): CatalogPage? = collectionCache.peek(if (needsAll(id)) completeKey(id) else pageKey(id))
suspend fun browseCatalog(id: String, token: String?) = /* as now, but */ collectionCache.get(pageKey(id)) { … }
suspend fun completeCollection(id: String) = collectionCache.get(completeKey(id)) { completeCollectionFresh(id) }
```

2. In `completeCollectionFresh`, put the result under `completeKey` only when the continuation loop ended with no token left and no truncation. A truncated or failed load keeps going to `partialCollections` as it does now and is never cached as complete.
3. Find every place that reads, writes or drops `collection:$id` (`grep -n '"collection:' app/src`) and move each to the right key. One writer is easy to miss: `sortedCollection` (`ProviderLibraryRepository.kt:67`) loads a whole sorted playlist with `completeCollectionFresh` and does `collectionCache.put(key, page)` under the shared key. That page is complete, so it must be put under `completeKey(id)`; left on the page key, `cachedCollection` would no longer find it and sorted playlists would stop showing. Places that drop the entry after a playlist edit or library change drop both keys.
4. `CatalogScreens.kt:217` already picks `completeCollection` for `VL`/`MPRE`; move that test to the repository's `needsAll` so the screen and `cachedCollection` cannot disagree. `complete = page != null` is then true only for a page that came from the complete key.
5. `PlaylistEditing.kt` 52–59 already calls `completeCollection`; with step 1 it can no longer be given page one. `CarBrowse.kt` keeps `browseCatalog` (page one is what the car shows).
6. Test (`ProviderCatalogRepositoryTest`): browse page one, then `cachedCollection` for a `VL` id is null and `completeCollection` makes the continuation requests; a truncated load leaves `cachedCollection` null.

**As implemented (12 November), differs from steps 2 and 6:** a truncated list (`truncation != null`) is still cached under the complete key, as it was before. It is typed: it carries its own truncation label, which the screen, playlist edits (`readBack`) and downloads already check, so it cannot pass for a whole list. Not caching it would reload up to 20 pages every time a playlist over the 2,000-song limit is opened. The page-one bug this subphase is about is fixed by the separate keys. Tests: `ProviderContractTest.theCarsFirstPageNeverStandsInForTheWholePlaylist`, and `ProviderMutationTest` checks that an edit drops both keys.

**Verify:** car page-one browse followed by phone open/play/download/membership checks for the same multi-page playlist, including later-page duplicates and pagination failure. This precedes 4.3.2.

### 1.3 Fix lyric-offset dependencies

**E UI Lyrics.** Include `shownOffsetMs` in remembered dependencies or current-state reads in `LyricsPanel.kt`, including backing-vocal and gap calculations. Words, highlights, gaps and scrolling must shift together without a new document.

**What is wrong in the code.** In `LyricsPanel.kt` (70–220) `shownOffsetMs` is a plain `val` (the saved offset plus the display lead). The `derivedStateOf` blocks for `activeLines`, `scrollIndex`, and each row's `backingActive` and `inGap`, and the `{ position + shownOffsetMs }` lambdas handed to the karaoke line, are remembered on `songLyrics` only. They keep the offset from the composition that created them, so moving the offset slider shifts nothing until the document changes.

**Fix, step by step:**

1. Hold the offset in state that the remembered blocks read at run time, instead of adding it to every `remember` key (which would rebuild each row's state on every slider step):

```kotlin
// before
val shownOffsetMs = offsetMs + displayLeadMs
val activeLines by remember(songLyrics) { derivedStateOf { activeLyricLines(lines, position + shownOffsetMs) } }

// after
val shownOffset = rememberUpdatedState(offsetMs + displayLeadMs)
val activeLines by remember(songLyrics) { derivedStateOf { activeLyricLines(lines, position + shownOffset.value) } }
```

2. Make the same change in every other capture: `scrollIndex`, the per-row `backingActive` and `inGap`, and the position lambdas (`{ position + shownOffset.value }`). After the edit, `grep -n shownOffsetMs LyricsPanel.kt` must find nothing inside a `remember { }` or a stored lambda.
3. Test (`LyricsPanelTest` or the existing lyrics Compose test): with the song paused at a fixed position, change the offset by ±500 ms and assert the highlighted line, the gap dots and the scroll target all move, with no new document.

**Verify:** live positive/negative offsets, overlapping/backing vocals and instrumental gaps.

### 1.4 Serialize Sing preparation and guard identity — Plus

**E-P0.9.** In Plus `Sing.kt`, retain cancelling state until native inference/cleanup finishes. Serialize preparation; protect progress/completion updates by job identity/generation. Request native termination where supported and await actual cleanup. Coroutine cancellation alone does not interrupt synchronous inference immediately.

**What is wrong in the code.** `SingWork` (`Sing.kt` 303–325): `cancel()` does `job?.cancel(); job = null; state.value = null`. The cancelled coroutine is still inside synchronous inference, but `start()` only checks `job?.isActive`, which is now null, so a second preparation starts beside the first (two models' worth of memory and CPU). When the first one finally ends, its `invokeOnCompletion` sets `state.value = null` and wipes the second song's progress.

**Fix, step by step:**

```kotlin
internal object SingWork {
    val state = MutableStateFlow<SingJob?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val gate = Mutex()                 // one preparation in native code at a time
    private val current = AtomicInteger()      // identity of the preparation that owns `state`
    private var job: Job? = null

    fun start(context: Context, mediaId: String, durationMs: Long) {
        if (state.value?.running == true) return
        val mine = current.incrementAndGet()
        fun publish(value: SingJob?) { if (current.get() == mine) state.value = value }
        val app = context.applicationContext
        publish(SingJob(mediaId, if (durationMs > 0) 0f else null))
        job = scope.launch {
            gate.withLock {                    // waits here until the cancelled one has really left prepareSing
                ensureActive()
                /* priority change as now */
                val failure = suspendCatching { prepareSing(app, mediaId, durationMs) { p -> if (durationMs > 0) publish(SingJob(mediaId, p)) } }
                    .getOrElse { SingFailure.Failed }
                publish(SingJob(mediaId, 1f, failure, running = false))
            }
        }.also { it.invokeOnCompletion { cause -> if (cause is CancellationException) publish(null) } }
    }

    fun cancel() { current.incrementAndGet(); job?.cancel(); state.value = null }
}
```

1. The `Mutex` serializes the heavy part: the new job is created at once (so the panel shows "preparing") but does not enter `prepareSing` until the old one has returned.
2. Every write to `state` goes through `publish`, which drops writes from a preparation that is no longer the current one. `cancel()` bumps the counter, so nothing the old job does later can touch `state`.
3. Already in the code, keep it (corrected 12 November): `prepareSing` sets `model.check = { job.ensureActive(); … }` (`Sing.kt:217`), so a cancelled job already leaves at the next model chunk. What the lock adds is that the new job waits for that chunk to finish instead of running beside it. Do not add a second check.
4. Already in the code, keep it: the partial output `tmp` is deleted in `prepareSing`'s `finally` (`Sing.kt` 238–242) on every exit, including cancellation. Because the whole of `prepareSing` runs inside `gate.withLock`, that cleanup now also finishes before the next preparation starts.
5. Test with a fake `prepareSing` that blocks on a latch: Stop, then Prepare another song; assert the second does not enter until the first returns, and that the first's completion leaves the second's `SingJob` in `state`.

**Verify:** delayed inference, Stop → Prepare another song, cancellation and late completion. Old work cannot overlap heavy preparation or clear new progress. Playback buffering belongs to 4.1.2.

### 1.5 Enforce account ownership across car and Cast

#### 1.5.1 Car caches and late responses

**E-P0.5; R-C4.** Key/invalidate `CarLibrary.kt` folders by owner/session, clear owner-specific results on switch and reject late requests by captured token. Five-minute caching and old-folder fallback must never cross owners.

R confirmed: `folders` is a map by folder id alone, served for `CAR_KEEP_MS`, and `load(id) ?: return folders[id]` hands back the previous owner's folder with no time limit when a load fails.

```kotlin
private data class Key(val owner: String, val id: String)
private val folders = ConcurrentHashMap<Key, Folder>()
fun ownerChanged() = folders.clear()          // from the service's SessionParticipant.quiesce
// in the loader: capture the owner before load(); discard the result if it changed
```

#### 1.5.2 Active playback destination

Make Cast a session-switch participant in `MusicPlaybackService.kt` / `CastSupport.kt`. Quiesce the active destination, including receiver playback; reject resolution after owner, queue generation or receiver identity changes.

**What is wrong in the code.** `MusicPlaybackService.quiesceForAccountSwitch` (535–557) pauses `mainPlayer`, saves and releases the queue and calls `queue.resetForNewQueue()`. It does not touch Cast. `CastSync.send()` and `topUp()` (`CastSupport.kt` 163–200) launch resolutions that, when they finish, call `speaker.setMediaItems` / `addMediaItems` after checking only `casting` and (in `topUp`) `remote === speaker`. A resolution started for account A can therefore load A's songs on the receiver after the switch to B.

**Fix, step by step:**

```kotlin
// CastSupport.kt
private var generation = 0                       // main thread only

/** The queue's owner is changing: nothing resolved for the old owner may reach the speaker. */
fun ownerChanged() {
    generation++
    load?.cancel(); ahead?.cancel()
    remote?.let { it.stop(); it.clearMediaItems() }
}

private fun send(from: Int, position: Long) {
    load?.cancel(); ahead?.cancel()
    val mine = generation; val speaker = remote ?: return
    load = scope.launch {
        /* resolve as in 4.3.1 */
        if (mine != generation || !casting || remote !== speaker) return@launch
        speaker.setMediaItems(…); speaker.prepare(); speaker.playWhenReady = wantPlay
    }
}
```

1. Add `ownerChanged()` and the `generation` check to `send()` and `topUp()`; capture `speaker` before the suspension and compare identity afterwards in both.
2. Call `cast.ownerChanged()` from `quiesceForAccountSwitch`, next to `mainPlayer.pause()` and before `queue.resetForNewQueue()`. If the service has the `SessionParticipant` list that 1.5.1 uses for `CarLibrary`, register Cast there instead of adding a direct call.
3. `forSpeaker()` resolves through `streamFor(item)`; the resolver's own flights for the old owner are cancelled by its existing quiesce. Check that a cancelled flight surfaces as cancellation, not as `cast_refused`.
4. Test with a fake `Player` as the speaker and a `streamFor` that waits on a latch: start a send, call `ownerChanged()`, release the latch; the speaker receives `stop`/`clearMediaItems` and no `setMediaItems`.

**Verify:** synthetic A/B owners with delayed browse/resolution and destination changes. Real-account/receiver trials retain applicable owner gates.

### 1.6 Contain storage failures in the service tick

**R-C3 (new).** `MusicPlaybackService`'s five-second loop (`saveJob`) calls `offline.listened()` inside `withContext(Dispatchers.IO)` with no catch. `listened()` and the `remember()` it calls do raw SQLite writes and a `require`. `serviceScope` is `SupervisorJob() + main` with no `CoroutineExceptionHandler`, so a `SQLiteFullException` reaches the default handler and ends the process; on a full disk the service would restart and fail again about five seconds into playback. `history.addListened` already catches `SQLiteException`; this path does not. Derived from the code, not reproduced.

```kotlin
// in the tick
try { withContext(Dispatchers.IO) { offline.listened(track, duration, delta, newPlay) } }
catch (e: CancellationException) { throw e }
catch (e: Exception) { events.append("listened_write_failed type=${e.javaClass.simpleName}") }

// the scope
private val serviceScope by lazy { CoroutineScope(SupervisorJob() + runtime.dispatchers.main +
    CoroutineExceptionHandler { _, e -> events.append("service_coroutine_failed type=${e.javaClass.simpleName}") }) }
```

Log one event per failure kind per play, not one every five seconds. The handler is a net, not the fix: each write that can fail keeps its own handling.

**Verify:** a store that throws on write: playback continues, the tick keeps running, one event is logged; cancellation still cancels.

### 1.7 Bound the shutdown save

**E-P0.8; S-P1-7; R-C2. Pulled forward from 3.2.3** because it is an ANR risk on its own. `PlaybackPersistence.flushAndClose()` runs `runBlocking { withTimeoutOrNull(1500) { withContext(io) { persist(pending) } } }` on the main thread from `onDestroy` and `onTaskRemoved`. `persist` takes `writeLock` and writes with synchronous SQLite; neither can be cancelled, and `withContext` does not return until its block ends, so the 1.5 s limit is not enforced when the writer is in the middle of a large queue.

```kotlin
private val flusher = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "queue-flush").apply { isDaemon = true } }

fun flushAndClose(player: Player?) {
    val pending = player?.let(::capture); closed = true
    if (pending == null) return
    val done = java.util.concurrent.CountDownLatch(1)
    flusher.execute { runCatching { persist(pending) }; done.countDown() }
    done.await(FLUSH_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)   // main returns either way
}
```

The executor is the class's own, not `serviceScope`, which is cancelled a few lines later. 3.2.2 later moves this wait onto the acknowledged writer.

**Verify:** writer held beyond 1.5 s: main returns within the limit; the save still lands when the process lives; a second `flushAndClose` is a no-op.

**Phase exit:** deterministic failure sequences and ownership checks pass, followed by the mandatory PR lane. Missing controlled receiver evidence stays open.

## Phase 2 — Main-thread queue and initialization stalls

### 2.1 Prepare immutable queues off main

**S-P0-1.** Capture account/artwork-index inputs, then decode, validate IDs and construct tracks, `MediaItem`s and entry metadata on the preparation lane. `QueueCoordinator.kt` returns an immutable prepared queue. Main validates its ticket and performs player mutations only. Keep all Player calls on its application thread.

Measure Media3 installation separately from app construction. Target app-owned main work below one reference-device frame interval; this is a validation target, not an achieved speedup.

**What is wrong in the code.** The `PLAY_CATALOG_QUEUE` handler (`MusicPlaybackService.kt` 416–426) decodes the request file on `queueDecoder` but then runs all of `queue.playCatalogQueue(player, args, saved, ticket)` on main. For a full replace that function (`QueueCoordinator.kt` 186–231) maps every saved item to a `ProviderTrack`, validates each id, and calls `catalogItem(track)` per track, which builds a `MediaItem` with metadata and extras and asks `offline.indexedArtwork(offline.currentScope, id)` each time. For 2,000 songs that is 2,000 item builds and lookups inside one main-thread block before `setMediaItems`.

**Fix, step by step:**

```kotlin
// QueueCoordinator.kt
internal class PreparedQueue(val tracks: List<ProviderTrack>, val items: List<MediaItem>, val index: Int,
    val shuffle: Boolean, val title: String, val autoplay: Boolean, val automatic: Boolean)

/** Any thread. Touches no Player and no mutable coordinator state. Null means "reject the request", as today. */
fun prepareCatalogQueue(saved: PlaybackSnapshot, args: Bundle, scope: String): PreparedQueue? {
    // Today's validation, unchanged: one bad entry rejects the whole request (ERROR_BAD_VALUE); nothing is silently dropped.
    if (saved.queue.any { !it.mediaId.startsWith("yt:") }) return null
    val tracks = saved.queue.map { q -> ProviderTrack(q.mediaId.removePrefix("yt:"), q.title, q.artist, q.artworkUrl, q.artistId, q.albumId, q.album, q.live, q.music) }
    if (tracks.any { !it.videoId.matches(PLAYABLE_ID) }) return null
    val items = tracks.map { track -> buildCatalogItem(track, newEntryId(), offline.indexedArtwork(scope, track.videoId)) }
    return PreparedQueue(tracks, items, saved.index, saved.shuffle, saved.collectionTitle,
        args.getBoolean("autoplay", true), args.getBoolean("automatic"))
}

/** Main thread. Today's lines 219–231 of the full-replace branch, in the same order, minus the item building. */
fun install(player: Player, prepared: PreparedQueue, ticket: PlaybackCommandOrder.Ticket, stale: () -> Boolean): SessionResult {
    if (stale() || order.superseded(ticket)) return SessionResult(SessionError.INFO_CANCELLED)
    val items = prepared.items; val tracks = prepared.tracks
    player.stop(); resetForNewQueue()
    // Shuffled once, here: the list is the play order from now on, with the chosen song first.
    queueOrder.loaded(prepared.shuffle, if (prepared.shuffle) items.map { it.entryId() } else null)
    player.shuffleModeEnabled = prepared.shuffle; player.repeatMode = Player.REPEAT_MODE_OFF
    queuedIds.addAll(tracks.map { it.videoId })
    if (prepared.shuffle) player.setMediaItems(shuffledAround(items, prepared.index), 0, 0) else player.setMediaItems(items, prepared.index, 0)
    chosenEntry = player.currentMediaItem?.entryId()
    if (prepared.automatic && !tracks[0].isLive) radioSeed = tracks[0].videoId
    player.setPlaylistMetadata(MediaMetadata.Builder().setTitle(prepared.title)
        .setSubtitle(if (prepared.title.isBlank()) "Album order" else "Collection order").build())
    // A pause made after this was asked for wins: the queue loads, silent.
    if (order.autoplay(ticket, prepared.autoplay)) { player.prepare(); player.play() } else player.playWhenReady = false
    persistence().save(player); events.append("album_queue_selected count=${tracks.size}")
    return SessionResult(SessionResult.RESULT_SUCCESS)
}
```

1. Split `catalogItem(track, entryId)` into a pure `buildCatalogItem(track, entryId, artwork: File?)` (no store access, no map writes) and keep `catalogItem` as a thin main-thread wrapper for single-item callers.
2. `offline.currentScope` is read **once on main** before the hop and passed in, so an account switch during preparation cannot mix scopes; `indexedArtwork` is a `ConcurrentHashMap` read and is safe off main.
3. `install` is today's full-replace branch (`QueueCoordinator.kt` 219–231) line for line, with only the item building moved out: `player.stop()` before `resetForNewQueue()`, `queueOrder.loaded(shuffle, ids-or-null)` (its real signature, `QueueOrder.kt:50`), `queuedIds.addAll`, the shuffle order from `shuffledAround`, repeat mode off, `chosenEntry`, the radio seed, the playlist title and subtitle, `order.autoplay(ticket, …)` (a pause made while the queue was being built wins), the save and the `album_queue_selected` event. (Corrected twice on 12 November: earlier sketches always called `play()`, dropped `player.stop()`, `chosenEntry`, `queuedIds` and the event, passed the wrong arguments to `queueOrder.loaded`, silently dropped invalid ids with `mapNotNull`, and said `catalogItem` writes stream headers and SABR keys. It does not; `providerItem` does, later, when a stream is resolved, so nothing of that kind needs moving.)
4. In the service handler: `val prepared = withContext(queueDecoder) { decode(file)?.let { queue.prepareCatalogQueue(it, args, scope) } }`. A null `prepared` answers `SessionError.ERROR_BAD_VALUE`, as today. Otherwise `PerfTrace.block("queue_main") { queue.install(player, prepared, ticket, stale) }`; the `stale()`/`superseded` check stays at the top of `install`, on main, so a newer request still wins. The enqueue-next and replace-position branches need the live player and keep today's path (step 5); route them before the hop by the same `args` keys the service already checks (`replaces`).
5. Only the full-replace branch moves in this step. The play-next and enqueue branches read the live player and are handled in 2.2.
6. Add a `PerfTrace` span around `setMediaItems` alone, so Media3's own cost is recorded apart from the app's.

**Verify:** 1/200/2,000-track replacement, rapid replacement, cancellation, pause during preparation, restore, invalid IDs, ordering and account switches.

### 2.2 Make batch Play next linear

**S-P0-2. Files: `QueueCoordinator.kt`, `ProviderCatalog.kt`, `QueueOrder.kt`.** Snapshot existing IDs/normalized recording keys once; hoist regexes and normalize each candidate once. Preserve duplicate policy. Compute insertion slot once, build the accepted batch off main and apply one `addMediaItems(slot, items)` mutation; register pinned IDs together.

The source example of 500 additions to 1,500 entries performs approximately 750,000 comparisons before repeated insertion scans. Aim for O(N+M) duplicate handling without changing occurrence/order/shuffle semantics.

**R-M7, R-m2.** R confirmed the scan (`indexOfRecording` per candidate) and adds: each comparison calls `queueRecordingKey` twice and each call compiles two `Regex` objects; the batch path lets two uploads of one recording through when both are in the same batch, which the single-song path would refuse; and `m.title.toString()` on a missing title gives the text "null", so two untitled items compare as one recording (also in `replenish`).

```kotlin
val ids = HashSet<String>(); val keys = HashSet<String>()
for (i in 0 until player.mediaItemCount) { val m = player.getMediaItemAt(i)
    ids += m.mediaId
    keys += queueRecordingKey(m.mediaMetadata.title?.toString().orEmpty(), m.mediaMetadata.artist?.toString().orEmpty()) }
val fresh = tracks.filter { ids.add("yt:${it.videoId}") && keys.add(queueRecordingKey(it.title, it.artist)) }
val items = fresh.map(::catalogItem)
player.addMediaItems(queueOrder.nextSlot(player), items); items.forEach(queueOrder::userAdded)
```

Hoist the two expressions in `queueRecordingKey` to top-level `val`s. Refusing same-recording duplicates inside one batch is a small behaviour change that matches the single-song rule; record it in the test.

**Verify:** duplicate IDs/recordings, duplicates within input, manual/pinned entries, shuffle, large batches and supersession.

### 2.3 Separate offline-store construction from readiness

**S-P0-3.** Make `OfflineMusicStore.kt` construction lightweight and own one shared asynchronous initialization result for directories, DB opening/upgrades and reconciliation. Consumers suspend; screens show loading. No constructor monitor may enclose I/O or block main behind warm-up. Preserve reconciliation before transfers.

**What is wrong in the code.** `OfflineMusicStore.get()` builds the store under `synchronized`. The constructor (22–66) creates the root folder and its `init` runs `startupReport = reconcile()` (344–376), which queries SQLite, opens or upgrades the database on first use, walks and sweeps bundle folders and resolves `canonicalPath`s. The first caller is whichever thread asks first; when that is main (the service's `onCreate`, a screen's `remember`), main does the I/O, and any other thread asking meanwhile waits on the monitor.

**Fix, step by step:**

```kotlin
class OfflineMusicStore private constructor(private val context: Context) {
    private val warmUp = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Folders made, database opened and upgraded, interrupted downloads reconciled. Started once, shared by all. */
    private val ready: Deferred<ReconcileReport> = warmUp.async(start = CoroutineStart.LAZY) {
        root.mkdirs()
        // reconcile() is @Synchronized: it holds the store's lock for its whole run
        reconcile().also { if (it != ReconcileReport()) PlaybackEventLog(context).append("download_reconcile …") }
    }
    suspend fun awaitReady(): ReconcileReport = ready.await()
    fun warm() { ready.start() }

    companion object {
        @Volatile private var instance: OfflineMusicStore? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: OfflineMusicStore(context.applicationContext).also { instance = it; it.warm() }   // no I/O under the lock
        }
    }
}
```

1. Remove the `init { startupReport = reconcile() }` block and the folder creation from the constructor. The constructor only stores references; `SQLiteOpenHelper` already opens lazily. `reconcile()` must keep `@Synchronized` (it has it today, line 344) and the `async` must change nothing in the store outside it, so none of the store's other locked write methods (`enqueueSongs`, `update`, `remove`, `listened`) can run in the middle of reconciliation. A write called from another thread during warm-up waits on the lock, as it would have waited on `get()` before; it just must not be called from main (step 3).
2. Callers that must not run before reconciliation call `awaitReady()` first: `OfflineDownloadEngine` before it picks a row to transfer, `DownloadsScreen`'s listing effect, `LibraryShortcuts` counts and `LyricsSearchIndex`. All of these are already in coroutines on I/O.
3. Synchronous main-thread readers stay memory-only: `indexedArtwork` (already an in-memory index) and `currentScope`. Grep for other `OfflineMusicStore.get(…).` calls made from composition or the service's main thread and move each behind `awaitReady()` or onto I/O.
4. If `ready` fails (disk error), keep the exception in the `Deferred`: `awaitReady()` rethrows, the screen shows its error row with Retry, and Retry replaces `ready` with a new `async` under the companion lock.
5. `startupReport` becomes `ready.getCompleted()` for the one diagnostic that reads it, or is logged from inside the `async` as above and removed.
6. Test: construct the store on a test main dispatcher with a file system that fails if touched from main; `get()` returns at once; two concurrent `awaitReady()` calls run `reconcile` once.

**Verify:** cold store, migration, removals, legacy files, concurrent consumers, failure/retry and service startup. Trace monitor waits as well as direct I/O.

**As implemented (12 November):** `get()` creates the store without I/O and starts one shared start-up check (`warm()`, a `CompletableFuture` on `Dispatchers.IO`); `awaitReady()` suspends on it and a failed check is started again by the next caller. Instead of each consumer awaiting, the one invariant that matters is enforced in the store: `beginDownload` waits for the check (off main, before taking the store's lock) and the engine awaits it before choosing rows. Screens need no change: the check's `changed()` raises the revision they already follow. Still open from step 3: store calls made on the main thread can wait on the store's lock while the check runs; moving them off main is a follow-up. Tests that reopen the store now wait for the old instance's check (`resetOfflineStoreForTest`). `PrivacyDataScreenTest` fails about one run in three on the code before this change too (a Compose `LazyList` index error); it is not caused by 2.3.

**Phase exit:** queue contracts preserved, main spans measured independently, no main initialization I/O/lock wait, PR lane passed.

## Phase 3 — Events, persistence and precise invalidation

### 3.1 Dispatch player events by actual change

#### 3.1.1 Service fan-out

**E-P0.1; R-M5.** In `MusicPlaybackService.kt`, exclude volume-only crossfade events from snapshot capture, widget refresh and unrelated lookahead work. Save meaningful queue/seek/transport changes and periodic checkpoints. Coalescing superseded writes alone is not rate limiting.

```kotlin
override fun onEvents(player: Player, events: Player.Events) {
    refreshMediaButtons(); audio.update(); publishState()
    val structural = events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
        Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED,
        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED)
    if (structural) { persistence.save(player); publishWidgets(player, events.contains(Player.EVENT_POSITION_DISCONTINUITY)); sources.lookUpNext(player) }
    tickWidgets(player)
}
```

Check which events the widgets and `lookUpNext` really need before settling the list; the five-second checkpoint stays.

**As implemented (12 November, C1):** `onEvents` still refreshes the media buttons, the audio effects and the published state for every event; saving, widgets, the widget ticker and the look-ahead run only when an event other than volume, device volume, loading, available commands, tracks, audio session or surface size is in the set (`onlyIncidental`). An empty set is not skipped. `Player.Events` wraps an Android `SparseBooleanArray`, so `ServiceEventFanOutTest` tests the flag overload.

#### 3.1.2 Queue projection

**E-P0.1; S-P2-4; R-M5.** In `PlaybackGateway.kt`, rebuild queue rows only for timeline/row-changing metadata events with cached revision information. Refresh selected index, transport and position independently. Equality after allocation does not avoid reconstruction.

R confirmed: the listener's `onEvents` calls `refresh()` with `readQueue = true` for every event, and `entryKey` allocates a `Timeline.Window` per row.

```kotlin
override fun onEvents(player: Player, events: Player.Events) =
    refresh(readQueue = events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_METADATA_CHANGED))
```

Keep the full read on connect. Reuse one `Timeline.Window` in `entryKey`.

**Verify:** blend write/allocation counts with small/large queues. Nonstructural events allocate zero queue rows; edits, metadata, seeks, pause intent and restoration stay correct.

**As implemented (12 November, C2):** `PlaybackGateway.onEvents` reads the queue only when `EVENT_TIMELINE_CHANGED` or `EVENT_MEDIA_METADATA_CHANGED` is in the set; other events keep the same rows (`assertSame` in `PlaybackConnectionTest`). `entryKey` reuses one `Timeline.Window`.

### 3.2 Incremental, acknowledged, nonblocking persistence

#### 3.2.1 Queue body versus checkpoint

**S-P2-1.** Persist queue content by revision; checkpoint position/index/repeat separately. Skip unchanged paused checkpoints; conflate routine positions while preserving ordered owner changes/final commits. Five-second serialization of 2,000 entries creates 1.44 million entry JSON objects/hour before event saves. Make routine checkpoints O(1) in queue size.

**What is wrong in the code.** `PlaybackPersistence.capture` (62–90) reuses the `SavedQueueItem` list while the timeline is unchanged, but every save still goes to `PlaybackSnapshotRepository.save` (`LibraryState.kt:298`), which calls `encodePlaybackSnapshotBounded` (`PlaybackSnapshot.kt` 41–53): a JSON object per queue entry plus a UTF-8 size count, then one row holding the whole text. The service's five-second tick and every structural event do this even when only the position moved.

**Fix, step by step:**

1. Give the captured queue a revision. In `capture`, where `cachedTimeline !== player.currentTimeline` rebuilds `cachedQueue`, also do `queueRevision++`. Carry it in `PendingSnapshot`.
2. Store two things per owner instead of one: the queue body (ids, titles, artwork…) with its revision, and a small checkpoint. Check the snapshot table's columns in `LibraryState.kt` first; the least invasive form is two extra columns on the existing row (`checkpoint TEXT`, `queue_revision INTEGER`) added in a schema upgrade, with the old `payload` column keeping the body.

```kotlin
internal class Checkpoint(val queueRevision: Long, val index: Int, val positionMs: Long, val shuffle: Boolean,
    val repeat: Int, val durationMs: Long)

// PlaybackSnapshotRepository
fun save(ticket: ScopeTicket, pending: PendingSnapshot): StoreOutcome = db.write { d ->
    /* epoch check as now */
    if (written[ticket.scope] != pending.queueRevision) {            // body only when the queue changed
        val payload = encodePlaybackSnapshotBounded(pending.snapshot) ?: return@write StoreOutcome.Failed("too_large")
        putBody(d, ticket.scope, payload, pending.queueRevision); written[ticket.scope] = pending.queueRevision
    }
    putCheckpoint(d, ticket.scope, encodeCheckpoint(pending.checkpoint), wallTime())   // about 100 bytes, O(1)
    StoreOutcome.Done
}
```

3. `load(scope)` reads the body, then applies the checkpoint when its `queueRevision` matches the body's; when it does not (a crash between the two writes cannot happen inside one transaction, but an old row has no checkpoint), it uses the index and position inside the body, exactly as today. Old rows therefore load unchanged and need no migration.
4. Skip a routine save that would change nothing: in `PlaybackPersistence.save`, compare the new checkpoint with the last one queued for that owner and return when equal (a paused player ticking every five seconds). Never skip a `Write.Clear`, an owner change or `flushAndClose`.
5. The writer already drops a routine save when a newer one exists (`lastSave`); keep that, so position saves conflate under load.
6. The `SNAPSHOT_VERSION` "written by a newer build" guard keeps reading the body's version; bump the version only if the body's format changes, which this step does not need.

#### 3.2.2 Writer acknowledgements

**E-P0.8.** Use a coalescing writer with explicit outcomes, acknowledgement sequence and last successful checkpoint in `PlaybackPersistence.kt` / `LibraryState.kt`. Record failed/incomplete saves; preserve epochs, migrations and durability.

**What is wrong in the code.** The writer loop in `PlaybackPersistence.start()` (51–59) wraps each write in `runCatching { … }` and throws the `StoreOutcome` away. A save that returns `Failed("too_large")`, `Stale` or a SQLite error leaves no trace, and nothing knows which capture was the last one really stored.

**Fix, step by step:**

```kotlin
private class Save(val pending: PendingSnapshot, val done: CompletableDeferred<StoreOutcome>? = null) : Write
@Volatile var lastStored: Long = 0; private set           // sequence of the newest capture known to be on disk
private var lastFailure: String? = null

for (write in writes) when (write) {
    is Write.Save -> {
        val outcome = runCatching { persist(write.pending) }.getOrElse { StoreOutcome.Failed(it::class.simpleName ?: "error") }
        if (outcome == StoreOutcome.Done) { lastStored = write.pending.sequence; lastFailure = null }
        else if (outcome is StoreOutcome.Failed && outcome.reason != lastFailure) {       // once per kind, not every five seconds
            lastFailure = outcome.reason; events("queue_save_failed reason=${outcome.reason}")
        }
        write.done?.complete(outcome)
    }
    is Write.Clear -> …
}
```

1. `persist` returns the repository's `StoreOutcome` (it returns nothing useful today); a skipped-because-newer save returns a new `StoreOutcome.Superseded`.
2. Routine saves pass no `done`. `flushAndClose` and the account-switch commit pass one and wait on it, which is what 3.2.3 uses.
3. Expose `lastStored` to the diagnostics screen/event log so a restore that comes back older than expected can be explained.
4. Tests: a repository that fails the next write: one event, `lastStored` unchanged, the following good save advances it; `Stale` is not logged as a failure.

**As implemented (12 November, 3.2.1 and 3.2.2):**

- The checkpoint is `QueueCheckpoint` (index, position, shuffle, repeat, duration) encoded as five comma-separated numbers. Schema version 4 of `library-state.db` adds `checkpoint` and `queue_revision` to `playback_snapshots`. Writing the whole queue replaces the row and so drops any checkpoint; a checkpoint is an `UPDATE … WHERE queue_revision=?`, so a row replaced since (an import, a migration, a save without a revision) gets the whole queue again. Old rows have no checkpoint and load as before.
- `decodePlaybackSnapshotDetailed` takes the checkpoint and uses its fields in place of the queue's own, before `deduplicateRadioSnapshot`, so a radio queue's index is still mapped correctly.
- Queue revisions come from one process-wide counter seeded with the clock, so a new service never reuses a revision the repository has already written. The revision also changes when the radio seed or the collection title changes, since both live in the queue text.
- A routine save that would send the same owner, revision and checkpoint as the last one is not sent; after a failed save the next one is sent again. Commits and the teardown flush are never skipped.
- The writer records outcomes: `lastStored` is the newest capture known to be on disk; a `Failed` outcome is logged once per kind (`queue_save_failed reason=…`) through a new `events` parameter; `Stale` and the new `StoreOutcome.Superseded` are not failures. `lastStored` is not shown on a diagnostics screen yet.

#### 3.2.3 Shutdown without blocking main

**E-P0.8; S-P1-7; R-C2.** The bounded wait itself is done first, in 1.7; what remains here is moving it onto the acknowledged writer. Capture on main, commit on writer and finish explicit shutdown through completion. Keep `onDestroy()` a nonblocking fallback using the latest committed checkpoint. Bound acknowledgement waits without structurally awaiting blocking DB termination. Coroutine timeout around monitors/synchronous SQLite is not a hard I/O deadline.

**Fix, step by step (after 1.7 and 3.2.2):**

1. `flushAndClose` captures on main, sends `Write.Save(pending, done)` to the same channel as every other write (so order is kept and there is one writer), and waits on `done` with the latch-style bound from 1.7. The private `flusher` executor from 1.7 is then removed.
2. To wait without `runBlocking` on a coroutine that may be stuck in SQLite, complete a `CountDownLatch` from `done.invokeOnCompletion { latch.countDown() }` and `latch.await(FLUSH_WAIT_MS, MILLISECONDS)`. Main returns at the bound whether or not the write finished.
3. The writer coroutine must outlive `serviceScope.cancel()` for that last write: run it in the persistence class's own scope (`SupervisorJob() + io`), cancelled by `close()` only after the channel is drained or the bound has passed.
4. `onTaskRemoved` does the explicit flush; `onDestroy` calls the same function, which is a no-op when `closed` is already set, so nothing blocks twice.

**Verify:** writer held beyond 1.5 seconds, storage failure, superseded saves, process death, migrations and owner changes. Main returns within the intended bound and restore uses a known successful checkpoint.

**As implemented (12 November, 3.2.3):** `flushAndClose` and `commit` send `Write.Save(pending, force = true, done)` to the same channel as every routine save. The writer runs in its own `SupervisorJob` scope, so cancelling the service's scope does not stop the last write, and it ends when `flushAndClose` closes the channel. The main thread waits on a latch completed by `done.invokeOnCompletion`, bounded by `FLUSH_WAIT_MS`. The `queue-flush` executor is gone, and the constructor no longer takes the service's scope. If the channel is already closed, `commit` writes directly as before.

### 3.3 Split offline revisions and targeted queries

#### 3.3.1 Independent signals

**E-P0.7; S-P1-3.** Separate listening statistics, download membership/status, per-song progress, artwork and lyrics revisions in `OfflineMusicStore.kt`. Progress updates only its row. Listening must not invalidate file integrity or lyric text. The source's 5 Mbit/s example otherwise generates about 2.4 global invalidations/second.

**What is wrong in the code.** The store has one `revision = MutableStateFlow(0L)` and one `changed()` (line 67) that every write calls through `update()` (99–101). `OfflineDownloadEngine` calls `advance("bytes" to bytes)` every 256 kB (line 154), and the service's `listened()` (379) runs every five seconds. Each bump re-runs every collector: `DownloadsScreen.kt` 193–205 answers by running `verifyComplete` (a file check per finished song), reading and decoding every row, sorting, and `usedBytes` (a directory listing per song).

**Fix, step by step:**

```kotlin
// OfflineMusicStore.kt
/** Rows added, removed, or changed state (queued, complete, failed…), and settings. Lists re-query on this. */
val revision = MutableStateFlow(0L)
/** Bytes received for one song: "scope/id" to bytes. Only that row reads it. */
val progress = MutableStateFlow<Map<String, Long>>(emptyMap())
/** Plays and listening time. Encore and "recently played" read it; download lists do not. */
val statsRevision = MutableStateFlow(0L)
/** Saved lyrics text changed. The lyric search index reads it. */
val lyricsRevision = MutableStateFlow(0L)

private enum class Signal { Membership, Progress, Stats, Lyrics, None }
private fun update(scope: String, id: String, vararg values: Pair<String, Any?>, signal: Signal = Signal.Membership) { …; emit(signal, scope, id, values) }
```

1. Classify each `update(...)` call site by what it changes. `advance("bytes" to bytes)` alone → `Signal.Progress` (writes `progress.update { it + ("$scope/$id" to bytes) }`; remove the entry when the song leaves `Transferring`). `listened()` and `remember()` when the row already exists → `Signal.Stats`. Lyrics writes → `Signal.Lyrics`. State changes, enqueue, remove, settings → `Signal.Membership` (today's behaviour).
2. Still write `bytes` to SQLite on the same 256 kB cadence (resume needs it); only the signal changes.
3. `DownloadsScreen`: key the listing effect on `revision` as now; each row reads its own bytes with `val bytes by remember(key) { store.progress.map { it[key] }.distinctUntilChanged() }.collectAsState(song.bytes)`, so progress recomposes one row and re-queries nothing.
4. `LibraryShortcuts` counts collect `revision`; Encore/history collect `statsRevision`; `CatalogScreens.kt:108` (`downloadsRevision` feeding the lyric search) collects `lyricsRevision` plus `revision`.
5. Combine with 3.3.3's `batch { }`: the batch records which signals were raised and emits each once at the end.

**As implemented (12 November):** signals are `revision` (membership and state), `progress` (a `scope/id` to bytes map), `statsRevision` and `lyricsRevision`; a batch emits each raised signal once. `update()` classifies by the fields written: `bytes` alone is progress; `lyrics` alone raises `lyricsRevision`; `priority` alone raises nothing, since it is read only by the next download run; anything else raises `revision` and drops the song's progress entry. `remember()` raises `revision` only when it adds the row or changes its stored track text, otherwise `statsRevision`; `listened()` and `resetListening()` raise `statsRevision`. Artwork writes stay on `revision`, since the lists show the artwork. Download rows read their own bytes from `progress` (`withProgress`). The lyric search stamp includes `lyricsRevision`, and the privacy screen follows `statsRevision`. Lyric search orders songs by last played; a play no longer rebuilds its index, so that order can be one rebuild old.

#### 3.3.2 Narrow projections and reconciliation

Use SQL summary projections, filtered queries and indexes rather than decoding all song JSON. Maintain storage totals incrementally. Reconcile integrity on entry/relevant file changes. Conflate genuine structural listing requests; cancellation does not instantly stop synchronous DB/filesystem loops. Update `DownloadsScreen.kt`, `LibraryShortcuts.kt` and `LyricsSearch.kt` consumers together.

**Fix, step by step:**

1. **Storage total without listing folders.** `usedBytes` (384) lists the folder of every row it is given, so today's total includes partly downloaded songs, not only finished ones. Keep that. Add a `size INTEGER NOT NULL DEFAULT 0` column holding what the song's folder occupies now: the engine writes it beside the `bytes` progress update while transferring (the partial file's length, same 256 kB cadence), sets it to the bundle's summed file size when the song becomes `Complete` (and when artwork or lyrics are added later), and sets it to 0 when the folder is deleted or swept. A schema upgrade back-fills it once on I/O for existing rows. Then:

```kotlin
fun usedBytes(scope: String = currentScope): Long = db.readableDatabase.rawQuery(
    "SELECT COALESCE(SUM(size),0) FROM songs WHERE scope=?", arrayOf(scope))        // every state, as today
    .use { it.moveToFirst(); it.getLong(0) }
```

Rows hidden for Undo are subtracted by passing their ids (`AND id NOT IN (…)`), keeping feature 26's behaviour.
2. **Integrity on entry, not on every revision.** Move `store.verifyComplete(scopeKey)` out of the `LaunchedEffect(revision, …)` body into a `LaunchedEffect(scopeKey) { withContext(IO) { store.verifyComplete(scopeKey) } }` that runs when the screen opens and after a storage-permission or folder change. Damaged rows it finds raise `revision` themselves, which refreshes the list.
3. **Counts by query.** Where a consumer needs only a number or a flag (`LibraryShortcuts` tiles, "is this song downloaded"), add `countByState(scope)` (`SELECT state, COUNT(*) … GROUP BY state`) and `isComplete(scope, id)` instead of `rows(scope)`, which decodes every row's JSON.
4. **Decode once per row change.** `rows()` (86–98) parses the track JSON for every row on every call. The songs table has no change stamp to compare (corrected 12 November: an earlier version assumed an `updated` column, which does not exist). Cache only the expensive part instead: keep a `HashMap<String, Pair<String, ProviderTrack>>` keyed by `scope/id` holding the row's raw `track` JSON text and the track decoded from it, and reuse the track when the text read from the cursor equals the cached text; the cheap columns (state, bytes, pinned and so on) are read fresh every time. Drop the entry in `remove`; resolve the column indices once before the loop (5.8.5).
5. **Index.** Add `CREATE INDEX IF NOT EXISTS songs_scope_state ON songs(scope, state)` in the same schema upgrade as `size`.
6. **Conflate.** In the listing effect, collect `revision` with `collectLatest` over a `conflate()`d flow so a burst produces one re-query, and call `ensureActive()` between rows inside the store loop so a superseded listing stops early.

**As implemented (12 November):**

1. Done. Schema version 5 of `offline-music.db` adds `size` and the `songs_scope_state` index. `update()` keeps `size` in step: the folder's summed file size when a song becomes complete, otherwise the `bytes` written. `CLEARED` sets it to 0. A damaged song keeps the size of its remaining files. The start-up check re-measures folders it sweeps, and once after the upgrade (the `sizes_filled` preference) it measures every listed song. `usedBytes(scope, shownOnly)` is one `SUM` query; `shownOnly` leaves out removals waiting on Undo. The download engine's budget checks use the same query.
2. Done. `verifyComplete` runs in `LaunchedEffect(provider.authRevision)` on I/O.
3. Done differently: `rows(scope, except = …)` filters states in SQL (Downloads, Library tiles), and `completeTotals` gives the storage tile its sum and count. `isComplete` was not added; the song menu already reads one row.
4. Done. Decoded tracks are cached by `scope/id` together with the text they came from; column positions are resolved once per query.
5. Done (with step 1).
6. Partly done. The listing effect restarts on a new revision, which cancels the earlier listing, and `StateFlow` conflates bursts. `ensureActive()` inside the store's synchronous loops was not added.

Tests: `DownloadBatchTest.progressListeningAndLyricsEachRaiseTheirOwnSignal` and `finishedSongsCountEveryFileInTheirFolder`.

#### 3.3.3 Batch writes in one transaction

**R-M6 (new).** `OfflineMusicStore.enqueueSongs` has no transaction. Per track it runs about five queries and three autocommit writes (`remember` inserts and updates, `enqueue` updates) and raises `revision` three times, so a 500-song playlist is roughly 1,500 commits and 1,500 invalidations. `listened()` raises `revision` twice every five seconds for the same reason (`remember`, then its own). `pauseManual`, `cancelAutomatic` and `removeAll` loop the same way.

```kotlin
private var batching = 0; private var dirty = false
private fun changed() { if (batching > 0) dirty = true else revision.update { it + 1 } }
private inline fun <T> batch(block: () -> T): T {
    val d = db.writableDatabase; d.beginTransaction(); batching++
    try { return block().also { d.setTransactionSuccessful() } }
    finally { batching--; d.endTransaction(); if (batching == 0 && dirty) { dirty = false; revision.update { it + 1 } } }
}
@Synchronized fun enqueueSongs(...) = batch { /* existing body */ }
```

All callers already hold the store's monitor, so the counters need no further guard. File deletions in `remove` stay outside any transaction. This is independent of 3.3.1 and can land first.

**Verify:** 500-song enqueue: one revision change, one transaction, same rows as before; a failure in the middle leaves no partial batch.

**Verify:** large active downloads during playback with Downloads/Library/lyric search visible. Listening causes no rescan; progress affects its row; actual membership/file/artwork/lyric changes refresh matching consumers.

**As implemented (12 November):** `batch(transaction)` wraps `enqueueSongs`, `pauseManual`, `cancelAutomatic` and `listened`. `removeAll` uses `batch(transaction = false)`, because its file deletions must not sit in a transaction. Signals raised inside a batch are emitted once at the end, after the commit. Test: `DownloadBatchTest.aLargePlaylistIsEnqueuedInOneChange` (500 songs, one revision change, same rows; `pauseManual` also raises it once).

### 3.4 Remove redundant presentation work

#### 3.4.1 Lifecycle-aware ticker

**E polling; S-P2-5.** Stop gateway polling in background; foreground polling moves position only during active playback. Events refresh paused state and restart polling. Refresh immediately on return. This removes roughly 120 inactive refreshes/minute while preserving foreground cadence.

**What is wrong in the code.** `PlaybackGateway`'s ticker (143–148) re-posts itself every 500 ms for the life of the controller. `foregrounded()` / `backgrounded()` only flip a flag, so in the background and while paused it still calls `refresh(readQueue = false)`, which builds a full `PlaybackUiState` each time.

**Fix, step by step:**

```kotlin
private var foreground = false
private fun ticking() = foreground && controller?.isPlaying == true

private val ticker = object : Runnable {
    override fun run() { refresh(readQueue = false); if (ticking()) handler.postDelayed(this, 500L) }
}
private fun retick() { handler.removeCallbacks(ticker); if (ticking()) handler.postDelayed(ticker, 500L) }

fun foregrounded() { foreground = true; connect(); refresh(readQueue = false); retick() }   // connect() stays: it reconnects a lost controller
fun backgrounded() { foreground = false; handler.removeCallbacks(ticker) }

private val listener = object : Player.Listener {
    override fun onEvents(player: Player, events: Player.Events) { refresh(/* 3.1.2 */); retick() }
}
```

1. The ticker stops itself when the app is in the background or nothing is playing. Every player event re-evaluates it, so play, resume and reconnect restart it; pause and end stop it.
2. `foregrounded()` keeps today's `connect()` call (line 153), which re-establishes the controller if the service went away in the background, then refreshes once so the seek bar is right on return. When `connect()` has to reconnect, its completion calls `retick()` (step 4).
3. While buffering, `isPlaying` is false; position does not move then, and the `onEvents` for the state change refreshes the UI. If a "buffered ahead" indicator reads the ticker, tick while `playWhenReady && playbackState == STATE_BUFFERING` too.
4. `connect()` calls `retick()` once the controller is ready; `release()` removes callbacks as now.

**As implemented (12 November, C3):** the ticker runs only while the app is in the foreground and the player is playing, or wants to play and is buffering. `retick()` runs after every player event, on connect and on return to the foreground. It starts a tick only when none is waiting, so a blend's many volume events cannot keep pushing the next tick back. `backgrounded()` removes the ticker. Test: `PlaybackConnectionTest` checks `tickScheduled` while paused and across background and foreground.

#### 3.4.2 Process-owned collections

**E JSON; S-P2-6.** Replace transport-triggered preference JSON reloads in `RiffApp.kt` / `LocalCollections.kt` with observable process-owned data. Load/encode on I/O; record logical playback entries rather than each transition to playing. Preserve service-history versus UI-recents semantics.

**What is wrong in the code.** `RiffApp.kt` 146–151 runs `LaunchedEffect(playback.state.mediaId, playback.state.playing) { collections.refresh(); … recordOnlinePlayed(…) }`. `refresh()` (`LocalCollections.kt` 182–187) parses three JSON arrays from SharedPreferences on main (`readProvider`, 127–137, compiling a `Regex` per item) on every play, pause and song change, although this process is the only writer and already holds the lists in memory. `recordOnlinePlayed` then re-encodes up to 200 entries on main.

**Fix, step by step:**

1. Call `collections.refresh()` only where the stored data can differ from memory: once at start-up, when `accountScope` changes, after a restore, and after a local-data import. `LocalDataTransfer.kt` writes `online_favorites`, `online_playlist` and `online_history` straight to the preferences (its `LISTS` map, line 58), so its import must end with a `refresh()`; today the playback effect picks that up by accident. List every writer with `grep -rn "online_favorites\|online_playlist\|online_history" app/src` and confirm each is followed by a refresh before deleting the call from the playback effect.
2. Key the effect on the logical entry, not on transport: `LaunchedEffect(entryId) { if (playing) record… }` using the current entry id from 3.4.3's selector, and record when that entry first reaches playing (`snapshotFlow { playing }.first { it }`), so pause/resume of the same song writes nothing.
3. Do the load and the encode on I/O, publishing on main:

```kotlin
private val disk = Dispatchers.IO.limitedParallelism(1)          // ordered writes
private fun saveProvider(key: String, tracks: List<ProviderTrack>) {
    val scopedKey = accountKey(key) ?: return; val copy = tracks.take(200)
    scope.launch(disk) { prefs.edit().putString(scopedKey, encode(copy)).apply() }
}
suspend fun refresh() { val loaded = withContext(disk) { Loaded(read("online_favorites"), read("online_playlist"), read("online_history")) }
    onlineFavorites = loaded.favorites; … }
```

4. Hoist `Regex("[A-Za-z0-9_-]{11}")` in `readProvider` to the shared constant from 5.8.2.
5. The service's own listening history (`offline.listened`, Encore) is separate and unchanged; this list is only the UI's "recently played" row.

**Verify:** pause/resume same entry, new entries, collection changes, background/foreground, reconnection and account switch.

**As implemented (12 November):** the instance stays per screen (`remember` in `RiffApp`), with no process singleton. The process-owned part is the storage path: one daemon thread does every list encode and write, in order. A list waiting to be written answers reads of its key from memory, so a refresh in between cannot bring back the older list. `clearCollectionScope` and `clearCollectionRecents` drop waiting writes first (`LocalCollections.forget`), so a deletion is not undone by a write still in flight.

1. Done. Writers outside the class were checked: the local-data import, the backup restore, the privacy actions, account merge, and `addToCollections`. Each is followed by a refresh: the privacy screen's callbacks, `RestoreOffer.onRestored`, or the `authRevision`/`storageRevision` effect.
2. Done. The effect is keyed on the current entry (`mediaId` plus the queue entry's id) and records when `playing` first becomes true.
3. Done. The new `reload()` reads on the lists' thread and is used by the account effect, restore and privacy actions. The import and backup callbacks keep the synchronous `refresh()`, because they are non-suspending lambdas that run once per user action.
4. Done with a local constant (`COLLECTION_ID`); 5.8.2's shared constant does not exist yet.

Test: `LocalCollectionsWriteTest`.

#### 3.4.3 Narrow playback-state reads

**S2-P0-2, S2-P2-1 (new).** `PlaybackGateway.state` is one `mutableStateOf(PlaybackUiState())` (line 136). The 500 ms ticker (143–148) calls `refresh()` (235–304), which builds the whole object each time (about 40 fields, `sessionExtras` reads, `toString()` on metadata), then makes a second copy and runs a data-class `equals` that includes the queue list. When any field differs, every scope that read `playback.state` is invalidated. The root `RiffApp()` reads it directly (`RiffApp.kt` 146–169, 213, 243–247), as do `NowPlayingPanel` (`NowPlaying.kt:200`) and `InlineQueue`. 3.1.2 covers the queue rows and 3.4.1 the ticker's lifetime; neither covers this fan-out.

**Fix, step by step (the gateway's public API stays):**

1. **Skip the rebuild on an idle tick.** `refresh(readQueue = false)` from the ticker only needs the position unless something changed. Track that with a flag set by *both* listeners, because session extras (failure, recovery, resolving, sleep deadline, queue revision) arrive through `MediaController.Listener.onExtrasChanged` (173–174), not through `Player.Listener.onEvents`:

```kotlin
private var dirty = true
private val listener = object : Player.Listener {
    override fun onEvents(player: Player, events: Player.Events) { dirty = true; refresh(/* 3.1.2 */) }
}
// connectionListener
override fun onExtrasChanged(controller: MediaController, extras: Bundle) { dirty = true; refresh(readQueue = false) }

private fun refresh(readQueue: Boolean = true) {
    val player = controller ?: return
    if (!readQueue && !dirty) { positionMs = player.currentPosition.coerceAtLeast(0); return }   // the common tick
    dirty = false
    /* existing full build */
}
```

Also set `dirty = true` in `connect()`, `foregrounded()` and any place that writes a locally held field (`notice`, `error`). Fields that change with time alone and are read from `state` (buffered position, a live stream's duration) must either move beside `positionMs` as their own states or be refreshed on a slower tick; list them from the `PlaybackUiState` constructor before making the change.

2. **Take the root out of the fan-out.** Move the effects at `RiffApp.kt` 146–250 that read `playback.state` into a child that returns nothing, so their reads invalidate that child only:

```kotlin
@Composable
private fun PlaybackRootEffects(playback: PlaybackGateway, model: ShellModel, collections: LocalCollections, snackbar: SnackbarHostState, …) {
    val mediaId by remember { derivedStateOf { playback.state.mediaId } }
    val playing by remember { derivedStateOf { playback.state.playing } }
    val error by remember { derivedStateOf { playback.state.error } }
    val notice by remember { derivedStateOf { playback.state.notice } }
    LaunchedEffect(mediaId) { /* miniVisible, sheet, model.mediaChanged */ }
    LaunchedEffect(playing) { /* PerfTrace */ }
    LaunchedEffect(error) { … }; LaunchedEffect(notice) { … }
    /* lyrics preload and app-shortcut effects, each keyed on its own derived values */
}
```

`RiffApp()` calls `PlaybackRootEffects(…)` once and its own body reads no playback field. Where the root's layout needs one value (for example whether there is a current song, for the mini-player slot), read it through `remember { derivedStateOf { playback.state.mediaId.isNotEmpty() } }`: a `derivedStateOf` invalidates its reader only when its result changes.

3. **Same pattern in the two large readers.** In `NowPlayingPanel` (`NowPlaying.kt:200`) and `InlineQueue`, replace `val state = playback.state` at the top with derived selectors for the fields that function itself uses, and pass `playback` (stable) to children, which select their own fields. Do the transport row, title block and like button first; each becomes its own restartable scope.

4. **Seek labels once per second.** `SeekControl` (157–187) reads `playback.positionMs` in composition, so the whole control recomposes every tick, formatting four clocks and building a `TextStyle`:

```kotlin
private val ClockStyle = TextStyle(fontFamily = InterFamily, fontSize = RiffPlayer.time, fontFeatureSettings = RiffText.TABULAR)

val second by remember { derivedStateOf { playback.positionMs / 1000 } }       // changes once a second
val elapsed = remember(second) { playerClock(second * 1000) }
val remaining = remember(second, duration) { playerClock(duration - second * 1000) }
// slider fraction: read positionMs inside the slider's own lambda/draw, e.g. value = { playback.positionMs.toFloat() }
```

Use the two remembered strings for both the labels and the semantics `stateDescription`. Replace `String.format` in `playerClock` (117–122) with integer arithmetic and `padStart`, which also removes the locale lookup.

5. Order: step 1 is self-contained and safe to land first (it cuts the work even before the readers are narrowed); steps 2–4 need 3.1.2's event split to be in place so `dirty` and `readQueue` are decided in one spot.

**As implemented (12 November), steps 1, 2 and 4:**

- **Step 1 (idle tick).** Instead of a `dirty` flag set by both listeners, the listeners keep refreshing at once as before. The ticker calls `tick()`, which only moves `positionMs` unless the state is stale: `commandError` changed, which is the one locally held input written without a refresh of its own. A full rebuild still runs every `FULL_REFRESH_TICKS` (4) ticks, two seconds, for what changes with time alone, such as a live stream's duration.
- **Step 2 (root effects).** The shell's playback effects moved to `PlaybackRootEffects` in `RiffApp.kt`.
- **Step 4 (seek labels).** `SeekControl` reads whole seconds through `derivedStateOf`, one for elapsed and one for remaining. The remaining clock has its own value because rounding it from the elapsed seconds would change its text by a second; `RestoredPositionTest` caught that. Only `SeekSlider` reads the position on every tick. `playerClock` uses integer arithmetic, and the clock style is built once.
- **Step 3 (with C2).** `NowPlayingPanel` reads `playback.state.forPanel()` through `derivedStateOf`: the fields its children read for themselves (transport, sleep timer, problems, queue, position) are set to defaults, so a change to them does not recompose the panel. The transport row is `PlayerTransport` and the sleep countdown and problems are `PlayerStatus`, each reading its own fields. `InlineQueue` reads `forQueue()`, which leaves out play state, position, sleep timer, problems, speed and pitch.

**Verify:** play/pause, buffering, like, shuffle/repeat, song change and queue edits each recompose only their readers (Layout Inspector counts); seek labels, TalkBack `stateDescription`, mini-player and Riff+ replay-peak slider unchanged; position still advances after reconnect.

#### 3.4.4 Callback-driven audio output controls

**S2-P1-1 (new).** `AudioOutputControls` (`AudioOutputControls.kt` 110–124, shown from `NowPlaying.kt:514`) loops every 500 ms on the main dispatcher calling `getStreamVolume`, `getAudioDevicesForAttributes`, `MediaRouter2.systemController.selectedRoutes` and `castingTo(context)`, then writes up to four states. These are synchronous binder calls, several per second, for as long as the player is open.

**Fix, step by step:** replace the `while (true) { …; delay(500) }` loop (88–124) with one read and four listeners, all removed in `onDispose`.

```kotlin
DisposableEffect(audio, router) {
    val main = ContextCompat.getMainExecutor(context); val handler = Handler(Looper.getMainLooper())
    fun read() {
        volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        routed = if (Build.VERSION.SDK_INT >= 33) audio.getAudioDevicesForAttributes(mediaAttributes) else emptyList()
        route = router.systemController.selectedRoutes.firstOrNull()
        castName = if (canCast) castingTo(context) else null
    }
    val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<AudioDeviceInfo>) = read()
        override fun onAudioDevicesRemoved(removed: Array<AudioDeviceInfo>) = read()
    }
    val volumes = object : ContentObserver(handler) { override fun onChange(selfChange: Boolean) = read() }
    val routes = object : MediaRouter2.RouteCallback() { override fun onRoutesUpdated(routes: List<MediaRoute2Info>) = read() }
    val control = object : MediaRouter2.ControllerCallback() { override fun onControllerUpdated(c: MediaRouter2.RoutingController) = read() }
    val transfer = object : MediaRouter2.TransferCallback() { override fun onTransfer(old: MediaRouter2.RoutingController, new: MediaRouter2.RoutingController) = read() }

    audio.registerAudioDeviceCallback(devices, handler)
    context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, volumes)
    router.registerRouteCallback(main, routes, RouteDiscoveryPreference.Builder(emptyList(), false).build())
    router.registerControllerCallback(main, control); router.registerTransferCallback(main, transfer)
    read()
    onDispose {
        audio.unregisterAudioDeviceCallback(devices); context.contentResolver.unregisterContentObserver(volumes)
        router.unregisterRouteCallback(routes); router.unregisterControllerCallback(control); router.unregisterTransferCallback(transfer)
    }
}
```

1. `RouteWatch.kt` (service side, lines 93–124) already uses an `AudioDeviceCallback` and a volume observer; copy its observer registration exactly (same URI and handler) so both sides see volume keys the same way.
2. The route callback uses an empty, passive discovery preference so it does not start an active scan (which costs battery); it only reports changes the system already knows.
3. Cast name: `castingTo(context)` (`CastPicker.kt:51`) reads the Cast singleton's current session without a binder call. Re-read it from a `SessionManagerListener<CastSession>` (`onSessionStarted/Ended/Resumed`) registered in the same effect when `canCast`; both editions that ship Cast share this file, so keep it behind the existing `canCast` seam.
4. While the user drags the in-app volume slider the UI already sets `volume` itself; make `read()` ignore the observer during a drag (a `dragging` flag) so the thumb does not jump.
5. Add `ON_RESUME` to the triggers (`LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { read() }`): volume or route can change while the app is in the background with the listeners detached.

**Verify:** hardware volume keys, Bluetooth connect/disconnect, wired headset, Cast start/stop and speaker fallback all update the row; no periodic work remains while the player is open and idle.

**Phase exit:** no blend-driven structural work, no unrelated index rebuilds, no unchanged paused checkpoints, durable restore and PR lane passed.


**As implemented (12 November):** `AudioOutputControls` reads once, then re-reads on an `AudioDeviceCallback`, a volume `ContentObserver` (same URI and main-thread handler as `RouteWatch`), and passive `MediaRouter2` route, controller and transfer callbacks. All are removed in `onDispose`. For the Cast name, it uses a passive androidx `MediaRouter.Callback` on the Cast selector (`watchCastSessions` in `CastPicker.kt`, no discovery flags) instead of a `SessionManagerListener`, so no Cast SDK listener is needed. The Cast name is read only when `canCast` is true. A `dragging` flag, set by the volume slider and cleared by `onValueChangeFinished`, keeps the observer from moving the thumb. `RouteWatch.kt` needed no change. Not checked on a phone: route switches, Bluetooth connecting and disconnecting, Cast start and stop, and volume keys.

## Phase 4 — Audio preparation, startup and resource lifetimes

### 4.1 Prepare audio inputs outside callbacks

#### 4.1.1 EQ configuration — Plus

**E-P0.2; R-M8.** R confirmed: `process()` calls `eqSections(config)`, builds the section list and runs `preampFor` at the top of every buffer whenever the equalizer is not idle. Hold the result in one immutable object (`sections`, `targetPreamp`, balance gains, `glide`) rebuilt in `configure()` and in the settings setter, published through a `@Volatile` field that `process()` only reads. Compute immutable EQ sections/headroom when settings/sample rate change in `EqualizerProcessor.kt` / `EqualizerCurve.kt`. Remove per-buffer 64-frequency response calculations and temporary lists. Recalculate interpolated coefficients only while smoothing is active; preserve output, gain ramps and headroom.

**Fix, step by step** (`app/src/plus/.../EqualizerProcessor.kt` 55–103, `EqualizerCurve.kt:74`):

```kotlin
/** Everything process() needs that depends only on settings and format. Immutable; rebuilt off the audio thread. */
private class Plan(val sections: List<EqSection>, val targetPreamp: Float, val targetLeft: Float, val targetRight: Float,
    val glide: Float, val passThrough: Boolean)
@Volatile private var plan: Plan = buildPlan()

private fun buildPlan(): Plan {
    val rate = sampleRate.coerceAtLeast(8_000)
    val shaping = eqSections(config); val sections = shaping + bassSwapSection(bassCutDb) + aboveBassSection(aboveBassCutDb)
    val (l, r) = balanceGains(if (config.enabled && channels == 2) config.balance else 0f)
    return Plan(sections, dbToGain(if (config.enabled) preampFor(shaping, rate) else 0f), l, r,
        (1 - exp(-EQ_UPDATE_FRAMES / (EQ_SMOOTH_S * rate))).toFloat(),
        passThrough = !config.enabled && bassCutDb == 0f && aboveBassCutDb == 0f)
}
```

1. Call `plan = buildPlan()` from every place a plan input changes: the `config` setter, the `bassCutDb` / `aboveBassCutDb` setters (Automix moves these during a blend), `configure()` (sample rate, channels) and `reset()`. Turn those fields into properties with setters if they are plain `var`s today.
2. `process()` starts with `val p = plan` and uses `p.sections`, `p.targetPreamp`, `p.targetLeft/Right`, `p.glide`. The four per-buffer lines (`eqSections`, the list concatenation, `preampFor`, which evaluates all sections at 64 probe frequencies, `balanceGains`, `exp`) are deleted from it.
3. Automix writes the bass-cut values many times a second during a blend. Rebuilding the plan on each write is still far cheaper than once per buffer, but keep it off the audio thread: the setters run on the caller's thread. If a blend sets them from the playback thread, compute only the two changed sections there and reuse the previous `shaping` and preamp (the preamp depends on `shaping` alone).
4. `idle()` allocates nothing but scans `gain` each buffer; replace it with `p.passThrough && settled`, where `settled` is a boolean the glide block sets when every `gain[i]`, `preamp`, `left`, `right` has reached its target.
5. Coefficients: inside the `countdown` block, skip `coefficients(i, …)` for a section whose `gain[i]` and `width[i]` did not change in this step (`approach` returned the same value). Once settled, no `tan`/`pow`/`sqrt` runs at all.
6. `sections.forEachIndexed { … }` allocates an iterator and a lambda per call on some runtimes; use an indexed `for` over the list in the audio path.
7. Test: feed the same PCM through the old and new processor across a settings change and a sample-rate change and assert identical output samples (the maths is unchanged; only when it runs moved).

**As implemented (12 November, D1):** `PcmEqualizer` publishes an immutable `Plan` (shaping sections and their preamp, the two Automix cut sections, target preamp and balance, glide factor, pass-through flag) through a `@Volatile` field. The setters, `configure` and `reset` rebuild it under the lock; a change to only the Automix cuts keeps the ten shaping sections and their 64-probe preamp from the previous plan. `process` reads the plan once per buffer, returns the input unchanged when the plan is pass-through and every glide has settled on it, and recomputes a section's coefficients only while its gain or width moves (or for a new plan). Test: `EqualizerPlanTest` compares the output sample for sample with `ReferencePcmEqualizer`, a test-only copy of the old code, across a steady curve, a config change mid-buffer and an Automix blend.

#### 4.1.2 Sing playback buffers — Plus

**E-P0.2; S-P1-4; R-M8.** R confirmed: `usable()` runs from `onFlush()` and `queueInput()` and, when the store's generation moved, calls `SingStore.open()`, which hashes the id, opens and maps the file, and writes its modified time. Prepare/validate instrumental files on an I/O owner and publish readiness atomically. Remove hashing, stat/open, header reads, mapping setup and timestamp updates from `onFlush()`/`queueInput()`. Worker-created mapping alone does not eliminate cold page faults: use a bounded prefilled PCM ring or managed prefetched windows. Keep callbacks to prepared-memory access/mixing, with explicit readiness/seek handling.

**Fix, step by step** (`app/src/plus/.../Sing.kt`: `SingStore.open` 110–125, `SingProcessor.onFlush` 349–358, `usable` 362–368, `queueInput` 370–395):

```kotlin
/** A prepared instrumental, ready to mix. Built on I/O; the audio thread only reads it. */
internal class SingTrack(val mediaId: String, val generation: Int, val sampleRate: Int, val channels: Int, val pcm: ByteBuffer)

internal class SingProcessor(…) {
    @Volatile private var ready: SingTrack? = null             // published by the loader
    private val loader = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loading: Job? = null
    @Volatile private var wanted: String? = null

    /** Any thread, never blocks: it only starts a coroutine. Called from onFlush() and when the Sing switch or the store's generation changes. */
    fun prepare(mediaId: String) {
        if (ready?.mediaId == mediaId || wanted == mediaId) return
        wanted = mediaId; loading?.cancel(); ready = null
        loading = loader.launch {
            val track = SingStore.open(mediaId) ?: return@launch          // hash, open, header, map, setLastModified: all here
            track.pcm.load()                                              // ask the kernel to page the mapping in
            ready = track
        }
    }

    override fun queueInput(input: ByteBuffer) {
        val track = ready                                                 // one volatile read; no file work
        if (track == null || track.mediaId != currentId) { passThrough(input); return }
        mix(input, track)
    }
}
```

1. Remove the `generation != seenGeneration → SingStore.open()` branch from `usable()`; `usable()` becomes `ready?.mediaId == currentId`.
2. The processor itself asks for the load when its stream starts: `onFlush()` resets the read position and calls `prepare(currentId)`, which only launches a coroutine and returns (no file work, nothing held across I/O). Do **not** drive this from the service's media-item transition event (corrected 12 November): with gapless playback the audio processor reaches the next song before that event fires, so the first second or so of every song would play without Sing. The Sing toggle and a collector on the store's generation flow also call `prepare`, so a preparation that finishes mid-song is picked up. To have the track ready at the join rather than shortly after it, also call `prepare` for the next id from the service's existing next-song lookup and keep two slots (`ready` for the current id, `readyNext` for the next); `queueInput` uses whichever matches `currentId`.
3. `MappedByteBuffer.load()` is a hint, and a long song is tens of megabytes; pages can still fault in the callback under memory pressure. If underruns remain in the 0.2 trace, replace the mapping with a bounded ring: the loader reads the next ~2 s of PCM into a preallocated `ByteArray` ahead of the play position and the callback copies from it, falling back to pass-through (not blocking) when the ring is behind, for example right after a seek.
4. On seek (`onFlush` with a new position), the callback passes through until the loader has refilled from the new offset; publish the refilled position atomically with the buffer.
5. Compute `SingStore.file()`'s id hash once per song inside `prepare`, not per call.
6. Test: a `SingStore` that fails if called from the audio thread; toggling Sing, seeking and changing songs never calls it from `queueInput`/`onFlush`.

**As implemented (12 November, D2):** `SingProcessor` keeps instrumentals opened on an I/O scope in a map by media id, for the song playing and the songs that may follow it (the next window with shuffle off and on, since the processor is not told which). `onFlush` and `queueInput` only read the map; a track that is not open yet plays the song itself, and the instrumental glides in once it is. `SingStore.open` calls `MappedByteBuffer.load()` so the pages are read on I/O. Tests: `SingTest` (the helper waits for `preparing()`), and `theAudioThreadNeverOpensAFile`.

#### 4.1.3 Download validation — shared

**E-P0.2.** Move marker/container checks and reads from deferred-source playback-looper preparation to I/O. Return prepared results to the correct looper; preserve format checks/final validation in `PlaybackSources.kt` and `DeferredProviderSource.kt`.

**What is wrong in the code.** `DeferredProviderSource.prepareSourceInternal` launches its resolve lambda on a dispatcher made from the playback looper. The lambda in `PlaybackSources.kt` 123–169 then runs, on that looper: `offline.audio(scope, id)` (file stats), `BundleValidator.problem(local.parentFile!!)` (reads the marker and checks the container), `BundleLoudness.read(...)` (reads a file) and `offline.artwork(...)`. Only the `MusicDiskCache.playable` check a few lines later is wrapped in `withContext(Dispatchers.IO)`. The playback looper is the thread that feeds audio for the song already playing.

**Fix, step by step:**

```kotlin
private class LocalBundle(val audio: File, val problem: BundleProblem?, val loudness: Double?, val artwork: File?)

// in the deferred lambda, replacing the four direct calls
val bundle = withContext(Dispatchers.IO) {
    offline.audio(scope, id)?.let { file ->
        LocalBundle(file, BundleValidator.problem(file.parentFile!!), BundleLoudness.read(file.parentFile!!), offline.artwork(scope, id))
    }
}
// back on the playback looper here: build the MediaItem / MediaSource from `bundle` as now
```

1. One hop to I/O for all four reads, then continue on the looper (the `withContext` returns there), so every Media3 call stays on its thread.
2. Capture `scope` before the hop and compare with `offline.currentScope` after it; if the account changed, fall through to the online path rather than use the bundle.
3. `provider.streamQualityName()` in the same lambda makes a binder call today; 4.6.2 makes it a field read. Until then, include it in the same `withContext`.
4. The validator's verdict is used exactly as before (a damaged bundle falls back to streaming); nothing about format checking changes.

**Verify:** settled/dragged EQ, cold Sing files, seeks, toggles, crossfade and storage contention. Record processor duration, allocation, storage reads and underruns; preserve sound equivalence.

**As implemented (12 November, D3):** the download validator, `markDamaged` and its event run in `localBundle()` inside the resolve lambda's `withContext(Dispatchers.IO)`, together with the stream quality name; the bundle is used only if the offline scope is still the one it was read for.

### 4.2 Bound resolver and stream-resource ownership

**E-P0.10; R-M10.** R confirmed: every `providerItem()` call adds to `sabrSelections` (a new random key each time), `streamHeaders` and `resolvedStreams`; `tailItem()` calls it for each crossfade and `reload()` for each recovery; only `resetForNewQueue()` removes anything. `resolvedStreams` is keyed by `MediaItem`, whose hash covers all its metadata: key it by entry id instead, and record which SABR and header keys an entry owns so they go when the entry is replaced or its tail is released. Reference-count resolved items, headers and SABR bootstraps through source release in `QueueCoordinator.kt`. Retain current/next/active-tail resources; release obsolete copies without waiting for queue reset. Share equivalent direct resources where safe. In `ProviderStreamResolver.kt`, track subscribers and cancel obsolete flights only when no selected/preload consumer remains. Preserve deduplication and deliberate lookahead.

**Fix, step by step** (`QueueCoordinator.kt` maps at 80–95, `providerItem`, `tailItem` 144, `reload` 356, `resetForNewQueue` 157; `ProviderStreamResolver.kt:177`):

```kotlin
/** What one built copy of a queue entry holds. Released together. */
private class EntryResources(val stream: ProviderStream, val sabrKey: String?, val headerKey: String?)
/** entry id (plus ":tail" for the crossfade copy) to its resources. */
private val resources = ConcurrentHashMap<String, EntryResources>()

fun providerItem(entryId: String, stream: ProviderStream, tail: Boolean = false): MediaItem {
    val key = if (tail) "$entryId:tail" else entryId
    release(key)                                             // a rebuilt copy replaces the old one's keys
    val sabrKey = stream.sabr?.let { newSabrKey().also { k -> sabrSelections[k] = it } }
    val headerKey = stream.headers.takeIf { it.isNotEmpty() }?.let { newHeaderKey().also { k -> streamHeaders[k] = it } }
    resources[key] = EntryResources(stream, sabrKey, headerKey)
    return /* build as now, using sabrKey / headerKey */
}

fun release(key: String) { resources.remove(key)?.let { it.sabrKey?.let(sabrSelections::remove); it.headerKey?.let(streamHeaders::remove) } }

/** Main thread, from the service's onEvents for TIMELINE_CHANGED and MEDIA_ITEM_TRANSITION. */
fun trim(player: Player, activeTail: String?) {
    val keep = HashSet<String>()
    for (i in 0 until player.mediaItemCount) keep += player.getMediaItemAt(i).entryId()
    activeTail?.let { keep += "$it:tail" }
    resources.keys.filterNot { it in keep }.forEach(::release)
}
```

1. Replace `resolvedStreams: ConcurrentHashMap<MediaItem, ProviderStream>` with lookups in `resources` by entry id; every reader of `resolvedStreams[item]` becomes `resources[item.entryId()]?.stream`. This also removes hashing a whole `MediaItem` on each lookup.
2. `tailItem()` passes `tail = true`; when the crossfade ends or is abandoned, `Crossfade` calls `queue.release("$entryId:tail")`.
3. `reload()` (recovery) goes through `providerItem` with the same entry id, so the old keys are released by the `release(key)` at the top.
4. A SABR reader that is mid-request still holds its bootstrap by reference once opened, so removing the map entry does not break it; a *new* open with a removed key fails with "session expired", which is the existing recovery path. Confirm in `SabrPlaybackTransport.open` that the bootstrap is captured at open (line 104 does this).
5. `resetForNewQueue()` clears `resources` and both key maps as it clears the old maps today.
6. Resolver flights: give each in-flight resolution in `ProviderStreamResolver` a subscriber count (`Flight(val job: Deferred<ProviderStream>, var users: Int)`); a caller increments on join and decrements in `finally`; when the count reaches zero and the flight is not for the current or next entry, cancel it. A flight with any waiter is never cancelled by another caller's cancellation.
7. Add a debug counter line to the event log on `trim` (`resources=N sabr=N headers=N`) so the long-session check has a number to read.

**Verify:** repeated SABR blends/recovery without queue reset, long sessions and delayed extraction during rapid skips. Resource counts/retained memory return to bounded steady state.

**As implemented (12 November, D4):**

- `resolvedStreams` is keyed by entry id (`item:<mediaId>` for an item without one). Each built copy records its SABR keys and header addresses under a slot (the entry id, or `<entry>:tail` for a crossfade copy). Header addresses are reference-counted, because a main copy and its crossfade copy can share one URL.
- `providerItem` releases the slot's previous copy first, so a recovery or re-prepare replaces keys instead of adding them. `Crossfade` calls the new `tailReleased` in the `finally` that releases its tail player, so an abandoned blend releases too.
- `trim(player)` runs from the service's `onEvents` on `EVENT_TIMELINE_CHANGED`. Main-copy slots and streams of entries no longer in the player are released; crossfade copies are left to the crossfade. When anything went, the event log gets `stream_resources copies=N sabr=N headers=N`.
- Releasing a SABR key also closes its shared acquisition (4.4). `resetForNewQueue` clears everything as before.
- Resolver flights carry a waiter count. A caller that stops waiting decrements it, and the last one cancels the lookup under the lock, removing it from the map first, so no new caller joins a cancelled flight. "Not for the current or next entry" is not checked separately: the look-ahead is itself a waiter, so its flight lives while it waits.
- Test: `QueueCoordinatorTest.streamsAndKeysGoWhenTheirEntryLeavesTheQueue`. The resolver has no unit-test seam (it needs a real context and HTTP stack), so the flight count is checked only by compiling and by the long-session check on the phone.

### 4.3 Remove future work from selected playback startup

#### 4.3.1 Cast

**E-P0.6.** Resolve/start the selected playable item immediately, then fill the receiver queue through bounded background work. Recheck owner, queue revision and receiver identity before applying results. Preserve supported formats and failure handling; apply 1.5 first.

**What is wrong in the code.** `CastSync.send()` (`CastSupport.kt` 163–183) resolves the selected item **and** up to `CAST_AHEAD` following items, one after another, before the single `speaker.setMediaItems(items, 0, start)`. The receiver stays silent until the slowest of those resolutions returns. `topUp()` (186–200) already appends later songs in the background.

**Fix, step by step:**

```kotlin
private fun send(from: Int, position: Long) {
    load?.cancel(); ahead?.cancel()
    val mine = generation; val speaker = remote ?: return                    // generation: 1.5.2
    load = scope.launch {
        val player = local() ?: return@launch
        var index = from; var first: MediaItem? = null
        while (first == null && index in 0 until player.mediaItemCount) {    // the first song the speaker can play
            val item = player.getMediaItemAt(index)
            first = forSpeaker(item); if (first == null) { refused(item); index++ }
        }
        if (mine != generation || !casting || remote !== speaker) return@launch
        if (first == null) { speaker.stop(); return@launch }
        speaker.setMediaItems(listOf(first), 0, if (index == from) position else 0L)
        speaker.prepare(); speaker.playWhenReady = wantPlay
    }.also { it.invokeOnCompletion { cause -> if (cause == null) topUp() } }   // fill the rest behind it
}
```

1. Only the selected song (or the first playable one after it) is resolved before the receiver starts.
2. `topUp()` then adds the next `CAST_AHEAD` songs. Launch its resolutions concurrently with a small limit (`Semaphore(2)`) and append in queue order, so one slow song delays only the ones after it. Add the 1.5.2 `generation` check before its `addMediaItems`.
3. `topUp()` returns early while `load?.isActive == true`; calling it from `invokeOnCompletion` (after `load` has finished) avoids that guard. It is also still called from the speaker's transition events as now.
4. The start position is applied only when the first playable item is the one the user selected; a skipped-to replacement starts at zero (the existing rule, kept).

**Verify:** fast selected resolution with delayed/failing next tracks; selected playback does not wait for them.

**As implemented (12 November, D5):** `send()` resolves only the selected song, or the first one after it the speaker can play, and starts the speaker with that one. When that load finishes, `topUp()` runs from its completion. `topUp()` looks up the next songs two at a time (`Semaphore(2)`) and adds each with `addMediaItem` as soon as the songs before it are added. The owner generation, casting state and speaker are checked before every add. Test: `CastOwnerChangeTest.theSelectedSongStartsWithoutWaitingForTheNextOnes`. Not checked with a real speaker.

#### 4.3.2 Loaded collection selection

**Owner gate (added 12 November).** Today a tap on a song in a playlist that is still loading deliberately waits and shows "starting once all songs load" (`ImmersiveCollection.kt:92`). This item makes the tapped song play at once and adds the rest as pages arrive. That is a visible behaviour change: ask the owner before starting it.

**S-P1-6.** After 1.2 and Phase 2, start the tapped loaded occurrence immediately; append pages under the same queue generation. Preserve authored order, duplicate occurrence IDs, shuffle, cancellation and account ownership. Entire-collection readiness and selected-song playability are different contracts.

**What is wrong in the code.** `ImmersiveCollection.play()` (88–97): when `!complete` it stores `pendingPlay`, shows "starting once all songs load" and returns; the `LaunchedEffect(complete, pendingPlay)` at 98–102 plays after the last page arrives. A tap on a visible row of a long playlist therefore waits for every continuation request.

**Fix, step by step:**

```kotlin
fun play(index: Int? = null, shuffle: Boolean = false) {
    if (tracks.isEmpty()) return
    if (index == null || shuffle) caps.playAll.reason?.let { onNotice(it); return }
    if (!complete && (index == null || shuffle)) { pendingPlay = index to shuffle; onNotice(…); return }   // whole-list requests still wait
    val queue = ordered.mapNotNull { tracks.getOrNull(it.index) }
    val start = if (index == null) 0 else ordered.indexOfFirst { it.index == index }.coerceAtLeast(0)
    if (index != null && !shuffle) queue.getOrNull(start)?.let { SongTaps.tapped("yt:${it.videoId}") }
    val request = playback.playCollection(queue, start, data.title, shuffle)       // returns the request's id
    if (!complete) growing = Growing(request, loaded = queue.size)
}

LaunchedEffect(complete, growing) {
    val g = growing ?: return@LaunchedEffect
    if (!complete) return@LaunchedEffect
    growing = null
    val rest = ordered.mapNotNull { tracks.getOrNull(it.index) }.drop(g.loaded)
    if (rest.isNotEmpty()) playback.appendToCollection(g.request, rest)
}
```

1. A tapped row plays at once from what is loaded. Play and Shuffle (the whole collection) keep waiting, because a shuffle needs the full list to be fair.
2. `appendToCollection(request, tracks)` is a new gateway call backed by a service command that adds the items at the end **only if** the queue still belongs to that request: the service compares the request id it stored when it installed the queue (it already carries `queueRevision`/`queueOwner` in session extras) and drops the append if the user has since replaced the queue, switched account, or the id differs. Reuse 2.2's batched `addMediaItems` and 2.1's off-main preparation.
3. Appending only works when the visible order is the authored order. If `sort` is not `Original` (or `remoteSort` differs), later pages would interleave; in that case keep today's wait. Record this in the notice text if it is ever shown.
4. Later-page duplicates keep their own entry ids (occurrence ids come from `newEntryId()` per item), so a duplicate on page three is appended, not merged.
5. If a later page fails, `complete` never becomes true and nothing is appended; the queue holds the loaded part and the screen shows its existing retry row. After a retry succeeds the effect runs and appends.
6. `tracks` at lines 77–78 is rebuilt on every recomposition; wrap it in `remember(songs, data, playlist, artist, collectionId)` here (also listed in 5.3.1).

**Verify:** delayed second page, selected duplicate, pagination failure, shuffle and user replacement during loading.


**As implemented (12 November, D6; owner approved 12 November):**

- A tapped row in a collection that is still loading plays at once from the loaded part, when the list is in its own order (`Original`, or the sort the service already applied).
- Play, Shuffle and a locally sorted list keep the existing wait and its notice.
- `playGrowingCollection` sends the queue with a `growing` request id. `install` stores it as `growingCollection`, and any other new queue (`resetForNewQueue`) clears it.
- When every page has arrived, the screen sends the rest with `appendTo` = that id. The service adds the songs at the end, each with its own entry (duplicates included), saves the queue, and closes the request.
- An append whose id does not match is dropped (`collection_append_dropped`). That covers a replaced queue, an account switch, a car queue, or a second append.
- The whole queue is still capped at 2,000 songs.
- Not done: if the screen is left before the last page arrives, the rest is never appended, and the queue keeps the loaded part.
- Test: `QueueCoordinatorTest.theRestOfAGrowingCollectionJoinsOnlyTheQueueItsRequestInstalled`.
- Not checked on the phone.

### 4.4 Preserve SABR acquisition across reopenings

**S-P1-8.** Share representation-scoped acquisition/acquired bytes across readers in `SabrPlaybackTransport.kt`. A nonzero reopen/cache hole should attach to acquired data rather than reacquire/discard the encoded prefix. Any segment/time resume extension must preserve generated-container layout and seek index. Whole-track caching cannot make first acquisition of future bytes instantaneous. Coordinate lifetime with 4.2.

**What is wrong in the code.** `SabrDataSource.open` (`SabrPlaybackTransport.kt` 102–139) starts a fresh `SabrAudioStream(http, bootstrap).chunks()` for every open and, when `dataSpec.position > 0`, counts through the stream from byte zero, sending nothing until `emittedBytes > firstByte` (120–127). A reopen at 3 MB (a cache hole, a seek past the cached part, a retry) downloads and throws away the first 3 MB again before any audio arrives.

**Fix, step by step:**

```kotlin
/** One download of one representation, shared by every reader of the same bootstrap key. */
internal class SabrAcquisition(private val start: (suspend (ByteArray) -> Unit) -> Job) {
    private val spool = SabrSpool()                    // bytes received so far, in order; see step 2
    private var readers = 0; private var producer: Job? = null

    @Synchronized fun attach() { readers++; if (producer == null) producer = start { spool.append(it) } }
    @Synchronized fun detach() { if (--readers == 0) scheduleClose() }      // short grace, then cancel and free
    /** Blocks until byte [offset] is available, the stream ends (-1), or it fails. */
    fun read(offset: Long, into: ByteArray, at: Int, length: Int): Int = spool.read(offset, into, at, length)
}
private val acquisitions = ConcurrentHashMap<String, SabrAcquisition>()      // key: dataSpec.uri.host (the bootstrap key)
```

1. `open()` looks up or creates the acquisition for `dataSpec.uri.host`, calls `attach()`, and sets `readOffset = dataSpec.position`. `read()` becomes `acquisition.read(readOffset, …)` and advances `readOffset`. `close()` calls `detach()`. The private channel, `currentChunk` and the skip-counting loop go.
2. `SabrSpool`: append-only storage with random read. Keep it in memory as a list of the received chunks with a running offset index (binary search by offset) up to a cap (for example 8 MiB), then spill to a file in `cacheDir/sabr-spool/` so a long song does not sit in RAM. `read` waits on a monitor/condition when `offset` is beyond what has arrived, and returns `-1` once the producer has finished and `offset` is at the end. A producer failure is stored and rethrown to every waiting reader as the existing `SabrPlaybackFailure`.
3. A reopen at an offset that has already arrived returns bytes immediately. A reopen ahead of the producer waits for it, which is no slower than today and no longer starts a second download.
4. Lifetime: `detach()` at zero readers starts a grace timer (about 10 s; Media3 closes and reopens around seeks); if nobody attaches, cancel the producer and delete the spool. 4.2's `release(entryId)` closes the acquisition for that entry's SABR key at once. Clear all on `resetForNewQueue()`.
5. The generated container's layout and seek index are produced by `SabrAudioStream` and are unchanged, because the byte stream is the same one, just kept instead of discarded. Jumping the *network* stream forward by segment (so a far seek does not wait for the bytes in between) is a separate, larger change: it must reproduce identical byte offsets for the container; leave it out unless measurement after this step still shows far seeks as a problem.
6. Fault injection (`SabrFaultInjection.consume()`) stays in the producer, so the recovery tests still trigger it once per acquisition.
7. Tests: open at 0, read 1 MB, close, open at 512 kB → no second network request and correct bytes; two readers at different offsets; producer failure reaches both; grace expiry frees the spool.

**Verify:** cold/warm/partial cache, holes, forward/backward seeks, recovery, representation change and network loss.

**As implemented (12 November, D7):**

- New `SabrAcquisition.kt`. `SabrAcquisitions` keeps one `SabrAcquisition` per `scheme:key`. Readers attach and detach; the download runs at most 512 KiB past the furthest reader, close to the old per-reader channel.
- `SabrSpool` keeps the first 8 MiB in memory and spills the rest to `cacheDir/sabr-spool/`. The service clears that folder at start-up and then sets it.
- A reader waits on a condition, re-checked every 250 ms against its own open state. A producer failure reaches every reader as `SabrPlaybackFailure`, after the bytes that did arrive. With no readers, the acquisition is freed after a 10-second grace period.
- `SabrAudioDataSource` now only keeps an offset; the per-open channel and the skip-counting loop are gone. Fault injection stays in the producer.
- Tests: `SabrAcquisitionTest`. It covers a reopen at 512 kB with one download, reads into the spilled part, two readers at different offsets, a failure reaching both readers, the grace period freeing the bytes, and the registry sharing one download per key.
- Not checked on the phone: seeks, cache holes, recovery, network loss.

### 4.5 Measure playback RAM before policy changes

**E RAM observation.** The 15-minute forward allowance, 48 MiB target and five-minute back buffer are bounded settings, not fixed RSS or proof of a leak. Measure main/tail allocators, artwork and native memory. Evaluate bounded RAM plus disk prefetch only while preserving whole-song caching, seeks and weak-network playback.

**Method, step by step (measurement only; no setting changes in this step):**

1. On the reference phone, play one long song, then a queue with crossfade on, each for ten minutes. Every 30 s record `adb shell dumpsys meminfo <package>` (Java heap, native heap, graphics, total PSS).
2. In a debug build, log from the service every 30 s: `DefaultAllocator.totalBytesAllocated` for the main and the tail player, `player.totalBufferedDuration`, and Coil's memory-cache size.
3. Repeat with the player screen open and closed (artwork and backdrop bitmaps), and after ten song changes (to see whether anything grows without bound, which 4.2 addresses).
4. Put the table in `docs/quality/performance.md`. Only then decide whether to lower the 48 MiB target or the back buffer; any such change is a separate task with its own seek and weak-network checks.

### 4.6 Shorten the rest of the start path

**S2 (new).** Four items on the tap-to-sound and next-song paths that 4.1–4.4 do not reach. Magnitudes are unmeasured; record tap-to-sound (0.2) before and after each.

#### 4.6.1 Preload the next song without crossfade

**S2-P1-2.** `Crossfade.kt` 274–280 sets `ExoPlayer.PreloadConfiguration(12_000_000L)` only when crossfade is on; otherwise `PreloadConfiguration.DEFAULT`. `PlaybackSources.lookUpNext` (67–86) resolves only the next entry's address. With crossfade off, a skip to the next song pays connection, first range request and container parse before sound. Set a small preload target (3–5 s) when crossfade is off, none under Data Saver or on a metered network. This holds a second buffer, so it waits for 4.5's numbers and must keep whole-song caching and the 4.2 release rules.

**Fix, step by step:**

```kotlin
// Crossfade.kt, in the monitor loop that already applies the configuration when the preference changes
private const val GAPLESS_PRELOAD_US = 4_000_000L           // 4 s: enough to open the stream and parse the container

private fun preloadFor(crossfade: Boolean, saver: Boolean, metered: Boolean) = when {
    crossfade -> ExoPlayer.PreloadConfiguration(12_000_000L)                 // as now
    saver || metered -> ExoPlayer.PreloadConfiguration.DEFAULT               // nothing extra on paid data
    else -> ExoPlayer.PreloadConfiguration(GAPLESS_PRELOAD_US)
}
val wanted = preloadFor(enabled, dataSaver.enabled, network.metered)
if (wanted != applied) { main.setPreloadConfiguration(wanted); applied = wanted }
```

1. `network.metered` is 4.6.2's field; `dataSaver.enabled` is the `streaming_data` / `enabled` preference. Re-evaluate when either changes as well as when the crossfade preference does (the loop already polls; add the two values to what it compares).
2. Compare by the duration value, not object identity, if `PreloadConfiguration` has no `equals`; keep the last applied microsecond value in a `Long`.
3. The preloaded period reads through the same `CacheDataSource`, so those bytes land in the whole-song cache and are not downloaded twice when the song starts.
4. The preload resolves the next entry's stream earlier than `lookUpNext` does today; make sure the entry built for it goes through 4.2's `providerItem` so its resources are released if the user skips elsewhere.
5. Gate: record RSS and the allocator's size from 4.5 with the 4 s preload on; if the second buffer costs more than the owner accepts on the reference phone, drop to 2 s or leave it off below a memory class threshold (`ActivityManager.isLowRamDevice`).

#### 4.6.2 Metered state and quality without a binder call

**S2-P1-6.** `ProviderStreamResolver.chosenQuality` (60–62) calls `ConnectivityManager.isActiveNetworkMetered` on every lookup, which is a synchronous binder call to the system server; `streamQualityName()` (64) runs on main at `PlaybackSources.kt:99` and on the playback looper at 149. Line 215 compiles `Regex("[A-Za-z0-9_-]{11}")` per lookup (use 5.8.2's constant). **Correction to the first write-up:** the SharedPreferences reads in the same function are in-memory map reads once the file is loaded and are not the cost; only the binder call and the regex are.

**Fix, step by step:**

```kotlin
/** Whether the default network is metered, kept current by the system. Readable from any thread without a binder call. */
internal class MeteredWatch(context: Context) {
    @Volatile var metered = true; private set                 // assume metered until told otherwise (the safe default)
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        }
        override fun onLost(network: Network) { metered = true }
    }
    fun start() { manager?.let { metered = it.isActiveNetworkMetered; it.registerDefaultNetworkCallback(callback) } }   // once, off main
    fun stop() { manager?.unregisterNetworkCallback(callback) }
}

// ProviderStreamResolver
private fun chosenQuality(download: Boolean) = streamingAudioQuality(dataSaverPrefs.getBoolean("enabled", false), download,
    networkSongQuality(dataSaverPrefs, network.metered))
```

1. Create one `MeteredWatch` in `AppContainer`, call `start()` from the resolver's existing two-second prewarm coroutine (I/O), and never `stop()` it for the life of the process (one callback, no polling).
2. `registerDefaultNetworkCallback` needs `ACCESS_NETWORK_STATE`; the manifest already has it if `isActiveNetworkMetered` works today. Confirm with `grep ACCESS_NETWORK_STATE app/src/main/AndroidManifest.xml`.
3. `isActiveNetworkMetered != false` treated "unknown" as metered; the field's initial `true` and `onLost` keep that rule.
4. Replace the inline `Regex` at line 215 with the shared `VIDEO_ID` constant (5.8.2).
5. 4.6.1 and the download engine's own metered checks can read the same field.
6. Test: a fake `MeteredWatch` flips while a lookup is pending; the next lookup uses the new quality; no `ConnectivityManager` call is made from the lookup path.

**As implemented (12 November, D9):** new `MeteredNetwork` object. `start` reads `isActiveNetworkMetered` once, then follows `registerDefaultNetworkCallback`; unknown and lost count as metered. `metered(context)` starts the watch the first time it is called, so the first lookup never sees the default before the real state. The resolver's quality choice and the Encore genre lookup read it. `PlayerDeckParts` still reads the system state in composition; left as is. The video-id regex is a compiled private constant in the resolver; 5.8.2's shared constant does not exist yet. Test: `MeteredNetworkTest`.

#### 4.6.3 Open the disk cache before the first play

**S2-P2-3.** `MusicDiskCache` creates its `SimpleCache` lazily; the first users are in the play path (`PlaybackSources.kt` 105, 150, 165). The cache has no size cap (`FreeSpaceCacheEvictor` keeps 2 GiB free), so the index load can be large. Touch it on I/O from the resolver's existing two-second prewarm.

**Fix, step by step:**

```kotlin
// ProviderStreamResolver.kt, beside `runtimeScope.launch { dependencies.wait(2000); prewarm("start") }` (line 111)
runtimeScope.launch(Dispatchers.IO) {
    runCatching { MusicDiskCache.get(appContext); MusicDiskCache.index(appContext) }      // opens SimpleCache and loads its index
        .onFailure { events("disk_cache_warm_failed type=${it.javaClass.simpleName}") }
}
```

1. `MusicDiskCache.get` is already safe to call from any thread (it builds lazily under its own lock); this only moves the first call off the play path. If the first play arrives while the warm-up is running, it waits on the same lock for the remainder instead of doing the whole load itself.
2. Do not delay it by two seconds like the provider prewarm: start it as soon as the service is created, since a widget or notification tap can ask for playback immediately.
3. Record the load time once in the event log (`disk_cache_ready ms=…`), so 0.2's tap-to-sound numbers can show whether this was ever on the critical path.

**As implemented (12 November, D10):** the resolver's `init` launches one I/O job, without the prewarm's two-second wait, that starts `MeteredNetwork`, opens `MusicDiskCache` and its stream index, and logs `disk_cache_ready ms=…` (or `disk_cache_warm_failed`). It runs under the same condition as the prewarm (the solver bridge is installed and background provider work is enabled). An ungated first version ran in every JVM UI test that built the resolver, and three PR lane runs then failed on different UI tests that timed out.

#### 4.6.4 Small queues in the command

**S2-P2-4.** `PlaybackGateway.sendCatalogQueue` (434–468) encodes every play, including one song from `playSong`, to `cacheDir/queue-request-<uuid>.json` on a serial I/O lane; the service reads the file back before `prepare`. Below a size threshold (for example 50 items), put the encoded queue in the command Bundle; keep the file for large queues. Do it on top of 2.1 so the service has one decode path.

**Fix, step by step:**

```kotlin
// PlaybackGateway.sendCatalogQueue
private const val INLINE_QUEUE_BYTES = 64 * 1024               // far below the 1 MiB binder limit, shared with other traffic

val payload = encodePlaybackSnapshotBounded(snapshot) ?: return fail("too_large")
val args = baseArgs()
if (payload.length <= INLINE_QUEUE_BYTES / 2) args.putString("queueInline", payload)       // chars ≤ bytes/2 keeps UTF-16 parcel size bounded
else { val file = File(cacheDir, "queue-request-${UUID.randomUUID()}.json"); withContext(requestLane) { file.writeText(payload) }
       args.putString("queueFile", file.name) }
controller.sendCustomCommand(PLAY_CATALOG_QUEUE, args)

// MusicPlaybackService, PLAY_CATALOG_QUEUE
val text: String? = args.getString("queueInline")
    ?: args.getString("queueFile")?.takeIf(QUEUE_FILE::matches)?.let { name -> withContext(queueDecoder) { readAndDelete(name) } }
val prepared = withContext(queueDecoder) { text?.let(::decodePlaybackSnapshot)?.let { queue.prepareCatalogQueue(it, args, scope) } }
```

1. Threshold by encoded size, not item count: a parcel stores a Java string as UTF-16, so 32 k characters is about 64 KiB on the wire. A one-song tap is a few hundred bytes; a 50-song album is roughly 15–20 kB.
2. For the inline case the encode still runs on `requestLane` (it is ordered with other requests there); only the file write and the service's file read disappear.
3. The service validates the inline text exactly as it validates the file's (same decoder, same id checks in `prepareCatalogQueue`); a controller from another package is already rejected by the existing package/uid check, so the inline path adds no new trust.
4. `QUEUE_FILE` is the hoisted `Regex("queue-request-[a-f0-9-]{36}\\.json")` from 5.8.2.
5. Test: a one-song request sends no file and plays; a 2,000-song request uses the file; a request with both keys prefers inline and deletes nothing.

**Verify:** cold and warm tap-to-sound, skip-next with crossfade off and on, metered/unmetered switch mid-session, Data Saver, quality preference change, large queue (file path) and one-song tap (inline path), account switch.

**Phase exit:** equivalent audio, prompt selected startup, correct cache/recovery behavior, bounded obsolete work and mandatory PR lane passed.

**As implemented (12 November, D11):** `sendCatalogQueue` puts a queue whose encoded text is at most `INLINE_QUEUE_CHARS` (32 k characters, about 64 KiB in a parcel) in the command as `queueInline`, and writes a file only for a larger queue. The service accepts either, with the file-name pattern compiled once (`QUEUE_FILE`). Both go through `readQueueRequest`: an inline queue wins and leaves any file alone, and a file is size-checked, read and deleted. Test: `QueueRequestTest`. On the phone, check the tap-to-sound numbers for a one-song tap and a large playlist.

## Phase 5 — Existing rendering, artwork and UI improvements

### 5.1 Cache glass resources and use one fresh capture owner

**Cut down (owner, 11 November 2026):** Kyant replaces this renderer in 0.40.0, so only the `GlassKey` cache below is done, which gives E2 a fair baseline. The single pre-draw owner and once-per-frame read are dropped, along with the rest of this section's coalescing work.

**E Glass; S-P1-2.** In `RiffGlass.kt`, retain effect chains, paths, geometry and rim gradients keyed by size, density, spec, radius and zoom. Unchanged geometry/style should make zero effect-factory calls per redraw. Then coalesce pre-draw/draw sampling by frame/geometry generation so required fresh content is sampled once.

**R-M9.** R confirmed in `riffGlass`'s `drawWithContent`: a new `Path`, `Density` and gradient `Brush` per draw; `layer.renderEffect = glassEffect(...)` per draw, which makes a new blur and, with the lens, a new runtime-shader effect; `piece.read(layer, page)` in the draw and again in the piece's own `OnPreDrawListener`; and one such listener per piece of glass.

```kotlin
private data class GlassKey(val size: Size, val radius: Float, val spec: GlassSpec, val density: Float, val fontScale: Float, val zoom: Float)
// in drawWithContent
val key = GlassKey(size, radius, spec, density, fontScale, zoom())
if (key != piece.key) {
    piece.key = key
    piece.path = Path().apply { addRoundRect(shape) }
    piece.rim = Brush.verticalGradient(/* as now */)
    piece.density = Density(density, fontScale)
    layer.renderEffect = glassEffect(piece, spec, blur, reach, size.width, size.height, radius, density, key.zoom)
}
```

For the single read: give `RiffBackdrop` one pre-draw listener that stamps a frame number and asks its readers to record; a piece that already recorded for that frame skips the second read in its draw. A zooming lens changes the key every frame by design; that is the one case that still rebuilds.

Preserve scrolling freshness and cross-window invalidation. Stale-background and recursive-capture regressions are acceptance cases. Compare CPU composition/layout, native allocations, layer count, GPU time and missed deadlines. This supplies an optimized-current-renderer baseline; Kyant is not presumed faster.

### 5.2 Defer player morph geometry

**S-P1-1.** Keep the expanded player measured at final size in `PlayerPresentation.kt`. Put interpolated placement/clipping in a layout/modifier node; read progress in layer callbacks for transforms/alpha. Composition observes discrete visibility/interaction thresholds. Changing only offsets does not fix changing width/height measurement.

**What is wrong in the code.** `PlayerMorphHost` (`PlayerPresentation.kt` 265–348) starts with `val p = progress().coerceIn(0f, 1f)` in composition (line 272). Every frame of the open/close gesture therefore recomposes the whole host: it recomputes `x, y, w, h`, builds a new `RoundedCornerShape`, new `Color` backgrounds and a border, and applies `Modifier.offset(x, y).width(w).height(h)` (328), which changes the box's size and so remeasures it. The flying copies (389–445) are positioned the same way.

**Fix, step by step:**

```kotlin
// 1. Composition sees only thresholds, which change twice per gesture, not every frame
val shown by remember(progress) { derivedStateOf { progress() > .001f } }
val settled by remember(progress) { derivedStateOf { progress() >= .999f } }

// 2. Size and place in the layout phase
Box(Modifier
    .layout { measurable, constraints ->
        val g = morphGeometry(progress().coerceIn(0f, 1f))                 // read here: invalidates layout, not composition
        val w = lerp(miniWidthPx, constraints.maxWidth.toFloat(), g).roundToInt()
        val h = lerp(miniHeightPx, constraints.maxHeight.toFloat(), g).roundToInt()
        val placeable = measurable.measure(Constraints.fixed(w, h))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.place((miniXPx * (1f - g)).roundToInt(), lerp(miniYPx, 0f, g).roundToInt())
        }
    }
    // 3. Shape, fill and rim in the draw phase
    .graphicsLayer { val g = morphGeometry(progress().coerceIn(0f, 1f)); clip = true; shape = RoundedCornerShape(32.dp.toPx() * (1f - g)) }
    .drawBehind { val p = progress().coerceIn(0f, 1f)
        drawRect(if (solidControls) SolidFill.copy(alpha = motionRamp(p, .02f, .1f)) else Color.Black.copy(alpha = p)) }
    .drawWithContent { drawContent(); drawMorphRim(morphBorderAlpha(progress().coerceIn(0f, 1f))) }
) {
    if (shown) Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
        .requiredWidth(fullWidth).requiredHeight(fullHeight)
        .then(if (!settled) Modifier.clearAndSetSemantics { } else Modifier)
        .graphicsLayer { alpha = motionRamp(progress().coerceIn(0f, 1f), .08f, .63f) }) {
        NowPlayingPanel(…, interactive = settled, …)
    }
}
```

1. The inner panel already has `requiredWidth(fullWidth).requiredHeight(fullHeight)`, so its own constraints do not change while the outer box grows. Compose skips remeasuring a child whose constraints are unchanged; only the outer box's cheap `layout` block runs per frame. This is what makes changing width and height affordable; an offset-only change would not have fixed it.
2. Replace `.border(1.dp, White.copy(alpha = …), shape)` with a small `drawMorphRim` that strokes the same rounded rect in `drawWithContent`; `border` takes its colour and shape in composition.
3. Convert the mini bounds (`miniBounds`, `miniElementBounds`) to pixels once in composition (they change only when the mini-player is laid out) and capture them in the layout block.
4. Flying copies (389–445): position each with `Modifier.offset { IntOffset(x(progress()), y(progress())) }` (the lambda form runs in layout) and fade with `graphicsLayer { alpha = morphCopyAlpha(progress()) }`. Their size interpolation, if any, uses the same `layout { }` pattern or `graphicsLayer { scaleX; scaleY }` with a fixed measured size.
5. `panelTransport` and `panelHandoff` are already lambdas; keep passing them so `NowPlayingPanel` reads them in its own layer blocks.
6. Check with Layout Inspector's recomposition counts: during a drag, `PlayerMorphHost` and `NowPlayingPanel` should show 0–2 recompositions (the two thresholds), not one per frame.
7. Reduced motion and predictive back drive the same `progress` lambda and need no separate path.

**As implemented (12 November, E3):** `PlayerMorphHost` reads progress through `pNow`/`tNow` lambdas. `shown`, `settled` and `moving` are `derivedStateOf`, so composition sees only those three switches. The container is placed in `layout {}` with fixed constraints, shaped and clipped in `graphicsLayer`, filled in `drawBehind` and rimmed in `drawWithContent` (the `border` modifier is gone). The flying copies move with `offset {}` and a private `morphSize {}` layout helper, with alpha and scale read in `graphicsLayer`. `PlayerArtwork` gained an overload whose `blend` is read while drawing. Test: `PlayerFixesTest.draggingTheMorphMovesTheCopiesWithoutRecomposingTheHost` (state reads while idle: 0; while moving: at most 12, down from 92). Not yet seen on the phone.

### 5.3 Retain projections and lazy identity

#### 5.3.1 Query and sort work

**S-P2-2.** Skip normalization for empty searches and create `Collator` only for relevant sorts in `CollectionTools.kt`. Retain Downloads projections and collection playback mappings by actual data/query/filter/sort inputs. Precompute normalized text on row changes; use a latest-result worker for large projections.

**What is wrong in the code.** `collectionView` (`CollectionTools.kt` 25–42) always runs `searchKey` (NFKD normalize, a `Regex` compiled per call, lowercase) on every row and always creates a `Collator`, even for an empty query in authored order, which is the default view. `DownloadsScreen.kt` 207–210 calls it, and builds `ready`, `tracks` and `filtered`, directly in composition, so every recomposition of that screen repeats them. `ImmersiveCollection.kt` 77–78 rebuilds the `tracks` mapping the same way.

**Fix, step by step:**

```kotlin
private val MARKS = Regex("\\p{M}+"); private val SPACES = Regex("\\s+")
private fun searchKey(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKD).replace(MARKS, "").lowercase(Locale.ROOT)

internal fun <T> collectionView(rows: List<T>, query: String, sort: CollectionSort, …): List<IndexedValue<T>> {
    val terms = if (query.isBlank()) emptyList() else searchKey(query).split(SPACES).filter { it.isNotBlank() }
    val filtered = if (terms.isEmpty()) rows.withIndex().toList()
        else rows.withIndex().filter { row -> val text = searchKey(title(row.value) + " " + artist(row.value)); terms.all(text::contains) }
    if (sort == CollectionSort.Original || sort == CollectionSort.TopVoted) return filtered
    val collator by lazy { Collator.getInstance().apply { strength = Collator.PRIMARY } }     // only Title/Artist/Album need it
    …
}
```

1. Empty query: no normalization at all. Authored order: return before any comparator or `Collator` exists. `Newest`/`Oldest` never touch the collator because it is lazy.
2. `DownloadsScreen`: wrap the derived lists:

```kotlin
val ready = remember(entries) { entries.filter { it.ready } }
val tracks = remember(ready) { ready.map { it.song.track } }
val visible = remember(entries, filter, query, sort) {
    val filtered = entries.filter { filter == "All" || if (filter == "Downloaded") it.ready else !it.ready }
    collectionView(filtered, query, sort, { it.song.track.title }, { it.song.track.artist }, { it.song.downloadedAt.takeIf { d -> d > 0 } }).map { it.value }
}
```

3. `ImmersiveCollection`: `val tracks = remember(songs, data, playlist, artist, collectionId) { … }`.
4. For typing in a large list, precompute each row's search key once when the rows change (`remember(rows) { rows.map { searchKey(title + " " + artist) } }`) and pass the keys in, so each keystroke is a `contains` per row with no normalization. Sorting by title with a `Collator` is the remaining cost; for lists above about 1,000 rows compute `collator.getCollationKey(title)` once per row and compare keys.
5. Only if a 2,000-row sort still shows in a trace: move the projection into `produceState(initial, rows, query, sort) { value = withContext(Dispatchers.Default) { … } }`, which also drops superseded results.

#### 5.3.2 Stable occurrence identities

**S-P2-7.** Replace index-derived shelf/card keys in `HomeFeed.kt` and `ArtistShelfScreen.kt` with stable section/occurrence identities assigned at ingestion, preserving legitimate duplicates. Set content types for headers, shelves, cards, loading and state rows.

**What is wrong in the code.** Home shelves are keyed `"shelf:$index"` (`HomeFeed.kt` 172–176) and cards `"$index:${card.key()}"` (`HomeFeed.kt:304`, `ArtistShelfScreen.kt:88`). When a shelf is inserted above (the Sunday Encore card, "recently played", a refresh that reorders), every later key changes, so Compose disposes and recreates those items: scroll positions of inner rows, image requests and remembered state are lost and everything recomposes.

**Fix, step by step:**

```kotlin
/** A key per item that survives reordering: the item's own id, with "#2", "#3"… for a repeated id. */
internal fun <T> occurrenceKeys(items: List<T>, id: (T) -> String): List<String> {
    val seen = HashMap<String, Int>()
    return items.map { item -> val key = id(item); val n = (seen[key] ?: 0) + 1; seen[key] = n; if (n == 1) key else "$key#$n" }
}

// HomeFeed.kt
val shelves = orderedHomeShelves(shown)
val shelfKeys = remember(shelves) { occurrenceKeys(shelves) { "shelf:" + it.title } }
shelves.forEachIndexed { index, shelf -> item(key = shelfKeys[index], contentType = if (rowShelf(shelf)) "row_shelf" else "card_shelf") { … } }

// HomeCardShelf / ArtistShelfScreen
val shown = remember(cards, maxCards) { cards.take(maxCards) }
val keys = remember(shown) { occurrenceKeys(shown) { it.key() } }
itemsIndexed(shown, key = { index, _ -> keys[index] }, contentType = { _, _ -> "card" }) { _, card -> … }
```

1. A shelf's identity is its title (the provider sends no shelf id here; if `ProviderHomeSection` carries a browse id for "See all", prefer that). Two shelves with the same title get `#2`.
2. A card repeated in one shelf keeps both occurrences, as now, with distinct keys.
3. Give the un-keyed items a key and type too: the heading row (`"home_heading"`), the chips row, `"recent"`, the empty/skeleton rows. Items of one `contentType` can reuse each other's layouts when scrolling.
4. `shown`, `orderedHomeShelves(shown)` and `homeDiscoveryShelves(musicShelves)` at 171–172 are computed inside the `LazyColumn` content lambda on every recomposition; hoist them into `remember(musicShelves, mood, loading, error)` above it.
5. Test: a Compose test that inserts a shelf at the top and asserts the inner `LazyRow` of a later shelf keeps its scroll offset.

**As implemented (12 November, E4):** `collectionView` compiles its regexes once, skips normalising for an empty search, returns before any comparator for Original and TopVoted, and makes the collator lazily. Downloads, the immersive collection's tracks and Home's ordered shelves are `remember`ed on their inputs. New `occurrenceKeys(items, id)` gives each item its own id, plus `#2`, `#3`... for repeats. It keys Home's shelves (by title), Home's cards and the artist shelf grid. Every Home item has a key and a content type. Frame gains are not measured.

#### 5.3.3 Inline queue rows

**S2-P1-5 (new).** `InlineQueue.kt:73` computes `state.queue.withIndex().filter { … }` in composition, so each change to any field of `playback.state` allocates up to 2,000 `IndexedValue`s while the queue is shown. 3.4.3 reduces how often this scope is invalidated; this removes the cost when it is.

**Fix, step by step:**

```kotlin
// before (InlineQueue.kt:73)
val visible = dragOrder ?: state.queue.withIndex().filter { history || it.index > state.index }

// after
val queue by remember { derivedStateOf { playback.state.queue } }
val index by remember { derivedStateOf { playback.state.index } }
val upcoming = remember(queue, index, history) {
    if (history) queue.withIndex().toList() else queue.withIndex().drop(index + 1)      // drop(): no predicate call per row
}
val visible = dragOrder ?: upcoming
```

1. The list is rebuilt only when the queue, the current index or the history toggle changes; a play/pause or position change reuses it. `remember` compares `queue` with `equals`; 3.1.2 keeps the same list instance when rows did not change, so the comparison is a reference check in the common case.
2. `dragOrder` stays outside the `remember` because it changes on every drag step and already is a ready list.
3. Keep `latestQueue by rememberUpdatedState(...)` and `rowKey` as they are; keys are per entry id and do not depend on this change.
4. If allocation still shows for 2,000-song queues, skip the `IndexedValue` list altogether: `items(count = queue.size - first, key = { rowKey(queue[first + it]) }) { i -> Row(queue[first + i], first + i) }` with `first = if (history) 0 else index + 1`; the drag path keeps its own list.

**As implemented (12 November, E12):** `upcoming = remember(queue, current, history)`, and `visible = dragOrder ?: upcoming`. The queue rows also use the catalog's cover fallback (5.5 step 6).

### 5.4 Reduce karaoke allocations and repeated painting

**S-P2-3.** Retain/reset scratch paths/collections with the measured line in `LyricsKaraoke.kt`. Cache static clip geometry; render invariant text separately from changing glyphs/words. Preserve held-word glow, overlapping/backing vocals and RTL.

**What is wrong in the code.** The active line's `drawWithContent` (`LyricsKaraoke.kt` 257–312) runs every frame and, per frame: filters `heldWords` into a new list; builds a new `Path` (`cut`) when a word is held; in the moving-letters branch builds two more `Path`s (`up`, `down`) and an `ArrayList`; and calls the local `paint()` up to three times plus once per moving letter. Each `paint()` loops over every highlight and calls `drawText(measured, color = White)` under a clip, so a twelve-word line can draw its whole text dozens of times per frame. `drawHeldWord` (338–360) allocates a `Paint`, a `Shadow` and a gradient per frame.

**Fix, step by step:**

```kotlin
/** Scratch for one measured line. Created with the layout, reused every frame, never shared between lines. */
private class KaraokeScratch {
    val cut = Path(); val up = Path(); val down = Path(); val sung = Path()
    val popping = ArrayList<HeldWord>(2); val moving = ArrayList<LyricLetter>(8)
    var sungCount = 0                       // how many highlights are already merged into `sung`
    val layerPaint = Paint()
}
val scratch = remember(layout) { KaraokeScratch() }
```

1. **No per-frame collections.** Replace `heldWords.filter { … }` with `scratch.popping.clear()` and an indexed loop that adds matches; `scratch.moving.clear()` likewise. Replace `Path()` with `scratch.cut.rewind()`, `scratch.up.rewind()`, `scratch.down.rewind()` before filling them.
2. **One text draw for everything already sung.** Highlights are in time order. Keep a merged path of the fully sung ones:

```kotlin
if (scratch.sungCount > 0 && now < highlights[scratch.sungCount - 1].part.endMs) { scratch.sung.rewind(); scratch.sungCount = 0 }   // seek back
while (scratch.sungCount < highlights.size && now >= highlights[scratch.sungCount].part.endMs) {
    scratch.sung.addPath(highlights[scratch.sungCount].path); scratch.sungCount++
}
if (scratch.sungCount > 0) clipPath(scratch.sung) { drawText(measured, color = White) }            // once, not once per word
for (i in scratch.sungCount until highlights.size) { /* existing per-word sweep, only for words now being sung */ }
```

Overlapping (backing) parts whose times are not monotonic stay in the per-word loop: only merge a highlight when every earlier one has ended, which the `while` above already guarantees.
3. **A held word that overlaps a sung word.** The current code skips highlights that overlap a popping word. Keep that rule by not merging a highlight while it overlaps any entry in `scratch.popping`; draw it through the per-word loop for those frames, and rebuild `sung` (rewind, `sungCount = 0`) on the frame the pop ends.
4. **`paint()` repeated.** In the "every letter is up" and moving-letter branches the same picture is drawn two or more times at different offsets. Keep that structure (it is what makes the letters rise) but it now costs one `drawContent` plus one or two text draws per call instead of one per word.
5. **`drawHeldWord`.** Reuse `scratch.layerPaint` for `saveLayer`. Cache the fully-swept gradient (`sweep >= 1f`), which is constant, in the scratch; the moving-edge gradient changes each frame and stays. Build the `Shadow` only when `glow > 0f` (as now) and reuse the previous one when `glow` and `glowRadius * glow` are unchanged (the hold phase).
6. Reset: `remember(layout)` gives a fresh scratch when the text is re-measured (font scale, width, new line), so cached paths can never refer to old geometry.
7. Check with the allocation tracker on the lyrics screen for 30 s: no `Path`, `ArrayList` or `Paint` allocations from `LyricsKaraoke` in steady state.

**As implemented (12 November, E5):** a private `KaraokeScratch`, remembered with the measured line, holds the cut, up, down and sung paths, the popping and moving lists, and the layer paint. Each frame rewinds these instead of making new ones. Highlights already sung are merged into one clip and drawn once while no word is held. The merge starts again when the position falls below the latest merged end (a seek back). A held word that is fully swept is a plain `DstIn` fill, not a one-colour gradient. The merge is the internal `SungMerge`; test: `SungMergeTest`. Allocation and frame time are not measured.

#### 5.4.1 Full lyrics: fewer blur layers

**S2-P0-1 (new; corrected 12 November after re-reading the code).** The first write-up said the screen recomposes per frame. That half was overstated. `activeLines` (`LyricsPanel.kt` 110–112) is a binary search (`startedLyricLine`, `LyricsModels.kt:412`) plus a scan of at most 24 lines, and because `derivedStateOf` compares results, rows are invalidated only when the set of active lines changes. Per row, only `backingActive` and `inGap` read `position` each frame, and both are constant-time. The composition cost is small.

What remains is the drawing cost, which is unmeasured:

- While the list is following the song and the accessibility setting `lyricsBlur` is on, **every visible line except the active one** has `Modifier.blur(…, BlurredEdgeTreatment.Unbounded)` (line 195): `lyricLineBlur` (`LyricsFocus.kt:18`) gives distance 1 `blurNear`, distance 2 `blurMid` and everything further `blurFar`. That is one RenderEffect layer per visible line, typically 8–12.
- The radius is animated with `animateDpAsState` (179), so at each line change every one of those layers gets a new blur effect for the length of the animation.
- The list sits under `lyricsEdgeFade()`, an offscreen compositing layer, and over a full-screen artwork image; the active line redraws every frame (5.4).
- Blur is already off during manual scrolling (`lyricsBlurOn` requires `following`), so that part of the first write-up's fix was already in the code.

Because the rank rested partly on the overstated half, treat this as **P1 until measured**.

**Fix, step by step:**

1. **Measure first; it costs nothing to do.** On the reference phone, play a timed song on the lyrics screen for 60 s with Settings → Accessibility → lyrics blur on, then off, recording `adb shell dumpsys gfxinfo <package> framestats` each time (and a Perfetto trace for GPU time if available). If the two runs are within noise, stop here and close the item with the numbers.
2. If blur is the cost, cap the number of blurred layers. This changes the look slightly (far lines become dimmed-sharp instead of dimmed-blurred), so **show the owner before and after on the phone first**:

```kotlin
// LyricsFocus.kt
internal fun lyricLineBlur(index: Int, focus: Int, active: Boolean, on: Boolean): Dp = when {
    !on || active || focus < 0 -> 0.dp            // keep today's guard: no focus line, no blur
    abs(index - focus) == 1 -> RiffLyrics.blurNear
    abs(index - focus) == 2 -> RiffLyrics.blurMid
    else -> 0.dp                                   // was blurFar: beyond two lines, dim by alpha only
}
// the row's alpha for distance > 2 drops a little further (for example .28 instead of .35) to keep the depth cue
```

That leaves at most four blurred layers on screen instead of every line.
3. Do not create a new blur effect per animation frame. Keep animating alpha and scale, but step the radius: `val blur = blurTarget` (no `animateDpAsState`), or animate through three fixed steps. A fixed radius lets the render node keep its effect; the cross-fade of alpha hides the step.
4. Tie it to the existing quality tiers: when the glass quality is on its low tier or the thermal status is `THERMAL_STATUS_MODERATE` or above (the same signals the glass renderer reads), pass `on = false` to `lyricLineBlur`.
5. Do this after 1.3, which edits the same remembered blocks in this file.

#### 5.4.2 Collapsed-player lyric line

**S2-P0-3 (new).** `PlayerLyricLine.kt` calls `playerLyricRow` (72–85) in composition on every 250 ms poll (line 111): a `filter`, `withInstrumentalGaps` (a new list of the whole song, `LyricsModels.kt:544`) and two linear searches. `SweptLyricLine`'s draw block (166–184) then, per frame and per word, calls `path.getBounds()`, builds a `listOf`, a gradient and a `SolidColor`, and draws the whole measured line once per lit word under a clip.

**Correction (12 November):** `White.copy(alpha = …)` in that draw block does not allocate (`Color` is a value class). The allocations are `getBounds()`'s `Rect`, the `listOf`, the gradient and the `SolidColor`.

**Fix, step by step** (`PlayerLyricLine.kt` 55–190):

1. **Prepare the document once.**

```kotlin
private class PlayerLyrics(val lines: List<LyricLine>)          // sung lines only, instrumental gaps filled in, sorted by start
val prepared = remember(document) { document?.let { PlayerLyrics(withInstrumentalGaps(it.lines.filter(::shownInPlayer))) } }
```

`filter` and `withInstrumentalGaps` (`LyricsModels.kt:544`) now run when the song's lyrics arrive, not four times a second.
2. **Find the row by binary search** with the helper the full screen already uses (`startedLyricLine`, `LyricsModels.kt:412`) instead of two linear passes:

```kotlin
private fun PlayerLyrics.rowAt(atMs: Long): LyricLine? { val i = startedLyricLine(lines, atMs); return lines.getOrNull(i)?.takeIf { atMs < it.endMs || it.gap } }
```

Keep the existing rule for what shows between lines (the last line, or nothing) exactly as `playerLyricRow` has it; port its conditions, do not redesign them.
3. **Recompose only when the row changes.**

```kotlin
val row by remember(prepared) { derivedStateOf { if (visible) prepared?.rowAt(position + DEFAULT_LYRICS_OFFSET_MS) else null } }
```

`position` still updates every 250 ms, but the composable that shows the text is invalidated only when `rowAt` returns a different line.
4. **Precompute per-word geometry** with the words, where `SweptLyricLine` already remembers `Triple(part, path, rtl)`:

```kotlin
private class SweptWord(val part: LyricPart, val path: Path, val rtl: Boolean, val bounds: Rect)
val words = remember(measured, parts) { parts.map { SweptWord(it, pathFor(it), rtlOf(it), pathFor(it).getBounds()) } }
private val Lit = SolidColor(White.copy(alpha = .92f))          // top level: one instance
```

5. **Draw sung words in one pass**, the same way as 5.4 step 2: keep a `sung` path and a `sungCount` in a remembered scratch, add each word's path as it finishes, and draw `clipPath(sung) { drawText(measured, Lit) }` once. Only the word being sung now needs its own draw.
6. **The sweeping word without a new gradient per frame:** clip instead of shading.

```kotlin
val w = words[sungCount]; val f = fraction(now, w.part)
clipPath(w.path) {
    clipRect(left = if (w.rtl) w.bounds.right - w.bounds.width * f else w.bounds.left,
             right = if (w.rtl) w.bounds.right else w.bounds.left + w.bounds.width * f) { drawText(measured, Lit) }
}
```

This gives a hard edge. If the current soft edge must stay (compare on the phone), keep one gradient brush per word created in step 4 with the word's own bounds, and move the edge by translating the canvas inside the clip rather than rebuilding the brush.
7. The second loop (`withFrameMillis { }; now = playback.currentPositionMs()`) already runs only while there are timed parts; leave it, but make sure `now` is read inside the draw block (a `mutableLongStateOf` read in `drawWithContent`), so a frame invalidates drawing only.

**As implemented (12 November, E10, 5.4.2):** new `PlayerLyrics`, `remember`ed per document, holds the sung lines and the gap-filled timed lines. `playerLyricRow(document, at)` is now `PlayerLyrics.of(document)?.rowAt(at)`, with the same rules and the same tests. The collapsed player computes the row in `derivedStateOf`, so a 250 ms position tick recomposes only when the row changes. `SweptLyricLine` keeps each word's bounds with its path. It draws the fully sung words through one `SungMerge` clip and uses top-level colours and gradient stops. The soft edge is still one gradient per word being sung. Tests: `PlayerLyricWordSyncTest`, `LyricGapsTest`, `PlayerRedesignTest`, `SungMergeTest`.

**Verify (5.4.1–5.4.2):** 60 Hz and high refresh, line changes, instrumental gaps, backing vocals, RTL, manual scroll and return, seek, offset change, reduced motion; frame timing and allocation rate before and after.

### 5.5 Request artwork by role and share fallbacks

**Owner gate (added 12 November).** The current mapper raises every cover to 1024 px on purpose (`ProviderArtwork.kt:46`: "Upgrade tiny CDN renditions before Coil chooses cache keys"), so the list row, mini player and full player share one cached file and the player never shows a lower-quality cover. Fetching by role uses less data and memory per thumbnail but gives each size its own cache entry and risks a brief quality pop when the player opens. Ask the owner before the size-by-role part; the shared fallback (step 6) needs no gate.

**E artwork; S-P1-5.** Select CDN rendition from physical target pixels and thumbnail/palette/player role in `ArtworkImageLoader.kt`, `ArtworkUrls.kt` and `ArtworkColor.kt`. Preserve 1024-pixel player quality, size-aware keys and considered cache sharing. A 72-pixel palette request should not automatically select 1024. A 1024² resource has 16 times the pixels of 256²; encoded-byte savings remain image-dependent. Preserve missing-max-resolution fallback.

Apply `ArtworkFallback.kt` to bare queue/mini-player image paths, including `InlineQueue.kt`, and genuine local-media placeholders.

**What is wrong in the code.** The global Coil mapper (`ArtworkImageLoader.kt` 21–23) is `map(data, options) = highQualityArtworkUrl(data)`, and that function's default `target` is `artworkTargetPx = 1024` (`ProviderArtwork.kt` 44–47). Every request, including a 48 dp queue thumbnail and the 72 px palette sample, is rewritten to the 1024-pixel rendition (`=w1024-h1024`, or `maxresdefault` on `i.ytimg.com`), downloaded at that size and then decoded down.

**Fix, step by step:**

```kotlin
// ProviderArtwork.kt
/** The CDN sizes Riff asks for. Few steps, so the same cover at nearby sizes shares one download. */
private val ARTWORK_STEPS = intArrayOf(128, 256, 544, 1024)
internal fun artworkStep(px: Int): Int = ARTWORK_STEPS.firstOrNull { it >= px } ?: 1024

// ArtworkImageLoader.kt
add(object : Mapper<String, String> {
    override fun map(data: String, options: Options): String {
        val w = (options.size.width as? Dimension.Pixels)?.px; val h = (options.size.height as? Dimension.Pixels)?.px
        val wanted = if (w == null || h == null) artworkTargetPx else artworkStep(maxOf(w, h))     // unknown size: full quality, as now
        return highQualityArtworkUrl(data, wanted)
    }
})
```

1. `options.size` is the request's resolved size in physical pixels (Coil resolves the size before it runs mappers; confirm against the Coil 3.3.0 source or with a log line before relying on it). Composables that pass no size (`Size.ORIGINAL`) keep 1024.
2. `highQualityArtworkUrl` today only ever **raises** a rendition (`if (width < target …)`). Make it set the size to the step in both directions for the Google hosts (`=w$step-h$step`, `=s$step`), so a saved 1024 URL shown in a 128 px row is fetched at 128. Keep non-square `w…-h…` URLs' aspect ratio by scaling both numbers by the same factor.
3. `i.ytimg.com`: map the step to a rendition: ≤ 128 → `mqdefault` (320×180), ≤ 544 → `hqdefault`, above → `maxresdefault`. The existing 404 interceptor (`maxresdefault` → `hqdefault`) is unchanged.
4. The player's hero artwork must request its real size or pass an explicit 1024 so it never drops below today's quality; check `NowPlaying.kt`'s artwork `AsyncImage` and the morph's flying copy, which must use the **same** step as the hero or the hand-over will show a quality pop. The mini-player thumbnail can use its own small step; the morph cross-fades between them already.
5. Cache keys: Coil keys its memory and disk caches on the mapped URL, so each step is its own entry. Four steps bound the duplication; a grid tile and a queue row of similar size share one.
6. Fallback artwork: route the bare `AsyncImage` calls in `InlineQueue.kt` and the mini-player through the same `ArtworkFallback` composable the catalog uses (placeholder and error painters), and give local-media items (`local:` ids with no artwork) the placeholder directly instead of a failed request.
7. Measure on a cold cache: bytes downloaded and decode time while scrolling a 200-row playlist, before and after (Coil's `EventListener` gives both).

**As implemented (12 November, step 6 only):** the owner kept 1024 px everywhere (12 November), so steps 1–5 are not done. The queue rows now draw through `CatalogArtwork`, keyed by media id, so a song with no cover (a local file) or a failed one shows the stable placeholder without a request. The mini player, the queue header and the player hero share one morphing artwork layer. Giving only one of them the placeholder could show a pop during the morph, so they wait for a phone comparison.

#### 5.5.1 One small decode per cover; no regex per request

**S2-P1-3 (new).** At each song change three helpers each make their own software (`allowHardware(false)`) Coil request for the same cover: `rememberArtworkColorState` at 72 px (`ArtworkColor.kt`), `rememberTopLuminance` at 128 px (`StatusBarTone.kt`) and `rememberPlayerBackdrop` at 256 px (`PlayerBackdrop.kt`, which then scales to 128). Three cache keys mean three decodes beside the visible image. Share one 128-px software request among the three.

Separately, the global Coil mapper (`ArtworkImageLoader.kt` 21–23) calls `highQualityArtworkUrl` (`ProviderArtwork.kt` 47–74; the first write-up gave the wrong line numbers) for every request, and that function parses a `URI` and compiles up to three `Regex` objects each time. Hoist them to top-level values. Which thread Coil runs the mapper on was not verified. (5.5 names `ArtworkUrls.kt`; the URL logic is in `ProviderArtwork.kt`.)

**Fix, step by step:**

1. **One software sample per cover.** The three helpers ask for the same picture at 72, 128 and 256 px with `allowHardware(false)`. Give them one shared loader:

```kotlin
// ArtworkColor.kt
internal const val ARTWORK_SAMPLE_PX = 128
private val samples = object : LruCache<String, Deferred<Bitmap?>>(6) {}          // current, previous and a few neighbours
private val sampleScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** A small software bitmap of [url], decoded once and shared by the palette, the status-bar tone and the backdrop. */
internal suspend fun artworkSample(context: Context, url: String): Bitmap? = synchronized(samples) {
    samples[url] ?: sampleScope.async {
        val request = ImageRequest.Builder(context).data(url).size(ARTWORK_SAMPLE_PX).allowHardware(false).build()
        (context.imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()
    }.also { samples.put(url, it) }
}.await()
```

2. `rememberArtworkColorState` (was `.size(72)`), `rememberTopLuminance` (`StatusBarTone.kt` 141–151, was 128) and `rememberPlayerBackdrop` (`PlayerBackdrop.kt` 184–197, was 256 then scaled to 128) each call `artworkSample(context, url)` instead of building their own request. Their own result caches (`artworkColors`, `backdropCache`) stay as they are.
3. The palette was tuned on a 72 px sample. Quantizing 128 px gives slightly different counts; either downscale the shared bitmap to 72 inside the palette helper (`Bitmap.createScaledBitmap`, cheap) to keep colours bit-identical, or accept the new sample and re-check the tone tests. Prefer the downscale: no visible change.
4. A failed load is cached as a completed `null`; remove the entry on failure so a retry (network back) can succeed.
5. **Regexes.** In `ProviderArtwork.kt`:

```kotlin
private val SIZE_WH = Regex("=w(\\d+)-h(\\d+)")
private val SIZE_S = Regex("=s(\\d+)")
private val YT_THUMB = Regex("/(vi|vi_webp)/([A-Za-z0-9_-]{11})/(default|mqdefault|hqdefault|sddefault|maxresdefault)\\.(jpg|webp)")
```

and use them in `highQualityArtworkUrl`. Also skip `URI(url)` for the common case with a cheap prefix test first (`if (!url.startsWith("https://")) return url`), and memoize the last few hundred results in an `LruCache<String, String>` keyed by `"$target|$url"`, since a scrolling list maps the same URLs repeatedly.

**Verify:** palette, status-bar tone and backdrop unchanged for the same covers; one decode per cover in a Coil event log; scrolling grids allocate less.

### 5.6 Improve existing interaction and readability

| Subphase | Work | Verification |
|---|---|---|
| 5.6.1 Mini-player | Secondary-line resolving/buffering/recovering/failure status and accessible retry; reuse full-player actions, preserve cancellation | Users can understand/recover silence in place |
| 5.6.2 Search | Keep old results through debounce with updating indication; distinguish stale/new; extra Songs request only if All lacks strong match | No empty flash; best-song behavior preserved |
| 5.6.3 Home | Adapt three-column one-line 11 sp tiles to width/font scale; allow two columns/readable labels | Compact/wide and large text |
| 5.6.4 Library | Minimum-height/stacking tiles instead of fixed 58 dp two-line tiles | No scaled-text clipping |
| 5.6.5 Keyboard/tablet | Shell search/player shortcuts and queue actions; suppress transport shortcuts during text entry | Focus/typing/media-session keys remain correct |

**Fix methods, per row.** These change what the user sees, so each needs the owner's look at it on the phone before it is called done.

**5.6.1 Mini-player status** (`PlayerPresentation.kt`, the mini-player's text column from line 165). The second line shows only the artist; when a song is resolving, buffering, recovering or has failed, the mini-player looks idle and silent.

```kotlin
val status = when {
    state.failure != null -> MiniStatus(string(R.string.couldnt_play_tap_to_retry), retry = true)
    state.recovering -> MiniStatus(string(R.string.reconnecting))
    state.resolving || state.buffering -> MiniStatus(string(R.string.loading))
    else -> null
}
Text(status?.text ?: song.artist, color = if (status?.retry == true) Pink else Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
    modifier = Modifier.semantics { if (status != null) liveRegion = LiveRegionMode.Polite })
```

Use the same state fields the full player's status row reads (`failure`, `recovery`, `resolving` from the session extras) and the same strings where they exist, so there is one status vocabulary. On failure the play button's action becomes the full player's retry (`onFailureAction(FailureAction.Retry)`), with `contentDescription` "Retry". Do not add a second timer or state holder.

**5.6.2 Search without the empty flash** (`CatalogScreens.kt` 112–125). The effect starts with `cards = emptyList()` on every keystroke, then waits 450 ms, so results vanish while typing; and for "All" it always makes a second "Songs" request.

```kotlin
LaunchedEffect(model.searchQuery, model.searchFilter, provider.authRevision, retry) {
    …
    if (model.searchQuery.isBlank()) { cards = emptyList(); next = null; loading = false; return@LaunchedEffect }
    val filterChanged = shownFilter != model.searchFilter
    if (filterChanged) { cards = emptyList(); next = null }          // another filter's rows would be wrong, not merely old
    updating = true; error = null; delay(450)                         // old rows stay on screen, dimmed
    provider.discover(model.searchQuery, filter = model.searchFilter).fold(
        onSuccess = { cards = it.cards; next = pageTokens.next(it.next); shownFilter = model.searchFilter; … },
        onFailure = { error = it.message })
    updating = false
    if (model.searchFilter == "All" && error == null && !hasStrongSongMatch(cards, model.searchQuery))
        provider.discover(model.searchQuery, filter = "Songs").onSuccess { … }
}
```

Show `updating` as a thin progress line under the search field and `alpha = .6f` on the list; rows stay tappable. `hasStrongSongMatch` is the test `searchWithBestSong` already makes internally (a song card whose normalized title matches the query); extract it so the second request is skipped when the answer would not change. `loading` (skeleton) is used only when there are no rows to keep.

**5.6.3 Home speed-dial tiles** (`HomeFeed.kt` 214–226: `repeat(3) { row -> … repeat(3) { column -> … cards.getOrNull(page * 9 + row * 3 + column)`). Three columns are fixed and labels are one line at 11 sp.

```kotlin
val columns = if (maxWidth < 340.dp || LocalDensity.current.fontScale > 1.3f) 2 else 3       // inside a BoxWithConstraints
val perPage = columns * 3
// pager pageCount = ceil(cards.size / perPage); index = page * perPage + row * columns + column
// label: maxLines = 2, fontSize = RiffType.detail (scales with the user's font size), minimum touch height 48.dp
```

Replace the three literal `3`s and the `9` with `columns` / `perPage`. Check the pager's page count and the haptic page logic use the same numbers.

**5.6.4 Library tiles** (`LibraryShortcuts.kt:90`, `modifier.height(58.dp)`). A fixed height clips two-line text at large font sizes.

```kotlin
Box(modifier.heightIn(min = 58.dp) …)                     // grows with its text
// TileBody: Row(Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 8.dp)) instead of fillMaxSize()
```

Tiles in one row must share a height: put the row's tiles in `Row(Modifier.height(IntrinsicSize.Min))` with `Modifier.fillMaxHeight()` on each. The tile's glass copy takes its size from `onGloballyPositioned` bounds, so it follows automatically; confirm on the phone at font scale 1.5 and 2.0.

**5.6.5 Keyboard and tablet** (`ShellChrome.kt` from line 300; today only tabs handle Enter/Space). Add one handler at the shell root:

```kotlin
Modifier.onKeyEvent { e ->                                   // not onPreviewKeyEvent: see below
    if (e.type != KeyEventType.KeyUp || typing) return@onKeyEvent false                   // typing: a text field has focus
    when {
        e.key == Key.Spacebar -> { playback.toggle(); true }
        e.isCtrlPressed && e.key == Key.F || e.key == Key.Slash -> { model.openSearch(); true }
        e.isCtrlPressed && e.key == Key.DirectionRight -> { playback.next(); true }
        e.isCtrlPressed && e.key == Key.DirectionLeft -> { playback.previous(); true }
        e.key == Key.Escape -> { model.back(); true }          // back() returns Unit; the when needs a Boolean
        else -> false
    }
}
```

`typing` comes from a `CompositionLocal` flag that text fields set with `onFocusChanged`, so Space and `/` type normally in search. Media keys (`Key.MediaPlayPause` and friends) are left to the media session, which already handles them; do not handle them twice. It must be `onKeyEvent`, as the existing per-tab handler at `ShellChrome.kt:300` is (that one sits on each tab; the shell root has no key handler today). Compose sends preview key events from the root down, before the focused element sees them, so a root `onPreviewKeyEvent` would take Space away from every focused button, tab and row and toggle playback instead (corrected 12 November: the earlier version used the preview handler and had the order backwards). `onKeyEvent` runs from the focused element up, so a focused button or tab handles Enter/Space first and the shell sees only what nothing consumed. It acts on key-up, like the tab handler, so it cannot fire before a focused element's own key-up. In the queue, add `Delete` to remove the focused row and `Alt+Up/Down` to move it, calling the same functions as the swipe and drag.

### 5.7 Preserve listening workflow opportunities as proposals

These E product opportunities are not prerequisites for performance/correctness sign-off. Resolve open product choices before implementation.

1. Offline Home: immediate downloads/resume independent of fresh recommendations, preserving the owner's fresh-feed policy.
2. Lyric seek preview: nearest lyric line and cached availability while dragging, without waveform analysis.
3. Queue provenance/duration: manual versus recommended entries and remaining time using existing automatic-entry information.
4. Recovery in place: covered by 5.6.1 if accepted; avoid a second status system.

A page on each, with the questions for the owner, is in [proposals-5.7-2026-11-12.md](proposals-5.7-2026-11-12.md) (12 November, for discussion on 13 November).

**Owner's decisions, 13 November, built the same day before Kyant (focused tests and PR lane; phone screenshots pending):**

1. Offline Home: Home stays as it is. When the feed fails and the phone has no internet at all, Home's can't-load row adds "Go to Downloads" (`offlineDownloadsShortcut`, `HomeOfflineTest`).
2. Lyric seek preview, reshaped by the owner: the seek bar draws a YouTube-style loaded layer (dark track, lighter buffered part, white played part, from `Player.bufferedPosition`). While the thumb is dragged, the "High quality" label under the bar shows the lyric line at the thumb's time and returns when the drag ends or between lines. No bubble, no cached mark (`seekLyricLine`, `rememberSeekLyrics`).
3. Queue: the header always says the time left: the rest of this song plus every queued song, "About" when a song has no known length, "· autoplay on" while autoplay adds songs (`QueueTime.kt`). No provenance marks and no "Clear suggestions". A refresh button replaces only the songs autoplay added; the current song and the user's picks stay (`REFRESH_SUGGESTIONS`, `QueueCoordinator.refreshSuggestions`).
4. Recovery in place: approved; 5.6.1 is it.

Found on the phone the same night: a queue saved by the build before had no lengths and read "About 4 min left" with fifteen songs queued. The saved queue now keeps each song's length and whether autoplay added it, and a song without a listed length counts as the average of the known ones. Refresh suggestions reads up to three pages when a page brings nothing new (`refreshingSuggestionsReplacesOnlyWhatAutoplayAdded`). The loaded layer of the seek bar is usually full within seconds: the whole-song cache downloads the song at several hundred kB/s.

The owner's own ideas, built the same day: no "NOW PLAYING" heading in the player, and pull down at the top of Home to refresh the feed (the shelves on screen stay while it loads).

### 5.8 Code health

**R-M12 and R minor findings (new).** None changes behaviour. 5.8.1–5.8.5 are small and can ride with nearby work; 5.8.6–5.8.7 touch most files and need the owner's go-ahead first.

| Subphase | Work | Where |
|---|---|---|
| 5.8.1 Dead API branches | Remove branches that cannot run with `minSdk 31`, and their "Android 11" comments: `SDK_INT < 31` before Cast setup, `GLASS_CAN_BLUR`, `SDK_INT >= 29` | `MusicPlaybackService.kt`, `RiffGlass.kt`, `MediaKeyHold.kt` |
| 5.8.2 One video-id pattern | `[A-Za-z0-9_-]{11}` exists as `PLAYABLE_ID` and `VIDEO_ID` and is compiled inline in `remember()` and `queueCandidates()`; the `queue-request-…` pattern is compiled per command. Keep one top-level constant each | `QueueCoordinator.kt`, `OfflineMusicStore.kt`, `ProviderCatalog.kt`, `MusicPlaybackService.kt` |
| 5.8.3 One SHA-256 hex helper | The same digest-to-hex line is written out in six places; make `sha256Hex` internal with a `ByteArray` overload and use it | `AccountSession.kt`, `OfflineMusicStore.kt`, `UpdateInstaller.kt`, `LegacyStateMigration.kt`, Plus `Sing.kt` |
| 5.8.4 Require the update digest | `ApkTransfer.stream` skips the check when the feed lists no `sha256`. The signer check still refuses a foreign APK; fail with `WrongDigest` when it is missing, once the feed is confirmed to always carry it | `UpdateInstaller.kt` |
| 5.8.5 Column indices once | `rows()` calls `getColumnIndexOrThrow` 19 times per row; resolve them before the loop | `OfflineMusicStore.kt` |
| 5.8.6 Packages | 252 files share one package, so `internal` separates nothing. Move into `playback`, `provider`, `offline`, `library`, `ui` (and `ui.glass`) packages; mechanical, no logic change, one commit per package | `app/src/main`, mirrored in `plus`, `riff` and tests |
| 5.8.7 Service shape | `onCreate` holds the `Player.Listener` and the session callback inline (about 300 lines) and `onCustomCommand` is a chain of `if`s. Extract `ServicePlayerListener` and `RiffSessionCallback`; dispatch custom commands from a map of action to handler. Fold the eleven `get(context)`/`shared()` singletons into `AppContainer` as they are touched | `MusicPlaybackService.kt`, `AppContainer.kt` |

Formatting: `MusicPlaybackService.kt` and `OfflineMusicStore.kt` mix two spacing styles. There is an `.editorconfig`; R found no ktlint or detekt configuration at the repository root. Adding one is the owner's call, since the first run reformats many files.

Security, for the record: apart from 1.5.1, R found nothing exploitable in what it read. Controllers are checked by package and uid, the widget intent carries a token, every WebView client extends `StrictWebViewClient`, outbound links pass `httpsAddress`, SQL is parameterized, backups and cleartext are off, the FileProvider exposes one cache folder, and the updater pins redirect hosts and checks package, signer, edition and version. `LASTFM_SECRET` is in `BuildConfig` and can be read from the APK; that is how Last.fm's mobile flow works, so treat it as public.

**As implemented (12 November, 5.8.4; owner approved 12 November):** every release asset in the feed (`v0.10.0` through `v0.30.0`) carries GitHub's `sha256:` digest, as read from the releases API on 12 November. `ApkTransfer.fetch` now returns `WrongDigest` for an asset with no digest before making any request, and the digest comparison no longer has a null escape. Test: `UpdateInstallerTest` (no request is made without a digest; the switch fixture now lists one).

**As implemented (12 November, 5.8.1–5.8.3, 5.8.5):**
- **5.8.1:** removed the `SDK_INT < 31` Cast workaround, `GLASS_CAN_BLUR` (from `RiffGlass.kt` and `FrostedPopup.kt`) and `MediaKeyHold`'s `SDK_INT >= 29` branch, with their Android 11 comments.
- **5.8.2:** `PLAYABLE_ID` in `QueueCoordinator.kt` is the one compiled video-id pattern. Every inline `Regex("[A-Za-z0-9_-]{11}")` in both editions now uses it; file-local names (`VIDEO_ID`, `COLLECTION_ID`, `SONG_KEY`, `QUEUE_VIDEO_ID`) now refer to it rather than compiling their own. `QUEUE_FILE` was already hoisted by D11.
- **5.8.3:** new `Digests.kt` with `hex(ByteArray)` and `sha256Hex` for `ByteArray` and `String`. It is used by `AccountSession`, `OfflineMusicStore`, `UpdateInstaller` (two places), `LegacyStateMigration` (two), `SignInFlow` and Plus `Sing` and `SongBackground`. The output is the same lowercase hex. `MoodPhotos` (truncated) and the MD5 in `Scrobble` are left as they were.
- **5.8.5:** already done in Batch B: `rows()` resolves column positions once per query.

Tests: focused account, migration, update, offline, glass and sign-in tests (Riff), and Sing, background and Blend tests (Plus).

**Verify:** both editions compile and pass unit tests after each subphase; release lint clean; for 5.8.6 the baseline profile and R8 rules still name the right classes.

### 5.9 Smaller drawing and timer items

**S2 (new).** Unmeasured; each is independent.

| Subphase | Work | Where |
|---|---|---|
| 5.9.1 Visualizer in the draw phase — Plus | `VisualizerStrip` (150–190) hops to `Dispatchers.Default`, copies a `FloatArray`, writes a `mutableStateOf` and delays 33 ms: about 30 recompositions a second, off vsync; `VisualizerTap.feed` (60–74) calls `pcm.duplicate()` per buffer on the audio thread. Drive a frame tick, read levels inside the `Canvas` draw block from a reused array, and read PCM by absolute index (**S2-P1-4**). Corrected 12 November: `Bars` does not allocate a colour per bar (`Color.copy` on a value class makes no object), so there is nothing to precompute | Plus `Visualizer.kt` |
| 5.9.2 Backdrop painted once — **dropped (owner, 11 Nov): Kyant chosen, 7.1 replaces this recording** | With `glass.readers > 0` the Canvas (387–400) runs `paint()` for the screen and again into `glass.layer.record`; `drawPlayerBackdrop` (403–429) allocates gradients and a `saveLayer` `Paint` each time. Record once and draw the layer; cache gradients by size and colours. Do it with 5.1; if 0.3 chooses Kyant, 7.1 replaces this recording (**S2-P2-2**) | `PlayerBackdrop.kt` |
| 5.9.3 Countdown at its display step | `sleepTimerNow` (58–63) writes state every 250 ms. It has two readers: the player's countdown, which shows minutes and seconds (`sleepCountdown`, line 34), and the sheet's "x minutes remaining" (line 98). Corrected 12 November: the first write-up said the label was in minutes only; the countdown needs one tick a second, the sheet one a minute (**S2-P2-5**) | `SleepTimer.kt` |

**Fix, step by step, 5.9.1** (`app/src/plus/.../Visualizer.kt`):

```kotlin
// VisualizerTap.feed: no duplicate() on the audio thread
val start = pcm.position(); val end = pcm.limit()                              // read-only use of the caller's buffer
var i = start
while (i + 1 < end) {                                                              // 16-bit little-endian, absolute reads
    val sample = (pcm.get(i).toInt() and 0xFF) or (pcm.get(i + 1).toInt() shl 8)
    ring[write] = sample.toShort(); write = (write + 1) and mask; i += 2 * channels
}

// VisualizerStrip
val levels = remember { FloatArray(BAR_COUNT) }            // what the bars show; written and read on the main thread only
var frame by remember { mutableIntStateOf(0) }
LaunchedEffect(tap, playing, reduced) {
    if (!playing || reduced) return@LaunchedEffect
    val scratch = FloatArray(BAR_COUNT); var last = 0L
    while (true) {
        val now = withFrameMillis { it }                    // on vsync
        if (now - last < VISUALIZER_FRAME_MS) continue
        last = now
        withContext(Dispatchers.Default) { bars.compute(tap, scratch) }            // FFT off main, into a reused array
        scratch.copyInto(levels); frame++                                         // main again: publish and invalidate drawing
    }
}
Canvas(modifier) { frame; drawBars(levels) }                // reading `frame` here invalidates the draw phase only
```

1. Absolute `get(index)` reads never move the caller's position and need no `duplicate()`. Check the byte order first: the current code forces little-endian on its duplicate; composing the two bytes by hand, as above, is order-independent.
2. `levels` is written and read on main only (the copy happens after `withContext` returns), so there is no race with drawing; `scratch` is only touched by the worker. No array is allocated per frame.
3. `frame` is read inside the `Canvas` draw lambda and nowhere in composition, so a new frame redraws the bars without recomposing `VisualizerStrip` or its parents.
4. Keep the 33 ms cadence (the FFT does not need to run at 120 Hz); the frame clock only aligns the update with vsync and stops when the composable leaves or the app is in the background.
5. When paused, draw the last levels decaying to rest in the same loop (a few frames), then stop the loop.

**Fix, step by step, 5.9.3** (`SleepTimer.kt` 58–63):

```kotlin
@Composable private fun sleepTimerNow(deadline: Long, stepMs: Long): Long {
    val now by produceState(SystemClock.elapsedRealtime(), deadline, stepMs) {
        while (value < deadline) {
            val left = deadline - value
            delay(((left - 1) % stepMs + 1).coerceAtMost(left))       // wake exactly when the shown number changes
            value = SystemClock.elapsedRealtime()
        }
    }
    return now
}
// SleepTimerCountdown (m:ss): sleepTimerNow(deadline, 1_000)        — 1 write a second instead of 4
// the sheet's "x minutes remaining": sleepTimerNow(deadline, 60_000) — 1 write a minute instead of 240
```

`sleepCountdown` rounds up to whole seconds (`+999`) and `sleepMinutesRemaining` to whole minutes (`+59_999`), so waking on the boundary of the remaining time shows each value for its full second or minute. `elapsedRealtime` keeps counting in deep sleep, so the label is right as soon as the screen is back.

**As implemented (12 November, E13):**
- **5.9.1:** `VisualizerTap.feed` reads samples with absolute `get(index)`, so it makes no `duplicate()` on the audio thread and never moves the caller's position.
- The strip keeps one `levels` array and an int `frame` state that only the `Canvas` draw block reads. The loop runs on `withFrameMillis`, with at most one picture every 33 ms. The FFT stays on `Dispatchers.Default`, into reused arrays. Once the bars have fallen to rest with nothing new arriving, the loop stops asking for redraws.
- **5.9.3:** new `sleepTickDelay(left, step)`. The countdown wakes once a second and the sheet's minutes once a minute, each when its shown value changes.
- Tests: `PhaseFiveTest.theTapReadsFromTheBuffersOwnPositionWithoutMovingIt` and `Rc15PolicyTest.theCountdownWakesOnlyWhenTheShownValueChanges`.

**Verify:** visualizer follows the music with reduced motion respected and no audio-thread allocation; backdrop and glass over it look the same through artwork transitions; sleep-timer label and expiry unchanged.

**Phase exit:** measured reductions or explicitly recorded limits; freshness, appearance, lyrics, text scaling and playback behavior preserved; PR lane passed.

## Phase 6 — Conditional Kyant compatibility and diagnostic proof

**Gate:** 0.3 was resolved by the owner on 11 November 2026 (whole-app migration). Start after E2's baseline is recorded.

### 6.1 Pin provenance and prove dependencies

#### 6.1.1 Dated version inventory

| Item | K observation, to reverify before implementation |
|---|---|
| Proposed renderer | `io.github.kyant0:backdrop:2.0.1`; downloaded AndroidLiquidGlass 2.0.1 |
| Inspected source | `C:\Users\KIIT0001\Downloads\AndroidLiquidGlass-2.0.1` |
| Riff toolchain | Kotlin/compiler 2.4.10, AGP 9.4.1, Gradle 9.8.2, JVM target 17, documented JDK 21 |
| SDK | compile 37, target 36, minimum 31 |
| Riff Compose | BOM 2026.06.01, cached core 1.11.4, Material 3 1.4.0 |
| Backdrop source | Compose Multiplatform 1.12.0, Shapes 1.2.1, JVM target 11 |
| Relevant libraries | Activity Compose 1.13.0, Coil 3.3.0, Media3 1.11.1, Ktor 3.6.0, InnerTubeX 0.11.2, Profile Installer 1.4.1 |

K reported 2.0.1 as latest published at research time; no current-release recheck is claimed here. Build-tool changes are not assumed necessary, but actual AAR requirements decide.

#### 6.1.2 Graph, artifact and license verification

Inspect published POM, module variants, AAR metadata, consumer rules, checksums and notices. Select a stable Android Compose BOM covering the required 1.12 generation; align production/unit/instrumentation artifacts. Do not force Backdrop down to 1.11.4 or copy demo Material versions. Confirm one coherent Android graph.

Use existing Maven Central/strict verification metadata. Add direct Shapes only if Riff imports its classes. Preserve upstream Apache license/copyright/notices, adapted-demo attribution and substantive-modification records; audit transitives and retain Riff's application license. Do not copy unrelated demo assets. These are retained implementation requirements, not a new legal assessment.

Use Maven renderer plus small adapted demo techniques. Source vendoring is contingency only for a reproducible library blocker; isolate an Android library/provenance rather than importing the multiplatform demo.

**Status, 13 November (branch `kyant-phase6`, local only):** 6.1 done on the laptop. Compose BOM 2026.06.01 → 2026.09.00 (Compose 1.11.4 → 1.12.1, Material 3 stays 1.4.0, Material Icons 1.7.8): the stable BOM covering Backdrop 2.0.1's Compose 1.12.0. One coherent graph: Backdrop's JetBrains Compose 1.12.0 Android artifacts resolve to AndroidX Compose; 71 new verification entries, all Compose 1.12, JetBrains Compose 1.12.0 wrappers, Kyant Backdrop 2.0.1 and Shapes 1.2.1, `org.jetbrains:annotations` 26.1.0, and three AndroidX helpers; Kyant's AAR and module SHA-256 values match Maven Central's published ones; Apache-2.0 (license inventory updated). Riff's APK +32 KB (9.83 → 9.86 MiB). 6.3 step 1 built: one Kyant button (vibrancy, 2 dp blur, 12/24 dp lens, highlight and shadow off) over a moving pattern in the Glass Gallery, Solid controls opaque, reduced motion still. PR lane PASS_LOCAL, screenshot baselines unchanged. On the owner's phone (API 36, 13 Nov 05:15, `artifacts/quality/kyant-6.3`): the lens magnifies and bends the stripes at the rim, colour is more saturated, the label stays sharp; the capture follows the moving pattern (both the background and the lensed area shift between frames); one tap counts once. Solid controls draw it opaque (now with Riff's solid edge), reduced motion holds the pattern still (two frames identical). Not done: API 31-32 on real hardware (no such phone here; the library leaves the lens out there by design), keyboard focus, large text, attach/detach, and the owner's look at it (phase exit).

**Owner's tuning, 13 November (after seeing the first button):** chromatic aberration on, and it stays on; Kyant's highlight and shadow on; a stronger bend and more frost, both set by the user: the Kyant glass reads the existing Glass intensity (bend: 16 dp lens edge and 32 dp bend per 100 %, so 24/48 dp at the 150 % default) and Frosted glass / Frost intensity (blur 2 dp plus 24 dp per 100 % of frost, 4.4 dp at the 10 % default) settings; the gallery shows both sliders beside the button. "Make the switches like Kyant's": Kyant's demo liquid toggle adapted as `RiffLiquidToggle.kt` (Apache-2.0 attribution in the file; Riff pink, haptics, reduced motion, Solid controls, switch semantics, 48 dp touch area, no direct Shapes import), two of them in the gallery, one flipping the real Frosted glass setting. Production switches move in Phase 7 after the owner's look.

Phone evidence for the tuning (debug build of 760bd33, API 36, 13 November; `artifacts/quality/kyant-6.3/`): `tuned-1.png` shows the button with a coloured fringe at both ends, a lit rim and a soft shadow at the 150 % / 10 % defaults, and both liquid switches at rest (pink track, white thumb); `switch-drag.png`, taken while a finger holds and drags the test switch, shows the thumb turned to Kyant glass, refracting the stripes with a coloured rim; `switch-tapped.png` shows one tap flipping it back on. STREAM_MUSIC speaker volume stayed 0 throughout.

### 6.2 Keep Riff-owned rendering/capture policy

Retain `RiffBackdrop`, `riffGlass`, roles/specs, quality/motion, theme, preferences and lifecycle ownership. Suggested responsibilities are `RiffKyantBackdrop.kt`, `RiffKyantGlass.kt`, `RiffLiquidButton.kt` and, if needed, `RiffGlassInteraction.kt`; avoid unnecessary abstractions before proof.

#### 6.2.1 API contract and limitations

- Register coordinates through `layerBackdrop` or exported surfaces. A raw `GraphicsLayer` wrapper is insufficient.
- Apply color processing → blur → lens. Convert dp to pixels in effect scope; both numeric lens arguments are required by inspected source.
- Normal child text/icons remain sharp. Explicitly disable unnecessary default highlights/shadows.
- `vibrancy()` is saturation ×1.5. Depth and chromatic aberration are Boolean, with no exact numeric Riff mapping. Dispersion uses seven samples versus ordinary single-sample refraction.
- Use supported rounded/corner shapes. Unsupported lens shapes can throw. Keep `UnfoldShape` as outer reveal clipping around supported inner glass.
- No public outward-direction, `lens(zoom=...)` or resolution-scale API was found. Intentional magnification is a sample-space transform.
- Combined sources draw in order. Exported backdrops exclude normal children. `layerBlock` compensation does not prove arbitrary ancestor/perspective/cross-window correctness.
- Nodes cache shaders/outlines and release layers, but Riff owns thermal/battery/motion/reader-count policy, budgets and window refresh.
- Library capture draws normal content then records it; it is not automatically less CPU work than Riff's record/display path. No recurring screenshot/readback is required.

Follow pinned published implementation over discrepant documentation/examples. [K §3](kyant-liquid-glass-integration-analysis-2026-11-11.md#3-kyant-backdrop-architecture) retains full mechanics, API tables and demo analysis.

#### 6.2.2 Platform and preference behavior

| Context | Required behavior |
|---|---|
| Hardware API 31–32 | Genuine blur/color/tint; no lens |
| API 33+ normal | Approved lens/bounded decoration |
| Battery saver/warm/severe thermal | **No change**: the glass is not turned down for heat or battery saver, and Look & feel shows no notice (owner, 13 Nov; `glassQuality` reads only Solid controls and the Android version). Dispersion stays on |
| Solid/high contrast | Opaque readable control; bypass capture |
| Software/preview/detached source | Readable theme fallback |
| Native/embedded video | Approved opaque/artwork fallback unless capture proven |

Riff has one dark app theme; do not copy system-dark-mode demo colors. Preserve meaning of intensity (150% default), frosted setting, frost intensity (10% default), solid controls, reduced motion, pace and haptics rather than copying old formulas. Do not import per-control bitmap readback from the luminance demo.

### 6.3 Prove one diagnostic button before production

1. Add one background-only source and rounded button to the diagnostic gallery/verification host, with click counter and no playback/account action.
2. Start with 2 dp blur, 12 dp height, 24 dp amount, depth/dispersion off. Bound finite/nonnegative values by dimensions; tune over moving stripes/grid/bright artwork.
3. Keep one click owner, stable ≥48 dp target, enabled/focus/keyboard/cancel states, current callbacks and Riff haptics.
4. Integrate motion/glass policy. Reduced motion removes stretch/pointer following/highlight travel; cancellation settles without clicking.
5. Prove rim displacement, blur, sharp foreground, moving-source freshness and movement alignment on API 31 and API 33+ separately.
6. Check Solid/Frost (Reduced removed 13 Nov), missing source, system light with dark Riff, attach/detach and large text.

**Phase exit:** verified graph, both editions' checks/PR gate, real GPU evidence and owner diagnostic appearance/interaction review before production rollout. Robolectric semantics/screenshots alone do not prove GPU refraction. No production control is silently migrated.

## Phase 7 — Progressive production glass integration

### 7.1 Establish an acyclic capture graph

A control must never appear in a source it samples, directly or indirectly.

| Domain | Source | Excluded consumer/content |
|---|---|---|
| Page controls | Ambient/page background | Page text/glass controls |
| Floating chrome | Scene boundary | Navigation/mini-player |
| Player | Artwork background only | Player controls |
| Lyrics | Lyrics background only | Animated lyrics/controls |
| Sign-in | Sign-in background | Cards/buttons |
| Slider/switch | Track | Thumb |
| Tabs | Nonsemantic label/track copy | Selection lens |
| External windows | App-window content | Sampling Popup/Dialog window |
| Nested glass | Exported panel | Normal children |

Keep compatibility seams, central coordinates, reader ownership and cleanup. Explicitly migrate raw recording in `GlassScene`, `PlayerBackdrop` and `TabLens`; type aliases are insufficient. One capture path per source. Preserve artwork preprocessing and standalone freshness behavior.

**Started, 13 November (`RiffKyantBackdrop.kt`):** every `RiffBackdrop` from `rememberRiffBackdrop()` also carries a Kyant `LayerBackdrop`, recorded by `riffBackdropSource` from the same node only while Kyant glass reads it (`kyantReaders`); Riff's own recording still runs only while Riff glass reads it (`readers`). So the graph is the one Riff already has: page glass reads `LocalPageBackdrop` (the ambient background only), the shell's chrome reads the scene without the chrome. `riffGlass(..., kyant = true)` draws a call site with Kyant, with the look approved on 13 November (`kyantGlassLook`: bend and frost from the user's settings, fringe always on, Kyant's highlight and shadow; Frost quality keeps blur only; Solid keeps Riff's opaque drawing). Call sites move one by one after checking they sit outside their source. Still on Riff's recording: the shell scene (`GlassScene`), `PlayerBackdrop`, the tab lens composite and the frosted popups' backdrop.

### 7.2 Migrate small controls first

#### 7.2.1 Buttons

Migrate back/secondary controls in `ScreenParts.kt` after source proof. Preserve tags, labels, callbacks, focus and flexible text height. Sign-in controls require synthetic fixtures; visual work does not authorize account writes.

**Back button done, 13 November (laptop only, phone unplugged):** `BackHeading`'s glass circle is Kyant glass over the page background (`kyant = true`); tag, label, callback and size unchanged. `RiffKyantBackdropTest`: one Kyant reader and no Riff capture for it; Solid controls fall back to Riff's opaque circle; an unmoved call site still uses Riff's capture. GPU look not yet seen on the phone.

**Page cards and local-source buttons, 13 November (laptop only):** moved to Kyant after checking each sits outside its source: every page card reading `LocalPageBackdrop` (Settings quick/search/section cards, bento tiles, Encore cards, Plus equalizer cards, the segmented control's card), the sign-in panels (read the sign-in background, not the WebView), the six lyrics buttons (read the lyrics background only), and both segmented selection pills (read their own label row). Still on Riff: the Glass gallery's comparison pieces, the queue pills (they read `PlayerBackdrop`, 7.2.3), the navigation bar, Search button and tab lens (scene, 7.3), the rail, Sound's stripes bar, and the menus/popups (Phase 8).

Software drawing (6.2.2): the accessibility sweep draws each screen into a software bitmap, and Kyant's highlight is a runtime shader, which a software canvas throws on. A `CanvasProbe` ahead of each Kyant piece (cards, buttons, switch and slider thumbs) notes the canvas kind and the highlight is left out of software drawing (Kyant skips a null highlight, not one at alpha 0). The app's own bitmaps (Encore stories, widget, lyrics share) draw their own content, not views with glass.

#### 7.2.2 Settings sliders/switches

Use Kyant visual thumbs/track capture with `CapsuleSlider.kt` and `GlassControls.kt`. Keep Material range/steps/disabled/finish behavior. Parent settings rows remain the sole semantic switch; visual helpers add no second action.

**Switches done, 13 November (owner approved the tuned glass):** `GlassSwitch` is now Kyant's liquid switch (`RiffLiquidToggle.kt`) everywhere it was used (settings rows and tiles, Sound, Encore, Plus Appearance and Sing): 64×28 dp track, 40×24 dp thumb that swells into glass with colour fringes while it moves, sampling its own track only (7.1). The row stays the only semantic switch; where the row's setter is a plain setting (settings rows and tiles, Boost) the thumb can also be dragged across, and the drag takes the touch past the touch slop so the row does not flip it a second time. Riff's old switch and its tokens are removed. Phone (debug app, API 36): `artifacts/quality/kyant-6.3/p7-look.png`, `p7-drag.png` (glass thumb mid-drag on Frosted glass), drag off then tap on restored the setting. Sliders follow.

**Sliders done, 13 November:** `CapsuleSlider` (every settings slider) draws Kyant's slider (`RiffLiquidSlider.kt`, Apache-2.0 attribution): grey track filled with Riff's pink, recorded into its own `layerBackdrop`; a 40×24 dp white thumb that, while held or dragged, swells 1.5× into glass (lens 10/14 dp, colour fringe on, Kyant's highlight and shadow) bending that track. Material 3's `Slider` still owns range, steps, disabled, finish, haptics and screen-reader values. The swell goes through `drawBackdrop`'s `layerBlock`: an outer `graphicsLayer` scale left the sampled track drawn below the thumb on the phone (`p7-slider-drag.png`), fixed in `p7-slider-drag2.png`. The player's thin seek bar (`ThinSlider`, still `GlassThumb`) moves with 7.2.3.

Seen on the phone the same morning: Look & feel shows Riff's notice "Your phone is warm or saving power, so the glass has no colour fringe for now" (thermal status 2). It belongs to Riff's own renderer; the Kyant glass keeps its fringe (6.2.2 amended). The notice and that policy go when Riff's renderer is retired (Phase 9). Superseded the same day: the owner removed the heat and battery-saver policy and both notices outright (6.2.2), so only Solid controls and Android 12 change the glass.

PR lane for switches and sliders: the first run failed three settings-screen tests because the new switch read `LocalAccessibilitySettings`, which those screens' tests do not provide; the switch and thumb now read Solid controls from `LocalGlassStyle` (Solid quality) and reduced motion from `LocalMotionPolicy`, as Riff's own glass does. The second run failed only Plus `AccessibilitySweepLandscapeTest.searchFailure` (an `IllegalArgumentException` inside Compose); it passes alone, and it also failed on 12 November before any Kyant code (lane of ae110d3), so it is an existing flaky test, not this change. The third run passed (PASS_LOCAL).

#### 7.2.3 Player and Search

Prove artwork arrival/transition in `PlayerBackdrop.kt` first. Migrate `ThinSlider.kt` / `InlineQueue.kt` preserving seeks, replay haptics and transport. Then migrate detached Search/simple shell surfaces without moving them or changing behavior.

### 7.3 Migrate complex shell controls

**Started, 13 November (laptop only):** the shell scene (`GlassScene`) now also feeds a Kyant layer (`glassBackdrop.kyant`), and the mini-player, navigation bar, Search button and rail are Kyant glass over it (they are drawn after the scene closes, so outside their source). The tab lens still draws the scene's Riff layer and now counts itself as its reader, since the bar no longer keeps that layer recorded. The pressed lens itself (item 4) is still Riff's until Kyant's pop-out tabs replace it. Queue pills (7.2.3) read a Kyant layer on `PlayerBackdrop`'s canvas, recorded as an outer modifier, not from inside its draw.

1. Mini-player after morph proof: preserve drag/open/close geometry and artwork/text handoff.
2. Segmented controls: lens-free label source, existing long press and selection model.
3. Navigation: retain `TabLensMotion`/`ShellModel`, hold/drag/release timing, detached Search, external navigation during gesture and RTL. Hidden copies stay nonsemantic/noninteractive.
4. Owner reviews navigation against outward-lens references; no equivalent public direction parameter exists. Kyant's demo `LiquidBottomTabs` (2.0.1) does pop out: on press the selection pill scales to 78/56 (about 1.4×), its lens grows from zero to 10/14 dp with chromatic aberration, highlight and shadow fade in, it stretches with drag velocity, the tab content seen through it is scaled 1.2×, and the whole bar grows by 16 dp. The owner expects this to replace the outward-reading lens; confirm on the device.
5. Apply accepted Bar role to rail/player-pane layouts without unnecessary bottom-tab gestures.

**Pop-out selection, 13 November (laptop only, awaiting the owner's look on the phone):** `TabLens` draws Kyant's selection (`RiffKyantTabs.kt`, adapted from `LiquidBottomTabs`, Apache-2.0) wherever its tabs and page both carry a Kyant layer, for the navigation bar and the segmented controls alike: it reads the page and the tabs together, the tabs magnified up to 1.2× as it lifts, a 10/14 dp lens with colour fringe, Kyant's highlight, shadow and 8 dp inner shadow fading in with the lift; at rest a faint white pill. Riff's `TabLensMotion` still moves and sizes it (hold, drag, release, detached Search, RTL); the demo's own drag animation, tinted tab copy and 16 dp bar growth are not used (growing the bar needs Kyant's `layerBlock`, a follow-up if the owner wants it). Solid controls keep Riff's lens. The page's Riff layer is no longer recorded for the tab bar.

**Kyant's own pill, 13 November (owner: "the pill in the bottom tab doesn't behave like kyant's"):** the bottom bar is now `KyantLiquidTabBar` (`RiffKyantBottomTabs.kt`) moved by `KyantTabMotion`, ported from the catalog's `LiquidBottomTabs`, `DampedDragAnimation` and `InteractiveHighlight` with Kyant's springs unchanged: touching the pill presses it at once (78/56 on separate width and height springs, so it wobbles), only the pill drags, it follows on a stiff spring and stretches with signed speed, letting go picks the nearest stop and it shrinks only within 2.5 % of the range of it; a tapped tab makes the pill pop, glide and settle; the bar grows 16 dp while pressed (Kyant's `layerBlock`, added to `kyantGlass`) and is nudged up to 4 dp the way it is dragged; a hidden copy of the tabs, all pink and each magnified 1.2× about its own centre, is what the pill shows, so the chosen tab's pink is the pill's; the bar's glow follows the pill. Riff keeps the detached Search button (a fifth stop), selection model, haptics, semantics and right to left; Solid controls and reduced motion keep Riff's pill and lens; segmented controls keep `TabLensMotion`. Phone, 13 Nov 12:5x: press, drag over Podcasts and Radio, release on Radio, and a tap from Radio to Home all behave so. A drag that starts off the pill now moves nothing, as in Kyant's demo (Riff's bar used to lift its lens anywhere). Then, after the owner's picture of Kyant's pressed pill: the hidden copy carries the bar's glow, so the light goes on inside the pill, and its glass is the resting pill's height, so the popped pill bends that glass's lit edges into bands (ef2d391). **Owner approved on the phone, 13 Nov: "Matches"** (7.3 item 4 closed).

The player's thin seek bar thumb (`GlassThumb`, used by `ThinSlider`) is Kyant glass while held, over its track's Kyant layer (`KyantHeldThumb`). Look & feel's Preview bar is Kyant glass, so it previews what the sliders set. The Home, Radio and Search category chips are Kyant glass too: their glass faces are drawn by `GlassCategoryLabels` above the scene (the chip in the page is an invisible placeholder for touch and accessibility), so they were already outside their source. Still on Riff after this: the Glass gallery's comparison pieces, and the menus and popups (Phase 8).

Adapt only needed utilities. Avoid stale callbacks/ranges, zero-range normalization, wall-clock velocity and cancelled gestures committing actions. Use event/monotonic time, profile coroutine activity and do not copy multiplatform frame helpers unchanged.

**Phase exit:** approved components pass capture/semantics/interaction tests, no frozen artwork/recursion/misalignment, navigation review and PR gate completed.

## Phase 8 — Cross-window, nested and optional glass

### 8.1 Prove a window adapter

**Implemented, 13 November (laptop only; no phone evidence yet, the phone was unplugged):** `ScreenBackdrop` (`RiffKyantPopup.kt`) is a public Kyant `Backdrop` over Riff's `FrostedBackdrop`: the same source owner, recorded only while a pop-out reads it, and the same refresh (the app window's pre-draw listener bumps a frame the backdrop reads while drawing, so a popup draws again only when the app does, with no idle loop). It places the app's layer by screen positions (`positionOnScreen` of the source and of the glass), not window ones; pop-outs pass no `layerBlock`, so none is applied. Kyant's effects draw the glass: vibrancy, the pop-outs' frosted blur (22 dp at 100% Frost intensity, as before), the Glass intensity bend with colour fringe (none on Android 12), Kyant's highlight (left out of software drawing), then Riff's grey tint, sheen and hairline rim for readability. No shadow, since panels are clipped to their shape.


Retain `FrostedBackdrop` source ownership/source-window refresh. A `positionInWindow()` difference does not prove alignment between windows. If required, add a public `Backdrop` screen-coordinate bridge while reusing official effects. Avoid receiver deformation until compensation is proven.

Preserve source/destination origins, insets, movement, source-only freshness, listener cleanup and no idle redraw loop. Use exported panels for nested controls.

### 8.2 Migrate separate-window surfaces in order

**Implemented, 13 November (laptop only):** `frostedPopupBackground` draws the Kyant pop-out glass, so every menu (`SongActionMenu`, `PlayerActionMenu`), every `FrostedAlertDialog`, `GlassSheet` and the selection bar's nonfocusable `Popup` are Kyant glass; their focus, anchors, scrolling, dismissal, scrim, modal semantics and drag are Material's as before. Solid controls, and a pop-out with no app source, keep the opaque drawing. The in-window notices (`GlassNotice`) are Kyant glass over the shell scene (drawn after `GlassScene` closes). Still Riff's: the cards nested inside the What's New sheet (nested glass in a sheet window) and the Glass gallery's comparison pieces. Not yet proven: stationary and moving windows on the phone, and RenderThread stability under repeated selection, scroll and menu use (9.2).


1. Menus/dialogs: supported inner lens plus outer reveal clip; preserve focus, anchors, scrolling and dismissal. An in-scene demo is not an Android Dialog proof.
2. Sheets: preserve scrim, modal semantics, touch blocking, insets and dragging; exclude children from sampled panels.
3. Selection bar: retain separate nonfocusable Popup. Repeated selection/scroll/menu operations require native RenderThread recursion regression checks.

**Exit:** correct pixels for stationary/moving windows, live refresh and native stability. Unresolved capture failures block affected consumers.

### 8.3 Optional coverage and exclusions

In scope by the owner's 11 November whole-app decision: Settings/Encore cards, sign-in surfaces, notices, lyrics header controls and Plus equalizer visuals. Protect readability, existing equalizer layout, lyric performance and parent semantics. Repeated dark cards need measured benefit to justify cost.

Do not make list rows, artwork or lyrics text glass. Exposed full-player transport icons require separate design approval for change. Widgets, notifications and Android Auto are outside this Compose renderer. Native `SurfaceView` and embedded `WebView` video pixels are not proven capturable; use approved fallbacks without redesigning the video pipeline.

**Phase exit:** coverage matches actual migration, optional/window costs measured, required review and PR gate completed.

## Phase 9 — Validation, retirement and handoff

### 9.1 Attribute changes with comparable measurements

Compare no-glass, optimized current glass, Compose-aligned current glass and Kyant on the same device/workload. Separate existing failures, Compose effects, renderer effects and new regressions. Record absolute budgets, comparative deltas, edition/source, refresh, thermal state and sample count. Remove redundant layers/decoration based on traces; do not presume downsampling or fork speculatively.

### 9.2 Shared acceptance matrix

| Area | Required evidence |
|---|---|
| Queue | 1/200/2,000 entries, batches, duplicates, shuffle, restore, cancellation, owners; main/audio/UI metrics separate |
| Playback | Cold/warm/partial cache, truncation, weak/lost network, long-pause seek, recovery, skips, blends |
| Audio/Plus | Settled/dragged EQ, Sing cancel/reprepare, cold activation, underruns, seeks and output equivalence |
| Storage | Large downloads, targeted revisions, lyrics changes, held/failed writer, migration/process death |
| Platforms | API 31, 33, 36; both editions |
| Graphics | Static/moving patterns, bright/dark/saturated artwork, arrival/transition, supported/asymmetric shapes |
| Layout | Compact, wide rail/player pane, RTL; default/1.3×/1.6×/2× text where supported |
| Lifecycle/windows | App/Popup/Dialog/sheet, origins/insets/movement, attach/detach, navigation away/back, foreground/background |
| Policy | Full/Frost/Solid (Reduced and the thermal/battery policy removed, owner 13 Nov: heat and battery saver change nothing), reduced motion, animator scale zero |
| Accessibility | One action owner, checked/selected/range semantics, TalkBack/keyboard/focus, ≥48 dp, labels/tags |
| Contrast | Composited background: normal text 4.5:1; large text/essential controls 3:1; dark app under system light/dark |
| GPU/native | Rim refraction, blur, sharp content, fresh aligned samples, no page texture dragged by press, nested child exclusion, no recursion |
| Memory/power | Long sessions/skips/blends, steady-state resources, listener/layer cleanup, no hidden/static perpetual redraw |

### 9.3 Required budgets and build gates

Use [performance protocol](quality/performance.md) and README lanes: Tier R action p95 150 ms; cold start 2 seconds; 60 Hz missed deadlines 2% Tier R/5% Tier L; retained memory growth `max(10%, 20 MiB)`; Riff APK ≤30 MiB (raised from 16 MiB, owner, 12 November 2026). Also measure panel high refresh. Nominal 60/120 Hz intervals are 16.67/8.33 ms, not replacement protocol thresholds.

Both editions must compile, pass relevant unit/Compose tests, release lint, release/shrinking/content checks, strict dependency verification and `python scripts/quality/verify.py --lane pr`. Preserve SDK/package/signing and keep unwanted demo runtimes/Plus models out of Riff. Focused tasks include `:app:assembleRiffDebug`, `:app:assemblePlusDebug`, both debug unit-test tasks and both release lint tasks.

Regenerate baseline profile after shell/player/queue changes; run authorized physical-device benchmark lanes. Prior acceptance is not new acceptance. Use 0.3's agreed comparative tolerance. Missing device/provider/receiver evidence stays open. No speedup percentage is promised.

### 9.4 Retire only accepted obsolete paths

Temporary comparison switches need removal criteria. Remove custom-renderer/raw-layer paths only once every consumer within accepted scope passes. Explicitly retain still-required unmigrated paths. End with one accepted renderer per migrated surface rather than indefinite duplicate implementations.

### 9.5 Update evidence and handoff

Record implementation identity, artifact/source provenance, resolved graph, adapted-source attribution, screenshots, measurements, failures and limitations. Update affected active-plan logs and document superseded decisions without rewriting shipped history. Keep publication, pushes and real-account writes behind separate gates.

Maintain a task log keyed by the [executable plan](#executable-plan)'s task IDs, with phase/subphase, source IDs, status (**Not started / In progress / Blocked / Verified**), revision, focused checks, PR-lane evidence, device evidence and unresolved decisions. This consolidation completes no implementation task.

**Batch F task log, 13 November 2026 (branch `kyant-phase6`, local commits only, nothing pushed):**

| Phase | Status | Focused checks | Device evidence | Open |
|---|---|---|---|---|
| 6 (diagnostic proof) | Verified | unit tests, both editions compile | Glass gallery button, owner approved the tuned look 13 Nov | — |
| 7.1–7.2 (capture graph, buttons, switches, sliders, seek thumb) | Verified | unit/Compose tests per step, static checks | switches/sliders 13 Nov; Kyant 21/21 gallery + M1/M2 31/31 shots approved 22–23 Nov | — |
| 7.3 (shell: mini-player, bar, rail, Search, pop-out tab selection, chips) | Verified | unit/Compose tests per step, `KyantTabMotionTest` | pop-out tab pill 13 Nov; Kyant 21/21 gallery + landscape `GlassRail` (M3 H9) verified 22–23 Nov | — |
| 8 (window adapter; menus, dialogs, sheets, selection bar, notices) | Verified | `RiffKyantPopupTest`, both editions compile | menus/dialogs/notices 13 Nov; Kyant 21/21 gallery approved 22–23 Nov (Frost What's New mini-player bleed noted, accepted as-is) | — |
| 9.1–9.3 (measurements, matrix, budgets) | Verified (Tier R + API 31/33/36; pre-release PR lane at end of 0.40.0) | one PR lane at end of 0.40.0 | 23 Nov: 120 Hz Riff Kyant vs E2 accepted by owner (+1.1–3.6 ms CPU P50, all P50 overruns negative); Baseline Profile regenerated (73,185 rules, 356 Kyant); Tier R cold start (1,964 ms), 6 actions (21.8–74.9 ms), 2,000-queue (221 ms), first audio (300 ms), MemoryCheck (−6.1 MB) all PASS; API 31/33/36 matrix PASS (`docs/quality/performance.md`) | pre-release full PR lane at end of 0.40.0; Tier L phone not available |
| 9.4 (retire Riff's renderer) | Retained by design | — | — | Riff's renderer is explicitly retained only for Solid controls, Glass gallery comparison pieces, and cards nested in the What's New sheet |
| Owner fixes 13 Nov | Done | `RiffGlassTest`, `EnqueueNoticeTest`, `QueueCoordinatorTest` | — | heat/battery-saver glass policy and both notices removed; Add to queue moves a queued song to play next |
| Automix overhaul ([plan](automix-audit-and-improvement-plan-2026-11-13.md)) | In progress: Phases 0 and 1 done on the laptop 13 Nov (Phase 1: fe9dbca, 1a63f54, 37cf5be, 00b4ff4); Phase 2 started on the owner's word 13 Nov, 2.1 to 2.7 done on the laptop 14 Nov (49e7029, b975574, fea1de1, 1e7e426, a1d2e79, 72efc35 and 2.3's selector), 2.8 (whole-song structure, Riff+) on the owner's word 14 Nov, 2.6's band heuristic measured and not shipped; log at the end of the plan's section 9 | both editions' unit tests; static checks | — (0.1's phone collection, 1.11's album later) | 2.3's acceptance and the echo row wait for the owner's blind listen (artifacts/automix/listen-echo); 2.8's hit rate needs whole songs and the owner's hand marks; 2.1, 2.7, 2.8 and 2.6's stems need the phone; Phase 1's PC measures done 13 Nov: 1.1 and 1.10 met, 1.2's trim predicted from K-weighted levels and aimed at the songs' own levels (owner 13 Nov), its acceptance restated and met; section 9 answered 13 Nov; ships in 0.40.0 with Kyant (owner renamed it back from 0.35.0, 14 Nov); fix 1.6 dropped |

**Kyant accepted by the owner, 22 November 2026** (the look): `KyantSurfacesDeviceTest` (25bd25db) took every surface in Full, Frost and Solid on the phone, 21 of 21 (`artifacts/device/night-2026-11-21/kyant/gallery.html`); not covered there: the landscape rail and the artwork variants. The same night `FrameBenchmark` ran on Riff+ at the phone's 60 Hz (E2 was Riff at 120 Hz, so the overruns do not compare; CPU frame time P50 · P90 · P99, ms): Home 9.3 · 12.5 · 19.2 (E2 glass on 7.2 · 9.6 · 15.0), collection 11.0 · 13.8 · 21.8 (6.8 · 10.0 · 12.9), player and queue 7.7 · 10.6 · 15.6 (6.7 · 8.3 · 13.0); missed deadlines 15.4 %, 34.2 % and 9.9 % against 9.3's 2 %/5 %. Still open for 9.1: the comparable run (Riff, E2's conditions) and the owner's tolerance; 9.2 and 9.4 as above.

**Automix overhaul, room made on 13 November (owner: "dont start now").** The owner's [Automix audit and improvement plan](automix-audit-and-improvement-plan-2026-11-13.md) is queued here and starts only when the owner says so. When it starts: its Phases 0–3 (measure, quick wins, planner and analysis, DSP) need no timing gate; Phase 4 (the mixer, beat-matching, stems) stays behind the gate of its section 8. Its files (`Crossfade.kt`, `AudioTransitionCoordinator.kt`, `SmartTransition.kt`, `TrackAnalysis.kt`, `AnalysisStore.kt`, `plus/BeatModel.kt`, the Riff+ processors) do not overlap the Kyant work, so the two can proceed side by side; its own checks per phase, then the one PR lane covers both. The owner answered its section 9 the same day (recorded at the end of that section): it ships with Kyant, in 0.35.0 then, now 0.40.0 (owner, 14 November); fix 1.6 (pausing the model on heat or battery saver) is dropped; 2.7's background analysis runs on battery as well as charging, behind a switch that turns it off.

Phone evidence, 13 November 12:33–12:41 (debug app, Riff+ edition, Android 16, thermal status 2): Kyant's pop-out tab selection lifts, magnifies the tabs with colour fringes while dragged, and settles as a faint pill on release (7.3 item 4, awaiting the owner's look). The search result menu (a `DropdownMenu` window), the player's options `Popup` and the Stats for nerds `AlertDialog` read the app beneath through `ScreenBackdrop`, lined up exactly (row titles continue under the glass on the same baseline). Notices are Kyant glass. Twenty open/close rounds of a menu: same process, no fatal, native signal or ANR in logcat. Look & feel shows no heat notice at thermal status 2. Add to queue on Moonlight (fourth after the current song) said "Moved to play next" and put it straight after the current song; on a song not queued it said "Added to queue". Not checked yet: a sheet dragged while open (moving window) and Android 12/13. Seen in passing, not a regression: category chip faces scroll under the status bar (unchanged geometry since before Kyant).

Adapted-source attribution: `RiffLiquidToggle.kt`, `RiffLiquidSlider.kt` and `RiffKyantTabs.kt` carry Apache-2.0 headers naming Kyant0/AndroidLiquidGlass 2.0.1 and the catalog file each adapts; the library itself is `io.github.kyant0:backdrop:2.0.1` under dependency verification.

## Quick patches within their owning phases

Source estimates cover surgical patches, excluding full PR/device checks; they do not replace structural fixes.

| Patch | Destination | Source estimate |
|---|---|---|
| Bound HTTP errors | 1.1 | 10–20 min |
| Lyric dependencies, including gaps/backing | 1.3 | 20–30 min |
| Hoist recording regexes/reuse keys | 2.2 | <30 min; complete batch fix still needed |
| Gate queue projection | 3.1 | 20–30 min / <30 |
| Stop/restart ticker | 3.4.1 | 15–25 min |
| Empty-query/collator fast path and memoization | 5.3.1 | <30 min; Downloads 15–25 |
| Lazy content types | 5.3.2 | <30 min; stable occurrence IDs need careful separate work |
| Shared artwork fallback | 5.5 | 10–20 min |
| EOF throw and test update (R) | 1.1 | not estimated |
| Tick containment and scope handler (R) | 1.6 | not estimated |
| Latch-bounded shutdown save (R) | 1.7 | not estimated |
| Owner-keyed car folders (R) | 1.5.1 | not estimated |
| Download batch transaction (R) | 3.3.3 | not estimated |
| Glass cache key (R) | 5.1 | not estimated; the single read per frame was dropped (owner, 11 Nov) |
| Hoist artwork-URL and stream-id regexes (S2) | 5.5.1, 4.6.2 | <30 min |
| Remember gap-filled lyric lines (S2) | 5.4.2 | <30 min; draw caching is separate work |
| Remember inline queue rows (S2) | 5.3.3 | <30 min |
| Seek labels from whole seconds (S2) | 3.4.3 | <30 min; state split is separate work |
| Warm the disk cache (S2) | 4.6.3 | <30 min |
| Sleep countdown ticks once a second / once a minute (S2) | 5.9.3 | <30 min |

## Source coverage and detailed technical references

### Engineering findings

| E source item | Destination |
|---|---|
| P0.1 Event fan-out | 3.1–3.2 |
| P0.2 Callback preparation | 4.1.1–4.1.3 |
| P0.3 EOF/error bodies | 1.1 |
| P0.4 Completeness | 1.2, then 4.3.2 |
| P0.5 Ownership | 1.5.1–1.5.2 |
| P0.6 Cast startup | 4.3.1 |
| P0.7 Invalidation | 3.3 |
| P0.8 Persistence timeout/outcomes | 3.2.2–3.2.3 |
| P0.9 Sing jobs | 1.4 |
| P0.10 Resources | 4.2/4.4 |
| UI Glass/Lyrics | 5.1/1.3 |
| UI Mini-player/Search | 5.6.1/5.6.2 |
| UI Home/Library | 5.6.3/5.6.4 |
| UI Artwork/Keyboard-tablet | 5.5/5.6.5 |
| Further performance polling/RAM/artwork/JSON | 3.4.1/4.5/5.5/3.4.2 |
| Listening opportunities | 5.7/5.6.1 |
| Evidence, architecture, roadmap, limits | 0.1, phase map, Phase 9 and original architecture references |

### Code review findings

| R source item | Destination | Relation to E/S |
|---|---|---|
| R-C1 Truncated stream read as end of song | 1.1 | Confirms E-P0.3 |
| R-C2 Shutdown save without a real deadline | 1.7, then 3.2.3 | Confirms E-P0.8, S-P1-7; pulled forward |
| R-C3 Storage failure in the tick ends the process | 1.6 | New |
| R-C4 Car folders cross accounts | 1.5.1 | Confirms E-P0.5 |
| R-M5 Every event saves and rebuilds the queue | 3.1.1, 3.1.2 | Confirms E-P0.1, S-P2-4 |
| R-M6 Offline store: constructor I/O, global revision, unbatched writes | 2.3, 3.3.1, 3.3.3 | Confirms S-P0-3, E-P0.7; 3.3.3 new |
| R-M7 Quadratic batch Play next | 2.2 | Confirms S-P0-2; in-batch duplicates new |
| R-M8 Work on the audio thread | 4.1.1, 4.1.2 | Confirms E-P0.2, S-P1-4 |
| R-M9 Glass per-frame work; Kyant decision timing | 5.1, 0.3 | Confirms E Glass, S-P1-2; timing new |
| R-M10 Per-queue stream maps grow | 4.2 | Confirms E-P0.10 |
| R-M11 Unbounded HTTP error body | 1.1 | Confirms E-P0.3 |
| R-M12 Flat package, service shape, singletons | 5.8.6, 5.8.7 | New |
| R-m1 Dead API-level branches | 5.8.1 | New |
| R-m2 Missing title read as "null" | 2.2 | New |
| R-m3 Duplicated video-id pattern | 5.8.2 | New |
| R-m4 Duplicated SHA-256 hex helper | 5.8.3 | New |
| R-m5 Optional update digest | 5.8.4 | New |
| R-m6 Column lookups per cell | 5.8.5 | New |
| R-m7 Two formatting styles, no enforcement | 5.8 note | New |
| Security summary | 5.8 note | New |

### Smoothness findings

| S source item | Destination |
|---|---|
| P0-1 Queue main | 2.1 |
| P0-2 Batch insertion | 2.2 |
| P0-3 Initialization | 2.3 |
| P1-1 Morph | 5.2 |
| P1-2 Glass | 5.1, conditional Phases 6–8 |
| P1-3 Downloads | 3.3 |
| P1-4 Sing I/O | 4.1.2 |
| P1-5 Artwork | 5.5 |
| P1-6 Collection startup | 4.3.2 |
| P1-7 Teardown | 3.2.3 |
| P1-8 SABR reopen | 4.4 |
| P2-1 Checkpoints | 3.2.1 |
| P2-2 Projections | 5.3.1 |
| P2-3 Karaoke | 5.4 |
| P2-4 Queue projection | 3.1.2 |
| P2-5 Ticker | 3.4.1 |
| P2-6 JSON | 3.4.2 |
| P2-7 Lazy identity | 5.3.2 |
| P2-8 Audio metric | 0.2 |
| Summary, quick wins, roadmap | 0.1–0.2, owning phases, quick-patch table and Phase 9 |

### Second-run performance findings

All are code observations at `caef2e9`; none was measured.

| S2 source item | Destination | Relation to E/S/R |
|---|---|---|
| S2-P0-1 Full lyrics: blur layer per visible line (per-frame composition claim withdrawn 12 Nov; P1 until measured) | 5.4.1 | New; 5.4 covers `LyricsKaraoke.kt` only |
| S2-P0-2 One playback state read at the root, rebuilt every tick | 3.4.3 | New; beside 3.1.2 and 3.4.1 |
| S2-P0-3 Collapsed-player lyric line work and allocation | 5.4.2 | New |
| S2-P1-1 Output controls poll binder services on main | 3.4.4 | New |
| S2-P1-2 Next song not preloaded without crossfade | 4.6.1 | New; gated by 4.5 |
| S2-P1-3 Three extra cover decodes; regex per artwork request | 5.5.1 | New; 5.5 covers rendition size |
| S2-P1-4 Visualizer updates in composition at 30 Hz | 5.9.1 | New; Plus |
| S2-P1-5 Inline queue filtered in composition | 5.3.3 | New |
| S2-P1-6 Metered binder call and preference read per lookup | 4.6.2 | New |
| S2-P2-1 Seek labels formatted every tick | 3.4.3 | New |
| S2-P2-2 Backdrop painted twice under glass | 5.9.2 | New; beside 5.1 and 7.1 |
| S2-P2-3 Disk cache opened inside the first play | 4.6.3 | New |
| S2-P2-4 One-song tap goes through a request file | 4.6.4 | New; extends 2.1 |
| S2-P2-5 Sleep countdown ticks every 250 ms | 5.9.3 | New |

Checked and left out: the five-second full-queue save (already 3.2.1), `FreeSpaceCacheEvictor`'s free-space read per span, `CachedStreamIndex` rewrites, the Riff+ stats dialog's one-second poll and the settings loop clock (deferred read). None is a finding.

### Kyant sections and ordered checklist

| K source item | Destination |
|---|---|
| §1–2 Summary/current architecture | Combined assessment, 0.1, 6.1–6.2 |
| §3 API/engine/demo analysis | 6.2.1, 7.2–7.3; detailed source retained |
| §4–6 Compatibility/approach | 0.3, 6.1–6.3 |
| §7 Components | 7.2–7.3, 8.2–8.3 |
| §8 Capture/animation | 6.2, 7.1–7.3, 8.1 |
| §9 Performance/accessibility | 0.1–0.3, 6.2.2, 9.1–9.3 |
| §10 Seven implementation stages | Phases 0/6–9 |
| §11 File inventories | Ownership table below and linked detailed inventory |
| §12 Risks/license | Affected phase gates, 6.1.2, 9.2–9.4 |
| P01–P07, R1 | 0.1–0.3, 6.1, 7.1 |
| B01–B06 | 6.1–6.2 |
| C01–C05, R2 | 6.3 |
| A01–A03 | 7.1, policy in 6.2 |
| A04–A09 | 7.2.1–7.2.3 |
| A10–A13, R3 | 7.3 |
| W01–W05, R4 | 8.1–8.2 |
| F01 | 8.3 |
| F02–F03 | 9.1 |
| F04–F05 | 9.2–9.3 |
| F06 | 9.4 |
| F07–F08, R5 | 9.3–9.5 |
| §14 Acceptance | 6.3, 9.2–9.3 |
| §15 Open decisions | 0.3 and affected evidence-dependent subphases |

### File ownership and technical evidence

Kotlin filenames refer to the relevant source set under `java/com/musicglass/personal`. Existing per-finding file/symbol/line evidence remains in E/S. Paths and proposed files below are planning references, not changes applied by this report.

| Area | Main files and boundaries |
|---|---|
| Rendering/build | `gradle/libs.versions.toml`, `app/build.gradle.kts`, `gradle/verification-metadata.xml`, `RiffGlass.kt`, `GlassQuality.kt`, `GlassMotion.kt`, `DesignTokens.kt` |
| Capture/shell | `RiffApp.kt`, `ShellScene.kt`, `ShellChrome.kt`, `PlayerBackdrop.kt`, `ShellRail.kt`, `FrostedPopup.kt` |
| Components | `GlassGallery.kt`, `ScreenParts.kt`, `GlassControls.kt`, `CapsuleSlider.kt`, `ThinSlider.kt`, `GlassSegmented.kt`, `SettingsBento.kt`, `SettingsScreen.kt`, `SettingsSound.kt`, `NowPlaying.kt`, `InlineQueue.kt`, `GlassCategoryChip.kt` |
| Optional/windows | `LyricsPanel.kt`, `AccountScreen.kt`, `SignInDesign.kt`, `EncoreScreen.kt`, `PlayerActionMenu.kt`, `SongActionMenu.kt`, `SongSelection.kt`, `WhatsNew.kt` |
| Conditional edition signatures | `EditionFeatures.kt`, Riff/Plus `Edition.kt`, Plus `EqualizerScreen.kt`/`DjOrderDialog.kt`; preserve neutral seams |
| Behavior regression subjects | `ShellNavigation.kt`, `NavigationLens.kt`, `AccessibilitySettings.kt`, video renderers, playback services; renderer migration alone requires no behavior change |
| Proposed adapters | `RiffKyantBackdrop.kt`, `RiffKyantGlass.kt`, `RiffLiquidButton.kt`, optional `RiffGlassInteraction.kt` |
| Verification | verification `FeaturePreviewActivity.kt`/`FeatureTestActivity`; existing glass/accessibility/contrast/baseline/tab-lens tests; `FrostedPopupDeviceTest`; proposed Kyant policy/button/native rendering/window tests |
| Benchmarks | `ActionBenchmark.kt`, `FrameBenchmark.kt`, `MemoryCheck.kt`, startup audio diagnostics, baseline profile |
| Records | `NOTICE.md`, license inventory/CSV, upstream license file, glass/performance quality docs, active plan and shipped-feature supersession record |

For full existing/proposed paths, responsibilities, per-file risk and dependencies, see [K §11 file-level plan](kyant-liquid-glass-integration-analysis-2026-11-11.md#11-file-level-change-plan). For detailed capture, compositing, shader/effect/shape behavior, APIs, demo values and local-source references, see [K §3](kyant-liquid-glass-integration-analysis-2026-11-11.md#3-kyant-backdrop-architecture). For original task-by-task acceptance, see [K §13](kyant-liquid-glass-integration-analysis-2026-11-11.md#13-ordered-implementation-checklist); all tasks map to the merged phases above rather than a competing execution order.

The originals preserve research provenance and detailed code anchors. The combined report consolidates every finding category, proposal, gate and acceptance requirement without claiming that proposed fixes, library compatibility or expected improvements have been verified.
