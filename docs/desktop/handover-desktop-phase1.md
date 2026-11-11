# Handover: Riff desktop, Phase 1 (6 November 2026)

This note lets another account carry on the Windows app work where it stopped. Read it first, then [PLAN.md](../../PLAN.md). The Android project's own handover is [docs/handover-0.20.0.md](../handover-0.20.0.md).

## Where things are

- **Plan:** [PLAN.md](../../PLAN.md) at the repo root has 11 phases and 122 tasks. Each finished task is ticked and has a "Done" note saying what happened and what was measured. A PDF copy from 5 November is in the owner's Downloads folder.
- **Branch:** `desktop/foundation`, pushed to `origin` (`https://github.com/leovaldez2k22/riff`). The last commit, `84d77e4` (Task 1.4 ticked in PLAN.md), is **local only** unless it has been pushed since. Check with `git status -sb`.
- **Working folder:** a git worktree at `C:\Volume D\Riff\.claude\worktrees\desktop`. The main checkout `C:\Volume D\Riff` belongs to a separate Android session (the Android 11 compatibility effort, branch `android-11`). Don't switch its branch or edit files there.
- **CI:** `.github/workflows/desktop.yml` is green on GitHub ([run 42229679516](https://github.com/leovaldez2k22/riff/actions/runs/42229679516)): compile, 300 unit tests, provider check.

## Phase 1 progress

| Task | State | Commit |
|---|---|---|
| 1.1 Put the desktop tree under version control | Done | `a010fd9`, `92bc87b` |
| 1.2 Evidence manifest (`scripts/desktop/evidence-manifest.py`) | Done | `74a2d43` |
| 1.3 Desktop lane, `verify.py --lane desktop` | Done | `3c147a9` |
| 1.4 Desktop CI job | Done, green on GitHub | `0e40bfd`, `6612f97`, `68e7d8d`, `84d77e4` |
| 1.5 Tokens generated from Android's `DesignTokens.kt` | Done | `c4bdc94` |
| **1.6 Honest soak status** | **Next, not started** | |
| 1.7 Settle the provider version | Not started | |

Phase 2 (playback hot path) starts with Task 2.1, writing the failing queue-edit tests first.

## The owner's working rules (they override the defaults)

1. **One task at a time.** Finish a task, including its verification step, the PLAN.md tick and its "Done" note, then **stop and ask** before starting the next. Approving a phase covers only its first task. Before the next task, the owner had answered "Not yet" to Task 1.6.
2. **Commits are fine inside an approved task. Every push needs its own yes,** even a follow-up fix to a branch already pushed.
3. Ask before anything that publishes, or that writes to the owner's YouTube Music account. Never type the owner's passwords.
4. **Screen hold:** no screen or interactive UI testing, and no activating or automating desktop windows, until the owner says to start screen tests.
5. Run long lanes, such as soaks and the full desktop lane, with the machine otherwise idle. Some timings fail under load.
6. A new network destination or a new dependency needs the owner's approval. Checksum entries for artifacts the build already uses follow the rule in `ci.yml`: verify against a trusted source, add them, and keep verification on.
7. Don't rewrite Android's `:app`, except in Phase 10 with approval.
8. If the code or a measurement disagrees with the plan, update the plan in the same change and say why.
9. Commit messages end with a `Co-Authored-By:` line for the model that wrote them.

Decisions still open (PLAN.md, the D table): D2 (where to keep a copy of the evidence files; about 30 MB, the suggestion is an external drive) and D4 to D11, each at the task named there. D1 and D3 are settled.

## Building and checking

The system Java is 20 and the system Gradle home is not the project's. Always use the project's tools, which live only in the main checkout:

```bash
export JAVA_HOME="/c/Volume D/Riff/.toolchain/jdk-21.0.12.1+1"
export GRADLE_USER_HOME="/c/Volume D/Riff/.toolchain/gradle-user-home"
./gradlew.bat :desktop:compileKotlin -PriffDesktop=true --offline
```

`-PriffDesktop=true` is what includes `:desktop` and `:desktop-data` in the build. Without the project's JDK and Gradle home, the build fails with a misleading dependency-verification error.

```bash
python scripts/quality/verify.py --lane desktop --offline
```

The desktop lane finds the main checkout's `.toolchain` by itself, even from the worktree. It writes `lane-summary.md` and `desktop-unit.json` under `artifacts/quality/lanes/desktop-<time>/`. The last local run gave PASS_LOCAL with 300 tests.

```bash
python -m unittest discover -s scripts/quality -p "test_*.py"
```

All 198 script tests pass.

Before calling a stage done, the project instructions also ask for `python scripts/quality/verify.py --lane pr`. That's Android's lane: long, and run with the machine alone.

## Things that will catch you out

- **Worktree guard.** In this session, Bash commands that combine git with variables, pipes into git, or complex constructs are refused. Use plain separate commands, and make file changes with the edit tools.
- **Line endings.** `core.autocrlf=true`. Byte-checked test files must be marked in `.gitattributes`: the signed update vectors broke in a fresh checkout until they were marked `-text` (Task 1.3).
- **Checksums on GitHub.** GitHub's Gradle setup step pulls in plugin files that a local build never resolves, and a local dry run (`--write-verification-metadata sha256 --dry-run`) can't find them. On failure, the workflow uploads `build/reports/dependency-verification/`, which lists them. Check each against Maven Central's `.sha1` before adding its SHA-256.
- **Tests that fail under load:** `WorkspaceLayoutTest.hostHandlesPlaybackAndClockAdvancement` and `LibraryIntegrationTest.fullText100kBenchmarkHasSeparateColdAndWarmObservations` (warm FTS p95, 10 ms budget). Both pass when run alone and passed on GitHub. Making them reliable is new work, so ask the owner.
- **Excluded tests** are listed in `DESKTOP_EXCLUDED_TESTS` in `scripts/quality/verify.py`. `test_desktop_lane.py` fails if that list and the build files disagree. That includes `actualDualDeckPipelineReachesWindowsLoopback`, which plays through the real audio device.
- **Evidence** under `artifacts/desktop` (main checkout only, ignored by git) is recorded in `docs/desktop/evidence-manifest.json`. Run `python scripts/desktop/evidence-manifest.py check` to confirm none of it was lost or changed.
- **Tokens** are generated at build time into `desktop/build/generated/riffTokens`. To change a token, edit Android's `app/src/main/java/com/musicglass/personal/DesignTokens.kt`; never a desktop copy (there is none).

## Next task: 1.6, honest soak status (after the owner says to start)

From PLAN.md:
- Modify `desktop/src/main/kotlin/com/musicglass/desktop/PhaseThreeSoak.kt` so `result.json` gains `heartbeatEpochMs`, `pid` and `processStartMs`, with a heartbeat every 30 s. The status values are `RUNNING`, `STALE`, `PASS` and `FAIL`.
- Create `scripts/desktop/soak-status.py`. It reports `STALE` when the PID and start time don't match a live process, or when the heartbeat is over 2 minutes old.
- Update `docs/desktop/phase-3-status.md`. Record the 4 November soak as stopped, cause undetermined: its process is gone, and its `result.json` still says RUNNING at 2600 s.
- **Verification:** the script reports `STALE` on the existing evidence, and a unit test uses fixture JSON for each status.
- No soak run is needed for this task. Don't start one without asking; it takes hours and needs the machine alone.

Then Task 1.7: run `dependencyInsight` for the provider on desktop. The catalog says InnerTubeX 0.11.2, but the docs and the earlier evidence are for 0.7.2. Decide whether desktop needs its own `innertubex-desktop` catalog entry, re-run `:desktop:verifyProviderJvm --offline`, and state the resolved version in `docs/desktop/capability-matrix.md` and `docs/desktop/sbom.md`.
