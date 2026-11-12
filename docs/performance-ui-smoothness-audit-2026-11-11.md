# Riff Android Performance and UI Smoothness Audit

**Date:** 11 November 2026  
**Scope:** Android Riff and Riff+ only  
**Workspace:** `C:\Volume D\Riff`  
**Method:** Read-only source audit and review of retained benchmark evidence

The largest verified stall is queue installation: the existing phone benchmarks record **219–224 ms of synchronous main-thread work for a 2,000-track queue**. The strongest recurring smoothness candidates are glass rendering, player morph layout, and download updates that repeatedly rebuild an entire screen.

This report covers **Android Riff and Riff+ only**. I inventoried the 290 production Kotlin files and traced the relevant playback, rendering, storage, lifecycle, and coroutine paths. **No application code was changed, and no new device benchmarks were run.** Existing measurements establish the failures; static analysis identifies the mechanisms below. Savings without a before/after measurement are expressed as reductions in work or validation targets.

## 1. Executive Bottleneck Summary

| Priority | Root cause | Evidence and consequence |
|---|---|---|
| 1 | **Large queue operations monopolize main** | Queue installation already measures approximately 220 ms. Batch “Play next” adds quadratic recording comparisons and individual playlist mutations. |
| 2 | **Animation work reaches composition and resource construction** | Player morph progress changes composition-time dimensions and offsets. Glass constructs native effects during drawing and refreshes each piece from a window pre-draw listener. |
| 3 | **Download invalidation is much broader than the change** | Byte progress and listening statistics share a revision counter. Each revision can trigger database decoding, integrity checks, filesystem enumeration, sorting, and screen recomposition. |
| 4 | **Blocking storage work crosses latency-sensitive boundaries** | Offline-store construction can block main. Sing opens and maps files from its audio processor. Service shutdown synchronously waits for persistence. |
| 5 | **Artwork requests ignore their display role** | The global mapper upgrades thumbnails and small palette requests to 1024-pixel network resources, even when the decoded result is much smaller. |

The latest retained Tier R results are:

| Journey, 60 Hz | Riff missed deadlines | Riff+ missed deadlines | Budget |
|---|---:|---:|---:|
| Home scrolling | 15.1% | 16.0% | 2% |
| Collection scrolling | 14.5% | 13.0% | 2% |
| Player and queue | 15.0% | 14.8% | 2% |

Sources: [Riff benchmark summary, lines 15–17](<C:/Volume D/Riff/artifacts/quality/lanes/benchmark-20261109T064256Z/benchmark-summary.log:15>), [Riff+ benchmark summary, lines 15–17](<C:/Volume D/Riff/artifacts/quality/lanes/benchmark-20261109T074137Z/benchmark-summary.log:15>).

These results demonstrate a smoothness problem. They do **not** establish what fraction comes from each finding. At 60 Hz the nominal frame interval is 16.67 ms; at 120 Hz it is 8.33 ms.

The execution paths traced were:

| Event | End-to-end path |
|---|---|
| Track tap | `sendCatalogQueue()` → JSON encoding on the request I/O lane → service decoding on its decoder lane → **main-thread `playCatalogQueue()`** → deferred media source → download/cache lookup → provider resolution → Media3 loading/decoding → audio advancement callback. |
| Playback tick | Main-handler ticker every 500 ms → `refresh(false)` → separate `positionMs` snapshot state → seek UI. Lyrics additionally read interpolated/current position on their frame clock. |
| Audio reads | Direct HTTP → chunked ranges → Media3 cache → extractor/decoder → edition processors → silence/boost processing → audio sink. SABR supplies a bounded channel to its loader-facing adapter. |
| Download progress | Transfer crosses another 256,000 bytes → SQLite update → global revision → Downloads effect → full listing/integrity/filesystem work → Compose state publication. |
| Player expansion | Gesture or settle command → `PlayerMorphController.position` → `PlayerMorphHost()` composition → changing geometry, flying artwork/text, clipping and glass. |
| Scroll | Lazy list/grid layout → visible item composition and artwork requests → recorded backdrop → glass sampling. Grid pagination itself uses a derived near-end threshold. |

Several existing safeguards are sound:

