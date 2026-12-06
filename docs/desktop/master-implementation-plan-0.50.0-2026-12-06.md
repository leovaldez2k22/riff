# Riff Desktop `0.50.0` — Master Consolidated Implementation Plan

**Date:** 6 December 2026  
**Status:** Draft plan — zero source code modified. Consolidates:
1. All **86 verified findings** from the 6 December 2026 exhaustive Riff Desktop codebase audit (89 raw findings → 85 deduplicated + `NEW-01` license compliance gap), and
2. All mobile `0.50.0` desktop parity work from [`docs/desktop/release-0.50.0-plan-2026-12-06.md`](release-0.50.0-plan-2026-12-06.md) (excluding Riff Wrapped / Toybox).

**Starting Baseline (Observed & Measured Read-Only on 6 December 2026):**
- Desktop version: `0.45.0` ([`desktop/build.gradle.kts:88`](../../desktop/build.gradle.kts))
- Mobile reference: `0.50.0` (`versionCode = 39`, 116 non-merge commits `5ab66979..5bab9481`, none modifying desktop)
- `desktop-data` SQLite `user_version`: **18** ([`SqliteLibraryRepository.kt:59`](../../desktop-data/src/main/kotlin/com/musicglass/data/SqliteLibraryRepository.kt))
- Audio IPC protocol: **`riff-audio/2.25`** (`MAJOR = 2`, `MINOR = 25`, [`AudioContract.kt:8-11`](../../desktop/src/main/kotlin/com/musicglass/desktop/AudioContract.kt))
- Packaged image (`desktop/build/compose/binaries/main/app/Riff`): **`337,540,557 B` (321.90 MiB)** across 280 files (`app/`: 272.77 MiB incl. `app/native/`: 112.56 MiB and 90 unshrunk JARs: 136.74 MiB; `runtime/`: 48.28 MiB, zero CDS `*.jsa`)
- Windows MSI (`desktop/build/riff-installer/Riff-0.45.0.msi`): **`236,931,142 B` (225.96 MiB**, 70.19% of image)
- Already-done baselines preserved (never re-implemented): playback startup speed Phases 0–5 (`DesktopCachedStreamIndex`, incremental block 0, `DesktopProvider.lookAhead`, shared `HttpClient`, single-pass `OriginalAudioPolicy`, `PersistentAudioBlocks` init guard); ONNX `setCPUArenaAllocator(false)` in Beat and Spleeter; lazy `AutoEqLibrary`; UI JVM `-Xmx768m -XX:+UseG1GC -XX:G1PeriodicGCInterval=30000`; `jlink` `--strip-debug --no-header-files --no-man-pages --compress=zip-9`; foreign native stripping in `onnxruntime`/`sqlite-jdbc`/`jna`.

### Target Post-Execution Metrics

| Metric | Current Baseline (`0.45.0`) | Target After Plan (`0.50.0`) | Primary Drivers |
|---|---:|---:|---|
| Distributable Image (keep Spleeter / on-demand Spleeter) | 321.90 MiB | **~185–195 MiB** / **~110–120 MiB** | `SIZE-01` (-100 MiB), `SIZE-02` (-15–25 MiB), `SIZE-03` (-8–10 MiB), `SIZE-04/05/06` (-7–83 MiB) |
| Windows MSI Installer (keep Spleeter / on-demand Spleeter) | 225.96 MiB | **~130–137 MiB** / **~77–84 MiB** | 70.2% CAB ratio on reduced image (`SIZE-07`) |
| App Cold Start Time-to-Interactive (warm) | ~3.3–3.9 s | **~2.2–2.7 s** | `BOOT-01` (-300–700 ms), `BOOT-03` CDS (-100–300 ms), `BOOT-02/04/08/09` |
| Part-Cached (`cache_start`) Far-Read / Seek Stall | 2,400–2,800 ms | **~300–600 ms** | `AUDIO-01` eager `refreshLease` |
| 100k-Track Album/Artist Page Query | 24.7 ms | **< 0.5 ms** | `DATA-01` composite indexes |
| 400-Record Wi-Fi Sync Batch Commit | ~1,600 ms | **< 50 ms** | `DATA-05` single-tx apply + `HOST-01` + `NET-01` |
| Home Skeleton / Turntable Split Recompositions | ~1,080/s & 72 rasters (~55 MB) | **1 composition & 1 raster** | `UI-01`, `UI-02+03`, `UI-05` |
| Worker Queue Overflow / Account-Switch Failure / Silent DSP No-op | Confirmed crashes & broken toggles | **0 fatal throws; 100% IPC-wired DSP** | `AUDIO-06/07/08/09/10/12/13/24` |

---

## 1. Non-Negotiable Invariants & Execution Rules

Every task in this plan MUST uphold all rules below without exception:

1. **Strict Screen Hold:** Never launch, activate, or automate visible desktop GUI windows (`run`, `Riff.exe`, `Riff.exe --smoke-test`, WebView2 login) until the owner explicitly lifts the hold. Use headless tests (`-Djava.awt.headless=true`), `:desktop:renderGallery`, `:desktop:auditSweep`, and `:desktop:auditWalk`.
2. **Pinned Windows Toolchain:** Every Gradle invocation uses:
   ```powershell
   $env:JAVA_HOME = "C:\Volume D\Riff\.toolchain\jdk-21.0.12.1+1"
   $env:GRADLE_USER_HOME = "C:\Volume D\Riff\.toolchain\gradle-user-home"
   $env:JAVA_TOOL_OPTIONS = "-Djava.awt.headless=true"
   ```
   with `-PriffDesktop=true --offline` (except explicit online acceptance probes authorized by the owner).
3. **Android Stays Untouched:** Do not edit `:app` or `:benchmark`. Only consume shared sources (`DesignTokens.kt`, `Appearance.kt`, `app/src/plus/assets/...`) through existing `desktop/build.gradle.kts` tasks, and register every ported Android commit in `docs/desktop/ported-files.json` (`PLAN.md` D10).
4. **Audio, Security & Privacy Invariants:**
   - Never weaken Float32 DSP precision (Equalizer, Boost, Normalize, Silence Skip, Night Mode, Vocal Clarity, Spatial Audio, Sing, Automix `DesktopDualDeckMixer`).
   - Never bypass `PersistentAudioBlocks` 256 KiB `0x52414232` header or SHA-256 verification.
   - Never relax `WorkerMusicSessions` account scope isolation, signed-in history privacy scopes (`PLAN.md` D31), or in-memory-only signed URL/cookie rules.
   - Never log URLs, tokens, cookies, or PII.
   - Preserve substring library search semantics (`PLAN.md` D32: `"bea"` matches `"Beat It"`, `"Love Beats"`, `"Unbearable"`).
   - Preserve Kyant Liquid Glass 2.0.1 fidelity in `Full` quality mode (`PLAN.md` D18).
   - Preserve Windows 10 22H2 (build 19045) x64 compatibility floor (`PLAN.md` D40); Win11-only APIs remain guarded.
   - Keep `licenses/`, `NOTICE.md`, `docs/privacy.md`, `docs/desktop/sbom.md`, and LGPL corresponding source (`soundtouch-2.4.1.tar.gz`, FFmpeg source archive) accurate and verified.
5. **Explicit Exclusions (Do Not Implement):**
   - **Riff Wrapped / Toybox** (`Toybox*`, `assets/toybox/`, recap card, notification, story ring on Home and Encore).
   - **Android-only internals:** `UiHaptics`, Android 12 stale RenderEffect workaround, Android launcher `AppWidget`s, ML Kit face crop.
   - **Publishing / git pushes / real YouTube Music account writes:** remain owner-gated.

---

## 2. Consolidated Owner Decision Register (Gates G1–G6)

Resolve these six gates with the owner. **Tracks 0, 1, 2, 3, and the unblocked portions of Tracks 4, 6, 7 require ZERO owner decisions and can start immediately.**

| Gate | Decision Question | Options & Concrete Impact | Recommended Default | Blocks Only |
|---|---|---|---|---|
| **G1** | **Video Decoding & Watch Mode** (`PLAN.md` D9 vs `0.50.0` Watch & Animated Covers + `SIZE-01`) | **A1 (Recommended for full 0.50.0 parity):** Add Windows Media Foundation (`IMFSourceReader`) in `native/riff-windows` for H.264/HEVC/AV1 MP4/HLS → Skiko `ImageBitmap`. **Preserves the full `SIZE-01` ~100 MiB audio-only FFmpeg win** while delivering full Podcasts Watch, Radio Watch, Theater Player, Artist Video Watch, and Animated Covers on Win10 22H2+/11.<br>**A2:** Enable video codecs + `swscale` in FFmpeg (forfeits ~35–50 MiB of `SIZE-01`).<br>**B (Audio-Only):** Keep D9 audio-only; Living Backdrop only; Podcasts Film Stage & Radio Building ship in Listen-only mode. | **A1** *(if video parity wanted)* or **B** *(if strict D9)* | `T5.2`, `T7.3`, `T8.5` |
| **G2** | **Desktop Font Family** (`0.50.0` `SF Pro Display` vs `Satoshi Variable` + `BOOT-10`) | **A (Recommended):** Keep git-ignored `local-fonts/Satoshi-Variable.ttf` (ITF FFL 2.0, clean Windows redistribution) scaled by `RIFF_TYPE_SCALE = 0.88f` + deduplicate `RiffTypography` & omit unreachable `inter_variable.ttf` (`BOOT-10`).<br>**B:** Adopt `sf_pro_display_*.otf` in `local-fonts/` (requires owner sign-off on Apple SF Pro Windows redistribution terms). | **A (Satoshi @ `0.88x`)** | `T4.1` |
| **G3** | **External Network Hosts (`PLAN.md` D14)** | Confirm extending mobile `0.50.0` D14 host approvals to desktop + updating `docs/privacy.md` & `docs/desktop/sbom.md`:<br>• **Animated Covers (cookie-free):** `music.apple.com`, `amp-api.music.apple.com`, `*.mzstatic.com`, `*.apple.com`, `api.tidal.com`, `resources.tidal.com`, `*.tidal.com`.<br>• **PlayCountEnricher (public/anonymous):** `music.youtube.com/youtubei/v1/next`, `music/get_queue`, `player`. | **Approve both** *(skip Apple/TIDAL if G1=B)* | `T4.3`, `T5.2` |
| **G4** | **Home Update Pop-up** (`UpdatePrompt` vs `PLAN.md` Tasks 11.5 / 11.9) | **A (Recommended):** Port frosted `UpdatePrompt` (`Update`, `Later`, `Skip this version`) **dormant behind `UpdateNoticePolicy.ENABLED_BY_DEFAULT = false`** until Task 11.9 signs & proves the native bootstrapper.<br>**B:** Enable in passive GitHub-release-link mode immediately. | **A (Dormant)** | `T11.1` |
| **G5** | **Bundled ML Models (`PLAN.md` D13 / `SIZE-04` + `AUDIO-16` + `NEW-01`)** | **G5a (YAMNet, 4.75 MiB, currently zero production callers + missing packaged license `NEW-01`):** **(i) Recommended:** Remove `yamnet-int8.onnx` & `copyDesktopYamnetModel` until "Sounds like this" has a production caller (-4.75 MiB + closes `NEW-01`), OR **(ii)** keep model, wire `AUDIO-15` (`desktopCpuOrtSession`), and bundle `licenses/YAMNET-APACHE-2.0.txt` + `NOTICE.md` + `sbom.md`.<br>**G5b (Spleeter, 74.97 MiB):** **(i)** Keep bundled per D13 (image ~190 MiB, MSI ~133 MiB), OR **(ii)** SHA-256-pinned on-demand download into `DesktopPaths.root/models` (image ~115 MiB, MSI ~80 MiB), OR **(iii)** quality-gated int8 quantization (requires owner A/B separation approval). | **G5a(i) Remove unused YAMNet; G5b(i) Keep Spleeter per D13 unless owner relaxes D13** | `T0.2` (G5a), `T10.5` (G5b) |
| **G6** | **Minor Policy Confirmations** | **G6a (`AUDIO-23`):** Cache signed-out SABR stream parameters / persist completed SABR bytes into `PersistentAudioBlocks`? *(Rec: Yes — preserves memory-only URLs & SHA-256 blocks.)*<br>**G6b (`DATA-08`):** Keep `DesktopSessionRepository` `PRAGMA synchronous=FULL`? *(Rec: Yes — keep `FULL`, apply safe `cache_size`/`temp_store`/`receipt_age` index.)*<br>**G6c (`0.50.0` Home):** Keep or retire `MoodPhotos` on Home? *(Rec: Retire in favor of `HomeMoods` cover tiles matching mobile `0.50.0`.)* | **G6a Yes; G6b Keep FULL; G6c Retire `MoodPhotos`** | `T9.6` (G6a), `T2.4` (G6b), `T6.5` (G6c) |

---

## 3. Architectural Consolidation & Single-Pass Coordination

Executing the audit and `0.50.0` parity separately would cause **four costly rework loops**. This plan eliminates all four by collapsing them into single coordinated passes:

1. **Single SQLite Schema Migration (`user_version 18 → 19`) in Track 2 (`T2.1`):**
   - Adds `desktop-data/src/main/sqldelight/com/musicglass/data/18.sqm` creating `episode_progress` (Podcasts), `recent_search` (Search recent finds with artwork/kind/id, max 30 per scope, excluded from `riff-sync` & portable export), and `radio_room` (Radio Building `Your rooms` by handle + title), alongside `Library.sq` updates and runtime composite indexes `track_album_order`, `track_artist_order` (`DATA-01`) and `receipt_age` (`DATA-08`).
