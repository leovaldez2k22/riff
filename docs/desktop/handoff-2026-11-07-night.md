# Handoff: desktop work, night of 7 November 2026

Worktree `C:\Volume D\Riff\.claude\worktrees\desktop`, branch `desktop/foundation`. Do not work in the main checkout `C:\Volume D\Riff` (the Android session, branch `android-11`).

The owner asked for work to go on until 90% of the 5-hour usage limit or 4:15 am, whichever came first, and then for this handoff. Work stopped at 87% usage, about 3:50 am, after Task 3.3, because another task wouldn't have fitted in what was left.

## Where things stand

- **Committed tonight** (each with a PLAN.md tick and a "Done" note that records its tests, mutations and lane result):

  | Commit | Task | Lane |
  |---|---|---|
  | `e9f4ab7` | Task 2.12: per-track speed without a reload | 393 tests |
  | `b6ce373` | Task 2.13: separate position saves from queue saves; also a test-rig fix in `AudioEngineContractTest` | 398 tests |
  | `1cf6543` | Task 2.14: no saved-state query per clock anchor | 399 tests |
  | `a29eb9a` | Task 3.1: `PlaybackClock` flow | 402 tests |
  | `0f65803` | Task 3.2: move position readers to the clock | 403 tests |
  | `057eab1` | Task 3.3: stable catalog; also restores two Task 3.1 test reads | 405 tests |

  Every lane result is PASS_LOCAL with none failed or skipped.
- **Not pushed:** the branch is 17 commits ahead of `origin/desktop/foundation`. Every push needs the owner's own yes.
- **Uncommitted on purpose:**
  - `docs/desktop/handover-desktop-phase1.md`, as the owner asked.
  - `docs/desktop/handoff-task-2.12-2026-11-07.md`, the earlier pause handoff. It is stale now, since Task 2.12 is committed, and can be deleted.
  - This file.
- **Nothing is half-done:** the working tree has no uncommitted code.

## Skipped and why

- **Task 2.15 (cold seek):** it needs the native build, network streams and `:desktop:remoteRestartAcceptance`. Its first step is a measurement with those.
- **Task 2.16 (phase exit run):** it needs Native, `:desktop:phaseThreeAcceptance`, a 30-minute soak with the machine alone, and the owner's listening check.
- **Owner's choice:** in Task 2.6 the owner chose to skip native and device runs, so both tasks were left unticked for the owner. Phase 3 was started instead, with Task 3.1. The PLAN.md order puts 2.15 and 2.16 first, so **check that the owner is happy with this order**.

## Next: Task 3.4 (offscreen recomposition tests)

Tasks 3.1 to 3.3 are done; read their "Done" notes in PLAN.md. Three things carry over to Task 3.4.

- **Seek bars:** they still read the position in composition, not in the draw phase. Each of `DesktopDock`, `MiniPlayerContent`, `FocusedPlayerStage` and `InspectorPane` takes `position: State<Long>` and reads it at its top. A tick therefore recomposes those composables, though not the shell. Task 3.4's offscreen tests can measure this, and then the slider and time labels can move into their own small leaves or draw-phase reads.
- **Constructor count:** Task 3.3 counts catalog builds over host ticks, not over Compose recompositions. Task 3.4's tests should count over recompositions too.
- **Test tooling:** the desktop module has no Compose test tooling (only `kotlin("test-junit")`). Offscreen tests may need a new test dependency, such as Compose's UI test or `ImageComposeScene`. **A new dependency needs the owner's approval first.**
- **Screen hold:** no screen check is allowed.

## Things the owner should know

- **Task 2.13 storage:** the session database is now `user_version` 3, with a new `session_position` table. An older desktop build refuses the database, as it already did at version 2.
- **Task 2.13 crash loss:** a crash loses at most about 5 s of position at real speed. The tick writes half a tick early so that the fifth 1 s tick writes, not the sixth.
- **Task 2.13, one mutant survived:** Quit not draining the session writer. The test can't tell, because the final write is usually already running.
- **Task 2.12, untested:** the 20 ms rate-swap crossfade has no audio-sample test.
- **Owed before release:**
  - `:desktop:playbackSpeedAcceptance`
  - Native and acceptance runs for Tasks 2.4 to 3.3
  - the Task 2.16 soak
- **`liveSnapshot` versus `snapshot`:** since Task 3.1, `host.snapshot.playbackPositionMs` is the host's intended or checkpoint position, refreshed by commands. `host.liveSnapshot` adds the clock. Tests that check where the host wants playback to be (after a seek, a reload or Quit) must read `snapshot`; tests that wait for time to pass read `liveSnapshot` or `host.clock`.
- **Test-rig fix in `AudioEngineContractTest`:** the prepared-Next timing test failed once at 169 ms against its 100 ms bound. It was not an engine regression. The fake output slept 2 ms per write during pre-roll, and in full runs on Windows those sleeps lasted about 15 ms. It now paces only while playing; see the Task 2.13 note.
- **Still open from Tasks 2.10 and 2.11:**
  - **Needs the owner's decision:** removing the playing entry moves to the first entry of the queue, not the next one.
  - A seek sent before the host has taken in a track change uses the previous track's length.
  - The engine keeps prepared sources for entries a patch removed.

## How to run things

- **Environment:** `JAVA_HOME="/c/Volume D/Riff/.toolchain/jdk-21.0.12.1+1"`, `GRADLE_USER_HOME="/c/Volume D/Riff/.toolchain/gradle-user-home"`.
- **Focused tests:** `./gradlew.bat -PriffDesktop=true --offline :desktop:test --rerun --tests '*Class'`. Use `--rerun`, because Gradle skips up-to-date test tasks.
- **Lane:** `python scripts/quality/verify.py --lane desktop --offline`. The result is in the newest `artifacts/quality/lanes/desktop-*/lane-summary.md`.
- **Mutation scripts:** call `gradlew.bat` by absolute path, run a baseline first, and confirm from the JUnit XML that the test ran and failed. Write them with the Write tool, not Bash heredocs.
- **Line-ending warnings:** a commit after `sed -i` prints many "LF will be replaced by CRLF" warnings. They are only notices: `core.autocrlf` is true and the files are LF.
