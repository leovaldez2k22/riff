# Riff Desktop Overnight Execution Plan — 23 November 2026 (7 hours, until 08:00)

Prepared 23 November 2026 at 00:25 (+05:30) against `desktop/foundation` HEAD `88b3416a` in `C:\Volume D\Riff\.claude\worktrees\desktop`.

## Mission & Clock Rule

You have **~7 hours, until 08:00 local time (+05:30)**, to advance the desktop plan (`PLAN.md`) as far as possible **headlessly**, with real tests and clean local commits.

**Mandatory Keep-Going Rule (Do Not Stop Early):**
- Check the local clock (`Get-Date -Format "HH:mm"`) after every stage and after every check run.
- **If the clock is before 07:45 and your current checks pass, DO NOT STOP.** Immediately continue to the next stage, then into the **Overflow Backlog (Stage 5)**, and if that also finishes before **07:45**, continue running the **Deep Continuous Verification & Defect-Hunting Loop (Stage 6)** until **07:45**.
- **Hard cut at 05:30:** whatever in Stages 1–3 is unfinished, start Stage 4 by 05:30. Record the unfinished items in the night report and continue them in Stage 5 time if the gate is green.
- At **07:45**, stop starting new changes and run **Stage 7 (Final Verification & Morning Report)** so everything finishes cleanly by **08:00**.
- Never idle, never sleep-loop, and never pad commits with meaningless churn—every loop pass must run real verification, expand real coverage, or fix a real defect with a regression test.

---

## Hard Boundaries (Non-Negotiable)

1. **Workspace isolation:** Work **only** inside `C:\Volume D\Riff\.claude\worktrees\desktop` on branch `desktop/foundation`. Never edit `C:\Volume D\Riff` (the phone checkout), never edit `app/`, never touch ADB or any connected phone.
2. **Phone-0.40.0 exclusion:** Do **NOT** work on anything waiting for phone 0.40.0 to finish:
   - No Phase 14 (Wi-Fi sync, Tasks 14.1–14.12).
   - No Phase 13 Automix overhaul port (`AnalysisAhead`, `EnvelopeMeasures`, `SongStructure`, `TransitionChoice`, `BeatTracker` 0.40.0).
   - No Phase 13 cache reduction port.
   - No phone `M1` / `M3` ports.
3. **No Phase 10 `:riff-core` extraction:** `:riff-core` is deferred until after 0.40.0 (D10). Auditing `Phase 10` parity rows against `app/` (read-only) is allowed; modifying `:app` is not.
4. **Screen hold:** Never launch, show, focus, or automate a visible desktop/AWT/Compose/WebView2 window. Offscreen rendering (`ImageComposeScene`, `:desktop:renderGallery`, `:desktop:auditSweep`, `:desktop:auditWalk`) is allowed and encouraged.
5. **Listening / native-audio hold (R1.13):** Never run `nativeAudioTest`, `nativeBackgroundTest`, `canonicalEqualizerAcceptance`, `downloadPlaybackAcceptance`, `episodeSpeedAcceptance`, `phaseThreeAcceptance`, `automixRecordedTest`, or any command that opens WASAPI/speakers. Decode-only `:desktop:nativeCodecTest` (no audio output) is allowed.
6. **Account / network / install holds:**
   - No real-account sign-in, reads, writes, or credentials. Fake providers and local fixtures only.
   - No new third-party dependencies or external network hosts (Rule 3).
   - Never install an MSI on this host. Keep automatic updates **disabled by default** until clean-VM proof.
   - Never push, publish, or open a PR. Make small, verified **local commits** on `desktop/foundation` only.