2. **Single Native C++ Rebuild & Gate in Track 8 (`T8.1`–`T8.5`):**
   - Consolidates `SIZE-01` (audio-only FFmpeg 8.1 via `build-ffmpeg-audio-only.sh`), `AUDIO-18` (`memcpy` ring spans + unlocked bounded `sinkClose`), `AUDIO-19` (`decoderRewind` status return), `AUDIO-20` (custom-IO `avformat_find_stream_info` bounds), `0.50.0` `PKEY_AudioEndpoint_FormFactor` in `riff_audio.cpp`, `HOST-08` (15 s WebView2 watchdog in `riff_webview.cpp`), and optional G1-A1 `IMFSourceReader` in `native/riff-windows`.
3. **Single Audio Worker & IPC Protocol Bump (`riff-audio/2.25 → 2.26`) in Track 9 (`T9.1`–`T9.6`):**
   - Consolidates `AUDIO-06/07/08/09/10/12/13/24`, `AUDIO-03/11/22`, `AUDIO-05/14/15/17/21`, `BOOT-05/06`, `AUDIO-23`, and `0.50.0` live-edge HLS + `seekToLive()` + sound-only station defaults into one protocol version.
4. **Single 8-Hour Audio Worker Soak in Track 11 (`T11.4`):**
   - Because Track 10 (`SIZE-02` ProGuard 7.8.0) shrinks the shared JAR executed by `RiffAudioWorker.exe`, Track 10 runs **before** the final 8-hour soak (`:desktop:stageSoakRuntime` → `PhaseThreeSoak`), so the single 8-hour soak certifies the exact shipping native DLLs, protocol `2.26` worker, and ProGuard-shrunk JAR together.

---

## 4. Sequential Execution Plan (Tracks 0–11)

> **Task Notation:** `[ ] T<track>.<step>` — tick only when the task's exact headless verification command passes.

---

### Track 0 — Baseline Capture, Compliance Hotfix & Crash-Safety Prerequisites
**Owner Gates:** None (except G5a choice for `T0.2`; if G5a is pending, execute Option A of `T0.2` immediately so the tree is legally compliant right away).

- [x] **T0.1 — Capture Pre-Change Headless Baselines (`0.50.0 Phase 0`)** *(Baseline captured into `artifacts/desktop/0.50.0-baseline/`: image 321.90 MiB / 280 files, MSI 225.96 MiB, `cache_start` `far_read_ms` 1209–1503 ms, `LYRICS_FTS_BUILD_MS` 5087.5 ms, `preparedNext` max 13 ms, `renderGallery`/`auditSweep` PASS, 1850/1852 `:desktop:test` passing with 2 pre-existing failures)*
  - **Scope:** Read-only recording into `artifacts/desktop/0.50.0-baseline/` (git-ignored).
  - **Action:** Run and record exact numbers for:
    1. Unit + provider JVM check: `.\gradlew.bat -PriffDesktop=true --offline :desktop:test :desktop-data:test :riff-sync:test :desktop:verifyProviderJvm`
    2. Timing baselines: `:desktop:probeDesktopStartup -PstartupProbeRuns=5 -PstartupProbeCases=phase6`, `:desktop:largeLibraryTimingTest`, `:desktop:lyricsSearchTimingTest`, `:desktop:preparedNextTimingTest`, `:desktop-data:libraryTableLoadAcceptance`, `:desktop-data:encoreLoadAcceptance`
    3. Offscreen visual baselines: `:desktop:renderGallery`, `:desktop:auditSweep`
    4. Current package inventory: `python scripts/desktop/audit-phase1-package.py` and `python scripts/desktop/audit-package.py`
  - **Pass Criteria:** All tasks exit 0; baseline CSV/JSON metrics recorded.

- [x] **T0.2 — Close YAMNet License/SBOM Compliance Gap (`NEW-01`, `AUDIO-16`, `G5a`)**
  - **Files:** `desktop/build.gradle.kts:81-84, 963-970`, `NOTICE.md`, `docs/desktop/sbom.md`, `scripts/desktop/audit-phase1-package.py`, `desktop/src/main/kotlin/com/musicglass/desktop/automix/SongEmbedding.kt`
  - **Exact Spec:**
    - If **G5a = (i) Remove unused YAMNet** *(recommended)*: remove `copyDesktopYamnetModel` task + its `processResources` dependency in `desktop/build.gradle.kts:963-970`, gate `Phase15WaveETest.kt:105` on test-only fixture or remove unused runtime asset reference, verify `models/yamnet-int8.onnx` is absent from `desktop-*.jar` (-4.75 MiB), and record removal in `docs/desktop/sbom.md`.
    - If **G5a = (ii) Keep YAMNet** *(or while awaiting G5a)*: add `rootProject.file("licenses/YAMNET-APACHE-2.0.txt")` to `copyFontLicense` at `desktop/build.gradle.kts:81-84`, add Apache-2.0 entry to `NOTICE.md` and `docs/desktop/sbom.md`, and assert `META-INF/licenses/YAMNET-APACHE-2.0.txt` in `scripts/desktop/audit-phase1-package.py`.
  - **Verification:** Inspect `desktop-*.jar` `META-INF/licenses/` and `models/`; run `python scripts/desktop/audit-phase1-package.py` and `.\gradlew.bat -PriffDesktop=true --offline :desktop:test`.
  - **Gate:** `License/SBOM` (+ `D13 / Product Policy` for removal).

- [x] **T0.3 — Catch `Throwable` in Host Startup & Actor Loops (`BOOT-11`)**
  - **Files:** `desktop/src/main/kotlin/com/musicglass/desktop/host/HostContext.kt:613, 902`
  - **Exact Spec:**
    - Change both `catch (t: Exception)` blocks (`init` startup block at `:613` and `enqueue` actor block at `:902`) to `catch (t: Throwable)`.
    - Always update `mutableState.value` (`initialized = true`, `busy = false`, sanitized `notificationMessage`) before rethrowing fatal JVM errors (`if (t is VirtualMachineError || t is ThreadDeath) throw t`).
    - Prerequisite for ProGuard shrinking (`T10.6`), ensuring any missing class/linkage error surfaces cleanly instead of wedging `initialized = false`.
  - **Verification:** Add a unit test in `:desktop:test` injecting a `NoClassDefFoundError` during startup and during `enqueue`; assert `initialized == true` and `notificationMessage != null` while `OutOfMemoryError` still rethrows after setting notice.
  - **Gate:** `No Gate`.

- [x] **T0.4 — Crash Recorder Ordering, SingleInstance Timeout Recovery & Startup Elapsed Marker (`BOOT-12`, `BOOT-07`)**
  - **Files:** `desktop/src/main/kotlin/com/musicglass/desktop/Main.kt:64-65, 350-360`, `desktop/src/main/kotlin/com/musicglass/desktop/os/SingleInstance.kt:107-117`
  - **Exact Spec:**
    - Move `DesktopCrashRecorder.install(...)` in `Main.kt` strictly **before** `SingleInstance.acquire(...)`.
    - Wrap `SingleInstance.acquire(...)` in `runCatching`; on timeout/error, record via `DesktopCrashRecorder` and on Windows (when `!GraphicsEnvironment.isHeadless()`) call `User32.MessageBoxW` with a concise recovery message instead of silent process death.
    - At `Main.kt:350-360`, capture `val startMs = ManagementFactory.getRuntimeMXBean().startTime` (or `ProcessHandle.current().info().startInstant()`) and append `elapsedMs=${now - startMs}` to `RIFF_FIRST_COMPOSE_FRAME` (and print a second marker on `DesktopStartupOverlay` `onFinished` + shell first `onGloballyPositioned`).
  - **Verification:** Add headless `:desktop:test` with a mock unresponsive primary pipe asserting timeout returns clean failure + crash record without uncaught exception; verify marker format in unit test. *(Actual `Riff.exe --smoke-test` stays owner-held.)*
  - **Gate:** `No Gate`.

---

### Track 1 — Cold Start & Instant Playback Wins (`No Gate`)
**Owner Gates:** None. Zero audio worker soak, zero native C++, zero policy gates.

- [x] **T1.1 — Pre-Compose Workspace Under Opaque Startup Overlay (`BOOT-01`)**
  - **Files:** `desktop/src/main/kotlin/com/musicglass/desktop/Main.kt:112, 469, 560-565`, `desktop/src/main/kotlin/com/musicglass/desktop/ui/shell/DesktopStartupLogo.kt:29-30, 207, 227-243`
  - **Exact Spec:**
    - Compose `RiffShellSurface` / `DesktopWorkspace` from frame 0 beneath `DesktopStartupOverlay` (which already paints opaque `RiffStartup.backdrop` and blocks input via `.blockInputBehind()`).
    - Keep `DESKTOP_WAVE_ARRIVAL_MS = 740` and `DESKTOP_DISSOLVE_MS = 253` and all wave/dissolve visuals identical.
    - Replace the post-740 ms `shellReady` composition gate with immediate composition + `onPrepareShell()` revealing the already-laid-out shell at 740 ms (removing ~300–700 ms of serialized shell composition after the wave).
  - **Verification:** `.\gradlew.bat -PriffDesktop=true --offline :desktop:test :desktop:renderGallery :desktop:auditSweep`. *(Visual animation sign-off remains an owner screen check.)*

- [x] **T1.2 — Deduplicate Startup Disk Reads & Defer OS Tray/Shortcut Init (`BOOT-02`, `BOOT-04`)**
  - **Files:** `desktop/src/main/kotlin/com/musicglass/desktop/Main.kt:92-103, 189-247`, `desktop/src/main/kotlin/com/musicglass/desktop/DesktopWindowStateManager.kt:37-39`, `desktop/src/main/kotlin/com/musicglass/desktop/host/HostContext.kt:1342`, `desktop/src/main/kotlin/com/musicglass/desktop/os/DesktopOSCoordinator.kt:35-36`, `desktop/src/main/kotlin/com/musicglass/desktop/os/WindowsTray.kt:23-100`
  - **Exact Spec:**
    - Launch a single background `CompletableFuture` before `application {}` reading both `DesktopWindowStateManager.loadState()` and `SettingsStore(DesktopPaths.root).load()` once; pass the loaded `SettingsLoad` into `DesktopHost` / `HostContext` so `loadSettings()` consumes it without re-reading `settings.json`.
    - Move `tray.initTray(...)` (JAXP XML parse, 32 px Java2D `launcherImage`, `TrayIcon`, `RiffTrayBroadcasts`) and Windows shortcut registration out of `remember { DesktopOSCoordinator(...) }` into `LaunchedEffect(Unit) { withFrameNanos {}; ... }`.
    - Pass a lightweight 32 px `Window(icon = ...)` for frame 0 and let the existing `Dispatchers.Default` `LaunchedEffect` populate `iconImages` (256 px).
  - **Verification:** Add unit test verifying `SettingsStore.load()` runs exactly once during cold bootstrap; run `:desktop:test` and `:desktop:auditSweep`.