- Position is separated from metadata in [PlaybackGateway.kt, lines 301–303](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/PlaybackGateway.kt:301>).
- Full-screen lyrics use lifecycle gating and derived active-line state in [LyricsPanel.kt, lines 89–117](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/LyricsPanel.kt:89>).
- Artwork palette extraction and backdrop generation already run off main in [ArtworkColor.kt, lines 24–32](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/ArtworkColor.kt:24>) and [PlayerBackdrop.kt, lines 192–194](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/PlayerBackdrop.kt:192>).
- Upcoming URL resolution exists in [PlaybackSources.kt, lines 67–85](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/PlaybackSources.kt:67>). Blend-enabled playback also configures 12 seconds of playlist preloading in [Crossfade.kt, lines 273–280](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/Crossfade.kt:273>).
- The gateway, video views, and service have explicit teardown. I found no demonstrated retained-Activity leak in those reviewed ownership paths.

The project uses Kotlin 2.4.10. Blanket claims that every `List` or captured lambda makes a composable unskippable would be incorrect: strong skipping changes those rules. The actionable issues here are unnecessary work and changing identities, not missing annotations by themselves. [Build version](<C:/Volume D/Riff/gradle/libs.versions.toml:3>), [Compose strong-skipping documentation](https://developer.android.com/develop/ui/compose/performance/stability/strongskipping).

## 2. Detailed Findings Table & Breakdown

P0 denotes a critical stall path; P1 denotes noticeable latency or recurring rendering cost; P2 denotes allocation, redundant work, or an architectural/measurement weakness.

| ID | Finding | Applies to |
|---|---|---|
| P0-1 | Approximately 220 ms queue installation on main | Both |
| P0-2 | Quadratic batch “Play next” | Both |
| P0-3 | Synchronous offline-store initialization | Both |
| P1-1 | Morph progress drives composition and layout | Both |
| P1-2 | Glass reconstructs effects and repeats capture work | Both |
| P1-3 | Download revisions trigger full-library refreshes | Both |
| P1-4 | Sing performs file access in audio processing | Plus |
| P1-5 | Small artwork requests fetch full-size resources | Both |
| P1-6 | A loaded song waits for every collection page | Both |
| P1-7 | Lifecycle persistence blocks main | Both |
| P1-8 | SABR reopening replays the encoded prefix | Both |
| P2-1 | Position checkpoints serialize the entire queue | Both |
| P2-2 | Collection projections perform avoidable work | Both |
| P2-3 | Karaoke drawing allocates and repeats text painting | Both |
| P2-4 | Every controller event rebuilds queue metadata | Both |
| P2-5 | UI ticker continues while backgrounded or paused | Both |
| P2-6 | Transport changes reparse collection JSON on main | Both |
| P2-7 | Lazy item identity and reuse are underspecified | Both |
| P2-8 | “First audio” benchmark measures a UI proxy | Both |

### P0: Critical Frame Drops / Stalls

**ID & Title:** `[P0-1] Large queue installation blocks main for approximately 220 ms`

- **Location:** [app/src/main/java/com/musicglass/personal/QueueCoordinator.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/QueueCoordinator.kt:186>) — lines **186–231**, `playCatalogQueue()`; [MusicPlaybackService.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/MusicPlaybackService.kt:416>) — lines **416–426**, `PLAY_CATALOG_QUEUE` handling.
- **The Mechanism (Why it hurts):** File reading and JSON decoding correctly occur off main. The decoded queue then returns to main, where the service reconstructs tracks, validates IDs, constructs every `MediaItem`, creates entry metadata, updates queue bookkeeping, and installs the playlist synchronously. Existing `queue_main` measurements are **218.6 ms p95 for Riff** and **224.0 ms for Plus**. That is about 13 nominal 60 Hz frame intervals, despite passing the much looser overall queue-action budget. [Riff evidence](<C:/Volume D/Riff/artifacts/quality/lanes/benchmark-20261109T064256Z/benchmark-summary.log:25>), [Plus evidence](<C:/Volume D/Riff/artifacts/quality/lanes/benchmark-20261109T074137Z/benchmark-summary.log:25>).
- **The Fix:** Extend the existing preparation phase to return a validated, immutable prepared queue. Capture account scope and artwork-index inputs first; build tracks and `MediaItem`s on the worker lane. Main should validate the generation ticket and perform player mutations. Separately measure Media3 installation after removing app-owned construction.
- **Expected Impact:** Removes O(queue size) app-owned construction from the measured main span. Target a main application phase below one frame interval on the reference phone; the achievable reduction requires a new trace.

Architectural sketch:

```kotlin
// Before
val snapshot = withContext(queueDecoder) { decodeRequest(file) }
applyOnMain { queue.playCatalogQueue(player, args, snapshot, ticket) }

// After
val prepared = withContext(queueDecoder) {
    decodeValidateAndBuildQueue(file, capturedScope, artworkSnapshot)
}
applyOnMain {
    if (ticketStillValid(ticket)) {
        installPreparedQueue(player, prepared)
    }
}
```

`Player` calls must remain on its application thread.

---

**ID & Title:** `[P0-2] Batch “Play next” performs quadratic work and individual insertions`

- **Location:** [app/src/main/java/com/musicglass/personal/QueueCoordinator.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/QueueCoordinator.kt:191>) — lines **191–200**, `playCatalogQueue()`; lines **286–288**, `indexOfRecording()`; [ProviderCatalog.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/ProviderCatalog.kt:294>) — lines **294–297**, `queueRecordingKey()`; [QueueOrder.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/QueueOrder.kt:53>) — lines **53–59**, `nextSlot()` / `userAdded()`.
- **The Mechanism (Why it hurts):** Each candidate scans the existing playlist. Non-ID matches normalize both recording names, including regex construction and string processing. Every accepted song then rescans the growing “play next” prefix and calls `addMediaItem()` separately. Adding 500 songs to 1,500 existing entries can require approximately **750,000 recording comparisons**, followed by a growing-prefix scan and 500 playlist mutations, all on main.
- **The Fix:** Snapshot existing video IDs and normalized recording keys once. Normalize each candidate once, preserving the current duplicate policy. Compute the insertion slot once, construct the accepted batch off main, and use one `addMediaItems(slot, items)` operation. Register the batch’s pinned entry IDs together.
- **Expected Impact:** Reduces duplicate checking from O(N×M) to O(N+M), eliminates the repeated insertion-slot traversal, and changes M player mutations to one.

---

**ID & Title:** `[P0-3] Offline-store construction can block the UI thread on database and filesystem work`

- **Location:** [app/src/main/java/com/musicglass/personal/OfflineMusicStore.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/OfflineMusicStore.kt:26>) — lines **26–63**, constructor / `get()`; lines **344–376**, `reconcile()`; [MusicPlaybackService.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/MusicPlaybackService.kt:154>) — lines **154–156**, lazy queue/source construction, reached from `onCreate()` at line **212**; [DownloadsScreen.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/DownloadsScreen.kt:167>) — lines **167–169**, `DownloadsScreen()`.
- **The Mechanism (Why it hurts):** `get()` constructs the store under a monitor. Construction creates directories and immediately calls `reconcile()`, which opens/upgrades SQLite, queries pending rows, sweeps files, completes removals, and checks legacy download timestamps. Main can either execute this work itself or wait for another thread constructing the same singleton. Starting an I/O warm-up beforehand does not eliminate that lock-wait race.
- **The Fix:** Separate lightweight object construction from initialization. Give the process one shared asynchronous initialization result; consumers suspend on readiness rather than acquiring a constructor monitor that encloses I/O. Keep reconciliation before transfers and expose a loading state to screens.
- **Expected Impact:** Eliminates this cold-start database/filesystem path from main and removes main-thread waiting on the initialization monitor. Duration depends on stored data and storage speed.

### P1: Noticeable Latency / Jank

**ID & Title:** `[P1-1] Player morph progress is consumed during composition`

- **Location:** [app/src/main/java/com/musicglass/personal/PlayerPresentation.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/PlayerPresentation.kt:266>) — lines **266–295**, `PlayerMorphHost()`; lines **327–348**, panel geometry; lines **389–445**, flying artwork/text.
- **The Mechanism (Why it hurts):** `progress()` is read at line 272. Each animation update recalculates composition-time offsets, width, height, shape, and flying-element dimensions. Passing lambdas to some children does not defer this earlier read. The root shell already protects itself with derived thresholds; the remaining work is concentrated in the morph host.
- **The Fix:** Keep the full player measured at its final size. Put interpolated placement and clipping in a dedicated layout/modifier node, and visual transforms/alpha in layer callbacks that read progress directly. Limit composition state to discrete visibility and interaction thresholds. Merely changing `offset()` does not address the changing width/height.
- **Expected Impact:** Removes continuous progress-driven recomposition from the host’s static content. Placement/drawing still run during the gesture; frame traces should show fewer composition and measurement slices. This follows Compose’s phase-specific state-read behavior. [Compose phases](https://developer.android.com/develop/ui/compose/performance/phases).

```kotlin
// Before: composition observes progress
val p = progress()
Modifier.offset(x = interpolateX(p))

// After: placement observes progress
Modifier.offset {
    IntOffset(interpolateXPx(progress()), interpolateYPx(progress()))
}
```

---

**ID & Title:** `[P1-2] Glass rebuilds native effects during drawing and can sample twice`

- **Location:** [app/src/main/java/com/musicglass/personal/RiffGlass.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/RiffGlass.kt:171>) — lines **171–177**, `GlassPiece.read()`; lines **196–225**, `riffGlass()`; lines **239–266**, `glassEffect()` / `GlassLens.effect()`.
- **The Mechanism (Why it hurts):** Every window pre-draw refreshes every registered glass piece. When a piece’s own draw executes, it calls `piece.read()` again. That draw also creates blur/runtime/chain `RenderEffect` objects. The shader program object is retained, but the effect chain is reconstructed. Paths and rim gradients are also created during drawing.
- **The Fix:** First cache geometry and effect chains using size, density, spec, radius, and zoom as explicit keys. Then coordinate backdrop updates so each piece captures a fresh source once per required frame. Preserve the current freshness behavior while testing that second change—the comments document previous stale-backdrop regressions.
- **Expected Impact:** Unchanged glass geometry/style should perform **zero effect-factory calls per redraw**, rather than up to several per piece. Removes the second capture on frames where both refresh paths execute. GPU and allocation traces must establish the resulting frame improvement.

---

**ID & Title:** `[P1-3] Download progress repeatedly rebuilds and verifies the entire download library`

- **Location:** [app/src/main/java/com/musicglass/personal/OfflineDownloadEngine.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/OfflineDownloadEngine.kt:146>) — lines **146–154**, transfer progress; [OfflineMusicStore.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/OfflineMusicStore.kt:99>) — lines **99–101**, `update()`; **181–182**, `verifyComplete()`; **379–384**, `listened()` / `usedBytes()`; [DownloadsScreen.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/DownloadsScreen.kt:193>) — lines **193–210**, listing effect and projections.
- **The Mechanism (Why it hurts):** Each additional 256,000 bytes updates SQLite and increments the global revision. Listening updates also increment it. The screen reacts by querying/decoding all rows, verifying complete downloads, checking audio/artwork, enumerating files for storage totals, sorting, and replacing its listing. Cancellation of an effect does not immediately interrupt synchronous SQLite/filesystem loops already executing. At 5 Mbit/s, transfer progress alone can generate roughly **2.4 invalidations per second**.
- **The Fix:** Separate structural download changes, per-song progress, and listening statistics. Publish progress to the affected row. Reconcile integrity on entry or a relevant file change; maintain storage totals incrementally. Use a conflated listing reader for genuine structural changes.
- **Expected Impact:** Changes progress handling from repeated O(library size) database/filesystem work to O(1) row updates. Normal listening should cause no download-integrity rescans.

---

**ID & Title:** `[P1-4] Sing opens and maps files on the playback-processing thread`

- **Location:** [app/src/plus/java/com/musicglass/personal/Sing.kt](<C:/Volume D/Riff/app/src/plus/java/com/musicglass/personal/Sing.kt:110>) — lines **110–125**, `SingStore.open()`; **349–368**, `SingProcessor.onFlush()` / `usable()`; **371–395**, `queueInput()`.
- **The Mechanism (Why it hurts):** `onFlush()` can call `usable()`, and `queueInput()` calls it when Sing is active. A generation change executes `store.open()`: filename hashing, file stat/open, header allocation/read, memory mapping, and timestamp update. The sample loop then accesses mapped pages directly. Cold page faults can therefore occur on the thread feeding audio output.
- **The Fix:** Prepare and validate the instrumental on an I/O owner before publishing it to the processor. For predictable playback, supply a bounded prefilled PCM ring or explicitly managed prefetched windows. Publish readiness atomically; keep `queueInput()` limited to prepared-memory access and mixing.
- **Expected Impact:** Removes file opening, mapping setup, and metadata writes from processor execution. A buffered reader also moves storage page faults away from the playback thread. Verify with cold-cache Sing activation, seeks, and crossfades.

---

**ID & Title:** `[P1-5] Thumbnail and palette requests fetch 1024-pixel artwork`

- **Location:** [app/src/main/java/com/musicglass/personal/ArtworkImageLoader.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/ArtworkImageLoader.kt:20>) — lines **20–22**, global mapper; [ProviderArtwork.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/ProviderArtwork.kt:43>) — lines **43–71**, `highQualityArtworkUrl()`; [ArtworkColor.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/ArtworkColor.kt:24>) — lines **24–28**, palette request.
- **The Mechanism (Why it hurts):** The mapper ignores request options and always uses the default 1024 target. A 72-pixel palette decode or small list thumbnail consequently requests the larger CDN resource. Coil may downsample decoding correctly; network payload selection remains oversized. The YouTube fallback can also require a second request after a missing max-resolution image.
- **The Fix:** Make artwork role/size explicit: thumbnail, palette/backdrop sample, and player hero. Select the CDN rendition from physical target pixels, retain 1024 for player artwork, and use distinct size-aware cache keys.
- **Expected Impact:** Reduces bytes and decode input on cold scrolling and palette loads. A 1024² resource contains about **16 times** the pixels of a 256² resource; encoded-byte savings depend on the image.

---

**ID & Title:** `[P1-6] Tapping an available collection song waits for all remaining pages`

- **Location:** [app/src/main/java/com/musicglass/personal/CatalogScreens.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/CatalogScreens.kt:215>) — lines **215–221**, `CatalogDetailScreen()`; [ProviderCatalogRepository.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/ProviderCatalogRepository.kt:193>) — lines **193–215**, `completeCollectionFresh()`; [ImmersiveCollection.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/ImmersiveCollection.kt:88>) — lines **88–102**, `play()` / pending playback.
- **The Mechanism (Why it hurts):** Partial pages are displayed, but `play()` defers every request while `complete` is false, including a tap on an already loaded song. Remaining continuation requests execute serially before stream resolution can begin. One slow later page delays an otherwise playable selection.
- **The Fix:** Start the selected loaded occurrence immediately and append subsequent pages under the same queue generation. Preserve authored order, duplicate occurrence IDs, shuffle semantics, cancellation, and account ownership. Treat “entire collection ready” separately from “selected song playable.”
- **Expected Impact:** Removes the sum of remaining pagination latencies from tap-to-start for loaded songs. The benefit is directly observable with a deliberately delayed second page.

---

**ID & Title:** `[P1-7] Service shutdown blocks main, and its timeout is not a hard I/O deadline`

- **Location:** [app/src/main/java/com/musicglass/personal/PlaybackPersistence.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/PlaybackPersistence.kt:96>) — lines **96–106**, `persist()` / `flushAndClose()`; line **129**, timeout; [MusicPlaybackService.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/MusicPlaybackService.kt:593>) — lines **593–619**, lifecycle callbacks.
- **The Mechanism (Why it hurts):** `onTaskRemoved()` and `onDestroy()` call `runBlocking`, waiting for an I/O write. The nominal timeout is 1,500 ms. The I/O body contains a Java monitor and synchronous serialization/SQLite work; coroutine cancellation cannot guarantee those operations stop at the timeout boundary.
- **The Fix:** Make explicit service shutdown a completion-driven sequence: capture on main, commit on the writer, then stop/release. Keep `onDestroy()` as a nonblocking fallback using the latest committed checkpoint. Preserve owner epochs and the existing durability requirements.
- **Expected Impact:** Removes up to the configured 1.5-second wait—and potentially longer synchronous-I/O delay—from the application main thread during teardown.

---

**ID & Title:** `[P1-8] SABR reopenings reacquire and discard the encoded prefix`

- **Location:** [app/src/main/java/com/musicglass/personal/SabrPlaybackTransport.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/SabrPlaybackTransport.kt:102>) — lines **102–127**, `SabrAudioDataSource.open()`; **142–160**, `read()`.
- **The Mechanism (Why it hurts):** A nonzero byte position creates a new SABR stream with `emittedBytes = 0`. The adapter consumes chunks from the beginning and discards them until it reaches the requested offset. Cache hits avoid this; a forward seek into uncached bytes or a reopened cache hole does not. Its cost grows with the skipped encoded prefix.
- **The Fix:** Share one representation-scoped acquisition session and its acquired bytes across readers. Reopening a reader should attach to acquired data rather than restart acquisition. Any time/segment resume extension must preserve the generated container’s byte layout and seek index.
- **Expected Impact:** Eliminates repeated prefix acquisition on reopen. Unacquired future audio can still require network waiting; whole-track caching does not make that first acquisition instantaneous.

### P2: Memory Churn / Suboptimal Architecture

**ID & Title:** `[P2-1] Position checkpoints serialize the whole queue every five seconds`

- **Location:** [app/src/main/java/com/musicglass/personal/MusicPlaybackService.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/MusicPlaybackService.kt:477>) — lines **477–488**, save loop; [PlaybackPersistence.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/PlaybackPersistence.kt:70>) — lines **70–97**, capture/save; [LibraryState.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/LibraryState.kt:298>) — lines **298–306**, snapshot repository save; [PlaybackSnapshot.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/PlaybackSnapshot.kt:41>) — lines **41–53**, encoding.
- **The Mechanism (Why it hurts):** Timeline caching avoids rebuilding `SavedQueueItem`s on every capture, but persistence still serializes the entire queue for each position checkpoint. The loop also runs while paused. A 2,000-entry queue can produce **1.44 million entry JSON objects per hour** at five-second intervals, before event-triggered saves.
- **The Fix:** Store the queue body by revision and checkpoint position/index/repeat fields separately. Skip unchanged paused checkpoints. Conflate routine position writes while preserving ordered owner changes and final commits.
- **Expected Impact:** Routine checkpoints become O(1) in queue size. Removes repeated large JSON graphs and large-payload database writes.

---

**ID & Title:** `[P2-2] Collection projections normalize empty searches and rebuild unchanged data`

- **Location:** [app/src/main/java/com/musicglass/personal/CollectionTools.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/CollectionTools.kt:23>) — lines **23–40**, `collectionView()`; [DownloadsScreen.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/DownloadsScreen.kt:207>) — lines **207–210**, projections; [ImmersiveCollection.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/ImmersiveCollection.kt:75>) — lines **75–78**, track projections.
- **The Mechanism (Why it hurts):** `collectionView()` normalizes every title/artist even when there are no search terms. It also creates a `Collator` for orders that never use it. Downloads invokes these transformations directly during composition; the collection screen rebuilds its playback-track mapping outside `remember`.
- **The Fix:** Bypass search normalization for an empty query, construct the collator only for relevant sorting, and retain projections by their actual data/query/sort inputs. Precompute normalized search text when source rows change. Move large query projections to a latest-result worker.
- **Expected Impact:** Empty-query original-order views avoid all per-row normalization. Unrelated recompositions stop rebuilding playback lists and sorting/filtering the same dataset.

---

**ID & Title:** `[P2-3] Karaoke draw frames allocate paths and repaint the line repeatedly`

- **Location:** [app/src/main/java/com/musicglass/personal/LyricsKaraoke.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/LyricsKaraoke.kt:257>) — lines **257–312**, `KaraokeText()` drawing; **341–360**, `drawHeldWord()`.
- **The Mechanism (Why it hurts):** Frames allocate filtered held-word lists, cut/up/down paths, and a moving-letter list. `paint()` traverses highlights and redraws the measured line; it can run for the base, raised region, and each moving letter. Held words add offscreen layers, gradients, and glow rendering. Draw-phase isolation prevents broad recomposition, but does not remove these CPU/GPU costs.
- **The Fix:** Retain scratch paths and collections with the measured line and reset them per draw. Cache static clipping geometry. Render invariant text separately and restrict animated drawing to changing glyphs/words, preserving overlapping vocals, RTL, and held-word appearance.
- **Expected Impact:** Eliminates the identified per-frame path/list allocations. Reduces repeated full-line painting during letter movement. Validate overlapping and held-word lyrics at both refresh rates.

---

**ID & Title:** `[P2-4] Every controller event reconstructs the complete queue projection`

- **Location:** [app/src/main/java/com/musicglass/personal/PlaybackGateway.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/PlaybackGateway.kt:140>) — lines **140–141**, listener; **235–303**, `refresh()`, particularly **295–299**.
- **The Mechanism (Why it hurts):** `onEvents()` calls `refresh()` with `readQueue = true` for all event kinds. Playback-state, parameter, or other nonstructural changes therefore allocate a new `QueueEntry` for every item. Equality may prevent publishing unchanged state, but that happens after reconstruction.
- **The Fix:** Use event flags and a cached queue/timeline revision to decide whether queue contents need rebuilding. Refresh position, selected index, and transport state independently. Include metadata-change paths that genuinely alter displayed queue rows.
- **Expected Impact:** Nonstructural events allocate **zero queue entries**, rather than up to 2,000 each. Also avoids comparing newly reconstructed equal queue lists.

---

**ID & Title:** `[P2-5] The UI ticker continues during background and paused states`

- **Location:** [app/src/main/java/com/musicglass/personal/PlaybackGateway.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/PlaybackGateway.kt:143>) — lines **143–154**, ticker / foreground callbacks; [RiffApp.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/RiffApp.kt:223>) — lines **223–235**, lifecycle observer.
- **The Mechanism (Why it hurts):** `backgrounded()` changes a Boolean but leaves the 500 ms handler callback running. While the controller remains connected, it rebuilds transport/metadata state twice per second, including when paused and position is unchanged. This is redundant main-thread work, rather than a retained-Activity leak.
- **The Fix:** Stop presentation polling when backgrounded. While foregrounded, poll moving progress only during active playback, using player events to refresh paused state and to restart polling.
- **Expected Impact:** Removes approximately **120 unnecessary refreshes per minute** in each inactive period. Foreground playback can retain the current progress cadence.

---

**ID & Title:** `[P2-6] Transport state changes reparse collection JSON on main`

- **Location:** [app/src/main/java/com/musicglass/personal/RiffApp.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/RiffApp.kt:146>) — lines **146–151**, transport effect; [LocalCollections.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/LocalCollections.kt:127>) — lines **127–149**, parsing/encoding; **182–200**, refresh/history recording.
- **The Mechanism (Why it hurts):** Every media-ID or playing-state change refreshes favorites, playlist, and history by decoding their stored JSON on the composition coroutine’s main dispatcher. A transition back to playing also rebuilds and encodes history, even if it merely resumes the same song. Warm preference reads may be in memory; the JSON work still runs on main.
- **The Fix:** Maintain a process-owned collection state that updates when collection data changes. Load/encode on I/O, and record a play from logical playback-entry events rather than every `playing` transition.
- **Expected Impact:** Removes three JSON-list decodes from ordinary pause/resume transitions and avoids repeated same-song history serialization.

---

**ID & Title:** `[P2-7] Shelf keys depend on position, and heterogeneous lists share the default content type`

- **Location:** [app/src/main/java/com/musicglass/personal/HomeFeed.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/HomeFeed.kt:124>) — lines **124–183**, `HomeFeedScreen()`; **302–304**, `HomeCardShelf()`; [ArtistShelfScreen.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/ArtistShelfScreen.kt:81>) — lines **81–99**, grid.
- **The Mechanism (Why it hurts):** Home shelves use `"shelf:$index"` and shelf/grid cards include their index in the key. Inserting or reordering content changes the identity of otherwise unchanged entries. Headers, loading states, shelves, and cards also omit `contentType`, leaving heterogeneous structures in the same reuse category.
- **The Fix:** Assign stable section and occurrence identities when provider data is ingested. Preserve distinct occurrences where duplicates are legitimate. Set content types for structurally different headers, shelves, cards, and state rows.
- **Expected Impact:** Preserves item state and composition identity across insertion/reordering and improves compatible-slot reuse during scrolling. A frame-rate gain needs measurement.

---

**ID & Title:** `[P2-8] “First audio” timing ends at a committed UI frame`

- **Location:** [app/src/main/java/com/musicglass/personal/RiffApp.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/RiffApp.kt:153>) — line **153**; [PerfTrace.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/PerfTrace.kt:32>) — lines **32–38**, `shown()`; [StartupDiagnostics.kt](<C:/Volume D/Riff/app/src/main/java/com/musicglass/personal/StartupDiagnostics.kt:199>) — lines **199–205**, `StartupAudioListener`; [benchmark/src/main/java/com/musicglass/personal/benchmark/ActionBenchmark.kt](<C:/Volume D/Riff/benchmark/src/main/java/com/musicglass/personal/benchmark/ActionBenchmark.kt:45>) — lines **45–74**.
- **The Mechanism (Why it hurts):** The benchmark section closes when Compose observes `playing` and the corresponding UI frame commits. It does not close on the audio-advancement callback. This can hide audio-start delay or include unrelated UI-frame delay, making optimization decisions less reliable.
- **The Fix:** Keep the current metric as “playing UI visible.” Add a separately correlated tap-to-audio-advancement metric using the existing audio listener, selected entry, and playback generation. Use loopback capture for audible output validation where needed.
- **Expected Impact:** Separates UI response from audio startup and exposes the interval between them. This improves diagnosis; it does not itself accelerate playback.

## 3. Quick Wins (< 30 mins each)

These estimates cover a surgical patch and focused checking, not the full PR/device lanes.

| Change | Finding | Immediate benefit |
|---|---|---|
| Hoist the regexes used by `queueRecordingKey()` and reuse each candidate’s normalized key during a lookup | P0-2 | Removes repeated regex compilation and candidate normalization. The complete batch fix remains necessary. |
| Return indexed rows directly when search terms are empty; create `Collator` only for relevant sorts | P2-2 | Removes pointless normalization from the default collection view. |
| Retain Downloads projections and the collection playback-track mapping by their actual inputs | P2-2 | Avoids repeated list construction on unrelated recompositions. |
| Gate gateway queue reconstruction by relevant player events | P2-4 | Avoids full queue allocation on transport-only changes. |
| Stop the gateway ticker on background; refresh immediately on foreground | P2-5 | Removes inactive presentation polling. |
| Add explicit content types to heterogeneous Home/grid items | P2-7 | Enables compatible lazy-slot reuse. Stable occurrence IDs deserve a separate careful patch. |

The highest-impact structural fixes—queue preparation, download invalidation, glass capture ownership, and Sing buffering—should receive dedicated changes rather than being compressed into a quick patch.

## 4. Phased Optimization Roadmap

| Phase | Work | Verification and exit condition |
|---|---|---|
| **1. Establish trustworthy measurements** | Separate audio advancement from UI response. Add focused spans around queue construction/installation, glass effect creation, download listing, and Sing opening. | Reproduce the existing 60 Hz journeys on a physical phone. Retain edition, source identity, thermal state, refresh rate, traces, and sample counts. |
| **2. Remove critical main-thread stalls** | Implement prepared queues, linear batch insertion, and asynchronous offline-store initialization. | Exercise 1/200/2,000-track replacement, large batch insertion, rapid replacement, pause during preparation, restored queues, and account switching. Report the main span independently of overall action latency. |
| **3. Narrow database and state invalidation** | Split download structure/progress/listening signals. Separate queue body persistence from position checkpoints. Replace transport-triggered collection reloads. | Progress updates touch the affected row; listening causes no download rescan; paused queues produce no unchanged checkpoints. Verify process death, migration, owner epochs, and final-save behavior. |
| **4. Optimize rendering without changing appearance** | Cache glass effects/geometry, establish one capture owner, defer morph geometry, then reduce karaoke allocations. Apply lazy identity/type corrections. | Compare CPU composition/layout slices, native allocations, GPU time, and missed deadlines. Check reversals, queue transitions, changing songs, RTL lyrics, large text, reduced motion, and thermal fallback. |
| **5. Harden audio and artwork latency** | Prebuffer Sing PCM, preserve SABR acquisition across reopenings, start loaded collection selections promptly, and introduce artwork request roles. | Test cold/warm cache, partial cache, forward/backward seeks, network loss, rapid skips, Sing toggles, and crossfades. Track audio underruns and audio-advancement latency separately from UI response. |
| **6. Close regression gates** | Regenerate the baseline profile after shell/player/queue changes and run both editions’ required checks. | Run `python scripts/quality/verify.py --lane pr`, then the authorized physical-device benchmark lanes at 60 Hz and the panel’s high refresh rate. |

The current frame benchmark covers Home, collection scrolling, and player/queue transitions with 200 fixture tracks. It does not directly exercise the full lyrics animation, active download-progress fan-out, or Sing activation. Add those journeys before claiming those paths meet the smoothness target. [FrameBenchmark.kt, lines 24–40](<C:/Volume D/Riff/benchmark/src/main/java/com/musicglass/personal/benchmark/FrameBenchmark.kt:24>).

For the first implementation pass, prioritize **P0-1/P0-2, P1-3, and P1-1/P1-2**. They address the measured long main-thread span and the clearest recurring sources of unnecessary frame work.
