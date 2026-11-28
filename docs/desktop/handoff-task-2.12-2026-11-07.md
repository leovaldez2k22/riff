# Handoff: desktop Task 2.12, paused mid-task (7 November 2026)

Worktree `C:\Volume D\Riff\.claude\worktrees\desktop`, branch `desktop/foundation`. Do not work in the main checkout `C:\Volume D\Riff` (the Android session, branch `android-11`).

## Where things stand

- **Committed:** Tasks 2.1 to 2.11. The last commit is `ea73d9b` (Task 2.11).
- **Not pushed:** the branch is 11 commits ahead of `origin/desktop/foundation`. Every push needs the owner's own yes.
- **Task 2.12 (per-track speed without a reload):** written, compiling, and its focused tests pass. It is **not committed**, and PLAN.md is not ticked yet.
- **Leave uncommitted:** `docs/desktop/handover-desktop-phase1.md`, as the owner asked. This handoff file is also uncommitted.

## What Task 2.12 changes (uncommitted diff, 9 files)

- **Protocol 2.10** (`riff-audio/2.10`, `MINOR_VERSION = 10`):
  - New command `SetEntryRate(requestId, entryId, rate)`, tag `0x15`.
  - The entry id and rate are checked in `checkedQueueCommand`, on both encode and decode.
  - The runtime calls `mixer.setEntryRate`.
  - A 2.9 client is refused at the handshake.
- **Mixer** (`DesktopDualDeckMixer.kt`, section "PLAN.md Task 2.12"):
  - **The call:** `setEntryRate(id, rate)` returns at once. It stores the rate in `sourceRates`.
    - If `id` is the next deck and no blend has started, the next deck reopens.
    - If `id` is the playing deck, the swap runs on the mixer's own `RiffRateSwap` thread.
    - It is not a worker long operation, because one of those would cancel an in-flight load or select.
  - **The swap** (`swapRate`): a new deck opens ahead of the playing position, by about attempt × 250 ms of playback, or exactly at it when paused. The mixer then polls `installRate` until the old deck reaches that point.
  - **The install** (`installRate`):
    - drops the frames the old deck overshot from the new one;
    - fades the old deck out through `fadingOut` over `RATE_SWAP_FRAMES` = 960 (20 ms) and ramps the new one in;
    - keeps the epoch and the output.
  - **Effect:** spans, and so anchors, carry the new rate from the swap frame.
  - **Retries:** a stage that arrives late is retried up to 5 times. A seek during the wait retries from the new position.
  - **When it doesn't swap:**
    - In the last second of a track, the old speed finishes it.
    - During a started blend, the rate waits for the entry's next open.
  - **Supersede:** a newer call supersedes an unfinished one **for the same entry only** (`rateGenerations`). The first version used one shared counter. The host test caught that, because the host sends one call per entry and the later ones cancelled the swap of the playing entry.
  - **Opening rate:** `deckRates` records the rate each deck was opened at, because a deck's own `playbackRate` reads 1 until its decoder opens.
- **Tempo test seam:** the mixer and `DesktopAudioRuntime` take `tempo: (PcmDecoder, Float) -> PcmDecoder`, which defaults to the native `TempoDecoder`. The test-only `SkippingTempo` in `TestAudioRuntime.kt` advances content at the rate without SoundTouch, so swaps can be tested in-process.
- **Host** (`DesktopHost.kt`, the `SetPlaybackSpeed` branch):
  - Goes through `liveOrReload`: it reloads as before if a load or seek is pending.
  - Otherwise it sends `SetEntryRate` for each entry the engine has (`sentSources` plus the current entry) of the same kind, music or episode.
  - Entries sent later carry the rate in `PrepareSources`.
- **Tests:**
  - `PlaybackSpeedContractTest`, two new tests:
    - Speed change of the current entry: content position continuous across the swap within 20 ms per anchor step, the same epoch, no output reset or pause, no transition or fault, and another entry's rate sent straight after does not cancel it.
    - The next entry reopens at its new speed; a paused swap resumes at its place; playing into e2 runs at 2×.
  - `PhaseOneProtocolSafetyTest`: `protocolIs210`, unknown tag now `0x16`, 2.9 refused, and a `SetEntryRate` round trip with bad rates and ids refused on both sides.
  - `HostQueueEditTest`: speed 1.5× and back to 1× added to the patch test (no reload, the same epoch, the position advancing), and its rig uses `SkippingTempo`.

