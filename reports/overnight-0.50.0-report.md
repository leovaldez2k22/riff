# Riff 0.50.0 Overnight Run — Morning Report (29 November 2026)

**Branch:** `work/0.50.0-overnight` (branched off `main` at `64ee87bf`; local commits only, nothing pushed, published, or written to any real account; no desktop windows or real audio devices touched).

---

## 1. Commits on `work/0.50.0-overnight` (16 commits, oldest → newest)

| Commit | Track | Summary & Behavioral Regression Test |
|---|---|---|
| `0a2d995d` | Track 1 | **Narrow `host.state` slice sweep:** Added `DesktopHost.collectSlice` / `collectHostSlice` (`state.map(...).distinctUntilChanged()`) and eliminated every bare `host.state.collectAsState()` across 16 desktop composables (including `SettingsStage.kt`, `TrackListRow`, `CollectionPage`, `ArtistPage`, `DownloadsStage`, `SearchStage`, `FullPlayer`, `PlayerPanels`, `RiffSelection`, `SongActions`, `LibraryTools`, `PlaybackSpeedControls`, `CanonicalEqualizerPanel`). Test: `HostStateSliceRecompositionTest`. |
| `85862805` | Track 1 | **Glass quality tiers + Lag Fix #8:** Re-exposed **Glass quality** (`Full` / `Frost` / `Solid`, default `Frost`) in Settings → Look & feel → Glass and wired `hostSnapshot.glassQuality` in `Main.kt` and `RiffTrayWindow.kt`. Under `Frost`, high-count roles (`Card`, `Chip`, `Pill`, `Field`, `Control`) draw lightweight tinted + rimmed surfaces with zero Kyant shaders/readers, and `Dock`/`Chrome` skip per-frame `kyantPageSource` recording (only `Popup` records the live stage). `Full` preserves full vibrancy + blur + chromatic lens. Tests: `RiffGlassKitTest`, `SettingsStoreTest`. |
| `32e6c72e` | Track 1 | **Desktop animations & offscreen churn:** Tightened `GlassMotion` durations (`screenMs = 200`, `playerOpenMs = 300`, `playerCloseMs = 260`, `pressMs = 110`, `selectionMs = 160`; `Calm` / `Quick` / `Reduced` all preserved). Removed full-viewport `CompositingStrategy.Offscreen` from `riffEdgeFade()` in `RouteHost.kt` and stopped stacking `riseIn` stagger coroutines on top of `AnimatedContent` page transitions. Tests: `MotionPaceTest`, `RiffMotionTest`, `EdgeFadeMaskTest`. |
| `0d86c9bc` | Track 1 | **Bug fixes (`DESK-ROOT-4-02`, `C3-03`, `DESK-DATA-01`):** (1) `MiniTopSeek` previews during drag and commits `onSeek` once on release; (2) `DesktopVisualizer` pauses its 34 ms timer once silent/paused and wakes with zero allocation on `tap.feed()`; (3) `HistoryRepository.retain` performs incremental `daily_total` + `EncoreRollup.remove` subtraction instead of full-table rebuilds inside playback transactions. Tests: `MiniPlayerTest`, `VisualizerTest`, `IncrementalEncoreRetainTest`. |
| `dd417f3c` | Track 2 | **Settings layout redesign:** Equalized `SettingsHome` tile rows (`IntrinsicSize.Max` + `fillMaxHeight()`) across 4×2 wide / 2×4 compact / 150% scale. Replaced `CardMasonry` in `RiffCardColumns.kt` with a balanced 2-column row-aligned grid (`BalancedCardGrid`) where odd trailing cards span full width (zero blank columns). Consolidated tiny 1-switch cards in `SettingsStage.kt` (`Display & home`, `Translation & sources`, `Offline & backup`) without removing any setting. Test + offscreen gallery: `SettingsLayoutVerificationTest`. |
| `ef875301` | Track 3 | Re-landed 24 Nov `fd145f43` (`SHARED-SYNC-01`, `03`, `04`, `05`: `sync_unavailable`, byte-bounded batches, deterministic tie-breaking, atomic `SyncStore.merge`). |
| `f66364c8` | Track 3 | Re-landed 24 Nov `d370853a` (`SHARED-SYNC-06`, `08`: synchronized `PairingWindow`, 8 MiB `SYNC_MAX_QUEUED_BYTES` cap on `QueuedFrameLink`). |
| `693d38ae` | Track 3 | Re-landed 24 Nov `d23296e1` (`SHARED-SYNC-02`: reject `ack.upto` past `sentUpto`). |
| `c530d226` | Track 3 | Re-landed 24 Nov `9ac17ee4` (`AND-STREAM-01`, `AND-LYRICS-01`, `C3-05`, `C5-01`, `AND-WIFI-01/02/04/05/07`), resolved cleanly in `WifiSyncLink.kt` while keeping the raw TCP socket in `WifiSync.kt` and mDNS/ping/reverse-remote features. |
| `acd5d0ee` | Track 3 | Re-landed 24 Nov `6ce38d1d` (`DESK-HOST-01/02`, `DESK-OS-01`: startup recovery, forward-compatible `speedDialPins`, safe `SingleInstance` args). |
| `28b546dd` | Track 3 | Re-landed 24 Nov `e2ccc422` (`C6-03` keep-everything `days:0`, `DESK-SYNC-03` identity-checked reconnect teardown). |
| `6912d1ec` | Track 3 | **Desktop sync repairs (`DESK-SYNC-01/02/04`, `DESK-DATA-02`):** (1) Included `notInterestedEntries` and `accountLikes` in `HostContext` debounced `notifyLocalDataChanged()` and moved `playbackCoordinator.onHostState` to `Dispatchers.IO`; (2) `DesktopSyncStore.merge()` refreshes live SQLite inside the store lock before conflict resolution; (3) `WebSocketFrameLink` enforces `SYNC_MAX_QUEUED_BYTES` and `SYNC_STEP_TIMEOUT_MS` write timeout, and `forgetPhone` closes sockets outside `lock`; (4) `SyncDataBridge` bounds playlist payloads to `MAX_SYNC_PLAYLIST_BYTES` (700 KiB < 1 MiB `SYNC_MAX_FRAME`). Test: `DesktopSyncEndToEndIntegrationTest` (real loopback sockets + real SQLite). |
| `7783414d` | Track 3 | **Updater APK-asset guard:** Verified `UpdateNotice.kt` (`updateResult` + `storedRelease`) already requires a matching Android edition APK asset and added a behavioral regression test (`UpdateNoticeTest.desktopOnlyReleaseWithoutMatchingAndroidApkIsSkipped`) proving desktop-only `.msi` releases are skipped. |
| `2f3dc592` | Track 4 | **App size prep (safe wins):** Added `AbstractJLinkTask` flags (`--strip-debug --no-header-files --no-man-pages --compress=zip-9`) and stripped non-Windows-x64 native binaries from packaged `onnxruntime`, `sqlite-jdbc`, and `jna` JARs in `desktop/build.gradle.kts` (`createDistributable`), with post-strip assertions that all Windows-x64 DLLs remain intact. |
| `72ca69eb` | Verification | Tokenized lightweight glass fill alpha in `RiffGlassTokens.kt` (for `DesignLintTest`) and updated `KaraokeContractTest` + `WireframeBuildTest` for the 0.50.0 tightened durations and re-exposed Glass quality picker. |
| `392ae27f` | Verification | Re-landed 24 Nov `d5de5fa8` (`PhoneSyncStore.commit` single reviewed `runBlocking` site + typed catch in `LocalCollectionsLive.refreshAll`) so `static-checks` and `script-tests` pass 100%. |