7. **Phone-night coexistence (STRICT):** The laptop is running phone night (`artifacts/device/night-2026-11-22/night.sh`) in parallel until ~06:30–07:00.
   - **Never run `.\gradlew.bat --stop`:** Both checkouts share `GRADLE_USER_HOME` (`.toolchain\gradle-user-home`), and `kyant-bench` runs Gradle during phone night. Stopping daemons kills phone night's Gradle build mid-run.
   - **Never run broad process kills** (`taskkill` / `Stop-Process` by image name on `java.exe`, `python.exe`, `bash.exe`, or `adb.exe`): phone night keeps background `bash` (`guard_start`), `adb logcat`, and `python` (`serve_songs.py` on port `8765`) alive. Only terminate a specific child PID that you yourself spawned.
   - **02:25–03:20 (phone `kyant-bench`; moved from 01:45–02:40 in phone night's final timetable):** don't run the full desktop lane, `createDistributable`, `packageRiffMsi`, `auditSweep`/`auditWalk` or the Stage 6 Pass C reruns in this window; do focused tests and source audits instead, so the phone timetable doesn't slip.
   - **Never bind port `8765`** (used by `serve_songs.py` + `adb reverse` during `longrun`). Always use ephemeral port `0` in desktop tests.
   - **Cap desktop Gradle parallelism** with `-Dorg.gradle.workers.max=2` so RAM/disk stay comfortable alongside `serve_songs.py` and `kyant-bench`.
   - Do **not** run machine-alone timing benchmarks or soaks (`PhaseThreeSoak`, `largeLibraryTimingTest`, `lyricsSearchTimingTest`, `preparedNextTimingTest`, `encoreLoadAcceptance`). If a load-sensitive test flakes inside the full lane, rerun that single test once in isolation, record both observations in the night report, and never weaken assertions.
8. **Desktop UI edits (owner, 19 November):** only Claude edits the desktop UI, screen by screen, with the owner's approval of each. If you are not Claude, make no visual or layout changes at all. Even for Claude, tonight allows only Stage 5B; restyles and route removals wait for the owner.
9. **No fake success:** Never tick an owner-held acceptance box in `PLAN.md`. Never mark a parity row `adapted` or `not applicable` without reading the actual Android 0.30.0 source file in this worktree's `app/` and verifying the desktop code and tests. Never claim VM, screen, or listening acceptance from headless evidence.

---

## Toolchain Setup

Before running Gradle or Python commands in a shell session:
- `JAVA_HOME`: main checkout's `.toolchain\jdk-21*` (system JDK is 20 and cannot build desktop).
- `GRADLE_USER_HOME`: main checkout's `.toolchain\gradle-user-home`.
- Always pass `-PriffDesktop=true --offline` to Gradle.
- Zig C++20 toolchain (for `native/riff-update/`): Zig 0.15.2 under `.toolchain` (`x86_64-windows-gnu`, `-std=c++20`, `-lbcrypt`).
- Desktop quality lane: `python scripts/quality/verify.py --lane desktop` (automatically resolves `.toolchain` from the main checkout).

---

## Stage 0 — Preflight & Live Night Report (00:25–00:40)

1. Commit this plan file (`docs/desktop/night-plan-2026-11-23.md`) as the night's first local commit, then verify `git status` is clean on `desktop/foundation` (base `88b3416a`).
2. Record exact baseline counts:
   - `python scripts/desktop/parity-register.py --coverage-only`
   - `python scripts/desktop/drift-report.py`
3. Create `docs/desktop/night-report-2026-11-23.md` with start timestamp, baseline counts, and a running stage table updated after every commit.

---

## Stage 1 — Task 6.17: 0.30.0 Parity Register Source Audits (~1.5–2.0 h)

Work in focused commits. For every file audited: read the Android 0.30.0 file in `app/`, compare against desktop's implementation and tests, fix any concrete headless bug/gap with a failing-first test, update `docs/desktop/parity-register.md` (and `docs/desktop/ported-files.json` where applicable), and verify with focused tests.

### 1A. Already-built features & pending Kyant rows
- Audit and close if verified:
  - `app/src/plus/java/com/musicglass/personal/Appearance.kt` & `AppearancePage.kt` (Task 12.19 already built).
  - `app/src/plus/java/com/musicglass/personal/PlayerStatsLine.kt` & `PlusStatsUi.kt` (Task 6.16 vs `DiagnosticsStage` / player stats).
  - `app/src/main/java/com/musicglass/personal/SettingsSound.kt` (reconcile against R2.21, R2.29, R3.2/R3.4, R2.14).
  - **Not tonight:** the 8 pending Kyant rows and the 4 Automix rows in the 0.40.0 table. Their Android sources (`RiffKyant*`, `RiffLiquid*`) are 0.40.0 phone work on `kyant-phase6`, awaiting the owner's review, and are not in this worktree's `app/`, so rule 9 cannot be met. Leave all 12 rows untouched.

### 1B. Phase 9 & local-transfer rows
- Audit and reconcile against Steps 16–20 and D24/D25/D26:
  - `AccountProfile.kt`, `AccountSession.kt`, `ProviderSessionManager.kt`, `ProviderCatalogRepository.kt`, `ProviderContracts.kt`, `ProviderLibraryRepository.kt`, `YouTubeMusicProvider.kt`, `LocalDataModel.kt`, `LocalDataTransfer.kt`.
- Close every row whose 0.30.0 desktop scope is completely implemented and tested (retaining held real-account/real-file acceptance in `unfinished-acceptance.md`).
- For rows with genuine unbuilt owner-choice features (e.g., saved-accounts list in `AccountScreen`/`SignIn*`, `NotInterested.kt` remote feedback, remote playlist rename/delete/sort in `ProviderLibraryRepository`), **do not invent an owner policy**—narrow the row note to the exact remaining delta and list the exact decision cleanly in `night-report-2026-11-23.md`.

### 1C. Stream-token written audit
- Audit `AndroidStreamTokenProvider.kt` and `AndroidTokenRuntime.kt` against desktop's `WorkerMusicSessions`, `DesktopProvider`, and pinned JVM extractor.
- Document exact equivalence, differences, expiry/wipe/deadline behavior, and any remaining live-account verification in `docs/desktop/signed-in-streams-status.md` and update the two parity rows accordingly.

### 1D. Fourteen non-Automix "Phase 10 source-drift" rows
- **Owner, 23 November 2026:** this read-only audit is allowed tonight. It closes rows only; no `:riff-core` work and no edits to `app/`.
- Audit against Android 0.30.0 (read-only on `app/`, no `:riff-core`):
  `AppContainer`, `BuildIdentity`, `CachedStreamIndex`, `Cancellation`, `CatalogIndex`, `CatalogScreens`, `MainActivity`, `MusicPlaybackService`, `PlayerMorphController`, `PreprocessedPlayerCache`, `QueueCoordinator`, `RiffWidgets`, `ScreenParts`, `Strings`.
- *(Skip `BeatTracker.kt`—reserved for the future 0.40.0 Automix port.)*
- For each file: verify every user-visible behavior or safety invariant either already has a desktop counterpart (cite file + test), is Android-only (`not applicable`), or has a small headless gap that you port with a regression test. Close each verified row.

---

## Stage 2 — Task 6.17: Concrete 0.30.0 Code Gaps (~1.0–1.5 h)

Implement and test with fake providers / unit tests (no live network/account calls):

### 2A. `ProviderCatalog.kt` remaining 0.30.0 gaps
- Search row kind-then-subtitle label (`Q18-094`).
- Collection header song counts and page-by-page counting with the 20,000 liked-songs floor (`Q18-038`).
- `'100 songs · 5 h 42 min'` collection summary with `'so far'` and unlisted songs (`Q18-093`, `Q18-095`).
- Add unit tests matching Android's cases and close the `ProviderCatalog.kt` parity row.

### 2B. `ProviderStreamResolver.kt` remaining 0.30.0 logic (do 2A and 2C first)
- These change real playback requests and cannot be checked live tonight. Keep each change behind fake-provider tests, and mark every one **unverified on a real account** in the night report and in `unfinished-acceptance.md`. Don't change behaviour for a signed-out user beyond what Android 0.30.0 does.
- Port per-account Premium confirmation & Premium hint (`itags 774/141`, `Q18-090`), `streamHints` capabilities (HLS/SABR/bounded-range) + signed-out `VISIONOS_SABR` exclusion, visitor settle before warm-up (`Q18-059`), and the 5-minute re-warm policy.
- Cover every branch with fake-provider unit tests; record live signed-in/signed-out playback verification in `unfinished-acceptance.md` and update the `ProviderStreamResolver.kt` row.

### 2C. Safe sign-in invariant (`SignInFlow.kt`)
- Port any non-policy safety guard from `SignInFlow.kt` that does not require multi-account UI (e.g., `Q18-013` ensuring explicit account change cannot silently finish on a stale cached Google session, if applicable to desktop's single-account flow) with fake-browser tests. Leave saved-account multi-profile UI as an owner decision in the night report.

---

## Stage 3 — Task 11.5 (and 11.4): Native Update Bootstrapper, Health Pipe & Test Wiring (~2.0–2.5 h)

Follow [docs/desktop/native-update-bootstrapper.md](native-update-bootstrapper.md) and `reports/Riff Windows production completion 2026-11-02.md` (F3, F4, Appendix A). **Test keys only. Automatic updates MUST remain disabled by default.**

### 3A. C++ bootstrapper launcher (`native/riff-update/`)
- Extend `activation_pointer` into the full dependency-free C++20 bootstrapper launch resolver:
  - Resolve version and data directories strictly beneath trusted install/data roots.
  - Refuse path traversal, relative escapes, and **any reparse-point hop** along the resolved path.
  - Require a matching digest-checked accepted-install receipt or an active in-progress candidate recorded in the journal; route missing/inconsistent state to helper recovery or `RecoveryRequired`.
  - Build the absolute-path launch specification for `Riff.exe` and its sibling worker from the same version folder, passing the selected data generation cleanly without putting secrets/nonces on command lines.
- Expand `native/riff-update/` standalone Zig 0.15.2 C++20 test suite (`-target x86_64-windows-gnu -std=c++20 -lbcrypt`) covering valid launch resolution, tampered pointer, directory traversal, junction/symlink reparse-point rejection, missing/mismatched receipt, active candidate journal, and recovery fallback. Run and record the exact test output.

### 3B. Local-only named-pipe candidate health channel
- Implement the local-only Windows named-pipe health channel on both the update-helper side (`desktop/src/updateHelper/`) and the candidate app side (`desktop/src/main/.../update/`):
  - Fresh random local pipe name per candidate launch.
  - Explicit current-user SID DACL + `PIPE_REJECT_REMOTE_CLIENTS`.
  - Peer PID + process creation-time verification before issuing the challenge.
  - 32-byte random nonce sent strictly over the pipe (never in argv, env, or logs).
  - Candidate replies with nonce, generated build/ABI, data generation, storage integrity, controller readiness, and UI-loop responsiveness; evaluated by `HealthCheck.judge` with the 30 s window and rollback on mismatch/exit/timeout.
- Add headless integration tests using a spawned disposable child JVM/process (no visible window) verifying: happy-path nonce/PID handshake, wrong-PID rejection, bad-nonce rollback, timeout rollback, and log-scan proving the nonce never appears in command lines or logs.

### 3C. Disabled-by-default client wiring & Task 11.4 disk-full test
- Wire `DesktopUpdateClient` to Task 11.4's transport (`UpdateHttpCollector`, `BoundedArtifactDownloader`, `VerifiedStagingStore`, `WindowsAuthenticodeVerifier`) strictly behind its disabled-by-default feature gate (no live hosts, no auto-check enabled).
- Add a simulated disk-full (`IOException` / `ENOSPC`) unit test for `BoundedArtifactDownloader` proving partial files are cleaned up cleanly.
- Verify the isolated side-by-side WiX fixture (`desktop/packaging/wix/experiments/inspect_side_by_side.py`) and ensure `:desktop:packageRiffMsi` + `InstallerAssociationTest` stay green.
- Update `PLAN.md` Task 11.4/11.5 progress notes and `docs/desktop/native-update-bootstrapper.md` with exact headless receipts and explicit clean-VM holds.

---

## Stage 4 — Core Verification Gate

Run all of the following after Stages 1–3 complete. Fix any failure and re-run until green:

1. `python scripts/quality/verify.py --lane desktop`
2. `python scripts/desktop/parity-register.py --coverage-only`
3. `python scripts/desktop/drift-report.py`
4. Zig C++20 native-update test binary (`native/riff-update/`)
5. `.\gradlew.bat -PriffDesktop=true :desktop:auditSweep :desktop:auditWalk --offline`
6. `python scripts/desktop/audit_layout.py` (check every output report for overlap, clipping, unnamed clickables, or thrown presses)
7. `.\gradlew.bat -PriffDesktop=true :desktop:createDistributable :desktop:packageRiffMsi --offline`
8. `python -I scripts/desktop/audit-phase1-package.py`
9. `.\gradlew.bat -PriffDesktop=true :desktop:test --tests "*InstallerAssociationTest*" --offline`

**Clock check:** Look at `Get-Date -Format "HH:mm"`. **If it is before 07:45, DO NOT STOP — proceed directly to Stage 5.**

---

## Stage 5 — Overflow Backlog (Run While Clock < 07:45)

Work these in order. After each item: commit locally, run its focused tests, and check the clock. Stop starting new items at **07:45**.

### 5A. Missing Phase 4 test suites
- Add `SheetsTest` covering Sleep timer (5–90 min, end of song/queue, N songs, fade, Turn off), Playback speed & pitch controls, M4A conversion warning switch gate, and Sing panel preparation/ready/stop states.
- Expand `NoticeTest` covering 4 s / 6 s with Undo durations, pause-on-hover, newer-notice replacement, Undo cleared on dismiss, and live-region semantics.

### 5B. Remaining shared empty states (Claude only; skip if you are not Claude)
- Migrate the remaining plain text empty states (queue empty line, Library Podcasts/History notes) onto `RiffEmptyState`, verify in `RiffStatesTest` and offscreen gallery renders (`:desktop:renderGallery`).

### 5C. Expand offscreen keyboard, reduced-motion, and accessibility audits
- `KeyboardAndMotionAuditTest` currently walks Home only. Extend it (or add companion offscreen tests) to walk **Library, Search, Collection, Artist, Downloads, Encore, Settings, Account, Import, Blend, and Diagnostics**—asserting Tab/Shift+Tab traversal with zero unnamed/hidden stops, Escape dismissal on popups/dialogs, WCAG AA contrast across all 8 accents and 9 gradients, and pixel-identical reduced-motion loading states.

### 5D and 5E. Removed
- Retiring Discover and restyling Import and Blend are open owner questions (`phase4-questions-for-owner.md`, item 3) and need the owner's screen-by-screen approval. Don't start them.

### 5F. Release-prep & script test hygiene
- Run all quality & desktop Python tests (`scripts/quality/test_desktop_lane.py`, `scripts/quality/test_soak_status.py`, `scripts/desktop/test_drift_report.py`, and `node --test scripts/desktop/sign-update-manifest.test.cjs` if `node` is installed).
- Regenerate `docs/desktop/sbom.md` from `:desktop:createDistributable`, and sync `docs/desktop/capability-matrix.md`, `docs/privacy.md`, and `docs/desktop/release-checklist.md` with tonight's changes.

---

## Stage 6 — Deep Continuous Verification & Defect-Hunting Loop (Run If Stage 5 Finishes Before 07:45)

**If you reach Stage 6 and it is still before 07:45, DO NOT STOP.** Cycle through these deep verification passes in order, fixing any real defect you uncover (with a failing-first regression test and clean commit) until **07:45**:

### Pass A — Multi-size / DPI / Theme Offscreen Audit Sweep
- Expand `:desktop:auditSweep` / `:desktop:auditWalk` coverage to stress edge viewports (`800×600` minimum size, `960×720` narrow rail, `1440×900`, `1920×1080`, `150%` DPI scale) and modes (`Full`, `Solid`, `Reduced motion`, signed-out vs fake signed-in, empty library vs populated library).
- Run `scripts/desktop/audit_layout.py` on every new capture. Fix any real clipping, overlap, zero-size target, off-screen popup, or unhandled click exception.

### Pass B — Decode-Only Native Codec & Parser/Protocol Boundary Hardening
- Run `:desktop:nativeCodecTest` (decode-only, zero audio output).
- Audit and add boundary/corrupt-input unit tests where coverage is thin:
  - SQLite schema migrations (`1` through current schema) with corrupt/edge rows and interrupted transactions.
  - Backup import/export malformed JSONL, oversized lines, unknown future schemas, Unicode paths.
  - Lyrics XML/TTML/LRC/NetEase/QQ parsers (malformed XML, entity expansion guards, trailing whitespace, overlapping timestamps).
  - Audio IPC protocol (`PhaseOneProtocolSafetyTest`): truncated frames, oversized frames, stale epochs, stale queue revisions, rotated-cookie edge cases (protocol 2.25).
  - Update transport, staging, Authenticode pin mismatch, C++ pointer parser, and named-pipe health protocol edge cases.

### Pass C — Concurrency, Leak & Flake Stress Passes
- Run targeted repeated executions (`--rerun-tasks` or loop of 10 runs) on concurrency-sensitive unit suites (never timing benchmarks):
  - Actor & host shutdown/cancellation tests (`DesktopHost`, `PlaybackController`, `AccountSessionTest`, `MusicCookieRotationTest`).
  - Queue patching & worker-restart replay tests (`HostQueueEditTest`, `AudioRecovery*`).
  - Cache lease & download failure/recovery tests (`DownloadExportLeaseTest`). Not `DownloadIntegrationTest`: it needs the native audio library and runs under `nativeBackgroundTest` (rule 5).
  - Kyant backdrop & popup reader-count leak tests (`RiffGlassKitTest`, `RiffGlassPopupTest`, `LiquidControlsTest`).
- If any real race, deadlock, or resource leak reproduces, diagnose root cause, fix it cleanly without weakening assertions, and re-run 10× to confirm.

### Pass D — Cross-Document Integrity Audit
- Verify every count, file path, commit hash, and held gate is consistent across:
  - `PLAN.md`
  - `docs/desktop/parity-register.md`
  - `docs/desktop/ported-files.json`
  - `docs/desktop/unfinished-acceptance.md`
  - `docs/desktop/release-checklist.md`
  - `docs/desktop/capability-matrix.md`
  - `docs/desktop/sbom.md`
  - `docs/desktop/native-update-bootstrapper.md`
- Fix any discrepancy and re-run `parity-register.py --coverage-only` and `drift-report.py`.

### Pass E — Additional Targeted Verification (If Still Before 07:45)
- Check `git log` for tonight's commits and perform an adversarial code review of every file touched tonight (error handling, thread affinity per `PLAN.md` §1.3, cancellation safety, DPAPI/secret redaction in logs, design/motion lint compliance).
- Add regression tests for any edge case discovered during self-review, fix any bug found, and re-run affected suites.

---

## Stage 7 — Final Clean Sweep & Morning Report (07:45–08:00)

At **07:45**, stop starting new features/edits (only fix a break if the final sweep catches one):

1. Run the final verification suite on HEAD:
   - `python scripts/quality/verify.py --lane desktop`
   - `python scripts/desktop/parity-register.py --coverage-only`
   - `python scripts/desktop/drift-report.py`
   - Zig C++20 native-update tests
   - `.\gradlew.bat -PriffDesktop=true :desktop:auditSweep :desktop:auditWalk --offline` + `python scripts/desktop/audit_layout.py`
   - `.\gradlew.bat -PriffDesktop=true :desktop:createDistributable :desktop:packageRiffMsi --offline` + `python -I scripts/desktop/audit-phase1-package.py`
2. Verify `git status` is clean, no child processes you spawned are still running (do **not** run `.\gradlew.bat --stop` or kill global `java`/`python`/`bash`/`adb` processes in case phone night is still active), and **nothing was pushed**.
3. Finalize `docs/desktop/night-report-2026-11-23.md` with:
   - Start time, end time, and commit list (`88b3416a..HEAD`).
   - Parity register delta (starting `to do` count → ending `to do` count, with exact breakdown of what closed and what remains).
   - Exact receipts for every check run (pass/fail/skip counts, any isolated flake reruns).
   - Defects found and fixed during Stage 6.
   - Short bulleted list of open owner decisions (e.g., multi-account saved-accounts UI, `NotInterested` remote feedback / extra remote playlist writes) and held physical/VM/listening gates.