**Last test results (all passing):** `PlaybackSpeedContractTest` 5/5, `HostQueueEditTest` 5/5, `PhaseOneProtocolSafetyTest` 11/11, `AsyncControllerContractTest` 8/8, `PhaseOneControllerRegressionTest` 5/5.

## What is left for Task 2.12

1. **Stability:** run `PlaybackSpeedContractTest` and `HostQueueEditTest` three times each with `--rerun`, because Gradle skips up-to-date test tasks.
2. **Mutation checks**, against a passing baseline, confirming from the JUnit XML that each test ran and failed:
   - **Mutants planned:**
     - the host speed change reloads (`liveOrReload{...}` in `SetPlaybackSpeed` → `syncAudioQueue(snapshot.playWhenReady)`) → `HostQueueEditTest.editsThatKeep…`
     - no overshoot skip (`var skip=((at-start)*100/units).toInt()` → `var skip=0`) → `theCurrentEntryChangesSpeed…`. It may survive within the 20 ms tolerance; if so, record it.
     - swap without waiting (delete `if(at<start)return if(playing&&!buffering)RateSwap.Wait else RateSwap.Late`) → `theCurrentEntryChangesSpeed…`
     - shared generation (`rateCurrent` → compare with `rateGeneration.get()`) → `theCurrentEntryChangesSpeed…` and the host test
     - next not reopened (the `deckBEntry==id&&…` condition → `false`) → `theNextEntryReopens…`
     - paused lead (`else 0L` → always lead) → `theNextEntryReopens…`
   - **Known untested:** the 20 ms crossfade's audio itself. No unit test checks output samples. A hard cut would pass every test; say so in the Done note, or add a sample-recording output.
   - **How to run them:** call `gradlew.bat` by absolute path, never `cmd /c gradlew.bat`, which fails silently. Write the scripts with the Write tool, not Bash heredocs (backslashes and quotes get mangled). Use the Task 2.11 runner (`mut211.py` in the session scratchpad) as the pattern, if it is still there.
3. **Desktop lane:** `python scripts/quality/verify.py --lane desktop --offline`, with `JAVA_HOME="/c/Volume D/Riff/.toolchain/jdk-21.0.12.1+1"` and `GRADLE_USER_HOME="/c/Volume D/Riff/.toolchain/gradle-user-home"`. The result is in the newest `artifacts/quality/lanes/desktop-*/lane-summary.md`. The last full lane (Task 2.11) passed with 390 tests.
4. **`docs/desktop/phase-3-status.md`:** add a protocol note. **It is missing 2.9 as well:** Task 2.10 bumped to 2.9 without writing one. Say:
   - 2.9 added `PrepareSources` and `NeedSource`;
   - 2.10 adds `SetEntryRate`;
   - no soak covers either.
5. **PLAN.md:** tick Task 2.12 and write the Done note, including:
   - the protocol bump (the plan's `SetEntryRate` signature is unchanged);
   - why the swap is asynchronous and not a long operation;
   - the per-entry supersede bug the host test found;
   - the tempo test seam;
   - the lead, wait and skip algorithm, and the 20 ms tolerance;
   - what doesn't swap (last second, during a blend);
   - **not run:** `:desktop:playbackSpeedAcceptance` and Native. Both need the native build and the sound device, which the owner chose to skip (Task 2.6).
6. **Commit**, ending the message with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Then stop and ask before Task 2.13.

## Standing owner rules (from the handover)

- **Asking first:**
  - Work one PLAN.md task at a time. Ask before starting the next one.
  - Commits inside an approved task are fine; every push needs its own yes.
  - Ask before anything that publishes or writes to the owner's YouTube Music account. Never type the owner's passwords.
- **Machine use:**
  - **Screen hold:** no screen or UI testing, and no activating or automating desktop windows.
  - Run long lanes and soaks only with the machine idle. Don't start a soak without asking.
- **Approvals and scope:**
  - A new network destination or a new dependency needs approval.
  - Don't rewrite Android's `:app`.
  - If the code or a measurement disagrees with the plan, update the plan in the same change and say why.

## Open items for the owner (from Tasks 2.10 and 2.11, in PLAN.md)

- **Needs a decision:** removing the playing entry moves to the first entry of the queue, not the next one. That behaviour is older than these tasks.
- A seek sent before the host has taken in a track change uses the previous track's length.
- The engine keeps prepared sources for entries a patch removed.
- **Owed before release:** Native and acceptance runs for Tasks 2.4 to 2.12.