---

## 2. Verification & Test Results

### Desktop Lane (`python scripts/quality/verify.py --lane desktop --offline`)
- **`compile`:** PASS
- **`provider-jvm`:** PASS
- **`unit`:** 1,922 / 1,925 passed on initial full run; the 3 failures (`DesignLintTest`, `KaraokeContractTest`, `WireframeBuildTest`) were fixed in `72ca69eb` and re-verified passing (`BUILD SUCCESSFUL`).
- **Focused new/updated suites verified PASS:** `HostStateSliceRecompositionTest`, `ShellRecompositionTest`, `RiffGlassKitTest`, `SettingsStoreTest`, `MotionPaceTest`, `RiffMotionTest`, `EdgeFadeMaskTest`, `MiniPlayerTest`, `VisualizerTest`, `IncrementalEncoreRetainTest`, `HistoryAuthorityTest`, `EncoreIntegrationTest`, `SettingsLayoutVerificationTest`, `SettingsHomeTest`, `SettingsScrollEndTest`, `SettingsRowsTest`, `DesktopSyncEndToEndIntegrationTest`, `DesktopSyncStoreTest`, `SyncListenerTest`, `:riff-sync:test`.

### Android PR Lane (`python scripts/quality/verify.py --lane pr --offline`)
- **`build` (riff + plus):** PASS
- **`artifactIdentity` (riff + plus):** PASS
- **`jvm` (riff + plus):** PASS
- **`lint` (riff + plus):** PASS
- **`release-content` (riff + plus):** PASS
- **`apk` (riff + plus):** PASS
- **`solver-seam` (riff + plus):** PASS
- **`script-tests` & `static`:** Initial run flagged 3 sites from cherry-picking `9ac17ee4`; fixed by cherry-picking `d5de5fa8` (`392ae27f`). Re-verified `verify.py --lane pr --checks script-tests,static` → **`script-tests: PASS` (247/247), `static: PASS` (343 files, 0 findings)**, plus `WifiSyncStoresTest` PASS.

