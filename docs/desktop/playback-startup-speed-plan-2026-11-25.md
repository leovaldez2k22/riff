# Desktop playback startup speed plan

Date: 25 November 2026. Status: approved to start (owner, 25 November: "fix everything you think needs fixing and then start working on the plan"). Phases 0–3 are done (25 November, section 7); Phases 4 and 5 wait on the two decisions in section 6.

**Queue placement.** The owner asked for this plan to start on 25 November, ahead of the remaining PLAN.md Phase 13 rows and Tasks 14.5–14.12. Those are untouched by it and resume afterwards.

**Review fixes (25 November, before any code).** Checked against the code at `desktop/foundation` d94a3632:
- The figures in section 1 and the gains table are estimates carried over from the Android plan, not desktop measurements. A timing probe (Phase 0) now comes first, so each later phase is measured against a desktop baseline.
- Phase 2 step 2 assumed the cache's running size could be told about removals. It cannot: `DesktopCacheStore` deletes from the host process, while `PersistentAudioBlocks` runs in the audio worker. The step is rewritten below.
- Phase 2 step 3 is dropped: only block 0 is copied from disk on the startup path, so reusing one write channel saves one file open per song.
- Phase 3 builds `DesktopCachedStreamIndex`. The non-goals section described it as if it already existed.
- Phase 3 no longer needs hooks into `DesktopCacheStore`: an index entry whose block 0 is missing is dropped at open, so the index heals itself, and it stays bounded at 512 entries.
- Phase 5 overlapped work the mixer already does: `DesktopDualDeckMixer.replaceNext()` opens the next queue entry's source on deck B ahead of time. Phase 5 is narrowed to the cases deck B does not cover, and its gain is lowered.

Companion to the Android plan (`docs/playback-startup-speed-plan-2026-11-25.md` on the main worktree). Scope: Windows desktop app (`:desktop`, branch `desktop/foundation`). Zero new Gradle dependencies, zero new native libraries, zero installer size increase. Every change preserves audio quality, Float32 DSP (Equalizer, Boost, Normalize, Silence Skip, Night Mode, Vocal Clarity, 3D Sound, Sing, Automix `DesktopDualDeckMixer`), verified block integrity (`PersistentAudioBlocks`), cache reduction rules (`DesktopCacheReduction`), credential isolation (`WorkerMusicSessions`), and redaction rules.

## 1. Current bottlenecks found in the desktop pipeline

Inspecting `:desktop` shows a different bottleneck profile from Android (desktop already keeps its shared WASAPI output warm in `DesktopDualDeckMixer`, uses binary stdio IPC instead of 6 MB JSON queue files, and runs `YouTubeCipherService` lazily in-process without a `:solver` process or WebView token runtime):

1. **Cold `java.net.http.HttpClient` created per song (`CachedByteSource.kt:46`, `DesktopProvider.kt:258`):** `DesktopProvider.openAudio()` does not pass a shared `HttpClient` into `HttpRangeByteSource`, so every track builds a fresh `HttpClient` with an empty connection pool and its own selector/thread pool — forcing a full DNS + TCP + TLS handshake on every song with zero HTTP/2 connection reuse.
2. **Unconditional full-cache NTFS walk on every track open (`PersistentAudioBlocks.kt:37, 85–111`):** Audit O1 fixed `write()` to use `knownUsed()`, but `init` still calls `evict()` → `used()` unconditionally under the global `cache.lock` on every single track open, walking every directory and `.block` file in `verified-blocks/` and reading every `tag` file before block 0 is even read or fetched. (Each song opens a new `PersistentAudioBlocks`; the running count is per process and is walked again every 30 seconds.)
3. **No disk-cache-first before network lookup (`DesktopProvider.kt:246–267`):** `openAudio()` always calls `resolveAtQuality(videoId)` over the network first just to compute `representationKey` before checking `PersistentAudioBlocks` on disk — paying ~310–355 ms of YouTube `/player` latency (and failing offline) even when the entire song is already cached on SSD.
4. **Synchronous 256 KB startup stall in `HttpRangeByteSource.init` (`CachedByteSource.kt:86, 110–113`):** `init` blocks until the entire first 256 KB block (~13 s of Opus audio) is downloaded into memory and written to disk before returning to `FfmpegPcmDecoder`, even though FFmpeg + `BufferedAudioDeck` only need the initial container header (~16–32 KB) and first 1,024 decoded frames (~21 ms) to begin output.
5. **Double JSON parse/serialize per `/player` response (`OriginalAudioPolicy.kt:7–72`):** exact copy of Android's double-pass `withoutCompressedAudio` → `sourceLanguageAudio`, parsing and re-serializing every 150–400 KB `/player` JSON twice.
6. **No look-ahead stream handle cache for the cases deck B misses:** `DesktopStreamResolver` exists (`DesktopStreamResolver.kt`) with bounded RAM caching and striped single-flight dedup, but nothing uses it. `DesktopDualDeckMixer.replaceNext()` (line 568) already opens the next queue entry on deck B, so an ordinary Next is prepared ahead. What is left: a skip made before deck B is ready, a jump to a song further down the queue, and a restored paused song when the app opens.

