# Handoff: first-visit lag and start-up time, Riff for Windows (11 December 2026, evening)

Stopped early at the owner's request. The full findings, tables and how to repeat every measurement are in
[perf-profile-2026-12-11.md](perf-profile-2026-12-11.md), section "First visits and the start-up path (evening, 11 December 2026)".
This note says what state the work is in and what is left.

## State

- Worktree `C:\Volume D\Riff-desktop`, branch `desktop/redesign-v2-impl` (HEAD 7f607f23, from another session).
- **Nothing is committed.** My changes are in the working tree only. Another session works in this worktree at the same time:
  commit only the files listed below, and never stage `desktop/src/test/kotlin/com/musicglass/desktop/SettleProbeScratch.kt` (theirs).
- Nothing pushed, no visible window opened, no account writes, no sound, audio worker and its launcher untouched (so no soak re-run needed).

### My files

Changed:
- `desktop/build.gradle.kts`: `-PriffBench` / `-PriffBenchProfile` pass-through for the measurement tests; in `createDistributable`,
  extracts `sqlitejdbc.dll` to `app/native` and adds to the UI launcher cfg (not the worker's, not acceptance's)
  `-XX:+AutoCreateSharedArchive -XX:SharedArchiveFile=$APPDIR/riff-app.jsa -Driff.cds.archive=... -Dorg.sqlite.lib.path=$APPDIR/native -Dorg.sqlite.lib.name=sqlitejdbc.dll`;
  removes a stale `riff-app.jsa` (+ `.key`) from the image before packaging the MSI.