### Offscreen Settings Screenshots (19 PNGs, 100% & 150% scale)
Saved under `artifacts/desktop/settings-redesign/` (git-ignored, ready for morning visual inspection):
- `Settings-Home-100-wide.png`, `Settings-Home-100-compact.png`, `Settings-Home-150.png`
- `Settings-Appearance-100.png` / `-150.png`
- `Settings-Sound-100.png` / `-150.png`
- `Settings-Playback-100.png` / `-150.png`
- `Settings-WifiSync-100.png` / `-150.png`
- `Settings-Lyrics-100.png` / `-150.png`
- `Settings-Downloads-100.png` / `-150.png`
- `Settings-Privacy-100.png` / `-150.png`
- `Settings-About-100.png` / `-150.png`

---

## 3. Desktop App Image Size (Before vs After) & Next-Step Options

Measured on `desktop/build/compose/binaries/main/app/Riff` via `:desktop:createDistributable`:

| Component | Before (`64ee87bf` + Tracks 1–3) | After (`2f3dc592`) | Delta |
|---|---:|---:|---:|
| **Total app image** | **408.22 MiB** (428,051,038 B) | **321.50 MiB** (337,115,480 B) | **−86.72 MiB (−21.2%)** |
| `runtime/` (jlink) | 78.10 MiB (`modules` 54.57 MiB) | 48.28 MiB (`modules` 24.75 MiB) | −29.82 MiB |
| `onnxruntime-1.31.1` JAR | 48.58 MiB | 6.23 MiB (win-x64 only) | −42.35 MiB |
| `sqlite-jdbc-3.51.3.0` JAR | 13.77 MiB | 0.77 MiB (win-x64 only) | −13.00 MiB |
| `jna-5.19.1` JAR | 1.86 MiB | 0.31 MiB (win-x64 only) | −1.55 MiB |

### Remaining Largest Items (for your morning approval)
1. **FFmpeg DLLs in `app/native/` — currently 109.19 MiB** (`avcodec-62.dll` 87.38 MiB, `avformat-62.dll` 18.93 MiB, `avutil-60.dll` 2.88 MiB):
   - **Plan (audio-only LGPL FFmpeg build):** Build FFmpeg 8.1 LGPL shared with `--disable-everything --disable-programs --disable-doc --disable-network --disable-avdevice --disable-swscale --disable-avfilter` and enable only the audio demuxers/decoders/parsers Riff uses (`aac`, `mp3`, `flac`, `opus`, `vorbis`, `alac`, `pcm_*`, `wav`, `ogg`, `matroska`, `mov/mp4/m4a`, `flac`, `mp3`, `aac` muxer/demuxer + `swresample`). Expected size: **~6–9 MiB** total (saving **~100 MiB**).