### Expected gains (Windows desktop)

| Scenario | Expected gain | Main drivers |
|---|---|---|
| Cached song replayed (in `verified-blocks`) | **~350–650 ms saved** (starts in ~50–150 ms, works offline) | Phase 2 (no NTFS walk) + Phase 3 (disk-cache-first, zero network) |
| New uncached song (mid-session / repeat regional CDN host) | **~300–600 ms saved** | Phase 1 (shared HTTP/2 `HttpClient` + single-pass JSON) + Phase 2 + Phase 4 (incremental block 0) |
| New uncached song (cold / slower link) | **~100–350 ms saved** | Phase 2 + Phase 4 (don't wait for all 256 KB before FFmpeg starts) + Phase 1 |
| Skip before deck B is ready, a jump to a song further down the queue, or a restored uncached song | **~300–450 ms saved** (lookup only) | Phase 5 (narrowed: the mixer's deck B already prepares the next song, so an ordinary Next gains nothing more) |

These figures come from the Android plan. The Phase 0 probe gives the desktop's own baseline, and section 7 records what each phase actually saved.

## 2. Explicit non-goals (would compromise other factors)

- **No third-party HTTP/3 (QUIC) stack:** desktop runs on JDK 21 (`java.net.http.HttpClient` + Ktor `CIO` 3.6.0), neither of which includes HTTP/3. Adding Netty/Jetty QUIC or a native WinHTTP/libcurl wrapper would add dependencies, licensing, and native surface area. Sharing one HTTP/2 `java.net.http.HttpClient` across songs recovers most of the TCP+TLS cost with zero new dependencies.
- **No relaxation of block integrity verification:** every persisted block in `PersistentAudioBlocks` keeps its exact 256 KB size, `0x52414232` header, representation hash, and SHA-256 verification.
- **No lowering WASAPI buffer safety or bypassing Float32 DSP / `DesktopDualDeckMixer`.**
- **No speculative pre-fetching of Home/Search rows** (avoids bandwidth waste and YouTube 429s).
- **No credential/URL persistence to disk:** signed `googlevideo.com` URLs, headers, and cookies remain strictly in memory (`DesktopCachedStreamIndex`, created in Phase 3, stores only account scope, track ID, quality, representation key, content length, duration, and loudness — identical to Android's `CachedStreamIndex`).

## 3. Rules

- **Shared client carries no account state:** the shared media `HttpClient` has no cookie handler. Each request's headers are set per request from that stream's own lease, and signed `googlevideo.com` addresses carry no cookies, so sharing the client's connection pool between the public provider and an account's provider shares no credentials.
- **Independently staged commits:** each phase lands with focused `:desktop:test` coverage and clean rollback.
- **Preserve worker isolation:** keep `WorkerMusicSessions` account boundaries and `DesktopCacheProtection` invariants intact; never share authenticated sessions across scopes.
- **No PII or URLs in logs:** diagnostic timings log only stage names, durations in ms, and fixed reason/source labels (`cache_whole`, `cache_start`, `network`).
- **Final gate:** `:desktop:test`, relevant acceptance checks (`PhaseOneStorageAndRangeTest`, `DesktopCacheReductionTest`, `AccountAudioTest`, `AccountAudioRecoveryTest`, `AudioEngineContractTest`, `OriginalAudioPolicyTest`, `OriginalAudioEngineTest`, `StreamResolutionBoundaryTest`), and paired timing comparison before marking done.

---

## 4. Phased plan

### Phase 0: Startup timing probe (moved here from Phase 6)

1. Each `DesktopProvider.openAudio()` records one timing entry: `source` (`network`, `cache_whole`, `cache_start`), `resolve_ms` (the stream lookup; 0 when none ran), and `open_ms` (the byte source ready with block 0). The worker also records `decoder_ms`, the time FFmpeg takes to open the source. Only these labels and numbers are kept: no address, host, track ID or title.
2. The worker keeps the last 16 entries in memory and adds them to its `QueryDiagnostics` answer as `startupTimings`.
3. `DesktopStartupTimingProbe` (a `JavaExec` task, read-only, signed out, isolated data folder) opens one public song several times through the real `openAudio()` and prints the entries, for paired before/after runs.

### Phase 1: Shared `java.net.http.HttpClient` & single-pass `OriginalAudioPolicy`

**Problem.**
1. `HttpRangeByteSource` (`CachedByteSource.kt:46`) defaults to constructing a new `HttpClient` per instance, and `DesktopProvider.openAudio()` (`DesktopProvider.kt:258`) omits the `client` parameter. Every track gets an empty HTTP/2 connection pool and leaks selector resources until GC.
2. `DesktopProvider.captureResolvedStream()` (`DesktopProvider.kt:290`) also builds a one-off `HttpClient`.
3. `OriginalAudioPolicy.kt:7–72` parses and re-serializes every `/player` JSON twice.

**Changes.**
1. **Shared worker media `HttpClient`:** create one shared `java.net.http.HttpClient` (HTTP/2 preferred, `connectTimeout(Duration.ofSeconds(10))`, `followRedirects(HttpClient.Redirect.NORMAL)`) owned at the worker/provider lifecycle (`DesktopMediaHttp` or injected into `DesktopProvider` and closed/owned cleanly on process shutdown) and pass it into every `HttpRangeByteSource` (and `captureResolvedStream`).
   - Add a `QuietConnections` / stale-connection guard only if testing shows idle Windows sleep stalls (JDK `HttpClient` already retries idempotent `GET` requests once on stale pooled connections, unlike OkHttp's read-timeout trap, so measure first rather than adding speculative eviction).
2. **Single-pass JSON filter in `OriginalAudioPolicy.kt`:** parse `raw` once when any of `isDrc`, `drc`, `audioTrack`, or `acont` is present, apply DRC removal and source-language filtering on the same `JsonObject`, and serialize once only when modified (1-to-1 with Android Phase 1).

**Files.**
- `desktop/src/main/kotlin/com/musicglass/desktop/CachedByteSource.kt`
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopProvider.kt`
- `desktop/src/main/kotlin/com/musicglass/desktop/AudioWorkerMain.kt`
- `desktop/src/main/kotlin/com/musicglass/desktop/OriginalAudioPolicy.kt`

**Tests.**
- Extend `PhaseOneStorageAndRangeTest` / `StorageAndCacheContractTest` to verify two sequential `HttpRangeByteSource` instances opened via `DesktopProvider` share the same `HttpClient` instance (and reuse the pooled HTTP/2 connection against a local test server).
- Run `OriginalAudioPolicyTest` and `OriginalAudioEngineTest` (add combined DRC + dubbed track case verifying identical output in one pass).

---

### Phase 2: Remove unconditional full-cache NTFS walk in `PersistentAudioBlocks.init`

**Problem.**
`PersistentAudioBlocks.init` (`PersistentAudioBlocks.kt:37`) unconditionally calls `evict()` → `used()` on every song open, walking every cached song directory and `.block` file and reading every `tag` file under `cache.lock` before block 0 can be read or fetched.

**Changes.**
1. In `PersistentAudioBlocks.init` (`PersistentAudioBlocks.kt:37`), replace the unconditional `evict()` with the same threshold check Audit O1 already uses in `write()` (`PersistentAudioBlocks.kt:63–64`):
   - Compute `val used = knownUsed()` under `GUARD` + `global`.
   - Call `evict()` only when `used > budget(used) - 4 * 1024 * 1024`.
2. The running count cannot be told about removals: `DesktopCacheStore` deletes from the host process, and the count lives in the worker. This is safe: a removal makes the count too high, so eviction starts a little early, never late. The count is walked again every 30 seconds (`RECOUNT_NANOS`), and under the free-space rule `budget()` reads the drive's free space each time, so other processes' writes are seen at once.
3. (Dropped in review: only block 0 is copied from disk on the startup path.)

**Files.**
- `desktop/src/main/kotlin/com/musicglass/desktop/PersistentAudioBlocks.kt`
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopCacheReduction.kt`
- `desktop/src/main/kotlin/com/musicglass/desktop/CachedByteSource.kt`

**Tests.**
- Extend `DesktopCacheReductionTest` and `StorageAndCacheContractTest`:
  - Opening a representation when well below budget/free-space floor does not walk/evict unrelated directories.
  - Opening or writing when within 4 MB of budget/free-space floor still evicts in play-count-ranked order and respects active `.lease` locks.
  - Cache removal through `DesktopCacheStore` invalidates `PersistentAudioBlocks`'s cached count.

---

### Phase 3: Disk-cache-first before network lookup (`DesktopCachedStreamIndex`)

**Problem.**
`DesktopProvider.openAudio()` (`DesktopProvider.kt:246–267`) always executes `resolveAtQuality(videoId)` over the network before checking `PersistentAudioBlocks`, because `representationKey` is computed from the resolved `ExtractedStream`. Cached songs therefore pay full lookup latency and fail when offline.

**Changes.**
1. **Add `DesktopCachedStreamIndex` (port of Android's `CachedStreamIndex.kt`):**
   - Lightweight atomic TSV index file `File(DesktopPaths.root, "audio-cache/stream-index-v1.tsv")` (bounded at 512 entries, LRU, synchronized, no signed URLs/headers/cookies).
   - Maps `(scope, videoId, qualityName)` → `DesktopCachedStreamEntry(representationKey, contentLength, durationMs, loudnessDb)`.
   - On `openAudio()` success for a direct stream with a valid `representationKey`, record/update the entry.
   - No hooks into `DesktopCacheStore`: at open, an entry whose `0.block` is missing is dropped, so the index heals itself.
2. **Cache-first path in `DesktopProvider.openAudio()`:**
   - Before calling `resolveAtQuality()`, check `DesktopCachedStreamIndex.get(scopeTag, videoId, selectedQuality.name)`.
   - Open `PersistentAudioBlocks` read-only/probe for that `representationKey` and verify blocks on disk:
     - **`Whole` (all blocks `0..last` present and verified):** construct a `CachedByteSource` backed directly by `PersistentAudioBlocks` (no network call, no `resolveAtQuality()`, works offline, sets `durationMs` and `loudnessDb` from the index).
     - Both cases use `HttpRangeByteSource` in a deferred-address mode, so the whole-song case needs no new byte source; `cache_whole` and `cache_start` are timing labels.
     - **`Start` (block `0` verified on disk; the background fill asks for the address at once, in parallel with playback):** open `HttpRangeByteSource` in deferred-URL mode (initially no network URL needed; starts decoding block 0 immediately from disk!). When playback or background fill first needs an uncached block, invoke `refreshLease()` lazily to call `resolveAtQuality(videoId, selectedQuality, download)` and verify `fresh.representation == representationKey` (falling back cleanly to a fresh reopen if YouTube rotated `lmt`/encoding, matching `CachedByteSource.kt:125`).
     - **Miss / damaged / evicted:** remove stale index entry and proceed with normal `resolveAtQuality()` as today.

**Files.**
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopCachedStreamIndex.kt` (new)
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopProvider.kt`
- `desktop/src/main/kotlin/com/musicglass/desktop/CachedByteSource.kt`
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopCacheReduction.kt`

**Tests.**
- New `DesktopCachedStreamIndexTest`:
  - Round-trip persistence, 512-entry LRU bound, scope/quality isolation (another account or quality never hits).
  - `Whole` cached song opens via `DesktopProvider.openAudio()` with **0** network calls (verified with a failing/counting `extractOverride`).
  - `Start` cached song opens immediately from disk without calling `extractOverride`, and invokes `refreshLease` only when reading past cached blocks; rejects mismatched representation cleanly.
  - Evicted/corrupted block removes the index entry and falls back to normal lookup.

---

### Phase 4: Incremental block-0 startup in `HttpRangeByteSource`

**Problem.**
`HttpRangeByteSource.init` (`CachedByteSource.kt:86`) calls `fetch(0)` synchronously and buffers all 256 KB via `BoundedMediaBody` (`CachedByteSource.kt:110–113`) before returning to `FfmpegPcmDecoder`. On slower connections, waiting for all 256 KB (~13 s of Opus) delays audio start even though FFmpeg only needs the first ~16–64 KB to parse headers and emit frame 1.

**Changes.**
1. **Streaming first block (`block == 0`) with unchanged 256 KB persistence:**
   - Keep `RANGE_BLOCK_BYTES = 262_144L` and the 256 KB `PersistentAudioBlocks` format 100% unchanged.
   - For an uncached `block == 0` on startup, use a streaming `HttpResponse.BodySubscribers.ofInputStream()` (still bounded to 256 KB on 206 or 8 MiB on 200, with the same `Content-Encoding`, `ETag`, `Content-Range`, and `requestBudget` checks):
     - Write each arriving chunk (e.g. 8–16 KB) directly into the scratch `FileChannel` at `0..written0` and update `@Volatile private var block0ReadyBytes`.
     - As soon as response headers are validated and the first `INITIAL_READY_BYTES` (e.g. 32–64 KB, or EOF for tiny files) have landed in the scratch file, unblock `init` so `FfmpegPcmDecoder` opens immediately while a background continuation finishes reading the rest of block 0 and commits the full verified 256 KB `0.block` to `PersistentAudioBlocks` (marking `0L in complete`).
     - In `readAt(position, ...)`, if `block == 0 && 0L !in complete`: serve immediately whenever `position + amount <= block0ReadyBytes`, or wait on the in-flight block-0 stream for the remaining bytes (cancelling cleanly on `close()` or interrupt).
   - Blocks `1..N` keep the existing simple range fetch path.

**Files.**
- `desktop/src/main/kotlin/com/musicglass/desktop/CachedByteSource.kt`

**Tests.**
- Extend `PhaseOneStorageAndRangeTest`:
  - Throttled local HTTP server trickling 256 KB in 16 KB chunks: verify `HttpRangeByteSource` returns from `init` and serves `readAt(0, ...)` as soon as the initial chunk arrives, without waiting for the tail of block 0.
  - Verify `0.block` is still persisted intact and passes SHA-256 verification once block 0 finishes.
  - Verify early EOF mid-block-0 throws `EOFException` (not sparse zeroes) and never persists a partial block.
  - Verify `close()` mid-block-0 cancels the stream cleanly without leaking descriptors or temp files.

---

### Phase 5: Wire `DesktopStreamResolver` look-ahead & DNS/TLS pre-warm

**Problem.**
`DesktopStreamResolver` (`DesktopStreamResolver.kt`) already implements bounded RAM URL caching, expiry margin checks, session-generation invalidation, and striped single-flight dedup, yet `DesktopProvider.openAudio()` bypasses it and does not pre-resolve or pre-warm DNS/TLS for the next track or a restored paused track.

**Changes.**
1. **Wire RAM cache + single-flight into `DesktopProvider`:**
   - Cache resolved `ExtractedStream` entries in memory (keyed by `(scope, videoId, quality)`, respecting the 60 s expiry margin and invalidated on account switch, cookie refusal, or HTTP 403/410 rejection — never written to disk).
   - Coalesce concurrent lookups for the same `(scope, videoId, quality)` so a look-ahead resolve and a user skip share one network request.
2. **Look-ahead resolve + zero-audio-byte connection warm-up:**
   - When the current track starts playing (and Data Saver is off), asynchronously pre-resolve the next queue track's stream handle (skipping tracks already downloaded or `Whole`-cached in `DesktopCachedStreamIndex`), then pre-resolve DNS (`InetAddress.getAllByName(host)`) for its `googlevideo.com` host (and warm the shared `HttpClient` if a lightweight safe probe is validated).
   - Apply the same pre-resolve + DNS warm-up for a restored paused track when the desktop app opens, if it is not already cached on disk (if it *is* cached on disk, Phase 3 already makes Play instant).

**Files.**
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopProvider.kt`
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopStreamResolver.kt`
- `desktop/src/main/kotlin/com/musicglass/desktop/AudioWorkerMain.kt` (or worker/host pre-warm trigger)

**Tests.**
- Extend `StreamResolutionBoundaryTest`, `AccountAudioTest`, and `AccountAudioRecoveryTest`:
  - Concurrent look-ahead + play of the same track issues exactly 1 backend resolve.
  - Account switch / `MusicSessionUpdate` / 403 refusal invalidates cached handles immediately and never serves a previous account's stream.
  - Data Saver suppresses speculative look-ahead.

---

### Phase 6: Timing verification & desktop test suite

1. **Non-PII startup timing probe:** emit one sanitized diagnostic timing summary per track open in the worker (`source=cache_whole|cache_start|network`, `resolve_ms`, `open_ms`, `first_frame_ms`), keeping URLs, hosts, tokens, and titles out of logs.
2. **Paired before/after runs on Windows:**
   - 5 runs each of:
     1. Cold uncached track
     2. Mid-session uncached track (verifying shared HTTP/2 reuse)
     3. Replayed cached track (verifying `source=cache_whole`, `resolve_ms=0`)
     4. Partially cached track (verifying `source=cache_start` + lazy lease renewal)
     5. Skip to next track (verifying look-ahead hit)
     6. Offline playback of a cached track
     7. 60 s continuous playback + seeks + crossfade/Automix transition (0 stalls, 0 broken blends)
3. **Automated verification:** run `:desktop:test` and the desktop acceptance suite (`PhaseOneStorageAndRangeTest`, `DesktopCacheReductionTest`, `OriginalAudioPolicyTest`, `OriginalAudioEngineTest`, `AccountAudioTest`, `AccountAudioRecoveryTest`, `StreamResolutionBoundaryTest`, `AudioEngineContractTest`, `StorageAndCacheContractTest`).
4. **Update docs:** record results in this plan's Implementation log and add a link in `PLAN.md` if tracked there.

---

## 5. Risks and mitigations

| Risk | Mitigation |
|---|---|
| Stale cached `representationKey` after YouTube changes `lmt` or format on a `Start`-cached song | Lazy `refreshLease()` checks `fresh.representation == representationKey`; on mismatch it throws the existing reopen error and recovery cleanly opens the new representation at content time. |
| Streaming block 0 exposes partial bytes or persists truncated data on disconnect | `readAt()` strictly bounds reads to `block0ReadyBytes` (never sparse zeroes); `PersistentAudioBlocks.write(0, ...)` runs only after all expected bytes of block 0 arrive and match `Content-Range` length. |
| Shared `HttpClient` holds an idle socket across Windows sleep | Measure after sleep; JDK `HttpClient` retries idempotent `GET` on stale closed connections automatically, and `HttpRangeByteSource` already carries a bounded `requestBudget`. Add idle-eviction only if observed. |
| Skipping `evict()` in `PersistentAudioBlocks.init` lets cache exceed budget briefly | `knownUsed()` triggers `evict()` whenever within 4 MB of budget/free-space floor, and `write()` enforces the same check before writing any new block. |
| Look-ahead resolve wastes requests on rapid skips | Single-flight dedup + cancel previous look-ahead when the current track changes; skipped automatically for downloads, cached songs, and when Data Saver is on. |

## 6. Decisions for the owner

Answered by the owner on 25 November 2026 ("Phase 4 option A, and look-ahead even on metered"): Phase 4 uses incremental block-0 streaming (Option A); Phase 5 look-ahead and DNS pre-warm run whenever Data Saver is off, metered connections included. The questions as asked:

1. **Phase 4 (`HttpRangeByteSource` block-0 streaming):** confirm implementing incremental block-0 streaming (Option A, ~32–64 KB initial ready threshold, 256 KB on-disk block format unchanged) vs. keeping the simpler 256 KB blocking `init` and taking Phases 1–3 + 5 first.
2. **Phase 5 (look-ahead scope):** confirm enabling next-song URL look-ahead + DNS pre-warm whenever Data Saver is off (including metered Windows hotspots, matching Android Phase 1b), or unmetered Wi-Fi/Ethernet only.

## 7. Implementation log

| Phase | State | Commit | Checks | Windows measurement |
|---|---|---|---|---|
| 0 | Done | 3aa0f961 | `PlaybackStartupSpeedTest` 2/2, `StreamingPolicyTest` 4/4, `OriginalAudioPolicyTest` 6/6 | Baseline, `probeDesktopStartup`, 5 runs, medians of runs 2–5 (run 1 warms the JVM): cold lookup 1,640 ms + open 260 ms; mid-session lookup 465 ms + open 420 ms; replay (song on disk) lookup 457 ms + open 112 ms |
| 1 | Done | a7733d96 | `PlaybackStartupSpeedTest` 3/3 (one connection for two songs), `OriginalAudioPolicyTest` 7/7 (one pass equals the two passes), `OriginalAudioEngineTest` 3/3, `PhaseOneStorageAndRangeTest` 6/6, `StorageAndCacheContractTest` 4/4 | Same probe: cold open 130 ms (was 260; the worker process keeps the connection, so a new provider reuses it too), mid-session open 96 ms (was 420), replay open 87 ms (was 112). Lookups unchanged within noise (cold 1,450, mid 428, replay 377 ms): the lookup goes through Ktor, not the media client |
| 2 | Done | d3935282 | `PlaybackStartupSpeedTest` 4/4 (an open below the limit leaves another process's folder; near the limit it still evicts), `DesktopCacheReductionTest` 5/5, `WholeSongLoadingTest` 6/6, `EncodedTransportRecoveryTest` 8/8, `AnalysisSnapshotContractTest` 4/4, `Audit22NovTest` 3/3, `AccountAudioTest` 8/8, `AccountAudioRecoveryTest` 5/5 | Not separable on the probe: its cache holds one song, so the walk it removes is short. The saving grows with the cache's size (one walk per 30 seconds instead of one per song) |
| 3 | Done | feee3136 | `PlaybackStartupSpeedTest` 8/8 (index bound and scope isolation; whole song with 0 lookups and 0 media requests; first block only: opens before the lookup, looks up once for the missing block, a changed representation fails the read and the next open looks it up; removed blocks fall back), plus the Phase 2 suites, `StreamResolutionBoundaryTest` 8/8, `StreamLookupDeadlineTest` 2/2, `StreamingPolicyTest` 4/4 | Replay of a song on disk: `source=cache_whole`, lookup 0 ms, open 45 ms, decoder 40 ms: about 85 ms in all, against about 640 ms at the baseline (lookup 457 + open 112 + decoder). Cold and mid-session opens as after Phase 1, within network noise |
| 4 | Done (owner, 25 November: Option A) | 62f2afaf | `PhaseOneStorageAndRangeTest` 9/9 (opens on the first 32 KB of a block trickled in 16 KB pieces 100 ms apart, the read near its end waits and returns exact bytes, the whole block is persisted and a new source reads it with no request; a block 0 that ends early fails the read that needs the missing byte with `EOFException` after one fresh request and is never persisted; closing mid-stream ends the receiver and leaves no scratch or block file), `EncodedTransportRecoveryTest` 8/8, `AnalysisSnapshotContractTest` 4/4, `WholeSongLoadingTest` 6/6, `DesktopCacheReductionTest` 5/5, `PlaybackStartupSpeedTest`; 102 audio, cache and provider suites. Ready threshold 32 KB (`FIRST_BLOCK_READY_BYTES`). Reads return what has arrived (a short read), so tests that read a whole block now loop. A source closed before block 0 finishes persists nothing (a song skipped at once); a played song finishes it long before. `nativeBackgroundTest`: `DownloadIntegrationTest` 7/7; `NativeAudioIntegrationTest` 24/26, the 2 failures are WASAPI producer-stall timings on the real endpoint (12,000 underrun frames each) that play a local FLAC and never use the range source | Cold open (new provider, nothing on disk): 104 ms median (runs 2–5: 47, 66, 148, 141), was 130 after Phase 1 and 260 at baseline. On this fast connection block 0 lands quickly anyway; the gain is larger on slow links, where the source no longer waits for all 256 KB |
| 5 | Done (owner, 25 November: look-ahead even on metered) | 31978929 | `PlaybackStartupSpeedTest` 13/13: a look-ahead and an open of the same song share one lookup while it runs; an open after a look-ahead needs none; Data Saver stops it, a metered connection does not, a song that opens from disk is skipped; a rejected address (403) is looked up again, not reused; the runtime hands the next entry's source to the look-ahead once per next entry. Phase 3 tests updated: a renewal's lookup now serves the next open, and the removed-blocks case uses a new provider. Built in `DesktopProvider` itself (a per-account, in-memory, single-flight lookup map, 60 s expiry margin from `ExtractedStream.expiresAt`), not the unused `DesktopStreamResolver`, whose handle type the provider does not use. Account switch: each account's provider is closed when the session changes, taking its addresses with it; `MusicSessionRefused` forgets all. DNS is resolved for the next song's media host; no connection probe (none validated as safe). A restored paused song needs no look-ahead: loading the queue already opens its decoder | Mid-session (same provider, the song not on disk; what a look-ahead hit gives): lookup 0 ms (was 465 at baseline), open 244 ms median but noisy (29, 394, 400, 94; asking the same media address again right after a whole download was slower twice); decoder 1 ms. Cold lookup unchanged at 1,685 ms median: the first song of a session still waits for its lookup. Replay unchanged (open ~50 ms + decoder ~50 ms) |
| 6 | Measured, night of 25–26 November (the lane and unit suites pass); see the note below | (this commit) | `probeDesktopStartup` gains `-PstartupProbeCases=phase6`: part-cached, look-ahead, offline and a paced 60 s play. One public song, signed out, isolated folder, labels and numbers only | Windows, 5 runs each, **with an Android emulator running on the same laptop and night-time network** (so slower and noisier than the afternoon runs). Cold: lookup 3.0–10.4 s (afternoon 1.7 s), open 85–1,621 ms. Mid-session (lookup reused): lookup 0, open 306–722 ms. Replay: open 21–73 ms. Part-cached: `cache_start`, lookup 0, open 49–121 ms (4 of 5; run 5 opened from the network, not explained yet); the first read past the cached part took 2.4–2.8 s, which is the deferred lookup plus the fetch. Look-ahead hit: lookup 0, open 102–206 ms. Offline replay with a dead network: `cache_whole`, open 35–74 ms. Paced 60 s play with three seeks: 3 of 5 runs had no late read; one had 25 reads up to 336 ms past a 500 ms buffer, one had 3 up to 46 ms; worst seek 567 ms. No crossfade in the probe (the mixer tests cover it) | Repeat on a quiet machine (no emulator). Open: the far read after a part-cached open waits for the deferred lookup (~2 s); the stalls in one paced run; the one part-cached run that opened from the network |
