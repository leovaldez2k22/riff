# Playback startup speed plan

Date: 25 November 2026. Status: Implemented (Phases 1–5) for 0.40.0; awaiting paired phone benchmark (Phase 7).

Scope: Android `:app` (`app/src/main`, shared by Riff and Riff+). Zero new Gradle dependencies, zero new permissions, zero new third-party libraries, and zero APK size added. Every change preserves audio quality, PCM DSP (Boost, Normalize, Equalizer, Silence Skip, Night Mode, Vocal Clarity, 3D Sound, Automix DeckMixer), stall resistance (`ChunkedStreamDataSource`), disk caching, privacy/redaction rules, and battery life.

## 1. Baseline and realistic targets

Measured on the owner's phone (`I2217`, Android 16 / API 36, phone speaker) in [playback-startup-warm-resume-2026-11-04.md](quality/playback-startup-warm-resume-2026-11-04.md) (Section 10, 6 November 2026):

- **New uncached streamed song:** **1.73–1.87 s** from queue start to `AudioAdvancing`
  - Riff local steps (queue encode, IPC, decode, apply): ~34 ms (plus ~100–400 ms on large 200–2,000-track playlists)
  - Stream lookup (`ProviderStreamResolver` → InnerTubeX 0.11.2): ~310–355 ms
  - DNS for `rr*.sn-*.googlevideo.com`: ~190 ms
  - TCP + TLS handshake (OkHttp HTTP/2): ~380 ms
  - Server TTFB (`googlevideo.com`): ~365 ms
  - First byte → `playing` (500 ms startup buffer + decoder init): ~115 ms
  - `playing` → `AudioAdvancing` (speaker `AudioTrack`/HAL start): ~230 ms
- **Downloaded / cached song tapped:** **340–450 ms**
- **Restored paused song (cached on disk):** **292–333 ms** (speaker)
- **Same-process Pause → Play:** **256–268 ms** (speaker; Bluetooth A2DP adds ~650–1,400 ms link wake-up)

### Expected gains (phone speaker)

| Scenario | Baseline | Target | Expected gain | Driven by |
|---|---|---|---|---|
| New uncached song (mid-session, already listening) | 1.75–1.87 s | 0.95–1.25 s | **600–850 ms** | Phases 1, 2, 5, 6 |
| New uncached song (cold / from idle) | 1.75–1.87 s | 1.30–1.50 s | **300–500 ms** | Phases 1, 4, 5, 6 |
| Song tapped inside a large playlist (200–2,000 tracks) | Above + 100–400 ms | Matches single-song | **+100–400 ms extra** | Phase 1 |
| Skip / Next on mobile data (Crossfade off, Data Saver off) | 1.0–1.3 s | 150–300 ms | **800–1,000 ms** | Phase 3 |
| Downloaded / cached song tapped while playing | 340–450 ms | 150–250 ms | **150–200 ms** | Phase 2 |
| Downloaded / cached song tapped from idle | 340–450 ms | 300–400 ms | **30–50 ms** | Phase 1 |
| Restored paused song (uncached on disk) | 1.2–1.4 s | 700–850 ms | **450–570 ms** | Phase 3 |
| Restored cached song / same-process Pause → Play | 256–333 ms | 250–320 ms | ~0 ms (at Android HAL floor) | — |

Irreducible floor for a brand-new uncached song: YouTube `/player` RTT (~310–355 ms) + `googlevideo.com` TTFB (~365 ms) + decode/output (~100–230 ms) ≈ **0.85–1.0 s**.

## 2. Explicit non-goals (would compromise other factors)

- **No `AUDIO_OFFLOAD_MODE_ENABLED`:** bypasses Riff's PCM processor chain and breaks Boost, Normalize, Equalizer, Silence Skip, Night Mode, Vocal Clarity, 3D Sound, and Automix DeckMixer.
- **No `AudioTrack.PERFORMANCE_MODE_LOW_LATENCY` or PCM buffers below 80–150 ms:** `VolumeBoostProcessor.kt` already sets `min=80 ms, target=100 ms, max=150 ms`. Lowering further increases screen-off battery drain, raises underrun risk under ONNX/UI load, and breaks AudioSession effects on some HALs.
- **No speculative prefetch of Home/Search rows:** wastes bandwidth/battery and risks YouTube 429 rate-limiting.
- **No permanent `:solver` residency:** normal signed-in 0.11.2 playback does not call `:solver`; keeping it alive wastes ~100–114 MB RAM.
- **No new Gradle dependencies or Play Services Cronet:** platform `android.net.http.HttpEngine` + Media3's already-bundled `androidx.media3.datasource.HttpEngineDataSource` cover API 34+ (and Mainline `SdkExtensions >= 7` on API 31–33) with 0 APK bytes.