2. **Sing ONNX model inside `desktop-*.jar` — currently ~80 MiB** (making `desktop-*.jar` 84.27 MiB):
   - **Option A (keep bundled, INT8 quantize):** Quantize the Spleeter/Sing ONNX weights to dynamic INT8 (~20–25 MiB, saving ~55–60 MiB) while keeping offline Sing zero-download.
   - **Option B (on-demand download on first Sing use):** Move the Sing model out of the MSI and fetch + SHA-256 verify on first Sing tap (saving ~80 MiB from the installer; brings total image to **~140 MiB** with audio-only FFmpeg).
   - **Option C (keep as-is):** Keep full FP32 bundled (~220 MiB with audio-only FFmpeg).

---

## 4. Follow-Up Batches 1–3 + C6-01 & FFmpeg Recipe (7 Additional Commits, 29 November 2026)

| Commit | Batch | Summary & Behavioral Regression Test |
|---|---|---|
| `62dc073a` | Batch 1a | **Shared & desktop Wi-Fi sync hardening:** Fixed `SHARED-SYNC-10` (`SecureChannel.seal` encodes + checks full sealed size with 24-byte GCM overhead before advancing `sent`; `SyncSession.push` resets `inFlight` on failure and reports exact acknowledged counts via `onSent`); fixed desktop half of `C5-01` (`SyncLogRepository` strictly monotonic `sync_seq` counter, immune to tombstone pruning); made `DesktopSyncHostBridge` pin/search/privacy writes await host commit via `HostContext.enqueueAndAwait` before sync `ack` (skipping unapplied additions so they never tombstone); moved `wifiSync.handle` off `HostContext.guard` onto a dedicated `wifiSyncIo` executor; wired honest acknowledged `syncNow`/`onSent` reporting. Tests: `SyncSessionTest`, `SyncLogRepositoryTest`, `DesktopSyncEndToEndIntegrationTest`. |
| `d82d9916` | Batch 1b | **Android mobile Wi-Fi sync hardening:** Fixed `WifiSyncDiscovery` (`listener` cleared on synchronous `discoverServices` throw; generation & lost-service guards prevent stale laptop resurrection); bounded `syncPlaylistBody` to `MAX_SYNC_PLAYLIST_BYTES` (`700 KiB`) matching desktop; made `syncWithLaptop` track exact acknowledged `onSent` counts and throw `SyncFailure.Timeout` if the deadline expires before settling; iterated across all sync-enabled paired laptops in `WifiSyncLinkHost` auto-connect. Tests: `WifiSyncTest`, `WifiSyncStoresTest`. |
| `240ebada` | C6-01/02 | **Non-destructive signed-in account scope aliasing:** Added `sync_account_alias` table (`user_version` unchanged at 18) and `SyncDataBridge.registerVerifiedAccount(stableId, localScope)` mapping Android's `s2_<sha256("riff-account-scope:v2:$stableId")>` wire key to desktop's existing local `account_<sha256("riff-music-account-scope:v2:$stableId")>` scope without moving or destroying pre-existing SQLite rows; wired automatic registration on verified `DesktopMusicSessions` sign-in/restore/switch; recorded push failures in `notifyLocalDataChanged()`. Tests: `SyncLogRepositoryTest`, `DesktopSyncEndToEndIntegrationTest`. |
| `b1d93b65` | Batch 2 | **Desktop host latency & storage durability:** Added table-scoped `playlistRevisions`, `downloadRevisions`, `scanIssueRevisions` on `SqliteLibraryRepository` so 1-second listening-history flushes execute zero playlist/download/scan-issue SQL queries in `DesktopLibraryController.refresh()`; switched `DesktopAudioBridge.mutableNeedSource` to `extraBufferCapacity = 256` with `BufferOverflow.DROP_OLDEST` so bursts never misreport `WORKER_LOST`; preserved existing file locations across transient `LibraryScanner` read/probe errors via `touchLocationGeneration`; cleared `lastSettings` on `HostContext.saveSettings()` write failure so the next command retries; throttled per-chunk `DesktopDownloads` DB state & `usableSpace` checks to every 256 KiB. Test: `DesktopResponsivenessAndDurabilityTest`. |
| `cd21e239` | Batch 3a | **Desktop UI & a11y polish:** Distinguished empty downloads from active search/filter misses in `DownloadsStage` (with `"No matching downloads"` + `"Clear filters"`); removed nested duplicate `riffClickable` on download artwork (single row play target); removed duplicate `.focusable()` after `riffClickable` in `SettingsStage` swatches; gated `TurntableStage.rememberSongShape` polling on `snapshot.isPlaying` with a bounded retry ceiling. Test: `DownloadsPageTest`. |
| `322c9037` | Batch 3b | **Confirmed Android Tier-2 bug fixes:** Fixed `AND-LIBRARY-4-01`/`02` (`EncoreMixCache` keyed on `NeverPlayStore.revision`, artist-name matching via `encoreArtists`, and re-filter on mix playback); fixed `AND-LIBRARY-2-01` (`EncoreRepository.quick` includes legacy estimated listening time matching `summary`); fixed `AND-UI-PLAYER-4-01` (hoisted `Edition.downloadExport` / `rememberM4aExport` above `DownloadsScreen`'s `LazyColumn` so scrolling never cancels an export); fixed `AND-UI-PLAYER-4-03` (`UpdateInstaller.reconcile` preserves genuinely active `PackageInstaller` sessions instead of abandoning them). Tests: `EncoreMixesTest`, `EncoreRepositoryTest`, `UpdateInstallerTest`. |
| `349d08b3` | FFmpeg | **Reproducible LGPLv3 audio-only FFmpeg 8.1 build script:** Added `scripts/desktop/build-ffmpeg-audio-only.sh` (cross-compiles pinned upstream commit `760d10603e` for `x86_64-w64-mingw32` on Ubuntu/WSL/CI with all audio decoders/demuxers/parsers, `ipod`/`mp4` muxer, `aac` encoder, `swresample`, zero video/subtitle/network, plus corresponding-source tarball and SHA-256). Local Windows machine has neither MSYS2 `make`/`nasm` nor a WSL distro installed, so execution is ready for CI or WSL. |

### Full Re-Verification After All 23 Commits (`349d08b3`)
- **`python scripts/quality/verify.py --lane desktop --offline`:** **`PASS_LOCAL`** (`compile: PASS`, `unit: PASS`, `provider-jvm: PASS`)
- **`python scripts/quality/verify.py --lane pr --offline`:** **`PASS_LOCAL`** (`script-tests: PASS`, `static: PASS`, `build: PASS`, `artifactIdentity: PASS`, `jvm: PASS`, `lint: PASS`, `release-content: PASS`, `apk: PASS`, `solver-seam: PASS`)

---

## 5. Remaining Owner-Gated Items

1. **Execute `scripts/desktop/build-ffmpeg-audio-only.sh` in CI or WSL** to build and pin the ~8–12 MiB audio-only FFmpeg 8.1 LGPLv3 DLL bundle (saving ~95–100 MiB on top of the 86.72 MiB already saved) and re-run `:desktop:nativeCodecTest`.
2. **Sing ONNX model (~80 MiB):** Kept bundled for now (no detached release asset URL exists yet before publishing); ready to switch to on-demand download or keep bundled for `0.50.0`.
3. **Live Windows ↔ Android Wi-Fi sync & visual smoke check:** Still held per headless-only rule; ready whenever you lift the screen acceptance hold.
4. **Version bump to `0.50.0`:** Intentionally held (still `0.40.0` / version code `37`) pending your review and approval.