- `desktop/src/main/kotlin/com/musicglass/desktop/Main.kt`: `StartupTrace` marks across start-up; `PackagedClassArchive.check` before the screen reader bridge.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopHost.kt`: `dispatch` drops commands from the warm-up thread (`ScreenWarmupGate`).
- `desktop/src/main/kotlin/com/musicglass/desktop/host/HostContext.kt`: trace marks; `wifiSync.startIfEnabled()` moved off the host actor
  onto `wifiSyncIo` (it held the actor ~0.6 s+ for the mDNS register), with a re-check that closes it again if the host closed meanwhile.
- `desktop/src/main/kotlin/com/musicglass/desktop/ui/shell/ScreenWarmup.kt`: `warmPages` renders the 10 first-visit-heavy pages
  off-screen on the existing low-priority warm-up thread after the quiet wait; quiet wait no longer gives up on a navigation.
- `desktop/src/test/kotlin/com/musicglass/desktop/ActorNonBlockingTest.kt`: `ScreenWarmup.kt` allowed `runBlocking` count 1 → 2, with reason.
- `docs/desktop/perf-profile-2026-12-11.md`: the report section.

New:
- `desktop/src/main/kotlin/com/musicglass/desktop/StartupTrace.kt` (prints `RIFF_STARTUP_TRACE phase=ms ...` once at shell-ready; `-Driff.startupTrace=true` prints each mark).
- `desktop/src/main/kotlin/com/musicglass/desktop/PackagedClassArchive.kt` (stale-archive guard: JDK 21 keeps a stale dynamic archive forever, so the app deletes it when the jar fingerprint changes).
- `desktop/src/test/kotlin/com/musicglass/desktop/NavigationFirstVisitMeasurement.kt` (`-PriffBench=cold|warm`, writes `desktop/build/nav-bench-<mode>.txt`).
- `desktop/src/test/kotlin/com/musicglass/desktop/StartupPathMeasurement.kt` (`-PriffBench=startup -PriffBenchProfile=<profile dir>`, copies settings + sqlite only, writes `desktop/build/startup-bench.txt`).
- `desktop/src/test/kotlin/com/musicglass/desktop/StartupSpeedPiecesTest.kt` (10 tests).
- this file.

## Results in one line each (headless, machine loaded 70–77 % by other sessions)

- First visits: worst-frame sum over the 10 heavy pages 4,219 ms → 2,118 ms (second visits 2,135 ms, so first now ≈ second);
  Settings 952 → 186 ms, Search 673 → 92, This PC 335 → 166. UI-thread class loading 1,667 → 483 ms. Warm-up costs ~6–8 s on a
  background thread after start-up goes quiet; heap 63 MB at the end (cap 768 MB). Root cause: class loading + first-time
  composition/JIT, not data; same composable counts on both visits.
- Start-up: the window already does not wait for the host (only ≤ ~50 ms, from a real-window JFR); the window-before-host refactor
  was therefore not done. Measured costs: host constructor 0.9–1.4 s (class loading, no single hot spot), actor to initialized
  1.6–1.9 s, D3D device creation ~0.3 s on the UI thread, Wi-Fi mDNS register held the actor ≥ 0.6 s (fixed), sqlite DLL
  extract + compare on the actor (fixed for the packaged app via pre-extraction).
- Packaged AppCDS: verified by hand on the extracted 0.50.0 MSI (run 1 wrote a 3.4 MB `riff-app.jsa`, run 2 loaded app classes from it).

## Verification status

- Desktop lane (`python scripts/quality/verify.py --lane desktop`): compile PASS, provider-jvm PASS, unit FAIL 2 of 2300:
  1. `ActorNonBlockingTest.productionCodeDoesNotUseRunBlocking`: caused by me (new `runBlocking` in `warmPages`). **Fixed** (allowlist +
     moved an early exit out of the block); focused re-run PASS.
  2. `SyncBackupsAndSettingsTest.datedBackupSchedulePrunesToDailyWeekAndWeeklyMonthAndRestoresClearedPhone`: `restoreBackup` returned 0,
     expected 4 (line 187). Fails on its own too. None of my changes reach that path (it builds `DesktopWifiSyncController` +
     `SyncBackups` directly). **Proven pre-existing (11 December, later)**: on a clean checkout of 7f607f23 (worktree
     `riff-windows-perf-bottlenecks-9bd3ce`, before these changes were applied there) it fails the same way, `expected:<4> but was:<0>`
     at line 187.
- Focused after the fixes: `ActorNonBlockingTest` 5/5, `StartupSpeedPiecesTest` 10/10, `ScreenWarmupTest` 4/4, `AccountWriteHostTest` 8/8.
  `WifiSyncUiTest` did not run (no class by that exact name; find the right one before re-running).

## Next steps, in order

1. Prove the backup test is pre-existing: run it on clean HEAD (e.g. `git stash` is NOT safe here because of the other session; use a
   temporary `git worktree add --detach <dir> HEAD`, then `gradlew.bat -PriffDesktop=true --offline :desktop:test --tests "com.musicglass.desktop.sync.SyncBackupsAndSettingsTest"`
   with `JAVA_HOME` = `C:\Volume D\Riff\.toolchain\jdk-21.0.12.1+1` and `GRADLE_USER_HOME` = `C:\Volume D\Riff\.toolchain\gradle-user-home`).
   If it fails there too, report it as pre-existing; otherwise investigate.
2. Re-run the desktop lane once, expect only that test (if pre-existing) to fail.
3. Commit my files only (list above), locally, no push.
4. Owner-gated items:
   - ~~One visible launch to read `RIFF_STARTUP_TRACE`~~ **Done** (owner's yes, 11 December, late evening): two dev runs,
     results in perf-profile-2026-12-11.md, "The real window, and the catalog parser". It led to the catalog parser fix.
     Open from it: the start-up overlay's 25 ms frame-step clamp stretches its ~1 s animation to 7.4 s on a loaded machine
     (owner, 12 December: loosened to 100 ms a frame; not yet re-measured in the window).
   - The image build (`:desktop:createDistributable`) fails offline at `:desktop:checkRuntime`: the toolchain Gradle cache lacks
     `gradle-plugin-internal-jdk-version-probe-1.12.2.jar` (only its .pom/.module). Needs one online fetch; then check `app/native/sqlitejdbc.dll`
     and the cfg lines in the built image.
   - Install / upgrade / uninstall test of an MSI with the new cfg (riff-app.jsa is created next to the app at first run; check uninstall
     removes it and never touches the data folder, per the 1 December data-wipe rule).

## Scratch left behind

- `C:\Users\KIIT0001\AppData\Local\Temp\claude\s\379723836797\scratchpad\msix` (extracted 0.50.0 MSI, its `Riff.cfg` edited) and
  `...\scratchpad\headcheck` (unregistered from git, folder still locked by a Gradle daemon). Both can be deleted.