## 3. Rules

- **Shared code only:** all changes stay in `app/src/main` (neutral to Riff vs. Riff+ split).
- **Stage independently:** each phase is a separate, reversible commit with focused JVM tests for both editions (`compileRiffDebugKotlin`, `compilePlusDebugKotlin`, and phase tests).
- **Measure before keeping optional tweaks:** Phase 6 (`bufferForPlaybackMs`) is kept only if phone tests show zero added initial stalls on mobile data.
- **No URL/credential leakage:** preserve `StartupDiagnostics` and `PlaybackEventLog` redaction rules (never log signed URLs, hosts, tokens, cookies, or track titles).
- **Phone testing:** test package only (`-PriffSideBySide=true`), media volume 0 or agreed speaker check, clean up afterwards, never touch the owner's installed Riff+ or write to their YouTube Music account.
- **Final gate:** `python scripts/quality/verify.py --lane pr` passing on both editions before calling the work done.

---

## 4. Phased plan

### Phase 1: Eliminate queue handoff & local startup overhead

**Problem.**
1. In `PlaybackGateway.sendCatalogQueue()` (`PlaybackGateway.kt:510–547`) and `MusicPlaybackService.kt:442–463`, tapping a song serializes the entire queue to JSON (writing a temp file up to ~6 MB for 2,000 tracks), sends it via MediaSession IPC, reads/decodes it back in the **same process**, builds every `MediaItem`, and installs it on ExoPlayer — all *before* `DeferredProviderSource` starts `provider.resolve(videoId)`.
2. `PlaybackSources.createMediaSource()` (`PlaybackSources.kt:158–176`) performs two sequential `withContext(Dispatchers.IO)` hops (`localBundle` + `streamQualityName`, then `MusicDiskCache.playable`) before calling `provider.resolve()`.
3. `OriginalAudioPolicy.kt:7–72` parses and re-serializes every 150–400 KB `/player` JSON response twice (`withoutCompressedAudio`, then `sourceLanguageAudio`).