- [x] **T1.3 — Enable JLink CDS Archive & Strip Worker Accessibility Flags (`BOOT-03`, `BOOT-06` non-soak half)**
  - **Files:** `desktop/build.gradle.kts:494-496, 602-606`
  - **Exact Spec:**
    - Append `"--generate-cds-archive"` to `AbstractJLinkTask` `freeArgs` at `desktop/build.gradle.kts:495`.
    - In `createDistributable.doLast`, assert `image.resolve("runtime/lib/server/classes.jsa").isFile` (or `runtime/bin/server/classes.jsa` per Windows JDK 21 layout — verify exact path produced by `.toolchain/jdk-21.0.12.1+1/bin/jlink`).
    - In `workerContent` filter at `desktop/build.gradle.kts:603-605`, also filter out `java-options=--add-modules=jdk.accessibility` and `java-options=-Djavax.accessibility.assistive_technologies=`. *(The `-XX:+ExitOnOutOfMemoryError` addition waits for Track 9's soak bundle.)*
  - **Verification:** Build `createDistributable`; verify `*.jsa` exists under `runtime/`; run `$env:JDK_JAVA_OPTIONS="-Xlog:cds=info"; & "desktop\build\compose\binaries\main\app\Riff\Riff.exe" --desktop-build-identity` (headless, confirm CDS mapped); confirm `Select-String app\RiffAudioWorker.cfg -Pattern accessibility` returns 0 matches; run `:desktop:nativeBackgroundTest`.

- [x] **T1.4 — Eliminate 2.4–2.8 s Part-Cached Stall, Per-Block COM Activations & 8,192-Stat Scan (`AUDIO-01`, `AUDIO-02`, `AUDIO-04`)**
  - **Files:** `desktop/src/main/kotlin/com/musicglass/desktop/CachedByteSource.kt:158-168, 397-399, 423`, `desktop/src/main/kotlin/com/musicglass/desktop/DesktopProvider.kt:335, 351, 412`
  - **Exact Spec:**
    - **`AUDIO-01`:** In `DesktopProvider.openFromDisk(...)` for `cache_start` (block 0 present, not whole), immediately start `refreshLease` asynchronously on `lookupScope` (single-flight `Deferred<StreamLease>`, in-memory only) and have `HttpRangeByteSource.address()` await that `Deferred` while preserving the `fresh.representation == representationKey` guard and lazy fallback if cancelled/expired.
    - **`AUDIO-02`:** Resolve `networkCost().unmetered` **once** per `openAudio` (and refresh on network/policy notification) and pass a captured boolean into `aheadLimitMs` instead of calling `WindowsNetworkCost.current()` (`CoInitializeEx` + `CoCreateInstance`) on every 256 KiB fill block; bypass `networkCost()` before `openFromDisk` when quality is fixed.
    - **`AUDIO-04`:** Remove the `(0..(entry.contentLength - 1) / 262144).all { File(folder, "$it.block").isFile }` loop at `DesktopProvider.kt:412`; determine `whole` directly from `PersistentAudioBlocks` metadata / lazy `fullyLoaded` state.
  - **Verification:**
    - Unit tests: (1) counting `refreshLease` starts before `readAt` on `cache_start` (expect 1); (2) counting `networkCost` across 30-block open (expect 1); (3) 200-block representation open with O(1) stat checks.
    - Headless probe: `.\gradlew.bat -PriffDesktop=true --offline :desktop:probeDesktopStartup -PstartupProbeRuns=5 -PstartupProbeCases=phase6` — verify `far_read_ms` drops from 2.4–2.8 s to fetch time only.

- [x] **T1.5 — Stagger Tier-3 Lyrics Fan-Out at Playback Start (`NET-04`)**
  - **Files:** `desktop/src/main/kotlin/com/musicglass/desktop/lyrics/DesktopLyricsSources.kt:14-60`, `desktop/src/main/kotlin/com/musicglass/desktop/lyrics/LyricsSourceLadder.kt:100-107`
  - **Exact Spec:**
    - Keep automatic lyrics lookup on playback start (owner 3 Nov rule) and preserve exact tier precedence & matching order.
    - Stagger tier-3 word-sync source starts (Better Lyrics, QQ, NetEase, lrc.red) using a bounded stagger window (e.g., 250–500 ms or after first `ClockAnchor` / `isPlaying`) instead of launching up to ~7 simultaneous HTTPS requests across 5 hosts in the exact first 200 ms of audio fetch.
  - **Verification:** Add `:desktop:test` with counting mock sources asserting max concurrent in-flight tier-3 starts and preserved priority resolution.

- [x] **T1.6 — Critical `0.50.0` Provider & Classification Fixes (`0.50.0 Phase 1.1, 1.2, 1.3`)**
  - **Files:** new `desktop/src/main/kotlin/com/musicglass/desktop/PlainPlayers.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/DesktopProvider.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/DesktopCatalogParser.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/DesktopSessionRepository.kt`, `docs/desktop/ported-files.json`
  - **Exact Spec:**
    - **`PlainPlayers` (`ae64d0ef`):** Port `app/src/main/java/com/musicglass/personal/PlainPlayers.kt` and wrap `YtConfigParserImpl` in `DesktopProvider.kt` so `player_ias_tcl` URLs resolve as plain `player_ias` (`signatureTimestamp / 1000`), fixing ~50% random live-station cold-start failures.
    - **Song-in-Podcast Fix (`c273fcb3`):** Update `DesktopCatalogParser.kt` so `MUSIC_VIDEO_TYPE_PODCAST_EPISODE` items that name an artist and have no podcast show (`albumId` not starting with `MPSP`) remain `CatalogKind.Song` (counted in Encore, played as music); normalize restored saved queues in `DesktopSessionRepository`.
    - **Music Video Flags (`e2d95348`):** Preserve `musicVideo` and `isMusic` flags across catalog, queue entries, and playback handoff, exposing `Play as a song` action on music-video items.
    - Register ported commit hashes in `docs/desktop/ported-files.json`.
  - **Verification:** Port/add unit tests for `PlainPlayersTest`, song-in-podcast classification + saved-queue normalization, and `musicVideo`/`isMusic` round-trip in `:desktop:test`.

---

### Track 2 — Unified Data Layer, SQLite Migration (`18 → 19`), Sync & Storage Hardening (`No Gate`)
**Owner Gates:** Only G6b (`DATA-08` keep `synchronous=FULL`, default Yes).

- [x] **T2.1 — Unified SQLite Schema Migration `18 → 19` + Composite Indexes (`DATA-01`, `DATA-08`, `0.50.0 Phases 6.2, 7.1, 7.2`)**
  - **Files:**
    - new `desktop-data/src/main/sqldelight/com/musicglass/data/18.sqm`
    - `desktop-data/src/main/sqldelight/com/musicglass/data/Library.sq`
    - `desktop-data/src/main/kotlin/com/musicglass/data/SqliteLibraryRepository.kt:59-88`
    - new `desktop-data/src/main/kotlin/com/musicglass/data/EpisodeProgressRepository.kt`, `RecentSearchRepository.kt`, `RadioRoomRepository.kt`
    - `desktop/src/main/kotlin/com/musicglass/desktop/DesktopSessionRepository.kt:61-79`
    - `desktop/src/main/sqldelight/com/musicglass/desktop/storage/Session.sq:27`
  - **Exact Spec:**
    - Bump `user_version` range from `0..18` to `0..19` in `SqliteLibraryRepository.kt`.
    - In `18.sqm` and `Library.sq`, add three scoped tables:
      1. `episode_progress(scope TEXT NOT NULL, episode_id TEXT NOT NULL, show_id TEXT, position_ms INTEGER NOT NULL, duration_ms INTEGER NOT NULL, completed INTEGER NOT NULL DEFAULT 0, updated_ms INTEGER NOT NULL, PRIMARY KEY(scope, episode_id))` + index `(scope, updated_ms DESC)` (cleared with history; included in portable export; 10 s checkpoints + pause/skip/close saves).
      2. `recent_search(scope TEXT NOT NULL, query_key TEXT NOT NULL, kind TEXT NOT NULL, item_id TEXT, title TEXT NOT NULL, subtitle TEXT NOT NULL, artwork_url TEXT, updated_ms INTEGER NOT NULL, PRIMARY KEY(scope, query_key))` + index `(scope, updated_ms DESC)` (capped at 30 per scope; **excluded** from `riff-sync` & portable export for backward wire compatibility).
      3. `radio_room(scope TEXT NOT NULL, handle TEXT NOT NULL, title TEXT NOT NULL, artwork_url TEXT, added_ms INTEGER NOT NULL, PRIMARY KEY(scope, handle))` (for Radio Building `Your rooms`).
    - In `SqliteLibraryRepository.kt:79-84`, add composite indexes (`DATA-01`):
      - `CREATE INDEX IF NOT EXISTS track_album_order ON track(scope, album_id, added_ms, id)`
      - `CREATE INDEX IF NOT EXISTS track_artist_order ON track(scope, artist_id, added_ms, id)`
    - In `DesktopSessionRepository.kt:61-79` (`DATA-08`): add `PRAGMA cache_size=-16384`, `PRAGMA temp_store=MEMORY`, and `CREATE INDEX IF NOT EXISTS receipt_age ON playback_receipt(committed_ms)`. Keep `PRAGMA synchronous=FULL` per G6b default.
  - **Verification:** `:desktop-data:test`, `:desktop-data:libraryTableLoadAcceptance` + `EXPLAIN QUERY PLAN` verifying `track_album_order` / `track_artist_order` index seek (<0.5 ms at 100k tracks), `:desktop:test --tests "*PhaseOneStorageAndRangeTest"`, plus fresh `v18 → v19` migration round-trip test.

- [x] **T2.2 — Fix `SqliteLibraryRepository.execute()` LRU Wipe, Regex Scans & Bulk Upsert (`DATA-02`, `DATA-04`, `DATA-03`, `DATA-09`)**
  - **Files:** `desktop-data/src/main/kotlin/com/musicglass/data/SqliteLibraryRepository.kt:141-199, 419`, `desktop-data/src/main/kotlin/com/musicglass/data/LibraryCollections.kt:9-14`
  - **Exact Spec:**
    - **`DATA-02+04`:** Pre-classify each SQL string once into a cached `WriteClass` bitmask keyed in a `HashMap<String, Int>` (matching `statements` cache at `:141`), eliminating 5 `Regex.containsMatchIn` scans per statement. Split `clearTrackCache()` so `cachedTrackOrder = null` runs on order-affecting writes while `trackPages.clear()` (64 MB / 50k-row LRU) runs **only** when `metadataWrite` or `lyricsWrite` matches (never on 1 MiB download progress or playlist toggles).
    - **`DATA-03`:** Rewrite bulk `upsertAll` / `upsert` to use `INSERT ... ON CONFLICT DO UPDATE ... RETURNING ...`, upserting `artist`/`album` only when changed and populating `imported` directly from the returned row (eliminating 50k redundant `get()` decodes).
    - **`DATA-09`:** Add `LIMIT ? OFFSET ?` paging to `LibraryCollections.collectionIdentities(...)`.
  - **Verification:** `:desktop:largeLibraryTimingTest` (assert faster import + interleaved `DownloadRepository.change` does not invalidate `trackPages` LRU); `:desktop-data:test --tests "*LibraryCollectionsTest"`.

- [x] **T2.3 — Eliminate History/Encore/Lyrics Query Hotspots (`DATA-06`, `DATA-07`, `HOST-02`, `NET-08`)**
  - **Files:** `desktop-data/src/main/kotlin/com/musicglass/data/Repositories.kt:177-179, 268-280`, `desktop/src/main/kotlin/com/musicglass/desktop/DesktopLibraryController.kt:102, 180, 187, 262`, `desktop-data/src/main/kotlin/com/musicglass/data/encore/EncoreRepository.kt:300-330`, `desktop-data/src/main/kotlin/com/musicglass/data/DownloadedLyricsRepository.kt:42-50`
  - **Exact Spec:**
    - **`DATA-06`:** Gate `history.summary(LOCAL, GUEST)` in `DesktopLibraryController.refresh()` on history/metadata revision increments (or read maintained `daily_total`/`encore_lifetime`), eliminating ~405 ms full scans on unrelated store changes.
    - **`DATA-07`:** Track `retained_count` per scope in memory (or run `SELECT count(*)` only on the existing 100-write `retain()` cadence) instead of every ~5 s of playback.
    - **`HOST-02`:** Cache `EncoreRepository.summary()` by `(scopes, period, historyEpoch)` and cache day-stable previous-period/lifetime halves rather than executing 29 queries every 2 s while Encore is open.
    - **`NET-08`:** Scope `DELETE FROM lyrics_phrase_fts WHERE scope = ?` (fixing cross-scope wipe bug), batch FTS rebuild inserts with a prepared statement, and bound/drop the unbounded 2/3-gram `frequencies` map.
  - **Verification:** `:desktop-data:test --tests "*IncrementalEncoreRetainTest" --tests "*LyricsLifecycleRepositoryTest"`, `:desktop-data:encoreLoadAcceptance` (<300 ms), plus cross-scope phrase-FTS survival test and 100k-occurrence `refresh()` timing test.

- [x] **T2.4 — Fix Sync Write Amplification, Blocking Thread & Socket/Accept Leaks (`DATA-05`, `HOST-01`, `NET-01`, `NET-02`, `NET-03`, `NET-06`, `NET-07`)**
  - **Files:** `desktop-data/src/main/kotlin/com/musicglass/data/SyncDataBridge.kt:176-181, 274, 341, 433`, `desktop/src/main/kotlin/com/musicglass/desktop/sync/DesktopSyncStore.kt:121-127`, `desktop/src/main/kotlin/com/musicglass/desktop/sync/DesktopWifiSyncController.kt:359-362, 596-622, 846, 877-879`, `desktop/src/main/kotlin/com/musicglass/desktop/sync/SyncListener.kt:323, 341, 458-466`
  - **Exact Spec:**
    - **`DATA-05`:** Wrap `SyncDataBridge.apply(records)` in a single outer `store.transaction(durable = true)` and pass `durable = false` to inner per-record statements (4.04 ms × 400 = 1.6 s → <50 ms).
    - **`HOST-01`:** Snapshot SQL state once per sync session in `DesktopSyncStore` and apply incoming batch deltas incrementally instead of calling full `snapshotSql(scopes)` on every 400-record batch.
    - **`NET-01` & `NET-02`:** Write sync backup at most once per N minutes or when `!batch.more` (reusing in-memory batch); cache `listBackups(phoneId)` keyed by `(phoneId, dirMtime)` outside `synchronized(lock)` churn.
    - **`NET-03`:** Replace `while (...) Thread.sleep(25)` on the single sync executor with a suspending `withTimeoutOrNull(5_000)` await on `session.settled`.
    - **`NET-06` & `NET-07`:** Replace unbounded `Executors.newCachedThreadPool` in `SyncListener.kt:341` with a bounded pool + active connection cap (e.g., `Semaphore(16)`), enable idle/heartbeat timeout on WebSocket peer links, and in `acceptLoop` handle non-closed `Throwable` with diagnostic logging + backoff + `continue` (or clean close + `servers.clear()` + `listenerError`).
  - **Verification:** `:riff-sync:test`, `:desktop:test --tests "*Sync*"` including new tests for: 400-record batch timing (<100 ms), 20-batch incremental snapshot `forEachRow` count, unsettled-session non-blocking return (<100 ms), transient `accept()` exception recovery, and connection-cap enforcement.

- [x] **T2.5 — Host Actor, Provider Batching, Downloads, Lyrics HTTP & Update Generation Cleanup (`HOST-03`, `HOST-05`, `HOST-06`, `HOST-07`, `HOST-09`, `NET-05`, `BOOT-08`)**
  - **Files:** `desktop/src/main/kotlin/com/musicglass/desktop/DesktopLibraryController.kt:49, 93, 165-169`, `desktop/src/main/kotlin/com/musicglass/desktop/DesktopDownloads.kt:163-166, 194, 216-217`, `desktop-data/src/main/kotlin/com/musicglass/data/ProviderLibraryCache.kt:28`, `desktop/src/main/kotlin/com/musicglass/desktop/catalog/ProviderLibrary.kt:39`, `desktop/src/main/kotlin/com/musicglass/desktop/lyrics/LyricsHttpTransport.kt:108-111`, `desktop/src/main/kotlin/com/musicglass/desktop/update/CompatibleDataGenerationStore.kt:68-74`, `desktop/src/updateHelper/kotlin/com/musicglass/desktop/InstallHelper.kt:181-190`, `desktop/src/main/kotlin/com/musicglass/desktop/host/HostContext.kt:398-402, 612-618`
  - **Exact Spec:**
    - **`HOST-03`:** Switch `heardChannel` to `BufferOverflow.DROP_OLDEST` + atomic drop counter surfaced in diagnostics; never throw into playback clock-anchor handler.
    - **`HOST-05`:** Batch `saveProvider` via `store.upsertAll(records.asSequence())` + single `SELECT ... WHERE id IN (...)`; run artwork `decorate` concurrently after publishing results.
    - **`HOST-06`:** Track running `storedBytes` in `DesktopDownloads` initialized at `recover()`, updated in `change()`; re-stat only the active job instead of scanning all jobs every 1 MiB.
    - **`HOST-07`:** Batch `ProviderLibraryCache.replace` with `addBatch`/`executeBatch` (500/batch) and change `ProviderLibrary.onPage` to deliver page delta `page.cards` instead of copying `cards.values.toList()` (O(n²/2)) per page.
    - **`NET-05`:** Explicitly call `response.bodyAsChannel().cancel()` before returning/throwing on 204/404/401/non-2xx in `LyricsHttpTransport.kt:108-111` (keeping `followRedirects = false`).
    - **`HOST-09`:** Bound quarantined update data generations in `CompatibleDataGenerationStore.cleanup()` (retain newest 1 quarantined for diagnosis, delete older ones) and check `deleteRecursively()` boolean before reporting removal.
    - **`BOOT-08`:** Allow shell startup (`initialized = true`) while constructing `DesktopLibraryController` on `Dispatchers.IO` (keeping SQLite migration + trigram FTS rebuild strictly inside its existing atomic migration transaction) and publishing via existing callback.
  - **Verification:** `:desktop:test --tests "*History*" --tests "*Provider*" --tests "*InstallHelperTest"`, `:desktop-data:test --tests "*ProviderLibraryCacheTest"`, plus new unit tests for 1,000-job download `list()` count, 200× mock-404 socket stability, and `user_version=17` non-blocking shell readiness.

---

### Track 3 — UI Smoothness, Liquid Glass & Artwork Pipeline Hardening (`No Gate`)
**Owner Gates:** None. Preserves Kyant Liquid Glass 2.0.1 in `Full` mode (`D18`) and all accessibility/semantics.

- [ ] **T3.1 — Eliminate Shimmer, Popup, Segmented, Tab-Lens, MiniPlayer & Visualizer Recomposition Storms (`UI-01`, `UI-04`, `UI-07`, `UI-11`, `UI-18`, `UI-20`)**
  - **Files:** `ui/kit/RiffStates.kt:37, 53, 130-139`, `ui/glass/RiffGlassPopup.kt:148-168, 234`, `ui/glass/LiquidSegmented.kt:86-100`, `ui/glass/LiquidTabLens.kt:75`, `MiniPlayer.kt:64, 74-76`, `ui/screens/VisualizerStrip.kt:25-41`, `DesktopVisualizer.kt:107, 118`, `AmbientBackdrop.kt`
  - **Exact Spec:**
    - **`UI-01`:** Change `LocalShimmer` and `rememberPagePhase` from `Float` to `State<Float>` (or `() -> Float`) and read exclusively inside `drawWithContent { ... }`.
    - **`UI-04`:** Render `RiffGlassPopup` scrim via `Modifier.drawBehind { drawRect(Color.Black.copy(alpha = veilAlpha.value)) }` or `graphicsLayer { alpha = veilAlpha.value }`, stopping ~37 full popup recompositions per open/close.
    - **`UI-07`:** Move `position.value` / `progress.value` travel math in `LiquidSegmented` and `LiquidTabLens` inside `offset { }` / `graphicsLayer { }`.
    - **`UI-11`:** Keep `rememberArtworkTone` as `State<Color>` in `MiniPlayer.kt` and read inside `drawBehind`/`drawWithCache`.
    - **`UI-18`:** Expose latest visualizer levels as `State<FloatArray>` read strictly inside `Canvas` draw lambda (eliminating 29 Hz recompositions and `List(24)` boxing).
    - **`UI-20`:** Delete unused dead file `AmbientBackdrop.kt`.
  - **Verification:** Add `ImageComposeScene` composition-counter tests for shimmer (60 frames → 1 comp), popup open/close (≤2 comps), segmented spring (1 comp), MiniPlayer tone (≤2 comps), visualizer (100 frames → 1 comp); run `:desktop:test :desktop:renderGallery :desktop:auditSweep`.

- [ ] **T3.2 — Fix Turntable Vinyl Re-Rasterization, Split Layout Churn & Per-Draw Allocations (`UI-02`, `UI-03`, `UI-05`, `UI-13`)**
  - **Files:** `ui/screens/Turntable.kt:191-210, 258-261, 337, 561-706`, `ui/screens/TurntableStage.kt:103, 115-116`
  - **Exact Spec:**
    - **`UI-02+03`:** Render the static vinyl `ImageBitmap` once at cap size (`440 × 440`) keyed solely on `(capSize, grooves, sections)` — removing `vinylW`/`vinylH` sub-440 exact pixels and `hovered` from the cache key; render the `hovered` ring dynamically as 2 stroked circles on top; retain the last-good bitmap during async render so `drawRecordPreview` never flashes during resize/split.
    - **`UI-05`:** Replace `Modifier.weight(share)` / `rowHeight = ... * split.value` composition reads in `TurntableStage` with fixed weights + `graphicsLayer` or `Modifier.layout { ... }` reading `split.value` in layout/draw phase only.
    - **`UI-13`:** Hoist tonearm/spindle `Brush` gradients and `Path` into `drawWithCache` / `remember(deck)`.
  - **Verification:** Add `:desktop:test` raster-count & composition-count test across 600 ms Automix split + 6 hover toggles (assert 1 vinyl raster, ≤2 compositions); run `:desktop:test --tests "*TurntableTest" :desktop:renderGallery`.

- [ ] **T3.3 — Fix Lyrics Backing-Vocal Recompositions, `SongItem` Stability & Frost/Reduced Glass Gating (`UI-06`, `UI-08`, `UI-16`)**
  - **Files:** `ui/lyrics/LyricsPanel.kt:248, 264`, `WorkspaceModels.kt:117-135`, `ui/shell/PlayerBar.kt:173`, `MiniPlayer.kt:139, 195`, `ui/glass/LiquidSwitch.kt:57, 119-190`, `ui/glass/LiquidSlider.kt:74, 89-162`, `ui/glass/RiffGlass.kt:24-42`
  - **Exact Spec:**
    - **`UI-06`:** Pass `() -> Boolean` or raw clock lambda to `KaraokeText` and evaluate backing-vocal highlight inside its existing `drawWithContent` (or quantize at 100 ms) instead of recomposing `BasicText` every frame.
    - **`UI-08`:** Wrap `deckMesh` in an `@Immutable` value class with cached hash/structural equality, mark `SongItem` `@Immutable`, and key `AnimatedContent` in `PlayerBar.kt:173` and `MiniPlayer.kt:139,195` on `currentTrack.id to currentTrack.artworkKey`.
    - **`UI-16`:** In `LiquidSwitch` and `LiquidSlider` (38 screen call sites), gate the thumb `drawBackdrop` / lens on `!usesLightweightGlass(RiffGlassRole.Control, quality)` so `Frost` and `Reduced` modes draw the lightweight face while **`Full` mode preserves Kyant 2.0.1 identically (`D18`)**.
  - **Verification:** Add unit tests for lyrics backing recompositions, `SongItem` equal-copy skip, and Frost vs Full `drawBackdrop` count; run `:desktop:test :desktop:renderGallery :desktop:auditSweep`.

- [ ] **T3.4 — Fix Lazy List Keys, Sort Double-Composition & "See all" Pagination Safety (`UI-12`, `UI-17`, `0.50.0 Phase 1.5`)**
  - **Files:** `ui/screens/LibraryTables.kt:54, 68-74`, `ui/screens/LibraryStage.kt:106`, `ui/screens/ImmersiveCollection.kt:26, 37`, `ui/screens/CollectionPage.kt`, `ui/screens/CatalogBrowserStage.kt`, `ui/screens/ArtistPage.kt`
  - **Exact Spec:**
    - **`UI-12`:** Remove the outer `AnimatedContent(targetState = sorted)` in `LibraryTables.kt:54` that mounts two simultaneous `RiffLazyColumn`s on one `listState`; use `Modifier.animateItem()` per row (matching `QueuePanel.kt:339`).
    - **`UI-17` + `0.50.0 Phase 1.5` (`36f9baf2`):** Add stable composite keys & `contentType` to every `LazyColumn`/`RiffAdaptiveGrid` (`LibraryStage`, `ImmersiveCollection`, `CollectionPage`, `CatalogBrowserStage`, `ArtistPage`) so duplicate YouTube `browseId`s never collide and row hover/menu state follows items; auto-fetch page 2 whenever page 1 fails to fill the viewport.
  - **Verification:** Add `ImageComposeScene` list-rotation + 40-row sort tests + duplicate-`browseId` key safety test in `:desktop:test`.

- [ ] **T3.5 — Deduplicate Artwork Cache Sizes, Eliminate EDT Rasterization & Add SMTC Artwork Preload (`UI-14`, `UI-15`, `UI-19`, `0.50.0 Phase 1.6`)**
  - **Files:** `ArtworkRepository.kt:28, 176, 196, 251`, `ArtworkBitmap.kt:7-18`, `ui/theme/LikedMusicArt.kt:24-33`, `ui/kit/TrackArtwork.kt:29, 40`, `os/DesktopOSCoordinator.kt`
  - **Exact Spec:**
    - **`UI-14`:** Replace unbounded `"$key@$pixels"` cache variants with at most 3 canonical size buckets (`128`, `512`, `1200`) or single largest-size reuse per `key`, preventing one 1200² cover from consuming 23 MB of the 64 MB cap across 4 surfaces.
    - **`UI-15`:** Validate opacity via `BufferedImage.TYPE_INT_RGB` in `ArtworkBitmap.kt` and install pixels directly without allocating an extra 5.76 MB intermediate `ByteArray` and running 1.44M per-pixel `require` checks.
    - **`UI-19`:** Generate `likedMusicArt` off the EDT via `produceState(..., Dispatchers.Default)` in `TrackArtwork.kt:40`, caching one cap-sized bitmap instead of retaining every clamped size forever.
    - **`0.50.0 Phase 1.6` (`9064f0b8`):** Pre-resolve & cache the next queue entry's artwork in `ArtworkRepository` / `DesktopOSCoordinator` so Windows SMTC updates title + cover atomically on track change without late thumbnail lag.
  - **Verification:** Unit tests asserting single decode/entry across 96→512 px requests, `!SwingUtilities.isEventDispatchThread()` for `likedMusicArt`, and next-track SMTC artwork pre-warm; JFR `ObjectAllocationInNewTLAB` over 50 `ingest()` calls.

---

### Track 4 — Shared `0.50.0` UI Groundwork (`0.50.0 Phase 2` + `BOOT-10`)
**Owner Gates:** `T4.1` needs **G2** (default: Satoshi @ `0.88x`); `T4.3` needs **G3** (PlayCountEnricher anonymous YouTube Music hosts).

- [ ] **T4.1 — Global `0.88x` Type Scale & Font Loading Deduplication (`0.50.0 Phase 2.1`, `BOOT-10`, `G2`)**
  - **Files:** `desktop/build.gradle.kts:73-79, 121-154`, `ui/theme/RiffTypography.kt:11-31`, `ui/theme/RiffText.kt`, `ui/theme/*Tokens.kt`
  - **Exact Spec:**
    - Sync `RIFF_TYPE_SCALE = 0.88f` from `app/src/main/java/com/musicglass/personal/DesignTokens.kt` via `:desktop:generateCanonicalTokens`, and apply `0.88x` scaling across `RiffText.kt` and desktop `*Tokens.kt`.
    - **`BOOT-10`:** Share a single `lazy` for `satoshiFamily()` in `RiffTypography.kt` (eliminating duplicate 12-descriptor registration) and update `copyRiffFont` in `desktop/build.gradle.kts:73-79` to copy `inter_variable.ttf` (879 KB) **only** when the local primary font (Satoshi or G2-chosen SF Pro Display) is absent.
  - **Verification:** `:desktop:test` (assert identity of both font family references), `:desktop:renderGallery`, `:desktop:auditSweep`, inspect `desktop-*.jar` `fonts/`.
  - **Gate:** `G2` + `License/SBOM` (if font or NOTICE text changes).

- [ ] **T4.2 — Two-Tone Player & Output Icons (`0.50.0 Phase 2.2`)**
  - **Files:** new `desktop/src/main/kotlin/com/musicglass/desktop/ui/kit/PlayerIcons.kt`, `RiffIcons.kt`, `AudioEndpoints.kt`
  - **Exact Spec:**
    - Port `app/src/main/java/com/musicglass/personal/PlayerIcons.kt` (`Lyrics`, `Queue`, `Phone`, `Speaker`, `Headphones`, `WirelessEarphones`, `WiredEarphones`, `Laptop`, `Tv`, `Cast`) into desktop `PlayerIcons.kt` / `RiffIcons`.
    - Extend `AudioEndpoint` in `AudioEndpoints.kt` with optional `formFactor: Int = 0` and classify Windows outputs into `OutputDeviceKind` (`Speaker`, `Headphones`, `WirelessEarphones`, `WiredEarphones`, `Laptop`, `Tv`) using `PKEY_AudioEndpoint_FormFactor` (wired in Track 8 `T8.3`) + friendly-name heuristics fallback.
  - **Verification:** Unit tests for `OutputDeviceKind` classification matrix + JSON encode/decode backward compatibility; `:desktop:renderGallery`.

- [ ] **T4.3 — Catalog Facts, `RecordDetails` & `PlayCountEnricher` (`0.50.0 Phase 2.3`, `G3`)**
  - **Files:** new `catalog/ProviderCardFacts.kt`, `catalog/RecordDetails.kt`, `catalog/PlayCountEnricher.kt`, `DesktopCatalogParser.kt`, `DesktopCatalog.kt`, `docs/privacy.md`, `docs/desktop/ported-files.json`
  - **Exact Spec:**
    - Port `ProviderCardFacts.kt` (`CardFacts`, `ArtistHeader`, `ArtistSections`, `playShares`) and `shelf.strapline` into `DesktopCatalogParser.kt` & `DesktopCatalog.kt` with backward-compatible JSON defaults for cached snapshots.
    - Port `RecordDetails.kt` (bounded in-memory/page-cached album tracklist, track count, total length, plays; max 2 concurrent fetches, cancelled on fast browse).
    - Port `PlayCountEnricher.kt` over desktop's shared `HttpClient` (`music/get_queue`, deduplicated album `browse`, bounded anonymous `player` fallback) on a non-cancelling background scope for albums, playlists, and Home shelves.
    - Document public metadata hosts in `docs/privacy.md` (`G3`).
  - **Verification:** Unit tests for parser backward-compatibility, `RecordDetails` concurrency cap (≤2) + cancellation, and `PlayCountEnricher` dedup against mock HTTP server; `:desktop:test`.
  - **Gate:** `G3` (`License/SBOM` & `docs/privacy.md`).

- [ ] **T4.4 — Scoped Page Colour (`LocalPageTint`) & Reusable Desktop `DriftField` (`0.50.0 Phase 2.4`)**
  - **Files:** `ui/theme/ShellBackdrop.kt`, new `ui/kit/DriftLayout.kt`, new `ui/kit/DriftField.kt`
  - **Exact Spec:**
    - Extend `ShellBackdrop.kt` to support smooth `LocalPageTint` animation for cover-driven pages (`ArtistPage`, `DriftField`, `QueuePanel`, `PodcastsStage`, active `HomeMood`) while defaulting **Home**, **Search**, and **Library** to **Dark glow** (`ShellBackground.Glow`).
    - Port `DriftLayout.kt` + `DriftField.kt` with full desktop input parity: mouse click-drag + inertia flick, scroll-wheel pan & zoom, arrow-key/Enter navigation, and accessible keyboard/NVDA list fallback.
  - **Verification:** Offscreen unit tests for `DriftLayout` spiral geometry, drag/wheel/keyboard input state, and NVDA fallback semantics; `:desktop:renderGallery :desktop:auditSweep`.

---

### Track 5 — Living Player Backdrop, Riff+ Bass Pulse & Animated Covers (`0.50.0 Phase 3` + `UI-09/10`)
**Owner Gates:** `T5.1` has **No Gate**; `T5.2` requires **G1** (video surface) and **G3** (Apple/TIDAL hosts).

- [ ] **T5.1 — Living Player Backdrop, Riff+ Bass Pulse & ShellBackdrop Stability (`0.50.0 Phase 3.1`, `UI-09`, `UI-10`)**
  - **Files:** new `ui/theme/LivingBackdrop.kt`, new `audio/ArtworkPulse.kt`, `DesktopVisualizer.kt`, `ui/theme/ShellBackdrop.kt:59-98`, `ui/theme/LivingGlow.kt:190-196`, `host/SettingsStore.kt`, `ui/screens/SettingsStage.kt`, `DesktopBackupExport.kt`, `DesktopBackupImport.kt`
  - **Exact Spec:**
    - Port `quadrantAnchors`, `mixLivingAnchors` (smooth palette cross-fade, per-address color cache, fixed scrim brushes, single draw pass per frame), and Skiko `org.jetbrains.skia.RuntimeEffect` SkSL shader (with radial-gradient fallback), capped at 30 fps and **0 fps** when paused, minimized, reduced-motion, or `videoCoverAlpha >= 0.99f`.
    - **`UI-09` & `UI-10`:** Key `ShellBackdrop` `Crossfade` on `key to Arrays.hashCode(deckMesh)` (not `IntArray` reference identity) and quantize `LivingGlow` drift to 1 s ticks with `drawWithCache`-cached brushes (eliminating ~22 Mpx/frame 10-minute drift overdraw).
    - Wire `ArtworkPulse` (45–160 Hz post-EQ low-pass RMS + peak EMA) to desktop's post-mix `DesktopVisualizerTap` using ref-counted `acquire()`/`release()` so `VisualizerStrip` and `ArtworkPulse` coexist cleanly.
    - Add `livingBackdrop: Boolean = true` to `SettingsStore`, **Settings → Look & feel**, and portable backup export/import.
  - **Verification:** Unit tests for SkSL shader compilation, 0-fps idle gating, `DesktopVisualizerTap` ref-counting, `ShellBackdrop` equal-mesh stability, and settings/backup round-trip; `:desktop:renderGallery :desktop:auditSweep`.

- [ ] **T5.2 — Animated Covers Providers, Bounded Cache & Hero Video Surface (`0.50.0 Phase 3.2`, `G1` + `G3`)**
  - **Precondition:** Execute **only if G1 = A1/A2 and G3 approved**. (If G1 = B, mark task `skipped` and retain Living Backdrop only.)
  - **Files:** new `artwork/AnimatedArtworkModels.kt`, `artwork/AnimatedArtworkProviders.kt`, `artwork/AnimatedArtworkCache.kt`, `artwork/AnimatedArtworkRepository.kt`, `ui/screens/FullPlayer.kt`, `ui/screens/FullPlayerBackdrop.kt`, `ui/screens/SettingsStage.kt`, `ui/screens/StorageSettingsCard.kt`, `docs/privacy.md`
  - **Exact Spec:**
    - Port cookie-free Apple Music JWT + TIDAL UUID providers with strict redirect host allowlist (`music.apple.com`, `amp-api.music.apple.com`, `*.mzstatic.com`, `*.apple.com`, `api.tidal.com`, `resources.tidal.com`, `*.tidal.com`).
    - Implement `AnimatedArtworkCache` as `audio-cache` sibling `animated-artwork-v1`: 150 MiB LRU + 2 GiB free-space floor + `animated-artwork-urls-v1.tsv` + daily 04:00 local-time prune.
    - Implement `AnimatedArtworkRepository` (350 ms settle debounce, offline cached replay) and wire silent video frame surface into `HeroArtwork` (`FullPlayer` & `FullPlayerBackdrop`).
    - Add `animatedCovers = true` & `animatedCoversWifiOnly = false` settings (excluded from portable backup), **Animated covers** clear row in `StorageSettingsCard`, and account-deletion wipe.
  - **Verification:** Unit tests for redirect allowlist rejection, 150 MiB LRU + 2 GiB free-space eviction, 04:00 prune, 350 ms debounce, offline replay, and portable-backup exclusion; `:desktop:test`.

---

### Track 6 — Core Screens Overhaul: Queue, Artist, "See all", Album/Playlist, Home, Search & Library (`0.50.0` Phases 4–6)
**Owner Gates:** Only G6c (`MoodPhotos` disposition in `T6.5`); all other tasks unblocked.

- [ ] **T6.1 — Queue Overhaul (`0.50.0 Phase 4`)**
  - **Files:** `ui/player/QueuePanel.kt`, new `ui/player/QueueTime.kt`
  - **Exact Spec:**
    - Port progressive row sizing (current track largest, next 3 stepping down, remainder compact) while keeping `LazyColumn` smooth for 1,000+ rows with stable keys and `Modifier.animateItem()`.
    - Update drag-target hit-testing math for unequal row heights; support hold-anywhere-to-drag alongside handle drag.
    - Port `QueueTime` real-time start times (accounting for playback speed; hidden when paused, duration unknown, or repeat-one), footer remaining/end-time summary, `"Autoplay"` section grouping, song-tinted backdrop (`LocalPageTint`), and matched shuffle/repeat icons (`f57d8628`).
  - **Verification:** Unit tests for `QueueTime` speed/repeat/paused edge cases, unequal-height drag reorder math, and 1,000-row compose smoke; `:desktop:renderGallery :desktop:auditSweep`.

- [ ] **T6.2 — Artist Page Rebuild (`0.50.0 Phase 5.1`)**
  - **Files:** `ui/screens/ArtistPage.kt`
  - **Exact Spec:**
    - Implement shrinking sticky header + smooth hero-name crossfade, Play / Shuffle / Radio / monthly audience bar.
    - Top 5 songs with blurred cover + anti-aliased vertical-gradient play bars (`playShares`) + `"Most played"` badge + live playing equalizer.
    - Interactive **Record Shelf** (`Albums` / `Singles & EPs` toggle, spinning disc peek, click-to-flip showing 8 songs + plays/length + `"All N songs"`, backed by lazy `RecordDetails`).
    - Wide 16:9 Videos/Live shelf (opens Theater Watch when G1=A1/A2, else audio playback + Watch-unavailable notice, always keeping `Play as a song`), Similar artists, and Biography.
  - **Verification:** `:desktop:test` + `:desktop:renderGallery` (Artist section) + `:desktop:auditSweep` + `:desktop:auditWalk`.

- [ ] **T6.3 — "See all" Screen: Drift & Posters (`0.50.0 Phase 5.2`)**
  - **Files:** `ui/screens/CatalogBrowserStage.kt` (or new `ui/screens/ArtistShelfStage.kt`)
  - **Exact Spec:**
    - Port **Drift** view (default, Popular order, spiral `DriftField`, click/Enter lifts record card with spinning disc + top 4 songs + Play) and **Posters** view (cover fading into color band, `Albums / Singles & EPs` toggle, Popular / Newest / A to Z / Colour sort orders with A to Z restricted to Posters, `"100+"` pagination).
    - Default keyboard-only / screen-reader navigation to Posters list.
  - **Verification:** Unit tests for sort-order availability, `"100+"` pagination, and keyboard default; `:desktop:renderGallery :desktop:auditSweep`.

- [ ] **T6.4 — Album & Playlist Pages Play Counts & Track Length (`0.50.0 Phase 5.3`)**
  - **Files:** `ui/screens/CollectionPage.kt`
  - **Exact Spec:** Preserve desktop's `9:7` layout intact; render per-row track length and YouTube public play count populated asynchronously by `PlayCountEnricher` (`T4.3`).
  - **Verification:** `:desktop:test` + `:desktop:renderGallery` + `:desktop:auditSweep`.

- [ ] **T6.5 — Home Overhaul (`0.50.0 Phase 6.1`, `G6c`)**
  - **Files:** `ui/screens/HomeStage.kt`
  - **Exact Spec:**
    - Keep `"Home"` title above greeting + Moods button; default backdrop to **Dark glow** (`ShellBackground.Glow`) while active Mood tints page via `LocalPageTint` (`HomeMoods` sheet with cover tiles; apply G6c on `MoodPhotos`).
    - Keep **Speed dial** unchanged; rebuild shelves below (`Mixes for you`, `Quick picks` 4-row pages + `Play all`, `Forgotten favourites` muted grey until scrolled into view, `Albums for you` large covers, straplines, secondary `#ADB0BF` subtitles + play counts).
    - **Explicitly omit** all Riff Wrapped / Toybox cards, banners, or story rings.
  - **Verification:** `:desktop:test` + `:desktop:renderGallery` (Home) + `:desktop:auditSweep` + `:desktop:auditWalk`.

- [ ] **T6.6 — Search & Library Overhauls (`0.50.0 Phase 6.2, 6.3`)**
  - **Files:** `ui/screens/SearchStage.kt`, `ui/screens/LibraryStage.kt`
  - **Exact Spec:**
    - **Search:** Default to **Dark glow**; category pills smoothly `animateScrollToItem` to matching shelf headings in `"All"` mode; compact song rows & smaller recent artist cards; growing **Best Match** hero card + `"Also called …"` disambiguation; clickable artist names on every result/recent card navigating to `ArtistPage`; persist recent finds via `RecentSearchRepository` (`T2.1`, max 30 per account, excluded from `riff-sync` & portable export).
    - **Library:** Add **Drift Field** view toggle beside desktop's `List` / `LibraryTable` view (preserving 50k-row table sorting, multi-select, and `D32` substring search); keep `History`, `Downloads`, `On this PC`, `Encore` shortcuts always visible; deduplicate `Liked songs`, keep `Playlists on this PC` separated from YouTube playlists, and enforce ≥48 dp separation on signed-out `All` pills (`436f267a`).
  - **Verification:** `:desktop:test`, `:desktop:largeLibraryTimingTest`, `:desktop:renderGallery`, `:desktop:auditSweep`, `:desktop:auditWalk`.

---

### Track 7 — Radio Building, Podcasts Film Stage, Theater Player & Encore Overhaul (`0.50.0` Phases 7–8)
**Owner Gates:** `T7.3` requires **G1 = A1/A2** (skip if G1 = B). `T7.1`, `T7.2`, `T7.4` have **No Gate**.

- [ ] **T7.1 — Radio Building & Radio Room (`0.50.0 Phase 7.1`)**
  - **Files:** new `catalog/RadioCatalog.kt`, `ui/screens/RadioStage.kt`
  - **Exact Spec:**
    - Port `app/src/main/java/com/musicglass/personal/RadioStations.kt` channels, title-based floor sorting, listener counts, and cached building snapshot (~2 MB vs ~11 MB cold open).
    - Build **Radio Building** (lit/dark windows per floor, day/dusk/night sky, floor jump pills, `Your rooms` persisted via `RadioRoomRepository` from `T2.1`) and **Radio Room** (`DRIFT_SPEED = 0.0425f` live thumbnail pan, draggable Kyant liquid-glass `Listen / Watch` pill when G1=A1/A2 or Listen-only when G1=B, on-player output/volume controls, deep-pink **LIVE** badge + **`Go live`** button when >30 s behind live edge).
  - **Verification:** Unit tests for floor sorting, cached snapshot round-trip, `Your rooms` persistence, and >30 s `Go live` threshold; `:desktop:renderGallery :desktop:auditSweep`.

- [ ] **T7.2 — Podcasts Film Stage, `EpisodeDetails` & Episode Player (`0.50.0 Phase 7.2`)**
  - **Files:** new `catalog/EpisodeDetails.kt`, `ui/screens/PodcastsStage.kt`, `DesktopBackupExport.kt`, `DesktopBackupImport.kt`
  - **Exact Spec:**
    - Port `EpisodeDetails.kt` (storyboard `FrameLevel` sheets + description chapters).
    - Build **Podcast Film Stage** (endless newest-episode carousel, interactive 320×180 storyboard film strip, **"Carry on"** shelf backed by `EpisodeProgressRepository` from `T2.1`, **"How long have you got?"** duration ruler, Show page with episode progress bars).
    - Build **Episode Player** (`-15s / +30s`, storyboard seek bar with chapter ticks, playback speed, output/volume controls, `Listen / Watch` pill with automatic `"Sound only"` detection when video frames don't vary — Listen-only if G1=B).
    - Wire `episode_progress` into 10 s playback checkpoints, pause/skip/close saves, clear-history, and portable backup export/import.
  - **Verification:** Unit tests for chapter parsing, storyboard frame index math, `episode_progress` persistence + backup + clear-history; `:desktop:renderGallery :desktop:auditSweep`.

- [ ] **T7.3 — Desktop Theater / Full-Screen Video Player (`0.50.0 Phase 7.3`, `G1 = A1/A2`)**
  - **Precondition:** Execute **only if G1 = A1/A2**.
  - **Files:** new `ui/player/FullScreenPlayer.kt`, new `ui/player/PlaybackMode.kt`, `ui/screens/SettingsStage.kt`, `host/SettingsStore.kt`
  - **Exact Spec:**
    - Port `FullScreenPlayer` & `PlaybackMode` with desktop keyboard + mouse controls (`Space` play/pause, `Left`/`Right` or double-click `-15s/+30s`, pink timeline with hover storyboard preview + chapter ticks, 3 s auto-hide controls, captions, speed, sleep timer, sound-only switch, `Go live`, `Esc`/drag exit).
    - Add **Video quality** (`1080p` default, `Auto..144p`, immediate buffer flush on switch) in **Settings → Downloads & data**.
  - **Verification:** Headless unit tests for keyboard shortcut mapping, quality flush, and 3 s auto-hide state machine; `:desktop:renderGallery :desktop:auditSweep`.

- [ ] **T7.4 — Encore Overhaul Without Wrapped / Toybox (`0.50.0 Phase 8`)**
  - **Files:** new `ui/screens/HeapPhysics.kt`, `ui/screens/EncorePage.kt`, `desktop-data/src/main/kotlin/com/musicglass/data/encore/EncoreRepository.kt`
  - **Exact Spec:**
    - Port `HeapPhysics.kt` (pure Kotlin 14-body solver that settles to **0% CPU at rest**) with desktop mouse pick-up, throw, and click-to-inspect (omitting phone tilt sensor and **strictly omitting** Wrapped/Toybox story ring/card).
    - Extend `EncoreRepository` (built on Track 2's cached `HOST-02` architecture) with period & kind switches (`Songs`, `Albums`, `Artists`, optional `Genres`) and comparative cutoff vs prior period.
    - Build the redrawn lower half: **Biggest day**, interactive **24-hour Clock (`EncoreDial`)**, **Fact cards** (`Only you did this`, Night owl, Early bird, Loyal, Explorer, streaks), **Top lists**, **Week heat map**, **Calendar of covers**, **On this day**, **Sources breakdown**, **Milestones / Coins** (`100`, `10,000` plays, `10` artists, `3` & `7` day streaks), and **Encore Settings sheet** (weekly goal, Find genres progress).
  - **Verification:** Unit tests asserting `HeapPhysics` settles to idle within deterministic step budget and `EncoreRepository` comparative cutoff accuracy; `:desktop-data:encoreLoadAcceptance` (<300 ms); `:desktop:renderGallery :desktop:auditSweep`.

---

### Track 8 — Coordinated Native C++ Bundle (Single Rebuild & Native Gate)
**Owner Gates:** `Native C++` gate for all tasks; `License/SBOM` for `T8.1`; **G1 = A1** for `T8.5`.

- [ ] **T8.1 — Build & Pin Audio-Only FFmpeg 8.1 DLLs (`SIZE-01`)**
  - **Files:** `scripts/desktop/build-ffmpeg-audio-only.sh`, `scripts/desktop/build-phase1-native.py:5, 23`, `native/riff-audio/dependencies.json`, `docs/desktop/sbom.md`, `licenses/FFMPEG-LGPL-3.0.txt`
  - **Exact Spec:**
    - Execute `scripts/desktop/build-ffmpeg-audio-only.sh` (pinned FFmpeg commit `760d10603e`, LGPLv3, all audio decoders/parsers/demuxers + `ipod`/`mp4` muxer + AAC-LC encoder for M4A export; zero video/swscale/avfilter/avdevice/hwaccel), producing `ffmpeg-riff-audio-win64-lgpl-shared.zip` (~8–12 MiB vs current 109.9 MiB — **~98–102 MiB saved** in image, **~70 MiB** in MSI) plus corresponding source tarball.
    - Pin exact archive URL/path + SHA-256 in `native/riff-audio/dependencies.json`, consume it in `build-phase1-native.py`, and copy only the 4 required DLLs (`avutil-60.dll`, `swresample-6.dll`, `avcodec-62.dll`, `avformat-62.dll`).
  - **Verification:** `:desktop:nativeAudioTest`, `:desktop:nativeCodecTest` (every codec + tagged M4A export), `:desktop:remotePlaybackEnduranceAcceptance`, `python scripts/desktop/audit-phase1-package.py`.

- [ ] **T8.2 — Harden `riff_audio.cpp`: `sinkClose` Mutex/Join, `memcpy` Spans, `decoderRewind` Error & Probe Bounds (`AUDIO-18`, `AUDIO-19`, `AUDIO-20`)**
  - **Files:** `native/riff-audio/riff_audio.cpp:61, 94-97, 203-209, 265, 336, 362`, `desktop/src/main/kotlin/com/musicglass/desktop/NativeAudio.kt:195-205`
  - **Exact Spec:**
    - **`AUDIO-18`:** Replace scalar ring copy with two `memcpy` spans; in `sinkClose`, remove sink from `sinks` map under `handlesMutex`, **release `handlesMutex`**, then join WASAPI thread with bounded timeout returning `AUDIO_DEVICE_LOST` if wedged.
    - **`AUDIO-19`:** Change `decoderRewind` to return `jboolean` / throw JNI exception if replacement open fails, and fail `NativeAudio.seekLinear` rather than returning the un-rewound frame.
    - **`AUDIO-20`:** On `AVFMT_FLAG_CUSTOM_IO` (`decoderOpenReader`), set bounded `probesize` (e.g., `262144`) and `analyzeduration` (e.g., `1000000` µs) before `avformat_find_stream_info`, preserving HE-AAC/PS first-frame resampler initialization and clean fallback.
  - **Verification:** `:desktop:nativeAudioTest` (add closed-source rewind failure test & blocked-`IAudioClient` close test), `:desktop:nativeCodecTest`, `:desktop:probeDesktopStartup`.

- [ ] **T8.3 — Expose `PKEY_AudioEndpoint_FormFactor` in `riff_audio.cpp` (`0.50.0 Phase 2.2`)**
  - **Files:** `native/riff-audio/riff_audio.cpp` (endpoint enumeration), `desktop/src/main/kotlin/com/musicglass/desktop/AudioEndpoints.kt`
  - **Exact Spec:** Read `PKEY_AudioEndpoint_FormFactor` from each WASAPI `IMMDevice` property store and include `"formFactor": <int>` in enumerated endpoint JSON, feeding `T4.2`'s `OutputDeviceKind` icons.
  - **Verification:** `:desktop:nativeBackgroundTest` verifying valid integer `formFactor` across real Windows endpoints.

- [ ] **T8.4 — Add 15 s Creation Watchdog in `riff_webview.cpp` (`HOST-08`)**
  - **Files:** `native/riff-webview/riff_webview.cpp:158-174`, `desktop/src/main/kotlin/com/musicglass/desktop/MusicSignInBrowser.kt:115`
  - **Exact Spec:** Arm a 15 s `SetTimer` in `run()` before `CreateCoreWebView2EnvironmentWithOptions`; cancel it when `controller` attaches; if timer fires while `controller == nullptr`, emit event `4` (`startup_failed`) and post `WM_CLOSE`. In `MusicSignInBrowser.stop()`, always clear `current` on timeout so subsequent `clearData()` / sign-in attempts never deadlock.
  - **Verification:** Headless native/Kotlin unit test with a mock attempt that never delivers completion asserting clean timeout + `current == null`.

- [ ] **T8.5 — Windows Media Foundation Video Reader in `native/riff-windows` (`G1 = A1` only)**
  - **Precondition:** Execute **only if G1 = A1**.
  - **Files:** `native/riff-windows/riff_video.cpp` (or module in `native/riff-windows/`), `scripts/desktop/build-windows-native.py`, `desktop/src/main/kotlin/com/musicglass/desktop/video/WindowsVideoDecoder.kt`
  - **Exact Spec:** Implement a clean `IMFSourceReader` (hardware-assisted D3D11/DXVA with software fallback, RGB32/BGRA output frames) bridge exporting bounded frame decode/seek/close for H.264/HEVC/AV1 MP4 and HLS video streams (zero FFmpeg video DLL bloat), strictly honoring Windows 10 22H2+ floor (`D40`) and explicit COM release on close.
  - **Verification:** Headless native unit test decoding a local test MP4 fixture into BGRA frames, seeking, and closing with zero COM/handle leaks; update `docs/desktop/sbom.md` & `audit-phase1-package.py` if new DLL added.

---

### Track 9 — Coordinated Audio Worker & IPC Protocol `2.26` Bundle (Code + Unit Verification)
**Owner Gates:** `Audio Worker Soak` (executed once after Track 10 in `T11.4`); **G6a** for `T9.6`.

- [ ] **T9.1 — Bump IPC Protocol `2.25 → 2.26` & Wire Missing Riff+ DSP Controls (`AUDIO-13`, `BOOT-05`, `BOOT-06` OOM flag)**
  - **Files:** `AudioContract.kt:10-11, 86`, `AudioIpcTransport.kt`, `AudioWorkerMain.kt:43-74`, `DesktopAudioRuntime.kt`, `FloatDesktopDsp.kt:32-46`, `host/HostContext.kt:823, 1345-1347`, `host/ShellCommands.kt:196-209`, `audio/Spatial.kt:129, 136`, `desktop/build.gradle.kts:602-606`
  - **Exact Spec:**
    - Bump `AudioProtocol.MINOR_VERSION = 26` (`BUILD_ID = "riff-audio/2.26"`).
    - **`AUDIO-13`:** Extend `SetCanonicalDSP` (or add `SetSoundEffects`) to carry `nightMode`, `vocalClarity`, `spatialAudioEnabled`, `headphonesActive`, and `singStemsActive` over IPC into the worker under a generation guard; expose live applied values in `QueryDiagnostics` (making Night Mode, Vocal Clarity, and Spatial Audio actually work in production).
    - **`BOOT-05`:** Emit `RIFF_WORKER_READY ready_ms=...` after runtime construction + first handshake and include `workerReadyMs` in `QueryDiagnostics`.
    - **`BOOT-06`:** Add `java-options=-XX:+ExitOnOutOfMemoryError` to `RiffAudioWorker.cfg` so a wedged worker exits cleanly for bridge recovery.
  - **Verification:** `:desktop:test` verifying host→worker IPC updates `FloatDesktopDsp` state via `QueryDiagnostics`; headless `RiffAudioWorker.exe` emits `RIFF_WORKER_READY`.

- [ ] **T9.2 — Eliminate All Worker/Bridge Fatal Queue Crashes, Rapid-Seek Errors & Shutdown Races (`AUDIO-06`, `AUDIO-07`, `AUDIO-09`, `AUDIO-10`, `AUDIO-12`, `AUDIO-21`, `AUDIO-24`)**
  - **Files:** `AudioWorkerMain.kt:53-110`, `DesktopAudioBridge.kt:64, 73, 108-119, 240-258`, `DesktopDualDeckMixer.kt:102, 194, 250, 292, 1074, 1174-1181`, `BufferedAudioDeck.kt:60, 94`, `host/PlaybackController.kt:257`, `automix/DesktopAutomixAnalysis.kt:220`
  - **Exact Spec:**
    - **`AUDIO-06`:** Replace `check(reliable.offer(Event))` at `AudioWorkerMain.kt:60` with drop-oldest/conflation + `droppedEvents` counter in `QueryDiagnostics` (never throw on mixer thread).
    - **`AUDIO-07`:** Set `onBufferOverflow = BufferOverflow.DROP_OLDEST` on `mutableOutputRoutes` and drop-and-count `mutableFaultEvents` at `DesktopAudioBridge.kt:108, 111` (eliminating false `WORKER_LOST`).
    - **`AUDIO-09`:** Handle `got < count` during blend at `DesktopDualDeckMixer.kt:1074` via existing `rejectNext` / zero-pad path instead of throwing and halting playback.
    - **`AUDIO-10`:** In `BufferedAudioDeck.kt:94`, supersede an in-flight seek by completing its previous future with a `Superseded` marker and installing the newest target; treat `Superseded` as no-op in `PlaybackController.kt:257`.
    - **`AUDIO-12`:** Swap worker process reference & bump generation under `synchronized(lifecycle)` in `DesktopAudioBridge.restartWorker()`; call `destroy()`/`waitFor()` **outside** the lock.
    - **`AUDIO-21`:** Use bounded `postWorkerCommand` (or expose `droppedCommands` in `QueryDiagnostics`) for Automix/gapless completions instead of silently discarding `commands.offer` results.
    - **`AUDIO-24`:** Align shutdown budgets: cancel Automix analysis immediately inside worker `Shutdown` with a 3 s internal deadline (well below the bridge's 5 s wait) so clean exit releases WASAPI and cleans `scratch-*`/`.lease` without `destroyForcibly`.
  - **Verification:** Dedicated unit tests in `:desktop:test` covering every single failure mode (300 stalled worker events, 129 blocked route rows, short read mid-blend, dual back-to-back seeks, slow-exiting restart, 64-full command queue, quit-during-Automix clean exit code 0).

- [ ] **T9.3 — Fix Account-Switch / Restart `AccountAudioUnavailable` Bug (`AUDIO-08`, `HOST-04`)**
  - **Files:** `WorkerMusicSessions.kt:23, 45-52`, `host/HostContext.kt:604, 611, 760, 783-787`
  - **Exact Spec:**
    - In `WorkerMusicSessions`: reference-count in-flight `open()` calls before closing a rotated `client`; when a same-scope cookie/session rotation increments `sequence` mid-open, transparently retry once against the new client for the **same** scope while continuing to immediately reject any cross-scope mismatch (account isolation 100% preserved).
    - In `HostContext`: handle `ACCOUNT_SESSION_REQUIRED` faults (not only `ACCOUNT_SESSION_EXPIRED`) by triggering one bounded `syncAudioQueue(wanted)` recovery when `musicSessions.lease()` now matches `fault.accountScope`.
  - **Verification:** `:desktop:test --tests "*AccountSessionTest" --tests "*StreamRecoveryHostTest"` + new unit test reproducing night-report quiesce/restart→Play race asserting zero spurious `"Connect the source's Music account"` toasts and strict cross-account refusal.

- [ ] **T9.4 — Move WASAPI Open & Route-Switch Settle Off Mixer Thread + Cache Sing SHA-256 (`AUDIO-03`, `AUDIO-11`, `AUDIO-22`)**
  - **Files:** `DesktopDualDeckMixer.kt:754, 827-829, 924, 956, 1014, 1145`, `audio/DefaultFollowingOutput.kt:58-82, 100, 127-128`, `audio/SingPcmDecoder.kt:9, 33`, `audio/Sing.kt:39-56`
  - **Exact Spec:**
    - **`AUDIO-03`:** Open the initial WASAPI output on the long-operation/transport thread before posting the mixer `action`, preventing 2–10 s device-open stalls from rejecting concurrent `SetVolume`/`Pause` commands.
    - **`AUDIO-11`:** Move Bluetooth/route-switch 2 s settle + `steadyOpen` retries off the mixer thread onto the route-monitor thread, feeding silence/old sink until replacement is open (or emitting `AUDIO_DEVICE_LOST`).
    - **`AUDIO-22`:** In `SingStore`, cache successful full SHA-256 verification per `(canonicalPath, length, lastModified)` for the process lifetime; any size/mtime change forces a fresh full SHA-256 (eliminating ~270 ms stall per track open while keeping full first-open cryptographic verification).
  - **Verification:** Unit tests: 3 s slow `outputFactory` with concurrent `SetVolume`, 2 s failing route-switch `open`, and double-open Sing instrumental asserting exactly 1 SHA-256 pass (and 2 when mtime changes).

- [ ] **T9.5 — Worker DSP, Fsync, Idle Wakeup & ONNX Arena Polish (`AUDIO-05`, `AUDIO-14`, `AUDIO-15`, `AUDIO-17`)**
  - **Files:** `PersistentAudioBlocks.kt:77, 117-122`, `BufferedAudioDeck.kt:66`, `AudioWorkerMain.kt:30`, `automix/SongEmbedding.kt:166-169, 185-187`, `DesktopDualDeckMixer.kt:1092-1095`
  - **Exact Spec:**
    - **`AUDIO-05`:** Remove per-256-KiB `channel.force(true)` under global `cache.lock` (relying on existing per-block SHA-256 + `ATOMIC_MOVE` so torn writes always fail verification and re-fetch) and sweep orphan `*.tmp` files on startup.
    - **`AUDIO-14`:** Replace `Thread.sleep(2)` in `BufferedAudioDeck` and `poll(10 ms)` in `AudioWorkerMain` with monitor wait/notify signalled by `readInto`/close/submit (~790 idle wakeups/s → ~0/s).
    - **`AUDIO-15`:** (If YAMNet kept per G5a) route `DesktopYamnetRunner` through `desktopCpuOrtSession(env, 2)` (disabling ONNX CPU arena and closing `SessionOptions`) and share one runner per process.
    - **`AUDIO-17`:** Compute crossfade `cos`/`sin` gains once per frame outside the channel loop (or 1,024-entry LUT), verified to `1e-6` float parity.
  - **Verification:** Unit tests for block kill-mid-write SHA-256 recovery, crossfade `1e-6` parity, and headless worker JFR (30 s paused `jdk.ThreadSleep` count).

- [ ] **T9.6 — Live Station Sound-Only Default, Live Edge (`seekToLive`) & SABR Look-Ahead (`0.50.0 Phase 1.4`, `AUDIO-23`, `G6a`)**
  - **Files:** `DesktopProvider.kt:110-122, 343-348`, `StreamHints.kt:24-28`, `AudioContract.kt`, `DesktopAudioRuntime.kt`, live HLS reader
  - **Exact Spec:**
    - **`0.50.0 Phase 1.4` (`e1107291`, `4ff77aad`, `fb718116`):** Port `LiveSound` / `YouTubeHlsManifest` live-edge rules so live stations start at live edge (not `position 0`), track DVR window + `behindLiveMs`, support `AudioCommand.SeekToLive`, default signed-in stations to audio-only (remembering 403 refusal for 7 days), and pick lowest-overhead stream signed out.
    - **`AUDIO-23` (if G6a = Yes):** Cache resolved signed-out SABR stream parameters (with expiry, in-memory only, account-scoped) to recreate one-shot bootstrap on open without a second `/player` call, and optionally persist completed SABR streams through `PersistentAudioBlocks`.
  - **Verification:** Unit tests for HLS live-edge start, 7-day 403 refusal memory, `SeekToLive`, and `:desktop:probeDesktopProvider` signed out (1 lookup instead of 2).

---

### Track 10 — Packaging, Shrinking, ProGuard `7.8.0` & Model Policy (`License/SBOM` + `D13`)
**Owner Gates:** `License/SBOM` for all tasks; **G5b** for `T10.5`. Runs **before** Track 11's final 8-hour soak so the soak tests the exact shrunk worker JAR.

- [ ] **T10.1 — Exclude Unused Material JARs & Deduplicate 5 Compose/Lifecycle Artifact Pairs (`SIZE-05`)**
  - **Files:** `desktop/build.gradle.kts:28`, `docs/desktop/sbom.md`
  - **Exact Spec:** Exclude `org.jetbrains.compose.material:material-desktop` (1.41 MiB), `material-ripple-desktop` (77 KB), and `ui-tooling-preview` (28 KB) from `runtimeClasspath`; force single aligned versions via `resolutionStrategy` across the 5 duplicate pairs (`runtime-desktop`, `savedstate-compose`, `lifecycle-runtime-compose`, `navigationevent-compose`, `runtime-saveable`).
  - **Verification:** `:desktop:renderGallery`, `:desktop:auditSweep`, `:desktop:test`, `:desktop:verifyProviderJvm`, JAR inventory check after `createDistributable`.

- [ ] **T10.2 — Strip 4 Build-Time `runtime/` Leftovers (`SIZE-06`)**
  - **Files:** `desktop/build.gradle.kts:497-611`
  - **Exact Spec:** In `createDistributable.doLast` (strictly **after** CDS archive generation), delete `runtime/lib/jvm.lib`, `runtime/lib/jrt-fs.jar`, `runtime/lib/classlist`, and `runtime/bin/splashscreen.dll` (-1.60 MB). Preserve `runtime/legal/` and all 7 verified `jlink` modules.
  - **Verification:** `:desktop:test`, headless launcher identity check, `python scripts/desktop/audit-phase1-package.py`.

- [ ] **T10.3 — Pre-Extract `jnidispatch.dll` Into `app/native` (`BOOT-09`)**
  - **Files:** `desktop/build.gradle.kts:547-606`, `scripts/desktop/audit-phase1-package.py:50-52`, `docs/desktop/sbom.md`
  - **Exact Spec:** Extract `com/sun/jna/win32-x86-64/jnidispatch.dll` into `app/native/jnidispatch.dll`, add `java-options=-Djna.boot.library.path=$APPDIR/native` to both `Riff.cfg` and `RiffAudioWorker.cfg`, and update `audit-phase1-package.py`'s exact native-DLL set assertion + `sbom.md`.
  - **Verification:** Verify zero `%TEMP%\jna*` extraction when running headless `Riff.exe --desktop-build-identity` + `python scripts/desktop/audit-phase1-package.py`.

- [ ] **T10.4 — Strip Unused `icudata` From Packaged `icu4j-78.3.jar` (`SIZE-03`)**
  - **Files:** `desktop/build.gradle.kts:534-580`, `docs/desktop/sbom.md`
  - **Exact Spec:** Extend existing `stripJarEntries` in `createDistributable.doLast` to filter `icu4j-78.3-*.jar`: keep all `.class` files + `translit/**` + `.nrm` normalization tables + `uprops.icu` + root/pool bundles required by `Transliterator.getInstance("Any-Latin; Latin-ASCII")`; drop `coll/`, `brkitr/`, `zone*`, `curr/`, `unit/`, `cjdict.dict`, `unames.icu` (**~8–10 MiB saved**). Retain `licenses/ICU4J-78.3-LICENSE.txt` unchanged.
  - **Verification:** Run `DesktopLyricsRomanizeParityTest` + a multi-script (Japanese, Korean, Chinese, Cyrillic, Arabic, Greek, Hindi, Thai) `Transliterator` matrix against the **stripped packaged JAR**.

- [ ] **T10.5 — Apply Owner Model Packaging Decision (`SIZE-04`, `G5b`)**
  - **Files:** `desktop/build.gradle.kts:787-795, 950-960`, `audio/SingModel.kt` (if on-demand/quantized), `docs/desktop/sbom.md`, `docs/privacy.md`
  - **Exact Spec:**
    - If **G5b = (i) Keep Spleeter bundled (D13)**: no change to `spleeter-2stems.onnx` (74.97 MiB) or `beat-this-small0-int8.onnx` (4.44 MiB); verify exact SHA-256 assertions remain green.
    - If **G5b = (ii) On-demand download**: remove `copyDesktopSingModel` from `desktop-*.jar` (-74.97 MiB image / ~52 MiB MSI), download into `DesktopPaths.root/models/spleeter-2stems.onnx` on first Sing toggle with mandatory SHA-256 `6fab07d7...` verification, explicit UI progress/offline state, and Storage Settings clear action.
    - If **G5b = (iii) Quantize Spleeter**: land only after owner A/B separation approval on `:desktop:singBenchmark` & `:desktop:singPipelineProbe`.
  - **Verification:** `:desktop:singBenchmark`, `:desktop:singPipelineProbe`, `:desktop:automixAnalysisAcceptance`, `python scripts/desktop/audit-phase1-package.py`.

- [ ] **T10.6 — Enable Compose Desktop ProGuard `7.8.0` Release Distribution (`SIZE-02`, `SIZE-07`)**
  - **Files:** `desktop/build.gradle.kts:210-345, 497-611`, new `desktop/proguard-rules.pro`, `docs/desktop/sbom.md`
  - **Exact Spec:**
    - Configure `compose.desktop.application.buildTypes.release.proguard { isEnabled.set(true); version.set("7.8.0"); obfuscate.set(false); optimize.set(true); joinOutputJars.set(true) }` with explicit keep rules in `desktop/proguard-rules.pro` for: `MainKt`, `AudioWorkerMain`, JNA interfaces/structures, ONNX Runtime JNI (`ai.onnxruntime.**`), `org.sqlite.**`, SQLDelight drivers/queries, `kotlinx.serialization` serializers, Ktor CIO/WebSockets/service loaders, ICU4J `Transliterator`, Kyant Backdrop, and `META-INF/licenses/**`.
    - Wire `createReleaseDistributable` through the same native copy / `.cfg` / `RiffAudioWorker` post-processing as `createDistributable`, and point `packageRiffMsi` / `packageRiffDeb` at `compose/binaries/main-release/app/Riff` (keeping unshrunk `createDistributable` intact as instant rollback).
    - Do **not** alter WiX `<Media>` compression (`SIZE-07`); re-measure `Riff-0.50.0.msi` directly.
  - **Verification:** Run full `:desktop:test`, `:desktop:renderGallery`, `:desktop:auditSweep`, `:desktop:nativeAudioTest`, `:desktop:nativeBackgroundTest`, `:desktop:probeDesktopProvider`, headless `Riff.exe --desktop-build-identity` + `RiffAudioWorker.exe` handshake against the **shrunk** `main-release` image.

---

### Track 11 — Update Pop-up, Polish, Docs, Version `0.50.0`, Final 8-Hour Soak & Release Sign-Off
**Owner Gates:** **G4** for `T11.1`; **Audio Worker Soak** for `T11.4`; **Owner Screen/Listening Checks** for `T11.6`.

- [ ] **T11.1 — Home Update Pop-up (`0.50.0 Phase 9.1`, `G4`)**
  - **Files:** `desktop/src/main/kotlin/com/musicglass/desktop/ui/UpdateNotice.kt`
  - **Exact Spec:** Port frosted Home `UpdatePrompt` (`Update`, `Later`, `Skip this version`, shown once Home is unobstructed) wired per Gate G4 (dormant behind `UpdateNoticePolicy.ENABLED_BY_DEFAULT = false` until Task 11.9, or passive GitHub release-link mode).
  - **Verification:** Unit tests for `Later` / `Skip this version` persistence and unobstructed-Home gating; `:desktop:renderGallery`.

- [ ] **T11.2 — Optional Native Windows Tray / MiniPlayer Visual Refresh (`0.50.0 Phase 9.2`)**
  - **Files:** `desktop/src/main/kotlin/com/musicglass/desktop/os/RiffTrayWindow.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/MiniPlayer.kt`
  - **Exact Spec:** Apply the new two-tone output icon (`T4.2`) and optional Up Next / Speed Dial peek to mirror mobile `0.50.0`'s widget visual refresh natively on Windows without breaking `UI-08`/`UI-11` optimizations.
  - **Verification:** `:desktop:test --tests "*MiniPlayerTest"`, `:desktop:renderGallery`, `:desktop:auditSweep`.

- [ ] **T11.3 — Bump Version to `0.50.0` & Update All Release Documentation (`0.50.0 Phase 9.3`)**
  - **Files:** `desktop/build.gradle.kts:88`, `docs/desktop/parity-register.md`, `docs/desktop/ported-files.json`, `docs/desktop/sbom.md`, `docs/privacy.md`, `NOTICE.md`, `desktop/src/main/resources/whats-new.md`, `CHANGELOG.md`
  - **Exact Spec:** Set `riffDesktopVersion = "0.50.0"`; regenerate `docs/desktop/sbom.md` from the final `main-release` image (every JAR, native DLL, model, and font SHA-256); update `parity-register.md`, `ported-files.json`, `privacy.md`, `whats-new.md`, and `CHANGELOG.md`.
  - **Verification:** `python scripts/desktop/audit-phase1-package.py`, `python scripts/desktop/audit-package.py`, `:desktop:test` (asserts `riff.test.desktopVersion == "0.50.0"`).

- [ ] **T11.4 — Single Coordinated 8-Hour Audio Worker Soak (Machine Alone)**
  - **Action:** Stage from the final Track 8 + Track 9 + Track 10 artifacts via `.\gradlew.bat -PriffDesktop=true --offline :desktop:stageSoakRuntime` and run the 8-hour `PhaseThreeSoak` (`28800` s, `--queue-edits --blends`) with zero other load on the machine.
  - **Pass Criteria:** 0 crashes, 0 deadlocks, 0 `WORKER_LOST`, flat native memory (<500 MB private, zero ONNX arena leak), 0 orphan `scratch-*`/`.lease` files on clean shutdown.

- [ ] **T11.5 — Full Headless Release Verification Gate**
  - **Commands (all must exit 0):**
    1. `.\gradlew.bat -PriffDesktop=true --offline :desktop:test :desktop-data:test :riff-sync:test :desktop:verifyProviderJvm`
    2. `.\gradlew.bat -PriffDesktop=true --offline :desktop:largeLibraryTimingTest :desktop:lyricsSearchTimingTest :desktop:preparedNextTimingTest :desktop-data:libraryTableLoadAcceptance :desktop-data:encoreLoadAcceptance`
    3. `.\gradlew.bat -PriffDesktop=true --offline :desktop:nativeAudioTest :desktop:nativeCodecTest :desktop:nativeBackgroundTest`
    4. `.\gradlew.bat -PriffDesktop=true --offline :desktop:renderGallery :desktop:auditSweep :desktop:auditWalk`
    5. `.\gradlew.bat -PriffDesktop=true --offline :desktop:packageRiffMsi`
    6. `python scripts/desktop/audit-phase1-package.py` and `python -I scripts/desktop/audit-package.py`
    7. `python scripts/quality/verify.py --lane pr`
  - **Pass Criteria:** All suites green; compare final image/MSI sizes and timing numbers against `T0.1` baselines.

- [ ] **T11.6 — Owner-Held Screen, Listening & Clean-Machine Acceptance (DO NOT RUN UNDER SCREEN HOLD)**
  - Wait for explicit owner go-ahead to lift the screen hold:
    - `Riff.exe --smoke-test` (`BOOT-01`/`BOOT-07` elapsed time + wave/dissolve animation check)
    - Owner screen walk of `0.50.0` pages (Living Backdrop, Queue, Artist/See all, Home/Search/Library, Radio Building, Podcasts Film Stage, Encore Heap, Theater Watch if G1=A1/A2)
    - Owner listening check (Night Mode / Vocal Clarity / Spatial Audio `AUDIO-13`, live station `Go live`, Automix blends, Sing)
    - Clean-machine MSI install on Windows 10 22H2 and Windows 11 (`D40`), plus signed-in account-switch verification (`AUDIO-08`).

---

## 5. 100% Coverage Audit Map (Zero Dropped Items)

Every single one of the **86 verified audit findings** and every **`0.50.0` parity item** is explicitly accounted for:

| Source Group | IDs / Items | Assigned Track & Task(s) |
|---|---|---|
| **Audit — Bootstrap (`BOOT-01..12`)** | `01`→T1.1 · `02`→T1.2 · `03`→T1.3 · `04`→T1.2 · `05`→T9.1 · `06`→T1.3+T9.1 · `07`→T0.4 · `08`→T2.5 · `09`→T10.3 · `10`→T4.1 · `11`→T0.3 · `12`→T0.4 | Tracks 0, 1, 2, 4, 9, 10 |
| **Audit — Size & Compliance (`SIZE-01..07`, `NEW-01`)** | `01`→T8.1 · `02`→T10.6 · `03`→T10.4 · `04`(+`AUDIO-16`)→T0.2+T10.5 · `05`→T10.1 · `06`→T10.2 · `07`→T10.6 · `NEW-01`→T0.2 | Tracks 0, 8, 10 |
| **Audit — Audio & Native (`AUDIO-01..24`)** | `01`→T1.4 · `02`→T1.4 · `03`→T9.4 · `04`→T1.4 · `05`→T9.5 · `06`→T9.2 · `07`→T9.2 · `08`(+`HOST-04`)→T9.3 · `09`→T9.2 · `10`→T9.2 · `11`→T9.4 · `12`→T9.2 · `13`→T9.1 · `14`→T9.5 · `15`→T9.5 · `16`→T0.2/T10.5 · `17`→T9.5 · `18`→T8.2 · `19`→T8.2 · `20`→T8.2 · `21`→T9.2 · `22`→T9.4 · `23`→T9.6 · `24`→T9.2 | Tracks 0, 1, 8, 9, 10 |
| **Audit — UI & Glass (`UI-01..20`)** | `01`→T3.1 · `02`(+`03`)→T3.2 · `04`→T3.1 · `05`→T3.2 · `06`→T3.3 · `07`→T3.1 · `08`→T3.3 · `09`→T5.1 · `10`→T5.1 · `11`→T3.1 · `12`→T3.4 · `13`→T3.2 · `14`→T3.5 · `15`→T3.5 · `16`→T3.3 · `17`→T3.4 · `18`→T3.1 · `19`→T3.5 · `20`→T3.1 | Tracks 3, 5 |
| **Audit — Data, Net & Host (`DATA-01..09`, `NET-01..08`, `HOST-01..09`)** | `DATA-01`→T2.1 · `02`(+`04`)→T2.2 · `03`→T2.2 · `05`→T2.4 · `06`→T2.3 · `07`→T2.3 · `08`→T2.1 · `09`→T2.2 · `NET-01`→T2.4 · `02`→T2.4 · `03`→T2.4 · `04`→T1.5 · `05`→T2.5 · `06`→T2.4 · `07`→T2.4 · `08`→T2.3 · `HOST-01`→T2.4 · `02`→T2.3 · `03`→T2.5 · `04`→T9.3 · `05`→T2.5 · `06`→T2.5 · `07`→T2.5 · `08`→T8.4 · `09`→T2.5 | Tracks 1, 2, 8, 9 |
| **`0.50.0` Parity Phases `0..9`** | Ph0→T0.1 · Ph1.1–1.3→T1.6 · Ph1.4→T9.6 · Ph1.5→T3.4 · Ph1.6→T3.5 · Ph2.1→T4.1 · Ph2.2→T4.2+T8.3 · Ph2.3→T4.3 · Ph2.4→T4.4 · Ph3.1→T5.1 · Ph3.2→T5.2 · Ph4→T6.1 · Ph5.1→T6.2 · Ph5.2→T6.3 · Ph5.3→T6.4 · Ph6.1→T6.5 · Ph6.2–6.3→T6.6 · Ph7.1→T7.1 · Ph7.2→T7.2 · Ph7.3→T7.3 · Ph8→T7.4 · Ph9.1→T11.1 · Ph9.2→T11.2 · Ph9.3→T11.3 · Ph9.4→T11.4–11.6 | Tracks 0–11 |

---

## 6. Headless Profiling & Verification Quick Reference

```powershell
# Mandatory environment setup (Windows, screen hold respected)
$env:JAVA_HOME = "C:\Volume D\Riff\.toolchain\jdk-21.0.12.1+1"
$env:GRADLE_USER_HOME = "C:\Volume D\Riff\.toolchain\gradle-user-home"
$env:JAVA_TOOL_OPTIONS = "-Djava.awt.headless=true"

# Fast unit + provider gate
python scripts/quality/verify.py --lane desktop

# Full PR gate (before calling any release stage done)
python scripts/quality/verify.py --lane pr

# Headless timing & benchmark probes
.\gradlew.bat -PriffDesktop=true --offline :desktop:probeDesktopStartup -PstartupProbeRuns=5 -PstartupProbeCases=phase6
.\gradlew.bat -PriffDesktop=true --offline :desktop:probeDesktopProvider
.\gradlew.bat -PriffDesktop=true --offline :desktop:largeLibraryTimingTest :desktop:lyricsSearchTimingTest :desktop:preparedNextTimingTest
.\gradlew.bat -PriffDesktop=true --offline :desktop-data:libraryTableLoadAcceptance :desktop-data:fullTextTimingTest :desktop-data:encoreLoadAcceptance
.\gradlew.bat -PriffDesktop=true --offline :desktop:singBenchmark :desktop:singPipelineProbe :desktop:automixAnalysisAcceptance :desktop:transitionAnalysisProbe

# Headless native & offscreen UI audits
.\gradlew.bat -PriffDesktop=true --offline :desktop:nativeAudioTest :desktop:nativeCodecTest :desktop:nativeBackgroundTest
.\gradlew.bat -PriffDesktop=true --offline :desktop:renderGallery :desktop:auditSweep :desktop:auditWalk

# Package, CDS & Worker JFR verification (no visible window)
python scripts/desktop/audit-phase1-package.py
python -I scripts/desktop/audit-package.py
$env:JDK_JAVA_OPTIONS = "-Xlog:cds=info"; & "desktop\build\compose\binaries\main\app\Riff\Riff.exe" --desktop-build-identity
$env:JDK_JAVA_OPTIONS = "-XX:StartFlightRecording=filename=$env:TEMP\riff-worker.jfr,settings=profile"; & "desktop\build\compose\binaries\main\app\Riff\RiffAudioWorker.exe" --data-dir "$env:TEMP\riff-jfr"
```