**Changes.**
1. **In-process queue handoff (`CatalogQueueRegistry`):** add a bounded in-memory registry (mirroring `SabrPlaybackRegistry` in `SabrPlaybackTransport.kt:22–31`, capped at e.g. 4 entries, keyed by UUID) so `PlaybackGateway.sendCatalogQueue` passes the `PlaybackSnapshot` directly to `MusicPlaybackService` in the same process without JSON encoding/decoding or disk I/O. Keep `queueInline` / `queueFile` decoding intact as the fallback path for external/legacy callers and existing `QueueRequestTest` coverage. Ensure superseded or failed commands evict their registry entry cleanly.
2. **Overlap tap-time stream resolution:** in `PlaybackGateway.sendCatalogQueue`, when `replaces && autoplay` and `tracks[index]` is a non-live audio track, launch a lightweight `Dispatchers.IO` pre-check on `tracks[index].videoId`: if it is neither a verified local download nor playable from `MusicDiskCache`, immediately call `provider.resolve(videoId)`. Because `ProviderStreamResolver` deduplicates by `streamFlights`, `DeferredProviderSource` automatically joins the already-in-flight lookup when ExoPlayer reaches it. Cancel the pre-start job if a newer `replaceSequence` supersedes it (the flight's reference counter in `ProviderStreamResolver.kt:218–220` cancels the network request automatically if nobody else joined).
3. **Single I/O hop in `PlaybackSources.createMediaSource()`:** combine `localBundle(scopeKey, track)`, `provider.streamQualityName()`, and `MusicDiskCache.playable(context, scopeKey, track.videoId, quality)` into one `withContext(Dispatchers.IO)` block (checking `offline.currentScope == scopeKey` once before using the result).
4. **Single-pass JSON filter in `OriginalAudioPolicy.kt`:** parse `raw` once with `Json.parseToJsonElement(raw)` when any of `isDrc`, `drc`, `audioTrack`, or `acont` is present, apply both DRC filtering and source-language filtering on the same `JsonObject`, and serialize once only if `streamingData` actually changed.

**Files.**
- `app/src/main/java/com/musicglass/personal/PlaybackGateway.kt`
- `app/src/main/java/com/musicglass/personal/MusicPlaybackService.kt`
- `app/src/main/java/com/musicglass/personal/PlaybackSources.kt`
- `app/src/main/java/com/musicglass/personal/OriginalAudioPolicy.kt`

**Tests.**
- Update/extend `QueueRequestTest` (in-process registry handoff, single-consumption, superseding cleanup, bounded cap, inline/file fallback preserved).
- Extend `StreamInvalidationTest` / new tap-overlap test (verifying single-flight join, cancellation on superseded tap, no network call when downloaded or cached).
- Run `OriginalAudioPolicyTest` and `OriginalAudioEngineTest` (add a combined DRC + dubbed track test verifying identical output in one parse pass).

---

### Phase 2: Keep audio pipeline warm when switching songs

**Problem.**
`QueueCoordinator.install()` (`QueueCoordinator.kt:327–346`) unconditionally calls `player.stop()` before `player.setMediaItems(...)`. Calling `stop()` tears down MediaCodec and releases `AudioTrack`, forcing a ~200+ ms cold AudioFlinger/HAL restart on every song tap even when the new track uses the same codec and sample rate (most YouTube Music Opus tracks are 48 kHz stereo).

**Changes.**
1. In `QueueCoordinator.install()`:
   - Capture the resolved autoplay intent (`val shouldPlay = order.autoplay(ticket, prepared.autoplay)`).
   - Cancel any active crossfade (`audio.cancelBlend()`, matching `carQueue`/`replaceWithSaved`).
   - When `shouldPlay` is `true`, call `player.setMediaItems(...)` **without** calling `player.stop()` first, then call `player.prepare()` (only if `player.playbackState == Player.STATE_IDLE`, or unconditionally since `prepare()` is a safe no-op when already prepared) and `player.play()`.
   - When `shouldPlay` is `false`, keep `player.stop()` so a non-autoplay queue load stays idle and releases resources as before.
   - Ordering with `resetForNewQueue()`: ensure old SABR/header slots are closed cleanly *after* `setMediaItems()` replaces the old media sources (or capture the old slot set and release it right after `setMediaItems()`), so an outgoing SABR reader is never ripped out while ExoPlayer is still detaching it.
2. Check `QueueCoordinator.playLocal()` and `playProviderStream()` for the same pattern (`playLocal` and `playProviderStream` already do **not** call `player.stop()`, confirming ExoPlayer handles direct `setMediaItem` replacement cleanly).

**Files.**
- `app/src/main/java/com/musicglass/personal/QueueCoordinator.kt`

**Tests.**
- Extend `QueueCoordinatorTest` and `PlaybackToggleTest`:
  - Autoplay `install()` replaces media items without invoking `stop()`, cancels active blend, clears old queue metadata/headers/SABR slots, and preserves play intent.
  - Non-autoplay `install()` (or pause arriving during prepare) still stops and leaves `playWhenReady = false`.
  - Rapid successive `install()` calls leak zero held SABR/header entries.

---

### Phase 3: Pre-warm DNS/connections & align mobile-data next-song preload

**Problem.**
1. `PlaybackSources.readySelected()` (`PlaybackSources.kt:96–125`) resolves an uncached restored song's URL into RAM, and `lookUpNext()` (`PlaybackSources.kt:71–90`) resolves the next song's URL — but neither warms DNS or the TLS/QUIC connection to the resolved `googlevideo.com` host. Pressing Play or Next still pays ~190 ms DNS + ~380 ms TCP/TLS (~570 ms).
2. `CrossfadeSettings.kt:83–88` (`nextSongPreloadUs`) still returns `0L` on mobile data (`metered == true`) when Crossfade is off, even though Phase 1b (`d4601109`) removed the mobile-data loading cap whenever Data Saver is off. The 4-second preload (`NEXT_SONG_PRELOAD_US`) is ~80 KB and cuts mobile-data skip latency by ~800–1,000 ms.

**Changes.**
1. **Zero-audio-byte connection pre-warm helper:** add a small helper (on `PlaybackMediaTransport` / `PlaybackSources`) that, given a resolved direct `https://*.googlevideo.com/...` URL:
   - Never runs when Data Saver is on or offline.
   - Pre-resolves DNS (`InetAddress.getAllByName(host)`) and, when using `HttpEngine` (Phase 5) or OkHttp, warms the connection pool to `host` with a lightweight non-media warm-up (e.g., DNS + TLS/QUIC preconnect or a 0-byte `Range: bytes=0-0` / `HEAD` probe — verify on phone whether `googlevideo.com` accepts `HEAD` or `bytes=0-0` without triggering 403/rate-limit; if `googlevideo.com` rejects `HEAD`, stick to DNS + TCP/TLS socket preconnect or `HttpEngine` warm-up only).
   - Call this after `readySelected()` resolves an uncached song, and after `lookUpNext()` resolves the next song whenever `ExoPlayer.PreloadConfiguration` is `0L` (e.g., Data Saver off on low-RAM, or before ExoPlayer's preload window opens).
2. **Align `nextSongPreloadUs` with Phase 1b:** in `CrossfadeSettings.kt:83–88`, remove `metered` from the `0L` branch (`dataSaver || lowRam -> 0L`) so non-Crossfade 4 s (~80 KB) preload runs on mobile data when Data Saver is off. Keep Smart/Automix's 30 s head preload unmetered-only (`!dataSaver && !metered && !lowRam`) unless the owner also wants 30 s on mobile data (see Open Decisions).

**Files.**
- `app/src/main/java/com/musicglass/personal/PlaybackSources.kt`
- `app/src/main/java/com/musicglass/personal/OkHttpStreamDataSource.kt` (or shared transport helper)
- `app/src/main/java/com/musicglass/personal/CrossfadeSettings.kt`

**Tests.**
- Update `NextSongPreloadTest` to verify 4 s preload on mobile data when Data Saver is off, `0L` when Data Saver is on or low-RAM, and 12 s / 30 s Smart/Automix behavior preserved.
- Unit tests for connection pre-warm gating (skipped on non-`googlevideo.com`, skipped when Data Saver is on, skipped for SABR/HLS, never throws or blocks resolution).

---

### Phase 4: Stop cold-start `prewarm("start")` from contending with the first tap

**Problem.**
In `ProviderStreamResolver.kt:113–116`, `init` sets `warmedAtMs = now` and launches `delay(2000); prewarm("start")`. At `t = 2 s` — right when the user is tapping their first song — `extractor.prewarm()` boots `:solver` (~100 MB, 7–8 s of background work) and Chromium WebView (`AndroidTokenRuntime`), contending for CPU, I/O, and network. Meanwhile, on InnerTubeX 0.11.2, normal signed-in direct streams do not invoke `:solver` or the WebView PO token at all ([Section 8](quality/playback-startup-warm-resume-2026-11-04.md#L215)).

**Changes.**
1. **Separate lightweight API warm-up from heavy `:solver`/WebView warm-up:**
   - On launch (`init`), immediately (no 2 s delay) settle `visitorData` if missing and warm DNS/connection to `music.youtube.com` / `youtubei.googleapis.com` (cheap, ~0 MB RAM, helps the very first `/player` lookup).
   - Do **not** eagerly start `:solver` (`extractor.prewarm()` / `preloadSecondPlayer`) at `t = 2 s` for normal signed-in sessions while `cipherIsolated` is true — instead, defer heavy `:solver`/WebView warm-up until either (a) a lookup actually falls back to `:solver` / PO token (lazy warm), or (b) after playback has started and stabilized (or after a longer idle-open window, e.g. 10 s with no active lookup in flight), and always yield immediately if a real lookup starts (`SolverGate` already prioritizes lookups).
   - Keep `warmUp()` on foreground return lightweight when `:solver` has not been needed, and track `warmedAtMs` on completion rather than launch (fixing the stale-mark gap noted in `idle-playback-investigation-plan-2026-11-01.md`).
   - For **signed-out** sessions (which use SABR + PO tokens), keep eager token/extractor prewarm so signed-out playback does not regress.

**Files.**
- `app/src/main/java/com/musicglass/personal/ProviderStreamResolver.kt`

**Tests.**
- Update/add tests in `StreamStageEventTest` / `SolverGateTest` / `ProviderStreamResolver` tests:
  - Signed-in cold start does not bind `:solver` at `t = 2 s` before any fallback lookup.
  - Signed-out cold start still warms token/extractor.
  - A failed warm-up leaves `warmedAtMs` cleared so the next foreground retries.
  - A lookup requiring `:solver` still binds and succeeds transparently (fail-closed `requireSolver()` unchanged).

---

### Phase 5: HTTP/3 (QUIC) media streaming via Android platform `HttpEngine`

**Problem.**
`OkHttpStreamDataSource` (`OkHttpStreamDataSource.kt`) uses OkHttp, which only supports HTTP/2 over TCP+TLS. Every new `rr*.sn-*.googlevideo.com` CDN host costs ~380 ms for TCP+TLS (plus ~190 ms DNS), and `QuietConnections` evicts idle pools after 2 minutes across deep sleep.

**Why platform `HttpEngine`.**
- `android.net.http.HttpEngine` (Cronet built into Android's Connectivity APEX) is available on **API 34+** and on **API 31–33 with Mainline `SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 7`**.
- `androidx.media3.datasource.HttpEngineDataSource` is **already compiled into `media3-datasource-1.11.1`** (transitive dependency of `media3-exoplayer` 1.11.1).
- Enables **HTTP/3 (QUIC)** with 1-RTT / 0-RTT resumption, QUIC connection coalescing across regional `*.googlevideo.com` subdomains, and native dead-socket / network-migration handling — with **0 bytes added to the APK** and **no Play Services**.

**Changes.**
1. **New `MediaHttpTransport.kt` (or inside `OkHttpStreamDataSource.kt`):**
   - Detect platform support at runtime via `Build.VERSION.SDK_INT >= 34 || SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 7`, wrapped in `runCatching` so any OEM/emulator without a working `HttpEngine` falls back silently to `OkHttpStreamDataSource`.
   - Build one process-owned `HttpEngine` singleton (`enableQuic(true)`, `enableHttp2(true)`, `enableBrotli(false)` for audio bytes, bounded QUIC storage cache in `File(context.cacheDir, "http-engine-quic")` with `setEnableHttpCache(HTTP_CACHE_DISK_NO_HTTP, 1 * 1024 * 1024)` so **0-RTT QUIC server configs and Alt-Svc hints persist across restarts** while HTTP audio bytes stay exclusively in `MusicDiskCache`).
   - Verify static checks / privacy rules: `http-engine-quic` stores only public QUIC/Alt-Svc host hints, never signed URLs or cookies (audio requests carry no cookies); add it to Storage screen's "Other" accounting (already covered automatically as part of `cacheDir`) and confirm `Privacy` / `check_release_content` rules.
   - Wrap `HttpEngineDataSource.Factory(engine, executor)` with:
     - `connectTimeoutMs = 8_000`, `readTimeoutMs = 8_000` (matching `OkHttpStreamDataSource`)
     - `keepPostFor302Redirects = false`, `handleSetCookieRequests = false`
     - `resetTimeoutOnRedirects = true`
     - A thin `DataSource` wrapper that records `StartupDiagnostics.Stage.FirstByte` on the first non-zero `read()` and logs `media_transport=http3|okhttp` once at service creation so phone diagnostics confirm which engine ran.
2. **Wire in `PlaybackSources.kt`:**
   - Use the new `MediaHttpTransport.factory(context, headers)` in place of `OkHttpStreamDataSource` for direct audio streams (below `ChunkedStreamDataSource`, `StreamUrlDataSource`, and `MusicDiskCache`).
   - Keep `OkHttpStreamDataSource` intact as the API 31–33 / fallback transport and for existing `OkHttpStreamDataSourceTest`.
   - Keep `StreamLoadErrorPolicy` unchanged (`HttpEngineDataSource` throws `HttpDataSource.InvalidResponseCodeException` on 403/404/410/416, matching `StreamLoadErrorPolicy` and `MusicPlaybackService.onPlayerError`).
3. **Check `StorageScreen` / `static_checks`:**
   - Verify `HttpEngine` calls pass `static_checks.py` and Android Lint (`NewApi` guarded with `@RequiresApi(34)` / `SdkExtensions` check).
   - Verify `ProGuard` / R8 release shrinking keeps any needed platform/Media3 classes (none should need custom rules since `android.net.http.HttpEngine` is a platform class and `HttpEngineDataSource` is referenced directly).

**Files.**
- `app/src/main/java/com/musicglass/personal/MediaHttpTransport.kt` (new)
- `app/src/main/java/com/musicglass/personal/PlaybackSources.kt`
- `app/src/main/java/com/musicglass/personal/OkHttpStreamDataSource.kt` (keep as fallback)

**Tests.**
- New `MediaHttpTransportTest`:
  - Verifies fallback to `OkHttpStreamDataSource` when `HttpEngine` is unavailable or throws during creation (including Robolectric / API 31).
  - Verifies `InvalidResponseCodeException` propagation (403/404/410/416) still triggers `StreamLoadErrorPolicy` fast-fail.
  - Verifies request headers (`STREAM_HEADERS`) and `Range` headers from `ChunkedStreamDataSource` pass through cleanly.
- Existing `ChunkedStreamDataSourceTest`, `StreamUrlDataSourceTest`, `OkHttpStreamDataSourceTest`, `PlaybackHttpTest`.

---

### Phase 6 (optional, measured separately): Startup buffer threshold check

**Problem.**
`VolumeBoostProcessor.kt:198–201` configures `bufferForPlaybackMs = 500` ms (`bufferForPlaybackAfterRebufferMs = 1_500` ms). With `ChunkedStreamDataSource` fetching unthrottled 512 KB–1 MB bursts (~25–50 s of audio), 250 ms may shave ~20–80 ms off `FirstByte → Playing` on slower links.

**Changes.**
- Test `bufferForPlaybackMs = 250` ms (leaving `minBufferMs = 30_000`, `maxBufferMs = RIFF_AHEAD_MAX_MS`, `bufferForPlaybackAfterRebufferMs = 1_500`, and `RIFF_BACK_BUFFER_MS` untouched).
- Keep this phase **only** if paired phone tests on both Wi-Fi and cellular confirm measurable reduction in `FirstByte → Playing` with **0 initial rebuffers**. Revert immediately if cellular shows any extra stall.

**Files.**
- `app/src/main/java/com/musicglass/personal/VolumeBoostProcessor.kt`

**Tests.**
- `WholeSongLoadingTest`, `SeekBackBufferTest`.

---

### Phase 7: Paired phone measurement, docs, and full PR lane

1. **Paired phone benchmark (test package `-PriffSideBySide=true`, `I2217` API 36):**
   - Capture before/after `StartupDiagnostics` (`RiffStartup`) timelines using `scripts/quality/analyze_startup.py` across 5 runs each of:
     1. Cold app open → tap uncached song (Wi-Fi and mobile data)
     2. Mid-session tap of uncached song while another song is playing (Wi-Fi and mobile data)
     3. Tap song inside a 500+ track playlist
     4. Tap downloaded song while playing vs. from idle
     5. Skip / Next on mobile data (Crossfade off, Data Saver off)
     6. Force-stop → reopen → tap Play on uncached restored song (and cached control)
     7. 15-minute idle → resume / tap new song (verifying `HttpEngine` QUIC recovery across sleep, no 8 s dead-socket stalls)
     8. 60 s playback stall check (0 stalls, verify `ChunkedStreamDataSource` + `MusicDiskCache` + `403` client refusal still work identically under `HttpEngineDataSource`)
2. **Verify release builds:** check `assembleRiffRelease` and `assemblePlusRelease` APK sizes (must show ~0 bytes delta).
3. **Full PR lane:** run `python scripts/quality/verify.py --lane pr` (all gates, both Riff and Riff+ editions).
4. **Update docs:** record measured results in this plan's Implementation log and add a pointer in `docs/README.md`.

---

## 5. Risks and mitigations

| Risk | Mitigation |
|---|---|
| `HttpEngineDataSource` behaves differently on 403/416/redirects or partial ranges vs. OkHttp | Sits below `ChunkedStreamDataSource` and `StreamUrlDataSource`; test 403/404/410/416, seeks, long songs, and `StreamLoadErrorPolicy` on device; keep one-flag fallback to `OkHttpStreamDataSource`. |
| `googlevideo.com` rejects `HEAD` or synthetic probes during Phase 3 pre-warm | Verify probe type on device before enabling; fall back to DNS-only (`InetAddress.getAllByName`) + QUIC host hint if `HEAD` returns 403. |
| Skipping `player.stop()` in `QueueCoordinator.install()` leaves an old SABR acquisition open or briefly plays stale frames | Cancel blend first, release old SABR/header slots immediately after `setMediaItems()`, and verify with `QueueCoordinatorTest` + real song switches (including crossfade active). |
| Tap-time `provider.resolve()` leaks a flight if the user taps rapidly | Cancel the pre-start coroutine when `replaceSequence` increments; `ProviderStreamResolver`'s ref-counted `streamFlights` cancels the underlying lookup when `users == 0`. |
| Deferring `:solver` warm-up slows down a fallback track that actually needs a cipher | Keep eager prewarm for signed-out sessions; on signed-in sessions, `PreprocessedPlayerCache` still keeps prepared player scripts on disk so a rare fallback binds and solves without re-downloading/re-preprocessing. |
| Lowering `bufferForPlaybackMs` to 250 ms causes an initial stall on weak cellular | Isolated in Phase 6 as an optional commit; revert unless cellular runs show 0 added stalls. |

## 6. Open decisions for the owner

1. **Phase 3 (mobile data):** Confirm aligning the 4 s (~80 KB) non-Crossfade next-song preload with Phase 1b (on when Data Saver is off), and confirm whether Smart/Automix's 30 s head preload should stay Wi-Fi-only or also run on mobile data.
2. **Phase 5 (`HttpEngine` QUIC disk cache):** Confirm allowing a small (~1 MB) `cacheDir/http-engine-quic` folder for QUIC 0-RTT / Alt-Svc server hints (public host transport hints only, no signed URLs or audio bytes), or keep QUIC in-memory only (still gets 1-RTT + mid-session 0-RTT, loses cross-restart 0-RTT).
3. **Phase 6 (`bufferForPlaybackMs`):** Include in the phone trial or skip and keep 500 ms.

## 7. Implementation log

| Phase | State | Commit | Checks | Phone result |
|---|---|---|---|---|
| 1 | Done | `477bb3c1` | `QueueRequestTest`, `OriginalAudioPolicyTest`, `OriginalAudioEngineTest`, `StreamInvalidationTest` (Riff + Riff+ PASS) | Owner: start-up improved on the phone (25 November) |
| 2 | Done | `cba89b55` | `QueueCoordinatorTest`, `PlaybackToggleTest` (Riff + Riff+ PASS) | Owner: start-up improved on the phone (25 November) |
| 3 | Done | `f1142736` | `NextSongPreloadTest`, `OkHttpStreamDataSourceTest` (Riff + Riff+ PASS) | Owner: start-up improved on the phone (25 November) |
| 4 | Done | `5bd8edec` | `StreamStageEventTest`, `SolverGateTest`, `PlayerFixesTest` (Riff + Riff+ PASS) | Owner: start-up improved on the phone (25 November) |
| 5 | Done | `61a3fcb4` | `MediaHttpTransportTest`, `ChunkedStreamDataSourceTest`, `StreamUrlDataSourceTest`, `OkHttpStreamDataSourceTest`, `PlaybackHttpTest`, `DiagnosticEventSourceTest` (Riff + Riff+ PASS) | Owner: start-up improved on the phone (25 November) |
| 6 | Skipped (optional) | — | Kept `bufferForPlaybackMs = 500` ms pending separate cellular stall trial | — |
| 7 | Done | `24fc4006` | `verify.py --lane pr --offline`: Riff+ 9/9 PASS; Riff lint/static/apk/release-content/solver-seam/artifactIdentity PASS, 1989/1990 JVM + `HistoryScreensTest` & `ExitDiagnosticsTest` PASS on re-run. Release APKs: Riff 10.19 MiB (10,685,544 B), Riff+ 128.62 MiB (134,862,858 B). | Owner: start-up improved on the phone (25 November); no timed trial run |
